package com.mangalens.offline

import com.mangalens.offline.core.cache.PHashEngine
import com.mangalens.offline.core.style.ColorMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PHashEngineTest {

    private fun makeGradient(w: Int, h: Int, inverted: Boolean = false): IntArray {
        return IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            val v = ((x * 255) / w + (y * 255) / h) / 2
            val finalV = if (inverted) 255 - v else v
            ColorMath.rgb(finalV, finalV, finalV)
        }
    }

    @Test
    fun identicalImagesHaveZeroHammingDistance() {
        val pixels = makeGradient(64, 64)
        val h1 = PHashEngine.computeHash(pixels, 64, 64)
        val h2 = PHashEngine.computeHash(pixels.copyOf(), 64, 64)
        assertEquals(0, PHashEngine.hammingDistance(h1, h2))
        assertTrue(PHashEngine.isMatch(h1, h2))
    }

    @Test
    fun hexRoundTripPreservesFull64Bits() {
        val sample = -0x34567890abcdef1L
        val hex = PHashEngine.toHex(sample)
        assertEquals(16, hex.length)
        assertEquals(sample, PHashEngine.fromHex(hex))
    }

    @Test
    fun drasticallyDifferentImagesDoNotMatch() {
        val a = makeGradient(64, 64, inverted = false)
        val b = makeGradient(64, 64, inverted = true)
        val h1 = PHashEngine.computeHash(a, 64, 64)
        val h2 = PHashEngine.computeHash(b, 64, 64)
        assertFalse(PHashEngine.isMatch(h1, h2, maxDistance = 4))
    }
}
