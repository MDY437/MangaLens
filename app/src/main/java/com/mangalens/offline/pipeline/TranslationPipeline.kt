package com.mangalens.offline.pipeline

import android.graphics.Bitmap
import com.mangalens.offline.core.layout.PerBlockLangId
import com.mangalens.offline.core.layout.VerticalColumnGrouper
import com.mangalens.offline.core.model.BubbleLayer
import com.mangalens.offline.core.model.GlossaryEntry
import com.mangalens.offline.core.model.PipelineStage
import com.mangalens.offline.core.model.ProjectLayerJson
import com.mangalens.offline.core.model.TargetLanguage
import com.mangalens.offline.core.text.EmojiTokenProtector
import com.mangalens.offline.core.text.OfflineTranslator
import com.mangalens.offline.data.AppSettings
import com.mangalens.offline.data.MemoryBudgetManager
import com.mangalens.offline.data.ProjectRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.UUID

data class PipelineResult(
    val project: ProjectLayerJson,
    val originalBitmap: Bitmap,
    val inpaintedBitmap: Bitmap,
    val renderedBitmap: Bitmap
)

/**
 * Orchestrates the complete 6-stage Zero-Error Offline Translation Pipeline:
 * Stage 1: Pre-Processing, Denoise, Orientation Hint & pHash Cache Lookup
 * Stage 2: Dual-Track Detection & Layout (Bubbles + Vertical CJK Columns + Emoji Isolation)
 * Stage 3: Offline OCR & Vertical Column Merging (with ONNX sequential load slot)
 * Stage 4: Offline Translation + Emoji Token Protection + Fixed Glossary Lock
 * Stage 5: Style Extraction (Median RGB, Stroke, Shadow) & Dilated-Mask Inpainting
 * Stage 6: Adaptive RTL/LTR Typesetting & 4-Layer Compositing
 */
