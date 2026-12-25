package com.mangalens.offline.core.text

import com.mangalens.offline.core.model.GlossaryEntry
import com.mangalens.offline.core.model.SourceLanguage
import com.mangalens.offline.core.model.TargetLanguage

/**
 * 100% offline manga/manhwa dialogue translator with:
 * - Emoji protection ([EMO_1] tokens)
 * - Fixed Glossary + Character Lock
 * - Phrase-level CJK (JA/KO/ZH) and EN -> AR/EN built-in dictionary engine
 * - Optional Arabic light diacritics toggle
 * - Pluggable neural callback (for ONNX Runtime NLLB-200 / MADLAD model packs)
 */
object OfflineTranslator {

    private data class PhraseRule(
        val source: String,
        val ar: String,
        val en: String,
        val arDiacritics: String = ar
    )

    private val phrases: List<PhraseRule> = listOf(
        // Classic manga Japanese dialogue
        PhraseRule("待ってくれ", "انتظرني من فضلك", "Wait for me", "انْتَظِرْنِي مِنْ فَضْلِكَ"),
        PhraseRule("待ってください", "انتظر من فضلك", "Please wait", "انْتَظِرْ مِنْ فَضْلِكَ"),
        PhraseRule("待って", "انتظر", "Wait", "انْتَظِرْ"),
        PhraseRule("信じられない", "لا أصدق هذا", "I can't believe it", "لَا أُصَدِّقُ هَذَا"),
        PhraseRule("気をつけて", "احترس جيداً", "Be careful", "احْتَرِسْ جَيِّدًا"),
        PhraseRule("大丈夫ですか", "هل أنت بخير", "Are you okay", "هَلْ أَنْتَ بِخَيْرٍ"),
        PhraseRule("大丈夫だ", "لا تقلق، أنا بخير", "It's fine, I'm okay", "لَا تَقْلَقْ، أَنَا بِخَيْرٍ"),
        PhraseRule("大丈夫", "لا بأس", "It's okay", "لَا بَأْسَ"),
        PhraseRule("ありがとう", "شكراً جزيلاً", "Thank you", "شُكْرًا جَزِيلًا"),
        PhraseRule("ごめんなさい", "أنا آسف جداً", "I'm really sorry", "أَنَا آسِفٌ جِدًّا"),
        PhraseRule("すごい", "مذهل", "Amazing", "مُذْهِلٌ"),
        PhraseRule("やった", "نجحنا", "We did it", "نَجَحْنَا"),
        PhraseRule("逃げるな", "لا تهرب", "Don't run away", "لَا تَهْرُبْ"),
        PhraseRule("行くぞ", "لننطلق الآن", "Let's go now", "لِنَنْطَلِقِ الآنَ"),
        PhraseRule("覚悟しろ", "استعد للمواجهة", "Prepare yourself", "اسْتَعِدَّ لِلْمُوَاجَهَةِ"),
        PhraseRule("助けて", "ساعدني", "Help me", "سَاعِدْنِي"),
        PhraseRule("なんだと", "ماذا قلت", "What did you say", "مَاذَا قُلْتَ"),
        PhraseRule("本当ですか", "حقاً", "Really", "حَقًّا"),
        PhraseRule("本当", "حقيقة", "Truth", "حَقِيقَةٌ"),
        PhraseRule("好きだよ", "أحبك كثيراً", "I love you", "أُحِبُّكَ كَثِيرًا"),
        PhraseRule("大好き", "أحبك جداً", "I really love it", "أُحِبُّهُ جِدًّا"),
        PhraseRule("負けない", "لن أخسر أبداً", "I won't lose", "لَنْ أَخْسَرَ أَبَدًا"),
        PhraseRule("諦めるな", "لا تستسلم", "Don't give up", "لَا تَسْتَسْلِمْ"),
        PhraseRule("危ない", "خطر", "Watch out", "خَطَرٌ"),
        PhraseRule("約束する", "أعدك بذلك", "I promise", "أَعِدُكَ بِذَلِكَ"),
        PhraseRule("今日こそ", "اليوم بالتحديد", "Today for sure", "الْيَوْمَ بِالتَّحْدِيدِ"),
        PhraseRule("今すぐ", "الآن فوراً", "Right now", "الآنَ فَوْرًا"),
        PhraseRule("なぜ", "لماذا", "Why", "لِمَاذَا"),
        PhraseRule("誰だ", "من هناك", "Who is it", "مَنْ هُنَاكَ"),
        PhraseRule("敵だ", "إنه العدو", "It's the enemy", "إِنَّهُ الْعَدُوُّ"),
        PhraseRule("作戦", "الخطة", "The plan", "الْخُطَّةُ"),
        PhraseRule("力", "القوة", "Power", "الْقُوَّةُ"),
        PhraseRule("俺", "أنا", "I", "أَنَا"),
        PhraseRule("私", "أنا", "I", "أَنَا"),
        PhraseRule("お前", "أنت", "You", "أَنْتَ"),

        // SFX Japanese
        PhraseRule("ドカン", "دويّ", "BOOM", "دَوِيٌّ"),
        PhraseRule("ゴゴゴ", "هدير", "RUMBLE", "هَدِيرٌ"),
        PhraseRule("バン", "بانغ", "BANG", "بَانْغ"),
        PhraseRule("ドキドキ", "خفقان", "THUMP-THUMP", "خَفَقَانٌ"),
        PhraseRule("シュッ", "ووش", "SWOOSH", "وُوش"),
        PhraseRule("ザクッ", "طعن", "SLASH", "طَعْنٌ"),
        PhraseRule("ハッ", "هاه", "GASP", "هَاه"),

        // Korean Manhwa phrases
        PhraseRule("잠깐만", "انتظر لحظة", "Wait a moment", "انْتَظِرْ لَحْظَةً"),
        PhraseRule("정말이야", "هل هذا حقيقي", "Is that true", "هَلْ هَذَا حَقِيقِيٌّ"),
        PhraseRule("괜찮아", "لا بأس أنا بخير", "It's okay", "لَا بَأْسَ أَنَا بِخَيْرٍ"),
        PhraseRule("위험해", "هذا خطر", "It's dangerous", "هَذَا خَطَرٌ"),
        PhraseRule("도망쳐", "اهرب فوراً", "Run away", "اهْرُبْ فَوْرًا"),
        PhraseRule("가자", "هيا بنا", "Let's go", "هَيَّا بِنَا"),
        PhraseRule("고마워", "شكراً لك", "Thank you", "شُكْرًا لَكَ"),
        PhraseRule("미안해", "أنا آسف", "I'm sorry", "أَنَا آسِفٌ"),
        PhraseRule("시작해", "لنبدأ", "Let's start", "لِنَبْدَأْ"),

        // Chinese Manhua phrases
        PhraseRule("等等我", "انتظرني", "Wait for me", "انْتَظِرْنِي"),
        PhraseRule("不可能", "مستحيل", "Impossible", "مُسْتَحِيلٌ"),
        PhraseRule("小心", "احذر", "Be careful", "احْذَرْ"),
        PhraseRule("别跑", "لا تهرب", "Don't run", "لَا تَهْرُبْ"),
        PhraseRule("没关系", "لا بأس", "No problem", "لَا بَأْسَ"),
        PhraseRule("谢谢", "شكراً", "Thanks", "شُكْرًا"),
        PhraseRule("开始吧", "لنبدأ الآن", "Let's begin", "لِنَبْدَأِ الآنَ"),
        PhraseRule("力量", "القوة", "Power", "الْقُوَّةُ"),

        // Common English manga phrases -> Arabic
        PhraseRule("wait for me", "انتظرني", "Wait for me", "انْتَظِرْنِي"),
        PhraseRule("don't give up", "لا تستسلم", "Don't give up", "لَا تَسْتَسْلِمْ"),
        PhraseRule("be careful", "احترس", "Be careful", "احْتَرِسْ"),
        PhraseRule("thank you", "شكراً لك", "Thank you", "شُكْرًا لَكَ"),
        PhraseRule("let's go", "لننطلق", "Let's go", "لِنَنْطَلِقْ"),
        PhraseRule("i believe", "أنا أؤمن", "I believe", "أَنَا أُؤْمِنُ"),
        PhraseRule("enemy", "العدو", "Enemy", "الْعَدُوُّ"),
        PhraseRule("power", "القوة", "Power", "الْقُوَّةُ"),
        PhraseRule("boom", "دويّ", "BOOM", "دَوِيٌّ"),
        PhraseRule("rumble", "هدير", "RUMBLE", "هَدِيرٌ")
    ).sortedByDescending { it.source.length }

