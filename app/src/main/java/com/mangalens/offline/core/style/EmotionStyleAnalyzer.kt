package com.mangalens.offline.core.style

import com.mangalens.offline.core.model.EmotionTone
import com.mangalens.offline.core.model.FontStylePreset
import kotlin.math.roundToInt

data class EmotionStyleProfile(
    val tone: EmotionTone,
    val preset: FontStylePreset,
    val fontScaleMultiplier: Float,
    val strokeWidthBoostPx: Float,
    val letterSpacingEm: Float,
    val preferDropShadow: Boolean,
    val syntheticBubbleAlpha: Int,
    val borderWidthPx: Float,
    val dashedBorder: Boolean,
    val emphaticBorder: Boolean
)

data class AdaptiveBubblePalette(
    val sampledBgArgb: Int,
    val fillArgb: Int,
    val borderArgb: Int,
    val recommendedTextColorArgb: Int,
    val recommendedStrokeColorArgb: Int?,
    val contrastRatio: Float
)

/**
 * Pure-Kotlin analyzer for:
 * 1. Detecting manga dialogue emotional tone (anger, shouting, whispering, excited, sad, narration)
 *    from source/translated text cues and extracted ink color.
 * 2. Generating harmonious semi-transparent speech bubble palettes sampled from the surrounding
 *    background pixels (Color Sampling) for free/transparent vertical text without a bubble.
 */
object EmotionStyleAnalyzer {

    private val angerKeywords = listOf(
        "💢", "怒", "許さない", "ばか", "バカ", "くそ", "クソ", "ぶっ", "殺", "うるさい", "黙れ", "ふざけるな",
        "غاضب", "تباً", "تبا", "اللعنة", "لعنة", "اصمت", "اخرس", "سأقضي", "لا يمكن أن أسامح", "أحمق", "مقرف",
        "damn", "bastard", "shut up", "unforgivable", "idiot", "angry", "kill you", "fool"
    )

    private val shoutKeywords = listOf(
        "逃げるな", "覚悟", "危ない", "待ってくれ", "待って", "行くぞ", "やめろ", "助けて", "なんだと", "敵だ",
        "ドカン", "バン", "ゴゴゴ", "ザクッ", "ギャー",
        "انتظر", "احترس", "اهرب", "استعد", "ساعدني", "خطر", "لا تستسلم", "لا تهرب", "دوي", "هدير", "العدو",
        "wait!", "watch out", "run away", "help me", "don't give up", "stop!", "boom", "rumble", "no way!"
    )

    private val whisperKeywords = listOf(
        "小声", "ひそひそ", "ささや", "つぶや", "…", "...", "……",
        "همس", "بهدوء", "سراً", "سرا", "بصوت منخفض", "لا أحد", "أرجوك بهدوء",
        "whisper", "quietly", "psst", "shh", "secretly", "softly"
    )

    private val excitedKeywords = listOf(
        "♪", "♥", "❤", "✨", "すごい", "やった", "大好き", "最高", "ありがとう",
        "مذهل", "نجحنا", "أحبك", "رائع", "يا سلام", "شكراً",
        "amazing", "we did it", "love you", "awesome", "yay", "thank you"
    )

    private val sadKeywords = listOf(
        "ごめんなさい", "悲しい", "辛い", "泣", "涙",
        "آسف", "حزين", "وداعاً", "وداعا", "دموع", "ألم",
        "sorry", "sad", "tears", "goodbye", "pain", "hurts"
    )

    fun detectEmotion(
        originalText: String,
        translatedText: String,
        inkColorArgb: Int = ColorMath.rgb(17, 24, 39),
        isSfx: Boolean = false
    ): EmotionTone {
        val combined = "$originalText $translatedText".trim()
        if (combined.isEmpty()) return EmotionTone.NEUTRAL
        val lower = combined.lowercase()

        val r = ColorMath.red(inkColorArgb)
        val g = ColorMath.green(inkColorArgb)
        val b = ColorMath.blue(inkColorArgb)
        val isCrimsonInk = r > 175 && g < 90 && b < 105

        val exclamationCount = combined.count { it == '!' || it == '！' }
        val hasQuestionExclaim = combined.contains("!?") || combined.contains("?!") ||
            combined.contains("！？") || combined.contains("？！") || combined.contains("!؟")
        val hasEllipsis = combined.contains("...") || combined.contains("…")
        val isParenthetical = (originalText.startsWith("（") && originalText.endsWith("）")) ||
            (originalText.startsWith("(") && originalText.endsWith(")")) ||
            (translatedText.startsWith("(") && translatedText.endsWith(")"))

        val latinLetters = translatedText.filter { it in 'a'..'z' || it in 'A'..'Z' }
        val isAllCapsShout = latinLetters.length >= 4 && latinLetters.all { it.isUpperCase() }

        return when {
            angerKeywords.any { lower.contains(it.lowercase()) } ||
                (isCrimsonInk && (exclamationCount >= 1 || hasQuestionExclaim || isSfx)) -> EmotionTone.ANGER
            hasEllipsis && exclamationCount == 0 && !hasQuestionExclaim -> EmotionTone.WHISPER
            whisperKeywords.any { lower.contains(it.lowercase()) } && exclamationCount == 0 -> EmotionTone.WHISPER
            isParenthetical && exclamationCount == 0 -> EmotionTone.WHISPER
            excitedKeywords.any { lower.contains(it.lowercase()) } -> EmotionTone.EXCITED
            sadKeywords.any { lower.contains(it.lowercase()) } && exclamationCount <= 1 -> EmotionTone.SAD
            exclamationCount >= 2 || hasQuestionExclaim || isAllCapsShout ||
                shoutKeywords.any { lower.contains(it.lowercase()) } || (isSfx && exclamationCount >= 1) -> EmotionTone.SHOUTING
            exclamationCount == 1 -> EmotionTone.SHOUTING
            else -> EmotionTone.NEUTRAL
        }
    }

