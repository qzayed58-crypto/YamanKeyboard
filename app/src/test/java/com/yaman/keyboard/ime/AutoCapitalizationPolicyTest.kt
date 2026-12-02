package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoCapitalizationPolicyTest {
    @Test fun latinLanguagesCapitalizeAtStartAfterNewlineAndAfterComma() {
        val languages = listOf(Lang.EN, Lang.TR, Lang.ID, Lang.FR, Lang.ES)
        assertEquals(languages, Lang.values().filter { it.suggestionScript == Character.UnicodeScript.LATIN })

        val capitalizationContexts = listOf(
            "",
            "previous line\n",
            "previous line\n   ",
            "previous line\r\n  ",
            "text,",
            "text, ",
            "first line\ntext,  ",
        )
        languages.forEach { language ->
            capitalizationContexts.forEach { before ->
                assertTrue(
                    "$language should capitalize after context ${before.replace("\n", "\\n")}",
                    AutoCapitalizationPolicy.shouldCapitalize(language, before),
                )
            }
            assertFalse(
                "$language should not capitalize mid-sentence",
                AutoCapitalizationPolicy.shouldCapitalize(language, "ordinary words"),
            )
            assertFalse(
                "$language should not capitalize after a comma followed by text",
                AutoCapitalizationPolicy.shouldCapitalize(language, "text, continued"),
            )
        }
    }

    @Test fun romanizationLanguagesWithoutLatinCaseDoNotAutoCapitalize() {
        listOf(Lang.AR, Lang.ZH, Lang.KO, Lang.JA).forEach { language ->
            assertFalse(
                "$language should preserve its writing system's normal casing",
                AutoCapitalizationPolicy.shouldCapitalize(language, "", editorCapsRequested = true),
            )
        }
    }

    @Test fun editorRequestedCapsArePreservedAndUnavailableContextDoesNotGuess() {
        assertTrue(AutoCapitalizationPolicy.shouldCapitalize(Lang.EN, "mid-sentence", editorCapsRequested = true))
        assertFalse(AutoCapitalizationPolicy.shouldCapitalize(Lang.EN, null))
    }
}
