package com.mangalens.offline.pipeline

import android.graphics.Bitmap

/**
 * Lightweight ARGB pixel wrapper avoiding repeated Bitmap.getPixel() JNI overhead.
 */
class PixelBuffer(
    val width: Int,
    val height: Int,
    val pixels: IntArray
) {
    fun get(x: Int, y: Int): Int {
        val cx = x.coerceIn(0, width - 1)
        val cy = y.coerceIn(0, height - 1)
        return pixels[cy * width + cx]
    }

    fun set(x: Int, y: Int, argb: Int) {
        if (x in 0 until width && y in 0 until height) {
            pixels[y * width + x] = argb
        }
    }

    fun cloneBuffer(): PixelBuffer = PixelBuffer(width, height, pixels.copyOf())

    fun toBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, width, 0, 0, width, height)
        return bmp
    }

    companion object {
        fun fromBitmap(bitmap: Bitmap): PixelBuffer {
            val w = bitmap.width
            val h = bitmap.height
            val buf = IntArray(w * h)
            bitmap.getPixels(buf, 0, w, 0, 0, w, h)
            return PixelBuffer(w, h, buf)
        }
    }
}
