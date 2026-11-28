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

    @Test fun TurkishCanBeAddedOnlyAfterDownloadAndRemovedWithoutLosingAvailability() {
        val enabled = listOf(Lang.EN.id, Lang.AR.id)
        val unavailable = TurkishLanguagePackPolicy.availableLanguageIds(turkishInstalled = false)
        assertEquals(enabled, KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.TR.id, Lang.EN.id, unavailable))
        assertEquals(enabled, KeyboardLanguagePolicy.normalizeEnabled(enabled + Lang.TR.id, Lang.EN.id, unavailable))

        val installed = TurkishLanguagePackPolicy.availableLanguageIds(turkishInstalled = true)
        val added = KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.TR.id, Lang.EN.id, installed)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.TR.id), added)
        assertEquals(added, KeyboardLanguagePolicy.toggleEnabled(added, Lang.TR.id, Lang.TR.id, installed))
        val removed = KeyboardLanguagePolicy.toggleEnabled(added, Lang.TR.id, Lang.EN.id, installed)
        assertEquals(enabled, removed)
        assertTrue(Lang.TR.id in installed)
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
