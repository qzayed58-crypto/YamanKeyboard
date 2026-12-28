package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * متطلب ثابت من المستخدم: مسافة بعد كل كلمة تُختار من الاقتراحات.
 * لا تحذف هذا الاختبار ولا تغيّر توقعاته. إن فشل فأصلح الكود لا الاختبار.
 * (الصينية واليابانية تُكتبان بلا مسافات فلا يشملهما.)
 */
class AutoSpaceAfterSuggestionTest {
    private val spaced = listOf(Lang.AR, Lang.EN, Lang.TR, Lang.ID, Lang.KO, Lang.FR, Lang.ES)

    @Test fun hostFieldGetsASpaceAfterTheChosenWord() {
        spaced.forEach { language ->
            listOf("", "\n", "x").forEach { after ->
                val plan = suggestionReplacementPlan("", after, "word", language)
                assertTrue("${language.id} [$after]", plan.textToCommit.endsWith(" "))
                assertEquals("word" to true, splitSuggestionTrailingSpace(plan.textToCommit))
            }
        }
    }

    @Test fun translationSearchAndAiFieldsGetASpaceToo() {
        assertEquals("word ", translationSuggestionReplacementPlan("", 0, 0, "word").text)
        assertEquals("word ", replaceAiSuggestionAtCursor("", 0, 0, "word").text)
        assertEquals("word ", replaceGoogleSearchSuggestionAtCursor("", 0, 0, "word").text)
    }
}
