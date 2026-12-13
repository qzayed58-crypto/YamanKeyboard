package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuranMuqattaatSuggestionPolicyTest {
    @Test
    fun plainDisconnectedLettersReturnTheirExactUthmaniMaddForms() {
        val expected = linkedMapOf(
            "الم" to "ال\u0653م\u0653",
            "المص" to "ال\u0653م\u0653ص\u0653",
            "الر" to "ال\u0653ر",
            "المر" to "ال\u0653م\u0653ر",
            "كهيعص" to "ك\u0653هيع\u0653ص\u0653",
            "طسم" to "طس\u0653م\u0653",
            "طس" to "طس\u0653",
            "يس" to "يس\u0653",
            "ص" to "ص\u0653",
            "حم" to "حم\u0653",
            "عسق" to "ع\u0653س\u0653ق\u0653",
            "ق" to "ق\u0653",
            "ن" to "ن\u0653",
        )

        expected.forEach { (plain, marked) ->
            assertEquals("unexpected marked form for $plain", marked, QuranMuqattaatSuggestionPolicy.suggestionFor(plain))
        }
    }

    @Test
    fun alreadyMarkedTextAndUnmarkedTahaDoNotGetRewritten() {
        assertNull(QuranMuqattaatSuggestionPolicy.suggestionFor("ال\u0653م\u0653"))
        assertNull(QuranMuqattaatSuggestionPolicy.suggestionFor("طه"))
        assertNull(QuranMuqattaatSuggestionPolicy.suggestionFor("السلام"))
    }
}
