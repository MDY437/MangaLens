package com.mangalens.offline.core.layout

import com.mangalens.offline.core.model.BubbleLayer
import com.mangalens.offline.core.model.LayerStatus
import com.mangalens.offline.core.model.PointF2
import com.mangalens.offline.core.model.RectF2
import com.mangalens.offline.core.model.SourceLanguage
import com.mangalens.offline.core.model.TextOrientation
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin pre-display validation, legacy placeholder sanitization, and
 * nearby sub-box merging for detected speech bubbles and free-text regions.
 */
object BubbleFilterAndMerger {

    const val LEGACY_PLACEHOLDER_TEXT = "[نص مكتشف - اضغط للتعديل]"

    fun isLegacyPlaceholder(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        return trimmed == LEGACY_PLACEHOLDER_TEXT ||
            trimmed.contains("نص مكتشف - اضغط للتعديل")
    }

    /**
     * Checks whether a candidate bounding box has realistic speech-bubble or free-text geometry
     * relative to the page dimensions (rejects huge panel washes, borders, gutters, and dust).
     */
    fun isValidBubbleGeometry(
        rect: RectF2,
        pageWidth: Float,
        pageHeight: Float,
        isFreeText: Boolean = false,
        isSfx: Boolean = false,
        relaxedForDisplay: Boolean = false
    ): Boolean {
        if (pageWidth <= 0f || pageHeight <= 0f) return false
        if (rect.width <= 12f || rect.height <= 12f) return false

        val pageArea = pageWidth * pageHeight
        val areaRatio = rect.area / pageArea
        val widthRatio = rect.width / pageWidth
        val heightRatio = rect.height / pageHeight
        val aspect = rect.aspectRatio

        val minAreaRatio = if (isFreeText) 0.0018f else 0.004f
        val maxAreaRatio = when {
            isSfx -> 0.28f
            isFreeText -> if (relaxedForDisplay) 0.16f else 0.12f
            else -> if (relaxedForDisplay) 0.22f else 0.18f
        }

        if (areaRatio < minAreaRatio || areaRatio > maxAreaRatio) return false

        // Reject panel-sized boxes spanning most of the page width & height
        if (!isSfx) {
            if (widthRatio > 0.80f && heightRatio > 0.30f) return false
            if (widthRatio > 0.90f || heightRatio > 0.72f) return false
        }

        // Reject ultra-thin gutters / panel borders / single-line dividers
        val minAspect = if (isSfx) 0.08f else 0.16f
        val maxAspect = if (isFreeText) 9.5f else if (isSfx) 8.0f else 6.0f
        if (aspect < minAspect || aspect > maxAspect) return false

        return true
    }

    /**
     * Pre-display gate run before inpainting or compositing a layer.
     * Prevents failed, empty, placeholder, or giant non-text false-positive boxes from showing.
     */
    fun isDisplayableLayer(layer: BubbleLayer, pageWidth: Float, pageHeight: Float): Boolean {
        if (layer.hidden || layer.isFailed) return false
        val text = layer.displayText
        if (text.isBlank() || isLegacyPlaceholder(text)) return false
        if (isLegacyPlaceholder(layer.originalText)) return false
        if (layer.userEdited) return true
        return isValidBubbleGeometry(
            rect = layer.bubbleRect,
            pageWidth = pageWidth,
            pageHeight = pageHeight,
            isFreeText = layer.isFreeText,
            isSfx = layer.isSfx,
            relaxedForDisplay = true
        )
    }

