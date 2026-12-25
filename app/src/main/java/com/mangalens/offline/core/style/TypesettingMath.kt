package com.mangalens.offline.core.style

import com.mangalens.offline.core.model.BackgroundType
import com.mangalens.offline.core.model.RectF2
import kotlin.math.abs

data class FitLayoutResult(
    val fontSizeSp: Float,
    val lines: List<String>,
    val targetRect: RectF2,
    val expandedInsideBubble: Boolean,
    val fitsWithoutOverflow: Boolean,
    val overflowRatio: Float
)

/**
 * Pure-Kotlin Anti-Overflow Fit & Balanced Line-Wrapping algorithm:
 * 1. Computes safe inner margin inside the bubble polygon/rect.
 * 2. Splits text into balanced lines (avoids orphan single-word last lines).
 * 3. Uses Binary Search over fontSize from max down to minReadableFontSize.
 * 4. If text still needs space and bubble is solid/white, triggers Smart Bubble Expand
 *    strictly inside the bubble's safe bounds without ever touching artwork.
 */
object TypesettingMath {

    fun wrapBalanced(
        text: String,
        maxWidthPx: Float,
        fontSizePx: Float,
        measureWidth: (String, Float) -> Float = { s, size -> s.length * size * 0.56f }
    ): List<String> {
        val cleaned = text.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return emptyList()

        val words = cleaned.split(" ")
        if (words.size == 1) return listOf(cleaned)

        // Greedy wrap first to know minimum required line count
        val greedy = greedyWrap(words, maxWidthPx, fontSizePx, measureWidth)
        if (greedy.size <= 1) return greedy

        // Rebalance lines if the last line is a short orphan word
        val targetWidth = measureWidth(cleaned, fontSizePx) / greedy.size
        val balanced = mutableListOf<String>()
        var current = StringBuilder()

        for (i in words.indices) {
            val w = words[i]
            val candidate = if (current.isEmpty()) w else "$current $w"
            val candidateW = measureWidth(candidate, fontSizePx)
            val remainingLines = greedy.size - balanced.size - 1
            val currentW = if (current.isEmpty()) 0f else measureWidth(current.toString(), fontSizePx)

            val shouldBreak = current.isNotEmpty() && (
                candidateW > maxWidthPx ||
                    (remainingLines > 0 && abs(candidateW - targetWidth) > abs(currentW - targetWidth) && currentW >= targetWidth * 0.62f)
                )

            if (shouldBreak) {
                balanced.add(current.toString())
                current = StringBuilder(w)
            } else {
                current = StringBuilder(candidate)
            }
        }
        if (current.isNotEmpty()) balanced.add(current.toString())

        // Avoid orphan single word on last line if pulling one word from previous line fits
        if (balanced.size >= 2) {
            val lastWords = balanced.last().split(" ")
            val prevWords = balanced[balanced.size - 2].split(" ")
            if (lastWords.size == 1 && prevWords.size >= 3) {
                val movedPrev = prevWords.dropLast(1).joinToString(" ")
                val movedLast = "${prevWords.last()} ${balanced.last()}"
                if (measureWidth(movedLast, fontSizePx) <= maxWidthPx) {
                    balanced[balanced.size - 2] = movedPrev
                    balanced[balanced.size - 1] = movedLast
                }
            }
        }

        return balanced
    }

    private fun greedyWrap(
        words: List<String>,
        maxWidthPx: Float,
        fontSizePx: Float,
        measureWidth: (String, Float) -> Float
    ): List<String> {
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (current.isNotEmpty() && measureWidth(candidate, fontSizePx) > maxWidthPx) {
                lines.add(current.toString())
                current = StringBuilder(word)
            } else {
                current = StringBuilder(candidate)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    /**
     * Binary search for the largest font size that fits strictly inside textBoundsRect,
     * falling back to Smart Bubble Expand inside bubbleRect if enabled and background is SOLID_BUBBLE.
     */
    fun fitText(
        text: String,
        textBoundsRect: RectF2,
        bubbleRect: RectF2,
        backgroundType: BackgroundType,
        allowSmartExpand: Boolean = true,
        minFontSize: Float = 11f,
        maxFontSize: Float = 42f,
        lineHeightMultiplier: Float = 1.28f,
        paddingRatio: Float = 0.08f,
        measureWidth: (String, Float) -> Float = { s, size -> s.length * size * 0.56f }
    ): FitLayoutResult {
        if (text.isBlank()) {
            return FitLayoutResult(minFontSize, emptyList(), textBoundsRect, false, true, 0f)
        }

        val initialSafe = textBoundsRect.inset(
            textBoundsRect.width * paddingRatio,
            textBoundsRect.height * paddingRatio
        )

        val primary = binarySearchFit(text, initialSafe, minFontSize, maxFontSize, lineHeightMultiplier, measureWidth)
        if (primary.fitsWithoutOverflow) return primary

        // Smart Bubble Expand inside verified solid bubble bounds or synthesized free-text bubbles
        if (allowSmartExpand && (backgroundType == BackgroundType.SOLID_BUBBLE || backgroundType == BackgroundType.FREE_TRANSPARENT)) {
            val bubbleSafe = bubbleRect.inset(
                bubbleRect.width * 0.06f,
                bubbleRect.height * 0.06f
            )
            if (bubbleSafe.area > initialSafe.area * 1.05f) {
                val expanded = binarySearchFit(
                    text,
                    bubbleSafe,
                    minFontSize,
                    maxFontSize,
                    lineHeightMultiplier,
                    measureWidth
                )
                return expanded.copy(expandedInsideBubble = true)
            }
        }

        return primary
    }

    private fun binarySearchFit(
        text: String,
        rect: RectF2,
        minFontSize: Float,
        maxFontSize: Float,
        lineHeightMultiplier: Float,
        measureWidth: (String, Float) -> Float
    ): FitLayoutResult {
        var lo = minFontSize
        var hi = maxFontSize.coerceAtLeast(minFontSize)
        var bestSize = minFontSize
        var bestLines = wrapBalanced(text, rect.width.coerceAtLeast(10f), minFontSize, measureWidth)
        var foundFit = false

        repeat(14) {
            val mid = (lo + hi) / 2f
            val lines = wrapBalanced(text, rect.width.coerceAtLeast(10f), mid, measureWidth)
            val totalHeight = lines.size * mid * lineHeightMultiplier
            val maxLineWidth = lines.maxOfOrNull { measureWidth(it, mid) } ?: 0f

            if (totalHeight <= rect.height && maxLineWidth <= rect.width + 0.5f) {
                bestSize = mid
                bestLines = lines
                foundFit = true
                lo = mid
            } else {
                hi = mid
            }
        }

        val finalHeight = bestLines.size * bestSize * lineHeightMultiplier
        val finalWidth = bestLines.maxOfOrNull { measureWidth(it, bestSize) } ?: 0f
        val overflowY = if (rect.height > 0f) ((finalHeight - rect.height) / rect.height).coerceAtLeast(0f) else 0f
        val overflowX = if (rect.width > 0f) ((finalWidth - rect.width) / rect.width).coerceAtLeast(0f) else 0f
        val overflow = maxOf(overflowX, overflowY)

        return FitLayoutResult(
            fontSizeSp = bestSize,
            lines = bestLines,
            targetRect = rect,
            expandedInsideBubble = false,
            fitsWithoutOverflow = foundFit || overflow <= 0.001f,
            overflowRatio = if (foundFit) 0f else overflow
        )
    }
}
