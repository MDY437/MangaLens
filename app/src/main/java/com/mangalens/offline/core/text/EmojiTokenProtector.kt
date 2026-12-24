package com.mangalens.offline.core.text

import com.mangalens.offline.core.model.EmojiLayer
import com.mangalens.offline.core.model.RectF2

data class ProtectedTextResult(
    val textWithTokens: String,
    val extractedTokens: List<Pair<String, String>>, // (token, symbol)
    val emojiLayers: List<EmojiLayer>
)

/**
 * Isolates emojis and expressive manga graphic symbols (♥, !?, 💢, ♪, ★, etc.)
 * into safe placeholder tokens ([EMO_1], [EMO_2]...) before translation and restores
 * them into their logical positions afterward so they are never deleted or reversed.
 */
object EmojiTokenProtector {

    private val mangaSymbolsRegex = Regex(
        """(?:[!?！？]{2,}|[♥♡★☆♪♫💢💦✨🔥⚡❗❓❤💕💖💔⭐💫💥]|[\uD83C-\uDBFF\uDC00-\uDFFF]+(?:\uFE0F|\u200D[\uD83C-\uDBFF\uDC00-\uDFFF]+)*)"""
    )

    fun protect(text: String, bubbleRect: RectF2 = RectF2(0f, 0f, 100f, 100f), idPrefix: String = "emo"): ProtectedTextResult {
        if (text.isEmpty()) return ProtectedTextResult("", emptyList(), emptyList())

        val tokens = mutableListOf<Pair<String, String>>()
        val layers = mutableListOf<EmojiLayer>()
        var index = 1

        val replaced = mangaSymbolsRegex.replace(text) { match ->
            val symbol = match.value
            val token = "[EMO_$index]"
            tokens.add(token to symbol)

            val layerSize = (bubbleRect.height * 0.14f).coerceIn(18f, 44f)
            val rightX = (bubbleRect.right - 10f - (index - 1) * (layerSize + 4f)).coerceAtLeast(bubbleRect.left)
            val topY = (bubbleRect.top + 8f).coerceAtMost((bubbleRect.bottom - layerSize).coerceAtLeast(bubbleRect.top))
            val color = when {
                symbol.contains('♥') || symbol.contains('♡') || symbol.contains('❤') || symbol.contains("💢") -> 0xFFE11D48.toInt()
                symbol.contains('♪') || symbol.contains('♫') -> 0xFF0284C7.toInt()
                symbol.contains('★') || symbol.contains('☆') || symbol.contains('✨') -> 0xFFD97706.toInt()
                else -> 0xFF111827.toInt()
            }

            layers.add(
                EmojiLayer(
                    id = "${idPrefix}_$index",
                    symbol = symbol,
                    token = token,
                    rect = RectF2(rightX - layerSize, topY, rightX, topY + layerSize),
                    colorArgb = color,
                    isGraphicSfx = symbol.contains("!?") || symbol.contains("！？") || symbol.contains("!!")
                )
            )
            index++
            " $token "
        }

        val cleaned = replaced.replace(Regex("\\s+"), " ").trim()
        return ProtectedTextResult(cleaned, tokens, layers)
    }

    /**
     * Restores [EMO_n] tokens back to their exact graphic symbols.
     * For RTL Arabic, ensures punctuation combos like !? stay visually cohesive.
     */
    fun restore(translatedText: String, tokens: List<Pair<String, String>>, isRtl: Boolean): String {
        var result = translatedText
        for ((token, symbol) in tokens) {
            val safeSymbol = if (isRtl && symbol.all { it == '!' || it == '?' || it == '！' || it == '？' }) {
                "\u2066$symbol\u2069" // Left-to-right isolate so "!?" doesn't invert awkwardly in RTL
            } else {
                symbol
            }
            if (result.contains(token)) {
                result = result.replace(token, safeSymbol)
            } else {
                // If an ML translator dropped the token, re-attach at the end so it is never lost
                result = "$result $safeSymbol".trim()
            }
        }
        return result.replace(Regex("\\s+"), " ").trim()
    }
}
