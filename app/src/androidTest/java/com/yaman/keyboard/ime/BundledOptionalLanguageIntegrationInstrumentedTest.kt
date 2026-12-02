package com.yaman.keyboard.ime

import android.content.Context
import android.content.SharedPreferences
import org.junit.FixMethodOrder
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class BundledOptionalLanguageIntegrationInstrumentedTest {
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test(timeout = 120_000L)
    fun test01_turkishLoadsFromApkAssetsAndSuggestsWithoutPackInstallation() = assertBundledLanguage(Lang.TR, "m")

    @Test(timeout = 120_000L)
    fun test02_indonesianLoadsFromApkAssetsAndSuggestsWithoutPackInstallation() = assertBundledLanguage(Lang.ID, "m")

    @Test(timeout = 120_000L)
    fun test03_chineseLoadsItsPinyinIndexFromApkAssets() {
        val engine = load(Lang.ZH)
        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.ZH))
        assertEquals("你", engine.suggest("ni", "", enabled = false, language = Lang.ZH, maxSuggestions = 7).first())
        assertFourBeforeTyping(engine, Lang.ZH)
    }

    @Test(timeout = 120_000L)
    fun test04_koreanLoadsFromApkAssetsAndSuggestsWithoutPackInstallation() = assertBundledLanguage(Lang.KO, "안")

    @Test(timeout = 120_000L)
    fun test05_japaneseLoadsReadingIndexFromApkAssetsAndSuggestsWithoutPackInstallation() = assertBundledLanguage(Lang.JA, "に")

    @Test(timeout = 120_000L)
    fun test06_frenchOpensItsBundledDictionaryFromApkAssets() = assertBundledLanguage(Lang.FR, "bon")

    @Test(timeout = 120_000L)
    fun test07_spanishOpensItsBundledDictionaryFromApkAssets() = assertBundledLanguage(Lang.ES, "a")

    @Test(timeout = 180_000L)
    fun test08_activeTurkishWarmupIsRetainedByFullEngineLoad() {
        val enabled = setOf(Lang.EN.id, Lang.AR.id, Lang.TR.id)
        val warmup = SuggestionEngine.loadInitialWarmup(context, enabled)
        assertTrue(warmup.hasOptionalLanguageSuggestions(Lang.TR))
        assertFalse(warmup.hasOptionalLanguageSuggestions(Lang.ZH))
        val engine = SuggestionEngine.load(context, ArabicDialectSuggestions.empty(), enabled, warmup)

        assertTrue(engine.hasOptionalLanguageSuggestions(Lang.TR))
        assertEquals(7, engine.suggest("m", "", enabled = false, language = Lang.TR, maxSuggestions = 7).size)
    }

    @Test(timeout = 180_000L)
    fun test09_eachOptionalLanguageLoadsFromBundledAssetsOnlyWhenActivated() {
        val optional = listOf(Lang.TR, Lang.ID, Lang.ZH, Lang.KO, Lang.JA, Lang.FR, Lang.ES)
        val coreOnly = setOf(Lang.EN.id, Lang.AR.id)
        val coreEngine = SuggestionEngine.loadInitialWarmup(context, coreOnly)
        optional.forEach { language -> assertFalse(coreEngine.hasOptionalLanguageSuggestions(language)) }
        optional.forEach { language ->
            val activatedEngine = load(language)
            assertTrue("${language.displayName} must load from bundled assets", activatedEngine.hasOptionalLanguageSuggestions(language))
            optional.filterNot { it == language }.forEach { other ->
                assertFalse("${other.displayName} should not load before activation", activatedEngine.hasOptionalLanguageSuggestions(other))
            }
            assertFourBeforeTyping(activatedEngine, language)
            assertTrue(activatedEngine.suggest(prefixFor(language), "", enabled = false, language = language).isNotEmpty())
        }
    }

    @Test(timeout = 180_000L)
    fun test12_everyOptionalLanguageLoadsAfterActivationAndKeepsItsDataWhenDisabled() {
        val core = listOf(Lang.EN.id, Lang.AR.id)
        val coreEngine = load()
        val optional = listOf(Lang.TR, Lang.ID, Lang.ZH, Lang.KO, Lang.JA, Lang.FR, Lang.ES)
        val prefixes = mapOf(
            Lang.TR to "m", Lang.ID to "m", Lang.ZH to "ni", Lang.KO to "안",
            Lang.JA to "に", Lang.FR to "bon", Lang.ES to "a",
        )
        var enabled = core

        optional.forEach { language ->
            assertFalse("${language.displayName} should remain unopened while inactive", coreEngine.hasOptionalLanguageSuggestions(language))
            assertNull(SuggestionEngine.forLanguage(language, enabled.toSet(), coreEngine))

            enabled = KeyboardLanguagePolicy.toggleEnabled(enabled, language.id, Lang.EN.id, Lang.builtInLanguageIds)
            val activeEngine = load(language)
            assertTrue("${language.displayName} is loaded from the APK after activation", activeEngine.hasOptionalLanguageSuggestions(language))
            assertNotNull(SuggestionEngine.forLanguage(language, enabled.toSet(), activeEngine))
            val suggestions = activeEngine.suggest(
                prefixes.getValue(language), "", enabled = false, language = language, maxSuggestions = 7,
            )
            assertTrue("${language.displayName} suggestions appear immediately after toggling on", suggestions.isNotEmpty())
            assertTrue("${language.displayName} respects the seven-suggestion maximum", suggestions.size <= 7)

            enabled = KeyboardLanguagePolicy.toggleEnabled(enabled, language.id, Lang.EN.id, Lang.builtInLanguageIds)
            assertFalse(language.id in enabled)
            assertNull(SuggestionEngine.forLanguage(language, enabled.toSet(), activeEngine))
            assertTrue("${language.displayName} bundled data remains available after toggling off", activeEngine.hasOptionalLanguageSuggestions(language))
        }
        assertEquals(core, enabled)
    }

    @Test
    fun test10_upgradingPreferencesWithoutAnEnabledListPreservesTheExistingDefaultLanguage() {
        val store = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
        val original = store.all
        try {
            store.edit().clear().putString("default_language", Lang.FR.id).commit()

            val upgraded = KeyboardPreferences.read(context)

            assertEquals(Lang.FR.id, upgraded.defaultLanguage)
            assertEquals(listOf(Lang.EN.id, Lang.AR.id, Lang.FR.id), upgraded.enabledKeyboardLanguages)
            assertEquals(Lang.builtInLanguageIds, upgraded.availableKeyboardLanguages)
        } finally {
            restore(store, original)
        }
    }

    @Test
    fun test11_disablingDefaultAndArabicKeepsTheirLearningContextAndSelectsAValidDefault() {
        val store = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
        val original = store.all
        try {
            store.edit().clear()
                .putString("default_language", Lang.FR.id)
                .putString("enabled_keyboard_languages", "en,ar,fr,zh")
                .putString("learned_words_fr", "bonjour=4")
                .putString("learned_next_words_fr", "bonjour,monde=3")
                .putString("learned_recent_next_words_fr", "monde")
                .putString("learned_words_ar", "مرحبا=2")
                .putString("learned_chinese_pinyin", "你=ni3")
                .commit()

            KeyboardPreferences.set(context, "enabled_keyboard_languages", "en,ar,zh")
            val afterFrenchOff = KeyboardPreferences.read(context)
            assertEquals("en", afterFrenchOff.defaultLanguage)
            assertFalse(Lang.FR.id in afterFrenchOff.enabledKeyboardLanguages)
            assertEquals("bonjour=4", store.getString("learned_words_fr", null))
            assertEquals("bonjour,monde=3", store.getString("learned_next_words_fr", null))
            assertEquals("monde", store.getString("learned_recent_next_words_fr", null))
            assertEquals("你=ni3", store.getString("learned_chinese_pinyin", null))

            KeyboardPreferences.set(context, "enabled_keyboard_languages", "en,zh")
            val afterArabicOff = KeyboardPreferences.read(context)
            assertEquals("en", afterArabicOff.defaultLanguage)
            assertFalse(Lang.AR.id in afterArabicOff.enabledKeyboardLanguages)
            assertEquals("مرحبا=2", store.getString("learned_words_ar", null))
            assertEquals(Lang.builtInLanguageIds, afterArabicOff.availableKeyboardLanguages)
        } finally {
            restore(store, original)
        }
    }

    private fun assertBundledLanguage(language: Lang, prefix: String) {
        val engine = load(language)
        assertTrue("${language.displayName} must load from APK assets", engine.hasOptionalLanguageSuggestions(language))
        assertFourBeforeTyping(engine, language)
        val candidates = engine.suggest(prefix, "", enabled = false, language = language, maxSuggestions = 7)
        assertEquals("${language.displayName} should provide seven matching bundled suggestions for '$prefix'", 7, candidates.size)
        assertTrue(candidates.all { isSuggestionLanguageText(it, language) })
        assertFalse(candidates.any(SharedSuggestionPolicy::containsBlockedWord))
    }

    private fun load(language: Lang? = null): SuggestionEngine =
        SuggestionEngine.loadInitialWarmup(
            context,
            setOf(Lang.EN.id, Lang.AR.id) + listOfNotNull(language?.id),
        )

    private fun prefixFor(language: Lang): String = when (language) {
        Lang.TR, Lang.ID -> "m"
        Lang.ZH -> "ni"
        Lang.KO -> "안"
        Lang.JA -> "に"
        Lang.FR -> "bon"
        Lang.ES -> "a"
        else -> ""
    }

    private fun assertFourBeforeTyping(engine: SuggestionEngine, language: Lang) {
        val candidates = engine.suggest("", "", enabled = false, language = language, maxSuggestions = 4)
        assertEquals("${language.displayName} should show four bundled candidates before typing", 4, candidates.size)
        assertTrue(candidates.all { isSuggestionLanguageText(it, language) })
    }

    private fun restore(store: SharedPreferences, values: Map<String, *>) {
        val editor = store.edit().clear()
        values.forEach { (key, value) ->
            when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
        editor.commit()
    }
}
