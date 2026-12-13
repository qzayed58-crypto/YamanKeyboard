package com.yaman.keyboard.ime

import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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
                assertEquals("Typing reuses both clipboard rows and the no-results view", 3, filteredRows.childCount)
                assertEquals("Only the matching clipboard row remains visible", 1,
                    (0 until filteredRows.childCount).count { filteredRows.getChildAt(it).visibility == View.VISIBLE })
                val matchingCard = filteredRows.getChildAt(0) as LinearLayout
                val copiedText = matchingCard.getChildAt(0) as LinearLayout
                assertEquals("Matching copied note", (copiedText.getChildAt(1) as TextView).text.toString())
                assertEquals("The nonmatching row is hidden rather than rebuilt", View.GONE, filteredRows.getChildAt(1).visibility)
                assertEquals("The no-results message is hidden when there is a match", View.GONE, filteredRows.getChildAt(2).visibility)

                input.setText("Unrelated")
                assertEquals("Repeated search updates preserve the second row", View.GONE, filteredRows.getChildAt(0).visibility)
                assertEquals("The second matching row becomes visible in its original position", View.VISIBLE, filteredRows.getChildAt(1).visibility)
                input.setText("")
                assertEquals("Clearing the query shows both existing rows again", 2,
                    (0 until filteredRows.childCount).count { filteredRows.getChildAt(it).visibility == View.VISIBLE })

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

    @Test(timeout = 30_000L)
    fun clipboardRowsUseOneLinePreviewsAndOnlyLongTextShowsExpandArrow() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var root: KeyboardRootView? = null
        val longText = "A long copied message that should be truncated in the compact preview. ".repeat(20)
        try {
            scenario.onActivity { activity ->
                val view = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) = Unit
                })
                root = view
                activity.setContentView(view)
                render(view, listOf("Complete note" to false, longText to false))
                view.setPanel("clip")
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                val rows = checkNotNull(root).clipboardRowsContainerForTesting
                val shortRow = ((checkNotNull(rows).getChildAt(0) as LinearLayout).getChildAt(0) as LinearLayout)
                val longRow = ((rows.getChildAt(1) as LinearLayout).getChildAt(0) as LinearLayout)
                val shortText = shortRow.getChildAt(1) as TextView
                val shortArrow = shortRow.getChildAt(4) as TextView
                val longArrow = longRow.getChildAt(4) as TextView

                assertEquals("Clipboard preview is one line", 1, shortText.maxLines)
                assertEquals("The complete message has no visible expand arrow", View.GONE, shortArrow.visibility)
                assertEquals("The truncated message has a visible expand arrow", View.VISIBLE, longArrow.visibility)
                longArrow.performClick()
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                val rows = checkNotNull(root).clipboardRowsContainerForTesting
                val expandedRow = ((checkNotNull(rows).getChildAt(1) as LinearLayout).getChildAt(0) as LinearLayout)
                val expandedText = expandedRow.getChildAt(1) as TextView
                val collapseArrow = expandedRow.getChildAt(4) as TextView
                assertTrue("Tapping the arrow reveals the copied text", expandedText.maxLines > 1)
                assertEquals("The expanded row keeps a collapse arrow", "⌃", collapseArrow.text.toString())
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun selectingAFilteredClipboardResultUsesTheSearchPasteRoute() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var root: KeyboardRootView? = null
        val actions = mutableListOf<String>()
        val values = mutableListOf<String>()
        try {
            scenario.onActivity { activity ->
                val view = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) {
                        actions += action
                        values += value
                    }
                })
                root = view
                activity.setContentView(view)
                render(view, listOf("Matching copied note" to false, "Unrelated copied note" to false))
                view.setPanel("clip")
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                val view = checkNotNull(root)
                val rows = checkNotNull(view.clipboardRowsContainerForTesting)
                val normalRow = rows.getChildAt(0) as LinearLayout
                val normalItemRow = normalRow.getChildAt(0) as LinearLayout
                (normalItemRow.getChildAt(1) as TextView).performClick()
                assertEquals("An ordinary clipboard paste stays on the standard path", "clip_paste", actions.last())
                checkNotNull(view.clipboardSearchInputForTesting).setText("Unrelated")
                val filteredRows = checkNotNull(view.clipboardRowsContainerForTesting)
                val row = filteredRows.getChildAt(1) as LinearLayout
                val itemRow = row.getChildAt(0) as LinearLayout
                itemRow.performClick()
                assertEquals("Filtered clipboard results use the shared paste route", "clip_paste", actions.last())
                assertEquals("Filtered rows retain the original clipboard index", "1", values.last())
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun pressingEnterHidesClipboardKeyboardWithoutClearingSearchResults() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var root: KeyboardRootView? = null
        val clipboardRows = listOf(
            "Matching copied note" to false,
            "Unrelated copied note" to false,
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
                val input = checkNotNull(view.clipboardSearchInputForTesting)
                input.setText("Matching")
                input.requestFocus()
                render(view, clipboardRows)
                val expandedHeight = view.bodyForTesting.layoutParams.height
                assertEquals("The keyboard is available while the clipboard search is active", View.VISIBLE, view.keyboardForTesting.visibility)
                assertTrue("The search state initially adds the keyboard height", expandedHeight > 0)

                view.submitClipboardSearchForTesting()

                assertFalse("Enter closes search focus", view.clipboardSearchInputFocused)
                assertEquals("The keyboard hides after Enter", View.GONE, view.keyboardForTesting.visibility)
                assertEquals("The query remains in the field", "Matching", input.text.toString())
                val resultRows = checkNotNull(view.clipboardRowsContainerForTesting)
                assertEquals("Filtered results reuse the original two rows", 3, resultRows.childCount)
                assertEquals("Only the matching row is visible", 1,
                    (0 until resultRows.childCount).count { resultRows.getChildAt(it).visibility == View.VISIBLE })
                val resultText = ((resultRows.getChildAt(0) as LinearLayout).getChildAt(0) as LinearLayout)
                    .getChildAt(1) as TextView
                assertEquals("The matching copied text remains visible", "Matching copied note", resultText.text.toString())
                assertTrue("The body returns to its lower, keyboard-free height", view.bodyForTesting.layoutParams.height < expandedHeight)
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun tappingClipboardSearchFieldTwiceOpensThenClosesSearch() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var root: KeyboardRootView? = null
        val clipboardRows = listOf("First copied note" to false, "Second copied note" to false)
        try {
            scenario.onActivity { activity ->
                val view = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) {
                        if (action == "clipboard_search_open" || action == "clipboard_search_close") {
                            root?.let { render(it, clipboardRows) }
                        }
                    }
                })
                root = view
                activity.setContentView(view)
                render(view, clipboardRows)
                view.setPanel("clip")
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                val view = checkNotNull(root)
                tap(checkNotNull(view.clipboardSearchInputForTesting))
                assertTrue("The first tap opens clipboard search", view.clipboardSearchInputFocused)
                assertEquals("The keyboard appears for searching", View.VISIBLE, view.keyboardForTesting.visibility)

                tap(checkNotNull(view.clipboardSearchInputForTesting))
                assertFalse("The second tap closes search focus", view.clipboardSearchInputFocused)
                assertEquals("The keyboard hides after the second tap", View.GONE, view.keyboardForTesting.visibility)
                val rows = checkNotNull(view.clipboardRowsContainerForTesting)
                assertEquals("Both clipboard rows remain visible", 2,
                    (0 until rows.childCount).count { rows.getChildAt(it).visibility == View.VISIBLE })
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun clipboardMoreButtonIsDistinctAndRequestsTheNextHundredItems() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var root: KeyboardRootView? = null
        var requestedAction: String? = null
        try {
            scenario.onActivity { activity ->
                val view = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) {
                        requestedAction = action
                    }
                })
                root = view
                activity.setContentView(view)
                render(view, listOf("Recent clipboard text" to false), clipboardHasMore = true)
                view.setPanel("clip")
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                val view = checkNotNull(root)
                val moreButton = checkNotNull(view.clipboardMoreButtonForTesting)
                val params = moreButton.layoutParams as LinearLayout.LayoutParams
                assertEquals("The more control spans the panel width", LinearLayout.LayoutParams.MATCH_PARENT, params.width)
                val header = checkNotNull(view.clipboardSearchInputForTesting).parent as LinearLayout
                val mainButtonHeight = (header.getChildAt(0).layoutParams as LinearLayout.LayoutParams).height
                assertEquals("The more control matches the height of the main clipboard button", mainButtonHeight, params.height)
                val moreBackground = moreButton.background as GradientDrawable
                val rowBackground = checkNotNull(view.clipboardRowsContainerForTesting).getChildAt(0).background as GradientDrawable
                assertNotEquals("More uses a distinct background from clipboard rows", rowBackground.color?.defaultColor, moreBackground.color?.defaultColor)
                moreButton.performClick()
                assertEquals("clipboard_load_more", requestedAction)
            }
        } finally {
            runCatching { scenario.close() }
        }
    }


    private fun render(
        root: KeyboardRootView,
        clipboardRows: List<Pair<String, Boolean>>,
        clipboardHasMore: Boolean = false,
        clipboardHistoryLoading: Boolean = false,
    ) {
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
            clipboardHasMore = clipboardHasMore,
            clipboardHistoryLoading = clipboardHistoryLoading,
        )
    }

    private fun tap(view: View) {
        val downTime = android.os.SystemClock.uptimeMillis()
        val x = view.width / 2f
        val y = view.height / 2f
        view.dispatchTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0))
        view.dispatchTouchEvent(MotionEvent.obtain(downTime, downTime + 40L, MotionEvent.ACTION_UP, x, y, 0))
    }

    private fun countViews(root: View, predicate: (View) -> Boolean): Int =
        (if (predicate(root)) 1 else 0) +
            if (root is ViewGroup) (0 until root.childCount).sumOf { countViews(root.getChildAt(it), predicate) } else 0

    private fun containsText(root: View, expected: String): Boolean =
        (root is TextView && root.text.toString() == expected) ||
            (root is ViewGroup && (0 until root.childCount).any { containsText(root.getChildAt(it), expected) })
}
