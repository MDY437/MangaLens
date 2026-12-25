package com.mangalens.offline.pipeline

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.net.Uri
import com.mangalens.offline.core.model.DownloadPhase
import com.mangalens.offline.core.model.DownloadProgress
import com.mangalens.offline.core.model.ModelArtifact
import com.mangalens.offline.core.model.ModelDownloadValidator
import com.mangalens.offline.core.model.ModelOptimizationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

enum class ModelSlot(
    val fileName: String,
    val titleAr: String,
    val titleEn: String,
    val descAr: String,
    val descEn: String,
    val formatTag: String,
    val estSizeMb: String,
    val sourcePageUrl: String,
    val artifacts: List<ModelArtifact>,
    val optimization: ModelOptimizationConfig
) {
    DETECTOR(
        fileName = "detector_int8.onnx",
        titleAr = "كاشف الفقاعات والنصوص (Comic Text Detector)",
        titleEn = "Comic Text & Bubble Detector",
        descAr = "كشف مضلعات الفقاعات والنصوص العمودية والمائلة والـ SFX بدقة عالية وسرعة ممتازة.",
        descEn = "Detects speech bubbles, vertical/tilted text, and SFX with fast INT8 inference.",
        formatTag = "ONNX INT8",
        estSizeMb = "41.8 MB",
        sourcePageUrl = "https://huggingface.co/ogkalu/comic-text-and-bubble-detector",
        artifacts = listOf(
            ModelArtifact(
                fileName = "detector_int8.onnx",
                downloadUrl = "https://huggingface.co/ogkalu/comic-text-and-bubble-detector/resolve/main/detector_int8.onnx",
                expectedSizeBytes = 43_838_857L,
                expectedSha256 = "b5022ad46416b6fe4f88b0cc082cfd2ff5b1cfc624088c2f19879485493f5913",
                isPrimaryOnnx = true
            )
        ),
        optimization = ModelOptimizationConfig(
            precision = "INT8",
            intraOpThreads = 4,
            interOpThreads = 1,
            optLevel = "ALL_OPT",
            executionMode = "SEQUENTIAL",
            memoryPatternOptimization = true,
            cpuArenaAllocator = true,
            setDenormalAsZero = true,
            inputResolutionPx = 640,
            notesAr = "4 خيوط CPU • ALL_OPT • 640px • توازن ممتاز بين السرعة ودقة الكشف",
            notesEn = "4 CPU threads • ALL_OPT • 640px • balanced speed & bubble precision"
        )
    ),
    OCR(
        fileName = "encoder_model.onnx",
        titleAr = "محرك OCR للكانجي واليابانية (MangaOCR INT8)",
        titleEn = "MangaOCR (INT8 Mobile)",
        descAr = "حزمة المشفّر + المفكّك + المفردات بدقة INT8 المتوافقة مع ONNX Runtime على أندرويد (تعمل بسلاسة دون خطأ Cast/FP16).",
        descEn = "Android ORT-compatible INT8 encoder + decoder + vocab bundle for vertical Japanese manga OCR (fixes FP16 Cast Type Error).",
        formatTag = "ONNX INT8",
        estSizeMb = "128 MB",
        sourcePageUrl = "https://huggingface.co/misterantibully/manabu-manga-ocr-int8",
        artifacts = listOf(
            ModelArtifact(
                fileName = "encoder_model.onnx",
                downloadUrl = "https://huggingface.co/misterantibully/manabu-manga-ocr-int8/resolve/main/encoder_model.onnx",
                expectedSizeBytes = 88_814_145L,
                expectedSha256 = "7d8cac082d740bc85e904409caab2a7423b428b67c81fdb6ebbe1b7bec2ee777",
                isPrimaryOnnx = true
            ),
            ModelArtifact(
                fileName = "decoder_model.onnx",
                downloadUrl = "https://huggingface.co/misterantibully/manabu-manga-ocr-int8/resolve/main/decoder_model.onnx",
                expectedSizeBytes = 44_989_760L,
                expectedSha256 = "b17ea64e6575c7c9ebe3dc14e50cd3014adce627375c662c1ea1c6a1ee95f52e",
                isPrimaryOnnx = true
            ),
            ModelArtifact(
                fileName = "vocab.txt",
                downloadUrl = "https://huggingface.co/misterantibully/manabu-manga-ocr-int8/resolve/main/vocab.txt",
                expectedSizeBytes = 24_072L,
                expectedSha256 = "344fbb6b8bf18c57839e924e2c9365434697e0227fac00b88bb4899b78aa594d",
                isPrimaryOnnx = false
            )
        ),
        optimization = ModelOptimizationConfig(
            precision = "INT8",
            intraOpThreads = 2,
            interOpThreads = 1,
            optLevel = "BASIC_OPT",
            executionMode = "SEQUENTIAL",
            memoryPatternOptimization = true,
            cpuArenaAllocator = false,
            setDenormalAsZero = true,
            inputResolutionPx = 224,
            notesAr = "2 خيوط • BASIC_OPT • بدون CPU Arena لتوافق كامل مع أندرويد وتوفير الرام",
            notesEn = "2 threads • BASIC_OPT • Arena OFF for full Android ORT compatibility & low RAM"
        )
    ),
    TRANSLATOR(
        fileName = "encoder.onnx",
        titleAr = "مترجم محلي (NLLB-200 Mobile INT8)",
        titleEn = "NLLB-200 Mobile (INT8)",
        descAr = "نسخة NLLB-200 المحسّنة للهواتف بجدول مفردات مشترك (MatMulInteger) لترجمة أسرع بذاكرة أقل.",
        descEn = "Mobile-lean NLLB-200 INT8 bundle with shared vocab table and fast MatMulInteger decoding.",
        formatTag = "ONNX INT8",
        estSizeMb = "658 MB",
        sourcePageUrl = "https://huggingface.co/boat1603/nllb-200-distilled-600M-mobile",
        artifacts = listOf(
            ModelArtifact(
                fileName = "encoder.onnx",
                downloadUrl = "https://huggingface.co/boat1603/nllb-200-distilled-600M-mobile/resolve/main/encoder.onnx",
                expectedSizeBytes = 4_590_467L,
                expectedSha256 = "c776129b906fff1a29cddde26d7f6b1980fba3a91da5963ff759e8aba338f192",
                isPrimaryOnnx = true
            ),
            ModelArtifact(
                fileName = "encoder.bin",
                downloadUrl = "https://huggingface.co/boat1603/nllb-200-distilled-600M-mobile/resolve/main/encoder.bin",
                expectedSizeBytes = 155_353_088L,
                expectedSha256 = "17b46e94fb7bf5cce244356d3a45d4d2c99b22791d82d0a9d3bda937406da85b"
            ),
            ModelArtifact(
                fileName = "decoder.onnx",
                downloadUrl = "https://huggingface.co/boat1603/nllb-200-distilled-600M-mobile/resolve/main/decoder.onnx",
                expectedSizeBytes = 10_115_640L,
                expectedSha256 = "2ff9baa71ae0ff15f848fc71e7e30c2753afffa4c1481cd42e6bca671f76d6bb",
                isPrimaryOnnx = true
            ),
            ModelArtifact(
                fileName = "decoder.bin",
                downloadUrl = "https://huggingface.co/boat1603/nllb-200-distilled-600M-mobile/resolve/main/decoder.bin",
                expectedSizeBytes = 208_437_248L,
                expectedSha256 = "a5a9a6cfcbb7bcccf09bef86ead95ba0e6e6bfb993b005631e4fc57b72e6f053"
            ),
            ModelArtifact(
                fileName = "shared.bin",
                downloadUrl = "https://huggingface.co/boat1603/nllb-200-distilled-600M-mobile/resolve/main/shared.bin",
                expectedSizeBytes = 262_354_944L,
                expectedSha256 = "db4bec614ad38a9aacbb3c5be9e7dffb55630050b9e3994025759c5668bfd60a"
            ),
            ModelArtifact(
                fileName = "tokenizer.json",
                downloadUrl = "https://huggingface.co/boat1603/nllb-200-distilled-600M-mobile/resolve/main/tokenizer.json",
                expectedSizeBytes = 17_331_224L,
                expectedSha256 = "8ac789ad7dabea44d41537822d48c516ba358374c51813e2cba78c006e150c94"
            )
        ),
        optimization = ModelOptimizationConfig(
            precision = "INT8",
            intraOpThreads = 4,
            interOpThreads = 1,
            optLevel = "ALL_OPT",
            executionMode = "SEQUENTIAL",
            memoryPatternOptimization = false,
            cpuArenaAllocator = false,
            setDenormalAsZero = true,
            inputResolutionPx = null,
            notesAr = "4 خيوط • ALL_OPT • بدون Memory Pattern لمنع تضخم الذاكرة مع الجمل المتغيرة",
            notesEn = "4 threads • ALL_OPT • MemPattern/Arena OFF for lean variable-length decoding"
        )
    ),
    INPAINTER(
        fileName = "lama_fp32.onnx",
        titleAr = "ماسح الرسم والخلفيات (LaMa Inpaint)",
        titleEn = "LaMa Inpainting Engine",
        descAr = "إصدار Big-LaMa الرسمي (Opset 17, 512×512) لمسح نظيف للنصوص فوق الشعر والانفجارات والـ SFX.",
        descEn = "Recommended Big-LaMa ONNX (Opset 17, 512×512) for clean artwork & SFX text removal.",
        formatTag = "ONNX FP32",
        estSizeMb = "198 MB",
        sourcePageUrl = "https://huggingface.co/Carve/LaMa-ONNX",
        artifacts = listOf(
            ModelArtifact(
                fileName = "lama_fp32.onnx",
                downloadUrl = "https://huggingface.co/Carve/LaMa-ONNX/resolve/main/lama_fp32.onnx",
                expectedSizeBytes = 208_044_816L,
                expectedSha256 = "1faef5301d78db7dda502fe59966957ec4b79dd64e16f03ed96913c7a4eb68d6",
                isPrimaryOnnx = true
            )
        ),
        optimization = ModelOptimizationConfig(
            precision = "FP32",
            intraOpThreads = 4,
            interOpThreads = 1,
            optLevel = "ALL_OPT",
            executionMode = "SEQUENTIAL",
            memoryPatternOptimization = true,
            cpuArenaAllocator = true,
            setDenormalAsZero = true,
            inputResolutionPx = 512,
            notesAr = "4 خيوط • ALL_OPT • 512×512 ثابت مع تفعيل Memory Pattern لسرعة مثلى",
            notesEn = "4 threads • ALL_OPT • fixed 512×512 with MemPattern ON for fast FFT convs"
        )
    );

    val totalDownloadBytes: Long
        get() = artifacts.sumOf { it.expectedSizeBytes }

    val primaryDownloadUrl: String
        get() = artifacts.first().downloadUrl
}

