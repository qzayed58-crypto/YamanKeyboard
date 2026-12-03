package com.yaman.keyboard.ime

import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SuggestionDeleteImeVisibilityInstrumentedTest {
    @Test(timeout = 30_000L)
    fun deletingSuggestionDoesNotTakeFocusOrDetachKeyboard() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        lateinit var root: KeyboardRootView
        val uiActions = mutableListOf<Pair<String, String>>()
        try {
            scenario.onActivity { activity ->
                root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) {
                        uiActions += action to value
                    }
                })
                activity.setContentView(root)
                root.render(
                    prefs = KeyboardPreferences(appLanguage = "en"),
                    layout = KeyboardLayouts.english,
                    shift = ShiftState.OFF,
                    enterLabel = "Enter",
                    lang = Lang.EN,
                    suggested = listOf("sample"),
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
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                val suggestion = (root.suggestionRowForTesting as ViewGroup).getChildAt(0)
                assertTrue(
                    "Long-pressing the suggestion should open its action menu",
                    suggestion.performLongClick(),
                )
                assertFalse("The suggestion menu must not take focus from the IME", root.suggestionDeletePopupFocusableForTesting == true)
                assertTrue("The keyboard should remain attached while the menu is open", root.yamanKeyboardVisibleForTesting)

                val popup = checkNotNull(root.suggestionDeletePopupContentForTesting) as ViewGroup
                assertTrue("The delete control should receive its click", popup.getChildAt(0).performClick())
                assertEquals(listOf("delete_suggestion" to "sample"), uiActions)
                assertTrue("Deleting a suggestion must leave the keyboard attached", root.yamanKeyboardVisibleForTesting)

                assertTrue("The suggestion menu should remain reusable", suggestion.performLongClick())
                val repeatRow = (checkNotNull(root.suggestionDeletePopupContentForTesting) as ViewGroup).getChildAt(1) as ViewGroup
                assertTrue("The repeat action should remain clickable", repeatRow.getChildAt(2).performClick())
                assertEquals("repeat_suggestion", uiActions.last().first)
                assertTrue("Repeating a suggestion must leave the keyboard attached", root.yamanKeyboardVisibleForTesting)
            }
        } finally {
            runCatching { scenario.close() }
        }
    }
}
