package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TurkishLanguagePackPolicyTest {
    @Test fun turkishPackIsNotAvailableUntilTheVerifiedPackIsInstalled() {
        assertEquals(listOf("en", "ar"), TurkishLanguagePackPolicy.availableLanguageIds(turkishInstalled = false))
        assertEquals(listOf("en", "ar", "tr"), TurkishLanguagePackPolicy.availableLanguageIds(turkishInstalled = true))
    }

    @Test fun availableLanguagesIncludeEveryInstalledOptionalPackInStableOrder() {
        assertEquals(
            listOf("en", "ar", "id", "zh"),
            TurkishLanguagePackPolicy.availableLanguageIds(
                turkishInstalled = false,
                indonesianInstalled = true,
                chineseInstalled = true,
            ),
        )
        assertEquals(
            listOf("en", "ar", "tr", "id", "zh"),
            TurkishLanguagePackPolicy.availableLanguageIds(
                turkishInstalled = true,
                indonesianInstalled = true,
                chineseInstalled = true,
            ),
        )
    }

    @Test fun verifiedWordListChecksHashCountUniquenessAndTurkishWordShape() {
        val bytes = "İzmir\nışık\n".toByteArray(Charsets.UTF_8)
        val digest = TurkishLanguagePackPolicy.sha256(bytes)
        assertEquals(listOf("İzmir", "ışık"), TurkishLanguagePackPolicy.verifiedWords(bytes, 2, digest))
        assertThrows(IllegalArgumentException::class.java) {
            TurkishLanguagePackPolicy.verifiedWords(bytes, 3, digest)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TurkishLanguagePackPolicy.verifiedWords("şehir\nşehir\n".toByteArray(), 2,
                TurkishLanguagePackPolicy.sha256("şehir\nşehir\n".toByteArray()))
        }
        assertThrows(IllegalArgumentException::class.java) {
            TurkishLanguagePackPolicy.verifiedWords("word1\n".toByteArray(), 1,
                TurkishLanguagePackPolicy.sha256("word1\n".toByteArray()))
        }
        assertThrows(IllegalArgumentException::class.java) {
            TurkishLanguagePackPolicy.verifiedWords(bytes, 2, "0".repeat(64))
        }
    }

    @Test fun nonTurkishLanguagesRemainAvailableWithoutChangingTheirIdentities() {
        assertFalse(TurkishLanguagePackPolicy.availableLanguageIds(false).contains(Lang.TR.id))
        assertTrue(TurkishLanguagePackPolicy.availableLanguageIds(true).contains(Lang.TR.id))
        assertEquals("en", Lang.fromId("en").id)
        assertEquals("ar", Lang.fromId("ar").id)
    }

    @Test fun TurkishCanBeAddedAndRemovedWithoutChangingItsBundledAvailability() {
        val enabled = listOf(Lang.EN.id, Lang.AR.id)
        val available = KeyboardLanguageAvailability.availableLanguageIds()
        val added = KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.TR.id, Lang.EN.id, available)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.TR.id), added)
        val removed = KeyboardLanguagePolicy.toggleEnabled(added, Lang.TR.id, Lang.EN.id, available)
        assertEquals(enabled, removed)
        assertTrue(Lang.TR.id in available)
    }

    @Test fun TurkishQLayoutAndLocaleSpecificIFormsArePreserved() {
        assertEquals("qwertyuıopğü", KeyboardLayouts.turkish.rows[1].joinToString("") { it.label })
        assertEquals("İI", uppercaseForLanguage("iı", Lang.TR))
        assertEquals("iı", normalizeSuggestionText("İI", Lang.TR))
        assertTrue(isLearnableSuggestionWord("Işık", Lang.TR))
    }

    @Test fun TurkishDictionarySuggestionsMatchAndFormatDottedAndDotlessI() {
        val engine = SuggestionEngine.defaultForTests(turkishWords = listOf("istanbul", "ışık", "iğne"))
        assertEquals(
            listOf("İstanbul", "İğne"),
            engine.suggest(prefix = "İ", beforeWord = "", language = Lang.TR, maxSuggestions = 3),
        )
        assertEquals(
            listOf("Işık"),
            engine.suggest(prefix = "I", beforeWord = "", language = Lang.TR, maxSuggestions = 3),
        )
    }
}