class TranslationPipeline(
    private val projectRepository: ProjectRepository,
    private val modelManager: OnnxModelManager,
    private val memoryManager: MemoryBudgetManager
) {

    suspend fun process(
        sourceBitmap: Bitmap,
        title: String,
        sourcePath: String,
        settings: AppSettings,
        glossary: List<GlossaryEntry>,
        hintLayers: List<BubbleLayer>? = null,
        showDebugOverlays: Boolean = false,
        forceBypassCache: Boolean = false,
        onProgress: (PipelineStage, Float) -> Unit = { _, _ -> }
    ): PipelineResult = withContext(Dispatchers.Default) {
        val startMs = System.currentTimeMillis()
        var peakHeapMb = memoryManager.snapshot().usedHeapMb

        fun trackPeak() {
            val now = memoryManager.snapshot().usedHeapMb
            if (now > peakHeapMb) peakHeapMb = now
        }

        // Stage 1: Pre-Processing & pHash
        onProgress(PipelineStage.PRE_PROCESSING, 0.12f)
        currentCoroutineContext().ensureActive()
        val rawBuffer = PixelBuffer.fromBitmap(sourceBitmap)
        val pre = ImageProcessor.run(rawBuffer, enableDenoise = settings.enableDenoise)
        trackPeak()

        // Check persistent pHash local cache for instant panel restoration
        if (settings.enablePHashCache && !forceBypassCache) {
            val cached = projectRepository.findCachedByPHash(pre.pHashHex, maxHamming = 4)
            if (cached != null && cached.targetLanguage == settings.targetLanguage && cached.layers.isNotEmpty()) {
                val baseBuf = pre.buffer.cloneBuffer()
                StyleAndInpainter.inpaintAll(baseBuf, cached.layers)
                val inpaintedBmp = baseBuf.toBitmap()
                val (rendered, finalLayers) = LayerCompositor.compose(
                    inpaintedBase = inpaintedBmp,
                    layers = cached.layers,
                    allowSmartExpand = settings.enableSmartBubbleExpand,
                    showDebugOverlays = showDebugOverlays
                )
                val elapsed = System.currentTimeMillis() - startMs
                onProgress(PipelineStage.DONE, 1.0f)
                return@withContext PipelineResult(
                    project = cached.copy(
                        projectId = UUID.randomUUID().toString(),
                        title = title,
                        cacheHit = true,
                        processingTimeMs = elapsed,
                        peakHeapMb = peakHeapMb,
                        layers = finalLayers
                    ),
                    originalBitmap = sourceBitmap,
                    inpaintedBitmap = inpaintedBmp,
                    renderedBitmap = rendered
                )
            }
        }

        // Stage 2: Dual-Track Detection & Layout
        onProgress(PipelineStage.DETECTION, 0.28f)
        currentCoroutineContext().ensureActive()
        memoryManager.releasePressureIfNeeded { modelManager.releaseActiveSession() }
        val detectedLayers = DualTrackDetector.detectBubblesAndText(
            buf = pre.buffer,
            targetLanguage = settings.targetLanguage,
            hintLayers = hintLayers
        )
        trackPeak()

        // Stage 3: Offline OCR & Column Merge + Emoji Isolation
        onProgress(PipelineStage.OCR, 0.45f)
        currentCoroutineContext().ensureActive()
        // Sequentially acquire ONNX OCR session if installed (automatically unloads previous slot)
        val ocrInstalled = modelManager.statuses.value.any { it.slot == ModelSlot.OCR && it.installed }
        if (ocrInstalled) {
            modelManager.acquireSession(ModelSlot.OCR)
        }
        val ocrLayers = detectedLayers.map { layer ->
            val merged = if (layer.originalText.isNotBlank()) {
                layer.originalText
            } else {
                val colText = VerticalColumnGrouper.mergeColumnsToSentence(layer.columns, layer.detectedSourceLang)
                colText.ifBlank { "[نص مكتشف - اضغط للتعديل]" }
            }
            val blockLang = PerBlockLangId.detect(merged)
            val protected = EmojiTokenProtector.protect(
                text = merged,
                bubbleRect = layer.bubbleRect,
                idPrefix = "${layer.id}_emo"
            )
            layer.copy(
                originalText = merged,
                protectedText = protected.textWithTokens,
                emojis = protected.emojiLayers,
                detectedSourceLang = blockLang
            )
        }
        if (ocrInstalled) modelManager.releaseActiveSession()
        trackPeak()

        // Stage 4: Offline Translation + Glossary + Emoji Restoration
        onProgress(PipelineStage.TRANSLATION, 0.62f)
        currentCoroutineContext().ensureActive()
        val translatedLayers = ocrLayers.map { layer ->
            val tx = OfflineTranslator.translate(
                sourceText = layer.originalText,
                sourceLang = layer.detectedSourceLang,
                targetLang = settings.targetLanguage,
                glossary = glossary,
                enableArabicDiacritics = settings.enableArabicDiacritics
            )
            layer.copy(
                protectedText = tx.protectedText,
                translatedText = tx.finalText,
                finalText = tx.finalText,
                targetLanguage = settings.targetLanguage
            )
        }
        trackPeak()

        // Stage 5: Style Extraction & Clean Dilated-Mask Inpainting
        onProgress(PipelineStage.INPAINTING, 0.80f)
        currentCoroutineContext().ensureActive()
        val styledLayers = translatedLayers.map { layer ->
            val style = StyleAndInpainter.extractStyle(
                buf = pre.buffer,
                layer = layer,
                enableAutoStroke = settings.enableAutoStrokeContrast
            )
            layer.copy(style = style, emotionTone = style.emotionTone)
        }
        val inpaintBuffer = pre.buffer.cloneBuffer()
        StyleAndInpainter.inpaintAll(inpaintBuffer, styledLayers)
        val inpaintedBmp = inpaintBuffer.toBitmap()
        trackPeak()

        // Stage 6: Adaptive RTL/LTR Typesetting & 4-Layer Compositing
        onProgress(PipelineStage.TYPESETTING, 0.94f)
        currentCoroutineContext().ensureActive()
        val (renderedBmp, finalLayers) = LayerCompositor.compose(
            inpaintedBase = inpaintedBmp,
            layers = styledLayers,
            allowSmartExpand = settings.enableSmartBubbleExpand,
            showDebugOverlays = showDebugOverlays
        )
        trackPeak()

        val project = ProjectLayerJson(
            projectId = UUID.randomUUID().toString(),
            title = title,
            sourcePath = sourcePath,
            pHashHex = pre.pHashHex,
            width = sourceBitmap.width,
            height = sourceBitmap.height,
            globalOrientation = pre.globalOrientationHint,
            targetLanguage = settings.targetLanguage,
            cacheHit = false,
            processingTimeMs = System.currentTimeMillis() - startMs,
            peakHeapMb = peakHeapMb,
            layers = finalLayers
        )

        onProgress(PipelineStage.DONE, 1.0f)
        PipelineResult(
            project = project,
            originalBitmap = sourceBitmap,
            inpaintedBitmap = inpaintedBmp,
            renderedBitmap = renderedBmp
        )
    }

    /**
     * Re-renders edited layers (word tweaks, font size, colors, stroke, visibility)
     * **instantly without re-running OCR or translation**.
     */
    suspend fun rerenderFromLayers(
        inpaintedBitmap: Bitmap,
        layers: List<BubbleLayer>,
        allowSmartExpand: Boolean,
        showDebugOverlays: Boolean
    ): Pair<Bitmap, List<BubbleLayer>> = withContext(Dispatchers.Default) {
        LayerCompositor.compose(
            inpaintedBase = inpaintedBitmap,
            layers = layers,
            allowSmartExpand = allowSmartExpand,
            showDebugOverlays = showDebugOverlays
        )
    }
}
