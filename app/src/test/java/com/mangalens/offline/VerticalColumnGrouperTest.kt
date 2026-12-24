package com.mangalens.offline

import com.mangalens.offline.core.layout.PerBlockLangId
import com.mangalens.offline.core.layout.VerticalColumnGrouper
import com.mangalens.offline.core.model.RectF2
import com.mangalens.offline.core.model.SourceLanguage
import com.mangalens.offline.core.model.TextBox
import com.mangalens.offline.core.model.TextOrientation
import org.junit.Assert.assertEquals
import org.junit.Test

class VerticalColumnGrouperTest {

    @Test
    fun detectsPerBlockLanguagesAccurately() {
        assertEquals(SourceLanguage.JAPANESE, PerBlockLangId.detect("先輩、待ってくれ！"))
        assertEquals(SourceLanguage.KOREAN, PerBlockLangId.detect("잠깐만 기다려!"))
        assertEquals(SourceLanguage.CHINESE, PerBlockLangId.detect("等等我不可能"))
        assertEquals(SourceLanguage.ARABIC, PerBlockLangId.detect("انتظرني من فضلك"))
        assertEquals(SourceLanguage.ENGLISH, PerBlockLangId.detect("Wait for me!"))
    }

    @Test
    fun classifiesAndOrdersVerticalJapaneseRightToLeft() {
        val boxes = listOf(
            // Leftmost column (should be read last -> col 2)
            TextBox("left", RectF2(40f, 30f, 70f, 200f), isVertical = true, rawText = "くれ"),
            // Rightmost column top (should be read first -> col 0)
            TextBox("right_top", RectF2(180f, 20f, 210f, 110f), isVertical = true, rawText = "先"),
            // Rightmost column bottom (col 0, second)
            TextBox("right_bot", RectF2(182f, 115f, 212f, 200f), isVertical = true, rawText = "輩"),
            // Middle column (col 1)
            TextBox("mid", RectF2(110f, 25f, 140f, 195f), isVertical = true, rawText = "待って")
        )

        val orientation = VerticalColumnGrouper.classifyOrientation(boxes)
        assertEquals(TextOrientation.VERTICAL_CJK, orientation)

        val ordered = VerticalColumnGrouper.orderColumns(boxes, orientation, SourceLanguage.JAPANESE)
        assertEquals(listOf("right_top", "right_bot", "mid", "left"), ordered.map { it.id })
        assertEquals("先輩待ってくれ", VerticalColumnGrouper.mergeColumnsToSentence(ordered, SourceLanguage.JAPANESE))
    }

    @Test
    fun ordersHorizontalEnglishTopToBottomLeftToRight() {
        val boxes = listOf(
            TextBox("b", RectF2(120f, 10f, 200f, 34f), rawText = "world"),
            TextBox("a", RectF2(20f, 10f, 90f, 34f), rawText = "Hello"),
            TextBox("c", RectF2(20f, 60f, 140f, 84f), rawText = "again")
        )
        val orientation = VerticalColumnGrouper.classifyOrientation(boxes)
        assertEquals(TextOrientation.HORIZONTAL_LTR, orientation)

        val ordered = VerticalColumnGrouper.orderColumns(boxes, orientation, SourceLanguage.ENGLISH)
        assertEquals("Hello world again", VerticalColumnGrouper.mergeColumnsToSentence(ordered, SourceLanguage.ENGLISH))
    }
}
