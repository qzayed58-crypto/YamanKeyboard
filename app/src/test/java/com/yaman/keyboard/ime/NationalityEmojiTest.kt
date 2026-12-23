package com.yaman.keyboard.ime

import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NationalityEmojiTest {
    private lateinit var lexicon: ArabicFunctionLexicon
    private lateinit var emojis: EmojiKeywordSuggestions

    private fun asset(name: String): File =
        listOf("src/main/assets", "app/src/main/assets")
            .map { File(it, name) }
            .first { it.isFile }

    @Before fun load() {
        val nationalities = asset("nationalities.tsv").readLines()
        lexicon = asset("arabic_function_words.tsv").useLines { lines ->
            ArabicFunctionLexicon.parse(lines, nationalities.asSequence())
        }
        ArabicFunctionLexicon.current = lexicon
        emojis = asset("emoji_keywords.tsv").useLines { EmojiKeywordSuggestions.parse(it) }
        EmojiKeywordSuggestions.current = emojis
    }

    @After fun unload() {
        ArabicFunctionLexicon.current = null
        EmojiKeywordSuggestions.current = null
    }

    @Test fun nationalityTakesNoPronounSingularOrPlural() {
        // الجنسية كاملة بلا ضمير أبداً، ولا حتى ياء ونون مع ضمير.
        val yemeni = lexicon.suggest("يمني", 80)
        assertTrue("يمني" in yemeni)
        assertTrue("يمنيين" in yemeni)
        assertFalse(yemeni.any { it.startsWith("يمنيين") && it != "يمنيين" })
        assertFalse("يمنيك" in yemeni)
        assertFalse("يمنيهم" in yemeni)
        assertFalse("يمنيتك" in lexicon.suggest("يمنيت", 80))
        val saudi = lexicon.suggest("سعودي", 80)
        assertFalse(saudi.any { it.startsWith("سعوديين") && it != "سعوديين" })
        assertFalse("سعوديك" in saudi)
    }

    @Test fun knownWordsTakeNoPronounButDoubtfulStay() {
        // المعروفة فقط: مسلم ومجرم بلا ضمير مفرداً وجمعاً.
        assertFalse("مسلمك" in lexicon.suggest("مسلم", 80))
        assertFalse(lexicon.suggest("مسلمين", 80).any { it.startsWith("مسلمين") && it != "مسلمين" })
        assertFalse("مجرمك" in lexicon.suggest("مجرم", 80))
        // المشتبهة والمستخدمة تبقى: معلمك ومتابعينك وظروفك.
        assertTrue("معلمك" in lexicon.suggest("معلم", 80))
        assertTrue("متابعينك" in lexicon.suggest("متابعين", 80))
        assertTrue("ظروفك" in lexicon.suggest("ظروف", 80))
    }

    @Test fun pluralPronounOnlyWhereCommonlyUsed() {
        // تنقية الجمع بالشيوع: العاقل ات بلا ضمير، وغير العاقل
        // المستخدم يبقى ببقاء التاء، وين+ضمير لمن ثبت شيوعه فقط.
        assertFalse(lexicon.suggest("معلمات", 80).any { it.startsWith("معلمات") && it != "معلمات" })
        assertFalse(lexicon.suggest("مسلمات", 80).any { it.startsWith("مسلمات") && it != "مسلمات" })
        assertTrue("حفلاتهم" in lexicon.suggest("حفلات", 80))
        assertTrue("متابعينك" in lexicon.suggest("متابعين", 80))
        assertTrue("معلمينهم" in lexicon.suggest("معلمين", 80))
        assertFalse(lexicon.suggest("مسلمين", 80).any { it.startsWith("مسلمين") && it != "مسلمين" })
        assertFalse(lexicon.suggest("مجرمين", 80).any { it.startsWith("مجرمين") && it != "مجرمين" })
        assertFalse(lexicon.suggest("يمنيين", 80).any { it.startsWith("يمنيين") && it != "يمنيين" })
        assertFalse(lexicon.suggest("مهندسين", 80).any { it.startsWith("مهندسين") && it != "مهندسين" })
        assertTrue("ظروفك" in lexicon.suggest("ظروف", 80))
    }

    @Test fun emojiFromWordContext() {
        assertTrue("🇾🇪" in emojis.suggestFor("اليمن"))
        assertTrue("🇾🇪" in emojis.suggestFor("يمني"))
        assertTrue("😂" in emojis.suggestFor("ضحك"))
        assertTrue("😂" in emojis.suggestFor("يضحك"))
        assertTrue("🤣" in emojis.suggestFor("هههه"))
        assertTrue("🤣" in emojis.suggestFor("هههههه"))
        assertTrue("❤️" in emojis.suggestFor("قلب"))
        assertFalse("🌹" in emojis.suggestFor("قلب"))
        assertTrue("🌹" in emojis.suggestFor("ورد"))
        assertFalse("🌹" in emojis.suggestFor("حب"))
        assertTrue("❤️" in emojis.suggestFor("حب"))
    }

    @Test fun emojiByRootLettersInOrder() {
        // الجذر بسم: يبتسم وابتسامة وبسامة تقترح إيموجي الابتسامة.
        assertTrue("😊" in emojis.suggestFor("يبتسم"))
        assertTrue("😊" in emojis.suggestFor("ابتسامة"))
        assertTrue("😊" in emojis.suggestFor("بسامة"))
        // الجذر ضحك: يضحك وضحكت ومضحك تقترح 😂.
        assertTrue("😂" in emojis.suggestFor("ضحكت"))
        assertTrue("😂" in emojis.suggestFor("مضحك"))
        // الدول بجذرها: يمن وسعود.
        assertTrue("🇾🇪" in emojis.suggestFor("يمن"))
        assertTrue("🇾🇪" in emojis.suggestFor("يمنيين"))
        assertTrue("🇸🇦" in emojis.suggestFor("سعود"))
        assertTrue("🇸🇦" in emojis.suggestFor("سعوديين"))
        assertTrue("🪑" in emojis.suggestFor("طاولة"))
        // كلمة لا جذر فيها لا تقترح شيئاً.
        assertTrue(emojis.suggestFor("زخرفة").isEmpty())
    }

    @Test fun engineSuggestsEmojiWithCompleteWord() {
        val engine = SuggestionEngine.defaultForTests(arabicWords = listOf("اليمن", "ضحك", "قلب"))
        assertTrue(
            "🇾🇪" in engine.suggest(prefix = "اليمن", beforeWord = "", language = Lang.AR, maxSuggestions = 7),
        )
        assertTrue(
            "🤣" in engine.suggest(prefix = "هههه", beforeWord = "", language = Lang.AR, maxSuggestions = 7),
        )
        assertTrue(
            "❤️" in engine.suggest(prefix = "قلب", beforeWord = "", language = Lang.AR, maxSuggestions = 7),
        )
    }

    @Test fun emojiRootIndexKeepsSameResultsAndOrder() {
        // فهرسة قناع الحروف والتخزين لا يغيران نتيجة ولا ترتيباً،
        // وتكرار السؤال عن الكلمة نفسها يعيد النتيجة نفسها.
        val expected = mapOf(
            "يبتسم" to listOf("😊"),
            "بسعودي" to listOf("🇸🇦"),
            "يمنيين" to listOf("🇾🇪"),
            "قلبي" to listOf("❤️"),
            "حب" to listOf("❤️"),
            "وردة" to listOf("🌹"),
            "زهرة" to listOf("🌸"),
            "كيف" to listOf("؟"),
            "غريب" to listOf("🤨", "!"),
            "طاولة" to listOf("🪑"),
            "مسلمات" to listOf("🕌"),
        )
        for ((word, emojisExpected) in expected) {
            assertTrue("$word -> ${emojis.suggestFor(word)}", emojis.suggestFor(word).containsAll(emojisExpected))
            assertTrue(emojis.suggestFor(word) == emojis.suggestFor(word))
        }
        assertFalse("🌹" in emojis.suggestFor("قلب"))
        assertFalse("🌹" in emojis.suggestFor("حب"))
        assertTrue("🤣" in emojis.suggestFor("هههه"))
    }
}
