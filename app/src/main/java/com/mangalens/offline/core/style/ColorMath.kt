package com.mangalens.offline.core.style

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Pure-Kotlin color analysis utilities:
 * - Median RGB sampling (ignores anti-aliased edge bleed)
 * - WCAG 2.1 relative luminance & contrast ratio
 * - Optimal stroke/outline color selection for crisp legibility on any background
 */
object ColorMath {

    fun red(argb: Int): Int = (argb shr 16) and 0xFF
    fun green(argb: Int): Int = (argb shr 8) and 0xFF
    fun blue(argb: Int): Int = argb and 0xFF
    fun alpha(argb: Int): Int = (argb shr 24) and 0xFF

    fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a.coerceIn(0, 255) and 0xFF) shl 24) or
            ((r.coerceIn(0, 255) and 0xFF) shl 16) or
            ((g.coerceIn(0, 255) and 0xFF) shl 8) or
            (b.coerceIn(0, 255) and 0xFF)

    fun rgb(r: Int, g: Int, b: Int): Int = argb(255, r, g, b)

    fun luminance(argb: Int): Double {
        fun channel(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(red(argb)) + 0.7152 * channel(green(argb)) + 0.0722 * channel(blue(argb))
    }

    fun grayBrightness(argb: Int): Float =
        0.299f * red(argb) + 0.587f * green(argb) + 0.114f * blue(argb)

    fun colorDistance(c1: Int, c2: Int): Int =
        abs(red(c1) - red(c2)) + abs(green(c1) - green(c2)) + abs(blue(c1) - blue(c2))

    /**
     * WCAG 2.1 contrast ratio in [1.0, 21.0].
     */
    fun contrastRatio(c1: Int, c2: Int): Float {
        val l1 = luminance(c1)
        val l2 = luminance(c2)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return ((lighter + 0.05) / (darker + 0.05)).toFloat()
    }

    /**
     * Computes channel-wise Median RGB to avoid anti-aliased fringe noise around glyphs.
     */
    fun medianRgb(colors: List<Int>, fallback: Int = rgb(17, 24, 39)): Int {
        if (colors.isEmpty()) return fallback
        val rs = colors.map { red(it) }.sorted()
        val gs = colors.map { green(it) }.sorted()
        val bs = colors.map { blue(it) }.sorted()
        val mid = colors.size / 2
        return rgb(rs[mid], gs[mid], bs[mid])
    }

    /**
     * Guarantees readable contrast ratio by choosing a contrasting outline color if needed.
     */
    fun ensureReadableStroke(textColor: Int, backgroundColor: Int, minContrast: Float = 4.5f): Int? {
        if (contrastRatio(textColor, backgroundColor) >= minContrast) return null
        return if (luminance(textColor) > 0.45) rgb(15, 23, 42) else rgb(255, 255, 255)
    }

    /**
     * Picks high-contrast foreground ink color (dark or light) against a background.
     */
    fun bestTextColorFor(backgroundColor: Int): Int {
        val darkInk = rgb(15, 23, 42)
        val lightInk = rgb(248, 250, 252)
        return if (contrastRatio(darkInk, backgroundColor) >= contrastRatio(lightInk, backgroundColor)) {
            darkInk
        } else {
            lightInk
        }
    }

    fun toHex(argb: Int): String = "#%06X".format(argb and 0xFFFFFF)

    fun colorVariance(colors: List<Int>): Float {
        if (colors.size < 2) return 0f
        val meanR = colors.map { red(it) }.average()
        val meanG = colors.map { green(it) }.average()
        val meanB = colors.map { blue(it) }.average()
        val sumSq = colors.sumOf {
            val dr = red(it) - meanR
            val dg = green(it) - meanG
            val db = blue(it) - meanB
            dr * dr + dg * dg + db * db
        }
        return (sumSq / colors.size).toFloat()
    }
}