data class ModelSlotStatus(
    val slot: ModelSlot,
    val installed: Boolean,
    val loadedInRam: Boolean,
    val fileSizeMb: Double = 0.0,
    val sha256Short: String? = null,
    val integrityVerified: Boolean = false,
    val filePath: String? = null
)

/**
 * Manages real ONNX Runtime sessions with:
 * 1. **One-tap HTTPS Direct Download** from Hugging Face with live progress & cancel support.
 * 2. **Automatic SHA-256 + Byte-Size + ORT Smoke-Load Verification** after download.
 * 3. **Per-model optimized SessionOptions** balanced for mobile accuracy, speed, and RAM.
 * 4. **Strict Sequential / Lazy Loading** to prevent OOM on mid-range devices.
 */
class OnnxModelManager(private val context: Context) {

    val modelsDir: File = File(context.filesDir, "onnx_models").apply { mkdirs() }
    private val mutex = Mutex()
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeDownloads = ConcurrentHashMap<ModelSlot, Job>()
    private val activeConnections = ConcurrentHashMap<ModelSlot, HttpURLConnection>()

    private var env: OrtEnvironment? = null
    private var activeSlot: ModelSlot? = null
    private var activeSession: OrtSession? = null

    private val _statuses = MutableStateFlow(scanStatuses())
    val statuses: StateFlow<List<ModelSlotStatus>> = _statuses.asStateFlow()

