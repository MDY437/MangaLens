package com.mangalens.offline.pipeline

import android.graphics.Bitmap
import com.mangalens.offline.core.layout.BubbleFilterAndMerger
import com.mangalens.offline.core.layout.PerBlockLangId
import com.mangalens.offline.core.model.BubbleLayer
import com.mangalens.offline.core.model.GlossaryEntry
import com.mangalens.offline.core.model.LayerStatus
import com.mangalens.offline.core.model.PipelineStage
import com.mangalens.offline.core.model.ProjectLayerJson
import com.mangalens.offline.core.model.TargetLanguage
import com.mangalens.offline.core.text.EmojiTokenProtector
import com.mangalens.offline.core.text.OfflineTranslator
import com.mangalens.offline.data.AppSettings
import com.mangalens.offline.data.MemoryBudgetManager
import com.mangalens.offline.data.ProjectRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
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
 * Stage 3: Offline OCR & Vertical Column Merging (marks failed/empty regions cleanlyâ€”no placeholders!)
 * Stage 4: Offline Translation + Emoji Token Protection + Fixed Glossary Lock
 * Stage 5: Style Extraction (Median RGB, Stroke, Shadow) & Dilated-Mask Inpainting
 * Stage 6: Adaptive RTL/LTR Typesetting & 4-Layer Compositing (with pre-display quality gates)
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

        // Check persistent pHash local cache for instant panel restoration (ignore legacy placeholder entries)
        if (settings.enablePHashCache && !forceBypassCache) {
            val cached = projectRepository.findCachedByPHash(pre.pHashHex, maxHamming = 4)
            if (cached != null &&
                cached.targetLanguage == settings.targetLanguage &&
                cached.layers.isNotEmpty() &&
                !BubbleFilterAndMerger.containsLegacyPlaceholder(cached.layers)
            ) {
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

        // Stage 2: Dual-Track Detection & Layout (includes geometry filter + sub-box merge)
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
        // Never fabricate placeholder text if OCR fails or yields an empty result.
        onProgress(PipelineStage.OCR, 0.45f)
        currentCoroutineContext().ensureActive()
        val ocrInstalled = modelManager.statuses.value.any { it.slot == ModelSlot.OCR && it.installed }
        suspend fun runOcr(env: ai.onnxruntime.OrtEnvironment, encoder: ai.onnxruntime.OrtSession, decoder: ai.onnxruntime.OrtSession, vocab: java.io.File): List<BubbleLayer> =
            detectedLayers.map { layer ->
                currentCoroutineContext().ensureActive()
                val provided = layer.originalText.trim().takeIf { it.isNotBlank() && !BubbleFilterAndMerger.isLegacyPlaceholder(it) }
                val text = provided ?: try {
                    MangaOcr.recognize(sourceBitmap, layer.textBoundsRect, env, encoder, decoder, vocab).trim()
                } catch (ce: CancellationException) { throw ce } catch (_: Throwable) { "" }
                if (text.isBlank() || BubbleFilterAndMerger.isLegacyPlaceholder(text)) {
                    layer.copy(originalText = "", protectedText = "", translatedText = "", finalText = "", hidden = true,
                        status = LayerStatus.FAILED_OCR, errorReason = "MangaOCR could not recognize text in this region")
                } else {
                    val protected = EmojiTokenProtector.protect(text, layer.bubbleRect, "${layer.id}_emo")
                    layer.copy(originalText = text, protectedText = protected.textWithTokens, emojis = protected.emojiLayers,
                        detectedSourceLang = PerBlockLangId.detect(text), status = LayerStatus.OK, errorReason = null)
                }
            }
        val ocrLayers = if (detectedLayers.all { it.originalText.isNotBlank() && !BubbleFilterAndMerger.isLegacyPlaceholder(it.originalText) }) {
            detectedLayers.map { it.copy(detectedSourceLang = PerBlockLangId.detect(it.originalText)) }
        } else if (ocrInstalled) {
            try { modelManager.withOcrModels { env, encoder, decoder, vocab -> runOcr(env, encoder, decoder, vocab) } }
            catch (ce: CancellationException) { throw ce }
            catch (_: Throwable) {
                detectedLayers.map { layer -> if (layer.originalText.isNotBlank() && !BubbleFilterAndMerger.isLegacyPlaceholder(layer.originalText)) layer else layer.copy(originalText = "", hidden = true,
                    status = LayerStatus.FAILED_OCR, errorReason = "MangaOCR package failed validation or could not load") }
            }
        } else {
            detectedLayers.map { layer -> if (layer.originalText.isNotBlank() && !BubbleFilterAndMerger.isLegacyPlaceholder(layer.originalText)) layer else layer.copy(originalText = "", hidden = true,
                status = LayerStatus.FAILED_OCR, errorReason = "MangaOCR model is not installed or its package is invalid") }
        }
        trackPeak()

        // Stage 4: Offline Translation + Glossary + Emoji Restoration
        onProgress(PipelineStage.TRANSLATION, 0.62f)
        currentCoroutineContext().ensureActive()
        val translatedLayers = ocrLayers.map { layer ->
            if (layer.isFailed || layer.originalText.isBlank()) {
                layer
            } else {
                runCatching {
                    OfflineTranslator.translate(
                        sourceText = layer.originalText,
                        sourceLang = layer.detectedSourceLang,
                        targetLang = settings.targetLanguage,
                        glossary = glossary,
                        enableArabicDiacritics = settings.enableArabicDiacritics
                    )
                }.fold(
                    onSuccess = { tx ->
                        val cleaned = tx.finalText.trim()
                        if (cleaned.isBlank() || BubbleFilterAndMerger.isLegacyPlaceholder(cleaned)) {
                            layer.copy(
                                translatedText = "",
                                finalText = "",
                                hidden = true,
                                status = LayerStatus.FAILED_TRANSLATION,
                                errorReason = if (settings.uiArabic) "Ø§Ù„ØªØ±Ø¬Ù…Ø© ÙØ§Ø±ØºØ©" else "Empty translation"
                            )
                        } else {
                            layer.copy(
                                protectedText = tx.protectedText,
                                translatedText = cleaned,
                                finalText = cleaned,
                                targetLanguage = settings.targetLanguage,
                                status = LayerStatus.OK,
                                errorReason = null
                            )
                        }
                    },
                    onFailure = { err ->
                        layer.copy(
                            translatedText = "",
                            finalText = "",
                            hidden = true,
                            status = LayerStatus.FAILED_TRANSLATION,
                            errorReason = err.localizedMessage ?: "Translation failed"
                        )
                    }
                )
            }
        }
        trackPeak()

        // Stage 5: Style Extraction & Clean Dilated-Mask Inpainting
        // Only valid, displayable layers are inpainted so artwork is never erased under failed boxes.
        onProgress(PipelineStage.INPAINTING, 0.80f)
        currentCoroutineContext().ensureActive()
        val styledLayers = translatedLayers.map { layer ->
            if (layer.isFailed) {
                layer
            } else {
                val style = StyleAndInpainter.extractStyle(
                    buf = pre.buffer,
                    layer = layer,
                    enableAutoStroke = settings.enableAutoStrokeContrast
                )
                layer.copy(style = style, emotionTone = style.emotionTone)
            }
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
     * Retries OCR column merge, translation, and style extraction for a single failed layer.
     */
    suspend fun retryLayer(
        originalBitmap: Bitmap,
        layer: BubbleLayer,
        settings: AppSettings,
        glossary: List<GlossaryEntry>
    ): BubbleLayer = withContext(Dispatchers.Default) {
        val suppliedText = layer.originalText.trim().takeIf { it.isNotBlank() && !BubbleFilterAndMerger.isLegacyPlaceholder(it) }
        val rawMerged = suppliedText ?: try {
            modelManager.withOcrModels { env, encoder, decoder, vocab ->
                MangaOcr.recognize(originalBitmap, layer.textBoundsRect, env, encoder, decoder, vocab)
            }.trim()
        } catch (ce: CancellationException) { throw ce } catch (_: Throwable) { "" }

        if (rawMerged.isBlank() || BubbleFilterAndMerger.isLegacyPlaceholder(rawMerged)) {
            val ocrInstalled = modelManager.statuses.value.any { it.slot == ModelSlot.OCR && it.installed }
            return@withContext layer.copy(
                originalText = "",
                translatedText = "",
                finalText = "",
                hidden = true,
                status = LayerStatus.FAILED_OCR,
                errorReason = if (!ocrInstalled) {
                    if (settings.uiArabic) "Ù†Ù…ÙˆØ°Ø¬ MangaOCR ØºÙŠØ± Ù…Ø«Ø¨Ù‘Øª â€” Ù†Ø²Ù‘Ù„Ù‡ Ù…Ù† Ù‚Ø³Ù… Ø§Ù„Ù†Ù…Ø§Ø°Ø¬ Ø£Ùˆ Ø§ÙƒØªØ¨ Ø§Ù„Ù†Øµ ÙŠØ¯ÙˆÙŠØ§Ù‹"
                    else "MangaOCR model not installed â€” download it in Models or enter text manually"
                } else {
                    if (settings.uiArabic) "Ù„Ø§ ÙŠÙˆØ¬Ø¯ Ù†Øµ Ù…Ø³ØªØ®Ø±Ø¬ Ù„Ù‡Ø°Ø§ Ø§Ù„ØµÙ†Ø¯ÙˆÙ‚ â€” ÙŠÙ…ÙƒÙ†Ùƒ Ø§Ù„ØªØ¹Ø¯ÙŠÙ„ ÙŠØ¯ÙˆÙŠØ§Ù‹"
                    else "No text extracted for this region â€” you can enter text manually"
                }
            )
        }

        val blockLang = PerBlockLangId.detect(rawMerged)
        val protected = EmojiTokenProtector.protect(
            text = rawMerged,
            bubbleRect = layer.bubbleRect,
            idPrefix = "${layer.id}_emo"
        )
        val tx = runCatching {
            OfflineTranslator.translate(
                sourceText = rawMerged,
                sourceLang = blockLang,
                targetLang = settings.targetLanguage,
                glossary = glossary,
                enableArabicDiacritics = settings.enableArabicDiacritics
            )
        }.getOrNull()

        val cleaned = tx?.finalText?.trim().orEmpty()
        if (cleaned.isBlank() || BubbleFilterAndMerger.isLegacyPlaceholder(cleaned)) {
            return@withContext layer.copy(
                originalText = rawMerged,
                protectedText = protected.textWithTokens,
                emojis = protected.emojiLayers,
                detectedSourceLang = blockLang,
                translatedText = "",
                finalText = "",
                hidden = true,
                status = LayerStatus.FAILED_TRANSLATION,
                errorReason = if (settings.uiArabic) "ÙØ´Ù„Øª Ø¥Ø¹Ø§Ø¯Ø© Ø§Ù„ØªØ±Ø¬Ù…Ø©" else "Retry translation failed"
            )
        }

        val preBuf = PixelBuffer.fromBitmap(originalBitmap)
        val refreshed = layer.copy(
            originalText = rawMerged,
            protectedText = tx?.protectedText ?: protected.textWithTokens,
            emojis = protected.emojiLayers,
            detectedSourceLang = blockLang,
            translatedText = cleaned,
            finalText = cleaned,
            targetLanguage = settings.targetLanguage,
            hidden = false,
            status = LayerStatus.OK,
            errorReason = null
        )
        val style = StyleAndInpainter.extractStyle(
            buf = preBuf,
            layer = refreshed,
            enableAutoStroke = settings.enableAutoStrokeContrast
        )
        refreshed.copy(style = style, emotionTone = style.emotionTone)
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