    /**
     * Sanitizes a layer loaded from cache or disk so legacy placeholder bubbles never reappear.
     */
    fun sanitizeLegacyLayer(layer: BubbleLayer): BubbleLayer {
        val hasPlaceholder = isLegacyPlaceholder(layer.originalText) ||
            isLegacyPlaceholder(layer.translatedText) ||
            isLegacyPlaceholder(layer.finalText)
        if (!hasPlaceholder) return layer

        return layer.copy(
            originalText = if (isLegacyPlaceholder(layer.originalText)) "" else layer.originalText,
            protectedText = if (isLegacyPlaceholder(layer.protectedText)) "" else layer.protectedText,
            translatedText = if (isLegacyPlaceholder(layer.translatedText)) "" else layer.translatedText,
            finalText = if (isLegacyPlaceholder(layer.finalText)) "" else layer.finalText,
            hidden = true,
            status = LayerStatus.FAILED_OCR,
            errorReason = "لم يتم استخراج نص (OCR)"
        )
    }

    /**
     * Checks if a cached project contains any legacy placeholder text that should trigger re-run.
     */
    fun containsLegacyPlaceholder(layers: List<BubbleLayer>): Boolean =
        layers.any {
            isLegacyPlaceholder(it.originalText) ||
                isLegacyPlaceholder(it.translatedText) ||
                isLegacyPlaceholder(it.finalText)
        }

    /**
     * Merges overlapping or closely adjacent sub-boxes belonging to the same speech bubble
     * while enforcing a maximum merged area so distinct bubbles/panels stay separate.
     */
    fun mergeNearbySubBoxes(
        layers: List<BubbleLayer>,
        pageBounds: RectF2,
        polygonBuilder: (RectF2) -> List<PointF2> = { defaultRoundedPolygon(it) }
    ): List<BubbleLayer> {
        if (layers.size <= 1) return layers

        val remaining = layers.toMutableList()
        val merged = mutableListOf<BubbleLayer>()

        while (remaining.isNotEmpty()) {
            var current = remaining.removeAt(0)
            if (current.isSfx) {
                merged.add(current)
                continue
            }

            var didMerge: Boolean
            do {
                didMerge = false
                var idx = 0
                while (idx < remaining.size) {
                    val candidate = remaining[idx]
                    if (!candidate.isSfx && shouldMergePair(current, candidate, pageBounds)) {
                        current = mergeTwoLayers(current, candidate, pageBounds, polygonBuilder)
                        remaining.removeAt(idx)
                        didMerge = true
                    } else {
                        idx++
                    }
                }
            } while (didMerge)

            merged.add(current)
        }

        return merged
    }

    fun intersectionArea(a: RectF2, b: RectF2): Float {
        val ix0 = max(a.left, b.left)
        val iy0 = max(a.top, b.top)
        val ix1 = min(a.right, b.right)
        val iy1 = min(a.bottom, b.bottom)
        return max(0f, ix1 - ix0) * max(0f, iy1 - iy0)
    }

    fun iou(a: RectF2, b: RectF2): Float {
        val inter = intersectionArea(a, b)
        if (inter <= 0f) return 0f
        val union = a.area + b.area - inter
        return if (union > 0f) inter / union else 0f
    }

    fun unionRect(a: RectF2, b: RectF2): RectF2 = RectF2(
        left = min(a.left, b.left),
        top = min(a.top, b.top),
        right = max(a.right, b.right),
        bottom = max(a.bottom, b.bottom)
    )