    fun profileFor(tone: EmotionTone, isFreeText: Boolean = false): EmotionStyleProfile {
        return when (tone) {
            EmotionTone.ANGER -> EmotionStyleProfile(
                tone = tone,
                preset = FontStylePreset.HEAVY_ANGER,
                fontScaleMultiplier = 1.07f,
                strokeWidthBoostPx = 2.0f,
                letterSpacingEm = 0.02f,
                preferDropShadow = true,
                syntheticBubbleAlpha = if (isFreeText) 224 else 242,
                borderWidthPx = 3.2f,
                dashedBorder = false,
                emphaticBorder = true
            )
            EmotionTone.SHOUTING -> EmotionStyleProfile(
                tone = tone,
                preset = FontStylePreset.BOLD_SHOUT,
                fontScaleMultiplier = 1.06f,
                strokeWidthBoostPx = 1.6f,
                letterSpacingEm = 0.015f,
                preferDropShadow = true,
                syntheticBubbleAlpha = if (isFreeText) 220 else 240,
                borderWidthPx = 2.6f,
                dashedBorder = false,
                emphaticBorder = false
            )
            EmotionTone.WHISPER -> EmotionStyleProfile(
                tone = tone,
                preset = FontStylePreset.LIGHT_WHISPER,
                fontScaleMultiplier = 0.85f,
                strokeWidthBoostPx = 0.0f,
                letterSpacingEm = 0.04f,
                preferDropShadow = false,
                syntheticBubbleAlpha = if (isFreeText) 196 else 218,
                borderWidthPx = 1.5f,
                dashedBorder = true,
                emphaticBorder = false
            )
            EmotionTone.EXCITED -> EmotionStyleProfile(
                tone = tone,
                preset = FontStylePreset.BOLD_SHOUT,
                fontScaleMultiplier = 1.03f,
                strokeWidthBoostPx = 0.8f,
                letterSpacingEm = 0.01f,
                preferDropShadow = true,
                syntheticBubbleAlpha = if (isFreeText) 216 else 238,
                borderWidthPx = 2.2f,
                dashedBorder = false,
                emphaticBorder = false
            )
            EmotionTone.SAD -> EmotionStyleProfile(
                tone = tone,
                preset = FontStylePreset.ITALIC_THOUGHT,
                fontScaleMultiplier = 0.94f,
                strokeWidthBoostPx = 0.0f,
                letterSpacingEm = 0.02f,
                preferDropShadow = false,
                syntheticBubbleAlpha = if (isFreeText) 204 else 228,
                borderWidthPx = 1.6f,
                dashedBorder = false,
                emphaticBorder = false
            )
            EmotionTone.NARRATION -> EmotionStyleProfile(
                tone = tone,
                preset = FontStylePreset.NORMAL,
                fontScaleMultiplier = 0.96f,
                strokeWidthBoostPx = 0.0f,
                letterSpacingEm = 0.01f,
                preferDropShadow = false,
                syntheticBubbleAlpha = if (isFreeText) 222 else 240,
                borderWidthPx = 1.8f,
                dashedBorder = false,
                emphaticBorder = false
            )
            EmotionTone.NEUTRAL -> EmotionStyleProfile(
                tone = tone,
                preset = FontStylePreset.NORMAL,
                fontScaleMultiplier = 1.0f,
                strokeWidthBoostPx = 0.0f,
                letterSpacingEm = 0f,
                preferDropShadow = false,
                syntheticBubbleAlpha = if (isFreeText) 212 else 235,
                borderWidthPx = 1.8f,
                dashedBorder = false,
                emphaticBorder = false
            )
        }
    }

