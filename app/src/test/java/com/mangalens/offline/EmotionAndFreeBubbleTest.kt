package com.mangalens.offline

import com.mangalens.offline.core.layout.VerticalColumnGrouper
import com.mangalens.offline.core.model.BackgroundType
import com.mangalens.offline.core.model.EmotionTone
import com.mangalens.offline.core.model.FontStylePreset
import com.mangalens.offline.core.model.RectF2
import com.mangalens.offline.core.model.SourceLanguage
import com.mangalens.offline.core.model.TextBox
import com.mangalens.offline.core.model.TextOrientation
import com.mangalens.offline.core.style.ColorMath
import com.mangalens.offline.core.style.EmotionStyleAnalyzer
import com.mangalens.offline.core.style.TypesettingMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmotionAndFreeBubbleTest {

    @Test
    fun detectsAngerShoutingWhisperAndNeutralEmotions() {
        assertEquals(
            EmotionTone.ANGER,
            EmotionStyleAnalyzer.detectEmotion("許さない！💢", "لن أسامحك!")
        )
        assertEquals(
            EmotionTone.SHOUTING,
            EmotionStyleAnalyzer.detectEmotion("待ってくれ！", "انتظرني!")
        )
        assertEquals(
            EmotionTone.WHISPER,
            EmotionStyleAnalyzer.detectEmotion("……誰にも言うな", "...لا تخبر أحداً")
        )
        assertEquals(
            EmotionTone.EXCITED,
            EmotionStyleAnalyzer.detectEmotion("やった！♪", "نجحنا!")
        )
        assertEquals(
            EmotionTone.NEUTRAL,
            EmotionStyleAnalyzer.detectEmotion("今日は雨だ。", "الجو ممطر اليوم.")
        )
    }

    @Test
    fun emotionProfilesDifferentiateTypographyAndBubbleStyle() {
        val anger = EmotionStyleAnalyzer.profileFor(EmotionTone.ANGER, isFreeText = true)
        val whisper = EmotionStyleAnalyzer.profileFor(EmotionTone.WHISPER, isFreeText = true)

        assertEquals(FontStylePreset.HEAVY_ANGER, anger.preset)
        assertTrue(anger.emphaticBorder)
        assertTrue(anger.fontScaleMultiplier > whisper.fontScaleMultiplier)

        assertEquals(FontStylePreset.LIGHT_WHISPER, whisper.preset)
        assertTrue(whisper.dashedBorder)
        assertTrue(whisper.syntheticBubbleAlpha < anger.syntheticBubbleAlpha)
    }

    @Test
    fun adaptiveBubbleColorSamplingProducesTranslucentHighContrastPalettes() {
        val lightBgSamples = List(10) { ColorMath.rgb(225, 232, 240) }
        val lightPalette = EmotionStyleAnalyzer.sampleAdaptiveBubbleColors(
            ringColors = lightBgSamples,
            preferredInkColorArgb = ColorMath.rgb(15, 23, 42),
            tone = EmotionTone.NEUTRAL
        )
        assertTrue("Expected semi-transparent bubble alpha", ColorMath.alpha(lightPalette.fillArgb) in 180..235)
        assertTrue("Expected readable contrast >= 4.5, got ${lightPalette.contrastRatio}", lightPalette.contrastRatio >= 4.5f)

        val darkBgSamples = List(10) { ColorMath.rgb(24, 28, 42) }
        val darkPalette = EmotionStyleAnalyzer.sampleAdaptiveBubbleColors(
            ringColors = darkBgSamples,
            preferredInkColorArgb = ColorMath.rgb(30, 30, 30), // poor ink on dark bg
            tone = EmotionTone.SHOUTING
        )
        assertTrue("Expected semi-transparent dark bubble alpha", ColorMath.alpha(darkPalette.fillArgb) in 180..235)
        assertTrue("Expected high contrast auto-adjusted ink >= 4.5, got ${darkPalette.contrastRatio}", darkPalette.contrastRatio >= 4.5f)
    }

    @Test
    fun freeVerticalTextColumnsMergeAndFitHorizontallyInsideSyntheticBubble() {
        val cols = listOf(
            TextBox("c3", RectF2(40f, 30f, 70f, 210f), isVertical = true, rawText = "んだ"),
            TextBox("c1", RectF2(120f, 30f, 150f, 210f), isVertical = true, rawText = "逃げるな"),
            TextBox("c2", RectF2(80f, 30f, 110f, 210f), isVertical = true, rawText = "今すぐ")
        )
        val ordered = VerticalColumnGrouper.orderColumns(cols, TextOrientation.VERTICAL_CJK, SourceLanguage.JAPANESE)
        assertEquals("逃げるな今すぐんだ", VerticalColumnGrouper.mergeColumnsToSentence(ordered, SourceLanguage.JAPANESE))

        val syntheticBubble = RectF2(12f, 12f, 240f, 230f)
        val fit = TypesettingMath.fitText(
            text = "لا تهرب الآن فوراً!",
            textBoundsRect = syntheticBubble,
            bubbleRect = syntheticBubble,
            backgroundType = BackgroundType.FREE_TRANSPARENT,
            allowSmartExpand = true
        )
        assertTrue("Expected zero overflow inside FREE_TRANSPARENT bubble", fit.fitsWithoutOverflow)
        assertEquals(0f, fit.overflowRatio, 0.001f)
    }
}
