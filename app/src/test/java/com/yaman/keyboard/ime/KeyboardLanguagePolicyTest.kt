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
        assertEquals(listOf("tr", "id", "zh", "ko", "ja", "fr", "es"), LanguagePackActivationPolicy.otherLanguageIds(downloadedOnly))

        val turkishAdded = downloadedOnly + "tr"
        assertEquals(listOf("tr"), LanguagePackActivationPolicy.activeOptionalIds(turkishAdded))
        assertEquals(listOf("id", "zh", "ko", "ja", "fr", "es"), LanguagePackActivationPolicy.otherLanguageIds(turkishAdded))

        val turkishTurnedOff = KeyboardLanguagePolicy.toggleEnabled(turkishAdded, "tr", "en", available)
        assertEquals(downloadedOnly, turkishTurnedOff)
        assertEquals(emptyList<String>(), LanguagePackActivationPolicy.activeOptionalIds(turkishTurnedOff))
        assertEquals(listOf("tr", "id", "zh", "ko", "ja", "fr", "es"), LanguagePackActivationPolicy.otherLanguageIds(turkishTurnedOff))
    }

    @Test fun changingAnyOptionalLanguageActivationRequiresSuggestionEngineReload() {
        val baseline = listOf(Lang.EN.id, Lang.AR.id)
        listOf(Lang.TR, Lang.ID, Lang.ZH, Lang.KO, Lang.JA, Lang.FR, Lang.ES).forEach { language ->
            val enabled = baseline + language.id
            assertTrue("Adding ${language.id} must reload its dictionary", LanguagePackActivationPolicy.requiresSuggestionEngineReload(baseline, enabled))
            assertTrue("Removing ${language.id} must unload its dictionary", LanguagePackActivationPolicy.requiresSuggestionEngineReload(enabled, baseline))
        }
        assertFalse(
            "Reordering only the core languages does not change the optional indexes",
            LanguagePackActivationPolicy.requiresSuggestionEngineReload(baseline, baseline.reversed()),
        )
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

    @Test fun koreanAndJapaneseRequireDownloadThenExplicitActivationAndStayInstalledWhenTurnedOff() {
        val enabled = listOf(Lang.EN.id, Lang.AR.id)
        val unavailable = IndonesianLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = false,
            indonesianInstalled = false,
            chineseInstalled = false,
            koreanInstalled = false,
            japaneseInstalled = false,
        )
        assertEquals(enabled, KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.KO.id, Lang.EN.id, unavailable))
        assertEquals(enabled, KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.JA.id, Lang.EN.id, unavailable))

        val downloaded = IndonesianLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = false,
            indonesianInstalled = false,
            chineseInstalled = false,
            koreanInstalled = true,
            japaneseInstalled = true,
        )
        val koreanAdded = KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.KO.id, Lang.EN.id, downloaded)
        val bothAdded = KeyboardLanguagePolicy.toggleEnabled(koreanAdded, Lang.JA.id, Lang.EN.id, downloaded)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.KO.id, Lang.JA.id), bothAdded)
        assertEquals(listOf(Lang.KO.id, Lang.JA.id), LanguagePackActivationPolicy.activeOptionalIds(bothAdded))

        val japaneseTurnedOff = KeyboardLanguagePolicy.toggleEnabled(bothAdded, Lang.JA.id, Lang.EN.id, downloaded)
        val bothTurnedOff = KeyboardLanguagePolicy.toggleEnabled(japaneseTurnedOff, Lang.KO.id, Lang.EN.id, downloaded)
        assertEquals(enabled, bothTurnedOff)
        assertTrue(Lang.KO.id in downloaded)
        assertTrue(Lang.JA.id in downloaded)
        assertEquals(listOf("tr", "id", "zh", "ko", "ja", "fr", "es"), LanguagePackActivationPolicy.otherLanguageIds(bothTurnedOff))
    }

    @Test fun frenchThenSpanishStayUnavailableUntilDownloadedAndDoNotAutoActivate() {
        val enabled = listOf(Lang.EN.id, Lang.AR.id)
        val notDownloaded = IndonesianLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = false,
            indonesianInstalled = false,
        )
        assertFalse(Lang.FR.id in notDownloaded)
        assertFalse(Lang.ES.id in notDownloaded)
        assertEquals(enabled, KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.FR.id, Lang.EN.id, notDownloaded))
        assertEquals(enabled, KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.ES.id, Lang.EN.id, notDownloaded))

        val frenchDownloaded = IndonesianLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = false,
            indonesianInstalled = false,
            frenchInstalled = true,
        )
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.FR.id), frenchDownloaded)
        assertEquals(enabled, KeyboardLanguagePolicy.normalizeEnabled(enabled, Lang.EN.id, frenchDownloaded))
        val frenchActive = KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.FR.id, Lang.EN.id, frenchDownloaded)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.FR.id), frenchActive)
        assertEquals(listOf(Lang.FR.id), LanguagePackActivationPolicy.activeOptionalIds(frenchActive))
        val frenchInactive = KeyboardLanguagePolicy.toggleEnabled(frenchActive, Lang.FR.id, Lang.EN.id, frenchDownloaded)
        assertEquals(enabled, frenchInactive)
        assertTrue(Lang.FR.id in frenchDownloaded)

        val bothDownloaded = IndonesianLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = false,
            indonesianInstalled = false,
            frenchInstalled = true,
            spanishInstalled = true,
        )
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.FR.id, Lang.ES.id), bothDownloaded)
        assertEquals(frenchInactive, KeyboardLanguagePolicy.normalizeEnabled(frenchInactive, Lang.EN.id, bothDownloaded))
        val spanishActive = KeyboardLanguagePolicy.toggleEnabled(frenchInactive, Lang.ES.id, Lang.EN.id, bothDownloaded)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.ES.id), spanishActive)
        assertEquals(listOf(Lang.ES.id), LanguagePackActivationPolicy.activeOptionalIds(spanishActive))
        val allInactive = KeyboardLanguagePolicy.toggleEnabled(spanishActive, Lang.ES.id, Lang.EN.id, bothDownloaded)
        assertEquals(enabled, allInactive)
        assertTrue(Lang.FR.id in bothDownloaded)
        assertTrue(Lang.ES.id in bothDownloaded)
    }
}
