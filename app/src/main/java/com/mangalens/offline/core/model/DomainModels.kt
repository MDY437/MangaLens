package com.mangalens.offline.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class TargetLanguage(val code: String, val displayAr: String, val displayEn: String, val isRtl: Boolean) {
    ARABIC("ar", "العربية (RTL)", "Arabic (RTL)", true),
    ENGLISH("en", "الإنجليزية (LTR)", "English (LTR)", false)
}

@Serializable
enum class SourceLanguage(val code: String, val displayAr: String, val displayEn: String) {
    AUTO("auto", "كشف تلقائي", "Auto Detect"),
    JAPANESE("ja", "يابانية (عمودي)", "Japanese (Vertical)"),
    KOREAN("ko", "كورية", "Korean"),
    CHINESE("zh", "صينية", "Chinese"),
    ENGLISH("en", "إنجليزية", "English"),
    ARABIC("ar", "عربية", "Arabic"),
    SPANISH("es", "إسبانية", "Spanish"),
    RUSSIAN("ru", "روسية", "Russian")
}

@Serializable
enum class TextOrientation {
    VERTICAL_CJK,
    HORIZONTAL_LTR,
    HORIZONTAL_RTL,
    MIXED
}

@Serializable
enum class BackgroundType {
    SOLID_BUBBLE,
    GRADIENT,
    RAW_ART_SFX,
    FREE_TRANSPARENT
}

@Serializable
enum class EmotionTone(val displayAr: String, val displayEn: String) {
    NEUTRAL("محايد", "Neutral"),
    ANGER("غضب", "Anger"),
    SHOUTING("صراخ", "Shouting"),
    WHISPER("همس", "Whisper"),
    EXCITED("حماس", "Excited"),
    SAD("حزن", "Sad"),
    NARRATION("سرد", "Narration")
}

@Serializable
enum class FontStylePreset {
    NORMAL,
    BOLD_SHOUT,
    HEAVY_ANGER,
    LIGHT_WHISPER,
    ITALIC_THOUGHT
}

@Serializable
enum class PipelineStage(val step: Int, val labelAr: String, val labelEn: String) {
    IDLE(0, "جاهز", "Ready"),
    PRE_PROCESSING(1, "1. التطبيع والفحص المسبق و pHash", "1. Pre-Processing & pHash"),
    DETECTION(2, "2. كشف الفقاعات والأعمدة والرموز", "2. Dual-Track Detection & Layout"),
    OCR(3, "3. التعرف على النص محلياً (OCR)", "3. Offline OCR & Column Merge"),
    TRANSLATION(4, "4. الترجمة المحلية وحماية الرموز", "4. Offline Translation & Glossary"),
    INPAINTING(5, "5. استخراج الستايل والمسح النظيف", "5. Style Extraction & Inpainting"),
    TYPESETTING(6, "6. إعادة الصياغة الأفقية والرسم", "6. Adaptive RTL/LTR Typesetting"),
    DONE(6, "مكتمل 100% محلياً", "Completed 100% Offline"),
    CANCELLED(0, "تم الإلغاء", "Cancelled"),
    ERROR(0, "خطأ", "Error")
}

@Serializable
data class PointF2(val x: Float, val y: Float)

@Serializable
data class RectF2(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val area: Float get() = width * height
    val aspectRatio: Float get() = if (width > 0f) height / width else 0f

    fun contains(px: Float, py: Float): Boolean =
        px >= left && px <= right && py >= top && py <= bottom

    fun inset(dx: Float, dy: Float): RectF2 = RectF2(
        left = left + dx,
        top = top + dy,
        right = (right - dx).coerceAtLeast(left + dx),
        bottom = (bottom - dy).coerceAtLeast(top + dy)
    )

    fun expand(dx: Float, dy: Float, bounds: RectF2): RectF2 = RectF2(
        left = (left - dx).coerceAtLeast(bounds.left),
        top = (top - dy).coerceAtLeast(bounds.top),
        right = (right + dx).coerceAtMost(bounds.right),
        bottom = (bottom + dy).coerceAtMost(bounds.bottom)
    )
}

@Serializable
data class TextBox(
    val id: String,
    val rect: RectF2,
    val angleDeg: Float = 0f,
    val isVertical: Boolean = false,
    val columnIndex: Int = 0,
    val rawText: String = "",
    val confidence: Float = 1f
)

