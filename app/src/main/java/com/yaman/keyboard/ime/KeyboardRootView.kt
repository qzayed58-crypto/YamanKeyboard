package com.yaman.keyboard.ime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.DragEvent
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.doOnNextLayout
import androidx.core.widget.addTextChangedListener
import com.yaman.keyboard.ai.AiAnswerProvider
import com.yaman.keyboard.ai.AiAnswerDirectionPolicy
import com.yaman.keyboard.translate.LocalTranslationEngine
import com.yaman.keyboard.translate.TranslationApiKeySummary
import com.yaman.keyboard.translate.TranslationApiProvider
import com.yaman.keyboard.translate.TranslationLanguages
import com.yaman.keyboard.ai.AiApiKeySummary
import com.yaman.keyboard.ai.AiAnswerStyle
import com.yaman.keyboard.voice.VoiceTranscriptionApiKeySummary
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

/** Native toolbar and panels shown above the real Android keyboard input grid. */
class KeyboardRootView(context: Context, private val listener: Listener) : LinearLayout(context) {
    interface Listener {
        fun onKey(action: KeyAction)
        fun pinyinToneVariantsFor(base: String): List<String> = pinyinToneVariants(base)
        fun pinyinToneVariantsForCurrentInput(): List<String> = emptyList()
        fun onUiAction(action: String, value: String = "")
        fun onSuggestionsDisplayed(candidates: List<String>) {}
    }

    private val suggestions = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER }
    private val toolbar = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_LTR }
    private val translationBar = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL; visibility = GONE }
    private var suppressTranslationSelectionEvents = false
    val translationInputFocused: Boolean
        get() = translationFieldFocused
    val translationPanelOpen: Boolean
        get() = selectedPanel == "translate"
    val translationKeyInputFocused: Boolean
        get() = translationApiKeyInputFocused
    internal val translationApiKeyInputForTesting: EditText? get() = translationApiKeyInput
    internal val translationKeysPageForTesting: View? get() = translationKeysPage
    internal val translationApiKeyDoneButtonForTesting: View? get() = translationApiKeyDoneButton
    internal val translationApiKeyPasteButtonForTesting: View? get() = translationApiKeyPasteButton
    internal val translationApiKeyCancelButtonForTesting: View? get() = translationApiKeyCancelButton
    internal val translationKeyEntryContentForTesting: View? get() = translationKeyEntryPopup?.contentView
    internal val translationKeyEntryFocusableForTesting: Boolean get() = translationKeyEntryPopup?.isFocusable == true
    internal fun showTranslationApiKeyEntryForTesting() = showTranslationApiKeyEntryPopup()
    private var translationFieldFocused = false
    private var translationSelectionStart = 0
    private var translationSelectionEnd = 0
    private val translationInput = object : EditText(context) {
        override fun onSelectionChanged(selStart: Int, selEnd: Int) {
            super.onSelectionChanged(selStart, selEnd)
            if (!suppressTranslationSelectionEvents) {
                translationSelectionStart = selStart.coerceAtLeast(0)
                translationSelectionEnd = selEnd.coerceAtLeast(0)
                this@KeyboardRootView.listener.onUiAction("translation_selection", "$selStart|$selEnd")
            }
        }
    }
    private val translationInputContainer = FrameLayout(context)
    private val translationClearButton = TextView(context)
    private val targetButton = TextView(context)
    private val translationMicButton = FrameLayout(context)
    private val translationMicIcon = ImageView(context)
    private val translationStatusView = TextView(context).apply { visibility = GONE; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
    private val body = FrameLayout(context)
    private var googleSearchMode = false
    private var googleSearchKeyboardVisible = false
    private var googleSearchExpandedBodyHeight = 0
    private var googleSearchPanel: GoogleSearchPanelView? = null
    private var googleSearchBody: LinearLayout? = null
    private var aiAssistantPanel: AiAssistantPanelView? = null
    private var aiAssistantBody: LinearLayout? = null
    private var aiKeyboardVisible = true
    private var aiApiKeySummaries: List<AiApiKeySummary> = emptyList()
    private var aiGeminiApiKeySummaries: List<AiApiKeySummary> = emptyList()
    private var aiGroqApiKeySummaries: List<AiApiKeySummary> = emptyList()
    private var aiApiKeyStatus = ""
    private var aiAnswerProvider: AiAnswerProvider = AiAnswerProvider.GEMINI
    private var aiAnswerText = ""
    private var aiAnswerStatus = ""
    private var aiSearchEntryPointHtml = ""
    private var aiRequestInFlight = false
    private var aiAnswerStyle = AiAnswerStyle.AUTO
    private var aiWordLimit: Int? = null
    private var aiApiKeySettingsPopup: AiApiKeySettingsPopup? = null
    private var aiKeyEntryMode = false
    internal val googleSearchPanelForTesting: GoogleSearchPanelView? get() = googleSearchPanel
    internal val googleSearchKeyboardVisibleForTesting: Boolean get() = googleSearchKeyboardVisible
    internal val aiAssistantPanelForTesting: AiAssistantPanelView? get() = aiAssistantPanel
    internal val aiKeyboardVisibleForTesting: Boolean get() = aiKeyboardVisible
    internal val yamanKeyboardVisibleForTesting: Boolean get() = keyboard.parent === body
    internal val yamanKeyboardTopOnScreenForTesting: Int
        get() {
            val location = IntArray(2)
            keyboard.getLocationOnScreen(location)
            return location[1]
        }
    internal val keyboardTopRowOnScreenForTesting: Int
        get() {
            val location = IntArray(2)
            keyboardTopRow().getLocationOnScreen(location)
            return location[1]
        }
    val aiPromptInputFocused: Boolean get() = aiAssistantPanel?.promptInputForTesting?.hasFocus() == true
    val aiPromptText: String get() = aiAssistantPanel?.promptInputForTesting?.text?.toString().orEmpty()
    val aiPromptTextBeforeCursor: String
        get() {
            val input = aiAssistantPanel?.promptInputForTesting ?: return ""
            val text = input.text?.toString().orEmpty()
            val start = input.selectionStart
            val end = input.selectionEnd
            val cursor = if (start < 0 || end < 0) text.length else minOf(start, end).coerceIn(0, text.length)
            return text.substring(0, cursor)
        }
    val aiApiKeyInputFocused: Boolean get() = aiApiKeySettingsPopup?.isKeyInputFocused == true
    val voiceApiKeyInputFocused: Boolean get() = voiceSettingsPopup?.isKeyInputFocused == true
    internal val aiApiKeyInputForTesting: EditText? get() = aiApiKeySettingsPopup?.keyInputForTesting
    internal val aiApiKeySettingsPageForTesting: View? get() = aiApiKeySettingsPopup?.settingsPageForTesting
    internal val aiApiKeyEntryPopupShowingForTesting: Boolean get() = aiApiKeySettingsPopup?.isEntryPopupShowingForTesting == true
    internal val aiApiKeySettingsPopupShowingForTesting: Boolean get() = aiApiKeySettingsPopup?.isSettingsPopupShowingForTesting == true
    internal val aiApiKeyEntryContentForTesting: View? get() = aiApiKeySettingsPopup?.entryContentForTesting
    internal val aiApiKeyDoneButtonForTesting: View? get() = aiApiKeySettingsPopup?.doneButtonForTesting
    internal val aiApiKeyPasteButtonForTesting: View? get() = aiApiKeySettingsPopup?.pasteButtonForTesting
    internal val aiApiKeyCancelButtonForTesting: View? get() = aiApiKeySettingsPopup?.cancelButtonForTesting
    internal val aiApiKeyEntryFocusableForTesting: Boolean get() = aiApiKeySettingsPopup?.isEntryPopupFocusableForTesting == true
    internal val voiceApiKeyInputForTesting: EditText? get() = voiceSettingsPopup?.keyInputForTesting
    internal val voiceApiKeyEntryPopupShowingForTesting: Boolean get() = voiceSettingsPopup?.isEntryPopupShowingForTesting == true
    internal val voiceApiKeySettingsPopupShowingForTesting: Boolean get() = voiceSettingsPopup?.isSettingsViewAttachedForTesting == true
    internal val voiceApiKeyEntryContentForTesting: View? get() = voiceSettingsPopup?.entryContentForTesting
    internal val voiceApiKeySettingsContentForTesting: View? get() = voiceSettingsPopup?.settingsContentForTesting
    internal val voiceApiKeyDoneButtonForTesting: View? get() = voiceSettingsPopup?.doneButtonForTesting
    internal val voiceApiKeyPasteButtonForTesting: View? get() = voiceSettingsPopup?.pasteButtonForTesting
    internal val voiceApiKeyEntryFocusableForTesting: Boolean get() = voiceSettingsPopup?.isEntryPopupFocusableForTesting == true
    private val letterShortcutStore = LetterShortcutStore(context)
    private val keyboard = KeyboardView(context).apply {
        listener = object : KeyboardView.Listener {
            override fun onKey(action: KeyAction) {
                if (letterShortcutEditorOpen) handleLetterShortcutEditorKey(action)
                else if (quranSearchFocused) handleQuranSearchKey(action)
                else this@KeyboardRootView.listener.onKey(action)
            }
            override fun pinyinToneVariantsFor(base: String): List<String> =
                this@KeyboardRootView.listener.pinyinToneVariantsFor(base)
            override fun pinyinToneVariantsForCurrentInput(): List<String> =
                this@KeyboardRootView.listener.pinyinToneVariantsForCurrentInput()
            override fun onPinyinToneSelected(index: Int) {
                val tone = this@KeyboardRootView.listener.pinyinToneVariantsForCurrentInput().getOrNull(index) ?: return
                this@KeyboardRootView.listener.onKey(KeyAction.Text(tone))
            }
            override fun onKeyLongPress(action: KeyAction, behavior: KeyLongPressAction) {
                LongPressKeyTarget.fromKeyAction(action)?.let {
                    this@KeyboardRootView.listener.onUiAction("key_long_press", it.id)
                }
            }
            override fun onKeyLongPressEnded(action: KeyAction, behavior: KeyLongPressAction, cancelled: Boolean) {
                LongPressKeyTarget.fromKeyAction(action)?.let {
                    this@KeyboardRootView.listener.onUiAction("key_long_press_end", "${it.id}|$cancelled")
                }
            }
            override fun onHarakatDismissed() {
                this@KeyboardRootView.listener.onUiAction("dismiss_harakat")
            }
            override fun onLetterLongPress(letter: String, variants: List<String>, centerXInWindow: Int, topInWindow: Int) {
                if (!letterShortcutEditorOpen) showLetterShortcutPopup(letter, variants, centerXInWindow, topInWindow)
            }
        }
    }

    private var selectedPanel: String? = null
    private var settingsSubpanel: String? = null
    private var settingsParentSubpanel: String? = null
    private val settingsScrollPositions = SettingsPanelScrollPositionState()
    private var settingsScrollView: ScrollView? = null
    private var settingsPanelContent: LinearLayout? = null
    private var renderedSettingsPage: String? = null
    private var quranCatalog: QuranCatalog? = null
    private var quranSelectedSurah = 1
    private var quranSearchQuery = ""
    private var quranHistory: List<String> = emptyList()
    private var quranHistoryMode = false
    private var quranSearchFocused = false
    private var quranSearchInput: EditText? = null
    private var quranHistoryButton: FrameLayout? = null
    private var quranHistoryIcon: ImageView? = null
    private var quranResults: LinearLayout? = null
    private var quranResultsScrollView: ScrollView? = null
    private var quranContentArea: LinearLayout? = null
    private var quranOuter: LinearLayout? = null
    private var quranSurahPopup: PopupWindow? = null
    private var quranSurahButton: View? = null
    private var selectedEmojiCategory = "ibdaa"
    private val pickerScrollPositions = PickerScrollPositionState()
    private var emojiCategoryScrollView: HorizontalScrollView? = null
    private var emojiContentScrollView: ScrollView? = null
    private var emojiPanelRoot: LinearLayout? = null
    private val emojiCategoryTabs = linkedMapOf<String, TextView>()
    private var emojiRenderedRecentItems: List<String> = emptyList()
    private var emojiCategoryScrollListener: View.OnScrollChangeListener? = null
    private var emojiContentScrollListener: View.OnScrollChangeListener? = null
    private var displayedEmojiCategory: String? = null
    private var expandedClipIndex: Int? = null
    private var currentTarget = "en"
    private var lastPrefs = KeyboardPreferences()
    private var turkishLanguagePackStatus = TurkishLanguagePackStatus.NOT_DOWNLOADED
    private var indonesianLanguagePackStatus = IndonesianLanguagePackStatus.NOT_DOWNLOADED
    private var chineseLanguagePackStatus = ChineseLanguagePackStatus.NOT_DOWNLOADED
    private var koreanLanguagePackStatus = KoreanLanguagePackStatus.NOT_DOWNLOADED
    private var japaneseLanguagePackStatus = JapaneseLanguagePackStatus.NOT_DOWNLOADED
    private var frenchLanguagePackStatus = RomanceLanguagePackStatus.NOT_DOWNLOADED
    private var spanishLanguagePackStatus = RomanceLanguagePackStatus.NOT_DOWNLOADED
    private var languagePackProgress: Map<String, LanguagePackDownloadProgress> = emptyMap()
    private var pendingLanguageIds: Set<String> = emptySet()
    private var failedAutoActivationLanguageIds: Set<String> = emptySet()
    private var isArabic = true
    private var lastClipRows: List<Pair<String, Boolean>> = emptyList()
    private var lastRecents: List<String> = emptyList()
    private var translationDraft = ""
    private var translationStatus = ""
    private var micListening = false
    private var dictationTarget = "host"
    private var calculatorExpression = ""
    private var calculatorShowSteps = false
    private var calculatorTextDirection = CalculatorTextDirection.LTR
    private var translationApiKeys: List<TranslationApiKeySummary> = emptyList()
    private var translationGeminiApiKeys: List<TranslationApiKeySummary> = emptyList()
    private var translationGroqApiKeys: List<TranslationApiKeySummary> = emptyList()
    private var translationApiProvider = TranslationApiProvider.GEMINI
    private var translationApiKeyStatus = ""
    private var translationApiFreeTierAcknowledged = false
    private var translationKeysPage: LinearLayout? = null
    private var translationKeysPageContent: LinearLayout? = null
    private var translationKeysScroll: ScrollView? = null
    private var translationKeyEntryMode = false
    private var voiceProvider = "android"
    private var voiceGroqKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var voiceSettingsStatus = ""
    private var voiceKeyEntryMode = false
    private var voiceSettingsPopup: VoiceTranscriptionSettingsPopup? = null
    private var translationKeyEntryPopup: PopupWindow? = null
    private var translationApiKeyInput: EditText? = null
    private var translationApiKeyDoneButton: View? = null
    private var translationApiKeyPasteButton: View? = null
    private var translationApiKeyCancelButton: View? = null
    private var translationKeyEntryProvider = TranslationApiProvider.GEMINI
    private var translationApiKeyInputFocused = false
    private var suggestionsNow: List<String> = emptyList()
    private var clipboardSuggestionNow: String? = null
    private var chineseSuggestionsHasMore = false
    private var hasActiveInputText = false
    private val toolbarRenderCache = KeyboardToolbarRenderCache()
    private var expandedSuggestionViews: List<TextView> = emptyList()
    private var expandedSuggestionMoreArrow: TextView? = null
    private var expandedSuggestionMode = false
    private var keyboardLayout: KeyboardLayout = KeyboardLayouts.english
    private var shiftState = ShiftState.OFF
    private var enterText = "⏎"
    private var spaceText = "English"
    private var heightMode = false
    private var heightPreview = 54
    private var heightStartValue = 54
    private var heightStartY = 0f
    private var targetPickerOpen = false
    private var targetPickerView: View? = null
    private val emojiCatalog by lazy { EmojiCatalog.load(context) }
    private val emojiPressHandler = Handler(Looper.getMainLooper())
    private val emojiDeleteHandler = Handler(Looper.getMainLooper())
    private var emojiRepeatPopup: PopupWindow? = null
    private enum class ShortcutEntryType { LETTER_VARIANT, DEFAULT_PHRASE, CUSTOM_PHRASE }
    private data class ShortcutEntry(val text: String, val type: ShortcutEntryType)
    private var letterShortcutPopup: PopupWindow? = null
    private var letterShortcutPopupContainer: LinearLayout? = null
    private var letterShortcutPopupWidth = 0
    private var letterShortcutAnchorX = 0
    private var letterShortcutAnchorY = 0
    private var lastShortcutEditorPopupPosition: Pair<Int, Int>? = null
    private var shortcutPopupTrackingAttached = false
    private val shortcutPopupLayoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        repositionShortcutEditorPopup()
    }
    private var shortcutScroll: ScrollView? = null
    private var shortcutScrollY = 0
    private var shortcutEditorField: TextView? = null
    private var shortcutEditorErrorView: TextView? = null
    private var shortcutEditorOpen = false
    private var shortcutEditorDraft = ""
    private var shortcutEditorError = ""
    private var shortcutEditorInputFocused = false
    private var pendingShortcutDelete: ShortcutEntry? = null
    private var languagePackDeletionPopup: PopupWindow? = null
    private var japaneseSourcePopup: PopupWindow? = null
    private var activeShortcutLanguage = "en"
    private var activeShortcutLetter = ""
    private var activeShortcutVariants = emptyList<String>()
    val letterShortcutEditorOpen: Boolean get() = shortcutEditorOpen
    internal val selectedPanelForTesting: String? get() = selectedPanel
    private var dismissingHarakatRootTouch = false

    internal val letterShortcutPopupContentForTesting: View? get() = letterShortcutPopup?.contentView
    internal val shortcutEditorFieldForTesting: TextView? get() = shortcutEditorField
    internal val shortcutEditorDraftForTesting: String get() = shortcutEditorDraft
    internal val suggestionRowForTesting: View get() = suggestions
    internal val toolbarForTesting: ViewGroup get() = toolbar
    internal val keyboardForTesting: KeyboardView get() = keyboard
    internal fun showLetterShortcutPopupForTesting() {
        val origin = IntArray(2)
        getLocationInWindow(origin)
        showLetterShortcutPopup("h", emptyList(), origin[0] + width / 2, origin[1] + height / 2)
    }

    private val colors get() = KeyboardThemes.resolve(context, lastPrefs.theme)
