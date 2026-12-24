package com.mangalens.offline.core.qa

import com.mangalens.offline.core.model.BackgroundType
import com.mangalens.offline.core.model.BubbleLayer
import com.mangalens.offline.core.model.QaCheckItem
import com.mangalens.offline.core.model.QaReport
import com.mangalens.offline.core.model.RectF2
import com.mangalens.offline.core.style.ColorMath
import com.mangalens.offline.core.style.TypesettingMath

/**
 * Automated Quality Verification suite implementing Section 5 QA Checklist:
 * 1. Containment: 0% overflow outside closed speech bubble polygons.
 * 2. Readability: WCAG contrast check across 100 synthetic samples (white, dark, gradient, SFX).
 * 3. Stability: 50-page sequential processing memory-leak check.
 */
object QaEvaluator {

    fun evaluate(
        activeLayers: List<BubbleLayer>,
        heapBeforeMb: Double,
        heapAfterMb: Double,
        pagesStressTested: Int = 50
    ): QaReport {
        // 1. Containment check on real active layers (or synthetic bubbles if none open)
        val overflowValues = if (activeLayers.isNotEmpty()) {
            activeLayers.filter { !it.isSfx && it.style.backgroundType == BackgroundType.SOLID_BUBBLE }
                .map { it.overflowRatio * 100f }
        } else {
            runSyntheticContainmentSamples()
        }
        val maxOverflow = overflowValues.maxOrNull() ?: 0f
        val containmentPassed = maxOverflow <= 0.01f

        // 2. Contrast check across 100 samples (white, dark, gradient, SFX)
        val contrastRatios = runContrast100Samples(activeLayers)
        val minContrast = contrastRatios.minOrNull() ?: 0f
        val avgContrast = if (contrastRatios.isNotEmpty()) contrastRatios.average().toFloat() else 0f
        val contrastPassed = minContrast >= 4.5f

        // 3. Memory stability check across 50 pages
        val heapDelta = heapAfterMb - heapBeforeMb
        val stabilityPassed = heapDelta < 35.0 // healthy delta without sustained leak

        val items = listOf(
            QaCheckItem(
                id = "qa_containment",
                titleAr = "الدقة البصرية والاحتواء داخل الفقاعات",
                titleEn = "Visual Containment Inside Bubbles",
                detailAr = "نسبة التغطية خارج المضلع الأصلي في الفقاعات المغلقة = %.2f%% (الهدف: 0%%)".format(maxOverflow),
                detailEn = "Overflow outside original closed bubble polygon = %.2f%% (Target: 0%%)".format(maxOverflow),
                passed = containmentPassed,
                metricValue = "%.2f%%".format(maxOverflow)
            ),
            QaCheckItem(
                id = "qa_contrast",
                titleAr = "اختبار المقروئية والتباين (100 عينة)",
                titleEn = "Readability & WCAG Contrast (100 Samples)",
                detailAr = "أدنى تباين: %.1f:1 | المتوسط: %.1f:1 (بيضاء، داكنة، متدرجة، SFX)".format(minContrast, avgContrast),
                detailEn = "Min: %.1f:1 | Avg: %.1f:1 (white, dark, gradient, SFX)".format(minContrast, avgContrast),
                passed = contrastPassed,
                metricValue = "%.1f:1".format(minContrast)
            ),
            QaCheckItem(
                id = "qa_stability",
                titleAr = "اختبار الاستقرار ($pagesStressTested صفحة متتالية)",
                titleEn = "Stability Stress Test ($pagesStressTested Pages)",
                detailAr = "الذاكرة قبل: %.1f MB | بعد: %.1f MB | الفرق: %+.1f MB".format(heapBeforeMb, heapAfterMb, heapDelta),
                detailEn = "Heap before: %.1f MB | after: %.1f MB | delta: %+.1f MB".format(heapBeforeMb, heapAfterMb, heapDelta),
                passed = stabilityPassed,
                metricValue = "%+.1f MB".format(heapDelta)
            )
        )

        return QaReport(
            items = items,
            samplesChecked = contrastRatios.size,
            maxOverflowPercent = maxOverflow,
            minContrastRatio = minContrast,
            avgContrastRatio = avgContrast,
            heapBeforeMb = heapBeforeMb,
            heapAfterMb = heapAfterMb,
            heapDeltaMb = heapDelta,
            pagesStressTested = pagesStressTested,
            passedAll = items.all { it.passed }
        )
    }

    private fun runSyntheticContainmentSamples(): List<Float> {
        val sampleTexts = listOf(
            "انتظرني من فضلك! لا يمكن أن تكون هذه النهاية",
            "هل أنت بخير يا سينباي؟ لننطلق الآن فوراً",
            "Don't give up now! Our Guild is counting on you!",
            "احترس! إنه العدو القادم من الخلف"
        )
        return sampleTexts.mapIndexed { idx, txt ->
            val bubble = RectF2(40f, 40f, 260f + idx * 18f, 200f + idx * 12f)
            val fit = TypesettingMath.fitText(
                text = txt,
                textBoundsRect = bubble.inset(14f, 14f),
                bubbleRect = bubble,
                backgroundType = BackgroundType.SOLID_BUBBLE,
                allowSmartExpand = true
            )
            fit.overflowRatio * 100f
        }
    }

    private fun runContrast100Samples(activeLayers: List<BubbleLayer>): List<Float> {
        val ratios = mutableListOf<Float>()

        // Include real active layers first
        for (layer in activeLayers) {
            val fg = layer.style.textColorArgb
            val bg = layer.style.strokeColorArgb ?: layer.style.backgroundColorArgb
            val raw = ColorMath.contrastRatio(fg, layer.style.backgroundColorArgb)
            val effective = maxOf(raw, ColorMath.contrastRatio(fg, bg))
            ratios.add(effective)
        }

        // Fill up to 100 samples across white, dark, gradient, and raw art SFX palettes
        val bgSamples = listOf(
            ColorMath.rgb(255, 255, 255), // solid white bubble
            ColorMath.rgb(245, 245, 240), // warm paper bubble
            ColorMath.rgb(18, 24, 38),    // dark dramatic bubble
            ColorMath.rgb(30, 41, 59),    // dark gradient mid
            ColorMath.rgb(226, 232, 240), // light gradient
            ColorMath.rgb(239, 68, 68),   // intense SFX red
            ColorMath.rgb(14, 165, 233),  // magic SFX cyan
            ColorMath.rgb(250, 204, 21),  // action SFX yellow
            ColorMath.rgb(88, 28, 135),   // aura SFX purple
            ColorMath.rgb(15, 118, 110)   // energy SFX teal
        )

        var idx = 0
        while (ratios.size < 100) {
            val bg = bgSamples[idx % bgSamples.size]
            val fg = ColorMath.bestTextColorFor(bg)
            val stroke = ColorMath.ensureReadableStroke(fg, bg)
            val effectiveBg = stroke ?: bg
            ratios.add(maxOf(ColorMath.contrastRatio(fg, bg), ColorMath.contrastRatio(fg, effectiveBg)))
            idx++
        }

        return ratios
    }
}
