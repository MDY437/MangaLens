package com.mangalens.offline.core.cache

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Pure-Kotlin 64-bit Perceptual Hash (DCT-based pHash) implementation.
 * Computes a fingerprint on a 32x32 grayscale matrix, takes the top-left 8x8 low-frequency
 * DCT coefficients, and thresholds against their median (excluding DC coefficient).
 * Supports Hamming distance lookup for instant cache hits on repeated panels/bubbles.
 */
object PHashEngine {
    private const val SIZE = 32
    private const val SMALL_SIZE = 8

    // Precomputed cosine table for fast 2D DCT on 32x32 blocks
    private val cosTable: Array<DoubleArray> = Array(SMALL_SIZE) { u ->
        DoubleArray(SIZE) { x ->
            cos(((2 * x + 1) * u * PI) / (2.0 * SIZE))
        }
    }

    /**
     * Compute 64-bit pHash from a 32x32 grayscale matrix with values in [0, 255].
     */
    fun computeFromGray32x32(gray32: DoubleArray): Long {
        require(gray32.size == SIZE * SIZE) { "Expected ${SIZE * SIZE} pixels, got ${gray32.size}" }

        // Separable 2D DCT for top-left 8x8 frequencies
        val temp = Array(SIZE) { DoubleArray(SMALL_SIZE) }
        for (y in 0 until SIZE) {
            val rowOffset = y * SIZE
            for (u in 0 until SMALL_SIZE) {
                var sum = 0.0
                val cosRow = cosTable[u]
                for (x in 0 until SIZE) {
                    sum += gray32[rowOffset + x] * cosRow[x]
                }
                temp[y][u] = sum
            }
        }

        val dct = DoubleArray(SMALL_SIZE * SMALL_SIZE)
        for (v in 0 until SMALL_SIZE) {
            val cosCol = cosTable[v]
            val cv = if (v == 0) 1.0 / sqrt(2.0) else 1.0
            for (u in 0 until SMALL_SIZE) {
                val cu = if (u == 0) 1.0 / sqrt(2.0) else 1.0
                var sum = 0.0
                for (y in 0 until SIZE) {
                    sum += temp[y][u] * cosCol[y]
                }
                dct[v * SMALL_SIZE + u] = sum * cu * cv * 0.25
            }
        }

        // Median of the 63 AC coefficients (exclude DC at index 0)
        val acValues = dct.copyOfRange(1, dct.size).sorted()
        val median = (acValues[acValues.size / 2] + acValues[(acValues.size - 1) / 2]) / 2.0

        var hash = 0L
        for (i in 0 until 64) {
            val bit = if (dct[i] > median) 1L else 0L
            hash = (hash shl 1) or bit
        }
        return hash
    }

    /**
     * Bilinear downsample from arbitrary grayscale pixel array into 32x32 matrix.
     */
    fun downsampleTo32x32(
        argbPixels: IntArray,
        width: Int,
        height: Int
    ): DoubleArray {
        val out = DoubleArray(SIZE * SIZE)
        if (width <= 0 || height <= 0 || argbPixels.isEmpty()) return out

        val xScale = width.toDouble() / SIZE
        val yScale = height.toDouble() / SIZE

        for (dy in 0 until SIZE) {
            val sy = (dy * yScale).toInt().coerceIn(0, height - 1)
            val syEnd = (((dy + 1) * yScale).toInt()).coerceIn(sy + 1, height)
            for (dx in 0 until SIZE) {
                val sx = (dx * xScale).toInt().coerceIn(0, width - 1)
                val sxEnd = (((dx + 1) * xScale).toInt()).coerceIn(sx + 1, width)
                var sum = 0.0
                var count = 0
                for (y in sy until syEnd) {
                    val row = y * width
                    for (x in sx until sxEnd) {
                        val c = argbPixels[row + x]
                        val r = (c shr 16) and 0xFF
                        val g = (c shr 8) and 0xFF
                        val b = c and 0xFF
                        sum += 0.299 * r + 0.587 * g + 0.114 * b
                        count++
                    }
                }
                out[dy * SIZE + dx] = if (count > 0) sum / count else 0.0
            }
        }
        return out
    }

    fun computeHash(argbPixels: IntArray, width: Int, height: Int): Long {
        return computeFromGray32x32(downsampleTo32x32(argbPixels, width, height))
    }

    fun toHex(hash: Long): String = hash.toULong().toString(16).padStart(16, '0')

    fun fromHex(hex: String): Long? = hex.toULongOrNull(16)?.toLong()

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    fun isMatch(a: Long, b: Long, maxDistance: Int = 6): Boolean =
        hammingDistance(a, b) <= maxDistance
}