    private val _downloadProgress = MutableStateFlow<Map<ModelSlot, DownloadProgress>>(emptyMap())
    val downloadProgress: StateFlow<Map<ModelSlot, DownloadProgress>> = _downloadProgress.asStateFlow()

    private fun slotDir(slot: ModelSlot): File =
        File(modelsDir, slot.name.lowercase()).apply { mkdirs() }

    private fun verifiedMarkerFile(slot: ModelSlot): File =
        File(slotDir(slot), ".verified_sha256")

    private fun resolvePrimaryFile(slot: ModelSlot): File? {
        val dirFile = File(slotDir(slot), slot.fileName)
        if (dirFile.exists() && dirFile.length() > 0L) return dirFile
        val legacyFile = File(modelsDir, slot.fileName)
        if (legacyFile.exists() && legacyFile.length() > 0L) return legacyFile
        return null
    }

    fun refresh() {
        _statuses.value = scanStatuses()
    }

    /** Update only the in-memory session flags; do not re-hash model packages. */
    private fun updateLoadedFlags() {
        _statuses.update { statuses ->
            statuses.map { status ->
                status.copy(loadedInRam = activeSlot == status.slot && activeSession != null)
            }
        }
    }

    private fun scanStatuses(): List<ModelSlotStatus> {
        return ModelSlot.entries.map { slot ->
            val dir = slotDir(slot)
            val marker = verifiedMarkerFile(slot)
            if (slot == ModelSlot.OCR) {
                val validArtifacts = slot.artifacts.all { art ->
                    val f = File(dir, art.fileName)
                    f.isFile && f.length() == art.expectedSizeBytes &&
                        runCatching { ModelDownloadValidator.computeFileSha256(f) == art.expectedSha256 }.getOrDefault(false)
                }
                val totalBytes = if (validArtifacts) slot.artifacts.sumOf { File(dir, it.fileName).length() } else 0L
                val storedSha = if (marker.isFile) runCatching { marker.readText().trim() }.getOrNull() else null
                return@map ModelSlotStatus(
                    slot = slot,
                    installed = validArtifacts,
                    loadedInRam = false,
                    fileSizeMb = totalBytes / (1024.0 * 1024.0),
                    sha256Short = storedSha?.take(12),
                    integrityVerified = validArtifacts,
                    filePath = if (validArtifacts) File(dir, slot.fileName).absolutePath else null
                )
            }
            val dirHasAll = slot.artifacts.all { art ->
                val f = File(dir, art.fileName)
                f.exists() && f.length() > 0L
            }
            val primary = resolvePrimaryFile(slot)

            if (dirHasAll) {
                val totalBytes = slot.artifacts.sumOf { File(dir, it.fileName).length() }
                val storedSha = if (marker.exists()) marker.readText().trim().takeIf { it.isNotEmpty() } else null
                val shaShort = storedSha?.take(12)
                ModelSlotStatus(
                    slot = slot,
                    installed = true,
                    loadedInRam = activeSlot == slot && activeSession != null,
                    fileSizeMb = totalBytes / (1024.0 * 1024.0),
                    sha256Short = shaShort,
                    integrityVerified = storedSha != null,
                    filePath = File(dir, slot.fileName).absolutePath
                )
            } else if (primary != null) {
                val storedSha = if (marker.exists()) marker.readText().trim().takeIf { it.isNotEmpty() } else null
                ModelSlotStatus(
                    slot = slot,
                    installed = true,
                    loadedInRam = activeSlot == slot && activeSession != null,
                    fileSizeMb = primary.length() / (1024.0 * 1024.0),
                    sha256Short = storedSha?.take(12) ?: runCatching {
                        ModelDownloadValidator.computeFileSha256(primary).take(12)
                    }.getOrNull(),
                    integrityVerified = storedSha != null,
                    filePath = primary.absolutePath
                )
            } else {
                ModelSlotStatus(slot = slot, installed = false, loadedInRam = false)
            }
        }
    }

