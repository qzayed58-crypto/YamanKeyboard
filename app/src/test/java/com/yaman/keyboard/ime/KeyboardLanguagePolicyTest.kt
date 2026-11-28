package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardLanguagePolicyTest {
    private val available = listOf("ar", "en", "fr", "de", "es", "it", "tr", "ur")

    @Test fun upgradePreservesAnExistingDefaultAndAddsOnlySupportedPriorLanguages() {
        assertEquals(listOf("en", "ar"), KeyboardLanguagePolicy.normalizeEnabled(null, "en", listOf("ar", "en")))
        assertEquals("ar", KeyboardLanguagePolicy.normalizeDefault("ar", listOf("en", "ar"), listOf("ar", "en")))
    }

    @Test fun defaultIsAlwaysEnabledAndUnsupportedLanguagesAreRemoved() {
        assertEquals(listOf("en", "ar"), KeyboardLanguagePolicy.normalizeEnabled(listOf("en", "xx"), "ar", listOf("ar", "en")))
        assertEquals("en", KeyboardLanguagePolicy.normalizeDefault("fr", listOf("en", "ar"), listOf("ar", "en")))
    }

    @Test fun enabledListNeverExceedsSevenAndRetainsTheDefault() {
        val selected = KeyboardLanguagePolicy.normalizeEnabled(available, "ur", available)
        assertEquals(7, selected.size)
        assertTrue("ur" in selected)
        val attemptedRemoval = KeyboardLanguagePolicy.toggleEnabled(selected, "ur", "ur", available)
        assertEquals(7, attemptedRemoval.size)
        assertTrue("ur" in attemptedRemoval)
    }

    @Test fun toggleAddsAndRemovesNonDefaultLanguagesButNeverTheDefault() {
        val initial = listOf("ar", "en")
        assertEquals(listOf("ar"), KeyboardLanguagePolicy.toggleEnabled(initial, "en", "ar", available))
        assertEquals(listOf("ar", "en"), KeyboardLanguagePolicy.toggleEnabled(listOf("ar"), "en", "ar", available))
        assertEquals(initial, KeyboardLanguagePolicy.toggleEnabled(initial, "ar", "ar", available))
    }

    @Test fun optionalPacksMoveBetweenActiveAndOtherLanguagesOnlyWhenAddedOrTurnedOff() {
        val downloadedOnly = listOf("ar", "en")
        assertEquals(emptyList<String>(), LanguagePackActivationPolicy.activeOptionalIds(downloadedOnly))
        assertEquals(listOf("tr", "id", "zh"), LanguagePackActivationPolicy.otherLanguageIds(downloadedOnly))

        val turkishAdded = downloadedOnly + "tr"
        assertEquals(listOf("tr"), LanguagePackActivationPolicy.activeOptionalIds(turkishAdded))
        assertEquals(listOf("id", "zh"), LanguagePackActivationPolicy.otherLanguageIds(turkishAdded))

        val turkishTurnedOff = KeyboardLanguagePolicy.toggleEnabled(turkishAdded, "tr", "en", available)
        assertEquals(downloadedOnly, turkishTurnedOff)
        assertEquals(emptyList<String>(), LanguagePackActivationPolicy.activeOptionalIds(turkishTurnedOff))
        assertEquals(listOf("tr", "id", "zh"), LanguagePackActivationPolicy.otherLanguageIds(turkishTurnedOff))
    }

    @Test fun languageKeyCyclesInSavedOrderAndWraps() {
        val enabled = listOf("ar", "en", "fr")
        assertEquals("en", KeyboardLanguagePolicy.nextLanguage("ar", enabled, available))
        assertEquals("fr", KeyboardLanguagePolicy.nextLanguage("en", enabled, available))
        assertEquals("ar", KeyboardLanguagePolicy.nextLanguage("fr", enabled, available))
        assertEquals("ar", KeyboardLanguagePolicy.nextLanguage("en", listOf("ar"), available))
    }

    @Test fun spaceSwipeSwitchesAtEitherDirectionPastTheThreshold() {
        assertTrue(KeyboardLanguagePolicy.shouldSwitchOnSpaceSwipe(45f, 40f, true))
        assertTrue(KeyboardLanguagePolicy.shouldSwitchOnSpaceSwipe(-45f, 40f, true))
        assertFalse(KeyboardLanguagePolicy.shouldSwitchOnSpaceSwipe(39f, 40f, true))
        assertFalse(KeyboardLanguagePolicy.shouldSwitchOnSpaceSwipe(100f, 40f, false))
    }

    @Test fun indonesianCanBeAddedOnlyWhenItsOptionalPackIsAvailableAndRemovalKeepsThePack() {
        val enabled = listOf(Lang.EN.id, Lang.AR.id)
        val notInstalled = enabled + IndonesianLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = false,
            indonesianInstalled = false,
        )
        assertEquals(enabled, KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.ID.id, Lang.EN.id, notInstalled))

        val installed = enabled + IndonesianLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = false,
            indonesianInstalled = true,
        )
        val added = KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.ID.id, Lang.EN.id, installed)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.ID.id), added)
        val removed = KeyboardLanguagePolicy.toggleEnabled(added, Lang.ID.id, Lang.EN.id, installed)
        assertEquals(enabled, removed)
        assertTrue(Lang.ID.id in installed)
    }

    @Test fun chineseCanBeAddedOnlyWhenItsPackIsInstalledAndDeactivationKeepsItAvailable() {
        val enabled = listOf(Lang.EN.id, Lang.AR.id)
        val notInstalled = ChineseLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = false,
            indonesianInstalled = false,
            chineseInstalled = false,
        )
        assertEquals(enabled, KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.ZH.id, Lang.EN.id, notInstalled))

        val installed = ChineseLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = false,
            indonesianInstalled = false,
            chineseInstalled = true,
        )
        val added = KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.ZH.id, Lang.EN.id, installed)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.ZH.id), added)
        val removed = KeyboardLanguagePolicy.toggleEnabled(added, Lang.ZH.id, Lang.EN.id, installed)
        assertEquals(enabled, removed)
        assertTrue(Lang.ZH.id in installed)
    }
}
