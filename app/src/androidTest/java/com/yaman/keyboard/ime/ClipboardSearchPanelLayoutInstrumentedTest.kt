package com.yaman.keyboard.ime

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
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
class ClipboardSearchPanelLayoutInstrumentedTest {
    @Test(timeout = 30_000L)
    fun searchFieldSharesHeaderWithDeleteAllAndShowsKeyboardInsidePanelWhenFocused() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var root: KeyboardRootView? = null
        lateinit var input: EditText
        lateinit var header: LinearLayout
        val clipboardRows = listOf(
            "Matching copied note" to false,
            "Unrelated copied note" to true,
        )
        try {
            scenario.onActivity { activity ->
                val view = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) = Unit
                })
                root = view
                activity.setContentView(view)
                render(view, clipboardRows)
                view.setPanel("clip")
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                val view = checkNotNull(root)
                input = checkNotNull(view.clipboardSearchInputForTesting)
                header = input.parent as LinearLayout
                assertEquals("Search and delete-all share one header row", 2, header.childCount)
                assertEquals("Delete-all uses one third of the row", 1f, (header.getChildAt(0).layoutParams as LinearLayout.LayoutParams).weight, 0.001f)
                assertEquals("Search uses two thirds of the row", 2f, (input.layoutParams as LinearLayout.LayoutParams).weight, 0.001f)
                assertEquals("ابحث في النصوص المنسوخة...", input.hint.toString())
                assertTrue("The search hint and entered text use a bold typeface", input.typeface.isBold)
                assertEquals("There is only one search field; no second search row remains", 1, countViews(view.bodyForTesting) { it is EditText })

                input.setText("Matching")
                val filteredRows = checkNotNull(view.clipboardRowsContainerForTesting)
                assertEquals("Typing filters the clipboard list immediately", 1, filteredRows.childCount)
                val matchingCard = filteredRows.getChildAt(0) as LinearLayout
                val copiedText = matchingCard.getChildAt(0) as LinearLayout
                assertEquals("Matching copied note", (copiedText.getChildAt(1) as TextView).text.toString())
                assertFalse("The nonmatching copied item is filtered out", containsText(filteredRows, "Unrelated copied note"))

                input.requestFocus()
                render(view, clipboardRows)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                val view = checkNotNull(root)
                val keyboard = view.keyboardForTesting
                assertEquals("Tapping the search field shows Yaman's keyboard", View.VISIBLE, keyboard.visibility)
                assertTrue("The keyboard is attached inside the expanded clipboard panel", keyboard.parent != null)

                val keyboardLocation = IntArray(2)
                val bodyLocation = IntArray(2)
                keyboard.getLocationOnScreen(keyboardLocation)
                view.bodyForTesting.getLocationOnScreen(bodyLocation)
                assertTrue(
                    "The keyboard stays within the clipboard panel frame",
                    keyboardLocation[1] + keyboard.height <= bodyLocation[1] + view.bodyForTesting.height,
                )
                assertTrue("The search field keeps focus while the keyboard appears", input.hasFocus())
                assertEquals("Delete all remains the left header control", "حذف الكل", (header.getChildAt(0) as TextView).text.toString())
                assertEquals("Clipboard entries remain below the header", "Matching copied note", (checkNotNull(view.clipboardRowsContainerForTesting).getChildAt(0) as LinearLayout).let { card ->
                    (card.getChildAt(0) as LinearLayout).getChildAt(1).let { (it as TextView).text.toString() }
                })
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun tappingClipboardResultRowDispatchesPasteWithoutStealingSearchFocus() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        lateinit var root: KeyboardRootView
        lateinit var searchInput: EditText
        val actions = mutableListOf<Pair<String, String>>()
        try {
            scenario.onActivity { activity ->
                root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) { actions += action to value }
                })
                activity.setContentView(root)
                render(root, listOf("Paste this result" to false))
                root.setPanel("clip")
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                searchInput = checkNotNull(root.clipboardSearchInputForTesting)
                searchInput.requestFocus()
                searchInput.setText("Paste")
                assertTrue("The clipboard search field should be focused before selecting a result", searchInput.hasFocus())
                val card = checkNotNull(root.clipboardRowsContainerForTesting).getChildAt(0) as LinearLayout
                val resultRow = card.getChildAt(0) as LinearLayout
                assertTrue("The complete result row should be clickable", resultRow.isClickable)
                assertFalse("The result row must not become a focus target", resultRow.isFocusable)

                resultRow.performClick()

                assertEquals("The tap should route to the selected clipboard index", "clip_paste" to "0", actions.lastOrNull { it.first == "clip_paste" })
                assertTrue("Selecting a result should not steal focus from clipboard search", searchInput.hasFocus())
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun normalClipboardRowsKeepTheOriginalTextOnlyPasteTarget() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        lateinit var root: KeyboardRootView
        val actions = mutableListOf<Pair<String, String>>()
        try {
            scenario.onActivity { activity ->
                root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) { actions += action to value }
                })
                activity.setContentView(root)
                render(root, listOf("Regular clipboard item" to false))
                root.setPanel("clip")
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                val row = (checkNotNull(root.clipboardRowsContainerForTesting).getChildAt(0) as LinearLayout)
                    .getChildAt(0) as LinearLayout
                val text = row.getChildAt(1) as TextView
                assertFalse("The regular-mode row should keep its previous non-clickable container", row.isClickable)
                assertTrue("Only the copied-text label remains the paste target in regular mode", text.isClickable)

                text.performClick()

                assertEquals("Regular-mode tapping should still dispatch the same clipboard paste", "clip_paste" to "0", actions.lastOrNull { it.first == "clip_paste" })
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    private fun render(root: KeyboardRootView, clipboardRows: List<Pair<String, Boolean>>) {
        root.render(
            prefs = KeyboardPreferences(appLanguage = "ar"),
            layout = KeyboardLayouts.arabic,
            shift = ShiftState.OFF,
            enterLabel = "إدخال",
            lang = Lang.AR,
            suggested = emptyList(),
            clipItems = clipboardRows,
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

    private fun countViews(root: View, predicate: (View) -> Boolean): Int =
        (if (predicate(root)) 1 else 0) +
            if (root is ViewGroup) (0 until root.childCount).sumOf { countViews(root.getChildAt(it), predicate) } else 0

    private fun containsText(root: View, expected: String): Boolean =
        (root is TextView && root.text.toString() == expected) ||
            (root is ViewGroup && (0 until root.childCount).any { containsText(root.getChildAt(it), expected) })
}
