package com.yaman.keyboard.ime

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** مثال المستخدم: «كيف حالك» ثم «كيف أخبارك» ثم «كيف العمل». */
class SuggestionContextSpecTest {
    private val data = LocalSuggestionLearningData(Lang.AR)
    private lateinit var engine: SuggestionEngine

    @Before fun setUp() {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }
            .first { File(it, "app/src/main/assets").isDirectory }
        ArabicFunctionLexicon.current = File(root, "app/src/main/assets/arabic_function_words.tsv")
            .useLines { ArabicFunctionLexicon.parse(it) }
        engine = SuggestionEngine.defaultForTests()
    }

    @After fun tearDown() {
        ArabicFunctionLexicon.current = null
    }

    private fun write(sentence: String) {
        var before = ""
        sentence.split(" ").forEach { word ->
            data.remember(word, before)
            before += "$word "
        }
    }

    /** The same steps as the keyboard's Arabic suggestion path, newest first. */
    private fun bar(before: String): List<String> {
        val prefix = suggestionPrefix(before, Lang.AR)
        val context = before.dropLast(prefix.length)
        val keys = suggestionContextKeys(suggestionContextWords(context, Lang.AR), Lang.AR)
        val recent = buildMap<String, List<String>> {
            put(LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT, data.recentWords.toList())
            keys.forEach { key -> data.recentNextWords[key]?.let { put(key, it.toList()) } }
        }
        val next = buildMap<String, Map<String, Int>> {
            keys.forEach { key -> data.nextWords[key]?.let { put(key, it.toMap()) } }
        }
        val prefixWords = if (prefix.isEmpty()) emptyList() else data.wordsForPrefix(prefix)
        val suggested = engine.suggest(
            prefix = prefix, beforeWord = context, learnedNextWords = next, language = Lang.AR,
            learnedRecentNextWords = recent, learnedRecentWords = data.recentWords.toList(),
            maxSuggestions = 7, learnedPrefixWords = prefixWords,
        )
        val ordered = engine.orderByRecency(suggested, prefix, context, Lang.AR, recent, prefixWords, 7)
        return engine.fillSuggestions(ordered, prefix, context, Lang.AR, 7)
    }

    private fun writeThree() {
        write("كيف حالك")
        write("كيف أخبارك")
        write("كيف العمل")
        write("أرسل مبلغا")
    }

    @Test fun threeContextsThenGeneralWords() {
        writeThree()
        val bar = bar("كيف ")
        assertEquals(listOf("العمل", "أخبارك", "حالك"), bar.take(3))
        assertEquals(7, bar.size)
        assertEquals(emptyList<String>(), bar.filter { it == "مبلغا" || it == "أرسل" })
    }

    @Test fun newChoicesReplaceGeneralWordsUntilTheLastSeven() {
        writeThree()
        write("كيف صحتك")
        assertEquals(listOf("صحتك", "العمل", "أخبارك", "حالك"), bar("كيف ").take(4))
        listOf("الأهل", "الجو", "السفر", "الدراسة").forEach { write("كيف $it") }
        assertEquals(listOf("الدراسة", "السفر", "الجو", "الأهل", "صحتك", "العمل", "أخبارك"), bar("كيف "))
    }

    @Test fun typedLettersKeepMatchingContextsOtherwiseOfferOtherWords() {
        writeThree()
        assertEquals("حالك", bar("كيف ح").first())
        assertEquals("مبلغا", bar("كيف م").first())
    }

    @Test fun longerSentencesFollowTheSameRuleLongestContextFirst() {
        write("يا أخي العزيز كيف حالك")
        write("كيف العمل")
        write("كيف صحتك")
        assertEquals(listOf("حالك", "صحتك", "العمل"), bar("يا أخي العزيز كيف ").take(3))
        write("يا أخي العزيز كيف أهلك")
        assertEquals(listOf("أهلك", "حالك", "صحتك", "العمل"), bar("يا أخي العزيز كيف ").take(4))
    }

    @Test fun functionComposedWordsStayInContextSequenceWithoutTypingALetter() {
        write("إيش بتعمل")
        write("إيش بتعملي")
        // No letter typed at all: both function-composed forms appear directly in recency order.
        val afterEysh = bar("إيش ")
        assertEquals(listOf("بتعملي", "بتعمل"), afterEysh.take(2))
        assertEquals(7, afterEysh.size)

        // Typing ب keeps both matching context forms in slots #1 and #2.
        assertEquals(listOf("بتعملي", "بتعمل"), bar("إيش ب").take(2))

        // Writing a new branch بتقول puts it at #1 when typing بتق and drops بتعملي/بتعمل.
        write("إيش بتقول")
        val afterQafPrefix = bar("إيش بتق")
        assertEquals("بتقول", afterQafPrefix.first())
        assertEquals(false, "بتعمل" in afterQafPrefix)
        assertEquals(false, "بتعملي" in afterQafPrefix)
        // Without typing any letter, all three remain in recency order: #1 بتقول, #2 بتعملي, #3 بتعمل.
        assertEquals(listOf("بتقول", "بتعملي", "بتعمل"), bar("إيش ").take(3))
    }
}