    /**
     * Starts a one-tap download for [slot] with live progress reporting, cancellation support,
     * and automatic SHA-256 + byte-size + ORT smoke-load verification.
     */
    fun startDownload(
        slot: ModelSlot,
        onComplete: ((Result<ModelSlotStatus>) -> Unit)? = null
    ) {
        if (activeDownloads[slot]?.isActive == true) return
        val job = downloadScope.launch {
            val result = downloadAndInstall(slot)
            activeDownloads.remove(slot)
            activeConnections.remove(slot)
            onComplete?.invoke(result)
        }
        activeDownloads[slot] = job
    }

    /**
     * Cancels an in-flight download for [slot], closes the HTTP connection, and removes partial `.tmp` files.
     */
    fun cancelDownload(slot: ModelSlot) {
        activeConnections.remove(slot)?.let { conn ->
            runCatching { conn.disconnect() }
        }
        activeDownloads.remove(slot)?.cancel()
        cleanupTempFiles(slot)
        _downloadProgress.update {
            it + (slot to DownloadProgress(phase = DownloadPhase.CANCELLED))
        }
    }

    private suspend fun downloadAndInstall(slot: ModelSlot): Result<ModelSlotStatus> =
        withContext(Dispatchers.IO) {
            val dir = slotDir(slot)
            val totalExpectedBytes = slot.totalDownloadBytes
            val totalFiles = slot.artifacts.size
            val tempFiles = mutableListOf<Pair<ModelArtifact, File>>()

            try {
                // Release active session if replacing the same slot
                mutex.withLock {
                    if (activeSlot == slot) releaseActiveSessionLocked()
                }

                var completedBytes = 0L
                slot.artifacts.forEachIndexed { idx, artifact ->
                    currentCoroutineContext().ensureActive()
                    require(ModelDownloadValidator.isAllowedDownloadUrl(artifact.downloadUrl)) {
                        "Invalid download URL: ${artifact.downloadUrl}"
                    }

                    val tmpFile = File(dir, "${artifact.fileName}.tmp")
                    if (tmpFile.exists()) tmpFile.delete()
                    tempFiles.add(artifact to tmpFile)

                    _downloadProgress.update {
                        it + (slot to ModelDownloadValidator.computeCombinedProgress(
                            completedFilesBytes = completedBytes,
                            currentFileDownloaded = 0L,
                            totalExpectedBytes = totalExpectedBytes,
                            currentFileIndex = idx + 1,
                            totalFiles = totalFiles,
                            currentFileName = artifact.fileName,
                            phase = DownloadPhase.DOWNLOADING
                        ))
                    }

                    val downloadedBytes = streamWithRedirects(
                        slot = slot,
                        urlString = artifact.downloadUrl,
                        destination = tmpFile
                    ) { fileBytes ->
                        _downloadProgress.update {
                            it + (slot to ModelDownloadValidator.computeCombinedProgress(
                                completedFilesBytes = completedBytes,
                                currentFileDownloaded = fileBytes,
                                totalExpectedBytes = totalExpectedBytes,
                                currentFileIndex = idx + 1,
                                totalFiles = totalFiles,
                                currentFileName = artifact.fileName,
                                phase = DownloadPhase.DOWNLOADING
                            ))
                        }
                    }

                    completedBytes += downloadedBytes
                }

                // Phase: Verify full byte-size and SHA-256 checksum for every downloaded artifact
                var primarySha256: String? = null
                tempFiles.forEachIndexed { idx, (artifact, tmpFile) ->
                    currentCoroutineContext().ensureActive()
                    _downloadProgress.update {
                        it + (slot to DownloadProgress(
                            phase = DownloadPhase.VERIFYING,
                            bytesDownloaded = totalExpectedBytes,
                            totalBytes = totalExpectedBytes,
                            currentFileIndex = idx + 1,
                            totalFiles = totalFiles,
                            currentFileName = artifact.fileName
                        ))
                    }
                    val check = ModelDownloadValidator.verifyArtifactFile(
                        file = tmpFile,
                        expectedSizeBytes = artifact.expectedSizeBytes,
                        expectedSha256 = artifact.expectedSha256
                    )
                    if (!check.valid) {
                        error(check.reason ?: "Integrity check failed for ${artifact.fileName}")
                    }
                    if (primarySha256 == null && artifact.isPrimaryOnnx) {
                        primarySha256 = check.actualSha256
                    }
                }

                // Phase: Install atomically into slot directory
                _downloadProgress.update {
                    it + (slot to DownloadProgress(
                        phase = DownloadPhase.INSTALLING,
                        bytesDownloaded = totalExpectedBytes,
                        totalBytes = totalExpectedBytes,
                        currentFileIndex = totalFiles,
                        totalFiles = totalFiles,
                        currentFileName = slot.fileName
                    ))
                }

                for ((artifact, tmpFile) in tempFiles) {
                    val target = File(dir, artifact.fileName)
                    if (target.exists()) target.delete()
                    if (!tmpFile.renameTo(target)) {
                        tmpFile.copyTo(target, overwrite = true)
                        tmpFile.delete()
                    }
                }

                // Smoke-verify primary ONNX graph(s) with tuned SessionOptions (falls back to BASIC_OPT if needed)
                // (External .bin files must already be in place before createSession runs.)
                val ortEnv = getOrCreateEnv()
                slot.artifacts.filter { it.isPrimaryOnnx }.forEach { art ->
                    currentCoroutineContext().ensureActive()
                    val installedFile = File(dir, art.fileName)
                    createSessionSafely(ortEnv, installedFile, slot).use { /* smoke verify */ }
                }

                // Remove any legacy single-file copy or obsolete artifacts (e.g., old broken *_fp16.onnx files)
                val legacy = File(modelsDir, slot.fileName)
                if (legacy.exists() && legacy.parentFile == modelsDir) legacy.delete()
                val validNames = slot.artifacts.map { it.fileName }.toSet() + ".verified_sha256"
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && f.name !in validNames) {
                        runCatching { f.delete() }
                    }
                }

