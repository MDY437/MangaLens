package com.mangalens.offline.core.layout

import com.mangalens.offline.core.model.SourceLanguage

/**
 * Per-block Unicode script identifier (Per-Block Lang ID).
 * Handles mixed-language manga pages (e.g. Japanese dialogue + English SFX + Arabic watermarks).
 */
object PerBlockLangId {
    fun detect(text: String): SourceLanguage {
        if (text.isBlank()) return SourceLanguage.JAPANESE

        var hiragana = 0
        var katakana = 0
        var hangul = 0
        var han = 0
        var arabic = 0
        var latin = 0

        for (ch in text) {
            val code = ch.code
            when {
                code in 0x3040..0x309F -> hiragana++
                code in 0x30A0..0x30FF || code in 0xFF65..0xFF9F -> katakana++
                code in 0xAC00..0xD7AF || code in 0x1100..0x11FF || code in 0x3130..0x318F -> hangul++
                code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF -> han++
                code in 0x0600..0x06FF || code in 0x0750..0x077F || code in 0xFE70..0xFEFF -> arabic++
                ch in 'A'..'Z' || ch in 'a'..'z' -> latin++
            }
        }

        val total = hiragana + katakana + hangul + han + arabic + latin
        if (total == 0) return SourceLanguage.JAPANESE

        return when {
            hiragana > 0 || katakana > 0 -> SourceLanguage.JAPANESE
            hangul > 0 && hangul >= han -> SourceLanguage.KOREAN
            han > 0 -> SourceLanguage.CHINESE
            arabic > 0 && arabic >= latin -> SourceLanguage.ARABIC
            latin > 0 -> SourceLanguage.ENGLISH
            else -> SourceLanguage.JAPANESE
        }
    }
}
