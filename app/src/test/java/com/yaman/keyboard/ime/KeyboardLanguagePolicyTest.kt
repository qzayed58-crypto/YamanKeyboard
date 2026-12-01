package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardLanguagePolicyTest {
    private val available = Lang.builtInLanguageIds

    @Test fun cleanUpgradeKeepsExistingEnglishAndArabicDefaults() {
        assertEquals(listOf("en", "ar"), KeyboardLanguagePolicy.normalizeEnabled(null, "en", available))
        assertEquals("ar", KeyboardLanguagePolicy.normalizeDefault("ar", listOf("en", "ar"), available))
    }

    @Test fun unsupportedAndDuplicateLanguagesAreRemovedWithoutForcingDefaultOn() {
        assertEquals(listOf("en", "fr"), KeyboardLanguagePolicy.normalizeEnabled(
            listOf("en", "xx", "fr", "en"), "ar", available,
        ))
        assertEquals("en", KeyboardLanguagePolicy.normalizeDefault("ar", listOf("en", "fr"), available))
    }

    @Test fun allNineBundledLanguagesCanBeEnabledTogether() {
        val selected = KeyboardLanguagePolicy.normalizeEnabled(available, "en", available)
        assertEquals(9, selected.size)
        assertEquals(available, selected)
        assertEquals(9, KeyboardLanguagePolicy.MAX_ENABLED_LANGUAGES)
    }

    @Test fun anyLanguageIncludingTheDefaultCanBeDisabledAndDefaultFallsBack() {
        val enabled = listOf("en", "ar", "fr")
        val withoutDefault = KeyboardLanguagePolicy.toggleEnabled(enabled, "en", "en", available)
        assertEquals(listOf("ar", "fr"), withoutDefault)
        assertEquals("ar", KeyboardLanguagePolicy.normalizeDefault("en", withoutDefault, available))

        val withoutArabic = KeyboardLanguagePolicy.toggleEnabled(enabled, "ar", "en", available)
        assertEquals(listOf("en", "fr"), withoutArabic)
    }

    @Test fun disablingTheLastLanguageChoosesAnOtherBundledLanguage() {
        val result = KeyboardLanguagePolicy.toggleEnabled(listOf("en"), "en", "en", available)
        assertEquals(listOf("ar"), result)
        assertFalse("en" in result)
        assertEquals("ar", KeyboardLanguagePolicy.normalizeDefault("en", result, available))
    }

    @Test fun togglingAnOptionalLanguageOnlyChangesItsEnabledStateAndNeverAvailability() {
        val enabled = listOf("en", "ar")
        val added = KeyboardLanguagePolicy.toggleEnabled(enabled, "tr", "en", available)
        assertEquals(listOf("en", "ar", "tr"), added)
        val disabled = KeyboardLanguagePolicy.toggleEnabled(added, "tr", "en", available)
        assertEquals(enabled, disabled)
        assertTrue("tr" in available)
        assertTrue("tr" !in disabled)
    }

    @Test fun enabledOptionalLanguagesMoveAboveDisabledOnesWithoutLosingEitherGroup() {
        val enabled = listOf("en", "ar", "ja", "fr")
        val ordered = KeyboardLanguagePolicy.enabledFirst(enabled, available)
        assertEquals(listOf("en", "ar", "ja", "fr", "tr", "id", "zh", "ko", "es"), ordered)
        assertEquals(available.toSet(), ordered.toSet())
    }

    @Test fun optionalLanguageActivationRequiresSuggestionEngineReload() {
        val baseline = listOf(Lang.EN.id, Lang.AR.id)
        listOf(Lang.TR, Lang.ID, Lang.ZH, Lang.KO, Lang.JA, Lang.FR, Lang.ES).forEach { language ->
            val enabled = baseline + language.id
            assertTrue("Adding ${language.id} must load its bundled dictionary", LanguagePackActivationPolicy.requiresSuggestionEngineReload(baseline, enabled))
            assertTrue("Disabling ${language.id} must unload its dictionary", LanguagePackActivationPolicy.requiresSuggestionEngineReload(enabled, baseline))
        }
        assertFalse(
            "Reordering only the core languages does not change optional indexes",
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
}
