package com.mangalens.offline.core.text

import com.mangalens.offline.core.model.GlossaryEntry
import com.mangalens.offline.core.model.TargetLanguage

data class MaskedGlossaryResult(
    val maskedText: String,
    val replacements: List<Pair<String, String>> // (placeholder, targetTerm)
)

/**
 * Character Lock & Fixed Glossary engine.
 * Locks names, titles, honorifics (Senpai, Guild, technique names) before translation
 * and restores the exact user-locked target strings afterward.
 */
object GlossaryEngine {

    val defaultEntries: List<GlossaryEntry> = listOf(
        GlossaryEntry("g1", "先輩", "سينباي", "Senpai", "title"),
        GlossaryEntry("g2", "センパイ", "سينباي", "Senpai", "title"),
        GlossaryEntry("g3", "Senpai", "سينباي", "Senpai", "title"),
        GlossaryEntry("g4", "先生", "سينسي", "Sensei", "title"),
        GlossaryEntry("g5", "ギルド", "النقابة", "Guild", "guild"),
        GlossaryEntry("g6", "Guild", "النقابة", "Guild", "guild"),
        GlossaryEntry("g7", "魔王", "ملك الشياطين", "Demon King", "character"),
        GlossaryEntry("g8", "勇者", "البطل", "Hero", "character"),
        GlossaryEntry("g9", "必殺技", "التقنية القاضية", "Ultimate Technique", "skill"),
        GlossaryEntry("g10", "선배", "سينباي", "Sunbae", "title"),
        GlossaryEntry("g11", "길드", "النقابة", "Guild", "guild"),
        GlossaryEntry("g12", "宗门", "الطائفة", "Sect", "guild")
    )

    fun maskBeforeTranslation(
        text: String,
        entries: List<GlossaryEntry>,
        targetLanguage: TargetLanguage
    ): MaskedGlossaryResult {
        if (text.isBlank() || entries.isEmpty()) return MaskedGlossaryResult(text, emptyList())

        val active = entries
            .filter { it.locked && it.sourceTerm.isNotBlank() }
            .sortedByDescending { it.sourceTerm.length }

        var working = text
        val replacements = mutableListOf<Pair<String, String>>()
        var counter = 1

        for (entry in active) {
            val pattern = if (entry.sourceTerm.all { it.isLetterOrDigit() && it.code < 128 }) {
                Regex("\\b${Regex.escape(entry.sourceTerm)}\\b", RegexOption.IGNORE_CASE)
            } else {
                Regex(Regex.escape(entry.sourceTerm), RegexOption.IGNORE_CASE)
            }
            if (pattern.containsMatchIn(working)) {
                val placeholder = "[GLS_$counter]"
                val target = if (targetLanguage == TargetLanguage.ARABIC) {
                    entry.targetArabic
                } else {
                    entry.targetEnglish
                }
                working = pattern.replace(working, " $placeholder ")
                replacements.add(placeholder to target)
                counter++
            }
        }

        return MaskedGlossaryResult(working.replace(Regex("\\s+"), " ").trim(), replacements)
    }

    fun restoreAfterTranslation(text: String, replacements: List<Pair<String, String>>): String {
        var result = text
        for ((placeholder, target) in replacements) {
            result = result.replace(placeholder, target)
        }
        return result.replace(Regex("\\s+"), " ").trim()
    }
}
