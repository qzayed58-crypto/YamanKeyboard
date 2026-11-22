package com.yaman.keyboard.ime

import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yaman.keyboard.ai.AiAnswerStyle
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AiAssistantPanelInstrumentedTest {
    @Test(timeout = 30_000L)
    fun submitHidesKeyboardAndUsesExactlyOneAnswerPreference() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        val submissions = mutableListOf<Triple<String, AiAnswerStyle, Int?>>()
        val keyboardChanges = mutableListOf<Boolean>()
        var panel: AiAssistantPanelView? = null
        try {
            scenario.onActivity { activity ->
                val view = AiAssistantPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    onSearchModeSelected = {},
                    onPromptInputActivated = {},
                    onPromptChanged = {},
                    onSubmit = { prompt, style, words -> submissions.add(Triple(prompt, style, words)) },
                    onPreferenceChanged = { _, _, _, _ -> },
                    onCopy = {},
                    onPaste = {},
                    onKeyboardVisibilityToggle = { keyboardChanges.add(it) },
                )
                panel = view
                activity.setContentView(view)
                view.setState(
                    answer = "",
                    status = "",
                    style = AiAnswerStyle.AUTO,
                    wordLimit = null,
                    isArabic = false,
                    answerIsArabic = false,
                    requestInFlight = false,
                    keyboardVisible = true,
                    colors = KeyboardThemes.resolve(activity, ""),
                )
                view.promptInputForTesting.setText("Explain this")
                view.sendButtonForTesting.performClick()

                view.setKeyboardVisible(true)
                checkNotNull(view.answerChoiceForTesting("Detailed")).performClick()
                view.sendButtonForTesting.performClick()

                view.setKeyboardVisible(true)
                checkNotNull(view.answerChoiceForTesting("50")).performClick()
                view.sendButtonForTesting.performClick()
            }
            assertEquals(
                listOf(
                    Triple("Explain this", AiAnswerStyle.AUTO, null),
                    Triple("Explain this", AiAnswerStyle.DETAILED, null),
                    Triple("Explain this", AiAnswerStyle.AUTO, 50),
                ),
                submissions,
            )
            assertEquals(listOf(false, false, false), keyboardChanges)
            assertTrue("The Detailed option should not require a word count", checkNotNull(panel).answerChoiceLabelsForTesting.contains("Detailed"))
            assertFalse("The old Short mode should not appear beside word counts", checkNotNull(panel).answerChoiceLabelsForTesting.contains("Short"))
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun buttonLabelsFollowLanguageActionsStayCenteredAndLongAnswersScrollDown() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: AiAssistantPanelView? = null
        try {
            scenario.onActivity { activity ->
                val view = AiAssistantPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    onSearchModeSelected = {},
                    onPromptInputActivated = {},
                    onPromptChanged = {},
                    onSubmit = { _, _, _ -> },
                    onPreferenceChanged = { _, _, _, _ -> },
                    onCopy = {},
                    onPaste = {},
                    onKeyboardVisibilityToggle = {},
                )
                panel = view
                activity.setContentView(view)
                val colors = KeyboardThemes.resolve(activity, "")
                view.setState("", "", AiAnswerStyle.AUTO, null, false, false, false, true, colors)
                assertEquals("Copy", view.copyButtonForTesting.text.toString())
                assertEquals("Paste", view.pasteButtonForTesting.text.toString())
                assertTrue(view.answerChoiceLabelsForTesting.containsAll(listOf("Auto", "Detailed", "50")))

                view.setState("", "", AiAnswerStyle.AUTO, null, true, true, false, true, colors)
                assertEquals("نسخ", view.copyButtonForTesting.text.toString())
                assertEquals("لصق", view.pasteButtonForTesting.text.toString())
                assertTrue(view.answerChoiceLabelsForTesting.containsAll(listOf("تلقائي", "مفصل", "50")))

                view.setState("", "", AiAnswerStyle.AUTO, null, false, false, false, false, colors)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val view = checkNotNull(panel)
                val actions = view.copyButtonForTesting.parent as ViewGroup
                val left = minOf(view.copyButtonForTesting.left, view.pasteButtonForTesting.left)
                val right = maxOf(view.copyButtonForTesting.right, view.pasteButtonForTesting.right)
                assertTrue("Copy and Paste should be centered together", abs((left + right) / 2f - actions.width / 2f) <= 2f)

                val longAnswer = ("A long answer with enough text to continue below the visible area.\n").repeat(60)
                view.setState(longAnswer, "", AiAnswerStyle.AUTO, 50, false, false, false, false, KeyboardThemes.resolve(activity, ""))
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertTrue("A changed long answer should scroll to its end", checkNotNull(panel).answerScrollForTesting.scrollY > 0)
        } finally {
            runCatching { scenario.close() }
        }
    }
}