    /**
     * Samples the surrounding background pixels around free/transparent vertical text and
     * constructs an elegant semi-transparent speech bubble palette harmonious with the artwork
     * while guaranteeing strong WCAG readability (>= 4.5:1).
     */
    fun sampleAdaptiveBubbleColors(
        ringColors: List<Int>,
        preferredInkColorArgb: Int,
        tone: EmotionTone = EmotionTone.NEUTRAL
    ): AdaptiveBubblePalette {
        val sampledBg = ColorMath.medianRgb(ringColors, ColorMath.rgb(245, 246, 250))
        val bgLum = ColorMath.luminance(sampledBg)
        val profile = profileFor(tone, isFreeText = true)

        // Blend slightly toward clean paper-white (for light scenes) or deep slate (for dark scenes)
        // so the generated bubble feels native to the page yet crisp and readable.
        val tintTarget = if (bgLum >= 0.42) {
            ColorMath.rgb(252, 252, 254)
        } else {
            ColorMath.rgb(18, 22, 34)
        }
        val blendRatio = when (tone) {
            EmotionTone.WHISPER -> 0.58f
            EmotionTone.ANGER -> 0.72f
            else -> 0.65f
        }
        val opaqueFill = lerpRgb(sampledBg, tintTarget, blendRatio)
        val fillArgb = ColorMath.argb(
            profile.syntheticBubbleAlpha,
            ColorMath.red(opaqueFill),
            ColorMath.green(opaqueFill),
            ColorMath.blue(opaqueFill)
        )

        // Harmonious subtle border: accent-tinted for anger/shouting, otherwise darkened/lightened sampled hue
        val borderBase = when (tone) {
            EmotionTone.ANGER -> ColorMath.rgb(220, 38, 38)
            EmotionTone.SHOUTING -> if (bgLum >= 0.42) ColorMath.rgb(30, 41, 59) else ColorMath.rgb(250, 204, 21)
            EmotionTone.EXCITED -> ColorMath.rgb(14, 165, 233)
            else -> if (bgLum >= 0.42) {
                lerpRgb(sampledBg, ColorMath.rgb(30, 41, 59), 0.48f)
            } else {
                lerpRgb(sampledBg, ColorMath.rgb(226, 232, 240), 0.48f)
            }
        }
        val borderArgb = ColorMath.argb(
            if (tone == EmotionTone.WHISPER) 165 else 210,
            ColorMath.red(borderBase),
            ColorMath.green(borderBase),
            ColorMath.blue(borderBase)
        )

        // Preserve extracted ink color if it has good contrast against the synthesized bubble;
        // otherwise select the best high-contrast foreground color and add a protective stroke if needed.
        val rawContrast = ColorMath.contrastRatio(preferredInkColorArgb, opaqueFill)
        val finalTextColor = if (rawContrast >= 4.5f) {
            preferredInkColorArgb
        } else {
            ColorMath.bestTextColorFor(opaqueFill)
        }
        val finalContrast = ColorMath.contrastRatio(finalTextColor, opaqueFill)
        val strokeColor = if (finalContrast < 5.5f || tone == EmotionTone.ANGER || tone == EmotionTone.SHOUTING) {
            ColorMath.ensureReadableStroke(finalTextColor, opaqueFill, 7.0f)
                ?: if (tone == EmotionTone.ANGER && ColorMath.luminance(finalTextColor) < 0.4) {
                    ColorMath.argb(220, 255, 255, 255)
                } else null
        } else null

        val effectiveContrast = maxOf(
            finalContrast,
            strokeColor?.let { ColorMath.contrastRatio(finalTextColor, it) } ?: finalContrast
        )

        return AdaptiveBubblePalette(
            sampledBgArgb = sampledBg,
            fillArgb = fillArgb,
            borderArgb = borderArgb,
            recommendedTextColorArgb = finalTextColor,
            recommendedStrokeColorArgb = strokeColor,
            contrastRatio = effectiveContrast
        )
    }

    private fun lerpRgb(c1: Int, c2: Int, t: Float): Int {
        val clamped = t.coerceIn(0f, 1f)
        val r = (ColorMath.red(c1) + (ColorMath.red(c2) - ColorMath.red(c1)) * clamped).roundToInt()
        val g = (ColorMath.green(c1) + (ColorMath.green(c2) - ColorMath.green(c1)) * clamped).roundToInt()
        val b = (ColorMath.blue(c1) + (ColorMath.blue(c2) - ColorMath.blue(c1)) * clamped).roundToInt()
        return ColorMath.rgb(r, g, b)
    }
}
