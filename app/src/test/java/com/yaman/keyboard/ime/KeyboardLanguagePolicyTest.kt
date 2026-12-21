package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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

    @Test fun everyOptionalLanguageCanToggleWithoutChangingBundledAvailability() {
        val baseline = listOf(Lang.EN.id, Lang.AR.id)
        var enabled = baseline

        LanguagePackActivationPolicy.optionalLanguageIds.forEach { languageId ->
            enabled = KeyboardLanguagePolicy.toggleEnabled(enabled, languageId, Lang.EN.id, available)
            assertTrue("$languageId should switch on", languageId in enabled)
            assertTrue("$languageId remains bundled while enabled", languageId in available)
        }

        LanguagePackActivationPolicy.optionalLanguageIds.asReversed().forEach { languageId ->
            enabled = KeyboardLanguagePolicy.toggleEnabled(enabled, languageId, Lang.EN.id, available)
            assertFalse("$languageId should switch off", languageId in enabled)
            assertTrue("$languageId remains bundled while disabled", languageId in available)
        }
        assertEquals(baseline, enabled)
    }

    @Test fun everyOptionalLanguageShowsLoadedSuggestionsOnlyWhileEnabled() {
        val engine = SuggestionEngine.defaultForTests(
            turkishWords = listOf("merhaba", "merak", "merkez", "mavi", "mutlu", "mümkün", "müzik"),
            indonesianWords = listOf("makan", "makanan", "malam", "main", "mata", "mereka", "mau"),
            chinesePinyinRecords = listOf(
                ChinesePinyinRecord("你", "ni3"), ChinesePinyinRecord("泥", "ni2"),
                ChinesePinyinRecord("拟", "ni3"), ChinesePinyinRecord("尼", "ni2"),
                ChinesePinyinRecord("妮", "ni1"), ChinesePinyinRecord("逆", "ni4"),
                ChinesePinyinRecord("倪", "ni2"),
            ),
            koreanWords = listOf("안녕하세요", "안녕", "안내", "안전", "안심", "안경", "안쪽"),
            japaneseReadingRecords = listOf(
                JapaneseReadingRecord("にほん", "日本"), JapaneseReadingRecord("にく", "肉"),
                JapaneseReadingRecord("にし", "西"), JapaneseReadingRecord("にわ", "庭"),
                JapaneseReadingRecord("にんじん", "人参"), JapaneseReadingRecord("にっぽん", "日本国"),
                JapaneseReadingRecord("にほんご", "日本語"),
            ),
            frenchWords = listOf("bon", "bonjour", "bonsoir", "bonheur", "bonbon", "bonhomme", "bonté"),
            spanishWords = listOf("año", "agua", "amigo", "ahora", "ayer", "abrir", "abril"),
        )
        val baseline = listOf(Lang.EN.id, Lang.AR.id)
        val englishOff = KeyboardLanguagePolicy.toggleEnabled(baseline, Lang.EN.id, Lang.EN.id, available)
        assertNull(SuggestionEngine.forLanguage(Lang.EN, englishOff.toSet(), engine))
        assertSame(engine, SuggestionEngine.forLanguage(Lang.AR, englishOff.toSet(), engine))
        val arabicOff = KeyboardLanguagePolicy.toggleEnabled(baseline, Lang.AR.id, Lang.EN.id, available)
        assertNull(SuggestionEngine.forLanguage(Lang.AR, arabicOff.toSet(), engine))
        assertSame(engine, SuggestionEngine.forLanguage(Lang.EN, arabicOff.toSet(), engine))

        val prefixes = mapOf(
            Lang.TR to "m", Lang.ID to "m", Lang.ZH to "ni", Lang.KO to "안",
            Lang.JA to "に", Lang.FR to "bon", Lang.ES to "a",
        )
        var enabled = baseline

        LanguagePackActivationPolicy.optionalLanguageIds.forEach { languageId ->
            val language = Lang.fromId(languageId)
            assertTrue("${language.id} suggestions are resident before activation", engine.hasOptionalLanguageSuggestions(language))
            assertNull(SuggestionEngine.forLanguage(language, enabled.toSet(), engine))
            assertFalse(KeyboardLanguagePolicy.isEnabled(language.id, enabled))

            enabled = KeyboardLanguagePolicy.toggleEnabled(enabled, language.id, Lang.EN.id, available)
            val activeEngine = checkNotNull(SuggestionEngine.forLanguage(language, enabled.toSet(), engine))
            assertSame(engine, activeEngine)
            assertTrue(KeyboardLanguagePolicy.isEnabled(language.id, enabled))
            val suggestions = activeEngine.suggest(
                prefixes.getValue(language), "", enabled = false, language = language, maxSuggestions = 7,
            )
            assertTrue("${language.id} suggestions appear immediately when enabled", suggestions.isNotEmpty())
            assertTrue("${language.id} respects the seven-suggestion maximum", suggestions.size <= 7)

            enabled = KeyboardLanguagePolicy.toggleEnabled(enabled, language.id, Lang.EN.id, available)
            assertNull(SuggestionEngine.forLanguage(language, enabled.toSet(), engine))
            assertTrue("${language.id} data remains resident when disabled", engine.hasOptionalLanguageSuggestions(language))
        }
        assertEquals(baseline, enabled)
    }

    @Test fun languageKeyCyclesInSavedOrderAndWraps() {
        val enabled = listOf("ar", "en", "fr")
        assertEquals("en", KeyboardLanguagePolicy.nextLanguage("ar", enabled, available))
        assertEquals("fr", KeyboardLanguagePolicy.nextLanguage("en", enabled, available))
        assertEquals("ar", KeyboardLanguagePolicy.nextLanguage("fr", enabled, available))
        assertEquals("fr", KeyboardLanguagePolicy.previousLanguage("ar", enabled, available))
        assertEquals("ar", KeyboardLanguagePolicy.previousLanguage("en", enabled, available))
        assertEquals("en", KeyboardLanguagePolicy.previousLanguage("fr", enabled, available))
        assertEquals("ar", KeyboardLanguagePolicy.nextLanguage("en", listOf("ar"), available))
    }

    @Test fun spaceSwipeDirectionSelectsNextOnRightAndPreviousOnLeft() {
        val enabled = listOf("ar", "en", "zh", "id")
        assertEquals("en", KeyboardLanguagePolicy.languageForSpaceSwipe(45f, 40f, "ar", enabled, available))
        assertEquals("id", KeyboardLanguagePolicy.languageForSpaceSwipe(-45f, 40f, "ar", enabled, available))
        assertEquals("ar", KeyboardLanguagePolicy.languageForSpaceSwipe(45f, 40f, "id", enabled, available))
        assertNull(KeyboardLanguagePolicy.languageForSpaceSwipe(39f, 40f, "ar", enabled, available))
        assertNull(KeyboardLanguagePolicy.languageForSpaceSwipe(80f, 40f, "ar", listOf("ar"), available))
    }

    @Test fun spaceSwipeSwitchesAtEitherDirectionPastTheThreshold() {
        assertTrue(KeyboardLanguagePolicy.shouldSwitchOnSpaceSwipe(45f, 40f, true))
        assertTrue(KeyboardLanguagePolicy.shouldSwitchOnSpaceSwipe(-45f, 40f, true))
        assertFalse(KeyboardLanguagePolicy.shouldSwitchOnSpaceSwipe(39f, 40f, true))
        assertFalse(KeyboardLanguagePolicy.shouldSwitchOnSpaceSwipe(100f, 40f, false))
    }

    @Test fun spaceSwipeInSymbolsSwitchesToOtherLanguageSymbols() {
        // The swipe is resolved from the current language, not the symbols
        // layout id, so it works in the symbols section exactly as in letters.
        val enabled = listOf("ar", "en")
        assertEquals("en", KeyboardLanguagePolicy.languageForSpaceSwipe(45f, 40f, "ar", enabled, available))
        assertEquals("ar", KeyboardLanguagePolicy.languageForSpaceSwipe(-45f, 40f, "en", enabled, available))
        val arabicSymbols = KeyboardLayouts.symbolsFor(Lang.AR)
        val englishSymbols = KeyboardLayouts.symbolsFor(Lang.EN)
        assertEquals("symbols", arabicSymbols.id)
        assertEquals("symbols", englishSymbols.id)
        fun texts(layout: KeyboardLayout) = layout.rows.flatten().map { it.label }
        assertTrue(texts(arabicSymbols) != texts(englishSymbols))
    }
}
