package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextSuggestionsTest {
    private fun LocalSuggestionLearningData.sentence(text: String) {
        val words = text.split(" ")
        words.forEachIndexed { index, word -> remember(word, words.take(index).joinToString(" ")) }
    }

    private fun suggest(learning: LocalSuggestionLearningData, before: String, prefix: String) =
        SuggestionEngine.defaultForTests(arabicWords = listOf("انا", "هو")).suggest(
            prefix = prefix,
            beforeWord = before,
            learned = learning.words,
            language = Lang.AR,
            learnedNextWords = learning.nextWords,
            learnedRecentNextWords = learning.recentNextWords,
            learnedRecentWords = learning.recentWords,
        )

    @Test
    fun theLongerContextOutranksTheNewerWordAfterTheSameLastWord() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.sentence("ذهبت صباح اليوم إلى المدرسة")
        learning.sentence("سافرت إلى المدينة")

        assertEquals("المدرسة", suggest(learning, "ذهبت صباح اليوم إلى ", "ا").first())
        assertEquals("المدينة", suggest(learning, "سافرت إلى ", "ا").first())
    }

    @Test
    fun oneWordTypedOnceIsSuggestedFromItsFirstLetter() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.sentence("العافية")
        learning.sentence("قال لي أحمد")

        assertEquals("العافية", suggest(learning, "", "ا").first())
    }

    @Test
    fun contextKeysRunFromSevenWordsDownToOne() {
        val keys = suggestionContextKeys((1..9).map { "w$it" }, Lang.EN)

        assertEquals(7, keys.size)
        assertEquals("w3 w4 w5 w6 w7 w8 w9", keys.first())
        assertEquals("w9", keys.last())
    }

    @Test
    fun onlyAFieldClearedAtOnceCountsAsSent() {
        assertTrue(SentDraftPolicy.wasSent("تمام", 4, 4, 0, 0))
        assertFalse(SentDraftPolicy.wasSent("تمام", 1, 1, 0, 0)) // محو آخر حرف
        assertFalse(SentDraftPolicy.wasSent("تمام", 0, 4, 0, 0)) // حذف تحديد
        assertFalse(SentDraftPolicy.wasSent("تم", 4, 4, 0, 0)) // مسودة قديمة
    }
}
