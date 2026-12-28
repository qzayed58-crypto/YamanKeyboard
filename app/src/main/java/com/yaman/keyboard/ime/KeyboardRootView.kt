package com.yaman.keyboard.ime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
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
import android.view.inputmethod.InputMethodManager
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
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs


/**
 * English suggestion text size, proportional to word length.
 * حجم خط الاقتراح الإنجليزي متناسب مع طول الكلمة حتى تظهر كاملة
 * وتنكمش قليلاً: إلى عشرة أحرف نفس الحجم، وفوق عشرة يصغر الخط
 * بنسبة عشرة مقسومة على طول الكلمة. فأحد عشر حرفاً 91%، وثلاثة
 * عشر حرفاً 77%، وCongratulations خمسة عشر حرفاً 67%، وأكبر كلمة
 * عندنا straightforwardness تسعة عشر حرفاً 53%.
 * والحرف العريض m وM وw وW يُحسب بمكان حرفين في الطول الفعّال،
 * لأن m تأخذ مساحة أكبر. والكلمة التي فيها mm وهي أطول من ثمانية
 * أحرف تُعامل معاملة كلمة من خمسة عشر حرفاً على الأقل، فيصغر
 * خطها إلى 67% وتظهر كاملة: programmer عشرة أحرف فيها mm
 * فطولها الفعّال خمسة عشر، ولا يختفي ما بعد m الثانية.
 */
/**
 * حجم خط الاقتراح بحسب عدد حروف الكلمة، للعربية واللاتينية وكل كلمة
 * سواء جاءت من دالة أو من القاموس أو من التعلم، فلا كلمة خارج هذه الدالة.
 * النسبة: عرض الخلية التقريبي مقسوم على عدد الخانات، ومتوسط عرض الحرف
 * نحو 0.55 من حجم الخط، فما زاد عن سعة الخلية صغّر بنفس النسبة حتى
 * تظهر الكلمة كاملة، ولا ينزل الحجم عن 7.5.
 */
/**
 * الحجم الأساسي لخط الاقتراحات واحد في الصفين: الأربعة التي في الأعلى
 * والثلاثة التي في الأسفل (الشريط الموسّع) بنفس الحجم تماماً، فلا تكون
 * الثلاثة أكبر من الأربعة. التصغير بعدد الحروف في [suggestionTextSize]
 * وحدها، وعدد الخانات فيها لعرض الخلية فقط.
 */
internal fun suggestionBaseSize(arabic: Boolean): Float = if (arabic) 14f else 16f

internal fun suggestionTextSize(baseSize: Float, word: String, slots: Int): Float {
    if (word.isBlank() || slots <= 0) return baseSize
    var letters = 0f
    var index = 0
    while (index < word.length) {
        val codePoint = word.codePointAt(index)
        val type = Character.getType(codePoint)
        // التشكيل والتطويل لا يزيدان عرض الكلمة فلا يحسبان حرفاً.
        if (type != Character.NON_SPACING_MARK.toInt() &&
            type != Character.ENCLOSING_MARK.toInt() && codePoint != 0x0640
        ) {
            letters += if (codePoint.toChar() in "mMwW") 2f else 1f
        }
        index += Character.charCount(codePoint)
    }
    if (letters <= 0f) return baseSize
    val capacityLetters = 654f / (slots * baseSize)
    if (letters <= capacityLetters) return baseSize
    return (baseSize * capacityLetters / letters).coerceAtLeast(7.5f)
}

/** قرار زر الرجوع في إعدادات التطبيق كاملة الشاشة: اللوحة أولاً ثم الإعدادات. */
internal object FullScreenSettingsPolicy {
    enum class Back { HIDE_TRIAL_KEYBOARD, SETTINGS_PAGE, SETTINGS_ROOT, EXIT }
    fun back(trialKeyboardVisible: Boolean, panel: String?, subpanel: String?, heightMode: Boolean): Back = when {
        trialKeyboardVisible -> Back.HIDE_TRIAL_KEYBOARD
        heightMode || subpanel != null -> Back.SETTINGS_PAGE
        panel != "set" -> Back.SETTINGS_ROOT
        else -> Back.EXIT
    }
}

/** Native toolbar and panels shown above the real Android keyboard input grid. */
class KeyboardRootView(context: Context, private val listener: Listener) : LinearLayout(context) {
    interface Listener {
        fun onKey(action: KeyAction)
        fun pinyinToneVariantsFor(base: String): List<String> = pinyinToneVariants(base)
        fun pinyinToneVariantsForCurrentInput(): List<String> = emptyList()
        fun onUiAction(action: String, value: String = "")
        fun onSuggestionsDisplayed(candidates: List<String>) {}
    }

