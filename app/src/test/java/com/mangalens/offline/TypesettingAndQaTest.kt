package com.mangalens.offline

import com.mangalens.offline.core.model.BackgroundType
import com.mangalens.offline.core.model.RectF2
import com.mangalens.offline.core.qa.QaEvaluator
import com.mangalens.offline.core.style.ColorMath
import com.mangalens.offline.core.style.TypesettingMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypesettingAndQaTest {

    @Test
    fun medianRgbIgnoresExtremeAntiAliasedOutliers() {
        val darkInk = ColorMath.rgb(20, 20, 25)
        val fringe = ColorMath.rgb(240, 240, 240)
        val samples = listOf(darkInk, darkInk, darkInk, darkInk, fringe)
        assertEquals(darkInk, ColorMath.medianRgb(samples))
    }

    @Test
    fun binarySearchFitAchievesZeroOverflowInsideSolidBubble() {
        val bubble = RectF2(50f, 50f, 320f, 240f)
        val innerText = bubble.inset(26f, 24f)
        val fit = TypesettingMath.fitText(
            text = "لا تستسلم يا سينباي! نحن جميعاً نؤمن بك وبقوة النقابة!",
            textBoundsRect = innerText,
            bubbleRect = bubble,
            backgroundType = BackgroundType.SOLID_BUBBLE,
            allowSmartExpand = true
        )
        assertTrue("Expected zero overflow, got ${fit.overflowRatio}", fit.fitsWithoutOverflow)
        assertEquals(0f, fit.overflowRatio, 0.001f)
        assertTrue(fit.lines.isNotEmpty())
    }

    @Test
    fun qaEvaluatorPassesSynthetic100SampleContrastAndContainment() {
        val report = QaEvaluator.evaluate(
            activeLayers = emptyList(),
            heapBeforeMb = 24.0,
            heapAfterMb = 26.5,
            pagesStressTested = 50
        )
        assertTrue("QA report should pass all checks: $report", report.passedAll)
        assertEquals(100, report.samplesChecked)
        assertTrue(report.minContrastRatio >= 4.5f)
        assertEquals(0f, report.maxOverflowPercent, 0.01f)
    }
}