                // Record verified SHA-256 marker
                verifiedMarkerFile(slot).writeText(primarySha256.orEmpty())
                refresh()

                val status = _statuses.value.first { it.slot == slot }
                _downloadProgress.update {
                    it + (slot to DownloadProgress(
                        phase = DownloadPhase.COMPLETED,
                        bytesDownloaded = totalExpectedBytes,
                        totalBytes = totalExpectedBytes,
                        currentFileIndex = totalFiles,
                        totalFiles = totalFiles,
                        currentFileName = slot.fileName
                    ))
                }
                Result.success(status)
            } catch (ce: CancellationException) {
                cleanupTempFiles(slot)
                _downloadProgress.update {
                    it + (slot to DownloadProgress(phase = DownloadPhase.CANCELLED))
                }
                throw ce
            } catch (t: Throwable) {
                cleanupTempFiles(slot)
                // Clean partially installed files if smoke-verify failed
                if (!verifiedMarkerFile(slot).exists()) {
                    slot.artifacts.forEach { File(dir, it.fileName).delete() }
                }
                refresh()
                _downloadProgress.update {
                    it + (slot to DownloadProgress(
                        phase = DownloadPhase.ERROR,
                        errorMessage = t.localizedMessage ?: t.javaClass.simpleName
                    ))
                }
                Result.failure(t)
            }
        }

    private suspend fun streamWithRedirects(
        slot: ModelSlot,
        urlString: String,
        destination: File,
        onBytesRead: (Long) -> Unit
    ): Long {
        var currentUrl = urlString
        var redirects = 0
        var connection: HttpURLConnection? = null

        while (redirects < 6) {
            currentCoroutineContext().ensureActive()
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "MangaLens-Android/1.1")
                setRequestProperty("Accept", "*/*")
            }
            activeConnections[slot] = conn
            connection = conn
            conn.connect()

            val code = conn.responseCode
            if (code in 301..308 && code != 304) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) error("Redirect without Location header (HTTP $code)")
                currentUrl = URL(URL(currentUrl), location).toString()
                redirects++
                continue
            }
            if (code !in 200..299) {
                val msg = "HTTP $code while downloading ${destination.name.removeSuffix(".tmp")}"
                conn.disconnect()
                error(msg)
            }
            break
        }

        val activeConn = connection ?: error("Unable to open connection")
        if (redirects >= 6) {
            activeConn.disconnect()
            error("Too many HTTP redirects")
        }

        return try {
            var totalRead = 0L
            var lastEmitBytes = 0L
            var lastEmitMs = System.currentTimeMillis()
            val buffer = ByteArray(64 * 1024)

            activeConn.inputStream.use { input ->
                FileOutputStream(destination).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n == -1) break
                        output.write(buffer, 0, n)
                        totalRead += n
                        val now = System.currentTimeMillis()
                        if (totalRead - lastEmitBytes >= 256 * 1024 || now - lastEmitMs >= 100L) {
                            onBytesRead(totalRead)
                            lastEmitBytes = totalRead
                            lastEmitMs = now
                        }
                    }
                    output.flush()
                }
            }
            onBytesRead(totalRead)
            totalRead
        } finally {
            activeConnections.remove(slot)
            runCatching { activeConn.disconnect() }
        }
    }

    private fun cleanupTempFiles(slot: ModelSlot) {
        val dir = slotDir(slot)
        dir.listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach { runCatching { it.delete() } }
        File(modelsDir, "${slot.fileName}.tmp").let { if (it.exists()) it.delete() }
    }

    /**
     * Manual fallback: imports a user-selected `.onnx` model file from SAF into private app storage,
     * computes full SHA-256, and validates it with ONNX Runtime.
     */
    suspend fun importModel(slot: ModelSlot, uri: Uri): Result<ModelSlotStatus> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = slotDir(slot)
                val target = File(dir, slot.fileName)
                val temp = File(dir, "${slot.fileName}.tmp")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(temp).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                } ?: error("Unable to read selected file")

                if (temp.length() < 1024L) {
                    temp.delete()
                    error("File is too small to be a valid ONNX model")
                }

                val sha256 = ModelDownloadValidator.computeFileSha256(temp)

                // Smoke verify with tuned SessionOptions (falls back to BASIC_OPT if needed)
                val ortEnv = getOrCreateEnv()
                createSessionSafely(ortEnv, temp, slot).use { /* smoke verify */ }

                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                verifiedMarkerFile(slot).writeText(sha256)
                refresh()
                _statuses.value.first { it.slot == slot }
            }
        }

    suspend fun removeModel(slot: ModelSlot) = withContext(Dispatchers.IO) {
        cancelDownload(slot)
        mutex.withLock {
            if (activeSlot == slot) releaseActiveSessionLocked()
            File(modelsDir, slot.fileName).delete()
            slotDir(slot).deleteRecursively()
            _downloadProgress.update { it - slot }
            refresh()
        }
    }

    /**
     * Builds tuned [OrtSession.SessionOptions] using [ModelSlot.optimization] for optimal
     * accuracy/speed/memory balance on Android ARM64/x86_64 CPUs.
     */
    private fun buildSessionOptions(
        slot: ModelSlot,
        overrideOptLevel: String? = null
    ): OrtSession.SessionOptions {
        val opt = slot.optimization
        val optLevelStr = overrideOptLevel ?: opt.optLevel
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        return OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(opt.intraOpThreads.coerceIn(1, cpuCores))
            setInterOpNumThreads(opt.interOpThreads.coerceIn(1, 2))
            setExecutionMode(
                if (opt.executionMode == "PARALLEL") {
                    OrtSession.SessionOptions.ExecutionMode.PARALLEL
                } else {
                    OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL
                }
            )
            setOptimizationLevel(
                when (optLevelStr) {
                    "EXTENDED_OPT" -> OrtSession.SessionOptions.OptLevel.EXTENDED_OPT
                    "BASIC_OPT" -> OrtSession.SessionOptions.OptLevel.BASIC_OPT
                    else -> OrtSession.SessionOptions.OptLevel.ALL_OPT
                }
            )
            setMemoryPatternOptimization(opt.memoryPatternOptimization)
            setCPUArenaAllocator(opt.cpuArenaAllocator)
            if (opt.setDenormalAsZero) {
                runCatching { addConfigEntry("session.set_denormal_as_zero", "1") }
            }
        }
    }

    private fun createSessionSafely(
        ortEnv: OrtEnvironment,
        file: File,
        slot: ModelSlot
    ): OrtSession {
        return try {
            buildSessionOptions(slot).use { opts ->
                ortEnv.createSession(file.absolutePath, opts)
            }
        } catch (primaryError: Throwable) {
            if (slot.optimization.optLevel != "BASIC_OPT") {
                buildSessionOptions(slot, overrideOptLevel = "BASIC_OPT").use { fallbackOpts ->
                    ortEnv.createSession(file.absolutePath, fallbackOpts)
                }
            } else {
                throw primaryError
            }
        }
    }

    /**
     * Loads the requested model slot while **unloading any previously loaded slot**
     * (strict Sequential Loading memory budget strategy).
     */
    suspend fun acquireSession(slot: ModelSlot): OrtSession? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = resolvePrimaryFile(slot) ?: return@withLock null
            if (activeSlot == slot && activeSession != null) return@withLock activeSession

            releaseActiveSessionLocked()
            runCatching {
                val ortEnv = getOrCreateEnv()
                val session = createSessionSafely(ortEnv, file, slot)
                activeSlot = slot
                activeSession = session
                updateLoadedFlags()
                session
            }.getOrNull()
        }
    }

    /** Runs an OCR operation with both verified package graphs held for the whole operation. */
    suspend fun <T> withOcrModels(block: suspend (OrtEnvironment, OrtSession, OrtSession, File) -> T): T =
        withContext(Dispatchers.IO) {
            mutex.lock()
            try {
                val dir = slotDir(ModelSlot.OCR)
                val encoderFile = File(dir, "encoder_model.onnx")
                val decoderFile = File(dir, "decoder_model.onnx")
                val vocabFile = File(dir, "vocab.txt")
                for (artifact in ModelSlot.OCR.artifacts) {
                    val file = File(dir, artifact.fileName)
                    check(file.isFile && file.length() == artifact.expectedSizeBytes) { "OCR artifact missing or wrong size: ${artifact.fileName}" }
                    check(ModelDownloadValidator.computeFileSha256(file) == artifact.expectedSha256) { "OCR artifact SHA-256 mismatch: ${artifact.fileName}" }
                }
                releaseActiveSessionLocked()
                val ortEnv = getOrCreateEnv()
                val encoder = createSessionSafely(ortEnv, encoderFile, ModelSlot.OCR)
                try {
                    val decoder = createSessionSafely(ortEnv, decoderFile, ModelSlot.OCR)
                    try {
                        block(ortEnv, encoder, decoder, vocabFile)
                    } finally {
                        decoder.close()
                    }
                } finally {
                    encoder.close()
                    updateLoadedFlags()
                }
            } finally {
                mutex.unlock()
            }
        }

    /**
     * Releases the currently loaded session. Safe to call from any thread, including
     * non-suspend callbacks (e.g. [android.app.Application.onTrimMemory]); it acquires the
     * same [mutex] used by [acquireSession]/[withOcrModels] so it cannot race with them.
     */
    fun releaseActiveSession() {
        runBlocking {
            mutex.withLock {
                releaseActiveSessionLocked()
            }
        }
    }

    private fun releaseActiveSessionLocked() {
        runCatching {
            activeSession?.close()
        }
        activeSession = null
        activeSlot = null
        updateLoadedFlags()
    }

    fun closeAll() {
        ModelSlot.entries.forEach { cancelDownload(it) }
        releaseActiveSessionLocked()
        runCatching { env?.close() }
        env = null
    }

    private fun getOrCreateEnv(): OrtEnvironment {
        val current = env
        if (current != null) return current
        return OrtEnvironment.getEnvironment().also { env = it }
    }
}