@Serializable
data class EmojiLayer(
    val id: String,
    val symbol: String,
    val token: String,
    val rect: RectF2,
    val colorArgb: Int = 0xFFE11D48.toInt(),
    val isGraphicSfx: Boolean = false
)

@Serializable
data class ExtractedStyle(
    val textColorArgb: Int = 0xFF111827.toInt(),
    val backgroundColorArgb: Int = 0xFFFFFFFF.toInt(),
    val gradientEndColorArgb: Int? = null,
    val strokeColorArgb: Int? = null,
    val strokeWidthPx: Float = 0f,
    val hasShadow: Boolean = false,
    val shadowColorArgb: Int = 0x88000000.toInt(),
    val shadowOffsetX: Float = 2f,
    val shadowOffsetY: Float = 2f,
    val backgroundType: BackgroundType = BackgroundType.SOLID_BUBBLE,
    val contrastRatio: Float = 18f,
    val emotionTone: EmotionTone = EmotionTone.NEUTRAL,
    val fontStylePreset: FontStylePreset = FontStylePreset.NORMAL,
    val isSyntheticBubble: Boolean = false,
    val bubbleFillColorArgb: Int? = null,
    val bubbleBorderColorArgb: Int? = null,
    val letterSpacingEm: Float = 0f,
    val fontScaleMultiplier: Float = 1.0f
)

@Serializable
enum class LayerStatus {
    OK,
    FAILED_OCR,
    FAILED_TRANSLATION,
    EMPTY
}

@Serializable
data class BubbleLayer(
    val id: String,
    val bubbleRect: RectF2,
    val textBoundsRect: RectF2,
    val polygon: List<PointF2> = emptyList(),
    val columns: List<TextBox> = emptyList(),
    val orientation: TextOrientation = TextOrientation.VERTICAL_CJK,
    val detectedSourceLang: SourceLanguage = SourceLanguage.JAPANESE,
    val originalText: String = "",
    val protectedText: String = "",
    val translatedText: String = "",
    val finalText: String = "",
    val targetLanguage: TargetLanguage = TargetLanguage.ARABIC,
    val fontSizeSp: Float = 22f,
    val minFontSizeSp: Float = 11f,
    val maxFontSizeSp: Float = 42f,
    val wrappedLines: List<String> = emptyList(),
    val expandedInsideBubble: Boolean = false,
    val overflowRatio: Float = 0f,
    val style: ExtractedStyle = ExtractedStyle(),
    val emojis: List<EmojiLayer> = emptyList(),
    val hidden: Boolean = false,
    val userEdited: Boolean = false,
    val isSfx: Boolean = false,
    val isFreeText: Boolean = false,
    val emotionTone: EmotionTone = EmotionTone.NEUTRAL,
    val status: LayerStatus = LayerStatus.OK,
    val errorReason: String? = null
) {
    val isFailed: Boolean get() = status != LayerStatus.OK
    val displayText: String get() = finalText.ifBlank { translatedText }.trim()
}

@Serializable
data class ProjectLayerJson(
    val projectId: String,
    val title: String,
    val sourcePath: String,
    val exportedImagePath: String? = null,
    val pHashHex: String,
    val width: Int,
    val height: Int,
    val globalOrientation: TextOrientation,
    val targetLanguage: TargetLanguage,
    val cacheHit: Boolean = false,
    val processingTimeMs: Long = 0L,
    val peakHeapMb: Double = 0.0,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
    val layers: List<BubbleLayer> = emptyList(),
    val notes: String = ""
)

@Serializable
data class GlossaryEntry(
    val id: String,
    val sourceTerm: String,
    val targetArabic: String,
    val targetEnglish: String,
    val category: String = "character", // character, title, guild, skill, sfx
    val locked: Boolean = true
)

@Serializable
data class QaCheckItem(
    val id: String,
    val titleAr: String,
    val titleEn: String,
    val detailAr: String,
    val detailEn: String,
    val passed: Boolean,
    val metricValue: String
)

@Serializable
data class QaReport(
    val timestampMs: Long = System.currentTimeMillis(),
    val items: List<QaCheckItem>,
    val samplesChecked: Int,
    val maxOverflowPercent: Float,
    val minContrastRatio: Float,
    val avgContrastRatio: Float,
    val heapBeforeMb: Double,
    val heapAfterMb: Double,
    val heapDeltaMb: Double,
    val pagesStressTested: Int,
    val passedAll: Boolean
)
