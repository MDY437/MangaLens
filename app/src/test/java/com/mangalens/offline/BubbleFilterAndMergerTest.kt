package com.mangalens.offline

import com.mangalens.offline.core.layout.BubbleFilterAndMerger
import com.mangalens.offline.core.model.BubbleLayer
import com.mangalens.offline.core.model.LayerStatus
import com.mangalens.offline.core.model.RectF2
import com.mangalens.offline.core.model.SourceLanguage
import com.mangalens.offline.core.model.TextBox
import com.mangalens.offline.core.model.TextOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleFilterAndMergerTest {

    @Test
    fun rejectsLegacyPlaceholderAndFailedOrEmptyLayers() {
        val placeholderLayer = BubbleLayer(
            id = "p1",
            bubbleRect = RectF2(100f, 100f, 260f, 240f),
            textBoundsRect = RectF2(120f, 120f, 240f, 220f),
            originalText = BubbleFilterAndMerger.LEGACY_PLACEHOLDER_TEXT,
            translatedText = BubbleFilterAndMerger.LEGACY_PLACEHOLDER_TEXT,
            finalText = BubbleFilterAndMerger.LEGACY_PLACEHOLDER_TEXT
        )
        assertFalse(BubbleFilterAndMerger.isDisplayableLayer(placeholderLayer, 900f, 1280f))

        val sanitized = BubbleFilterAndMerger.sanitizeLegacyLayer(placeholderLayer)
        assertTrue(sanitized.hidden)
        assertTrue(sanitized.isFailed)
        assertEquals(LayerStatus.FAILED_OCR, sanitized.status)
        assertEquals("", sanitized.finalText)
        assertEquals("", sanitized.originalText)

        val failedLayer = placeholderLayer.copy(
            originalText = "待って",
            translatedText = "انتظر",
            finalText = "انتظر",
            status = LayerStatus.FAILED_TRANSLATION,
            hidden = true
        )
        assertFalse(BubbleFilterAndMerger.isDisplayableLayer(failedLayer, 900f, 1280f))

        val emptyLayer = placeholderLayer.copy(
            originalText = "",
            translatedText = "",
            finalText = "",
            status = LayerStatus.OK,
            hidden = false
        )
        assertFalse(BubbleFilterAndMerger.isDisplayableLayer(emptyLayer, 900f, 1280f))
    }

    @Test
    fun rejectsHugeNonTextPanelBoxesAndThinBorders() {
        val pageW = 900f
        val pageH = 1280f

        // Huge bottom-half blurry background box similar to the reported screenshot bug
        val giantBottomBox = RectF2(20f, 560f, 880f, 1240f)
        assertFalse(
            "Giant panel wash must be rejected",
            BubbleFilterAndMerger.isValidBubbleGeometry(giantBottomBox, pageW, pageH)
        )

        val giantLayer = BubbleLayer(
            id = "giant",
            bubbleRect = giantBottomBox,
            textBoundsRect = giantBottomBox.inset(20f, 20f),
            originalText = "テスト",
            translatedText = "اختبار",
            finalText = "اختبار"
        )
        assertFalse(
            "Pre-display gate must reject giant non-user-edited boxes",
            BubbleFilterAndMerger.isDisplayableLayer(giantLayer, pageW, pageH)
        )

        // Ultra-thin horizontal panel border
        val thinBorder = RectF2(40f, 200f, 840f, 224f)
        assertFalse(
            "Ultra-thin border must be rejected",
            BubbleFilterAndMerger.isValidBubbleGeometry(thinBorder, pageW, pageH)
        )

        // Normal realistic speech bubble passes
        val normalBubble = RectF2(520f, 80f, 760f, 340f)
        assertTrue(BubbleFilterAndMerger.isValidBubbleGeometry(normalBubble, pageW, pageH))

        val validLayer = BubbleLayer(
            id = "ok",
            bubbleRect = normalBubble,
            textBoundsRect = normalBubble.inset(20f, 20f),
            originalText = "待ってくれ",
            translatedText = "انتظرني",
            finalText = "انتظرني"
        )
        assertTrue(BubbleFilterAndMerger.isDisplayableLayer(validLayer, pageW, pageH))
    }

    @Test
    fun mergesNearbyVerticalSubBoxesRightToLeftWithoutSwallowingPage() {
        val pageBounds = RectF2(0f, 0f, 900f, 1280f)

        val rightHalf = BubbleLayer(
            id = "sub_r",
            bubbleRect = RectF2(610f, 120f, 700f, 300f),
            textBoundsRect = RectF2(616f, 128f, 694f, 292f),
            columns = listOf(TextBox("c1", RectF2(626f, 130f, 686f, 288f), isVertical = true, rawText = "待って")),
            orientation = TextOrientation.VERTICAL_CJK,
            detectedSourceLang = SourceLanguage.JAPANESE,
            originalText = "待って",
            isFreeText = true
        )
        val leftHalf = BubbleLayer(
            id = "sub_l",
            bubbleRect = RectF2(520f, 126f, 608f, 306f),
            textBoundsRect = RectF2(526f, 134f, 602f, 298f),
            columns = listOf(TextBox("c2", RectF2(536f, 136f, 596f, 294f), isVertical = true, rawText = "くれ")),
            orientation = TextOrientation.VERTICAL_CJK,
            detectedSourceLang = SourceLanguage.JAPANESE,
            originalText = "くれ",
            isFreeText = true
        )
        val distantBubble = BubbleLayer(
            id = "far",
            bubbleRect = RectF2(80f, 760f, 280f, 960f),
            textBoundsRect = RectF2(100f, 780f, 260f, 940f),
            columns = listOf(TextBox("c3", RectF2(120f, 790f, 240f, 930f), isVertical = true, rawText = "危ない")),
            orientation = TextOrientation.VERTICAL_CJK,
            detectedSourceLang = SourceLanguage.JAPANESE,
            originalText = "危ない",
            isFreeText = false
        )

        val merged = BubbleFilterAndMerger.mergeNearbySubBoxes(
            listOf(rightHalf, leftHalf, distantBubble),
            pageBounds
        )
        assertEquals("Expected two adjacent sub-boxes to merge into one", 2, merged.size)
        val combined = merged.first()
        assertEquals("待ってくれ", combined.originalText)
        assertEquals(2, combined.columns.size)
        assertTrue(combined.bubbleRect.left <= 520f && combined.bubbleRect.right >= 700f)
    }

    @Test
    fun absorbsFreeTextSubBoxContainedInsideEnclosedBubble() {
        val pageBounds = RectF2(0f, 0f, 900f, 1280f)
        val enclosed = BubbleLayer(
            id = "enc",
            bubbleRect = RectF2(480f, 100f, 760f, 380f),
            textBoundsRect = RectF2(510f, 130f, 730f, 350f),
            isFreeText = false
        )
        val innerFree = BubbleLayer(
            id = "free_in",
            bubbleRect = RectF2(540f, 160f, 660f, 320f),
            textBoundsRect = RectF2(550f, 170f, 650f, 310f),
            isFreeText = true
        )
        val merged = BubbleFilterAndMerger.mergeNearbySubBoxes(listOf(enclosed, innerFree), pageBounds)
        assertEquals(1, merged.size)
        assertFalse("Merged result should remain an enclosed bubble", merged.first().isFreeText)
    }
}
