package com.yaman.keyboard.ime

import android.graphics.Typeface
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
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
    fun microphoneButtonDictatesIntoAiWithoutChangingTheKeyboardReturnButton() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var dictateCount = 0
        var returnCount = 0
        try {
            scenario.onActivity { activity ->
                val view = AiAssistantPanelView(
                    context = activity,
                    onReturnToKeyboard = { returnCount++ },
                    onDictatePrompt = { dictateCount++ },
                    onPromptInputActivated = {},
                    onPromptChanged = {},
                    onSubmit = { _, _, _ -> },
                    onPreferenceChanged = { _, _, _, _ -> },
                    onCopy = {},
                    onPaste = {},
                    onKeyboardVisibilityToggle = {},
                )
                activity.setContentView(view)
                assertEquals("إملاء طلب الذكاء الاصطناعي", view.dictatePromptButtonForTesting.contentDescription)
                val colors = KeyboardThemes.resolve(activity, "")
                fun renderRecordingState(isRecording: Boolean) {
                    view.setState(
                        answer = "",
                        status = "",
                        style = AiAnswerStyle.AUTO,
                        wordLimit = null,
                        isArabic = true,
                        answerIsArabic = true,
                        requestInFlight = false,
                        keyboardVisible = true,
                        colors = colors,
                        isRecording = isRecording,
                    )
                }
                assertTrue(view.dictatePromptButtonForTesting.paddingLeft > 0)
                renderRecordingState(true)
                val recordingBackground = view.dictatePromptButtonForTesting.background as GradientDrawable
                assertEquals(Color.parseColor("#E5484D"), recordingBackground.color?.defaultColor)
                assertEquals(Color.WHITE, view.dictatePromptButtonForTesting.imageTintList?.defaultColor)
                renderRecordingState(false)
                val idleBackground = view.dictatePromptButtonForTesting.background as GradientDrawable
                assertEquals(colors.key, idleBackground.color?.defaultColor)
                assertEquals(colors.text, view.dictatePromptButtonForTesting.imageTintList?.defaultColor)
                view.dictatePromptButtonForTesting.performClick()
            }
            assertEquals(1, dictateCount)
            assertEquals(0, returnCount)
        } finally {
            runCatching { scenario.close() }
        }
    }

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
                    onDictatePrompt = {},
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
    fun selectingAiSuggestionsReplacesOnlyTheCurrentWordAndAddsOneSpace() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        var panel: AiAssistantPanelView? = null
        try {
            scenario.onActivity { activity ->
                val view = AiAssistantPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    onDictatePrompt = {},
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
                val input = view.promptInputForTesting
                input.setText("أريد كتابة م")
                input.setSelection(input.text.length)
                view.replaceSuggestionAtCursor("الموعد")
                assertEquals("أريد كتابة الموعد ", input.text.toString())
                assertEquals(input.text.length, input.selectionStart)

                view.appendText("غد")
                view.replaceSuggestionAtCursor("غدًا")
                assertEquals("أريد كتابة الموعد غدًا ", input.text.toString())
                assertEquals(input.text.length, input.selectionStart)

                input.setText("Please ask we tomorrow")
                input.setSelection("Please ask we".length)
                view.replaceSuggestionAtCursor("weather")
                assertEquals("Please ask weather tomorrow", input.text.toString())
                assertEquals("Please ask weather ".length, input.selectionStart)
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun aiPanelLanguageFollowsAppSettingsInsteadOfKeyboardLayout() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        try {
            scenario.onActivity { activity ->
                val root = KeyboardRootView(activity, object : KeyboardRootView.Listener {
                    override fun onKey(action: KeyAction) = Unit
                    override fun onUiAction(action: String, value: String) = Unit
                })
                activity.setContentView(root)

                fun renderForKeyboard(lang: Lang, appLanguage: String) {
                    root.render(
                        prefs = KeyboardPreferences(appLanguage = appLanguage),
                        layout = lang.layout,
                        shift = ShiftState.OFF,
                        enterLabel = "Enter",
                        lang = lang,
                        suggested = emptyList(),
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

                renderForKeyboard(Lang.EN, "ar")
                root.setPanel("ai")
                var panel = checkNotNull(root.aiAssistantPanelForTesting)
                assertEquals("اكتب طلبك للذكاء الاصطناعي…", panel.promptInputForTesting.hint.toString())
                assertEquals("نسخ", panel.copyButtonForTesting.text.toString())
                assertEquals("لصق", panel.pasteButtonForTesting.text.toString())
                assertEquals(Gravity.RIGHT, panel.promptInputForTesting.gravity and Gravity.HORIZONTAL_GRAVITY_MASK)

                renderForKeyboard(Lang.AR, "en")
                panel = checkNotNull(root.aiAssistantPanelForTesting)
                assertEquals("Write a request for AI…", panel.promptInputForTesting.hint.toString())
                assertEquals("Copy", panel.copyButtonForTesting.text.toString())
                assertEquals("Paste", panel.pasteButtonForTesting.text.toString())
                assertEquals(Gravity.LEFT, panel.promptInputForTesting.gravity and Gravity.HORIZONTAL_GRAVITY_MASK)
            }
        } finally {
            runCatching { scenario.close() }
        }
    }

    @Test(timeout = 30_000L)
    fun answerHasNoFrameAndFloatingCopyPasteActionsStayClickable() {
        val scenario = ActivityScenario.launch(GoogleSearchTestHostActivity::class.java)
        val copied = mutableListOf<String>()
        val pasted = mutableListOf<String>()
        val answer = "إجابة مباشرة من دون إطار"
        var panel: AiAssistantPanelView? = null
        try {
            scenario.onActivity { activity ->
                val view = AiAssistantPanelView(
                    context = activity,
                    onReturnToKeyboard = {},
                    onDictatePrompt = {},
                    onPromptInputActivated = {},
                    onPromptChanged = {},
                    onSubmit = { _, _, _ -> },
                    onPreferenceChanged = { _, _, _, _ -> },
                    onCopy = { copied += it },
                    onPaste = { pasted += it },
                    onKeyboardVisibilityToggle = {},
                )
                panel = view
                activity.setContentView(view)
                val colors = KeyboardThemes.resolve(activity, "")
                view.setState(answer, "", AiAnswerStyle.AUTO, null, true, true, false, false, colors)

                val floatingActions = view.copyButtonForTesting.parent as ViewGroup
                assertTrue("Copy/paste should overlay the answer area", floatingActions.parent is FrameLayout)
                assertEquals(
                    Gravity.TOP or Gravity.END,
                    (floatingActions.layoutParams as FrameLayout.LayoutParams).gravity,
                )
                assertEquals("The answer area should not draw a frame", null, view.answerScrollForTesting.background)
                assertTrue("The floating tray should have its own surface", floatingActions.background is GradientDrawable)
                assertEquals(
                    colors.accent,
                    (view.pasteButtonForTesting.background as GradientDrawable).color?.defaultColor,
                )
                assertTrue("The copy control should be clickable", view.copyButtonForTesting.isClickable)
                assertTrue("The paste control should be clickable", view.pasteButtonForTesting.isClickable)
                view.copyButtonForTesting.performClick()
                view.pasteButtonForTesting.performClick()
            }
            assertEquals(listOf(answer), copied)
            assertEquals(listOf(answer), pasted)
            assertEquals(answer, checkNotNull(panel).answerTextForTesting.text.toString())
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
                    onDictatePrompt = {},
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
                assertEquals("Write a request for AI…", view.promptInputForTesting.hint.toString())
                assertEquals(Gravity.LEFT, view.promptInputForTesting.gravity and Gravity.HORIZONTAL_GRAVITY_MASK)
                assertEquals(Typeface.BOLD, view.promptInputForTesting.typeface.style)
                assertEquals("Copy", view.copyButtonForTesting.text.toString())
                assertEquals("Paste", view.pasteButtonForTesting.text.toString())
                assertTrue(view.answerChoiceLabelsForTesting.containsAll(listOf("Auto", "Detailed", "50")))
                assertEquals(Typeface.BOLD, view.answerTextForTesting.typeface.style)
                assertEquals(Gravity.LEFT, view.answerTextForTesting.gravity and Gravity.HORIZONTAL_GRAVITY_MASK)
                assertTrue("English answers should have more natural line spacing", view.answerTextForTesting.lineSpacingExtra > 0f)
                assertTrue("English answers should not feel cramped", view.answerTextForTesting.lineSpacingMultiplier > 1f)

                view.setState("", "", AiAnswerStyle.AUTO, null, true, true, false, true, colors)
                assertEquals("اكتب طلبك للذكاء الاصطناعي…", view.promptInputForTesting.hint.toString())
                assertEquals(Gravity.RIGHT, view.promptInputForTesting.gravity and Gravity.HORIZONTAL_GRAVITY_MASK)
                assertEquals("نسخ", view.copyButtonForTesting.text.toString())
                assertEquals("لصق", view.pasteButtonForTesting.text.toString())
                assertTrue(view.answerChoiceLabelsForTesting.containsAll(listOf("تلقائي", "مفصل", "50")))
                assertEquals(Gravity.RIGHT, view.answerTextForTesting.gravity and Gravity.HORIZONTAL_GRAVITY_MASK)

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
