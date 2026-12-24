package com.mangalens.offline

import com.mangalens.offline.core.model.SourceLanguage
import com.mangalens.offline.core.model.TargetLanguage
import com.mangalens.offline.core.text.EmojiTokenProtector
import com.mangalens.offline.core.text.GlossaryEngine
import com.mangalens.offline.core.text.OfflineTranslator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiAndGlossaryTest {

    @Test
    fun emojiProtectionPreservesSymbolsInRtlAndLtr() {
        val original = "待ってくれ!? ♥ 💢"
        val protected = EmojiTokenProtector.protect(original)
        assertTrue(protected.textWithTokens.contains("[EMO_1]"))
        assertTrue(protected.textWithTokens.contains("[EMO_2]"))
        assertTrue(protected.textWithTokens.contains("[EMO_3]"))
        assertEquals(3, protected.emojiLayers.size)

        val restoredAr = EmojiTokenProtector.restore("انتظرني [EMO_1] [EMO_2] [EMO_3]", protected.extractedTokens, isRtl = true)
        assertTrue(restoredAr.contains("!?"))
        assertTrue(restoredAr.contains("♥"))
        assertTrue(restoredAr.contains("💢"))
    }

    @Test
    fun offlineTranslatorAppliesGlossaryLockAndProtectsEmojis() {
        val outAr = OfflineTranslator.translate(
            sourceText = "先輩待ってくれ!?",
            sourceLang = SourceLanguage.JAPANESE,
            targetLang = TargetLanguage.ARABIC,
            glossary = GlossaryEngine.defaultEntries,
            enableArabicDiacritics = false
        )
        assertTrue("Expected locked term سينباي in: ${outAr.finalText}", outAr.finalText.contains("سينباي"))
        assertTrue("Expected translated phrase انتظرني in: ${outAr.finalText}", outAr.finalText.contains("انتظرني"))
        assertTrue("Expected preserved !? in: ${outAr.finalText}", outAr.finalText.contains("!?"))

        val outEn = OfflineTranslator.translate(
            sourceText = "ありがとう大好き♥",
            sourceLang = SourceLanguage.JAPANESE,
            targetLang = TargetLanguage.ENGLISH,
            glossary = GlossaryEngine.defaultEntries
        )
        assertTrue(outEn.finalText.contains("Thank you"))
        assertTrue(outEn.finalText.contains("♥"))
    }
}
