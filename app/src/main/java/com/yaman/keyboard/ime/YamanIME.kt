package com.yaman.keyboard.ime

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.material.snackbar.Snackbar
import com.yaman.keyboard.translate.GeminiTranslationClient
import com.yaman.keyboard.translate.LocalTranslationEngine
import com.yaman.keyboard.translate.TranslationApiKeySummary
import com.yaman.keyboard.translate.TranslationApiKeyStore
import com.yaman.keyboard.translate.TranslationLanguages
import com.yaman.keyboard.translate.TranslationProvider
import com.yaman.keyboard.translate.TranslationProviderPolicy
import com.yaman.keyboard.ai.AiApiKeyStore
import com.yaman.keyboard.ai.AiApiKeySummary
import com.yaman.keyboard.ai.AiAnswerStyle
import com.yaman.keyboard.ai.GeminiAiClient
import com.yaman.keyboard.sync.YamanSync
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.Locale

class YamanIME : android.inputmethodservice.InputMethodService(), KeyboardRootView.Listener {

    private var root: KeyboardRootView? = null
    @Volatile private var imeDestroyed = false
    private var lang = Lang.EN
    private var symbols = false
    private var symbolPage = 0
    private var symbolShifted = false
    private var harakat = false
    private var activeEditorIdentity: String? = null
    private var shift = ShiftState.OFF
    private var lastShiftTap = 0L
    private var activePanel: String? = null
    private var googleSearchSuggestions: List<String> = emptyList()
    private var googleSearchHostIdentity: String? = null
    private val googleSearchUiActive: Boolean get() = GoogleSearchSession.active
    private var targetLanguage = "en"
    private var recentTargetLanguages = listOf<String>()
    private var translationDraft = ""
    private var translationSelectionStart = 0
    private var translationSelectionEnd = 0
    private var hostSelectionStart = -1
    private var hostSelectionEnd = -1
    private val translationSelectionFocusGuard = TranslationSelectionFocusGuard()
    private var translationStatus = ""
    private var translationApiKeyStatus = ""
    private var translationKeyManagerGeneration = 0
    private var lastTranslationOutput = ""
    private var translationGeneration = 0
    private val aiApiKeyStore by lazy { AiApiKeyStore(this) }
    private var geminiAiClient: GeminiAiClient? = null
    private var cachedAiApiKeySummaries: List<AiApiKeySummary> = emptyList()
    private var aiApiKeyStatus = ""
    private var aiAnswerText = ""
    private var aiAnswerStatus = ""
    private var aiRequestInFlight = false
    private var aiAnswerStyle = AiAnswerStyle.AUTO
    private var aiTargetWordCount: Int? = null
    private var aiKeyboardVisible = true
    private var aiLastPrompt = ""
    private var aiLearnedPromptSnapshot = ""
    private var aiRequestGeneration = 0
    private var suggestionToolbarDismissed = false
    private var translationEngine: LocalTranslationEngine? = null
    private var geminiTranslationClient: GeminiTranslationClient? = null
    private val translationApiKeyStore by lazy { TranslationApiKeyStore(this) }
    private var cachedTranslationApiKeySummaries: List<TranslationApiKeySummary> = emptyList()
    private var translationKeyLookupTask: Future<*>? = null
    private val translationKeyLookupExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yaman-translation-key-lookup").apply {
            isDaemon = true
            priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
        }
    }
    private var speechRecognizer: SpeechRecognizer? = null
    private var dictationActive = false
    private var offlineNotice: Snackbar? = null
    private var offlineNoticeTimeout: Runnable? = null
    private var dictationTarget = TARGET_HOST
    private var permissionRequestInProgress = false
    private var speechRestartRunnable: Runnable? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var clipboard: ClipboardManager
    private val clips = mutableListOf<ClipEntry>()
    private val recentEmojis = mutableListOf<String>()
    private val quranHistory = mutableListOf<String>()
    private val learnedWordsByLanguage = Lang.values().associateWith { linkedMapOf<String, Int>() }.toMutableMap()
    private val learnedNextWordsByLanguage = Lang.values().associateWith { linkedMapOf<String, LinkedHashMap<String, Int>>() }.toMutableMap()
    private val learnedRecentNextWordsByLanguage = Lang.values().associateWith { linkedMapOf<String, MutableList<String>>() }.toMutableMap()
    private val learnedEmojiContextsByLanguage = Lang.values().associateWith { linkedMapOf<String, LinkedHashMap<String, Int>>() }.toMutableMap()
    private val suggestionSuppression = SuggestionSuppressionState()
    private val arabicDialectProfile = linkedMapOf<String, Int>()
    private val favoriteArabicPhrases = linkedMapOf<String, Int>()
    private val acceptedArabicPhrasePrefixes = linkedSetOf<List<String>>()
    private val acceptedArabicSuggestionTrail = mutableListOf<String>()
    private val learnedWords: LinkedHashMap<String, Int> get() = learnedWordsByLanguage.getValue(lang)
    private val learnedNextWords: LinkedHashMap<String, LinkedHashMap<String, Int>> get() = learnedNextWordsByLanguage.getValue(lang)
    private val learnedRecentNextWords: LinkedHashMap<String, MutableList<String>> get() = learnedRecentNextWordsByLanguage.getValue(lang)
    @Volatile private var arabicDialectSuggestions = ArabicDialectSuggestions.empty()
    @Volatile private var suggestionEngine: SuggestionEngine? = null
    @Volatile private var dialectCorpusReady = false
    private val suggestionEngineLoadExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yaman-suggestion-engine-load").apply {
            isDaemon = true
            priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
        }
    }
    private var skipNextCompletedWordAfterShortcut = false
    private val prefs get() = KeyboardPreferences.read(this)
    private val localPrefs by lazy { getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE) }

    private data class ClipEntry(val text: String, var pinned: Boolean = false, val time: Long = System.currentTimeMillis())

    override fun onCreate() {
        super.onCreate()
        clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        CommunitySuggestions.disable(this)
        synchronized(YamanSync.identityLock) {
            // Register the listener and load the initial account profile under the same gate. This
            // prevents an owner switch between the initial read and listener registration from
            // leaving a newly-created IME with the previous owner's in-memory learning cache.
            YamanSync.onRestoreApplied { restoredContext ->
                if (restoredContext.packageName != packageName) return@onRestoreApplied
                // YamanSync invokes this while identityLock is held. Reset account-bound state now,
                // before another key event can mutate it; never wait on the main thread here.
                if (imeDestroyed) return@onRestoreApplied
                synchronized(YamanSync.identityLock) {
                    reloadSyncedLocalData()
                    lang = Lang.fromId(prefs.defaultLanguage)
                }
                mainHandler.post { if (!imeDestroyed) refresh() }
            }
            lang = Lang.fromId(prefs.defaultLanguage)
            loadLocalData()
            targetLanguage = localPrefs.getString("translate_target", "en") ?: "en"
            if (!LocalTranslationEngine.isSupported(targetLanguage)) targetLanguage = "en"
            recentTargetLanguages = localPrefs.getString("recent_translate_targets", "")
                ?.split(',')?.filter { it.isNotBlank() }.orEmpty()
            if (recentTargetLanguages.isEmpty()) {
                recentTargetLanguages = listOf(targetLanguage)
                localPrefs.edit().putString("recent_translate_targets", targetLanguage).apply()
            }
        }
        cachedAiApiKeySummaries = runCatching { aiApiKeyStore.summaries() }.getOrDefault(emptyList())
        loadSuggestionEngineInBackground()
        active = WeakReference(this)
    }

    private fun loadSuggestionEngineInBackground() {
        suggestionEngineLoadExecutor.execute {
            val corpus = ArabicDialectSuggestions.load(this).also { it.prepareForKeyboard() }
            val engine = SuggestionEngine.load(this, corpus)
            mainHandler.post {
                if (imeDestroyed) return@post
                synchronized(YamanSync.identityLock) {
                    arabicDialectSuggestions = corpus
                    suggestionEngine = engine
                    dialectCorpusReady = true
                    arabicDialectProfile.clear()
                    favoriteArabicPhrases.clear()
                    loadArabicDialectLearning()
                }
                refresh()
            }
        }
    }

    override fun onCreateInputView(): View = KeyboardRootView(this, this).also { root = it; refresh() }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        hostSelectionStart = info.initialSelStart
        hostSelectionEnd = info.initialSelEnd
        translationSelectionFocusGuard.clear()
        val editorIdentity = listOf(info.packageName.orEmpty(), info.fieldId.toString(), info.fieldName.orEmpty(), info.inputType.toString()).joinToString("|")
        val isGoogleSearchHost = GoogleSearchSession.active && googleSearchHostIdentity == editorIdentity
        if (GoogleSearchSession.active && !isGoogleSearchHost) {
            closeGoogleSearch(refreshUi = false)
        }
        if (activePanel == "ai" && activeEditorIdentity != editorIdentity) {
            cancelAiRequest()
            activePanel = null
            aiLastPrompt = ""
            aiLearnedPromptSnapshot = ""
            aiAnswerText = ""
            aiAnswerStatus = ""
            root?.setAiPrompt("")
        }
        val keepGoogleSearch = GoogleSearchSession.active && isGoogleSearchHost
        val keepAiPanel = activePanel == "ai" && restarting && activeEditorIdentity == editorIdentity
        if (!restarting || activeEditorIdentity != editorIdentity) clearAcceptedDialectSuggestions()
        if (!restarting || activeEditorIdentity != editorIdentity) suggestionSuppression.resetManualProgress()
        val keepTranslationPanel = TranslationDraftPolicy.shouldKeepPanelOpen(
            panelOpen = activePanel == "translate",
            restarting = restarting,
            sameEditor = activeEditorIdentity == editorIdentity,
        )
        if (keepTranslationPanel) {
            val selectionCollapsed = currentInputConnection?.getSelectedText(0)?.toString() == ""
            clearTranslationDraftAfterHostSent(selectionCollapsed)
        }
        lang = Lang.fromId(prefs.defaultLanguage)
        suggestionToolbarDismissed = false
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        symbols = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE
        symbolPage = 0
        symbolShifted = false
        harakat = false
        if (!permissionRequestInProgress && !dictationActive) {
            if (!keepTranslationPanel && !keepGoogleSearch && !keepAiPanel) {
                if (activePanel == "ai") {
                    cancelAiRequest()
                    activePanel = null
                    aiLastPrompt = ""
                    aiLearnedPromptSnapshot = ""
                    aiAnswerText = ""
                    aiAnswerStatus = ""
                    aiKeyboardVisible = true
                    root?.setAiPrompt("")
                } else {
                    activePanel = null
                }
            }
            shift = ShiftState.OFF
        }
        activeEditorIdentity = editorIdentity
        autoCap()
        refresh()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        val generatedByTranslation = translationSelectionFocusGuard.consumeIfExpected(
            newSelStart,
            newSelEnd,
            SystemClock.uptimeMillis(),
        )
        hostSelectionStart = newSelStart
        hostSelectionEnd = newSelEnd
        // Keep translation open; if the host cleared a sent message, clear its source for the next one.
        if (!generatedByTranslation && activePanel == "translate" && root?.translationInputFocused == true) {
            root?.setTranslationInputFocused(false)
        }
        clearTranslationDraftAfterHostSent(newSelStart == newSelEnd)
        refresh()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        if (GoogleSearchSession.active) closeGoogleSearch(refreshUi = false)
        if (activePanel == "ai") {
            cancelAiRequest()
            activePanel = null
        }
        if (!permissionRequestInProgress) stopDictation(refreshUi = false)
        super.onFinishInputView(finishingInput)
    }

    override fun onWindowShown() {
        super.onWindowShown()
        if (GoogleSearchSession.active && googleSearchHostIdentity == activeEditorIdentity) {
            refresh()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && googleSearchUiActive) {
            closeGoogleSearch()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        imeDestroyed = true
        YamanSync.onRestoreApplied(null)
        stopDictation(refreshUi = false)
        translationKeyManagerGeneration++
        cancelTranslation()
        translationKeyLookupExecutor.shutdownNow()
        suggestionEngineLoadExecutor.shutdownNow()
        clearOfflineTranslationNotice()
        translationEngine?.close()
        translationEngine = null
        geminiTranslationClient?.close()
        geminiTranslationClient = null
        geminiAiClient?.close()
        geminiAiClient = null
        GoogleSearchSession.end()
        googleSearchSuggestions = emptyList()
        googleSearchHostIdentity = null
        if (activePanel == "google") activePanel = null
        if (active?.get() === this) active = null
        super.onDestroy()
    }

    override fun onKey(action: KeyAction) {
        if (googleSearchUiActive || (activePanel == "google_search_url" && root?.googleSearchUrlInputIsFocused == true)) {
            handleGoogleSearchKey(action)
            refresh()
            return
        }
        if (root?.aiApiKeyInputFocused == true) {
            root?.handleAiApiKeyInput(action)
            refresh()
            return
        }
        if (activePanel == "ai") {
            handleAiPromptKey(action)
            refresh()
            return
        }
        if (root?.translationKeyInputFocused == true) {
            when (action) {
                KeyAction.Shift -> {
                    val now = SystemClock.uptimeMillis()
                    shift = when { now - lastShiftTap < 350 -> ShiftState.CAPS; shift == ShiftState.OFF -> ShiftState.ON; else -> ShiftState.OFF }
                    lastShiftTap = now
                }
                KeyAction.SwitchSymbols -> { symbols = true; symbolPage = 0; symbolShifted = false }
                KeyAction.SwitchHarakat -> harakat = !harakat
                KeyAction.SwitchLetters -> { symbols = false; symbolPage = 0; symbolShifted = false }
                KeyAction.ToggleSymbolPage -> { symbolPage = 1 - symbolPage; symbolShifted = false }
                KeyAction.ToggleSymbolShift -> symbolShifted = !symbolShifted
                KeyAction.SwitchLanguage -> {
                    lang = Lang.fromId(KeyboardLanguagePolicy.nextLanguage(lang.id, prefs.enabledKeyboardLanguages))
                    symbols = false
                    symbolPage = 0
                    symbolShifted = false
                    shift = ShiftState.OFF
                }
                else -> root?.handleTranslationApiKeyInput(action)
            }
            refresh()
            return
        }
        if (action is KeyAction.Text || action == KeyAction.Space || action == KeyAction.Backspace || action == KeyAction.Enter) {
            suggestionToolbarDismissed = false
        }
        if (activePanel == "translate" && (root?.translationInputFocused == true || action == KeyAction.Enter)) {
            handleTranslationKey(action)
            recordManualSuggestionKey(action)
            refresh()
            return
        }
        val ic = currentInputConnection ?: return
        if (acceptedArabicPhrasePrefixes.isNotEmpty() &&
            (action is KeyAction.Text || action == KeyAction.Space || action == KeyAction.Backspace ||
                action == KeyAction.Enter || action == KeyAction.SwitchLanguage)) {
            clearAcceptedDialectSuggestions()
        }
        when (action) {
            is KeyAction.Text -> {
                val t = if (shift != ShiftState.OFF && lang.latin) action.text.uppercase() else action.text
                if (isWordBoundary(t)) learnCompletedWord()
                if (t.length == 1 && t in listOf(",", ".", "!", "?", ":", ";", "،", "؛", "؟") &&
                    ic.getTextBeforeCursor(1, 0)?.toString() == " ") ic.deleteSurroundingText(1, 0)
                ic.commitText(t, 1)
                recordManualSuggestionKey(action, t)
                if (shift == ShiftState.ON) shift = ShiftState.OFF
                autoCap()
            }
            KeyAction.Space -> {
                learnCompletedWord()
                ic.commitText(" ", 1)
                recordManualSuggestionKey(action, " ")
                autoCap()
            }
            KeyAction.Backspace -> {
                recordManualSuggestionKey(action)
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            }
            KeyAction.Enter -> {
                learnCompletedWord()
                recordManualSuggestionKey(action, "\n")
                handleEnter()
            }
            KeyAction.Shift -> {
                val now = SystemClock.uptimeMillis()
                shift = when {
                    now - lastShiftTap < 350 -> ShiftState.CAPS
                    shift == ShiftState.OFF -> ShiftState.ON
                    else -> ShiftState.OFF
                }
                lastShiftTap = now
            }
            KeyAction.SwitchSymbols -> { symbols = true; symbolPage = 0; symbolShifted = false }
            KeyAction.SwitchHarakat -> harakat = !harakat
            KeyAction.SwitchLetters -> { symbols = false; symbolPage = 0; symbolShifted = false }
            KeyAction.ToggleSymbolPage -> { symbolPage = 1 - symbolPage; symbolShifted = false }
            KeyAction.ToggleSymbolShift -> symbolShifted = !symbolShifted
            KeyAction.SwitchLanguage -> {
                lang = Lang.fromId(KeyboardLanguagePolicy.nextLanguage(lang.id, prefs.enabledKeyboardLanguages))
                symbols = false; symbolPage = 0; symbolShifted = false; shift = ShiftState.OFF
                autoCap()
            }
        }
        val keepEmojiPanel = shouldKeepEmojiPanelVisible(activePanel, action)
        val keepTranslationPanelVisible = TranslationDraftPolicy.shouldKeepPanelVisibleForHostInput(
            panelOpen = activePanel == "translate",
            translationInputFocused = root?.translationInputFocused == true,
        )
        if (!keepEmojiPanel && !keepTranslationPanelVisible && action != KeyAction.SwitchLanguage && action != KeyAction.SwitchSymbols && action != KeyAction.SwitchHarakat && action != KeyAction.SwitchLetters && action != KeyAction.ToggleSymbolPage && action != KeyAction.ToggleSymbolShift) activePanel = null
        if (!keepEmojiPanel || keepTranslationPanelVisible) refresh()
    }

    private fun recordManualSuggestionKey(action: KeyAction, insertedText: String? = null) = synchronized(YamanSync.identityLock) {
        val changed = when (action) {
            is KeyAction.Text -> suggestionSuppression.noteManualInput(insertedText ?: action.text)
            KeyAction.Space -> suggestionSuppression.noteManualInput(insertedText ?: " ")
            KeyAction.Enter -> suggestionSuppression.noteManualInput(insertedText ?: "\n")
            KeyAction.Backspace -> {
                suggestionSuppression.resetManualProgress()
                false
            }
            else -> false
        }
        if (changed) persistSuggestionSuppression()
    }

    private fun persistSuggestionSuppression() = synchronized(YamanSync.identityLock) {
        localPrefs.edit()
            .putStringSet("suppressed_suggestions", suggestionSuppression.hiddenCandidates())
            .apply()
        notifySyncDataChanged("suppressed_suggestions")
    }

    private fun closeGoogleSearch(refreshUi: Boolean = true) {
        GoogleSearchSession.end()
        googleSearchHostIdentity = null
        if (activePanel == "google") activePanel = null
        googleSearchSuggestions = emptyList()
        if (refreshUi) refresh() else {
            root?.setGoogleSearchMode(false)
            root?.setPanel(activePanel)
        }
    }

    private fun startAiRequest(prompt: String, style: AiAnswerStyle, targetWordCount: Int?) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank()) {
            aiAnswerStatus = if (prefs.appLanguage == "ar") "اكتب طلبًا أولًا." else "Enter a request first."
            return
        }
        learnAiPromptDraft(cleanPrompt, includeFinalWord = true)
        val key = runCatching { aiApiKeyStore.selectedKey() }.getOrNull()
        if (key.isNullOrBlank()) {
            cancelAiRequest()
            aiAnswerText = ""
            aiAnswerStatus = if (prefs.appLanguage == "ar") "أضف مفتاح Gemini واختره من الإعدادات أولًا." else "Add and select a Gemini API key in Settings first."
            return
        }
        aiLastPrompt = cleanPrompt
        aiAnswerText = ""
        aiAnswerStatus = if (prefs.appLanguage == "ar") "جارٍ إنشاء الإجابة…" else "Generating answer…"
        aiRequestInFlight = true
        aiAnswerStyle = style
        aiTargetWordCount = targetWordCount?.takeIf { it in AI_WORD_LIMITS }
        val generation = ++aiRequestGeneration
        refresh()
        ensureGeminiAiClient().answer(
            apiKey = key,
            userRequest = cleanPrompt,
            style = style,
            targetWordCount = aiTargetWordCount,
        ) { answer, error ->
            mainHandler.post {
                if (imeDestroyed || generation != aiRequestGeneration || activePanel != "ai") return@post
                if (answer != null) {
                    aiAnswerText = answer
                    aiAnswerStatus = ""
                } else {
                    aiAnswerText = ""
                    aiAnswerStatus = aiErrorText(error ?: "request_failed")
                }
                aiRequestInFlight = false
                refresh()
            }
        }
    }

    private fun cancelAiRequest() {
        aiRequestGeneration++
        geminiAiClient?.cancel()
        aiRequestInFlight = false
        if (aiAnswerStatus == (if (prefs.appLanguage == "ar") "جارٍ إنشاء الإجابة…" else "Generating answer…")) {
            aiAnswerStatus = ""
        }
    }

    private fun ensureGeminiAiClient(): GeminiAiClient =
        geminiAiClient ?: GeminiAiClient().also { geminiAiClient = it }

    private fun aiErrorText(error: String): String = when (error) {
        "missing_api_key" -> if (prefs.appLanguage == "ar") "أضف مفتاح Gemini واختره." else "Add and select a Gemini key."
        "empty_prompt" -> if (prefs.appLanguage == "ar") "اكتب طلبًا أولًا." else "Enter a request first."
        "prompt_too_long" -> if (prefs.appLanguage == "ar") "الطلب طويل جدًا؛ اختصره وحاول مجددًا." else "Request is too long; shorten it and try again."
        "invalid_word_limit" -> if (prefs.appLanguage == "ar") "اختر عدد كلمات صالحًا." else "Choose a valid word count."
        "api_access_denied" -> if (prefs.appLanguage == "ar") "رفضت Google المفتاح أو صلاحية الوصول." else "Google rejected the key or its access."
        "model_unavailable" -> if (prefs.appLanguage == "ar") "النموذج غير متاح لهذا المفتاح." else "This model is unavailable for the selected key."
        "request_timeout" -> if (prefs.appLanguage == "ar") "انتهت مهلة الطلب؛ حاول مجددًا." else "The request timed out; try again."
        "quota_exhausted" -> if (prefs.appLanguage == "ar") "وصلت إلى حد الاستخدام المتاح لهذا المفتاح." else "This key has reached its available usage limit."
        "service_unavailable" -> if (prefs.appLanguage == "ar") "خدمة Google غير متاحة مؤقتًا." else "Google's service is temporarily unavailable."
        "network_unavailable" -> if (prefs.appLanguage == "ar") "تعذّر الاتصال بالإنترنت." else "Could not connect to the internet."
        "empty_response" -> if (prefs.appLanguage == "ar") "لم تصل إجابة؛ أعد المحاولة." else "No answer was returned; try again."
        else -> if (prefs.appLanguage == "ar") "تعذّر إنشاء الإجابة. تحقق من المفتاح والاتصال." else "Could not generate an answer. Check the key and connection."
    }

    private fun handleGoogleSearchKey(action: KeyAction) {
        val editingUrl = activePanel == "google_search_url" && root?.googleSearchUrlInputIsFocused == true
        when (action) {
            is KeyAction.Text -> {
                val text = if (shift != ShiftState.OFF && lang.latin) action.text.uppercase() else action.text
                if (editingUrl) root?.handleGoogleSearchUrlInput(KeyAction.Text(text)) else root?.appendGoogleSearchText(text)
                if (shift == ShiftState.ON) shift = ShiftState.OFF
            }
            KeyAction.Space -> if (editingUrl) root?.handleGoogleSearchUrlInput(KeyAction.Space) else root?.appendGoogleSearchText(" ")
            KeyAction.Backspace -> if (editingUrl) root?.handleGoogleSearchUrlInput(KeyAction.Backspace) else root?.deleteGoogleSearchBackward()
            KeyAction.Enter -> if (editingUrl) root?.handleGoogleSearchUrlInput(KeyAction.Enter) else root?.submitGoogleSearch()
            KeyAction.Shift -> {
                val now = SystemClock.uptimeMillis()
                shift = when {
                    now - lastShiftTap < 350 -> ShiftState.CAPS
                    shift == ShiftState.OFF -> ShiftState.ON
                    else -> ShiftState.OFF
                }
                lastShiftTap = now
            }
            KeyAction.SwitchSymbols -> { symbols = true; symbolPage = 0; symbolShifted = false }
            KeyAction.SwitchHarakat -> harakat = !harakat
            KeyAction.SwitchLetters -> { symbols = false; symbolPage = 0; symbolShifted = false }
            KeyAction.ToggleSymbolPage -> { symbolPage = 1 - symbolPage; symbolShifted = false }
            KeyAction.ToggleSymbolShift -> symbolShifted = !symbolShifted
            KeyAction.SwitchLanguage -> {
                lang = Lang.fromId(KeyboardLanguagePolicy.nextLanguage(lang.id, prefs.enabledKeyboardLanguages))
                symbols = false
                symbolPage = 0
                symbolShifted = false
                shift = ShiftState.OFF
            }
        }
    }

    /** AI prompt entry is isolated from the host field, learning model and sync pipeline. */
    private fun handleAiPromptKey(action: KeyAction) {
        when (action) {
            is KeyAction.Text -> {
                val text = if (shift != ShiftState.OFF && lang.latin) action.text.uppercase() else action.text
                root?.appendAiPromptText(text)
                if (shift == ShiftState.ON) shift = ShiftState.OFF
            }
            KeyAction.Space -> {
                root?.appendAiPromptText(" ")
            }
            KeyAction.Backspace -> {
                root?.deleteAiPromptBackward()
            }
            KeyAction.Enter -> root?.submitAiPrompt()
            KeyAction.Shift -> {
                val now = SystemClock.uptimeMillis()
                shift = when {
                    now - lastShiftTap < 350 -> ShiftState.CAPS
                    shift == ShiftState.OFF -> ShiftState.ON
                    else -> ShiftState.OFF
                }
                lastShiftTap = now
            }
            KeyAction.SwitchSymbols -> { symbols = true; symbolPage = 0; symbolShifted = false }
            KeyAction.SwitchHarakat -> harakat = !harakat
            KeyAction.SwitchLetters -> { symbols = false; symbolPage = 0; symbolShifted = false }
            KeyAction.ToggleSymbolPage -> { symbolPage = 1 - symbolPage; symbolShifted = false }
            KeyAction.ToggleSymbolShift -> symbolShifted = !symbolShifted
            KeyAction.SwitchLanguage -> {
                lang = Lang.fromId(KeyboardLanguagePolicy.nextLanguage(lang.id, prefs.enabledKeyboardLanguages))
                symbols = false
                symbolPage = 0
                symbolShifted = false
                shift = ShiftState.OFF
            }
        }
    }

    override fun onUiAction(action: String, value: String) {
        var showOfflineNotice = false
        val panelWhenActionBegan = activePanel
        when (action) {
            "translation_selection" -> {
                val parts = value.split('|', limit = 2)
                val start = parts.getOrNull(0)?.toIntOrNull()
                val end = parts.getOrNull(1)?.toIntOrNull()
                if (start != null && end != null) {
                    translationSelectionStart = start.coerceIn(0, translationDraft.length)
                    translationSelectionEnd = end.coerceIn(0, translationDraft.length)
                }
            }
            "tool" -> {
                if (value == "mic") {
                    toggleDictation(TARGET_HOST)
                } else if (value == "google") {
                    if (activePanel == "ai") cancelAiRequest()
                    googleSearchSuggestions = GoogleSearchSuggestionsPolicy.snapshot(currentSuggestions(prefs))
                    if (activePanel == "translate") cancelTranslation()
                    activePanel = "google"
                    googleSearchHostIdentity = activeEditorIdentity
                    GoogleSearchSession.begin()
                } else if (value == "ai") {
                    if (googleSearchUiActive) closeGoogleSearch(refreshUi = false)
                    if (activePanel == "ai") {
                        cancelAiRequest()
                        activePanel = null
                    } else {
                        if (activePanel == "translate") cancelTranslation()
                        activePanel = "ai"
                        aiKeyboardVisible = true
                    }
                } else {
                    val id = if (value == "tr") "translate" else value
                    if (id == "translate" && activePanel != "translate" && !hasInternetConnection()) showOfflineNotice = true
                    val nextPanel = if (activePanel == id) null else id
                    if (activePanel == "translate" && nextPanel != "translate") cancelTranslation()
                    activePanel = nextPanel
                    if (id == "clip") savePrimaryClip()
                }
            }
            "google_search_close" -> closeGoogleSearch(refreshUi = false)
            "google_suggestion" -> root?.applyGoogleSearchSuggestion(value)
            "google_search_show_keyboard" -> root?.setGoogleSearchKeyboardVisible(true)
            "google_search_hide_keyboard" -> root?.setGoogleSearchKeyboardVisible(false)
            "ai_close" -> {
                cancelAiRequest()
                activePanel = null
                aiKeyboardVisible = true
            }
            "ai_keyboard" -> aiKeyboardVisible = value == "true"
            "ai_prompt_focus" -> aiKeyboardVisible = true
            "ai_prompt_changed" -> {
                if (value.trim() != aiLastPrompt) {
                    if (aiRequestInFlight) cancelAiRequest()
                    aiAnswerText = ""
                    aiAnswerStatus = ""
                    aiLastPrompt = ""
                }
                learnAiPromptDraft(value, includeFinalWord = false)
            }
            "ai_suggestion" -> root?.applyAiSuggestion(value)
            "ai_submit" -> runCatching { JSONObject(value) }.getOrNull()?.let { payload ->
                val prompt = payload.optString("prompt").trim()
                val selectedStyle = AiAnswerStyle.fromStored(payload.optString("style"))
                val words = if (payload.has("words") && !payload.isNull("words")) {
                    payload.optInt("words", -1).takeIf { it in AI_WORD_LIMITS }
                } else null
                aiAnswerStyle = selectedStyle
                aiTargetWordCount = words
                startAiRequest(prompt, aiAnswerStyle, aiTargetWordCount)
            }
            "ai_preference_changed" -> runCatching { JSONObject(value) }.getOrNull()?.let { payload ->
                aiAnswerStyle = AiAnswerStyle.fromStored(payload.optString("style"))
                aiTargetWordCount = if (payload.has("words") && !payload.isNull("words")) {
                    payload.optInt("words", -1).takeIf { it in AI_WORD_LIMITS }
                } else null
                if (payload.optBoolean("regenerate", false) && aiLastPrompt.isNotBlank()) {
                    startAiRequest(aiLastPrompt, aiAnswerStyle, aiTargetWordCount)
                }
            }
            "ai_copy" -> if (value.isNotBlank()) {
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Yaman AI", value))
            }
            "ai_paste" -> if (value.isNotBlank()) {
                val input = currentInputConnection
                val before = input?.getTextBeforeCursor(120, 0)?.toString().orEmpty()
                if (input?.commitText(value, 1) == true) learnPastedText(value, before)
            }
            "ai_keys_open" -> {
                activePanel = "ai_api_keys"
                root?.setPanel(activePanel)
                aiApiKeyStatus = ""
                cachedAiApiKeySummaries = runCatching { aiApiKeyStore.summaries() }.getOrDefault(emptyList())
                root?.updateAiApiKeySettings(cachedAiApiKeySummaries, aiApiKeyStatus)
                root?.showAiApiKeySettings()
            }
            "ai_keys_close" -> activePanel = "set"
            "ai_key_add" -> {
                val saved = runCatching { aiApiKeyStore.addKey(value) }
                if (saved.isSuccess) {
                    cachedAiApiKeySummaries = runCatching { aiApiKeyStore.summaries() }.getOrDefault(emptyList())
                    aiApiKeyStatus = if (prefs.appLanguage == "ar") "تم حفظ المفتاح واختياره محليًا. لم يُرسل طلب تحقق." else "Key saved and selected on this device. No validation request was sent."
                } else {
                    aiApiKeyStatus = if (prefs.appLanguage == "ar") "تعذّر حفظ المفتاح المحمي." else "Could not save the protected key."
                }
                root?.updateAiApiKeySettings(cachedAiApiKeySummaries, aiApiKeyStatus)
            }
            "ai_key_select" -> {
                val selected = runCatching { aiApiKeyStore.select(value) }.getOrDefault(false)
                cachedAiApiKeySummaries = runCatching { aiApiKeyStore.summaries() }.getOrDefault(emptyList())
                aiApiKeyStatus = if (selected) {
                    if (prefs.appLanguage == "ar") "تم اختيار المفتاح النشط." else "Active key selected."
                } else {
                    if (prefs.appLanguage == "ar") "تعذّر اختيار المفتاح." else "Could not select that key."
                }
                root?.updateAiApiKeySettings(cachedAiApiKeySummaries, aiApiKeyStatus)
            }
            "ai_key_delete" -> {
                val deleted = runCatching { aiApiKeyStore.delete(value) }.getOrDefault(false)
                cachedAiApiKeySummaries = runCatching { aiApiKeyStore.summaries() }.getOrDefault(emptyList())
                aiApiKeyStatus = if (deleted) {
                    if (prefs.appLanguage == "ar") "تم حذف المفتاح." else "Key deleted."
                } else {
                    if (prefs.appLanguage == "ar") "تعذّر حذف المفتاح." else "Could not delete that key."
                }
                if (deleted && cachedAiApiKeySummaries.none { it.selected }) cancelAiRequest()
                root?.updateAiApiKeySettings(cachedAiApiKeySummaries, aiApiKeyStatus)
            }
            "google_search_url_open" -> activePanel = "google_search_url"
            "google_search_url_save" -> {
                val normalized = GoogleSearchUrlPolicy.normalize(value)
                if (normalized == null) {
                    root?.showGoogleSearchUrlEditorError(
                        if (prefs.appLanguage == "ar") "أدخل رابطاً صحيحاً يبدأ بـ http:// أو https://."
                        else "Enter a valid http:// or https:// URL."
                    )
                } else {
                    KeyboardPreferences.set(this, "google_search_url", normalized)
                    if (ImeSyncPolicy.isSyncablePreference("google_search_url")) notifySyncDataChanged("google_search_url")
                    activePanel = "set"
                }
            }
            "translation_keys_open" -> {
                cancelTranslation()
                activePanel = "translation_keys"
                translationApiKeyStatus = ""
                reloadTranslationApiKeySummaries()
            }
            "translation_keys_close" -> {
                activePanel = "set"
            }
            "translation_api_ack" -> {
                localPrefs.edit()
                    .putBoolean("translation_api_free_tier_ack_v1", value == "true")
                    .apply()
            }
            "translation_key_add" -> {
                val enteredKey = value.trim()
                if (enteredKey.isEmpty()) {
                    translationApiKeyStatus = if (prefs.appLanguage == "ar") "أدخل مفتاح API أولاً." else "Enter an API key first."
                } else {
                    translationApiKeyStatus = if (prefs.appLanguage == "ar") "جارٍ التحقق من المفتاح…" else "Validating key…"
                    val managerGeneration = translationKeyManagerGeneration
                    ensureGeminiTranslationClient().validateKey(enteredKey) { valid, error ->
                        mainHandler.post {
                            if (managerGeneration != translationKeyManagerGeneration || activePanel != "translation_keys") return@post
                            if (valid) {
                                runCatching { translationApiKeyStore.addVerifiedKey(enteredKey) }
                                    .onSuccess {
                                        translationApiKeyStatus = if (prefs.appLanguage == "ar") "تم التحقق واختيار المفتاح." else "Key validated and selected."
                                        reloadTranslationApiKeySummaries()
                                    }
                                    .onFailure {
                                        translationApiKeyStatus = if (prefs.appLanguage == "ar") "تعذّر حفظ المفتاح المحمي." else "Could not save the protected key."
                                    }
                            } else {
                                translationApiKeyStatus = translationApiKeyErrorText(error ?: "validation_failed")
                            }
                            refresh()
                        }
                    }
                }
            }
            "translation_key_select" -> {
                val selected = runCatching { translationApiKeyStore.select(value) }.getOrDefault(false)
                if (selected) reloadTranslationApiKeySummaries()
                translationApiKeyStatus = if (selected) {
                    if (prefs.appLanguage == "ar") "تم اختيار المفتاح." else "Key selected."
                } else {
                    if (prefs.appLanguage == "ar") "تعذّر اختيار المفتاح." else "Could not select that key."
                }
            }
            "translation_key_delete" -> {
                val deleted = runCatching { translationApiKeyStore.delete(value) }.getOrDefault(false)
                if (deleted) reloadTranslationApiKeySummaries()
                translationApiKeyStatus = if (deleted) {
                    if (prefs.appLanguage == "ar") "تم حذف المفتاح." else "Key deleted."
                } else {
                    if (prefs.appLanguage == "ar") "تعذّر حذف المفتاح." else "Could not delete that key."
                }
            }
            "setting" -> {
                val key = value.substringBefore('|')
                val v = value.substringAfter('|', "")
                KeyboardPreferences.set(this, key, v)
                if (ImeSyncPolicy.isSyncablePreference(key)) notifySyncDataChanged(key)
                if (key == "seven_suggestions" && v == "true") suggestionToolbarDismissed = false
                if (key == "default_language") lang = Lang.fromId(prefs.defaultLanguage)
                if (key == "enabled_keyboard_languages" && lang.id !in prefs.enabledKeyboardLanguages) {
                    lang = Lang.fromId(prefs.defaultLanguage)
                    symbols = false
                    shift = ShiftState.OFF
                    autoCap()
                }
            }
            "yaman_account_open" -> runCatching {
                startActivity(Intent(this, com.yaman.keyboard.AccountActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            "height_mode" -> activePanel = null
            "toolbar_order" -> { KeyboardPreferences.set(this, "toolbar_order", value); notifySyncDataChanged("toolbar_order") }
            "suggest" -> {
                suggestionSuppression.resetManualProgress()
                acceptSuggestion(value)
            }
            "suggest_translation" -> {
                suggestionSuppression.resetManualProgress()
                activePanel = "translate"
                replaceTranslationSuggestion(value)
            }
            "delete_suggestion" -> synchronized(YamanSync.identityLock) {
                if (suggestionSuppression.suppress(value)) persistSuggestionSuppression()
                refresh()
            }
            "suggestion_toolbar" -> suggestionToolbarDismissed = true
            "letter_shortcut_insert" -> {
                suggestionSuppression.resetManualProgress()
                // Insert the selected local shortcut directly; never pass it through word learning or community contribution.
                if (activePanel == "translate" && root?.translationInputFocused == true) {
                    replaceTranslationSelection(value)
                } else {
                    currentInputConnection?.commitText(value, 1)
                    skipNextCompletedWordAfterShortcut = true
                    shift = ShiftState.OFF
                    autoCap()
                }
            }
            "translation_clear" -> {
                suggestionSuppression.resetManualProgress()
                clearTranslationInput()
            }
            "clip_paste" -> {
                suggestionSuppression.resetManualProgress()
                clipAt(value.toIntOrNull())?.let { entry ->
                    val input = currentInputConnection
                    val before = input?.getTextBeforeCursor(120, 0)?.toString().orEmpty()
                    if (input?.commitText(entry.text, 1) == true) learnPastedText(entry.text, before)
                }
                activePanel = null
            }
            "clip_pin" -> {
                val entry = clipAt(value.toIntOrNull())
                entry?.pinned = !(entry?.pinned ?: false)
                saveClips(); activePanel = "clip"
            }
            "clip_delete" -> { clipAt(value.toIntOrNull())?.let { clips.remove(it) }; saveClips(); activePanel = "clip" }
            "quran_insert" -> {
                if (!isSensitiveInput()) {
                    val verse = runCatching { QuranCatalog.load(this).verse(value) }.getOrNull()
                    val input = currentInputConnection
                    if (verse != null && input?.commitText(verse.insertionText, 1) == true) {
                        suggestionSuppression.resetManualProgress()
                        synchronized(YamanSync.identityLock) {
                            val updatedHistory = QuranSearch.addToHistory(quranHistory, verse.referenceKey)
                            quranHistory.clear()
                            quranHistory.addAll(updatedHistory)
                            localPrefs.edit().putString("quran_history", JSONArray(quranHistory).toString()).apply()
                            notifySyncDataChanged("quran_history")
                        }
                        activePanel = "quran"
                    }
                }
            }
            "emoji_insert" -> {
                suggestionSuppression.resetManualProgress()
                insertEmoji(value, "")
            }
            "emoji_repeat" -> {
                suggestionSuppression.resetManualProgress()
                val parts = value.split('\u0000', limit = 3)
                val count = parts.getOrNull(0)?.toIntOrNull()
                val before = parts.getOrNull(1).orEmpty()
                val after = parts.getOrNull(2).orEmpty()
                if (count != null && count in EMOJI_REPEAT_COUNTS && before.isNotEmpty()) {
                    insertEmojiRepeated(before, after, count)
                }
            }
            "emoji_pair" -> {
                suggestionSuppression.resetManualProgress()
                val parts = value.split('\u0000', limit = 2)
                if (parts.size == 2) insertEmoji(parts[0], parts[1])
            }
            "translate_target" -> {
                targetLanguage = value
                synchronized(YamanSync.identityLock) {
                    recentTargetLanguages = TranslationLanguages.recordRecent(recentTargetLanguages, value)
                    localPrefs.edit()
                        .putString("translate_target", value)
                        .putString("recent_translate_targets", recentTargetLanguages.joinToString(","))
                        .apply()
                }
                notifySyncDataChanged("translate_target")
                notifySyncDataChanged("recent_translate_targets")
                cancelTranslation()
                translationStatus = ""
            }
            "calculator_insert" -> {
                if (value.isNotBlank() && currentInputConnection?.commitText(value, 1) == true) {
                    root?.clearCalculatorInput()
                    activePanel = "calculator"
                }
            }
            "calculator_error" -> Toast.makeText(
                this,
                if (prefs.appLanguage == "ar") "أكمل العملية الحسابية أولاً." else "Complete the calculation first.",
                Toast.LENGTH_SHORT,
            ).show()
            "dictate_translation" -> toggleDictation(TARGET_TRANSLATION)
            "dictate_ai" -> toggleDictation(TARGET_AI)
            "close_panel" -> activePanel = null
        }
        if (panelWhenActionBegan == "translation_keys" && activePanel != "translation_keys") {
            translationKeyManagerGeneration++
        }
        refresh()
        if (showOfflineNotice) showOfflineTranslationNotice()
    }

    private fun handleEnter() {
        val info = currentInputEditorInfo
        if (info == null) { sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER); return }
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        val noEnterAction = (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        val multiline = (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        if (EnterButtonPolicy.shouldPerformEditorAction(
                translationPanelOpen = activePanel == "translate",
                editorAction = action,
                noEnterAction = noEnterAction,
                multiline = multiline,
            ))
            currentInputConnection?.performEditorAction(action)
        else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    private fun autoCap() {
        if (lang.latin && !symbols && shift == ShiftState.OFF) {
            val info = currentInputEditorInfo ?: return
            val caps = currentInputConnection?.getCursorCapsMode(info.inputType) ?: 0
            if (caps != 0) shift = ShiftState.ON
        }
    }

    private fun enterLabel(): String = if (googleSearchUiActive) {
        if (prefs.appLanguage == "ar") "بحث" else "Search"
    } else EnterButtonPolicy.label(
        translationPanelOpen = activePanel == "translate",
        inputLanguage = EnterButtonPolicy.translationSourceLanguage(translationDraft, lang),
        editorAction = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_UNSPECIFIED,
    )

    private fun refresh() {
        val v = root ?: return
        val current = prefs
        val layout = if (symbols) KeyboardLayouts.symbolsFor(lang, symbolPage, symbolShifted) else lang.layout
        val candidates = if (googleSearchUiActive) googleSearchSuggestions else currentSuggestions(current)
        v.render(current, layout, shift, enterLabel(), lang, candidates, visibleClips().map { it.text to it.pinned },
            recentEmojis.toList(), quranHistory.toList(), translationDraft, translationSelectionStart, translationSelectionEnd,
            translationStatus, dictationActive, dictationTarget, harakatPopupOpen = harakat,
            apiKeys = cachedTranslationApiKeySummaries,
            apiKeyStatus = translationApiKeyStatus,
            apiFreeTierAcknowledged = localPrefs.getBoolean("translation_api_free_tier_ack_v1", false),
            aiKeys = cachedAiApiKeySummaries,
            aiKeyStatus = aiApiKeyStatus,
            aiAnswer = aiAnswerText,
            aiAnswerStatus = aiAnswerStatus,
            aiRequestInFlight = aiRequestInFlight,
            aiStyle = aiAnswerStyle,
            aiTargetWordCount = aiTargetWordCount,
            aiKeyboardVisible = aiKeyboardVisible)
        v.setGoogleSearchMode(googleSearchUiActive)
        v.setPanel(activePanel)
        v.setExpandedSuggestionMode(
            active = shouldShowExpandedSuggestionToolbar(
                sevenSuggestions = current.sevenSuggestions,
                hasInputText = hasNonEmptyActiveInput(),
                candidateCount = candidates.size,
            ) && !googleSearchUiActive && !suggestionToolbarDismissed &&
                (activePanel == null || activePanel == "translate"),
        )
    }

    private fun hasNonEmptyActiveInput(): Boolean {
        if (activePanel == "translate" && root?.translationInputFocused == true) return translationDraft.isNotBlank()
        val ic = currentInputConnection ?: return false
        return ic.getTextBeforeCursor(120, 0)?.toString().orEmpty().isNotBlank() ||
            ic.getTextAfterCursor(120, 0)?.toString().orEmpty().isNotBlank()
    }

    private fun suggestionTextBeforeCursor(ic: InputConnection): String {
        var requestedLength = 120
        var before = ic.getTextBeforeCursor(requestedLength, 0)?.toString() ?: return ""
        while (before.length >= requestedLength && suggestionContextMayContinueWord(before)) {
            if (requestedLength >= MAX_SUGGESTION_CONTEXT_LENGTH) break
            val nextLength = minOf(requestedLength * 2, MAX_SUGGESTION_CONTEXT_LENGTH)
            val expanded = ic.getTextBeforeCursor(nextLength, 0)?.toString() ?: break
            if (expanded.length <= before.length) break
            before = expanded
            requestedLength = nextLength
        }
        return before
    }

    private fun currentSuggestions(prefs: KeyboardPreferences): List<String> {
        if (symbols || prefs.fontSize < 1 || activePanel == "quran") return emptyList()
        val aiPromptActive = activePanel == "ai"
        val translationInputActive = activePanel == "translate" &&
            (root?.translationInputFocused == true || root?.translationPanelOpen != true)
        val before = when {
            aiPromptActive -> {
                if (isSensitiveInput()) return emptyList()
                LearningPrivacyPolicy.sanitizeForLearning(root?.aiPromptTextBeforeCursor.orEmpty())
            }
            translationInputActive -> {
                if (isSensitiveInput() || translationSelectionStart != translationSelectionEnd) return emptyList()
                translationDraft.substring(0, translationSelectionStart.coerceIn(0, translationDraft.length))
            }
            else -> {
                val ic = currentInputConnection ?: return emptyList()
                val type = currentInputEditorInfo?.inputType ?: 0
                val cls = type and InputType.TYPE_MASK_CLASS
                if (cls != InputType.TYPE_CLASS_TEXT || isSensitiveInput() || ic.getSelectedText(0)?.isNotEmpty() == true) return emptyList()
                suggestionTextBeforeCursor(ic)
            }
        }
        val wordSuggestions = suggestionsForText(
            before,
            prefs,
            maxSuggestions = if (translationInputActive || aiPromptActive) 4 else null,
        )
        if (translationInputActive) return wordSuggestions
        val emojiContext = EmojiContextSuggestions.context(before, lang)
        val emojiSuggestions = EmojiContextSuggestions.suggest(
            context = emojiContext,
            language = lang,
            learned = if (prefs.learnWords) learnedEmojiContextsByLanguage.getValue(lang) else emptyMap(),
        )
        return (wordSuggestions + emojiSuggestions).distinct()
            .filterNot(suggestionSuppression::isSuppressed).take(
            if (aiPromptActive) 4 else if (prefs.sevenSuggestions) 7 else if (lang == Lang.AR) 4 else 3,
        )
    }

    private fun suggestionsForText(
        before: String,
        prefs: KeyboardPreferences,
        maxSuggestions: Int? = null,
    ): List<String> {
        val prefix = suggestionPrefix(before)
        val context = if (prefix.isEmpty()) before else before.dropLast(prefix.length)
        val contextWords = WORD_REGEX.findAll(context).map { it.value.lowercase(Locale.ROOT) }
            .filter { isSuggestionLanguageText(it, Lang.AR) }.toList()
        val activePrefixes = activeDialectPrefixes(contextWords, acceptedArabicSuggestionTrail, acceptedArabicPhrasePrefixes)
        if (acceptedArabicPhrasePrefixes.isNotEmpty() && activePrefixes.isEmpty()) clearAcceptedDialectSuggestions()
        val engine = suggestionEngine ?: return emptyList()
        return engine.suggest(
            prefix = prefix,
            beforeWord = context,
            learned = learnedWords,
            enabled = prefs.learnWords,
            learnedNextWords = learnedNextWords,
            language = lang,
            learnedRecentNextWords = learnedRecentNextWords,
            personalArabicPhrases = if (prefs.learnWords && lang == Lang.AR) favoriteArabicPhrases else emptyMap(),
            acceptedDialectPrefixes = if (lang == Lang.AR) activePrefixes else emptySet(),
            dialectProfile = if (prefs.learnWords && lang == Lang.AR) arabicDialectProfile else emptyMap(),
            maxSuggestions = maxSuggestions ?: if (prefs.sevenSuggestions) 7 else if (lang == Lang.AR) 4 else 3,
            suppressedCandidates = suggestionSuppression.hiddenCandidates(),
        )
    }

    private fun acceptSuggestion(word: String) {
        suggestionSuppression.resetManualProgress()
        if (isSensitiveInput()) return
        if (EmojiContextSuggestions.isEligibleEmoji(word)) {
            acceptEmojiSuggestion(word)
            return
        }
        val ic = currentInputConnection ?: return
        if (ic.getSelectedText(0)?.isNotEmpty() == true) return
        val before = suggestionTextBeforeCursor(ic)
        val after = ic.getTextAfterCursor(1, 0)?.toString().orEmpty()
        val plan = suggestionReplacementPlan(before, after, word)
        ic.beginBatchEdit()
        try {
            val cursor = hostSelectionStart
            val replacedComposingRegion = plan.prefixLength > 0 &&
                hostSelectionStart == hostSelectionEnd && cursor >= plan.prefixLength &&
                ic.setComposingRegion(cursor - plan.prefixLength, cursor)
            if (plan.prefixLength > 0 && !replacedComposingRegion &&
                !ic.deleteSurroundingText(plan.prefixLength, 0)) return
            if (!ic.commitText(plan.textToCommit, 1)) return
        } finally {
            ic.endBatchEdit()
        }
        remember(word, plan.contextBefore)
        noteAcceptedDialectSuggestion(word, plan.contextBefore)
        shift = ShiftState.OFF; autoCap(); activePanel = null
    }

    private fun acceptEmojiSuggestion(emoji: String) {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        recordEmojiChoice(before, emoji)
        if (before.isNotEmpty() && !before.last().isWhitespace() && before.last() !in "([\"{") ic.commitText(" ", 1)
        ic.commitText("$emoji ", 1)
        rememberRecentEmoji(emoji)
        shift = ShiftState.OFF
        autoCap()
        activePanel = null
    }

    private fun learnCompletedWord() {
        if (skipNextCompletedWordAfterShortcut) {
            skipNextCompletedWordAfterShortcut = false
            return
        }
        if (isSensitiveInput()) return
        val before = currentInputConnection?.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        rememberLastWordBeforeCursor(before)
    }

    private fun learnCompletedTranslationWord() {
        if (translationSelectionStart != translationSelectionEnd || isSensitiveInput()) return
        val cursor = translationSelectionStart.coerceIn(0, translationDraft.length)
        rememberLastWordBeforeCursor(translationDraft.substring(0, cursor))
    }

    private fun rememberLastWordBeforeCursor(before: String) {
        val safeBefore = LearningPrivacyPolicy.sanitizeForLearning(before)
        val match = Regex("[\\p{L}][\\p{L}\\p{M}'’]*$").find(safeBefore) ?: return
        val contextBefore = safeBefore.dropLast(match.value.length)
        remember(match.value, contextBefore)
    }

    private fun learnAiPromptDraft(prompt: String, includeFinalWord: Boolean) {
        if (!prefs.learnWords || isSensitiveInput()) return
        val safeText = LearningPrivacyPolicy.sanitizeForLearning(prompt)
        var commonPrefixLength = 0
        val commonLimit = minOf(safeText.length, aiLearnedPromptSnapshot.length)
        while (commonPrefixLength < commonLimit && safeText[commonPrefixLength] == aiLearnedPromptSnapshot[commonPrefixLength]) {
            commonPrefixLength++
        }
        val start = if (commonPrefixLength == aiLearnedPromptSnapshot.length) {
            aiLearnedPromptSnapshot.length
        } else {
            safeText.take(commonPrefixLength).indexOfLast(::isLearningBoundary).plus(1).coerceAtLeast(0)
        }
        val prefix = safeText.substring(0, start)
        val tail = safeText.substring(start)
        val consumed = learnTextTokens(tail, prefix, includeFinalWord)
        if (consumed > 0 || safeText.isEmpty()) {
            var snapshotEnd = start + consumed
            while (snapshotEnd < safeText.length && isLearningBoundary(safeText[snapshotEnd])) snapshotEnd++
            aiLearnedPromptSnapshot = safeText.substring(0, snapshotEnd)
        }
    }

    /** Returns how many characters can be safely marked as learned; the final partial word can wait. */
    private fun learnTextTokens(text: String, contextBefore: String, includeFinalWord: Boolean): Int {
        if (!prefs.learnWords || isSensitiveInput()) return 0
        val safeText = LearningPrivacyPolicy.sanitizeForLearning(text)
        val safeContext = LearningPrivacyPolicy.sanitizeForLearning(contextBefore)
        var consumed = 0
        for (match in WORD_REGEX.findAll(safeText)) {
            val end = match.range.last + 1
            val hasBoundaryAfter = end < safeText.length && isLearningBoundary(safeText[end])
            if (!hasBoundaryAfter && !(includeFinalWord && end == safeText.length)) continue
            remember(match.value, safeContext + safeText.substring(0, match.range.first))
            consumed = end
        }
        return consumed
    }

    private fun learnPastedText(text: String, contextBefore: String) {
        if (!prefs.learnWords || isSensitiveInput()) return
        learnTextTokens(text, contextBefore, includeFinalWord = true)
    }

    private fun isLearningBoundary(char: Char): Boolean =
        char.isWhitespace() || char in ".,!?:;،؛؟()[]{}\"'"

    private fun isWordBoundary(text: String): Boolean = text.any {
        it.isWhitespace() || it in ".,!?:;،؛؟()[]{}"
    }

    private fun remember(word: String, contextBefore: String = "") = synchronized(YamanSync.identityLock) {
        if (!prefs.learnWords || isSensitiveInput()) return
        val safeWord = LearningPrivacyPolicy.sanitizeForLearning(word).trim()
        if (safeWord.isEmpty()) return
        val safeContextBefore = LearningPrivacyPolicy.sanitizeForLearning(contextBefore)
        val key = safeWord.lowercase(Locale.ROOT)
        val previousRawToken = safeContextBefore.trimEnd().split(Regex("\\s+")).lastOrNull().orEmpty()
        if (!isPlainLearningText(key, lang) || previousRawToken.contains('@') || previousRawToken.any { it.isDigit() }) return
        if (lang == Lang.AR) {
            val favorites = completedDialectFavorites(arabicDialectSuggestions, safeContextBefore, key)
            favorites.forEach { phrase ->
                favoriteArabicPhrases[phrase] = ((favoriteArabicPhrases[phrase] ?: 0) + 1).coerceAtMost(1000)
            }
            while (favoriteArabicPhrases.size > MAX_DIALECT_FAVORITES) {
                favoriteArabicPhrases.minByOrNull { it.value }?.key?.let(favoriteArabicPhrases::remove)
            }
            if (favorites.isNotEmpty()) persistArabicDialectLearning(favoritesChanged = true)
        }
        if (!isSuggestionCandidateForLanguage(key, lang)) return
        val candidateTokens = WORD_REGEX.findAll(key).map { it.value.lowercase(Locale.ROOT) }
            .filter { isSuggestionLanguageText(it, lang) }.toList()
        val learnedTokens = candidateTokens.distinct()
        if (learnedTokens.isEmpty() || learnedTokens.any { !isLearnableSuggestionWord(it, lang) }) return
        learnedTokens.forEach { token ->
            if (token !in learnedWords && learnedWords.size >= MAX_LEARNED_WORDS) {
                learnedWords.minByOrNull { it.value }?.key?.let(learnedWords::remove)
            }
            learnedWords[token] = ((learnedWords[token] ?: 0) + 1).coerceAtMost(1000)
        }
        val contextWords = safeContextBefore.trim().split(Regex("\\s+"))
            .filter { isPlainLearningText(it, lang) }
            .map { it.lowercase(Locale.ROOT) }
            .filter { isSuggestionLanguageText(it, lang) }
            .takeLast(if (lang == Lang.AR) 3 else 2)
        if (lang == Lang.AR) {
            arabicDialectSuggestions.evidenceFor(contextWords, candidateTokens).forEach { (dialect, weight) ->
                arabicDialectProfile[dialect] = ((arabicDialectProfile[dialect] ?: 0) + weight).coerceAtMost(MAX_DIALECT_PROFILE_SCORE)
            }
            persistArabicDialectLearning(favoritesChanged = false)
        }
        if (contextWords.isNotEmpty()) {
            val context = contextWords.joinToString(" ")
            val followers = learnedNextWords.getOrPut(context) { linkedMapOf() }
            followers[key] = ((followers[key] ?: 0) + 1).coerceAtMost(1000)
            val recent = learnedRecentNextWords.getOrPut(context) { mutableListOf() }
            recent.remove(key)
            recent.add(0, key)
            while (recent.size > RECENT_CONTEXT_SUGGESTIONS) recent.removeAt(recent.lastIndex)
            trimLearnedTransitions()
        }
        persistLearnedWords()
    }

    private fun noteAcceptedDialectSuggestion(candidate: String, contextBefore: String) {
        if (lang != Lang.AR) return
        val selected = WORD_REGEX.findAll(candidate).map { it.value.lowercase(Locale.ROOT) }
            .filter { isSuggestionLanguageText(it, Lang.AR) }.toList()
        if (selected.size != 1) {
            clearAcceptedDialectSuggestions()
            return
        }
        val before = contextBefore.trimEnd()
        val atSentenceStart = before.isEmpty() || before.last() in ".!?؟۔\n"
        val contextWords = WORD_REGEX.findAll(before).map { it.value.lowercase(Locale.ROOT) }
            .filter { isSuggestionLanguageText(it, Lang.AR) }.toList()
        val continuesAcceptedTrail = !atSentenceStart && acceptedArabicSuggestionTrail.isNotEmpty() &&
            contextWords.takeLast(acceptedArabicSuggestionTrail.size) == acceptedArabicSuggestionTrail
        val trail = if (continuesAcceptedTrail) acceptedArabicSuggestionTrail + selected else selected
        if (!continuesAcceptedTrail) acceptedArabicPhrasePrefixes.clear()
        acceptedArabicSuggestionTrail.clear()
        acceptedArabicSuggestionTrail.addAll(trail.takeLast(MAX_TRACKED_DIALECT_PREFIX_WORDS))
        for (size in 2..minOf(MAX_TRACKED_DIALECT_PREFIX_WORDS, trail.size)) {
            val prefix = trail.take(size)
            if (arabicDialectSuggestions.hasPhrasePrefix(prefix)) acceptedArabicPhrasePrefixes.add(prefix)
        }
    }

    private fun clearAcceptedDialectSuggestions() {
        acceptedArabicSuggestionTrail.clear()
        acceptedArabicPhrasePrefixes.clear()
    }

    private fun persistArabicDialectLearning(favoritesChanged: Boolean) = synchronized(YamanSync.identityLock) {
        val profile = JSONObject()
        arabicDialectProfile.forEach { (dialect, count) -> profile.put(dialect, count) }
        val editor = localPrefs.edit().putString("arabic_dialect_profile", profile.toString())
        if (favoritesChanged) {
            val favorites = JSONObject()
            favoriteArabicPhrases.forEach { (phrase, count) -> favorites.put(phrase, count) }
            editor.putString("favorite_arabic_dialect_phrases", favorites.toString())
        }
        editor.apply()
        notifySyncDataChanged("arabic_dialect_profile")
        if (favoritesChanged) notifySyncDataChanged("favorite_arabic_dialect_phrases")
    }

    private fun loadArabicDialectLearning() {
        val knownDialects = arabicDialectSuggestions.dialectNames
        runCatching {
            val profile = JSONObject(localPrefs.getString("arabic_dialect_profile", "{}") ?: "{}")
            val keys = profile.keys()
            while (keys.hasNext()) {
                val dialect = keys.next()
                val score = profile.optInt(dialect).coerceIn(0, MAX_DIALECT_PROFILE_SCORE)
                if (dialect in knownDialects && score > 0) arabicDialectProfile[dialect] = score
            }
        }
        runCatching {
            val favorites = JSONObject(localPrefs.getString("favorite_arabic_dialect_phrases", "{}") ?: "{}")
            val keys = favorites.keys()
            while (keys.hasNext() && favoriteArabicPhrases.size < MAX_DIALECT_FAVORITES) {
                val phrase = keys.next().trim().lowercase(Locale.ROOT)
                val count = favorites.optInt(phrase).coerceIn(1, 1000)
                if (arabicDialectSuggestions.containsPhrase(phrase)) favoriteArabicPhrases[phrase] = count
            }
        }
    }

    private fun trimLearnedTransitions() {
        while (learnedNextWords.values.sumOf { it.size } > MAX_LEARNED_TRANSITIONS) {
            val weakest = learnedNextWords.entries
                .flatMap { (context, followers) -> followers.map { (word, count) -> Triple(context, word, count) } }
                .minByOrNull { it.third } ?: return
            learnedNextWords[weakest.first]?.remove(weakest.second)
            learnedRecentNextWords[weakest.first]?.remove(weakest.second)
            if (learnedNextWords[weakest.first].isNullOrEmpty()) learnedNextWords.remove(weakest.first)
            if (learnedRecentNextWords[weakest.first].isNullOrEmpty()) learnedRecentNextWords.remove(weakest.first)
        }
    }

    private fun persistLearnedWords() = synchronized(YamanSync.identityLock) {
        val editor = localPrefs.edit()
        writeLearnedData(lang, editor)
        editor.apply()
        notifySyncDataChanged("learned_words_${lang.id}")
    }

    private fun writeLearnedData(language: Lang, editor: android.content.SharedPreferences.Editor) {
        val transitions = JSONObject()
        learnedNextWordsByLanguage.getValue(language).forEach { (context, followers) ->
            transitions.put(context, JSONObject(followers as Map<*, *>))
        }
        val recentTransitions = JSONObject()
        learnedRecentNextWordsByLanguage.getValue(language).forEach { (context, words) ->
            val recent = words.distinct().take(RECENT_CONTEXT_SUGGESTIONS)
            if (recent.isNotEmpty()) recentTransitions.put(context, JSONArray(recent))
        }
        editor.putString("learned_words_${language.id}", JSONObject(learnedWordsByLanguage.getValue(language) as Map<*, *>).toString())
            .putString("learned_next_words_${language.id}", transitions.toString())
            .putString("learned_recent_next_words_${language.id}", recentTransitions.toString())
    }

    private fun insertEmoji(before: String, after: String) {
        insertEmojiRepeated(before, after, 1)
    }

    private fun insertEmojiRepeated(before: String, after: String, count: Int) {
        val ic = currentInputConnection ?: return
        val textBeforeEmoji = ic.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        if (after.isEmpty() && EmojiContextSuggestions.isEligibleEmoji(before)) recordEmojiChoice(textBeforeEmoji, before)
        ic.commitText(repeatedEmojiInsertion(before, after, count), 1)
        if (after.isNotEmpty()) {
            repeat(after.codePointCount(0, after.length)) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT) }
        }
        rememberRecentEmoji(before + after)
        activePanel = "emo"
    }

    private fun rememberRecentEmoji(value: String) = synchronized(YamanSync.identityLock) {
        recentEmojis.remove(value)
        recentEmojis.add(0, value)
        while (recentEmojis.size > 48) recentEmojis.removeAt(recentEmojis.lastIndex)
        localPrefs.edit().putString("recent_emojis", JSONArray(recentEmojis).toString()).apply()
        notifySyncDataChanged("recent_emojis")
    }

    private fun recordEmojiChoice(beforeCursor: String, emoji: String) = synchronized(YamanSync.identityLock) {
        if (isSensitiveInput() || !EmojiContextSuggestions.isEligibleEmoji(emoji)) return
        val context = EmojiContextSuggestions.context(beforeCursor, lang) ?: return
        if (prefs.learnWords) {
            val key = "${context.mode.id}|${context.cue}"
            val counts = learnedEmojiContextsByLanguage.getValue(lang).getOrPut(key) { linkedMapOf() }
            counts[emoji] = ((counts[emoji] ?: 0) + 1).coerceAtMost(1000)
            while (learnedEmojiContextsByLanguage.getValue(lang).size > MAX_LEARNED_EMOJI_CONTEXTS) {
                val oldest = learnedEmojiContextsByLanguage.getValue(lang).keys.first()
                learnedEmojiContextsByLanguage.getValue(lang).remove(oldest)
            }
            persistLearnedEmojiContexts(lang)
        }
    }

    private fun handleTranslationKey(action: KeyAction) {
        when (action) {
            is KeyAction.Text -> {
                val value = if (shift != ShiftState.OFF && lang.latin) action.text.uppercase() else action.text
                if (isWordBoundary(value)) learnCompletedTranslationWord()
                replaceTranslationSelection(value)
                if (shift == ShiftState.ON) shift = ShiftState.OFF
            }
            KeyAction.Space -> {
                learnCompletedTranslationWord()
                replaceTranslationSelection(" ")
            }
            KeyAction.Backspace -> {
                val start = minOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
                val end = maxOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
                if (start != end) {
                    replaceTranslationSelection("")
                } else if (start > 0) {
                    val previous = translationDraft.offsetByCodePoints(start, -1)
                    translationDraft = translationDraft.removeRange(previous, start)
                    translationSelectionStart = previous
                    translationSelectionEnd = previous
                    translationDraftChanged()
                }
            }
            KeyAction.Enter -> {
                learnCompletedTranslationWord()
                submitTranslation(showOfflineToast = true, finishAfterTranslation = true)
            }
            KeyAction.Shift -> {
                val now = SystemClock.uptimeMillis()
                shift = when { now - lastShiftTap < 350 -> ShiftState.CAPS; shift == ShiftState.OFF -> ShiftState.ON; else -> ShiftState.OFF }
                lastShiftTap = now
            }
            KeyAction.SwitchSymbols -> { symbols = true; symbolPage = 0; symbolShifted = false }
            KeyAction.SwitchHarakat -> harakat = !harakat
            KeyAction.SwitchLetters -> { symbols = false; symbolPage = 0; symbolShifted = false }
            KeyAction.ToggleSymbolPage -> { symbolPage = 1 - symbolPage; symbolShifted = false }
            KeyAction.ToggleSymbolShift -> symbolShifted = !symbolShifted
            KeyAction.SwitchLanguage -> {
                lang = Lang.fromId(KeyboardLanguagePolicy.nextLanguage(lang.id, prefs.enabledKeyboardLanguages))
                symbols = false
                symbolPage = 0
                symbolShifted = false
                shift = ShiftState.OFF
            }
        }
    }

    private fun replaceTranslationSelection(inserted: String) {
        val start = minOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
        val end = maxOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
        translationDraft = translationDraft.substring(0, start) + inserted + translationDraft.substring(end)
        translationSelectionStart = start + inserted.length
        translationSelectionEnd = translationSelectionStart
        translationDraftChanged()
    }

    private fun replaceTranslationSuggestion(suggestion: String) {
        if (suggestion.isBlank()) return
        val plan = translationSuggestionReplacementPlan(
            draft = translationDraft,
            selectionStart = translationSelectionStart,
            selectionEnd = translationSelectionEnd,
            suggestion = suggestion,
        )
        remember(suggestion, plan.contextBefore)
        translationDraft = plan.text
        translationSelectionStart = plan.cursorPosition
        translationSelectionEnd = plan.cursorPosition
        translationDraftChanged()
    }

    private fun translationDraftChanged() {
        cancelTranslation()
        translationStatus = ""
        refresh()
    }

    /** The only translation submission path; called by the user pressing Done in the translation panel. */
    private fun submitTranslation(showOfflineToast: Boolean, finishAfterTranslation: Boolean) {
        cancelTranslation()
        val generation = translationGeneration
        val text = translationDraft.trim()
        if (text.isBlank()) {
            translationStatus = if (prefs.appLanguage == "ar") "أدخل النص المراد ترجمته." else "Enter text to translate."
            refresh()
            return
        }
        if (!hasInternetConnection()) {
            translationStatus = ""
            refresh()
            if (showOfflineToast) showOfflineTranslationNotice()
            return
        }
        val targetTag = targetLanguage
        val targetName = TranslationLanguages.all.firstOrNull { it.code.equals(targetLanguage, ignoreCase = true) }
            ?.name ?: targetLanguage
        val hasAcknowledgedFreeTier = localPrefs.getBoolean("translation_api_free_tier_ack_v1", false)
        translationStatus = if (prefs.appLanguage == "ar") "جارٍ الترجمة…" else "Translating…"
        refresh()

        translationKeyLookupTask = try {
            translationKeyLookupExecutor.submit {
                val selectedKey = runCatching { translationApiKeyStore.selectedKey() }
                mainHandler.post {
                    if (generation != translationGeneration || activePanel != "translate") return@post
                    if (selectedKey.isFailure) {
                        translationStatus = if (prefs.appLanguage == "ar") {
                            "تعذّر فتح مخزن مفاتيح الترجمة."
                        } else {
                            "Could not open the protected translation-key store."
                        }
                        refresh()
                        return@post
                    }
                    val key = selectedKey.getOrNull()
                    val provider = TranslationProviderPolicy.provider(
                        hasSelectedValidatedKey = key != null,
                        hasAcknowledgedFreeTier = hasAcknowledgedFreeTier,
                    )
                    if (provider == TranslationProvider.ACKNOWLEDGEMENT_REQUIRED) {
                        translationStatus = if (prefs.appLanguage == "ar") {
                            "أكّد أن المشروع المرتبط على الخطة المجانية قبل استخدام المفتاح."
                        } else {
                            "Confirm that the linked project is on the Free tier before using this key."
                        }
                        refresh()
                        return@post
                    }
                    translationStatus = when (provider) {
                        TranslationProvider.USER_API -> if (prefs.appLanguage == "ar") "جارٍ الترجمة…" else "Translating…"
                        TranslationProvider.ACKNOWLEDGEMENT_REQUIRED -> return@post
                        TranslationProvider.MYMEMORY -> if (prefs.appLanguage == "ar") "جارٍ تحديد اللغة…" else "Detecting language…"
                    }
                    refresh()
                    startTranslationRequest(
                        provider = provider,
                        selectedKey = key,
                        text = text,
                        targetTag = targetTag,
                        targetName = targetName,
                        generation = generation,
                        showOfflineToast = showOfflineToast,
                        finishAfterTranslation = finishAfterTranslation,
                    )
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            translationStatus = if (prefs.appLanguage == "ar") "تعذّر بدء الترجمة. أعد المحاولة." else "Could not start translation. Please retry."
            refresh()
            null
        }
    }

    private fun startTranslationRequest(
        provider: TranslationProvider,
        selectedKey: String?,
        text: String,
        targetTag: String,
        targetName: String,
        generation: Int,
        showOfflineToast: Boolean,
        finishAfterTranslation: Boolean,
    ) {
        val complete: (String?, String?) -> Unit = { translated, error ->
            mainHandler.post {
                if (generation != translationGeneration || activePanel != "translate") return@post
                var showOfflineNotice = false
                if (translated != null) {
                    val applied = applyTranslationToHost(translated)
                    if (applied) {
                        translationStatus = ""
                        if (finishAfterTranslation && TranslationDraftPolicy.shouldFinishAfterDone(activePanel == "translate", translated)) {
                            finishTranslationDraft()
                        }
                    }
                } else if (error == "network_unavailable") {
                    translationStatus = ""
                    showOfflineNotice = showOfflineToast
                } else {
                    translationStatus = translationErrorText(error ?: "translation_failed")
                }
                refresh()
                if (showOfflineNotice) showOfflineTranslationNotice()
            }
        }
        when (provider) {
            TranslationProvider.USER_API -> {
                ensureGeminiTranslationClient().translate(
                    key = requireNotNull(selectedKey),
                    text = text,
                    targetLanguage = targetName,
                    onStatus = { state -> mainHandler.post {
                        if (generation == translationGeneration && activePanel == "translate") {
                            translationStatus = translationStatusText(state)
                            refresh()
                        }
                    } },
                    onComplete = complete,
                )
            }
            TranslationProvider.MYMEMORY -> {
                ensureTranslationEngine().translate(
                    text = text,
                    targetTag = targetTag,
                    onStatus = { state -> mainHandler.post {
                        if (generation == translationGeneration && activePanel == "translate") {
                            translationStatus = translationStatusText(state)
                            refresh()
                        }
                    } },
                    onComplete = complete,
                )
            }
            TranslationProvider.ACKNOWLEDGEMENT_REQUIRED -> return
        }
        refresh()
    }

    private fun ensureTranslationEngine(): LocalTranslationEngine = translationEngine ?: LocalTranslationEngine(this).also { translationEngine = it }
    private fun ensureGeminiTranslationClient(): GeminiTranslationClient =
        geminiTranslationClient ?: GeminiTranslationClient().also { geminiTranslationClient = it }

    private fun reloadTranslationApiKeySummaries() {
        cachedTranslationApiKeySummaries = runCatching { translationApiKeyStore.summaries() }.getOrDefault(emptyList())
    }

    private fun cancelTranslation() {
        translationGeneration++
        translationKeyLookupTask?.cancel(true)
        translationKeyLookupTask = null
        translationEngine?.cancel()
        geminiTranslationClient?.cancel()
    }

    private fun finishTranslationDraft() {
        cancelTranslation()
        lastTranslationOutput = ""
        translationDraft = ""
        translationSelectionStart = 0
        translationSelectionEnd = 0
        translationStatus = ""
    }

    private fun applyTranslationToHost(text: String): Boolean {
        val ic = currentInputConnection
        if (ic == null) {
            translationStatus = if (prefs.appLanguage == "ar") "افتح حقل كتابة أولاً." else "Open a text field first."
            return false
        }
        val previous = lastTranslationOutput
        var insertionSelectionStart = hostSelectionStart
        var insertionSelectionEnd = hostSelectionEnd
        if (previous.isNotEmpty() && ic.getTextBeforeCursor(previous.length, 0)?.toString() == previous) {
            if (insertionSelectionStart == insertionSelectionEnd && insertionSelectionStart >= previous.length) {
                insertionSelectionStart -= previous.length
                insertionSelectionEnd = insertionSelectionStart
                translationSelectionFocusGuard.expect(
                    insertionSelectionStart,
                    insertionSelectionEnd,
                    SystemClock.uptimeMillis(),
                )
            }
            ic.deleteSurroundingText(previous.length, 0)
        }
        if (insertionSelectionStart >= 0 && insertionSelectionEnd >= 0) {
            val expectedCursor = minOf(insertionSelectionStart, insertionSelectionEnd) + text.length
            translationSelectionFocusGuard.expect(expectedCursor, expectedCursor, SystemClock.uptimeMillis())
        }
        suggestionSuppression.resetManualProgress()
        if (!ic.commitText(text, 1)) {
            translationStatus = if (prefs.appLanguage == "ar") "تعذّر إدراج الترجمة." else "Could not insert translation."
            return false
        }
        lastTranslationOutput = text
        return true
    }

    private fun expectHostSelectionAfterDelete(deletedLength: Int) {
        if (hostSelectionStart == hostSelectionEnd && hostSelectionStart >= deletedLength) {
            val expectedCursor = hostSelectionStart - deletedLength
            translationSelectionFocusGuard.expect(expectedCursor, expectedCursor, SystemClock.uptimeMillis())
        }
    }

    private fun clearTranslationDraftAfterHostSent(selectionCollapsed: Boolean) {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(1, 0)?.toString() ?: return
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(1, 0)?.toString() ?: return
        val hostText = before + selected + after
        if (!TranslationDraftPolicy.shouldClearAfterSend(activePanel == "translate", lastTranslationOutput, hostText, selectionCollapsed)) return
        cancelTranslation()
        lastTranslationOutput = ""
        translationDraft = ""
        translationSelectionStart = 0
        translationSelectionEnd = 0
        translationStatus = ""
        refresh()
    }

    private fun clearTranslationInput() {
        cancelTranslation()
        if (translationDraft.isNotEmpty()) {
            val previous = lastTranslationOutput
            val ic = currentInputConnection
            if (previous.isNotEmpty()) {
                val textBeforeCursor = ic?.getTextBeforeCursor(previous.length, 0)?.toString()
                val hostSelectionCollapsed = ic?.getSelectedText(0)?.toString() == ""
                val deleteLength = TranslationDraftPolicy.translationOutputClearLength(
                    translationInput = translationDraft,
                    translatedOutput = previous,
                    textBeforeCursor = textBeforeCursor,
                    hostSelectionCollapsed = hostSelectionCollapsed,
                )
                if (deleteLength > 0) {
                    expectHostSelectionAfterDelete(deleteLength)
                    ic?.deleteSurroundingText(deleteLength, 0)
                }
            }
            lastTranslationOutput = ""
        }
        translationDraft = ""
        translationSelectionStart = 0
        translationSelectionEnd = 0
        translationStatus = ""
        refresh()
    }

    private fun translationStatusText(state: String): String = when (state) {
        "detecting" -> if (prefs.appLanguage == "ar") "جارٍ تحديد اللغة…" else "Detecting language…"
        "translating" -> if (prefs.appLanguage == "ar") "جارٍ الترجمة…" else "Translating…"
        else -> state
    }

    private fun translationErrorText(error: String): String = when (error) {
        "unknown_source" -> if (prefs.appLanguage == "ar") "تعذّر تحديد لغة النص." else "Could not identify the text language."
        "unsupported_target" -> if (prefs.appLanguage == "ar") "هذه اللغة غير مدعومة." else "This language is not supported."
        "quota_exhausted" -> if (prefs.appLanguage == "ar") "تم بلوغ حد الاستخدام المتاح. توقفت الترجمة؛ أعد المحاولة بعد تجدد الحصة." else "The available quota was reached. Translation has stopped; try again after the quota resets."
        "api_access_denied" -> if (prefs.appLanguage == "ar") "رفضت Google الطلب. تحقّق من صلاحية المفتاح وإعدادات مشروعك." else "Google rejected the request. Check the key and project access settings."
        "request_timeout" -> if (prefs.appLanguage == "ar") "استغرق طلب الترجمة وقتًا أطول من المهلة المحددة. أعد المحاولة." else "The translation request timed out. Please try again."
        "request_rejected" -> if (prefs.appLanguage == "ar") "تعذّر قبول طلب الترجمة." else "The translation request was rejected."
        "network_unavailable" -> ""
        else -> if (prefs.appLanguage == "ar") "تعذّرت الترجمة. أعد المحاولة." else "Translation failed. Please retry."
    }

    private fun translationApiKeyErrorText(error: String): String = when (error) {
        "invalid_key" -> if (prefs.appLanguage == "ar") "المفتاح غير صالح أو لا يملك صلاحية الوصول." else "The key is invalid or lacks access."
        "model_unavailable" -> if (prefs.appLanguage == "ar") "النموذج المجاني المحدد غير متاح لهذا المفتاح." else "The selected free-tier model is unavailable for this key."
        "quota_exhausted" -> if (prefs.appLanguage == "ar") "تم بلوغ حد الاستخدام. لم يُحفظ المفتاح." else "The usage quota was reached. The key was not saved."
        "network_unavailable" -> if (prefs.appLanguage == "ar") "تعذّر الاتصال للتحقق من المفتاح." else "Could not connect to validate the key."
        else -> if (prefs.appLanguage == "ar") "تعذّر التحقق من المفتاح." else "Could not validate the key."
    }

    private fun toggleDictation(target: String) {
        if (dictationActive) {
            if (dictationTarget == target) stopDictation()
            else { dictationTarget = target; restartSpeechRecognizer() }
            return
        }
        if (target != TARGET_AI && isSensitiveInput()) {
            Toast.makeText(this, if (prefs.appLanguage == "ar") "الإملاء الصوتي متوقف في الحقول الحساسة." else "Voice typing is disabled for sensitive fields.", Toast.LENGTH_LONG).show()
            return
        }
        dictationTarget = target
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permissionRequestInProgress = true
            runCatching {
                startActivity(Intent(this, MicPermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure {
                permissionRequestInProgress = false
                Toast.makeText(this, if (prefs.appLanguage == "ar") "تعذّر طلب إذن الميكروفون." else "Could not request microphone permission.", Toast.LENGTH_LONG).show()
            }
            return
        }
        beginDictation()
    }

    private fun beginDictation() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, if (prefs.appLanguage == "ar") "لا تتوفر خدمة التعرف على الكلام." else "Speech recognition is unavailable.", Toast.LENGTH_LONG).show()
            return
        }
        dictationActive = true
        if (dictationTarget == TARGET_TRANSLATION) {
            translationStatus = if (prefs.appLanguage == "ar") "جارٍ الاستماع… اضغط الميكروفون للإيقاف." else "Listening… tap the microphone to stop."
        }
        startSpeechSession()
        refresh()
    }

    private fun startSpeechSession() {
        if (!dictationActive) return
        try {
            val recognizer = speechRecognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also {
                it.setRecognitionListener(createRecognitionListener())
                speechRecognizer = it
            }
            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, DictationLanguagePolicy.fallbackFor(lang))
                if (Build.VERSION.SDK_INT >= 34) {
                    putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                    putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, ArrayList(DictationLanguagePolicy.bilingualTags))
                    putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                    putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, ArrayList(DictationLanguagePolicy.bilingualTags))
                }
            }
            recognizer.startListening(request)
        } catch (_: Exception) {
            dictationActive = false
            speechRecognizer?.destroy()
            speechRecognizer = null
            Toast.makeText(this, if (prefs.appLanguage == "ar") "تعذّر بدء الإملاء الصوتي." else "Could not start voice typing.", Toast.LENGTH_LONG).show()
            refresh()
        }
    }

    private fun createRecognitionListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) { }
        override fun onBeginningOfSpeech() { }
        override fun onRmsChanged(rmsdB: Float) { }
        override fun onBufferReceived(buffer: ByteArray?) { }
        override fun onEndOfSpeech() { }
        override fun onError(error: Int) {
            if (!dictationActive) return
            val delay = if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) 250L else 1200L
            scheduleSpeechRestart(delay)
        }
        override fun onResults(results: Bundle?) {
            if (!dictationActive) return
            val recognized = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (recognized.isNotBlank()) onSpeechText(recognized)
            scheduleSpeechRestart(250)
        }
        override fun onPartialResults(partialResults: Bundle?) { }
        override fun onEvent(eventType: Int, params: Bundle?) { }
    }

    private fun scheduleSpeechRestart(delayMs: Long) {
        speechRestartRunnable?.let(mainHandler::removeCallbacks)
        val task = Runnable { if (dictationActive) startSpeechSession() }
        speechRestartRunnable = task
        mainHandler.postDelayed(task, delayMs)
    }

    private fun restartSpeechRecognizer() {
        speechRestartRunnable?.let(mainHandler::removeCallbacks)
        runCatching { speechRecognizer?.cancel() }
        speechRecognizer?.destroy()
        speechRecognizer = null
        startSpeechSession()
        refresh()
    }

    private fun stopDictation(refreshUi: Boolean = true) {
        val wasActive = dictationActive
        dictationActive = false
        speechRestartRunnable?.let(mainHandler::removeCallbacks)
        speechRestartRunnable = null
        runCatching { speechRecognizer?.stopListening() }
        runCatching { speechRecognizer?.cancel() }
        speechRecognizer?.destroy()
        speechRecognizer = null
        if (dictationTarget == TARGET_TRANSLATION && translationStatus.contains("Listening", true) ||
            dictationTarget == TARGET_TRANSLATION && translationStatus.contains("الاستماع", true)) translationStatus = ""
        if (wasActive && refreshUi) refresh()
    }

    private fun onSpeechText(text: String) {
        suggestionSuppression.resetManualProgress()
        if (dictationTarget == TARGET_TRANSLATION) {
            val insertionPoint = minOf(translationSelectionStart, translationSelectionEnd)
                .coerceIn(0, translationDraft.length)
            val separator = if (insertionPoint > 0 && !translationDraft[insertionPoint - 1].isWhitespace()) " " else ""
            replaceTranslationSelection(separator + text.trim())
        } else if (dictationTarget == TARGET_AI) {
            root?.appendAiPromptText(text.trim() + " ")
        } else {
            currentInputConnection?.commitText(text.trim() + " ", 1)
            refresh()
        }
    }

    private fun hasInternetConnection(): Boolean {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun showOfflineTranslationNotice() {
        val anchor = root ?: return
        clearOfflineTranslationNotice()
        val message = if (prefs.appLanguage == "ar") "أنت غير متصل بالإنترنت" else "You are offline."
        val notice = Snackbar.make(anchor, message, Snackbar.LENGTH_INDEFINITE)
            .setDuration(OFFLINE_NOTICE_DURATION_MS.toInt())
        offlineNotice = notice
        notice.addCallback(object : Snackbar.Callback() {
            override fun onShown(transientBottomBar: Snackbar) {
                if (offlineNotice !== notice) return
                val timeout = Runnable {
                    if (offlineNotice === notice) clearOfflineTranslationNotice()
                }
                offlineNoticeTimeout = timeout
                mainHandler.postDelayed(timeout, OFFLINE_NOTICE_DURATION_MS)
            }

            override fun onDismissed(transientBottomBar: Snackbar, event: Int) {
                if (offlineNotice === notice) {
                    offlineNotice = null
                    offlineNoticeTimeout?.let(mainHandler::removeCallbacks)
                    offlineNoticeTimeout = null
                }
            }
        })
        notice.show()
    }

    private fun clearOfflineTranslationNotice() {
        offlineNoticeTimeout?.let(mainHandler::removeCallbacks)
        offlineNoticeTimeout = null
        offlineNotice?.dismiss()
        offlineNotice = null
    }

    private fun isSensitiveInput(): Boolean {
        val type = currentInputEditorInfo?.inputType ?: return false
        return isSensitiveInputType(type)
    }

    private fun visibleClips(): List<ClipEntry> = clips.sortedWith(compareByDescending<ClipEntry> { it.pinned }.thenByDescending { it.time })
    private fun clipAt(index: Int?): ClipEntry? = index?.let { visibleClips().getOrNull(it) }

    private fun savePrimaryClip() {
        try {
            if (isSensitiveInput()) return
            val clip = clipboard.primaryClip ?: return
            if (clip.itemCount < 1) return
            if (Build.VERSION.SDK_INT >= 33 && clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
            val text = clip.getItemAt(0).coerceToText(this)?.toString()?.trim()?.take(8000).orEmpty()
            if (text.isBlank() || clips.lastOrNull()?.text == text) return
            clips.add(ClipEntry(text))
            while (clips.size > 100) {
                val removeAt = clips.indexOfFirst { !it.pinned }
                if (removeAt < 0) break
                clips.removeAt(removeAt)
            }
            saveClips()
            if (activePanel == "clip") refresh()
        } catch (_: SecurityException) { /* Android restricts clipboard reads outside the active IME/user gesture. */ }
    }

    private fun saveClips() {
        val array = JSONArray()
        clips.forEach { array.put(JSONObject().put("text", it.text).put("pin", it.pinned).put("time", it.time)) }
        localPrefs.edit().putString("clipboard_history", array.toString()).apply()
    }

    private fun loadLocalData() {
        suggestionSuppression.load(
            runCatching { localPrefs.getStringSet("suppressed_suggestions", emptySet()).orEmpty() }
                .getOrDefault(emptySet()),
        )
        runCatching {
            val a = JSONArray(localPrefs.getString("clipboard_history", "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                clips += ClipEntry(o.optString("text"), o.optBoolean("pin"), o.optLong("time"))
            }
        }
        runCatching {
            val a = JSONArray(localPrefs.getString("recent_emojis", "[]"))
            for (i in 0 until a.length()) recentEmojis += a.getString(i)
        }
        val storedQuranHistory = runCatching {
            val a = JSONArray(localPrefs.getString("quran_history", "[]"))
            (0 until a.length()).map { a.getString(it) }
        }.getOrDefault(emptyList())
        val normalizedQuranHistory = storedQuranHistory.asReversed().fold(emptyList<String>()) { current, key ->
            QuranSearch.addToHistory(current, key)
        }
        quranHistory.addAll(normalizedQuranHistory)
        loadLearnedData()
        loadLearnedEmojiContexts()
        if (dialectCorpusReady) loadArabicDialectLearning()
    }

    private fun reloadSyncedLocalData() {
        suggestionSuppression.load(
            runCatching { localPrefs.getStringSet("suppressed_suggestions", emptySet()).orEmpty() }
                .getOrDefault(emptySet()),
        )
        recentEmojis.clear()
        quranHistory.clear()
        loadRecentEmojiAndQuranHistory()
        targetLanguage = localPrefs.getString("translate_target", "en") ?: "en"
        if (!LocalTranslationEngine.isSupported(targetLanguage)) targetLanguage = "en"
        recentTargetLanguages = localPrefs.getString("recent_translate_targets", "")
            ?.split(',')?.filter { it.isNotBlank() }.orEmpty().ifEmpty { listOf(targetLanguage) }
        learnedWordsByLanguage.values.forEach { it.clear() }
        learnedNextWordsByLanguage.values.forEach { it.clear() }
        learnedRecentNextWordsByLanguage.values.forEach { it.clear() }
        learnedEmojiContextsByLanguage.values.forEach { it.clear() }
        arabicDialectProfile.clear()
        favoriteArabicPhrases.clear()
        clearAcceptedDialectSuggestions()
        skipNextCompletedWordAfterShortcut = false
        loadLearnedData()
        loadLearnedEmojiContexts()
        if (dialectCorpusReady) loadArabicDialectLearning()
    }

    private fun loadRecentEmojiAndQuranHistory() {
        runCatching {
            val a = JSONArray(localPrefs.getString("recent_emojis", "[]"))
            for (i in 0 until a.length()) recentEmojis += a.getString(i)
        }
        val storedQuranHistory = runCatching {
            val a = JSONArray(localPrefs.getString("quran_history", "[]"))
            (0 until a.length()).map { a.getString(it) }
        }.getOrDefault(emptyList())
        quranHistory.addAll(storedQuranHistory.asReversed().fold(emptyList<String>()) { current, key ->
            QuranSearch.addToHistory(current, key)
        })
    }

    private fun notifySyncDataChanged(key: String) {
        if (ImeSyncPolicy.isSyncablePreference(key)) YamanSync.onLocalDataChanged(applicationContext)
    }

    private fun persistLearnedEmojiContexts(language: Lang) = synchronized(YamanSync.identityLock) {
        val serialized = JSONObject()
        learnedEmojiContextsByLanguage.getValue(language).forEach { (key, emojis) ->
            serialized.put(key, JSONObject(emojis as Map<*, *>))
        }
        localPrefs.edit().putString("learned_emoji_contexts_${language.id}", serialized.toString()).apply()
        notifySyncDataChanged("learned_emoji_contexts_${language.id}")
    }

    private fun loadLearnedEmojiContexts() {
        Lang.values().forEach(::readLearnedEmojiContexts)
    }

    private fun readLearnedEmojiContexts(language: Lang) {
        val stored = runCatching {
            JSONObject(localPrefs.getString("learned_emoji_contexts_${language.id}", "{}") ?: "{}")
        }.getOrNull() ?: return
        val target = learnedEmojiContextsByLanguage.getValue(language)
        val keys = stored.keys()
        while (keys.hasNext() && target.size < MAX_LEARNED_EMOJI_CONTEXTS) {
            val key = keys.next()
            val parts = key.split('|', limit = 2)
            val mode = when (parts.firstOrNull()) {
                "trigger" -> EmojiContextMode.TRIGGER
                "next" -> EmojiContextMode.NEXT
                else -> null
            } ?: continue
            val cue = parts.getOrNull(1)?.let(EmojiContextSuggestions::normalize).orEmpty()
            val tokens = cue.split(' ')
            if ((mode == EmojiContextMode.TRIGGER && tokens.size != 1) || (mode == EmojiContextMode.NEXT && tokens.size !in 1..2) ||
                tokens.any { !isSuggestionLanguageText(it, language) } ||
                (mode == EmojiContextMode.TRIGGER && cue.codePointCount(0, cue.length) < 2)) continue
            val source = stored.optJSONObject(key) ?: continue
            val emojiKeys = source.keys()
            val emojis = linkedMapOf<String, Int>()
            while (emojiKeys.hasNext() && emojis.size < 12) {
                val emoji = emojiKeys.next()
                val count = source.optInt(emoji).coerceIn(1, 1000)
                if (EmojiContextSuggestions.isEligibleEmoji(emoji)) emojis[emoji] = count
            }
            if (emojis.isNotEmpty()) target[key] = emojis
        }
    }

    private fun loadLearnedData() {
        val hasLegacy = localPrefs.contains("learned_words") || localPrefs.contains("learned_next_words")
        Lang.values().forEach { language ->
            readLearnedWords(localPrefs.getString("learned_words_${language.id}", null), language)
            readLearnedTransitions(localPrefs.getString("learned_next_words_${language.id}", null), language)
            val recentKey = "learned_recent_next_words_${language.id}"
            if (localPrefs.contains(recentKey)) readLearnedRecentTransitions(localPrefs.getString(recentKey, null), language)
        }
        if (hasLegacy) {
            val oldWords = localPrefs.getString("learned_words", "{}")
            val oldTransitions = localPrefs.getString("learned_next_words", "{}")
            Lang.values().forEach { language ->
                readLearnedWords(oldWords, language)
                readLearnedTransitions(oldTransitions, language)
            }
            Lang.values().forEach { restoreRecentNextWordsFromCounts(it) }
            val editor = localPrefs.edit()
            Lang.values().forEach { language -> writeLearnedData(language, editor) }
            editor.remove("learned_words").remove("learned_next_words").apply()
        } else {
            val expanded = Lang.values().map { restoreRecentNextWordsFromCounts(it) }.any { it }
            if (expanded) {
                val editor = localPrefs.edit()
                Lang.values().forEach { language -> writeLearnedData(language, editor) }
                editor.apply()
            }
        }
    }

    private fun restoreRecentNextWordsFromCounts(language: Lang): Boolean {
        var changed = false
        val recent = learnedRecentNextWordsByLanguage.getValue(language)
        learnedNextWordsByLanguage.getValue(language).forEach { (context, followers) ->
            val history = recent.getOrPut(context) { mutableListOf() }
            val expanded = expandRecentSuggestionHistory(history, followers, RECENT_CONTEXT_SUGGESTIONS)
            if (expanded != history) {
                history.clear()
                history.addAll(expanded)
                changed = true
            }
        }
        return changed
    }

    private fun readLearnedWords(serialized: String?, language: Lang) {
        runCatching {
            val source = JSONObject(serialized ?: "{}")
            val target = learnedWordsByLanguage.getValue(language)
            val keys = source.keys()
            while (keys.hasNext() && target.size < MAX_LEARNED_WORDS) {
                val key = keys.next().lowercase(Locale.ROOT)
                val count = source.optInt(key).coerceIn(1, 1000)
                if (isLearnableSuggestionWord(key, language)) {
                    target[key] = maxOf(target[key] ?: 0, count)
                }
            }
        }
    }

    private fun readLearnedTransitions(serialized: String?, language: Lang) {
        runCatching {
            val outer = JSONObject(serialized ?: "{}")
            val target = learnedNextWordsByLanguage.getValue(language)
            val contexts = outer.keys()
            var total = target.values.sumOf { it.size }
            while (contexts.hasNext() && total < MAX_LEARNED_TRANSITIONS) {
                val context = contexts.next().lowercase(Locale.ROOT)
                val contextTokens = WORD_REGEX.findAll(context).map { it.value }.toList()
                if (contextTokens.isEmpty() || contextTokens.size > (if (language == Lang.AR) 3 else 2) || contextTokens.any { !isSuggestionLanguageText(it, language) }) continue
                val source = outer.optJSONObject(context) ?: continue
                val keys = source.keys()
                val followers = target.getOrPut(contextTokens.joinToString(" ")) { linkedMapOf() }
                while (keys.hasNext() && total < MAX_LEARNED_TRANSITIONS) {
                    val word = keys.next().lowercase(Locale.ROOT)
                    val count = source.optInt(word).coerceIn(1, 1000)
                    if (!isSuggestionCandidateForLanguage(word, language)) continue
                    followers[word] = maxOf(followers[word] ?: 0, count)
                    total++
                }
                if (followers.isEmpty()) target.remove(contextTokens.joinToString(" "))
            }
        }
    }

    private fun readLearnedRecentTransitions(serialized: String?, language: Lang) {
        runCatching {
            val outer = JSONObject(serialized ?: "{}")
            val target = learnedRecentNextWordsByLanguage.getValue(language)
            val contexts = outer.keys()
            while (contexts.hasNext()) {
                val context = contexts.next().lowercase(Locale.ROOT)
                val contextTokens = WORD_REGEX.findAll(context).map { it.value }.toList()
                if (contextTokens.isEmpty() || contextTokens.size > (if (language == Lang.AR) 3 else 2) || contextTokens.any { !isSuggestionLanguageText(it, language) }) continue
                val source = outer.optJSONArray(context) ?: continue
                val recent = mutableListOf<String>()
                for (index in 0 until source.length()) {
                    val word = source.optString(index).trim().lowercase(Locale.ROOT)
                    if (isSuggestionCandidateForLanguage(word, language) && word !in recent) recent.add(word)
                    if (recent.size >= RECENT_CONTEXT_SUGGESTIONS) break
                }
                if (recent.isNotEmpty()) target[contextTokens.joinToString(" ")] = recent
            }
        }
    }

    private fun translationPermissionResult(granted: Boolean) {
        permissionRequestInProgress = false
        if (granted) beginDictation()
        else {
            dictationActive = false
            Toast.makeText(this, if (prefs.appLanguage == "ar") "يلزم إذن الميكروفون للإملاء الصوتي." else "Microphone permission is required for voice typing.", Toast.LENGTH_LONG).show()
            refresh()
        }
    }

    companion object {
        private const val TARGET_HOST = "host"
        private const val TARGET_AI = "ai"
        private val AI_WORD_LIMITS = setOf(30, 50, 75, 100, 150)
        private const val TARGET_TRANSLATION = "translation"
        private const val OFFLINE_NOTICE_DURATION_MS = 2_000L
        private const val MAX_LEARNED_WORDS = 1000
        private const val MAX_LEARNED_TRANSITIONS = 10_000
        private const val MAX_LEARNED_EMOJI_CONTEXTS = 400
        private const val MAX_DIALECT_PROFILE_SCORE = 100000
        private const val MAX_DIALECT_FAVORITES = 120
        private const val MAX_TRACKED_DIALECT_PREFIX_WORDS = 4
        private const val RECENT_CONTEXT_SUGGESTIONS = 7
        private val WORD_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}'’]*")
        private var active: WeakReference<YamanIME>? = null
        fun onMicPermissionResult(granted: Boolean) { active?.get()?.translationPermissionResult(granted) }
    }
}

/** Exact sync scope mirrored by YamanSync's server payload allowlist. */
internal object ImeSyncPolicy {
    private val settings = setOf("key_height", "key_gap", "font_size", "font_weight", "theme", "default_language",
        "enabled_keyboard_languages", "app_language", "learn_words", "seven_suggestions", "toolbar_order", "google_search_url",
        "translate_target", "recent_translate_targets", "recent_emojis", "quran_history", "suppressed_suggestions")
    fun isSyncablePreference(key: String): Boolean = key in settings ||
        key.matches(Regex("learned_(words|next_words|recent_next_words|emoji_contexts)_(en|ar)")) ||
        key == "arabic_dialect_profile" || key == "favorite_arabic_dialect_phrases"
}
