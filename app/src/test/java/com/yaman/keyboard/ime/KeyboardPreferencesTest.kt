package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardPreferencesTest {
    @Test fun cleanInstallDefaultsUseTheRequestedKeyboardSettings() {
        val defaults = KeyboardPreferences()
        assertEquals(54, defaults.keyHeight)
        assertEquals(4, defaults.keyGap) // تباعد متوسط
        assertEquals(22, defaults.fontSize) // حجم كبير
        assertEquals(700, defaults.fontWeight) // الخطوط كلها عريضة
        assertTrue(defaults.alefSwap) // تبديل الألف مفعّل افتراضياً
        assertEquals(QuranDisplayStyles.PURPLE, defaults.quranDisplayStyle) // بنفسجي ملكي
        assertEquals(QuranTextStyles.SIMPLE, defaults.quranTextStyle) // الرسم الإملائي الحديث
        assertEquals(ClipboardHistoryCapacity.DEFAULT_LIMIT, defaults.clipboardHistoryLimit)
        assertTrue(defaults.sevenSuggestions)
        assertEquals(listOf(Lang.EN.id, Lang.AR.id), defaults.enabledKeyboardLanguages)
        assertEquals("system", defaults.appLanguage)
        assertEquals("clean_05", defaults.theme) // ليل الذهب
        assertEquals("baloo", defaults.arabicFont) // «بالو» افتراضياً للعربية
        assertEquals(KeyLongPressAction.OPEN_LANGUAGE_POPUP, defaults.spaceLongPressAction)
        assertEquals(KeyLongPressAction.NONE, defaults.enterLongPressAction)
        assertEquals(KeyLongPressAction.PROGRESSIVE_DELETE, defaults.backspaceLongPressAction)
        assertEquals(100, defaults.backspaceLongPressSpeed)
        assertEquals(100, defaults.clipboardHistoryLimit)
        assertFalse(defaults.clipboardAutoReturn)
        assertTrue(defaults.learnWords)
        assertFalse(defaults.arabicPrefixRule)
        assertTrue(defaults.arabicDialects.isEmpty())
        assertEquals(SystemVoiceButtonMode.CONTINUOUS, defaults.systemVoiceButtonMode)
        assertEquals(Lang.builtInLanguageIds, defaults.availableKeyboardLanguages)
        assertEquals(9, defaults.availableKeyboardLanguages.size)
        assertEquals("", defaults.keyboardBackgroundImagePath)
        assertEquals(null, defaults.keyboardBackgroundColor)
        assertFalse(defaults.keyboardBackgroundImageAllSurfaces)
        assertEquals(null, defaults.suggestionTextColor)
        assertEquals(null, defaults.numberKeyGlyphColor)
        assertEquals(null, defaults.bottomButtonGlyphColor)
    }

    @Test fun appUiLanguageFollowsAndroidUnlessTheUserChoosesAnOverride() {
        assertEquals("ar", AppLanguageResolver.resolve("system", "ar-SA"))
        assertEquals("en", AppLanguageResolver.resolve("system", "en-US"))
        assertEquals("ar", AppLanguageResolver.resolve("ar", "en-US"))
        assertEquals("en", AppLanguageResolver.resolve("en", "ar-SA"))
    }

    @Test fun keyboardLanguageNamesUseTheInterfaceLanguageNotTheirNativeNames() {
        assertEquals("الصينية", Lang.ZH.displayNameFor("ar"))
        assertEquals("Chinese", Lang.ZH.displayNameFor("en"))
        assertEquals("Korean", Lang.KO.displayNameFor("en"))
        assertEquals("اليابانية", Lang.JA.displayNameFor("ar"))
    }

    @Test fun addingQuranAndNewToolsPreservesAnExistingToolbarOrder() {
        val oldOrder = listOf("clip", "set", "emo", "tr", "mic")
        assertEquals(
            listOf("clip", "set", "quran", "emo", "assistant", "google", "tr", "mic"),
            normalizeToolbarOrder(oldOrder),
        )
    }

    @Test fun defaultToolbarStartsWithSettingsAndQuran() {
        assertEquals("set", KeyboardPreferences.DEFAULT_TOOLBAR[0])
        assertEquals("quran", KeyboardPreferences.DEFAULT_TOOLBAR[1])
    }

    @Test fun unknownAndDuplicateToolsAreRemoved() {
        assertEquals(
            listOf("set", "quran", "clip", "emo", "assistant", "google", "tr", "mic"),
            normalizeToolbarOrder(listOf("set", "unknown", "set", "clip", "emo", "tr", "mic")),
        )
    }

    @Test fun legacyAiEntryIsRemovedFromSavedToolbarOrder() {
        val orderWithLegacyAi = listOf("set", "quran", "clip", "emo", "calculator", "google", "ai", "tr", "mic")
        assertEquals(
            listOf("set", "quran", "clip", "emo", "assistant", "google", "tr", "mic"),
            normalizeToolbarOrder(orderWithLegacyAi),
        )
        assertFalse("AI must not be part of the default toolbar", "ai" in KeyboardPreferences.DEFAULT_TOOLBAR)
    }

    @Test fun googleSearchSitsBetweenAssistantAndTranslationByDefault() {
        val toolbar = KeyboardPreferences.DEFAULT_TOOLBAR
        assertTrue(toolbar.indexOf("assistant") < toolbar.indexOf("google"))
        assertTrue(toolbar.indexOf("google") < toolbar.indexOf("tr"))
    }

    @Test fun theAssistantTakesTheCalculatorPlaceInASavedToolbarOrder() {
        assertFalse("calculator" in KeyboardPreferences.DEFAULT_TOOLBAR)
        assertEquals(
            listOf("assistant", "mic", "set", "quran", "clip", "emo", "google", "tr"),
            normalizeToolbarOrder(listOf("calculator", "mic", "set", "quran", "clip", "emo", "google", "tr")),
        )
    }

    @Test fun keyboardBackgroundImagePreferenceIsDeviceLocal() {
        assertFalse(ImeSyncPolicy.isSyncablePreference(KeyboardPreferences.KEYBOARD_BACKGROUND_IMAGE_PATH))
        assertFalse(ImeSyncPolicy.isSyncablePreference(KeyboardAppearancePreferences.BACKGROUND_IMAGE_ALL_SURFACES))
        assertFalse(ImeSyncPolicy.isSyncablePreference(KeyboardAppearancePreferences.KEYBOARD_BACKGROUND_COLOR))
        KeyboardAppearancePreferences.colorKeys.forEach { key ->
            assertFalse("$key must remain on this device", ImeSyncPolicy.isSyncablePreference(key))
        }
    }

    @Test fun quranTextStylePreferenceIsDeviceLocal() {
        assertFalse(ImeSyncPolicy.isSyncablePreference(QuranTextStyles.PREFERENCE_KEY))
    }

    @Test fun emojiGridBackgroundDiffersFromKeyboardBackgroundInEveryThemeTone() {
        // الافتراضي برتقالي غروب: اللوحة #FBD9B8 والشبكة أعمق منها بوضوح.
        val sunset = KeyboardColors(
            background = 0xFFFBD9B8.toInt(), key = 0xFFFFFFFF.toInt(),
            special = 0xFFF4BB88.toInt(), text = 0xFF4A2108.toInt(), accent = 0xFFE0650A.toInt(),
        )
        assertEquals(0xFFF5BF92.toInt(), EmojiGridBackground.color(sunset))
        assertTrue(EmojiGridBackground.color(sunset) != sunset.background)
        // ومظهر داكن: الشبكة مختلفة عن الخلفية ومنسجمة مع لون تمييزه.
        val midnight = KeyboardColors(
            background = 0xFF101C3A.toInt(), key = 0xFF22345F.toInt(),
            special = 0xFF172647.toInt(), text = 0xFFEAF1FF.toInt(), accent = 0xFF3F7DF0.toInt(),
        )
        assertEquals(0xFF1A3162.toInt(), EmojiGridBackground.color(midnight))
        assertTrue(EmojiGridBackground.color(midnight) != midnight.background)
    }
}
