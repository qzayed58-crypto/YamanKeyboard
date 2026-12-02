package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoCapitalizationPolicyTest {
    @Test fun latinLanguagesCapitalizeAtStartAfterNewlineCommaAndSentenceEnd() {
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
            "sentence.",
            "sentence. ",
            "sentence! ",
            "sentence? ",
            "sentence… ",
            "sentence.\" ",
            "\"Quoted sentence.\" ",
            "sentence． ",
            "sentence！ ",
            "sentence？ ",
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
            listOf("text, continued", "sentence. continued", "sentence! continued", "sentence? continued").forEach { before ->
                assertFalse(
                    "$language should not capitalize when text follows punctuation: $before",
                    AutoCapitalizationPolicy.shouldCapitalize(language, before),
                )
            }
        }
    }

    @Test fun scriptsWithoutLatinCaseDoNotAutoCapitalize() {
        val contexts = listOf("", "sentence. ", "text, ", "previous line\n")
        listOf(Lang.AR, Lang.ZH, Lang.KO, Lang.JA).forEach { language ->
            contexts.forEach { before ->
                assertFalse(
                    "$language should preserve its writing system's normal casing",
                    AutoCapitalizationPolicy.shouldCapitalize(language, before, editorCapsRequested = true),
                )
            }
        }
    }

    @Test fun editorRequestedCapsArePreservedAndUnavailableContextDoesNotGuess() {
        assertTrue(AutoCapitalizationPolicy.shouldCapitalize(Lang.EN, "mid-sentence", editorCapsRequested = true))
        assertFalse(AutoCapitalizationPolicy.shouldCapitalize(Lang.EN, null))
    }
}