    data class TranslationOutput(
        val protectedText: String,
        val rawTranslatedText: String,
        val finalText: String,
        val usedNeuralModel: Boolean
    )

    fun translate(
        sourceText: String,
        sourceLang: SourceLanguage,
        targetLang: TargetLanguage,
        glossary: List<GlossaryEntry>,
        enableArabicDiacritics: Boolean = false,
        neuralRunner: ((String, SourceLanguage, TargetLanguage) -> String?)? = null
    ): TranslationOutput {
        if (sourceText.isBlank()) {
            return TranslationOutput("", "", "", false)
        }

        // Step A: Protect emojis and graphic manga symbols as [EMO_n] tokens
        val protected = EmojiTokenProtector.protect(sourceText)

        // Step B: Lock glossary terms / character names as [GLS_n] tokens
        val masked = GlossaryEngine.maskBeforeTranslation(
            protected.textWithTokens,
            glossary,
            targetLang
        )

        // Step C: Attempt pluggable ONNX neural translator if loaded
        val neuralOut = neuralRunner?.invoke(masked.maskedText, sourceLang, targetLang)
        val rawTranslated = if (!neuralOut.isNullOrBlank()) {
            neuralOut
        } else {
            translateWithBuiltInEngine(masked.maskedText, sourceLang, targetLang, enableArabicDiacritics)
        }

        // Step D: Restore locked glossary entries and normalize prose punctuation
        val withGlossary = GlossaryEngine.restoreAfterTranslation(rawTranslated, masked.replacements)
        val normalizedProse = normalizePunctuation(withGlossary, targetLang)

        // Step E: Restore emojis/symbols verbatim in logical RTL/LTR order
        val final = EmojiTokenProtector.restore(
            normalizedProse,
            protected.extractedTokens,
            isRtl = targetLang.isRtl
        )

        return TranslationOutput(
            protectedText = protected.textWithTokens,
            rawTranslatedText = rawTranslated,
            finalText = final,
            usedNeuralModel = !neuralOut.isNullOrBlank()
        )
    }