private val accent get() = colors.accent
private val textColor get() = colors.text
private val mutedColor get() = if (isLightColor(textColor)) Color.parseColor("#A6AAB8") else Color.parseColor("#5B6070")
private val panelColor get() = colors.background
private val keyColor get() = colors.key
private val specialColor get() = colors.special
    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    init {
        orientation = VERTICAL
        setBackgroundColor(panelColor)
        addView(suggestions, LayoutParams(LayoutParams.MATCH_PARENT, dp(30)))
        addView(toolbar, LayoutParams(LayoutParams.MATCH_PARENT, dp(50)))
        buildTranslationBar()
        addView(translationBar, LayoutParams(LayoutParams.MATCH_PARENT, dp(40)))
        translationStatusView.apply {
            textSize = 11f
            setTextColor(mutedColor)
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(8), 0)
        }
        addView(translationStatusView, LayoutParams(LayoutParams.MATCH_PARENT, dp(22)))
        addView(body, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        showKeyboard()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN &&
            keyboard.harakatPopupVisible &&
            !isTouchInsideKeyboard(event.x, event.y) &&
            keyboard.dismissHarakatPopupFromRootTouch()
        ) {
            dismissingHarakatRootTouch = true
            return true
        }
        if (dismissingHarakatRootTouch) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                dismissingHarakatRootTouch = false
            }
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    private fun isTouchInsideKeyboard(x: Float, y: Float): Boolean {
        if (keyboard.width <= 0 || keyboard.height <= 0) return false
        val bounds = Rect(0, 0, keyboard.width, keyboard.height)
        offsetDescendantRectToMyCoords(keyboard, bounds)
        return bounds.contains(x.toInt(), y.toInt())
    }

    private fun buildTranslationBar() {
        translationBar.setPadding(dp(2), dp(2), dp(2), dp(2))
        translationInput.apply {
            textSize = 15f
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            setPadding(dp(30), 0, dp(6), 0)
            setSingleLine(true)
            ellipsize = android.text.TextUtils.TruncateAt.END
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_NONE
            showSoftInputOnFocus = false
            isFocusable = true
            isFocusableInTouchMode = true
            isCursorVisible = false
            setTextColor(textColor)
            background = roundedStroke(panelColor, 8, specialColor, dp(2))
            contentDescription = label("اكتب النص المراد ترجمته", "Type text to translate")
            setOnFocusChangeListener { _, hasFocus ->
                translationFieldFocused = hasFocus
                isCursorVisible = hasFocus
                updateTranslationBar()
            }
            setOnClickListener {
                translationFieldFocused = true
                requestFocus()
                isCursorVisible = true
                updateTranslationBar()
            }
        }
        translationInputContainer.addView(translationInput, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        translationClearButton.apply {
            text = "×"
            textSize = 19f
            includeFontPadding = false
            gravity = Gravity.CENTER
            setTextColor(mutedColor)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = label("مسح نص الترجمة", "Clear translation text")
            isClickable = true
            isFocusable = false
            setOnClickListener {
                translationFieldFocused = true
                translationInput.requestFocus()
                translationInput.setSelection(translationInput.text.length)
                updateTranslationBar()
                listener.onUiAction("translation_clear")
            }
        }
        translationInputContainer.addView(
            translationClearButton,
            FrameLayout.LayoutParams(dp(24), dp(24), Gravity.LEFT or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(3) },
        )
        translationBar.addView(translationInputContainer, LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
        targetButton.apply {
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(accent, 8)
            contentDescription = label("لغة الهدف", "Target language")
            setOnClickListener { showTargetPicker() }
        }
        translationBar.addView(targetButton, LayoutParams(dp(52), dp(34)).apply { setMargins(dp(2), 0, dp(2), 0) })
        translationMicButton.apply {
            background = rounded(accent, 8)
            contentDescription = label("إملاء نص الترجمة", "Dictate translation input")
            isClickable = true
            isFocusable = true
            isSoundEffectsEnabled = false
            setOnClickListener { listener.onUiAction("dictate_translation") }
        }
        translationMicIcon.apply {
            setImageResource(com.yaman.keyboard.R.drawable.ic_tool_microphone)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            contentDescription = null
        }
        translationMicButton.addView(translationMicIcon, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        translationBar.addView(translationMicButton, LayoutParams(dp(42), dp(34)).apply { setMargins(dp(2), 0, dp(2), 0) })
    }

    internal fun render(
        prefs: KeyboardPreferences,
        layout: KeyboardLayout,
        shift: ShiftState,
        enterLabel: String,
        lang: Lang,
        suggested: List<String>,
        clipItems: List<Pair<String, Boolean>>,
        recentItems: List<String>,
        quranHistoryItems: List<String>,
        draft: String,
        selectionStart: Int,
        selectionEnd: Int,
        translateStatus: String,
        listening: Boolean,
        listeningTarget: String,
        harakatPopupOpen: Boolean = false,
        apiKeys: List<TranslationApiKeySummary> = emptyList(),
        apiKeyStatus: String = "",
        apiFreeTierAcknowledged: Boolean = false,
        translationGeminiApiKeys: List<TranslationApiKeySummary> = emptyList(),
        translationGroqApiKeys: List<TranslationApiKeySummary> = emptyList(),
        translationApiProvider: TranslationApiProvider = TranslationApiProvider.GEMINI,
        aiKeys: List<AiApiKeySummary> = emptyList(),
        aiGeminiKeys: List<AiApiKeySummary> = emptyList(),
        aiGroqKeys: List<AiApiKeySummary> = emptyList(),
        aiKeyStatus: String = "",
        aiProvider: AiAnswerProvider = AiAnswerProvider.GEMINI,
        aiAnswer: String = "",
        aiAnswerStatus: String = "",
        aiSearchEntryPointHtml: String = "",
        aiRequestInFlight: Boolean = false,
        aiStyle: AiAnswerStyle = AiAnswerStyle.AUTO,
        aiTargetWordCount: Int? = null,
        aiKeyboardVisible: Boolean = true,
        voiceTranscriptionProvider: String = "android",
        voiceGroqApiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList(),
        voiceTranscriptionStatus: String = "",
        clipboardSuggestion: String? = null,
        turkishLanguagePackStatus: TurkishLanguagePackStatus = TurkishLanguagePackStatus.NOT_DOWNLOADED,
        indonesianLanguagePackStatus: IndonesianLanguagePackStatus = IndonesianLanguagePackStatus.NOT_DOWNLOADED,
        chineseLanguagePackStatus: ChineseLanguagePackStatus = ChineseLanguagePackStatus.NOT_DOWNLOADED,
        koreanLanguagePackStatus: KoreanLanguagePackStatus = KoreanLanguagePackStatus.NOT_DOWNLOADED,
        japaneseLanguagePackStatus: JapaneseLanguagePackStatus = JapaneseLanguagePackStatus.NOT_DOWNLOADED,
        frenchLanguagePackStatus: RomanceLanguagePackStatus = RomanceLanguagePackStatus.NOT_DOWNLOADED,
        spanishLanguagePackStatus: RomanceLanguagePackStatus = RomanceLanguagePackStatus.NOT_DOWNLOADED,
        languagePackProgress: Map<String, LanguagePackDownloadProgress> = emptyMap(),
        pendingLanguageIds: Set<String> = emptySet(),
        failedAutoActivationLanguageIds: Set<String> = emptySet(),
        chineseSuggestionsHasMore: Boolean = false,
        hasActiveInputText: Boolean = false,
    ) {
        lastPrefs = prefs
        this.turkishLanguagePackStatus = turkishLanguagePackStatus
        this.indonesianLanguagePackStatus = indonesianLanguagePackStatus
        this.chineseLanguagePackStatus = chineseLanguagePackStatus
        this.koreanLanguagePackStatus = koreanLanguagePackStatus
        this.japaneseLanguagePackStatus = japaneseLanguagePackStatus
        this.frenchLanguagePackStatus = frenchLanguagePackStatus
        this.spanishLanguagePackStatus = spanishLanguagePackStatus
        this.languagePackProgress = languagePackProgress
        this.pendingLanguageIds = pendingLanguageIds
        this.failedAutoActivationLanguageIds = failedAutoActivationLanguageIds
        if (!prefs.sevenSuggestions) expandedSuggestionMode = false
        keyboardLayout = layout
        calculatorTextDirection = CalculatorTextDirection.fromKeyboardLanguage(lang)
        shiftState = shift
        enterText = enterLabel
        spaceText = lang.displayName
        suggestionsNow = suggested
        clipboardSuggestionNow = clipboardSuggestion
        lastClipRows = clipItems
        lastRecents = recentItems
        quranHistory = quranHistoryItems.take(QuranSearch.HISTORY_LIMIT)
        translationDraft = draft
        translationSelectionStart = selectionStart.coerceIn(0, draft.length)
        translationSelectionEnd = selectionEnd.coerceIn(0, draft.length)
        translationStatus = translateStatus
        this.chineseSuggestionsHasMore = chineseSuggestionsHasMore
        this.hasActiveInputText = hasActiveInputText
        translationApiKeys = apiKeys
        this.translationGeminiApiKeys = translationGeminiApiKeys.ifEmpty {
            if (translationApiProvider == TranslationApiProvider.GEMINI) apiKeys else emptyList()
        }
        this.translationGroqApiKeys = translationGroqApiKeys.ifEmpty {
            if (translationApiProvider == TranslationApiProvider.GROQ) apiKeys else emptyList()
        }
        this.translationApiProvider = translationApiProvider
        translationApiKeyStatus = apiKeyStatus
        translationApiFreeTierAcknowledged = apiFreeTierAcknowledged
        aiApiKeySummaries = aiKeys
        aiGeminiApiKeySummaries = aiGeminiKeys.ifEmpty {
            if (aiProvider == AiAnswerProvider.GEMINI || aiProvider == AiAnswerProvider.GEMINI_SEARCH) aiKeys else emptyList()
        }
        aiGroqApiKeySummaries = aiGroqKeys.ifEmpty {
            if (aiProvider == AiAnswerProvider.GROQ) aiKeys else emptyList()
        }
        aiApiKeyStatus = aiKeyStatus
        aiAnswerProvider = aiProvider
        aiAnswerText = aiAnswer
        this.aiAnswerStatus = aiAnswerStatus
        this.aiSearchEntryPointHtml = aiSearchEntryPointHtml
        this.aiRequestInFlight = aiRequestInFlight
        aiAnswerStyle = aiStyle
        aiWordLimit = aiTargetWordCount
        this.aiKeyboardVisible = aiKeyboardVisible
        voiceProvider = voiceTranscriptionProvider
        voiceGroqKeys = voiceGroqApiKeys
        voiceSettingsStatus = voiceTranscriptionStatus
        voiceSettingsPopup?.update(voiceProvider, voiceGroqKeys, voiceSettingsStatus)
        aiApiKeySettingsPopup?.update(aiGeminiApiKeySummaries, aiGroqApiKeySummaries, aiApiKeyStatus, aiAnswerProvider)
        micListening = listening
        dictationTarget = listeningTarget
        if (!heightMode) heightPreview = prefs.keyHeight
        currentTarget = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
            .getString("translate_target", currentTarget) ?: currentTarget
        isArabic = prefs.appLanguage == "ar" || (prefs.appLanguage == "system" &&
            (resources.configuration.locales[0]?.language ?: "en").startsWith("ar"))
        body.layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        setBackgroundColor(panelColor)
        keyboard.preferences = prefs.copy(keyHeight = if (heightMode) heightPreview else prefs.keyHeight)
        keyboard.layout = layout
        keyboard.harakatPopupVisible = harakatPopupOpen
        keyboard.shift = shift
        keyboard.enterLabel = enterLabel
        keyboard.spaceLabel = lang.displayName
        val nextKeyboardLanguage = KeyboardLanguagePolicy.nextLanguage(lang.id, prefs.enabledKeyboardLanguages, prefs.installedKeyboardLanguages)
        keyboard.nextSpaceLabel = Lang.values().firstOrNull { it.id == nextKeyboardLanguage }?.displayName.orEmpty()
        keyboard.languageSwitchEnabled = prefs.enabledKeyboardLanguages.size > 1
        updateTranslationBar()
        renderToolbar()
        renderSuggestions()
        renderBody()
        if (selectedPanel == "translation_keys" && !translationKeyEntryMode) renderTranslationKeysPage()
        repositionShortcutEditorPopup()
    }

    fun setPanel(panel: String?) {
        if (panel == selectedPanel) return
        if (panel != "translation_keys" && !translationKeyEntryMode) {
            translationKeyEntryMode = false
            translationKeyEntryPopup?.dismiss()
            translationKeyEntryPopup = null
            translationApiKeyInput = null
            translationApiKeyDoneButton = null
            translationApiKeyPasteButton = null
            translationApiKeyCancelButton = null
            translationApiKeyInputFocused = false
            translationKeysPage = null
            translationKeysPageContent = null
            translationKeysScroll = null
        }
        if (panel != "ai_api_keys" && !aiKeyEntryMode) {
            aiKeyEntryMode = false
            aiApiKeySettingsPopup?.destroy()
            aiApiKeySettingsPopup = null
        }
        if (panel != "voice_transcription") {
            voiceKeyEntryMode = false
            voiceSettingsPopup?.destroy()
            voiceSettingsPopup = null
        }
        if (panel != "quran") {
            quranSearchFocused = false
            quranSearchInput?.isCursorVisible = false
            quranSearchInput?.clearFocus()
            quranSurahPopup?.dismiss()
            quranSurahPopup = null
        } else if (selectedPanel != "quran") {
            quranHistoryMode = false
        }
        val enteringTranslation = panel == "translate" && selectedPanel != "translate"
        selectedPanel = panel
        if (panel == "translate") {
            if (enteringTranslation) {
                translationFieldFocused = true
                translationInput.requestFocus()
                translationInput.setSelection(translationInput.text.length)
            }
        } else {
            translationFieldFocused = false
            translationInput.isCursorVisible = false
            translationInput.clearFocus()
        }
        if (panel != "translate") targetPickerOpen = false
        if (panel != null) heightMode = false
        if (panel != "set") {
            settingsSubpanel = null
            settingsParentSubpanel = null
        }
        updateTranslationBar()
        renderToolbar()
        renderSuggestions()
        renderBody()
        repositionShortcutEditorPopup()
    }

    fun setGoogleSearchMode(active: Boolean) {
        if (googleSearchMode == active) return
        googleSearchMode = active
        googleSearchKeyboardVisible = active
        googleSearchExpandedBodyHeight = 0
        renderToolbar()
        renderSuggestions()
        renderBody()
    }

    fun setGoogleSearchKeyboardVisible(visible: Boolean) {
        if (!googleSearchMode || googleSearchKeyboardVisible == visible) return
        googleSearchKeyboardVisible = visible
        renderToolbar()
        renderSuggestions()
        renderBody()
    }

    fun setAiKeyboardVisible(visible: Boolean) {
        if (selectedPanel != "ai" || aiKeyboardVisible == visible) return
        aiKeyboardVisible = visible
        renderSuggestions()
        renderBody()
    }

    fun appendAiPromptText(text: String) { aiAssistantPanel?.appendText(text) }
    fun deleteAiPromptBackward() { aiAssistantPanel?.deleteBackward() }
    fun clearAiPromptInput() { aiAssistantPanel?.clearPrompt() }
    fun setAiPrompt(text: String) { aiAssistantPanel?.setPrompt(text) }
    fun applyAiSuggestion(suggestion: String) { aiAssistantPanel?.replaceSuggestionAtCursor(suggestion) }
    fun submitAiPrompt() { aiAssistantPanel?.submit() }

    fun showAiApiKeySettings() {
        val popup = ensureAiApiKeySettingsPopup()
        popup.update(aiGeminiApiKeySummaries, aiGroqApiKeySummaries, aiApiKeyStatus, aiAnswerProvider)
        popup.contentView()
        if (selectedPanel == "ai_api_keys" && !aiKeyEntryMode && popup.isSettingsPopupShowingForTesting.not()) renderBody()
    }

    private fun ensureAiApiKeySettingsPopup(): AiApiKeySettingsPopup = aiApiKeySettingsPopup ?: AiApiKeySettingsPopup(
            context = context,
            anchor = keyboard,
            popupHost = this,
            topRow = { keyboardTopRow() },
            onClose = { listener.onUiAction("ai_keys_close") },
            onProviderSelected = { listener.onUiAction("ai_provider_select", it.storedValue) },
            onAddKey = { provider, key -> listener.onUiAction("ai_key_add", "${provider.storedValue}|$key") },
            onSelectKey = { provider, id -> listener.onUiAction("ai_key_select", "${provider.storedValue}|$id") },
            onDeleteKey = { provider, id -> listener.onUiAction("ai_key_delete", "${provider.storedValue}|$id") },
            onEntryOpened = {
                aiKeyEntryMode = true
                if (selectedPanel == "ai_api_keys") renderBody()
            },
            onEntryClosed = {
                if (aiKeyEntryMode) {
                    aiKeyEntryMode = false
                    if (selectedPanel == "ai_api_keys") renderBody()
                }
            },
        ).also { aiApiKeySettingsPopup = it }

    fun updateAiApiKeySettings(
        keys: List<AiApiKeySummary>,
        geminiKeys: List<AiApiKeySummary>,
        groqKeys: List<AiApiKeySummary>,
        status: String,
        provider: AiAnswerProvider,
    ) {
        aiApiKeySummaries = keys
        aiGeminiApiKeySummaries = geminiKeys
        aiGroqApiKeySummaries = groqKeys
        aiApiKeyStatus = status
        aiAnswerProvider = provider
        aiApiKeySettingsPopup?.update(geminiKeys, groqKeys, status, provider)
        if (selectedPanel == "ai_api_keys" && !aiKeyEntryMode && aiApiKeySettingsPopup?.isSettingsPopupShowingForTesting != true) renderBody()
    }

    fun dismissApiKeyEntryPopupsForServiceExit() {
        translationKeyEntryMode = false
        translationApiKeyInputFocused = false
        translationKeyEntryPopup?.dismiss()
        translationKeyEntryPopup = null
        translationApiKeyInput?.text?.clear()
        translationApiKeyInput = null
        translationApiKeyDoneButton = null
        translationApiKeyPasteButton = null
        translationApiKeyCancelButton = null
        aiKeyEntryMode = false
        aiApiKeySettingsPopup?.destroy()
        aiApiKeySettingsPopup = null
    }

    fun showVoiceTranscriptionSettings() {
        val popup = ensureVoiceSettingsPopup()
        popup.update(voiceProvider, voiceGroqKeys, voiceSettingsStatus)
        popup.contentView()
        if (selectedPanel == "voice_transcription" && !voiceKeyEntryMode &&
            popup.settingsContentForTesting?.parent !== body
        ) {
            renderBody()
        }
    }

    private fun ensureVoiceSettingsPopup(): VoiceTranscriptionSettingsPopup = voiceSettingsPopup ?: VoiceTranscriptionSettingsPopup(
        context = context,
        anchor = keyboard,
        popupHost = this,
        topRow = { keyboardTopRow() },
        onClose = { listener.onUiAction("voice_settings_close") },
        onSelectProvider = { listener.onUiAction("voice_provider_select", it) },
        onAddKey = { provider, key -> listener.onUiAction("voice_key_add", "$provider|$key") },
        onSelectKey = { provider, id -> listener.onUiAction("voice_key_select", "$provider|$id") },
        onDeleteKey = { provider, id -> listener.onUiAction("voice_key_delete", "$provider|$id") },
        onEntryOpened = {
            voiceKeyEntryMode = true
            if (selectedPanel == "voice_transcription") renderBody()
        },
        onEntryClosed = {
            if (voiceKeyEntryMode) {
                voiceKeyEntryMode = false
                if (selectedPanel == "voice_transcription") renderBody()
            }
        },
    ).also { voiceSettingsPopup = it }

    fun updateVoiceTranscriptionSettings(
        provider: String,
        groqKeys: List<VoiceTranscriptionApiKeySummary>,
        status: String,
    ) {
        voiceProvider = provider
        voiceGroqKeys = groqKeys
        voiceSettingsStatus = status
        voiceSettingsPopup?.update(provider, groqKeys, status)
    }

    fun handleVoiceApiKeyInput(action: KeyAction) {
        voiceSettingsPopup?.handleKey(action)
    }

    fun handleAiApiKeyInput(action: KeyAction) {
        aiApiKeySettingsPopup?.handleKey(action)
    }

    /** Inserts clipboard text into an open API-key field before the host editor can receive it. */
    internal fun insertClipboardTextIntoOpenApiKeyField(text: String): Boolean {
        val input = when {
            aiApiKeySettingsPopup?.isEntryPopupShowingForTesting == true -> aiApiKeySettingsPopup?.keyInputForTesting
            voiceSettingsPopup?.isEntryPopupShowingForTesting == true -> voiceSettingsPopup?.keyInputForTesting
            translationKeyEntryPopup?.isShowing == true -> translationApiKeyInput
            else -> null
        } ?: return false
        insertApiKeyText(input, text)
        return true
    }

    internal fun showAiApiKeyEntryForTesting() {
        aiApiKeySettingsPopup?.showKeyEntryForTesting()
    }

    /** Clears a focused keyboard-owned editor; false means the host app owns the input. */
    fun deleteFocusedInputBackward(): Boolean {
        if (letterShortcutEditorOpen) {
            handleLetterShortcutEditorKey(KeyAction.Backspace)
            return true
        }
        if (quranSearchFocused) {
            handleQuranSearchKey(KeyAction.Backspace)
            return true
        }
        return false
    }

    /** Deletes all text before the selection start in a focused keyboard-owned editor. */
    fun deleteFocusedInputBeforeCursor(): Boolean {
        val input = (findFocus() as? EditText)
            ?: quranSearchInput?.takeIf { quranSearchFocused && it.hasFocus() }
            ?: aiAssistantPanel?.promptInputForTesting?.takeIf { it.hasFocus() }
            ?: googleSearchPanel?.queryInputForTesting?.takeIf { it.hasFocus() }
            ?: voiceSettingsPopup?.keyInputForTesting?.takeIf { voiceSettingsPopup?.isKeyInputFocused == true }
            ?: aiApiKeySettingsPopup?.keyInputForTesting?.takeIf { aiApiKeySettingsPopup?.isKeyInputFocused == true }
            ?: translationApiKeyInput?.takeIf { translationApiKeyInputFocused }
            ?: return false
        val editable = input.text ?: return false
        val selectionStart = input.selectionStart
        val selectionEnd = input.selectionEnd
        if (selectionStart < 0 || selectionEnd < 0) return false
        val deleteEnd = minOf(selectionStart, selectionEnd).coerceIn(0, editable.length)
        if (deleteEnd > 0) editable.delete(0, deleteEnd)
        return true
    }

    fun clearFocusedInput(): Boolean {
        if (quranSearchFocused && quranSearchInput?.hasFocus() == true) {
            quranSearchInput?.text?.clear()
            return true
        }
        if (aiAssistantPanel?.promptInputForTesting?.hasFocus() == true) {
            aiAssistantPanel?.clearPrompt()
            return true
        }
        if (googleSearchPanel?.queryInputForTesting?.hasFocus() == true) {
            googleSearchPanel?.clearQuery()
            return true
        }
        if (voiceSettingsPopup?.isKeyInputFocused == true) {
            voiceSettingsPopup?.keyInputForTesting?.text?.clear()
            return true
        }
        if (aiApiKeySettingsPopup?.isKeyInputFocused == true) {
            aiApiKeySettingsPopup?.keyInputForTesting?.text?.clear()
            return true
        }
        if (translationApiKeyInputFocused) {
            translationApiKeyInput?.text?.clear()
            return true
        }
        if (selectedPanel == "calculator") {
            clearCalculatorInput()
            return true
        }
        return false
    }

    fun appendGoogleSearchText(text: String) {
        googleSearchPanel?.appendText(text)
    }

    fun googleSearchTextBeforeCursor(): String? = googleSearchPanel?.textBeforeCursor()

    fun replaceGoogleSearchPinyinTone(tone: String): Boolean = googleSearchPanel?.replacePinyinToneAtCursor(tone) == true

    fun deleteGoogleSearchBackward() {
        googleSearchPanel?.deleteBackward()
    }

    fun setGoogleSearchQuery(query: String) {
        googleSearchPanel?.setQuery(query)
    }

    fun applyGoogleSearchSuggestion(suggestion: String) {
        googleSearchPanel?.replaceCurrentWordWithSuggestion(suggestion)
    }

    fun submitGoogleSearch() {
        googleSearchPanel?.submitSearch()
    }

    fun clearCalculatorInput() {
        calculatorExpression = ""
        calculatorShowSteps = false
    }

    fun setExpandedSuggestionMode(active: Boolean) {
        val next = active && lastPrefs.sevenSuggestions
        if (expandedSuggestionMode == next) return
        expandedSuggestionMode = next
        renderToolbar()
    }

    fun setTranslationInputFocused(focused: Boolean) {
        if (selectedPanel != "translate") return
        if (focused) {
            translationFieldFocused = true
            if (!translationInput.hasFocus()) translationInput.requestFocus()
        } else {
            translationFieldFocused = false
            translationInput.isCursorVisible = false
            translationInput.clearFocus()
        }
        updateTranslationBar()
    }

    private fun label(ar: String, en: String) = if (isArabic) ar else en

    private fun updateTranslationBar() {
        suppressTranslationSelectionEvents = true
        if (translationInput.text.toString() != translationDraft) {
            translationInput.setText(translationDraft)
        }
        val safeStart = translationSelectionStart.coerceIn(0, translationDraft.length)
        val safeEnd = translationSelectionEnd.coerceIn(0, translationDraft.length)
        translationInput.setSelection(safeStart, safeEnd)
        suppressTranslationSelectionEvents = false
        translationInput.hint = label("اكتب النص المراد ترجمته…", "Type text to translate…")
        translationInput.gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
        translationInput.isCursorVisible = translationFieldFocused
        translationInput.setTextColor(if (translationDraft.isEmpty()) mutedColor else textColor)
        translationInput.background = roundedStroke(panelColor, 8, if (translationFieldFocused) accent else specialColor, dp(if (translationFieldFocused) 2 else 1))
        translationClearButton.setTextColor(if (translationDraft.isEmpty()) mutedColor else textColor)
        translationClearButton.contentDescription = label("مسح نص الترجمة", "Clear translation text")
        targetButton.text = targetChip(currentTarget) + if (targetPickerOpen) " ▴" else " ▾"
        translationStatusView.text = translationStatus
        translationStatusView.setTextColor(mutedColor)
        translationStatusView.gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
        translationMicButton.background = rounded(if (micListening && dictationTarget == "translation") Color.parseColor("#E5484D") else accent, 8)
    }

    private fun renderToolbar() {
        val expandedSuggestionsVisible = !googleSearchMode && isExpandedSuggestionToolbarVisible()
        val signature = KeyboardToolbarRenderSignature(
            selectedPanel = selectedPanel,
            googleSearchMode = googleSearchMode,
            toolbarOrder = lastPrefs.toolbarOrder.toList(),
            appLanguage = lastPrefs.appLanguage,
            isArabic = isArabic,
            theme = lastPrefs.theme,
            micListening = micListening,
            keyboardLayoutId = keyboardLayout.id,
            expandedSuggestionsVisible = expandedSuggestionsVisible,
            chineseSuggestionsHasMore = chineseSuggestionsHasMore,
        )
        if (!toolbarRenderCache.shouldRender(signature)) {
            if (expandedSuggestionsVisible) updateExpandedSuggestionViews()
            return
        }
        expandedSuggestionViews = emptyList()
        expandedSuggestionMoreArrow = null
        toolbar.removeAllViews()
        toolbar.visibility = if (selectedPanel == "ai") View.GONE else View.VISIBLE
        if (selectedPanel == "ai") return
        if (expandedSuggestionsVisible) {
            renderExpandedSuggestionToolbar()
            return
        }
        val icons = mapOf(
            "set" to com.yaman.keyboard.R.drawable.ic_tool_settings,
            "quran" to com.yaman.keyboard.R.drawable.ic_tool_quran,
            "clip" to com.yaman.keyboard.R.drawable.ic_tool_clipboard,
            "emo" to com.yaman.keyboard.R.drawable.ic_tool_emoji,
            "calculator" to com.yaman.keyboard.R.drawable.ic_tool_calculator,
            "google" to com.yaman.keyboard.R.drawable.ic_tool_google_search,
            "tr" to com.yaman.keyboard.R.drawable.ic_tool_translate,
            "mic" to com.yaman.keyboard.R.drawable.ic_tool_microphone,
        )
        val names = mapOf(
            "set" to label("الإعدادات", "Settings"),
            "quran" to label("المصحف الشريف", "Qur'an"),
            "clip" to label("الحافظة", "Clipboard"),
            "emo" to label("الرموز التعبيرية", "Emoji"),
            "calculator" to label("الحاسبة", "Calculator"),
            "google" to label("بحث", "Search"),
            "tr" to label("الترجمة", "Translate"),
            "mic" to label("الإملاء الصوتي", "Voice typing"),
        )
        lastPrefs.toolbarOrder.filterNot { it == "ai" }.forEach { id ->
            val selected = selectedPanel == id || (id == "tr" && selectedPanel == "translate")
            val recording = id == "mic" && micListening
            val frame = FrameLayout(context).apply {
                tag = id
                contentDescription = names[id]
                isClickable = true
                isFocusable = true
                if (id == "mic") isSoundEffectsEnabled = false
                setOnClickListener {
                    if (id == "set" && selectedPanel != "set") settingsSubpanel = null
                    listener.onUiAction("tool", id)
                }
                if (selected) background = rounded(accent, 12)
                else setBackgroundColor(Color.TRANSPARENT)
            }
            val icon: View = ImageView(context).apply {
                setImageResource(icons[id] ?: com.yaman.keyboard.R.drawable.ic_tool_settings)
                val tint = if (selected || recording) Color.WHITE else textColor
                imageTintList = ColorStateList.valueOf(tint)
                contentDescription = null
                if (id == "mic") {
                    background = oval(if (recording) Color.parseColor("#E5484D") else withAlpha(accent, 64))
                    scaleX = 0.8f
                    scaleY = 0.8f
                }
            }
            val iconSize = if (id == "mic") dp(38) else dp(25)
            frame.addView(icon, FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))
            frame.setOnLongClickListener {
                if (Build.VERSION.SDK_INT < 24) return@setOnLongClickListener false
                val payload = ClipData.newPlainText("yaman-tool", id)
                frame.startDragAndDrop(payload, DragShadowBuilder(frame), id, 0)
            }
            frame.setOnDragListener { view, event ->
                when (event.action) {
                    DragEvent.ACTION_DROP -> {
                        val source = event.localState as? String
                        val target = view.tag as? String
                        if (source != null && target != null && source != target) {
                            val order = lastPrefs.toolbarOrder.toMutableList()
                            order.remove(source)
                            order.add(order.indexOf(target).coerceAtLeast(0), source)
                            listener.onUiAction("toolbar_order", order.joinToString(","))
                        }
                        true
                    }
                    else -> true
                }
            }
            toolbar.addView(frame, LayoutParams(0, dp(48), 1f).apply { setMargins(dp(2), dp(1), dp(2), dp(1)) })
        }
    }

    private fun isExpandedSuggestionToolbarVisible(): Boolean =
        shouldShowExpandedSuggestionToolbar(
            sevenSuggestions = lastPrefs.sevenSuggestions && expandedSuggestionMode,
            hasInputText = suggestionsNow.isNotEmpty(),
            candidateCount = suggestionsNow.size,
            translationPanelOpen = selectedPanel == "translate",
        ) && keyboardLayout.id in SUGGESTION_LAYOUT_IDS && (selectedPanel == null || selectedPanel == "translate")

    private fun expandedSuggestionMiddleWords(): List<String> {
        if (suggestionsNow.firstOrNull() == SharedSuggestionPolicy.REMINDER_PHRASE) {
            val firstAlternative = suggestionsNow.getOrNull(1).orEmpty()
            val secondAlternative = suggestionsNow.getOrNull(2).orEmpty()
            return if (keyboardLayout.id == "ar") {
                listOf(firstAlternative, SharedSuggestionPolicy.REMINDER_PHRASE, secondAlternative)
            } else {
                listOf(secondAlternative, SharedSuggestionPolicy.REMINDER_PHRASE, firstAlternative)
            }
        }
        return middleSuggestionChildOrder(
            splitSuggestionRows(suggestionsNow).expanded,
            rightToLeft = keyboardLayout.id == "ar",
            primaryLeft = keyboardLayout.id == Lang.ZH.id,
        )
    }

    private fun bindExpandedSuggestionView(view: TextView, word: String) {
        val isProfanityReminder = word == SharedSuggestionPolicy.REMINDER_PHRASE
        view.text = word
        view.textSize = if (isProfanityReminder) 12f else 17f
        view.gravity = Gravity.CENTER
        view.setTextColor(textColor)
        view.isClickable = word.isNotEmpty() && !isProfanityReminder
        view.isFocusable = word.isNotEmpty() && !isProfanityReminder
        view.maxLines = 1
        view.includeFontPadding = !isProfanityReminder
        view.ellipsize = if (isProfanityReminder) null else android.text.TextUtils.TruncateAt.END
        view.contentDescription = if (isProfanityReminder) SharedSuggestionPolicy.REMINDER_PHRASE else null
        view.textScaleX = 1f
        if (isProfanityReminder) {
            view.post {
                val available = view.width - view.paddingLeft - view.paddingRight
                val measured = view.paint.measureText(SharedSuggestionPolicy.REMINDER_PHRASE)
                if (available > 0 && measured > available) view.textScaleX = available / measured
            }
        }
        view.setOnClickListener {
            if (word.isNotEmpty() && !isProfanityReminder && !acceptShortcutEditorSuggestion(word)) {
                listener.onUiAction(suggestionActionForRow(isTopRow = false), word)
            }
        }
        view.setOnLongClickListener {
            if (isProfanityReminder) false else showSuggestionDeletePopup(view, word)
        }
    }

    private fun updateExpandedSuggestionViews() {
        val middleSuggestions = expandedSuggestionMiddleWords()
        expandedSuggestionViews.forEachIndexed { index, view ->
            bindExpandedSuggestionView(view, middleSuggestions.getOrNull(index).orEmpty())
        }
        expandedSuggestionMoreArrow?.visibility =
            if (keyboardLayout.id == Lang.ZH.id && chineseSuggestionsHasMore) View.VISIBLE else View.GONE
    }

    private fun renderExpandedSuggestionToolbar() {
        toolbar.layoutDirection = View.LAYOUT_DIRECTION_LTR
        val toggle = FrameLayout(context).apply {
            contentDescription = label("العودة إلى شريط الأدوات", "Return to keyboard toolbar")
            isClickable = true
            isFocusable = true
            background = oval(accent)
            setOnClickListener { listener.onUiAction("suggestion_toolbar") }
        }
        val toggleIcon = ImageView(context).apply {
            setImageResource(com.yaman.keyboard.R.drawable.ic_tool_three_squares)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            contentDescription = null
        }
        toggle.addView(toggleIcon, FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER))
        toolbar.addView(toggle, LayoutParams(dp(46), dp(46)).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })

        val middleSuggestions = expandedSuggestionMiddleWords()
        val middle = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = if (keyboardLayout.id == "ar") View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }
        val textViews = mutableListOf<TextView>()
        repeat(3) { index ->
            if (index > 0) {
                middle.addView(View(context).apply { setBackgroundColor(withAlpha(textColor, 48)) }, LayoutParams(dp(1), dp(24)))
            }
            val suggestion = TextView(context)
            bindExpandedSuggestionView(suggestion, middleSuggestions.getOrNull(index).orEmpty())
            textViews += suggestion
            if (index == 2) {
                val slot = FrameLayout(context)
                slot.addView(suggestion, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                val more = TextView(context).apply {
                    text = "→"
                    textSize = 10f
                    gravity = Gravity.CENTER
                    setTextColor(accent)
                    includeFontPadding = false
                    contentDescription = label("اقتراحات صينية إضافية", "More Chinese suggestions")
                    isClickable = true
                    isFocusable = true
                    background = ColorDrawable(Color.TRANSPARENT)
                    visibility = if (keyboardLayout.id == Lang.ZH.id && chineseSuggestionsHasMore) View.VISIBLE else View.GONE
                    setOnClickListener { listener.onUiAction("expand_chinese_suggestions") }
                }
                expandedSuggestionMoreArrow = more
                slot.addView(more, FrameLayout.LayoutParams(dp(15), LayoutParams.MATCH_PARENT, Gravity.RIGHT or Gravity.CENTER_VERTICAL))
                middle.addView(slot, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            } else {
                middle.addView(suggestion, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            }
        }
        expandedSuggestionViews = textViews
        toolbar.addView(middle, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(2), 0, dp(2), 0) })

        val mic = FrameLayout(context).apply {
            contentDescription = label("الإملاء الصوتي", "Voice typing")
            isClickable = true
            isFocusable = true
            isSoundEffectsEnabled = false
            background = oval(if (micListening) Color.parseColor("#E5484D") else withAlpha(accent, 76))
            setOnClickListener { listener.onUiAction("tool", "mic") }
        }
        val micIcon = ImageView(context).apply {
            setImageResource(com.yaman.keyboard.R.drawable.ic_tool_microphone)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            contentDescription = null
        }
        mic.addView(micIcon, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        toolbar.addView(mic, LayoutParams(dp(46), dp(46)).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
    }

    private fun renderSuggestions() {
        val aiMode = !googleSearchMode && selectedPanel == "ai"
        val profanityReminderActive = suggestionsNow.firstOrNull() == SharedSuggestionPolicy.REMINDER_PHRASE
        val showClipboardSuggestion = !profanityReminderActive && !googleSearchMode && !aiMode && selectedPanel == null && !clipboardSuggestionNow.isNullOrBlank()
        val hasSearchSuggestions = suggestionsNow.any { it.isNotBlank() }
        suggestions.visibility = if (googleSearchMode) {
            if (hasSearchSuggestions) View.VISIBLE else View.GONE
        } else if (profanityReminderActive) View.GONE else if (aiMode) View.VISIBLE else if ((suggestionsNow.isEmpty() && !showClipboardSuggestion) || (keyboardLayout.id !in SUGGESTION_LAYOUT_IDS && !showClipboardSuggestion) || (selectedPanel != null && selectedPanel != "translate")) View.GONE else View.VISIBLE
        if (suggestions.visibility == View.GONE) {
            val expandedDisplayed = if (!googleSearchMode && !aiMode && isExpandedSuggestionToolbarVisible()) {
                splitSuggestionRows(suggestionsNow).expanded
            } else emptyList()
            listener.onSuggestionsDisplayed(expandedDisplayed)
            return
        }
        val arabicSuggestions = keyboardLayout.id == "ar"
        val translationSuggestionsActive = !googleSearchMode && selectedPanel == "translate" && translationFieldFocused
        val suggestionCount = when {
            googleSearchMode -> minOf(GoogleSearchSuggestionsPolicy.TOP_ROW_COUNT, suggestionsNow.count { it.isNotBlank() })
            aiMode -> 4
            translationSuggestionsActive || lastPrefs.sevenSuggestions || !hasActiveInputText -> 4
            else -> defaultSuggestionCount(Lang.fromId(keyboardLayout.id))
        }
        suggestions.layoutDirection = if (arabicSuggestions || lastPrefs.sevenSuggestions) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_INHERIT
        val compactSuggestions = when {
            googleSearchMode -> topSuggestionCandidates(suggestionsNow, sevenSuggestions = true, visibleSlots = suggestionCount)
            translationSuggestionsActive -> translationSuggestionCandidates(suggestionsNow)
            else -> topSuggestionCandidates(suggestionsNow, lastPrefs.sevenSuggestions, suggestionCount)
        }
        val normalDisplaySuggestions = compactSuggestions.toMutableList()
        if (!translationSuggestionsActive && arabicSuggestions && (!lastPrefs.sevenSuggestions || suggestionsNow.size <= 4) && normalDisplaySuggestions.isNotEmpty()) {
            val preferred = normalDisplaySuggestions.removeAt(0)
            normalDisplaySuggestions.add(minOf(1, normalDisplaySuggestions.size), preferred)
        }
        val displaySuggestions = if (showClipboardSuggestion) {
            listOf(clipboardSuggestionNow.orEmpty()) + normalDisplaySuggestions.take(suggestionCount - 1)
        } else normalDisplaySuggestions
        while (suggestions.childCount > suggestionCount) {
            suggestions.removeViewAt(suggestions.childCount - 1)
        }
        while (suggestions.childCount < suggestionCount) {
            val horizontalMargin = if (arabicSuggestions) dp(1) else dp(3)
            suggestions.addView(
                TextView(context),
                LayoutParams(0, dp(30), 1f).apply { setMargins(horizontalMargin, 0, horizontalMargin, 0) },
            )
        }
        repeat(suggestionCount) { index ->
            val word = displaySuggestions.getOrNull(index).orEmpty()
            val isClipboardSuggestion = showClipboardSuggestion && index == 0
            val v = suggestions.getChildAt(index) as TextView
            v.text = word
            v.textSize = if (arabicSuggestions) 14f else 16f
            v.gravity = Gravity.CENTER
            v.setTextColor(textColor)
            v.isClickable = word.isNotEmpty()
            v.contentDescription = if (isClipboardSuggestion) label("لصق النص المنسوخ", "Paste copied text") else null
            v.maxLines = 1
            v.ellipsize = android.text.TextUtils.TruncateAt.END
            v.setOnClickListener {
                if (word.isNotEmpty()) {
                    if (isClipboardSuggestion) listener.onUiAction("clipboard_suggestion", clipboardSuggestionNow.orEmpty())
                    else if (acceptShortcutEditorSuggestion(word)) return@setOnClickListener
                    else if (googleSearchMode) listener.onUiAction("google_suggestion", word)
                    else if (aiMode) listener.onUiAction("ai_suggestion", word)
                    else listener.onUiAction(
                        suggestionActionForRow(isTopRow = true, translationInputActive = translationSuggestionsActive),
                        word,
                    )
                }
            }
            v.setOnLongClickListener { if (isClipboardSuggestion) false else showSuggestionDeletePopup(v, word) }
            val isHighlightedSuggestion = !isClipboardSuggestion && index == if (showClipboardSuggestion) 2 else 1
            when {
                isClipboardSuggestion -> {
                    v.background = rounded(withAlpha(accent, 72), 8)
                    v.isSelected = false
                    v.isActivated = true
                }
                isHighlightedSuggestion -> {
                    v.background = rounded(withAlpha(specialColor, 80), 8)
                    v.isSelected = true
                    v.isActivated = false
                }
                else -> {
                    if (v.isSelected || v.isActivated) v.background = null
                    v.isSelected = false
                    v.isActivated = false
                }
            }
            val horizontalMargin = if (arabicSuggestions) dp(1) else dp(3)
            val currentParams = v.layoutParams as? LinearLayout.LayoutParams
            if (currentParams == null || currentParams.width != 0 || currentParams.height != dp(30) ||
                currentParams.weight != 1f || currentParams.leftMargin != horizontalMargin ||
                currentParams.rightMargin != horizontalMargin
            ) {
                v.layoutParams = LayoutParams(0, dp(30), 1f).apply {
                    setMargins(horizontalMargin, 0, horizontalMargin, 0)
                }
            }
        }
        val actuallyDisplayed = buildList {
            if (!googleSearchMode && !aiMode) {
                displaySuggestions.forEachIndexed { index, word ->
                    val isClipboardSuggestion = showClipboardSuggestion && index == 0
                    if (!isClipboardSuggestion && word.isNotBlank()) add(word)
                }
                if (isExpandedSuggestionToolbarVisible()) {
                    addAll(splitSuggestionRows(suggestionsNow).expanded)
                }
            }
        }
        listener.onSuggestionsDisplayed(actuallyDisplayed)
    }

    private fun showSuggestionDeletePopup(anchor: View, word: String): Boolean {
        if (word.isBlank()) return false
        val danger = Color.parseColor("#E5484D")
        val deleteButton = TextView(context).apply {
            text = label("حذف الاقتراح", "Delete suggestion")
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(danger)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = roundedStroke(keyColor, 8, danger, dp(2))
            contentDescription = label("حذف هذا الاقتراح", "Delete this suggestion")
            isClickable = true
            isFocusable = true
        }
        val popup = PopupWindow(deleteButton, dp(164), dp(50), true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            elevation = dp(8).toFloat()
        }
        deleteButton.setOnClickListener {
            popup.dismiss()
            listener.onUiAction("delete_suggestion", word)
        }
        popup.showAsDropDown(anchor, 0, dp(4))
        return true
    }

    private fun renderGoogleSearchBody(baseHeight: Int, panelHeight: Int) {
        val panel = googleSearchPanel ?: GoogleSearchPanelView(context, onReturnToKeyboard = {
            listener.onUiAction("google_search_close")
        }, initialUrl = GoogleSearchUrlPolicy.DEFAULT_URL,
            onDictateSearch = { listener.onUiAction("google_search_voice") },
            onSearchSubmitted = { setGoogleSearchKeyboardVisible(false) },
            onKeyboardVisibilityToggle = { setGoogleSearchKeyboardVisible(it) },
            onQueryChanged = { query, selectionStart, selectionEnd ->
                listener.onUiAction(
                    "google_search_changed",
                    JSONObject()
                        .put("query", query)
                        .put("selectionStart", selectionStart)
                        .put("selectionEnd", selectionEnd)
                        .toString(),
                )
            })
            .also { googleSearchPanel = it }
        val existingBody = googleSearchBody
        panel.setVoiceInputListening(micListening && dictationTarget == "search")
        panel.setKeyboardVisible(googleSearchKeyboardVisible)
        panel.refreshLanguage()
        if (existingBody?.parent === body && existingBody.childCount == 4 &&
            existingBody.getChildAt(0) === panel && existingBody.getChildAt(1) === suggestions &&
            existingBody.getChildAt(2) === toolbar && existingBody.getChildAt(3) === keyboard
        ) {
            panel.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, panelHeight)
            if (!googleSearchKeyboardVisible) suggestions.visibility = View.GONE
            suggestions.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(30))
            toolbar.visibility = if (googleSearchKeyboardVisible) View.VISIBLE else View.GONE
            toolbar.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(50))
            keyboard.visibility = if (googleSearchKeyboardVisible) View.VISIBLE else View.GONE
            keyboard.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, baseHeight)
            return
        }
        detachKeyboardFromParent()
        (suggestions.parent as? ViewGroup)?.removeView(suggestions)
        (toolbar.parent as? ViewGroup)?.removeView(toolbar)
        (panel.parent as? ViewGroup)?.removeView(panel)
        body.removeAllViews()
        val column = LinearLayout(context).apply {
            orientation = VERTICAL
            setBackgroundColor(panelColor)
        }
        column.addView(panel, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, panelHeight))
        if (!googleSearchKeyboardVisible) suggestions.visibility = View.GONE
        column.addView(suggestions, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(30)))
        toolbar.visibility = if (googleSearchKeyboardVisible) View.VISIBLE else View.GONE
        column.addView(toolbar, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(50)))
        keyboard.visibility = if (googleSearchKeyboardVisible) View.VISIBLE else View.GONE
        column.addView(keyboard, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, baseHeight))
        body.addView(column, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        googleSearchBody = column
    }

    private fun googleSearchPanelHeight(): Int {
        val noteHeight = if (googleSearchPanel?.infoNoteForTesting?.visibility == View.VISIBLE) dp(20) else 0
        return dp(50) + noteHeight
    }

    private fun renderAiBody(baseHeight: Int) {
        val panel = aiAssistantPanel ?: AiAssistantPanelView(
            context = context,
            onReturnToKeyboard = { listener.onUiAction("ai_close") },
            onDictatePrompt = { listener.onUiAction("dictate_ai") },
            onPromptInputActivated = { listener.onUiAction("ai_prompt_focus") },
            onPromptChanged = { listener.onUiAction("ai_prompt_changed", it) },
            onSubmit = { prompt, style, words ->
                listener.onUiAction("ai_submit", JSONObject()
                    .put("prompt", prompt)
                    .put("style", style.name)
                    .put("words", words ?: JSONObject.NULL)
                    .toString())
            },
            onPreferenceChanged = { style, words, prompt, regenerate ->
                listener.onUiAction("ai_preference_changed", JSONObject()
                    .put("style", style.name)
                    .put("words", words ?: JSONObject.NULL)
                    .put("prompt", prompt)
                    .put("regenerate", regenerate)
                    .toString())
            },
            onCopy = { listener.onUiAction("ai_copy", it) },
            onPaste = { listener.onUiAction("ai_paste", it) },
            onKeyboardVisibilityToggle = { listener.onUiAction("ai_keyboard", it.toString()) },
        ).also { aiAssistantPanel = it }
        panel.setState(
            answer = aiAnswerText,
            status = aiAnswerStatus,
            style = aiAnswerStyle,
            wordLimit = aiWordLimit,
            isArabic = isArabic,
            answerIsArabic = AiAnswerDirectionPolicy.isArabic(aiAnswerText, isArabic),
            requestInFlight = aiRequestInFlight,
            keyboardVisible = aiKeyboardVisible,
            colors = colors,
            searchEntryPointHtml = aiSearchEntryPointHtml,
            isRecording = micListening && dictationTarget == "ai",
        )

        val existingBody = aiAssistantBody
        if (existingBody?.parent === body && existingBody.childCount == 2 &&
            existingBody.getChildAt(0) === panel && existingBody.getChildAt(1) === keyboard
        ) {
            panel.layoutParams = LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT,
                if (aiKeyboardVisible) dp(194).coerceAtMost(baseHeight) else baseHeight,
            )
            keyboard.visibility = if (aiKeyboardVisible) View.VISIBLE else View.GONE
            keyboard.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, baseHeight)
            return
        }
        detachKeyboardFromParent()
        (panel.parent as? ViewGroup)?.removeView(panel)
        body.removeAllViews()
        val column = LinearLayout(context).apply {
            orientation = VERTICAL
            setBackgroundColor(panelColor)
        }
        val panelHeight = if (aiKeyboardVisible) dp(194).coerceAtMost(baseHeight) else baseHeight
        column.addView(panel, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, panelHeight))
        keyboard.visibility = if (aiKeyboardVisible) View.VISIBLE else View.GONE
        column.addView(keyboard, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, baseHeight))
        body.addView(column, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        aiAssistantBody = column
    }

    private fun renderBody() {
        rememberSettingsScrollPosition()
        translationBar.visibility = if (!googleSearchMode && selectedPanel == "translate") View.VISIBLE else View.GONE
        translationStatusView.visibility = if (!googleSearchMode && selectedPanel == "translate" && translationStatus.isNotBlank()) View.VISIBLE else View.GONE
        val baseHeight = dp(lastPrefs.keyHeight * keyboardLayout.rows.size + lastPrefs.keyGap * (keyboardLayout.rows.size - 1) + 8)
        if (googleSearchMode) {
            val searchPanelHeight = googleSearchPanelHeight()
            val suggestionHeight = if (googleSearchKeyboardVisible && suggestions.visibility == View.VISIBLE) dp(30) else 0
            val toolbarHeight = if (googleSearchKeyboardVisible && toolbar.visibility == View.VISIBLE) dp(50) else 0
            val keyboardHeight = if (googleSearchKeyboardVisible) baseHeight else 0
            if (googleSearchKeyboardVisible) {
                googleSearchExpandedBodyHeight = searchPanelHeight + suggestionHeight + toolbarHeight + baseHeight
            }
            val displayedPanelHeight = if (googleSearchKeyboardVisible) {
                searchPanelHeight
            } else {
                googleSearchExpandedBodyHeight.takeIf { it > 0 } ?: searchPanelHeight
            }
            body.layoutParams = LayoutParams(
                LayoutParams.MATCH_PARENT,
                displayedPanelHeight + suggestionHeight + toolbarHeight + keyboardHeight,
            )
            renderGoogleSearchBody(baseHeight, displayedPanelHeight)
            return
        }
        if (suggestions.parent !== this) {
            (suggestions.parent as? ViewGroup)?.removeView(suggestions)
            addView(suggestions, 0, LayoutParams(LayoutParams.MATCH_PARENT, dp(30)))
        }
        if (toolbar.parent !== this) {
            (toolbar.parent as? ViewGroup)?.removeView(toolbar)
            addView(toolbar, 1, LayoutParams(LayoutParams.MATCH_PARENT, dp(50)))
        }
        googleSearchPanel?.destroy()
        googleSearchPanel = null
        googleSearchBody = null
        if (!heightMode && selectedPanel == "ai") {
            body.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, baseHeight + if (aiKeyboardVisible) dp(194) else 0)
            renderAiBody(baseHeight)
            return
        }
        val extraHeight = (if (heightMode) dp(96) else 0) +
            (if (!heightMode && selectedPanel == "quran" && quranSearchFocused) baseHeight else 0) +
            (if (!heightMode && selectedPanel == "calculator") dp(24) else 0)
        body.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, baseHeight + extraHeight)
        val keepPicker = selectedPanel == "translate" && targetPickerOpen &&
            targetPickerView != null && body.childCount == 2 && body.getChildAt(1) === targetPickerView
        if (keepPicker) return
        if (!heightMode && selectedPanel == "voice_transcription" && !voiceKeyEntryMode &&
            voiceSettingsPopup?.settingsContentForTesting?.parent === body
        ) return
        if (!heightMode && selectedPanel == "ai_api_keys" && !aiKeyEntryMode &&
            aiApiKeySettingsPopup?.settingsPageForTesting?.parent === body
        ) return
        if (!heightMode && selectedPanel == "translation_keys" && !translationKeyEntryMode && translationKeysPage?.parent === body) return
        val keepKeyboard = !heightMode && (selectedPanel == null || selectedPanel == "translate" ||
            (selectedPanel == "translation_keys" && translationKeyEntryMode) ||
            (selectedPanel == "ai_api_keys" && aiKeyEntryMode) ||
            (selectedPanel == "voice_transcription" && voiceKeyEntryMode))
        targetPickerView = null
        if (keepKeyboard) {
            // Detaching this View during a key callback cancels ACTION_DOWN and breaks held-key repeat.
            showKeyboard()
            if (selectedPanel == "translate" && targetPickerOpen) renderTargetPickerList()
            return
        }
        if (selectedPanel == "emo" && emojiPanelRoot?.parent === body) {
            rememberEmojiScrollPosition()
            updateEmojiCategoryTabStyles()
            if (shouldRebuildEmojiGrid(displayedEmojiCategory, selectedEmojiCategory, emojiRenderedRecentItems, lastRecents)) {
                updateEmojiContentInPlace()
            }
            return
        }
        if (selectedPanel == "quran" && quranOuter?.parent === body) {
            rememberQuranScrollPosition()
            updateQuranHistoryButton()
            renderQuranResults(quranCatalog, preserveScroll = true)
            return
        }
        if (selectedPanel == "set" && !heightMode && settingsScrollView?.parent === body) {
            renderScrollPanel(::settingsPanel, isSettings = true)
            return
        }
        if (selectedPanel == "emo") rememberEmojiScrollPosition()
        if (selectedPanel == "quran") rememberQuranScrollPosition()
        settingsScrollView = null
        settingsPanelContent = null
        renderedSettingsPage = null
        body.removeAllViews()
        when {
            heightMode -> renderHeightMode()
            selectedPanel == "set" -> renderScrollPanel(::settingsPanel, isSettings = true)
            selectedPanel == "calculator" -> calculatorPanel()
            selectedPanel == "clip" -> renderScrollPanel(::clipboardPanel)
            selectedPanel == "emo" -> emojiPanel()
            selectedPanel == "ai_api_keys" -> renderAiApiKeySettingsBody()
            selectedPanel == "translation_keys" -> renderTranslationKeysBody()
            selectedPanel == "voice_transcription" -> renderVoiceSettingsBody()
            selectedPanel == "quran" -> quranPanel(baseHeight)
            else -> showKeyboard()
        }
    }

    private fun renderVoiceSettingsBody() {
        val settings = ensureVoiceSettingsPopup().contentView()
        (settings.parent as? ViewGroup)?.removeView(settings)
        body.addView(settings, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addFloatingKeyboardButton()
    }

    private fun renderAiApiKeySettingsBody() {
        val settings = ensureAiApiKeySettingsPopup().contentView()
        (settings.parent as? ViewGroup)?.removeView(settings)
        body.addView(settings, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addFloatingKeyboardButton()
    }

    private fun quranPanel(baseHeight: Int) {
        quranSearchInput = null
        quranHistoryButton = null
        quranHistoryIcon = null
        quranResults = null
        quranResultsScrollView = null
        quranContentArea = null
        quranOuter = null
        quranSurahButton = null
        val catalog = loadQuranCatalog()
        val outer = LinearLayout(context).apply {
            orientation = VERTICAL
            setBackgroundColor(panelColor)
        }
        val contentArea = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(5), dp(4), dp(5), dp(4))
        }
        quranOuter = outer
        quranContentArea = contentArea
        outer.addView(
            contentArea,
            if (quranSearchFocused) LayoutParams(LayoutParams.MATCH_PARENT, baseHeight)
            else LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f),
        )

        val controls = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        contentArea.addView(controls, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))

        val historyButton = FrameLayout(context).apply {
            contentDescription = label("آخر 20 آية مستخدمة", "Last 20 verses used")
            isClickable = true
            isFocusable = true
            background = rounded(withAlpha(accent, 70), 12)
        }
        quranHistoryButton = historyButton
        val historyIcon = ImageView(context).apply {
            setImageResource(com.yaman.keyboard.R.drawable.ic_tool_history)
            imageTintList = ColorStateList.valueOf(textColor)
            contentDescription = null
        }
        quranHistoryIcon = historyIcon
        updateQuranHistoryButton()
        historyButton.addView(historyIcon, FrameLayout.LayoutParams(dp(25), dp(25), Gravity.CENTER))
        historyButton.setOnClickListener {
            quranHistoryMode = if (quranSearchQuery.isBlank()) !quranHistoryMode else false
            collapseQuranSearch()
            updateQuranHistoryButton()
            renderQuranResults(catalog)
        }
        controls.addView(historyButton, LayoutParams(dp(44), dp(42)).apply { setMargins(dp(2), 0, dp(4), 0) })

        val searchInput = EditText(context).apply {
            textSize = 16f
            gravity = (if (isArabic) Gravity.RIGHT else Gravity.LEFT) or Gravity.CENTER_VERTICAL
            textAlignment = if (isArabic) View.TEXT_ALIGNMENT_VIEW_END else View.TEXT_ALIGNMENT_VIEW_START
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(12), 0, dp(12), 0)
            setSingleLine(true)
            ellipsize = android.text.TextUtils.TruncateAt.END
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            showSoftInputOnFocus = false
            isFocusable = true
            isFocusableInTouchMode = true
            isCursorVisible = quranSearchFocused
            setTextColor(textColor)
            setHintTextColor(mutedColor)
            hint = label("ابحث عن الآية...", "Search verses...")
            background = roundedStroke(keyColor, 12, withAlpha(specialColor, 70), dp(1))
            setText(quranSearchQuery)
            setOnClickListener { activateQuranSearch() }
            setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus && !quranSearchFocused) activateQuranSearch()
                if (!hasFocus) isCursorVisible = false
            }
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) {
                    quranSearchQuery = s?.toString().orEmpty()
                    updateQuranHistoryButton()
                    renderQuranResults(catalog)
                }
            })
        }
        quranSearchInput = searchInput
        controls.addView(searchInput, LayoutParams(0, dp(42), 1f).apply { setMargins(dp(2), 0, dp(4), 0) })

        val surahButton = FrameLayout(context).apply {
            contentDescription = label("اختيار سورة من القرآن الكريم", "Choose a Qur'an surah")
            isClickable = true
            isFocusable = true
            background = rounded(withAlpha(accent, 70), 12)
        }
        quranSurahButton = surahButton
        val arrow = ImageView(context).apply {
            setImageResource(com.yaman.keyboard.R.drawable.ic_chevron_down)
            imageTintList = ColorStateList.valueOf(textColor)
            contentDescription = null
        }
        surahButton.addView(arrow, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        surahButton.setOnClickListener {
            collapseQuranSearch()
            quranHistoryMode = false
            updateQuranHistoryButton()
            if (catalog != null) showQuranSurahPopup(surahButton, catalog)
        }
        controls.addView(surahButton, LayoutParams(dp(44), dp(42)).apply { setMargins(dp(2), 0, dp(2), 0) })

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            setOnScrollChangeListener { _, _, scrollY, _, _ -> pickerScrollPositions.rememberQuranListScrollY(scrollY) }
        }
        val results = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(2), dp(3), dp(2), dp(10))
        }
        quranResults = results
        quranResultsScrollView = scroll
        scroll.addView(results, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        contentArea.addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        scroll.doOnNextLayout {
            it.scrollTo(0, pickerScrollPositions.quranListScrollY)
            pickerScrollPositions.rememberQuranListScrollY(it.scrollY)
        }

        if (quranSearchFocused) {
            detachKeyboardFromParent()
            outer.addView(keyboard, LayoutParams(LayoutParams.MATCH_PARENT, baseHeight))
            searchInput.requestFocus()
            searchInput.isCursorVisible = true
            searchInput.setSelection(searchInput.text.length)
        }
        body.addView(outer, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        renderQuranResults(catalog)
    }

    private fun loadQuranCatalog(): QuranCatalog? {
        quranCatalog?.let { return it }
        val loaded = runCatching { QuranCatalog.load(context) }.getOrNull()
        quranCatalog = loaded
        return loaded
    }

    private fun activateQuranSearch() {
        if (selectedPanel != "quran" || quranSearchFocused) return
        quranSearchFocused = true
        quranHistoryMode = false
        updateQuranHistoryButton()
        renderQuranResults(quranCatalog)
        val baseHeight = dp(lastPrefs.keyHeight * keyboardLayout.rows.size + lastPrefs.keyGap * (keyboardLayout.rows.size - 1) + 8)
        body.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, baseHeight * 2)
        quranContentArea?.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, baseHeight)
        quranOuter?.let { outer ->
            detachKeyboardFromParent()
            outer.addView(keyboard, LayoutParams(LayoutParams.MATCH_PARENT, baseHeight))
        }
        quranSearchInput?.apply {
            requestFocus()
            isCursorVisible = true
            setSelection(text.length)
        }
        body.requestLayout()
    }

    private fun isShowingQuranHistory(): Boolean =
        quranHistoryMode && quranSearchQuery.isBlank() && !quranSearchFocused

    private fun updateQuranHistoryButton() {
        val selected = isShowingQuranHistory()
        quranHistoryButton?.background = rounded(if (selected) accent else withAlpha(accent, 70), 12)
        quranHistoryIcon?.imageTintList = ColorStateList.valueOf(if (selected) Color.WHITE else textColor)
    }

    private fun collapseQuranSearch() {
        if (!quranSearchFocused) return
        quranSearchFocused = false
        quranOuter?.removeView(keyboard)
        quranSearchInput?.apply {
            isCursorVisible = false
            clearFocus()
        }
        val baseHeight = dp(lastPrefs.keyHeight * keyboardLayout.rows.size + lastPrefs.keyGap * (keyboardLayout.rows.size - 1) + 8)
        body.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, baseHeight)
        quranContentArea?.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        updateQuranHistoryButton()
        body.requestLayout()
    }

    private fun handleQuranSearchKey(action: KeyAction) {
        val input = quranSearchInput
        if (input == null) {
            listener.onKey(action)
            return
        }
        val editable = input.text
        val start = input.selectionStart.coerceAtLeast(0).coerceAtMost(editable.length)
        val end = input.selectionEnd.coerceAtLeast(0).coerceAtMost(editable.length)
        when (action) {
            is KeyAction.Text -> editable.replace(minOf(start, end), maxOf(start, end), action.text)
            KeyAction.Space -> editable.replace(minOf(start, end), maxOf(start, end), " ")
            KeyAction.Backspace -> {
                if (start != end) editable.delete(minOf(start, end), maxOf(start, end))
                else if (start > 0) editable.delete(start - 1, start)
            }
            KeyAction.Enter -> collapseQuranSearch()
            else -> listener.onKey(action)
        }
    }

    private fun renderQuranResults(catalog: QuranCatalog?, preserveScroll: Boolean = false) {
        val container = quranResults ?: return
        val resultsScroll = quranResultsScrollView
        val previousY = if (preserveScroll) resultsScroll?.scrollY ?: pickerScrollPositions.quranListScrollY else 0
        container.removeAllViews()
        if (preserveScroll) {
            resultsScroll?.doOnNextLayout { scroll ->
                scroll.scrollTo(0, previousY)
                pickerScrollPositions.rememberQuranListScrollY(scroll.scrollY)
            }
        }
        container.addView(quranSourceLink(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        if (catalog == null) {
            container.addView(quranMessage(label("تعذر تحميل نص القرآن الكريم.", "Could not load Qur'an text.")))
            return
        }
        if (isShowingQuranHistory() && quranHistory.isEmpty()) {
            container.addView(quranMessage(label("لا توجد آيات مستخدمة بعد.", "No verses have been used yet.")))
            return
        }
        if (!isShowingQuranHistory() && quranSearchQuery.isBlank()) {
            catalog.surahs.firstOrNull { it.number == quranSelectedSurah }?.let { surah ->
                container.addView(title(label("سورة ${surah.name}", "Surah ${surah.name}")).apply {
                    textSize = 16f
                    typeface = Typeface.create("sans-serif", Typeface.BOLD)
                    setPadding(dp(8), dp(5), dp(8), dp(5))
                }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            }
        }
        val displayLimit = if (quranSearchQuery.isBlank() && !isShowingQuranHistory()) 300 else QuranSearch.RESULT_LIMIT
        val matches = QuranSearch.filter(
            catalog.verses,
            quranSearchQuery,
            quranSelectedSurah,
            quranHistory,
            quranHistoryMode,
            displayLimit + 1,
        )
        if (matches.isEmpty()) {
            container.addView(quranMessage(label("لا توجد آيات مطابقة.", "No matching verses.")))
            return
        }
        matches.take(displayLimit).forEach { verse ->
            val item = LinearLayout(context).apply {
                orientation = VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dp(10), dp(7), dp(10), dp(8))
                background = rounded(keyColor, 10)
                isClickable = true
                isFocusable = true
                contentDescription = label("إدراج آية ${verse.ayahNumber} من سورة ${verse.surahName}", "Insert verse ${verse.ayahNumber} from ${verse.surahName}")
                setOnClickListener {
                    listener.onUiAction("quran_insert", verse.referenceKey)
                }
            }
            item.addView(title("${verse.surahName} · ${verse.ayahNumber}").apply {
                textSize = 11f
                setTextColor(mutedColor)
                gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            item.addView(TextView(context).apply {
                text = verse.text
                textSize = 18f
                gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setTextColor(textColor)
                setPadding(0, dp(3), 0, 0)
                includeFontPadding = true
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            container.addView(item, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(2), dp(3), dp(2), dp(3))
            })
        }
        if (matches.size > displayLimit) {
            container.addView(quranMessage(label("تُعرض أول 100 نتيجة؛ أضف كلمات لتضييق البحث.", "Showing the first 100 results; add words to narrow the search.")))
        }
    }

    private fun quranMessage(message: String) = title(message).apply {
        textSize = 14f
        setTextColor(mutedColor)
        setPadding(dp(8), dp(14), dp(8), dp(14))
    }

    private fun quranSourceLink() = TextView(context).apply {
        text = label("النص من مشروع Tanzil · tanzil.net", "Text from Tanzil Project · tanzil.net")
        textSize = 11f
        setTextColor(accent)
        gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
        setPadding(dp(8), dp(3), dp(8), dp(5))
        contentDescription = label("رابط مصدر النص: موقع Tanzil", "Qur'an text source link: Tanzil website")
        isClickable = true
        isFocusable = true
        setOnClickListener {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://tanzil.net")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private fun showQuranSurahPopup(anchor: View, catalog: QuranCatalog) {
        quranSurahPopup?.dismiss()
        val options = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }
        catalog.surahs.forEach { surah ->
            val option = TextView(context).apply {
                text = "${surah.number}. ${surah.name}"
                textSize = 15f
                gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setTextColor(textColor)
                setPadding(dp(12), 0, dp(12), 0)
                minHeight = dp(40)
                isClickable = true
                isFocusable = true
                if (surah.number == quranSelectedSurah && !quranHistoryMode) background = rounded(withAlpha(accent, 52), 8)
                setOnClickListener {
                    quranSelectedSurah = surah.number
                    quranHistoryMode = false
                    quranSearchQuery = ""
                    quranSearchInput?.setText("")
                    quranSearchInput?.clearFocus()
                    renderQuranResults(catalog)
                    quranSurahPopup?.dismiss()
                    quranSurahPopup = null
                }
            }
            options.addView(option, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        val scroll = ScrollView(context).apply { addView(options, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) }
        val maxHeight = minOf(dp(360), (resources.displayMetrics.heightPixels * 0.48f).toInt())
        quranSurahPopup = PopupWindow(scroll, dp(220), maxHeight, true).apply {
            setBackgroundDrawable(rounded(panelColor, 12))
            elevation = dp(8).toFloat()
            isOutsideTouchable = true
            showAsDropDown(anchor, 0, dp(2), Gravity.END)
        }
    }

    private fun renderScrollPanel(populate: (LinearLayout) -> Unit, isSettings: Boolean = false) {
        val pageKey = if (isSettings) settingsPageKey() else null
        val reuseSettingsPanel = isSettings && settingsScrollView?.parent === body && settingsPanelContent != null
        val panel: LinearLayout
        val scroll: ScrollView
        if (reuseSettingsPanel) {
            panel = settingsPanelContent!!
            scroll = settingsScrollView!!
            panel.removeAllViews()
        } else {
            panel = LinearLayout(context).apply {
                orientation = VERTICAL
                layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                setBackgroundColor(panelColor)
                setPadding(dp(6), dp(4), dp(6), dp(8))
            }
            scroll = ScrollView(context).apply {
                isFillViewport = true
                clipToPadding = false
                addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            }
            body.addView(scroll, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        if (isSettings) {
            settingsScrollView = scroll
            settingsPanelContent = panel
            renderedSettingsPage = pageKey
        }
        populate(panel)
        if (isSettings) {
            val restoreY = settingsScrollPositions.scrollY(pageKey!!)
            scroll.doOnNextLayout { scroll.scrollTo(0, restoreY) }
        }
        if (!reuseSettingsPanel) addFloatingKeyboardButton()
    }

    private fun settingsPageKey(): String = settingsSubpanel?.let { "$it|${settingsParentSubpanel.orEmpty()}" } ?: "root"

    private fun rememberSettingsScrollPosition() {
        val scroll = settingsScrollView ?: return
        val page = renderedSettingsPage ?: return
        if (scroll.parent === body) settingsScrollPositions.remember(page, scroll.scrollY)
    }

    private data class SettingCard(val key: String, val icon: String, val title: String, val value: String)

    private fun settingsPanel(panel: LinearLayout) {
        when (settingsSubpanel) {
            "letters" -> { lettersSettingsPanel(panel); return }
            "languages" -> { languagesSettingsPanel(panel); return }
            "properties" -> { propertiesSettingsPanel(panel); return }
            null -> Unit
            else -> { settingsChoices(panel, settingsSubpanel!!); return }
        }

        panel.addView(
            settingCard(SettingCard("calculator", "÷", label("الحاسبة", "Calculator"), label("إدراج العملية وخطواتها والناتج", "Insert the operation, steps, and result"))),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(
            settingCard(SettingCard("yaman_account", "☻", label("حساب Yaman", "Yaman account"), label("تسجيل الدخول ومزامنة لوحة المفاتيح", "Sign in and sync your keyboard"))),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(
            settingCard(SettingCard("translation_keys", "文", label("الترجمة", "Translation"), label("إدارة مفاتيح API", "Manage API keys"))),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(
            settingCard(SettingCard(
                "voice_transcription",
                "♫",
                label("الصوت", "Voice"),
                when (voiceProvider) {
                    "groq" -> "Groq API"
                    "gemini" -> "Gemini API"
                    else -> label("الافتراضي (Android)", "Default (Android)")
                },
            )),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(settingsSectionHeading(label("إعدادات لوحة المفاتيح", "Keyboard settings")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        panel.addView(
            settingCard(SettingCard("key_height", "↕", label("ارتفاع المفاتيح", "Key height"), lastPrefs.keyHeight.toString())),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(sevenSuggestionsToggleCard(), LayoutParams(LayoutParams.MATCH_PARENT, dp(74)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })
        panel.addView(lettersSectionCard(), LayoutParams(LayoutParams.MATCH_PARENT, dp(74)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })
        panel.addView(
            settingCard(SettingCard("properties", "⌨", label("خصائص", "Properties"), label("تخصيص الضغط المطوّل على الأزرار", "Customize key long-press actions"))),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )

        panel.addView(settingsSectionHeading(label("المظهر", "Appearance")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        panel.addView(
            settingCard(SettingCard("theme", "◐", label("المظهر", "Appearance"), themeLabel(lastPrefs.theme))),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )

        panel.addView(settingsSectionHeading(label("اللغات", "Languages")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        panel.addView(keyboardLanguagesEntryCard(), LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })

        panel.addView(settingsSectionHeading(label("إعدادات أخرى", "Other settings")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        panel.addView(
            settingCard(SettingCard("app_language", "▯", label("لغة التطبيق", "App language"), if (lastPrefs.appLanguage == "system") label("النظام", "System") else if (lastPrefs.appLanguage == "ar") "العربية" else "English")),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) },
        )
        panel.addView(
            learningWordsToggleCard(),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(74)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(title(label(
            "عند تسجيل الدخول إلى حساب Yaman، يمكن مزامنة الإعدادات والكلمات المتعلّمة والاقتراحات والاختصارات. لا تُزامَن الحافظة أو مفاتيح API.",
            "When you sign in to Yaman, settings, learned words, suggestions and shortcuts can sync. Clipboard history and API keys are never synced."
        )).apply {
            textSize = 12f
            setTextColor(mutedColor)
            setPadding(dp(8), dp(6), dp(8), dp(8))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun settingsSectionHeading(text: String): TextView = title(text).apply {
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(6), dp(4), dp(6), 0)
    }

    private fun propertiesSettingsPanel(panel: LinearLayout) {
        settingsSubpanelHeader(panel, label("خصائص", "Properties")) {
            settingsSubpanel = null
            settingsParentSubpanel = null
            renderBody()
        }
        panel.addView(title(label(
            "اختر ما يفعله كل زر عند الضغط المطوّل. لكل زر إعداد مستقل، ويمكن اختيار الفعل نفسه لأكثر من زر.",
            "Choose what each key does when held. Each key is independent, and the same action may be assigned to multiple keys.",
        )).apply {
            textSize = 12f
            setTextColor(mutedColor)
            setPadding(dp(4), dp(2), dp(4), dp(8))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        LongPressKeyTarget.values().forEach { target ->
            panel.addView(
                longPressKeySettingsCard(target),
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(4), dp(5), dp(4), dp(5))
                },
            )
        }
    }

    private fun longPressKeySettingsCard(target: LongPressKeyTarget): View {
        val currentAction = KeyboardPreferences.longPressAction(target, lastPrefs)
        val currentSpeed = KeyboardPreferences.longPressSpeed(target, lastPrefs)
        val card = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(10), dp(8), dp(10), dp(10))
            background = roundedStroke(keyColor, 14, withAlpha(textColor, 30), dp(1))
        }
        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        val keyPreview = FrameLayout(context).apply {
            background = roundedStroke(specialColor, 9, withAlpha(textColor, 45), dp(1))
            contentDescription = label("زر لوحة المفاتيح", "Keyboard key")
        }
        val keyCaption = when (target) {
            LongPressKeyTarget.SPACE -> "‹ $spaceText ›"
            LongPressKeyTarget.ENTER -> enterText
            LongPressKeyTarget.BACKSPACE -> "⌫"
        }
        keyPreview.addView(TextView(context).apply {
            text = keyCaption
            textSize = if (target == LongPressKeyTarget.SPACE) 10f else 18f
            gravity = Gravity.CENTER
            setTextColor(textColor)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        header.addView(keyPreview, LayoutParams(if (target == LongPressKeyTarget.SPACE) dp(78) else dp(58), dp(44)))
        header.addView(title(label(target.arabicName, target.englishName)).apply {
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(4), 0)
        }, LayoutParams(0, dp(44), 1f))
        card.addView(header, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))
        card.addView(title(label("عند الضغط المطوّل", "On long press")).apply {
            textSize = 12f
            setTextColor(mutedColor)
            gravity = Gravity.CENTER
            setPadding(0, dp(3), 0, dp(5))
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(30)))

        KeyLongPressAction.values().filter { target == LongPressKeyTarget.SPACE || it != KeyLongPressAction.SPEECH_TO_TEXT }.forEach { action ->
            val selected = action == currentAction
            val caption = when (action) {
                KeyLongPressAction.NONE -> label("لا شيء", "None")
                KeyLongPressAction.DELETE_BEFORE_CURSOR -> label("حذف ما قبل المؤشر", "Delete before cursor")
                KeyLongPressAction.CLEAR_INPUT -> label("تنظيف الكل", "Clear all")
                KeyLongPressAction.SPEECH_TO_TEXT -> label("إملاء الصوت إلى نص (النظام)", "System speech-to-text")
                KeyLongPressAction.PROGRESSIVE_DELETE -> label("حذف تدريجي", "Progressive delete")
            }
            card.addView(TextView(context).apply {
                text = if (selected) "✓  $caption" else caption
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(textColor)
                background = roundedStroke(
                    if (selected) withAlpha(accent, 42) else keyColor,
                    10,
                    if (selected) accent else withAlpha(textColor, 25),
                    dp(if (selected) 2 else 1),
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    listener.onUiAction("setting", "${target.actionPreferenceKey}|${action.storedValue}")
                }
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(42)).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
        }

        if (currentAction == KeyLongPressAction.PROGRESSIVE_DELETE) {
            val speedText = title(label("$currentSpeed حرفًا في الثانية", "$currentSpeed characters per second")).apply {
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(mutedColor)
            }
            card.addView(speedText, LayoutParams(LayoutParams.MATCH_PARENT, dp(28)))
            val slider = SeekBar(context).apply {
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                max = KeyLongPressSettings.speedOptions.lastIndex
                progress = KeyLongPressSettings.speedOptions.indexOf(currentSpeed).coerceAtLeast(0)
                progressTintList = ColorStateList.valueOf(Color.parseColor("#2878F0"))
                thumbTintList = ColorStateList.valueOf(Color.parseColor("#2878F0"))
                progressBackgroundTintList = ColorStateList.valueOf(withAlpha(Color.parseColor("#2878F0"), 70))
            }
            slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                private fun chosenSpeed(progress: Int) = KeyLongPressSettings.speedOptions[progress.coerceIn(0, KeyLongPressSettings.speedOptions.lastIndex)]
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val speed = chosenSpeed(progress)
                    speedText.text = label("$speed حرفًا في الثانية", "$speed characters per second")
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    val speed = chosenSpeed(seekBar?.progress ?: 0)
                    listener.onUiAction("setting", "${target.speedPreferenceKey}|$speed")
                }
            })
            card.addView(slider, LayoutParams(LayoutParams.MATCH_PARENT, dp(42)))
            val speedLabels = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            KeyLongPressSettings.speedOptions.forEach { speed ->
                speedLabels.addView(title(speed.toString()).apply {
                    textSize = 11f
                    gravity = Gravity.CENTER
                    setTextColor(mutedColor)
                }, LayoutParams(0, dp(22), 1f))
            }
            card.addView(speedLabels, LayoutParams(LayoutParams.MATCH_PARENT, dp(22)))
        }
        return card
    }

    private fun sevenSuggestionsToggleCard(): View {
        val card = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = roundedStroke(keyColor, 14, withAlpha(textColor, 20), dp(1))
            isClickable = true
            isFocusable = true
        }
        val info = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        info.addView(title(label("سبعة اقتراحات", "Seven suggestions")).apply {
            textSize = 14f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val toggle = SettingsToggleView(
            initialChecked = lastPrefs.sevenSuggestions,
            contentDescriptionText = label("سبعة اقتراحات", "Seven suggestions"),
            onCheckedChange = { checked -> listener.onUiAction("setting", "seven_suggestions|$checked") },
        )
        card.addView(toggle, LayoutParams(dp(72), dp(48)))
        card.addView(info, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(6), 0, dp(4), 0) })
        card.setOnClickListener { toggle.performClick() }
        return card
    }

    private fun learningWordsToggleCard(): View {
        val card = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = roundedStroke(
                keyColor,
                14,
                if (lastPrefs.learnWords) accent else withAlpha(textColor, 20),
                dp(if (lastPrefs.learnWords) 2 else 1),
            )
            isClickable = true
            isFocusable = true
        }
        val heading = title(label("تعلّم الكلمات", "Word learning")).apply {
            textSize = 14f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        val toggle = SettingsToggleView(
            initialChecked = lastPrefs.learnWords,
            contentDescriptionText = label("تعلّم الكلمات", "Word learning"),
            onCheckedChange = { checked -> listener.onUiAction("setting", "learn_words|$checked") },
        )
        card.addView(toggle, LayoutParams(dp(72), dp(48)))
        card.addView(heading, LayoutParams(0, dp(48), 1f).apply { setMargins(dp(8), 0, dp(8), 0) })
        card.setOnClickListener { toggle.performClick() }
        return card
    }

    private fun lettersSectionCard(): View {
        val card = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = roundedStroke(keyColor, 14, withAlpha(textColor, 20), dp(1))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                settingsParentSubpanel = null
                settingsSubpanel = "letters"
                renderBody()
            }
        }
        val icon = TextView(context).apply {
            text = "Aa"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(textColor)
            background = rounded(withAlpha(accent, 52), 12)
        }
        card.addView(icon, LayoutParams(dp(42), dp(42)).apply { setMargins(dp(3), 0, dp(3), 0) })
        val info = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }
        info.addView(title(label("الأحرف", "Letters")).apply {
            textSize = 14f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        info.addView(title(label("الحجم، التباعد، السمك", "Size, spacing, weight")).apply {
            textSize = 12f
            setTextColor(mutedColor)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        card.addView(info, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
        card.addView(title(if (isArabic) "‹" else "›").apply { gravity = Gravity.CENTER; textSize = 20f }, LayoutParams(dp(28), dp(42)))
        return card
    }

    private fun keyboardLanguagesEntryCard(): View {
        val names = lastPrefs.enabledKeyboardLanguages.mapNotNull { id -> Lang.values().firstOrNull { it.id == id }?.displayName }
        return settingCard(SettingCard("languages", "◎", label("لغات لوحة المفاتيح", "Keyboard languages"), names.joinToString("، ")))
    }

    private fun lettersSettingsPanel(panel: LinearLayout) {
        settingsSubpanelHeader(panel, label("الأحرف", "Letters")) {
            settingsSubpanel = null
            settingsParentSubpanel = null
            renderBody()
        }
        panel.addView(title(label("كل إعداد داخل إطار مستقل.", "Each control is in its own card.")).apply {
            textSize = 12f
            setTextColor(mutedColor)
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(30)))
        val items = listOf(
            SettingCard("font_size", "Aa", label("حجم الأحرف", "Letter size"), sizeLabel(lastPrefs.fontSize)),
            SettingCard("key_gap", "⊞", label("تباعد المفاتيح", "Key spacing"), gapLabel(lastPrefs.keyGap)),
            SettingCard("font_weight", "B", label("سمك الأحرف", "Letter weight"), weightLabel(lastPrefs.fontWeight)),
        )
        items.forEach { item ->
            panel.addView(settingCard(item), LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })
        }
    }

    private fun languagesSettingsPanel(panel: LinearLayout) {
        settingsSubpanelHeader(panel, label("اللغات", "Languages")) {
            settingsSubpanel = null
            settingsParentSubpanel = null
            renderBody()
        }
        panel.addView(title(label("اللغة الافتراضية أولاً، ثم اللغات المتاحة للتبديل.", "Choose the default first, then the languages available to switch between.")).apply {
            textSize = 12f
            setTextColor(mutedColor)
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(38)))
        val defaultName = Lang.values().firstOrNull { it.id == lastPrefs.defaultLanguage }?.displayName ?: Lang.EN.displayName
        panel.addView(
            settingCard(SettingCard("default_language", "◎", label("اللغة الافتراضية", "Default language"), defaultName)),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(6)) },
        )
        panel.addView(keyboardLanguageListCard(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(4), dp(3), dp(4), dp(4))
        })
        panel.addView(settingsSectionHeading(label("لغات أخرى", "Other languages")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        panel.addView(otherLanguagesCard(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(4), dp(3), dp(4), dp(4))
        })
    }

    private fun settingsSubpanelHeader(panel: LinearLayout, heading: String, onBack: () -> Unit) {
        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(title(heading).apply { textSize = 15f; typeface = Typeface.DEFAULT_BOLD }, LayoutParams(0, dp(42), 1f))
        header.addView(actionButton(label("› رجوع", "‹ Back"), specialColor, textColor, onBack), LayoutParams(dp(84), dp(34)))
        panel.addView(header, LayoutParams(LayoutParams.MATCH_PARENT, dp(46)))
    }

    private fun keyboardLanguageListCard(): View {
        val card = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(8), dp(7), dp(8), dp(8))
            background = roundedStroke(keyColor, 14, withAlpha(textColor, 20), dp(1))
        }
        val heading = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
        }
        heading.addView(title(label("لغات لوحة المفاتيح", "Keyboard languages")).apply {
            textSize = 14f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }, LayoutParams(0, dp(34), 1f))
        heading.addView(title("${lastPrefs.enabledKeyboardLanguages.size}/${KeyboardLanguagePolicy.MAX_ENABLED_LANGUAGES}").apply {
            textSize = 12f
            setTextColor(mutedColor)
            gravity = Gravity.CENTER
        }, LayoutParams(dp(44), dp(34)))
        card.addView(heading, LayoutParams(LayoutParams.MATCH_PARENT, dp(36)))

        val activeOptionalIds = LanguagePackActivationPolicy.activeOptionalIds(lastPrefs.enabledKeyboardLanguages)
        Lang.values().filter { language ->
            if (LanguagePackActivationPolicy.isOptionalLanguage(language)) language.id in activeOptionalIds
            else language.id in lastPrefs.installedKeyboardLanguages
        }.forEach { language ->
            val selected = language.id in lastPrefs.enabledKeyboardLanguages
            val isDefault = language.id == lastPrefs.defaultLanguage
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                setPadding(dp(7), dp(2), dp(7), dp(2))
                background = roundedStroke(keyColor, 10, if (selected) withAlpha(accent, 110) else withAlpha(textColor, 18), dp(1))
            }
            lateinit var toggle: SettingsToggleView
            toggle = SettingsToggleView(
                initialChecked = selected,
                contentDescriptionText = label("لغة ${language.displayName}", "${language.displayName} language"),
                onCheckedChange = { _ ->
                    val updated = KeyboardLanguagePolicy.toggleEnabled(
                        lastPrefs.enabledKeyboardLanguages, language.id, lastPrefs.defaultLanguage,
                    )
                    if (updated != lastPrefs.enabledKeyboardLanguages) {
                        listener.onUiAction("setting", "enabled_keyboard_languages|${updated.joinToString(",")}")
                    } else {
                        toggle.setCheckedSilently(selected)
                    }
                },
            ).apply {
                val packDeleting = (language == Lang.TR && turkishLanguagePackStatus == TurkishLanguagePackStatus.DELETING) ||
                    (language == Lang.ID && indonesianLanguagePackStatus == IndonesianLanguagePackStatus.DELETING) ||
                    (language == Lang.ZH && chineseLanguagePackStatus == ChineseLanguagePackStatus.DELETING) ||
                    (language == Lang.KO && koreanLanguagePackStatus == KoreanLanguagePackStatus.DELETING) ||
                    (language == Lang.JA && japaneseLanguagePackStatus == JapaneseLanguagePackStatus.DELETING) ||
                    (language == Lang.FR && frenchLanguagePackStatus == RomanceLanguagePackStatus.DELETING) ||
                    (language == Lang.ES && spanishLanguagePackStatus == RomanceLanguagePackStatus.DELETING)
                isEnabled = !packDeleting && !isDefault &&
                    (selected || lastPrefs.enabledKeyboardLanguages.size < KeyboardLanguagePolicy.MAX_ENABLED_LANGUAGES)
                if (!isEnabled) alpha = 0.55f
            }
            row.addView(toggle, 0, LayoutParams(dp(72), dp(48)))
            row.addView(title(language.displayName + if (isDefault) label(" · افتراضية", " · default") else "").apply {
                textSize = 14f
                gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
                textAlignment = View.TEXT_ALIGNMENT_GRAVITY
            }, LayoutParams(0, dp(42), 1f))
            row.setOnClickListener { if (toggle.isEnabled) toggle.performClick() }
            card.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(56)).apply { setMargins(0, dp(2), 0, dp(2)) })
        }
        card.addView(title(label("الحد الأقصى ٧ لغات؛ لا يمكن حذف اللغة الافتراضية.", "Up to 7 languages; the default cannot be removed.")).apply {
            textSize = 11f
            setTextColor(mutedColor)
            setPadding(dp(2), dp(4), dp(2), 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        return card
    }

    private fun otherLanguagesCard(): View {
        val card = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(8), dp(7), dp(8), dp(8))
            background = roundedStroke(keyColor, 14, withAlpha(textColor, 20), dp(1))
        }
        val otherIds = LanguagePackActivationPolicy.otherLanguageIds(lastPrefs.enabledKeyboardLanguages)
        if (Lang.TR.id in otherIds) card.addView(
            otherLanguageRow(
                language = Lang.TR,
                enabled = false,
                defaultLanguage = lastPrefs.defaultLanguage == Lang.TR.id,
                installed = turkishLanguagePackStatus == TurkishLanguagePackStatus.INSTALLED,
                downloading = turkishLanguagePackStatus == TurkishLanguagePackStatus.DOWNLOADING,
                deleting = turkishLanguagePackStatus == TurkishLanguagePackStatus.DELETING,
                failed = turkishLanguagePackStatus == TurkishLanguagePackStatus.FAILED,
            ),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(if (turkishLanguagePackStatus == TurkishLanguagePackStatus.DOWNLOADING || Lang.TR.id in pendingLanguageIds) 66 else 48)),
        )
        // Keep the optional Indonesian choice immediately below Turkish in the languages list.
        if (Lang.ID.id in otherIds) card.addView(
            otherLanguageRow(
                language = Lang.ID,
                enabled = false,
                defaultLanguage = lastPrefs.defaultLanguage == Lang.ID.id,
                installed = indonesianLanguagePackStatus == IndonesianLanguagePackStatus.INSTALLED,
                downloading = indonesianLanguagePackStatus == IndonesianLanguagePackStatus.DOWNLOADING,
                deleting = indonesianLanguagePackStatus == IndonesianLanguagePackStatus.DELETING,
                failed = indonesianLanguagePackStatus == IndonesianLanguagePackStatus.FAILED,
            ),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(if (indonesianLanguagePackStatus == IndonesianLanguagePackStatus.DOWNLOADING || Lang.ID.id in pendingLanguageIds) 66 else 48)),
        )
        if (Lang.ZH.id in otherIds) card.addView(
            otherLanguageRow(
                language = Lang.ZH,
                enabled = false,
                defaultLanguage = lastPrefs.defaultLanguage == Lang.ZH.id,
                installed = chineseLanguagePackStatus == ChineseLanguagePackStatus.INSTALLED,
                downloading = chineseLanguagePackStatus == ChineseLanguagePackStatus.DOWNLOADING,
                deleting = chineseLanguagePackStatus == ChineseLanguagePackStatus.DELETING,
                failed = chineseLanguagePackStatus == ChineseLanguagePackStatus.FAILED,
            ),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(if (chineseLanguagePackStatus == ChineseLanguagePackStatus.DOWNLOADING || Lang.ZH.id in pendingLanguageIds) 66 else 48)),
        )
        if (Lang.KO.id in otherIds) card.addView(
            otherLanguageRow(
                language = Lang.KO,
                enabled = false,
                defaultLanguage = lastPrefs.defaultLanguage == Lang.KO.id,
                installed = koreanLanguagePackStatus == KoreanLanguagePackStatus.INSTALLED,
                downloading = koreanLanguagePackStatus == KoreanLanguagePackStatus.DOWNLOADING,
                deleting = koreanLanguagePackStatus == KoreanLanguagePackStatus.DELETING,
                failed = koreanLanguagePackStatus == KoreanLanguagePackStatus.FAILED,
            ),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(if (koreanLanguagePackStatus == KoreanLanguagePackStatus.DOWNLOADING || Lang.KO.id in pendingLanguageIds) 66 else 48)),
        )
        if (Lang.JA.id in otherIds) card.addView(
            otherLanguageRow(
                language = Lang.JA,
                enabled = false,
                defaultLanguage = lastPrefs.defaultLanguage == Lang.JA.id,
                installed = japaneseLanguagePackStatus == JapaneseLanguagePackStatus.INSTALLED,
                downloading = japaneseLanguagePackStatus == JapaneseLanguagePackStatus.DOWNLOADING,
                deleting = japaneseLanguagePackStatus == JapaneseLanguagePackStatus.DELETING,
                failed = japaneseLanguagePackStatus == JapaneseLanguagePackStatus.FAILED,
            ),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(if (japaneseLanguagePackStatus == JapaneseLanguagePackStatus.DOWNLOADING || Lang.JA.id in pendingLanguageIds) 66 else 48)),
        )
        if (Lang.FR.id in otherIds) card.addView(
            otherLanguageRow(
                language = Lang.FR,
                enabled = false,
                defaultLanguage = lastPrefs.defaultLanguage == Lang.FR.id,
                installed = frenchLanguagePackStatus == RomanceLanguagePackStatus.INSTALLED,
                downloading = frenchLanguagePackStatus == RomanceLanguagePackStatus.DOWNLOADING,
                deleting = frenchLanguagePackStatus == RomanceLanguagePackStatus.DELETING,
                failed = frenchLanguagePackStatus == RomanceLanguagePackStatus.FAILED,
            ),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(if (frenchLanguagePackStatus == RomanceLanguagePackStatus.DOWNLOADING || Lang.FR.id in pendingLanguageIds) 66 else 48)),
        )
        if (Lang.ES.id in otherIds) card.addView(
            otherLanguageRow(
                language = Lang.ES,
                enabled = false,
                defaultLanguage = lastPrefs.defaultLanguage == Lang.ES.id,
                installed = spanishLanguagePackStatus == RomanceLanguagePackStatus.INSTALLED,
                downloading = spanishLanguagePackStatus == RomanceLanguagePackStatus.DOWNLOADING,
                deleting = spanishLanguagePackStatus == RomanceLanguagePackStatus.DELETING,
                failed = spanishLanguagePackStatus == RomanceLanguagePackStatus.FAILED,
            ),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(if (spanishLanguagePackStatus == RomanceLanguagePackStatus.DOWNLOADING || Lang.ES.id in pendingLanguageIds) 66 else 48)),
        )
        listOf(Lang.TR, Lang.ID, Lang.ZH, Lang.KO, Lang.JA, Lang.FR, Lang.ES).forEach { language ->
            val enabled = language.id in lastPrefs.enabledKeyboardLanguages
            if (enabled) return@forEach
            val isDefault = lastPrefs.defaultLanguage == language.id
            val installed = when (language) {
                Lang.TR -> turkishLanguagePackStatus == TurkishLanguagePackStatus.INSTALLED
                Lang.ID -> indonesianLanguagePackStatus == IndonesianLanguagePackStatus.INSTALLED
                Lang.ZH -> chineseLanguagePackStatus == ChineseLanguagePackStatus.INSTALLED
                Lang.KO -> koreanLanguagePackStatus == KoreanLanguagePackStatus.INSTALLED
                Lang.JA -> japaneseLanguagePackStatus == JapaneseLanguagePackStatus.INSTALLED
                Lang.FR -> frenchLanguagePackStatus == RomanceLanguagePackStatus.INSTALLED
                Lang.ES -> spanishLanguagePackStatus == RomanceLanguagePackStatus.INSTALLED
                else -> false
            }
            val note = when {
                enabled && isDefault -> when (language) {
                    Lang.TR -> label("اختر لغة افتراضية أخرى أولًا لإزالة التركية. سيبقى التنزيل محفوظًا عند الإزالة.", "Choose another default first to remove Turkish. Its download stays on this device when removed.")
                    Lang.ID -> label("اختر لغة افتراضية أخرى أولًا لإزالة الإندونيسية. سيبقى التنزيل محفوظًا عند الإزالة.", "Choose another default first to remove Indonesian. Its download stays on this device when removed.")
                    Lang.JA -> label("اختر لغة افتراضية أخرى أولًا لإزالة اليابانية. سيبقى التنزيل محفوظًا عند الإزالة.", "Choose another default first to remove Japanese. Its download stays on this device when removed.")
                    Lang.FR -> label("اختر لغة افتراضية أخرى أولًا لإزالة الفرنسية. سيبقى التنزيل محفوظًا عند الإزالة.", "Choose another default first to remove French. Its download stays on this device when removed.")
                    Lang.ES -> label("اختر لغة افتراضية أخرى أولًا لإزالة الإسبانية. سيبقى التنزيل محفوظًا عند الإزالة.", "Choose another default first to remove Spanish. Its download stays on this device when removed.")
                    else -> label("اختر لغة افتراضية أخرى أولًا لإزالة الكورية. سيبقى التنزيل محفوظًا عند الإزالة.", "Choose another default first to remove Korean. Its download stays on this device when removed.")
                }
                enabled -> when (language) {
                    Lang.TR -> label("الإزالة تُبقي بيانات التركية على الجهاز لإضافتها مجددًا دون تنزيل.", "Removing Turkish keeps its data on this device so it can be added again without downloading.")
                    Lang.ID -> label("الإزالة تُبقي بيانات الإندونيسية على الجهاز لإضافتها مجددًا دون تنزيل.", "Removing Indonesian keeps its data on this device so it can be added again without downloading.")
                    Lang.JA -> label("الإزالة تُبقي بيانات اليابانية على الجهاز لإضافتها مجددًا دون تنزيل.", "Removing Japanese keeps its data on this device so it can be added again without downloading.")
                    Lang.FR -> label("الإزالة تُبقي بيانات الفرنسية على الجهاز لإضافتها مجددًا دون تنزيل.", "Removing French keeps its data on this device so it can be added again without downloading.")
                    Lang.ES -> label("الإزالة تُبقي بيانات الإسبانية على الجهاز لإضافتها مجددًا دون تنزيل.", "Removing Spanish keeps its data on this device so it can be added again without downloading.")
                    else -> label("الإزالة تُبقي بيانات الكورية على الجهاز لإضافتها مجددًا دون تنزيل.", "Removing Korean keeps its data on this device so it can be added again without downloading.")
                }
                installed -> when (language) {
                    Lang.TR -> label("يمكن حذف التنزيل منفصلًا؛ سيبقى خيار التركية ظاهرًا كغير منزّلة.", "Delete the download separately; Turkish will remain listed as not downloaded.")
                    Lang.ID -> label("يمكن حذف التنزيل منفصلًا؛ سيبقى خيار الإندونيسية ظاهرًا كغير منزّلة.", "Delete the download separately; Indonesian will remain listed as not downloaded.")
                    Lang.KO -> label("يمكن حذف التنزيل منفصلًا؛ سيبقى خيار الكورية ظاهرًا كغير منزّلة.", "Delete the download separately; Korean will remain listed as not downloaded.")
                    Lang.JA -> label("يمكن حذف التنزيل منفصلًا؛ سيبقى خيار اليابانية ظاهرًا كغير منزّلة.", "Delete the download separately; Japanese will remain listed as not downloaded.")
                    Lang.FR -> label("يمكن حذف التنزيل منفصلًا؛ سيبقى خيار الفرنسية ظاهرًا كغير منزّلة.", "Delete the download separately; French will remain listed as not downloaded.")
                    Lang.ES -> label("يمكن حذف التنزيل منفصلًا؛ سيبقى خيار الإسبانية ظاهرًا كغير منزّلة.", "Delete the download separately; Spanish will remain listed as not downloaded.")
                    else -> label("يمكن حذف التنزيل منفصلًا؛ سيبقى خيار الصينية ظاهرًا كغير منزّلة.", "Delete the download separately; Chinese will remain listed as not downloaded.")
                }
                language == Lang.TR -> label(
                    "البيانات اختيارية ولا تُنزّل تلقائيًا. تشمل مفردات تركية قياسية وصيغها؛ وبعد اكتمال التنزيل تُضاف التركية تلقائيًا.",
                    "Optional standard Turkish vocabulary and forms; downloads only when requested, then Turkish is added automatically.",
                )
                language == Lang.ID -> label(
                    "حزمة اختيارية تضم 70,383 مدخلًا أساسيًا و81,031 صيغة للاقتراح؛ وبعد اكتمال التنزيل تُضاف الإندونيسية تلقائيًا.",
                    "Optional pack with 70,383 base entries and 81,031 suggestion forms; downloading starts only when requested and then adds Indonesian automatically.",
                )
                language == Lang.KO -> label(
                    "حزمة اختيارية تضم 79,358 مفردة كورية بصيغة القاموس مع لوحة 2-beolsik؛ وبعد اكتمال التنزيل تُضاف الكورية تلقائيًا.",
                    "Optional pack with 79,358 Korean dictionary forms and a 2-beolsik keyboard; downloading starts only when requested and then adds Korean automatically.",
                )
                language == Lang.JA -> label(
                    "حزمة اختيارية تضم 20,335 صيغة يابانية و20,339 زوج قراءة/صيغة مع إدخال Romaji؛ وبعد اكتمال التنزيل تُضاف اليابانية تلقائيًا.",
                    "Optional pack with 20,335 Japanese forms and 20,339 reading-to-form pairs for Romaji input; downloading starts only when requested and then adds Japanese automatically.",
                )
                language == Lang.FR -> label(
                    "حزمة اختيارية واسعة للفرنسية تشمل تصريفات الأفعال وأشكال الكلمات؛ وبعد اكتمال التنزيل تُضاف الفرنسية تلقائيًا.",
                    "Optional broad French pack with verb conjugations and inflected forms; downloading starts only when requested and then adds French automatically.",
                )
                language == Lang.ES -> label(
                    "حزمة اختيارية واسعة للإسبانية تشمل تصريفات الأفعال وأشكال الكلمات؛ وبعد اكتمال التنزيل تُضاف الإسبانية تلقائيًا.",
                    "Optional broad Spanish pack with verb conjugations and inflected forms; downloading starts only when requested and then adds Spanish automatically.",
                )
                else -> label(
                    "حزمة اختيارية للصينية المبسطة والتقليدية مع اقتراحات Pinyin؛ وبعد اكتمال التنزيل تُضاف الصينية تلقائيًا.",
                    "Optional Simplified and Traditional Chinese pack with Pinyin suggestions; downloading starts only when requested and then adds Chinese automatically.",
                )
            }
            card.addView(title(note).apply {
                textSize = 11f
                setTextColor(mutedColor)
                setPadding(dp(4), dp(4), dp(4), 0)
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        card.addView(title(label("مصادر البيانات والتراخيص اليابانية", "Japanese data sources and licenses")).apply {
            textSize = 12f
            setTextColor(accent)
            setPadding(dp(4), dp(8), dp(4), dp(2))
            isClickable = true
            isFocusable = true
            contentDescription = label("عرض مصادر بيانات اليابانية وتراخيصها", "View Japanese data sources and licenses")
            setOnClickListener { showJapaneseSourceInfo() }
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        return card
    }

    private fun otherLanguageRow(
        language: Lang,
        enabled: Boolean,
        defaultLanguage: Boolean,
        installed: Boolean,
        downloading: Boolean,
        deleting: Boolean,
        failed: Boolean,
    ): View {
        val actionPrefix = when (language) {
            Lang.TR -> "turkish"
            Lang.ID -> "indonesian"
            Lang.ZH -> "chinese"
            Lang.KO -> "korean"
            Lang.JA -> "japanese"
            Lang.FR -> "french"
            Lang.ES -> "spanish"
            else -> error("Not an optional language")
        }
        val languageName = when (language) {
            Lang.TR -> label("التركية", "Turkish")
            Lang.ID -> label("الإندونيسية", "Indonesian")
            Lang.ZH -> label("الصينية", "Chinese")
            Lang.KO -> label("الكورية", "Korean")
            Lang.JA -> label("اليابانية", "Japanese")
            Lang.FR -> label("الفرنسية", "French")
            Lang.ES -> label("الإسبانية", "Spanish")
            else -> language.displayName
        }
        val activationPending = language.id in pendingLanguageIds
        val activationFailed = language.id in failedAutoActivationLanguageIds
        val packProgress = languagePackProgress[actionPrefix]?.takeIf { it.isActive }
            ?: if (activationPending) LanguagePackDownloadProgress(LanguagePackDownloadStage.PREPARING, 99) else null
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
        }
        if (enabled) {
            val remove = languageOutlineButton(label("إزالة", "Remove")) {
                listener.onUiAction("${actionPrefix}_language_remove")
            }.apply {
                isEnabled = !defaultLanguage
                if (!isEnabled) alpha = 0.55f
                contentDescription = if (defaultLanguage) {
                    label("اختر لغة افتراضية أخرى قبل إزالة $languageName", "Choose another default language before removing $languageName")
                } else label("إزالة $languageName من اللغات النشطة", "Remove $languageName from active languages")
            }
            row.addView(languageQuarterCell(remove), LayoutParams(0, dp(48), 2f))
            row.addView(languageQuarterCell(null), LayoutParams(0, dp(48), 1f))
            row.addView(languageLabelCell(language, null), LayoutParams(0, dp(48), 1f))
        } else if (activationPending) {
            val statusText = packProgress?.label(isArabic) ?: label("جارٍ تجهيز الاقتراحات…", "Preparing suggestions…")
            row.addView(languageQuarterCell(null), LayoutParams(0, dp(48), 1f))
            row.addView(languageProgressButtonCell(packProgress), LayoutParams(0, dp(48), 1f))
            row.addView(languageQuarterCell(null), LayoutParams(0, dp(48), 1f))
            row.addView(languageLabelCell(language, statusText), LayoutParams(0, dp(48), 1f))
        } else if (installed) {
            val delete = languageOutlineButton(label("حذف", "Delete")) {
                confirmLanguagePackDeletion(language, actionPrefix)
            }.apply { contentDescription = label("حذف تنزيل بيانات $languageName من هذا الجهاز", "Delete the downloaded $languageName data from this device") }
            val add = languageAddButton(if (activationFailed) label("إعادة", "Retry") else label("إضافة", "Add")) {
                listener.onUiAction("${actionPrefix}_language_add")
            }.apply {
                isEnabled = lastPrefs.enabledKeyboardLanguages.size < KeyboardLanguagePolicy.MAX_ENABLED_LANGUAGES
                if (!isEnabled) alpha = 0.55f
                contentDescription = if (activationFailed) {
                    label("إعادة تجهيز اقتراحات $languageName وتفعيلها", "Retry preparing and enabling $languageName suggestions")
                } else label("إضافة $languageName إلى اللغات النشطة", "Add $languageName to active languages")
            }
            row.addView(languageQuarterCell(delete), LayoutParams(0, dp(48), 1f))
            row.addView(languageQuarterCell(add), LayoutParams(0, dp(48), 1f))
            row.addView(languageQuarterCell(null), LayoutParams(0, dp(48), 1f))
            row.addView(languageLabelCell(language, null), LayoutParams(0, dp(48), 1f))
        } else {
            val statusText = when {
                downloading -> packProgress?.label(isArabic) ?: label("جارٍ التنزيل…", "Downloading…")
                deleting -> label("جارٍ الحذف…", "Deleting…")
                failed -> label("تعذّر التنزيل", "Download failed")
                else -> label("غير منزّلة", "Not downloaded")
            }
            val actionText = when {
                deleting -> "…"
                failed -> label("إعادة", "Retry")
                else -> label("تنزيل", "Download")
            }
            row.addView(languageQuarterCell(null), LayoutParams(0, dp(48), 1f))
            val actionCell = when {
                downloading -> languageProgressButtonCell(packProgress)
                deleting -> languageQuarterCell(actionButton(actionText, specialColor, mutedColor) {}.apply {
                    isEnabled = false
                    alpha = 0.7f
                })
                else -> languageQuarterCell(languageAddButton(actionText) {
                    listener.onUiAction("${actionPrefix}_pack_download")
                })
            }
            row.addView(actionCell, LayoutParams(0, dp(48), 1f))
            row.addView(languageQuarterCell(null), LayoutParams(0, dp(48), 1f))
            row.addView(languageLabelCell(language, statusText), LayoutParams(0, dp(48), 1f))
        }
        if (!downloading && !activationPending) return row
        return LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))
            addView(title(label(
                "سيتم إضافتها لمجرد الانتهاء من التحميل",
                "It will be added as soon as the download finishes",
            )).apply {
                textSize = 10f
                setTextColor(mutedColor)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
                textAlignment = View.TEXT_ALIGNMENT_GRAVITY
                setPadding(dp(4), 0, dp(4), 0)
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(18)))
        }
    }

    private fun showJapaneseSourceInfo() {
        japaneseSourcePopup?.dismiss()
        val content = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(18), dp(16), dp(18), dp(14))
            background = roundedStroke(panelColor, 16, withAlpha(textColor, 48), dp(1))
            elevation = dp(16).toFloat()
        }
        content.addView(title(label("مصادر البيانات والتراخيص اليابانية", "Japanese data sources and licenses")).apply {
            textSize = 16f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        content.addView(title(label(
            "تستخدم هذه الحزمة صيغًا وقراءات يابانية شائعة مشتقة من JMdict عبر مشروع Japanese Language Data، مع ترتيب تكراري من Wordfreq. لا تتضمن تعريفات أو شروحًا أو أمثلة أو جملًا. JMdict وبيانات EDRDG ملك لمجموعة Electronic Dictionary Research and Development Group وتُستخدم وفق شروطها؛ وتوزّع بيانات الحزمة وفق CC BY-SA 4.0 مع الإشعارات والتراخيص المرفقة.",
            "This pack uses common Japanese forms and readings derived from JMdict through Japanese Language Data, frequency-ordered with Wordfreq. It contains no definitions, glosses, examples, or sentences. JMdict and EDRDG data are the property of the Electronic Dictionary Research and Development Group and are used under its terms; the pack data is distributed under CC BY-SA 4.0 with the included notices and licenses.",
        )).apply {
            textSize = 13f
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val links = listOf(
            label("Japanese Language Data (GitHub)", "Japanese Language Data (GitHub)") to "https://github.com/jkindrix/japanese-language-data",
            label("مشروع JMdict", "JMdict project") to "https://www.edrdg.org/wiki/index.php/JMdict-EDICT_Dictionary_Project",
            label("مشروع KANJIDIC", "KANJIDIC project") to "https://www.edrdg.org/wiki/index.php/KANJIDIC_Project",
            label("ترخيص EDRDG", "EDRDG license statement") to "https://www.edrdg.org/edrdg/licence.html",
            label("Wordfreq (GitHub)", "Wordfreq (GitHub)") to "https://github.com/rspeer/wordfreq",
            label("ترخيص Creative Commons CC BY-SA 4.0", "Creative Commons CC BY-SA 4.0 license") to "https://creativecommons.org/licenses/by-sa/4.0/",
        )
        links.forEach { (text, url) ->
            content.addView(title(text).apply {
                textSize = 13f
                setTextColor(accent)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(32)))
        }

        val scroll = ScrollView(context).apply { addView(content) }
        val popup = PopupWindow(
            scroll,
            minOf(dp(360), resources.displayMetrics.widthPixels - dp(32)),
            LayoutParams.WRAP_CONTENT,
            true,
        ).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            elevation = dp(18).toFloat()
            setOnDismissListener { if (japaneseSourcePopup === this) japaneseSourcePopup = null }
        }
        japaneseSourcePopup = popup
        popup.showAtLocation(this, Gravity.CENTER, 0, 0)
    }

    private fun languageProgressButtonCell(progress: LanguagePackDownloadProgress?): View = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        val buttonText = when {
            progress?.stage == LanguagePackDownloadStage.DOWNLOADING ->
                if (isArabic) "${progress.percent}٪" else "${progress.percent}%"
            progress?.stage == LanguagePackDownloadStage.PREPARING -> label("تجهيز", "Preparing")
            else -> "…"
        }
        addView(languageAddButton(buttonText) {}.apply {
            isEnabled = false
            alpha = 0.9f
            textSize = 11f
            contentDescription = progress?.label(isArabic) ?: label("جارٍ تنزيل حزمة اللغة", "Downloading language pack")
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(26)).apply {
            leftMargin = dp(3)
            rightMargin = dp(3)
        })
        addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(accent)
            progressBackgroundTintList = ColorStateList.valueOf(withAlpha(textColor, 40))
            isIndeterminate = progress == null || progress.stage != LanguagePackDownloadStage.DOWNLOADING || progress.totalBytes <= 0L
            this.progress = progress?.percent?.coerceIn(0, 100) ?: 0
            contentDescription = progress?.label(isArabic) ?: label("جارٍ إعداد اللغة", "Preparing language")
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(4)).apply {
            leftMargin = dp(5)
            rightMargin = dp(5)
            topMargin = dp(2)
        })
    }

    private fun languageLabelCell(language: Lang, status: String?): View = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        val name = when (language) {
            Lang.TR -> label("اللغة التركية", "Turkish language")
            Lang.ID -> label("اللغة الإندونيسية", "Indonesian language")
            Lang.ZH -> label("اللغة الصينية", "Chinese language")
            Lang.KO -> label("اللغة الكورية", "Korean language")
            Lang.JA -> label("اللغة اليابانية", "Japanese language")
            else -> language.displayName
        }
        addView(title(name).apply {
            textSize = 13f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
            setPadding(dp(2), 0, dp(2), 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, if (status == null) LayoutParams.MATCH_PARENT else 0, if (status == null) 0f else 1f))
        if (status != null) addView(title(status).apply {
            textSize = 10f
            setTextColor(mutedColor)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
            setPadding(dp(2), 0, dp(2), 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun languageQuarterCell(content: View?): FrameLayout = FrameLayout(context).apply {
        if (content != null) addView(content, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(36), Gravity.CENTER).apply {
            leftMargin = dp(3)
            rightMargin = dp(3)
        })
    }

    private fun languageAddButton(text: String, click: () -> Unit): TextView = actionButton(
        text = text,
        color = Color.rgb(30, 111, 217),
        foreground = Color.WHITE,
        click = click,
    ).apply {
        textSize = 13f
        maxLines = 1
        setPadding(dp(2), 0, dp(2), 0)
    }

    private fun languageOutlineButton(text: String, click: () -> Unit): TextView = actionButton(
        text = text,
        color = keyColor,
        foreground = Color.rgb(179, 38, 30),
        click = click,
    ).apply {
        textSize = 13f
        maxLines = 1
        setPadding(dp(2), 0, dp(2), 0)
        background = roundedStroke(keyColor, 8, Color.rgb(179, 38, 30), dp(1))
    }

    private fun confirmLanguagePackDeletion(language: Lang, actionPrefix: String) {
        languagePackDeletionPopup?.dismiss()
        val name = when (language) {
            Lang.TR -> label("التركية", "Turkish")
            Lang.ID -> label("الإندونيسية", "Indonesian")
            Lang.ZH -> label("الصينية", "Chinese")
            Lang.KO -> label("الكورية", "Korean")
            Lang.JA -> label("اليابانية", "Japanese")
            else -> language.displayName
        }
        val content = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(18), dp(16), dp(18), dp(14))
            background = roundedStroke(panelColor, 16, withAlpha(textColor, 48), dp(1))
            elevation = dp(16).toFloat()
            isClickable = true
        }
        content.addView(title(label("حذف تنزيل $name؟", "Delete $name download?")).apply {
            textSize = 16f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        content.addView(title(label(
            "سيُحذف ملف اللغة وسياقاتها المحفوظة على هذا الجهاز فقط. سيبقى خيار $name ظاهرًا ويمكن تنزيلها لاحقًا.",
            "This removes the language files and its saved learning contexts from this device only. $name will remain listed and can be downloaded again later.",
        )).apply {
            textSize = 13f
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val actions = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
        }
        val popup = PopupWindow(
            content,
            minOf(dp(340), (width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels) - dp(32)).coerceAtLeast(dp(240)),
            LayoutParams.WRAP_CONTENT,
            false,
        ).apply {
            isTouchable = true
            isFocusable = false
            isOutsideTouchable = true
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = dp(16).toFloat()
            setOnDismissListener { if (languagePackDeletionPopup === this) languagePackDeletionPopup = null }
        }
        val cancel = actionButton(label("إلغاء", "Cancel"), keyColor, textColor) {
            popup.dismiss()
        }
        val confirm = actionButton(label("حذف التنزيل", "Delete download"), Color.rgb(179, 38, 30), Color.WHITE) {
            popup.dismiss()
            listener.onUiAction("${actionPrefix}_pack_delete")
        }
        actions.addView(cancel, LayoutParams(dp(104), dp(40)).apply { rightMargin = dp(8) })
        actions.addView(confirm, LayoutParams(dp(128), dp(40)))
        content.addView(actions, LayoutParams(LayoutParams.MATCH_PARENT, dp(42)))
        languagePackDeletionPopup = popup
        popup.showAtLocation(this, Gravity.CENTER, 0, 0)
    }

    private fun settingCard(item: SettingCard): View {
        val card = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = roundedStroke(keyColor, 14, withAlpha(textColor, 20), dp(1))
            isClickable = true
            isFocusable = true
        }
        val icon = TextView(context).apply {
            text = item.icon
            textSize = if (item.icon == "Aa") 17f else 21f
            gravity = Gravity.CENTER
            setTextColor(textColor)
            background = rounded(withAlpha(accent, 52), 12)
        }
        card.addView(icon, LayoutParams(dp(42), dp(42)).apply { setMargins(dp(3), 0, dp(3), 0) })
        val info = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }
        val heading = title(item.title).apply { textSize = 14f; typeface = Typeface.create("sans-serif", Typeface.BOLD); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        info.addView(heading, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        val value = title(item.value).apply { textSize = 12f; setTextColor(mutedColor); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        info.addView(value, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        card.addView(info, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
        card.setOnClickListener {
            when (item.key) {
                "key_height" -> {
                    heightMode = true
                    heightPreview = lastPrefs.keyHeight
                    listener.onUiAction("height_mode")
                }
                "calculator" -> listener.onUiAction("tool", "calculator")
                "yaman_account" -> listener.onUiAction("yaman_account_open")
                "translation_keys" -> listener.onUiAction("translation_keys_open")
                "voice_transcription" -> listener.onUiAction("voice_settings_open")
                else -> {
                    settingsParentSubpanel = settingsSubpanel?.takeIf { it == "letters" || it == "languages" }
                    settingsSubpanel = item.key
                    renderBody()
                }
            }
        }
        return card
    }

    private inner class SettingsToggleView(
        initialChecked: Boolean,
        contentDescriptionText: String,
        private val onCheckedChange: (Boolean) -> Unit,
    ) : FrameLayout(context) {
        private val trackView = View(context)
        private val thumbView = View(context)
        var isChecked: Boolean = initialChecked
            private set

        init {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            minimumWidth = dp(68)
            minimumHeight = dp(48)
            isClickable = true
            isFocusable = true
            contentDescription = contentDescriptionText
            addView(trackView, FrameLayout.LayoutParams(dp(48), dp(28), Gravity.CENTER))
            addView(thumbView, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            setOnClickListener {
                if (isEnabled) setChecked(!isChecked, notifyListener = true)
            }
            renderToggle()
        }

        fun setCheckedSilently(value: Boolean) {
            setChecked(value, notifyListener = false)
        }

        private fun setChecked(value: Boolean, notifyListener: Boolean) {
            if (isChecked == value) return
            isChecked = value
            renderToggle()
            if (notifyListener) onCheckedChange(value)
        }

        private fun renderToggle() {
            trackView.background = rounded(
                if (isChecked) Color.parseColor("#3D76EE") else Color.parseColor("#9E9EA3"),
                15,
            )
            thumbView.background = oval(Color.WHITE)
            thumbView.elevation = dp(1).toFloat()
            val thumbGravity = if (isChecked) Gravity.RIGHT else Gravity.LEFT
            thumbView.layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), thumbGravity or Gravity.CENTER_VERTICAL).apply {
                setMargins(dp(3), 0, dp(3), 0)
            }
            isSelected = isChecked
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                stateDescription = label(if (isChecked) "مفعّل" else "متوقف", if (isChecked) "On" else "Off")
            }
            refreshDrawableState()
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = "android.widget.Switch"
            info.isCheckable = true
            info.isChecked = isChecked
        }
    }

    private fun settingsChoices(panel: LinearLayout, key: String) {
        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(title(settingHeading(key)).apply { textSize = 15f; typeface = Typeface.DEFAULT_BOLD }, LayoutParams(0, dp(42), 1f))
        val back = actionButton(label("› رجوع", "‹ Back"), specialColor, textColor) {
            settingsSubpanel = settingsParentSubpanel
            settingsParentSubpanel = null
            renderBody()
        }
        header.addView(back, LayoutParams(dp(84), dp(34)))
        panel.addView(header, LayoutParams(LayoutParams.MATCH_PARENT, dp(46)))

        val options = settingOptions(key)
        options.chunked(2).forEach { pair ->
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            }
            pair.forEach { (value, caption) ->
                val selected = value == settingCurrent(key)
                row.addView(optionTile(key, value, caption, selected), LayoutParams(0, dp(60), 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
            }
            if (pair.size == 1) row.addView(View(context), LayoutParams(0, dp(60), 1f))
            panel.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(68)))
        }
    }

    private fun optionTile(key: String, value: String, caption: String, selected: Boolean): View {
        val tile = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = roundedStroke(keyColor, 12, if (selected) accent else withAlpha(textColor, 20), dp(if (selected) 2 else 1))
            isClickable = true
            isFocusable = true
        }
        if (key == "theme") {
            val swatch = View(context).apply { background = themeSwatch(value, selected) }
            tile.addView(swatch, LayoutParams(dp(34), dp(34)).apply { setMargins(dp(2), 0, dp(6), 0) })
        }
        val text = title(caption).apply { textSize = 13f; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
        tile.addView(text, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        if (selected) tile.addView(TextView(context).apply { this.text = "✓"; textSize = 18f; typeface = Typeface.DEFAULT_BOLD; setTextColor(accent); gravity = Gravity.CENTER }, LayoutParams(dp(22), LayoutParams.MATCH_PARENT))
        tile.setOnClickListener {
            settingsSubpanel = settingsParentSubpanel
            settingsParentSubpanel = null
            listener.onUiAction("setting", "$key|$value")
        }
        return tile
    }

    private fun settingHeading(key: String): String = when (key) {
        "default_language" -> label("اللغة الافتراضية", "Default language")
        "app_language" -> label("لغة التطبيق", "App language")
        "font_size" -> label("حجم الأحرف", "Letter size")
        "font_weight" -> label("سمك الأحرف", "Letter weight")
        "key_gap" -> label("تباعد المفاتيح", "Key spacing")
        "theme" -> label("المظهر", "Theme")
        else -> key
    }

    private fun settingOptions(key: String): List<Pair<String, String>> = when (key) {
        "default_language" -> lastPrefs.enabledKeyboardLanguages.mapNotNull { id ->
            Lang.values().firstOrNull { it.id == id }?.let { it.id to it.displayName }
        }
        "app_language" -> listOf("ar" to "العربية", "system" to label("النظام", "System"))
        "font_size" -> listOf("16" to label("صغير", "Small"), "19" to label("متوسط", "Medium"), "22" to label("كبير", "Large"), "25" to label("كبير جداً", "Extra large"))
        "font_weight" -> listOf("300" to label("رفيع", "Thin"), "400" to label("عادي", "Regular"), "700" to label("عريض", "Bold"))
        "key_gap" -> listOf("2" to label("ضيق", "Tight"), "4" to label("متوسط", "Medium"), "8" to label("واسع", "Wide"))
        "theme" -> listOf(
            "" to label("تلقائي", "Auto"), "light" to label("فاتح", "Light"), "dark" to label("داكن", "Dark"),
            "ocean" to label("أزرق محيطي", "Ocean blue"), "ruby" to label("أحمر ياقوتي", "Ruby red"),
            "midnight" to label("أزرق ليلي", "Midnight blue"), "rose" to label("وردي", "Rose"),
            "emerald" to label("أخضر زمردي", "Emerald"), "mint" to label("أخضر نعناعي", "Mint"),
            "violet" to label("بنفسجي", "Violet"), "gold" to label("ذهبي", "Gold"),
            "sunset" to label("برتقالي غروب", "Sunset orange"), "graphite" to label("فحمي فيروزي", "Graphite teal"),
        )
        else -> emptyList()
    }

    private fun settingCurrent(key: String): String = when (key) {
        "default_language" -> lastPrefs.defaultLanguage
        "app_language" -> lastPrefs.appLanguage
        "font_size" -> lastPrefs.fontSize.toString()
        "font_weight" -> lastPrefs.fontWeight.toString()
        "key_gap" -> lastPrefs.keyGap.toString()
        "theme" -> lastPrefs.theme
        else -> ""
    }

    private fun sizeLabel(size: Int) = when (size) {
        16 -> label("صغير", "Small")
        22 -> label("كبير", "Large")
        25 -> label("كبير جداً", "Extra large")
        else -> label("متوسط", "Medium")
    }
    private fun gapLabel(gap: Int) = when (gap) {
        2 -> label("ضيق", "Tight")
        8 -> label("واسع", "Wide")
        else -> label("متوسط", "Medium")
    }
    private fun weightLabel(weight: Int) = when {
        weight <= 325 -> label("رفيع", "Thin")
        weight >= 650 -> label("عريض", "Bold")
        else -> label("عادي", "Regular")
    }
    private fun themeLabel(id: String) = settingOptions("theme").firstOrNull { it.first == id }?.second ?: label("تلقائي", "Auto")

    private fun themeSwatch(id: String, selected: Boolean): GradientDrawable {
        val pair = when (id) {
            "" -> Color.WHITE to Color.parseColor("#1B1B1F")
            "light" -> Color.WHITE to Color.parseColor("#C9CEDB")
            "dark" -> Color.parseColor("#1B1B1F") to Color.parseColor("#3A3B42")
            else -> KeyboardThemes.resolve(context, id).let { it.background to it.accent }
        }
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(pair.first, pair.second)).apply {
            shape = GradientDrawable.OVAL
            if (selected) setStroke(dp(2), accent) else setStroke(dp(1), withAlpha(textColor, 48))
        }
    }

    private fun renderTranslationKeysBody() {
        val page = translationKeysPage ?: buildTranslationKeysPage().also { translationKeysPage = it }
        (page.parent as? ViewGroup)?.removeView(page)
        body.addView(page, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        renderTranslationKeysPage()
        addFloatingKeyboardButton()
    }

    private fun buildTranslationKeysPage(): LinearLayout {
        val page = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setBackgroundColor(panelColor)
        }
        val heading = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }
        heading.addView(title(label("مفاتيح الترجمة", "Translation API keys")).apply {
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }, LayoutParams(0, dp(42), 1f))
        heading.addView(actionButton("×", specialColor, textColor) {
            listener.onUiAction("translation_keys_close")
        }, LayoutParams(dp(42), dp(38)))
        page.addView(heading, LayoutParams(LayoutParams.MATCH_PARENT, dp(44)))
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
        }
        translationKeysScroll = scroll
        val content = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(2), dp(2), dp(2), dp(8))
        }
        translationKeysPageContent = content
        scroll.addView(content, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        page.addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        return page
    }

    private fun renderTranslationKeysPage() {
        val content = translationKeysPageContent ?: return
        val scroll = translationKeysScroll
        val oldScrollY = scroll?.scrollY ?: 0
        content.removeAllViews()
        if (translationApiKeyStatus.isNotBlank()) {
            content.addView(TextView(context).apply {
                text = translationApiKeyStatus
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(mutedColor)
                setPadding(dp(4), dp(3), dp(4), dp(5))
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        val providerChoices = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }
        listOf(TranslationApiProvider.GEMINI, TranslationApiProvider.GROQ).forEach { option ->
            val selected = translationApiProvider == option
            providerChoices.addView(actionButton(
                option.displayName,
                if (selected) ApiKeyUiPalette.SELECTED_PROVIDER_GREEN else panelColor,
                if (selected) Color.WHITE else textColor,
            ) { listener.onUiAction("translation_provider_select", option.storedValue) }.apply {
                contentDescription = "${option.displayName} ${if (selected) label("محدد", "selected") else label("غير محدد", "not selected")}"
            }, LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
        }
        content.addView(providerChoices, LayoutParams(LayoutParams.MATCH_PARENT, dp(42)).apply {
            bottomMargin = dp(4)
        })
        if (translationApiProvider == TranslationApiProvider.GEMINI) {
        val card = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(9), dp(7), dp(9), dp(8))
            background = roundedStroke(panelColor, 14, withAlpha(textColor, 58), dp(1))
        }
        card.addView(title(label("Gemini API", "Gemini API")).apply {
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(28)))
        card.addView(TextView(context).apply {
            text = label(
                "يُتحقّق من المفتاح دون إرسال نص ترجمة. لا يُرسل النص إلا عند ضغط «تم» في لوحة الترجمة.",
                "Keys are checked without translation text. Text is sent only after you press Done in the translation panel.",
            )
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(mutedColor)
            setPadding(dp(4), dp(2), dp(4), dp(6))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        card.addView(TextView(context).apply {
            text = label(
                "للاستخدام المجاني فقط، يجب أن يكون المشروع المرتبط بالمفتاح على الخطة المجانية. لا يستطيع التطبيق قراءة مستوى الفوترة أو التحقق من أهلية المشروع؛ ويتوقف عند أخطاء الرفض أو نفاد الحصة دون التحويل إلى نموذج مدفوع. وقد تستخدم Google طلبات الخطة المجانية لتحسين منتجاتها.",
                "Free use only: the key's linked project must be on the Free tier. The app cannot read the billing tier or verify project eligibility; it stops on access/quota errors and never switches to a paid model. Google may use free-tier requests to improve its products.",
            )
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(mutedColor)
            setPadding(dp(4), 0, dp(4), dp(6))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        card.addView(TextView(context).apply {
            text = label(
                "مهم: حد الإنفاق الشهري للمشروع في AI Studio تجريبي ومدفوع، وليس ضمانًا لمنع الرسوم. قد يتأخر تطبيقه نحو 10 دقائق وقد تتجاوزه الطلبات الجارية أو المصروفات أثناء التأخير. لا يستطيع التطبيق تعيين الحد أو قراءته لهذا المفتاح.",
                "Important: AI Studio's monthly project spend cap is experimental and paid; it does not guarantee that charges will be prevented. Enforcement may lag by about 10 minutes, and in-flight requests or usage during that delay can exceed it. The app cannot set or read this cap for your key.",
            )
            textSize = 11f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            background = roundedStroke(keyColor, 8, accent, dp(1))
            setPadding(dp(7), dp(6), dp(7), dp(6))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        card.addView(TextView(context).apply {
            text = label(
                "إرشادات Google: افتح AI Studio ← Spend ← Monthly spend cap ← Edit spend cap",
                "Google guide: AI Studio → Spend → Monthly spend cap → Edit spend cap",
            )
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(accent)
            paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
            isClickable = true
            isFocusable = true
            contentDescription = label("فتح صفحة الإنفاق وإرشادات Google في AI Studio", "Open AI Studio spend page and Google guidance")
            setOnClickListener {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://aistudio.google.com/docs/billing"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        val acknowledgement = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            isClickable = true
            isFocusable = true
            background = roundedStroke(
                keyColor,
                8,
                if (translationApiFreeTierAcknowledged) accent else withAlpha(textColor, 32),
                dp(if (translationApiFreeTierAcknowledged) 2 else 1),
            )
            setPadding(dp(7), dp(5), dp(7), dp(5))
            setOnClickListener {
                listener.onUiAction("translation_api_ack", (!translationApiFreeTierAcknowledged).toString())
            }
        }
        acknowledgement.addView(TextView(context).apply {
            text = if (translationApiFreeTierAcknowledged) "✓" else "□"
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(if (translationApiFreeTierAcknowledged) accent else mutedColor)
        }, LayoutParams(dp(32), dp(34)))
        acknowledgement.addView(TextView(context).apply {
            text = label(
                "أقرّ بأن المشروع المرتبط بالمفتاح على الخطة المجانية، وأن حد الإنفاق التجريبي لا يضمن منع الرسوم.",
                "I confirm the key's project is on the Free tier and that the experimental spend cap does not guarantee charges will be prevented.",
            )
            textSize = 11f
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            setTextColor(textColor)
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        card.addView(acknowledgement, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6)
            bottomMargin = dp(5)
        })
        val addRow = LinearLayout(context).apply { gravity = Gravity.CENTER }
        addRow.addView(actionButton(label("+ إضافة مفتاح", "+ Add key"), accent, Color.WHITE) {
            showTranslationApiKeyEntryPopup(TranslationApiProvider.GEMINI)
        }, LayoutParams(dp(148), dp(36)))
        card.addView(addRow, LayoutParams(LayoutParams.MATCH_PARENT, dp(40)))
        if (translationGeminiApiKeys.isEmpty()) {
            card.addView(TextView(context).apply {
                text = label("لم تتم إضافة مفاتيح بعد.", "No keys added yet.")
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(mutedColor)
                setPadding(dp(4), dp(9), dp(4), dp(9))
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))
        } else {
            translationGeminiApiKeys.forEach { item ->
                val row = LinearLayout(context).apply {
                    orientation = HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                    setPadding(dp(5), dp(3), dp(5), dp(3))
                    background = roundedStroke(
                        keyColor,
                        10,
                        if (item.selected) accent else withAlpha(textColor, 24),
                        dp(if (item.selected) 2 else 1),
                    )
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { listener.onUiAction("translation_key_select", "${TranslationApiProvider.GEMINI.storedValue}|${item.id}") }
                }
                row.addView(actionButton(
                    if (item.selected) label("✓ محدد", "✓ Selected") else label("اختيار", "Select"),
                    if (item.selected) accent else specialColor,
                    if (item.selected) Color.WHITE else textColor,
                ) { listener.onUiAction("translation_key_select", "${TranslationApiProvider.GEMINI.storedValue}|${item.id}") }, LayoutParams(dp(82), dp(36)))
                row.addView(TextView(context).apply {
                    text = item.maskedKey
                    textSize = 14f
                    gravity = Gravity.CENTER
                    setTextColor(textColor)
                    typeface = Typeface.MONOSPACE
                }, LayoutParams(0, dp(42), 1f))
                row.addView(actionButton("×", Color.TRANSPARENT, Color.parseColor("#E5484D")) {
                    listener.onUiAction("translation_key_delete", "${TranslationApiProvider.GEMINI.storedValue}|${item.id}")
                }, LayoutParams(dp(38), dp(38)))
                card.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)).apply {
                    setMargins(0, dp(2), 0, dp(2))
                })
            }
        }
        content.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            setMargins(0, dp(3), 0, dp(4))
        })
        } else {
            renderGroqTranslationCard(content)
        }
        scroll?.let { scrollView ->
            scrollView.post {
                scrollView.scrollTo(0, oldScrollY.coerceAtMost((content.height - scrollView.height).coerceAtLeast(0)))
            }
        }
    }

    private fun renderGroqTranslationCard(content: LinearLayout) {
        val card = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(9), dp(7), dp(9), dp(8))
            background = roundedStroke(panelColor, 14, withAlpha(textColor, 58), dp(1))
        }
        card.addView(title(label("Groq API", "Groq API")).apply {
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(28)))
        card.addView(TextView(context).apply {
            text = label(
                "يُتحقّق من المفتاح دون إرسال نص الترجمة. عند الاختيار، تُرسل طلبات الترجمة إلى Groq فقط؛ ولا يحدث تحويل إلى Gemini عند الخطأ.",
                "The key is checked without sending translation text. When selected, translation requests go only to Groq; errors never switch to Gemini.",
            )
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(mutedColor)
            setPadding(dp(4), dp(2), dp(4), dp(6))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        val addRow = LinearLayout(context).apply { gravity = Gravity.CENTER }
        addRow.addView(actionButton(label("+ إضافة مفتاح", "+ Add key"), accent, Color.WHITE) {
            showTranslationApiKeyEntryPopup(TranslationApiProvider.GROQ)
        }, LayoutParams(dp(148), dp(36)))
        card.addView(addRow, LayoutParams(LayoutParams.MATCH_PARENT, dp(40)))
        if (translationGroqApiKeys.isEmpty()) {
            card.addView(TextView(context).apply {
                text = label("لم تتم إضافة مفاتيح بعد.", "No keys added yet.")
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(mutedColor)
                setPadding(dp(4), dp(9), dp(4), dp(9))
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))
        } else {
            translationGroqApiKeys.forEach { item ->
                val row = LinearLayout(context).apply {
                    orientation = HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                    setPadding(dp(5), dp(3), dp(5), dp(3))
                    background = roundedStroke(keyColor, 10, if (item.selected) accent else withAlpha(textColor, 24), dp(if (item.selected) 2 else 1))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { listener.onUiAction("translation_key_select", "${TranslationApiProvider.GROQ.storedValue}|${item.id}") }
                }
                val selectedValue = "${TranslationApiProvider.GROQ.storedValue}|${item.id}"
                row.addView(actionButton(
                    if (item.selected) label("✓ محدد", "✓ Selected") else label("اختيار", "Select"),
                    if (item.selected) accent else specialColor,
                    if (item.selected) Color.WHITE else textColor,
                ) { listener.onUiAction("translation_key_select", selectedValue) }, LayoutParams(dp(82), dp(36)))
                row.addView(TextView(context).apply {
                    text = item.maskedKey
                    textSize = 14f
                    gravity = Gravity.CENTER
                    setTextColor(textColor)
                    typeface = Typeface.MONOSPACE
                }, LayoutParams(0, dp(42), 1f))
                row.addView(actionButton("×", Color.TRANSPARENT, Color.parseColor("#E5484D")) {
                    listener.onUiAction("translation_key_delete", selectedValue)
                }, LayoutParams(dp(38), dp(38)))
                card.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)).apply { setMargins(0, dp(2), 0, dp(2)) })
            }
        }
        content.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            setMargins(0, dp(3), 0, dp(4))
        })
    }

    private fun showTranslationApiKeyEntryPopup(provider: TranslationApiProvider = translationApiProvider) {
        if (translationKeyEntryPopup?.isShowing == true) return
        translationKeyEntryProvider = provider
        translationKeyEntryMode = true
        renderBody()
        val content = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(7), dp(6), dp(7), dp(6))
            background = roundedStroke(panelColor, 14, accent, dp(2))
        }
        val input = EditText(context).apply {
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(textColor)
            setHintTextColor(mutedColor)
            hint = label("مفتاح API", "API key")
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD or
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            setSingleLine(true)
            filters = filters + ApiKeyInputFilter()
            showSoftInputOnFocus = false
            isFocusable = true
            isFocusableInTouchMode = true
            isCursorVisible = true
            background = roundedStroke(keyColor, 10, specialColor, dp(1))
            setPadding(dp(8), 0, dp(8), 0)
            contentDescription = label("مفتاح API", "API key")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
            setOnFocusChangeListener { _, focused -> translationApiKeyInputFocused = focused }
        }
        translationApiKeyInput = input
        content.addView(input, LayoutParams(LayoutParams.MATCH_PARENT, dp(44)).apply { bottomMargin = dp(6) })
        val actions = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }
        val done = actionButton(label("تم", "Done"), accent, Color.WHITE) {
            val entered = input.text?.toString().orEmpty()
            input.text?.clear()
            translationApiKeyInputFocused = false
            translationKeyEntryPopup?.dismiss()
            if (entered.isNotBlank()) listener.onUiAction(
                "translation_key_add",
                "${translationKeyEntryProvider.storedValue}|$entered",
            )
        }
        translationApiKeyDoneButton = done
        val paste = actionButton(label("لصق", "Paste"), specialColor, textColor) {
            pasteLatestClipboardText(context, input)
        }
        translationApiKeyPasteButton = paste
        val cancel = actionButton(label("إلغاء", "Cancel"), specialColor, textColor) {
            input.text?.clear()
            translationApiKeyInputFocused = false
            translationKeyEntryPopup?.dismiss()
        }
        translationApiKeyCancelButton = cancel
        actions.addView(done, LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(3) })
        actions.addView(paste, LayoutParams(0, dp(40), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        actions.addView(cancel, LayoutParams(0, dp(40), 1f).apply { marginStart = dp(3) })
        content.addView(actions, LayoutParams(LayoutParams.MATCH_PARENT, dp(40)))
        val popupWidth = minOf(dp(330), resources.displayMetrics.widthPixels - dp(28)).coerceAtLeast(dp(220))
        val popup = PopupWindow(content, popupWidth, LayoutParams.WRAP_CONTENT, false).apply {
            isOutsideTouchable = false
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            elevation = dp(12).toFloat()
        }
        translationKeyEntryPopup = popup
        popup.setOnDismissListener {
            translationApiKeyInputFocused = false
            translationApiKeyInput?.text?.clear()
            translationApiKeyInput = null
            translationApiKeyDoneButton = null
            translationApiKeyPasteButton = null
            translationApiKeyCancelButton = null
            translationKeyEntryPopup = null
            if (translationKeyEntryMode) {
                translationKeyEntryMode = false
                post { if (selectedPanel == "translation_keys") renderBody() }
            }
        }
        post {
            if (translationKeyEntryPopup === popup && !popup.isShowing && isAttachedToWindow) {
                popup.showAboveKeyboard(keyboard, this, keyboardTopRow())
            }
        }
        input.requestFocus()
        translationApiKeyInputFocused = true
        input.setSelection(input.text.length)
    }

    /** Routes custom-keyboard input into the password field while the add-key popup is open. */
    fun handleTranslationApiKeyInput(action: KeyAction) {
        val input = translationApiKeyInput ?: return
        val editable = input.text ?: return
        val start = minOf(input.selectionStart.coerceAtLeast(0), input.selectionEnd.coerceAtLeast(0)).coerceAtMost(editable.length)
        val end = maxOf(input.selectionStart.coerceAtLeast(0), input.selectionEnd.coerceAtLeast(0)).coerceAtMost(editable.length)
        when (action) {
            is KeyAction.Text -> {
                val oldLength = editable.length
                editable.replace(start, end, action.text)
                val insertedLength = editable.length - (oldLength - (end - start))
                input.setSelection((start + insertedLength).coerceAtMost(editable.length))
            }
            KeyAction.Space -> {
                editable.replace(start, end, " ")
                input.setSelection(start + 1)
            }
            KeyAction.Backspace -> {
                val deleteStart = if (start != end) start else if (start > 0) Character.offsetByCodePoints(editable, start, -1) else start
                if (deleteStart < end || start == end && deleteStart < start) {
                    editable.delete(deleteStart, end)
                    input.setSelection(deleteStart)
                }
            }
            KeyAction.Enter -> translationApiKeyDoneButton?.performClick()
            else -> Unit
        }
    }

    private fun renderHeightMode() {
        val content = LinearLayout(context).apply { orientation = VERTICAL; setBackgroundColor(panelColor) }
        val handle = TextView(context).apply {
            gravity = Gravity.CENTER
            textSize = 13f
            setTextColor(mutedColor)
            setCompoundDrawables(null, null, null, null)
            text = "━   ⇅  $heightPreview"
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { heightStartY = event.rawY; heightStartValue = heightPreview; true }
                    MotionEvent.ACTION_MOVE -> {
                        val change = ((heightStartY - event.rawY) / dp(5).coerceAtLeast(1)).toInt()
                        val next = (heightStartValue + change).coerceIn(34, 66)
                        if (next != heightPreview) {
                            heightPreview = next
                            text = "━   ⇅  $heightPreview"
                            keyboard.preferences = lastPrefs.copy(keyHeight = heightPreview)
                            body.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(heightPreview * keyboardLayout.rows.size + lastPrefs.keyGap * (keyboardLayout.rows.size - 1) + 8 + 96))
                            requestLayout()
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                    else -> true
                }
            }
        }
        content.addView(handle, LayoutParams(LayoutParams.MATCH_PARENT, dp(38)))
        detachKeyboardFromParent()
        content.addView(keyboard, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        val done = actionButton(label("تم", "Done"), accent, Color.WHITE) {
            heightMode = false
            listener.onUiAction("setting", "key_height|$heightPreview")
        }
        content.addView(done, LayoutParams(LayoutParams.MATCH_PARENT, dp(42)).apply { setMargins(dp(4), dp(4), dp(4), 0) })
        body.addView(content, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun clipboardPanel(panel: LinearLayout) {
        if (lastClipRows.isEmpty()) {
            panel.addView(title(label("تُحفظ النصوص المنسوخة تلقائيًا عندما يسمح Android. الصور والمحتوى غير النصي لا يظهران هنا.", "Copied text is saved automatically when Android allows it. Images and non-text items are not shown here.")), LayoutParams(LayoutParams.MATCH_PARENT, dp(72)))
            return
        }
        lastClipRows.forEachIndexed { index, (text, pinned) ->
            val card = LinearLayout(context).apply {
                orientation = VERTICAL
                layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                setPadding(dp(7), dp(4), dp(7), dp(4))
                background = rounded(keyColor, 9)
            }
            val itemRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR }
            val pin = TextView(context).apply { this.text = if (pinned) "📌" else ""; gravity = Gravity.CENTER; setTextColor(textColor) }
            itemRow.addView(pin, LayoutParams(dp(26), dp(34)))
            val value = TextView(context).apply {
                this.text = text
                textSize = 14f
                setTextColor(textColor)
                maxLines = 2
                gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
                setOnClickListener { listener.onUiAction("clip_paste", index.toString()) }
            }
            itemRow.addView(value, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
            val menu = actionButton("⋮", specialColor, textColor) { expandedClipIndex = if (expandedClipIndex == index) null else index; renderBody() }
            itemRow.addView(menu, LayoutParams(dp(38), dp(34)).apply { setMargins(dp(2), 0, dp(2), 0) })
            val delete = actionButton("×", Color.TRANSPARENT, textColor) { listener.onUiAction("clip_delete", index.toString()) }
            itemRow.addView(delete, LayoutParams(dp(34), dp(34)))
            card.addView(itemRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            if (expandedClipIndex == index) {
                val actions = LinearLayout(context).apply { orientation = HORIZONTAL; layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR }
                actions.addView(actionButton(label("لصق", "Paste"), specialColor, textColor) { listener.onUiAction("clip_paste", index.toString()) }, LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(3), dp(2), 0) })
                actions.addView(actionButton(label("حذف", "Delete"), specialColor, textColor) { listener.onUiAction("clip_delete", index.toString()) }, LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(3), dp(2), 0) })
                actions.addView(actionButton(if (pinned) label("إلغاء التثبيت", "Unpin") else label("تثبيت في الأعلى", "Pin to top"), specialColor, textColor) { listener.onUiAction("clip_pin", index.toString()) }, LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(3), dp(2), 0) })
                card.addView(actions)
            }
            panel.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, dp(5)) })
        }
    }

    /** Category tabs remain fixed while only the reference-style emoji content scrolls. */
    private fun emojiPanel() {
        val container = LinearLayout(context).apply { orientation = VERTICAL; setBackgroundColor(panelColor) }
        emojiPanelRoot = container
        val categoriesScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = false
            setBackgroundColor(panelColor)
        }
        emojiCategoryScrollView = categoriesScroll
        val categories = LinearLayout(context).apply { orientation = HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_LTR; gravity = Gravity.CENTER_VERTICAL }
        emojiCategoryTabs.clear()
        EmojiCatalog.categories.forEach { category ->
            val tab = TextView(context).apply {
                text = category.icon
                textSize = if (category.id == "brackets") 17f else 21f
                gravity = Gravity.CENTER
                setTextColor(if (category.id == selectedEmojiCategory) Color.WHITE else textColor)
                background = rounded(if (category.id == selectedEmojiCategory) accent else Color.TRANSPARENT, 9)
                contentDescription = if (isArabic) category.nameAr else category.nameEn
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (selectedEmojiCategory != category.id) {
                        rememberEmojiScrollPosition()
                        selectedEmojiCategory = category.id
                        renderBody()
                    }
                }
            }
            emojiCategoryTabs[category.id] = tab
            categories.addView(tab, LayoutParams(dp(44), dp(38)).apply { setMargins(dp(2), 0, dp(2), 0) })
        }
        categoriesScroll.addView(categories, ViewGroup.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        container.addView(categoriesScroll, LayoutParams(LayoutParams.MATCH_PARENT, dp(42)))

        val contentCategory = selectedEmojiCategory
        val contentScroll = ScrollView(context).apply {
            isFillViewport = true
            clipToPadding = false
        }
        displayedEmojiCategory = contentCategory
        emojiContentScrollView = contentScroll
        emojiRenderedRecentItems = if (contentCategory == "recent") lastRecents.toList() else emptyList()
        contentScroll.addView(buildEmojiContent(contentCategory), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        container.addView(contentScroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        emojiCategoryScrollListener = View.OnScrollChangeListener { _, scrollX, _, _, _ ->
            pickerScrollPositions.rememberEmojiCategoryStripScrollX(scrollX)
        }
        emojiContentScrollListener = View.OnScrollChangeListener { _, _, scrollY, _, _ ->
            displayedEmojiCategory?.let { pickerScrollPositions.rememberEmojiContentScrollY(it, scrollY) }
        }
        categoriesScroll.setOnScrollChangeListener(null)
        contentScroll.setOnScrollChangeListener(null)
        body.addView(container, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        restoreEmojiScrollPositionsAfterLayout(categoriesScroll, contentScroll, contentCategory)
        addFloatingKeyboardButton()
        addFloatingEmojiDeleteButton()
    }

    private fun buildEmojiContent(category: String): LinearLayout {
        val emojiContent = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(4), dp(2), dp(4), dp(58))
        }
        val sections = if (category == "recent") {
            if (lastRecents.isEmpty()) emptyList() else listOf(EmojiSection("", EmojiGridStyle.STANDARD, lastRecents.take(40).map { EmojiItem(it, it) }))
        } else emojiCatalog.sections(category)

        if (sections.isEmpty() || sections.all { it.items.isEmpty() }) {
            val message = title(label("لا توجد رموز مستخدمة حديثاً.", "No recently used symbols yet.")).apply { setTextColor(mutedColor); gravity = Gravity.CENTER }
            emojiContent.addView(message, LayoutParams(LayoutParams.MATCH_PARENT, dp(52)))
        } else {
            sections.forEach { section ->
                if (section.heading.isNotBlank()) {
                    val heading = title(section.heading).apply {
                        textSize = 12f
                        setTextColor(mutedColor)
                        setPadding(dp(4), dp(7), dp(4), dp(3))
                    }
                    emojiContent.addView(heading, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                }
                if (section.items.isNotEmpty()) {
                    val columns = emojiGridColumnCount(section.style)
                    val grid = GridLayout(context).apply { columnCount = columns; useDefaultMargins = false; alignmentMode = GridLayout.ALIGN_BOUNDS }
                    section.items.forEach { item ->
                        val cell = TextView(context).apply {
                            val decorationCell = section.style == EmojiGridStyle.DECORATIONS
                            val packageCell = section.style == EmojiGridStyle.PACKAGES
                            val multiLineCell = section.style != EmojiGridStyle.STANDARD
                            text = if (packageCell) spacedEmojiSequence(item.label) else item.label
                            textSize = when (section.style) {
                                EmojiGridStyle.STANDARD -> 23f
                                EmojiGridStyle.FLOWERS -> 23f
                                EmojiGridStyle.FLOWER_PAIRS -> 24f
                                EmojiGridStyle.PACKAGES -> 23f
                                EmojiGridStyle.PAIRS -> 20f
                                EmojiGridStyle.DECORATIONS -> 18f
                            }
                            gravity = Gravity.CENTER
                            setTextColor(textColor)
                            maxLines = emojiGridCellMaxLines(section.style)
                            ellipsize = if (multiLineCell) null else android.text.TextUtils.TruncateAt.END
                            setPadding(dp(if (decorationCell) 8 else if (packageCell) 4 else 1), dp(if (section.style == EmojiGridStyle.STANDARD) 5 else if (decorationCell) 8 else 7), dp(if (decorationCell) 8 else if (packageCell) 4 else 1), dp(if (section.style == EmojiGridStyle.STANDARD) 5 else if (decorationCell) 8 else 7))
                            if (decorationCell) minHeight = dp(52)
                            background = if (section.style == EmojiGridStyle.STANDARD) null else rounded(keyColor, 8)
                            contentDescription = item.label
                            isClickable = true
                            setOnClickListener {
                                if (item.after.isNotEmpty()) listener.onUiAction("emoji_pair", item.before + "\u0000" + item.after)
                                else listener.onUiAction("emoji_insert", item.before)
                            }
                            setOnLongClickListener {
                                showEmojiRepeatPopup(this, item)
                                true
                            }
                            configureEmojiRepeatPress(this, item)
                        }
                        val height = when (section.style) {
                            EmojiGridStyle.STANDARD -> dp(42)
                            EmojiGridStyle.FLOWERS -> dp(56)
                            EmojiGridStyle.FLOWER_PAIRS -> dp(54)
                            EmojiGridStyle.PACKAGES -> dp(76)
                            EmojiGridStyle.PAIRS -> dp(64)
                            EmojiGridStyle.DECORATIONS -> LayoutParams.WRAP_CONTENT
                        }
                        val lp = GridLayout.LayoutParams(
                            GridLayout.spec(GridLayout.UNDEFINED),
                            GridLayout.spec(GridLayout.UNDEFINED, 1, 1f),
                        ).apply {
                            width = 0
                            this.height = height
                            setMargins(dp(1), dp(1), dp(1), dp(1))
                        }
                        grid.addView(cell, lp)
                    }
                    emojiContent.addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                }
            }
        }
        return emojiContent
    }

    private fun updateEmojiContentInPlace() {
        val scroll = emojiContentScrollView ?: return
        val category = selectedEmojiCategory
        val restoreY = pickerScrollPositions.emojiContentScrollY(category)
        scroll.setOnScrollChangeListener(null)
        scroll.removeAllViews()
        scroll.addView(buildEmojiContent(category), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        displayedEmojiCategory = category
        emojiRenderedRecentItems = if (category == "recent") lastRecents.toList() else emptyList()
        scroll.doOnNextLayout {
            it.scrollTo(0, restoreY)
            pickerScrollPositions.rememberEmojiContentScrollY(category, it.scrollY)
            it.setOnScrollChangeListener(emojiContentScrollListener)
        }
    }

    private fun updateEmojiCategoryTabStyles() {
        emojiCategoryTabs.forEach { (category, tab) ->
            val selected = category == selectedEmojiCategory
            tab.setTextColor(if (selected) Color.WHITE else textColor)
            tab.background = rounded(if (selected) accent else Color.TRANSPARENT, 9)
        }
    }

    private fun restoreEmojiScrollPositionsAfterLayout(
        categoriesScroll: HorizontalScrollView,
        contentScroll: ScrollView,
        category: String,
    ) {
        val categoryX = pickerScrollPositions.emojiCategoryStripScrollX
        val contentY = pickerScrollPositions.emojiContentScrollY(category)
        categoriesScroll.doOnNextLayout {
            it.scrollTo(categoryX, 0)
            pickerScrollPositions.rememberEmojiCategoryStripScrollX(it.scrollX)
            it.setOnScrollChangeListener(emojiCategoryScrollListener)
        }
        contentScroll.doOnNextLayout {
            it.scrollTo(0, contentY)
            pickerScrollPositions.rememberEmojiContentScrollY(category, it.scrollY)
            it.setOnScrollChangeListener(emojiContentScrollListener)
        }
    }

    private fun rememberEmojiScrollPosition() {
        val category = displayedEmojiCategory ?: return
        val scroll = emojiContentScrollView ?: return
        pickerScrollPositions.rememberEmojiContentScrollY(category, scroll.scrollY)
        emojiCategoryScrollView?.let { pickerScrollPositions.rememberEmojiCategoryStripScrollX(it.scrollX) }
    }

    private fun rememberQuranScrollPosition() {
        quranResultsScrollView?.let { pickerScrollPositions.rememberQuranListScrollY(it.scrollY) }
    }

    private fun configureEmojiRepeatPress(cell: TextView, item: EmojiItem) {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var moved = false
        var longPressed = false
        var pendingPress: Runnable? = null
        cell.isLongClickable = true
        cell.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    moved = false
                    longPressed = false
                    view.isPressed = true
                    view.parent?.requestDisallowInterceptTouchEvent(true)
                    val task = Runnable {
                        if (!moved && view.isPressed && view.isAttachedToWindow) {
                            longPressed = true
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            showEmojiRepeatPopup(view, item)
                        }
                    }
                    pendingPress = task
                    emojiPressHandler.postDelayed(task, EMOJI_LONG_PRESS_TIMEOUT_MS)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!moved && (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop)) {
                        moved = true
                        pendingPress?.let { emojiPressHandler.removeCallbacks(it) }
                        pendingPress = null
                        view.isPressed = false
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    pendingPress?.let { emojiPressHandler.removeCallbacks(it) }
                    pendingPress = null
                    view.parent?.requestDisallowInterceptTouchEvent(false)
                    val shouldClick = !moved && !longPressed
                    view.isPressed = false
                    if (shouldClick) view.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    pendingPress?.let { emojiPressHandler.removeCallbacks(it) }
                    pendingPress = null
                    view.isPressed = false
                    view.parent?.requestDisallowInterceptTouchEvent(false)
                    true
                }
                else -> true
            }
        }
    }

    private fun showLetterShortcutPopup(letter: String, variants: List<String>, centerXInWindow: Int, topInWindow: Int) {
        dismissLetterShortcutPopup()
        activeShortcutLanguage = if (keyboardLayout.id == "ar") "ar" else "en"
        activeShortcutLetter = if (activeShortcutLanguage == "en") letter.lowercase(Locale.ROOT) else letter
        activeShortcutVariants = variants.distinct()
        letterShortcutAnchorX = centerXInWindow
        letterShortcutAnchorY = topInWindow
        shortcutScrollY = 0
        shortcutEditorOpen = false
        shortcutEditorInputFocused = false
        shortcutEditorDraft = ""
        shortcutEditorError = ""
        pendingShortcutDelete = null

        val screenThird = resources.displayMetrics.widthPixels / 3
        val usableWidth = (keyboard.width - dp(12)).coerceAtLeast(dp(190))
        letterShortcutPopupWidth = screenThird.coerceAtLeast(dp(190)).coerceAtMost(usableWidth)
        val content = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = rounded(panelColor, 11)
        }
        letterShortcutPopupContainer = content
        renderLetterShortcutPopup()
        val popupHeight = shortcutPopupHeight()
        // This chooser overlays the keyboard; it must not take focus from the host editor,
        // because a focusable popup can dismiss the system IME when the chooser is closed.
        val popup = PopupWindow(content, letterShortcutPopupWidth, popupHeight, false).apply {
            setBackgroundDrawable(rounded(panelColor, 11))
            isOutsideTouchable = true
            elevation = dp(8).toFloat()
        }
        letterShortcutPopup = popup
        popup.setOnDismissListener {
            if (letterShortcutPopup === popup) {
                letterShortcutPopup = null
                letterShortcutPopupContainer = null
                shortcutScroll = null
                shortcutEditorField = null
                shortcutEditorOpen = false
                shortcutEditorDraft = ""
                pendingShortcutDelete = null
                stopTrackingShortcutPopupPosition()
                lastShortcutEditorPopupPosition = null
            }
        }
        val position = letterShortcutPopupPosition(popupHeight)
        popup.showAtLocation(this, Gravity.TOP or Gravity.LEFT, position.first, position.second)
    }

    private fun dismissLetterShortcutPopup() {
        val popup = letterShortcutPopup ?: return
        stopTrackingShortcutPopupPosition()
        letterShortcutPopup = null
        letterShortcutPopupContainer = null
        shortcutScroll = null
        shortcutEditorField = null
        shortcutEditorOpen = false
        shortcutEditorInputFocused = false
        shortcutEditorDraft = ""
        pendingShortcutDelete = null
        lastShortcutEditorPopupPosition = null
        popup.setOnDismissListener(null)
        popup.dismiss()
    }

    private fun keyboardTopRow(): View = when {
        suggestions.visibility == View.VISIBLE && suggestions.height > 0 -> suggestions
        toolbar.visibility == View.VISIBLE && toolbar.height > 0 -> toolbar
        else -> keyboard
    }

    private fun letterShortcutPopupPosition(popupHeight: Int): Pair<Int, Int> {
        if (shortcutEditorOpen) {
            if (!keyboard.isAttachedToWindow || keyboard.height <= 0) {
                return lastShortcutEditorPopupPosition ?: windowPositionForScreenPoint(
                    ((resources.displayMetrics.widthPixels - letterShortcutPopupWidth) / 2).coerceAtLeast(0),
                    dp(12),
                )
            }
            val metrics = resources.displayMetrics
            val anchorLocation = IntArray(2)
            keyboardTopRow().getLocationOnScreen(anchorLocation)
            val screenTop = anchorLocation[1] - popupHeight - dp(6)
            val screenLeft = ((metrics.widthPixels - letterShortcutPopupWidth) / 2).coerceAtLeast(0)
            return windowPositionForScreenPoint(screenLeft, screenTop).also {
                lastShortcutEditorPopupPosition = it
            }
        }

        val rootLocation = IntArray(2)
        getLocationInWindow(rootLocation)
        val leftLimit = (width - letterShortcutPopupWidth - dp(4)).coerceAtLeast(dp(4))
        val left = (letterShortcutAnchorX - rootLocation[0] - letterShortcutPopupWidth / 2)
            .coerceIn(dp(4), leftLimit)
        val top = (letterShortcutAnchorY - rootLocation[1] - popupHeight - dp(6)).coerceAtLeast(dp(4))
        return left to top
    }

    private fun windowPositionForScreenPoint(screenX: Int, screenY: Int): Pair<Int, Int> {
        val locationOnScreen = IntArray(2)
        val locationInWindow = IntArray(2)
        getLocationOnScreen(locationOnScreen)
        getLocationInWindow(locationInWindow)
        val windowOnScreenX = locationOnScreen[0] - locationInWindow[0]
        val windowOnScreenY = locationOnScreen[1] - locationInWindow[1]
        return (screenX - windowOnScreenX) to (screenY - windowOnScreenY)
    }

    private fun startTrackingShortcutPopupPosition() {
        if (shortcutPopupTrackingAttached) return
        shortcutPopupTrackingAttached = true
        keyboard.addOnLayoutChangeListener(shortcutPopupLayoutListener)
        addOnLayoutChangeListener(shortcutPopupLayoutListener)
    }

    private fun stopTrackingShortcutPopupPosition() {
        if (!shortcutPopupTrackingAttached) return
        shortcutPopupTrackingAttached = false
        keyboard.removeOnLayoutChangeListener(shortcutPopupLayoutListener)
        removeOnLayoutChangeListener(shortcutPopupLayoutListener)
    }

    private fun repositionShortcutEditorPopup() {
        if (!shortcutEditorOpen) return
        val popup = letterShortcutPopup?.takeIf { it.isShowing } ?: return
        val height = shortcutPopupHeight()
        val position = letterShortcutPopupPosition(height)
        popup.isOutsideTouchable = false
        popup.setClippingEnabled(false)
        popup.update(position.first, position.second, letterShortcutPopupWidth, height)
    }

    private fun currentShortcutEntries(): List<ShortcutEntry> = buildList {
        activeShortcutVariants.forEach { add(ShortcutEntry(it, ShortcutEntryType.LETTER_VARIANT)) }
        letterShortcutStore.defaultPhrase(activeShortcutLanguage, activeShortcutLetter)
            ?.takeIf { letterShortcutStore.isDefaultVisible(activeShortcutLanguage, activeShortcutLetter) }
            ?.let { add(ShortcutEntry(it, ShortcutEntryType.DEFAULT_PHRASE)) }
        letterShortcutStore.customPhrases(activeShortcutLanguage, activeShortcutLetter)
            .forEach { add(ShortcutEntry(it, ShortcutEntryType.CUSTOM_PHRASE)) }
    }

    private fun shortcutPopupHeight(): Int {
        val body = if (shortcutEditorOpen) {
            dp(60 + (if (shortcutEditorError.isNotEmpty()) 20 else 0) + 38)
        } else {
            dp(38 * currentShortcutEntries().size.coerceAtMost(5) + if (pendingShortcutDelete != null) 56 else 36)
        }
        return dp(8 + 36) + body
    }

    private fun renderLetterShortcutPopup() {
        val content = letterShortcutPopupContainer ?: return
        val previousScroll = shortcutScroll?.scrollY ?: shortcutScrollY
        content.removeAllViews()
        content.setPadding(dp(4), dp(4), dp(4), dp(4))
        shortcutScroll = null
        shortcutEditorField = null
        shortcutEditorErrorView = null

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val headerText = TextView(context).apply {
            text = if (activeShortcutLanguage == "ar") "اختصارات حرف $activeShortcutLetter" else "Shortcuts for $activeShortcutLetter"
            textSize = 14f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(textColor)
        }
        header.addView(headerText, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        val plus = TextView(context).apply {
            text = "+"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = oval(accent)
            contentDescription = shortcutLabel("إضافة عبارة", "Add a phrase")
            isClickable = true
            isFocusable = true
            setOnClickListener { openShortcutEditor() }
        }
        header.addView(plus, LayoutParams(dp(30), dp(30)).apply { setMargins(dp(2), 0, dp(2), 0) })
        content.addView(header, LayoutParams(LayoutParams.MATCH_PARENT, dp(36)))

        if (shortcutEditorOpen) {
            val field = TextView(context).apply {
                text = shortcutEditorDisplayText()
                textSize = 15f
                gravity = (if (activeShortcutLanguage == "ar") Gravity.RIGHT else Gravity.LEFT) or Gravity.CENTER_VERTICAL
                textDirection = if (activeShortcutLanguage == "ar") View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(if (shortcutEditorDraft.isEmpty()) mutedColor else textColor)
                setPadding(dp(8), dp(4), dp(8), dp(4))
                background = roundedStroke(keyColor, 8, accent, dp(1))
                contentDescription = shortcutLabel("نص العبارة الجديدة", "New phrase text")
                isClickable = true
                isFocusable = true
                isFocusableInTouchMode = true
                setOnClickListener {
                    requestFocus()
                    shortcutEditorInputFocused = true
                    shortcutEditorError = ""
                    updateShortcutEditorField()
                }
            }
            shortcutEditorField = field
            content.addView(field, LayoutParams(LayoutParams.MATCH_PARENT, dp(54)).apply {
                setMargins(dp(2), dp(3), dp(2), dp(3))
            })
            if (shortcutEditorInputFocused) field.requestFocus()
            if (shortcutEditorError.isNotEmpty()) {
                val errorView = TextView(context).apply {
                    text = shortcutEditorError
                    textSize = 11f
                    gravity = if (activeShortcutLanguage == "ar") Gravity.RIGHT else Gravity.LEFT
                    setTextColor(Color.RED)
                }
                shortcutEditorErrorView = errorView
                content.addView(errorView, LayoutParams(LayoutParams.MATCH_PARENT, dp(20)))
            }
            val actions = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            actions.addView(actionButton(shortcutLabel("إلغاء", "Cancel"), specialColor, textColor) {
                dismissLetterShortcutPopup()
            }, LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(3), dp(2), 0) })
            actions.addView(actionButton(shortcutLabel("حفظ", "Save"), accent, Color.WHITE) {
                saveShortcutEditorPhrase()
            }, LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(3), dp(2), 0) })
            content.addView(actions, LayoutParams(LayoutParams.MATCH_PARENT, dp(38)))
        } else {
            val entries = currentShortcutEntries()
            if (entries.isNotEmpty()) {
                val visibleRows = entries.size.coerceAtMost(5)
                val rows = LinearLayout(context).apply { orientation = VERTICAL }
                entries.forEach { entry ->
                    rows.addView(shortcutEntryRow(entry), LayoutParams(LayoutParams.MATCH_PARENT, dp(36)).apply {
                        setMargins(0, 0, 0, dp(2))
                    })
                }
                val scroll = ScrollView(context).apply {
                    isFillViewport = false
                    isVerticalScrollBarEnabled = false
                    clipToPadding = false
                    addView(rows, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                    setOnScrollChangeListener { _, _, y, _, _ -> shortcutScrollY = y }
                }
                shortcutScroll = scroll
                content.addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, dp(38 * visibleRows)))
                scroll.post { scroll.scrollTo(0, previousScroll) }
            }
            if (pendingShortcutDelete != null) content.addView(shortcutDeleteConfirmation(), LayoutParams(LayoutParams.MATCH_PARENT, dp(56)))
            else {
                val add = TextView(context).apply {
                    text = shortcutLabel("＋ إضافة عبارة جديدة", "＋ Add a new phrase")
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setTextColor(accent)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { openShortcutEditor() }
                }
                content.addView(add, LayoutParams(LayoutParams.MATCH_PARENT, dp(36)))
            }
        }

        val popup = letterShortcutPopup
        if (popup != null && popup.isShowing) {
            val height = shortcutPopupHeight()
            val position = letterShortcutPopupPosition(height)
            popup.isOutsideTouchable = !shortcutEditorOpen
            popup.setClippingEnabled(!shortcutEditorOpen)
            popup.update(position.first, position.second, letterShortcutPopupWidth, height)
        }
    }

    private fun shortcutEntryRow(entry: ShortcutEntry): View {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(3), dp(1), dp(3), dp(1))
            background = rounded(keyColor, 7)
            isClickable = true
            contentDescription = entry.text
            setOnClickListener {
                listener.onUiAction("letter_shortcut_insert", entry.text)
                dismissLetterShortcutPopup()
            }
        }
        val canDelete = entry.type != ShortcutEntryType.LETTER_VARIANT
        if (canDelete) {
            val delete = TextView(context).apply {
                text = "×"
                textSize = 20f
                gravity = Gravity.CENTER
                setTextColor(textColor)
                contentDescription = shortcutLabel("حذف العبارة", "Delete phrase")
                isClickable = true
                isFocusable = true
                setOnClickListener { pendingShortcutDelete = entry; renderLetterShortcutPopup() }
            }
            row.addView(delete, LayoutParams(dp(26), LayoutParams.MATCH_PARENT))
        } else {
            row.addView(View(context), LayoutParams(dp(26), LayoutParams.MATCH_PARENT))
        }
        val phrase = TextView(context).apply {
            text = entry.text
            textSize = 13f
            gravity = when {
                entry.type == ShortcutEntryType.LETTER_VARIANT -> Gravity.CENTER
                activeShortcutLanguage == "ar" -> Gravity.RIGHT or Gravity.CENTER_VERTICAL
                else -> Gravity.LEFT or Gravity.CENTER_VERTICAL
            }
            textDirection = if (activeShortcutLanguage == "ar") View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(textColor)
            setPadding(dp(3), 0, dp(3), 0)
        }
        row.addView(phrase, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        val copy = TextView(context).apply {
            text = "▢"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(textColor)
            contentDescription = shortcutLabel("نسخ العبارة", "Copy phrase")
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Yaman Keyboard shortcut", entry.text))
            }
        }
        row.addView(copy, LayoutParams(dp(26), LayoutParams.MATCH_PARENT))
        return row
    }

    private fun shortcutDeleteConfirmation(): View {
        val entry = pendingShortcutDelete ?: return View(context)
        val box = LinearLayout(context).apply { orientation = VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        val message = TextView(context).apply {
            text = if (activeShortcutLanguage == "ar") "هل تريد حذف «${entry.text}»؟" else "Delete “${entry.text}”?"
            textSize = 11f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(textColor)
        }
        box.addView(message, LayoutParams(LayoutParams.MATCH_PARENT, dp(20)))
        val actions = LinearLayout(context).apply { orientation = HORIZONTAL }
        actions.addView(actionButton(shortcutLabel("إلغاء", "Cancel"), specialColor, textColor) {
            pendingShortcutDelete = null
            renderLetterShortcutPopup()
        }, LayoutParams(0, dp(30), 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
        actions.addView(actionButton(shortcutLabel("حذف", "Delete"), accent, Color.WHITE) {
            letterShortcutStore.remove(activeShortcutLanguage, activeShortcutLetter, entry.text)
            pendingShortcutDelete = null
            renderLetterShortcutPopup()
        }, LayoutParams(0, dp(30), 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
        box.addView(actions, LayoutParams(LayoutParams.MATCH_PARENT, dp(32)))
        return box
    }

    private fun openShortcutEditor() {
        shortcutEditorOpen = true
        shortcutEditorInputFocused = true
        shortcutEditorDraft = ""
        shortcutEditorError = ""
        pendingShortcutDelete = null
        startTrackingShortcutPopupPosition()
        renderLetterShortcutPopup()
    }

    private fun saveShortcutEditorPhrase() {
        when (letterShortcutStore.add(activeShortcutLanguage, activeShortcutLetter, shortcutEditorDraft)) {
            LetterShortcutStore.AddResult.ADDED -> dismissLetterShortcutPopup()
            LetterShortcutStore.AddResult.EMPTY -> shortcutEditorError = shortcutLabel("اكتب عبارة أولاً", "Enter a phrase first")
            LetterShortcutStore.AddResult.ALREADY_EXISTS -> shortcutEditorError = shortcutLabel("هذه العبارة موجودة", "This phrase already exists")
            LetterShortcutStore.AddResult.TOO_LONG -> shortcutEditorError = shortcutLabel("العبارة طويلة جدًا", "Phrase is too long")
            LetterShortcutStore.AddResult.INVALID_LETTER -> shortcutEditorError = shortcutLabel("تعذّر حفظ العبارة", "Could not save the phrase")
        }
        if (shortcutEditorOpen) renderLetterShortcutPopup()
    }

    internal fun appendClipboardTextToShortcutEditor(text: String): Boolean {
        if (!shortcutEditorOpen) return false
        if (text.isNotEmpty()) {
            shortcutEditorDraft += text
            updateShortcutEditorField()
        }
        return true
    }

    private fun acceptShortcutEditorSuggestion(suggestion: String): Boolean {
        if (!shortcutEditorOpen) return false
        if (suggestion.isBlank()) return true
        val replacement = replaceSuggestionWordInText(
            text = shortcutEditorDraft,
            selectionStart = shortcutEditorDraft.length,
            selectionEnd = shortcutEditorDraft.length,
            suggestion = suggestion,
        )
        shortcutEditorDraft = replacement.text
        if (shortcutEditorDraft.lastOrNull()?.isWhitespace() != true) shortcutEditorDraft += " "
        updateShortcutEditorField()
        return true
    }

    private fun handleLetterShortcutEditorKey(action: KeyAction) {
        when (action) {
            is KeyAction.Text -> {
                val text = if (activeShortcutLanguage == "en" && shiftState != ShiftState.OFF) action.text.uppercase(Locale.ROOT) else action.text
                shortcutEditorDraft += text
                if (shiftState == ShiftState.ON) {
                    shiftState = ShiftState.OFF
                    keyboard.shift = shiftState
                }
                updateShortcutEditorField()
            }
            KeyAction.Space -> { shortcutEditorDraft += " "; updateShortcutEditorField() }
            KeyAction.Backspace -> {
                if (shortcutEditorDraft.isNotEmpty()) {
                    val end = shortcutEditorDraft.length
                    val start = shortcutEditorDraft.offsetByCodePoints(end, -1)
                    shortcutEditorDraft = shortcutEditorDraft.substring(0, start)
                    updateShortcutEditorField()
                }
            }
            KeyAction.Enter -> saveShortcutEditorPhrase()
            else -> listener.onKey(action)
        }
    }

    private fun updateShortcutEditorField() {
        shortcutEditorError = ""
        shortcutEditorErrorView?.visibility = GONE
        shortcutEditorField?.apply {
            text = shortcutEditorDisplayText()
            setTextColor(if (shortcutEditorDraft.isEmpty()) mutedColor else textColor)
        }
        letterShortcutPopup?.takeIf { it.isShowing }?.let { popup ->
            val height = shortcutPopupHeight()
            val position = letterShortcutPopupPosition(height)
            popup.update(position.first, position.second, letterShortcutPopupWidth, height)
        }
    }

    private fun shortcutEditorDisplayText(): String = when {
        shortcutEditorDraft.isNotEmpty() -> shortcutEditorDraft + "│"
        shortcutEditorInputFocused -> shortcutLabel("اكتب العبارة هنا…│", "Type a phrase…│")
        else -> shortcutLabel("اكتب العبارة هنا…", "Type a phrase…")
    }

    private fun shortcutLabel(ar: String, en: String) = if (activeShortcutLanguage == "ar") ar else en

    private fun showEmojiRepeatPopup(anchor: View, item: EmojiItem) {
        emojiRepeatPopup?.dismiss()
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val popup = PopupWindow(row, dp(196), dp(48), true).apply {
            setBackgroundDrawable(rounded(panelColor, 12))
            isOutsideTouchable = true
            elevation = dp(8).toFloat()
        }
        EMOJI_REPEAT_COUNTS.forEach { count ->
            val option = TextView(context).apply {
                text = count.toString()
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(textColor)
                background = roundedStroke(keyColor, 8, accent, dp(1))
                contentDescription = label("إدراج الرمز $count مرات", "Insert symbol $count times")
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    popup.dismiss()
                    if (emojiRepeatPopup === popup) emojiRepeatPopup = null
                    listener.onUiAction("emoji_repeat", "$count\u0000${item.before}\u0000${item.after}")
                }
            }
            row.addView(option, LayoutParams(dp(42), dp(36)).apply { setMargins(dp(2), 0, dp(2), 0) })
        }
        emojiRepeatPopup = popup
        popup.showAsDropDown(anchor, anchor.width / 2 - dp(98), dp(2))
    }

    private fun showTargetPicker() {
        targetPickerOpen = !targetPickerOpen
        updateTranslationBar()
        renderBody()
    }

    private fun renderTargetPickerList() {
        val languages = TranslationLanguages.targetPickerLanguages(
            localLanguageSupported = { LocalTranslationEngine.isSupported(it) },
            canonicalLanguageCode = { com.google.mlkit.nl.translate.TranslateLanguage.fromLanguageTag(it) },
        )
            .sortedBy { languageDisplayName(it.code, it.name) }
        val recentCodes = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
            .getString("recent_translate_targets", currentTarget)?.split(',').orEmpty()
        val (recentLanguages, remainingLanguages) = TranslationLanguages.prioritize(languages, recentCodes)
        val panel = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = rounded(keyColor, 10)
            elevation = dp(8).toFloat()
        }
        val heading = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }
        val headingText = TextView(context).apply {
            text = label("اختر لغة الترجمة", "Choose target language")
            textSize = 12f
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            setTextColor(mutedColor)
            setPadding(dp(8), 0, dp(4), 0)
        }
        heading.addView(headingText, LayoutParams(0, dp(30), 1f))
        val close = TextView(context).apply {
            text = "×"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(textColor)
            contentDescription = label("إغلاق قائمة اللغات", "Close language list")
            isClickable = true
            isFocusable = true
            setOnClickListener {
                targetPickerOpen = false
                updateTranslationBar()
                renderBody()
            }
        }
        heading.addView(close, LayoutParams(dp(32), dp(30)))
        panel.addView(heading, LayoutParams(LayoutParams.MATCH_PARENT, dp(30)))
        val content = LinearLayout(context).apply { orientation = VERTICAL }
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        panel.addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        if (recentLanguages.isNotEmpty()) {
            val recentHeading = TextView(context).apply {
                text = label("المستخدمة مؤخرًا", "Recently used")
                textSize = 10f
                gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
                setTextColor(mutedColor)
                setPadding(dp(9), 0, dp(9), 0)
            }
            content.addView(recentHeading, LayoutParams(LayoutParams.MATCH_PARENT, dp(24)))
            recentLanguages.forEach { language -> content.addView(languageRow(language), LayoutParams(LayoutParams.MATCH_PARENT, dp(34))) }
        }
        if (recentLanguages.isNotEmpty() && remainingLanguages.isNotEmpty()) {
            val divider = View(context).apply { setBackgroundColor(withAlpha(textColor, 64)) }
            content.addView(divider, LayoutParams(LayoutParams.MATCH_PARENT, dp(1)).apply {
                setMargins(dp(7), dp(5), dp(7), dp(5))
            })
        }
        remainingLanguages.forEach { language -> content.addView(languageRow(language), LayoutParams(LayoutParams.MATCH_PARENT, dp(34))) }
        body.addView(panel, FrameLayout.LayoutParams(dp(238), dp(180), Gravity.TOP or Gravity.END).apply {
            topMargin = dp(4)
            marginEnd = dp(4)
        })
        targetPickerView = panel
    }

    private fun languageRow(language: com.yaman.keyboard.translate.TranslationLanguage): TextView {
        val isSelected = language.code.equals(currentTarget, true) ||
            (!TranslationLanguages.isChineseVariant(language.code) &&
                !TranslationLanguages.isChineseVariant(currentTarget) &&
                com.google.mlkit.nl.translate.TranslateLanguage.fromLanguageTag(language.code) ==
                com.google.mlkit.nl.translate.TranslateLanguage.fromLanguageTag(currentTarget))
        return TextView(context).apply {
            text = languageDisplayName(language.code, language.name)
            textSize = 12f
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            setPadding(dp(9), 0, dp(9), 0)
            setTextColor(if (isSelected) Color.WHITE else textColor)
            background = if (isSelected) rounded(accent, 8) else null
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            isClickable = true
            isFocusable = true
            setOnClickListener {
                currentTarget = language.code
                targetPickerOpen = false
                updateTranslationBar()
                listener.onUiAction("translate_target", language.code)
            }
        }
    }

    private fun languageDisplayName(code: String, fallback: String): String {
        val locale = Locale.forLanguageTag(code)
        val display = locale.getDisplayName(if (isArabic) Locale("ar") else Locale.ENGLISH)
        return if (display.isBlank() || display.equals(code, true)) fallback else "$display · $fallback"
    }

    private fun targetChip(code: String): String {
        val short = code.substringBefore('-').take(2)
        return short.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
    }

    private fun calculatorPanel() {
        val panel = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(5), dp(2), dp(5), dp(4))
            setBackgroundColor(panelColor)
        }
        panel.addView(title(label("الحاسبة", "Calculator")).apply {
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(28)))

        val calculation = CalculatorEngine.calculate(calculatorExpression)
        val calculatorIsRtl = calculatorTextDirection == CalculatorTextDirection.RTL
        val calculatorViewDirection = if (calculatorIsRtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        val calculatorTextDirectionFlag = if (calculatorIsRtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        val display = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(2), dp(9), dp(2))
            background = roundedStroke(keyColor, 9, withAlpha(textColor, 20), dp(1))
        }
        val expressionView = TextView(context).apply {
            text = calculatorExpression.ifBlank { label("أدخل عملية حسابية", "Enter a calculation") }
            textSize = 17f
            gravity = Gravity.CENTER
            textDirection = calculatorTextDirectionFlag
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            layoutDirection = calculatorViewDirection
            setTextColor(if (calculatorExpression.isBlank()) mutedColor else textColor)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.START
        }
        display.addView(expressionView, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        val previewView = TextView(context).apply {
            text = calculation?.let {
                if (calculatorShowSteps) it.steps.joinToString(" = ").ifBlank { it.result }
                else "= ${it.result}"
            }.orEmpty()
            textSize = if (calculatorShowSteps) 12f else 14f
            gravity = Gravity.CENTER
            textDirection = calculatorTextDirectionFlag
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            layoutDirection = calculatorViewDirection
            setTextColor(accent)
            maxLines = 1
        }
        display.addView(previewView, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        panel.addView(display, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)).apply {
            setMargins(dp(1), dp(2), dp(1), dp(3))
        })

        val rows = listOf(
            listOf("AC", "⌫", "()", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "−"),
            listOf("1", "2", "3", "+"),
            listOf("±", "0", ".", "="),
        )
        val keypad = LinearLayout(context).apply { orientation = VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_LTR }
        rows.forEach { keys ->
            val row = LinearLayout(context).apply { orientation = HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_LTR }
            keys.forEach { key ->
                row.addView(calculatorKey(key), LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                })
            }
            keypad.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
        panel.addView(keypad, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply {
            setMargins(0, dp(1), 0, dp(2))
        })

        val footer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val returnButton = TextView(context).apply {
            text = "⌨"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(textColor)
            background = roundedStroke(keyColor, 9, withAlpha(textColor, 24), dp(1))
            contentDescription = label("العودة إلى لوحة المفاتيح", "Return to keyboard")
            isClickable = true
            isFocusable = true
            setOnClickListener { listener.onUiAction("close_panel") }
        }
        footer.addView(returnButton, LinearLayout.LayoutParams(dp(54), dp(36)))
        footer.addView(View(context), LinearLayout.LayoutParams(0, dp(1), 1f))
        val doneButton = TextView(context).apply {
            text = label("تم", "Done")
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(accent, 9)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val completed = CalculatorEngine.calculate(calculatorExpression)
                if (completed == null) listener.onUiAction("calculator_error")
                else listener.onUiAction("calculator_insert", completed.directionalInsertionText(calculatorTextDirection))
            }
        }
        footer.addView(doneButton, LinearLayout.LayoutParams(dp(76), dp(36)))
        panel.addView(footer, LayoutParams(LayoutParams.MATCH_PARENT, dp(38)).apply {
            setMargins(dp(2), dp(1), dp(2), 0)
        })
        body.addView(panel, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun calculatorKey(key: String): TextView = TextView(context).apply {
        text = key
        textSize = if (key.length > 2) 14f else 18f
        gravity = Gravity.CENTER
        typeface = if (key in setOf("÷", "×", "−", "+", "=")) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val isOperator = key in setOf("÷", "×", "−", "+", "=")
        setTextColor(if (key == "=") Color.WHITE else if (isOperator) Color.WHITE else textColor)
        background = when {
            key == "=" -> rounded(accent, 8)
            isOperator -> rounded(withAlpha(accent, 210), 8)
            key == "AC" || key == "⌫" || key == "()" -> rounded(specialColor, 8)
            else -> rounded(keyColor, 8)
        }
        contentDescription = when (key) {
            "⌫" -> label("حذف آخر خانة", "Delete last digit")
            "()" -> label("قوس", "Parenthesis")
            "=" -> label("حساب الناتج", "Calculate result")
            else -> key
        }
        isClickable = true
        isFocusable = true
        setOnClickListener {
            appendCalculatorKey(key)
            renderBody()
        }
    }

    private fun appendCalculatorKey(key: String) {
        calculatorShowSteps = key == "="
        if (key == "=") return
        when (key) {
            "AC" -> calculatorExpression = ""
            "⌫" -> if (calculatorExpression.isNotEmpty()) calculatorExpression = calculatorExpression.dropLast(1)
            "()" -> appendCalculatorParenthesis()
            "±" -> toggleCalculatorSign()
            "." -> appendCalculatorDecimal()
            "÷", "×", "−", "+" -> appendCalculatorOperator(key)
            else -> {
                if (calculatorExpression.length >= 96) return
                val last = calculatorExpression.lastOrNull()
                if (last == ')' || last == '%') calculatorExpression += "×"
                calculatorExpression += key
            }
        }
    }

    private fun appendCalculatorOperator(operator: String) {
        val last = calculatorExpression.lastOrNull()
        if (calculatorExpression.isEmpty()) {
            if (operator == "−") calculatorExpression = operator
            return
        }
        if (last == '(') {
            if (operator == "−") calculatorExpression += operator
            return
        }
        if (last in setOf('÷', '×', '+', '−')) {
            if (operator == "−" && last != '−') calculatorExpression += operator
            else calculatorExpression = calculatorExpression.dropLast(1) + operator
            return
        }
        calculatorExpression += operator
    }

    private fun toggleCalculatorSign() {
        val last = calculatorExpression.lastOrNull()
        if (last == null) {
            calculatorExpression = "−"
            return
        }
        if (last in setOf('÷', '×', '+', '−', '(')) {
            if (last == '−') calculatorExpression = calculatorExpression.dropLast(1)
            else calculatorExpression += "−"
            return
        }
        if (last == ')') {
            var depth = 0
            var openIndex = -1
            for (index in calculatorExpression.lastIndex downTo 0) {
                when (calculatorExpression[index]) {
                    ')' -> depth++
                    '(' -> {
                        depth--
                        if (depth == 0) {
                            openIndex = index
                            break
                        }
                    }
                }
            }
            if (openIndex >= 0) {
                val signIndex = openIndex - 1
                if (signIndex >= 0 && calculatorExpression[signIndex] == '−' &&
                    (signIndex == 0 || calculatorExpression[signIndex - 1] in setOf('÷', '×', '+', '−', '('))) {
                    calculatorExpression = calculatorExpression.removeRange(signIndex, signIndex + 1)
                } else {
                    calculatorExpression = calculatorExpression.substring(0, openIndex) + "−" + calculatorExpression.substring(openIndex)
                }
            }
            return
        }
        var numberStart = calculatorExpression.length - 1
        while (numberStart >= 0 && (calculatorExpression[numberStart].isDigit() || calculatorExpression[numberStart] == '.')) numberStart--
        if (numberStart >= 0 && calculatorExpression[numberStart] == '−' &&
            (numberStart == 0 || calculatorExpression[numberStart - 1] in setOf('÷', '×', '+', '−', '('))) {
            calculatorExpression = calculatorExpression.removeRange(numberStart, numberStart + 1)
        } else {
            calculatorExpression = calculatorExpression.substring(0, numberStart + 1) + "−" + calculatorExpression.substring(numberStart + 1)
        }
    }

    private fun appendCalculatorDecimal() {
        if (calculatorExpression.length >= 96) return
        val last = calculatorExpression.lastOrNull()
        if (last == ')' || last == '%') {
            calculatorExpression += "×0."
            return
        }
        val currentNumber = calculatorExpression.takeLastWhile { it.isDigit() || it == '.' }
        if ('.' in currentNumber) return
        if (last == null || last in setOf('÷', '×', '+', '−', '(')) calculatorExpression += "0."
        else calculatorExpression += "."
    }

    private fun appendCalculatorParenthesis() {
        if (calculatorExpression.length >= 96) return
        val last = calculatorExpression.lastOrNull()
        val openCount = calculatorExpression.count { it == '(' }
        val closeCount = calculatorExpression.count { it == ')' }
        val canClose = openCount > closeCount && (last?.isDigit() == true || last == ')' || last == '%')
        if (canClose) {
            calculatorExpression += ")"
        } else {
            if (last?.isDigit() == true || last == ')' || last == '%') calculatorExpression += "×"
            calculatorExpression += "("
        }
    }

    private fun addFloatingKeyboardButton() {
        val bubble = TextView(context).apply {
            text = "⌨"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = oval(accent)
            elevation = dp(4).toFloat()
            contentDescription = label("العودة إلى لوحة المفاتيح", "Return to keyboard")
            isClickable = true
            isFocusable = true
            setOnClickListener { listener.onUiAction("close_panel") }
        }
        body.addView(bubble, FrameLayout.LayoutParams(dp(50), dp(50), Gravity.BOTTOM or Gravity.LEFT).apply {
            leftMargin = dp(8)
            bottomMargin = dp(8)
        })
    }

    private fun addFloatingEmojiDeleteButton() {
        var deletePressed = false
        var suppressTouchClick = false
        val repeatDelete = object : Runnable {
            override fun run() {
                if (!deletePressed) return
                listener.onKey(KeyAction.Backspace)
                if (deletePressed) emojiDeleteHandler.postDelayed(this, KeyboardTiming.BACKSPACE_REPEAT_INTERVAL_MS)
            }
        }
        val stopRepeating = {
            deletePressed = false
            emojiDeleteHandler.removeCallbacks(repeatDelete)
        }
        val bubble = TextView(context).apply {
            text = "⌫"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = oval(accent)
            elevation = dp(4).toFloat()
            contentDescription = label("حذف حرف", "Delete character")
            isClickable = true
            isFocusable = true
            isSoundEffectsEnabled = false
            setOnClickListener { if (!suppressTouchClick) listener.onKey(KeyAction.Backspace) }
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        if (!deletePressed) {
                            deletePressed = true
                            view.isPressed = true
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            listener.onKey(KeyAction.Backspace)
                            emojiDeleteHandler.removeCallbacks(repeatDelete)
                            emojiDeleteHandler.postDelayed(repeatDelete, KeyboardTiming.BACKSPACE_INITIAL_HOLD_MS)
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        stopRepeating()
                        view.isPressed = false
                        suppressTouchClick = true
                        view.performClick()
                        suppressTouchClick = false
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        stopRepeating()
                        view.isPressed = false
                        true
                    }
                    else -> true
                }
            }
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) = Unit
                override fun onViewDetachedFromWindow(view: View) {
                    stopRepeating()
                    view.isPressed = false
                }
            })
        }
        body.addView(bubble, FrameLayout.LayoutParams(dp(50), dp(50), Gravity.BOTTOM or Gravity.RIGHT).apply {
            rightMargin = dp(8)
            bottomMargin = dp(8)
        })
    }

    private fun showKeyboard() {
        keyboard.visibility = View.VISIBLE
        if (body.childCount == 1 && body.getChildAt(0) === keyboard) return
        detachKeyboardFromParent()
        body.removeAllViews()
        body.addView(keyboard, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun detachKeyboardFromParent() {
        (keyboard.parent as? ViewGroup)?.removeView(keyboard)
    }

    override fun onDetachedFromWindow() {
        dismissLetterShortcutPopup()
        languagePackDeletionPopup?.dismiss()
        languagePackDeletionPopup = null
        japaneseSourcePopup?.dismiss()
        japaneseSourcePopup = null
        googleSearchPanel?.destroy()
        googleSearchPanel = null
        googleSearchBody = null
        aiAssistantPanel?.destroy()
        aiAssistantPanel = null
        aiAssistantBody = null
        googleSearchMode = false
        selectedPanel = null
        translationKeyEntryMode = false
        aiKeyEntryMode = false
        quranSurahPopup?.dismiss()
        quranSurahPopup = null
        translationApiKeyInput?.text?.clear()
        aiApiKeySettingsPopup?.destroy()
        aiApiKeySettingsPopup = null
        translationKeyEntryPopup?.dismiss()
        translationKeyEntryPopup = null
        translationKeysPage = null
        translationKeysPageContent = null
        translationKeysScroll = null
        translationApiKeyInput = null
        translationApiKeyDoneButton = null
        translationApiKeyInputFocused = false
        super.onDetachedFromWindow()
    }

    private fun title(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 14f
        gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
        setTextColor(textColor)
        typeface = Typeface.DEFAULT
    }

    private fun actionButton(text: String, color: Int, foreground: Int, click: () -> Unit): TextView = TextView(context).apply {
        this.text = text
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(foreground)
        background = rounded(color, 8)
        isClickable = true
        isFocusable = true
        setOnClickListener { click() }
    }

    private fun rounded(color: Int, radius: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun roundedStroke(color: Int, radius: Int, strokeColor: Int, strokeWidth: Int): GradientDrawable = rounded(color, radius).apply {
        if (strokeWidth > 0) setStroke(strokeWidth, strokeColor)
    }

    private fun oval(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    private fun isLightColor(color: Int): Boolean = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0 > 0.5

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)

    private fun checkedColorList(checked: Int, unchecked: Int) = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
        intArrayOf(checked, unchecked),
    )
}