    // حدود صارمة لشريط الاقتراحات: لا رسم يتجاوزه إلى الأزرار تحته.
    private val suggestions = LinearLayout(context).apply {
        orientation = HORIZONTAL; gravity = Gravity.CENTER
        clipChildren = true; clipToPadding = true
    }
    private val toolbar = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_LTR }
    private val translationBar = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL; visibility = GONE }
    private var suppressTranslationSelectionEvents = false
    val translationInputFocused: Boolean
        get() = translationFieldFocused
    val translationPanelOpen: Boolean
        get() = selectedPanel == "translate"
    val translationKeyInputFocused: Boolean
        get() = translationApiKeyInputFocused
    val clipboardSearchInputFocused: Boolean
        get() = clipboardSearchFocused
    internal val clipboardSearchInputForTesting: EditText? get() = clipboardSearchInput
    internal val clipboardHeaderForTesting: View? get() = clipboardHeaderView
    internal val clipboardRowsContainerForTesting: LinearLayout? get() = clipboardRowsContainer
    internal val clipboardMoreButtonForTesting: TextView? get() = clipboardMoreButton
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
    /** Non-null while the search panel is asking the smart assistant instead of Google. */
    private var searchAssistant: SmartAssistant? = null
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
    internal val bodyForTesting: FrameLayout get() = body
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
    fun aiPromptUndoCursorText(): Pair<String, String>? = aiAssistantPanel?.undoCursorText()
    fun aiPromptDraftForUndo(): String = aiAssistantPanel?.promptInputForTesting?.text?.toString().orEmpty()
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
                else if (clipboardSearchFocused) handleClipboardSearchKey(action)
                else if (quranSearchFocused) handleQuranSearchKey(action)
                else this@KeyboardRootView.listener.onKey(action)
            }
            override fun onLanguageSelected(languageId: String) {
                this@KeyboardRootView.listener.onUiAction("keyboard_language_selected", languageId)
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
            override fun onShiftLongPress() {
                this@KeyboardRootView.listener.onUiAction("shift_long_press", "")
            }
            override fun onNumberLongPress(digit: Int) {
                this@KeyboardRootView.listener.onUiAction("number_long_press", digit.toString())
            }
            override fun onNumberBackgroundSelected(themeId: String) {
                // نفس حفظ الإعداد الحالي: اختيار الخلفية يغيّرها مباشرة ويحفظها.
                this@KeyboardRootView.listener.onUiAction("setting", "theme|$themeId")
            }
            override fun onNumberLanguageSelected(languageCode: String) {
                this@KeyboardRootView.listener.onUiAction("number_translate", languageCode)
            }
            override fun onTemporaryLanguageSelected(languageId: String) {
                this@KeyboardRootView.listener.onUiAction("temporary_language_selected", languageId)
            }
            override fun onNumberFontSelected(fontId: String) {
                // نفس حفظ إعداد الخطوط الحالي: يطبّق مباشرة ويحفظ.
                // بحسب لغة اللوحة الحالية لا التخطيط: قسم الرموز
                // تخطيطه واحد للغتين، فلا يحفظ خطاً لاتينياً عربياً.
                val key = KeyboardFonts.preferenceKeyForLanguage(quranActiveLanguage.id)
                this@KeyboardRootView.listener.onUiAction("setting", "$key|$fontId")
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
    /** إعدادات شاشة كاملة داخل التطبيق: نفس لوحة الإعدادات دون شريط أدوات أو اقتراحات. */
    var fullScreenSettingsMode: Boolean = false
        private set
    private var settingsSubpanel: String? = null
    private var settingsParentSubpanel: String? = null
    internal val isBaseKeyboardPanel: Boolean get() = selectedPanel == null && !googleSearchMode
    private val settingsScrollPositions = SettingsPanelScrollPositionState()
    private var settingsScrollView: ScrollView? = null
    private var settingsPanelContent: LinearLayout? = null
    private var renderedSettingsPage: String? = null
    private var quranCatalog: QuranCatalog? = null
    private var quranActiveLanguage: Lang = Lang.EN
    private var quranTranslationCacheLanguage: Lang? = null
    private var quranTranslationCache: Map<String, QuranTranslationVerse>? = null
    private var quranSelectedSurah = 1
    private var quranSearchQuery = ""
    private var quranHistory: List<String> = emptyList()
    private var quranHistoryMode = false
    private val quranTextTypeface by lazy { Typeface.createFromAsset(context.assets, "fonts/noto_naskh_arabic_bold.ttf") }
    private var quranSearchFocused = false
    private var quranSearchInput: EditText? = null
    private var clipboardSearchActive = false
    private var clipboardSearchFocused = false
    private var rebuildingClipboardPanel = false
    private var clipboardSearchQuery = ""
    private var clipboardSearchInput: EditText? = null
    private var normalizedClipboardRowsSource: List<Pair<String, Boolean>>? = null
    private var normalizedClipboardTexts: List<String> = emptyList()
    private var clipboardRowViewsSource: List<Pair<String, Boolean>>? = null
    private var clipboardRowViewsPanel: LinearLayout? = null
    private var clipboardRowViews: List<View> = emptyList()
    private var clipboardNoResultsView: View? = null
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
    private var emojiOrderEditing = false
    private var emojiEditPopup: PopupWindow? = null
    private var emojiCategoryArrow: TextView? = null
    private var emojiContentScrollView: ScrollView? = null
    private var emojiPanelRoot: LinearLayout? = null
    private val emojiCategoryTabs = linkedMapOf<String, TextView>()
    private var emojiRenderedRecentItems: List<String> = emptyList()
    private var emojiCategoryScrollListener: View.OnScrollChangeListener? = null
    private var emojiContentScrollListener: View.OnScrollChangeListener? = null
    private var displayedEmojiCategory: String? = null
    private var expandedClipIndex: Int? = null
    private var expandedClipTextIndex: Int? = null
    private var clipboardReturnPanel: String? = null
    private var clipboardPanelScroll: ScrollView? = null
    private var clipboardPanelContent: LinearLayout? = null
    private var clipboardRowsContainer: LinearLayout? = null
    private var clipboardMoreButton: TextView? = null
    private var renderedClipboardRows: List<Pair<String, Boolean>>? = null
    private var renderedClipboardHasMore: Boolean? = null
    private var renderedClipboardHistoryLoading: Boolean? = null
    private var renderedExpandedClipIndex: Int? = null
    private var renderedExpandedClipTextIndex: Int? = null
    private var renderedClipboardUndoPending: Boolean? = null
    private var renderedClipboardUndoSecondsRemaining: Long = -1L
    private var renderedClipboardSearchQuery: String? = null
    private var clipboardUndoPending = false
    private var clipboardUndoRemainingMillis = 0L
    private var clipboardHasMore = false
    private var clipboardHistoryLoading = false
    private var clipboardDeleteConfirmationOverlay: FrameLayout? = null
    private var clipboardPanelColumn: LinearLayout? = null
    private var clipboardFloatingKeyboardButton: View? = null
    // ترويسة بحث الحافظة ثابتة خارج منطقة التمرير وإعادة بناء الصفوف،
    // فلا يختفي حقل البحث عند أول حرف ولا يفقد نصه أو تركيزه.
    private var clipboardHeaderView: LinearLayout? = null
    private var clipboardDeleteAllButton: View? = null
    private var googleClipboardBody: LinearLayout? = null
    private var currentTarget = "en"
    private var translateTargetLoaded = false
    private var lastPrefs = KeyboardPreferences()
    private var keyboardBackgroundImagePath = ""
    private var keyboardBackgroundBitmap: Bitmap? = null
    private var keyboardBackgroundGeneration = 0
    private var appliedWallpaperVisible: Boolean? = null
    private var appliedWallpaperPanelColor: Int? = null
    private var appliedWallpaperPanelEnd: Int? = null
    private var appliedWallpaperPanelEndSet: Boolean = false
    private var appliedWallpaperAllSurfaces: Boolean? = null
    private var appliedSuggestionBackground: Int? = null
    private var appliedToolbarBackground: Int? = null
    private var appliedKeyboardBackgroundColor: Int? = null
    private var appliedBackgroundTheme: String? = null
    private var appearancePaletteControl: AppearanceColorControl? = null
    private var appearancePaletteSelectedColor: Int? = null
    private var appearancePaletteReturnSubpanel: String? = null
    private var appearancePaletteDoneButton: View? = null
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
    private var voiceGeminiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var voiceCloudflareKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var voiceDeepgramKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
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
    private var expandedSuggestionMiddle: LinearLayout? = null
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
    private var japaneseSourcePopup: PopupWindow? = null
    private var suggestionDeletePopup: PopupWindow? = null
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
    internal val keyboardBackgroundImageLoadedForTesting: Boolean get() = keyboardBackgroundBitmap != null
    internal val keyboardBackgroundBitmapForTesting: Bitmap? get() = keyboardBackgroundBitmap
    internal val photoBackgroundVisibleForTesting: Boolean get() = keyboard.photoBackgroundVisible
    internal val suggestionDeletePopupFocusableForTesting: Boolean?
        get() = suggestionDeletePopup?.isFocusable
    internal val suggestionDeletePopupContentForTesting: View? get() = suggestionDeletePopup?.contentView
    internal fun showLetterShortcutPopupForTesting() {
        val origin = IntArray(2)
        getLocationInWindow(origin)
        showLetterShortcutPopup("h", emptyList(), origin[0] + width / 2, origin[1] + height / 2)
    }

    // ألوان المظهر مخزنة بإعداداتها ووضع الليل: كانت تُحل من جديد
    // عند كل وصول، ومنه مرة لكل خانة اقتراح عند كل حرف.
    private var cachedColorsPrefs: KeyboardPreferences? = null
    private var cachedColorsUiMode: Int = -1
    private var cachedColors: KeyboardColors? = null
    private val colors: KeyboardColors
        get() {
            val uiMode = resources.configuration.uiMode
            val cached = cachedColors
            if (cached != null && cachedColorsPrefs === lastPrefs &&
                cachedColorsUiMode == uiMode
            ) return cached
            return KeyboardThemes.resolve(context, lastPrefs.theme).also {
                cachedColors = it
                cachedColorsPrefs = lastPrefs
                cachedColorsUiMode = uiMode
            }
        }

    private class PrefsValueCache<T>(initial: T) {
        var prefs: KeyboardPreferences? = null
        var uiMode: Int = -1
        var value: T = initial
    }

    private val appearanceCache by lazy {
        PrefsValueCache(KeyboardAppearanceColors.resolve(colors, lastPrefs))
    }
    private fun <T> cachedAppearanceValue(
        cache: PrefsValueCache<T>,
        compute: () -> T,
    ): T {
        val uiMode = resources.configuration.uiMode
        if (cache.prefs === lastPrefs && cache.uiMode == uiMode) return cache.value
        val resolved = compute()
        cache.prefs = lastPrefs
        cache.uiMode = uiMode
        cache.value = resolved
        return resolved
    }

    private val appearanceColors
        get() = cachedAppearanceValue(appearanceCache) {
            KeyboardAppearanceColors.resolve(colors, lastPrefs)
        }
private val accent get() = colors.accent
private val textColor get() = colors.text
private val mutedColor get() = if (isLightColor(textColor)) Color.parseColor("#A6AAB8") else Color.parseColor("#5B6070")
private val panelColor get() = colors.background
    /** خلفية شبكة الإيموجي الممرّرة فقط، مختلفة عن لون اللوحة للأدوات وصف الأقسام. */
    private val emojiGridColor get() = EmojiGridBackground.color(colors)
    /** Root surface: the designed diagonal gradient when the theme has one. */
    private fun panelBackground(): Drawable {
        val end = colors.backgroundEnd ?: return ColorDrawable(panelColor)
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(panelColor, end),
        )
    }
private val keyColor get() = colors.key
private val specialColor get() = colors.special
    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    init {
        orientation = VERTICAL
        background = panelBackground()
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

    /**
     * قائمة زر اللغة المطوّلة: لغات الإعدادات كلها دون المفعّلة،
     * أسماؤها بلغة نظام الهاتف فقط، أربعة في كل صف. وزر اللغة
     * متشبع اللون ما دامت لغة مؤقتة تعمل حتى النقر عليه فيغلقها.
     */
    /**
     * قائمة خطوط الرقم 1 تتبع لغة اللوحة الحالية في كل رسم: كانت
     * تُضبط عند أول ظهور فقط، فتبقى العربية ظاهرة في الإنجليزية
     * بعد تبديل اللغة. الآن العربية 11 واللاتينية 12 بحسب اللغة.
     */
    // قوائم الخيارات مخزنة بمفتاحها: بناؤها من جديد عند كل رسم
    // حرف تخصيصات بلا تغير، والمظهر والقوائم نفسها تماماً.
    private var cachedFontOptionsKey: String? = null
    private var cachedFontOptions: List<Pair<String, String>> = emptyList()
    private var cachedTemporaryOptionsKey: String? = null
    private var cachedTemporaryOptions: List<Pair<String, String>> = emptyList()
    private var cachedSpaceLabelsKey: String? = null
    private var cachedSpaceLabels: Pair<String, String> = "" to ""

    private fun applyNumberFontOptions(prefs: KeyboardPreferences, lang: Lang) {
        if (cachedFontOptionsKey != lang.id) {
            cachedFontOptionsKey = lang.id
            cachedFontOptions = KeyboardFonts.optionsForLanguage(lang.id)
                .map { it.id to if (lang == Lang.AR) it.nameAr else it.nameEn }
        }
        keyboard.fontOptions = cachedFontOptions
        keyboard.currentFontId =
            if (lang == Lang.AR) prefs.arabicFont else prefs.latinFont
    }

    private fun applyTemporaryLanguageState(prefs: KeyboardPreferences, active: Boolean) {
        val systemLanguage = resources.configuration.locales[0]?.language
            ?: Locale.getDefault().language
        val key = systemLanguage + "|" + prefs.availableKeyboardLanguages +
            "|" + prefs.enabledKeyboardLanguages
        if (cachedTemporaryOptionsKey != key) {
            cachedTemporaryOptionsKey = key
            cachedTemporaryOptions = TemporaryLanguagePolicy.options(
                prefs.availableKeyboardLanguages,
                prefs.enabledKeyboardLanguages,
                systemLanguage,
            ).map { it.id to it.label }
        }
        keyboard.temporaryLanguageOptions = cachedTemporaryOptions
        keyboard.temporaryLanguageActive = active
    }

    /** اسما اللغتين التالية والسابقة على المسافة، مخزنين بمفتاحهما. */
    private fun applySpaceNeighborLabels(prefs: KeyboardPreferences, lang: Lang) {
        val key = lang.id + "|" + isArabic + "|" +
            prefs.enabledKeyboardLanguages + "|" + prefs.availableKeyboardLanguages
        if (cachedSpaceLabelsKey != key) {
            cachedSpaceLabelsKey = key
            val nextLanguage = KeyboardLanguagePolicy.nextLanguage(
                lang.id,
                prefs.enabledKeyboardLanguages,
                prefs.availableKeyboardLanguages,
            )
            val previousLanguage = KeyboardLanguagePolicy.previousLanguage(
                lang.id,
                prefs.enabledKeyboardLanguages,
                prefs.availableKeyboardLanguages,
            )
            cachedSpaceLabels =
                (Lang.values().firstOrNull { it.id == nextLanguage }
                    ?.let(::displayLanguageName).orEmpty()) to
                    (Lang.values().firstOrNull { it.id == previousLanguage }
                        ?.let(::displayLanguageName).orEmpty())
        }
        keyboard.nextSpaceLabel = cachedSpaceLabels.first
        keyboard.previousSpaceLabel = cachedSpaceLabels.second
    }

    /** Applies only the state needed to draw the keys; suggestions and panels refresh after the first frame. */
    internal fun showKeyboardImmediately(
        prefs: KeyboardPreferences,
        layout: KeyboardLayout,
        shift: ShiftState,
        enterLabel: String,
        lang: Lang,
        harakatPopupOpen: Boolean = false,
        temporaryLanguageActive: Boolean = false,
    ) {
        lastPrefs = prefs
        quranActiveLanguage = lang
        isArabic = AppLanguageResolver.resolve(
            prefs.appLanguage,
            resources.configuration.locales[0]?.language ?: Locale.getDefault().language,
        ) == "ar"
        keyboardLayout = layout
        shiftState = shift
        enterText = enterLabel
        spaceText = displayLanguageName(lang)
        body.layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        suggestionsNow = emptyList()
        clipboardSuggestionNow = null
        listener.onSuggestionsDisplayed(emptyList())
        suggestions.visibility = GONE
        toolbar.visibility = VISIBLE
        translationBar.visibility = GONE
        translationStatusView.visibility = GONE
        setBackgroundColor(panelColor)
        applyKeyboardBackground(prefs.keyboardBackgroundImagePath)
        keyboard.preferences = prefs
        keyboard.backgroundOptions = settingOptions("theme")
        keyboard.muteSpeech = { voiceApiKeyInputFocused || aiApiKeyInputFocused }
        keyboard.currentBackgroundId = prefs.theme
        keyboard.languageOptions = numberTranslationLanguages()
        keyboard.currentLanguageCode = currentTarget
        applyNumberFontOptions(prefs, lang)
        keyboard.layout = layout
        keyboard.harakatPopupVisible = harakatPopupOpen
        keyboard.shift = shift
        keyboard.enterLabel = enterLabel
        keyboard.spaceLabel = displayLanguageName(lang)
        applySpaceNeighborLabels(prefs, lang)
        keyboard.languageSwitchEnabled = prefs.enabledKeyboardLanguages.size > 1
        keyboard.currentLanguageId = lang.id
        keyboard.oneCornerGlyph = NumberKeyFunctions.fontCornerGlyph(lang.id)
        applyTemporaryLanguageState(prefs, temporaryLanguageActive)
        val baseHeight = dp(prefs.keyHeight * layout.rows.size + prefs.keyGap * (layout.rows.size - 1) + 8)
        body.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, baseHeight)
        renderToolbar()
        showKeyboard()
    }

    internal fun runAfterNextKeyboardDraw(callback: () -> Unit) {
        keyboard.runAfterNextDraw(callback)
    }

    internal fun cancelPendingKeyboardDrawCallback() {
        keyboard.cancelAfterNextDraw()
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
        translationInput.addTextChangedListener { editable ->
            if (!suppressTranslationSelectionEvents) {
                listener.onUiAction(
                    "translation_input_changed",
                    JSONObject()
                        .put("text", editable?.toString().orEmpty())
                        .put("selectionStart", translationInput.selectionStart)
                        .put("selectionEnd", translationInput.selectionEnd)
                        .toString(),
                )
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
        voiceGeminiApiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList(),
        voiceCloudflareApiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList(),
        voiceDeepgramApiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList(),
        voiceTranscriptionStatus: String = "",
        clipboardSuggestion: String? = null,
        chineseSuggestionsHasMore: Boolean = false,
        hasActiveInputText: Boolean = false,
        clipboardReturnPanel: String? = null,
        clipboardUndoPending: Boolean = false,
        clipboardUndoRemainingMillis: Long = 0L,
        clipboardHasMore: Boolean = false,
        clipboardHistoryLoading: Boolean = false,
        temporaryLanguageActive: Boolean = false,
    ) {
        lastPrefs = prefs
        quranActiveLanguage = lang
        isArabic = AppLanguageResolver.resolve(
            prefs.appLanguage,
            resources.configuration.locales[0]?.language ?: Locale.getDefault().language,
        ) == "ar"
        if (!prefs.sevenSuggestions && lang != Lang.ZH) expandedSuggestionMode = false
        keyboardLayout = layout
        calculatorTextDirection = CalculatorTextDirection.fromKeyboardLanguage(lang)
        shiftState = shift
        enterText = enterLabel
        spaceText = displayLanguageName(lang)
        suggestionsNow = suggested
        clipboardSuggestionNow = clipboardSuggestion
        lastClipRows = clipItems
        this.clipboardReturnPanel = clipboardReturnPanel
        this.clipboardUndoPending = clipboardUndoPending
        this.clipboardUndoRemainingMillis = clipboardUndoRemainingMillis.coerceAtLeast(0L)
        this.clipboardHasMore = clipboardHasMore
        this.clipboardHistoryLoading = clipboardHistoryLoading
        lastRecents = recentItems
        quranHistory = quranHistoryItems.take(QuranSearch.HISTORY_LIMIT)
        translationDraft = draft
        translationSelectionStart = selectionStart.coerceIn(0, draft.length)
        translationSelectionEnd = selectionEnd.coerceIn(0, draft.length)
        translationStatus = translateStatus
        this.chineseSuggestionsHasMore = chineseSuggestionsHasMore
        this.hasActiveInputText = hasActiveInputText
        if (lang == Lang.ZH) {
            expandedSuggestionMode = hasActiveInputText && suggested.size > 4 && selectedPanel == null
        }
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
        voiceGeminiKeys = voiceGeminiApiKeys
        voiceCloudflareKeys = voiceCloudflareApiKeys
        voiceDeepgramKeys = voiceDeepgramApiKeys
        voiceSettingsStatus = voiceTranscriptionStatus
        voiceSettingsPopup?.update(
            voiceProvider,
            voiceGroqKeys,
            voiceSettingsStatus,
            geminiKeys = voiceGeminiKeys,
            cloudflareKeys = voiceCloudflareKeys,
            deepgramKeys = voiceDeepgramKeys,
        )
        aiApiKeySettingsPopup?.update(aiGeminiApiKeySummaries, aiGroqApiKeySummaries, aiApiKeyStatus, aiAnswerProvider)
        micListening = listening
        dictationTarget = listeningTarget
        if (!heightMode) heightPreview = prefs.keyHeight
        // لا قراءة إعدادات عند كل حرف: هدف الترجمة يُقرأ عند فتح
        // لوحته أو أول رسم فقط، ويُحفظ في currentTarget بعدها.
        if (selectedPanel == "translate" || !translateTargetLoaded) {
            translateTargetLoaded = true
            currentTarget = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
                .getString("translate_target", currentTarget) ?: currentTarget
        }
        body.layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        applyKeyboardBackground(prefs.keyboardBackgroundImagePath)
        keyboard.preferences = if (heightMode) prefs.copy(keyHeight = heightPreview) else prefs
        keyboard.layout = layout
        keyboard.harakatPopupVisible = harakatPopupOpen
        keyboard.shift = shift
        keyboard.enterLabel = enterLabel
        keyboard.spaceLabel = displayLanguageName(lang)
        applySpaceNeighborLabels(prefs, lang)
        keyboard.languageSwitchEnabled = prefs.enabledKeyboardLanguages.size > 1
        keyboard.currentLanguageId = lang.id
        keyboard.oneCornerGlyph = NumberKeyFunctions.fontCornerGlyph(lang.id)
        applyTemporaryLanguageState(prefs, temporaryLanguageActive)
        applyNumberFontOptions(prefs, lang)
        updateTranslationBar()
        renderToolbar()
        renderSuggestions()
        renderBody()
        if (selectedPanel == "translation_keys" && !translationKeyEntryMode) renderTranslationKeysPage()
        repositionShortcutEditorPopup()
    }

    /**
     * تحديث شريط الاقتراحات وحده دون إعادة رسم شريط الأدوات أو
     * جسم اللوحة أو الخلفية: يُستعمل عندما تصل نتائج الاقتراحات
     * العربية من الخلفية بعد كتابة الحرف.
     */
    fun updateSuggestionsOnly(
        candidates: List<String>,
        hasActiveInputText: Boolean,
        expanded: Boolean,
    ) {
        if (suggestionsNow == candidates && this.hasActiveInputText == hasActiveInputText) {
            setExpandedSuggestionMode(active = expanded)
            return
        }
        suggestionsNow = candidates
        this.hasActiveInputText = hasActiveInputText
        renderSuggestions()
        setExpandedSuggestionMode(active = expanded)
    }

    private fun applyKeyboardBackground(path: String) {
        val normalizedPath = path.trim()
        if (normalizedPath == keyboardBackgroundImagePath) {
            applyKeyboardBackgroundSurface()
            return
        }

        keyboardBackgroundImagePath = normalizedPath
        keyboardBackgroundGeneration++
        keyboardBackgroundBitmap?.recycle()
        keyboardBackgroundBitmap = null
        appliedWallpaperVisible = null
        appliedWallpaperPanelColor = null
        appliedWallpaperPanelEnd = null
        appliedWallpaperPanelEndSet = false
        appliedWallpaperAllSurfaces = null
        appliedSuggestionBackground = null
        appliedToolbarBackground = null
        applyKeyboardBackgroundSurface()
        if (normalizedPath.isBlank()) return

        val requestGeneration = keyboardBackgroundGeneration
        Thread({
            val bitmap = KeyboardBackgroundImageStore.decodeForDisplay(normalizedPath)
            post {
                if (requestGeneration != keyboardBackgroundGeneration || normalizedPath != keyboardBackgroundImagePath) {
                    bitmap?.recycle()
                    return@post
                }
                keyboardBackgroundBitmap = bitmap
                appliedWallpaperVisible = null
                appliedWallpaperPanelColor = null
                appliedWallpaperAllSurfaces = null
                appliedSuggestionBackground = null
                appliedToolbarBackground = null
                applyKeyboardBackgroundSurface()
            }
        }, "yaman-keyboard-background").apply {
            isDaemon = true
            priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
        }.start()
    }

    /** التصميم ذو الرسوم ظاهر: لا صورة ولا لون خلفية اختاره المستخدم فوقه. */
    private fun designArtVisible(): Boolean = KeyboardDesignArt.byId(lastPrefs.theme) != null &&
        keyboardBackgroundBitmap == null && lastPrefs.keyboardBackgroundColor == null

    private fun suggestionRowSurfaceColor(): Int =
        if (designArtVisible() && lastPrefs.suggestionBackgroundColor == null) Color.TRANSPARENT
        else if (lastPrefs.keyboardBackgroundImageAllSurfaces && keyboardBackgroundBitmap != null) {
            KeyboardAppearancePreferences.overImage(
                appearanceColors.suggestionBackground,
                112,
            )
        } else if (lastPrefs.keyboardBackgroundImageAllSurfaces && keyboardBackgroundBitmap == null) {
            lastPrefs.keyboardBackgroundColor ?: appearanceColors.suggestionBackground
        } else appearanceColors.suggestionBackground

    private fun toolbarSurfaceColor(): Int =
        if (designArtVisible() && lastPrefs.toolbarBackgroundColor == null) Color.TRANSPARENT
        else if (lastPrefs.keyboardBackgroundImageAllSurfaces && keyboardBackgroundBitmap != null) {
            KeyboardAppearancePreferences.overImage(
                appearanceColors.toolbarBackground,
                112,
            )
        } else if (lastPrefs.keyboardBackgroundImageAllSurfaces && keyboardBackgroundBitmap == null) {
            lastPrefs.keyboardBackgroundColor ?: appearanceColors.toolbarBackground
        } else appearanceColors.toolbarBackground

    private fun applyKeyboardBackgroundSurface() {
        val currentPanelColor = panelColor
        val image = keyboardBackgroundBitmap
        val imageVisible = image != null
        val keyboardBackgroundColor = lastPrefs.keyboardBackgroundColor.takeIf { image == null }
        val suggestionSurface = suggestionRowSurfaceColor()
        val toolbarSurface = toolbarSurfaceColor()
        val allSurfaces = lastPrefs.keyboardBackgroundImageAllSurfaces
        if (appliedWallpaperVisible == imageVisible && appliedWallpaperPanelColor == currentPanelColor &&
            appliedWallpaperPanelEndSet && appliedWallpaperPanelEnd == colors.backgroundEnd &&
            appliedWallpaperAllSurfaces == allSurfaces && appliedSuggestionBackground == suggestionSurface &&
            appliedToolbarBackground == toolbarSurface && appliedKeyboardBackgroundColor == keyboardBackgroundColor &&
            appliedBackgroundTheme == lastPrefs.theme
        ) return
        appliedBackgroundTheme = lastPrefs.theme

        appliedWallpaperVisible = imageVisible
        appliedWallpaperPanelColor = currentPanelColor
        appliedWallpaperPanelEnd = colors.backgroundEnd
        appliedWallpaperPanelEndSet = true
        appliedWallpaperAllSurfaces = allSurfaces
        appliedSuggestionBackground = suggestionSurface
        appliedToolbarBackground = toolbarSurface
        appliedKeyboardBackgroundColor = keyboardBackgroundColor
        keyboard.backgroundImage = image
        keyboard.backgroundColor = keyboardBackgroundColor
        suggestions.setBackgroundColor(suggestionSurface)
        toolbar.setBackgroundColor(toolbarSurface)
        expandedSuggestionMiddle?.setBackgroundColor(suggestionSurface)
        translationBar.setBackgroundColor(
            when {
                imageVisible && allSurfaces -> withAlpha(currentPanelColor, 32)
                imageVisible -> withAlpha(currentPanelColor, 204)
                keyboardBackgroundColor != null && allSurfaces -> keyboardBackgroundColor
                else -> Color.TRANSPARENT
            },
        )
        val panelSurface = keyboardAreaPanelBackgroundColor()
        settingsScrollView?.setBackgroundColor(panelSurface)
        settingsPanelContent?.setBackgroundColor(panelSurface)
        googleSearchBody?.setBackgroundColor(panelSurface)
        googleClipboardBody?.setBackgroundColor(panelSurface)
        aiAssistantBody?.setBackgroundColor(panelSurface)

        val designBackdrop = if (designArtVisible()) KeyboardDesignArt.backdrop(context, lastPrefs.theme) else null
        if (designBackdrop != null) {
            background = designBackdrop
        } else if (image != null && allSurfaces) {
            val photo = KeyboardWallpaperDrawable(image)
            background = LayerDrawable(
                arrayOf(photo, ColorDrawable(withAlpha(currentPanelColor, 20))),
            )
        } else if (keyboardBackgroundColor != null && allSurfaces) {
            setBackgroundColor(keyboardBackgroundColor)
        } else {
            background = panelBackground()
        }
    }

    private fun keyboardAreaPanelBackgroundColor(): Int =
        when {
            keyboardBackgroundBitmap != null && lastPrefs.keyboardBackgroundImageAllSurfaces -> withAlpha(panelColor, 24)
            keyboardBackgroundBitmap == null && lastPrefs.keyboardBackgroundColor != null &&
                lastPrefs.keyboardBackgroundImageAllSurfaces -> lastPrefs.keyboardBackgroundColor!!
            else -> panelColor
        }

    /** يفتح نفس إعدادات اللوحة شاشة كاملة داخل التطبيق، دون نسخ منطقها. */
    fun openFullScreenSettings() {
        fullScreenSettingsMode = true
        selectedPanel = "set"
        settingsSubpanel = null
        settingsParentSubpanel = null
        heightMode = false
        toolbar.visibility = GONE
        suggestions.visibility = GONE
        translationBar.visibility = GONE
        translationStatusView.visibility = GONE
    }

    /**
     * في شاشة الإعدادات الكاملة داخل التطبيق، حقل إدخال المفتاح
     * تكتب فيه لوحة يمان الفعلية عبر خدمة الإدخال، لا معاينة
     * داخل الشاشة، فلا لوحتين أبداً. داخل خدمة اللوحة نفسها لا
     * حاجة لهذا لأن اللوحة الظاهرة هي الفعلية أصلاً.
     */
    private fun showRealKeyboardFor(input: EditText?) {
        if (!fullScreenSettingsMode || input == null) return
        input.showSoftInputOnFocus = true
        input.post {
            input.requestFocus()
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    /** الرجوع في الشاشة الكاملة: صفحة فرعية ثم جذر الإعدادات، وfalse تعني الخروج. */
    fun handleFullScreenSettingsBack(): Boolean {
        if (!fullScreenSettingsMode) return false
        return when (FullScreenSettingsPolicy.back(false, selectedPanel, settingsSubpanel, heightMode)) {
            FullScreenSettingsPolicy.Back.SETTINGS_PAGE -> {
                if (heightMode) {
                    heightMode = false
                    selectedPanel = "set"
                } else if (settingsSubpanel in setOf("appearance_color_palette", "appearance_background_palette")) {
                    settingsSubpanel = appearancePaletteReturnSubpanel ?: "appearance"
                    settingsParentSubpanel = null
                    appearancePaletteControl = null
                    appearancePaletteSelectedColor = null
                    appearancePaletteReturnSubpanel = null
                } else {
                    settingsSubpanel = settingsParentSubpanel
                    settingsParentSubpanel = null
                }
                renderBody()
                true
            }
            FullScreenSettingsPolicy.Back.SETTINGS_ROOT -> {
                selectedPanel = "set"
                settingsSubpanel = null
                settingsParentSubpanel = null
                renderBody()
                true
            }
            else -> false
        }
    }

    fun setPanel(panel: String?) {
        if (panel == selectedPanel) return
        if (panel != "clip") dismissClipboardDeleteConfirmation()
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
        if (panel != "emo") emojiOrderEditing = false
        emojiEditPopup?.dismiss()
        emojiEditPopup = null
        if (panel != "clip") {
            clipboardSearchActive = false
            clipboardSearchFocused = false
            clipboardSearchQuery = ""
            val previousClipboardRebuildState = rebuildingClipboardPanel
            rebuildingClipboardPanel = true
            try {
                clipboardSearchInput?.isCursorVisible = false
                clipboardSearchInput?.clearFocus()
            } finally {
                rebuildingClipboardPanel = previousClipboardRebuildState
            }
            clipboardSearchInput = null
            clipboardHeaderView = null
            clipboardDeleteAllButton = null
            clipboardPanelColumn = null
            clipboardFloatingKeyboardButton = null
        } else if (selectedPanel != "clip") {
            clipboardSearchActive = false
            clipboardSearchFocused = false
            clipboardSearchQuery = ""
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
            clearAppearancePaletteDoneButton()
            settingsSubpanel = null
            settingsParentSubpanel = null
            appearancePaletteControl = null
            appearancePaletteSelectedColor = null
            appearancePaletteReturnSubpanel = null
        }
        updateTranslationBar()
        renderToolbar()
        renderSuggestions()
        renderBody()
        repositionShortcutEditorPopup()
    }

    internal fun setGoogleSearchMode(active: Boolean, assistant: SmartAssistant? = null) {
        val nextAssistant = assistant.takeIf { active }
        if (googleSearchMode == active && searchAssistant == nextAssistant) return
        if (searchAssistant != nextAssistant) {
            // لكل من البحث والمساعد لوحته؛ لا تُعاد صفحة أحدهما للآخر.
            googleSearchPanel?.destroy()
            (googleSearchPanel?.parent as? ViewGroup)?.removeView(googleSearchPanel)
            googleSearchPanel = null
        }
        searchAssistant = nextAssistant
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
    fun deleteAiPromptBackward(): String? = aiAssistantPanel?.deleteBackward()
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
                showRealKeyboardFor(aiApiKeySettingsPopup?.keyInputForTesting)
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
        popup.update(
            voiceProvider,
            voiceGroqKeys,
            voiceSettingsStatus,
            geminiKeys = voiceGeminiKeys,
            cloudflareKeys = voiceCloudflareKeys,
            deepgramKeys = voiceDeepgramKeys,
        )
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
            showRealKeyboardFor(voiceSettingsPopup?.keyInputForTesting)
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
        geminiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList(),
        cloudflareKeys: List<VoiceTranscriptionApiKeySummary> = emptyList(),
        deepgramKeys: List<VoiceTranscriptionApiKeySummary> = emptyList(),
    ) {
        voiceProvider = provider
        voiceGroqKeys = groqKeys
        voiceGeminiKeys = geminiKeys
        voiceCloudflareKeys = cloudflareKeys
        voiceDeepgramKeys = deepgramKeys
        voiceSettingsStatus = status
        voiceSettingsPopup?.update(
            provider,
            groqKeys,
            status,
            geminiKeys = geminiKeys,
            cloudflareKeys = cloudflareKeys,
            deepgramKeys = deepgramKeys,
        )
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
    fun deleteFocusedInputBeforeCursor(onDeletedText: (String?) -> Unit = {}): Boolean {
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
        val deletedText = editable.substring(0, deleteEnd).takeIf { it.isNotEmpty() }
        if (deleteEnd > 0) editable.delete(0, deleteEnd)
        onDeletedText(deletedText)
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

    fun clipboardSearchTextBeforeCursor(): String? {
        val input = clipboardSearchInput ?: return null
        val text = input.text.toString()
        val cursor = input.selectionStart.coerceIn(0, text.length)
        return text.substring(0, cursor)
    }

    fun applyClipboardSearchSuggestion(suggestion: String) {
        val input = clipboardSearchInput ?: return
        // متطلب ثابت من المستخدم: مسافة بعد كل كلمة مختارة. لا تحذفها.
        input.setText("$suggestion ")
        input.setSelection(input.text.length)
        input.requestFocus()
        clipboardSearchFocused = true
    }

    fun updateClipboardSearchSuggestions(suggestions: List<String>) {
        if (selectedPanel != "clip" || !clipboardSearchActive) return
        suggestionsNow = suggestions
        renderSuggestions()
    }

    fun replaceClipboardSearchPinyinTone(base: String, tone: String): Boolean {
        val input = clipboardSearchInput ?: return false
        val editable = input.text
        val start = input.selectionStart.coerceIn(0, editable.length)
        val end = input.selectionEnd.coerceIn(0, editable.length)
        val replaceStart = if (start == end && start >= base.length &&
            editable.substring(start - base.length, start).equals(base, ignoreCase = true)
        ) start - base.length else minOf(start, end)
        editable.replace(replaceStart, maxOf(end, start), tone)
        return true
    }

    fun googleSearchTextBeforeCursor(): String? = googleSearchPanel?.textBeforeCursor()
    fun googleSearchUndoCursorText(): Pair<String, String>? = googleSearchPanel?.undoCursorText()
    fun googleSearchDraftForUndo(): String = googleSearchPanel?.queryTextForTesting.orEmpty()

    fun replaceGoogleSearchPinyinTone(tone: String): Boolean = googleSearchPanel?.replacePinyinToneAtCursor(tone) == true

    fun deleteGoogleSearchBackward(): String? = googleSearchPanel?.deleteBackward()

    fun setGoogleSearchQuery(query: String) {
        ensureGoogleSearchPanel().setQuery(query)
    }

    fun applyGoogleSearchSuggestion(suggestion: String) {
        googleSearchPanel?.replaceCurrentWordWithSuggestion(suggestion)
    }

    fun submitGoogleSearch() {
        ensureGoogleSearchPanel().submitSearch()
    }

    fun clearCalculatorInput() {
        calculatorExpression = ""
        calculatorShowSteps = false
    }

    fun setExpandedSuggestionMode(active: Boolean) {
        val next = active && (lastPrefs.sevenSuggestions || keyboardLayout.id == Lang.ZH.id)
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

    // Space bar shows the current language name; for Arabic it always reads
    // «العربية» and nothing else, whatever the app language is.
    private fun displayLanguageName(language: Lang): String =
        if (language == Lang.AR) "العربية" else language.displayNameFor(if (isArabic) "ar" else "en")

    private fun updateTranslationBar() {
        // شريط الترجمة مخفي ولا لوحة ترجمة: لا عمل عند كل حرف.
        if (translationBar.visibility != View.VISIBLE &&
            selectedPanel != "translate" && clipboardReturnPanel != "translate"
        ) return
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
        translationClearButton.setTextColor(lastPrefs.toolGlyphColor ?: if (translationDraft.isEmpty()) mutedColor else textColor)
        translationClearButton.contentDescription = label("مسح نص الترجمة", "Clear translation text")
        targetButton.text = targetChip(currentTarget) + if (targetPickerOpen) " ▴" else " ▾"
        translationStatusView.text = translationStatus
        translationStatusView.setTextColor(mutedColor)
        translationStatusView.gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
        translationMicButton.background = rounded(if (micListening && dictationTarget == "translation") Color.parseColor("#E5484D") else accent, 8)
        translationMicIcon.imageTintList = ColorStateList.valueOf(lastPrefs.toolGlyphColor ?: Color.WHITE)
    }

    private fun renderToolbar() {
        val expandedSuggestionsVisible = !googleSearchMode && isExpandedSuggestionToolbarVisible()
        val signature = KeyboardToolbarRenderSignature(
            selectedPanel = selectedPanel,
            googleSearchMode = googleSearchMode,
            toolbarOrder = lastPrefs.toolbarOrder,
            appLanguage = AppLanguageResolver.resolve(
                lastPrefs.appLanguage,
                resources.configuration.locales[0]?.language ?: Locale.getDefault().language,
            ),
            isArabic = isArabic,
            theme = "${lastPrefs.theme}:${appearanceColors.toolGlyph}:${appearanceColors.suggestionBackground}:${lastPrefs.keyboardBackgroundImageAllSurfaces}:${keyboardBackgroundBitmap != null}",
            micListening = micListening && !isSystemVoiceHoldMode(),
            keyboardLayoutId = keyboardLayout.id,
            expandedSuggestionsVisible = expandedSuggestionsVisible,
            chineseSuggestionsHasMore = chineseSuggestionsHasMore,
            systemVoiceButtonMode = lastPrefs.systemVoiceButtonMode,
            voiceProvider = voiceProvider,
            searchAssistant = searchAssistant?.id,
        )
        if (!toolbarRenderCache.shouldRender(signature)) {
            if (expandedSuggestionsVisible) updateExpandedSuggestionViews()
            return
        }
        expandedSuggestionViews = emptyList()
        expandedSuggestionMiddle = null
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
            "assistant" to com.yaman.keyboard.R.drawable.ic_tool_assistant,
            "google" to com.yaman.keyboard.R.drawable.ic_tool_google_search,
            "tr" to com.yaman.keyboard.R.drawable.ic_tool_translate,
            "mic" to com.yaman.keyboard.R.drawable.ic_tool_microphone,
        )
        val names = mapOf(
            "set" to label("الإعدادات", "Settings"),
            "quran" to label("المصحف الشريف", "Qur'an"),
            "clip" to label("الحافظة", "Clipboard"),
            "emo" to label("الرموز التعبيرية", "Emoji"),
            "assistant" to label("المساعد الذكي", "Smart assistant"),
            "google" to label("بحث", "Search"),
            "tr" to label("الترجمة", "Translate"),
            "mic" to label("الإملاء الصوتي", "Voice typing"),
        )
        lastPrefs.toolbarOrder.filterNot { it == "ai" }.forEach { id ->
            val selected = when (id) {
                "google" -> selectedPanel == "google" && searchAssistant == null
                "assistant" -> selectedPanel == "google" && searchAssistant != null
                "tr" -> selectedPanel == "tr" || selectedPanel == "translate"
                else -> selectedPanel == id
            }
            val recording = id == "mic" && micListening
            val frame = FrameLayout(context).apply {
                tag = id
                contentDescription = if (id == "mic" && isSystemVoiceHoldMode()) {
                    label("اضغط باستمرار للإملاء الصوتي", "Press and hold for voice typing")
                } else names[id]
                isClickable = true
                isFocusable = true
                if (id == "mic") isSoundEffectsEnabled = false
                setOnClickListener {
                    if (id == "set" && selectedPanel != "set") settingsSubpanel = null
                    if (id != "mic" || !isSystemVoiceHoldMode() || micListening) {
                        listener.onUiAction("tool", id)
                    }
                }
                if (selected) background = rounded(accent, 12)
                else setBackgroundColor(Color.TRANSPARENT)
            }
            val icon: View = ImageView(context).apply {
                setImageResource(icons[id] ?: com.yaman.keyboard.R.drawable.ic_tool_settings)
                val tint = lastPrefs.toolGlyphColor ?: if (selected || recording) Color.WHITE else textColor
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
            if (id == "mic" && isSystemVoiceHoldMode()) {
                installSystemVoiceButtonHold(frame)
            } else if (id == "emo") {
                frame.setOnLongClickListener {
                    showEmojiEditPopup(frame)
                    true
                }
            } else {
                frame.setOnLongClickListener {
                    if (Build.VERSION.SDK_INT < 24) return@setOnLongClickListener false
                    val payload = ClipData.newPlainText("yaman-tool", id)
                    frame.startDragAndDrop(payload, DragShadowBuilder(frame), id, 0)
                }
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
            sevenSuggestions = (lastPrefs.sevenSuggestions || keyboardLayout.id == Lang.ZH.id) && expandedSuggestionMode,
            hasInputText = suggestionsNow.isNotEmpty(),
            candidateCount = if (keyboardLayout.id == Lang.ZH.id) suggestionsNow.count(String::isNotBlank) else suggestionsNow.size,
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
            splitSuggestionRows(suggestionsNow, preserveEmptySlots = keyboardLayout.id == Lang.ZH.id).expanded,
            rightToLeft = keyboardLayout.id == "ar",
        )
    }

    private fun bindExpandedSuggestionView(view: TextView, word: String) {
        val bindState = ExpandedBindState(
            word = word,
            layoutId = keyboardLayout.id,
            prefs = lastPrefs,
            uiMode = resources.configuration.uiMode,
            width = view.width,
        )
        if ((view.tag as? ExpandedBindState)?.matches(bindState) == true) return
        view.tag = bindState
        val isProfanityReminder = word == SharedSuggestionPolicy.REMINDER_PHRASE
        view.text = word
        view.typeface = KeyboardFonts.typefaceForText(context, word, keyboardLayout.id, lastPrefs)
        view.textSize = if (isProfanityReminder) 12f else suggestionTextSize(
            suggestionBaseSize(keyboardLayout.id == "ar"), word, slots = 3,
        )
        view.gravity = Gravity.CENTER
        view.setTextColor(appearanceColors.suggestionText)
        view.isClickable = word.isNotEmpty() && !isProfanityReminder
        view.isFocusable = word.isNotEmpty() && !isProfanityReminder
        view.maxLines = 1
        view.includeFontPadding = !isProfanityReminder && !EmojiSuggestionBounds.isEmojiOnly(word)
        view.ellipsize = if (isProfanityReminder) null else android.text.TextUtils.TruncateAt.END
        view.contentDescription = if (isProfanityReminder) SharedSuggestionPolicy.REMINDER_PHRASE else null
        view.textScaleX = 1f
        // القياس مباشرة متى عُرف عرض الخلية، فلا يُجدول عمل إضافي بعد
        // كل تحديث اقتراحات؛ التأجيل لأول إنشاء فقط قبل معرفة العرض.
        fun fitExpandedSuggestion() {
            if (isProfanityReminder) {
                val available = view.width - view.paddingLeft - view.paddingRight
                val measured = view.paint.measureText(SharedSuggestionPolicy.REMINDER_PHRASE)
                if (available > 0 && measured > available) view.textScaleX = available / measured
            } else if (word.isNotEmpty() && view.text?.toString() == word) {
                // ضمان أخير بالقياس الفعلي: إن بقيت الكلمة أوسع من خليتها صغّرت حتى تظهر كاملة.
                val available = view.width - view.paddingLeft - view.paddingRight - dp(2)
                val measured = view.paint.measureText(word)
                if (available > 0 && measured > available) {
                    view.textSize = (view.textSize / resources.displayMetrics.scaledDensity *
                        available / measured).coerceAtLeast(7f)
                }
            }
        }
        if (view.width > 0) fitExpandedSuggestion() else view.post { fitExpandedSuggestion() }
        if (word.isEmpty()) {
            view.setOnClickListener(null); view.setOnLongClickListener(null)
            view.isClickable = false; view.isLongClickable = false; view.isFocusable = false
        } else view.setOnClickListener {
            if (word.isNotEmpty() && !isProfanityReminder && !acceptShortcutEditorSuggestion(word)) {
                listener.onUiAction(suggestionActionForRow(isTopRow = false), word)
            }
        }
        if (word.isNotEmpty()) view.setOnLongClickListener {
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
            imageTintList = ColorStateList.valueOf(lastPrefs.toolGlyphColor ?: Color.WHITE)
            contentDescription = null
        }
        toggle.addView(toggleIcon, FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER))
        toolbar.addView(toggle, LayoutParams(dp(46), dp(46)).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })

        val middleSuggestions = expandedSuggestionMiddleWords()
        val middle = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = if (keyboardLayout.id == "ar") View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            clipChildren = true; clipToPadding = true
            setBackgroundColor(suggestionRowSurfaceColor())
        }
        expandedSuggestionMiddle = middle
        val textViews = mutableListOf<TextView>()
        repeat(3) { index ->
            if (index > 0) {
                middle.addView(View(context).apply { setBackgroundColor(withAlpha(textColor, 48)) }, LayoutParams(dp(1), dp(18)))
            }
            val suggestion = TextView(context)
            bindExpandedSuggestionView(suggestion, middleSuggestions.getOrNull(index).orEmpty())
            textViews += suggestion
            middle.addView(suggestion, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
        expandedSuggestionViews = textViews
        toolbar.addView(middle, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(1), 0, dp(1), 0) })

        val more = TextView(context).apply {
            text = "→"
            textSize = 22f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(lastPrefs.toolGlyphColor ?: Color.WHITE)
            includeFontPadding = false
            contentDescription = label("اقتراحات صينية إضافية", "More Chinese suggestions")
            isClickable = true
            isFocusable = true
            background = oval(accent)
            visibility = if (keyboardLayout.id == Lang.ZH.id && chineseSuggestionsHasMore) View.VISIBLE else View.GONE
            setOnClickListener { listener.onUiAction("expand_chinese_suggestions") }
        }
        expandedSuggestionMoreArrow = more
        toolbar.addView(more, LayoutParams(dp(36), dp(36)).apply { setMargins(dp(1), dp(7), dp(1), dp(7)) })

        val mic = FrameLayout(context).apply {
            contentDescription = if (isSystemVoiceHoldMode()) {
                label("اضغط باستمرار للإملاء الصوتي", "Press and hold for voice typing")
            } else label("الإملاء الصوتي", "Voice typing")
            isClickable = true
            isFocusable = true
            isSoundEffectsEnabled = false
            background = oval(if (micListening) Color.parseColor("#E5484D") else withAlpha(accent, 76))
            setOnClickListener {
                if (!isSystemVoiceHoldMode() || micListening) listener.onUiAction("tool", "mic")
            }
        }
        val micIcon = ImageView(context).apply {
            setImageResource(com.yaman.keyboard.R.drawable.ic_tool_microphone)
            imageTintList = ColorStateList.valueOf(lastPrefs.toolGlyphColor ?: Color.WHITE)
            contentDescription = null
        }
        mic.addView(micIcon, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        if (isSystemVoiceHoldMode()) installSystemVoiceButtonHold(mic)
        toolbar.addView(mic, LayoutParams(dp(46), dp(46)).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
    }

    private fun isSystemVoiceHoldMode(): Boolean =
        SystemVoiceButtonSettingsPolicy.isVisible(voiceProvider) &&
            lastPrefs.systemVoiceButtonMode == SystemVoiceButtonMode.HOLD_TO_TALK

    private fun installSystemVoiceButtonHold(view: View) {
        var startTask: Runnable? = null
        val gesture = SystemVoiceButtonHoldGesture()
        view.setOnTouchListener { touchedView, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    gesture.onDown()
                    touchedView.isPressed = true
                    val task = Runnable {
                        if (touchedView.isPressed && touchedView.isAttachedToWindow && gesture.onLongPress()) {
                            touchedView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            touchedView.background = oval(Color.parseColor("#E5484D"))
                            listener.onUiAction("system_voice_button_hold_start")
                        }
                    }
                    startTask = task
                    touchedView.postDelayed(task, ViewConfiguration.getLongPressTimeout().toLong())
                    true
                }
                MotionEvent.ACTION_UP -> {
                    startTask?.let(touchedView::removeCallbacks)
                    startTask = null
                    touchedView.isPressed = false
                    if (gesture.onRelease() == SystemVoiceHoldGestureAction.RELEASE) {
                        listener.onUiAction("system_voice_button_hold_end")
                    }
                    touchedView.background = oval(withAlpha(accent, 76))
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    startTask?.let(touchedView::removeCallbacks)
                    startTask = null
                    touchedView.isPressed = false
                    if (gesture.onCancel() == SystemVoiceHoldGestureAction.CANCEL) {
                        listener.onUiAction("system_voice_button_hold_cancel")
                    }
                    touchedView.background = oval(withAlpha(accent, 76))
                    true
                }
                else -> true
            }
        }
    }

    // حالة ربط خانة اقتراح: إن لم تتغير الكلمة ولا وضعها ولا
    // الإعدادات ولا عرض الخلية، لا إعادة ضبط نص وخط ولون ومستمعات
    // وخلفية عند كل حرف، فالمظهر والنقر نفسهما تماماً.
    private class SuggestionBindState(
        val word: String,
        val count: Int,
        val arabic: Boolean,
        val clipboard: Boolean,
        val highlighted: Boolean,
        val clipboardSearch: Boolean,
        val google: Boolean,
        val ai: Boolean,
        val translationActive: Boolean,
        val layoutId: String,
        val prefs: KeyboardPreferences,
        val uiMode: Int,
        val width: Int,
        val arabicUi: Boolean,
        val clipboardText: String?,
    ) {
        fun matches(other: SuggestionBindState): Boolean =
            word == other.word && count == other.count && arabic == other.arabic &&
                clipboard == other.clipboard && highlighted == other.highlighted &&
                clipboardSearch == other.clipboardSearch && google == other.google &&
                ai == other.ai && translationActive == other.translationActive &&
                layoutId == other.layoutId && prefs === other.prefs &&
                uiMode == other.uiMode && width == other.width &&
                arabicUi == other.arabicUi && clipboardText == other.clipboardText
    }

    private class ExpandedBindState(
        val word: String,
        val layoutId: String,
        val prefs: KeyboardPreferences,
        val uiMode: Int,
        val width: Int,
    ) {
        fun matches(other: ExpandedBindState): Boolean =
            word == other.word && layoutId == other.layoutId &&
                prefs === other.prefs && uiMode == other.uiMode && width == other.width
    }

    private var lastSuggestionRowColor: Int? = null

    private fun renderSuggestions() {
        // أي تغيّر في الكلمة أو نقر يغلق قائمة الاقتراح فوراً فلا تعلّق فوق الأزرار.
        suggestionDeletePopup?.dismiss(); suggestionDeletePopup = null
        val aiMode = !googleSearchMode && selectedPanel == "ai"
        val clipboardSearchMode = selectedPanel == "clip" && clipboardSearchActive
        val translationClipboardOverlay = selectedPanel == "clip" && clipboardReturnPanel == "translate"
        val profanityReminderActive = suggestionsNow.firstOrNull() == SharedSuggestionPolicy.REMINDER_PHRASE
        val showClipboardSuggestion = !profanityReminderActive && !googleSearchMode && !aiMode &&
            selectedPanel == null && keyboardLayout.id != Lang.ZH.id && !clipboardSuggestionNow.isNullOrBlank()
        val hasSearchSuggestions = suggestionsNow.any { it.isNotBlank() }
        suggestions.visibility = if (clipboardSearchMode) View.VISIBLE else if (googleSearchMode) {
            if (hasSearchSuggestions) View.VISIBLE else View.GONE
        } else if (profanityReminderActive) View.GONE else if (aiMode) View.VISIBLE else if ((suggestionsNow.isEmpty() && !showClipboardSuggestion) || (keyboardLayout.id !in SUGGESTION_LAYOUT_IDS && !showClipboardSuggestion) ||
            (selectedPanel != null && selectedPanel != "translate" && !translationClipboardOverlay)
        ) View.GONE else View.VISIBLE
        if (suggestions.visibility == View.GONE) {
            val expandedDisplayed = if (!googleSearchMode && !aiMode && isExpandedSuggestionToolbarVisible()) {
                splitSuggestionRows(suggestionsNow, preserveEmptySlots = keyboardLayout.id == Lang.ZH.id).expanded
            } else emptyList()
            listener.onSuggestionsDisplayed(expandedDisplayed)
            return
        }
        val arabicSuggestions = keyboardLayout.id == "ar"
        val translationSuggestionsActive = !googleSearchMode &&
            ((selectedPanel == "translate" && translationFieldFocused) || translationClipboardOverlay)
        val suggestionCount = when {
            clipboardSearchMode -> ClipboardSearchPolicy.SUGGESTION_LIMIT
            googleSearchMode -> minOf(GoogleSearchSuggestionsPolicy.TOP_ROW_COUNT, suggestionsNow.count { it.isNotBlank() })
            aiMode -> 4
            translationSuggestionsActive || lastPrefs.sevenSuggestions || !hasActiveInputText -> 4
            else -> defaultSuggestionCount(Lang.fromId(keyboardLayout.id))
        }
        suggestions.layoutDirection = if (arabicSuggestions || lastPrefs.sevenSuggestions) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_INHERIT
        val rowColor = suggestionRowSurfaceColor()
        if (lastSuggestionRowColor != rowColor) {
            lastSuggestionRowColor = rowColor
            suggestions.setBackgroundColor(rowColor)
        }
        val compactSuggestions = when {
            clipboardSearchMode -> topSuggestionCandidates(
                ClipboardSearchPolicy.suggestions(suggestionsNow),
                sevenSuggestions = true,
                visibleSlots = ClipboardSearchPolicy.SUGGESTION_LIMIT,
            )
            googleSearchMode -> topSuggestionCandidates(suggestionsNow, sevenSuggestions = true, visibleSlots = suggestionCount)
            translationSuggestionsActive -> translationSuggestionCandidates(suggestionsNow)
            else -> topSuggestionCandidates(
                suggestionsNow,
                lastPrefs.sevenSuggestions || keyboardLayout.id == Lang.ZH.id,
                suggestionCount,
                preserveEmptySlots = keyboardLayout.id == Lang.ZH.id,
            )
        }
        val normalDisplaySuggestions = ArabicStartupSuggestionPolicy.visibleOrder(
            compactSuggestions,
            isArabic = arabicSuggestions,
            hasInputText = hasActiveInputText,
            translationSuggestionsActive = translationSuggestionsActive,
            sevenSuggestions = lastPrefs.sevenSuggestions,
            candidateCount = suggestionsNow.size,
        )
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
            val bindState = SuggestionBindState(
                word = word,
                count = suggestionCount,
                arabic = arabicSuggestions,
                clipboard = isClipboardSuggestion,
                highlighted = !isClipboardSuggestion &&
                    index == if (showClipboardSuggestion) 2 else 1,
                clipboardSearch = clipboardSearchMode,
                google = googleSearchMode,
                ai = aiMode,
                translationActive = translationSuggestionsActive,
                layoutId = keyboardLayout.id,
                prefs = lastPrefs,
                uiMode = resources.configuration.uiMode,
                width = v.width,
                arabicUi = isArabic,
                clipboardText = clipboardSuggestionNow,
            )
            if ((v.tag as? SuggestionBindState)?.matches(bindState) == true) {
                return@repeat
            }
            v.tag = bindState
            v.text = word
            v.typeface = KeyboardFonts.typefaceForText(context, word, keyboardLayout.id, lastPrefs)
            v.textSize = suggestionTextSize(suggestionBaseSize(arabicSuggestions), word, suggestionCount)
            v.gravity = Gravity.CENTER
            v.setTextColor(appearanceColors.suggestionText)
            // حد رسم الإيموجي داخل خليته: بلا حشوة خط تفيض على الأزرار.
            v.includeFontPadding = !EmojiSuggestionBounds.isEmojiOnly(word)
            v.contentDescription = if (isClipboardSuggestion) label("لصق النص المنسوخ", "Paste copied text") else null
            v.maxLines = 1
            v.ellipsize = android.text.TextUtils.TruncateAt.END
            if (word.isNotEmpty() && v.width > 0) {
                // ضمان أخير بالقياس الفعلي في الرسم نفسه، بلا post
                // مؤجل لكل خانة عند كل حرف: إن بقيت الكلمة أوسع من
                // خليتها صغّرت حتى تظهر كاملة.
                val available = v.width - v.paddingLeft - v.paddingRight - dp(2)
                val measured = v.paint.measureText(word)
                if (available > 0 && measured > available) {
                    v.textSize = (v.textSize / resources.displayMetrics.scaledDensity *
                        available / measured).coerceAtLeast(7f)
                }
            }
            // خانة فارغة لا تحجز اللمس أبداً: لا مستمع ولا قابلية نقر.
            if (word.isEmpty()) {
                v.setOnClickListener(null); v.setOnLongClickListener(null)
                v.isClickable = false; v.isLongClickable = false; v.isFocusable = false
            } else v.setOnClickListener {
                if (word.isNotEmpty()) {
                    if (clipboardSearchMode) listener.onUiAction("clipboard_search_suggestion", word)
                    else if (isClipboardSuggestion) listener.onUiAction("clipboard_suggestion", clipboardSuggestionNow.orEmpty())
                    else if (acceptShortcutEditorSuggestion(word)) return@setOnClickListener
                    else if (googleSearchMode) listener.onUiAction("google_suggestion", word)
                    else if (aiMode) listener.onUiAction("ai_suggestion", word)
                    else listener.onUiAction(
                        suggestionActionForRow(isTopRow = true, translationInputActive = translationSuggestionsActive),
                        word,
                    )
                }
            }
            if (word.isNotEmpty()) v.setOnLongClickListener {
                if (isClipboardSuggestion) false else showSuggestionDeletePopup(v, word)
            }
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
            if (!googleSearchMode && !aiMode && !clipboardSearchMode) {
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
        val localPreferences = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
        var selectedCount = SuggestionRepeatPolicy.normalizeCount(
            localPreferences.getInt(SuggestionRepeatPolicy.PREFERENCE_KEY, SuggestionRepeatPolicy.DEFAULT_COUNT),
        )
        val repeatRowColor = Color.parseColor("#E8F4EF")
        val repeatTextColor = Color.parseColor("#245B4B")
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), 0)
            background = roundedStroke(repeatRowColor, 8, Color.parseColor("#B8D5CA"), dp(1))
        }
        val countLabel = TextView(context).apply {
            text = selectedCount.toString()
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(repeatTextColor)
        }
        val countSelector = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            contentDescription = label("عدد التكرارات $selectedCount، تغيير العدد", "Repeat count $selectedCount, change count")
            isClickable = true
            isFocusable = true
        }
        countSelector.addView(TextView(context).apply {
            text = "⌄"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(repeatTextColor)
            contentDescription = label("اختيار العدد", "Choose count")
        }, LayoutParams(dp(20), LayoutParams.MATCH_PARENT))
        countSelector.addView(countLabel, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        val repeatButton = TextView(context).apply {
            text = label("تكرار", "Repeat")
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(repeatTextColor)
            contentDescription = label("تكرار الاقتراح $selectedCount مرات", "Repeat suggestion $selectedCount times")
            isClickable = true
            isFocusable = true
        }
        val sendButton = TextView(context).apply {
            text = label("إرسال", "Send")
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(repeatTextColor)
            contentDescription = label(
                "إرسال الاقتراح $selectedCount مرات كرسائل منفصلة",
                "Send suggestion $selectedCount times as separate messages",
            )
            isClickable = true
            isFocusable = true
        }
        row.addView(countSelector, LayoutParams(0, dp(34), 1f))
        row.addView(View(context).apply {
            setBackgroundColor(Color.parseColor("#B8D5CA"))
        }, LayoutParams(dp(1), dp(22)))
        row.addView(repeatButton, LayoutParams(0, dp(34), 1f))
        row.addView(View(context).apply {
            setBackgroundColor(Color.parseColor("#B8D5CA"))
        }, LayoutParams(dp(1), dp(22)))
        row.addView(sendButton, LayoutParams(0, dp(34), 1f))

        val popupContent = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        popupContent.addView(deleteButton, LayoutParams(LayoutParams.MATCH_PARENT, dp(50)))
        popupContent.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(36)).apply { topMargin = dp(2) })
        // This menu overlays the IME; taking window focus can dismiss the system keyboard when it closes.
        val popup = PopupWindow(popupContent, dp(232), dp(88), false).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            elevation = dp(8).toFloat()
        }
        suggestionDeletePopup?.dismiss()
        suggestionDeletePopup = popup
        countSelector.setOnClickListener {
            val countList = object : android.widget.BaseAdapter() {
                override fun getCount(): Int = SuggestionRepeatPolicy.MAX_COUNT
                override fun getItem(position: Int): Any = position + SuggestionRepeatPolicy.MIN_COUNT
                override fun getItemId(position: Int): Long = position.toLong()
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val option = (convertView as? TextView) ?: TextView(context).apply {
                        textSize = 14f
                        gravity = Gravity.CENTER
                        setTextColor(repeatTextColor)
                        setBackgroundColor(Color.WHITE)
                    }
                    option.text = (position + SuggestionRepeatPolicy.MIN_COUNT).toString()
                    return option
                }
            }
            val list = android.widget.ListView(context).apply {
                adapter = countList
                divider = android.graphics.drawable.ColorDrawable(Color.parseColor("#D7E6DF"))
                dividerHeight = dp(1)
                isVerticalScrollBarEnabled = true
                setSelection(selectedCount - SuggestionRepeatPolicy.MIN_COUNT)
            }
            val countPopup = PopupWindow(list, dp(82), dp(240), true).apply {
                isOutsideTouchable = true
                setBackgroundDrawable(roundedStroke(Color.WHITE, 8, Color.parseColor("#B8D5CA"), dp(1)))
                elevation = dp(8).toFloat()
            }
            list.setOnItemClickListener { _, _, position, _ ->
                selectedCount = position + SuggestionRepeatPolicy.MIN_COUNT
                countLabel.text = selectedCount.toString()
                countSelector.contentDescription = label(
                    "عدد التكرارات $selectedCount، تغيير العدد",
                    "Repeat count $selectedCount, change count",
                )
                repeatButton.contentDescription = label(
                    "تكرار الاقتراح $selectedCount مرات",
                    "Repeat suggestion $selectedCount times",
                )
                sendButton.contentDescription = label(
                    "إرسال الاقتراح $selectedCount مرات كرسائل منفصلة",
                    "Send suggestion $selectedCount times as separate messages",
                )
                localPreferences.edit().putInt(SuggestionRepeatPolicy.PREFERENCE_KEY, selectedCount).apply()
                countPopup.dismiss()
            }
            countPopup.showAsDropDown(countSelector, 0, 0)
        }
        deleteButton.setOnClickListener {
            popup.dismiss()
            listener.onUiAction("delete_suggestion", word)
        }
        repeatButton.setOnClickListener {
            popup.dismiss()
            listener.onUiAction(
                "repeat_suggestion",
                JSONObject().put("text", word).put("count", selectedCount).toString(),
            )
        }
        sendButton.setOnClickListener {
            popup.dismiss()
            listener.onUiAction(
                "send_repeated_suggestion",
                JSONObject().put("text", word).put("count", selectedCount).toString(),
            )
        }
        popup.showAsDropDown(anchor, 0, dp(4))
        return true
    }

    private fun ensureGoogleSearchPanel(): GoogleSearchPanelView {
        return googleSearchPanel ?: GoogleSearchPanelView(context, onReturnToKeyboard = {
            listener.onUiAction("google_search_close")
        }, initialUrl = GoogleSearchUrlPolicy.DEFAULT_URL, themeAccentColor = { accent },
            assistant = searchAssistant,
            onDictateSearch = { listener.onUiAction("google_search_voice") },
            onSearchSubmitted = {
                setGoogleSearchKeyboardVisible(false)
                listener.onUiAction("google_search_submitted")
            },
            onKeyboardVisibilityToggle = {
                setGoogleSearchKeyboardVisible(it)
                listener.onUiAction("google_search_keyboard_toggle", it.toString())
            },
            onQueryChanged = { query, selectionStart, selectionEnd ->
                listener.onUiAction(
                    "google_search_changed",
                    JSONObject()
                        .put("query", query)
                        .put("selectionStart", selectionStart)
                        .put("selectionEnd", selectionEnd)
                        .toString(),
                )
            },
            onInsertSelectedText = { text ->
                listener.onUiAction("google_search_insert_selected_text", text)
            },
        )
            .also { googleSearchPanel = it }
    }

    private fun renderGoogleSearchBody(baseHeight: Int, panelHeight: Int) {
        val panel = ensureGoogleSearchPanel()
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
            setBackgroundColor(keyboardAreaPanelBackgroundColor())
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

    private fun renderGoogleClipboardBody(
        panelHeight: Int,
        suggestionHeight: Int,
        toolbarHeight: Int,
        clipboardHeight: Int,
    ) {
        val panel = ensureGoogleSearchPanel()
        panel.setVoiceInputListening(micListening && dictationTarget == "search")
        panel.setKeyboardVisible(googleSearchKeyboardVisible)
        panel.refreshLanguage()
        val existingBody = googleClipboardBody
        if (existingBody?.parent === body && existingBody.childCount == 5 &&
            existingBody.getChildAt(0) === panel && existingBody.getChildAt(1) === suggestions &&
            existingBody.getChildAt(2) === toolbar && existingBody.getChildAt(3) === clipboardHeaderView &&
            existingBody.getChildAt(4) === clipboardPanelScroll
        ) {
            panel.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, panelHeight)
            suggestions.visibility = if (suggestionHeight > 0) View.VISIBLE else View.GONE
            suggestions.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, suggestionHeight)
            toolbar.visibility = if (toolbarHeight > 0) View.VISIBLE else View.GONE
            toolbar.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, toolbarHeight)
            clipboardPanelScroll?.layoutParams = LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT,
                (clipboardHeight - dp(50)).coerceAtLeast(0),
            )
            updateClipboardPanelContent()
            return
        }
        detachKeyboardFromParent()
        (suggestions.parent as? ViewGroup)?.removeView(suggestions)
        (toolbar.parent as? ViewGroup)?.removeView(toolbar)
        (panel.parent as? ViewGroup)?.removeView(panel)
        body.removeAllViews()
        val column = LinearLayout(context).apply {
            orientation = VERTICAL
            setBackgroundColor(keyboardAreaPanelBackgroundColor())
        }
        column.addView(panel, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, panelHeight))
        suggestions.visibility = if (suggestionHeight > 0) View.VISIBLE else View.GONE
        column.addView(suggestions, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, suggestionHeight))
        toolbar.visibility = if (toolbarHeight > 0) View.VISIBLE else View.GONE
        column.addView(toolbar, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, toolbarHeight))
        val clipContents = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(5), dp(4), dp(5), dp(4))
        }
        val clipScroll = ScrollView(context).apply {
            isFillViewport = true
            clipToPadding = false
            addView(clipContents, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        column.addView(ensureClipboardHeader(), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(50)))
        column.addView(
            clipScroll,
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, (clipboardHeight - dp(50)).coerceAtLeast(0)),
        )
        body.addView(column, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        googleClipboardBody = column
        googleSearchBody = null
        clipboardPanelContent = clipContents
        clipboardPanelScroll = clipScroll
        updateClipboardPanelContent(force = true)
        addFloatingKeyboardButton()
    }

    private fun renderClipboardOnlyBody() {
        if (clipboardPanelColumn?.parent === body && clipboardPanelContent != null) {
            updateClipboardPanelContent()
            updateClipboardKeyboardVisibility()
            return
        }
        detachKeyboardFromParent()
        body.removeAllViews()
        val column = LinearLayout(context).apply {
            orientation = VERTICAL
            setBackgroundColor(keyboardAreaPanelBackgroundColor())
        }
        val content = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(panelColor)
            setPadding(dp(6), dp(4), dp(6), dp(8))
        }
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            clipToPadding = false
            addView(content, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        column.addView(ensureClipboardHeader(), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(50)))
        column.addView(scroll, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        val baseHeight = dp(lastPrefs.keyHeight * keyboardLayout.rows.size + lastPrefs.keyGap * (keyboardLayout.rows.size - 1) + 8)
        keyboard.visibility = if (clipboardSearchFocused) View.VISIBLE else View.GONE
        column.addView(keyboard, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, baseHeight))
        body.addView(column, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        clipboardPanelColumn = column
        clipboardPanelContent = content
        clipboardPanelScroll = scroll
        googleClipboardBody = null
        googleSearchBody = null
        updateClipboardPanelContent(force = true)
        clipboardFloatingKeyboardButton = addFloatingKeyboardButton().apply {
            visibility = if (clipboardSearchFocused) View.GONE else View.VISIBLE
        }
    }

    private fun updateClipboardKeyboardVisibility() {
        keyboard.visibility = if (clipboardSearchFocused) View.VISIBLE else View.GONE
        clipboardFloatingKeyboardButton?.visibility = if (clipboardSearchFocused) View.GONE else View.VISIBLE
    }

    private fun updateClipboardPanelContent(force: Boolean = false) {
        val content = clipboardPanelContent ?: return
        val scroll = clipboardPanelScroll ?: return
        clipboardDeleteAllButton?.apply {
            isEnabled = !clipboardHistoryLoading
            alpha = if (clipboardHistoryLoading) 0.55f else 1f
        }
        val undoSecondsRemaining = (clipboardUndoRemainingMillis + 999L) / 1000L
        if (!force && renderedClipboardRows === lastClipRows &&
            renderedClipboardHasMore == clipboardHasMore &&
            renderedClipboardHistoryLoading == clipboardHistoryLoading &&
            renderedExpandedClipIndex == expandedClipIndex &&
            renderedExpandedClipTextIndex == expandedClipTextIndex &&
            renderedClipboardUndoPending == clipboardUndoPending &&
            renderedClipboardUndoSecondsRemaining == undoSecondsRemaining
        ) {
            if (renderedClipboardSearchQuery != clipboardSearchQuery) {
                renderClipboardRows(clipboardRowsContainer)
                renderedClipboardSearchQuery = clipboardSearchQuery
            }
            return
        }
        val previousScrollY = scroll.scrollY
        val keepClipboardSearchFocus = clipboardSearchActive && clipboardSearchFocused
        rebuildingClipboardPanel = true
        try {
            content.removeAllViews()
            clipboardRowsContainer = null
            clipboardPanel(content)
            clipboardSearchFocused = keepClipboardSearchFocus
        } finally {
            rebuildingClipboardPanel = false
        }
        renderedClipboardRows = lastClipRows
        renderedClipboardHasMore = clipboardHasMore
        renderedClipboardHistoryLoading = clipboardHistoryLoading
        renderedExpandedClipIndex = expandedClipIndex
        renderedExpandedClipTextIndex = expandedClipTextIndex
        renderedClipboardUndoPending = clipboardUndoPending
        renderedClipboardUndoSecondsRemaining = undoSecondsRemaining
        renderedClipboardSearchQuery = clipboardSearchQuery
        scroll.post {
            // أثناء البحث تبدأ النتائج من أعلاها تحت حقل البحث الثابت،
            // فلا يبقى التمرير عند موضع قديم يخفي أول النتائج.
            if (clipboardSearchQuery.isNotBlank()) {
                scroll.scrollTo(0, 0)
            } else {
                val maxScrollY = (content.height - scroll.height).coerceAtLeast(0)
                scroll.scrollTo(0, previousScrollY.coerceAtMost(maxScrollY))
            }
        }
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
            setBackgroundColor(keyboardAreaPanelBackgroundColor())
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
        val showTranslationBar = !googleSearchMode && (
            selectedPanel == "translate" || (selectedPanel == "clip" && clipboardReturnPanel == "translate")
        )
        translationBar.visibility = if (!fullScreenSettingsMode && showTranslationBar) View.VISIBLE else View.GONE
        translationStatusView.visibility = if (!fullScreenSettingsMode && showTranslationBar && translationStatus.isNotBlank()) View.VISIBLE else View.GONE
        if (fullScreenSettingsMode) {
            // شاشة كاملة: لا شريط أدوات ولا اقتراحات، وجسم الإعدادات يملأ الشاشة.
            toolbar.visibility = GONE
            suggestions.visibility = GONE
        }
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
            if (selectedPanel == "clip") {
                val clipboardPanelHeight = searchPanelHeight
                val clipboardSuggestionHeight = if (suggestions.visibility == View.VISIBLE) dp(30) else 0
                val clipboardToolbarHeight = if (toolbar.visibility == View.VISIBLE) dp(50) else 0
                val clipboardHeight = (
                    googleSearchExpandedBodyHeight - clipboardPanelHeight - clipboardSuggestionHeight - clipboardToolbarHeight
                ).coerceAtLeast(baseHeight)
                body.layoutParams = LayoutParams(
                    LayoutParams.MATCH_PARENT,
                    clipboardPanelHeight + clipboardSuggestionHeight + clipboardToolbarHeight + clipboardHeight,
                )
                renderGoogleClipboardBody(
                    panelHeight = clipboardPanelHeight,
                    suggestionHeight = clipboardSuggestionHeight,
                    toolbarHeight = clipboardToolbarHeight,
                    clipboardHeight = clipboardHeight,
                )
                return
            }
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
            (if (!heightMode && selectedPanel == "clip" && clipboardSearchFocused) baseHeight else 0) +
            (if (!heightMode && selectedPanel == "calculator") dp(24) else 0)
        val requestedBodyHeight = baseHeight + extraHeight
        val bodyHeight = if (!heightMode && selectedPanel == "clip") {
            val fixedHeaderHeight =
                (if (suggestions.visibility == VISIBLE) dp(30) else 0) +
                    (if (toolbar.visibility == VISIBLE) dp(50) else 0) +
                    (if (translationBar.visibility == VISIBLE) dp(40) else 0) +
                    (if (translationStatusView.visibility == VISIBLE) dp(22) else 0)
            ClipboardPanelLayoutPolicy.bodyHeight(
                screenHeightPx = resources.displayMetrics.heightPixels,
                fixedHeaderHeightPx = fixedHeaderHeight,
                requestedBodyHeightPx = requestedBodyHeight,
            )
        } else {
            requestedBodyHeight
        }
        // لا إعادة تخطيط للشجرة كلها عند كل حرف إن لم يتغير الارتفاع.
        if (fullScreenSettingsMode) {
            val params = body.layoutParams as? LayoutParams
            if (params == null || params.height != 0 || params.weight != 1f) {
                body.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            }
        } else if (body.layoutParams?.height != bodyHeight) {
            body.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, bodyHeight)
        }
        if (!heightMode && selectedPanel == "clip") {
            renderClipboardOnlyBody()
            return
        }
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
        // شاشة الإعدادات الكاملة: لا لوحة معاينة داخلها أبداً،
        // فالكتابة في حقول المفاتيح باللوحة الفعلية عبر النظام.
        val keepKeyboard = !fullScreenSettingsMode && !heightMode &&
            (selectedPanel == null || selectedPanel == "translate" ||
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
            emojiContentScrollView?.setBackgroundColor(emojiGridColor)
            updateEmojiCategoryTabStyles()
            if (!emojiOrderEditing && shouldRebuildEmojiGrid(displayedEmojiCategory, selectedEmojiCategory, emojiRenderedRecentItems, lastRecents)) {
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
        clearAppearancePaletteDoneButton()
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

    private fun loadQuranTranslations(info: QuranTranslationInfo): Map<String, QuranTranslationVerse>? {
        if (quranTranslationCacheLanguage == info.language) return quranTranslationCache
        quranTranslationCacheLanguage = info.language
        quranTranslationCache = runCatching { QuranTranslationCatalog.load(context, info) }.getOrNull()
        return quranTranslationCache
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
        renderQuranResults(quranCatalog, preserveScroll = true)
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

    private fun handleClipboardSearchKey(action: KeyAction) {
        val input = clipboardSearchInput ?: return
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
            KeyAction.Enter -> submitClipboardSearch()
            else -> listener.onKey(action)
        }
    }

    private fun submitClipboardSearch() {
        val input = clipboardSearchInput ?: return
        clipboardSearchFocused = false
        clipboardSearchActive = false
        input.isCursorVisible = false
        val wasRebuilding = rebuildingClipboardPanel
        rebuildingClipboardPanel = true
        try {
            input.clearFocus()
        } finally {
            rebuildingClipboardPanel = wasRebuilding
        }
        updateClipboardKeyboardVisibility()
        renderBody()
        listener.onUiAction("clipboard_search_close")
    }

    internal fun submitClipboardSearchForTesting() = submitClipboardSearch()

    private fun renderQuranResults(catalog: QuranCatalog?, preserveScroll: Boolean = false) {
        val container = quranResults ?: return
        val style = QuranDisplayStyles.get(lastPrefs.quranDisplayStyle)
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
        val translationInfo = QuranTranslationCatalog.infoFor(quranActiveLanguage)
        val translationVerses = translationInfo?.let(::loadQuranTranslations)
        if (isShowingQuranHistory() && quranHistory.isEmpty()) {
            container.addView(quranMessage(label("لا توجد آيات مستخدمة بعد.", "No verses have been used yet.")))
            return
        }
        if (!quranSearchFocused && !isShowingQuranHistory() && quranSearchQuery.isBlank()) {
            catalog.surahs.firstOrNull { it.number == quranSelectedSurah }?.let { surah ->
                if (
                    translationInfo != null && translationVerses != null &&
                    QuranTranslationCatalog.shouldShowAttributionAboveFatiha(
                        language = quranActiveLanguage,
                        selectedSurah = surah.number,
                        searchFocused = quranSearchFocused,
                        searchQuery = quranSearchQuery,
                        historyMode = isShowingQuranHistory(),
                    )
                ) {
                    container.addView(
                        quranTranslationAttribution(translationInfo),
                        LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
                    )
                }
                container.addView(
                    quranSurahHeading(surah, style),
                    LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
                )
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
            container.addView(
                quranVerseCard(verse, style, translationVerses?.get(verse.referenceKey)),
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(2), dp(3), dp(2), dp(3))
                },
            )
        }
        if (matches.size > displayLimit) {
            container.addView(quranMessage(label("تُعرض أول 100 نتيجة؛ أضف كلمات لتضييق البحث.", "Showing the first 100 results; add words to narrow the search.")))
        }
    }

    private fun quranSurahHeading(surah: QuranSurah, style: QuranDisplayStyle): View = FrameLayout(context).apply {
        val surahName = if (QuranTextStyles.isSimple(lastPrefs.quranTextStyle)) surah.displayName else surah.name
        val title = label("سورة $surahName", "Surah $surahName")
        contentDescription = title
        addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            maxHeight = dp(96)
            setImageResource(quranArtworkResource(style))
            contentDescription = null
        }, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        val bannerTitleWidth = minOf(dp(230), (resources.displayMetrics.widthPixels * 0.43f).toInt())
        addView(TextView(context).apply {
            text = title
            textSize = 16f
            typeface = quranTextTypeface
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            includeFontPadding = true
            setTextColor(if (style.id == QuranDisplayStyles.CREAM) Color.parseColor(style.ink) else Color.parseColor("#FFF8E8"))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor(style.bannerStart), Color.parseColor(style.bannerEnd)),
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor(style.ornament))
            }
            setPadding(dp(8), dp(2), dp(8), dp(2))
            contentDescription = null
        }, FrameLayout.LayoutParams(bannerTitleWidth, dp(52), Gravity.CENTER))
    }

    private fun quranTranslationAttribution(info: QuranTranslationInfo) = TextView(context).apply {
        text = info.attribution
        textSize = 10f
        setTextColor(mutedColor)
        gravity = Gravity.CENTER
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR
        setPadding(dp(6), dp(2), dp(6), dp(4))
        contentDescription = info.attribution
        isClickable = true
        isFocusable = true
        setOnClickListener {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse(info.sourceUrl))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    private fun quranVerseCard(
        verse: QuranVerse,
        style: QuranDisplayStyle,
        translation: QuranTranslationVerse?,
    ): View = FrameLayout(context).apply {
        setPadding(dp(5), dp(8), dp(5), dp(8))
        minimumHeight = dp(56)
        background = QuranCardDrawable(style, resources.displayMetrics.density)
        isClickable = true
        isFocusable = true
        contentDescription = label(
            "إدراج آية ${verse.ayahNumber} من سورة ${verse.surahName}",
            "Insert verse ${verse.ayahNumber} from ${verse.surahName}",
        )
        setOnClickListener { listener.onUiAction("quran_insert", verse.referenceKey) }

        val verseContent = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(2))
        }
        verseContent.addView(TextView(context).apply {
            text = if (QuranTextStyles.isSimple(lastPrefs.quranTextStyle)) verse.displayText else verse.text
            textSize = 19f
            typeface = quranTextTypeface
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
            setTextColor(Color.parseColor(style.ink))
            setPadding(0, dp(2), 0, dp(2))
            includeFontPadding = true
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        translation?.let { translatedVerse ->
            verseContent.addView(TextView(context).apply {
                text = translatedVerse.translation
                textSize = 14f
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR
                setTextColor(Color.parseColor(style.ink))
                setPadding(dp(3), dp(5), dp(3), dp(2))
                includeFontPadding = true
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            if (translatedVerse.footnotes.isNotEmpty()) {
                verseContent.addView(TextView(context).apply {
                    text = translatedVerse.footnotes
                    textSize = 10f
                    gravity = Gravity.CENTER
                    textAlignment = View.TEXT_ALIGNMENT_CENTER
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR
                    setTextColor(mutedColor)
                    setPadding(dp(3), dp(3), dp(3), dp(2))
                    includeFontPadding = true
                }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            }
        }
        addView(verseContent, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            setMargins(dp(39), dp(2), dp(39), dp(2))
        })
        addView(TextView(context).apply {
            text = verse.ayahNumber.toString()
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor(style.badgeStart), Color.parseColor(style.badgeEnd)),
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(1), Color.parseColor(style.ornament))
            }
        }, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.RIGHT or Gravity.CENTER_VERTICAL).apply {
            rightMargin = dp(8)
        })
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
        gravity = Gravity.CENTER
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
                val surahName = if (QuranTextStyles.isSimple(lastPrefs.quranTextStyle)) surah.displayName else surah.name
                text = "${surah.number}. $surahName"
                textSize = 15f
                gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setTextColor(textColor)
                setPadding(dp(12), 0, dp(12), 0)
                minHeight = dp(40)
                isClickable = true
                isFocusable = false
                if (surah.number == quranSelectedSurah && !quranHistoryMode) background = rounded(withAlpha(accent, 52), 8)
                setOnClickListener {
                    val keepSearchActive = quranSearchFocused
                    quranSelectedSurah = surah.number
                    quranHistoryMode = false
                    quranSearchQuery = ""
                    quranSearchInput?.setText("")
                    if (keepSearchActive) {
                        quranSearchInput?.apply {
                            requestFocus()
                            isCursorVisible = true
                            setSelection(text.length)
                        }
                    } else {
                        quranSearchInput?.clearFocus()
                    }
                    renderQuranResults(catalog)
                    quranSurahPopup?.dismiss()
                    quranSurahPopup = null
                }
            }
            options.addView(option, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        val scroll = ScrollView(context).apply { addView(options, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) }
        val maxHeight = minOf(dp(360), (resources.displayMetrics.heightPixels * 0.48f).toInt())
        quranSurahPopup = PopupWindow(scroll, dp(220), maxHeight, false).apply {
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
                // حشوة سفلية في الشاشة الكاملة حتى لا يحجب الزر العائم آخر بطاقة.
                setPadding(dp(6), dp(4), dp(6), if (isSettings && fullScreenSettingsMode) dp(76) else dp(8))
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
            panel.setBackgroundColor(keyboardAreaPanelBackgroundColor())
        }
        populate(panel)
        if (isSettings) {
            val restoreY = settingsScrollPositions.scrollY(pageKey!!)
            scroll.doOnNextLayout { scroll.scrollTo(0, restoreY) }
        }
        if (isSettings) updateAppearancePaletteDoneButton()
        if (!reuseSettingsPanel) addFloatingKeyboardButton()
    }

    private fun settingsPageKey(): String = when {
        settingsSubpanel == "appearance_color_palette" || settingsSubpanel == "appearance_background_palette" ->
            "$settingsSubpanel|${appearancePaletteControl?.key.orEmpty()}"
        else -> settingsSubpanel?.let { "$it|${settingsParentSubpanel.orEmpty()}" } ?: "root"
    }

    private fun updateAppearancePaletteDoneButton() {
        val soundsPage = selectedPanel == "set" && settingsSubpanel == KeySounds.PREFERENCE_KEY
        val shouldShow = soundsPage || selectedPanel == "set" &&
            settingsSubpanel in setOf("appearance_color_palette", "appearance_background_palette") &&
            appearancePaletteControl != null
        val existing = appearancePaletteDoneButton
        if (!shouldShow) {
            (existing?.parent as? ViewGroup)?.removeView(existing)
            appearancePaletteDoneButton = null
            return
        }
        if (existing?.parent === body) return

        val doneButton = actionButton(label("تم", "Done"), accent, Color.WHITE) {
            if (settingsSubpanel == KeySounds.PREFERENCE_KEY) {
                settingsSubpanel = settingsParentSubpanel
                settingsParentSubpanel = null
                renderBody()
            } else {
                finishAppearanceColorPalette()
            }
        }.apply {
            contentDescription = if (soundsPage) label("تم", "Done") else label("تأكيد اللون المختار", "Apply selected color")
            elevation = dp(6).toFloat()
        }
        appearancePaletteDoneButton = doneButton
        body.addView(doneButton, FrameLayout.LayoutParams(dp(132), dp(46), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(10)
        })
    }

    private fun clearAppearancePaletteDoneButton() {
        (appearancePaletteDoneButton?.parent as? ViewGroup)?.removeView(appearancePaletteDoneButton)
        appearancePaletteDoneButton = null
    }

    private fun finishAppearanceColorPalette() {
        val control = appearancePaletteControl ?: return
        val value = appearancePaletteSelectedColor?.let(KeyboardAppearancePreferences::encodeColor).orEmpty()
        settingsSubpanel = appearancePaletteReturnSubpanel ?: "appearance"
        settingsParentSubpanel = null
        appearancePaletteControl = null
        appearancePaletteSelectedColor = null
        appearancePaletteReturnSubpanel = null
        listener.onUiAction("setting", "${control.key}|$value")
    }

    private fun rememberSettingsScrollPosition() {
        val scroll = settingsScrollView ?: return
        val page = renderedSettingsPage ?: return
        if (scroll.parent === body) settingsScrollPositions.remember(page, scroll.scrollY)
    }

    private data class SettingCard(val key: String, val icon: String, val title: String, val value: String)
    private data class AppearanceColorControl(
        val key: String,
        val title: String,
        val storedColor: Int?,
        val resolvedColor: Int,
    )

    private fun settingsPanel(panel: LinearLayout) {
        if (settingsSubpanel == "dialects") { dialectsSettingsPanel(panel); return }
        if (settingsSubpanel?.startsWith("dialect_") == true) {
            dialectSettingsPanel(panel, settingsSubpanel!!.removePrefix("dialect_")); return
        }
        when (settingsSubpanel) {
            "letters" -> { lettersSettingsPanel(panel); return }
            "languages" -> { languagesSettingsPanel(panel); return }
            "properties" -> { propertiesSettingsPanel(panel); return }
            "appearance" -> { appearanceSettingsPanel(panel); return }
            "fonts" -> { fontsSettingsPanel(panel); return }
            "alef_swap_details" -> { alefSwapDetailsPanel(panel); return }
            "appearance_color_palette" -> { appearanceColorPalettePanel(panel); return }
            "appearance_background_palette" -> { appearanceColorPalettePanel(panel); return }
            QuranDisplayStyles.PREFERENCE_KEY -> { quranDisplayStylesPanel(panel); return }
            QuranTextStyles.PREFERENCE_KEY -> { quranTextStylesPanel(panel); return }
            "system_voice_button" -> {
                if (SystemVoiceButtonSettingsPolicy.isVisible(voiceProvider)) systemVoiceButtonSettingsPanel(panel)
                else {
                    settingsSubpanel = null
                    settingsPanel(panel)
                }
                return
            }
            null -> Unit
            else -> { settingsChoices(panel, settingsSubpanel!!); return }
        }

        panel.addView(
            settingCard(SettingCard("calculator", "÷", label("الحاسبة", "Calculator"), label("إدراج العملية وخطواتها والناتج", "Insert the operation, steps, and result"))),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(
            settingCard(SettingCard(
                SmartAssistant.PREFERENCE_KEY,
                "✦",
                label("المساعد الذكي", "Smart assistant"),
                SmartAssistant.fromStored(lastPrefs.smartAssistant).title,
            )),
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
        if (SystemVoiceButtonSettingsPolicy.isVisible(voiceProvider)) {
            panel.addView(settingsSectionHeading(label("زر الصوت", "Voice button")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
            panel.addView(
                settingCard(SettingCard(
                    "system_voice_button",
                    "♫",
                    label("زر الصوت", "Voice button"),
                    systemVoiceButtonModeTitle(lastPrefs.systemVoiceButtonMode),
                )),
                LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
            )
        }
        panel.addView(settingsSectionHeading(label("إعدادات لوحة المفاتيح", "Keyboard settings")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        panel.addView(
            settingCard(SettingCard("key_height", "↕", label("ارتفاع المفاتيح", "Key height"), lastPrefs.keyHeight.toString())),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(
            settingCard(SettingCard(KeySounds.PREFERENCE_KEY, "♪", label("أصوات المفاتيح", "Key sounds"), keySoundLabel(lastPrefs.keySound))),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(sevenSuggestionsToggleCard(), LayoutParams(LayoutParams.MATCH_PARENT, dp(74)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })
        panel.addView(arabicPrefixRuleToggleCard(), LayoutParams(LayoutParams.MATCH_PARENT, dp(74)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })
        panel.addView(
            settingCard(SettingCard("dialects", "◉", label("اللهجات", "Dialects"), label("العربية العامة تلقائية دائماً، وبقية اللهجات مغلقة حتى تفعّلها", "General Arabic is always automatic; other dialects are off until you enable them"))),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(alefSwapToggleCard(), LayoutParams(LayoutParams.MATCH_PARENT, dp(74)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })
        panel.addView(lettersSectionCard(), LayoutParams(LayoutParams.MATCH_PARENT, dp(74)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })
        panel.addView(
            settingCard(SettingCard("properties", "⌨", label("خصائص", "Properties"), label("تخصيص الضغط المطوّل على الأزرار", "Customize key long-press actions"))),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )

        panel.addView(settingsSectionHeading(label("القرآن الكريم", "Qur'an")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        panel.addView(
            settingCard(SettingCard(
                QuranTextStyles.PREFERENCE_KEY,
                "ا",
                label("طريقة كتابة القرآن", "Qur'an script"),
                if (QuranTextStyles.isSimple(lastPrefs.quranTextStyle)) label("الرسم الإملائي الحديث", "Modern spelling")
                else label("الرسم العثماني", "Uthmani script"),
            )),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(
            settingCard(SettingCard(
                QuranDisplayStyles.PREFERENCE_KEY,
                "۞",
                label("صيغة عرض القرآن الكريم", "Qur'an display style"),
                if (isArabic) QuranDisplayStyles.get(lastPrefs.quranDisplayStyle).nameAr
                else QuranDisplayStyles.get(lastPrefs.quranDisplayStyle).nameEn,
            )),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )

        panel.addView(settingsSectionHeading(label("الحافظة", "Clipboard")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        panel.addView(
            clipboardSectionFrame(
                titleText = label("مساحة الحافظة", "Clipboard capacity"),
                content = settingCard(SettingCard(
                    ClipboardHistoryCapacity.PREFERENCE_KEY,
                    "▤",
                    label("مساحة الحافظة", "Clipboard capacity"),
                    clipboardCapacityLabel(lastPrefs.clipboardHistoryLimit),
                )),
                contentHeight = dp(82),
            ),
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(
            clipboardSectionFrame(
                titleText = label("الرجوع التلقائي", "Automatic return"),
                content = clipboardAutoReturnToggleCard(),
                contentHeight = dp(74),
            ),
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )

        panel.addView(settingsSectionHeading(label("المظهر", "Appearance")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        panel.addView(
            settingCard(SettingCard("theme", "◐", label("المظهر", "Appearance"), themeLabel(lastPrefs.theme))),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(
            settingCard(SettingCard(
                "appearance",
                "✦",
                label("ألوان لوحة المفاتيح", "Keyboard colors"),
                label("الصورة والألوان المستقلة", "Photo and independent colors"),
            )),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )

        panel.addView(
            settingCard(SettingCard(
                "fonts",
                "خط",
                label("الخط", "Font"),
                label(
                    "${KeyboardFonts.arabicOption(lastPrefs.arabicFont).nameAr} · ${KeyboardFonts.latinOption(lastPrefs.latinFont).nameAr}",
                    "${KeyboardFonts.arabicOption(lastPrefs.arabicFont).nameEn} · ${KeyboardFonts.latinOption(lastPrefs.latinFont).nameEn}",
                ),
            )),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )

        panel.addView(settingsSectionHeading(label("اللغات", "Languages")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        panel.addView(keyboardLanguagesEntryCard(), LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })

        panel.addView(settingsSectionHeading(label("إعدادات أخرى", "Other settings")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        panel.addView(
            settingCard(SettingCard("app_language", "▯", label("لغة التطبيق", "App language"), when (lastPrefs.appLanguage) {
                "system" -> label("النظام", "System")
                "ar" -> label("العربية", "Arabic")
                else -> label("الإنجليزية", "English")
            })),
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

    private fun systemVoiceButtonModeTitle(mode: SystemVoiceButtonMode): String = when (mode) {
        SystemVoiceButtonMode.CONTINUOUS -> label("استمرار تلقائي", "Automatic continuation")
        SystemVoiceButtonMode.SINGLE_TAP -> label("نقرة واحدة", "Single tap")
        SystemVoiceButtonMode.HOLD_TO_TALK -> label("ضغط مطوّل", "Press and hold")
    }

    private fun systemVoiceButtonSettingsPanel(panel: LinearLayout) {
        settingsSubpanelHeader(panel, label("زر الصوت", "Voice button")) {
            settingsSubpanel = null
            settingsParentSubpanel = null
            renderBody()
        }
        panel.addView(title(label(
            "هذه الخيارات تخص زر الإملاء عبر نظام Android فقط. لا يبدأ التسجيل إلا بإيماءة منك.",
            "These options apply only to Android system voice typing. Recording never starts without your gesture.",
        )).apply {
            textSize = 12f
            setTextColor(mutedColor)
            setPadding(dp(6), dp(2), dp(6), dp(8))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val choices = SystemVoiceButtonSettingsPolicy.availableModes(voiceProvider).map { mode ->
            val titleText = when (mode) {
                SystemVoiceButtonMode.CONTINUOUS -> label("استمرار تلقائي", "Automatic continuation")
                SystemVoiceButtonMode.SINGLE_TAP -> label("نقرة واحدة", "Single tap")
                SystemVoiceButtonMode.HOLD_TO_TALK -> label("ضغط مطوّل", "Press and hold")
            }
            val description = when (mode) {
                SystemVoiceButtonMode.CONTINUOUS -> label(
                    "يبدأ بالنقرة، ويعاود الاستماع بعد كل تفريغ حتى توقفه.",
                    "Tap to start; it listens again after each transcript until you stop it.",
                )
                SystemVoiceButtonMode.SINGLE_TAP -> label(
                    "يفرّغ عبارة واحدة ثم يتوقف.",
                    "Transcribes one utterance, then stops.",
                )
                SystemVoiceButtonMode.HOLD_TO_TALK -> label(
                    "يسجّل ما دمت ضاغطًا، ويدرج التفريغ عند رفع إصبعك.",
                    "Records while you hold the button and inserts the transcript when you release it.",
                )
            }
            Triple(mode, titleText, description)
        }
        choices.forEach { (mode, titleText, description) ->
            val selected = lastPrefs.systemVoiceButtonMode == mode
            val option = LinearLayout(context).apply {
                orientation = VERTICAL
                layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(7), dp(10), dp(7))
                background = roundedStroke(keyColor, 12, if (selected) accent else withAlpha(textColor, 20), dp(if (selected) 2 else 1))
                isClickable = true
                isFocusable = true
                contentDescription = "$titleText. $description${if (selected) label("، محدد", ", selected") else ""}"
            }
            option.addView(title(titleText).apply {
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            option.addView(title(description).apply {
                textSize = 11f
                setTextColor(mutedColor)
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            if (selected) option.addView(title("✓").apply {
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(accent)
                gravity = Gravity.CENTER
            }, LayoutParams(dp(24), dp(24)))
            option.setOnClickListener {
                listener.onUiAction("setting", "${SystemVoiceButtonMode.PREFERENCE_KEY}|${mode.storedValue}")
            }
            panel.addView(option, LayoutParams(LayoutParams.MATCH_PARENT, dp(76)).apply {
                setMargins(dp(4), dp(3), dp(4), dp(3))
            })
        }
    }

    private fun quranDisplayStylesPanel(panel: LinearLayout) {
        settingsSubpanelHeader(panel, label("صيغة عرض القرآن الكريم", "Qur'an display style")) {
            settingsSubpanel = null
            settingsParentSubpanel = null
            renderBody()
        }
        panel.addView(title(label(
            "اختر أحد التصاميم الأربعة. النص ومحاذاته الوسطية لا يتغيران.",
            "Choose one of four styles. The Quran text and centered alignment stay unchanged.",
        )).apply {
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(mutedColor)
            setPadding(dp(8), dp(4), dp(8), dp(8))
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(44)))

        QuranDisplayStyles.all.chunked(2).forEach { pair ->
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            pair.forEach { style ->
                val selected = style.id == lastPrefs.quranDisplayStyle
                val tile = LinearLayout(context).apply {
                    orientation = VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(6), dp(6), dp(6), dp(5))
                    background = roundedStroke(keyColor, 14, if (selected) Color.parseColor(style.ornament) else withAlpha(textColor, 26), dp(if (selected) 3 else 1))
                    isClickable = true
                    isFocusable = true
                    contentDescription = if (isArabic) style.nameAr else style.nameEn
                    setOnClickListener {
                        settingsSubpanel = null
                        settingsParentSubpanel = null
                        listener.onUiAction("setting", "${QuranDisplayStyles.PREFERENCE_KEY}|${style.id}")
                    }
                }
                tile.addView(quranStylePreview(style), LayoutParams(LayoutParams.MATCH_PARENT, dp(104)))
                tile.addView(title(
                    (if (isArabic) style.nameAr else style.nameEn) + if (selected) "  ✓" else "",
                ).apply {
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setTextColor(if (selected) Color.parseColor(style.ornament) else textColor)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }, LayoutParams(LayoutParams.MATCH_PARENT, dp(30)))
                row.addView(tile, LayoutParams(0, dp(146), 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
            }
            if (pair.size == 1) row.addView(View(context), LayoutParams(0, dp(146), 1f))
            panel.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(154)))
        }
    }

    private fun quranTextStylesPanel(panel: LinearLayout) {
        settingsSubpanelHeader(panel, label("طريقة كتابة القرآن", "Qur'an script")) {
            settingsSubpanel = null
            settingsParentSubpanel = null
            renderBody()
        }
        panel.addView(title(label(
            "الرسم الإملائي الحديث هو الافتراضي. يمكنك اختيار الرسم العثماني بدلًا منه.",
            "Uthmani is the default, matching published version 0.1.171. You can switch to modern spelling instead.",
        )).apply {
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(mutedColor)
            setPadding(dp(8), dp(4), dp(8), dp(8))
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(58)))

        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        listOf(QuranTextStyles.UTHMANI, QuranTextStyles.SIMPLE).forEach { textStyle ->
            val selected = textStyle == QuranTextStyles.normalize(lastPrefs.quranTextStyle)
            val isSimple = textStyle == QuranTextStyles.SIMPLE
            val optionName = if (isSimple) label("الرسم الإملائي الحديث", "Modern spelling")
                else label("الرسم العثماني", "Uthmani script")
            val previewText = if (isSimple) "السَّمَاوَاتِ" else "ٱلسَّمَٰوَٰتِ"
            val supportingText = if (isSimple) label("إملائي حديث", "Modern")
                else label("الحالي · 0.1.171", "Current · 0.1.171")
            val tile = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(8), dp(8), dp(8))
                background = roundedStroke(
                    keyColor,
                    14,
                    if (selected) accent else withAlpha(textColor, 26),
                    dp(if (selected) 3 else 1),
                )
                isClickable = true
                isFocusable = true
                contentDescription = optionName
                setOnClickListener {
                    if (!selected) {
                        settingsSubpanel = null
                        settingsParentSubpanel = null
                        listener.onUiAction("setting", "${QuranTextStyles.PREFERENCE_KEY}|$textStyle")
                    }
                }
            }
            tile.addView(TextView(context).apply {
                text = previewText
                textSize = 24f
                typeface = quranTextTypeface
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setTextColor(textColor)
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))
            tile.addView(title(optionName + if (selected) "  ✓" else "").apply {
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(if (selected) accent else textColor)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(38)))
            tile.addView(title(supportingText).apply {
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(mutedColor)
                maxLines = 1
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(24)))
            row.addView(tile, LayoutParams(0, dp(128), 1f).apply {
                setMargins(dp(4), dp(4), dp(4), dp(4))
            })
        }
        panel.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(136)))
    }

    private fun quranStylePreview(style: QuranDisplayStyle): View = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(5), dp(5), dp(5), dp(5))
        background = quranGradient(style.paperStart, style.paperEnd, style.ornament, 10)

        addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageResource(quranArtworkResource(style))
            contentDescription = null
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(38)).apply { bottomMargin = dp(3) })

        listOf(
            "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ",
            "الْحَمْدُ لِلَّهِ رَبِّ الْعَالَمِينَ",
        ).forEachIndexed { index, sample ->
            val versePreview = FrameLayout(context).apply {
                background = QuranCardDrawable(style, resources.displayMetrics.density)
                addView(TextView(context).apply {
                    text = sample
                    textSize = 9f
                    typeface = quranTextTypeface
                    gravity = Gravity.CENTER
                    textAlignment = View.TEXT_ALIGNMENT_CENTER
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    textDirection = View.TEXT_DIRECTION_RTL
                    setTextColor(Color.parseColor(style.ink))
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
                    setMargins(dp(21), 0, dp(21), 0)
                })
                addView(TextView(context).apply {
                    text = (index + 1).toString()
                    textSize = 8f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        intArrayOf(Color.parseColor(style.badgeStart), Color.parseColor(style.badgeEnd)),
                    ).apply {
                        shape = GradientDrawable.OVAL
                        setStroke(dp(1), Color.parseColor(style.ornament))
                    }
                }, FrameLayout.LayoutParams(dp(17), dp(17), Gravity.RIGHT or Gravity.CENTER_VERTICAL).apply {
                    rightMargin = dp(5)
                })
            }
            addView(versePreview, LayoutParams(LayoutParams.MATCH_PARENT, dp(24)).apply {
                topMargin = dp(1)
                bottomMargin = dp(1)
            })
        }
    }

    private fun quranArtworkResource(style: QuranDisplayStyle): Int = when (style.id) {
        QuranDisplayStyles.BLUE -> com.yaman.keyboard.R.drawable.quran_style_blue
        QuranDisplayStyles.GREEN -> com.yaman.keyboard.R.drawable.quran_style_green
        QuranDisplayStyles.PURPLE -> com.yaman.keyboard.R.drawable.quran_style_purple
        else -> com.yaman.keyboard.R.drawable.quran_style_cream
    }

    private fun quranGradient(start: String, end: String, stroke: String, radiusDp: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor(start), Color.parseColor(end)),
        ).apply {
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(1), Color.parseColor(stroke))
        }

    private fun settingsSectionHeading(text: String): TextView = title(text).apply {
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(6), dp(4), dp(6), 0)
    }

    private fun clipboardSectionFrame(titleText: String, content: View, contentHeight: Int): View =
        LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(7), dp(5), dp(7), dp(7))
            background = roundedStroke(keyColor, 14, withAlpha(textColor, 24), dp(1))
            addView(settingsSectionHeading(titleText), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
            addView(content, LayoutParams(LayoutParams.MATCH_PARENT, contentHeight).apply {
                setMargins(dp(2), dp(2), dp(2), 0)
            })
        }

    private fun appearanceSettingsPanel(panel: LinearLayout) {
        settingsSubpanelHeader(panel, label("ألوان لوحة المفاتيح", "Keyboard colors")) {
            settingsSubpanel = null
            settingsParentSubpanel = null
            renderBody()
        }
        val appearance = appearanceColors
        panel.addView(
            settingCard(SettingCard(
                "keyboard_background_pick",
                "▧",
                label("خلفية من الهاتف", "Photo background"),
                when {
                    lastPrefs.keyboardBackgroundImagePath.isNotBlank() -> label("تم اختيار صورة — اضغط لتغييرها", "Photo selected — tap to change")
                    lastPrefs.keyboardBackgroundColor != null -> label("اختر صورة لاستبدال اللون الحالي", "Choose a photo to replace the selected color")
                    else -> label("اختيار صورة من الهاتف", "Choose a photo from this phone")
                },
            )),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(62)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(
            settingCard(SettingCard(
                "keyboard_background_color",
                "●",
                label("اختيار لون للخلفية", "Choose a background color"),
                lastPrefs.keyboardBackgroundColor?.let {
                    label("اللون المحدد ${KeyboardAppearancePreferences.describeColor(it)}", "Selected color ${KeyboardAppearancePreferences.describeColor(it)}")
                } ?: label("لوحة تضم 50 لونًا", "Palette with 50 colors"),
            )),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(62)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        val groups = listOf(
            Triple(
                label("الاقتراحات", "Suggestions"),
                AppearanceColorControl(KeyboardAppearancePreferences.SUGGESTION_BACKGROUND, label("خلفية الاقتراحات", "Suggestion background"), lastPrefs.suggestionBackgroundColor, appearance.suggestionBackground),
                AppearanceColorControl(KeyboardAppearancePreferences.SUGGESTION_TEXT, label("لون الاقتراحات", "Suggestion color"), lastPrefs.suggestionTextColor, appearance.suggestionText),
            ),
            Triple(
                label("الأدوات", "Tools"),
                AppearanceColorControl(KeyboardAppearancePreferences.TOOLBAR_BACKGROUND, label("خلفية الأدوات", "Tools background"), lastPrefs.toolbarBackgroundColor, appearance.toolbarBackground),
                AppearanceColorControl(KeyboardAppearancePreferences.TOOL_GLYPH, label("لون الأدوات", "Tool icon color"), lastPrefs.toolGlyphColor, appearance.toolGlyph),
            ),
            Triple(
                label("الأرقام", "Numbers"),
                AppearanceColorControl(KeyboardAppearancePreferences.NUMBER_KEY_BACKGROUND, label("خلفية الأرقام", "Number background"), lastPrefs.numberKeyBackgroundColor, appearance.numberKeyBackground),
                AppearanceColorControl(KeyboardAppearancePreferences.NUMBER_KEY_GLYPH, label("لون الأرقام", "Number color"), lastPrefs.numberKeyGlyphColor, appearance.numberKeyGlyph),
            ),
            Triple(
                label("الحروف", "Letters"),
                AppearanceColorControl(KeyboardAppearancePreferences.LETTER_SYMBOL_KEY_BACKGROUND, label("خلفية الحروف", "Letter background"), lastPrefs.letterSymbolKeyBackgroundColor, appearance.letterSymbolKeyBackground),
                AppearanceColorControl(KeyboardAppearancePreferences.LETTER_SYMBOL_GLYPH, label("لون الحروف", "Letter color"), lastPrefs.letterSymbolGlyphColor, appearance.letterSymbolGlyph),
            ),
            Triple(
                label("الأزرار السفلية", "Bottom buttons"),
                AppearanceColorControl(KeyboardAppearancePreferences.BOTTOM_BUTTON_BACKGROUND, label("خلفية الأزرار السفلية", "Bottom-button background"), lastPrefs.bottomButtonBackgroundColor, appearance.bottomButtonBackground),
                AppearanceColorControl(KeyboardAppearancePreferences.BOTTOM_BUTTON_GLYPH, label("لون الأزرار السفلية وأيقوناتها", "Bottom-button and icon color"), lastPrefs.bottomButtonGlyphColor, appearance.bottomButtonGlyph),
            ),
        )
        groups.forEach { (heading, backgroundControl, colorControl) ->
            panel.addView(
                appearanceColorGroup(heading, backgroundControl, colorControl),
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                },
            )
        }
        panel.addView(
            appearanceBackgroundAllToggleCard(),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(62)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        if (lastPrefs.keyboardBackgroundImagePath.isNotBlank() || lastPrefs.keyboardBackgroundColor != null) {
            panel.addView(
                settingCard(SettingCard(
                    "keyboard_background_clear",
                    "×",
                    label("إزالة الخلفية المخصصة", "Remove custom background"),
                    label("العودة إلى خلفية النمط", "Return to the theme background"),
                )),
                LayoutParams(LayoutParams.MATCH_PARENT, dp(62)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
            )
        }
        val resetAppearanceButton = actionButton(
            label("العودة إلى الإعدادات الافتراضية", "Reset appearance to defaults"),
            specialColor,
            textColor,
        ) {
            listener.onUiAction("appearance_reset")
        }.apply {
            contentDescription = label(
                "إعادة ألوان لوحة المفاتيح وخلفيتها إلى الإعدادات الافتراضية",
                "Reset keyboard colors and background to defaults",
            )
        }
        panel.addView(
            resetAppearanceButton,
            LayoutParams(LayoutParams.MATCH_PARENT, dp(46)).apply {
                setMargins(dp(4), dp(9), dp(4), dp(6))
            },
        )
    }

    private fun appearanceBackgroundAllToggleCard(): View {
        val card = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = roundedStroke(keyColor, 14, withAlpha(textColor, 20), dp(1))
            isClickable = true
            isFocusable = true
            contentDescription = label("خلفية لكل شيء", "Background for everything")
        }
        val text = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }
        text.addView(title(label("خلفية لكل شيء", "Background for everything")).apply {
            textSize = 14f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        text.addView(title(label(
            "تطبيق الخلفية على الاقتراحات والأدوات والمفاتيح والأزرار السفلية",
            "Apply this background to suggestions, tools, keys, and bottom buttons",
        )).apply {
            textSize = 11f
            setTextColor(mutedColor)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        card.addView(text, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val toggle = SettingsToggleView(
            lastPrefs.keyboardBackgroundImageAllSurfaces,
            label("خلفية لكل شيء", "Background for everything"),
        ) { enabled ->
            listener.onUiAction(
                "setting",
                "${KeyboardAppearancePreferences.BACKGROUND_IMAGE_ALL_SURFACES}|$enabled",
            )
        }
        card.addView(toggle, LayoutParams(dp(68), dp(52)))
        card.setOnClickListener { toggle.performClick() }
        return card
    }

    private fun appearanceColorGroup(
        heading: String,
        backgroundControl: AppearanceColorControl,
        colorControl: AppearanceColorControl,
    ): View = LinearLayout(context).apply {
        orientation = VERTICAL
        layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        setPadding(dp(9), dp(5), dp(9), dp(6))
        background = roundedStroke(keyColor, 12, withAlpha(textColor, 26), dp(1))
        addView(title(heading).apply {
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(3), 0, dp(3), 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(32)))
        addView(appearanceColorRow(backgroundControl), LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))
        addView(View(context).apply {
            setBackgroundColor(withAlpha(textColor, 28))
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(1)).apply {
            setMargins(dp(4), 0, dp(4), 0)
        })
        addView(appearanceColorRow(colorControl), LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))
    }

    private fun appearanceColorRow(control: AppearanceColorControl): View {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(3), dp(3), dp(3), dp(3))
            isClickable = true
            isFocusable = true
            contentDescription = label("تغيير ${control.title}", "Change ${control.title}")
        }
        val swatch = TextView(context).apply {
            text = if (control.storedColor == Color.TRANSPARENT) "×" else ""
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(if (control.storedColor == Color.TRANSPARENT) textColor else if (isLightColor(control.resolvedColor)) Color.BLACK else Color.WHITE)
            background = roundedStroke(
                if (control.storedColor == Color.TRANSPARENT) Color.TRANSPARENT else control.resolvedColor,
                11,
                if (control.storedColor == Color.TRANSPARENT) mutedColor else withAlpha(textColor, 40),
                dp(1),
            )
            contentDescription = control.storedColor?.let(KeyboardAppearancePreferences::describeColor)
                ?: label("لون النمط الافتراضي", "Theme default color")
        }
        val controlLabel = title(control.title).apply {
            textSize = 14f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        if (isArabic) {
            row.addView(swatch, LayoutParams(dp(36), dp(36)).apply { setMargins(dp(3), 0, dp(3), 0) })
            row.addView(controlLabel, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(7), 0, dp(5), 0) })
        } else {
            row.addView(controlLabel, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(5), 0, dp(7), 0) })
            row.addView(swatch, LayoutParams(dp(36), dp(36)).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        row.setOnClickListener { openAppearanceColorPalette(control) }
        return row
    }

    private fun openAppearanceColorPalette(control: AppearanceColorControl) {
        appearancePaletteControl = control
        appearancePaletteSelectedColor = control.storedColor
        appearancePaletteReturnSubpanel = settingsSubpanel
        settingsSubpanel = if (control.key == KeyboardAppearancePreferences.KEYBOARD_BACKGROUND_COLOR) {
            "appearance_background_palette"
        } else "appearance_color_palette"
        settingsParentSubpanel = null
        renderBody()
    }

    private fun appearanceColorPalettePanel(panel: LinearLayout) {
        val control = appearancePaletteControl ?: run {
            settingsSubpanel = "appearance"
            renderBody()
            return
        }
        settingsSubpanelHeader(panel, control.title) {
            settingsSubpanel = appearancePaletteReturnSubpanel ?: "appearance"
            settingsParentSubpanel = null
            appearancePaletteControl = null
            appearancePaletteSelectedColor = null
            appearancePaletteReturnSubpanel = null
            renderBody()
        }
        val isBackgroundPalette = control.key == KeyboardAppearancePreferences.KEYBOARD_BACKGROUND_COLOR
        data class Choice(val label: String, val value: Int?, val swatch: Int)
        val choices = buildList {
            add(Choice(label("افتراضي", "Default"), null, control.resolvedColor))
            if (!isBackgroundPalette) add(Choice(label("شفاف", "Transparent"), Color.TRANSPARENT, Color.TRANSPARENT))
            if (isBackgroundPalette) {
                KeyboardAppearancePreferences.keyboardBackgroundPalette.forEach { color ->
                    add(Choice(KeyboardAppearancePreferences.describeColor(color), color, color))
                }
            } else listOf(
                "#FF111827", "#FFFFFFFF", "#FFEF4444", "#FFF97316", "#FFFACC15",
                "#FF84CC16", "#FF22C55E", "#FF14B8A6", "#FF06B6D4", "#FF3B82F6",
                "#FF4F46E5", "#FF8B5CF6", "#FFEC4899", "#FFDB2777", "#FFA16207",
                "#FF64748B", "#FF0F172A", "#FFBAE6FD", "#FFBBF7D0", "#FFFDE68A",
            ).forEachIndexed { index, color ->
                val names = listOf(
                    "فحمي", "أبيض", "أحمر", "برتقالي", "أصفر", "ليموني", "أخضر", "تركوازي", "سماوي", "أزرق",
                    "نيلي", "بنفسجي", "وردي", "فوشيا", "بني", "رمادي", "كحلي", "أزرق فاتح", "نعناعي", "ذهبي",
                )
                val englishNames = listOf(
                    "Charcoal", "White", "Red", "Orange", "Yellow", "Lime", "Green", "Teal", "Cyan", "Blue",
                    "Indigo", "Purple", "Pink", "Magenta", "Brown", "Gray", "Navy", "Light blue", "Mint", "Gold",
                )
                val intColor = Color.parseColor(color)
                add(Choice(label(names[index], englishNames[index]), intColor, intColor))
            }
        }
        val grid = GridLayout(context).apply {
            columnCount = if (isBackgroundPalette) 8 else 6
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            alignmentMode = GridLayout.ALIGN_BOUNDS
            useDefaultMargins = false
            setPadding(dp(2), dp(4), dp(2), dp(4))
        }
        val choiceViews = mutableListOf<Pair<TextView, Choice>>()
        fun refreshChoices() {
            choiceViews.forEach { (view, choice) ->
                val selected = appearancePaletteSelectedColor == choice.value
                view.background = roundedStroke(
                    choice.swatch,
                    9,
                    if (selected) accent else withAlpha(textColor, 45),
                    dp(if (selected) 3 else 1),
                )
                view.text = when {
                    choice.value == Color.TRANSPARENT -> "×"
                    choice.value == null -> label("ثيم", "Theme")
                    selected -> "✓"
                    else -> ""
                }
                view.contentDescription = choice.label + if (selected) label("، محدد", ", selected") else ""
                view.setTextColor(
                    if (choice.value == Color.TRANSPARENT) textColor
                    else if (isLightColor(choice.swatch)) Color.BLACK else Color.WHITE,
                )
            }
        }
        choices.forEach { choice ->
            val chip = TextView(context).apply {
                textSize = if (choice.value == null) 9f else 18f
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                contentDescription = choice.label
                setOnClickListener {
                    appearancePaletteSelectedColor = choice.value
                    refreshChoices()
                }
            }
            choiceViews += chip to choice
            grid.addView(
                chip,
                GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED),
                    GridLayout.spec(GridLayout.UNDEFINED),
                ).apply {
                    width = dp(if (isBackgroundPalette) 34 else 36)
                    height = dp(if (isBackgroundPalette) 34 else 36)
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                },
            )
        }
        refreshChoices()
        panel.addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(3), dp(5), dp(3), 0)
        })
        panel.addView(View(context), LayoutParams(LayoutParams.MATCH_PARENT, dp(82)))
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
        val currentAction = if (KeyboardPreferences.undoDeletedTextOnLongPress(target, lastPrefs)) {
            KeyLongPressAction.UNDO_DELETED_TEXT
        } else KeyboardPreferences.longPressAction(target, lastPrefs)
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

        KeyLongPressAction.values().filter {
            (it != KeyLongPressAction.SPEECH_TO_TEXT || target == LongPressKeyTarget.SPACE) &&
                (it != KeyLongPressAction.INSERT_BLANK_LINES || target == LongPressKeyTarget.ENTER) &&
                (it != KeyLongPressAction.OPEN_LANGUAGE_POPUP || target == LongPressKeyTarget.SPACE) &&
                (it != KeyLongPressAction.UNDO_DELETED_TEXT || target.undoPreferenceKey != null)
        }.forEach { action ->
            val selected = action == currentAction
            val caption = when (action) {
                KeyLongPressAction.NONE -> label("لا شيء", "None")
                KeyLongPressAction.DELETE_BEFORE_CURSOR -> label("حذف ما قبل المؤشر", "Delete before cursor")
                KeyLongPressAction.CLEAR_INPUT -> label("تنظيف الكل", "Clear all")
                KeyLongPressAction.INSERT_BLANK_LINES -> label("إدراج أسطر فارغة", "Insert blank lines")
                KeyLongPressAction.SPEECH_TO_TEXT -> label("إملاء الصوت إلى نص (النظام)", "System speech-to-text")
                KeyLongPressAction.PROGRESSIVE_DELETE -> label("حذف تدريجي", "Progressive delete")
                KeyLongPressAction.OPEN_LANGUAGE_POPUP -> label("اختيار لغة لوحة المفاتيح", "Choose keyboard language")
                KeyLongPressAction.UNDO_DELETED_TEXT -> label("تراجع تدريجي عن المحذوف", "Undo deleted text progressively")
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

        if (currentAction == KeyLongPressAction.UNDO_DELETED_TEXT) {
            card.addView(title(label(
                "يبدأ بعد ثانية، ويستعيد حرفًا كل ثانية ما دام الزر مضغوطًا. يبقى الحذف متاحًا لدقيقة.",
                "Starts after one second, then restores one character per second while held. Deletions remain available for one minute.",
            )).apply {
                textSize = 11f
                setTextColor(mutedColor)
                gravity = Gravity.CENTER
                setPadding(dp(3), dp(2), dp(3), dp(4))
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        } else if (currentAction == KeyLongPressAction.OPEN_LANGUAGE_POPUP) {
            card.addView(title(label(
                "اسحب إلى اللغة المطلوبة ثم ارفع إصبعك. تبقى حركة السحب القصيرة على المسافة للتبديل السريع.",
                "Slide to a language and release. A short Space swipe still switches languages quickly.",
            )).apply {
                textSize = 11f
                setTextColor(mutedColor)
                gravity = Gravity.CENTER
                setPadding(dp(3), dp(2), dp(3), dp(4))
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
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
        if (currentAction == KeyLongPressAction.INSERT_BLANK_LINES) {
            val count = lastPrefs.enterBlankLineCount
            val countText = title(label("$count سطرًا في كل دفعة", "$count blank lines per batch")).apply {
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(mutedColor)
            }
            card.addView(countText, LayoutParams(LayoutParams.MATCH_PARENT, dp(28)))
            card.addView(title(label(
                "الضغط المطوّل على Enter يُدرج هذه الكمية بعد ثانية؛ ومع الاستمرار تُضاف دفعة أخرى كل ثانية.",
                "Long-press Enter to insert this amount after one second; continued holding adds another batch every second.",
            )).apply {
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(mutedColor)
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(2), 0, dp(2), dp(3))
            })
            val slider = SeekBar(context).apply {
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                max = KeyLongPressSettings.MAX_BLANK_LINE_COUNT - KeyLongPressSettings.MIN_BLANK_LINE_COUNT
                progress = count - KeyLongPressSettings.MIN_BLANK_LINE_COUNT
                progressTintList = ColorStateList.valueOf(Color.parseColor("#2878F0"))
                thumbTintList = ColorStateList.valueOf(Color.parseColor("#2878F0"))
                progressBackgroundTintList = ColorStateList.valueOf(withAlpha(Color.parseColor("#2878F0"), 70))
            }
            slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                private fun chosenCount(progress: Int) = KeyLongPressSettings.normalizeBlankLineCount(
                    progress + KeyLongPressSettings.MIN_BLANK_LINE_COUNT,
                )
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val chosen = chosenCount(progress)
                    countText.text = label("$chosen سطرًا في كل دفعة", "$chosen blank lines per batch")
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    val chosen = chosenCount(seekBar?.progress ?: 0)
                    listener.onUiAction("setting", "${KeyLongPressSettings.BLANK_LINE_INCREMENT_PREFERENCE_KEY}|$chosen")
                }
            })
            card.addView(slider, LayoutParams(LayoutParams.MATCH_PARENT, dp(42)))
            val countLabels = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            listOf(KeyLongPressSettings.MIN_BLANK_LINE_COUNT, KeyLongPressSettings.MAX_BLANK_LINE_COUNT).forEach { amount ->
                countLabels.addView(title(amount.toString()).apply {
                    textSize = 11f
                    gravity = Gravity.CENTER
                    setTextColor(mutedColor)
                }, LayoutParams(0, dp(22), 1f))
            }
            card.addView(countLabels, LayoutParams(LayoutParams.MATCH_PARENT, dp(22)))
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



    /** صفحة اللهجات: لا تظهر اللهجات في الإعدادات مباشرة، بل بعد الدخول من زر اللهجات. */
    private fun dialectsSettingsPanel(panel: LinearLayout) {
        settingsSubpanelHeader(panel, label("اللهجات", "Dialects")) {
            settingsSubpanel = null
            settingsParentSubpanel = null
            renderBody()
        }
        panel.addView(title(label(
            "العربية العامة تلقائية دائماً، لا تُفعّل ولا تُقفل، وباؤها العامة (بيكتب، بكتب) دائمة. وبقية اللهجات مغلقة افتراضياً، فإذا أردت لهجة معينة ادخل إليها وفعّلها من صفحتها.",
            "General Arabic is always automatic and cannot be turned on or off; its general ba- present is always on. Other dialects are off by default; open one to enable it.",
        )).apply {
            textSize = 12f
            setTextColor(mutedColor)
            setPadding(dp(4), dp(2), dp(4), dp(8))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        for ((id, ar, en, descAr, descEn) in DIALECT_TOGGLES) {
            panel.addView(dialectEntryCard(id, label(ar, en), label(descAr, descEn)), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })
        }
    }

    /** بطاقة اللهجة في القائمة: لا تفعيل من الشاشة مباشرة، بل الدخول إلى صفحة اللهجة. */
    private fun dialectEntryCard(id: String, text: String, description: String): View {
        val card = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundedStroke(keyColor, 14, withAlpha(textColor, 20), dp(1))
            isClickable = true
            isFocusable = true
            contentDescription = text
        }
        card.addView(title(text).apply {
            textSize = 14f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        card.addView(title(description).apply {
            textSize = 12f
            setTextColor(withAlpha(textColor, 170))
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        card.addView(title(
            if (id in lastPrefs.arabicDialects) label("مفعّلة — ادخل للتفاصيل والتفعيل", "Enabled — open for details and activation")
            else label("غير مفعّلة — ادخل للتفاصيل والتفعيل", "Disabled — open for details and activation")
        ).apply {
            textSize = 12f
            setTextColor(accent)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        card.setOnClickListener {
            settingsSubpanel = "dialect_$id"
            settingsParentSubpanel = null
            renderBody()
        }
        return card
    }

    /** صفحة اللهجة: زر التفعيل والشرح التفصيلي وشرح كل سابقة ولاحقة فيها. */
    private fun dialectSettingsPanel(panel: LinearLayout, id: String) {
        val dialect = DIALECT_TOGGLES.firstOrNull { it.id == id } ?: run {
            settingsSubpanel = null
            settingsPanel(panel)
            return
        }
        settingsSubpanelHeader(panel, label(dialect.titleAr, dialect.titleEn)) {
            settingsSubpanel = "dialects"
            settingsParentSubpanel = null
            renderBody()
        }
        panel.addView(
            dialectToggleCard(dialect.id, label("تفعيل اللهجة", "Enable dialect"), label(dialect.descriptionAr, dialect.descriptionEn)),
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
        )
        panel.addView(settingsSectionHeading(label("ما تحصل عليه من هذه اللهجة", "What you get from this dialect")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        panel.addView(title(label(dialect.descriptionAr, dialect.descriptionEn)).apply {
            textSize = 13f
            setPadding(dp(6), dp(2), dp(6), dp(8))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        // كل سابقة ولاحقة وحدها في ملاحظة في إطار مختلف: اسمها ومعناها ومتى تضاف ومتى لا تضاف ومثال.
        for (note in dialect.notes) {
            panel.addView(dialectNoteCard(note), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })
        }
    }

    /** إطار مستقل لشرح سابقة أو لاحقة واحدة من سوابق اللهجة ولواحقها. */
    private fun dialectNoteCard(note: DialectNote): View {
        val card = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundedStroke(keyColor, 14, withAlpha(accent, 90), dp(1))
        }
        card.addView(title(label(note.nameAr, note.nameEn)).apply {
            textSize = 14f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(accent)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        card.addView(title(label(note.bodyAr, note.bodyEn)).apply {
            textSize = 13f
            setPadding(dp(0), dp(4), dp(0), dp(0))
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        return card
    }

    private fun dialectToggleCard(id: String, text: String, description: String): View {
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
        info.addView(title(text).apply {
            textSize = 14f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        info.addView(title(description).apply {
            textSize = 12f
            setTextColor(withAlpha(textColor, 170))
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        val toggle = SettingsToggleView(
            initialChecked = id in lastPrefs.arabicDialects,
            contentDescriptionText = text,
            onCheckedChange = { checked -> listener.onUiAction("setting", "dialect_$id|$checked") },
        )
        card.addView(toggle, LayoutParams(dp(72), dp(48)))
        card.addView(info, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(6), 0, dp(4), 0) })
        card.setOnClickListener { toggle.performClick() }
        return card
    }

    private fun arabicPrefixRuleToggleCard(): View {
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
        info.addView(title(label("اقتراح الكلمة بعد ربع حروفها", "Suggest after a quarter of the letters")).apply {
            textSize = 14f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val toggle = SettingsToggleView(
            initialChecked = lastPrefs.arabicPrefixRule,
            contentDescriptionText = label("اقتراح الكلمة بعد ربع حروفها", "Suggest after a quarter of the letters"),
            onCheckedChange = { checked -> listener.onUiAction("setting", "arabic_prefix_rule|$checked") },
        )
        card.addView(toggle, LayoutParams(dp(72), dp(48)))
        card.addView(info, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(6), 0, dp(4), 0) })
        card.setOnClickListener { toggle.performClick() }
        return card
    }

        /**
     * بطاقة تبديل الألف: في الواجهة الرئيسية بلا مفتاح تفعيل مباشر،
     * النقر عليها يدخل صفحة التفاصيل وهناك يقرأ الشخص ويفعّل إن أراد.
     * والافتراضي مفعّل. داخل صفحة التفاصيل يظهر المفتاح.
     */
    private fun alefSwapToggleCard(showToggle: Boolean = false): View {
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
        info.addView(title(label("تبديل الألف", "Alef swap")).apply {
            textSize = 14f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        info.addView(title(label("انقر الاسم لقراءة التفاصيل: ااا تصبح آ", "Tap the name for details: ااا becomes آ")).apply {
            textSize = 12f
            setTextColor(mutedColor)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        // النقر على الاسم ينتقل إلى صفحة التفاصيل، والمفتاح وحده يفعّل ويوقف.
        info.isClickable = true
        info.isFocusable = true
        info.contentDescription = label("تبديل الألف، انقر لقراءة التفاصيل", "Alef swap, tap for details")
        info.setOnClickListener {
            settingsSubpanel = "alef_swap_details"
            settingsParentSubpanel = null
            renderBody()
        }

        if (showToggle) {
            val toggle = SettingsToggleView(
                initialChecked = lastPrefs.alefSwap,
                contentDescriptionText = label("تبديل الألف", "Alef swap"),
                onCheckedChange = { checked -> listener.onUiAction("setting", "alef_swap|$checked") },
            )
            card.addView(toggle, LayoutParams(dp(72), dp(48)))
            card.addView(info, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(6), 0, dp(4), 0) })
            card.setOnClickListener { toggle.performClick() }
        } else {
            card.addView(title(if (isArabic) "‹" else "›").apply {
                gravity = Gravity.CENTER; textSize = 20f; setTextColor(mutedColor)
            }, LayoutParams(dp(28), LayoutParams.MATCH_PARENT))
            card.addView(info, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(6), 0, dp(4), 0) })
            card.contentDescription = label("تبديل الألف، انقر لقراءة التفاصيل", "Alef swap, tap for details")
            card.setOnClickListener {
                settingsSubpanel = "alef_swap_details"
                settingsParentSubpanel = null
                renderBody()
            }
        }
        return card
    }

    private fun clipboardAutoReturnToggleCard(): View {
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
        info.addView(title(label("الرجوع التلقائي للكيبورد", "Return to keyboard automatically")).apply {
            textSize = 14f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val toggle = SettingsToggleView(
            initialChecked = lastPrefs.clipboardAutoReturn,
            contentDescriptionText = label("الرجوع التلقائي للكيبورد", "Return to keyboard automatically"),
            onCheckedChange = { checked -> listener.onUiAction("setting", "clipboard_auto_return|$checked") },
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

    /** صفحة تفاصيل تبديل الألف: تفتح بالنقر على الاسم في بطاقة الإعدادات. */
    private fun alefSwapDetailsPanel(panel: LinearLayout) {
        settingsSubpanelHeader(panel, label("تبديل الألف", "Alef swap")) {
            settingsSubpanel = null
            settingsParentSubpanel = null
            renderBody()
        }
        panel.addView(alefSwapToggleCard(showToggle = true), LayoutParams(LayoutParams.MATCH_PARENT, dp(74)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })
        val notes = listOf(
            DialectNote(
                "ااا — الألف الممدودة آ", "ااا — the madda alif آ",
                "الألف الممدودة آ تساوي ثلاثة ألف لا اثنين. فإذا كتبت ا ثم ا ثم ا صارت آ، وتبقى اا كما هي بلا تبديل. مثال: ااامن تصبح آمن، ومراااة تصبح مرآة.",
                "The madda alif آ equals three alifs, not two. Typing ا then ا then ا becomes آ, while اا stays as it is. Example: ااامن becomes آمن.",
            ),
            DialectNote(
                "ءء — الهمزة تحت الألف إ", "ءء — hamza below alif إ",
                "إذا كتبت ء ثم ء صارت إ. مثال: ءءسلام تصبح إسلام.",
                "Typing ء then ء becomes إ. Example: ءءسلام becomes إسلام.",
            ),
            DialectNote(
                "ووو — الواو التي عليها همزة ؤ", "ووو — waw with hamza ؤ",
                "الواو التي عليها همزة ؤ تكتب بثلاث واوات: إذا كتبت و ثم و ثم و صارت ؤ، وتبقى وو كما هي بلا تبديل. مثال: مووومن تصبح مؤمن، وروووس تصبح رؤوس.",
                "The waw with hamza ؤ is typed with three waws: و then و then و becomes ؤ, while وو stays as it is. Example: مووومن becomes مؤمن.",
            ),
            DialectNote(
                "ىى — الألف المقصورة التي عليها همزة ئ", "ىى — alif maqsura with hamza ئ",
                "الألف المقصورة مرتين تساوي ألفاً مقصورة عليها همزة: إذا كتبت ى ثم ى صارت ئ. مثال: شيىى تصبح شيئ، ورىىيس تصبح رئيس.",
                "Alif maqsura twice equals alif maqsura with hamza: typing ى then ى becomes ئ. Example: شيىى becomes شيئ.",
            ),
            DialectNote(
                "متى يعمل التبديل", "When the swap applies",
                "يعمل أثناء الكتابة العربية فقط، ويمكن إيقافه من المفتاح أعلاه فتبقى الحروف كما كتبتها تماماً.",
                "It applies while typing Arabic only, and can be turned off with the switch above so letters stay exactly as typed.",
            ),
        )
        for (note in notes) {
            panel.addView(dialectNoteCard(note), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })
        }
    }

    /** قسم الخط: قائمة خطوط عربية وقائمة خطوط لاتينية فقط، كل صف معاينة حية بالخط نفسه. */
    private fun fontsSettingsPanel(panel: LinearLayout) {
        settingsSubpanelHeader(panel, label("الخط", "Font")) {
            settingsSubpanel = null
            settingsParentSubpanel = null
            renderBody()
        }
        panel.addView(title(label(
            "الخط العربي يطبق على العربية، واللاتيني على التركية وكل لغة لاتينية، في حروف المفاتيح والاقتراحات وزر المسافة واللغة المكتوبة فيه والأرقام والرموز.",
            "The Arabic font applies to Arabic and the Latin font to Turkish and every Latin language, on key letters, suggestions, the Space bar and its language name, numbers and symbols.",
        )).apply {
            textSize = 12f
            setTextColor(mutedColor)
            setPadding(dp(6), dp(2), dp(6), dp(8))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        panel.addView(settingsSectionHeading(label("الخطوط العربية", "Arabic fonts")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        KeyboardFonts.arabicOptions.forEach { option ->
            panel.addView(
                fontOptionRow(option, KeyboardFonts.ARABIC_PREFERENCE_KEY, option.id == lastPrefs.arabicFont, "ألف با تا"),
                LayoutParams(LayoutParams.MATCH_PARENT, dp(70)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
            )
        }
        panel.addView(settingsSectionHeading(label("الخطوط اللاتينية", "Latin fonts")), LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        KeyboardFonts.latinOptions.forEach { option ->
            panel.addView(
                fontOptionRow(option, KeyboardFonts.LATIN_PREFERENCE_KEY, option.id == lastPrefs.latinFont, "ABC"),
                LayoutParams(LayoutParams.MATCH_PARENT, dp(70)).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) },
            )
        }
    }

    private fun fontOptionRow(
        option: KeyboardFonts.FontOption,
        preferenceKey: String,
        selected: Boolean,
        sample: String,
    ): View {
        val previewTypeface = KeyboardFonts.previewTypeface(context, option, lastPrefs.fontWeight)
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = roundedStroke(keyColor, 12, if (selected) accent else withAlpha(textColor, 20), dp(if (selected) 2 else 1))
            isClickable = true
            isFocusable = true
            contentDescription = label(option.nameAr, option.nameEn) +
                if (selected) label("، محدد", ", selected") else ""
            setOnClickListener { listener.onUiAction("setting", "$preferenceKey|${option.id}") }
        }
        val info = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }
        info.addView(title(label(option.nameAr, option.nameEn)).apply {
            textSize = 14f
            typeface = previewTypeface
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        info.addView(title(sample).apply {
            textSize = 16f
            typeface = previewTypeface
            setTextColor(mutedColor)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        row.addView(info, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        if (selected) row.addView(title("✓").apply {
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(accent)
            gravity = Gravity.CENTER
        }, LayoutParams(dp(26), LayoutParams.MATCH_PARENT))
        return row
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
        info.addView(title(label("الحجم، التباعد", "Size, spacing")).apply {
            textSize = 12f
            setTextColor(mutedColor)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        card.addView(info, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
        card.addView(title(if (isArabic) "‹" else "›").apply { gravity = Gravity.CENTER; textSize = 20f }, LayoutParams(dp(28), dp(42)))
        return card
    }

    private fun keyboardLanguagesEntryCard(): View {
        val names = lastPrefs.enabledKeyboardLanguages.mapNotNull { id ->
            Lang.values().firstOrNull { it.id == id }?.let(::displayLanguageName)
        }
        return settingCard(SettingCard("languages", "◎", label("لغات لوحة المفاتيح", "Keyboard languages"), names.joinToString(if (isArabic) "، " else ", ")))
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
        val defaultName = Lang.values().firstOrNull { it.id == lastPrefs.defaultLanguage }?.let(::displayLanguageName)
            ?: displayLanguageName(Lang.EN)
        panel.addView(
            settingCard(SettingCard("default_language", "◎", label("اللغة الافتراضية", "Default language"), defaultName)),
            LayoutParams(LayoutParams.MATCH_PARENT, dp(82)).apply { setMargins(dp(4), dp(3), dp(4), dp(6)) },
        )
        panel.addView(keyboardLanguageListCard(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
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
        val enabledIds = lastPrefs.enabledKeyboardLanguages
        val availableIds = lastPrefs.availableKeyboardLanguages
        val groups = LanguagePackActivationPolicy.groups(enabledIds, availableIds)
        val heading = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
        }
        heading.addView(title(label("لغات لوحة المفاتيح", "Keyboard languages")).apply {
            textSize = 14f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }, LayoutParams(0, dp(34), 1f))
        heading.addView(title("${groups.activeIds.size}/${KeyboardLanguagePolicy.MAX_ENABLED_LANGUAGES}").apply {
            textSize = 12f
            setTextColor(mutedColor)
            gravity = Gravity.CENTER
        }, LayoutParams(dp(44), dp(34)))
        card.addView(heading, LayoutParams(LayoutParams.MATCH_PARENT, dp(36)))

        fun addLanguageGroup(groupTitle: String, languageIds: List<String>, activeGroup: Boolean) {
            val group = LinearLayout(context).apply {
                orientation = VERTICAL
                layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                setPadding(dp(7), dp(5), dp(7), dp(7))
                background = roundedStroke(panelColor, 12, withAlpha(textColor, 28), dp(1))
            }
            group.addView(title(groupTitle).apply {
                textSize = 12f
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
                setTextColor(if (activeGroup) accent else mutedColor)
                setPadding(dp(3), 0, dp(3), dp(4))
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(30)))
            if (languageIds.isEmpty()) {
                group.addView(title(label("لا توجد لغات هنا الآن.", "No languages here right now.")).apply {
                    textSize = 12f
                    setTextColor(mutedColor)
                    setPadding(dp(5), dp(4), dp(5), dp(4))
                }, LayoutParams(LayoutParams.MATCH_PARENT, dp(36)))
            }
            languageIds.mapNotNull { id -> Lang.values().firstOrNull { it.id == id } }.forEach { language ->
                val selected = language.id in enabledIds
                val isDefault = language.id == lastPrefs.defaultLanguage
                val localizedName = displayLanguageName(language)
                val row = LinearLayout(context).apply {
                    orientation = HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    setPadding(dp(7), dp(2), dp(7), dp(2))
                    background = roundedStroke(keyColor, 10, if (selected) withAlpha(accent, 110) else withAlpha(textColor, 18), dp(1))
                }
                lateinit var toggle: SettingsToggleView
                fun changeSelection() {
                    val updated = KeyboardLanguagePolicy.toggleEnabled(
                        enabledIds, language.id, lastPrefs.defaultLanguage, availableIds,
                    )
                    if (updated != enabledIds) {
                        listener.onUiAction("setting", "enabled_keyboard_languages|${updated.joinToString(",")}")
                    } else {
                        toggle.setCheckedSilently(selected)
                    }
                }
                val canChange = selected || enabledIds.size < KeyboardLanguagePolicy.MAX_ENABLED_LANGUAGES
                toggle = SettingsToggleView(
                    initialChecked = selected,
                    contentDescriptionText = label(
                        "${if (selected) "إيقاف" else "تفعيل"} $localizedName",
                        "${if (selected) "Turn off" else "Enable"} $localizedName",
                    ),
                    onCheckedChange = { _ -> changeSelection() },
                ).apply {
                    isEnabled = canChange
                    alpha = if (canChange) 1f else 0.5f
                }
                row.addView(toggle, LayoutParams(dp(68), dp(48)))
                val suffix = if (isDefault) label(" · افتراضية", " · default") else ""
                row.addView(title(localizedName + suffix).apply {
                    textSize = 14f
                    gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
                    textAlignment = View.TEXT_ALIGNMENT_GRAVITY
                }, LayoutParams(0, dp(42), 1f))
                row.setOnClickListener { if (toggle.isEnabled) toggle.performClick() }
                group.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(56)).apply {
                    setMargins(0, dp(2), 0, dp(2))
                })
            }
            card.addView(group, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, dp(3), 0, dp(4))
            })
        }

        addLanguageGroup(label("اللغات المفعّلة", "Active languages"), groups.activeIds, activeGroup = true)
        addLanguageGroup(label("اللغات المتاحة", "Available languages"), groups.availableIds, activeGroup = false)
        card.addView(title(label(
            "بدّل المفتاح لنقل اللغة بين الإطارين. تبقى بياناتها المضمّنة وسياق التعلّم محفوظين، وتُحمّل الاقتراحات محليًا في الخلفية عند تفعيلها.",
            "Use the switch to move a language between the two groups. Its bundled data and learning stay saved; suggestions load locally in the background when enabled.",
        )).apply {
            textSize = 11f
            setTextColor(mutedColor)
            setPadding(dp(2), dp(6), dp(2), 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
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
            "تضم الحزمة 50,000 مدخل ياباني أساسي و16,000 صيغة تصريفية مختارة إضافية. يحتوي كل سطح اقتراح على كانجي واحد على الأقل؛ وتُستبعد الأسطح التي تقتصر على الكانا أو اللاتينية. قراءات الهيراغانا مشتقة من JMdict، والانتقاء يستفيد من بيانات التكرار في Wordfreq ومن القوائم التعليمية والموضوعية في NINJAL. لا تتضمن الحزمة تعريفات أو شروحًا أو أمثلة أو جملًا. بيانات JMdict وWordfreq وفق CC BY-SA 4.0، وبيانات NINJAL وفق CC BY 4.0؛ وقد أُرفقت إشعارات كل مصدر وتراخيصه.",
            "This pack contains 50,000 Japanese base entries and 16,000 additional selected inflected forms. Every suggested surface contains at least one kanji; kana-only and Latin-only surfaces are excluded. Hiragana readings come from JMdict; selection uses Wordfreq frequency data and NINJAL educational and topical lists. The pack includes no definitions, glosses, examples, or sentences. JMdict and Wordfreq data are under CC BY-SA 4.0; NINJAL data is under CC BY 4.0. Source notices and license texts are bundled.",
        )).apply {
            textSize = 13f
            gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val links = listOf(
            label("مشروع JMdict", "JMdict project") to "https://www.edrdg.org/wiki/index.php/JMdict-EDICT_Dictionary_Project",
            label("ترخيص EDRDG", "EDRDG license statement") to "https://www.edrdg.org/edrdg/licence.html",
            label("قاعدة المفردات التعليمية من NINJAL", "NINJAL basic-vocabulary database") to "https://mmsrv.ninjal.ac.jp/brfvep/en/index.html",
            label("Wordfreq (GitHub)", "Wordfreq (GitHub)") to "https://github.com/rspeer/wordfreq",
            label("ترخيص Creative Commons CC BY-SA 4.0", "Creative Commons CC BY-SA 4.0 license") to "https://creativecommons.org/licenses/by-sa/4.0/",
            label("ترخيص Creative Commons CC BY 4.0", "Creative Commons CC BY 4.0 license") to "https://creativecommons.org/licenses/by/4.0/",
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
                "keyboard_background_pick" -> listener.onUiAction("keyboard_background_pick")
                "keyboard_background_color" -> openAppearanceColorPalette(
                    AppearanceColorControl(
                        KeyboardAppearancePreferences.KEYBOARD_BACKGROUND_COLOR,
                        label("لون الخلفية", "Background color"),
                        lastPrefs.keyboardBackgroundColor,
                        lastPrefs.keyboardBackgroundColor ?: colors.background,
                    ),
                )
                "keyboard_background_clear" -> listener.onUiAction("keyboard_background_clear")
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

        if (key == "theme") {
            themeSections(panel)
            return
        }
        optionRows(panel, key, settingOptions(key))
        // مساحة حتى لا يغطي زر «تم» العائم آخر صوت.
        if (key == KeySounds.PREFERENCE_KEY) panel.addView(View(context), LayoutParams(LayoutParams.MATCH_PARENT, dp(64)))
    }

    /** المظاهر في ثلاثة أطر: الحروف الملونة أولاً، ثم الصافية، ثم المجمّعة. */
    private fun themeSections(panel: LinearLayout) {
        val all = settingOptions("theme")
        val colored = KeyboardDesignThemes.clean.map { it.id }.toSet()
        val grouped = KeyboardDesignThemes.all.map { it.id }.toSet()
        listOf(
            label("خلفيات حروف ملونة", "Colored letters") to all.filter { it.first in colored },
            label("خلفيات صافية", "Plain backgrounds") to all.filter { it.first !in colored && it.first !in grouped },
            label("خلفيات الحروف المجمّعة", "Grouped letters") to all.filter { it.first in grouped },
        ).forEach { (heading, options) ->
            val frame = LinearLayout(context).apply {
                orientation = VERTICAL
                layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                setPadding(dp(4), dp(4), dp(4), dp(4))
                background = roundedStroke(Color.TRANSPARENT, 16, withAlpha(textColor, 90), dp(1))
            }
            frame.addView(title(heading).apply {
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(36)))
            optionRows(frame, "theme", options)
            panel.addView(frame, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, dp(4), 0, dp(8))
            })
        }
    }

    private fun optionRows(panel: LinearLayout, key: String, options: List<Pair<String, String>>) {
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
            // المظهر والأصوات تبقى شاشتهما مفتوحة للتجربة حتى يخرج المستخدم بنفسه.
            if (key != "theme" && key != KeySounds.PREFERENCE_KEY) {
                settingsSubpanel = settingsParentSubpanel
                settingsParentSubpanel = null
            }
            if (key == KeySounds.PREFERENCE_KEY) KeySounds.preview(context, value)
            listener.onUiAction("setting", "$key|$value")
        }
        return tile
    }

    private fun settingHeading(key: String): String = when (key) {
        "default_language" -> label("اللغة الافتراضية", "Default language")
        "app_language" -> label("لغة التطبيق", "App language")
        ClipboardHistoryCapacity.PREFERENCE_KEY -> label("مساحة الحافظة", "Clipboard capacity")
        "font_size" -> label("حجم الأحرف", "Letter size")
        "font_weight" -> label("سمك الأحرف", "Letter weight")
        "key_gap" -> label("تباعد المفاتيح", "Key spacing")
        "theme" -> label("المظهر", "Theme")
        KeySounds.PREFERENCE_KEY -> label("أصوات المفاتيح", "Key sounds")
        SmartAssistant.PREFERENCE_KEY -> label("المساعد الذكي", "Smart assistant")
        else -> key
    }

    private fun settingOptions(key: String): List<Pair<String, String>> = when (key) {
        SmartAssistant.PREFERENCE_KEY -> SmartAssistant.values().map { it.id to it.title }
        ClipboardHistoryCapacity.PREFERENCE_KEY -> listOf(
            "10" to label("10 عناصر", "10 items"),
            "100" to label("100 عنصر", "100 items"),
            "1000" to label("1000 عنصر", "1000 items"),
            ClipboardHistoryCapacity.UNLIMITED.toString() to label("بلا حدود", "Unlimited"),
        )
        "default_language" -> lastPrefs.enabledKeyboardLanguages.mapNotNull { id ->
            Lang.values().firstOrNull { it.id == id }?.let { it.id to displayLanguageName(it) }
        }
        "app_language" -> listOf(
            "ar" to label("العربية", "Arabic"),
            "en" to label("الإنجليزية", "English"),
            "system" to label("النظام", "System"),
        )
        "font_size" -> listOf("16" to label("صغير", "Small"), "19" to label("متوسط", "Medium"), "22" to label("كبير", "Large"), "25" to label("كبير جداً", "Extra large"))
        "font_weight" -> listOf("300" to label("رفيع", "Thin"), "400" to label("عادي", "Regular"), "700" to label("عريض", "Bold"))
        "key_gap" -> listOf("2" to label("ضيق", "Tight"), "4" to label("متوسط", "Medium"), "8" to label("واسع", "Wide"))
        KeySounds.PREFERENCE_KEY -> KeySounds.options.map { (id, ar, en) -> id to label(ar, en) }
        "theme" -> listOf(
            "yaman" to label("يمنية مزخرفة", "Decorated Yemeni"),
            "" to label("تلقائي", "Auto"), "light" to label("فاتح", "Light"), "dark" to label("داكن", "Dark"),
            "ocean" to label("أزرق محيطي", "Ocean blue"), "ruby" to label("أحمر ياقوتي", "Ruby red"),
            "midnight" to label("أزرق ليلي", "Midnight blue"), "rose" to label("وردي", "Rose"),
            "emerald" to label("أخضر زمردي", "Emerald"), "mint" to label("أخضر نعناعي", "Mint"),
            "violet" to label("بنفسجي", "Violet"), "gold" to label("ذهبي", "Gold"),
            "sunset" to label("برتقالي غروب", "Sunset orange"), "graphite" to label("فحمي فيروزي", "Graphite teal"),
        ) + KeyboardDesignThemes.options(::label)
        else -> emptyList()
    }

    private fun settingCurrent(key: String): String = when (key) {
        ClipboardHistoryCapacity.PREFERENCE_KEY -> lastPrefs.clipboardHistoryLimit.toString()
        "default_language" -> lastPrefs.defaultLanguage
        "app_language" -> lastPrefs.appLanguage
        "font_size" -> lastPrefs.fontSize.toString()
        "font_weight" -> lastPrefs.fontWeight.toString()
        "key_gap" -> lastPrefs.keyGap.toString()
        "theme" -> lastPrefs.theme
        KeySounds.PREFERENCE_KEY -> lastPrefs.keySound
        SmartAssistant.PREFERENCE_KEY -> lastPrefs.smartAssistant
        else -> ""
    }

    private fun clipboardCapacityLabel(limit: Int): String = if (limit == ClipboardHistoryCapacity.UNLIMITED) {
        label("بلا حدود", "Unlimited")
    } else {
        label("$limit عناصر", "$limit items")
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
    private fun keySoundLabel(id: String) =
        settingOptions(KeySounds.PREFERENCE_KEY).firstOrNull { it.first == id }?.second ?: label("بلا صوت", "No sound")
    private fun themeLabel(id: String) = settingOptions("theme").firstOrNull { it.first == id }?.second ?: label("تلقائي", "Auto")

    private fun themeSwatch(id: String, selected: Boolean): GradientDrawable {
        val pair = when (id) {
            "", "yaman" -> Color.parseColor("#F4EDDE") to Color.parseColor("#A9742C")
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
            // في الإعدادات الكاملة تكتب اللوحة الفعلية، وفي خدمة
            // اللوحة تكتب اللوحة الظاهرة نفسها بلا لوحة ثانية.
            showSoftInputOnFocus = fullScreenSettingsMode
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
        val popup = PopupWindow(
            content, popupWidth, LayoutParams.WRAP_CONTENT, fullScreenSettingsMode,
        ).apply {
            isOutsideTouchable = false
            if (fullScreenSettingsMode) {
                inputMethodMode = PopupWindow.INPUT_METHOD_NEEDED
            }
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
        showRealKeyboardFor(input)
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
                            if (!fullScreenSettingsMode) body.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(heightPreview * keyboardLayout.rows.size + lastPrefs.keyGap * (keyboardLayout.rows.size - 1) + 8 + 96))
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

    internal fun showClipboardDeleteConfirmation() {
        if (selectedPanel != "clip") return
        dismissClipboardDeleteConfirmation()
        val overlay = FrameLayout(context).apply {
            setBackgroundColor(withAlpha(Color.BLACK, 112))
            isClickable = true
            isFocusable = true
            setOnClickListener { }
        }
        val dialog = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = rounded(panelColor, 16)
            elevation = dp(8).toFloat()
        }
        dialog.addView(TextView(context).apply {
            text = label("هل تريد حذف جميع العناصر؟", "Delete all clipboard items?")
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(textColor)
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))
        val buttons = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        buttons.addView(actionButton(label("تراجع", "Cancel"), Color.rgb(43, 145, 75), Color.WHITE) {
            dismissClipboardDeleteConfirmation()
        }, LayoutParams(0, dp(42), 1f).apply { setMargins(dp(2), dp(4), dp(4), 0) })
        buttons.addView(actionButton(label("نعم", "Yes"), Color.rgb(202, 49, 55), Color.WHITE) {
            dismissClipboardDeleteConfirmation()
            listener.onUiAction("clip_delete_all_confirmed")
        }, LayoutParams(0, dp(42), 1f).apply { setMargins(dp(4), dp(4), dp(2), 0) })
        dialog.addView(buttons, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))
        overlay.addView(dialog, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            setMargins(dp(28), 0, dp(28), 0)
        })
        body.addView(overlay, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        clipboardDeleteConfirmationOverlay = overlay
    }

    internal fun dismissClipboardDeleteConfirmation(): Boolean {
        val overlay = clipboardDeleteConfirmationOverlay ?: return false
        (overlay.parent as? ViewGroup)?.removeView(overlay)
        clipboardDeleteConfirmationOverlay = null
        return true
    }

    /**
     * ترويسة الحافظة: حذف الكل وحقل البحث. تُبنى مرة وتثبت فوق
     * منطقة التمرير، فإعادة بناء صفوف النتائج عند أول حرف بحث لا
     * تمسها، ويبقى الحقل ظاهراً بنصه وتركيزه والنتائج تحته.
     */
    private fun ensureClipboardHeader(): LinearLayout {
        clipboardHeaderView?.let { existing ->
            (existing.parent as? ViewGroup)?.removeView(existing)
            return existing
        }
        var clipboardSearchWasFocusedOnTouchDown = false
        val headerActions = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val deleteAllButton = actionButton(label("حذف الكل", "Delete all"), Color.rgb(202, 49, 55), Color.WHITE) {
            listener.onUiAction("clip_delete_all")
        }.apply {
            isEnabled = !clipboardHistoryLoading
            alpha = if (clipboardHistoryLoading) 0.55f else 1f
        }
        clipboardDeleteAllButton = deleteAllButton
        headerActions.addView(deleteAllButton, LayoutParams(0, dp(42), 1f).apply { setMargins(dp(2), dp(2), dp(4), dp(6)) })
        val searchInput = EditText(context).apply {
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL or if (isArabic) Gravity.RIGHT else Gravity.LEFT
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
            isCursorVisible = clipboardSearchFocused
            setTextColor(textColor)
            setHintTextColor(mutedColor)
            hint = label("ابحث في النصوص المنسوخة...", "Search copied text...")
            background = roundedStroke(keyColor, 12, withAlpha(specialColor, 70), dp(1))
            setText(clipboardSearchQuery)
            setOnFocusChangeListener { _, hasFocus ->
                if (rebuildingClipboardPanel) {
                    isCursorVisible = hasFocus
                    return@setOnFocusChangeListener
                }
                clipboardSearchFocused = hasFocus
                clipboardSearchActive = hasFocus
                isCursorVisible = hasFocus
                listener.onUiAction(if (hasFocus) "clipboard_search_open" else "clipboard_search_close")
            }
            setOnTouchListener { _, event ->
                if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                    clipboardSearchWasFocusedOnTouchDown = clipboardSearchFocused
                }
                false
            }
            setOnClickListener {
                val wasAlreadySearching = clipboardSearchWasFocusedOnTouchDown && clipboardSearchFocused
                clipboardSearchWasFocusedOnTouchDown = false
                if (wasAlreadySearching) submitClipboardSearch()
            }
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) {
                    clipboardSearchQuery = s?.toString().orEmpty()
                    renderClipboardRows(clipboardRowsContainer)
                    renderedClipboardSearchQuery = clipboardSearchQuery
                    listener.onUiAction("clipboard_search_changed", JSONObject().put("query", clipboardSearchQuery).toString())
                }
            })
            doOnNextLayout {
                if (clipboardSearchFocused) {
                    requestFocus()
                    isCursorVisible = true
                    setSelection(text.length)
                }
            }
        }
        clipboardSearchInput = searchInput
        headerActions.addView(searchInput, LayoutParams(0, dp(42), 2f).apply {
            setMargins(dp(4), dp(2), dp(2), dp(6))
        })
        headerActions.setPadding(dp(6), dp(4), dp(6), 0)
        headerActions.minimumHeight = dp(50)
        clipboardHeaderView = headerActions
        return headerActions
    }

    private fun clipboardPanel(panel: LinearLayout) {
        val rows = LinearLayout(context).apply { orientation = VERTICAL }
        clipboardRowsContainer = rows
        panel.addView(rows, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        renderClipboardRows(rows)
    }

    private fun dispatchClipboardPaste(index: Int) {
        listener.onUiAction("clip_paste", index.toString())
    }

    private fun ensureNormalizedClipboardTexts() {
        if (normalizedClipboardRowsSource !== lastClipRows) {
            normalizedClipboardTexts = ClipboardSearchPolicy.normalizedTexts(lastClipRows)
            normalizedClipboardRowsSource = lastClipRows
        }
    }

    private fun updateClipboardRowVisibility() {
        if (clipboardRowViews.isEmpty()) return
        ensureNormalizedClipboardTexts()
        val query = ClipboardSearchPolicy.normalizedQuery(clipboardSearchQuery)
        var hasMatches = false
        clipboardRowViews.forEachIndexed { index, row ->
            val matches = ClipboardSearchPolicy.matchesNormalizedText(normalizedClipboardTexts[index], query)
            hasMatches = hasMatches || matches
            val visibility = if (matches) View.VISIBLE else View.GONE
            if (row.visibility != visibility) row.visibility = visibility
        }
        // لا زر «المزيد» أثناء البحث؛ البحث يشمل الحافظة كلها.
        clipboardMoreButton?.visibility = if (query.isEmpty()) View.VISIBLE else View.GONE
        val noResultsVisibility = if (hasMatches) View.GONE else View.VISIBLE
        if (clipboardNoResultsView?.visibility != noResultsVisibility) {
            clipboardNoResultsView?.visibility = noResultsVisibility
        }
    }

    private fun renderClipboardRows(panel: LinearLayout?) {
        panel ?: return
        if (clipboardRowViewsPanel === panel && clipboardRowViewsSource === lastClipRows &&
            renderedClipboardHasMore == clipboardHasMore &&
            renderedClipboardHistoryLoading == clipboardHistoryLoading
        ) {
            updateClipboardRowVisibility()
            return
        }
        panel.removeAllViews()
        clipboardRowViewsPanel = panel
        clipboardRowViewsSource = lastClipRows
        clipboardMoreButton = null
        clipboardRowViews = emptyList()
        clipboardNoResultsView = null
        if (lastClipRows.isEmpty()) {
            if (clipboardHistoryLoading) {
                panel.addView(TextView(context).apply {
                    text = label("جارٍ تحميل الحافظة…", "Loading clipboard…")
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setTextColor(mutedColor)
                }, LayoutParams(LayoutParams.MATCH_PARENT, dp(72)))
                return
            }
            val emptyText = if (clipboardUndoPending) {
                label(
                    "يمكنك التراجع خلال ساعة. إذا ضغطت «حذف الآن» أو انتهت المهلة، فسيُحذف المحتوى ولن تتمكن من استعادته نهائيًا.",
                    "You can undo this deletion for one hour. If you choose Delete now or the time runs out, the items will be deleted permanently and cannot be restored.",
                )
            } else {
                label("تُحفظ النصوص المنسوخة تلقائيًا عندما يسمح Android. الصور والمحتوى غير النصي لا يظهران هنا.", "Copied text is saved automatically when Android allows it. Images and non-text items are not shown here.")
            }
            panel.addView(TextView(context).apply {
                text = emptyText
                textSize = if (clipboardUndoPending) 14f else 13f
                gravity = Gravity.CENTER
                setTextColor(if (clipboardUndoPending) textColor else mutedColor)
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(if (clipboardUndoPending) 124 else 72)))
            if (clipboardUndoPending) addClipboardUndoActions(panel)
            return
        }
        ensureNormalizedClipboardTexts()
        val query = ClipboardSearchPolicy.normalizedQuery(clipboardSearchQuery)
        var hasMatches = false
        val rowViews = ArrayList<View>(lastClipRows.size)
        val searchMode = clipboardSearchQuery.isNotBlank()
        lastClipRows.forEachIndexed { index, (text, pinned) ->
            val matches = ClipboardSearchPolicy.matchesNormalizedText(normalizedClipboardTexts[index], query)
            hasMatches = hasMatches || matches
            val card = LinearLayout(context).apply {
                orientation = VERTICAL
                layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                setPadding(dp(7), dp(2), dp(7), dp(2))
                background = rounded(keyColor, 9)
                visibility = if (matches) View.VISIBLE else View.GONE
            }
            val itemRow = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                if (searchMode) {
                    isClickable = true
                    isFocusable = false
                    contentDescription = label("لصق النص المنسوخ", "Paste copied text")
                    setOnClickListener { listener.onUiAction("clip_paste", index.toString()) }
                }
            }
            val pin = TextView(context).apply { this.text = if (pinned) "📌" else ""; gravity = Gravity.CENTER; setTextColor(textColor) }
            itemRow.addView(pin, LayoutParams(dp(26), dp(30)))
            val expandedText = expandedClipTextIndex == index
            val value = TextView(context).apply {
                this.text = text
                textSize = 14f
                setTextColor(textColor)
                maxLines = if (expandedText) Int.MAX_VALUE else 1
                ellipsize = if (expandedText) null else android.text.TextUtils.TruncateAt.END
                gravity = if (isArabic) Gravity.RIGHT or Gravity.CENTER_VERTICAL else Gravity.LEFT or Gravity.CENTER_VERTICAL
                minHeight = dp(30)
                if (!searchMode) setOnClickListener { dispatchClipboardPaste(index) }
            }
            itemRow.addView(value, LayoutParams(
                0,
                if (expandedText) LayoutParams.WRAP_CONTENT else dp(30),
                1f,
            ).apply { setMargins(dp(3), 0, dp(3), 0) })
            val menu = actionButton("⋮", specialColor, textColor) { expandedClipIndex = if (expandedClipIndex == index) null else index; renderBody() }
            menu.isEnabled = !clipboardHistoryLoading
            itemRow.addView(menu, LayoutParams(dp(38), dp(30)).apply { setMargins(dp(2), 0, dp(2), 0) })
            val delete = actionButton("×", Color.TRANSPARENT, textColor) { listener.onUiAction("clip_delete", index.toString()) }
            delete.isEnabled = !clipboardHistoryLoading
            itemRow.addView(delete, LayoutParams(dp(34), dp(30)))
            val expand = TextView(context).apply {
                this.text = if (expandedText) "⌃" else "⌄"
                textSize = 22f
                gravity = Gravity.CENTER
                includeFontPadding = false
                setTextColor(textColor)
                visibility = if (expandedText) View.VISIBLE else View.GONE
                contentDescription = label("توسيع النص المنسوخ", "Expand copied text")
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    expandedClipTextIndex = if (expandedClipTextIndex == index) null else index
                    renderBody()
                }
            }
            fun updateExpandVisibility() {
                val layout = value.layout
                val hasHiddenText = layout != null &&
                    (0 until layout.lineCount).any { layout.getEllipsisCount(it) > 0 }
                val shouldShow = expandedClipTextIndex == index || hasHiddenText
                val nextVisibility = if (shouldShow) View.VISIBLE else View.GONE
                if (expand.visibility != nextVisibility) expand.visibility = nextVisibility
                val nowExpanded = expandedClipTextIndex == index
                expand.text = if (nowExpanded) "⌃" else "⌄"
                expand.contentDescription = if (nowExpanded) {
                    label("طي النص المنسوخ", "Collapse copied text")
                } else {
                    label("توسيع النص المنسوخ", "Expand copied text")
                }
            }
            value.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateExpandVisibility() }
            value.post { updateExpandVisibility() }
            itemRow.addView(expand, LayoutParams(dp(28), dp(30)))
            card.addView(itemRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            if (expandedClipIndex == index) {
                val actions = LinearLayout(context).apply { orientation = HORIZONTAL; layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR }
                actions.addView(actionButton(label("لصق", "Paste"), specialColor, textColor) { dispatchClipboardPaste(index) }, LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(3), dp(2), 0) })
                actions.addView(actionButton(label("حذف", "Delete"), specialColor, textColor) { listener.onUiAction("clip_delete", index.toString()) }.apply { isEnabled = !clipboardHistoryLoading }, LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(3), dp(2), 0) })
                actions.addView(actionButton(if (pinned) label("إلغاء التثبيت", "Unpin") else label("تثبيت في الأعلى", "Pin to top"), specialColor, textColor) { listener.onUiAction("clip_pin", index.toString()) }.apply { isEnabled = !clipboardHistoryLoading }, LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(3), dp(2), 0) })
                card.addView(actions)
            }
            panel.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, dp(4)) })
            rowViews += card
        }
        clipboardRowViews = rowViews
        clipboardNoResultsView = TextView(context).apply {
            text = label("لا توجد نصوص منسوخة تطابق البحث.", "No copied text matches this search.")
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(mutedColor)
            visibility = if (hasMatches) View.GONE else View.VISIBLE
        }
        panel.addView(clipboardNoResultsView, LayoutParams(LayoutParams.MATCH_PARENT, dp(72)))
        if (clipboardUndoPending) {
            panel.addView(TextView(context).apply {
                text = label(
                    "يمكنك التراجع خلال ساعة. إذا ضغطت «حذف الآن» أو انتهت المهلة، فسيُحذف المحتوى ولن تتمكن من استعادته نهائيًا.",
                    "You can undo this deletion for one hour. If you choose Delete now or the time runs out, the items will be deleted permanently and cannot be restored.",
                )
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(textColor)
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(92)))
            addClipboardUndoActions(panel)
        }
        if (clipboardHasMore) {
            val moreButton = actionButton(label("المزيد", "More"), accent, Color.WHITE) {
                listener.onUiAction("clipboard_load_more")
            }
            moreButton.contentDescription = label("تحميل 100 نسخة أقدم", "Load 100 older clipboard items")
            moreButton.visibility = if (query.isEmpty()) View.VISIBLE else View.GONE
            clipboardMoreButton = moreButton
            panel.addView(
                moreButton,
                LayoutParams(LayoutParams.MATCH_PARENT, dp(42)).apply {
                    setMargins(dp(2), dp(6), dp(2), dp(4))
                },
            )
        }
    }

    private fun addClipboardUndoActions(panel: LinearLayout) {
        val seconds = ((clipboardUndoRemainingMillis + 999L) / 1000L).coerceAtLeast(0L)
        val countdown = String.format(Locale.ROOT, "%02d:%02d", seconds / 60L, seconds % 60L)
        val actions = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        actions.addView(actionButton(label("حذف الآن", "Delete now"), Color.rgb(202, 49, 55), Color.WHITE) {
            listener.onUiAction("clip_delete_now")
        }, LayoutParams(0, dp(42), 1f).apply { setMargins(dp(2), dp(2), dp(4), dp(4)) })
        actions.addView(actionButton(label("تراجع  $countdown", "Undo  $countdown"), Color.rgb(43, 145, 75), Color.WHITE) {
            listener.onUiAction("clip_undo_delete")
        }, LayoutParams(0, dp(42), 1f).apply { setMargins(dp(4), dp(2), dp(2), dp(4)) })
        panel.addView(actions, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))
    }

    /** Category tabs remain fixed while only the reference-style emoji content scrolls. */
    private fun emojiPanel() {
        if (emojiOrderEditing) {
            emojiOrderPanel()
            return
        }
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
        // الترتيب المحفوظ إن وجد، وإلا فالأخيرة والوجوه والأيدي وإبداع والقلوب ثم الحيوانات.
        orderedEmojiCategories().forEach { category ->
            val tab = TextView(context).apply {
                text = category.icon
                textSize = if (category.id == "brackets") 17f else 21f
                gravity = Gravity.CENTER
                setTextColor(if (category.id == selectedEmojiCategory) Color.WHITE else textColor)
                background = rounded(if (category.id == selectedEmojiCategory) accent else Color.TRANSPARENT, 9)
                contentDescription = if (isArabic) category.nameAr else category.nameEn
                isClickable = true
                isFocusable = true
                tag = category.id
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
        // سهم جانبي في الطرف يدل على أن هناك ما زال المزيد من الأقسام، ونقره يمرر الصف.
        val categoriesFrame = FrameLayout(context)
        categoriesFrame.addView(categoriesScroll, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val moreArrow = TextView(context).apply {
            text = "›"
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(accent)
            background = rounded(withAlpha(panelColor, 220), 9)
            contentDescription = label("المزيد من أقسام الإيموجي", "More emoji categories")
            isClickable = true
            isFocusable = true
            setOnClickListener {
                categoriesScroll.smoothScrollBy(dp(44) * 4, 0)
            }
        }
        emojiCategoryArrow = moreArrow
        // السهم في اليمين صراحة لا في «نهاية» الصف: صف الأقسام من اليسار إلى اليمين
        // وأوله المستخدمة مؤخراً في اليسار والمزيد في اليمين، وEND تنقلب يساراً في العربية.
        categoriesFrame.addView(moreArrow, FrameLayout.LayoutParams(dp(28), LayoutParams.MATCH_PARENT, Gravity.RIGHT or Gravity.CENTER_VERTICAL))
        container.addView(categoriesFrame, LayoutParams(LayoutParams.MATCH_PARENT, dp(42)))

        val contentCategory = selectedEmojiCategory
        // منطقة الإيموجي الممرّرة لأعلى وأسفل وحدها بخلفية مختلفة،
        // والأدوات وصف الأقسام فوقها يبقيان بلون اللوحة.
        val contentScroll = ScrollView(context).apply {
            isFillViewport = true
            clipToPadding = false
            setBackgroundColor(emojiGridColor)
        }
        displayedEmojiCategory = contentCategory
        emojiContentScrollView = contentScroll
        emojiRenderedRecentItems = if (contentCategory == "recent") lastRecents.filter(::isSingleRecentEmoji) else emptyList()
        contentScroll.addView(buildEmojiContent(contentCategory), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        container.addView(contentScroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        emojiCategoryScrollListener = View.OnScrollChangeListener { _, scrollX, _, _, _ ->
            pickerScrollPositions.rememberEmojiCategoryStripScrollX(scrollX)
            updateEmojiCategoryArrow()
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

    /**
     * أقسام الإيموجي بترتيبها المحفوظ، و«المستخدمة مؤخراً» ثابتة أولها.
     * الترتيب يُغيَّر من «تعديل» بالنقر المطوّل على زر الإيموجي في الأدوات.
     */
    private fun orderedEmojiCategories(): List<EmojiCategory> {
        val byId = EmojiCatalog.categories.associateBy { it.id }
        val defaults = orderedEmojiCategoriesFirst(EmojiCatalog.categories)
        val prefs = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
        val saved = prefs.getString("emoji_category_order", null)?.split(',').orEmpty()
        val ordered = saved.mapNotNull { byId[it] }.distinctBy { it.id }.toMutableList()
        defaults.filterNot { category -> ordered.any { it.id == category.id } }.forEach { ordered.add(it) }
        if (!prefs.getBoolean("emoji_first_sections_v2", false)) {
            val reordered = orderedEmojiCategoriesFirst(ordered)
            prefs.edit()
                .putString("emoji_category_order", reordered.joinToString(",") { it.id })
                .putBoolean("emoji_first_sections_v2", true)
                .apply()
            return reordered
        }
        return ordered.sortedBy { if (it.id == "recent") 0 else 1 }
    }

    private fun showEmojiEditPopup(anchor: View) {
        emojiEditPopup?.dismiss()
        val item = actionButton(label("تعديل", "Edit"), keyColor, textColor) { openEmojiOrderPanel() }.apply {
            textSize = 15f
        }
        emojiEditPopup = PopupWindow(item, dp(110), dp(46), false).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            elevation = dp(8).toFloat()
            showAsDropDown(anchor, 0, 0)
        }
    }

    private fun openEmojiOrderPanel() {
        emojiEditPopup?.dismiss()
        emojiEditPopup = null
        emojiOrderEditing = true
        emojiPanelRoot = null
        if (selectedPanel == "emo") renderBody() else listener.onUiAction("tool", "emo")
    }

    /** صفحة بحجم اللوحة فيها رموز الأقسام وحدها، وكل صف يُسحب من ☰ على طرفيه. */
    private fun emojiOrderPanel() {
        val page = LinearLayout(context).apply { orientation = VERTICAL; setBackgroundColor(panelColor) }
        emojiPanelRoot = page
        emojiCategoryScrollView = null
        emojiCategoryArrow = null
        emojiContentScrollView = null
        emojiCategoryTabs.clear()
        displayedEmojiCategory = null

        val header = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(title(label("ترتيب الأقسام", "Arrange categories")).apply {
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }, LayoutParams(0, dp(40), 1f))
        header.addView(actionButton(label("تم", "Done"), accent, Color.WHITE) {
            emojiOrderEditing = false
            emojiPanelRoot = null
            renderBody()
        }, LayoutParams(dp(76), dp(34)).apply { setMargins(dp(6), 0, dp(6), 0) })
        page.addView(header, LayoutParams(LayoutParams.MATCH_PARENT, dp(44)))

        val scroll = ScrollView(context)
        val list = LinearLayout(context).apply { orientation = VERTICAL; setPadding(dp(8), 0, dp(8), dp(8)) }
        orderedEmojiCategories().forEach { category ->
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(keyColor, 10)
                tag = category.id
                contentDescription = if (isArabic) category.nameAr else category.nameEn
            }
            val movable = category.id != "recent"
            fun handle() = TextView(context).apply {
                text = if (movable) "☰" else ""
                textSize = 20f
                gravity = Gravity.CENTER
                setTextColor(textColor)
                if (movable) configureEmojiRowDrag(this, row, list, scroll)
            }
            row.addView(handle(), LayoutParams(dp(56), LayoutParams.MATCH_PARENT))
            row.addView(TextView(context).apply {
                text = category.icon
                textSize = 22f
                gravity = Gravity.CENTER
                setTextColor(textColor)
            }, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            row.addView(handle(), LayoutParams(dp(56), LayoutParams.MATCH_PARENT))
            list.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(44)).apply { setMargins(0, dp(2), 0, dp(2)) })
        }
        scroll.addView(list, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        page.addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        body.addView(page, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    /**
     * السحب من ☰ للأعلى أو للأسفل. يُنقل الصف المجاور لا الصف المسحوب حتى
     * لا تنقطع اللمسة، ولا يتجاوز أي صف «المستخدمة مؤخراً»، ويُحفظ عند الرفع.
     */
    private fun configureEmojiRowDrag(handle: View, row: View, list: LinearLayout, scroll: ScrollView) {
        val slot = dp(48)
        var anchorY = 0f
        var lastY = 0f
        var dragging = false
        fun follow() {
            var offset = lastY - anchorY
            while (offset > slot / 2) {
                val index = list.indexOfChild(row)
                if (index >= list.childCount - 1) break
                val next = list.getChildAt(index + 1)
                list.removeViewAt(index + 1)
                list.addView(next, index)
                anchorY += slot
                offset -= slot
            }
            while (offset < -slot / 2) {
                val index = list.indexOfChild(row)
                if (index <= 1) break
                val previous = list.getChildAt(index - 1)
                list.removeViewAt(index - 1)
                list.addView(previous, index)
                anchorY -= slot
                offset += slot
            }
            val index = list.indexOfChild(row)
            row.translationY = when {
                index <= 1 -> offset.coerceAtLeast(0f)
                index >= list.childCount - 1 -> offset.coerceAtMost(0f)
                else -> offset
            }
        }
        // قرب الحافة تتمرر القائمة وحدها للوصول إلى الأقسام البعيدة.
        val autoScroll = object : Runnable {
            override fun run() {
                if (!dragging) return
                val location = IntArray(2)
                scroll.getLocationOnScreen(location)
                val step = when {
                    lastY < location[1] + slot / 2 -> -dp(6)
                    lastY > location[1] + scroll.height - slot / 2 -> dp(6)
                    else -> 0
                }
                if (step != 0) {
                    val before = scroll.scrollY
                    scroll.scrollBy(0, step)
                    anchorY -= (scroll.scrollY - before)
                    follow()
                }
                scroll.postDelayed(this, 16L)
            }
        }
        handle.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = true
                    anchorY = event.rawY
                    lastY = event.rawY
                    view.parent.requestDisallowInterceptTouchEvent(true)
                    row.elevation = dp(6).toFloat()
                    row.alpha = 0.85f
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    scroll.post(autoScroll)
                }
                MotionEvent.ACTION_MOVE -> {
                    lastY = event.rawY
                    follow()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    scroll.removeCallbacks(autoScroll)
                    row.translationY = 0f
                    row.elevation = 0f
                    row.alpha = 1f
                    saveEmojiCategoryOrder(list)
                }
            }
            true
        }
    }

    private fun saveEmojiCategoryOrder(categories: LinearLayout) {
        val ids = (0 until categories.childCount).mapNotNull { categories.getChildAt(it).tag as? String }
        context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
            .edit().putString("emoji_category_order", ids.joinToString(",")).apply()
    }

    /** السهم الجانبي يظهر ما دام هناك أقسام لم تظهر بعد في الطرف، ويختفي عند بلوغ آخر الصف. */
    private fun updateEmojiCategoryArrow() {
        val scroll = emojiCategoryScrollView ?: return
        val arrow = emojiCategoryArrow ?: return
        val contentWidth = scroll.getChildAt(0)?.width ?: 0
        val maxScroll = contentWidth - scroll.width
        arrow.visibility = if (maxScroll > 0 && scroll.scrollX < maxScroll - dp(4)) View.VISIBLE else View.GONE
    }

    private fun buildEmojiContent(category: String): LinearLayout {
        val emojiContent = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(4), dp(2), dp(4), dp(58))
        }
        val sections = if (category == "recent") {
            val recentItems = lastRecents.filter(::isSingleRecentEmoji).take(40)
            if (recentItems.isEmpty()) emptyList() else listOf(EmojiSection("", EmojiGridStyle.STANDARD, recentItems.map { EmojiItem(it, it) }))
        } else emojiCatalog.sections(category).mapIndexed { sectionIndex, section ->
            section.copy(items = reorderCompositeEmojiItems(section.items, recentCompositeEmojiKeys(category, sectionIndex)))
        }

        if (sections.isEmpty() || sections.all { it.items.isEmpty() }) {
            val message = title(label("لا توجد رموز مستخدمة حديثاً.", "No recently used symbols yet.")).apply { setTextColor(mutedColor); gravity = Gravity.CENTER }
            emojiContent.addView(message, LayoutParams(LayoutParams.MATCH_PARENT, dp(52)))
        } else {
            sections.forEachIndexed { sectionIndex, section ->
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
                            // خلايا غير العادية بلون اللوحة لتتميز فوق خلفية الشبكة المختلفة.
                            background = if (section.style == EmojiGridStyle.STANDARD) null else rounded(panelColor, 8)
                            contentDescription = item.label
                            isClickable = true
                            setOnClickListener {
                                rememberCompositeEmojiSelection(category, sectionIndex, item)
                                if (item.after.isNotEmpty()) listener.onUiAction("emoji_pair", item.before + "\u0000" + item.after)
                                else listener.onUiAction("emoji_insert", item.before)
                            }
                            setOnLongClickListener {
                                showEmojiRepeatPopup(this, item, category, sectionIndex)
                                true
                            }
                            configureEmojiRepeatPress(this, item, category, sectionIndex)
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
        emojiRenderedRecentItems = if (category == "recent") lastRecents.filter(::isSingleRecentEmoji) else emptyList()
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
            updateEmojiCategoryArrow()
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

    private fun recentCompositeEmojiKeys(category: String, sectionIndex: Int): List<String> {
        val preferences = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
        val root = runCatching { JSONObject(preferences.getString("emoji_composite_history_v1", "{}")) }
            .getOrNull() ?: return emptyList()
        val section = root.optJSONArray(emojiCompositeHistoryScope(category, sectionIndex)) ?: return emptyList()
        return buildList {
            for (index in 0 until section.length()) {
                section.optString(index).takeIf { it.isNotEmpty() }?.let(::add)
            }
        }
    }

    private fun rememberCompositeEmoji(category: String, sectionIndex: Int, item: EmojiItem) {
        val preferences = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
        val root = runCatching { JSONObject(preferences.getString("emoji_composite_history_v1", "{}")) }
            .getOrElse { JSONObject() }
        val key = emojiItemOrderKey(item)
        val history = recentCompositeEmojiKeys(category, sectionIndex).filterNot { it == key }
        root.put(emojiCompositeHistoryScope(category, sectionIndex), JSONArray((listOf(key) + history).take(24)))
        preferences.edit().putString("emoji_composite_history_v1", root.toString()).apply()
    }

    private fun rememberCompositeEmojiSelection(category: String, sectionIndex: Int, item: EmojiItem) {
        if (category == "recent" || !isCompositeEmojiItem(item)) return
        rememberCompositeEmoji(category, sectionIndex, item)
        emojiContentScrollView?.post {
            if (selectedEmojiCategory == category && displayedEmojiCategory == category) {
                updateEmojiContentInPlace()
            }
        }
    }

    private fun emojiCompositeHistoryScope(category: String, sectionIndex: Int) = "$category:$sectionIndex"

    private fun rememberQuranScrollPosition() {
        quranResultsScrollView?.let { pickerScrollPositions.rememberQuranListScrollY(it.scrollY) }
    }

    private fun configureEmojiRepeatPress(cell: TextView, item: EmojiItem, category: String, sectionIndex: Int) {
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
                            showEmojiRepeatPopup(view, item, category, sectionIndex)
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

    private fun showEmojiRepeatPopup(anchor: View, item: EmojiItem, category: String, sectionIndex: Int) {
        emojiRepeatPopup?.dismiss()
        val preferences = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
        var selectedOrientation = EmojiRepeatOrientation.fromStoredValue(
            preferences.getString(EmojiRepeatOrientation.PREFERENCE_KEY, null),
        )
        val popupContent = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val orientationRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = if (isArabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val orientationButtons = linkedMapOf<EmojiRepeatOrientation, TextView>()
        fun updateOrientationButtonStyles() {
            orientationButtons.forEach { (orientation, button) ->
                val selected = orientation == selectedOrientation
                button.setTextColor(if (selected) Color.WHITE else textColor)
                button.background = roundedStroke(if (selected) accent else keyColor, 8, accent, dp(1))
            }
        }
        EmojiRepeatOrientation.values().forEach { orientation ->
            val option = TextView(context).apply {
                text = when (orientation) {
                    EmojiRepeatOrientation.HORIZONTAL -> label("أفقي", "Horizontal")
                    EmojiRepeatOrientation.VERTICAL -> label("عمودي", "Vertical")
                }
                textSize = 12f
                gravity = Gravity.CENTER
                contentDescription = when (orientation) {
                    EmojiRepeatOrientation.HORIZONTAL -> label("اتجاه التكرار أفقي", "Horizontal repeat orientation")
                    EmojiRepeatOrientation.VERTICAL -> label("اتجاه التكرار عمودي", "Vertical repeat orientation")
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    selectedOrientation = orientation
                    preferences.edit().putString(EmojiRepeatOrientation.PREFERENCE_KEY, orientation.storedValue).apply()
                    updateOrientationButtonStyles()
                }
            }
            orientationButtons[orientation] = option
            orientationRow.addView(option, LayoutParams(0, dp(32), 1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            })
        }
        updateOrientationButtonStyles()
        popupContent.addView(orientationRow, LayoutParams(LayoutParams.MATCH_PARENT, dp(32)))
        popupContent.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(36)).apply {
            topMargin = dp(4)
        })
        val popup = PopupWindow(popupContent, dp(196), if (category == "recent") dp(128) else dp(84), false).apply {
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
                    rememberCompositeEmojiSelection(category, sectionIndex, item)
                    listener.onUiAction(
                        "emoji_repeat",
                        "$count\u0000${item.before}\u0000${item.after}\u0000${selectedOrientation.storedValue}",
                    )
                }
            }
            row.addView(option, LayoutParams(dp(42), dp(36)).apply { setMargins(dp(2), 0, dp(2), 0) })
        }
        // في قسم المستخدمة مؤخراً زر بعرض القائمة أسفل شيء لإزالة الرمز منها.
        if (category == "recent") {
            val removeButton = TextView(context).apply {
                text = label("إزالة من المستخدمة مؤخراً", "Remove from recently used")
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(202, 49, 55))
                background = roundedStroke(keyColor, 8, Color.rgb(202, 49, 55), dp(1))
                contentDescription = label("إزالة هذا الرمز من المستخدمة مؤخراً", "Remove this symbol from recently used")
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    popup.dismiss()
                    if (emojiRepeatPopup === popup) emojiRepeatPopup = null
                    listener.onUiAction("emoji_remove_recent", item.before)
                }
            }
            popupContent.addView(removeButton, LayoutParams(LayoutParams.MATCH_PARENT, dp(36)).apply {
                topMargin = dp(4)
                setMargins(dp(2), dp(4), dp(2), 0)
            })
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

    private var numberLanguagesCache: Pair<String, List<Pair<String, String>>>? = null

    /**
     * لغات قائمة الرقم 9: جميع لغات منتقي الترجمة نفسه لا ست عشرة فقط،
     * بنفس مصدره وترتيبه (الأخيرة استعمالاً أولاً ثم الباقي مرتباً
     * بأسمائها المعروضة كما في renderTargetPickerList).
     */
    private fun numberTranslationLanguages(): List<Pair<String, String>> {
        val recentCodes = context.getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE)
            .getString("recent_translate_targets", currentTarget)?.split(',').orEmpty()
        val cacheKey = "$isArabic|${recentCodes.joinToString(",")}|$currentTarget"
        numberLanguagesCache?.takeIf { it.first == cacheKey }?.let { return it.second }
        val languages = TranslationLanguages.targetPickerLanguages(
            localLanguageSupported = { LocalTranslationEngine.isSupported(it) },
            canonicalLanguageCode = { com.google.mlkit.nl.translate.TranslateLanguage.fromLanguageTag(it) },
        )
            .sortedBy { languageDisplayName(it.code, it.name) }
        val (recentLanguages, remainingLanguages) = TranslationLanguages.prioritize(languages, recentCodes)
        val result = (recentLanguages + remainingLanguages)
            .map { it.code to languageDisplayName(it.code, it.name) }
        numberLanguagesCache = cacheKey to result
        return result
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

    private fun addFloatingKeyboardButton(): TextView {
        // في شاشة التطبيق الكاملة الزر العائم من النشاط فوق جميع الشاشات، فلا زر ثانٍ هنا.
        if (fullScreenSettingsMode) return TextView(context)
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
        return bubble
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
        clearAppearancePaletteDoneButton()
        body.removeAllViews()
        body.addView(keyboard, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun detachKeyboardFromParent() {
        (keyboard.parent as? ViewGroup)?.removeView(keyboard)
    }

    override fun onDetachedFromWindow() {
        dismissLetterShortcutPopup()
        clearAppearancePaletteDoneButton()
        appearancePaletteControl = null
        appearancePaletteSelectedColor = null
        appearancePaletteReturnSubpanel = null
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
        suggestionDeletePopup?.dismiss()
        suggestionDeletePopup = null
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

/** ملاحظة شرح سابقة أو لاحقة واحدة: اسمها، ومعناها، ومتى تضاف ومتى لا تضاف، ومثال — وتُعرض وحدها في إطار مختلف في صفحة اللهجة. */
private data class DialectNote(
    val nameAr: String, val nameEn: String,
    val bodyAr: String, val bodyEn: String,
)

/** معرّف اللهجة وعنوانها وشرحها التفصيلي بالعربية والإنجليزية — لزر "اللهجات" في الإعدادات. الشرح يبين ما يحصل عليه المستخدم عند تفعيل اللهجة، وكل سابقة ولاحقة فيها مشروحة وحدها في إطارها. */
private data class DialectToggle(
    val id: String, val titleAr: String, val titleEn: String,
    val descriptionAr: String, val descriptionEn: String,
    val notes: List<DialectNote>,
)

private val DIALECT_TOGGLES = listOf(
    DialectToggle(
        "yemen", "اللهجة اليمنية: شا، با، ع، ما…ش، ضمير ش", "Yemeni: sha, ba, ain, ma…sh, -sh pronoun",
        "عند تفعيلك للهجة اليمنية تحصل على: شا وبا وع وكلها للمستقبل، ونفي المضارع بما وحدها أو ما…ش، ونفي الماضي ما…ش. وكل واحدة مشروحة وحدها في إطارها أدناه.",
        "When you enable Yemeni you get: sha-, ba- and ain-, all of them for the future, present negation with ma- alone or ma-…-sh, and past negation ma-…-sh. Each one is explained on its own in its frame below.",
        listOf(
            DialectNote(
                "شا — سابقة المستقبل", "sha- — future prefix",
                "تدل على أن الفعل سيقع في المستقبل. تضاف قبل الفعل المضارع فقط: شايكتب، شاتكتب، شاأكتب لأنا، شانكتب لنحن. ولا تضاف إلى الماضي ولا إلى الأمر ولا إلى الاسم، فلا شاكتب ولا شااكتب. وتأتي مع ضمير المفعول به: شايعرفني.",
                "Marks a future action. Added only before the present-tense verb: shayaktub (he will write), shaaktub (I will write), shanaktub (we will write). Never added to the past tense, the imperative, or a noun. Also with object pronouns: shaya'rifni (he will know me).",
            ),
            DialectNote(
                "با — سابقة المستقبل", "ba- — future prefix",
                "تدل على المستقبل مثل شا، وهي الصورة الثانية المستعملة في اليمن. تضاف قبل المضارع فقط: بايكتب، باتكتب، باأكتب لأنا، بانكتب لنحن. ولا تضاف إلى الماضي ولا إلى الأمر. وهي غير الباء العامة الدائمة (بيكتب، بكتب) التي تدل على الحال لا المستقبل. وتأتي مع ضمير المفعول به: بايعرفني.",
                "Marks the future like sha-, the second form used in Yemen. Added only before the present tense: bayaktub, baaktub (I), banaktub (we). Never added to the past or imperative. It differs from the always-on general ba- present (bayaktub/baktub in the general sense of 'is writing'). Also with object pronouns.",
            ),
            DialectNote(
                "ع — سابقة المستقبل", "ain- — future prefix",
                "تدل على المستقبل مثل با وشا، فالثلاث كلها — با وشا وع — تدل على المستقبل في اللهجة اليمنية، لا على الحال. تضاف قبل المضارع: عيكتب، عتكتب، عنكتب لنحن. وليس لها صيغة لأنا، فلا عكتب ولا عأكتب. ولا تضاف إلى الماضي ولا إلى الأمر. وتأتي مع ضمير المفعول به: عيعرفني.",
                "Marks the future like ba- and sha-: all three — ba-, sha- and ain- — mark the future in Yemeni, not the present. Added before the present tense: ayaktub (he will write), anaktub (we will write). It has no I-form, so there is no 'aktub with ain. Never added to the past or imperative. Also with object pronouns.",
            ),
            DialectNote(
                "ما — سابقة النفي", "ma- — negation prefix",
                "تنفي الفعل. مع المضارع تكفي وحدها في اليمنية: مايكتب، مايقول، مايعمل. ومع الماضي تأتي مع الشين في آخره: ماكتبش. ولا تضاف إلى الأمر، ولا إلى الاسم. وتأتي مع ضمير المفعول به: مايعرفني.",
                "Negates the verb. With the present tense it suffices on its own in Yemeni: mayaktub (he does not write). With the past tense it comes with -sh at the end: makatabsh (he did not write). Never added to the imperative or a noun. Also with object pronouns.",
            ),
            DialectNote(
                "ش — ضمير المخاطبة المتصل", "-sh — feminine addressee pronoun",
                "ضمير متصل للمخاطب المؤنث المفرد في اليمنية، ليس ضمير ملكية: يكتب مفعولاً به مع الماضي: عرفش، عرفتش، عرفنش، عرفوش، ومع المضارع والباء بإضافة حروف البداية فقط: أعرفش، يعرفش، تعرفش، نعرفش، يعرفوش، ويكتب مع الاسم مضافاً إليه: قلبش، روحش، كرمش. ولا يكتب مع الأمر، ولا تعرفوش لأن المخاطب لا يعرف نفسه. وهي غير شين النفي في ما…ش، ولا تظهر إلا مع اللهجة اليمنية.",
                "Attached pronoun for the singular feminine addressee in Yemeni, not a possessive pronoun: object with the past tense (arafish, arafush) and genitive with nouns (qalbish, ruhish, karamish). Never with the imperative or present tense. Distinct from negation -sh, and only with Yemeni enabled.",
            ),
            DialectNote(
                "ش — لاحقة النفي", "-sh — negation ending",
                "تأتي في آخر الفعل المنفي بما، وهي اختيارية في نفي المضارع: مايكتبش ومايكتب كلاهما صحيح، ولازمة في نفي الماضي: ماكتبش. ولا تأتي وحدها بلا ما في اليمنية، فبكتبش صيغة فلسطينية لا يمنية. وتأتي بعد ضمير المفعول به: مايعرفنيش.",
                "Comes at the end of a verb negated with ma-. Optional in present negation: mayaktubsh and mayaktub are both correct; required in past negation: makatabsh. It never stands alone without ma- in Yemeni; baktubsh is the Palestinian form. It comes after the object pronoun: maya'rifnish.",
            ),
        ),
    ),
    DialectToggle(
        "maghreb", "اللهجة المغربية والجزائرية: ك، غ", "Moroccan & Algerian: ka, gha",
        "عند تفعيلك للهجة المغربية والجزائرية تحصل على: ك للعادة والحال الجاري، وغ للمستقبل. وكل واحدة مشروحة وحدها في إطارها أدناه.",
        "When you enable Moroccan & Algerian you get: ka- for habit and the ongoing present, and gha- for the future. Each one is explained on its own in its frame below.",
        listOf(
            DialectNote(
                "ك — سابقة العادة والحال الجاري", "ka- — habit / ongoing prefix",
                "تدل على العادة أو أن الفعل جارٍ الآن. تضاف قبل المضارع: كيكتب، كتكتب، كنكتب لأنا، كنكتبوا لنحن. ولا تضاف إلى الماضي ولا إلى الأمر. وتأتي مع ضمير المفعول به: كيعرفني.",
                "Marks habit or an action happening now. Added before the present tense: kayaktub (he writes / is writing), kanktub (I write), kanktubua (we write). Never added to the past or imperative. Also with object pronouns.",
            ),
            DialectNote(
                "غ — سابقة المستقبل", "gha- — future prefix",
                "تدل على أن الفعل سيقع في المستقبل. تضاف قبل المضارع فقط: غيكتب، غتكتب، غنكتب لأنا، غنكتبوا لنحن. ولا تضاف إلى الماضي ولا إلى الأمر. وتأتي مع ضمير المفعول به: غيعرفني.",
                "Marks a future action. Added only before the present tense: ghayaktub (he will write), ghanktub (I will write), ghanktubua (we will write). Never added to the past or imperative. Also with object pronouns.",
            ),
        ),
    ),
    DialectToggle(
        "iraq", "اللهجة العراقية: دا", "Iraqi: da",
        "عند تفعيلك للهجة العراقية تحصل على دا للحال الجاري الآن، وهي مشروحة وحدها في إطارها أدناه.",
        "When you enable Iraqi you get da- for the ongoing present, explained on its own in its frame below.",
        listOf(
            DialectNote(
                "دا — سابقة الحال الجاري", "da- — ongoing present prefix",
                "تدل على أن الفعل جارٍ الآن وقت الكلام. تضاف قبل المضارع: دايكتب، داتكتب، دااكتب لأنا، دانكتب لنحن. ولا تضاف إلى الماضي ولا إلى الأمر، ولا تدل على المستقبل. وتأتي مع ضمير المفعول به: دايعرفني.",
                "Marks an action happening right now. Added before the present tense: dayaktub (he is writing), daaktub (I am writing), danaktub (we are writing). Never added to the past or imperative, and it does not mark the future. Also with object pronouns.",
            ),
        ),
    ),
    DialectToggle(
        "levant", "اللهجة الفلسطينية: ش في آخر الفعل", "Palestinian: sh ending",
        "عند تفعيلك للهجة الفلسطينية تحصل على الشين لاحقة في آخر فعل الباء العامة للنفي بلا ما، وهي مشروحة وحدها في إطارها أدناه. وبكتب وبقول بلا شين من الباء العامة الدائمة.",
        "When you enable Palestinian you get the -sh ending on the general ba- present for negation without ma-, explained on its own in its frame below. Baktub and baqul without -sh come from the always-on general ba-.",
        listOf(
            DialectNote(
                "ش — لاحقة النفي", "-sh — negation ending",
                "تنفي الفعل وتأتي وحدها في آخره بلا ما قبلها، بشرط أن يكون الفعل بصيغة الباء العامة: بكتبش، بقولش، بعملش. وتأتي بصيغة كل فعل الصحيحة المستعملة: بنامش لا بنمش، وبمشيش، وبخلّيش. ولا تضاف إلى الماضي، ولا إلى المضارع بلا باء، فلا يكتبش. وتأتي مع ضمير المفعول به.",
                "Negates the verb on its own at its end, with no ma- before it, as long as the verb is in the general ba- present: baktubsh (I do not write), baqulsh, baamalsh. Each verb keeps its correct used form: banamsh, not banamsh with a dropped vowel. Never added to the past tense or to a present without ba-. Also with object pronouns.",
            ),
        ),
    ),
    DialectToggle(
        "gulf", "اللهجة الخليجية (السعودية): ح", "Gulf (Saudi): ha",
        "عند تفعيلك للهجة الخليجية تحصل على ح للمستقبل، وهي مشروحة وحدها في إطارها أدناه.",
        "When you enable Gulf you get ha- for the future, explained on its own in its frame below.",
        listOf(
            DialectNote(
                "ح — سابقة المستقبل", "ha- — future prefix",
                "تدل على أن الفعل سيقع في المستقبل. تضاف قبل المضارع فقط: حيكتب، حتكتب، حكتب لأنا، حنكتب لنحن. ولا تضاف إلى الماضي ولا إلى الأمر. وتأتي مع ضمير المفعول به: حيعرفني.",
                "Marks a future action. Added only before the present tense: hayaktub (he will write), haktub (I will write), hanktub (we will write). Never added to the past or imperative. Also with object pronouns.",
            ),
        ),
    ),
    DialectToggle(
        "egypt", "اللهجة المصرية والسودانية: ه، م…ش", "Egyptian & Sudanese: ha, m…sh",
        "عند تفعيلك للهجة المصرية والسودانية تحصل على: ه للمستقبل، ونفي المضارع المصري م…ش حول فعل الباء، ونفي الماضي ما…ش المشترك مع اليمنية. وكل واحدة مشروحة وحدها في إطارها أدناه.",
        "When you enable Egyptian & Sudanese you get: ha- for the future, Egyptian present negation m-…-sh around the ba- verb, and past negation ma-…-sh shared with Yemeni. Each one is explained on its own in its frame below.",
        listOf(
            DialectNote(
                "ه — سابقة المستقبل", "ha- — future prefix",
                "تدل على أن الفعل سيقع في المستقبل. تضاف قبل المضارع فقط: هيكتب، هتكتب، هكتب لأنا، هنكتب لنحن. ولا تضاف إلى الماضي ولا إلى الأمر. وتأتي مع ضمير المفعول به: هيعرفني.",
                "Marks a future action. Added only before the present tense: hayaktub (he will write), haktub (I will write), hanktub (we will write). Never added to the past or imperative. Also with object pronouns.",
            ),
            DialectNote(
                "م — سابقة نفي المضارع", "m- — present negation prefix",
                "تنفي المضارع في المصرية وتأتي قبل فعل الباء العامة، ولا تأتي وحدها بل مع الشين في آخر الفعل: مبيكتبش، مبيقولش. ولا تضاف إلى الماضي، فنفي الماضي بما…ش: ماكتبش. وتأتي مع ضمير المفعول به: مبيعرفنيش.",
                "Negates the present tense in Egyptian, coming before the general ba- verb, and never alone but with -sh at the end: mabyaktubsh (he does not write). Never added to the past tense; past negation uses ma-…-sh: makatabsh. Also with object pronouns.",
            ),
            DialectNote(
                "ش — لاحقة النفي", "-sh — negation ending",
                "تأتي في آخر الفعل المنفي: مع م قبل فعل الباء في المضارع مبيكتبش، ومع ما قبل الماضي ماكتبش وهو مشترك مع اليمنية. ولا تأتي وحدها بلا م أو ما قبلها في المصرية، فبكتبش صيغة فلسطينية. وتأتي بعد ضمير المفعول به: مبيعرفنيش.",
                "Comes at the end of the negated verb: with m- before the ba- present, mabyaktubsh, and with ma- before the past, makatabsh, shared with Yemeni. It never stands alone without m- or ma- before it in Egyptian; baktubsh is the Palestinian form. It comes after the object pronoun.",
            ),
        ),
    ),
    DialectToggle(
        "fusha", "الفصحى: س", "Standard Arabic: sa",
        "عند تفعيلك للفصحى تحصل على س للمستقبل الفصيح، وهي مشروحة وحدها في إطارها أدناه. والباء العامة (بيكتب، بكتب) دائمة لا يوقفها أي زر.",
        "When you enable Standard Arabic you get sa- for the standard future, explained on its own in its frame below. The general ba- present is always on and no switch stops it.",
        listOf(
            DialectNote(
                "س — سابقة المستقبل", "sa- — future prefix",
                "تدل على أن الفعل سيقع في المستقبل بصيغة فصيحة. تضاف قبل المضارع فقط: سيكتب، ستكتب، سأكتب لأنا بالهمزة، سنكتب لنحن. ولا تضاف إلى الماضي ولا إلى الأمر. وتأتي مع ضمير المفعول به: سيعرفني.",
                "Marks a future action in the standard form. Added only before the present tense: sayaktub (he will write), saaktub (I will write, with hamza), sanaktub (we will write). Never added to the past or imperative. Also with object pronouns.",
            ),
        ),
    ),
)