    private fun shouldMergePair(a: BubbleLayer, b: BubbleLayer, pageBounds: RectF2): Boolean {
        val ra = a.bubbleRect
        val rb = b.bubbleRect

        val inter = intersectionArea(ra, rb)
        val minArea = min(ra.area, rb.area).coerceAtLeast(1f)
        val containment = inter / minArea
        val overlapIou = iou(ra, rb)

        // If a free-text sub-box is largely inside an enclosed bubble, absorb it into the bubble.
        val crossTypeContainment = a.isFreeText != b.isFreeText && containment >= 0.45f

        val sameKind = a.isFreeText == b.isFreeText
        val horizOverlap = min(ra.right, rb.right) - max(ra.left, rb.left)
        val vertOverlap = min(ra.bottom, rb.bottom) - max(ra.top, rb.top)
        val xGap = max(ra.left - rb.right, rb.left - ra.right)
        val yGap = max(ra.top - rb.bottom, rb.top - ra.bottom)

        val avgW = (ra.width + rb.width) * 0.5f
        val avgH = (ra.height + rb.height) * 0.5f
        val minW = min(ra.width, rb.width).coerceAtLeast(1f)
        val minH = min(ra.height, rb.height).coerceAtLeast(1f)

        val closeHorizontally = sameKind &&
            xGap <= (avgW * 0.42f).coerceAtMost(pageBounds.width * 0.045f) &&
            vertOverlap >= minH * 0.40f

        val closeVertically = sameKind &&
            yGap <= (avgH * 0.22f).coerceAtMost(pageBounds.height * 0.025f) &&
            horizOverlap >= minW * 0.48f

        val should = crossTypeContainment ||
            (sameKind && (containment >= 0.38f || overlapIou >= 0.22f || closeHorizontally || closeVertically))

        if (!should) return false

        // Safety cap: never allow merging to produce a giant panel-sized box
        val combined = unionRect(ra, rb)
        val isMergedFree = a.isFreeText && b.isFreeText
        return isValidBubbleGeometry(
            rect = combined,
            pageWidth = pageBounds.width,
            pageHeight = pageBounds.height,
            isFreeText = isMergedFree,
            isSfx = false,
            relaxedForDisplay = false
        )
    }

    private fun mergeTwoLayers(
        a: BubbleLayer,
        b: BubbleLayer,
        pageBounds: RectF2,
        polygonBuilder: (RectF2) -> List<PointF2>
    ): BubbleLayer {
        // Prefer enclosed bubble properties when merging a free-text box into an enclosed bubble
        val primary = if (!a.isFreeText && b.isFreeText) a else if (a.isFreeText && !b.isFreeText) b else a
        val isFree = a.isFreeText && b.isFreeText
        val mergedBubble = unionRect(a.bubbleRect, b.bubbleRect)
        val clampedBubble = RectF2(
            left = mergedBubble.left.coerceAtLeast(pageBounds.left),
            top = mergedBubble.top.coerceAtLeast(pageBounds.top),
            right = mergedBubble.right.coerceAtMost(pageBounds.right),
            bottom = mergedBubble.bottom.coerceAtMost(pageBounds.bottom)
        )
        val mergedText = unionRect(a.textBoundsRect, b.textBoundsRect)
        val allCols = (a.columns + b.columns).distinctBy { "${it.rect.left}_${it.rect.top}_${it.rect.right}_${it.rect.bottom}" }
        val lang = if (primary.detectedSourceLang != SourceLanguage.AUTO) primary.detectedSourceLang else SourceLanguage.JAPANESE
        val orientation = if (allCols.isNotEmpty()) {
            VerticalColumnGrouper.classifyOrientation(allCols, lang)
        } else {
            primary.orientation
        }
        val orderedCols = VerticalColumnGrouper.orderColumns(allCols, orientation, lang)
        val mergedOriginal = when {
            a.originalText.isBlank() -> b.originalText
            b.originalText.isBlank() -> a.originalText
            else -> VerticalColumnGrouper.mergeColumnsToSentence(orderedCols, lang)
                .ifBlank { "${a.originalText} ${b.originalText}".trim() }
        }

        return primary.copy(
            bubbleRect = clampedBubble,
            textBoundsRect = mergedText,
            polygon = polygonBuilder(clampedBubble),
            columns = orderedCols,
            orientation = orientation,
            originalText = mergedOriginal,
            isFreeText = isFree
        )
    }

    private fun defaultRoundedPolygon(r: RectF2): List<PointF2> {
        val rx = r.width * 0.18f
        val ry = r.height * 0.18f
        return listOf(
            PointF2(r.left + rx, r.top),
            PointF2(r.right - rx, r.top),
            PointF2(r.right, r.top + ry),
            PointF2(r.right, r.bottom - ry),
            PointF2(r.right - rx, r.bottom),
            PointF2(r.left + rx, r.bottom),
            PointF2(r.left, r.bottom - ry),
            PointF2(r.left, r.top + ry)
        )
    }
}