    private fun translateWithBuiltInEngine(
        text: String,
        sourceLang: SourceLanguage,
        targetLang: TargetLanguage,
        enableDiacritics: Boolean
    ): String {
        var working = text
        var matchedAny = false

        // Keep existing tokens intact by temporarily spacing them
        working = working
            .replace("。", if (targetLang == TargetLanguage.ARABIC) "." else ".")
            .replace("、", if (targetLang == TargetLanguage.ARABIC) "،" else ",")

        for (rule in phrases.filter { ruleAppliesToSource(it, sourceLang) }) {
            val isAscii = rule.source.all { it.code < 128 }
            val regex = if (isAscii) {
                Regex("\\b${Regex.escape(rule.source)}\\b", RegexOption.IGNORE_CASE)
            } else {
                Regex(Regex.escape(rule.source))
            }
            if (regex.containsMatchIn(working)) {
                val replacement = when (targetLang) {
                    TargetLanguage.ARABIC -> if (enableDiacritics) rule.arDiacritics else rule.ar
                    TargetLanguage.ENGLISH -> rule.en
                }
                working = regex.replace(working, if (replacement.isEmpty()) " " else " $replacement ")
                matchedAny = true
            }
        }

        val collapsed = working.replace(Regex("\\s+"), " ")
            .replace(Regex("\\s+([.,،؛!؟?])"), "$1")
            .trim()

        return if (matchedAny || collapsed.contains("[EMO_") || collapsed.contains("[GLS_")) {
            collapsed
        } else {
            // Preserve unknown text transparently so user sees it and can edit in-place
            collapsed
        }
    }

    /**
     * Filters phrase rules so only rules whose source script matches the detected
     * source language are applied. Prevents e.g. Japanese phrase rules from mangling
     * Korean or Chinese text, and keeps word ordering intact.
     */
    private fun ruleAppliesToSource(rule: PhraseRule, sourceLang: SourceLanguage): Boolean {
        if (sourceLang == SourceLanguage.AUTO) return true
        val s = rule.source
        val hasHiraganaKatakana = s.any { it.code in 0x3040..0x30FF || it.code in 0xFF65..0xFF9F }
        val hasHangul = s.any { it.code in 0xAC00..0xD7AF || it.code in 0x1100..0x11FF || it.code in 0x3130..0x318F }
        val hasHan = s.any { it.code in 0x4E00..0x9FFF || it.code in 0x3400..0x4DBF }
        val hasLatin = s.any { it in 'A'..'Z' || it in 'a'..'z' }
        val hasCyrillic = s.any { it.code in 0x0400..0x04FF }
        val hasArabic = s.any { it.code in 0x0600..0x06FF }
        return when (sourceLang) {
            SourceLanguage.JAPANESE -> hasHiraganaKatakana || hasHan
            SourceLanguage.KOREAN -> hasHangul
            SourceLanguage.CHINESE -> hasHan && !hasHiraganaKatakana
            SourceLanguage.ENGLISH -> hasLatin && !hasHiraganaKatakana && !hasHangul && !hasHan
            SourceLanguage.RUSSIAN -> hasCyrillic
            SourceLanguage.SPANISH -> hasLatin && !hasCyrillic
            SourceLanguage.ARABIC -> hasArabic
            SourceLanguage.AUTO -> true
        }
    }

    private fun normalizePunctuation(text: String, targetLang: TargetLanguage): String {
        if (targetLang == TargetLanguage.ARABIC) {
            return text
                .replace("?", "؟")
                .replace(",", "،")
                .replace(";", "؛")
                .replace(Regex("\\s+([؟!،؛.])"), "$1")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
        return text
            .replace("؟", "?")
            .replace("،", ",")
            .replace("؛", ";")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
