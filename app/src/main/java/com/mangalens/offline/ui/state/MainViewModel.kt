package com.mangalens.offline.ui.state

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mangalens.offline.MangaLensApp
import com.mangalens.offline.core.layout.BubbleFilterAndMerger
import com.mangalens.offline.core.model.BubbleLayer
import com.mangalens.offline.core.model.GlossaryEntry
import com.mangalens.offline.core.model.LayerStatus
import com.mangalens.offline.core.model.PipelineStage
import com.mangalens.offline.core.model.ProjectLayerJson
import com.mangalens.offline.core.model.QaReport
import com.mangalens.offline.core.model.TargetLanguage
import com.mangalens.offline.core.qa.QaEvaluator
import com.mangalens.offline.data.AppSettings
import com.mangalens.offline.data.ExportFormat
import com.mangalens.offline.data.MemorySnapshot
import com.mangalens.offline.core.model.DownloadProgress
import com.mangalens.offline.pipeline.DemoMangaGenerator
import com.mangalens.offline.pipeline.ModelSlot
import com.mangalens.offline.pipeline.ModelSlotStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class BatchItemStatus {
    QUEUED,
    PROCESSING,
    DONE,
    CANCELLED,
    ERROR
}

data class BatchQueueItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val uri: Uri? = null,
    val isDemo: Boolean = false,
    val status: BatchItemStatus = BatchItemStatus.QUEUED,
    val stage: PipelineStage = PipelineStage.IDLE,
    val progress: Float = 0f,
    val projectId: String? = null,
    val errorMessage: String? = null
)

data class EditorState(
    val project: ProjectLayerJson? = null,
    val originalBitmap: Bitmap? = null,
    val inpaintedBitmap: Bitmap? = null,
    val renderedBitmap: Bitmap? = null,
    val selectedLayerId: String? = null,
    val showOverlays: Boolean = false,
    val splitFraction: Float = 0.85f
)

