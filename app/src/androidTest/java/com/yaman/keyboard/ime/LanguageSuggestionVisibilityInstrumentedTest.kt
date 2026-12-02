package com.yaman.keyboard.ime

import android.view.View
import android.view.ViewGroup
import android.content.SharedPreferences
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LanguageSuggestionVisibilityInstrumentedTest {
    @Test(timeout = 60_000L)
    fun turkishAndIndonesianDictionaryWordsAppearAndRespectTheSevenSuggestionToggle() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("English default remains three suggestions", 3, defaultSuggestionCount(Lang.EN))
        assertEquals("Arabic default remains four suggestions", 4, defaultSuggestionCount(Lang.AR))
        val candidates = listOf(Lang.TR, Lang.ID).associateWith { language ->
            val sampleWords = sampleWordsFromAsset(context, language)
            val engine = if (language == Lang.TR) {
                SuggestionEngine.defaultForTests(turkishWords = sampleWords)
            } else {
                SuggestionEngine.defaultForTests(indonesianWords = sampleWords)
            }
            assertTrue("${language.displayName} must have bundled vocabulary", engine.hasOptionalLanguageSuggestions(language))
            val seven = engine.suggest(
                prefix = "a",
                beforeWord = "",
                enabled = false,
                language = language,
                maxSuggestions = 7,
            )
            assertEquals("${language.displayName} should provide seven real dictionary matches", 7, seven.size)
            assertTrue("All suggestions must match the typed prefix", seven.all { it.startsWith("a", ignoreCase = true) })
            assertTrue("Suggestions must be valid ${language.displayName} words", seven.all { isSuggestionLanguageText(it, language) })

            val four = engine.suggest(
                prefix = "a",
                beforeWord = "",
                enabled = false,
                language = language,
            )
            assertEquals("${language.displayName} should default to four suggestions", 4, four.size)
            CandidateWords(seven = seven, four = four)
        }

        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        val uiActions = mutableListOf<Pair<String, String>>()
        try {
            scenario.onActivity { activity ->
                val root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) {
                        uiActions += action to value
                    }
                })
                activity.setContentView(root)

                for (language in listOf(Lang.TR, Lang.ID)) {
                    val words = checkNotNull(candidates[language])
                    val disabledPrefs = preferences(language, sevenSuggestions = false)

                    render(root, language, disabledPrefs, words.four)
                    root.setPanel("set")
                    val enableToggle = checkNotNull(findViewByContentDescription(root, "Seven suggestions"))
                    assertTrue("The seven-suggestions setting should be interactive", enableToggle.isClickable)
                    assertTrue("The seven-suggestions setting should start unchecked", enableToggle.performClick())
                    assertEquals("setting" to "seven_suggestions|true", uiActions.last())

                    render(root, language, preferences(language, sevenSuggestions = true), words.seven)
                    root.setPanel(null)
                    val shouldExpand = shouldShowExpandedSuggestionToolbar(
                        sevenSuggestions = true,
                        hasInputText = true,
                        candidateCount = words.seven.size,
                    )
                    assertTrue("The enabled seven-suggestion mode should expose its expanded row", shouldExpand)
                    root.setExpandedSuggestionMode(shouldExpand)
                    measureAndLayout(activity, root)

                    val visibleTop = visibleSuggestionTexts(root)
                    assertEquals("${language.displayName} should show four top-row words", 4, visibleTop.size)
                    assertEquals("Top-row words should match the real dictionary candidates", splitSuggestionRows(words.seven).compact.toSet(), visibleTop.toSet())
                    assertTrue("The visible Turkish/Indonesian suggestion row must be on screen", root.suggestionRowForTesting.isShown)
                    assertTrue("Every top-row word must have visible size", visibleSuggestionViews(root).all { it.width > 0 && it.height > 0 })

                    val visibleExpanded = toolbarSuggestionTexts(root)
                    assertEquals("The expanded toolbar should display the other three words", 3, visibleExpanded.size)
                    val visibleSeven = visibleTop + visibleExpanded
                    assertEquals("Seven suggestions should be visible in total", 7, visibleSeven.size)
                    assertEquals("All seven visible suggestions should be distinct", 7, visibleSeven.distinct().size)
                    assertEquals(words.seven.toSet(), visibleSeven.toSet())

                    root.setPanel("set")
                    val disableToggle = checkNotNull(findViewByContentDescription(root, "Seven suggestions"))
                    assertTrue("The enabled seven-suggestions setting should be interactive", disableToggle.performClick())
                    assertEquals("setting" to "seven_suggestions|false", uiActions.last())

                    render(root, language, disabledPrefs, words.four)
                    root.setPanel(null)
                    root.setExpandedSuggestionMode(
                        shouldShowExpandedSuggestionToolbar(
                            sevenSuggestions = false,
                            hasInputText = true,
                            candidateCount = words.four.size,
                        ),
                    )
                    measureAndLayout(activity, root)

                    val visibleFour = visibleSuggestionTexts(root)
                    assertEquals("Turning the setting off should leave exactly four ${language.displayName} words", 4, visibleFour.size)
                    assertEquals(words.four.toSet(), visibleFour.toSet())
                    assertTrue("The four-word suggestion row must be visible", root.suggestionRowForTesting.isShown)
                    assertTrue("No expanded words should remain when the setting is off", toolbarSuggestionTexts(root).isEmpty())
                    assertTrue("Every one of the four words must have visible size", visibleSuggestionViews(root).all { it.width > 0 && it.height > 0 })
                }
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 60_000L)
    fun optionalLanguageSwitchMovesBetweenGroupsAndKeepsBundledLearning() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = context.getSharedPreferences(KeyboardPreferences.FILE, android.content.Context.MODE_PRIVATE)
        val original = store.all
        val learnedWordsKey = "learned_words_zh"
        val learnedPinyinKey = "learned_chinese_pinyin"
        val learnedWords = "你好=2"
        val learnedPinyin = "你=ni3"
        try {
            store.edit().putString(learnedWordsKey, learnedWords).putString(learnedPinyinKey, learnedPinyin).commit()
            val initialPrefs = KeyboardPreferences(
                defaultLanguage = Lang.EN.id,
                enabledKeyboardLanguages = listOf(Lang.EN.id, Lang.AR.id),
                availableKeyboardLanguages = Lang.builtInLanguageIds,
                appLanguage = "en",
            )
            val uiActions = mutableListOf<Pair<String, String>>()
            val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
            try {
                scenario.onActivity { activity ->
                    val root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                        override fun onKey(action: KeyAction) = Unit
                        override fun onUiAction(action: String, value: String) {
                            uiActions += action to value
                        }
                    })
                    activity.setContentView(root)
                    render(root, Lang.EN, initialPrefs, emptyList())
                    root.setPanel("set")

                    val entryTitle = checkNotNull(findTextView(root, "Keyboard languages"))
                    assertTrue("The language settings entry should open", checkNotNull(clickableAncestor(entryTitle)).performClick())
                    val chineseName = Lang.ZH.displayName
                    assertTrue(findTextView(root, "Active languages") != null)
                    assertTrue(findTextView(root, "Available languages") != null)
                    val availableGroup = checkNotNull(nearestAncestorContainingText(root, chineseName, "Available languages"))
                    assertTrue(nearestAncestorContainingText(root, chineseName, "Active languages") == null)
                    assertTrue("The switch-based screen must not show Add/Remove controls", descendantViews(root)
                        .filterIsInstance<TextView>().none { it.text.toString() in setOf("Add", "Remove", "إضافة", "إزالة") })

                    val enableChinese = checkNotNull(findViewByContentDescription(root, "Enable $chineseName"))
                    assertFalse(enableChinese.isSelected)
                    assertTrue("The blue language switch should activate Chinese", enableChinese.performClick())
                    val enabled = KeyboardLanguagePolicy.toggleEnabled(
                        initialPrefs.enabledKeyboardLanguages, Lang.ZH.id, Lang.EN.id, Lang.builtInLanguageIds,
                    )
                    assertEquals("setting" to "enabled_keyboard_languages|${enabled.joinToString(",")}", uiActions.last())
                    KeyboardPreferences.set(context, "enabled_keyboard_languages", enabled.joinToString(","))
                    assertEquals(learnedWords, store.getString(learnedWordsKey, null))
                    assertEquals(learnedPinyin, store.getString(learnedPinyinKey, null))

                    render(root, Lang.EN, initialPrefs.copy(enabledKeyboardLanguages = enabled), emptyList())
                    val activeGroup = checkNotNull(nearestAncestorContainingText(root, chineseName, "Active languages"))
                    assertTrue("Chinese must move into the active frame", activeGroup !== availableGroup)
                    assertTrue(nearestAncestorContainingText(root, chineseName, "Available languages") == null)
                    val disableChinese = checkNotNull(findViewByContentDescription(root, "Turn off $chineseName"))
                    assertTrue("The switch should show Chinese as enabled", disableChinese.isSelected)
                    assertTrue("The same switch should deactivate Chinese", disableChinese.performClick())

                    val disabled = KeyboardLanguagePolicy.toggleEnabled(enabled, Lang.ZH.id, Lang.EN.id)
                    assertEquals("setting" to "enabled_keyboard_languages|${disabled.joinToString(",")}", uiActions.last())
                    KeyboardPreferences.set(context, "enabled_keyboard_languages", disabled.joinToString(","))
                    render(root, Lang.EN, initialPrefs.copy(enabledKeyboardLanguages = disabled), emptyList())
                    checkNotNull(nearestAncestorContainingText(root, chineseName, "Available languages"))
                    assertTrue(nearestAncestorContainingText(root, chineseName, "Active languages") == null)
                    assertEquals(learnedWords, store.getString(learnedWordsKey, null))
                    assertEquals(learnedPinyin, store.getString(learnedPinyinKey, null))
                }
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            } finally {
                runCatching { scenario.close() }
            }
        } finally {
            restore(store, original)
        }
    }

    private data class CandidateWords(val seven: List<String>, val four: List<String>)

    private fun sampleWordsFromAsset(context: android.content.Context, language: Lang): List<String> {
        val assetName = when (language) {
            Lang.TR -> "suggestion_words_tr.txt"
            Lang.ID -> "suggestion_words_id.txt"
            else -> error("Only optional Turkish and Indonesian wordlists are tested here")
        }
        return context.assets.open(assetName).bufferedReader().useLines { lines ->
            lines.map { it.trim() }
                .filter { it.isNotEmpty() && it.startsWith("a", ignoreCase = true) }
                .take(64)
                .toList()
        }
    }

    private fun preferences(language: Lang, sevenSuggestions: Boolean) = KeyboardPreferences(
        defaultLanguage = language.id,
        enabledKeyboardLanguages = listOf(Lang.EN.id, Lang.AR.id, language.id).distinct(),
        availableKeyboardLanguages = listOf(Lang.EN.id, Lang.AR.id, language.id).distinct(),
        appLanguage = "en",
        sevenSuggestions = sevenSuggestions,
    )

    private fun render(root: KeyboardRootView, language: Lang, prefs: KeyboardPreferences, words: List<String>) {
        root.render(
            prefs = prefs,
            layout = language.layout,
            shift = ShiftState.OFF,
            enterLabel = "Enter",
            lang = language,
            suggested = words,
            clipItems = emptyList(),
            recentItems = emptyList(),
            quranHistoryItems = emptyList(),
            draft = "",
            selectionStart = 0,
            selectionEnd = 0,
            translateStatus = "",
            listening = false,
            listeningTarget = "host",
        )
    }

    private fun measureAndLayout(activity: android.app.Activity, root: KeyboardRootView) {
        val width = activity.resources.displayMetrics.widthPixels
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2_000, View.MeasureSpec.AT_MOST),
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
    }

    private fun visibleSuggestionViews(root: KeyboardRootView): List<TextView> {
        val row = root.suggestionRowForTesting as ViewGroup
        return (0 until row.childCount).mapNotNull { row.getChildAt(it) as? TextView }
            .filter { it.visibility == View.VISIBLE && it.text.isNotBlank() }
    }

    private fun visibleSuggestionTexts(root: KeyboardRootView): List<String> =
        visibleSuggestionViews(root).map { it.text.toString() }

    private fun toolbarSuggestionTexts(root: KeyboardRootView): List<String> =
        descendantViews(root.toolbarForTesting).filterIsInstance<TextView>()
            .map { it.text.toString() }.filter { it.isNotBlank() }

    private fun findViewByContentDescription(root: View, description: String): View? {
        if (root.contentDescription?.toString() == description) return root
        if (root !is ViewGroup) return null
        for (index in 0 until root.childCount) {
            findViewByContentDescription(root.getChildAt(index), description)?.let { return it }
        }
        return null
    }

    private fun findTextView(root: View, text: String): TextView? =
        descendantViews(root).filterIsInstance<TextView>().firstOrNull { it.text.toString() == text }

    private fun clickableAncestor(view: View): View? {
        var current: View? = view
        while (current != null) {
            if (current.isClickable) return current
            current = current.parent as? View
        }
        return null
    }

    private fun nearestAncestorContainingText(root: View, childText: String, ancestorText: String): View? {
        val child = findTextView(root, childText) ?: return null
        var current = child.parent as? View
        while (current != null) {
            if (findTextView(current, ancestorText) != null) return current
            current = current.parent as? View
        }
        return null
    }

    private fun descendantViews(root: View): List<View> = buildList {
        add(root)
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) addAll(descendantViews(root.getChildAt(index)))
        }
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
