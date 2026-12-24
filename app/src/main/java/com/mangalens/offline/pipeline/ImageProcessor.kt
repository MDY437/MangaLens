package com.mangalens.offline.pipeline

import com.mangalens.offline.core.cache.PHashEngine
import com.mangalens.offline.core.model.TextOrientation
import com.mangalens.offline.core.style.ColorMath
import kotlin.math.abs

data class PreProcessResult(
    val buffer: PixelBuffer,
    val pHashHex: String,
    val globalOrientationHint: TextOrientation,
    val meanLuminance: Float
)

/**
 * Stage 1: Normalization, Edge-Preserving Denoise, pHash Cache Fingerprint,
 * and Global Text Orientation Estimation.
 */
object ImageProcessor {

    fun run(input: PixelBuffer, enableDenoise: Boolean = true): PreProcessResult {
        val processed = if (enableDenoise) edgePreservingDenoise(input) else input.cloneBuffer()
        val pHash = PHashEngine.computeHash(processed.pixels, processed.width, processed.height)
        val orientation = estimateGlobalOrientation(processed)
        val meanLum = computeMeanBrightness(processed)

        return PreProcessResult(
            buffer = processed,
            pHashHex = PHashEngine.toHex(pHash),
            globalOrientationHint = orientation,
            meanLuminance = meanLum
        )
    }

    /**
     * Lightweight 3x3 edge-preserving bilateral-inspired filter.
     * Removes mild JPEG mosquito noise while strictly preserving sharp Kanji/Hangul ink edges.
     */
    private fun edgePreservingDenoise(src: PixelBuffer): PixelBuffer {
        val w = src.width
        val h = src.height
        val dst = IntArray(w * h)
        val threshold = 42

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val center = src.pixels[row + x]
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) {
                    dst[row + x] = center
                    continue
                }
                val cr = ColorMath.red(center)
                val cg = ColorMath.green(center)
                val cb = ColorMath.blue(center)

                var sumR = cr * 4
                var sumG = cg * 4
                var sumB = cb * 4
                var weightSum = 4

                // 4-connected neighbors preserve sharp strokes better than full box blur
                val n1 = src.pixels[row + x - 1]
                val n2 = src.pixels[row + x + 1]
                val n3 = src.pixels[(y - 1) * w + x]
                val n4 = src.pixels[(y + 1) * w + x]

                for (n in intArrayOf(n1, n2, n3, n4)) {
                    val dr = abs(ColorMath.red(n) - cr)
                    val dg = abs(ColorMath.green(n) - cg)
                    val db = abs(ColorMath.blue(n) - cb)
                    if (dr + dg + db < threshold) {
                        sumR += ColorMath.red(n)
                        sumG += ColorMath.green(n)
                        sumB += ColorMath.blue(n)
                        weightSum++
                    }
                }

                dst[row + x] = ColorMath.rgb(sumR / weightSum, sumG / weightSum, sumB / weightSum)
            }
        }
        return PixelBuffer(w, h, dst)
    }

    /**
     * Estimates whether a manga page primarily uses vertical CJK columns or horizontal rows
     * using edge projection density across vertical vs horizontal scanlines.
     */
    private fun estimateGlobalOrientation(buf: PixelBuffer): TextOrientation {
        val w = buf.width
        val h = buf.height
        val step = maxOf(1, minOf(w, h) / 140)
        var verticalTransitions = 0
        var horizontalTransitions = 0

        for (y in step until h - step step step) {
            for (x in step until w - step step step) {
                val c = ColorMath.grayBrightness(buf.get(x, y))
                val right = ColorMath.grayBrightness(buf.get(x + step, y))
                val down = ColorMath.grayBrightness(buf.get(x, y + step))
                if (abs(c - right) > 55f) horizontalTransitions++
                if (abs(c - down) > 55f) verticalTransitions++
            }
        }

        return when {
            horizontalTransitions > verticalTransitions * 1.15f -> TextOrientation.VERTICAL_CJK
            verticalTransitions > horizontalTransitions * 1.15f -> TextOrientation.HORIZONTAL_LTR
            else -> TextOrientation.MIXED
        }
    }

    private fun computeMeanBrightness(buf: PixelBuffer): Float {
        val total = buf.pixels.size
        if (total == 0) return 128f
        val step = maxOf(1, total / 2000)
        var sum = 0.0
        var count = 0
        var i = 0
        while (i < total) {
            sum += ColorMath.grayBrightness(buf.pixels[i])
            count++
            i += step
        }
        return (sum / count.coerceAtLeast(1)).toFloat()
    }
}