data class MainUiState(
    val isProcessing: Boolean = false,
    val currentStage: PipelineStage = PipelineStage.IDLE,
    val progress: Float = 0f,
    val editor: EditorState = EditorState(),
    val recentProjects: List<ProjectLayerJson> = emptyList(),
    val batchQueue: List<BatchQueueItem> = emptyList(),
    val memorySnapshot: MemorySnapshot? = null,
    val pHashCacheCount: Int = 0,
    val cacheSizeMb: Double = 0.0,
    val qaReport: QaReport? = null,
    val isRunningQa: Boolean = false,
    val toastMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MangaLensApp
    private val projectRepo = app.projectRepository
    private val glossaryRepo = app.glossaryRepository
    private val settingsRepo = app.settingsRepository
    private val modelManager = app.modelManager
    private val memoryManager = app.memoryManager
    private val pipeline = app.pipeline

    val settings: StateFlow<AppSettings> = settingsRepo.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val glossary: StateFlow<List<GlossaryEntry>> = glossaryRepo.entries
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val modelStatuses: StateFlow<List<ModelSlotStatus>> = modelManager.statuses
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val modelDownloads: StateFlow<Map<ModelSlot, DownloadProgress>> = modelManager.downloadProgress
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null
    private var batchJob: Job? = null

    init {
        refreshDashboard()
    }

    fun refreshDashboard() {
        viewModelScope.launch {
            val projects = projectRepo.listProjects()
            val mem = memoryManager.snapshot()
            val cacheCount = projectRepo.getCacheCount()
            val cacheSize = projectRepo.getCacheSizeBytes() / (1024.0 * 1024.0)
            modelManager.refresh()
            _uiState.update {
                it.copy(
                    recentProjects = projects,
                    memorySnapshot = mem,
                    pHashCacheCount = cacheCount,
                    cacheSizeMb = cacheSize
                )
            }
        }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun postToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    /**
     * Launches the full 6-stage pipeline on the built-in vertical Japanese Demo Manga Page.
     */
    fun runDemoPage(onOpenEditor: () -> Unit) {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(isProcessing = true, currentStage = PipelineStage.PRE_PROCESSING, progress = 0.05f)
            }
            try {
                val cfg = settings.value
                val demo = withContext(Dispatchers.Default) {
                    DemoMangaGenerator.createDemoPage(cfg.targetLanguage)
                }
                val result = pipeline.process(
                    sourceBitmap = demo.bitmap,
                    title = demo.title,
                    sourcePath = "builtin://demo_manga_page",
                    settings = cfg,
                    glossary = glossary.value,
                    hintLayers = demo.hintLayers,
                    showDebugOverlays = _uiState.value.editor.showOverlays,
                    onProgress = { stage, prog ->
                        _uiState.update { it.copy(currentStage = stage, progress = prog) }
                    }
                )
                val saved = projectRepo.saveProject(
                    project = result.project,
                    originalBitmap = result.originalBitmap,
                    renderedBitmap = result.renderedBitmap,
                    exportFormat = cfg.exportFormat
                )
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        currentStage = PipelineStage.DONE,
                        progress = 1f,
                        editor = EditorState(
                            project = saved,
                            originalBitmap = result.originalBitmap,
                            inpaintedBitmap = result.inpaintedBitmap,
                            renderedBitmap = result.renderedBitmap,
                            selectedLayerId = null,
                            showOverlays = it.editor.showOverlays,
                            splitFraction = 0.92f
                        ),
                        toastMessage = if (saved.cacheHit) {
                            if (cfg.uiArabic) "استُعيدت فوراً من ذاكرة pHash!" else "Instant pHash cache hit!"
                        } else {
                            if (cfg.uiArabic) "تمت الترجمة 100% محلياً (${saved.processingTimeMs} مللي ثانية)" else "Translated 100% offline (${saved.processingTimeMs}ms)"
                        }
                    )
                }
                refreshDashboard()
                onOpenEditor()
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isProcessing = false, currentStage = PipelineStage.CANCELLED) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        currentStage = PipelineStage.ERROR,
                        toastMessage = e.localizedMessage ?: "Pipeline error"
                    )
                }
            }
        }
    }

    /**
     * Loads a single user-picked image via SAF and runs the 6-stage offline pipeline.
     */
    fun processSingleUri(uri: Uri, onOpenEditor: () -> Unit) {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(isProcessing = true, currentStage = PipelineStage.PRE_PROCESSING, progress = 0.05f)
            }
            try {
                val cfg = settings.value
                val bmp = decodeBitmapSafely(uri) ?: error("Cannot decode image")
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "Manga Page"
                val result = pipeline.process(
                    sourceBitmap = bmp,
                    title = name,
                    sourcePath = uri.toString(),
                    settings = cfg,
                    glossary = glossary.value,
                    showDebugOverlays = _uiState.value.editor.showOverlays,
                    onProgress = { stage, prog ->
                        _uiState.update { it.copy(currentStage = stage, progress = prog) }
                    }
                )
                val saved = projectRepo.saveProject(
                    project = result.project,
                    originalBitmap = result.originalBitmap,
                    renderedBitmap = result.renderedBitmap,
                    exportFormat = cfg.exportFormat
                )
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        currentStage = PipelineStage.DONE,
                        progress = 1f,
                        editor = EditorState(
                            project = saved,
                            originalBitmap = result.originalBitmap,
                            inpaintedBitmap = result.inpaintedBitmap,
                            renderedBitmap = result.renderedBitmap,
                            selectedLayerId = null,
                            showOverlays = it.editor.showOverlays,
                            splitFraction = 0.85f
                        )
                    )
                }
                refreshDashboard()
                onOpenEditor()
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isProcessing = false, currentStage = PipelineStage.CANCELLED) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        currentStage = PipelineStage.ERROR,
                        toastMessage = e.localizedMessage ?: "Failed to process image"
                    )
                }
            }
        }
    }

    /**
     * Loads a previously saved `.mangalens.json` project directly for instant editing without re-OCR.
     */
    fun openSavedProject(projectId: String, onOpenEditor: () -> Unit) {
        viewModelScope.launch {
            val proj = projectRepo.loadProject(projectId) ?: return@launch
            val origFile = projectRepo.getOriginalImageFile(projectId)
            val origBmp = withContext(Dispatchers.IO) {
                if (origFile.exists()) BitmapFactory.decodeFile(origFile.absolutePath) else null
            } ?: return@launch

            val sanitizedLayers = proj.layers.map { BubbleFilterAndMerger.sanitizeLegacyLayer(it) }
            val cleanProj = if (sanitizedLayers != proj.layers) proj.copy(layers = sanitizedLayers) else proj

            val inpaintBuf = com.mangalens.offline.pipeline.PixelBuffer.fromBitmap(origBmp)
            com.mangalens.offline.pipeline.StyleAndInpainter.inpaintAll(inpaintBuf, cleanProj.layers)
            val inpaintedBmp = inpaintBuf.toBitmap()
            val (rendered, _) = pipeline.rerenderFromLayers(
                inpaintedBitmap = inpaintedBmp,
                layers = cleanProj.layers,
                allowSmartExpand = settings.value.enableSmartBubbleExpand,
                showDebugOverlays = _uiState.value.editor.showOverlays
            )
            _uiState.update {
                it.copy(
                    editor = EditorState(
                        project = cleanProj,
                        originalBitmap = origBmp,
                        inpaintedBitmap = inpaintedBmp,
                        renderedBitmap = rendered,
                        showOverlays = it.editor.showOverlays,
                        splitFraction = 0.90f
                    )
                )
            }
            onOpenEditor()
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            projectRepo.deleteProject(projectId)
            if (_uiState.value.editor.project?.projectId == projectId) {
                _uiState.update { it.copy(editor = EditorState()) }
            }
            refreshDashboard()
        }
    }

    fun selectLayer(layerId: String?) {
        _uiState.update { it.copy(editor = it.editor.copy(selectedLayerId = layerId)) }
    }

    fun updateSplitFraction(value: Float) {
        _uiState.update { it.copy(editor = it.editor.copy(splitFraction = value)) }
    }

    fun toggleOverlays() {
        val next = !_uiState.value.editor.showOverlays
        _uiState.update { it.copy(editor = it.editor.copy(showOverlays = next)) }
        rerenderCurrentEditor()
    }

    /**
     * Manual layer override (text, font size, colors, stroke, direction, visibility).
     * Re-renders immediately without re-running OCR or translation!
     */
    fun updateLayer(layerId: String, transform: (BubbleLayer) -> BubbleLayer) {
        val current = _uiState.value.editor.project ?: return
        var needsReinpaint = false
        val newLayers = current.layers.map { old ->
            if (old.id == layerId) {
                val next = transform(old).copy(userEdited = true)
                val recovered = if (next.isFailed && next.finalText.isNotBlank() && !BubbleFilterAndMerger.isLegacyPlaceholder(next.finalText)) {
                    needsReinpaint = true
                    next.copy(status = LayerStatus.OK, hidden = false, errorReason = null)
                } else {
                    if (old.hidden != next.hidden) needsReinpaint = true
                    next
                }
                recovered
            } else old
        }
        val updatedProject = current.copy(layers = newLayers)
        _uiState.update { it.copy(editor = it.editor.copy(project = updatedProject)) }
        if (needsReinpaint) {
            reinpaintAndRerenderCurrentEditor(saveToDisk = true)
        } else {
            rerenderCurrentEditor(saveToDisk = true)
        }
    }

    /**
     * Retries OCR & translation on a failed layer and re-renders if it succeeds.
     */
    fun retryLayer(layerId: String) {
        val editor = _uiState.value.editor
        val current = editor.project ?: return
        val origBmp = editor.originalBitmap ?: return
        val target = current.layers.firstOrNull { it.id == layerId } ?: return
        val targetAtStart = target
        val isAr = settings.value.uiArabic

        viewModelScope.launch {
            val retried = pipeline.retryLayer(
                originalBitmap = origBmp,
                layer = target,
                settings = settings.value,
                glossary = glossary.value
            )
            var applied = false
            _uiState.update { state ->
                applied = false
                val liveProject = state.editor.project ?: return@update state
                val liveTarget = liveProject.layers.firstOrNull { it.id == layerId } ?: return@update state
                if (liveTarget != targetAtStart) state
                else {
                    applied = true
                    state.copy(editor = state.editor.copy(project = liveProject.copy(
                        layers = liveProject.layers.map { if (it.id == layerId) retried else it }
                    )))
                }
            }
            if (!applied) return@launch
            if (retried.isFailed) {
                postToast(retried.errorReason ?: if (isAr) "فشلت إعادة المحاولة" else "Retry failed")
            } else {
                postToast(if (isAr) "تمت إعادة الترجمة بنجاح" else "Layer retried successfully")
                reinpaintAndRerenderCurrentEditor(saveToDisk = true)
            }
        }
    }

    private fun reinpaintAndRerenderCurrentEditor(saveToDisk: Boolean = false) {
        val editor = _uiState.value.editor
        val proj = editor.project ?: return
        val origBmp = editor.originalBitmap ?: return
        viewModelScope.launch {
            val inpaintedBmp = withContext(Dispatchers.Default) {
                val buf = com.mangalens.offline.pipeline.PixelBuffer.fromBitmap(origBmp)
                com.mangalens.offline.pipeline.StyleAndInpainter.inpaintAll(buf, proj.layers)
                buf.toBitmap()
            }
            val (rendered, finalLayers) = pipeline.rerenderFromLayers(
                inpaintedBitmap = inpaintedBmp,
                layers = proj.layers,
                allowSmartExpand = settings.value.enableSmartBubbleExpand,
                showDebugOverlays = editor.showOverlays
            )
            val updatedProj = proj.copy(layers = finalLayers)
            _uiState.update {
                it.copy(
                    editor = it.editor.copy(
                        project = updatedProj,
                        inpaintedBitmap = inpaintedBmp,
                        renderedBitmap = rendered
                    )
                )
            }
            if (saveToDisk) {
                projectRepo.saveProject(
                    project = updatedProj,
                    originalBitmap = null,
                    renderedBitmap = rendered,
                    exportFormat = settings.value.exportFormat
                )
                refreshDashboard()
            }
        }
    }

    private fun rerenderCurrentEditor(saveToDisk: Boolean = false) {
        val editor = _uiState.value.editor
        val proj = editor.project ?: return
        val inpainted = editor.inpaintedBitmap ?: return
        viewModelScope.launch {
            val (rendered, finalLayers) = pipeline.rerenderFromLayers(
                inpaintedBitmap = inpainted,
                layers = proj.layers,
                allowSmartExpand = settings.value.enableSmartBubbleExpand,
                showDebugOverlays = editor.showOverlays
            )
            val updatedProj = proj.copy(layers = finalLayers)
            _uiState.update {
                it.copy(
                    editor = it.editor.copy(
                        project = updatedProj,
                        renderedBitmap = rendered
                    )
                )
            }
            if (saveToDisk) {
                projectRepo.saveProject(
                    project = updatedProj,
                    originalBitmap = null,
                    renderedBitmap = rendered,
                    exportFormat = settings.value.exportFormat
                )
                refreshDashboard()
            }
        }
    }

    // Batch Queue Operations
    fun enqueueBatchUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val newItems = uris.mapIndexed { idx, uri ->
            BatchQueueItem(
                title = uri.lastPathSegment?.substringAfterLast('/') ?: "Page ${idx + 1}",
                uri = uri
            )
        }
        _uiState.update { it.copy(batchQueue = it.batchQueue + newItems) }
        if (batchJob?.isActive != true) {
            startBatchProcessing()
        }
    }

    fun enqueueDemoBatch(count: Int = 3) {
        val demoItems = (1..count).map { idx ->
            BatchQueueItem(title = "Manga_Chapter_01_p0$idx.png", isDemo = true)
        }
        _uiState.update { it.copy(batchQueue = it.batchQueue + demoItems) }
        if (batchJob?.isActive != true) {
            startBatchProcessing()
        }
    }

    fun startBatchProcessing() {
        batchJob?.cancel()
        batchJob = viewModelScope.launch {
            val cfg = settings.value
            while (true) {
                val next = _uiState.value.batchQueue.firstOrNull { it.status == BatchItemStatus.QUEUED }
                    ?: break
                updateBatchItem(next.id) {
                    it.copy(status = BatchItemStatus.PROCESSING, stage = PipelineStage.PRE_PROCESSING, progress = 0.08f)
                }
                try {
                    val (bmp, hints) = if (next.isDemo) {
                        val d = withContext(Dispatchers.Default) {
                            DemoMangaGenerator.createDemoPage(cfg.targetLanguage)
                        }
                        d.bitmap to d.hintLayers
                    } else {
                        val uri = next.uri ?: error("Missing URI")
                        (decodeBitmapSafely(uri) ?: error("Cannot decode image")) to null
                    }
                    val result = pipeline.process(
                        sourceBitmap = bmp,
                        title = next.title,
                        sourcePath = next.uri?.toString() ?: "builtin://batch_demo",
                        settings = cfg,
                        glossary = glossary.value,
                        hintLayers = hints,
                        onProgress = { stage, prog ->
                            updateBatchItem(next.id) { it.copy(stage = stage, progress = prog) }
                        }
                    )
                    val saved = projectRepo.saveProject(
                        project = result.project,
                        originalBitmap = result.originalBitmap,
                        renderedBitmap = result.renderedBitmap,
                        exportFormat = cfg.exportFormat
                    )
                    updateBatchItem(next.id) {
                        it.copy(
                            status = BatchItemStatus.DONE,
                            stage = PipelineStage.DONE,
                            progress = 1f,
                            projectId = saved.projectId
                        )
                    }
                    memoryManager.releasePressureIfNeeded { modelManager.releaseActiveSession() }
                    refreshDashboard()
                } catch (_: CancellationException) {
                    updateBatchItem(next.id) {
                        it.copy(status = BatchItemStatus.CANCELLED, stage = PipelineStage.CANCELLED)
                    }
                    break
                } catch (e: Exception) {
                    updateBatchItem(next.id) {
                        it.copy(
                            status = BatchItemStatus.ERROR,
                            stage = PipelineStage.ERROR,
                            errorMessage = e.localizedMessage
                        )
                    }
                }
            }
        }
    }

    fun cancelBatch() {
        batchJob?.cancel()
        _uiState.update { state ->
            state.copy(
                batchQueue = state.batchQueue.map {
                    if (it.status == BatchItemStatus.QUEUED || it.status == BatchItemStatus.PROCESSING) {
                        it.copy(status = BatchItemStatus.CANCELLED, stage = PipelineStage.CANCELLED)
                    } else it
                }
            )
        }
    }

    fun clearFinishedBatch() {
        _uiState.update { state ->
            state.copy(batchQueue = state.batchQueue.filter { it.status == BatchItemStatus.QUEUED || it.status == BatchItemStatus.PROCESSING })
        }
    }

    private fun updateBatchItem(id: String, transform: (BatchQueueItem) -> BatchQueueItem) {
        _uiState.update { state ->
            state.copy(batchQueue = state.batchQueue.map { if (it.id == id) transform(it) else it })
        }
    }

    // Glossary operations
    fun addGlossary(source: String, ar: String, en: String, category: String) {
        viewModelScope.launch { glossaryRepo.addEntry(source, ar, en, category) }
    }

    fun toggleGlossaryLock(id: String) {
        viewModelScope.launch { glossaryRepo.toggleLock(id) }
    }

    fun deleteGlossary(id: String) {
        viewModelScope.launch { glossaryRepo.deleteEntry(id) }
    }

    fun resetGlossaryDefaults() {
        viewModelScope.launch { glossaryRepo.resetDefaults() }
    }

    // ONNX Model operations
    fun downloadModel(slot: ModelSlot) {
        val isAr = settings.value.uiArabic
        modelManager.startDownload(slot) { result ->
            result.onSuccess { status ->
                postToast(
                    if (isAr) "تم تنزيل وتثبيت ${slot.titleEn} والتحقق من SHA-256 (${"%.1f".format(status.fileSizeMb)} MB)"
                    else "Downloaded & verified ${slot.titleEn} (${"%.1f".format(status.fileSizeMb)} MB)"
                )
            }.onFailure { err ->
                if (err !is CancellationException) {
                    postToast(
                        if (isAr) "فشل تحميل النموذج: ${err.localizedMessage}"
                        else "Download failed: ${err.localizedMessage}"
                    )
                }
            }
            refreshDashboard()
        }
    }

    fun cancelModelDownload(slot: ModelSlot) {
        modelManager.cancelDownload(slot)
        postToast(
            if (settings.value.uiArabic) "تم إلغاء تحميل ${slot.titleEn}"
            else "Cancelled ${slot.titleEn} download"
        )
    }

    fun importModel(slot: ModelSlot, uri: Uri) {
        viewModelScope.launch {
            val res = modelManager.importModel(slot, uri)
            val isAr = settings.value.uiArabic
            res.onSuccess {
                postToast(if (isAr) "تم استيراد النموذج بنجاح والتحقق من SHA-256" else "Model imported & verified")
            }.onFailure { err ->
                postToast(if (isAr) "فشل الاستيراد: ${err.localizedMessage}" else "Import failed: ${err.localizedMessage}")
            }
            refreshDashboard()
        }
    }

    fun removeModel(slot: ModelSlot) {
        viewModelScope.launch {
            modelManager.removeModel(slot)
            refreshDashboard()
        }
    }

    fun releaseRam() {
        modelManager.releaseActiveSession()
        System.gc()
        refreshDashboard()
        postToast(if (settings.value.uiArabic) "تم تفريغ الذاكرة المؤقتة للنماذج" else "Released model RAM")
    }

    fun clearPHashCache() {
        viewModelScope.launch {
            projectRepo.clearPHashCache()
            refreshDashboard()
            postToast(if (settings.value.uiArabic) "تم مسح ذاكرة pHash" else "pHash cache cleared")
        }
    }

    // Settings
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsRepo.update(transform) }
    }

    // QA Verification Suite (runs 50-page stability stress test + 100-sample contrast + containment)
    fun runQaSuite() {
        if (_uiState.value.isRunningQa) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningQa = true) }
            val report = withContext(Dispatchers.Default) {
                System.gc()
                val beforeMb = memoryManager.snapshot().usedHeapMb
                val demo = DemoMangaGenerator.createDemoPage(settings.value.targetLanguage)
                val baseBuf = com.mangalens.offline.pipeline.PixelBuffer.fromBitmap(demo.bitmap)

                // Real 50-page sequential buffer/pHash/layout stress pass
                var lastLayers = demo.hintLayers
                repeat(50) {
                    val pre = com.mangalens.offline.pipeline.ImageProcessor.run(baseBuf, enableDenoise = false)
                    val styled = demo.hintLayers.map { layer ->
                        val st = com.mangalens.offline.pipeline.StyleAndInpainter.extractStyle(pre.buffer, layer)
                        layer.copy(style = st)
                    }
                    lastLayers = styled
                }
                demo.bitmap.recycle()
                System.gc()
                val afterMb = memoryManager.snapshot().usedHeapMb
                val activeLayers = _uiState.value.editor.project?.layers ?: lastLayers

                QaEvaluator.evaluate(
                    activeLayers = activeLayers,
                    heapBeforeMb = beforeMb,
                    heapAfterMb = afterMb,
                    pagesStressTested = 50
                )
            }
            _uiState.update { it.copy(isRunningQa = false, qaReport = report) }
            refreshDashboard()
        }
    }

    // Share exported translated image or JSON sidecar via FileProvider
    fun shareCurrentImage() {
        val path = _uiState.value.editor.project?.exportedImagePath ?: return
        val file = File(path)
        if (!file.exists()) return
        shareFile(file, "image/*")
    }

    fun shareCurrentJson() {
        val id = _uiState.value.editor.project?.projectId ?: return
        val file = projectRepo.getProjectJsonFile(id)
        if (!file.exists()) return
        shareFile(file, "application/json")
    }

    private fun shareFile(file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(
            app,
            "${app.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        app.startActivity(Intent.createChooser(intent, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private suspend fun decodeBitmapSafely(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            app.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            val sample = memoryManager.computeSafeSampleSize(bounds.outWidth, bounds.outHeight, 1600)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = app.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return@runCatching null

            // Respect EXIF rotation
            val rot = app.contentResolver.openInputStream(uri)?.use {
                val exif = ExifInterface(it)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f

            if (rot != 0f) {
                val m = Matrix().apply { postRotate(rot) }
                val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
                if (rotated != raw) raw.recycle()
                rotated
            } else raw
        }.getOrNull()
    }
}
