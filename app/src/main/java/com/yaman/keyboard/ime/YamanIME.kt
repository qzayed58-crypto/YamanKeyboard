package com.yaman.keyboard.ime

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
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
import android.text.Html
import android.text.InputType
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.view.Choreographer
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import java.io.File
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.material.snackbar.Snackbar
import com.yaman.keyboard.translate.GeminiTranslationClient
import com.yaman.keyboard.translate.GroqTranslationClient
import com.yaman.keyboard.translate.LocalTranslationEngine
import com.yaman.keyboard.translate.TranslationApiKeySummary
import com.yaman.keyboard.translate.TranslationApiKeyStore
import com.yaman.keyboard.translate.TranslationApiProvider
import com.yaman.keyboard.translate.TranslationLanguages
import com.yaman.keyboard.translate.TranslationProvider
import com.yaman.keyboard.translate.TranslationProviderPolicy
import com.yaman.keyboard.ai.AiApiKeyStore
import com.yaman.keyboard.ai.AiApiKeySummary
import com.yaman.keyboard.ai.AiAnswerProvider
import com.yaman.keyboard.ai.AiAnswerStyle
import com.yaman.keyboard.ai.AiGroundingUsageStore
import com.yaman.keyboard.ai.GeminiAiClient
import com.yaman.keyboard.ai.GeminiGroundedAiClient
import com.yaman.keyboard.ai.GroqAiClient
import com.yaman.keyboard.voice.CloudflareTranscriptionClient
import com.yaman.keyboard.voice.CloudflareTranscriptionException
import com.yaman.keyboard.voice.DeepgramTranscriptionClient
import com.yaman.keyboard.voice.DeepgramTranscriptionException
import com.yaman.keyboard.voice.GroqTranscriptCorrector
import com.yaman.keyboard.voice.GeminiTranscriptionClient
import com.yaman.keyboard.voice.GeminiTranscriptionException
import com.yaman.keyboard.voice.GroqTranscriptionCancellation
import com.yaman.keyboard.voice.GroqTranscriptionClient
import com.yaman.keyboard.voice.GroqTranscriptionException
import com.yaman.keyboard.voice.VoiceAudioRecorder
import com.yaman.keyboard.voice.VoiceTranscriptionApiKeyProvider
import com.yaman.keyboard.voice.VoiceTranscriptionApiKeyStore
import com.yaman.keyboard.voice.VoiceTranscriptionApiKeySummary
import com.yaman.keyboard.voice.VoiceTranscriptionProvider
import com.yaman.keyboard.voice.VoiceTranscriptionProviderPolicy
import com.yaman.keyboard.sync.YamanSync
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.Locale

/**
 * حالة زر الحروف الكبيرة:
 * - نقرة قصيرة: حرف كبير واحد ثم يعود صغيراً، ونقرتان سريعتان
 *   كابيتال ثابت كما كان، والنقرة على الثابت تلغيه.
 * - نقرة مطوّلة: كابيتال ثابت حتى ينقر الزر مرة أخرى فيلغيه.
 * - بداية السطر أو الحقل الخالي: كبير تلقائياً، إلا إذا صغّره
 *   المستخدم بنفسه في بداية السطر فلا يعاد كبيراً في وجهه.
 */

/**
 * الأولوية لكتابة الحرف وليس للاقتراح: الحرف يُكتب ويظهر أولاً،
 * والاقتراحات بعده في إطار لاحق. كل ضغطة ترفع الجيل، فلا تُحسب
 * الاقتراحات إلا لآخر حالة، والضغطات السريعة المتراكمة تُلغي
 * حسابات الحالات التي قبلها قبل أن تبدأ.
 */
internal class LetterFirstSuggestionPolicy {
    private var generation = 0L
    private var consumedGeneration = 0L
    private var scheduled = false

    /** ضغطة جديدة: ترجع جيلها، وكل جيل قبلها صار قديماً. */
    fun onKey(): Long = ++generation

    /**
     * تحديث مؤشر المضيف (onUpdateSelection يصل بعد كل حرف مكتوب):
     * إن كان تحديث مؤجل مجدولاً أصلاً فسيقرأ أحدث مؤشر ونص، فلا
     * تحديث ثانٍ ولا حساب فوري يسبق الضغطة التالية. وإن لم يكن،
     * يُجدول مؤجلاً كالضغطة تماماً، فيبقى الحرف أولاً دائماً.
     */
    fun onSelection(): Boolean {
        if (scheduled) return false
        generation++
        scheduled = true
        return true
    }

    /** حجز الجدولة المؤجلة مرة واحدة حتى تنفَّذ أو تُلغى. */
    fun tryMarkScheduled(): Boolean {
        if (scheduled) return false
        scheduled = true
        return true
    }

    /** هل هذا الجيل هو آخر حالة ولم تُحسب اقتراحاته بعد؟ */
    fun shouldRun(gen: Long): Boolean = gen == generation && gen != consumedGeneration

    fun markRun(gen: Long) { consumedGeneration = gen; scheduled = false }

    fun latestGeneration(): Long = generation

    /** تحديث فوري لسبب آخر يلغي المؤجل حتى لا يعيد الحساب بعده. */
    fun cancelPending() { consumedGeneration = generation; scheduled = false }
}

/**
 * حارسات مسار الكتابة: قرارات صغيرة تمنع قراءة IPC أو إعادة قراءة
 * إعدادات عند كل حرف متى كانت النتيجة محسومة بلا قراءة، دون تغيير
 * أي نتيجة أو قاعدة.
 */
internal object TypingPathPolicy {

    /** موضع مؤشر موجب أو تحديد غير فارغ يثبت أن الحقل غير خالٍ بلا قراءة نص. */
    fun selectionProvesNonEmpty(selStart: Int, selEnd: Int): Boolean =
        selStart > 0 || selEnd > selStart

    /** الفواصل وحدها تأخذ مسافة بعدها، فلا قراءة ما بعد المؤشر لغيرها. */
    fun isCommaText(text: String): Boolean =
        text == "," || text == "،" || text == "，" || text == "、"

    /**
     * بعد حرف أو رقم مكتوب لا تكبير تلقائياً لما بعده إلا إن طلب
     * المحرر كبائر كل الحروف، فلا قراءتا autoCap عند كل حرف لاتيني.
     * علامات الترقيم والمسافة والسطر الجديد تمر بالفحص الكامل كما كانت.
     */
    fun shouldSkipAutoCapAfterTypedText(text: String, capCharactersRequested: Boolean): Boolean =
        !capCharactersRequested && text.lastOrNull()?.isLetterOrDigit() == true

    /**
     * مفاتيح حفظ لا تدخل في KeyboardPreferences.read أصلاً (تعلم،
     * حافظة، آخر علامة ترقيم...): كتابتها لا تبطل كاش الإعدادات،
     * فلا إعادة قراءة كل الإعدادات عند الحرف التالي. ما عداها يبطل
     * الكاش كما كان، ومنها خلفية اللوحة وكل مفاتيح الإعدادات.
     */
    fun preferenceKeyAffectsCachedPreferences(key: String?): Boolean {
        if (key == null) return true
        if (key.startsWith("punct_last_") || key.startsWith("learned_") ||
            key.startsWith("emoji_")
        ) return false
        return key !in NON_PREFERENCE_KEYS
    }

    private val NON_PREFERENCE_KEYS = setOf(
        "arabic_dialect_profile", "favorite_arabic_dialect_phrases",
        "clipboard_history", "quran_history", "recent_emojis",
        "suppressed_suggestions", "translate_target", "recent_translate_targets",
    )

    /** المحذوف بحذف واحد من لقطة ما قبل المؤشر نفسها، بلا قراءة ثانية. */
    fun deletedTextFromBeforeSnapshot(before: String): String? {
        if (before.isEmpty()) return null
        val codePoint = Character.codePointBefore(before, before.length)
        return String(Character.toChars(codePoint))
    }
}

internal object ShiftPolicy {
    fun onShortTap(current: ShiftState, now: Long, lastTap: Long): ShiftState = when {
        current == ShiftState.CAPS -> ShiftState.OFF
        now - lastTap < 350 -> ShiftState.CAPS
        current == ShiftState.OFF -> ShiftState.ON
        else -> ShiftState.OFF
    }

    fun onLongPress(current: ShiftState): ShiftState =
        if (current == ShiftState.CAPS) ShiftState.OFF else ShiftState.CAPS

    /** بداية سطر: لا شيء قبل المؤشر، أو سطر جديد وفراغات فقط بعده. */
    fun isLineStart(textBeforeCursor: String?): Boolean {
        if (textBeforeCursor.isNullOrEmpty()) return textBeforeCursor != null
        val lastNewline = textBeforeCursor.lastIndexOf('\n')
        val tail = if (lastNewline >= 0) textBeforeCursor.substring(lastNewline + 1)
        else textBeforeCursor
        return tail.all { it == ' ' || it == '\t' } && (lastNewline >= 0 || tail.isEmpty())
    }

    fun shouldAutoCapitalize(
        language: Lang,
        textBeforeCursor: String?,
        editorCapsRequested: Boolean,
        manualLowercaseAtLineStart: Boolean,
    ): Boolean {
        if (manualLowercaseAtLineStart && isLineStart(textBeforeCursor)) return false
        return AutoCapitalizationPolicy.shouldCapitalize(
            language, textBeforeCursor, editorCapsRequested,
        )
    }
}

class YamanIME : android.inputmethodservice.InputMethodService(), KeyboardRootView.Listener {

    private var root: KeyboardRootView? = null
    @Volatile private var imeDestroyed = false
    private var lang = Lang.EN
    // لغة مؤقتة من قائمة زر اللغة المطوّلة: لغة العودة العادية قبلها،
    // أو null إن لم تعمل مؤقتة. لا تُفعَّل في الإعدادات، وزر اللغة
    // يظل متشبع اللون حتى النقر عليه فيغلقها ونعود إلى هذه اللغة.
    private var temporaryReturnLanguageId: String? = null
    private var symbols = false
    private var symbolPage = 0
    private var japanesePage = 0
    private var symbolShifted = false
    private var harakat = false
    private var activeEditorIdentity: String? = null
    private var focusedTextEditorActive = false
    private var shift = ShiftState.OFF
    private var lastShiftTap = 0L
    // صغّر المستخدم بنفسه في بداية السطر: لا تعيدها اللوحة كبيرة.
    private var manualLowercaseAtLineStart = false
    private var manualLowercaseSelectionStart = -1
    private var activePanel: String? = null
    private var clipboardReturnPanel: String? = null
    private var googleSearchSuggestions: List<String> = emptyList()
    private var clipboardSearchActive = false
    private var clipboardSearchQuery = ""
    private var clipboardSearchSuggestions: List<String> = emptyList()
    private var googleSearchHostIdentity: String? = null
    /** المساعد الذكي المفتوح في لوحة البحث؛ null يعني بحث جوجل. */
    private var searchAssistant: SmartAssistant? = null
    private val googleSearchUiActive: Boolean get() = GoogleSearchSession.active
    private var targetLanguage = "en"
    private var recentTargetLanguages = listOf<String>()
    private var translationDraft = ""
    private var translationSelectionStart = 0
    private var translationSelectionEnd = 0
    private data class DeletedTextCursorSnapshot(val context: String, val before: String, val after: String)
    private val deletedTextUndoHistory = DeletedTextUndoHistory()
    // الرقم 7: آخر حذف يرجع مرة واحدة. الرقم 8: إعادة حذفه مرة واحدة.
    private val singleShotDeleteUndo = SingleShotDeleteUndo()
    // الرقم 9: ترجمة نص مكان الإدخال واستبداله، بنفس API زر الترجمة.
    private var numberTranslationReplaceAll = false
    private var numberTranslationPending = false
    private var deletedTextUndoAnchor: DeletedTextCursorSnapshot? = null
    private var hostSelectionStart = -1
    private var hostSelectionEnd = -1
    private val translationSelectionFocusGuard = TranslationSelectionFocusGuard()
    private var translationStatus = ""
    private var translationApiKeyStatus = ""
    private var translationKeyManagerGeneration = 0
    private var lastTranslationOutput = ""
    private var translationGeneration = 0
    private var geminiAiClient: GeminiAiClient? = null
    private var groundedGeminiAiClient: GeminiGroundedAiClient? = null
    private var groqAiClient: GroqAiClient? = null
    private val aiGroundingUsageStore by lazy { AiGroundingUsageStore(this) }
    private var cachedAiApiKeySummaries: List<AiApiKeySummary> = emptyList()
    private var cachedGeminiAiApiKeySummaries: List<AiApiKeySummary> = emptyList()
    private var cachedGroqAiApiKeySummaries: List<AiApiKeySummary> = emptyList()
    private var aiApiKeyStatus = ""
    private var aiAnswerText = ""
    private var aiSearchEntryPointHtml = ""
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
    private var groqTranslationClient: GroqTranslationClient? = null
    private val translationApiKeyStore by lazy { TranslationApiKeyStore(this) }
    private val groqTranslationApiKeyStore by lazy { TranslationApiKeyStore(this, TranslationApiProvider.GROQ) }
    private var cachedTranslationApiKeySummaries: List<TranslationApiKeySummary> = emptyList()
    private var cachedGeminiTranslationApiKeySummaries: List<TranslationApiKeySummary> = emptyList()
    private var cachedGroqTranslationApiKeySummaries: List<TranslationApiKeySummary> = emptyList()
    private var translationKeyLookupTask: Future<*>? = null
    private val translationKeyLookupExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yaman-translation-key-lookup").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY
        }
    }
    private val startupTaskExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yaman-ime-startup").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY
        }
    }
    private var inputViewRefreshGeneration = 0L
    private var editorShowRetryGeneration = 0L
    private val editorShowGuard = EditorShowGuard()
    private var pendingFirstShowRefresh: Runnable? = null
    private var pendingSecondaryStartupWork: Runnable? = null
    private var deferredStartupWorkStarted = false
    private var deferredPanelDataGeneration = 0L
    private var deferredPanelDataLoadInProgress = false
    private var clipboardHistoryLoaded = false
    private var clipboardHistoryLoading = false
    private var clipboardSavePending = false
    private var visibleClipboardLimit = ClipboardHistoryDisplayPolicy.INITIAL_VISIBLE_COUNT
    private var speechRecognizer: SpeechRecognizer? = null
    private var dictationActive = false
    private var spaceSpeechRecognizer: SpeechRecognizer? = null
    private var spaceSpeechHoldActive = false
    private var spaceSpeechFinalizePending = false
    private var spaceSpeechFinalResult: String? = null
    private var spaceSpeechEditorIdentity: String? = null
    private var spaceSpeechGeneration = 0
    private var spaceSpeechFinalizeTimeout: Runnable? = null
    private var voiceAudioRecorder: VoiceAudioRecorder? = null
    private var voiceRecordingProvider = VoiceTranscriptionProvider.ANDROID
    private var voiceRecordingTarget = TARGET_HOST
    private var voiceRecordingEditorIdentity: String? = null
    private var voiceRecordingPanel: String? = null
    private var voiceRecordingApiKey: String? = null
    private var voiceTranscriptionInFlight = false
    private var voiceTranscriptionGeneration = 0
    private var voiceTranscriptionTask: Future<*>? = null
    private var voiceTranscriptionTimeout: Runnable? = null
    private var groqTranscriptionCancellation: GroqTranscriptionCancellation? = null
    private var voiceTranscriptionAudioFile: java.io.File? = null
    private var voiceTranscriptionTarget = TARGET_HOST
    private var cachedGroqVoiceApiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var cachedGeminiVoiceApiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var cachedCloudflareVoiceApiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var cachedDeepgramVoiceApiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var voiceSettingsStatus = ""
    private val voiceTranscriptionExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yaman-voice-transcription").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY
        }
    }
    private var offlineNotice: Snackbar? = null
    private var offlineNoticeTimeout: Runnable? = null
    private var dictationTarget = TARGET_HOST
    private var permissionRequestInProgress = false
    private var pendingSpaceDictationSetting = false
    private var speechRestartRunnable: Runnable? = null
    // جيل جلسة الإملاء: إيقافها يبطل أي نتيجة/إعادة تشغيل متأخرة منها،
    // فلا تعود إلا بتشغيل يدوي جديد.
    private var dictationGeneration = 0
    // تحرك المؤشر الناتج عن إدراج النص المتعرف عليه نفسه لا يوقف الإملاء.
    private var dictationOwnSelectionUntil = 0L
    private var dictationExpectedCursor = -1
    private var lastGoogleSearchSelection = -1 to -1
    private var systemVoiceSessionMode: SystemVoiceButtonMode? = null
    private var systemVoiceButtonHoldActive = false
    private var systemVoiceButtonHoldReleased = false
    private val systemVoiceButtonHoldSegments = mutableListOf<String>()
    private var systemVoiceButtonHoldTarget = TARGET_HOST
    private var systemVoiceButtonHoldEditorIdentity: String? = null
    private var systemVoiceButtonHoldPanel: String? = null
    private var systemVoiceButtonHoldFinalizeTimeout: Runnable? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    // إيقاف الاقتراحات أثناء الحذف المطول أو النقر المتكرر السريع،
    // حتى لا يعيد كل حرف محذوف تحميلها فتتداخل الدوال ويصير تعليق.
    private val backspaceSuggestionPolicy = BackspaceSuggestionPolicy()
    private var pendingBackspaceSuggestionResume: Runnable? = null
    // دمج تحديث الاقتراحات عند النقر السريع على الحروف والمسافة:
    // الحرف يظهر فوراً، والبحث وحده يُدمج بسقف انتظار قصير.
    private val suggestionRefreshPolicy = SuggestionRefreshPolicy()
    // حفظ سياق الكلمة المكتملة (تعلمها وسياقها ولهجتها) عمل خلفي:
    // زر المسافة يكتب المسافة فوراً مثل بقية الأزرار، والحفظ يلحقه هنا
    // دون حجب الكتابة. خيط واحد حتى يبقى ترتيب الكلمات كما كُتبت.
    private val learningExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yaman-learning").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY
        }
    }
    private val learnedWordsDirtyLanguages = linkedSetOf<Lang>()
    // كتابة JSON للكلمات المتعلمة في الخلفية لا على الخيط الرئيسي،
    // حتى لا تحجب نقرة مسافة تصل لحظة تنفيذها.
    private val persistLearnedWordsRunnable = Runnable {
        runCatching { learningExecutor.execute { writeDirtyLearnedWords(commit = false) } }
            .onFailure { writeDirtyLearnedWords(commit = false) }
    }
    private val repeatedSuggestionSender = RepeatedSuggestionSender(mainHandler, object : RepeatedSuggestionSender.Host {
        override fun inputConnection() = currentInputConnection

        // Copy 0 replaces the word being typed like a normal suggestion tap; later copies are plain text,
        // so the word is learned once instead of N times.
        override fun commitCopy(index: Int, text: String): Boolean {
            if (index == 0) {
                acceptSuggestion(text)
                return true
            }
            return currentInputConnection?.commitText(text, 1) == true
        }

        override fun pressEnter() = handleEnter()

        override fun onFinished(done: Int, total: Int, failed: Boolean, stoppedByUser: Boolean) {
            val ar = uiLanguage == "ar"
            val message = when {
                failed -> {
                    if (ar) "توقف الإرسال عند $done من $total. تأكد أن زر الإدخال يرسل الرسالة في هذا التطبيق."
                    else "Sending stopped at $done of $total. Check that Enter sends a message in this app."
                }
                stoppedByUser -> {
                    if (ar) "أُوقف الإرسال عند $done من $total." else "Sending stopped at $done of $total."
                }
                else -> {
                    if (ar) "تم إرسال $done رسالة." else "Sent $done messages."
                }
            }
            Toast.makeText(this@YamanIME, message, Toast.LENGTH_SHORT).show()
        }
    })
    private val backgroundImagePreferenceListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        // حفظ التعلم والحافظة وآخر علامة لا يغير الإعدادات المقروءة،
        // فلا يبطل كاشها ولا يعيد قراءتها كلها عند الحرف التالي.
        if (TypingPathPolicy.preferenceKeyAffectsCachedPreferences(key)) cachedPrefs = null
        when (key) {
            AiAnswerProvider.PREFERENCE_KEY -> cachedAiProvider = null
            TranslationApiProvider.PREFERENCE_KEY -> cachedTranslationApiProvider = null
            VoiceTranscriptionProviderPolicy.PREFERENCE_KEY -> cachedVoiceProvider = null
            "translation_api_free_tier_ack_v1" -> cachedApiFreeTierAcknowledged = null
        }
        if (key == KeyboardPreferences.KEYBOARD_BACKGROUND_IMAGE_PATH && !imeDestroyed) {
            mainHandler.post { if (!imeDestroyed) refresh() }
        }
    }
    private lateinit var clipboard: ClipboardManager
    private val clipboardSuggestionState = ClipboardSuggestionState()
    private var clipboardSuggestionExpiry: Runnable? = null
    private var lastClipboardFingerprint: String? = null
    private val clipboardChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        handlePrimaryClipboardChanged()
    }
    private val clips = mutableListOf<ClipEntry>()
    private var sortedClipboardEntriesCache: List<ClipEntry>? = null
    private var clipboardRowsSnapshotCache: List<Pair<String, Boolean>>? = null
    private var clipboardSearchSuggestionUpdate: Runnable? = null
    private var clipboardSearchSuggestionGeneration = 0L
    private val clipboardSearchSuggestionDelayMillis = 50L
    private val clipboardDeleteUndoState = ClipboardDeleteUndoState()
    private var clipboardDeleteUndoExpiry: Runnable? = null
    private val recentEmojis = mutableListOf<String>()
    private val quranHistory = mutableListOf<String>()
    private val learnedWordsByLanguage = Lang.values().associateWith { linkedMapOf<String, Int>() }.toMutableMap()
    private val learnedNextWordsByLanguage = Lang.values().associateWith { linkedMapOf<String, LinkedHashMap<String, Int>>() }.toMutableMap()
    private val learnedRecentNextWordsByLanguage = Lang.values().associateWith { linkedMapOf<String, MutableList<String>>() }.toMutableMap()
    private val suggestionLearningByLanguage = Lang.values().associateWith { language ->
        LocalSuggestionLearningData(
            language = language,
            words = learnedWordsByLanguage.getValue(language),
            nextWords = learnedNextWordsByLanguage.getValue(language),
            recentNextWords = learnedRecentNextWordsByLanguage.getValue(language),
            wordExclusionPolicy = { ArabicWordExclusionPolicyProvider.current() },
        )
    }.toMutableMap()
    private val learnedEmojiContextsByLanguage = Lang.values().associateWith { linkedMapOf<String, LinkedHashMap<String, Int>>() }.toMutableMap()
    private val suggestionSuppression = SuggestionSuppressionState()
    private val suggestionAttemptSuppression = SuggestionAttemptSuppressionState()
    private val chinesePinyinLearning = ChinesePinyinLearningData()
    private var pendingChinesePinyinSelection: ChinesePinyinSelection? = null
    private var pendingChineseContext: String? = null
    private var chineseSuggestionPage = 0
    private var chineseSuggestionQuery: String? = null
    private var chineseSuggestionHasMore = false
    private var chineseSuggestionFirstPageCandidates: List<String> = emptyList()
    private data class ChineseSuggestionRequestKey(
        val prefix: String,
        val context: String,
        val page: Int,
        val pageSize: Int,
        val learnEnabled: Boolean,
        val learnedHash: Int,
        val suppressedHash: Int,
        val personalWordsHash: Int,
        val engineIdentity: Int,
    )
    private data class ChineseSuggestionResult(
        val key: ChineseSuggestionRequestKey,
        val candidates: List<String>,
        val hasMore: Boolean,
    )
    // لقطة صغيرة تؤخذ تحت القفل ثم يُحسب الاقتراح العربي خارج القفل،
    // فلا ينتظر حرف أو مسافة حفظاً أو تعلماً في الخلفية يمسك القفل.
    private data class ArabicSuggestionSnapshot(
        val learnedPrefixWords: List<String>,
        val learnedNextWords: Map<String, Map<String, Int>>,
        val learnedRecentNextWords: Map<String, List<String>>,
        val learnedRecentWords: List<String>,
        val suppressed: Set<String>,
        val activePrefixes: Set<List<String>>,
        val favoritePhrases: Map<String, Int>,
        val dialectProfile: Map<String, Int>,
    )
    private data class ArabicSuggestionReuseKey(
        val learnWordsEnabled: Boolean,
        val learnedWords: Map<String, Int>,
        val learnedRecentWords: List<String>,
        val learnedContextCounts: Map<String, Int>,
        val learnedContextRecentWords: List<String>,
        val suppressedIdentities: Set<String>,
        val favoritePhrases: Map<String, Int>,
        val acceptedDialectPrefixes: Set<List<String>>,
        val dialectProfile: Map<String, Int>,
        val resultLimit: Int,
        val engineIdentity: Int,
        val exclusionPolicyIdentity: Int,
    )
    private val chineseSuggestionExecutor = ThreadPoolExecutor(
        1,
        1,
        0L,
        TimeUnit.MILLISECONDS,
        LinkedBlockingQueue(),
        { runnable -> Thread(runnable, "yaman-chinese-suggestions").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } },
    )
    private var chineseSuggestionRequestGeneration = 0L
    private var chineseSuggestionRequestKey: ChineseSuggestionRequestKey? = null
    private var chineseSuggestionFuture: Future<*>? = null
    private var chineseSuggestionResult: ChineseSuggestionResult? = null
    private val arabicSuggestionExecutor = ThreadPoolExecutor(
        1,
        1,
        0L,
        TimeUnit.MILLISECONDS,
        LinkedBlockingQueue(),
        { runnable -> Thread(runnable, "yaman-arabic-suggestions").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } },
    )
    private var arabicSuggestionGeneration = 0L
    private var arabicSuggestionFuture: Future<*>? = null
    private var lastAsyncArabicCandidates: List<String> = emptyList()
    private val koreanHangulComposer = KoreanHangulComposer()
    private var koreanRenderedText = ""
    private val translationKoreanHangulComposer = KoreanHangulComposer()
    private var translationKoreanRenderedText = ""
    private val japaneseRomajiComposer = JapaneseRomajiComposer()
    private var japaneseRenderedText = ""
    private val japaneseSuggestionInputState = JapaneseSuggestionInputState()
    private val translationJapaneseRomajiComposer = JapaneseRomajiComposer()
    private var translationJapaneseRenderedText = ""
    private val arabicDialectProfile = linkedMapOf<String, Int>()
    private val favoriteArabicPhrases = linkedMapOf<String, Int>()
    // لقطتا تعلم اللهجة مخزنتان بنسختهما: نسخ خريطة حتى ١٢٠ عبارة
    // عند كل حرف عربي كان تخصيصاً متكرراً بلا تغير. النسخة ترتفع
    // عند كل تعلم أو تحميل أو مسح، واللقطة تُبنى مرة بعدها فقط.
    // كل الوصول تحت identityLock كما كان.
    private var dialectLearningVersion = 0L
    private var cachedFavoritePhrasesSnapshot: Pair<Long, Map<String, Int>>? = null
    private var cachedDialectProfileSnapshot: Pair<Long, Map<String, Int>>? = null

    private fun favoritePhrasesSnapshot(): Map<String, Int> {
        val cached = cachedFavoritePhrasesSnapshot
        if (cached != null && cached.first == dialectLearningVersion) return cached.second
        return favoriteArabicPhrases.toMap().also {
            cachedFavoritePhrasesSnapshot = dialectLearningVersion to it
        }
    }

    private fun dialectProfileSnapshot(): Map<String, Int> {
        val cached = cachedDialectProfileSnapshot
        if (cached != null && cached.first == dialectLearningVersion) return cached.second
        return arabicDialectProfile.toMap().also {
            cachedDialectProfileSnapshot = dialectLearningVersion to it
        }
    }
    private val acceptedArabicPhrasePrefixes = linkedSetOf<List<String>>()
    private val acceptedArabicSuggestionTrail = mutableListOf<String>()
    private var profanityReminderVisible = false
    private val learnedWords: LinkedHashMap<String, Int> get() = learnedWordsByLanguage.getValue(lang)
    private val learnedNextWords: LinkedHashMap<String, LinkedHashMap<String, Int>> get() = learnedNextWordsByLanguage.getValue(lang)
    private val learnedRecentNextWords: LinkedHashMap<String, MutableList<String>> get() = learnedRecentNextWordsByLanguage.getValue(lang)
    // Load-once residency: the engine lives process-wide in
    // SuggestionEngineResidency.shared, never in this service instance.
    // Hiding/showing, ending an input session, switching or disabling a
    // language, changing settings, or the service being recreated must
    // never unload or reload suggestions that already appeared. This
    // instance only borrows the resident engine; installs merge into it.
    private val suggestionResidency = SuggestionEngineResidency.shared
    private var arabicDialectSuggestions: ArabicDialectSuggestions
        get() = suggestionResidency.dialectSuggestions
        set(value) { suggestionResidency.installDialect(value) }
    private var suggestionEngine: SuggestionEngine?
        get() = suggestionResidency.engine
        set(value) { if (value != null) suggestionResidency.install(value) }
    private var optionalSuggestionEngine: SuggestionEngine?
        get() = suggestionResidency.engine
        set(value) { if (value != null) suggestionResidency.install(value) }
    private val progressiveOptionalSuggestionCandidates = ProgressiveSuggestionCandidates()
    private var dialectCorpusReady: Boolean
        get() = suggestionResidency.dialectReady
        set(value) { /* residency flips this only when a real corpus installs */ }
    // Process-wide executors/gate (in the residency): a recreated service
    // coalesces into the load already running, and onDestroy never shuts
    // these down. Newly enabled languages load on the priority executor
    // immediately, never queued behind a full load and never on the main
    // thread, so keyboard appearance is never delayed.
    private val suggestionEngineLoadExecutor get() = suggestionResidency.loadExecutor
    private val priorityLanguageLoadExecutor get() = suggestionResidency.priorityLanguageLoadExecutor
    private val suggestionEngineLoadGate get() = suggestionResidency.loadGate
    private var suggestionEngineLoadFailures: Int
        get() = suggestionResidency.loadFailures
        set(value) { suggestionResidency.loadFailures = value }
    private var lastSuggestionEngineLoadAttemptMs: Long
        get() = suggestionResidency.lastLoadAttemptMs
        set(value) { suggestionResidency.lastLoadAttemptMs = value }
    private var skipNextCompletedWordAfterShortcut = false
    // Preferences are cached and invalidated on any preference change;
    // re-reading every setting per keystroke delayed the typed letter.
    private var cachedPrefs: KeyboardPreferences? = null
    private val prefs: KeyboardPreferences
        get() = cachedPrefs ?: KeyboardPreferences.read(this).also { cachedPrefs = it }
    private val uiLanguage get() = AppLanguageResolver.resolve(
        prefs.appLanguage,
        resources.configuration.locales[0]?.language ?: Locale.getDefault().language,
    )
    private val localPrefs by lazy { getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE) }
    private val groqVoiceApiKeyStore by lazy { VoiceTranscriptionApiKeyStore(this, VoiceTranscriptionApiKeyProvider.GROQ) }
    private val geminiVoiceApiKeyStore by lazy { VoiceTranscriptionApiKeyStore(this, VoiceTranscriptionApiKeyProvider.GEMINI) }
    private val cloudflareVoiceApiKeyStore by lazy { VoiceTranscriptionApiKeyStore(this, VoiceTranscriptionApiKeyProvider.CLOUDFLARE) }
    private val deepgramVoiceApiKeyStore by lazy { VoiceTranscriptionApiKeyStore(this, VoiceTranscriptionApiKeyProvider.DEEPGRAM) }

    // مزودو الترجمة والذكاء والصوت وعلم الإقرار مخزنون: قراءتها
    // من التفضيلات عند كل تحديث حرف عمل بلا تغير، ويبطلها مستمع
    // التفضيلات متى تغير مفتاحها نفسه.
    private var cachedAiProvider: AiAnswerProvider? = null
    private var cachedTranslationApiProvider: TranslationApiProvider? = null
    private var cachedVoiceProvider: VoiceTranscriptionProvider? = null
    private var cachedApiFreeTierAcknowledged: Boolean? = null

    private fun selectedAiProvider(): AiAnswerProvider =
        cachedAiProvider ?: AiAnswerProvider.fromStored(
            localPrefs.getString(AiAnswerProvider.PREFERENCE_KEY, null),
        ).also { cachedAiProvider = it }

    private fun aiKeyStore(provider: AiAnswerProvider = selectedAiProvider()): AiApiKeyStore = AiApiKeyStore(this, provider)

    private data class AiApiKeySummaries(
        val selected: List<AiApiKeySummary>,
        val gemini: List<AiApiKeySummary>,
        val groq: List<AiApiKeySummary>,
    )

    private fun loadAiApiKeySummaries(): AiApiKeySummaries {
        val gemini = runCatching { aiKeyStore(AiAnswerProvider.GEMINI).summaries() }.getOrDefault(emptyList())
        val groq = runCatching { aiKeyStore(AiAnswerProvider.GROQ).summaries() }.getOrDefault(emptyList())
        return AiApiKeySummaries(
            selected = if (selectedAiProvider() == AiAnswerProvider.GROQ) groq else gemini,
            gemini = gemini,
            groq = groq,
        )
    }

    private fun applyAiApiKeySummaries(summaries: AiApiKeySummaries) {
        cachedAiApiKeySummaries = summaries.selected
        cachedGeminiAiApiKeySummaries = summaries.gemini
        cachedGroqAiApiKeySummaries = summaries.groq
    }

    private fun reloadAiApiKeySummaries() {
        applyAiApiKeySummaries(loadAiApiKeySummaries())
    }

    private fun scheduleBackgroundStartupWork() {
        startupTaskExecutor.execute {
            runCatching {
                aiKeyStore(AiAnswerProvider.GROQ).importKeysIfEmpty(
                    rawKeys = groqVoiceApiKeyStore.allKeysForMigration(),
                    preferredSelectedKey = groqVoiceApiKeyStore.selectedKey(),
                )
            }
            val summaries = loadAiApiKeySummaries()
            runCatching { CommunitySuggestions.disable(applicationContext) }
            mainHandler.post {
                if (imeDestroyed) return@post
                applyAiApiKeySummaries(summaries)
                updateAiApiKeySettingsView()
                if (activePanel == "ai_api_keys") refresh()
            }
        }
    }

    private fun updateAiApiKeySettingsView() {
        root?.updateAiApiKeySettings(
            cachedAiApiKeySummaries,
            cachedGeminiAiApiKeySummaries,
            cachedGroqAiApiKeySummaries,
            aiApiKeyStatus,
            selectedAiProvider(),
        )
    }

    private data class ClipEntry(val text: String, var pinned: Boolean = false, val time: Long = System.currentTimeMillis())
    private data class DeferredPanelData(
        val clips: List<ClipEntry>,
        val undoSnapshot: String?,
        val undoExpiresAt: Long,
        val storedRecentEmojis: List<String>,
        val recentEmojis: List<String>,
        val quranHistory: List<String>,
    )

    override fun onCreate() {
        super.onCreate()
        ArabicWordExclusionPolicyProvider.load(this)
        clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.addPrimaryClipChangedListener(clipboardChangedListener)
        localPrefs.registerOnSharedPreferenceChangeListener(backgroundImagePreferenceListener)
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
            if (!TranslationLanguages.isSupportedTarget(
                    targetLanguage,
                    localLanguageSupported = { LocalTranslationEngine.isSupported(it) },
                )
            ) targetLanguage = "en"
            recentTargetLanguages = localPrefs.getString("recent_translate_targets", "")
                ?.split(',')?.filter { it.isNotBlank() }.orEmpty()
            if (recentTargetLanguages.isEmpty()) {
                recentTargetLanguages = listOf(targetLanguage)
                localPrefs.edit().putString("recent_translate_targets", targetLanguage).apply()
            }
        }
        active = WeakReference(this)
        // Start loading suggestions at service creation, not at first keyboard
        // show, so the warmup engine is ready when the keyboard first appears.
        loadSuggestionEngineInBackground()
    }

    private fun loadSuggestionEngineInBackground(priorityLanguageIds: List<String> = emptyList()) {
        // No imeDestroyed early-return: residency is process-wide, so even
        // if this service instance is being recreated, completing the one
        // load still serves the next instance. UI refreshes stay guarded.
        val enabledLanguageIds = prefs.enabledKeyboardLanguages.toSet()
        // Load-once: everything enabled is already resident and complete.
        // Showing the keyboard, a new input session, a recreated service,
        // or a settings change must never reload it again.
        if (suggestionResidency.isFullyResident(enabledLanguageIds) &&
            priorityLanguageIds.all { suggestionResidency.isComplete(it) }
        ) return
        // Resident engine exists but something is incomplete (warmup only,
        // or a language enabled later): load ONLY the missing difference,
        // additively. Already-resident languages are never rebuilt.
        val resident = suggestionEngine
        if (resident != null) {
            // A full first load is already running and will complete every
            // enabled language; a redundant show/session request coalesces
            // into it instead of starting duplicate additive loads. A newly
            // enabled language (priority) still loads immediately below.
            if (priorityLanguageIds.isEmpty() && suggestionEngineLoadGate.isInProgress()) return
            val missing = suggestionResidency.incompleteLanguageIds(enabledLanguageIds)
                .filter { it !in priorityLanguageIds }
            val toLoad = (priorityLanguageIds + missing).distinct()
                .filter { id ->
                    !suggestionResidency.isComplete(id) ||
                        !resident.hasLanguageSuggestions(Lang.fromId(id)) ||
                        (id == Lang.AR.id && !dialectCorpusReady)
                }
            if (toLoad.isEmpty()) return
            runCatching {
                priorityLanguageLoadExecutor.execute { installPriorityLanguages(toLoad) }
            }.onFailure { failure ->
                android.util.Log.w("YamanIME", "Could not start priority language load", failure)
            }
            return
        }
        // Fast path: a language was just enabled and an engine is already
        // running. Load ONLY that language right now on its own background
        // thread and install it; do not queue behind, or trigger, a full
        // reload. The keyboard view is unaffected.
        if (priorityLanguageIds.isNotEmpty() && suggestionEngine != null) {
            runCatching {
                priorityLanguageLoadExecutor.execute { installPriorityLanguages(priorityLanguageIds) }
            }.onFailure { failure ->
                android.util.Log.w("YamanIME", "Could not start priority language load", failure)
            }
            return
        }
        // A redundant request (service creation, then first keyboard show)
        // coalesces into the load already running instead of invalidating
        // its result; only a real enabled-set/priority change queues a
        // follow-up pass. See SuggestionEngineLoadGate.
        val outcome = suggestionEngineLoadGate.request(
            prefs.enabledKeyboardLanguages.toSet(),
            priorityLanguageIds,
        )
        if (outcome != SuggestionEngineLoadGate.RequestOutcome.START) return
        lastSuggestionEngineLoadAttemptMs = SystemClock.uptimeMillis()
        val started = runCatching {
            suggestionEngineLoadExecutor.execute { runSuggestionEngineLoadPasses() }
        }
        if (started.isFailure) {
            suggestionEngineLoadGate.abort()
            android.util.Log.w("YamanIME", "Could not start suggestion engine load", started.exceptionOrNull())
        }
    }

    /**
     * بناء الاقتراحات الجاهزة بالمقاطع للعربية والإنجليزية في
     * خيط تحميل المحرك نفسه (خلفية)، فإذا بدأ المستخدم الكتابة
     * كانت سبعة كل مقطع جاهزة بلا بحث على مسار الكتابة. اللهجات
     * وقاعدة الربع من إعداداته الحالية، وتغيرهما يعيد البناء في
     * الخلفية من مسار الاقتراح نفسه.
     */
    private fun buildSegmentReadySuggestions(engine: SuggestionEngine) {
        val currentPrefs = prefs
        if (Lang.AR.id in currentPrefs.enabledKeyboardLanguages || lang == Lang.AR) {
            ArabicFunctionLexicon.current?.let { lexicon ->
                SegmentReadySuggestions.buildArabicNow(
                    lexicon, currentPrefs.arabicDialects, currentPrefs.arabicPrefixRule,
                )
            }
        }
        if ((Lang.EN.id in currentPrefs.enabledKeyboardLanguages || lang == Lang.EN) &&
            engine.hasLanguageSuggestions(Lang.EN)
        ) {
            SegmentReadySuggestions.buildEnglishNow(
                engine.bundledEnglishWords(), currentPrefs.arabicPrefixRule,
            ) { engine.buildEnglishSegmentIndex(currentPrefs.arabicPrefixRule) }
        }
    }

    /**
     * Typing/showing the keyboard while no engine is installed registers
     * interest in a load, so a lost or failed load is retried (throttled)
     * instead of leaving suggestions empty until the service restarts.
     */
    private fun ensureSuggestionEngineLoading() {
        if (imeDestroyed) return
        val engine = suggestionEngine
        if (engine != null && engine.hasLanguageSuggestions(lang) &&
            suggestionResidency.isComplete(lang.id)
        ) return
        if (suggestionEngineLoadGate.isInProgress()) return
        val now = SystemClock.uptimeMillis()
        if (now - lastSuggestionEngineLoadAttemptMs < SUGGESTION_ENGINE_LOAD_RETRY_THROTTLE_MS) return
        lastSuggestionEngineLoadAttemptMs = now
        // Engine running but this language never landed: load only it.
        if (engine != null) loadSuggestionEngineInBackground(listOf(lang.id))
        else loadSuggestionEngineInBackground()
    }

    private fun runSuggestionEngineLoadPasses() {
        var loadAgain: Boolean
        do {
            loadAgain = try {
                runSuggestionEngineLoadPass()
                suggestionEngineLoadGate.finishPass()
            } catch (failure: Exception) {
                // Never wedge the gate shut: a pass that throws outside its
                // inner handling must not block every later load request.
                android.util.Log.e("YamanIME", "Suggestion engine load pass failed", failure)
                suggestionEngineLoadGate.abort()
                mainHandler.post {
                    if (!imeDestroyed) refresh()
                    scheduleSuggestionEngineLoadRetry()
                }
                false
            }
        } while (loadAgain)
    }

    private fun runSuggestionEngineLoadPass() {
        val pass = suggestionEngineLoadGate.beginPass(prefs.enabledKeyboardLanguages.toSet())
        val enabledLanguageIds = pass.enabledLanguageIds
        val priorityLanguageIds = pass.priorityLanguageIds
        // Opening/main language (lang is set from prefs.defaultLanguage at
        // creation): its suggestions load first, then each other enabled
        // language immediately after, one after another.
        val primaryLanguage = priorityLanguageIds.firstOrNull()?.let { Lang.fromId(it) } ?: lang
        var optionalSuggestionSource = suggestionEngine
        if (suggestionEngine == null) {
            val warmup = try {
                SuggestionEngine.loadInitialWarmup(applicationContext, enabledLanguageIds, primaryLanguage)
            } catch (failure: Exception) {
                android.util.Log.w("YamanIME", "Could not prepare the initial suggestion warm-up", failure)
                null
            }
            if (warmup != null) {
                optionalSuggestionSource = warmup
                // Install into residency immediately, even if this service
                // instance was destroyed meanwhile: the next instance in
                // this process must find it already loaded.
                suggestionResidency.install(warmup)
                buildSegmentReadySuggestions(warmup)
                mainHandler.post {
                    if (imeDestroyed) return@post
                    resetOptionalSuggestionState()
                    refresh()
                }
            }
        }

        var skipFullLoad = false
        if (suggestionEngine != null && priorityLanguageIds.isNotEmpty()) {
            skipFullLoad = installPriorityLanguages(priorityLanguageIds, enabledLanguageIds)
        }

        if (!skipFullLoad) try {
            // Immediately after the opening language: dialect phrases only
            // when Arabic is enabled/opening; disabled languages never load.
            val corpus = if (primaryLanguage == Lang.AR || Lang.AR.id in enabledLanguageIds) {
                ArabicDialectSuggestions.load(applicationContext).also { it.prepareForKeyboard() }
            } else {
                ArabicDialectSuggestions.empty()
            }
            val engine = SuggestionEngine.load(applicationContext, corpus, enabledLanguageIds, optionalSuggestionSource, primaryLanguage)
            // Merge into residency as complete for the enabled set; the
            // resident engine object itself is never replaced or cleared,
            // and this happens even if this service instance was destroyed.
            suggestionResidency.installDialect(corpus)
            suggestionResidency.install(engine, completeLanguageIds = enabledLanguageIds)
            buildSegmentReadySuggestions(engine)
            suggestionEngineLoadFailures = 0
            mainHandler.post {
                if (imeDestroyed) return@post
                synchronized(YamanSync.identityLock) {
                    arabicDialectProfile.clear()
                    favoriteArabicPhrases.clear()
                    dialectLearningVersion++
                    loadArabicDialectLearning()
                }
                resetOptionalSuggestionState()
                refresh()
                // Enabled set moved on while loading: keep this engine and
                // queue one reload for the difference instead of dropping it.
                if (SuggestionEngineLoadGate.reloadNeededAfterInstall(
                        enabledLanguageIds,
                        prefs.enabledKeyboardLanguages.toSet(),
                    )
                ) loadSuggestionEngineInBackground()
            }
        } catch (failure: Exception) {
            android.util.Log.e("YamanIME", "Suggestion engine initialization failed", failure)
            mainHandler.post {
                if (!imeDestroyed) refresh()
                scheduleSuggestionEngineLoadRetry()
            }
        }
    }

    private fun scheduleSuggestionEngineLoadRetry() {
        if (suggestionEngineLoadFailures >= MAX_SUGGESTION_ENGINE_LOAD_RETRIES) return
        suggestionEngineLoadFailures += 1
        val delayMs = 750L * suggestionEngineLoadFailures
        mainHandler.postDelayed({
            if (!suggestionResidency.isFullyResident(prefs.enabledKeyboardLanguages.toSet())) loadSuggestionEngineInBackground()
        }, delayMs)
    }


    /**
     * Loads ONLY each newly enabled language and installs it into the running
     * engine; already-loaded languages are never rebuilt. Background threads
     * only — keyboard appearance never waits for this. Returns true when a
     * full reload is unnecessary.
     */
    private fun installPriorityLanguages(
        priorityLanguageIds: List<String>,
        enabledLanguageIds: Set<String> = prefs.enabledKeyboardLanguages.toSet(),
    ): Boolean {
        val currentEngine = suggestionEngine ?: return false
        var skipFullLoad = false
            if (priorityLanguageIds.isNotEmpty()) {
                var allInstalled = true
                for (languageId in priorityLanguageIds) {
                    val language = Lang.fromId(languageId)
                    if (currentEngine.hasLanguageSuggestions(language) &&
                        suggestionResidency.isComplete(languageId)
                    ) continue
                    try {
                        val single = SuggestionEngine.loadSingleLanguage(applicationContext, language)
                        // Merge into residency unconditionally: even if the
                        // language was disabled again or this service was
                        // destroyed mid-load, it stays resident for instant
                        // re-enable; it is simply not served while disabled.
                        suggestionResidency.install(single, completeLanguageIds = setOf(languageId))
                        buildSegmentReadySuggestions(single)
                        mainHandler.post {
                            if (!imeDestroyed) {
                                resetOptionalSuggestionState()
                                refresh()
                            }
                        }
                    } catch (failure: Exception) {
                        allInstalled = false
                        android.util.Log.w("YamanIME", "Could not load newly enabled language", failure)
                    }
                }
                if (Lang.AR.id in priorityLanguageIds && !dialectCorpusReady &&
                    (Lang.AR.id in prefs.enabledKeyboardLanguages || lang == Lang.AR)
                ) {
                    runCatching {
                        val corpus = ArabicDialectSuggestions.load(applicationContext)
                            .also { it.prepareForKeyboard() }
                        suggestionResidency.installDialect(corpus)
                        mainHandler.post {
                            if (imeDestroyed) return@post
                            synchronized(YamanSync.identityLock) {
                                arabicDialectProfile.clear()
                                favoriteArabicPhrases.clear()
                                dialectLearningVersion++
                                loadArabicDialectLearning()
                            }
                            refresh()
                        }
                    }
                }
                val allEnabledLoaded = enabledLanguageIds.all {
                    currentEngine.hasLanguageSuggestions(Lang.fromId(it))
                }
                skipFullLoad = allInstalled && allEnabledLoaded &&
                    (Lang.AR.id !in enabledLanguageIds || dialectCorpusReady ||
                        Lang.AR.id in priorityLanguageIds)
            }
        return skipFullLoad
    }

    // onStartInputView refreshes after the editor is known; rendering here too duplicates first-show work.
    override fun onCreateInputView(): View = KeyboardRootView(this, this).also { root = it }

    override fun onViewClicked(focusChanged: Boolean) {
        super.onViewClicked(focusChanged)
        // The only genuine user-tap signal; it overrides a previous hide.
        requestShowForEditorTap(genuineUserTap = true)
    }

    override fun onUpdateEditorToolType(toolType: Int) {
        super.onUpdateEditorToolType(toolType)
        // Not a tap: some hosts fire this while the window hides, and treating
        // it as a tap re-shows the keyboard the user just dismissed.
        requestShowForEditorTap(genuineUserTap = false)
    }

    override fun onStartInput(info: EditorInfo, restarting: Boolean) {
        super.onStartInput(info, restarting)
        if (!restarting) unsentDraft = null
        if (!restarting) repeatedSuggestionSender.cancel()
        focusedTextEditorActive = ImeKeyboardShowPolicy.isTextEntryInputType(info.inputType)
        if (!focusedTextEditorActive) {
            editorShowRetryGeneration++
        } else if (!restarting) {
            requestShowForEditorTap(info, genuineUserTap = false)
        }
        // restarting=true means the host restarted input on the same editor
        // (common when the window hides/shows and insets change); it is not a
        // user tap and must never re-request show by itself.
    }

    override fun onFinishInput() {
        repeatedSuggestionSender.cancel()
        focusedTextEditorActive = false
        editorShowRetryGeneration++
        editorShowGuard.onFinishInput()
        super.onFinishInput()
    }

    private fun requestShowForEditorTap(
        editorInfo: EditorInfo? = currentInputEditorInfo,
        genuineUserTap: Boolean,
    ) {
        val generation = ++editorShowRetryGeneration
        val activeEditorInfo = editorInfo ?: currentInputEditorInfo ?: return
        if (imeDestroyed || !focusedTextEditorActive ||
            !ImeKeyboardShowPolicy.isTextEntryInputType(activeEditorInfo.inputType)
        ) return
        if (isInputViewShown) return
        val editorIdentity = editorShowRequestIdentity(activeEditorInfo)
        if (!editorShowGuard.shouldRequestShow(editorIdentity, genuineUserTap)) return
        requestShowImeWindow()
        ImeKeyboardShowPolicy.retryDelaysMs.forEach { delayMillis ->
            mainHandler.postDelayed({
                val currentEditor = currentInputEditorInfo
                if (imeDestroyed || generation != editorShowRetryGeneration || !focusedTextEditorActive ||
                    currentEditor == null || isInputViewShown ||
                    !ImeKeyboardShowPolicy.isTextEntryInputType(currentEditor.inputType) ||
                    editorIdentity != editorShowRequestIdentity(currentEditor) ||
                    editorShowGuard.isSuppressed(editorIdentity)
                ) return@postDelayed
                requestShowImeWindow()
            }, delayMillis)
        }
    }

    private fun editorShowRequestIdentity(info: EditorInfo): String =
        listOf(info.packageName.orEmpty(), info.fieldId.toString(), info.fieldName.orEmpty(), info.inputType.toString())
            .joinToString("|")

    private fun requestShowImeWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            requestShowSelf(InputMethodManager.SHOW_IMPLICIT)
        } else {
            @Suppress("DEPRECATION")
            showWindow(true)
        }
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val refreshGeneration = ++inputViewRefreshGeneration
        hostSelectionStart = info.initialSelStart
        hostSelectionEnd = info.initialSelEnd
        translationSelectionFocusGuard.clear()
        val editorIdentity = listOf(info.packageName.orEmpty(), info.fieldId.toString(), info.fieldName.orEmpty(), info.inputType.toString()).joinToString("|")
        if (activeEditorIdentity != editorIdentity || isSensitiveInputType(info.inputType)) clearDeletedTextUndoHistory()
        if (spaceSpeechRecognizer != null && activeEditorIdentity != editorIdentity) cancelSpaceSpeechToText()
        val isGoogleSearchHost = GoogleSearchSession.active && googleSearchHostIdentity == editorIdentity
        if (voiceAudioRecorder != null && activeEditorIdentity != null && activeEditorIdentity != editorIdentity) {
            stopDictation(refreshUi = false)
        }
        if (activeEditorIdentity != null && activeEditorIdentity != editorIdentity) {
            stopContinuousDictation(ContinuousDictationStopTrigger.CURSOR_MOVED)
        }
        if (voiceTranscriptionInFlight && activeEditorIdentity != null && activeEditorIdentity != editorIdentity) {
            cancelVoiceTranscription()
        }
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
        if (!restarting || activeEditorIdentity != editorIdentity) {
            chinesePinyinLearning.discardPendingSentence()
            pendingChinesePinyinSelection = null
            pendingChineseContext = null
            resetChineseSuggestionPaging()
            resetJapaneseComposition()
            japaneseSuggestionInputState.reset()
            resetJapaneseTranslationComposition()
            resetKoreanComposition()
            resetKoreanTranslationComposition()
        }
        if (!restarting || activeEditorIdentity != editorIdentity) clearAcceptedDialectSuggestions()
        if (!restarting || activeEditorIdentity != editorIdentity) suggestionSuppression.resetManualProgress()
        if (!restarting || activeEditorIdentity != editorIdentity) suggestionAttemptSuppression.resetAttempt()
        val keepTranslationPanel = TranslationDraftPolicy.shouldKeepPanelOpen(
            panelOpen = activePanel == "translate",
            restarting = restarting,
            sameEditor = activeEditorIdentity == editorIdentity,
        )
        lang = Lang.fromId(prefs.defaultLanguage)
        suggestionToolbarDismissed = false
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        symbols = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE
        symbolPage = 0
        japanesePage = 0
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
        val sensitiveEditor = isSensitiveInputType(info.inputType)
        val showBaseKeyboardImmediately = !permissionRequestInProgress && !dictationActive &&
            !googleSearchUiActive && activePanel == null
        if (showBaseKeyboardImmediately) {
            root?.showKeyboardImmediately(
                prefs = prefs,
                layout = currentKeyboardLayout(),
                shift = shift,
                enterLabel = enterLabel(),
                lang = lang,
                harakatPopupOpen = harakat,
                temporaryLanguageActive = temporaryReturnLanguageId != null,
            )
        } else {
            refresh()
        }
        scheduleFirstShowRefresh(refreshGeneration, editorIdentity, sensitiveEditor, keepTranslationPanel)
    }

    private fun scheduleFirstShowRefresh(
        generation: Long,
        editorIdentity: String,
        sensitiveEditor: Boolean,
        reconcileTranslationPanel: Boolean,
    ) {
        pendingFirstShowRefresh?.let(mainHandler::removeCallbacks)
        lateinit var refreshAfterFirstFrame: Runnable
        refreshAfterFirstFrame = Runnable {
            if (pendingFirstShowRefresh !== refreshAfterFirstFrame) return@Runnable
            pendingFirstShowRefresh = null
            mainHandler.removeCallbacks(refreshAfterFirstFrame)
            if (imeDestroyed || generation != inputViewRefreshGeneration || activeEditorIdentity != editorIdentity) return@Runnable
            if (reconcileTranslationPanel) {
                val selectionCollapsed = runCatching {
                    currentInputConnection?.getSelectedText(0)?.toString() == ""
                }.getOrDefault(false)
                clearTranslationDraftAfterHostSent(selectionCollapsed)
            }
            autoCap()
            capturePrimaryClip(updateSuggestion = false, inputIsSensitive = sensitiveEditor)
            clipboardSuggestionState.onKeyboardAppeared(allowSuggestion = !sensitiveEditor)
            if (clipboardSuggestionState.visibleText == null) clearClipboardSuggestionExpiry()
            refresh()
            startDeferredStartupWork()
        }
        pendingFirstShowRefresh = refreshAfterFirstFrame
        root?.runAfterNextKeyboardDraw {
            if (pendingFirstShowRefresh === refreshAfterFirstFrame &&
                !imeDestroyed && generation == inputViewRefreshGeneration && activeEditorIdentity == editorIdentity
            ) {
                mainHandler.postDelayed(refreshAfterFirstFrame, FIRST_SHOW_REFRESH_DELAY_MS)
            }
        }
        mainHandler.postDelayed(refreshAfterFirstFrame, FIRST_SHOW_REFRESH_FALLBACK_DELAY_MS)
    }

    private fun startDeferredStartupWork() {
        if (deferredStartupWorkStarted || imeDestroyed) return
        deferredStartupWorkStarted = true
        loadSuggestionEngineInBackground()
        lateinit var secondaryWork: Runnable
        secondaryWork = Runnable {
            if (pendingSecondaryStartupWork !== secondaryWork) return@Runnable
            pendingSecondaryStartupWork = null
            if (imeDestroyed) return@Runnable
            loadDeferredPanelDataInBackground()
            scheduleBackgroundStartupWork()
        }
        pendingSecondaryStartupWork = secondaryWork
        mainHandler.postDelayed(secondaryWork, SECONDARY_STARTUP_DELAY_MS)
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
        if (dictationActive && (newSelStart != oldSelStart || newSelEnd != oldSelEnd)) {
            val ownChange = newSelStart == dictationExpectedCursor && newSelEnd == dictationExpectedCursor ||
                SystemClock.uptimeMillis() <= dictationOwnSelectionUntil &&
                newSelStart >= oldSelStart && newSelEnd >= oldSelEnd
            stopContinuousDictation(ContinuousDictationStopTrigger.CURSOR_MOVED, ownSelectionChange = ownChange)
        }
        harakat = false
        val generatedByTranslation = translationSelectionFocusGuard.consumeIfExpected(
            newSelStart,
            newSelEnd,
            SystemClock.uptimeMillis(),
        )
        if (koreanRenderedText.isNotEmpty() &&
            (newSelStart != newSelEnd || currentInputConnection?.getTextBeforeCursor(koreanRenderedText.length, 0)?.toString() != koreanRenderedText)
        ) resetKoreanComposition()
        if (japaneseRenderedText.isNotEmpty() &&
            (newSelStart != newSelEnd || currentInputConnection?.getTextBeforeCursor(japaneseRenderedText.length, 0)?.toString() != japaneseRenderedText)
        ) resetJapaneseComposition()
        hostSelectionStart = newSelStart
        hostSelectionEnd = newSelEnd
        // Keep translation open; if the host cleared a sent message, clear its source for the next one.
        if (!generatedByTranslation && activePanel == "translate" && root?.translationInputFocused == true) {
            root?.setTranslationInputFocused(false)
        }
        clearTranslationDraftAfterHostSent(newSelStart == newSelEnd)
        // موضع المؤشر نفسه يثبت وجود نص قبله، فلا قراءتا IPC عند
        // كل حرف؛ القراءة لما بعد المؤشر فقط إن كان في أول الحقل،
        // والقراءتان كما كانتا إن لم يعرف المضيف موضعاً.
        val hostInputIsEmpty = when {
            TypingPathPolicy.selectionProvesNonEmpty(newSelStart, newSelEnd) -> false
            newSelStart == 0 && newSelEnd == 0 -> currentInputConnection?.let { input ->
                runCatching { input.getTextAfterCursor(1, 0).isNullOrEmpty() }
                    .getOrDefault(false)
            } ?: false
            else -> currentInputConnection?.let { input ->
                runCatching {
                    input.getTextBeforeCursor(1, 0).isNullOrEmpty() &&
                        input.getTextAfterCursor(1, 0).isNullOrEmpty()
                }.getOrDefault(false)
            } ?: false
        }
        if (!hostInputIsEmpty) clipboardSuggestionState.onTypedInput()
        clipboardSuggestionState.onHostInputCleared(hostInputIsEmpty)
        learnSentDraft(oldSelStart, oldSelEnd, newSelStart, newSelEnd, hostInputIsEmpty)
        // بعد الإرسال يخلو المكان تماماً فيعود كبيراً، والمؤشر في
        // بداية السطر كذلك. قفزة المؤشر وحدها تستدعي الفحص، فلا
        // كلفة مع كل حرف مكتوب (تقدمه واحد). والتصغير اليدوي في
        // بداية السطر لا يعاد كبيراً ما دام المؤشر في موضعه.
        if (manualLowercaseAtLineStart && newSelStart != manualLowercaseSelectionStart &&
            manualLowercaseSelectionStart >= 0
        ) {
            manualLowercaseAtLineStart = false
        }
        if (newSelStart == newSelEnd && (hostInputIsEmpty || newSelStart == 0 ||
                newSelStart < oldSelStart - 1 || newSelStart > oldSelStart + 1)
        ) {
            autoCap()
        }
        // لا تحديث فوري هنا: هذا النداء يصل بعد كل حرف مكتوب، وكان
        // refresh الكامل فيه يسبق الضغطة التالية ويلغي أولوية
        // الحرف، ثم يعاد الحساب نفسه في التحديث المؤجل. الآن
        // يندمج في المؤجل إن كان مجدولاً، وإلا جُدول مؤجلاً مثله،
        // فحساب واحد لآخر حالة والضغطة المنتظرة تسبقه دائماً.
        scheduleSelectionRefresh()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        repeatedSuggestionSender.cancel()
        inputViewRefreshGeneration++
        editorShowRetryGeneration++
        pendingFirstShowRefresh?.let(mainHandler::removeCallbacks)
        pendingFirstShowRefresh = null
        root?.cancelPendingKeyboardDrawCallback()
        cancelClipboardSearchSuggestionUpdate()
        cancelSpaceSpeechToText()
        harakat = false
        chinesePinyinLearning.discardPendingSentence()
        finishJapaneseHostComposition(currentInputConnection)
        finishJapaneseTranslationComposition()
        resetKoreanComposition()
        resetKoreanTranslationComposition()
        clipboardSuggestionState.onKeyboardDismissed()
        clearClipboardSuggestionExpiry()
        if (GoogleSearchSession.active) closeGoogleSearch(refreshUi = false)
        if (activePanel == "ai") {
            cancelAiRequest()
            activePanel = null
        }
        if (voiceTranscriptionInFlight) cancelVoiceTranscription()
        if (!permissionRequestInProgress) stopDictation(refreshUi = false)
        flushLearnedWords()
        super.onFinishInputView(finishingInput)
    }

    override fun onWindowShown() {
        super.onWindowShown()
        editorShowGuard.onWindowShown()
        if (GoogleSearchSession.active && googleSearchHostIdentity == activeEditorIdentity) {
            refresh()
        }
    }

    override fun onWindowHidden() {
        stopContinuousDictation(ContinuousDictationStopTrigger.OTHER_BUTTON)
        // Respect the hide: until a genuine tap or a different editor, host
        // restart/tool-type callbacks must not re-show the keyboard.
        editorShowRetryGeneration++
        editorShowGuard.onWindowHidden(
            currentInputEditorInfo?.let { editorShowRequestIdentity(it) } ?: activeEditorIdentity,
        )
        super.onWindowHidden()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        stopContinuousDictation(ContinuousDictationStopTrigger.KEY_PRESS)
        if (keyCode == KeyEvent.KEYCODE_BACK && activePanel == "clip") {
            if (root?.dismissClipboardDeleteConfirmation() == true) return true
            cancelClipboardSearchSuggestionUpdate()
            activePanel = clipboardReturnPanel
            clipboardReturnPanel = null
            refresh()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && googleSearchUiActive) {
            closeGoogleSearch()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        KeySounds.release()
        repeatedSuggestionSender.cancel()
        imeDestroyed = true
        inputViewRefreshGeneration++
        editorShowRetryGeneration++
        pendingFirstShowRefresh?.let(mainHandler::removeCallbacks)
        pendingFirstShowRefresh = null
        pendingSecondaryStartupWork?.let(mainHandler::removeCallbacks)
        pendingSecondaryStartupWork = null
        root?.cancelPendingKeyboardDrawCallback()
        cancelClipboardSearchSuggestionUpdate()
        cancelPendingKeyRefresh()
        runCatching { localPrefs.unregisterOnSharedPreferenceChangeListener(backgroundImagePreferenceListener) }
        clearClipboardSuggestionExpiry()
        clearClipboardDeleteUndoExpiry()
        runCatching { clipboard.removePrimaryClipChangedListener(clipboardChangedListener) }
        YamanSync.onRestoreApplied(null)
        cancelSpaceSpeechToText()
        stopDictation(refreshUi = false)
        root?.dismissApiKeyEntryPopupsForServiceExit()
        voiceTranscriptionTimeout?.let(mainHandler::removeCallbacks)
        voiceTranscriptionTimeout = null
        groqTranscriptionCancellation?.cancel()
        groqTranscriptionCancellation = null
        voiceTranscriptionAudioFile?.delete()
        voiceTranscriptionAudioFile = null
        voiceTranscriptionGeneration++
        voiceTranscriptionTask?.cancel(true)
        voiceTranscriptionTask = null
        voiceTranscriptionInFlight = false
        voiceTranscriptionExecutor.shutdownNow()
        startupTaskExecutor.shutdownNow()
        translationKeyManagerGeneration++
        cancelTranslation()
        translationKeyLookupExecutor.shutdownNow()
        // Deliberately NOT shutting down the suggestion load executors:
        // they are process-wide (residency) and the resident engine must
        // survive service recreation without ever reloading.
        cancelChineseSuggestionRequest(clearResult = true)
        chineseSuggestionExecutor.shutdownNow()
        cancelPendingArabicSuggestion(clearLast = true)
        arabicSuggestionExecutor.shutdownNow()
        clearOfflineTranslationNotice()
        translationEngine?.close()
        translationEngine = null
        geminiTranslationClient?.close()
        geminiTranslationClient = null
        groqTranslationClient?.close()
        groqTranslationClient = null
        geminiAiClient?.close()
        geminiAiClient = null
        groundedGeminiAiClient?.close()
        groundedGeminiAiClient = null
        groqAiClient?.close()
        groqAiClient = null
        GoogleSearchSession.end()
        // انتظر حفظ السياق المعلق في الخلفية قبل الكتابة النهائية حتى
        // لا تضيع آخر كلمات كُتبت قبل إغلاق لوحة المفاتيح.
        learningExecutor.shutdown()
        runCatching { learningExecutor.awaitTermination(2, TimeUnit.SECONDS) }
        flushLearnedWords()
        googleSearchSuggestions = emptyList()
        googleSearchHostIdentity = null
        searchAssistant = null
        if (activePanel == "google") activePanel = null
        if (active?.get() === this) active = null
        super.onDestroy()
    }

    override fun onKey(action: KeyAction) {
        if (action == KeyAction.Backspace) {
            if (backspaceSuggestionPolicy.onBackspace(SystemClock.uptimeMillis())) {
                scheduleBackspaceSuggestionResume()
            }
        } else {
            backspaceSuggestionPolicy.onOtherKey()
            pendingBackspaceSuggestionResume?.let(mainHandler::removeCallbacks)
            pendingBackspaceSuggestionResume = null
        }
        stopContinuousDictation(ContinuousDictationStopTrigger.KEY_PRESS)
        repeatedSuggestionSender.stopByUser()
        if (action != KeyAction.Backspace || currentDeletedTextUndoContext() == null) {
            clearDeletedTextUndoHistory()
        }
        if (action is KeyAction.Text && (action.text in KeyboardLayouts.harakatMarks || lang == Lang.JA)) {
            harakat = false
        }
        discardIgnoredClipboardSuggestion()
        if (action == KeyAction.SwitchLanguage && temporaryReturnLanguageId != null) {
            // نقرة واحدة على زر اللغة المتشبع: تغلق المؤقتة وتعود العادية.
            closeTemporaryLanguage()
            return
        }
        if (lang == Lang.JA && !symbols) {
            val nextJapanesePage = japanesePageAfterKey(japanesePage, action)
            if (nextJapanesePage != japanesePage) {
                japanesePage = nextJapanesePage
                harakat = false
                refresh()
                return
            }
        }
        if (root?.voiceApiKeyInputFocused == true) {
            root?.handleVoiceApiKeyInput(action)
            refresh()
            return
        }
        if (action == KeyAction.Enter && voiceAudioRecorder != null) {
            finishVoiceRecording()
            refresh()
            return
        }
        if (root?.clipboardSearchInputFocused == true && action is KeyAction.Text && lang == Lang.ZH) {
            pinyinBaseForToneVariant(action.text)?.let { base ->
                root?.replaceClipboardSearchPinyinTone(base, action.text)
                refresh()
                return
            }
        }
        if (googleSearchUiActive) {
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
                    shift = ShiftPolicy.onShortTap(shift, now, lastShiftTap)
                    lastShiftTap = now
                }
                KeyAction.SwitchSymbols -> { symbols = true; symbolPage = 0; symbolShifted = false }
                KeyAction.SwitchHarakat -> harakat = !harakat
                KeyAction.SwitchLetters -> { symbols = false; symbolPage = 0; symbolShifted = false }
                KeyAction.ToggleSymbolPage -> { symbolPage = 1 - symbolPage; symbolShifted = false }
                KeyAction.ToggleSymbolShift -> symbolShifted = !symbolShifted
                KeyAction.SwitchLanguage -> {
                    finishJapaneseTranslationComposition()
                    if (lang == Lang.ZH) chinesePinyinLearning.discardPendingSentence()
                    lang = Lang.fromId(KeyboardLanguagePolicy.nextLanguage(lang.id, prefs.enabledKeyboardLanguages, prefs.availableKeyboardLanguages))
                    japanesePage = 0
                    pendingChinesePinyinSelection = null
                    pendingChineseContext = null
                    resetJapaneseComposition()
                    resetJapaneseTranslationComposition()
                    resetKoreanComposition()
                    resetKoreanTranslationComposition()
                    // تبديل اللغة يبقي قسم الرموز إن كنا فيه: رموز اللغة الأخرى.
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
        if (action is KeyAction.Text || action == KeyAction.Space) clipboardSuggestionState.onTypedInput()
        if (action == KeyAction.SwitchSymbols || action == KeyAction.SwitchLanguage) {
            if (activePanel == "translate" && root?.translationInputFocused == true) {
                finishJapaneseTranslationComposition()
            } else {
                finishJapaneseHostComposition(currentInputConnection)
            }
            resetJapaneseComposition()
            resetJapaneseTranslationComposition()
            resetKoreanComposition()
            resetKoreanTranslationComposition()
        }
        if (activePanel == "translate" && (root?.translationInputFocused == true || action == KeyAction.Enter)) {
            val focusedTranslationTextEntry = root?.translationInputFocused == true &&
                (action is KeyAction.Text || action == KeyAction.Space)
            if (focusedTranslationTextEntry) autoCap()
            handleTranslationKey(action)
            if (focusedTranslationTextEntry) autoCap()
            if (lang == Lang.KO && action is KeyAction.Text && KoreanHangulComposer.isInputJamo(action.text)) {
                suggestionAttemptSuppression.noteManualInput(action.text, lang)
            } else if (lang == Lang.JA && action is KeyAction.Text && isJapaneseRomajiKey(action.text)) {
                suggestionAttemptSuppression.noteManualInput(action.text, lang)
            } else {
                recordManualSuggestionKey(action)
            }
            scheduleKeyRefresh()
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
                val koreanText = appendKoreanHostJamo(action.text, shift != ShiftState.OFF, ic)
                if (koreanText != null) {
                    suggestionAttemptSuppression.noteManualInput(action.text, lang)
                    if (shift == ShiftState.ON) shift = ShiftState.OFF
                    autoCap()
                    scheduleKeyRefresh()
                    return
                }
                val japaneseText = appendJapaneseHostRomaji(action.text, ic)
                if (japaneseText != null) {
                    suggestionAttemptSuppression.noteManualInput(action.text, lang)
                    if (shift == ShiftState.ON) shift = ShiftState.OFF
                    autoCap()
                    scheduleKeyRefresh()
                    return
                }
                if (lang == Lang.JA) finishJapaneseHostComposition(ic)
                if (lang == Lang.JA && action.text in JapaneseKanaVariantPolicy.markKeys) {
                    val replacement = replacePreviousJapaneseKanaWithVoiceMark(action.text, ic)
                    if (replacement != null) {
                        recordManualSuggestionKey(action, replacement)
                        if (shift == ShiftState.ON) shift = ShiftState.OFF
                        autoCap()
                        scheduleKeyRefresh()
                    }
                    return
                }
                if (lang == Lang.KO) resetKoreanComposition()
                if (lang == Lang.ZH && pinyinBaseForToneVariant(action.text) != null) {
                    val replaced = replaceHostPinyinTone(action.text)
                    recordManualSuggestionKey(action, action.text)
                    if (shift == ShiftState.ON) shift = ShiftState.OFF
                    autoCap()
                    if (replaced) scheduleKeyRefresh()
                    return
                }
                val t = if (shift != ShiftState.OFF && lang.latin) uppercaseForLanguage(action.text, lang) else action.text
                val boundary = isWordBoundary(t)
                if (boundary) learnCompletedWord()
                if (t.length == 1 && t in listOf(",", ".", "!", "?", ":", ";", "،", "؛", "؟") &&
                    ic.getTextBeforeCursor(1, 0)?.toString() == " ") ic.deleteSurroundingText(1, 0)
                var committed = t
                if (lang == Lang.AR && !symbols && prefs.alefSwap && (t == "ء" || t == "ا" || t == "و" || t == "ى")) {
                    val swapped = ArabicAlefSwapPolicy.replacement(t, ic.getTextBeforeCursor(2, 0)?.toString())
                    if (swapped != null) {
                        ic.deleteSurroundingText(ArabicAlefSwapPolicy.deleteCount(swapped), 0)
                        committed = swapped
                    }
                }
                if (!symbols && lang != Lang.JA && lang != Lang.ZH && lang != Lang.KO) rememberPunctuationMark(t)
                ic.commitText(committed, 1)
                // الفاصلة وحدها تأخذ مسافة بعدها: لا قراءة IPC لما
                // بعد المؤشر عند كل حرف آخر.
                if (TypingPathPolicy.isCommaText(t) &&
                    CommaSpacingPolicy.shouldInsertTrailingSpace(t, ic.getTextAfterCursor(1, 0), lang)
                ) {
                    ic.commitText(" ", 1)
                }
                if (lang == Lang.ZH && isChineseSentenceEnding(t)) finishChineseLearningSentence()
                if (lang == Lang.ZH && (boundary || isChineseSentenceEnding(t))) {
                    pendingChinesePinyinSelection = null
                    pendingChineseContext = null
                }
                if (lang == Lang.JA && boundary) resetJapaneseComposition()
                if (lang == Lang.KO && boundary) resetKoreanComposition()
                recordManualSuggestionKey(action, t)
                if (shift == ShiftState.ON) shift = ShiftState.OFF
                // حرف أو رقم لاتيني: لا تكبير لما بعده إلا بطلب كبائر
                // كل الحروف من المحرر، فلا قراءتا autoCap عند كل حرف.
                val capCharacters = (currentInputEditorInfo?.inputType ?: 0) and
                    InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS != 0
                if (!TypingPathPolicy.shouldSkipAutoCapAfterTypedText(t, capCharacters)) {
                    autoCap()
                }
            }
            KeyAction.Space -> {
                finishJapaneseHostComposition(ic)
                resetJapaneseComposition()
                // المسافة أولاً مثل بقية الأزرار: نلتقط ما قبل المؤشر
                // مرة واحدة (لحفظ السياق ولإخفاء الكلمة المحظورة إن
                // وجدت)، ثم نكتب المسافة فوراً، وحفظ السياق في الخلفية.
                val beforeSpace = if (isSensitiveInput()) "" else
                    ic.getTextBeforeCursor(120, 0)?.toString().orEmpty()
                val spaceLanguage = lang
                val skipLearning = skipNextCompletedWordAfterShortcut
                skipNextCompletedWordAfterShortcut = false
                if (beforeSpace.isNotEmpty() && !beforeSpace.last().isWhitespace()) {
                    maskCompletedWordAfterSpace(beforeSpace)
                }
                ic.commitText(" ", 1)
                if (spaceLanguage == Lang.AR && beforeSpace.isNotEmpty() && !beforeSpace.last().isWhitespace()) {
                    val finishedWord = suggestionPrefix(beforeSpace, Lang.AR)
                    cancelPendingArabicSuggestion(clearLast = false)
                    if (finishedWord.isNotEmpty()) {
                        val finishedIdentity = suggestionIdentityKey(finishedWord, Lang.AR)
                        lastAsyncArabicCandidates = lastAsyncArabicCandidates.filterNot {
                            suggestionIdentityKey(it, Lang.AR) == finishedIdentity
                        }
                    }
                }
                if (!skipLearning && beforeSpace.isNotEmpty() &&
                    !beforeSpace.last().isWhitespace()
                ) {
                    learningExecutor.execute {
                        rememberLastWordBeforeCursor(beforeSpace, spaceLanguage, checkSensitive = false)
                        if (spaceLanguage == Lang.AR || spaceLanguage == Lang.EN) {
                            mainHandler.post {
                                if (!imeDestroyed && lang == spaceLanguage) scheduleKeyRefresh()
                            }
                        }
                    }
                }
                pendingChinesePinyinSelection = null
                pendingChineseContext = null
                resetKoreanComposition()
                recordManualSuggestionKey(action, " ")
                autoCap()
            }
            KeyAction.Backspace -> {
                profanityReminderVisible = false
                // ما يمحوه المستخدم بنفسه ليس رسالة مرسلة.
                unsentDraft = null
                if (lang == Lang.KO && !symbols) {
                    recordManualSuggestionKey(action)
                    if (backspaceKoreanHostJamo(ic)) {
                        clearDeletedTextUndoHistory()
                        scheduleKeyRefresh()
                        return
                    }
                }
                if (lang == Lang.JA && !symbols) {
                    recordManualSuggestionKey(action)
                    if (backspaceJapaneseHostRomaji(ic)) {
                        clearDeletedTextUndoHistory()
                        scheduleKeyRefresh()
                        return
                    }
                }
                val undoContext = currentDeletedTextUndoContext()
                val undoBefore = undoContext?.let { captureDeletedTextCursorSnapshot(it) }
                // المحذوف من لقطة ما قبل المؤشر نفسها متى وجدت، فلا
                // قراءتان زائدتان عند كل حذف؛ والقراءة القديمة تبقى
                // لحالة التحديد وغير سياق المضيف كما كانت.
                val deletedText = when {
                    undoContext == null -> null
                    undoBefore != null && undoContext.startsWith("host:") ->
                        TypingPathPolicy.deletedTextFromBeforeSnapshot(undoBefore.before)
                    else -> deletedTextBeforeHostBackspace(ic)
                }
                recordManualSuggestionKey(action)
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                val undoAfter = undoContext?.let { captureDeletedTextCursorSnapshot(it) }
                if (undoAfter != undoBefore) {
                    recordDeletedTextForUndo(
                        deletedText, undoContext, undoBefore, undoAfter,
                        hasCapturedAfterSnapshot = true,
                    )
                }
                if (lang == Lang.ZH) {
                    val remaining = suggestionTextBeforeCursor(ic)
                    val pendingContext = pendingChineseContext
                    if (pendingContext != null && suggestionPrefix(remaining, Lang.ZH).isEmpty() &&
                        !remaining.endsWith(pendingContext)
                    ) {
                        chinesePinyinLearning.discardPendingSentence()
                        pendingChinesePinyinSelection = null
                        pendingChineseContext = null
                    }
                }
                // حذف حتى خلو المكان أو بداية السطر: كبير تلقائياً،
                // إلا تصغيراً يدوياً في بداية السطر نفسه.
                autoCap()
            }
            KeyAction.Enter -> {
                finishJapaneseHostComposition(ic)
                resetJapaneseComposition()
                learnCompletedWord()
                if (lang == Lang.ZH) finishChineseLearningSentence()
                recordManualSuggestionKey(action, "\n")
                resetKoreanComposition()
                handleEnter()
                pendingChinesePinyinSelection = null
                pendingChineseContext = null
                clipboardSuggestionState.onSent()
                manualLowercaseAtLineStart = false
                autoCap()
            }
            KeyAction.Shift -> {
                val now = SystemClock.uptimeMillis()
                val beforeShiftTap = shift
                shift = ShiftPolicy.onShortTap(shift, now, lastShiftTap)
                noteManualShiftTap(beforeShiftTap)
                lastShiftTap = now
            }
            KeyAction.SwitchSymbols -> { symbols = true; symbolPage = 0; symbolShifted = false }
            KeyAction.SwitchHarakat -> harakat = !harakat
            KeyAction.SwitchLetters -> { symbols = false; symbolPage = 0; symbolShifted = false }
            KeyAction.ToggleSymbolPage -> { symbolPage = 1 - symbolPage; symbolShifted = false }
            KeyAction.ToggleSymbolShift -> symbolShifted = !symbolShifted
            KeyAction.SwitchLanguage -> {
                suggestionAttemptSuppression.resetAttempt()
                finishJapaneseHostComposition(ic)
                resetJapaneseComposition()
                japaneseSuggestionInputState.reset()
                resetJapaneseTranslationComposition()
                resetKoreanComposition()
                resetKoreanTranslationComposition()
                if (lang == Lang.ZH) chinesePinyinLearning.discardPendingSentence()
                lang = Lang.fromId(KeyboardLanguagePolicy.nextLanguage(lang.id, prefs.enabledKeyboardLanguages, prefs.availableKeyboardLanguages))
                japanesePage = 0
                pendingChinesePinyinSelection = null
                pendingChineseContext = null
                shift = ShiftState.OFF // يبقى قسم الرموز إن كنا فيه
                autoCap()
            }
        }
        val keepEmojiPanel = shouldKeepEmojiPanelVisible(activePanel, action)
        val keepTranslationPanelVisible = TranslationDraftPolicy.shouldKeepPanelVisibleForHostInput(
            panelOpen = activePanel == "translate",
            translationInputFocused = root?.translationInputFocused == true,
        )
        if (!keepEmojiPanel && !keepTranslationPanelVisible && action != KeyAction.SwitchLanguage && action != KeyAction.SwitchSymbols && action != KeyAction.SwitchHarakat && action != KeyAction.SwitchLetters && action != KeyAction.ToggleSymbolPage && action != KeyAction.ToggleSymbolShift) activePanel = null
        if (!keepEmojiPanel || keepTranslationPanelVisible) {
            // Letter first: typing keys commit immediately and refresh after,
            // coalescing rapid taps into one suggestion/render pass.
            if (action is KeyAction.Text || action == KeyAction.Backspace || action == KeyAction.Enter) {
                scheduleKeyRefresh()
            } else {
                refresh()
            }
        }
    }

    private fun replaceHostPinyinTone(tone: String): Boolean {
        val ic = currentInputConnection ?: return false
        if (!ic.getSelectedText(0).isNullOrEmpty()) return false
        val before = ic.getTextBeforeCursor(128, 0)?.toString().orEmpty()
        val replacement = replacePinyinToneAtCursor(before, before.length, before.length, tone) ?: return false
        ic.deleteSurroundingText(before.length - replacement.replacedIndex, 0)
        ic.commitText(replacement.text.substring(replacement.replacedIndex), 1)
        return true
    }

    private fun appendKoreanHostJamo(input: String, shifted: Boolean, ic: InputConnection): String? {
        if (lang != Lang.KO || symbols || !KoreanHangulComposer.isInputJamo(input)) return null
        if (!ic.getSelectedText(0).isNullOrEmpty() ||
            (koreanRenderedText.isNotEmpty() && ic.getTextBeforeCursor(koreanRenderedText.length, 0)?.toString() != koreanRenderedText)
        ) resetKoreanComposition()

        val jamo = if (shifted) KoreanHangulComposer.shiftedKey(input) ?: input else input
        val next = koreanHangulComposer.append(jamo)
        val previous = koreanRenderedText
        ic.beginBatchEdit()
        val success = try {
            val removed = previous.isEmpty() || ic.deleteSurroundingText(previous.length, 0)
            removed && (next.isEmpty() || ic.commitText(next, 1))
        } finally {
            ic.endBatchEdit()
        }
        if (!success) {
            if (previous.isNotEmpty()) ic.commitText(previous, 1)
            koreanHangulComposer.backspace()
            return previous
        }
        koreanRenderedText = next
        suggestionSuppression.resetManualProgress()
        suggestionSuppression.noteManualInput(next)
        return next
    }

    private fun backspaceKoreanHostJamo(ic: InputConnection): Boolean {
        if (koreanRenderedText.isEmpty()) return false
        if (!ic.getSelectedText(0).isNullOrEmpty() ||
            ic.getTextBeforeCursor(koreanRenderedText.length, 0)?.toString() != koreanRenderedText
        ) {
            resetKoreanComposition()
            return false
        }
        val previous = koreanRenderedText
        val next = koreanHangulComposer.backspace()
        ic.beginBatchEdit()
        val success = try {
            ic.deleteSurroundingText(previous.length, 0) && (next.isEmpty() || ic.commitText(next, 1))
        } finally {
            ic.endBatchEdit()
        }
        if (!success) {
            resetKoreanComposition()
            return false
        }
        koreanRenderedText = next
        suggestionSuppression.resetManualProgress()
        if (next.isNotEmpty()) suggestionSuppression.noteManualInput(next)
        return true
    }

    private fun resetKoreanComposition() {
        koreanHangulComposer.clear()
        koreanRenderedText = ""
    }

    private fun appendJapaneseHostRomaji(input: String, ic: InputConnection): String? {
        if (lang != Lang.JA || symbols || !isJapaneseRomajiKey(input)) return null
        if (!ic.getSelectedText(0).isNullOrEmpty() ||
            (japaneseRenderedText.isNotEmpty() && ic.getTextBeforeCursor(japaneseRenderedText.length, 0)?.toString() != japaneseRenderedText)
        ) resetJapaneseComposition()
        val previous = japaneseRenderedText
        val next = japaneseRomajiComposer.append(input)
        ic.beginBatchEdit()
        val success = try {
            val removed = previous.isEmpty() || ic.deleteSurroundingText(previous.length, 0)
            removed && ic.commitText(next, 1)
        } finally {
            ic.endBatchEdit()
        }
        if (!success) {
            if (previous.isNotEmpty()) ic.commitText(previous, 1)
            japaneseRomajiComposer.backspace()
            return null
        }
        japaneseRenderedText = next
        suggestionSuppression.resetManualProgress()
        suggestionSuppression.noteManualInput(next)
        return next
    }

    private fun backspaceJapaneseHostRomaji(ic: InputConnection): Boolean {
        if (japaneseRenderedText.isEmpty()) return false
        if (!ic.getSelectedText(0).isNullOrEmpty() ||
            ic.getTextBeforeCursor(japaneseRenderedText.length, 0)?.toString() != japaneseRenderedText
        ) {
            resetJapaneseComposition()
            return false
        }
        val previous = japaneseRenderedText
        val next = japaneseRomajiComposer.backspace()
        ic.beginBatchEdit()
        val success = try {
            ic.deleteSurroundingText(previous.length, 0) && (next.isEmpty() || ic.commitText(next, 1))
        } finally {
            ic.endBatchEdit()
        }
        if (!success) {
            resetJapaneseComposition()
            return false
        }
        japaneseRenderedText = next
        suggestionSuppression.resetManualProgress()
        if (next.isNotEmpty()) suggestionSuppression.noteManualInput(next)
        return true
    }

    private fun finishJapaneseHostComposition(ic: InputConnection?) {
        if (japaneseRenderedText.isEmpty()) {
            resetJapaneseComposition()
            return
        }
        if (lang != Lang.JA || ic == null || !ic.getSelectedText(0).isNullOrEmpty() ||
            ic.getTextBeforeCursor(japaneseRenderedText.length, 0)?.toString() != japaneseRenderedText
        ) {
            resetJapaneseComposition()
            return
        }
        val previous = japaneseRenderedText
        val finalized = japaneseRomajiComposer.finish()
        if (finalized != previous) {
            ic.beginBatchEdit()
            try {
                replaceJapaneseCompositionText(
                    previous = previous,
                    finalized = finalized,
                    deletePrevious = { ic.deleteSurroundingText(previous.length, 0) },
                    commitText = { value -> ic.commitText(value, 1) },
                )
            } finally {
                ic.endBatchEdit()
            }
        }
        resetJapaneseComposition()
    }

    private fun replacePreviousJapaneseKanaWithVoiceMark(mark: String, ic: InputConnection): String? {
        if (lang != Lang.JA || !ic.getSelectedText(0).isNullOrEmpty()) return null
        val previous = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
        val replacement = JapaneseKanaVariantPolicy.applyMark(previous, mark) ?: return null
        ic.beginBatchEdit()
        val success = try {
            replaceJapaneseCompositionText(
                previous = previous,
                finalized = replacement,
                deletePrevious = { ic.deleteSurroundingText(previous.length, 0) },
                commitText = { value -> ic.commitText(value, 1) },
            )
        } finally {
            ic.endBatchEdit()
        }
        return replacement.takeIf { success }
    }

    private fun resetJapaneseComposition() {
        japaneseRomajiComposer.clear()
        japaneseRenderedText = ""
    }

    private fun isJapaneseRomajiKey(input: String): Boolean =
        input.length == 1 && (input[0] in 'a'..'z' || input[0] in 'A'..'Z' || input[0] == '\'')

    private fun appendKoreanTranslationJamo(input: String, shifted: Boolean): Boolean {
        if (lang != Lang.KO || symbols || !KoreanHangulComposer.isInputJamo(input)) return false
        var start = minOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
        var end = maxOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
        if (translationKoreanRenderedText.isNotEmpty()) {
            val expectedStart = start - translationKoreanRenderedText.length
            val matches = start == end && expectedStart >= 0 &&
                translationDraft.substring(expectedStart, start) == translationKoreanRenderedText
            if (!matches) resetKoreanTranslationComposition()
            else start = expectedStart
        }
        val jamo = if (shifted) KoreanHangulComposer.shiftedKey(input) ?: input else input
        val next = translationKoreanHangulComposer.append(jamo)
        translationDraft = translationDraft.substring(0, start) + next + translationDraft.substring(end)
        translationSelectionStart = start + next.length
        translationSelectionEnd = translationSelectionStart
        translationKoreanRenderedText = next
        suggestionSuppression.resetManualProgress()
        suggestionSuppression.noteManualInput(next)
        translationDraftChanged()
        return true
    }

    private fun backspaceKoreanTranslationJamo(): Boolean {
        if (translationKoreanRenderedText.isEmpty()) return false
        val start = minOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
        val end = maxOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
        val expectedStart = start - translationKoreanRenderedText.length
        if (start != end || expectedStart < 0 ||
            translationDraft.substring(expectedStart, start) != translationKoreanRenderedText
        ) {
            resetKoreanTranslationComposition()
            return false
        }
        val next = translationKoreanHangulComposer.backspace()
        translationDraft = translationDraft.substring(0, expectedStart) + next + translationDraft.substring(end)
        translationSelectionStart = expectedStart + next.length
        translationSelectionEnd = translationSelectionStart
        translationKoreanRenderedText = next
        suggestionSuppression.resetManualProgress()
        if (next.isNotEmpty()) suggestionSuppression.noteManualInput(next)
        translationDraftChanged()
        return true
    }

    private fun resetKoreanTranslationComposition() {
        translationKoreanHangulComposer.clear()
        translationKoreanRenderedText = ""
    }

    private fun appendJapaneseTranslationRomaji(input: String): Boolean {
        if (lang != Lang.JA || symbols || !isJapaneseRomajiKey(input)) return false
        var start = minOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
        var end = maxOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
        if (translationJapaneseRenderedText.isNotEmpty()) {
            val expectedStart = start - translationJapaneseRenderedText.length
            val matches = start == end && expectedStart >= 0 &&
                translationDraft.substring(expectedStart, start) == translationJapaneseRenderedText
            if (!matches) resetJapaneseTranslationComposition()
            else {
                start = expectedStart
                end = translationSelectionStart.coerceIn(0, translationDraft.length)
            }
        }
        val next = translationJapaneseRomajiComposer.append(input)
        translationDraft = translationDraft.substring(0, start) + next + translationDraft.substring(end)
        translationSelectionStart = start + next.length
        translationSelectionEnd = translationSelectionStart
        translationJapaneseRenderedText = next
        suggestionSuppression.resetManualProgress()
        suggestionSuppression.noteManualInput(next)
        translationDraftChanged()
        return true
    }

    private fun backspaceJapaneseTranslationRomaji(): Boolean {
        if (translationJapaneseRenderedText.isEmpty()) return false
        val start = minOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
        val end = maxOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
        val expectedStart = start - translationJapaneseRenderedText.length
        if (start != end || expectedStart < 0 ||
            translationDraft.substring(expectedStart, start) != translationJapaneseRenderedText
        ) {
            resetJapaneseTranslationComposition()
            return false
        }
        val next = translationJapaneseRomajiComposer.backspace()
        translationDraft = translationDraft.substring(0, expectedStart) + next + translationDraft.substring(end)
        translationSelectionStart = expectedStart + next.length
        translationSelectionEnd = translationSelectionStart
        translationJapaneseRenderedText = next
        suggestionSuppression.resetManualProgress()
        if (next.isNotEmpty()) suggestionSuppression.noteManualInput(next)
        translationDraftChanged()
        return true
    }

    private fun finishJapaneseTranslationComposition() {
        if (translationJapaneseRenderedText.isEmpty()) {
            resetJapaneseTranslationComposition()
            return
        }
        val start = minOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
        val end = maxOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
        val expectedStart = start - translationJapaneseRenderedText.length
        if (lang != Lang.JA || start != end || expectedStart < 0 ||
            translationDraft.substring(expectedStart, start) != translationJapaneseRenderedText
        ) {
            resetJapaneseTranslationComposition()
            return
        }
        val finalized = translationJapaneseRomajiComposer.finish()
        if (finalized != translationJapaneseRenderedText) {
            translationDraft = translationDraft.substring(0, expectedStart) + finalized + translationDraft.substring(end)
            translationSelectionStart = expectedStart + finalized.length
            translationSelectionEnd = translationSelectionStart
            translationDraftChanged()
        }
        resetJapaneseTranslationComposition()
    }

    private fun resetJapaneseTranslationComposition() {
        translationJapaneseRomajiComposer.clear()
        translationJapaneseRenderedText = ""
    }

    // Transient attempt state is UI-thread owned and must not wait on the sync snapshot lock.
    override fun onSuggestionsDisplayed(candidates: List<String>) {
        if (!clipboardSearchActive) suggestionAttemptSuppression.recordDisplayed(candidates, lang)
    }

    override fun pinyinToneVariantsFor(base: String): List<String> {
        val beforeCursor = currentPinyinToneInputBeforeCursor() ?: return emptyList()
        return pinyinToneVariantsForInput(base, beforeCursor)
    }

    override fun pinyinToneVariantsForCurrentInput(): List<String> {
        val beforeCursor = currentPinyinToneInputBeforeCursor() ?: return emptyList()
        return pinyinToneVariantsAtCursor(beforeCursor)
    }

    private fun currentPinyinToneInputBeforeCursor(): String? {
        if (lang != Lang.ZH || isSensitiveInput()) return null
        return when {
            root?.clipboardSearchInputFocused == true -> root?.clipboardSearchTextBeforeCursor()
            googleSearchUiActive -> root?.googleSearchTextBeforeCursor()
            activePanel == "translate" && root?.translationInputFocused == true -> {
                if (translationSelectionStart != translationSelectionEnd) null
                else translationDraft.substring(0, translationSelectionStart.coerceIn(0, translationDraft.length))
            }
            activePanel == "ai" -> null
            else -> {
                val ic = currentInputConnection ?: return null
                if (!ic.getSelectedText(0).isNullOrEmpty()) return null
                ic.getTextBeforeCursor(128, 0)?.toString()
            }
        }
    }

    /** نص مكان الإدخال: قبل المؤشر والمحدد وبعده، أو null إن تعذّر. */
    private fun hostTextParts(input: InputConnection): Triple<String, String, String>? {
        val before = runCatching { input.getTextBeforeCursor(Int.MAX_VALUE, 0)?.toString() }.getOrNull()
        val selected = runCatching { input.getSelectedText(0)?.toString().orEmpty() }.getOrNull()
        val after = runCatching { input.getTextAfterCursor(Int.MAX_VALUE, 0)?.toString() }.getOrNull()
        return if (before != null && selected != null && after != null) Triple(before, selected, after) else null
    }

    /** استبدال المحدد إن وجد وإلا النص كله بناتج تحويله. */
    private fun replaceHostText(transform: (String) -> String): Boolean {
        val input = currentInputConnection ?: return false
        val (before, selected, after) = hostTextParts(input) ?: return false
        val source = if (selected.isNotEmpty()) selected else before + after
        if (source.isEmpty()) return false
        val result = transform(source)
        if (result == source) return false
        input.beginBatchEdit()
        try {
            if (selected.isEmpty()) input.performContextMenuAction(android.R.id.selectAll)
            return input.commitText(result, 1)
        } finally {
            input.endBatchEdit()
        }
    }

    /**
     * الرقم 9: ترجمة ما في مكان الإدخال إلى اللغة المختارة من القائمة
     * المنسدلة، بنفس API زر الترجمة الموجود أصلاً، ثم استبدال النص بها.
     */
    private fun translateHostTextTo(languageCode: String) {
        val input = currentInputConnection ?: return
        if (isSensitiveInput()) return
        val (before, selected, after) = hostTextParts(input) ?: return
        val source = if (selected.isNotEmpty()) selected else before + after
        if (source.isBlank()) return
        // نفس حفظ لغة الهدف في زر الترجمة.
        targetLanguage = languageCode
        synchronized(YamanSync.identityLock) {
            recentTargetLanguages = TranslationLanguages.recordRecent(recentTargetLanguages, languageCode)
            localPrefs.edit()
                .putString("translate_target", languageCode)
                .putString("recent_translate_targets", recentTargetLanguages.joinToString(","))
                .apply()
        }
        notifySyncDataChanged("translate_target")
        notifySyncDataChanged("recent_translate_targets")
        translationDraft = source
        translationSelectionStart = source.length
        translationSelectionEnd = source.length
        numberTranslationReplaceAll = selected.isEmpty()
        numberTranslationPending = true
        Toast.makeText(
            this,
            if (uiLanguage == "ar") "جارٍ الترجمة…" else "Translating…",
            Toast.LENGTH_SHORT,
        ).show()
        submitTranslation(showOfflineToast = true, finishAfterTranslation = false)
        if (!hasInternetConnection()) numberTranslationPending = false
    }

    private fun replaceHostTextWithTranslation(translated: String): Boolean {
        translationDraft = ""
        translationSelectionStart = 0
        translationSelectionEnd = 0
        translationStatus = ""
        val input = currentInputConnection ?: return false
        input.beginBatchEdit()
        try {
            if (numberTranslationReplaceAll) {
                input.performContextMenuAction(android.R.id.selectAll)
            }
            return input.commitText(translated, 1)
        } finally {
            input.endBatchEdit()
        }
    }

    /**
     * فتح لوحة بحث زر البحث نفسه (Google) داخل اللوحة، بنفس مساره
     * ومحركه. إن أُعطي استعلام وُضع فيها وأُرسل بحثه مباشرة، وإن
     * كان فارغاً فُتحت فارغة كما يفعل زر البحث نفسه.
     */
    private fun openGoogleSearch(query: String = "", assistant: SmartAssistant? = null) {
        searchAssistant = assistant
        if (activePanel == "ai") cancelAiRequest()
        if (activePanel == "translate") cancelTranslation()
        clipboardReturnPanel = null
        activePanel = "google"
        // حد البحث: لا اقتراح إيموجي في شريط البحث، كلمات فقط،
        // فلا يظل الإيموجي معلّقاً بالأزرار أثناء كتابة الحروف.
        googleSearchSuggestions = EmojiSuggestionBounds.withoutEmoji(
            GoogleSearchSuggestionsPolicy.snapshot(currentSuggestions(prefs.copy(sevenSuggestions = true))),
        )
        googleSearchHostIdentity = activeEditorIdentity
        GoogleSearchSession.begin()
        refresh()
        if (query.isNotBlank()) {
            root?.setGoogleSearchQuery(query)
            root?.submitGoogleSearch()
        }
    }

    /**
     * الرقم 8: البحث عما في مكان الإدخال، المحدد إن وجد وإلا النص
     * كله، في بحث زر البحث نفسه. الفارغ يفتح البحث فارغاً، ونص
     * الحقول الحساسة لا يُبحث عنه.
     */
    private fun searchHostText(input: InputConnection) {
        if (isSensitiveInput()) return
        val (before, selected, after) = hostTextParts(input) ?: return
        val query = (if (selected.isNotEmpty()) selected else before + after).trim()
        openGoogleSearch(query)
    }

    /** وظائف الأرقام بالنقر المطوّل ثلث ثانية؛ 1 و5 و9 قوائم في KeyboardView. */
    private fun performNumberLongPress(digit: Int) {
        val input = currentInputConnection ?: return
        when (NumberKeyFunctions.functionFor(digit)) {
            NumberKeyFunctions.Function.COPY_ALL -> {
                val (before, selected, after) = hostTextParts(input) ?: return
                val text = before + selected + after
                if (text.isNotEmpty() && !isSensitiveInput()) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("YamanKeyboard", text))
                    savePrimaryClip()
                }
            }
            NumberKeyFunctions.Function.CUT -> {
                val selected = runCatching { input.getSelectedText(0)?.toString().orEmpty() }
                    .getOrDefault("")
                if (selected.isNotEmpty() && !isSensitiveInput()) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("YamanKeyboard", selected))
                    savePrimaryClip()
                    val context = currentDeletedTextUndoContext()
                    if (input.commitText("", 1) && context != null) {
                        singleShotDeleteUndo.recordDeleted(
                            selected, context, SystemClock.uptimeMillis(),
                        )
                    }
                }
            }
            NumberKeyFunctions.Function.SELECT_ALL ->
                input.performContextMenuAction(android.R.id.selectAll)
            NumberKeyFunctions.Function.PASTE_LATEST -> {
                if (isSensitiveInput()) return
                savePrimaryClip()
                val text = clips.lastOrNull()?.text ?: return
                val before = runCatching {
                    input.getTextBeforeCursor(120, 0)?.toString().orEmpty()
                }.getOrDefault("")
                if (input.commitText(text, 1)) learnPastedText(text, before)
            }
            NumberKeyFunctions.Function.UNDO_DELETE -> {
                val context = currentDeletedTextUndoContext() ?: return
                val text = singleShotDeleteUndo.undoOnce(context) ?: return
                if (input.commitText(text, 1)) {
                    // لا يرجع مرة ثانية من سجل التراجع التدريجي أيضاً.
                    clearDeletedTextUndoHistory()
                    refresh()
                }
            }
            NumberKeyFunctions.Function.SEARCH -> searchHostText(input)
            NumberKeyFunctions.Function.TOGGLE_DIGIT_ROW -> {
                // الصفر: تبديل صف الأرقام نفسه على اللوحة بين العربية
                // ٠١٢٣٤ والإنجليزية 01234 ذهاباً وإياباً، وحفظ الاختيار.
                // لا يغيّر نص مكان الإدخال أبداً.
                KeyboardPreferences.set(
                    this, "arabic_digit_row", (!prefs.arabicDigitRow).toString(),
                )
                cachedPrefs = null
                refresh()
            }
            else -> Unit
        }
    }

    private fun performConfiguredLongPress(targetId: String) {
        val target = LongPressKeyTarget.fromId(targetId) ?: return
        val preferences = KeyboardPreferences.read(this)
        if (KeyboardPreferences.undoDeletedTextOnLongPress(target, preferences)) {
            restoreDeletedTextProgressively()
            return
        }
        when (KeyboardPreferences.longPressAction(target, preferences)) {
            KeyLongPressAction.NONE -> Unit
            KeyLongPressAction.DELETE_BEFORE_CURSOR -> deleteBeforeCursor()
            KeyLongPressAction.CLEAR_INPUT -> clearActiveInput()
            KeyLongPressAction.INSERT_BLANK_LINES -> if (target == LongPressKeyTarget.ENTER) {
                insertConfiguredBlankLines(preferences.enterBlankLineCount)
            }
            KeyLongPressAction.SPEECH_TO_TEXT -> if (target == LongPressKeyTarget.SPACE) startSpaceSpeechToText()
            KeyLongPressAction.PROGRESSIVE_DELETE -> Unit // KeyboardView repeats Backspace at this key's saved rate.
            KeyLongPressAction.OPEN_LANGUAGE_POPUP -> Unit // KeyboardView owns the enabled-language popup.
            KeyLongPressAction.UNDO_DELETED_TEXT -> restoreDeletedTextProgressively()
        }
    }

    private fun selectKeyboardLanguageFromPopup(languageId: String) {
        if (languageId !in prefs.enabledKeyboardLanguages) return
        val selectedLanguage = Lang.values().firstOrNull { it.id == languageId } ?: return
        if (selectedLanguage == lang && temporaryReturnLanguageId == null) return
        // اختيار لغة مفعّلة يلغي المؤقتة إن كانت تعمل.
        temporaryReturnLanguageId = null
        switchKeyboardLanguage(selectedLanguage)
    }

    /**
     * لغة مؤقتة من قائمة زر اللغة المطوّلة: من لغات الإعدادات غير
     * المفعّلة، تُكتب بها طبيعياً دون تفعيلها في الإعدادات، وزر
     * اللغة يظل متشبع اللون حتى النقر عليه فيغلقها.
     */
    private fun selectTemporaryLanguage(languageId: String) {
        if (languageId !in prefs.availableKeyboardLanguages) return
        if (languageId in prefs.enabledKeyboardLanguages) return
        val selectedLanguage = Lang.values().firstOrNull { it.id == languageId } ?: return
        if (selectedLanguage == lang) return
        // تبديل مؤقتة بأخرى يبقي لغة العودة العادية الأولى.
        if (temporaryReturnLanguageId == null) temporaryReturnLanguageId = lang.id
        switchKeyboardLanguage(selectedLanguage)
        // اقتراحاتها تُحمَّل في الخلفية مرة واحدة، بلا ثقل على الكتابة.
        loadSuggestionEngineInBackground(listOf(selectedLanguage.id))
    }

    /** النقر على زر اللغة المتشبع: إغلاق المؤقتة والعودة إلى العادية. */
    private fun closeTemporaryLanguage() {
        val returnId = temporaryReturnLanguageId ?: return
        temporaryReturnLanguageId = null
        val returnLanguage = Lang.values().firstOrNull {
            it.id == returnId && it.id in prefs.enabledKeyboardLanguages
        } ?: Lang.fromId(prefs.defaultLanguage)
        switchKeyboardLanguage(returnLanguage)
    }

    private fun switchKeyboardLanguage(selectedLanguage: Lang) {
        clearDeletedTextUndoHistory()
        suggestionAttemptSuppression.resetAttempt()
        when {
            root?.translationKeyInputFocused == true -> finishJapaneseTranslationComposition()
            activePanel == "translate" && root?.translationInputFocused == true -> finishJapaneseTranslationComposition()
            googleSearchUiActive || activePanel == "ai" -> Unit
            else -> finishJapaneseHostComposition(currentInputConnection)
        }
        resetJapaneseComposition()
        resetJapaneseTranslationComposition()
        resetKoreanComposition()
        resetKoreanTranslationComposition()
        if (lang == Lang.ZH) chinesePinyinLearning.discardPendingSentence()
        pendingChinesePinyinSelection = null
        pendingChineseContext = null
        lang = selectedLanguage
        japanesePage = 0
        // السحب على المسافة في قسم الرموز ينقل إلى رموز اللغة الأخرى،
        // فلا نخرج من قسم الرموز عند تبديل اللغة.
        shift = ShiftState.OFF
        autoCap()
        refresh()
    }
    private fun currentDeletedTextUndoContext(): String? {
        if (isSensitiveInput() || root?.voiceApiKeyInputFocused == true || root?.aiApiKeyInputFocused == true ||
            root?.translationKeyInputFocused == true
        ) return null
        val editor = activeEditorIdentity.orEmpty()
        return when {
            googleSearchUiActive -> "google:$editor"
            activePanel == "ai" -> if (root?.aiPromptInputFocused == true) "ai:$editor" else null
            activePanel == "translate" -> if (root?.translationInputFocused == true) "translate:$editor" else null
            activePanel != null && activePanel != "clip" -> null
            activePanel == "clip" -> null
            currentInputConnection != null -> "host:$editor"
            else -> null
        }
    }

    private fun captureDeletedTextCursorSnapshot(context: String): DeletedTextCursorSnapshot? {
        val text = when {
            context.startsWith("google:") -> root?.googleSearchUndoCursorText()
            context.startsWith("ai:") -> root?.aiPromptUndoCursorText()
            context.startsWith("translate:") -> {
                if (translationSelectionStart != translationSelectionEnd) null
                else {
                    val cursor = translationSelectionStart.coerceIn(0, translationDraft.length)
                    translationDraft.substring(0, cursor) to translationDraft.substring(cursor)
                }
            }
            context.startsWith("host:") -> {
                val input = currentInputConnection ?: return null
                val selected = runCatching { input.getSelectedText(0)?.toString().orEmpty() }.getOrNull() ?: return null
                if (selected.isNotEmpty()) return null
                val before = runCatching { input.getTextBeforeCursor(128, 0)?.toString() }.getOrNull() ?: return null
                val after = runCatching { input.getTextAfterCursor(128, 0)?.toString() }.getOrNull() ?: return null
                before to after
            }
            else -> null
        } ?: return null
        return DeletedTextCursorSnapshot(context, text.first, text.second)
    }

    private fun recordDeletedTextForUndo(
        deletedText: String?,
        context: String?,
        beforeSnapshot: DeletedTextCursorSnapshot?,
        capturedAfterSnapshot: DeletedTextCursorSnapshot? = null,
        hasCapturedAfterSnapshot: Boolean = false,
    ) {
        if (deletedText.isNullOrEmpty() || context == null) return
        // لقطة ما بعد الحذف إن التقطها النداء نفسه لا تُقرأ ثانية:
        // كانت ثلاث قراءات IPC زائدة عند كل حذف.
        val afterSnapshot = if (hasCapturedAfterSnapshot) capturedAfterSnapshot
            else captureDeletedTextCursorSnapshot(context)
        if (afterSnapshot == null || (beforeSnapshot != null && beforeSnapshot.context != context)) {
            clearDeletedTextUndoHistory()
            return
        }
        if (deletedTextUndoAnchor != beforeSnapshot) deletedTextUndoHistory.clear()
        deletedTextUndoHistory.recordDeletedText(deletedText, SystemClock.uptimeMillis())
        singleShotDeleteUndo.recordDeleted(deletedText, context, SystemClock.uptimeMillis())
        deletedTextUndoAnchor = afterSnapshot
    }

    private fun restoreDeletedTextProgressively() {
        val context = currentDeletedTextUndoContext()
        val expectedSnapshot = deletedTextUndoAnchor
        if (context == null || expectedSnapshot == null || expectedSnapshot.context != context ||
            captureDeletedTextCursorSnapshot(context) != expectedSnapshot
        ) {
            clearDeletedTextUndoHistory()
            return
        }
        val now = SystemClock.uptimeMillis()
        val text = deletedTextUndoHistory.peekNext(now) ?: run {
            clearDeletedTextUndoHistory()
            return
        }
        val inserted = when {
            context.startsWith("google:") -> root?.let { it.appendGoogleSearchText(text); true } == true
            context.startsWith("ai:") -> root?.let { it.appendAiPromptText(text); true } == true
            context.startsWith("translate:") -> {
                replaceTranslationSelection(text)
                true
            }
            context.startsWith("host:") -> currentInputConnection?.commitText(text, 1) == true
            else -> false
        }
        if (!inserted || deletedTextUndoHistory.consumeNext(now) == null) {
            clearDeletedTextUndoHistory()
            return
        }
        deletedTextUndoAnchor = captureDeletedTextCursorSnapshot(context)
        if (deletedTextUndoAnchor == null) clearDeletedTextUndoHistory()
        refresh()
    }

    private fun clearDeletedTextUndoHistory() {
        deletedTextUndoHistory.clear()
        deletedTextUndoAnchor = null
    }

    private fun deletedTextBeforeHostBackspace(input: android.view.inputmethod.InputConnection): String? {
        val selected = runCatching { input.getSelectedText(0)?.toString() }.getOrNull()
        if (!selected.isNullOrEmpty()) return selected
        val before = runCatching { input.getTextBeforeCursor(64, 0)?.toString() }.getOrNull().orEmpty()
        if (before.isEmpty()) return null
        val codePoint = Character.codePointBefore(before, before.length)
        return String(Character.toChars(codePoint))
    }

    private fun deleteBeforeCursor() {
        if (acceptedArabicPhrasePrefixes.isNotEmpty()) clearAcceptedDialectSuggestions()
        suggestionToolbarDismissed = false
        recordManualSuggestionKey(KeyAction.Backspace)
        val undoContext = currentDeletedTextUndoContext()
        if (undoContext == null) clearDeletedTextUndoHistory()
        val undoBefore = undoContext?.let { captureDeletedTextCursorSnapshot(it) }
        var panelDeletedText: String? = null
        val panelHandled = root?.deleteFocusedInputBeforeCursor { deleted ->
            if (undoContext != null) panelDeletedText = deleted
        } == true
        if (!panelHandled) {
            val input = currentInputConnection ?: return
            val textBeforeCursor = runCatching { input.getTextBeforeCursor(Int.MAX_VALUE, 0) }.getOrNull() ?: return
            if (textBeforeCursor.isNotEmpty()) {
                input.beginBatchEdit()
                try {
                    unsentDraft = null
                    input.deleteSurroundingText(textBeforeCursor.length, 0)
                } finally {
                    input.endBatchEdit()
                }
            }
            recordDeletedTextForUndo(textBeforeCursor.toString(), undoContext, undoBefore)
        } else {
            recordDeletedTextForUndo(panelDeletedText, undoContext, undoBefore)
        }
        refresh()
    }

    private fun insertConfiguredBlankLines(count: Int) {
        if (root?.voiceApiKeyInputFocused == true || root?.aiApiKeyInputFocused == true ||
            root?.translationKeyInputFocused == true || !canInsertConfiguredBlankLines()
        ) return
        val blankLines = KeyLongPressSettings.blankLineInsertion(count)
        suggestionToolbarDismissed = false
        if (googleSearchUiActive && (activePanel == "google" || (activePanel == "clip" && clipboardReturnPanel == "google"))) {
            root?.appendGoogleSearchText(blankLines)
            refresh()
            return
        }
        if (activePanel == "ai" || (activePanel == "clip" && clipboardReturnPanel == "ai")) {
            if (activePanel == "clip") {
                activePanel = "ai"
                clipboardReturnPanel = null
            }
            root?.appendAiPromptText(blankLines)
            refresh()
            return
        }
        if (activePanel == "translate" || (activePanel == "clip" && clipboardReturnPanel == "translate")) {
            if (activePanel == "clip") {
                activePanel = "translate"
                clipboardReturnPanel = null
            }
            replaceTranslationSelection(blankLines)
            refresh()
            return
        }
        if (acceptedArabicPhrasePrefixes.isNotEmpty()) clearAcceptedDialectSuggestions()
        val input = currentInputConnection ?: return
        finishJapaneseHostComposition(input)
        resetJapaneseComposition()
        learnCompletedWord()
        recordManualSuggestionKey(KeyAction.Enter, "\n")
        resetKoreanComposition()
        input.commitText(blankLines, 1)
        pendingChinesePinyinSelection = null
        pendingChineseContext = null
        clipboardSuggestionState.onSent()
        autoCap()
        refresh()
    }
    private fun canInsertConfiguredBlankLines(): Boolean = when {
        googleSearchUiActive || activePanel == "translate" -> false
        activePanel == "clip" -> clipboardReturnPanel == "ai"
        activePanel == null || activePanel == "ai" -> true
        else -> false
    }

    private fun clearActiveInput() {
        val undoContext = currentDeletedTextUndoContext()
        val undoBefore = undoContext?.let { captureDeletedTextCursorSnapshot(it) }
        if (undoContext == null) clearDeletedTextUndoHistory()
        if (activePanel == "translate") {
            val deletedDraft = translationDraft
            cancelTranslation()
            translationDraft = ""
            translationSelectionStart = 0
            translationSelectionEnd = 0
            translationStatus = ""
            lastTranslationOutput = ""
            recordDeletedTextForUndo(deletedDraft, undoContext, undoBefore)
            refresh()
            return
        }
        val panelTextForUndo = when {
            undoContext?.startsWith("google:") == true -> root?.googleSearchDraftForUndo()
            undoContext?.startsWith("ai:") == true -> root?.aiPromptDraftForUndo()
            else -> null
        }
        if (root?.clearFocusedInput() == true) {
            recordDeletedTextForUndo(panelTextForUndo, undoContext, undoBefore)
            refresh()
            return
        }
        val input = currentInputConnection ?: run {
            clearDeletedTextUndoHistory()
            return
        }
        val hostTextForUndo = if (undoContext?.startsWith("host:") == true) {
            val before = runCatching { input.getTextBeforeCursor(Int.MAX_VALUE, 0)?.toString() }.getOrNull()
            val selected = runCatching { input.getSelectedText(0)?.toString().orEmpty() }.getOrNull()
            val after = runCatching { input.getTextAfterCursor(Int.MAX_VALUE, 0)?.toString() }.getOrNull()
            if (before != null && selected != null && after != null) before + selected + after else null
        } else null
        input.beginBatchEdit()
        try {
            input.performContextMenuAction(android.R.id.selectAll)
            input.commitText("", 1)
        } finally {
            input.endBatchEdit()
        }
        recordDeletedTextForUndo(hostTextForUndo, undoContext, undoBefore)
        suggestionAttemptSuppression.resetAttempt()
        suggestionSuppression.resetManualProgress()
        refresh()
    }

    // Only the persistent suppression write below enters identityLock; per-key progress stays local.
    private fun recordManualSuggestionKey(action: KeyAction, insertedText: String? = null) {
        val temporaryText = when (action) {
            is KeyAction.Text -> insertedText ?: action.text
            KeyAction.Space -> insertedText ?: " "
            KeyAction.Enter -> insertedText ?: "\n"
            else -> null
        }
        if (temporaryText != null) suggestionAttemptSuppression.noteManualInput(temporaryText, lang)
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

    private fun persistSuggestionSuppression() {
        val hidden = synchronized(YamanSync.identityLock) {
            suggestionSuppression.hiddenCandidates()
        }
        localPrefs.edit()
            .putStringSet("suppressed_suggestions", hidden)
            .apply()
        notifySyncDataChanged("suppressed_suggestions")
    }

    private fun closeGoogleSearch(refreshUi: Boolean = true) {
        if (dictationActive && dictationTarget == TARGET_SEARCH) stopDictation(refreshUi = false)
        GoogleSearchSession.end()
        clipboardReturnPanel = null
        googleSearchHostIdentity = null
        searchAssistant = null
        if (activePanel == "google") activePanel = null
        googleSearchSuggestions = emptyList()
        if (refreshUi) refresh() else {
            root?.setGoogleSearchMode(false)
            root?.setPanel(activePanel)
        }
    }

    private fun insertSelectedSearchTextIntoHost(text: String) {
        if (text.isEmpty()) return
        val input = currentInputConnection
        val sameHostEditor = googleSearchHostIdentity != null && googleSearchHostIdentity == activeEditorIdentity
        if (!GoogleSearchSession.active || activePanel != "google" || !sameHostEditor || input == null || isSensitiveInput()) {
            Toast.makeText(
                this,
                if (uiLanguage == "ar") "تعذّر الإدراج في حقل الكتابة الحالي." else "The current host field is unavailable for insertion.",
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        finishJapaneseHostComposition(input)
        resetKoreanComposition()
        val inserted = runCatching { input.commitText(text, 1) }.getOrDefault(false)
        if (inserted) {
            resetJapaneseComposition()
            resetKoreanComposition()
        } else {
            Toast.makeText(
                this,
                if (uiLanguage == "ar") "تعذّر إدراج النص المحدد." else "Could not insert the selected text.",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun startAiRequest(prompt: String, style: AiAnswerStyle, targetWordCount: Int?) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank()) {
            aiAnswerStatus = if (uiLanguage == "ar") "اكتب طلبًا أولًا." else "Enter a request first."
            return
        }
        learnAiPromptDraft(cleanPrompt, includeFinalWord = true)
        val provider = selectedAiProvider()
        cancelAiRequest()
        val key = runCatching { aiKeyStore(provider).selectedKey() }.getOrNull()
        if (key.isNullOrBlank()) {
            aiAnswerText = ""
            aiSearchEntryPointHtml = ""
            aiAnswerStatus = if (uiLanguage == "ar") {
                "أضف مفتاح ${if (provider == AiAnswerProvider.GROQ) "Groq" else "Gemini"} واختره من إعدادات الذكاء الاصطناعي أولًا."
            } else {
                "Add and select a ${if (provider == AiAnswerProvider.GROQ) "Groq" else "Gemini"} key in AI Settings first."
            }
            return
        }
        if (provider == AiAnswerProvider.GEMINI_SEARCH && !aiGroundingUsageStore.reservePrompt()) {
            aiAnswerText = ""
            aiSearchEntryPointHtml = ""
            aiAnswerStatus = groundingLimitMessage()
            return
        }
        aiLastPrompt = cleanPrompt
        aiAnswerText = ""
        aiSearchEntryPointHtml = ""
        aiAnswerStatus = if (uiLanguage == "ar") "جارٍ إنشاء الإجابة…" else "Generating answer…"
        aiRequestInFlight = true
        aiAnswerStyle = style
        aiTargetWordCount = targetWordCount?.takeIf { it in AI_WORD_LIMITS }
        val generation = ++aiRequestGeneration
        refresh()
        val onResult: (String?, String?, String, Int) -> Unit = { answer, error, entryPoint, searchQueryCount ->
            if (error == "quota_exhausted" && provider == AiAnswerProvider.GEMINI_SEARCH) {
                aiGroundingUsageStore.markProviderQuotaReached()
            }
            if (provider == AiAnswerProvider.GEMINI_SEARCH && searchQueryCount > 0) {
                aiGroundingUsageStore.recordSearchQueries(searchQueryCount)
            }
            mainHandler.post {
                if (imeDestroyed || generation != aiRequestGeneration || activePanel != "ai") return@post
                if (answer != null) {
                    aiAnswerText = answer
                    aiSearchEntryPointHtml = entryPoint
                    aiAnswerStatus = if (provider == AiAnswerProvider.GEMINI_SEARCH && searchQueryCount > 0) {
                        val totalQueries = aiGroundingUsageStore.usage().second
                        if (uiLanguage == "ar") "بحث Google: $searchQueryCount استعلامات في هذا الرد، $totalQueries اليوم." else "Google Search: $searchQueryCount queries in this answer, $totalQueries today."
                    } else ""
                } else {
                    aiAnswerText = ""
                    aiSearchEntryPointHtml = ""
                    aiAnswerStatus = aiErrorText(error ?: "request_failed", provider)
                }
                aiRequestInFlight = false
                refresh()
            }
        }
        when (provider) {
            AiAnswerProvider.GEMINI -> ensureGeminiAiClient().answer(key, cleanPrompt, style, aiTargetWordCount) { answer, error ->
                onResult(answer, error, "", 0)
            }
            AiAnswerProvider.GROQ -> ensureGroqAiClient().answer(key, cleanPrompt, style, aiTargetWordCount) { answer, error ->
                onResult(answer, error, "", 0)
            }
            AiAnswerProvider.GEMINI_SEARCH -> ensureGroundedGeminiAiClient().answer(key, cleanPrompt, style, aiTargetWordCount) { answer, error ->
                onResult(answer?.text, error, answer?.searchEntryPointHtml.orEmpty(), answer?.searchQueryCount ?: 0)
            }
        }
    }

    private fun cancelAiRequest() {
        aiRequestGeneration++
        geminiAiClient?.cancel()
        groundedGeminiAiClient?.cancel()
        groqAiClient?.cancel()
        aiRequestInFlight = false
        if (aiAnswerStatus == (if (uiLanguage == "ar") "جارٍ إنشاء الإجابة…" else "Generating answer…")) {
            aiAnswerStatus = ""
        }
    }

    private fun ensureGeminiAiClient(): GeminiAiClient =
        geminiAiClient ?: GeminiAiClient().also { geminiAiClient = it }

    private fun ensureGroundedGeminiAiClient(): GeminiGroundedAiClient =
        groundedGeminiAiClient ?: GeminiGroundedAiClient().also { groundedGeminiAiClient = it }

    private fun ensureGroqAiClient(): GroqAiClient = groqAiClient ?: GroqAiClient().also { groqAiClient = it }

    private fun groundingLimitMessage(): String = if (uiLanguage == "ar") {
        "اكتملت حصة البحث المجاني لهذا التطبيق اليوم (500 طلب مؤرّض). لا يوجد تحويل مدفوع؛ أعد المحاولة بعد تجدد الحصة."
    } else {
        "This app reached its free Google Search limit for today (500 grounded prompts). No paid fallback; try again after the quota resets."
    }

    private fun aiErrorText(error: String, provider: AiAnswerProvider): String = when (error) {
        "missing_api_key" -> if (uiLanguage == "ar") "أضف مفتاح ${provider.displayName} واختره." else "Add and select a ${provider.displayName} key."
        "empty_prompt" -> if (uiLanguage == "ar") "اكتب طلبًا أولًا." else "Enter a request first."
        "prompt_too_long" -> if (uiLanguage == "ar") "الطلب طويل جدًا؛ اختصره وحاول مجددًا." else "Request is too long; shorten it and try again."
        "invalid_word_limit" -> if (uiLanguage == "ar") "اختر عدد كلمات صالحًا." else "Choose a valid word count."
        "api_access_denied" -> if (uiLanguage == "ar") "رفض ${provider.displayName} المفتاح أو صلاحية الوصول." else "${provider.displayName} rejected the key or its access."
        "model_unavailable" -> if (uiLanguage == "ar") "النموذج غير متاح لهذا المفتاح." else "This model is unavailable for the selected key."
        "request_timeout" -> if (uiLanguage == "ar") "انتهت مهلة الطلب؛ حاول مجددًا." else "The request timed out; try again."
        "quota_exhausted" -> if (provider == AiAnswerProvider.GEMINI_SEARCH) {
            if (uiLanguage == "ar") "أبلغ Google عن بلوغ حصة/حد سرعة البحث لهذا المفتاح؛ أوقفنا هذا الخيار اليوم دون تحويل مدفوع." else "Google reported a Search quota/rate limit for this key; this option is stopped for today with no paid fallback."
        } else if (uiLanguage == "ar") "وصلت إلى حد الاستخدام المتاح لهذا المفتاح." else "This key has reached its available usage limit."
        "service_unavailable" -> if (uiLanguage == "ar") "خدمة ${provider.displayName} غير متاحة مؤقتًا." else "${provider.displayName} is temporarily unavailable."
        "network_unavailable" -> if (uiLanguage == "ar") "تعذّر الاتصال بالإنترنت." else "Could not connect to the internet."
        "empty_response" -> if (uiLanguage == "ar") "لم تصل إجابة؛ أعد المحاولة." else "No answer was returned; try again."
        else -> if (uiLanguage == "ar") "تعذّر إنشاء الإجابة. تحقق من المفتاح والاتصال." else "Could not generate an answer. Check the key and connection."
    }

    private fun handleGoogleSearchKey(action: KeyAction) {
        when (action) {
            is KeyAction.Text -> {
                if (lang == Lang.ZH && pinyinBaseForToneVariant(action.text) != null) {
                    root?.replaceGoogleSearchPinyinTone(action.text)
                    if (shift == ShiftState.ON) shift = ShiftState.OFF
                    return
                }
                val text = if (shift != ShiftState.OFF && lang.latin) uppercaseForLanguage(action.text, lang) else action.text
                root?.appendGoogleSearchText(text)
                if (shift == ShiftState.ON) shift = ShiftState.OFF
            }
            KeyAction.Space -> root?.appendGoogleSearchText(" ")
            KeyAction.Backspace -> {
                val context = currentDeletedTextUndoContext()
                val before = context?.let { captureDeletedTextCursorSnapshot(it) }
                val deleted = root?.deleteGoogleSearchBackward()
                recordDeletedTextForUndo(deleted, context, before)
            }
            KeyAction.Enter -> root?.submitGoogleSearch()
            KeyAction.Shift -> {
                val now = SystemClock.uptimeMillis()
                val beforeShiftTap = shift
                shift = ShiftPolicy.onShortTap(shift, now, lastShiftTap)
                noteManualShiftTap(beforeShiftTap)
                lastShiftTap = now
            }
            KeyAction.SwitchSymbols -> { symbols = true; symbolPage = 0; symbolShifted = false }
            KeyAction.SwitchHarakat -> harakat = !harakat
            KeyAction.SwitchLetters -> { symbols = false; symbolPage = 0; symbolShifted = false }
            KeyAction.ToggleSymbolPage -> { symbolPage = 1 - symbolPage; symbolShifted = false }
            KeyAction.ToggleSymbolShift -> symbolShifted = !symbolShifted
            KeyAction.SwitchLanguage -> {
                if (lang == Lang.ZH) chinesePinyinLearning.discardPendingSentence()
                lang = Lang.fromId(KeyboardLanguagePolicy.nextLanguage(lang.id, prefs.enabledKeyboardLanguages, prefs.availableKeyboardLanguages))
                japanesePage = 0
                shift = ShiftState.OFF
            }
        }
    }

    /** AI prompt entry is isolated from the host field, learning model and sync pipeline. */
    private fun handleAiPromptKey(action: KeyAction) {
        when (action) {
            is KeyAction.Text -> {
                val text = if (shift != ShiftState.OFF && lang.latin) uppercaseForLanguage(action.text, lang) else action.text
                root?.appendAiPromptText(text)
                if (shift == ShiftState.ON) shift = ShiftState.OFF
            }
            KeyAction.Space -> {
                root?.appendAiPromptText(" ")
            }
            KeyAction.Backspace -> {
                val context = currentDeletedTextUndoContext()
                val before = context?.let { captureDeletedTextCursorSnapshot(it) }
                val deleted = root?.deleteAiPromptBackward()
                recordDeletedTextForUndo(deleted, context, before)
            }
            KeyAction.Enter -> root?.submitAiPrompt()
            KeyAction.Shift -> {
                val now = SystemClock.uptimeMillis()
                val beforeShiftTap = shift
                shift = ShiftPolicy.onShortTap(shift, now, lastShiftTap)
                noteManualShiftTap(beforeShiftTap)
                lastShiftTap = now
            }
            KeyAction.SwitchSymbols -> { symbols = true; symbolPage = 0; symbolShifted = false }
            KeyAction.SwitchHarakat -> harakat = !harakat
            KeyAction.SwitchLetters -> { symbols = false; symbolPage = 0; symbolShifted = false }
            KeyAction.ToggleSymbolPage -> { symbolPage = 1 - symbolPage; symbolShifted = false }
            KeyAction.ToggleSymbolShift -> symbolShifted = !symbolShifted
            KeyAction.SwitchLanguage -> {
                if (lang == Lang.ZH) chinesePinyinLearning.discardPendingSentence()
                lang = Lang.fromId(KeyboardLanguagePolicy.nextLanguage(lang.id, prefs.enabledKeyboardLanguages, prefs.availableKeyboardLanguages))
                japanesePage = 0
                shift = ShiftState.OFF
            }
        }
    }

    override fun onUiAction(action: String, value: String) {
        if (action == "google_search_changed") {
            val payload = runCatching { JSONObject(value) }.getOrNull()
            val selection = (payload?.optInt("selectionStart", -1) ?: -1) to
                (payload?.optInt("selectionEnd", -1) ?: -1)
            if (dictationActive && dictationTarget == TARGET_SEARCH &&
                lastGoogleSearchSelection.first >= 0 && selection != lastGoogleSearchSelection &&
                SystemClock.uptimeMillis() > dictationOwnSelectionUntil
            ) {
                stopContinuousDictation(ContinuousDictationStopTrigger.CURSOR_MOVED)
            }
            if (selection.first >= 0) lastGoogleSearchSelection = selection
        } else if (ContinuousDictationStopPolicy.shouldStopForUiAction(action, value, systemVoiceSessionMode)) {
            stopContinuousDictation(ContinuousDictationStopTrigger.OTHER_BUTTON)
        }
        if (action != "clipboard_suggestion") discardIgnoredClipboardSuggestion()
        var shouldRefresh = true
        var showOfflineNotice = false
        var restoreImeAfterClipboardSearchPaste = false
        val leavesVoiceDestination = (action == "tool" && value != "mic") || action == "ai_close" ||
            action == "translation_clear" || action == "close_panel" || action == "google_search_close"
        if (leavesVoiceDestination) {
            if (voiceAudioRecorder != null) stopDictation(refreshUi = false)
            if (voiceTranscriptionInFlight) cancelVoiceTranscription()
        }
        when (action) {
            "keyboard_language_selected" -> selectKeyboardLanguageFromPopup(value)
            "temporary_language_selected" -> selectTemporaryLanguage(value)
            "translation_input_changed" -> runCatching { JSONObject(value) }.getOrNull()?.let { payload ->
                translationDraft = payload.optString("text")
                translationSelectionStart = payload.optInt("selectionStart", translationDraft.length)
                    .coerceIn(0, translationDraft.length)
                translationSelectionEnd = payload.optInt("selectionEnd", translationSelectionStart)
                    .coerceIn(0, translationDraft.length)
                resetJapaneseTranslationComposition()
                resetKoreanTranslationComposition()
                translationDraftChanged()
            }
            "translation_selection" -> {
                val parts = value.split('|', limit = 2)
                val start = parts.getOrNull(0)?.toIntOrNull()
                val end = parts.getOrNull(1)?.toIntOrNull()
                if (start != null && end != null) {
                    translationSelectionStart = start.coerceIn(0, translationDraft.length)
                    translationSelectionEnd = end.coerceIn(0, translationDraft.length)
                    if (translationJapaneseRenderedText.isNotEmpty()) {
                        val cursor = translationSelectionStart
                        val expectedStart = cursor - translationJapaneseRenderedText.length
                        if (translationSelectionStart != translationSelectionEnd || expectedStart < 0 ||
                            translationDraft.substring(expectedStart, cursor) != translationJapaneseRenderedText
                        ) resetJapaneseTranslationComposition()
                    }
                }
            }
            "tool" -> {
                if (value != "clip" || activePanel == "clip") {
                    cancelClipboardSearchSuggestionUpdate()
                    clipboardSearchActive = false
                    if (clipboardSearchQuery.isNotBlank()) invalidateVisibleClipboardCache()
                    clipboardSearchQuery = ""
                    clipboardSearchSuggestions = emptyList()
                }
                if (value == "mic") {
                    val target = if (googleSearchUiActive) TARGET_SEARCH else TARGET_HOST
                    val systemMode = if (selectedVoiceProvider() == VoiceTranscriptionProvider.ANDROID) {
                        prefs.systemVoiceButtonMode
                    } else null
                    if (systemMode != SystemVoiceButtonMode.HOLD_TO_TALK || dictationActive) {
                        toggleDictation(target, systemMode)
                    }
                } else if (value == "google" || value == "assistant") {
                    val asksAssistant = value == "assistant"
                    if (ToolbarSearchTogglePolicy.shouldCloseSearch(
                            activePanel, googleSearchUiActive, searchAssistant != null, asksAssistant,
                        )
                    ) {
                        closeGoogleSearch(refreshUi = false)
                    } else {
                        if (dictationActive && dictationTarget == TARGET_SEARCH) stopDictation(refreshUi = false)
                        openGoogleSearch(
                            assistant = if (asksAssistant) SmartAssistant.fromStored(prefs.smartAssistant) else null,
                        )
                    }
                } else if (value == "clip") {
                    if (activePanel == "clip") {
                        activePanel = clipboardReturnPanel
                        clipboardReturnPanel = null
                    } else {
                        clipboardReturnPanel = if (googleSearchUiActive && activePanel == "google") "google" else activePanel
                        activePanel = "clip"
                        clipboardSearchQuery = ""
                        visibleClipboardLimit = ClipboardHistoryDisplayPolicy.INITIAL_VISIBLE_COUNT
                        invalidateVisibleClipboardCache()
                        loadDeferredPanelDataInBackground()
                        savePrimaryClip()
                        scheduleClipboardDeleteUndoExpiry()
                    }
                } else if (value != "ai") {
                    clipboardReturnPanel = null
                    if (googleSearchUiActive) closeGoogleSearch(refreshUi = false)
                    val id = if (value == "tr") "translate" else value
                    if (id == "translate" && activePanel != "translate" && !hasInternetConnection()) showOfflineNotice = true
                    val nextPanel = if (activePanel == id) null else id
                    if (activePanel == "translate" && nextPanel != "translate") cancelTranslation()
                    activePanel = nextPanel
                    if (id == "clip") savePrimaryClip()
                }
            }
            "system_voice_button_hold_start" -> startSystemVoiceButtonHold()
            "system_voice_button_hold_end" -> finishSystemVoiceButtonHoldOnRelease()
            "system_voice_button_hold_cancel" -> cancelSystemVoiceButtonHold()
            "google_search_close" -> closeGoogleSearch(refreshUi = false)
            "google_search_insert_selected_text" -> insertSelectedSearchTextIntoHost(value)
            "keyboard_background_pick" -> runCatching {
                startActivity(
                    Intent(this, KeyboardBackgroundPickerActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.onFailure {
                val appLanguage = localPrefs.getString("app_language", "system") ?: "system"
                val arabic = appLanguage == "ar" || (appLanguage == "system" &&
                    resources.configuration.locales[0]?.language.orEmpty().startsWith("ar"))
                Toast.makeText(
                    this,
                    if (arabic) "تعذّر فتح معرض الصور." else "Could not open the photo picker.",
                    Toast.LENGTH_LONG,
                ).show()
            }
            "keyboard_background_clear" -> KeyboardBackgroundImageStore.clear(this)
            "appearance_reset" -> {
                KeyboardBackgroundImageStore.clear(this)
                val editor = localPrefs.edit()
                KeyboardAppearancePreferences.resetPreferences { key -> editor.remove(key) }
                editor.apply()
            }
            "google_search_changed" -> runCatching { JSONObject(value) }.getOrNull()?.let { payload ->
                val searchPrefs = prefs.copy(sevenSuggestions = true)
                googleSearchSuggestions = EmojiSuggestionBounds.withoutEmoji(
                    GoogleSearchSuggestionsPolicy.suggestionsForQuery(
                        query = payload.optString("query"),
                        selectionStart = payload.optInt("selectionStart", -1),
                        selectionEnd = payload.optInt("selectionEnd", -1),
                        initialSuggestions = { currentSuggestions(searchPrefs) },
                        suggestionsForText = { before ->
                            suggestionsForText(before, searchPrefs, maxSuggestions = GoogleSearchSuggestionsPolicy.VISIBLE_COUNT)
                        },
                    ),
                )
                refresh()
            }
            "clipboard_search_open" -> {
                cancelClipboardSearchSuggestionUpdate()
                clipboardSearchActive = true
                // نص البحث باقٍ في الحقل، فيبقى البحث على الحافظة كاملة.
                if (!clipboardHistoryLoaded) loadDeferredPanelDataInBackground()
                clipboardSearchSuggestions = clipboardSuggestionsForQuery(clipboardSearchQuery)
            }
            "clipboard_search_close" -> {
                // إغلاق كيبورد البحث لا يلغي البحث: النتائج تبقى من الحافظة
                // كاملة، ويُمسح النص عند مغادرة الحافظة فقط.
                cancelClipboardSearchSuggestionUpdate()
                clipboardSearchActive = false
                clipboardSearchSuggestions = emptyList()
            }
            "clipboard_search_changed" -> {
                val query = runCatching { JSONObject(value).optString("query") }.getOrDefault("")
                val searchScopeChanged = clipboardSearchQuery.isBlank() != query.isBlank()
                clipboardSearchQuery = query
                clipboardSearchActive = true
                if (searchScopeChanged) {
                    // بدء البحث يمرر الحافظة كاملة للواجهة لتبحث فيها
                    // كلها، وإنهاؤه يرجع لحد الصفحات. إعادة الرسم تحفظ
                    // نص البحث وتركيزه في الواجهة.
                    invalidateVisibleClipboardCache()
                    if (!clipboardHistoryLoaded) loadDeferredPanelDataInBackground()
                }
                scheduleClipboardSearchSuggestionUpdate(query)
                shouldRefresh = searchScopeChanged
            }
            "clipboard_search_suggestion" -> root?.applyClipboardSearchSuggestion(value)
            "clipboard_load_more" -> {
                if (!clipboardHistoryLoaded) {
                    loadDeferredPanelDataInBackground()
                } else if (ClipboardHistoryDisplayPolicy.hasMore(clips, visibleClipboardLimit)) {
                    visibleClipboardLimit = ClipboardHistoryDisplayPolicy.nextVisibleLimit(visibleClipboardLimit, clips.size)
                    invalidateVisibleClipboardCache()
                }
            }
            "google_suggestion" -> root?.applyGoogleSearchSuggestion(value)
            "google_search_voice" -> toggleDictation(TARGET_SEARCH)
            // زر البحث/إظهار اللوحة في بحث جوجل: أوقف الإملاء أعلاه، ولا
            // إعادة رسم حتى لا تلغي إخفاء اللوحة الذي فعله الزر نفسه.
            "google_search_submitted", "google_search_keyboard_toggle" -> shouldRefresh = false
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
                    aiSearchEntryPointHtml = ""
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
            "ai_keys_close" -> activePanel = "set"
            "ai_provider_select" -> {
                val selected = AiAnswerProvider.fromStored(value)
                if (selected != selectedAiProvider()) {
                    cancelAiRequest()
                    localPrefs.edit().putString(AiAnswerProvider.PREFERENCE_KEY, selected.storedValue).apply()
                    aiAnswerText = ""
                    aiSearchEntryPointHtml = ""
                    aiAnswerStatus = ""
                    aiApiKeyStatus = ""
                }
                reloadAiApiKeySummaries()
                updateAiApiKeySettingsView()
            }
            "ai_key_add" -> {
                val parts = value.split('|', limit = 2)
                val targetProvider = if (parts.size == 2) AiAnswerProvider.fromStored(parts[0]) else selectedAiProvider()
                val enteredKey = if (parts.size == 2) parts[1] else value
                val saved = runCatching { aiKeyStore(targetProvider).addKey(enteredKey) }
                reloadAiApiKeySummaries()
                if (saved.isSuccess) {
                    aiApiKeyStatus = if (uiLanguage == "ar") "تم حفظ المفتاح واختياره محليًا. لم يُرسل طلب تحقق." else "Key saved and selected on this device. No validation request was sent."
                } else {
                    aiApiKeyStatus = if (uiLanguage == "ar") "تعذّر حفظ المفتاح المحمي." else "Could not save the protected key."
                }
                updateAiApiKeySettingsView()
            }
            "ai_key_select" -> {
                val parts = value.split('|', limit = 2)
                val targetProvider = if (parts.size == 2) AiAnswerProvider.fromStored(parts[0]) else selectedAiProvider()
                val keyId = if (parts.size == 2) parts[1] else value
                val selected = runCatching { aiKeyStore(targetProvider).select(keyId) }.getOrDefault(false)
                reloadAiApiKeySummaries()
                aiApiKeyStatus = if (selected) {
                    if (uiLanguage == "ar") "تم اختيار المفتاح النشط." else "Active key selected."
                } else {
                    if (uiLanguage == "ar") "تعذّر اختيار المفتاح." else "Could not select that key."
                }
                updateAiApiKeySettingsView()
            }
            "ai_key_delete" -> {
                val parts = value.split('|', limit = 2)
                val targetProvider = if (parts.size == 2) AiAnswerProvider.fromStored(parts[0]) else selectedAiProvider()
                val keyId = if (parts.size == 2) parts[1] else value
                val deleted = runCatching { aiKeyStore(targetProvider).delete(keyId) }.getOrDefault(false)
                reloadAiApiKeySummaries()
                aiApiKeyStatus = if (deleted) {
                    if (uiLanguage == "ar") "تم حذف المفتاح." else "Key deleted."
                } else {
                    if (uiLanguage == "ar") "تعذّر حذف المفتاح." else "Could not delete that key."
                }
                val sameActiveStore = (targetProvider == AiAnswerProvider.GROQ) == (selectedAiProvider() == AiAnswerProvider.GROQ)
                if (deleted && sameActiveStore && cachedAiApiKeySummaries.none { it.selected }) cancelAiRequest()
                updateAiApiKeySettingsView()
            }
            "voice_settings_open" -> {
                activePanel = "voice_transcription"
                root?.setPanel(activePanel)
                voiceSettingsStatus = ""
                reloadVoiceApiKeySummaries()
                updateVoiceSettingsPopup()
                root?.showVoiceTranscriptionSettings()
            }
            "voice_settings_close" -> activePanel = "set"
            "voice_provider_select" -> selectVoiceProvider(value)
            "voice_key_add" -> value.split('|', limit = 2).takeIf { it.size == 2 }?.let { parts ->
                addVoiceApiKey(parts[0], parts[1])
            }
            "voice_key_select" -> value.split('|', limit = 2).takeIf { it.size == 2 }?.let { parts ->
                selectVoiceApiKey(parts[0], parts[1])
            }
            "voice_key_delete" -> value.split('|', limit = 2).takeIf { it.size == 2 }?.let { parts ->
                deleteVoiceApiKey(parts[0], parts[1])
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
            "translation_provider_select" -> {
                val provider = TranslationApiProvider.fromStored(value)
                cancelTranslation()
                localPrefs.edit().putString(TranslationApiProvider.PREFERENCE_KEY, provider.storedValue).apply()
                translationApiKeyStatus = if (uiLanguage == "ar") {
                    "تم اختيار ${provider.displayName}. لن تُرسل الطلبات إلى المزوّد الآخر."
                } else {
                    "${provider.displayName} selected. Requests will not be sent to the other provider."
                }
                reloadTranslationApiKeySummaries()
            }
            "translation_key_add" -> {
                val parts = value.split('|', limit = 2)
                val provider = if (parts.size == 2) TranslationApiProvider.fromStored(parts[0]) else selectedTranslationApiProvider()
                val enteredKey = (if (parts.size == 2) parts[1] else parts[0]).trim()
                if (enteredKey.isEmpty()) {
                    translationApiKeyStatus = if (uiLanguage == "ar") "أدخل مفتاح API أولاً." else "Enter an API key first."
                } else {
                    translationApiKeyStatus = if (uiLanguage == "ar") "جارٍ التحقق من المفتاح…" else "Validating key…"
                    val managerGeneration = translationKeyManagerGeneration
                    val validate: ((Boolean, String?) -> Unit) -> Unit = { callback ->
                        when (provider) {
                            TranslationApiProvider.GEMINI -> ensureGeminiTranslationClient().validateKey(enteredKey, callback)
                            TranslationApiProvider.GROQ -> ensureGroqTranslationClient().validateKey(enteredKey, callback)
                        }
                    }
                    validate { valid, error ->
                        mainHandler.post {
                            if (managerGeneration != translationKeyManagerGeneration || imeDestroyed) return@post
                            if (valid) {
                                runCatching { translationKeyStore(provider).addVerifiedKey(enteredKey) }
                                    .onSuccess {
                                        translationApiKeyStatus = if (uiLanguage == "ar") {
                                            "تم التحقق من مفتاح ${provider.displayName} واختياره."
                                        } else {
                                            "${provider.displayName} key validated and selected."
                                        }
                                        reloadTranslationApiKeySummaries()
                                    }
                                    .onFailure {
                                        translationApiKeyStatus = if (uiLanguage == "ar") "تعذّر حفظ المفتاح المحمي." else "Could not save the protected key."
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
                val parts = value.split('|', limit = 2)
                val provider = if (parts.size == 2) TranslationApiProvider.fromStored(parts[0]) else selectedTranslationApiProvider()
                val id = if (parts.size == 2) parts[1] else parts[0]
                val selected = runCatching { translationKeyStore(provider).select(id) }.getOrDefault(false)
                if (selected) reloadTranslationApiKeySummaries()
                translationApiKeyStatus = if (selected) {
                    if (uiLanguage == "ar") "تم اختيار المفتاح." else "Key selected."
                } else {
                    if (uiLanguage == "ar") "تعذّر اختيار المفتاح." else "Could not select that key."
                }
            }
            "translation_key_delete" -> {
                val parts = value.split('|', limit = 2)
                val provider = if (parts.size == 2) TranslationApiProvider.fromStored(parts[0]) else selectedTranslationApiProvider()
                val id = if (parts.size == 2) parts[1] else parts[0]
                val deleted = runCatching { translationKeyStore(provider).delete(id) }.getOrDefault(false)
                if (deleted) reloadTranslationApiKeySummaries()
                translationApiKeyStatus = if (deleted) {
                    if (uiLanguage == "ar") "تم حذف المفتاح." else "Key deleted."
                } else {
                    if (uiLanguage == "ar") "تعذّر حذف المفتاح." else "Could not delete that key."
                }
            }
            "number_long_press" -> value.toIntOrNull()?.let { performNumberLongPress(it) }
            "number_translate" -> translateHostTextTo(value)
            "key_long_press" -> performConfiguredLongPress(value)
            "shift_long_press" -> {
                // نقرة مطوّلة على shift: كابيتال ثابت حتى النقر مرة أخرى.
                shift = ShiftPolicy.onLongPress(shift)
                manualLowercaseAtLineStart = false
            }
            "key_long_press_end" -> {
                val parts = value.split('|', limit = 2)
                if (parts.firstOrNull() == LongPressKeyTarget.SPACE.id) {
                    endSpaceSpeechToText(cancelled = parts.getOrNull(1) == "true")
                }
            }
            "setting" -> {
                val key = value.substringBefore('|')
                val v = value.substringAfter('|', "")
                if (key == "enabled_keyboard_languages") {
                    applyEnabledKeyboardLanguages(v.split(','))
                    return
                }
                if (key == LongPressKeyTarget.SPACE.actionPreferenceKey &&
                    v == KeyLongPressAction.SPEECH_TO_TEXT.storedValue &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                ) {
                    requestSpaceDictationPermission()
                } else {
                    if (key == "theme" || key == KeyboardAppearancePreferences.KEYBOARD_BACKGROUND_COLOR) {
                        KeyboardBackgroundImageStore.clear(this)
                    }
                    if (key == "theme") {
                        val appearanceEditor = localPrefs.edit()
                        KeyboardAppearancePreferences.resetPreferences { appearanceEditor.remove(it) }
                        appearanceEditor.apply()
                    }
                    KeyboardPreferences.set(this, key, v)
                    if (key == ClipboardHistoryCapacity.PREFERENCE_KEY) {
                        trimClipboardHistoryToCapacity()
                        saveClips()
                    }
                    if (ImeSyncPolicy.isSyncablePreference(key)) notifySyncDataChanged(key)
                    if (key == "seven_suggestions" && v == "true") suggestionToolbarDismissed = false
                    if (key == "default_language" && temporaryReturnLanguageId == null) {
                        suggestionAttemptSuppression.resetAttempt()
                        finishJapaneseHostComposition(currentInputConnection)
                        finishJapaneseTranslationComposition()
                        resetJapaneseComposition()
                        resetJapaneseTranslationComposition()
                        if (lang == Lang.ZH) chinesePinyinLearning.discardPendingSentence()
                        lang = Lang.fromId(prefs.defaultLanguage)
                    }
                    if (key == "enabled_keyboard_languages" && temporaryReturnLanguageId == null && lang.id !in prefs.enabledKeyboardLanguages) {
                        finishJapaneseHostComposition(currentInputConnection)
                        finishJapaneseTranslationComposition()
                        resetJapaneseComposition()
                        resetJapaneseTranslationComposition()
                        if (lang == Lang.ZH) chinesePinyinLearning.discardPendingSentence()
                        lang = Lang.fromId(prefs.defaultLanguage)
                        symbols = false
                        shift = ShiftState.OFF
                        autoCap()
                    }
                }
            }
            "yaman_account_open" -> runCatching {
                startActivity(Intent(this, com.yaman.keyboard.AccountActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            "height_mode" -> activePanel = null
            "toolbar_order" -> { KeyboardPreferences.set(this, "toolbar_order", value); notifySyncDataChanged("toolbar_order") }
            "expand_chinese_suggestions" -> if (lang == Lang.ZH && chineseSuggestionHasMore) chineseSuggestionPage++
            "suggest" -> {
                suggestionAttemptSuppression.resetAttempt()
                suggestionSuppression.resetManualProgress()
                acceptSuggestion(value)
            }
            "clipboard_suggestion" -> {
                clipboardSuggestionState.onPasted()
                clearClipboardSuggestionExpiry()
                if (root?.insertClipboardTextIntoOpenApiKeyField(value) != true && !isSensitiveInput()) {
                    suggestionSuppression.resetManualProgress()
                    val input = currentInputConnection
                    val before = input?.getTextBeforeCursor(120, 0)?.toString().orEmpty()
                    if (input?.commitText(value, 1) == true) learnPastedText(value, before)
                }
            }
            "suggest_translation" -> {
                suggestionSuppression.resetManualProgress()
                activePanel = "translate"
                replaceTranslationSuggestion(value)
            }
            "delete_suggestion" -> synchronized(YamanSync.identityLock) {
                // Deleted stays deleted: persistent suppression covers
                // completion, personal/context and default suggestions, and
                // the learned history is erased so a later manual rewrite
                // starts as a new word instead of restoring the old rank.
                suggestionSuppression.suppress(value)
                suggestionLearningByLanguage.values.forEach { it.forget(value) }
                persistSuggestionSuppression()
                persistLearnedWords()
                refresh()
            }
            "repeat_suggestion" -> runCatching { JSONObject(value) }.getOrNull()?.let { payload ->
                val suggestion = payload.optString("text")
                val count = SuggestionRepeatPolicy.normalizeCount(
                    payload.optInt("count", SuggestionRepeatPolicy.DEFAULT_COUNT),
                )
                val repeated = SuggestionRepeatPolicy.repeatedText(suggestion, count)
                if (repeated.isNotEmpty()) {
                    suggestionSuppression.resetManualProgress()
                    when (SuggestionRepeatPolicy.insertionDestination(
                        activePanel = activePanel,
                        googleSearchActive = googleSearchUiActive,
                        translationInputActive = root?.translationInputFocused == true,
                        clipboardReturnPanel = clipboardReturnPanel,
                    )) {
                        SuggestionRepeatDestination.GOOGLE_SEARCH -> root?.applyGoogleSearchSuggestion(repeated)
                        SuggestionRepeatDestination.AI -> root?.applyAiSuggestion(repeated)
                        SuggestionRepeatDestination.TRANSLATION -> {
                            activePanel = "translate"
                            replaceTranslationSuggestion(repeated)
                        }
                        SuggestionRepeatDestination.HOST -> acceptSuggestion(repeated)
                    }
                }
            }
            "send_repeated_suggestion" -> runCatching { JSONObject(value) }.getOrNull()?.let { payload ->
                val destination = SuggestionRepeatPolicy.insertionDestination(
                    activePanel = activePanel,
                    googleSearchActive = googleSearchUiActive,
                    translationInputActive = root?.translationInputFocused == true,
                    clipboardReturnPanel = clipboardReturnPanel,
                )
                // Separate messages only make sense for the host app's field, never for password fields.
                if (destination == SuggestionRepeatDestination.HOST && !isSensitiveInput()) {
                    suggestionSuppression.resetManualProgress()
                    val count = SuggestionRepeatPolicy.normalizeCount(
                        payload.optInt("count", SuggestionRepeatPolicy.DEFAULT_COUNT),
                    )
                    if (repeatedSuggestionSender.start(payload.optString("text"), count)) {
                        Toast.makeText(
                            this,
                            if (uiLanguage == "ar") "جارٍ الإرسال… المس أي مفتاح للإيقاف." else "Sending… touch any key to stop.",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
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
                val clipboardSearchWasActive = clipboardSearchActive
                var committedIntoHostInputConnection = false
                var insertedIntoApiKey = false
                var insertedIntoHost = false
                var insertedIntoReturnPanel = false
                var pastedIntoShortcutEditor = false
                clipAt(value.toIntOrNull())?.let { entry ->
                    insertedIntoApiKey = root?.insertClipboardTextIntoOpenApiKeyField(entry.text) == true
                    if (!insertedIntoApiKey) {
                        pastedIntoShortcutEditor = root?.appendClipboardTextToShortcutEditor(entry.text) == true
                        if (pastedIntoShortcutEditor) {
                            insertedIntoHost = true
                            root?.setPanel(null)
                        } else {
                            when (clipboardReturnPanel) {
                                "translate" -> {
                                    activePanel = "translate"
                                    clipboardReturnPanel = null
                                    replaceTranslationSelection(entry.text)
                                    insertedIntoReturnPanel = true
                                }
                                "google" -> {
                                    activePanel = "google"
                                    clipboardReturnPanel = null
                                    root?.appendGoogleSearchText(entry.text)
                                    insertedIntoReturnPanel = true
                                }
                                else -> {
                                    val input = currentInputConnection
                                    val before = runCatching {
                                        input?.getTextBeforeCursor(120, 0)?.toString().orEmpty()
                                    }.getOrDefault("")
                                    insertedIntoHost = ClipboardPastePolicy.commitHostText(
                                        sensitiveInput = isSensitiveInput(),
                                        commitText = { input?.commitText(entry.text, 1) == true },
                                        learnAfterSuccess = { learnPastedText(entry.text, before) },
                                    )
                                    committedIntoHostInputConnection = insertedIntoHost
                                }
                            }
                        }
                    }
                }
                val pasteOutcome = ClipboardPasteOutcome(
                    insertedIntoApiKey = insertedIntoApiKey,
                    insertedIntoHost = insertedIntoHost,
                    insertedIntoReturnPanel = insertedIntoReturnPanel,
                )
                if (pasteOutcome.shouldKeepClipboardOpen) {
                    Toast.makeText(
                        this,
                        if (uiLanguage == "ar") "تعذّر إدراج النص؛ بقيت الحافظة مفتوحة للمحاولة مرة أخرى." else "Could not insert the text; the clipboard stays open so you can retry.",
                        Toast.LENGTH_SHORT,
                    ).show()
                } else if (pasteOutcome.shouldDismissClipboard) {
                    activePanel = if (ClipboardPastePanelPolicy.shouldReturnToKeyboard(
                            autoReturn = prefs.clipboardAutoReturn,
                            returnPanel = clipboardReturnPanel,
                        )
                    ) null else "clip"
                    clipboardReturnPanel = null
                }
                if (pasteOutcome.insertionSucceeded) {
                    if (activePanel != "clip") {
                        cancelClipboardSearchSuggestionUpdate()
                        clipboardSearchActive = false
                        if (clipboardSearchQuery.isNotBlank()) invalidateVisibleClipboardCache()
                        clipboardSearchQuery = ""
                        clipboardSearchSuggestions = emptyList()
                    }
                    restoreImeAfterClipboardSearchPaste = clipboardSearchWasActive &&
                        committedIntoHostInputConnection && pasteOutcome.shouldDismissClipboard && activePanel == null
                }
            }
            "clip_pin" -> {
                if (!clipboardHistoryLoaded) return
                val entry = clipAt(value.toIntOrNull())
                if (entry != null) {
                    entry.pinned = !entry.pinned
                    invalidateVisibleClipboardCache()
                }
                saveClips(); activePanel = "clip"
            }
            "clip_delete" -> {
                if (!clipboardHistoryLoaded) return
                clipAt(value.toIntOrNull())?.let {
                    clips.remove(it)
                    invalidateVisibleClipboardCache()
                }
                saveClips(); activePanel = "clip"
            }
            "clip_delete_all" -> if (clipboardHistoryLoaded) root?.showClipboardDeleteConfirmation()
            "clip_delete_all_confirmed" -> beginClipboardDelete()
            "clip_undo_delete" -> undoClipboardDelete()
            "clip_delete_now" -> permanentlyDeleteClipboardSnapshot()
            "quran_insert" -> {
                if (!isSensitiveInput()) {
                    val verse = runCatching { QuranCatalog.load(this).verse(value) }.getOrNull()
                    val input = currentInputConnection
                    val quranTextStyle = QuranTextStyles.normalize(
                        localPrefs.getString(QuranTextStyles.PREFERENCE_KEY, null),
                    )
                    if (verse != null && input?.commitText(verse.insertionTextFor(quranTextStyle), 1) == true) {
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
                val parts = value.split('\u0000', limit = 4)
                val count = parts.getOrNull(0)?.toIntOrNull()
                val before = parts.getOrNull(1).orEmpty()
                val after = parts.getOrNull(2).orEmpty()
                val orientation = EmojiRepeatOrientation.fromStoredValue(parts.getOrNull(3))
                if (count != null && count in EMOJI_REPEAT_COUNTS && before.isNotEmpty()) {
                    insertEmojiRepeated(before, after, count, orientation)
                }
            }
            "emoji_remove_recent" -> removeRecentEmoji(value)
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
                if (uiLanguage == "ar") "أكمل العملية الحسابية أولاً." else "Complete the calculation first.",
                Toast.LENGTH_SHORT,
            ).show()
            "dictate_translation" -> toggleDictation(TARGET_TRANSLATION)
            "dictate_ai" -> toggleDictation(TARGET_AI)
            "dismiss_harakat" -> harakat = false
            "close_panel" -> {
                activePanel = null
                clipboardReturnPanel = null
                cancelClipboardSearchSuggestionUpdate()
                clipboardSearchActive = false
                if (clipboardSearchQuery.isNotBlank()) invalidateVisibleClipboardCache()
                clipboardSearchQuery = ""
                clipboardSearchSuggestions = emptyList()
            }
        }
        if (shouldRefresh) refresh()
        if (restoreImeAfterClipboardSearchPaste) {
            root?.postOnAnimation { requestShowForEditorTap(genuineUserTap = true) }
        }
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
        if (symbols || shift != ShiftState.OFF || lang.suggestionScript != Character.UnicodeScript.LATIN) return
        val translationInputFocused = activePanel == "translate" && root?.translationInputFocused == true
        val input = currentInputConnection
        val textBeforeCursor = if (translationInputFocused) {
            translationDraft.substring(0, translationSelectionStart.coerceIn(0, translationDraft.length))
        } else {
            input?.getTextBeforeCursor(256, 0)?.toString()
        }
        val editorCapsRequested = if (translationInputFocused) false else {
            val info = currentInputEditorInfo
            // بلا أي علم كبائر في نوع الإدخال لا كبائر يطلبها المحرر،
            // فلا قراءة IPC لوضع الكبائر عند كل مسافة أو حذف.
            val capFlags = InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or
                InputType.TYPE_TEXT_FLAG_CAP_WORDS or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            info != null && info.inputType and capFlags != 0 &&
                input?.getCursorCapsMode(info.inputType)?.let { it != 0 } == true
        }
        if (ShiftPolicy.shouldAutoCapitalize(
                lang, textBeforeCursor, editorCapsRequested, manualLowercaseAtLineStart,
            )) {
            shift = ShiftState.ON
        }
    }

    /**
     * نقرة shift قصيرة صغّرت في بداية السطر بيد المستخدم: تذكر،
     * فلا يعيدها autoCap كبيرة. وكبّرها بنفسه يلغي التذكر.
     */
    private fun noteManualShiftTap(before: ShiftState) {
        if (shift != ShiftState.OFF) {
            manualLowercaseAtLineStart = false
            return
        }
        if (before == ShiftState.OFF) return
        val beforeCursor = currentInputConnection?.getTextBeforeCursor(256, 0)?.toString()
        if (ShiftPolicy.isLineStart(beforeCursor)) {
            manualLowercaseAtLineStart = true
            manualLowercaseSelectionStart = hostSelectionStart
        }
    }

    private fun applyEnabledKeyboardLanguages(requested: List<String>) {
        val current = prefs
        val desired = KeyboardLanguagePolicy.normalizeEnabled(
            requested,
            current.defaultLanguage,
            current.availableKeyboardLanguages,
        )
        if (desired == current.enabledKeyboardLanguages) {
            refresh()
            return
        }
        val loadedEngine = optionalSuggestionEngine ?: suggestionEngine
        val addedLanguageIds = desired.filter { it !in current.enabledKeyboardLanguages }
        // A language that was loaded before stays resident even while
        // disabled, so re-enabling it needs no load at all.
        val needsBackgroundLoad = addedLanguageIds.any { languageId ->
            loadedEngine?.hasLanguageSuggestions(Lang.fromId(languageId)) != true ||
                !suggestionResidency.isComplete(languageId)
        } || (Lang.AR.id in addedLanguageIds && !dialectCorpusReady)
        commitEnabledKeyboardLanguages(
            desired,
            reloadSuggestionEngine = needsBackgroundLoad,
            priorityLanguageIds = addedLanguageIds,
        )
    }

    private fun commitEnabledKeyboardLanguages(
        enabled: List<String>,
        reloadSuggestionEngine: Boolean = true,
        priorityLanguageIds: List<String> = emptyList(),
    ) {
        val previous = prefs.enabledKeyboardLanguages
        if (enabled == previous) {
            refresh()
            return
        }
        KeyboardPreferences.set(this, "enabled_keyboard_languages", enabled.joinToString(","))
        notifySyncDataChanged("enabled_keyboard_languages")
        if (temporaryReturnLanguageId != null && lang.id in prefs.enabledKeyboardLanguages) {
            // فُعّلت المؤقتة في الإعدادات: صارت عادية، لا إغلاق بالنقر.
            temporaryReturnLanguageId = null
        } else if (temporaryReturnLanguageId != null &&
            temporaryReturnLanguageId !in prefs.enabledKeyboardLanguages
        ) {
            temporaryReturnLanguageId = prefs.defaultLanguage
        }
        if (temporaryReturnLanguageId == null && lang.id !in prefs.enabledKeyboardLanguages) {
            finishJapaneseHostComposition(currentInputConnection)
            finishJapaneseTranslationComposition()
            resetJapaneseComposition()
            resetJapaneseTranslationComposition()
            resetKoreanComposition()
            resetKoreanTranslationComposition()
            if (lang == Lang.ZH) chinesePinyinLearning.discardPendingSentence()
            pendingChinesePinyinSelection = null
            pendingChineseContext = null
            lang = Lang.fromId(prefs.defaultLanguage)
            symbols = false
            shift = ShiftState.OFF
            autoCap()
        }
        resetOptionalSuggestionState()
        if (reloadSuggestionEngine) loadSuggestionEngineInBackground(priorityLanguageIds)
        refresh()
    }

    private fun enterLabel(): String = if (googleSearchUiActive ||
        (activePanel == "clip" && root?.clipboardSearchInputFocused == true)
    ) {
        if (uiLanguage == "ar") "بحث" else "Search"
    } else EnterButtonPolicy.label(
        translationPanelOpen = activePanel == "translate",
        inputLanguage = EnterButtonPolicy.translationSourceLanguage(translationDraft, lang),
        editorAction = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_UNSPECIFIED,
    )

    private fun currentKeyboardLayout(): KeyboardLayout = when {
        symbols -> KeyboardLayouts.symbolsFor(lang, symbolPage, symbolShifted)
        lang == Lang.JA -> KeyboardLayouts.japanesePage(japanesePage)
        else -> punctuationAdjustedLayout(lang)
    }

    private val lastPunctuationByLanguage = HashMap<String, String?>()
    private val punctuationLayoutCache = HashMap<String, Pair<String?, KeyboardLayout>>()

    private fun lastPunctuation(language: Lang): String? =
        if (lastPunctuationByLanguage.containsKey(language.id)) lastPunctuationByLanguage[language.id]
        else localPrefs.getString("punct_last_${language.id}", null).also { lastPunctuationByLanguage[language.id] = it }

    private fun punctuationAdjustedLayout(language: Lang): KeyboardLayout {
        val base = language.layout
        val last = lastPunctuation(language)
        val cached = punctuationLayoutCache[language.id]
        if (cached != null && cached.first == last) return cached.second
        val adjusted = PunctuationKeyPolicy.apply(base, last)
        punctuationLayoutCache[language.id] = last to adjusted
        return adjusted
    }

    /** Remembers the last mark typed from the punctuation key so the key shows it next time. */
    private fun rememberPunctuationMark(text: String) {
        // علامات زر الترقيم ليست حروفاً ولا أرقاماً: الحرف العادي
        // يخرج هنا بلا بناء قائمة العلامات عند كل حرف.
        if (text.isEmpty() || text.last().isLetterOrDigit() ||
            text == lastPunctuation(lang)
        ) return
        if (text !in PunctuationKeyPolicy.marks(lang.layout)) return
        lastPunctuationByLanguage[lang.id] = text
        localPrefs.edit().putString("punct_last_${lang.id}", text).apply()
    }

    private var pendingKeyRefresh: Choreographer.FrameCallback? = null
    private val letterFirstSuggestions = LetterFirstSuggestionPolicy()

    private fun scheduleKeyRefresh() {
        // الأولوية لكتابة الحرف وليس للاقتراح: الحرف كُتب قبل هذا
        // النداء، والاقتراحات مؤجلة إلى إطار جديد (حتى 16.7 مللي
        // ثانية عند 60 إطاراً) ثم إلى آخر طابور الخيط، فأي ضغطة
        // منتظرة في الطابور تُنفَّذ قبل حساب الاقتراحات وترفع
        // الجيل فتُلغى حسابات الحالة القديمة. الضغطات السريعة
        // المتراكمة: حساب واحد لآخر حالة فقط.
        letterFirstSuggestions.onKey()
        if (letterFirstSuggestions.tryMarkScheduled()) postDeferredKeyRefresh()
    }

    /**
     * تحديث مؤشر المضيف بعد حرف أو نقرة مؤشر: يندمج في المؤجل
     * المجدول إن وجد فلا حساب ثانٍ، وإلا يُجدول مؤجلاً بنفس
     * أولوية الحرف، فلا refresh فوري يسبق الضغطة التالية أبداً.
     */
    private fun scheduleSelectionRefresh() {
        if (letterFirstSuggestions.onSelection()) postDeferredKeyRefresh()
    }

    private fun postDeferredKeyRefresh() {
        val callback = Choreographer.FrameCallback {
            pendingKeyRefresh = null
            // آخر طابور الخيط: ضغطة منتظرة تسبق الاقتراحات،
            // وعند التنفيذ يُقرأ أحدث جيل فتُحسب آخر حالة فقط.
            mainHandler.post {
                val gen = letterFirstSuggestions.latestGeneration()
                if (!imeDestroyed && letterFirstSuggestions.shouldRun(gen)) {
                    letterFirstSuggestions.markRun(gen)
                    refresh()
                } else if (!imeDestroyed) {
                    // تحديث فوري سبقه وحسب آخر حالة: حرّر الحجز.
                    letterFirstSuggestions.cancelPending()
                }
            }
        }
        pendingKeyRefresh = callback
        Choreographer.getInstance().postFrameCallback(callback)
    }

    private fun cancelPendingKeyRefresh() {
        pendingKeyRefresh?.let { Choreographer.getInstance().removeFrameCallback(it) }
        pendingKeyRefresh = null
        letterFirstSuggestions.cancelPending()
    }

    private fun scheduleBackspaceSuggestionResume() {
        pendingBackspaceSuggestionResume?.let(mainHandler::removeCallbacks)
        val task = Runnable {
            pendingBackspaceSuggestionResume = null
            if (!imeDestroyed) refresh()
        }
        pendingBackspaceSuggestionResume = task
        mainHandler.postDelayed(task, BackspaceSuggestionPolicy.RESUME_DELAY_MS)
    }

    private fun refresh() {
        // أثناء الحذف المطول أو النقر المتكرر أكثر من ثلاث في الثانية
        // لا تُحمّل الاقتراحات، في كل اللغات، حتى نصف ثانية بعد آخر
        // حذف ثم تعود بالجدولة في scheduleBackspaceSuggestionResume.
        if (backspaceSuggestionPolicy.isSuppressed(SystemClock.uptimeMillis())) return
        cancelPendingKeyRefresh()
        suggestionRefreshPolicy.onRefreshed()
        if (clipboardDeleteUndoState.expireIfNeeded(System.currentTimeMillis())) clearClipboardDeleteUndoPersistence()
        val v = root ?: return
        if (activePanel != "clip" && clipboardSearchQuery.isNotEmpty()) {
            clipboardSearchQuery = ""
            invalidateVisibleClipboardCache()
        }
        val current = prefs
        if (lang.id !in current.availableKeyboardLanguages) {
            if (lang == Lang.ZH) chinesePinyinLearning.discardPendingSentence()
            lang = Lang.fromId(current.defaultLanguage)
            symbols = false
            japanesePage = 0
            shift = ShiftState.OFF
            autoCap()
        }
        val layout = currentKeyboardLayout()
        val exclusionPolicy = ArabicWordExclusionPolicyProvider.current()
        // قراءة ما قبل المؤشر مرة واحدة لفحص الخلو والاقتراحات
        // معاً، بدل قراءتين IPC بالنص نفسه عند كل تحديث.
        val hostBeforeCursor = if (!clipboardSearchActive && !googleSearchUiActive &&
            activePanel != "ai" &&
            !(activePanel == "translate" && root?.translationInputFocused == true)
        ) {
            currentInputConnection?.getTextBeforeCursor(120, 0)?.toString()
        } else null
        val hasInputText = if (hostBeforeCursor != null) {
            hostBeforeCursor.isNotBlank() ||
                currentInputConnection?.getTextAfterCursor(120, 0)
                    ?.toString().orEmpty().isNotBlank()
        } else {
            hasNonEmptyActiveInput()
        }
        val useAsyncArabic = lang == Lang.AR &&
            activePanel == null &&
            !clipboardSearchActive &&
            !googleSearchUiActive &&
            !symbols &&
            current.fontSize >= 1 &&
            hasInputText &&
            hostBeforeCursor != null &&
            !isSensitiveInput() &&
            ((currentInputEditorInfo?.inputType ?: 0) and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT &&
            ArabicFunctionLexicon.current != null
        val rawCandidates = when {
            clipboardSearchActive -> {
                cancelPendingArabicSuggestion(clearLast = true)
                clipboardSearchSuggestions
            }
            googleSearchUiActive -> {
                cancelPendingArabicSuggestion(clearLast = true)
                googleSearchSuggestions
            }
            useAsyncArabic -> {
                val ic = currentInputConnection
                if (ic == null || ic.getSelectedText(0)?.isNotEmpty() == true) {
                    cancelPendingArabicSuggestion(clearLast = true)
                    emptyList()
                } else {
                    val fullBefore = if (hostBeforeCursor!!.length < 120) hostBeforeCursor else suggestionTextBeforeCursor(ic)
                    unsentDraft = fullBefore
                    requestArabicSuggestionsAsync(
                        rawBefore = fullBefore,
                        preferences = current,
                        hasInputText = hasInputText,
                        dictationActive = dictationActive,
                        exclusionPolicy = exclusionPolicy,
                    )
                    lastAsyncArabicCandidates
                }
            }
            else -> {
                cancelPendingArabicSuggestion(clearLast = lang != Lang.AR || activePanel != null || symbols || !hasInputText)
                currentSuggestions(current, hasInputText, hostBeforeCursor)
            }
        }
        val fixedArabicInitialRow = lang == Lang.AR && !hasInputText && activePanel == null &&
            !clipboardSearchActive && !googleSearchUiActive &&
            rawCandidates == ArabicStartupSuggestionPolicy.INITIAL_ROW
        val candidates = if (fixedArabicInitialRow) rawCandidates else exclusionPolicy.filterSuggestions(rawCandidates)
        v.render(current, layout, shift, enterLabel(), lang, candidates, visibleClipboardRows(),
            recentEmojis.toList(), quranHistory.toList(), translationDraft, translationSelectionStart, translationSelectionEnd,
            translationStatus, dictationActive, dictationTarget, harakatPopupOpen = harakat,
            chineseSuggestionsHasMore = chineseSuggestionHasMore,
            apiKeys = cachedTranslationApiKeySummaries,
            apiKeyStatus = translationApiKeyStatus,
            apiFreeTierAcknowledged = cachedApiFreeTierAcknowledged
                ?: localPrefs.getBoolean("translation_api_free_tier_ack_v1", false)
                    .also { cachedApiFreeTierAcknowledged = it },
            translationGeminiApiKeys = cachedGeminiTranslationApiKeySummaries,
            translationGroqApiKeys = cachedGroqTranslationApiKeySummaries,
            translationApiProvider = selectedTranslationApiProvider(),
            aiKeys = cachedAiApiKeySummaries,
            aiGeminiKeys = cachedGeminiAiApiKeySummaries,
            aiGroqKeys = cachedGroqAiApiKeySummaries,
            aiKeyStatus = aiApiKeyStatus,
            aiProvider = selectedAiProvider(),
            aiAnswer = aiAnswerText,
            aiAnswerStatus = aiAnswerStatus,
            aiSearchEntryPointHtml = aiSearchEntryPointHtml,
            aiRequestInFlight = aiRequestInFlight,
            aiStyle = aiAnswerStyle,
            aiTargetWordCount = aiTargetWordCount,
            aiKeyboardVisible = aiKeyboardVisible,
            voiceTranscriptionProvider = selectedVoiceProvider().storedValue,
            voiceGroqApiKeys = cachedGroqVoiceApiKeys,
            voiceGeminiApiKeys = cachedGeminiVoiceApiKeys,
            voiceCloudflareApiKeys = cachedCloudflareVoiceApiKeys,
            voiceDeepgramApiKeys = cachedDeepgramVoiceApiKeys,
            voiceTranscriptionStatus = voiceSettingsStatus,
            clipboardSuggestion = clipboardSuggestionState.visibleText?.takeUnless(exclusionPolicy::containsBlockedWord),
            hasActiveInputText = hasInputText,
            clipboardReturnPanel = clipboardReturnPanel,
            clipboardUndoPending = clipboardDeleteUndoState.isPending,
            clipboardUndoRemainingMillis = clipboardDeleteUndoState.remainingMillis(System.currentTimeMillis()),
            clipboardHasMore = clipboardHistoryLoaded && ClipboardHistoryDisplayPolicy.hasMore(clips, visibleClips().size),
            clipboardHistoryLoading = clipboardHistoryLoading,
            temporaryLanguageActive = temporaryReturnLanguageId != null)
        v.setGoogleSearchMode(googleSearchUiActive, searchAssistant)
        v.setPanel(activePanel)
        v.setExpandedSuggestionMode(
            active = shouldShowExpandedSuggestionToolbar(
                sevenSuggestions = current.sevenSuggestions,
                hasInputText = hasInputText,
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
        while (before.length >= requestedLength && suggestionContextMayContinueWord(before, lang)) {
            if (requestedLength >= MAX_SUGGESTION_CONTEXT_LENGTH) break
            val nextLength = minOf(requestedLength * 2, MAX_SUGGESTION_CONTEXT_LENGTH)
            val expanded = ic.getTextBeforeCursor(nextLength, 0)?.toString() ?: break
            if (expanded.length <= before.length) break
            before = expanded
            requestedLength = nextLength
        }
        return before
    }

    private fun resetChineseSuggestionPaging() {
        cancelChineseSuggestionRequest(clearResult = true)
        chineseSuggestionPage = 0
        chineseSuggestionQuery = null
        chineseSuggestionHasMore = false
        chineseSuggestionFirstPageCandidates = emptyList()
    }

    private fun cancelChineseSuggestionRequest(clearResult: Boolean) {
        chineseSuggestionRequestGeneration++
        chineseSuggestionFuture?.let { future ->
            future.cancel(true)
            (future as? Runnable)?.let(chineseSuggestionExecutor::remove)
        }
        chineseSuggestionFuture = null
        chineseSuggestionRequestKey = null
        if (clearResult) chineseSuggestionResult = null
    }

    private fun cancelPendingArabicSuggestion(clearLast: Boolean) {
        arabicSuggestionGeneration++
        arabicSuggestionFuture?.let { future ->
            future.cancel(true)
            (future as? Runnable)?.let(arabicSuggestionExecutor::remove)
        }
        arabicSuggestionFuture = null
        if (clearLast) lastAsyncArabicCandidates = emptyList()
    }

    private fun requestArabicSuggestionsAsync(
        rawBefore: String,
        preferences: KeyboardPreferences,
        hasInputText: Boolean,
        dictationActive: Boolean,
        exclusionPolicy: ArabicWordExclusionPolicy,
    ) {
        cancelPendingArabicSuggestion(clearLast = false)
        val generation = arabicSuggestionGeneration
        val engine = suggestionEngineFor(Lang.AR, preferences)
        val enabledLanguages = preferences.enabledKeyboardLanguages
        val tempReturnId = temporaryReturnLanguageId
        val task = Runnable {
            if (Thread.currentThread().isInterrupted) return@Runnable
            if (engine == null) {
                mainHandler.post {
                    if (!imeDestroyed && generation == arabicSuggestionGeneration) {
                        ensureSuggestionEngineLoading()
                    }
                }
                return@Runnable
            }
            val result = runCatching {
                val before = exclusionPolicy.removeBlockedWords(rawBefore)
                val activePrefix = suggestionPrefix(before, Lang.AR)
                val context = if (activePrefix.isEmpty()) before else before.dropLast(activePrefix.length)
                val contextWords = suggestionContextWords(context, Lang.AR)
                val previousContextKey = contextWords.lastOrNull()?.let { contextKey(listOf(it), Lang.AR) }
                val snapshot: ArabicSuggestionSnapshot
                synchronized(YamanSync.identityLock) {
                    val activePrefixes = activeDialectPrefixes(
                        contextWords, acceptedArabicSuggestionTrail, acceptedArabicPhrasePrefixes,
                    )
                    if (acceptedArabicPhrasePrefixes.isNotEmpty() && activePrefixes.isEmpty()) {
                        clearAcceptedDialectSuggestions()
                    }
                    val globalRecent = learnedRecentNextWords[
                        LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT
                    ].orEmpty().toList()
                    snapshot = ArabicSuggestionSnapshot(
                        learnedPrefixWords = if (preferences.learnWords && activePrefix.isNotEmpty()) {
                            suggestionLearningByLanguage.getValue(Lang.AR).wordsForPrefix(activePrefix)
                        } else emptyList(),
                        learnedNextWords = if (preferences.learnWords) {
                            buildMap {
                                suggestionContextKeys(contextWords, Lang.AR).forEach { key ->
                                    learnedNextWords[key]?.let { put(key, it.toMap()) }
                                }
                            }
                        } else emptyMap(),
                        learnedRecentNextWords = if (preferences.learnWords) {
                            buildMap {
                                put(LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT, globalRecent)
                                suggestionContextKeys(contextWords, Lang.AR).forEach { key ->
                                    learnedRecentNextWords[key]?.let { put(key, it.toList()) }
                                }
                            }
                        } else emptyMap(),
                        learnedRecentWords = if (preferences.learnWords) globalRecent else emptyList(),
                        suppressed = suggestionSuppression.hiddenCandidates() +
                            suggestionAttemptSuppression.suppressedCandidates(Lang.AR, activePrefix, null),
                        activePrefixes = activePrefixes,
                        favoritePhrases = if (preferences.learnWords) favoritePhrasesSnapshot() else emptyMap(),
                        dialectProfile = if (preferences.learnWords) dialectProfileSnapshot() else emptyMap(),
                    )
                }
                val limit = if (preferences.sevenSuggestions) 7 else if (!hasInputText) 4 else defaultSuggestionCount(Lang.AR)
                val wordSuggestions = if (TemporaryLanguagePolicy.isFullyActive(
                        Lang.AR.id, enabledLanguages, tempReturnId,
                    )
                ) {
                    SuggestionEngine.arabicPrefixRuleEnabled = preferences.arabicPrefixRule
                    SuggestionEngine.arabicEnabledDialects = preferences.arabicDialects
                    exclusionPolicy.filterSuggestions(
                        engine.orderByRecency(engine.suggest(
                            prefix = activePrefix,
                            beforeWord = context,
                            learned = emptyMap(),
                            enabled = preferences.learnWords,
                            learnedNextWords = snapshot.learnedNextWords,
                            language = Lang.AR,
                            learnedRecentNextWords = snapshot.learnedRecentNextWords,
                            learnedRecentWords = snapshot.learnedRecentWords,
                            personalArabicPhrases = snapshot.favoritePhrases,
                            acceptedDialectPrefixes = snapshot.activePrefixes,
                            dialectProfile = snapshot.dialectProfile,
                            maxSuggestions = limit,
                            suppressedCandidates = snapshot.suppressed,
                            learnedPrefixWords = snapshot.learnedPrefixWords,
                        ), activePrefix, context, Lang.AR, snapshot.learnedRecentNextWords,
                            snapshot.learnedPrefixWords, limit, snapshot.suppressed),
                    )
                } else emptyList()
                val emojiContext = EmojiContextSuggestions.context(before, Lang.AR)
                val emojiSuggestions = EmojiContextSuggestions.suggest(
                    context = emojiContext,
                    language = Lang.AR,
                    learned = if (preferences.learnWords) learnedEmojiContextsByLanguage.getValue(Lang.AR) else emptyMap(),
                )
                val quranMuqattaatSuggestion = if (!dictationActive) {
                    QuranMuqattaatSuggestionPolicy.suggestionFor(activePrefix, preferences.quranTextStyle)
                } else null
                val previousWordEmojis = if (activePrefix.isEmpty()) {
                    EmojiTapPolicy.previousWord(before)?.let {
                        EmojiKeywordSuggestions.current?.suggestFor(it)
                    }.orEmpty()
                } else emptyList()
                val extras = listOfNotNull(quranMuqattaatSuggestion) + previousWordEmojis + emojiSuggestions
                val filledWords = if (TemporaryLanguagePolicy.isFullyActive(
                        Lang.AR.id, enabledLanguages, tempReturnId,
                    )
                ) {
                    exclusionPolicy.filterSuggestions(
                        engine.fillSuggestions(
                            wordSuggestions, activePrefix, context, Lang.AR,
                            limit - extras.size, snapshot.suppressed,
                        ),
                    )
                } else wordSuggestions
                val limited = EmojiSuggestionBounds.limit(
                    (listOfNotNull(quranMuqattaatSuggestion) + filledWords +
                        previousWordEmojis + emojiSuggestions).distinct(),
                )
                val combined = synchronized(YamanSync.identityLock) {
                    limited
                        .filterNot(suggestionSuppression::isSuppressed)
                        .filterNot {
                            suggestionAttemptSuppression.isSuppressed(it, Lang.AR, activePrefix, null)
                        }
                }.take(limit)
                exclusionPolicy.filterSuggestions(SharedSuggestionPolicy.filterSuggestions(combined))
            }.getOrElse { failure ->
                android.util.Log.w("YamanIME", "Arabic suggestions could not be prepared", failure)
                return@Runnable
            }
            if (Thread.currentThread().isInterrupted) return@Runnable
            mainHandler.post {
                if (imeDestroyed || generation != arabicSuggestionGeneration) return@post
                arabicSuggestionFuture = null
                if (lang != Lang.AR || activePanel != null || clipboardSearchActive ||
                    googleSearchUiActive || symbols
                ) return@post
                lastAsyncArabicCandidates = result
                root?.updateSuggestionsOnly(
                    candidates = result,
                    hasActiveInputText = hasInputText,
                    expanded = shouldShowExpandedSuggestionToolbar(
                        sevenSuggestions = preferences.sevenSuggestions,
                        hasInputText = hasInputText,
                        candidateCount = result.size,
                    ) && !googleSearchUiActive && !suggestionToolbarDismissed,
                )
            }
        }
        arabicSuggestionFuture = arabicSuggestionExecutor.submit(task)
    }

    private fun resetOptionalSuggestionState() {
        progressiveOptionalSuggestionCandidates.reset()
        resetChineseSuggestionPaging()
    }

    private fun suggestionEngineFor(
        language: Lang,
        preferences: KeyboardPreferences,
    ): SuggestionEngine? {
        // المؤقتة تعمل كالمفعّلة في الاقتراحات دون أن تُحفظ مفعّلة.
        val enabledLanguages = preferences.enabledKeyboardLanguages.toSet() +
            if (temporaryReturnLanguageId != null && language == lang) setOf(language.id)
            else emptySet()
        return SuggestionEngine.forLanguage(language, enabledLanguages, suggestionEngine)
            ?: SuggestionEngine.forLanguage(language, enabledLanguages, optionalSuggestionEngine)
    }

    private fun activeJapaneseRomajiQuery(before: String, translationInputActive: Boolean): String? {
        if (lang != Lang.JA) return null
        val rendered = if (translationInputActive) translationJapaneseRenderedText else japaneseRenderedText
        if (rendered.isEmpty() || !before.endsWith(rendered) || JapaneseScriptPolicy.isHiraganaReading(rendered)) return null
        return if (translationInputActive) translationJapaneseRomajiComposer.rawInput
        else japaneseRomajiComposer.rawInput
    }

    private fun currentSuggestions(
        prefs: KeyboardPreferences,
        hasInputText: Boolean = hasNonEmptyActiveInput(),
        prefetchedHostBeforeCursor: String? = null,
    ): List<String> {
        if (symbols || prefs.fontSize < 1 || activePanel == "quran") return emptyList()
        val aiPromptActive = activePanel == "ai"
        val translationInputActive = activePanel == "translate" &&
            (root?.translationInputFocused == true || root?.translationPanelOpen != true)
        val rawBefore = when {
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
                // القراءة المشتركة من refresh تكفي إلا إن امتلأت
                // وكلمة طويلة قد تستمر قبلها، فتوسّع كما كانت.
                val prefetched = prefetchedHostBeforeCursor
                if (prefetched != null && prefetched.length < 120) prefetched
                else suggestionTextBeforeCursor(ic)
            }
        }
        if (!aiPromptActive && !translationInputActive) unsentDraft = rawBefore
        val before = ArabicWordExclusionPolicyProvider.current().removeBlockedWords(rawBefore)
        val japaneseRomajiPrefix = activeJapaneseRomajiQuery(before, translationInputActive)
        val japaneseSuggestionQuery = if (lang == Lang.JA && !translationInputActive && !aiPromptActive) japaneseSuggestionInputState.query(before) else null
        val activePrefix = japaneseRomajiPrefix ?: japaneseSuggestionQuery?.prefix ?: suggestionPrefix(before, lang)
        val initialSuggestionRow = !hasInputText
        val activeChineseQuery = if (lang == Lang.ZH) ChinesePinyinIndex.canonicalInputKey(activePrefix) else null
        if (activeChineseQuery != chineseSuggestionQuery) {
            cancelChineseSuggestionRequest(clearResult = true)
            chineseSuggestionPage = 0
            chineseSuggestionQuery = activeChineseQuery
            chineseSuggestionHasMore = false
            chineseSuggestionFirstPageCandidates = emptyList()
        }
        val suggestionResolution = ArabicStartupSuggestionPolicy.resolve(
            language = lang,
            hasInputText = hasInputText,
            isNormalKeyboard = activePanel == null && !googleSearchUiActive && !clipboardSearchActive,
        ) {
            suggestionsForText(
                before,
                prefs,
                maxSuggestions = if (translationInputActive || aiPromptActive) 4 else null,
                hasInputText = hasInputText,
                japaneseRomajiPrefix = japaneseRomajiPrefix,
                japaneseSuggestionQuery = japaneseSuggestionQuery,
                alreadySanitized = true,
            )
        }
        if (suggestionResolution.usedFixedInitialRow) return suggestionResolution.candidates
        val wordSuggestions = orderByRecentUse(
            suggestionResolution.candidates,
            before,
            activePrefix,
            prefs,
            limit = when {
                translationInputActive || aiPromptActive || !hasInputText -> 4
                prefs.sevenSuggestions || lang == Lang.ZH -> 7
                else -> 4
            },
        )
        if (translationInputActive) return suggestionEngineFor(lang, prefs)?.fillSuggestions(
            wordSuggestions, activePrefix, before.dropLast(activePrefix.length.coerceAtMost(before.length)),
            lang, 4, suggestionSuppression.hiddenCandidates(),
        ) ?: wordSuggestions
        val emojiContext = EmojiContextSuggestions.context(before, lang)
        val emojiSuggestions = EmojiContextSuggestions.suggest(
            context = emojiContext,
            language = lang,
            learned = if (prefs.learnWords) learnedEmojiContextsByLanguage.getValue(lang) else emptyMap(),
        )
        val japaneseReadingMatcher: ((String, String) -> Boolean)? = if (lang == Lang.JA) {
            suggestionEngineFor(lang, prefs)?.let { engine ->
                { candidate, typedPrefix -> engine.japaneseReadingMatches(candidate, typedPrefix) }
            }
        } else null
        val quranMuqattaatSuggestion = if (lang == Lang.AR && activePanel == null && !dictationActive) {
            QuranMuqattaatSuggestionPolicy.suggestionFor(activePrefix, prefs.quranTextStyle)
        } else null
        // بعد المسافة أو نقر الكلمة يبقى إيموجي الكلمة السابقة ظاهراً
        // في الشريط، فيمن 🇾🇪 وضحك 😂، ونقره يدرجه بعد الفراغ.
        val previousWordEmojis = if (lang == Lang.AR && activePrefix.isEmpty()) {
            EmojiTapPolicy.previousWord(before)?.let {
                EmojiKeywordSuggestions.current?.suggestFor(it)
            }.orEmpty()
        } else {
            emptyList()
        }
        // حد صارم: إيموجيان على الأكثر في الشريط، فلا يزاحم الإيموجي
        // الأزرار ولا يلتصق بها، ويختفي عند أول حرف جديد.
        // الحقل الفارغ يعرض صفاً واحداً من أربعة، فلا يختفي الأحدث في صف غير ظاهر.
        val barLimit = when {
            aiPromptActive || initialSuggestionRow -> 4
            prefs.sevenSuggestions || lang == Lang.ZH -> 7
            else -> defaultSuggestionCount(lang)
        }
        val extrasCount = (listOfNotNull(quranMuqattaatSuggestion) + previousWordEmojis + emojiSuggestions).size
        val filledWords = suggestionEngineFor(lang, prefs)?.fillSuggestions(
            wordSuggestions,
            activePrefix,
            before.dropLast(activePrefix.length.coerceAtMost(before.length)),
            lang,
            barLimit - extrasCount,
            suggestionSuppression.hiddenCandidates(),
        ) ?: wordSuggestions
        // الكلمات قبل الإيموجي حتى يبقى الأحدث استخداماً في الوسط.
        val candidates = EmojiSuggestionBounds.limit(
            (listOfNotNull(quranMuqattaatSuggestion) + filledWords +
                previousWordEmojis + emojiSuggestions).distinct(),
        )
            .filterNot(suggestionSuppression::isSuppressed)
            .filterNot {
                suggestionAttemptSuppression.isSuppressed(it, lang, activePrefix, japaneseReadingMatcher)
            }
            .take(barLimit)
        return SharedSuggestionPolicy.filterSuggestions(candidates)
    }

    private fun orderByRecentUse(
        current: List<String>,
        before: String,
        prefix: String,
        prefs: KeyboardPreferences,
        limit: Int,
    ): List<String> {
        if (!prefs.learnWords || !TemporaryLanguagePolicy.isFullyActive(
                lang.id, prefs.enabledKeyboardLanguages, temporaryReturnLanguageId,
            )
        ) return current
        // صفحات الصينية التالية تُعرض كما هي.
        if (lang == Lang.ZH && chineseSuggestionPage > 0) return current
        val engine = suggestionEngineFor(lang, prefs) ?: return current
        val context = before.dropLast(prefix.length.coerceAtMost(before.length))
        return synchronized(YamanSync.identityLock) {
            engine.orderByRecency(
                current, prefix, context, lang, learnedRecentNextWords,
                if (prefix.isEmpty()) emptyList() else suggestionLearningByLanguage.getValue(lang).wordsForPrefix(prefix),
                limit, suggestionSuppression.hiddenCandidates(),
            )
        }
    }

    private fun cancelClipboardSearchSuggestionUpdate() {
        clipboardSearchSuggestionGeneration++
        clipboardSearchSuggestionUpdate?.let(mainHandler::removeCallbacks)
        clipboardSearchSuggestionUpdate = null
    }

    private fun scheduleClipboardSearchSuggestionUpdate(query: String) {
        cancelClipboardSearchSuggestionUpdate()
        val generation = clipboardSearchSuggestionGeneration
        val update = Runnable {
            if (generation != clipboardSearchSuggestionGeneration) return@Runnable
            clipboardSearchSuggestionUpdate = null
            if (imeDestroyed || !clipboardSearchActive || activePanel != "clip") return@Runnable
            val suggestions = clipboardSuggestionsForQuery(query)
            clipboardSearchSuggestions = suggestions
            root?.updateClipboardSearchSuggestions(
                ArabicWordExclusionPolicyProvider.current().filterSuggestions(suggestions),
            )
        }
        clipboardSearchSuggestionUpdate = update
        mainHandler.postDelayed(update, clipboardSearchSuggestionDelayMillis)
    }

    private fun clipboardSuggestionsForQuery(query: String): List<String> {
        val searchPrefs = prefs.copy(sevenSuggestions = true)
        return ClipboardSearchPolicy.suggestions(
            suggestionsForText(
                query,
                searchPrefs,
                maxSuggestions = ClipboardSearchPolicy.SUGGESTION_LIMIT,
                hasInputText = query.isNotBlank(),
            ),
        )
    }

    // العربية بالمعجم الوظيفي: لقطة صغيرة تحت القفل (مرشحو البادئة
    // المفهرسون وسياق الكلمة السابقة والمحذوفات) ثم الحساب كله خارج
    // القفل، فحفظ الخلفية أو تعلمها لا يوقف تحديث الاقتراحات. بقية
    // اللغات تبقى على المسار القديم نفسه.
    private fun suggestionsForText(
        before: String,
        prefs: KeyboardPreferences,
        maxSuggestions: Int? = null,
        hasInputText: Boolean? = null,
        japaneseRomajiPrefix: String? = null,
        japaneseSuggestionQuery: JapaneseSuggestionQuery? = null,
        alreadySanitized: Boolean = false,
    ): List<String> {
        if (lang != Lang.AR || ArabicFunctionLexicon.current == null) {
            return synchronized(YamanSync.identityLock) {
                suggestionsForTextLocked(
                    before, prefs, maxSuggestions, hasInputText,
                    japaneseRomajiPrefix, japaneseSuggestionQuery,
                    alreadySanitized = alreadySanitized,
                )
            }
        }
        val safeBefore = if (alreadySanitized) before else ArabicWordExclusionPolicyProvider.current().removeBlockedWords(before)
        val prefix = suggestionPrefix(safeBefore, lang)
        val context = if (prefix.isEmpty()) safeBefore else safeBefore.dropLast(prefix.length)
        val contextWords = suggestionContextWords(context, lang)
        val previousContextKey = contextWords.lastOrNull()?.let { contextKey(listOf(it), lang) }
        val snapshot = synchronized(YamanSync.identityLock) {
            val activePrefixes = activeDialectPrefixes(
                contextWords, acceptedArabicSuggestionTrail, acceptedArabicPhrasePrefixes,
            )
            if (acceptedArabicPhrasePrefixes.isNotEmpty() && activePrefixes.isEmpty()) {
                clearAcceptedDialectSuggestions()
            }
            val globalRecent = learnedRecentNextWords[
                LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT
            ].orEmpty().toList()
            ArabicSuggestionSnapshot(
                learnedPrefixWords = if (prefs.learnWords && prefix.isNotEmpty()) {
                    suggestionLearningByLanguage.getValue(Lang.AR).wordsForPrefix(prefix)
                } else emptyList(),
                learnedNextWords = if (prefs.learnWords) {
                    buildMap {
                        suggestionContextKeys(contextWords, Lang.AR).forEach { key ->
                            learnedNextWords[key]?.let { put(key, it.toMap()) }
                        }
                    }
                } else emptyMap(),
                learnedRecentNextWords = if (prefs.learnWords) {
                    buildMap {
                        put(LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT, globalRecent)
                        suggestionContextKeys(contextWords, Lang.AR).forEach { key ->
                            learnedRecentNextWords[key]?.let { put(key, it.toList()) }
                        }
                    }
                } else emptyMap(),
                learnedRecentWords = if (prefs.learnWords) globalRecent else emptyList(),
                suppressed = suggestionSuppression.hiddenCandidates() +
                    suggestionAttemptSuppression.suppressedCandidates(lang, prefix, null),
                activePrefixes = activePrefixes,
                favoritePhrases = if (prefs.learnWords) favoritePhrasesSnapshot() else emptyMap(),
                dialectProfile = if (prefs.learnWords) dialectProfileSnapshot() else emptyMap(),
            )
        }
        return suggestionsForTextLocked(
            safeBefore, prefs, maxSuggestions, hasInputText,
            japaneseRomajiPrefix, japaneseSuggestionQuery, snapshot,
            alreadySanitized = true,
            precomputedPrefix = prefix,
            precomputedContext = context,
            precomputedContextWords = contextWords,
        )
    }

    private fun suggestionsForTextLocked(
        before: String,
        prefs: KeyboardPreferences,
        maxSuggestions: Int? = null,
        hasInputText: Boolean? = null,
        japaneseRomajiPrefix: String? = null,
        japaneseSuggestionQuery: JapaneseSuggestionQuery? = null,
        arabicSnapshot: ArabicSuggestionSnapshot? = null,
        alreadySanitized: Boolean = false,
        precomputedPrefix: String? = null,
        precomputedContext: String? = null,
        precomputedContextWords: List<String>? = null,
    ): List<String> {
        if (arabicSnapshot != null && ArabicFunctionLexicon.current == null) {
            return synchronized(YamanSync.identityLock) {
                suggestionsForTextLocked(
                    before, prefs, maxSuggestions, hasInputText,
                    japaneseRomajiPrefix, japaneseSuggestionQuery,
                    alreadySanitized = alreadySanitized,
                )
            }
        }
        // المؤقتة بكامل صلاحيات المفعّلة: اقتراحاتها تعمل كأنها مفعّلة.
        if (!TemporaryLanguagePolicy.isFullyActive(
                lang.id, prefs.enabledKeyboardLanguages, temporaryReturnLanguageId,
            )
        ) return emptyList()
        val exclusionPolicy = ArabicWordExclusionPolicyProvider.current()
        val safeBefore = if (alreadySanitized) before else exclusionPolicy.removeBlockedWords(before)
        val prefix = precomputedPrefix ?: japaneseSuggestionQuery?.prefix ?: suggestionPrefix(safeBefore, lang)
        val lookupPrefix = japaneseRomajiPrefix ?: prefix
        val context = precomputedContext ?: japaneseSuggestionQuery?.contextBefore
            ?: if (prefix.isEmpty()) safeBefore else safeBefore.dropLast(prefix.length)
        val contextWords = precomputedContextWords ?: suggestionContextWords(context, lang)
        val activePrefixes = arabicSnapshot?.activePrefixes ?: activeDialectPrefixes(
            contextWords, acceptedArabicSuggestionTrail, acceptedArabicPhrasePrefixes,
        )
        if (arabicSnapshot == null && acceptedArabicPhrasePrefixes.isNotEmpty() &&
            activePrefixes.isEmpty()
        ) clearAcceptedDialectSuggestions()
        val chineseContext = if (lang == Lang.ZH && activePanel == null && prefix.isEmpty()) {
            pendingChineseContext?.takeIf { safeBefore.endsWith(it) }
        } else null
        val initialSuggestionsRow = hasInputText?.not() ?: (
            prefix.isEmpty() && contextWords.isEmpty() && chineseContext == null
        )
        val limit = if (lang == Lang.ZH && activePanel == null) 7 else
            maxSuggestions ?: if (initialSuggestionsRow) 4 else if (prefs.sevenSuggestions) 7 else defaultSuggestionCount(lang)
        val engine = suggestionEngineFor(lang, prefs)
        val japaneseReadingMatcher: ((String, String) -> Boolean)? = if (lang == Lang.JA) {
            { candidate, typedPrefix ->
                engine?.japaneseReadingMatches(candidate, typedPrefix) == true
            }
        } else null
        if (lang == Lang.ZH && activePanel == null && chineseContext != null) {
            return if (prefs.learnWords) {
                chinesePinyinLearning.suggestionsForContext(chineseContext, maxSuggestions = limit)
            } else {
                ChinesePinyinLearningData.defaultSuggestionsForContext(chineseContext).take(limit)
            }
        }
        if (lang == Lang.ZH && activePanel == null && initialSuggestionsRow && prefix.isEmpty()) {
            return ChinesePinyinLearningData.INITIAL_SUGGESTIONS.take(4)
        }
        if (engine == null) {
            // Register interest: a lost/failed load retries in the
            // background and refreshes the strip when it lands, instead of
            // suggestions staying empty until the service restarts.
            ensureSuggestionEngineLoading()
            return emptyList()
        }
        if (!engine.hasLanguageSuggestions(lang)) ensureSuggestionEngineLoading()
        val suppressed = arabicSnapshot?.suppressed
            ?: (suggestionSuppression.hiddenCandidates() +
                suggestionAttemptSuppression.suppressedCandidates(
                    lang, lookupPrefix, japaneseReadingMatcher,
                ))
        val suppressedIdentities = suppressed.mapTo(hashSetOf()) { suggestionIdentityKey(it, lang) }
        SuggestionEngine.arabicPrefixRuleEnabled = prefs.arabicPrefixRule
        SuggestionEngine.arabicEnabledDialects = prefs.arabicDialects
        val personalChineseWords = if (prefs.learnWords && lang == Lang.ZH && activePanel != "ai") {
            chinesePinyinLearning.wordsFor(prefix)
        } else emptyList()
        if (lang == Lang.ZH && prefix.isNotEmpty() && activePanel == null) {
            val pageSize = 7
            val isFirstPage = chineseSuggestionPage == 0
            val pageSuppressed = suppressed
            val offset = chineseSuggestionPage * pageSize
            val learnedSnapshot = if (prefs.learnWords) learnedWords.toMap() else emptyMap()
            val personalSnapshot = personalChineseWords.toList()
            val requestKey = ChineseSuggestionRequestKey(
                prefix = prefix,
                context = context,
                page = chineseSuggestionPage,
                pageSize = pageSize,
                learnEnabled = prefs.learnWords,
                learnedHash = learnedSnapshot.hashCode(),
                suppressedHash = pageSuppressed.hashCode(),
                personalWordsHash = personalSnapshot.hashCode(),
                engineIdentity = System.identityHashCode(engine),
            )
            chineseSuggestionResult?.takeIf { it.key == requestKey }?.let { result ->
                chineseSuggestionHasMore = result.hasMore
                if (isFirstPage) chineseSuggestionFirstPageCandidates = result.candidates
                return result.candidates.take(limit)
            }
            requestChineseSuggestions(
                requestKey = requestKey,
                engine = engine,
                prefix = prefix,
                context = context,
                page = chineseSuggestionPage,
                offset = offset,
                pageSize = pageSize,
                limit = limit,
                learned = learnedSnapshot,
                suppressed = pageSuppressed,
                personalWords = personalSnapshot,
                exclusionPolicy = exclusionPolicy,
            )
            return emptyList()
        }
        if (lang == Lang.ZH) chineseSuggestionHasMore = false
        val arabicReuseKey = if (lang == Lang.AR && activePanel == null && maxSuggestions == null &&
            ArabicFunctionLexicon.current == null
        ) {
            val previousContextKey = contextWords.lastOrNull()?.let { contextKey(listOf(it), lang) }
            ArabicSuggestionReuseKey(
                learnWordsEnabled = prefs.learnWords,
                learnedWords = if (prefs.learnWords) learnedWords.toMap() else emptyMap(),
                learnedRecentWords = if (prefs.learnWords) {
                    learnedRecentNextWords[LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT].orEmpty().toList()
                } else emptyList(),
                learnedContextCounts = if (prefs.learnWords) {
                    previousContextKey?.let { learnedNextWords[it]?.toMap() }.orEmpty()
                } else emptyMap(),
                learnedContextRecentWords = if (prefs.learnWords) {
                    longContextWords(contextWords, lang, learnedNextWords, learnedRecentNextWords) +
                        previousContextKey?.let { learnedRecentNextWords[it]?.toList() }.orEmpty()
                } else emptyList(),
                suppressedIdentities = suppressedIdentities.toSet(),
                favoritePhrases = if (prefs.learnWords) favoriteArabicPhrases.toMap() else emptyMap(),
                acceptedDialectPrefixes = activePrefixes.map { it.toList() }.toSet(),
                dialectProfile = if (prefs.learnWords) arabicDialectProfile.toMap() else emptyMap(),
                resultLimit = limit,
                engineIdentity = System.identityHashCode(engine),
                exclusionPolicyIdentity = System.identityHashCode(exclusionPolicy),
            )
        } else null
        val reusableArabicCandidates = if (arabicReuseKey != null) {
            progressiveOptionalSuggestionCandidates.reusablePrefixCandidates(
                language = lang,
                context = context,
                prefix = lookupPrefix,
                maxSuggestions = limit,
                matchesPrefix = { candidate, typedPrefix ->
                    SharedSuggestionPolicy.containsBlockedWord(candidate).not() &&
                        !exclusionPolicy.containsBlockedWord(candidate) &&
                        suggestionIdentityKey(candidate, lang) !in suppressedIdentities &&
                        normalizeSuggestionText(candidate, lang)
                            .startsWith(normalizeSuggestionText(typedPrefix, lang))
                },
                reuseKey = arabicReuseKey,
            )
        } else null
        val remainingArabicSuggestions = reusableArabicCandidates
            ?.let { (limit - it.size).coerceAtLeast(0) } ?: limit
        val searchSuppressedCandidates = if (reusableArabicCandidates == null) {
            suppressed
        } else {
            suppressed + reusableArabicCandidates
        }
        val suggestions = if (remainingArabicSuggestions == 0) {
            emptyList()
        } else {
            exclusionPolicy.filterSuggestions(engine.suggest(
                prefix = lookupPrefix,
                beforeWord = context,
                learned = if (arabicSnapshot != null) emptyMap() else learnedWords,
                enabled = prefs.learnWords,
                learnedNextWords = arabicSnapshot?.learnedNextWords ?: learnedNextWords,
                language = lang,
                learnedRecentNextWords = arabicSnapshot?.learnedRecentNextWords
                    ?: learnedRecentNextWords,
                learnedRecentWords = arabicSnapshot?.learnedRecentWords
                    ?: learnedRecentNextWords[
                        LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT
                    ].orEmpty(),
                personalArabicPhrases = arabicSnapshot?.favoritePhrases
                    ?: if (prefs.learnWords && lang == Lang.AR) favoriteArabicPhrases else emptyMap(),
                acceptedDialectPrefixes = if (lang == Lang.AR) activePrefixes else emptySet(),
                dialectProfile = arabicSnapshot?.dialectProfile
                    ?: if (prefs.learnWords && lang == Lang.AR) arabicDialectProfile else emptyMap(),
                maxSuggestions = remainingArabicSuggestions,
                suppressedCandidates = searchSuppressedCandidates,
                personalChinesePinyinWords = personalChineseWords,
                learnedPrefixWords = arabicSnapshot?.learnedPrefixWords ?: if (
                    prefs.learnWords && lookupPrefix.isNotEmpty() && lang != Lang.ZH && lang != Lang.JA
                ) {
                    suggestionLearningByLanguage.getValue(lang).wordsForPrefix(lookupPrefix)
                } else null,
            ))
        }
        val progressive = progressiveOptionalSuggestionCandidates.apply(
            language = lang,
            context = context,
            prefix = lookupPrefix,
            candidates = suggestions,
            maxSuggestions = limit,
            matchesPrefix = { candidate, typedPrefix ->
                if (SharedSuggestionPolicy.containsBlockedWord(candidate) ||
                    suggestionIdentityKey(candidate, lang) in suppressedIdentities
                ) return@apply false
                when (lang) {
                    Lang.ZH -> engine.chinesePinyinMatchesSuggestion(candidate, typedPrefix)
                    Lang.JA -> engine.japaneseReadingMatches(candidate, typedPrefix)
                    else -> normalizeSuggestionText(candidate, lang).startsWith(normalizeSuggestionText(typedPrefix, lang))
                }
            },
            rank = { candidate, typedPrefix ->
                if (lang == Lang.ZH && engine.isExactChinesePinyinSyllable(candidate, typedPrefix)) 0 else 1
            },
            reuseKey = arabicReuseKey,
        )
        return progressive.take(limit)
    }

    private fun requestChineseSuggestions(
        requestKey: ChineseSuggestionRequestKey,
        engine: SuggestionEngine,
        prefix: String,
        context: String,
        page: Int,
        offset: Int,
        pageSize: Int,
        limit: Int,
        learned: Map<String, Int>,
        suppressed: Set<String>,
        personalWords: List<String>,
        exclusionPolicy: ArabicWordExclusionPolicy,
    ) {
        if (chineseSuggestionResult?.key == requestKey || chineseSuggestionRequestKey == requestKey) return
        cancelChineseSuggestionRequest(clearResult = false)
        val generation = chineseSuggestionRequestGeneration
        chineseSuggestionRequestKey = requestKey
        val suppressedIdentities = suppressed.mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.ZH) }
        val task = Runnable {
            val result = runCatching {
                engine.suggestChinesePage(
                    input = prefix,
                    offset = offset,
                    pageSize = pageSize,
                    learned = learned,
                    suppressedCandidates = suppressed,
                    personalWords = personalWords,
                )
            }.getOrElse { failure ->
                android.util.Log.w("YamanIME", "Chinese suggestions could not be prepared", failure)
                ChinesePinyinSuggestionPage(emptyList(), false)
            }
            if (Thread.currentThread().isInterrupted) return@Runnable
            mainHandler.post {
                if (imeDestroyed || generation != chineseSuggestionRequestGeneration ||
                    chineseSuggestionRequestKey != requestKey
                ) return@post
                chineseSuggestionFuture = null
                chineseSuggestionRequestKey = null
                chineseSuggestionHasMore = result.hasMore
                val candidates = if (page == 0) {
                    val progressive = progressiveOptionalSuggestionCandidates.apply(
                        language = Lang.ZH,
                        context = context,
                        prefix = prefix,
                        candidates = result.candidates,
                        maxSuggestions = pageSize,
                        matchesPrefix = { candidate, typedPrefix ->
                            if (SharedSuggestionPolicy.containsBlockedWord(candidate) ||
                                suggestionIdentityKey(candidate, Lang.ZH) in suppressedIdentities
                            ) false else engine.chinesePinyinMatchesSuggestion(candidate, typedPrefix)
                        },
                        rank = { candidate, typedPrefix ->
                            if (engine.isExactChinesePinyinSyllable(candidate, typedPrefix)) 0 else 1
                        },
                    )
                    exclusionPolicy.filterSuggestions(progressive).take(limit)
                } else {
                    exclusionPolicy.filterSuggestions(result.candidates).take(limit)
                }
                if (page == 0) chineseSuggestionFirstPageCandidates = candidates
                chineseSuggestionResult = ChineseSuggestionResult(requestKey, candidates, result.hasMore)
                refresh()
            }
        }
        chineseSuggestionFuture = chineseSuggestionExecutor.submit(task)
    }

    private fun acceptSuggestion(word: String) {
        val exclusionPolicy = ArabicWordExclusionPolicyProvider.current()
        if (exclusionPolicy.containsBlockedWord(word)) return
        resetJapaneseComposition()
        resetKoreanComposition()
        profanityReminderVisible = false
        suggestionAttemptSuppression.resetAttempt()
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
        val japaneseQuery = if (lang == Lang.JA) japaneseSuggestionInputState.query(before) else null
        val prefix = japaneseQuery?.prefix ?: suggestionPrefix(before, lang)
        val activeChineseContinuation = if (lang == Lang.ZH && activePanel == null) {
            val contextBeforePinyin = if (prefix.isEmpty()) before else before.dropLast(prefix.length)
            pendingChinesePinyinSelection?.takeIf { contextBeforePinyin.trimEnd().endsWith(it.character) }
        } else null
        val contextBeforePinyin = if (prefix.isEmpty()) before else before.dropLast(prefix.length)
        val activeChineseContext = if (lang == Lang.ZH && activePanel == null) {
            pendingChineseContext?.takeIf { contextBeforePinyin.trimEnd().endsWith(it) }
        } else null
        val preferredNext = activeChineseContinuation?.takeIf { prefix.isEmpty() && prefs.learnWords }
            ?.let { chinesePinyinLearning.preferredNextSyllable(it.inputKey) }
        val isChineseContinuationWord = activeChineseContinuation != null && prefix.isEmpty() &&
            word.startsWith(activeChineseContinuation.character) && word.codePointCount(0, word.length) > 1
        val plan = if (lang == Lang.JA && japaneseQuery != null) {
            suggestionReplacementPlan(before, after, word, lang, japaneseQuery)
        } else if (isChineseContinuationWord) {
            val selection = activeChineseContinuation!!
            chineseContinuationReplacementPlan(before, selection.character, word)
                ?: suggestionReplacementPlan(before, after, word, lang)
        } else suggestionReplacementPlan(before, after, word, lang)
        ic.beginBatchEdit()
        try {
            val cursor = hostSelectionStart
            val replacedComposingRegion = plan.prefixLength > 0 &&
                hostSelectionStart == hostSelectionEnd && cursor >= plan.prefixLength &&
                ic.setComposingRegion(cursor - plan.prefixLength, cursor)
            if (plan.prefixLength > 0 && !replacedComposingRegion &&
                !ic.deleteSurroundingText(plan.prefixLength, 0)) return
            // المسافة التلقائية بعد الاقتراح إدراج مستقل بعد الكلمة،
            // لا داخل نص الاستبدال نفسه حتى لا يبتلعها المحرر.
            val (suggestionText, trailingSpace) = splitSuggestionTrailingSpace(plan.textToCommit)
            if (!ic.commitText(suggestionText, 1)) return
            if (trailingSpace) ic.commitText(" ", 1)
        } finally {
            ic.endBatchEdit()
        }
        val acceptedLanguage = lang
        if (acceptedLanguage == Lang.AR) {
            val acceptedIdentity = suggestionIdentityKey(word, Lang.AR)
            cancelPendingArabicSuggestion(clearLast = false)
            lastAsyncArabicCandidates = lastAsyncArabicCandidates.filterNot {
                suggestionIdentityKey(it, Lang.AR) == acceptedIdentity
            }
        }
        runCatching {
            learningExecutor.execute {
                remember(word, plan.contextBefore, language = acceptedLanguage, checkSensitive = false)
                rememberCharacterChoice(word, plan.contextBefore, acceptedLanguage)
            }
        }.onFailure {
            remember(word, plan.contextBefore, language = acceptedLanguage, checkSensitive = false)
            rememberCharacterChoice(word, plan.contextBefore, acceptedLanguage)
        }
        if (lang == Lang.JA) japaneseSuggestionInputState.recordAccepted(plan.contextBefore, word)
        if (lang == Lang.ZH) {
            rememberChinesePinyinSelection(
                word = word,
                pinyinInput = prefix,
                continuation = activeChineseContinuation,
                preferredNext = preferredNext,
                selectedContext = activeChineseContext,
            )
        } else {
            pendingChinesePinyinSelection = null
            pendingChineseContext = null
        }
        noteAcceptedDialectSuggestion(word, exclusionPolicy.removeBlockedWords(plan.contextBefore))
        shift = ShiftState.OFF; autoCap(); activePanel = null
    }

    private fun rememberCharacterChoice(word: String, contextBefore: String, language: Lang) {
        if (language != Lang.ZH && language != Lang.JA) return
        synchronized(YamanSync.identityLock) {
            if (!prefs.learnWords || suggestionSuppression.isSuppressed(word)) return
            if (!suggestionLearningByLanguage.getValue(language).rememberChoice(word, contextBefore)) return
            persistLearnedWords(language)
        }
    }

    private fun rememberChinesePinyinSelection(
        word: String,
        pinyinInput: String,
        continuation: ChinesePinyinSelection?,
        preferredNext: ChinesePinyinNextChoice?,
        selectedContext: String?,
    ) {
        val engine = suggestionEngineFor(Lang.ZH, prefs)
        val canLearn = prefs.learnWords && !isSensitiveInput()
        val followingSelection = if (continuation != null && pinyinInput.isEmpty() && isSingleHanCharacter(word)) {
            chineseFollowingSelection(engine, continuation, word, preferredNext)
        } else null
        var changed = false
        if (canLearn) {
            if (pinyinInput.isNotBlank()) changed = chinesePinyinLearning.rememberChoice(pinyinInput, word) || changed
            val context = selectedContext ?: continuation?.character
            if (context != null && isSingleHanCharacter(word)) chinesePinyinLearning.rememberContextChoice(context, word)

        }
        if (changed) persistChinesePinyinLearning()

        val lastHanziIndex = word.codePointCount(0, word.length) - 1
        val nextContextCharacter = if (lastHanziIndex >= 0 && isLearnableSuggestionWord(word, Lang.ZH)) {
            chineseCharacterAt(word, lastHanziIndex)
        } else null
        pendingChineseContext = if (nextContextCharacter != null &&
            !SharedSuggestionPolicy.containsBlockedWord(word) &&
            !ArabicWordExclusionPolicyProvider.current().isBlockedWord(word)
        ) nextContextCharacter else null

        pendingChinesePinyinSelection = when {
            pinyinInput.isNotBlank() && isSingleHanCharacter(word) -> {
                val syllable = engine?.selectedChinesePinyinSyllable(word, pinyinInput)
                val inputKey = ChinesePinyinIndex.canonicalInputKey(pinyinInput)
                if (syllable != null && inputKey != null) ChinesePinyinSelection(word, inputKey, syllable) else null
            }
            continuation != null && pinyinInput.isEmpty() && isSingleHanCharacter(word) -> followingSelection
            else -> null
        }
    }

    private fun finishChineseLearningSentence() {
        if (!prefs.learnWords || isSensitiveInput()) {
            chinesePinyinLearning.discardPendingSentence()
            return
        }
        if (chinesePinyinLearning.completeSentence()) persistChinesePinyinLearning()
    }

    private fun chineseFollowingSelection(
        engine: SuggestionEngine?,
        continuation: ChinesePinyinSelection,
        word: String,
        preferredNext: ChinesePinyinNextChoice?,
    ): ChinesePinyinSelection? {
        val preferred = preferredNext?.takeIf { it.character == word }
        val preferredSyllable = preferred?.let { engine?.selectedChinesePinyinSyllable(word, it.pinyinKey) }
        val syllable = preferredSyllable ?: engine?.chinesePinyinFollowingSyllable(
            continuation.character, continuation.syllable, word,
        ) ?: return null
        val rawInputKey = if (preferredSyllable != null && preferred != null) preferred.pinyinKey else {
            syllable.letters + syllable.tone.takeIf { it in 1..5 }?.toString().orEmpty()
        }
        val inputKey = ChinesePinyinIndex.canonicalInputKey(rawInputKey) ?: return null
        return ChinesePinyinSelection(word, inputKey, syllable)
    }

    private fun chineseCharacterAt(word: String, index: Int): String? {
        val codePointCount = word.codePointCount(0, word.length)
        if (index !in 0 until codePointCount) return null
        val start = word.offsetByCodePoints(0, index)
        val end = word.offsetByCodePoints(start, 1)
        return word.substring(start, end)
    }

    private fun acceptEmojiSuggestion(emoji: String) {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        recordEmojiChoice(before, emoji)
        // أثناء الكتابة يستبدل الإيموجي الكلمة الجارية، وبعد المسافة
        // أو نقر الكلمة يدرج بعد الفراغ دون حذفها.
        val plan = EmojiTapPolicy.plan(before, emoji)
        if (plan.deleteBeforeCursor > 0) ic.deleteSurroundingText(plan.deleteBeforeCursor, 0)
        // المسافة بعد الإيموجي إدراج مستقل كذلك، مثل الاقتراح.
        val (emojiText, trailingSpace) = splitSuggestionTrailingSpace(plan.textToCommit)
        ic.commitText(emojiText, 1)
        if (trailingSpace) ic.commitText(" ", 1)
        rememberRecentEmoji(emoji)
        shift = ShiftState.OFF
        autoCap()
        activePanel = null
    }

    /** آخر نص كُتب قبل المؤشر، لتعلّم كلمته إن أفرغ التطبيق الحقل عند الإرسال. */
    private var unsentDraft: String? = null

    private fun learnSentDraft(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, hostEmpty: Boolean) {
        if (!hostEmpty) return
        val draft = unsentDraft ?: return
        unsentDraft = null
        if (!prefs.learnWords || isSensitiveInput() ||
            !SentDraftPolicy.wasSent(draft, oldSelStart, oldSelEnd, newSelStart, newSelEnd)
        ) return
        val language = lang
        runCatching {
            learningExecutor.execute { rememberLastWordBeforeCursor(draft, language, checkSensitive = false) }
        }
    }

    private fun learnCompletedWord() {
        if (skipNextCompletedWordAfterShortcut) {
            skipNextCompletedWordAfterShortcut = false
            return
        }
        if (isSensitiveInput()) return
        val before = currentInputConnection?.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        val language = lang
        // مثل المسافة: التعلم في خلفية التعلم نفسها وبترتيبها، فلا يقف
        // حرف الترقيم أو الإدخال على تحديث الخرائط وحفظ اللهجة.
        runCatching {
            learningExecutor.execute {
                rememberLastWordBeforeCursor(before, language, checkSensitive = false)
            }
        }.onFailure {
            rememberLastWordBeforeCursor(before, language, checkSensitive = false)
        }
    }

    private fun maskCompletedWordAfterSpace(capturedBefore: String? = null): Boolean {
        if (capturedBefore == null && isSensitiveInput()) return false
        val input = currentInputConnection ?: return false
        val before = capturedBefore ?: input.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        val mask = ArabicWordExclusionPolicyProvider.current()
            .maskCompletedWordAfterSpace(before, spacePressed = true) ?: return false
        input.beginBatchEdit()
        return try {
            if (!input.deleteSurroundingText(mask.original.length, 0)) return false
            if (!input.commitText(mask.replacement, 1)) {
                input.commitText(mask.original, 1)
                return false
            }
            true
        } finally {
            input.endBatchEdit()
        }
    }

    private fun learnCompletedTranslationWord() {
        if (translationSelectionStart != translationSelectionEnd || isSensitiveInput()) return
        val cursor = translationSelectionStart.coerceIn(0, translationDraft.length)
        val before = translationDraft.substring(0, cursor)
        val language = lang
        runCatching {
            learningExecutor.execute {
                rememberLastWordBeforeCursor(before, language, checkSensitive = false)
            }
        }.onFailure {
            rememberLastWordBeforeCursor(before, language, checkSensitive = false)
        }
    }

    private fun rememberLastWordBeforeCursor(
        before: String,
        language: Lang = lang,
        checkSensitive: Boolean = true,
    ) {
        val completed = LearningPrivacyPolicy.completedWordAtCursor(before, language) ?: return
        remember(
            completed.word,
            completed.contextBefore,
            manuallyTyped = true,
            language = language,
            checkSensitive = checkSensitive,
        )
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
        for (match in languageWordRegex(lang).findAll(safeText)) {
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
    private fun isChineseSentenceEnding(text: String): Boolean = text.any { it in "。！？.!?；;" }

    private fun remember(
        word: String,
        contextBefore: String = "",
        manuallyTyped: Boolean = false,
        language: Lang = lang,
        checkSensitive: Boolean = true,
    ) {
        var persistSuppression = false
        var dialectFavoritesChanged = false
        var dialectProfileChanged = false
        synchronized(YamanSync.identityLock) {
        if (!prefs.learnWords || (checkSensitive && isSensitiveInput())) return@synchronized
        val safeWord = LearningPrivacyPolicy.sanitizeForLearning(word).trim()
        if (safeWord.isEmpty()) return@synchronized
        if (suggestionSuppression.isSuppressed(safeWord)) {
            // A deleted word is relearned only when the user writes it
            // himself, and then as a new word (its history was erased on
            // deletion). Paste, dictation and taps never revive it.
            if (!manuallyTyped) return@synchronized
            if (suggestionSuppression.clear(safeWord)) persistSuppression = true
        }
        val exclusionPolicy = ArabicWordExclusionPolicyProvider.current()
        if (exclusionPolicy.isBlockedWord(safeWord)) return@synchronized
        val safeContextBefore = exclusionPolicy.removeBlockedWords(LearningPrivacyPolicy.sanitizeForLearning(contextBefore))
        val key = safeWord.lowercase(language.locale)
        val previousRawToken = safeContextBefore.trimEnd().split(Regex("\\s+")).lastOrNull().orEmpty()
        if (!isPlainLearningText(key, language) || previousRawToken.contains('@') || previousRawToken.any { it.isDigit() }) return@synchronized
        if (language == Lang.AR) {
            val favorites = completedDialectFavorites(arabicDialectSuggestions, safeContextBefore, key)
            favorites.forEach { phrase ->
                favoriteArabicPhrases[phrase] = ((favoriteArabicPhrases[phrase] ?: 0) + 1).coerceAtMost(1000)
            }
            while (favoriteArabicPhrases.size > MAX_DIALECT_FAVORITES) {
                favoriteArabicPhrases.minByOrNull { it.value }?.key?.let(favoriteArabicPhrases::remove)
            }
            if (favorites.isNotEmpty()) {
                dialectFavoritesChanged = true
                dialectLearningVersion++
            }
        }
        if (!isLearnableSuggestionWord(key, language)) return@synchronized
        val contextWords = suggestionContextWords(safeContextBefore, language)
        if (language == Lang.AR) {
            arabicDialectSuggestions.evidenceFor(contextWords, listOf(key)).forEach { (dialect, weight) ->
                arabicDialectProfile[dialect] = ((arabicDialectProfile[dialect] ?: 0) + weight).coerceAtMost(MAX_DIALECT_PROFILE_SCORE)
            }
            dialectProfileChanged = true
            dialectLearningVersion++
        }
        if (!suggestionLearningByLanguage.getValue(language).remember(key, safeContextBefore)) return@synchronized
        // LocalSuggestionLearningData trims transitions to the same cap
        // itself; re-summing every context here on each word was pure cost.
        persistLearnedWords(language)
        }
        // الحفظ بعد خروج القفل: التسلسل والكتابة لا يحجبان اقتراحاً.
        if (persistSuppression) persistSuggestionSuppression()
        if (dialectFavoritesChanged || dialectProfileChanged) {
            persistArabicDialectLearning(favoritesChanged = dialectFavoritesChanged)
        }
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

    private fun persistArabicDialectLearning(favoritesChanged: Boolean) {
        val profileSnapshot: Map<String, Int>
        val favoritesSnapshot: Map<String, Int>?
        synchronized(YamanSync.identityLock) {
            profileSnapshot = arabicDialectProfile.toMap()
            favoritesSnapshot = if (favoritesChanged) favoriteArabicPhrases.toMap() else null
        }
        val profile = JSONObject()
        profileSnapshot.forEach { (dialect, count) -> profile.put(dialect, count) }
        val editor = localPrefs.edit().putString("arabic_dialect_profile", profile.toString())
        if (favoritesSnapshot != null) {
            val favorites = JSONObject()
            favoritesSnapshot.forEach { (phrase, count) -> favorites.put(phrase, count) }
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
            val cleanedFavorites = JSONObject()
            var removedBlockedPhrase = false
            while (keys.hasNext()) {
                val storedPhrase = keys.next()
                val phrase = storedPhrase.trim().lowercase(Locale.ROOT)
                val count = favorites.optInt(storedPhrase).coerceIn(1, 1000)
                if (ArabicWordExclusionPolicyProvider.current().containsBlockedWord(phrase)) {
                    removedBlockedPhrase = true
                    continue
                }
                cleanedFavorites.put(storedPhrase, favorites.opt(storedPhrase) ?: JSONObject.NULL)
                if (favoriteArabicPhrases.size < MAX_DIALECT_FAVORITES && arabicDialectSuggestions.containsPhrase(phrase)) {
                    favoriteArabicPhrases[phrase] = count
                }
            }
            if (removedBlockedPhrase) {
                localPrefs.edit().putString("favorite_arabic_dialect_phrases", cleanedFavorites.toString()).apply()
                notifySyncDataChanged("favorite_arabic_dialect_phrases")
            }
        }
        dialectLearningVersion++
    }

    private fun trimLearnedTransitions(language: Lang = lang) {
        val learnedNextWords = learnedNextWordsByLanguage.getValue(language)
        val learnedRecentNextWords = learnedRecentNextWordsByLanguage.getValue(language)
        var total = learnedNextWords.values.sumOf { it.size }
        if (total <= MAX_LEARNED_TRANSITIONS) return
        // Once the cap is reached every learned word lands here, so find the weakest transition in one
        // allocation-free pass (first minimum in iteration order, as before) instead of copying all of them.
        while (total > MAX_LEARNED_TRANSITIONS) {
            var weakestContext: String? = null
            var weakestWord: String? = null
            var weakestCount = Int.MAX_VALUE
            for ((context, followers) in learnedNextWords) {
                for ((word, count) in followers) {
                    if (count < weakestCount) {
                        weakestCount = count
                        weakestContext = context
                        weakestWord = word
                    }
                }
            }
            val context = weakestContext ?: return
            val word = weakestWord ?: return
            learnedNextWords[context]?.remove(word)
            learnedRecentNextWords[context]?.remove(word)
            if (learnedNextWords[context].isNullOrEmpty()) learnedNextWords.remove(context)
            if (learnedRecentNextWords[context].isNullOrEmpty()) learnedRecentNextWords.remove(context)
            total--
        }
    }

    /**
     * Learned words are serialized as JSON for up to 10,000 transitions, which used to run on the main
     * thread after every completed word and made typing and suggestion taps hitch. Learning now only marks
     * the language dirty and writes once typing pauses; hiding or destroying the keyboard still writes
     * synchronously through [flushLearnedWords].
     */
    private fun persistLearnedWords(language: Lang = lang) {
        synchronized(YamanSync.identityLock) {
            learnedWordsDirtyLanguages.add(language)
            mainHandler.removeCallbacks(persistLearnedWordsRunnable)
            mainHandler.postDelayed(persistLearnedWordsRunnable, LEARNED_WORDS_PERSIST_DELAY_MS)
        }
    }

    private fun writeDirtyLearnedWords(commit: Boolean) {
        // لقطة الخرائط تحت القفل، والتسلسل إلى JSON والكتابة خارجه:
        // كان الحفظ المؤجل يمسك القفل أثناء تسلسل حتى 10000 انتقال
        // فينتظره تحديث الاقتراحات إن صادف الكتابة.
        val snapshots: List<Triple<Lang, Map<String, Int>, Pair<Map<String, Map<String, Int>>, Map<String, List<String>>>>>
        synchronized(YamanSync.identityLock) {
            mainHandler.removeCallbacks(persistLearnedWordsRunnable)
            if (learnedWordsDirtyLanguages.isEmpty()) return
            val languages = learnedWordsDirtyLanguages.toList()
            learnedWordsDirtyLanguages.clear()
            snapshots = languages.map { language ->
                Triple(
                    language,
                    learnedWordsByLanguage.getValue(language).toMap(),
                    learnedNextWordsByLanguage.getValue(language)
                        .mapValues { it.value.toMap() } to
                        learnedRecentNextWordsByLanguage.getValue(language)
                            .mapValues { it.value.toList() },
                )
            }
        }
        runCatching {
            val editor = localPrefs.edit()
            snapshots.forEach { (language, words, transitions) ->
                writeLearnedDataSnapshot(language, words, transitions.first, transitions.second, editor)
            }
            if (commit) editor.commit() else editor.apply()
        }
        snapshots.forEach { notifySyncDataChanged("learned_words_${it.first.id}") }
    }

    private fun writeLearnedDataSnapshot(
        language: Lang,
        words: Map<String, Int>,
        nextWords: Map<String, Map<String, Int>>,
        recentNextWords: Map<String, List<String>>,
        editor: android.content.SharedPreferences.Editor,
    ) {
        val transitions = JSONObject()
        nextWords.forEach { (context, followers) ->
            transitions.put(context, JSONObject(followers as Map<*, *>))
        }
        val recentTransitions = JSONObject()
        recentNextWords.forEach { (context, recent) ->
            val distinct = recent.distinct().take(RECENT_CONTEXT_SUGGESTIONS)
            if (distinct.isNotEmpty()) recentTransitions.put(context, JSONArray(distinct))
        }
        editor.putString("learned_words_${language.id}", JSONObject(words as Map<*, *>).toString())
            .putString("learned_next_words_${language.id}", transitions.toString())
            .putString("learned_recent_next_words_${language.id}", recentTransitions.toString())
    }

    /**
     * Learned context must survive process death: apply() alone can lose the
     * last words if the system kills the process before its disk queue
     * flushes, so hiding/destroying the keyboard commits synchronously.
     * Only languages that changed since the last write are serialized.
     */
    private fun flushLearnedWords() {
        writeDirtyLearnedWords(commit = true)
    }

    private fun persistChinesePinyinLearning() = synchronized(YamanSync.identityLock) {
        localPrefs.edit().putString("learned_chinese_pinyin", chinesePinyinLearning.serialize()).apply()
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

    private fun insertEmojiRepeated(
        before: String,
        after: String,
        count: Int,
        orientation: EmojiRepeatOrientation = EmojiRepeatOrientation.fromStoredValue(
            localPrefs.getString(EmojiRepeatOrientation.PREFERENCE_KEY, null),
        ),
    ) {
        val ic = currentInputConnection ?: return
        val textBeforeEmoji = ic.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        if (after.isEmpty() && EmojiContextSuggestions.isEligibleEmoji(before)) recordEmojiChoice(textBeforeEmoji, before)
        ic.commitText(repeatedEmojiInsertion(before, after, count, orientation), 1)
        if (after.isNotEmpty()) {
            repeat(after.codePointCount(0, after.length)) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT) }
        }
        if (after.isEmpty()) rememberRecentEmoji(before)
        activePanel = "emo"
    }

    private fun rememberRecentEmoji(value: String) = synchronized(YamanSync.identityLock) {
        if (!isSingleRecentEmoji(value)) return@synchronized
        recentEmojis.remove(value)
        recentEmojis.add(0, value)
        while (recentEmojis.size > 48) recentEmojis.removeAt(recentEmojis.lastIndex)
        localPrefs.edit().putString("recent_emojis", JSONArray(recentEmojis).toString()).apply()
        notifySyncDataChanged("recent_emojis")
    }

    /** إزالة رمز من المستخدمة مؤخراً من زر أسفل قائمة النقر المطول في قسم الأخيرة. */
    private fun removeRecentEmoji(value: String) = synchronized(YamanSync.identityLock) {
        if (recentEmojis.remove(value)) {
            localPrefs.edit().putString("recent_emojis", JSONArray(recentEmojis).toString()).apply()
            notifySyncDataChanged("recent_emojis")
        }
        activePanel = "emo"
    }

    private fun recordEmojiChoice(beforeCursor: String, emoji: String) = synchronized(YamanSync.identityLock) {
        if (isSensitiveInput() || !EmojiContextSuggestions.isEligibleEmoji(emoji)) return
        val safeContext = ArabicWordExclusionPolicyProvider.current().removeBlockedWords(beforeCursor)
        val context = EmojiContextSuggestions.context(safeContext, lang) ?: return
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
                if (appendKoreanTranslationJamo(action.text, shift != ShiftState.OFF)) {
                    if (shift == ShiftState.ON) shift = ShiftState.OFF
                    return
                }
                if (appendJapaneseTranslationRomaji(action.text)) {
                    if (shift == ShiftState.ON) shift = ShiftState.OFF
                    return
                }
                if (lang == Lang.JA) finishJapaneseTranslationComposition()
                if (lang == Lang.KO) resetKoreanTranslationComposition()
                if (lang == Lang.ZH && pinyinBaseForToneVariant(action.text) != null) {
                    val replacement = replacePinyinToneAtCursor(
                        translationDraft, translationSelectionStart, translationSelectionEnd, action.text,
                    )
                    if (replacement != null) {
                        translationDraft = replacement.text
                        translationSelectionStart = replacement.cursorPosition
                        translationSelectionEnd = replacement.cursorPosition
                        translationDraftChanged()
                    }
                    if (shift == ShiftState.ON) shift = ShiftState.OFF
                    return
                }
                val value = if (shift != ShiftState.OFF && lang.latin) uppercaseForLanguage(action.text, lang) else action.text
                if (isWordBoundary(value)) learnCompletedTranslationWord()
                if (isWordBoundary(value)) resetJapaneseTranslationComposition()
                if (isWordBoundary(value)) resetKoreanTranslationComposition()
                replaceTranslationSelection(value)
                if (shift == ShiftState.ON) shift = ShiftState.OFF
            }
            KeyAction.Space -> {
                finishJapaneseTranslationComposition()
                resetJapaneseTranslationComposition()
                // المسافة أولاً، وحفظ الكلمة المكتملة في الخلفية بلقطة،
                // مثل مسافة الحقل المضيف تماماً.
                val translationBeforeSpace = if (translationSelectionStart == translationSelectionEnd &&
                    !isSensitiveInput()
                ) {
                    val cursor = translationSelectionStart.coerceIn(0, translationDraft.length)
                    translationDraft.substring(0, cursor)
                } else ""
                val translationLanguage = lang
                resetKoreanTranslationComposition()
                replaceTranslationSelection(" ")
                if (translationBeforeSpace.isNotEmpty() &&
                    !translationBeforeSpace.last().isWhitespace()
                ) {
                    learningExecutor.execute {
                        rememberLastWordBeforeCursor(
                            translationBeforeSpace,
                            translationLanguage,
                            checkSensitive = false,
                        )
                    }
                }
            }
            KeyAction.Backspace -> {
                if (lang == Lang.KO && backspaceKoreanTranslationJamo()) {
                    clearDeletedTextUndoHistory()
                    return
                }
                if (lang == Lang.JA && backspaceJapaneseTranslationRomaji()) {
                    clearDeletedTextUndoHistory()
                    return
                }
                resetJapaneseTranslationComposition()
                resetKoreanTranslationComposition()
                val undoContext = currentDeletedTextUndoContext()
                val undoBefore = undoContext?.let { captureDeletedTextCursorSnapshot(it) }
                val start = minOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
                val end = maxOf(translationSelectionStart, translationSelectionEnd).coerceIn(0, translationDraft.length)
                var deletedText: String? = null
                if (start != end) {
                    deletedText = translationDraft.substring(start, end)
                    replaceTranslationSelection("")
                } else if (start > 0) {
                    val previous = translationDraft.offsetByCodePoints(start, -1)
                    deletedText = translationDraft.substring(previous, start)
                    translationDraft = translationDraft.removeRange(previous, start)
                    translationSelectionStart = previous
                    translationSelectionEnd = previous
                    translationDraftChanged()
                }
                recordDeletedTextForUndo(deletedText, undoContext, undoBefore)
            }
            KeyAction.Enter -> {
                finishJapaneseTranslationComposition()
                resetJapaneseTranslationComposition()
                learnCompletedTranslationWord()
                resetKoreanTranslationComposition()
                submitTranslation(showOfflineToast = true, finishAfterTranslation = true)
            }
            KeyAction.Shift -> {
                val now = SystemClock.uptimeMillis()
                shift = ShiftPolicy.onShortTap(shift, now, lastShiftTap)
                lastShiftTap = now
            }
            KeyAction.SwitchSymbols -> { symbols = true; symbolPage = 0; symbolShifted = false }
            KeyAction.SwitchHarakat -> harakat = !harakat
            KeyAction.SwitchLetters -> { symbols = false; symbolPage = 0; symbolShifted = false }
            KeyAction.ToggleSymbolPage -> { symbolPage = 1 - symbolPage; symbolShifted = false }
            KeyAction.ToggleSymbolShift -> symbolShifted = !symbolShifted
            KeyAction.SwitchLanguage -> {
                finishJapaneseTranslationComposition()
                resetJapaneseTranslationComposition()
                if (lang == Lang.ZH) chinesePinyinLearning.discardPendingSentence()
                lang = Lang.fromId(KeyboardLanguagePolicy.nextLanguage(lang.id, prefs.enabledKeyboardLanguages, prefs.availableKeyboardLanguages))
                japanesePage = 0
                shift = ShiftState.OFF
            }
        }
    }

    private fun replaceTranslationSelection(inserted: String) {
        resetJapaneseTranslationComposition()
        resetKoreanTranslationComposition()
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
        resetJapaneseTranslationComposition()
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
            translationStatus = if (uiLanguage == "ar") "أدخل النص المراد ترجمته." else "Enter text to translate."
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
        val selectedApiProvider = selectedTranslationApiProvider()
        val hasAcknowledgedFreeTier = localPrefs.getBoolean("translation_api_free_tier_ack_v1", false)
        translationStatus = if (uiLanguage == "ar") "جارٍ الترجمة…" else "Translating…"
        refresh()

        translationKeyLookupTask = try {
            translationKeyLookupExecutor.submit {
                val selectedKey = runCatching { translationKeyStore(selectedApiProvider).selectedKey() }
                mainHandler.post {
                    if (generation != translationGeneration || (activePanel != "translate" && !numberTranslationPending)) return@post
                    if (selectedKey.isFailure) {
                        translationStatus = if (uiLanguage == "ar") {
                            "تعذّر فتح مخزن مفاتيح الترجمة."
                        } else {
                            "Could not open the protected translation-key store."
                        }
                        refresh()
                        return@post
                    }
                    val key = selectedKey.getOrNull()
                    val provider = TranslationProviderPolicy.provider(
                        selectedApiProvider = selectedApiProvider,
                        hasSelectedKey = key != null,
                        hasAcknowledgedGeminiFreeTier = hasAcknowledgedFreeTier,
                    )
                    if (provider == TranslationProvider.ACKNOWLEDGEMENT_REQUIRED) {
                        translationStatus = if (uiLanguage == "ar") {
                            "أكّد أن المشروع المرتبط على الخطة المجانية قبل استخدام المفتاح."
                        } else {
                            "Confirm that the linked project is on the Free tier before using this key."
                        }
                        refresh()
                        return@post
                    }
                    translationStatus = when (provider) {
                        TranslationProvider.GEMINI_API, TranslationProvider.GROQ_API ->
                            if (uiLanguage == "ar") "جارٍ الترجمة…" else "Translating…"
                        TranslationProvider.ACKNOWLEDGEMENT_REQUIRED -> { numberTranslationPending = false; return@post }
                        TranslationProvider.MYMEMORY -> if (uiLanguage == "ar") "جارٍ تحديد اللغة…" else "Detecting language…"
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
            translationStatus = if (uiLanguage == "ar") "تعذّر بدء الترجمة. أعد المحاولة." else "Could not start translation. Please retry."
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
        val apiProvider = when (provider) {
            TranslationProvider.GEMINI_API -> TranslationApiProvider.GEMINI
            TranslationProvider.GROQ_API -> TranslationApiProvider.GROQ
            else -> null
        }
        val complete: (String?, String?) -> Unit = { translated, error ->
            mainHandler.post {
                if (generation != translationGeneration || (activePanel != "translate" && !numberTranslationPending)) return@post
                var showOfflineNotice = false
                if (translated != null) {
                    val applied = if (numberTranslationPending) {
                        numberTranslationPending = false
                        replaceHostTextWithTranslation(translated)
                    } else applyTranslationToHost(translated)
                    if (applied) {
                        translationStatus = ""
                        if (finishAfterTranslation && TranslationDraftPolicy.shouldFinishAfterDone(activePanel == "translate", translated)) {
                            finishTranslationDraft()
                        }
                    }
                } else if (error == "network_unavailable") {
                    numberTranslationPending = false
                    translationStatus = ""
                    showOfflineNotice = showOfflineToast
                } else {
                    numberTranslationPending = false
                    translationStatus = translationErrorText(error ?: "translation_failed", apiProvider)
                    if (activePanel != "translate") {
                        Toast.makeText(this@YamanIME, translationStatus, Toast.LENGTH_SHORT).show()
                    }
                }
                refresh()
                if (showOfflineNotice) showOfflineTranslationNotice()
            }
        }
        when (provider) {
            TranslationProvider.GEMINI_API -> {
                ensureGeminiTranslationClient().translate(
                    key = requireNotNull(selectedKey),
                    text = text,
                    targetLanguage = targetName,
                    onStatus = { state -> mainHandler.post {
                        if (generation == translationGeneration && (activePanel == "translate" || numberTranslationPending)) {
                            translationStatus = translationStatusText(state)
                            refresh()
                        }
                    } },
                    onComplete = complete,
                )
            }
            TranslationProvider.GROQ_API -> {
                ensureGroqTranslationClient().translate(
                    key = requireNotNull(selectedKey),
                    text = text,
                    targetLanguage = targetName,
                    onStatus = { state -> mainHandler.post {
                        if (generation == translationGeneration && (activePanel == "translate" || numberTranslationPending)) {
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
                        if (generation == translationGeneration && (activePanel == "translate" || numberTranslationPending)) {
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
    private fun ensureGroqTranslationClient(): GroqTranslationClient =
        groqTranslationClient ?: GroqTranslationClient().also { groqTranslationClient = it }

    private fun selectedTranslationApiProvider(): TranslationApiProvider =
        cachedTranslationApiProvider ?: TranslationApiProvider.fromStored(
            localPrefs.getString(TranslationApiProvider.PREFERENCE_KEY, null),
        ).also { cachedTranslationApiProvider = it }

    private fun translationKeyStore(provider: TranslationApiProvider): TranslationApiKeyStore = when (provider) {
        TranslationApiProvider.GEMINI -> translationApiKeyStore
        TranslationApiProvider.GROQ -> groqTranslationApiKeyStore
    }

    private fun reloadTranslationApiKeySummaries() {
        cachedGeminiTranslationApiKeySummaries = runCatching { translationApiKeyStore.summaries() }.getOrDefault(emptyList())
        cachedGroqTranslationApiKeySummaries = runCatching { groqTranslationApiKeyStore.summaries() }.getOrDefault(emptyList())
        cachedTranslationApiKeySummaries = when (selectedTranslationApiProvider()) {
            TranslationApiProvider.GEMINI -> cachedGeminiTranslationApiKeySummaries
            TranslationApiProvider.GROQ -> cachedGroqTranslationApiKeySummaries
        }
    }

    private fun cancelTranslation() {
        translationGeneration++
        translationKeyLookupTask?.cancel(true)
        translationKeyLookupTask = null
        translationEngine?.cancel()
        geminiTranslationClient?.cancel()
        groqTranslationClient?.cancel()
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
            translationStatus = if (uiLanguage == "ar") "افتح حقل كتابة أولاً." else "Open a text field first."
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
            translationStatus = if (uiLanguage == "ar") "تعذّر إدراج الترجمة." else "Could not insert translation."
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
        "detecting" -> if (uiLanguage == "ar") "جارٍ تحديد اللغة…" else "Detecting language…"
        "translating" -> if (uiLanguage == "ar") "جارٍ الترجمة…" else "Translating…"
        else -> state
    }

    private fun translationErrorText(error: String, apiProvider: TranslationApiProvider? = null): String = when (error) {
        "unknown_source" -> if (uiLanguage == "ar") "تعذّر تحديد لغة النص." else "Could not identify the text language."
        "unsupported_target" -> if (uiLanguage == "ar") "هذه اللغة غير مدعومة." else "This language is not supported."
        "quota_exhausted" -> if (uiLanguage == "ar") "تم بلوغ حد الاستخدام المتاح. توقفت الترجمة؛ أعد المحاولة بعد تجدد الحصة." else "The available quota was reached. Translation has stopped; try again after the quota resets."
        "api_access_denied" -> if (uiLanguage == "ar") "رفض ${apiProvider?.displayName ?: "المزوّد"} الطلب. تحقّق من صلاحية المفتاح وإعداداته." else "${apiProvider?.displayName ?: "The provider"} rejected the request. Check the selected key and access settings."
        "model_unavailable" -> if (uiLanguage == "ar") "النموذج المحدد غير متاح لهذا المفتاح. لم يتم التحويل إلى مزوّد آخر." else "The selected model is unavailable for this key. No other provider was used."
        "service_unavailable" -> if (uiLanguage == "ar") "خدمة ${apiProvider?.displayName ?: "الترجمة"} غير متاحة مؤقتًا." else "${apiProvider?.displayName ?: "The translation service"} is temporarily unavailable."
        "request_timeout" -> if (uiLanguage == "ar") "استغرق طلب الترجمة وقتًا أطول من المهلة المحددة. أعد المحاولة." else "The translation request timed out. Please try again."
        "request_rejected" -> if (uiLanguage == "ar") "تعذّر قبول طلب الترجمة." else "The translation request was rejected."
        "network_unavailable" -> ""
        else -> if (uiLanguage == "ar") "تعذّرت الترجمة. أعد المحاولة." else "Translation failed. Please retry."
    }

    private fun translationApiKeyErrorText(error: String): String = when (error) {
        "invalid_key" -> if (uiLanguage == "ar") "المفتاح غير صالح أو لا يملك صلاحية الوصول." else "The key is invalid or lacks access."
        "model_unavailable" -> if (uiLanguage == "ar") "النموذج المجاني المحدد غير متاح لهذا المفتاح." else "The selected free-tier model is unavailable for this key."
        "quota_exhausted" -> if (uiLanguage == "ar") "تم بلوغ حد الاستخدام. لم يُحفظ المفتاح." else "The usage quota was reached. The key was not saved."
        "network_unavailable" -> if (uiLanguage == "ar") "تعذّر الاتصال للتحقق من المفتاح." else "Could not connect to validate the key."
        else -> if (uiLanguage == "ar") "تعذّر التحقق من المفتاح." else "Could not validate the key."
    }

    private fun selectedVoiceProvider(): VoiceTranscriptionProvider =
        cachedVoiceProvider ?: VoiceTranscriptionProviderPolicy.fromStored(
            localPrefs.getString(VoiceTranscriptionProviderPolicy.PREFERENCE_KEY, null),
        ).also { cachedVoiceProvider = it }

    private fun voiceKeyStore(provider: String): VoiceTranscriptionApiKeyStore? = when (provider) {
        VoiceTranscriptionProvider.GROQ.storedValue -> groqVoiceApiKeyStore
        VoiceTranscriptionProvider.GEMINI.storedValue -> geminiVoiceApiKeyStore
        VoiceTranscriptionProvider.CLOUDFLARE.storedValue -> cloudflareVoiceApiKeyStore
        VoiceTranscriptionProvider.DEEPGRAM.storedValue -> deepgramVoiceApiKeyStore
        else -> null
    }

    private fun reloadVoiceApiKeySummaries() {
        val groq = runCatching { groqVoiceApiKeyStore.summaries() }
        val gemini = runCatching { geminiVoiceApiKeyStore.summaries() }
        val cloudflare = runCatching { cloudflareVoiceApiKeyStore.summaries() }
        val deepgram = runCatching { deepgramVoiceApiKeyStore.summaries() }
        cachedGroqVoiceApiKeys = groq.getOrDefault(emptyList())
        cachedGeminiVoiceApiKeys = gemini.getOrDefault(emptyList())
        cachedCloudflareVoiceApiKeys = cloudflare.getOrDefault(emptyList())
        cachedDeepgramVoiceApiKeys = deepgram.getOrDefault(emptyList())
        if (groq.isFailure || gemini.isFailure || cloudflare.isFailure || deepgram.isFailure) {
            voiceSettingsStatus = if (uiLanguage == "ar") "تعذّر قراءة مخزن المفاتيح المشفّرة." else "Could not read the encrypted API-key store."
        }
    }

    private fun updateVoiceSettingsPopup() {
        root?.updateVoiceTranscriptionSettings(
            provider = selectedVoiceProvider().storedValue,
            groqKeys = cachedGroqVoiceApiKeys,
            status = voiceSettingsStatus,
            geminiKeys = cachedGeminiVoiceApiKeys,
            cloudflareKeys = cachedCloudflareVoiceApiKeys,
            deepgramKeys = cachedDeepgramVoiceApiKeys,
        )
    }

    private fun selectVoiceProvider(value: String) {
        val provider = VoiceTranscriptionProvider.values().firstOrNull { it.storedValue == value } ?: return
        val hasKey = voiceKeyStore(value)?.let { runCatching { it.selectedKey() }.getOrNull() != null } ?: false
        if (!VoiceTranscriptionProviderPolicy.canSelect(provider, hasKey)) {
            voiceSettingsStatus = if (uiLanguage == "ar") "أضف مفتاحًا واختره لهذا المزوّد أولًا." else "Add and select a key for this provider first."
            updateVoiceSettingsPopup()
            return
        }
        cachedVoiceProvider = provider
        localPrefs.edit().putString(VoiceTranscriptionProviderPolicy.PREFERENCE_KEY, provider.storedValue).apply()
        voiceSettingsStatus = when (provider) {
            VoiceTranscriptionProvider.ANDROID -> if (uiLanguage == "ar") "تم تفعيل الخيار الافتراضي فقط." else "Only the default provider is active."
            VoiceTranscriptionProvider.GROQ -> if (uiLanguage == "ar") "تم تفعيل Groq فقط. لا يوجد تبديل تلقائي للمفاتيح." else "Groq alone is active. API keys never rotate automatically."
            VoiceTranscriptionProvider.GEMINI -> if (uiLanguage == "ar") "تم تفعيل Gemini فقط. لا يوجد تبديل تلقائي للمفاتيح." else "Gemini alone is active. API keys never rotate automatically."
            VoiceTranscriptionProvider.CLOUDFLARE -> if (uiLanguage == "ar") "تم تفعيل Cloudflare فقط. لا يوجد تبديل تلقائي للمفاتيح." else "Cloudflare alone is active. API keys never rotate automatically."
            VoiceTranscriptionProvider.DEEPGRAM -> if (uiLanguage == "ar") "تم تفعيل Deepgram فقط. لا يوجد تبديل تلقائي للمفاتيح." else "Deepgram alone is active. API keys never rotate automatically."
        }
        updateVoiceSettingsPopup()
    }

    private fun addVoiceApiKey(provider: String, rawKey: String) {
        val store = voiceKeyStore(provider)
        if (store == null || rawKey.isBlank()) {
            voiceSettingsStatus = if (uiLanguage == "ar") "أدخل مفتاح API صالحًا." else "Enter a valid API key."
            updateVoiceSettingsPopup()
            return
        }
        val result = runCatching { store.addKey(rawKey) }
        reloadVoiceApiKeySummaries()
        if (result.isSuccess) {
            voiceSettingsStatus = if (uiLanguage == "ar") "حُفظ المفتاح مشفّرًا محليًا فقط. اختره يدويًا؛ لم يُرسل طلب تحقق." else "Key saved encrypted on this device. Select it manually; no validation request was sent."
        } else {
            voiceSettingsStatus = if (uiLanguage == "ar") "تعذّر حفظ المفتاح المشفّر." else "Could not save the encrypted key."
        }
        updateVoiceSettingsPopup()
    }

    private fun selectVoiceApiKey(provider: String, id: String) {
        val selected = voiceKeyStore(provider)?.let { runCatching { it.select(id) }.getOrDefault(false) } ?: false
        reloadVoiceApiKeySummaries()
        voiceSettingsStatus = if (selected) {
            if (uiLanguage == "ar") "تم اختيار المفتاح يدويًا؛ لن تُدوّر المفاتيح تلقائيًا." else "Key selected manually; keys will not rotate automatically."
        } else {
            if (uiLanguage == "ar") "تعذّر اختيار المفتاح." else "Could not select that key."
        }
        updateVoiceSettingsPopup()
    }

    private fun deleteVoiceApiKey(provider: String, id: String) {
        val deleted = voiceKeyStore(provider)?.let { runCatching { it.delete(id) }.getOrDefault(false) } ?: false
        reloadVoiceApiKeySummaries()
        voiceSettingsStatus = if (deleted) {
            if (uiLanguage == "ar") "حُذف المفتاح. إذا كان المحدد، اختر مفتاحًا آخر يدويًا." else "Key deleted. If it was selected, choose another key manually."
        } else {
            if (uiLanguage == "ar") "تعذّر حذف المفتاح." else "Could not delete that key."
        }
        updateVoiceSettingsPopup()
    }

    /**
     * الإملاء المستمر من جوجل يعيد تشغيل نفسه بعد كل نتيجة، فأي فعل يدوي
     * (مفتاح، تحريك مؤشر، إرسال، بحث، أي زر آخر) ينهيه نهائياً ولا يعود
     * إلا بتشغيله يدوياً. التسجيل السحابي وجلسات الضغطة الواحدة/الضغط
     * المطول لها دورة حياتها الخاصة ولا تمس هنا.
     */
    private fun stopContinuousDictation(
        trigger: ContinuousDictationStopTrigger,
        ownSelectionChange: Boolean = false,
    ) {
        if (!dictationActive || voiceAudioRecorder != null) return
        if (!ContinuousDictationStopPolicy.shouldStop(systemVoiceSessionMode, trigger, ownSelectionChange)) return
        stopDictation(refreshUi = false)
    }

    private fun toggleDictation(target: String, systemMode: SystemVoiceButtonMode? = null) {
        if (voiceTranscriptionInFlight) {
            Toast.makeText(this, if (uiLanguage == "ar") "انتظر انتهاء تفريغ التسجيل الحالي." else "Wait for the current transcription to finish.", Toast.LENGTH_SHORT).show()
            return
        }
        if (voiceAudioRecorder != null) {
            if (voiceRecordingTarget == target) {
                finishVoiceRecording()
                return
            }
            stopDictation(refreshUi = false)
        }
        if (dictationActive) {
            if (dictationTarget == target) stopDictation()
            else {
                dictationTarget = target
                systemVoiceSessionMode = systemMode
                restartSpeechRecognizer()
            }
            return
        }
        if (target != TARGET_AI && isSensitiveInput()) {
            Toast.makeText(this, if (uiLanguage == "ar") "الإملاء الصوتي متوقف في الحقول الحساسة." else "Voice typing is disabled for sensitive fields.", Toast.LENGTH_LONG).show()
            return
        }
        dictationTarget = target
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            systemVoiceSessionMode = null
            permissionRequestInProgress = true
            runCatching {
                startActivity(
                    Intent(this, MicPermissionActivity::class.java)
                        .putExtra(MicPermissionActivity.EXTRA_PURPOSE, MicPermissionActivity.PURPOSE_DICTATION)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.onFailure {
                permissionRequestInProgress = false
                Toast.makeText(this, if (uiLanguage == "ar") "تعذّر طلب إذن الميكروفون." else "Could not request microphone permission.", Toast.LENGTH_LONG).show()
            }
            return
        }
        when (val provider = selectedVoiceProvider()) {
            VoiceTranscriptionProvider.ANDROID -> {
                systemVoiceSessionMode = systemMode
                beginDictation()
            }
            VoiceTranscriptionProvider.GROQ,
            VoiceTranscriptionProvider.GEMINI,
            VoiceTranscriptionProvider.CLOUDFLARE,
            VoiceTranscriptionProvider.DEEPGRAM -> {
                systemVoiceSessionMode = null
                beginCloudDictation(provider, target)
            }
        }
    }

    private fun beginDictation() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            systemVoiceSessionMode = null
            Toast.makeText(this, if (uiLanguage == "ar") "لا تتوفر خدمة التعرف على الكلام." else "Speech recognition is unavailable.", Toast.LENGTH_LONG).show()
            return
        }
        dictationActive = true
        dictationGeneration++
        dictationExpectedCursor = -1
        if (dictationTarget == TARGET_TRANSLATION) {
            translationStatus = if (uiLanguage == "ar") "جارٍ الاستماع… اضغط الميكروفون للإيقاف." else "Listening… tap the microphone to stop."
        }
        startSpeechSession()
        refresh()
    }

    private fun startSpaceSpeechToText() {
        if (spaceSpeechRecognizer != null) cancelSpaceSpeechToText()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, if (uiLanguage == "ar") "أعد تفعيل إذن الميكروفون من خصائص زر المسافة." else "Re-enable microphone permission in Space key properties.", Toast.LENGTH_LONG).show()
            return
        }
        if (isSensitiveInput()) {
            Toast.makeText(this, if (uiLanguage == "ar") "الإملاء الصوتي متوقف في الحقول الحساسة." else "Voice typing is disabled for sensitive fields.", Toast.LENGTH_LONG).show()
            return
        }
        if (dictationActive || voiceAudioRecorder != null || voiceTranscriptionInFlight) {
            Toast.makeText(this, if (uiLanguage == "ar") "أوقف الإملاء الصوتي الآخر أولاً." else "Stop the other voice-typing session first.", Toast.LENGTH_SHORT).show()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, if (uiLanguage == "ar") "لا تتوفر خدمة التعرف على الكلام." else "Speech recognition is unavailable.", Toast.LENGTH_LONG).show()
            return
        }

        val generation = ++spaceSpeechGeneration
        spaceSpeechHoldActive = true
        spaceSpeechFinalizePending = false
        spaceSpeechFinalResult = null
        spaceSpeechEditorIdentity = activeEditorIdentity
        try {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            spaceSpeechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onResults(results: Bundle?) {
                    if (generation != spaceSpeechGeneration) return
                    spaceSpeechFinalResult = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (spaceSpeechFinalizePending) finishSpaceSpeechToText(generation)
                }

                override fun onError(error: Int) {
                    if (generation != spaceSpeechGeneration) return
                    if (spaceSpeechFinalizePending && !spaceSpeechFinalResult.isNullOrBlank()) {
                        finishSpaceSpeechToText(generation)
                    } else {
                        clearSpaceSpeechToText(cancelRecognition = false)
                        if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT && error != SpeechRecognizer.ERROR_CLIENT) {
                            Toast.makeText(this@YamanIME, if (uiLanguage == "ar") "تعذّر التعرّف على الكلام." else "Speech recognition failed.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            })
            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, DictationLanguagePolicy.fallbackFor(lang))
            }
            recognizer.startListening(request)
        } catch (_: Exception) {
            clearSpaceSpeechToText(cancelRecognition = true)
            Toast.makeText(this, if (uiLanguage == "ar") "تعذّر بدء الإملاء الصوتي." else "Could not start speech recognition.", Toast.LENGTH_LONG).show()
        }
    }

    private fun endSpaceSpeechToText(cancelled: Boolean) {
        if (spaceSpeechRecognizer == null && !spaceSpeechHoldActive) return
        if (cancelled) {
            clearSpaceSpeechToText(cancelRecognition = true)
            return
        }
        spaceSpeechHoldActive = false
        spaceSpeechFinalizePending = true
        if (!spaceSpeechFinalResult.isNullOrBlank()) {
            finishSpaceSpeechToText(spaceSpeechGeneration)
            return
        }
        val generation = spaceSpeechGeneration
        runCatching { spaceSpeechRecognizer?.stopListening() }.onFailure {
            clearSpaceSpeechToText(cancelRecognition = true)
            return
        }
        spaceSpeechFinalizeTimeout?.let(mainHandler::removeCallbacks)
        val timeout = Runnable {
            if (generation == spaceSpeechGeneration) {
                if (!spaceSpeechFinalResult.isNullOrBlank()) finishSpaceSpeechToText(generation)
                else clearSpaceSpeechToText(cancelRecognition = true)
            }
        }
        spaceSpeechFinalizeTimeout = timeout
        mainHandler.postDelayed(timeout, 2500L)
    }

    private fun cancelSpaceSpeechToText() {
        if (spaceSpeechRecognizer == null && !spaceSpeechHoldActive) return
        clearSpaceSpeechToText(cancelRecognition = true)
    }

    private fun finishSpaceSpeechToText(generation: Int) {
        if (generation != spaceSpeechGeneration) return
        val recognized = spaceSpeechFinalResult.orEmpty().trim()
        val sameEditor = spaceSpeechEditorIdentity != null && spaceSpeechEditorIdentity == activeEditorIdentity
        if (recognized.isNotEmpty() && sameEditor && !isSensitiveInput()) {
            runCatching { currentInputConnection?.commitText(recognized, 1) }
        }
        clearSpaceSpeechToText(cancelRecognition = false)
    }

    private fun clearSpaceSpeechToText(cancelRecognition: Boolean) {
        spaceSpeechGeneration++
        spaceSpeechFinalizeTimeout?.let(mainHandler::removeCallbacks)
        spaceSpeechFinalizeTimeout = null
        val recognizer = spaceSpeechRecognizer
        spaceSpeechRecognizer = null
        spaceSpeechHoldActive = false
        spaceSpeechFinalizePending = false
        spaceSpeechFinalResult = null
        spaceSpeechEditorIdentity = null
        if (cancelRecognition) runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
    }

    private fun beginCloudDictation(provider: VoiceTranscriptionProvider, target: String) {
        if (!hasInternetConnection()) {
            Toast.makeText(this, if (uiLanguage == "ar") "يلزم اتصال بالإنترنت لهذا المزوّد." else "This provider requires an internet connection.", Toast.LENGTH_LONG).show()
            return
        }
        val key = voiceKeyStore(provider.storedValue)?.let { runCatching { it.selectedKey() }.getOrNull() }
        if (key.isNullOrBlank()) {
            Toast.makeText(this, if (uiLanguage == "ar") "أضف مفتاحًا واختره من الإعدادات ← الصوت." else "Add and select a key in Settings → Voice.", Toast.LENGTH_LONG).show()
            return
        }
        val maxAudioBytes = when (provider) {
            VoiceTranscriptionProvider.GROQ -> GroqTranscriptionClient.MAX_AUDIO_BYTES
            VoiceTranscriptionProvider.GEMINI -> GeminiTranscriptionClient.MAX_AUDIO_BYTES
            VoiceTranscriptionProvider.CLOUDFLARE -> CloudflareTranscriptionClient.MAX_AUDIO_BYTES
            VoiceTranscriptionProvider.DEEPGRAM -> DeepgramTranscriptionClient.MAX_AUDIO_BYTES
            VoiceTranscriptionProvider.ANDROID -> return
        }
        val recorder = VoiceAudioRecorder(this, maxAudioBytes)
        try {
            voiceRecordingProvider = provider
            voiceRecordingTarget = target
            voiceRecordingEditorIdentity = activeEditorIdentity
            voiceRecordingPanel = activePanel
            voiceRecordingApiKey = key
            voiceAudioRecorder = recorder
            dictationTarget = target
            dictationActive = true
            if (target == TARGET_TRANSLATION) {
                translationStatus = if (uiLanguage == "ar") "جارٍ الاستماع… اضغط تم أو الميكروفون للتفريغ." else "Listening… tap Done or the microphone to transcribe."
            }
            recorder.start {
                mainHandler.post {
                    if (voiceAudioRecorder === recorder) finishVoiceRecording()
                }
            }
            if (target != TARGET_TRANSLATION) {
                Toast.makeText(this, if (uiLanguage == "ar") "جارٍ التسجيل؛ اضغط تم أو زر الميكروفون لإدراج التفريغ." else "Recording; tap Done or the microphone to insert the transcript.", Toast.LENGTH_LONG).show()
            }
            refresh()
        } catch (_: Exception) {
            recorder.cancel()
            voiceAudioRecorder = null
            voiceRecordingApiKey = null
            dictationActive = false
            if (target == TARGET_TRANSLATION) translationStatus = ""
            Toast.makeText(this, if (uiLanguage == "ar") "تعذّر بدء التسجيل الصوتي." else "Could not start audio recording.", Toast.LENGTH_LONG).show()
            refresh()
        }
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
            systemVoiceSessionMode = null
            clearSystemVoiceButtonHoldState()
            Toast.makeText(this, if (uiLanguage == "ar") "تعذّر بدء الإملاء الصوتي." else "Could not start voice typing.", Toast.LENGTH_LONG).show()
            refresh()
        }
    }

    private fun startSystemVoiceButtonHold() {
        if (selectedVoiceProvider() != VoiceTranscriptionProvider.ANDROID ||
            prefs.systemVoiceButtonMode != SystemVoiceButtonMode.HOLD_TO_TALK ||
            dictationActive || voiceAudioRecorder != null || voiceTranscriptionInFlight
        ) return
        systemVoiceButtonHoldSegments.clear()
        systemVoiceButtonHoldActive = true
        systemVoiceButtonHoldReleased = false
        systemVoiceButtonHoldTarget = if (googleSearchUiActive) TARGET_SEARCH else TARGET_HOST
        systemVoiceButtonHoldEditorIdentity = activeEditorIdentity
        systemVoiceButtonHoldPanel = activePanel
        toggleDictation(systemVoiceButtonHoldTarget, SystemVoiceButtonMode.HOLD_TO_TALK)
        if (!dictationActive) {
            systemVoiceSessionMode = null
            clearSystemVoiceButtonHoldState()
        }
    }

    private fun finishSystemVoiceButtonHoldOnRelease() {
        if (!systemVoiceButtonHoldActive || systemVoiceButtonHoldReleased) return
        systemVoiceButtonHoldActive = false
        systemVoiceButtonHoldReleased = true
        if (!dictationActive) {
            finishSystemVoiceButtonHold()
            return
        }
        speechRestartRunnable?.let(mainHandler::removeCallbacks)
        val wasWaitingForRestart = speechRestartRunnable != null
        speechRestartRunnable = null
        if (wasWaitingForRestart) {
            finishSystemVoiceButtonHold()
            return
        }
        val stopped = runCatching { speechRecognizer?.stopListening() }.isSuccess
        if (!stopped) {
            finishSystemVoiceButtonHold()
            return
        }
        systemVoiceButtonHoldFinalizeTimeout?.let(mainHandler::removeCallbacks)
        val timeout = Runnable {
            if (systemVoiceButtonHoldReleased) finishSystemVoiceButtonHold()
        }
        systemVoiceButtonHoldFinalizeTimeout = timeout
        mainHandler.postDelayed(timeout, 2500L)
    }

    private fun cancelSystemVoiceButtonHold() {
        if (!systemVoiceButtonHoldActive && !systemVoiceButtonHoldReleased) return
        clearSystemVoiceButtonHoldState()
        systemVoiceSessionMode = null
        stopDictation()
    }

    private fun finishSystemVoiceButtonHold() {
        if (!systemVoiceButtonHoldReleased) return
        val recognized = systemVoiceButtonHoldSegments.joinToString(" ").trim()
        val target = systemVoiceButtonHoldTarget
        val editorIdentity = systemVoiceButtonHoldEditorIdentity
        val panel = systemVoiceButtonHoldPanel
        val destinationCurrent = isVoiceDestinationCurrent(target, editorIdentity, panel)
        clearSystemVoiceButtonHoldState()
        systemVoiceSessionMode = null
        stopDictation(refreshUi = false)
        if (recognized.isNotBlank() && destinationCurrent) {
            onSpeechText(recognized, target)
        } else if (recognized.isNotBlank()) {
            Toast.makeText(
                this,
                if (uiLanguage == "ar") "تغيّر الحقل؛ أُهمل التفريغ لمنع إدراجه في مكان آخر." else "The input changed; the transcript was discarded to prevent inserting it elsewhere.",
                Toast.LENGTH_LONG,
            ).show()
        }
        refresh()
    }

    private fun clearSystemVoiceButtonHoldState() {
        systemVoiceButtonHoldFinalizeTimeout?.let(mainHandler::removeCallbacks)
        systemVoiceButtonHoldFinalizeTimeout = null
        systemVoiceButtonHoldActive = false
        systemVoiceButtonHoldReleased = false
        systemVoiceButtonHoldSegments.clear()
        systemVoiceButtonHoldTarget = TARGET_HOST
        systemVoiceButtonHoldEditorIdentity = null
        systemVoiceButtonHoldPanel = null
    }

    private fun createRecognitionListener(): RecognitionListener {
        val generation = dictationGeneration
        return object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) { }
        override fun onBeginningOfSpeech() { }
        override fun onRmsChanged(rmsdB: Float) { }
        override fun onBufferReceived(buffer: ByteArray?) { }
        override fun onEndOfSpeech() { }
        override fun onError(error: Int) {
            if (!dictationActive || generation != dictationGeneration) return
            if (systemVoiceSessionMode == SystemVoiceButtonMode.HOLD_TO_TALK) {
                if (systemVoiceButtonHoldReleased) {
                    finishSystemVoiceButtonHold()
                } else if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    scheduleSpeechRestart(250L)
                } else {
                    clearSystemVoiceButtonHoldState()
                    systemVoiceSessionMode = null
                    stopDictation()
                    if (error != SpeechRecognizer.ERROR_CLIENT) {
                        Toast.makeText(this@YamanIME, if (uiLanguage == "ar") "تعذّر التعرّف على الكلام." else "Speech recognition failed.", Toast.LENGTH_SHORT).show()
                    }
                }
                return
            }
            if (systemVoiceSessionMode == SystemVoiceButtonMode.SINGLE_TAP) {
                stopDictation()
                return
            }
            val delay = if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) 250L else 1200L
            scheduleSpeechRestart(delay)
        }
        override fun onResults(results: Bundle?) {
            if (!dictationActive || generation != dictationGeneration) return
            val recognized = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            when (SystemVoiceSessionPolicy.afterResult(systemVoiceSessionMode, systemVoiceButtonHoldReleased)) {
                SystemVoiceResultAction.RESTART -> {
                    if (recognized.isNotBlank()) onSpeechText(recognized)
                    scheduleSpeechRestart(250)
                }
                SystemVoiceResultAction.INSERT_ONCE_AND_STOP -> {
                    if (recognized.isNotBlank()) onSpeechText(recognized)
                    stopDictation()
                }
                SystemVoiceResultAction.COLLECT_AND_RESTART -> {
                    if (recognized.isNotBlank()) systemVoiceButtonHoldSegments += recognized.trim()
                    scheduleSpeechRestart(250)
                }
                SystemVoiceResultAction.FINALIZE_HOLD -> {
                    if (recognized.isNotBlank()) systemVoiceButtonHoldSegments += recognized.trim()
                    finishSystemVoiceButtonHold()
                }
            }
        }
        override fun onPartialResults(partialResults: Bundle?) { }
        override fun onEvent(eventType: Int, params: Bundle?) { }
        }
    }

    private fun scheduleSpeechRestart(delayMs: Long) {
        speechRestartRunnable?.let(mainHandler::removeCallbacks)
        val generation = dictationGeneration
        val task = Runnable {
            speechRestartRunnable = null
            if (dictationActive && generation == dictationGeneration) startSpeechSession()
        }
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
        dictationGeneration++
        dictationExpectedCursor = -1
        val wasActive = dictationActive
        val hadCloudRecording = voiceAudioRecorder != null
        voiceAudioRecorder?.cancel()
        voiceAudioRecorder = null
        voiceRecordingApiKey = null
        dictationActive = false
        systemVoiceSessionMode = null
        clearSystemVoiceButtonHoldState()
        speechRestartRunnable?.let(mainHandler::removeCallbacks)
        speechRestartRunnable = null
        runCatching { speechRecognizer?.stopListening() }
        runCatching { speechRecognizer?.cancel() }
        speechRecognizer?.destroy()
        speechRecognizer = null
        if (dictationTarget == TARGET_TRANSLATION &&
            (translationStatus.contains("Listening", true) || translationStatus.contains("الاستماع", true))) translationStatus = ""
        if ((wasActive || hadCloudRecording) && refreshUi) refresh()
    }

    private fun finishVoiceRecording() {
        val recorder = voiceAudioRecorder ?: return
        val provider = voiceRecordingProvider
        val target = voiceRecordingTarget
        val editorIdentity = voiceRecordingEditorIdentity
        val panel = voiceRecordingPanel
        val apiKey = voiceRecordingApiKey
        voiceAudioRecorder = null
        voiceRecordingApiKey = null
        dictationActive = false
        val audioFile = recorder.stop()
        if (target == TARGET_TRANSLATION) {
            translationStatus = if (uiLanguage == "ar") "جارٍ تفريغ التسجيل…" else "Transcribing recording…"
        }
        refresh()
        if (audioFile == null) {
            if (target == TARGET_TRANSLATION) translationStatus = if (uiLanguage == "ar") "لم يُلتقط صوت صالح للتفريغ." else "No usable audio was recorded."
            else Toast.makeText(this, if (uiLanguage == "ar") "لم يُلتقط صوت صالح للتفريغ." else "No usable audio was recorded.", Toast.LENGTH_LONG).show()
            refresh()
            return
        }
        if (apiKey.isNullOrBlank()) {
            audioFile.delete()
            if (target == TARGET_TRANSLATION) translationStatus = if (uiLanguage == "ar") "لا يوجد مفتاح محدد لهذا المزوّد." else "No key is selected for this provider."
            else Toast.makeText(this, if (uiLanguage == "ar") "لا يوجد مفتاح محدد لهذا المزوّد." else "No key is selected for this provider.", Toast.LENGTH_LONG).show()
            refresh()
            return
        }

        val generation = ++voiceTranscriptionGeneration
        val cancellation = if (VoiceTranscriptionProviderPolicy.isCloud(provider)) GroqTranscriptionCancellation() else null
        voiceTranscriptionInFlight = true
        voiceTranscriptionTarget = target
        voiceTranscriptionAudioFile = audioFile
        groqTranscriptionCancellation = cancellation
        if (target != TARGET_TRANSLATION) {
            Toast.makeText(this, if (uiLanguage == "ar") "جارٍ تفريغ التسجيل…" else "Transcribing recording…", Toast.LENGTH_LONG).show()
        }
        voiceTranscriptionTask = try {
            voiceTranscriptionExecutor.submit {
                var transcript: String? = null
                var errorCode: String? = null
                try {
                    if (Thread.currentThread().isInterrupted) throw InterruptedException()
                    transcript = when (provider) {
                        VoiceTranscriptionProvider.GROQ -> GroqTranscriptionClient().transcribe(
                            audioFile,
                            apiKey,
                            checkNotNull(cancellation),
                        ).let { raw ->
                            // وصل النص: لا تُضِعه بمهلة التفريغ أثناء التصحيح،
                            // فللتصحيح مهلة اتصال خاصة قصيرة.
                            mainHandler.post {
                                if (generation == voiceTranscriptionGeneration) {
                                    voiceTranscriptionTimeout?.let(mainHandler::removeCallbacks)
                                }
                            }
                            GroqTranscriptCorrector().correct(raw, apiKey, checkNotNull(cancellation))
                        }
                        VoiceTranscriptionProvider.GEMINI -> GeminiTranscriptionClient().transcribe(
                            audioFile,
                            apiKey,
                            checkNotNull(cancellation),
                        )
                        VoiceTranscriptionProvider.CLOUDFLARE -> CloudflareTranscriptionClient().transcribe(
                            audioFile,
                            apiKey,
                            checkNotNull(cancellation),
                        )
                        VoiceTranscriptionProvider.DEEPGRAM -> DeepgramTranscriptionClient().transcribe(
                            audioFile,
                            apiKey,
                            checkNotNull(cancellation),
                        )
                        VoiceTranscriptionProvider.ANDROID -> null
                    }
                    if (transcript.isNullOrBlank()) errorCode = "empty_transcript"
                } catch (error: GroqTranscriptionException) {
                    errorCode = error.code
                } catch (error: GeminiTranscriptionException) {
                    errorCode = error.code
                } catch (error: CloudflareTranscriptionException) {
                    errorCode = error.code
                } catch (error: DeepgramTranscriptionException) {
                    errorCode = error.code
                } catch (_: InterruptedException) {
                    errorCode = "cancelled"
                    Thread.currentThread().interrupt()
                } catch (_: Exception) {
                    errorCode = "network_error"
                } finally {
                    audioFile.delete()
                }
                mainHandler.post {
                    if (imeDestroyed || generation != voiceTranscriptionGeneration) return@post
                    voiceTranscriptionTimeout?.let(mainHandler::removeCallbacks)
                    voiceTranscriptionTimeout = null
                    groqTranscriptionCancellation = null
                    voiceTranscriptionAudioFile = null
                    voiceTranscriptionTask = null
                    voiceTranscriptionInFlight = false
                    val finalText = transcript?.trim().orEmpty()
                    if (errorCode == null && finalText.isNotBlank()) {
                        if (isVoiceDestinationCurrent(target, editorIdentity, panel)) {
                            onSpeechText(finalText, target)
                            if (target == TARGET_TRANSLATION) translationStatus = ""
                        } else {
                            val message = if (uiLanguage == "ar") "تغيّر الحقل؛ أُهمل التفريغ لمنع إدراجه في مكان آخر." else "The input changed; the transcript was discarded to prevent inserting it elsewhere."
                            if (target == TARGET_TRANSLATION) translationStatus = message
                            else Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                        }
                    } else if (errorCode != "cancelled") {
                        val message = voiceTranscriptionErrorText(provider, errorCode ?: "empty_transcript")
                        if (target == TARGET_TRANSLATION) translationStatus = message
                        else Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                    }
                    refresh()
                }
            }
        } catch (_: Exception) {
            cancellation?.cancel()
            audioFile.delete()
            voiceTranscriptionAudioFile = null
            groqTranscriptionCancellation = null
            voiceTranscriptionInFlight = false
            voiceTranscriptionTask = null
            val message = if (uiLanguage == "ar") "تعذّر بدء التفريغ. لم يُجرَ تبديل تلقائي للمزوّد." else "Could not start transcription. No automatic provider fallback was used."
            if (target == TARGET_TRANSLATION) translationStatus = message
            else Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            refresh()
            null
        }
        val requestTimeoutMs = when (provider) {
            VoiceTranscriptionProvider.GROQ -> GroqTranscriptionClient.REQUEST_TIMEOUT_MS
            VoiceTranscriptionProvider.GEMINI -> GeminiTranscriptionClient.REQUEST_TIMEOUT_MS
            VoiceTranscriptionProvider.CLOUDFLARE -> CloudflareTranscriptionClient.REQUEST_TIMEOUT_MS
            VoiceTranscriptionProvider.DEEPGRAM -> DeepgramTranscriptionClient.REQUEST_TIMEOUT_MS
            VoiceTranscriptionProvider.ANDROID -> 0L
        }
        if (requestTimeoutMs > 0L && voiceTranscriptionTask != null) {
            val timeout = Runnable {
                if (!imeDestroyed && generation == voiceTranscriptionGeneration && voiceTranscriptionInFlight) {
                    cancelVoiceTranscription(timeoutExceeded = true)
                }
            }
            voiceTranscriptionTimeout = timeout
            mainHandler.postDelayed(timeout, requestTimeoutMs)
        }
    }

    private fun cancelVoiceTranscription(timeoutExceeded: Boolean = false) {
        if (!voiceTranscriptionInFlight) return
        val target = voiceTranscriptionTarget
        voiceTranscriptionGeneration++
        voiceTranscriptionTimeout?.let(mainHandler::removeCallbacks)
        voiceTranscriptionTimeout = null
        groqTranscriptionCancellation?.cancel()
        groqTranscriptionCancellation = null
        voiceTranscriptionTask?.cancel(true)
        voiceTranscriptionTask = null
        voiceTranscriptionAudioFile?.delete()
        voiceTranscriptionAudioFile = null
        voiceTranscriptionInFlight = false
        if (timeoutExceeded) {
            val message = if (uiLanguage == "ar") {
                "انتهت مهلة التفريغ؛ أُلغي الطلب، ويمكنك التسجيل مجددًا."
            } else {
                "Transcription timed out and was cancelled; you can record again."
            }
            if (target == TARGET_TRANSLATION) translationStatus = message
            else Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        } else if (target == TARGET_TRANSLATION &&
            (translationStatus.contains("Transcribing", true) || translationStatus.contains("تفريغ", true))
        ) {
            translationStatus = ""
        }
        if (!imeDestroyed) refresh()
    }

    private fun isVoiceDestinationCurrent(target: String, editorIdentity: String?, panel: String?): Boolean {
        if (activeEditorIdentity != editorIdentity) return false
        return when (target) {
            TARGET_TRANSLATION -> activePanel == "translate"
            TARGET_AI -> activePanel == "ai"
            TARGET_SEARCH -> GoogleSearchSession.active &&
                (activePanel == "google" || (activePanel == "clip" && clipboardReturnPanel == "google"))
            else -> activePanel == panel && currentInputConnection != null
        }
    }

    private fun voiceTranscriptionErrorText(provider: VoiceTranscriptionProvider, error: String): String {
        val ar = uiLanguage == "ar"
        val providerName = when (provider) {
            VoiceTranscriptionProvider.GROQ -> "Groq"
            VoiceTranscriptionProvider.GEMINI -> "Gemini"
            VoiceTranscriptionProvider.CLOUDFLARE -> "Cloudflare"
            VoiceTranscriptionProvider.DEEPGRAM -> "Deepgram"
            VoiceTranscriptionProvider.ANDROID -> "Android"
        }
        return when (error) {
            "quota_exhausted" -> if (ar) "تم بلوغ حصة المزوّد. توقّف التفريغ؛ لا تدوير للمفاتيح أو تبديل مدفوع." else "Provider quota reached. Transcription stopped; no key rotation or paid fallback was used."
            "invalid_api_key", "missing_api_key" -> if (ar) "رفض المزوّد المفتاح المحدد. راجعه في إعدادات الصوت." else "The provider rejected the selected key. Check it in Voice settings."
            "file_too_large" -> if (ar) "تجاوز التسجيل الحد المسموح لهذا المزوّد؛ لم يُرسل." else "The recording exceeded this provider's size limit and was not sent."
            "empty_audio", "audio_read_failed" -> if (ar) "تعذّر قراءة التسجيل الصوتي." else "The audio recording could not be read."
            "empty_transcript" -> if (ar) "لم يتعرّف المزوّد على كلام في التسجيل." else "The provider returned no recognized speech."
            "request_timeout" -> if (ar) "انتهت مهلة التفريغ. لم يُعاد الطلب تلقائيًا." else "Transcription timed out. The request was not retried automatically."
            "request_rejected" -> if (ar) "رفض المزوّد تنسيق التسجيل أو الطلب." else "The provider rejected the audio or request format."
            "cancelled" -> if (ar) "أُلغي التفريغ." else "Transcription was cancelled."
            else -> if (ar) "تعذّر الاتصال بـ $providerName. لم يُجرَ تبديل تلقائي." else "Could not reach $providerName. No automatic fallback was used."
        }
    }

    private fun onSpeechText(
        text: String,
        target: String = dictationTarget,
        appendTrailingSpace: Boolean = target != TARGET_TRANSLATION,
    ) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return
        val insertionText = cleanText + if (appendTrailingSpace) " " else ""
        dictationOwnSelectionUntil = SystemClock.uptimeMillis() + 1500L
        dictationExpectedCursor = if (hostSelectionStart >= 0 && hostSelectionEnd >= 0) {
            minOf(hostSelectionStart, hostSelectionEnd) + insertionText.length
        } else -1
        suggestionSuppression.resetManualProgress()
        if (target == TARGET_TRANSLATION) {
            val insertionPoint = minOf(translationSelectionStart, translationSelectionEnd)
                .coerceIn(0, translationDraft.length)
            val separator = if (insertionPoint > 0 && !translationDraft[insertionPoint - 1].isWhitespace()) " " else ""
            replaceTranslationSelection(separator + insertionText)
        } else if (target == TARGET_AI) {
            root?.appendAiPromptText(insertionText)
        } else if (target == TARGET_SEARCH) {
            if (activePanel == "clip" && clipboardReturnPanel == "google") {
                activePanel = "google"
                clipboardReturnPanel = null
                root?.setPanel("google")
            }
            root?.appendGoogleSearchText(insertionText)
        } else {
            currentInputConnection?.commitText(insertionText, 1)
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
        val message = if (uiLanguage == "ar") "أنت غير متصل بالإنترنت" else "You are offline."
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

    private fun invalidateVisibleClipboardCache() {
        sortedClipboardEntriesCache = null
        clipboardRowsSnapshotCache = null
    }

    private fun visibleClips(): List<ClipEntry> = sortedClipboardEntriesCache ?: clips
        .let {
            ClipboardHistoryDisplayPolicy.topEntries(
                entries = it,
                comparator = compareByDescending<ClipEntry> { entry -> entry.pinned }
                    .thenByDescending { entry -> entry.time },
                // أثناء البحث تصل الواجهة الحافظة كاملة، لا الأخيرة فقط،
                // فلا حاجة لفتح زر المزيد قبل البحث.
                visibleLimit = ClipboardHistoryDisplayPolicy.visibleLimitForSearch(
                    query = clipboardSearchQuery,
                    totalEntries = it.size,
                    currentVisibleLimit = visibleClipboardLimit,
                ),
            )
        }
        .also { sortedClipboardEntriesCache = it }

    private fun visibleClipboardRows(): List<Pair<String, Boolean>> = clipboardRowsSnapshotCache ?: visibleClips()
        .map { it.text to it.pinned }
        .also { clipboardRowsSnapshotCache = it }

    private fun clipAt(index: Int?): ClipEntry? = index?.let { visibleClips().getOrNull(it) }

    private fun clearClipboardSuggestionExpiry() {
        clipboardSuggestionExpiry?.let(mainHandler::removeCallbacks)
        clipboardSuggestionExpiry = null
    }

    private fun scheduleClipboardSuggestionExpiry() {
        clearClipboardSuggestionExpiry()
        val delayMillis = clipboardSuggestionState.millisUntilExpiry() ?: return
        val expiry = Runnable {
            clipboardSuggestionExpiry = null
            if (clipboardSuggestionState.expireIfStale() && !imeDestroyed && isInputViewShown) refresh()
        }
        clipboardSuggestionExpiry = expiry
        mainHandler.postDelayed(expiry, delayMillis)
    }

    private fun discardIgnoredClipboardSuggestion() {
        if (clipboardSuggestionState.visibleText == null) return
        clipboardSuggestionState.onSuggestionIgnored()
        clearClipboardSuggestionExpiry()
    }

    private fun handlePrimaryClipboardChanged() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { handlePrimaryClipboardChanged() }
            return
        }
        if (imeDestroyed) return
        val keyboardVisible = isInputViewShown
        val previouslyVisible = clipboardSuggestionState.visibleText
        // A notification is a new copy even when its text matches the previous clip.
        lastClipboardFingerprint = null
        capturePrimaryClip(
            updateSuggestion = keyboardVisible,
            inputIsSensitive = isSensitiveInput(),
        )
        if (keyboardVisible && previouslyVisible != null && clipboardSuggestionState.visibleText == null) refresh()
    }

    private fun capturePrimaryClip(updateSuggestion: Boolean, inputIsSensitive: Boolean) {
        fun invalidateSuggestion() {
            lastClipboardFingerprint = null
            clipboardSuggestionState.onClipboardUnavailable()
            clearClipboardSuggestionExpiry()
        }
        if (inputIsSensitive) {
            invalidateSuggestion()
            return
        }
        try {
            val clip = clipboard.primaryClip ?: run { invalidateSuggestion(); return }
            if (clip.itemCount < 1) { invalidateSuggestion(); return }
            val description = clip.description
            if (description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) {
                invalidateSuggestion()
                return
            }
            if (!description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) &&
                !description.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)) {
                invalidateSuggestion()
                return
            }

            val copiedTexts = (0 until clip.itemCount).mapNotNull { index ->
                val item = clip.getItemAt(index)
                item.text?.toString()
                    ?: item.htmlText?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString() }
            }.filter { it.isNotBlank() }.map { it.take(8000) }
            if (copiedTexts.isEmpty()) { invalidateSuggestion(); return }

            var historyChanged = false
            copiedTexts.forEach { text ->
                if (clips.lastOrNull()?.text == text) return@forEach
                clips.add(ClipEntry(text))
                historyChanged = true
                trimClipboardHistoryToCapacity()
            }
            if (historyChanged) {
                invalidateVisibleClipboardCache()
                saveClips()
            }

            val timestamp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) description.timestamp else 0L
            val ageAtObservationMillis = if (timestamp > 0L) {
                (System.currentTimeMillis() - timestamp).coerceAtLeast(0L)
            } else 0L
            val fingerprint = if (timestamp > 0L) {
                "$timestamp\u0000${copiedTexts.joinToString("\u0000")}"
            } else copiedTexts.joinToString("\u0000")
            val isNewClipboardEvent = fingerprint != lastClipboardFingerprint
            if (isNewClipboardEvent) {
                lastClipboardFingerprint = fingerprint
                clipboardSuggestionState.onClipboardCopied(
                    copiedTexts.first(),
                    keyboardVisible = updateSuggestion,
                    ageAtObservationMillis = ageAtObservationMillis,
                )
                scheduleClipboardSuggestionExpiry()
            }
            if ((historyChanged && activePanel == "clip") || (updateSuggestion && isNewClipboardEvent)) refresh()
        } catch (_: SecurityException) {
            // Android may deny reads when the IME is not the active input method or focused editor.
            invalidateSuggestion()
        } catch (_: RuntimeException) {
            // Some clipboard providers expose content that is unavailable to this IME process.
            invalidateSuggestion()
        }
    }

    private fun savePrimaryClip() {
        capturePrimaryClip(updateSuggestion = false, inputIsSensitive = isSensitiveInput())
    }

    private fun saveClips() {
        if (!clipboardHistoryLoaded) {
            clipboardSavePending = true
            return
        }
        localPrefs.edit().putString("clipboard_history", serializeClipboardEntries(clips)).apply()
        clipboardSavePending = false
    }

    private fun trimClipboardHistoryToCapacity() {
        val previousSize = clips.size
        ClipboardHistoryCapacity.trimToLimit(clips, prefs.clipboardHistoryLimit) { it.pinned }
        if (clips.size != previousSize) invalidateVisibleClipboardCache()
    }

    private fun serializeClipboardEntries(entries: List<ClipEntry>): String {
        val array = JSONArray()
        entries.forEach { array.put(JSONObject().put("text", it.text).put("pin", it.pinned).put("time", it.time)) }
        return array.toString()
    }

    private fun parseClipboardEntries(serialized: String?): List<ClipEntry> = runCatching {
        val array = JSONArray(serialized ?: "[]")
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            ClipEntry(item.optString("text"), item.optBoolean("pin"), item.optLong("time"))
        }
    }.getOrDefault(emptyList())

    private fun mergeClipboardEntries(entries: List<ClipEntry>) {
        val currentByText = clips.associateBy { it.text }
        var changed = false
        entries.forEach { entry ->
            val current = currentByText[entry.text]
            if (current == null) {
                clips += entry
                changed = true
            } else if (entry.pinned && !current.pinned) {
                current.pinned = true
                changed = true
            }
        }
        if (changed) invalidateVisibleClipboardCache()
    }

    private fun beginClipboardDelete() {
        if (!clipboardHistoryLoaded || clips.isEmpty()) return
        val pendingEntries = clipboardDeleteUndoState.snapshotJson?.let(::parseClipboardEntries).orEmpty()
        val snapshotEntries = (pendingEntries + clips).distinctBy { it.text }
        clipboardDeleteUndoState.begin(serializeClipboardEntries(snapshotEntries), System.currentTimeMillis())
        saveClipboardDeleteUndoPersistence()
        clips.clear()
        invalidateVisibleClipboardCache()
        saveClips()
        lastClipboardFingerprint = null
        clipboardSuggestionState.onClipboardUnavailable()
        clearClipboardSuggestionExpiry()
        clearPrimaryClipboard()
        activePanel = "clip"
        scheduleClipboardDeleteUndoExpiry()
        refresh()
    }

    private fun undoClipboardDelete() {
        val snapshot = clipboardDeleteUndoState.restore(System.currentTimeMillis())
        clearClipboardDeleteUndoPersistence()
        if (snapshot != null) {
            mergeClipboardEntries(parseClipboardEntries(snapshot))
            trimClipboardHistoryToCapacity()
            saveClips()
        }
        scheduleClipboardDeleteUndoExpiry()
        refresh()
    }

    private fun permanentlyDeleteClipboardSnapshot() {
        clipboardDeleteUndoState.clear()
        clearClipboardDeleteUndoPersistence()
        scheduleClipboardDeleteUndoExpiry()
        refresh()
    }

    private fun clearPrimaryClipboard() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                clipboard.clearPrimaryClip()
            } else {
                clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        }
    }

    private fun saveClipboardDeleteUndoPersistence() {
        val snapshot = clipboardDeleteUndoState.snapshotJson ?: return clearClipboardDeleteUndoPersistence()
        localPrefs.edit()
            .putString(CLIPBOARD_DELETE_UNDO_SNAPSHOT_KEY, snapshot)
            .putLong(CLIPBOARD_DELETE_UNDO_EXPIRES_AT_KEY, clipboardDeleteUndoState.expiresAtMillis)
            .apply()
    }

    private fun clearClipboardDeleteUndoPersistence() {
        localPrefs.edit()
            .remove(CLIPBOARD_DELETE_UNDO_SNAPSHOT_KEY)
            .remove(CLIPBOARD_DELETE_UNDO_EXPIRES_AT_KEY)
            .apply()
    }

    private fun clearClipboardDeleteUndoExpiry() {
        clipboardDeleteUndoExpiry?.let(mainHandler::removeCallbacks)
        clipboardDeleteUndoExpiry = null
    }

    private fun scheduleClipboardDeleteUndoExpiry() {
        clearClipboardDeleteUndoExpiry()
        if (!clipboardDeleteUndoState.isPending) return
        val now = System.currentTimeMillis()
        val remaining = clipboardDeleteUndoState.remainingMillis(now)
        if (remaining <= 0L) {
            if (clipboardDeleteUndoState.expireIfNeeded(now)) clearClipboardDeleteUndoPersistence()
            if (activePanel == "clip" && !imeDestroyed) refresh()
            return
        }
        val delay = if (activePanel == "clip") minOf(remaining, 1_000L) else remaining
        val expiry = Runnable {
            clipboardDeleteUndoExpiry = null
            if (clipboardDeleteUndoState.expireIfNeeded(System.currentTimeMillis())) {
                clearClipboardDeleteUndoPersistence()
            }
            if (imeDestroyed) return@Runnable
            if (activePanel == "clip") refresh()
            if (clipboardDeleteUndoState.isPending) scheduleClipboardDeleteUndoExpiry()
        }
        clipboardDeleteUndoExpiry = expiry
        mainHandler.postDelayed(expiry, delay.coerceAtLeast(1L))
    }

    private fun loadLocalData() {
        suggestionSuppression.load(
            runCatching { localPrefs.getStringSet("suppressed_suggestions", emptySet()).orEmpty() }
                .getOrDefault(emptySet()),
        )
        loadLearnedData()
        loadChinesePinyinLearning()
        loadLearnedEmojiContexts()
        if (dialectCorpusReady) loadArabicDialectLearning()
    }

    private fun loadDeferredPanelDataInBackground() {
        if (imeDestroyed || clipboardHistoryLoaded || deferredPanelDataLoadInProgress) return
        deferredPanelDataLoadInProgress = true
        clipboardHistoryLoading = true
        val generation = ++deferredPanelDataGeneration
        if (activePanel == "clip") refresh()
        try {
            startupTaskExecutor.execute {
                val storedClipJson = runCatching { localPrefs.getString("clipboard_history", "[]") }.getOrNull()
                val storedUndoSnapshot = runCatching { localPrefs.getString(CLIPBOARD_DELETE_UNDO_SNAPSHOT_KEY, null) }.getOrNull()
                val storedUndoExpiresAt = runCatching { localPrefs.getLong(CLIPBOARD_DELETE_UNDO_EXPIRES_AT_KEY, 0L) }.getOrDefault(0L)
                val storedRecentEmojis = parseStoredStringArray(
                    runCatching { localPrefs.getString("recent_emojis", "[]") }.getOrNull(),
                )
                val normalizedRecentEmojis = storedRecentEmojis.filter(::isSingleRecentEmoji).distinct().take(48)
                val storedQuranHistory = parseStoredStringArray(
                    runCatching { localPrefs.getString("quran_history", "[]") }.getOrNull(),
                )
                val normalizedQuranHistory = storedQuranHistory.asReversed().fold(emptyList<String>()) { current, key ->
                    QuranSearch.addToHistory(current, key)
                }
                val loaded = DeferredPanelData(
                    clips = parseClipboardEntries(storedClipJson),
                    undoSnapshot = storedUndoSnapshot,
                    undoExpiresAt = storedUndoExpiresAt,
                    storedRecentEmojis = storedRecentEmojis,
                    recentEmojis = normalizedRecentEmojis,
                    quranHistory = normalizedQuranHistory,
                )
                mainHandler.post {
                    if (imeDestroyed || generation != deferredPanelDataGeneration) return@post
                    deferredPanelDataLoadInProgress = false
                    mergeClipboardEntries(loaded.clips)
                    val sizeBeforeTrim = clips.size
                    clipboardHistoryLoaded = true
                    clipboardHistoryLoading = false
                    trimClipboardHistoryToCapacity()
                    val wasTrimmed = clips.size != sizeBeforeTrim
                    val currentRecentEmojis = recentEmojis.toList()
                    recentEmojis.clear()
                    recentEmojis.addAll((currentRecentEmojis + loaded.recentEmojis).distinct().take(48))
                    val currentQuranHistory = quranHistory.toList()
                    val mergedQuranHistory = currentQuranHistory.asReversed().fold(loaded.quranHistory) { current, key ->
                        QuranSearch.addToHistory(current, key)
                    }
                    quranHistory.clear()
                    quranHistory.addAll(mergedQuranHistory)
                    if (currentQuranHistory.isNotEmpty()) {
                        localPrefs.edit().putString("quran_history", JSONArray(mergedQuranHistory).toString()).apply()
                    }
                    if (recentEmojis != loaded.storedRecentEmojis) {
                        localPrefs.edit().putString("recent_emojis", JSONArray(recentEmojis).toString()).apply()
                    }
                    if (clipboardDeleteUndoState.restorePersisted(
                            loaded.undoSnapshot,
                            loaded.undoExpiresAt,
                            System.currentTimeMillis(),
                        )
                    ) {
                        scheduleClipboardDeleteUndoExpiry()
                    } else {
                        clearClipboardDeleteUndoPersistence()
                    }
                    if (wasTrimmed || clipboardSavePending) saveClips()
                    if (activePanel == "clip" || activePanel == "quran" || activePanel == "emoji") refresh()
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            deferredPanelDataLoadInProgress = false
            clipboardHistoryLoading = false
            if (activePanel == "clip") refresh()
        }
    }

    private fun parseStoredStringArray(serialized: String?): List<String> = runCatching {
        val array = JSONArray(serialized ?: "[]")
        (0 until array.length()).map { array.getString(it) }
    }.getOrDefault(emptyList())

    private fun reloadSyncedLocalData() {
        if (deferredPanelDataLoadInProgress && !clipboardHistoryLoaded) {
            deferredPanelDataGeneration++
            deferredPanelDataLoadInProgress = false
            clipboardHistoryLoading = false
        }
        suggestionSuppression.load(
            runCatching { localPrefs.getStringSet("suppressed_suggestions", emptySet()).orEmpty() }
                .getOrDefault(emptySet()),
        )
        recentEmojis.clear()
        quranHistory.clear()
        loadRecentEmojiAndQuranHistory()
        targetLanguage = localPrefs.getString("translate_target", "en") ?: "en"
        if (!TranslationLanguages.isSupportedTarget(
                targetLanguage,
                localLanguageSupported = { LocalTranslationEngine.isSupported(it) },
            )
        ) targetLanguage = "en"
        recentTargetLanguages = localPrefs.getString("recent_translate_targets", "")
            ?.split(',')?.filter { it.isNotBlank() }.orEmpty().ifEmpty { listOf(targetLanguage) }
        learnedWordsByLanguage.values.forEach { it.clear() }
        learnedNextWordsByLanguage.values.forEach { it.clear() }
        learnedRecentNextWordsByLanguage.values.forEach { it.clear() }
        learnedEmojiContextsByLanguage.values.forEach { it.clear() }
        pendingChinesePinyinSelection = null
        pendingChineseContext = null
        arabicDialectProfile.clear()
        favoriteArabicPhrases.clear()
        dialectLearningVersion++
        clearAcceptedDialectSuggestions()
        skipNextCompletedWordAfterShortcut = false
        loadLearnedData()
        loadChinesePinyinLearning()
        loadLearnedEmojiContexts()
        if (dialectCorpusReady) loadArabicDialectLearning()
        if (!clipboardHistoryLoaded && (deferredStartupWorkStarted || activePanel in setOf("clip", "quran", "emoji"))) {
            loadDeferredPanelDataInBackground()
        }
    }

    private fun loadRecentEmojiAndQuranHistory() {
        loadRecentEmojiHistory()
        val storedQuranHistory = runCatching {
            val a = JSONArray(localPrefs.getString("quran_history", "[]"))
            (0 until a.length()).map { a.getString(it) }
        }.getOrDefault(emptyList())
        quranHistory.addAll(storedQuranHistory.asReversed().fold(emptyList<String>()) { current, key ->
            QuranSearch.addToHistory(current, key)
        })
    }

    private fun loadRecentEmojiHistory() {
        val stored = runCatching {
            val array = JSONArray(localPrefs.getString("recent_emojis", "[]"))
            (0 until array.length()).map { array.getString(it) }
        }.getOrDefault(emptyList())
        val normalized = stored.filter(::isSingleRecentEmoji).distinct().take(48)
        recentEmojis.clear()
        recentEmojis.addAll(normalized)
        if (normalized != stored) {
            localPrefs.edit().putString("recent_emojis", JSONArray(normalized).toString()).apply()
        }
    }

    private fun notifySyncDataChanged(key: String) {
        if (ImeSyncPolicy.isSyncablePreference(key)) YamanSync.onLocalDataChanged(applicationContext)
    }

    private fun loadChinesePinyinLearning() {
        val rejected = chinesePinyinLearning.load(localPrefs.getString("learned_chinese_pinyin", null))
        if (!rejected) return
        localPrefs.edit().putString("learned_chinese_pinyin", chinesePinyinLearning.serialize()).apply()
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
        val cleanedStored = JSONObject()
        var removedBlockedContext = false
        while (keys.hasNext()) {
            val key = keys.next()
            val parts = key.split('|', limit = 2)
            val contextText = parts.getOrNull(1) ?: key
            val cue = parts.getOrNull(1)?.let(EmojiContextSuggestions::normalize).orEmpty()
            val exclusionPolicy = ArabicWordExclusionPolicyProvider.current()
            if (exclusionPolicy.containsBlockedWord(contextText) || exclusionPolicy.containsBlockedWord(cue)) {
                removedBlockedContext = true
                continue
            }
            cleanedStored.put(key, stored.opt(key) ?: JSONObject.NULL)
            if (target.size >= MAX_LEARNED_EMOJI_CONTEXTS) continue
            val mode = when (parts.firstOrNull()) {
                "trigger" -> EmojiContextMode.TRIGGER
                "next" -> EmojiContextMode.NEXT
                else -> null
            } ?: continue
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
        if (removedBlockedContext) {
            localPrefs.edit().putString("learned_emoji_contexts_${language.id}", cleanedStored.toString()).apply()
            notifySyncDataChanged("learned_emoji_contexts_${language.id}")
        }
    }

    private fun loadLearnedData() {
        val hasLegacy = localPrefs.contains("learned_words") || localPrefs.contains("learned_next_words")
        var excludedStoredEntry = false
        Lang.values().forEach { language ->
            if (readLearnedWords(localPrefs.getString("learned_words_${language.id}", null), language)) excludedStoredEntry = true
            if (readLearnedTransitions(localPrefs.getString("learned_next_words_${language.id}", null), language)) excludedStoredEntry = true
            val recentKey = "learned_recent_next_words_${language.id}"
            if (localPrefs.contains(recentKey) &&
                readLearnedRecentTransitions(localPrefs.getString(recentKey, null), language)
            ) excludedStoredEntry = true
        }
        if (hasLegacy) {
            val oldWords = localPrefs.getString("learned_words", "{}")
            val oldTransitions = localPrefs.getString("learned_next_words", "{}")
            Lang.values().forEach { language ->
                if (readLearnedWords(oldWords, language)) excludedStoredEntry = true
                if (readLearnedTransitions(oldTransitions, language)) excludedStoredEntry = true
            }
        }
        val expanded = Lang.values().map { restoreRecentNextWordsFromCounts(it) }.any { it }
        val pruned = Lang.values().map { suggestionLearningByLanguage.getValue(it).pruneBlockedEntries() }.any { it }
        // التحميل عدّل الخرائط مباشرة، فتُبنى فهارس البادئة والهوية عليها.
        Lang.values().forEach { suggestionLearningByLanguage.getValue(it).rebuildIndexes() }
        if (hasLegacy || expanded || pruned || excludedStoredEntry) {
            val editor = localPrefs.edit()
            Lang.values().forEach { language -> writeLearnedData(language, editor) }
            if (hasLegacy) editor.remove("learned_words").remove("learned_next_words")
            editor.apply()
            if (pruned || excludedStoredEntry) {
                Lang.values().forEach { language -> notifySyncDataChanged("learned_words_${language.id}") }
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

    private fun readLearnedWords(serialized: String?, language: Lang): Boolean {
        var excludedEntry = false
        runCatching {
            val source = JSONObject(serialized ?: "{}")
            val target = learnedWordsByLanguage.getValue(language)
            val keys = source.keys()
            while (keys.hasNext()) {
                val storedKey = keys.next()
                val key = storedKey.lowercase(language.locale)
                val count = source.optInt(storedKey).coerceIn(1, 1000)
                if (ArabicWordExclusionPolicyProvider.current().isBlockedWord(key)) {
                    excludedEntry = true
                    continue
                }
                if (target.size < MAX_LEARNED_WORDS && isLearnableSuggestionWord(key, language)) {
                    target[key] = maxOf(target[key] ?: 0, count)
                }
            }
        }
        return excludedEntry
    }

    private fun readLearnedTransitions(serialized: String?, language: Lang): Boolean {
        var excludedEntry = false
        runCatching {
            val outer = JSONObject(serialized ?: "{}")
            val target = learnedNextWordsByLanguage.getValue(language)
            val contexts = outer.keys()
            var total = target.values.sumOf { it.size }
            while (contexts.hasNext()) {
                val storedContext = contexts.next()
                val context = storedContext.lowercase(language.locale)
                val globalRecent = context == LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT
                val sentenceStart = context.startsWith(LocalSuggestionLearningData.SENTENCE_START_CONTEXT_PREFIX)
                val contextText = if (sentenceStart) context.removePrefix(LocalSuggestionLearningData.SENTENCE_START_CONTEXT_PREFIX) else context
                if (ArabicWordExclusionPolicyProvider.current().containsBlockedWord(contextText)) {
                    excludedEntry = true
                    continue
                }
                val contextTokens = languageWordRegex(language).findAll(contextText)
                    .map { suggestionIdentityKey(it.value, language) }.toList()
                val emptySentenceStart = sentenceStart && contextTokens.isEmpty()
                if (!globalRecent && !emptySentenceStart && (contextTokens.isEmpty() || contextTokens.size > LocalSuggestionLearningData.DEFAULT_MAX_CONTEXT_WORDS || contextTokens.any { !isSuggestionLanguageText(it, language) })) continue
                if (globalRecent && contextTokens.isNotEmpty()) continue
                val source = outer.optJSONObject(storedContext) ?: continue
                val keys = source.keys()
                val normalizedContext = when {
                    globalRecent -> LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT
                    sentenceStart -> LocalSuggestionLearningData.SENTENCE_START_CONTEXT_PREFIX + contextTokens.joinToString(" ")
                    else -> contextTokens.joinToString(" ")
                }
                val followers = target.getOrPut(normalizedContext) { linkedMapOf() }
                while (keys.hasNext()) {
                    val storedWord = keys.next()
                    val word = storedWord.lowercase(language.locale)
                    val count = source.optInt(storedWord).coerceIn(1, 1000)
                    if (ArabicWordExclusionPolicyProvider.current().isBlockedWord(word)) {
                        excludedEntry = true
                        continue
                    }
                    if (total < MAX_LEARNED_TRANSITIONS && isSuggestionCandidateForLanguage(word, language)) {
                        followers[word] = maxOf(followers[word] ?: 0, count)
                        total++
                    }
                }
                if (followers.isEmpty()) target.remove(normalizedContext)
            }
        }
        return excludedEntry
    }

    private fun readLearnedRecentTransitions(serialized: String?, language: Lang): Boolean {
        var excludedEntry = false
        runCatching {
            val outer = JSONObject(serialized ?: "{}")
            val target = learnedRecentNextWordsByLanguage.getValue(language)
            val contexts = outer.keys()
            while (contexts.hasNext()) {
                val storedContext = contexts.next()
                val context = storedContext.lowercase(language.locale)
                if (context.startsWith(LocalSuggestionLearningData.CHOICE_CONTEXT_PREFIX)) {
                    // سياقات الأحرف (الصينية واليابانية) تُحفظ بمفتاحها كما هو.
                    val source = outer.optJSONArray(storedContext) ?: continue
                    val choices = (0 until source.length()).map { source.optString(it).trim() }
                        .filter { !ArabicWordExclusionPolicyProvider.current().isBlockedWord(it) &&
                            isSuggestionCandidateForLanguage(it, language) }
                        .distinct().take(RECENT_CONTEXT_SUGGESTIONS)
                    if (choices.isNotEmpty()) target[context] = choices.toMutableList()
                    continue
                }
                val globalRecent = context == LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT
                val sentenceStart = context.startsWith(LocalSuggestionLearningData.SENTENCE_START_CONTEXT_PREFIX)
                val contextText = if (sentenceStart) context.removePrefix(LocalSuggestionLearningData.SENTENCE_START_CONTEXT_PREFIX) else context
                if (ArabicWordExclusionPolicyProvider.current().containsBlockedWord(contextText)) {
                    excludedEntry = true
                    continue
                }
                val contextTokens = languageWordRegex(language).findAll(contextText)
                    .map { suggestionIdentityKey(it.value, language) }.toList()
                val emptySentenceStart = sentenceStart && contextTokens.isEmpty()
                if (!globalRecent && !emptySentenceStart && (contextTokens.isEmpty() || contextTokens.size > LocalSuggestionLearningData.DEFAULT_MAX_CONTEXT_WORDS || contextTokens.any { !isSuggestionLanguageText(it, language) })) continue
                if (globalRecent && contextTokens.isNotEmpty()) continue
                val source = outer.optJSONArray(storedContext) ?: continue
                val recent = mutableListOf<String>()
                for (index in 0 until source.length()) {
                    val word = source.optString(index).trim().lowercase(language.locale)
                    if (ArabicWordExclusionPolicyProvider.current().isBlockedWord(word)) {
                        excludedEntry = true
                        continue
                    }
                    if (recent.size < RECENT_CONTEXT_SUGGESTIONS &&
                        isSuggestionCandidateForLanguage(word, language) && word !in recent
                    ) recent.add(word)
                }
                val normalizedContext = when {
                    globalRecent -> LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT
                    sentenceStart -> LocalSuggestionLearningData.SENTENCE_START_CONTEXT_PREFIX + contextTokens.joinToString(" ")
                    else -> contextTokens.joinToString(" ")
                }
                if (recent.isNotEmpty()) target[normalizedContext] = recent
            }
        }
        return excludedEntry
    }

    private fun translationPermissionResult(granted: Boolean) {
        permissionRequestInProgress = false
        if (granted) beginDictation()
        else {
            dictationActive = false
            Toast.makeText(this, if (uiLanguage == "ar") "يلزم إذن الميكروفون للإملاء الصوتي." else "Microphone permission is required for voice typing.", Toast.LENGTH_LONG).show()
            refresh()
        }
    }

    private fun requestSpaceDictationPermission() {
        pendingSpaceDictationSetting = true
        permissionRequestInProgress = true
        runCatching {
            startActivity(
                Intent(this, MicPermissionActivity::class.java)
                    .putExtra(MicPermissionActivity.EXTRA_PURPOSE, MicPermissionActivity.PURPOSE_SPACE_DICTATION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure {
            pendingSpaceDictationSetting = false
            permissionRequestInProgress = false
            Toast.makeText(this, if (uiLanguage == "ar") "تعذّر طلب إذن الميكروفون." else "Could not request microphone permission.", Toast.LENGTH_LONG).show()
            refresh()
        }
    }

    private fun spaceDictationPermissionResult(granted: Boolean) {
        permissionRequestInProgress = false
        val shouldEnable = pendingSpaceDictationSetting
        pendingSpaceDictationSetting = false
        if (granted && shouldEnable) {
            val key = LongPressKeyTarget.SPACE.actionPreferenceKey
            KeyboardPreferences.set(this, key, KeyLongPressAction.SPEECH_TO_TEXT.storedValue)
            if (ImeSyncPolicy.isSyncablePreference(key)) notifySyncDataChanged(key)
        } else if (!granted && shouldEnable) {
            Toast.makeText(this, if (uiLanguage == "ar") "يلزم إذن الميكروفون لتفعيل إملاء المسافة." else "Microphone permission is required to enable Space dictation.", Toast.LENGTH_LONG).show()
        }
        refresh()
    }

    companion object {
        private const val TARGET_HOST = "host"
        private const val TARGET_AI = "ai"
        private const val TARGET_SEARCH = "search"
        private val AI_WORD_LIMITS = setOf(30, 50, 75, 100, 150)
        private const val TARGET_TRANSLATION = "translation"
        private const val MAX_SUGGESTION_ENGINE_LOAD_RETRIES = 3
        private const val SUGGESTION_ENGINE_LOAD_RETRY_THROTTLE_MS = 2_000L
        private const val FIRST_SHOW_REFRESH_DELAY_MS = 16L
        private const val FIRST_SHOW_REFRESH_FALLBACK_DELAY_MS = 250L
        private const val SECONDARY_STARTUP_DELAY_MS = 250L
        private const val OFFLINE_NOTICE_DURATION_MS = 2_000L
        private const val CLIPBOARD_DELETE_UNDO_SNAPSHOT_KEY = "clipboard_delete_undo_snapshot"
        private const val CLIPBOARD_DELETE_UNDO_EXPIRES_AT_KEY = "clipboard_delete_undo_expires_at"
        private const val MAX_LEARNED_WORDS = 3000
        private const val MAX_LEARNED_TRANSITIONS = 25_000
        private const val LEARNED_WORDS_PERSIST_DELAY_MS = 1_500L
        private const val MAX_LEARNED_EMOJI_CONTEXTS = 400
        private const val MAX_DIALECT_PROFILE_SCORE = 100000
        private const val MAX_DIALECT_FAVORITES = 120
        private const val MAX_TRACKED_DIALECT_PREFIX_WORDS = 4
        private const val RECENT_CONTEXT_SUGGESTIONS = 7
        private val WORD_REGEX = Regex("[\\p{L}][\\p{L}\\p{M}'’]*")
        private var active: WeakReference<YamanIME>? = null
        fun onMicPermissionResult(granted: Boolean, purpose: String) {
            val ime = active?.get() ?: return
            ime.mainHandler.post {
                if (ime.imeDestroyed) return@post
                if (purpose == MicPermissionActivity.PURPOSE_SPACE_DICTATION) ime.spaceDictationPermissionResult(granted)
                else ime.translationPermissionResult(granted)
            }
        }
    }
}

/** Exact sync scope mirrored by YamanSync's server payload allowlist. */
internal object ImeSyncPolicy {
    private val settings = setOf("key_height", "key_gap", "font_size", "font_weight", "theme", QuranDisplayStyles.PREFERENCE_KEY, "default_language",
        "enabled_keyboard_languages", "app_language", "learn_words", "seven_suggestions", "toolbar_order",
        "long_press_space_action", "long_press_enter_action", "long_press_backspace_action",
        "long_press_space_speed", "long_press_enter_speed", "long_press_backspace_speed",
        "long_press_space_undo_enabled", "long_press_enter_undo_enabled",
        "enter_blank_line_count",
        "translate_target", "recent_translate_targets", "recent_emojis", "quran_history", "suppressed_suggestions")
    fun isSyncablePreference(key: String): Boolean = key in settings ||
        key.matches(Regex("learned_(words|next_words|recent_next_words|emoji_contexts)_(en|ar)")) ||
        key == "arabic_dialect_profile" || key == "favorite_arabic_dialect_phrases"
}
