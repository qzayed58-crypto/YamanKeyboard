package com.yaman.keyboard

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.yaman.keyboard.ai.AiAnswerProvider
import com.yaman.keyboard.ai.AiApiKeyStore
import com.yaman.keyboard.ai.AiApiKeySummary
import com.yaman.keyboard.ime.AppLanguageResolver
import com.yaman.keyboard.ime.FullScreenSettingsPolicy
import com.yaman.keyboard.ime.KeyAction
import com.yaman.keyboard.ime.KeyboardAppearancePreferences
import com.yaman.keyboard.ime.KeyboardBackgroundImageStore
import com.yaman.keyboard.ime.KeyboardBackgroundPickerActivity
import com.yaman.keyboard.ime.KeyboardLayouts
import com.yaman.keyboard.ime.KeyboardPreferences
import com.yaman.keyboard.ime.KeyboardRootView
import com.yaman.keyboard.ime.Lang
import com.yaman.keyboard.ime.ShiftPolicy
import com.yaman.keyboard.ime.ShiftState
import com.yaman.keyboard.translate.GeminiTranslationClient
import com.yaman.keyboard.translate.GroqTranslationClient
import com.yaman.keyboard.translate.TranslationApiKeyStore
import com.yaman.keyboard.translate.TranslationApiKeySummary
import com.yaman.keyboard.translate.TranslationApiProvider
import com.yaman.keyboard.voice.VoiceTranscriptionApiKeyProvider
import com.yaman.keyboard.voice.VoiceTranscriptionApiKeyStore
import com.yaman.keyboard.voice.VoiceTranscriptionApiKeySummary
import com.yaman.keyboard.voice.VoiceTranscriptionProvider
import com.yaman.keyboard.voice.VoiceTranscriptionProviderPolicy
import java.util.Locale

/**
 * الإعدادات شاشة كاملة داخل التطبيق أيضاً، لا في اللوحة وحدها.
 *
 * نفس [KeyboardRootView] ونفس لوحة إعداداته ومنطقها دون نسخ: النشاط
 * يستضيفها مملوءة الشاشة، ويحفظ كل تعديل بنفس
 * [KeyboardPreferences.set] الذي تحفظ به اللوحة، فيطبق فوراً.
 * وصفحات مفاتيح الترجمة والصوت والذكاء موصولة هنا بنفس مخازن
 * المفاتيح المحمية وتفضيلات المزوّد والتحقق ورسائل الحالة التي
 * تستعملها خدمة اللوحة، فما يُحفظ هنا هو ما تقرأه اللوحة.
 * وزر لوحة مفاتيح عائم في الزاوية السفلى فوق جميع شاشات الإعدادات:
 * نقره يظهر لوحة يمان الفعلية نفسها عبر خدمة الإدخال على حقل
 * التجربة، لا لوحة معاينة داخل الشاشة، فلا لوحتين أبداً، والصوت
 * والترجمة وكل وظائفها تعمل كما في أي تطبيق لأنها هي نفسها.
 * والرجوع يخفي اللوحة الفعلية أولاً ثم يرجع في الإعدادات ثم يخرج.
 * إن لم تكن يمان مفعّلة أو ليست الافتراضية، يفتح الزر تفعيلها أو
 * منتقي اللوحات لاختيارها، ولا تظهر لوحة أخرى مكانها.
 */
class SettingsActivity : AppCompatActivity(), KeyboardRootView.Listener {
    private lateinit var settingsRoot: KeyboardRootView
    private lateinit var trialField: EditText
    private lateinit var floatingButton: TextView

    private var panel: String? = "set"
    private var lang: Lang = Lang.AR
    private var shift: ShiftState = ShiftState.OFF
    private var symbols = false
    private var trialVisible = false
    private var imeVisible = false
    private var imeWasVisible = false
    private var pendingTrialShow = false
    private var lastShiftTap = 0L
    private val imm get() = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager

    // نفس مخازن المفاتيح المحمية وتفضيلات المزوّد التي تستعملها اللوحة.
    private val localPrefs by lazy { getSharedPreferences(KeyboardPreferences.FILE, MODE_PRIVATE) }
    private val mainHandler = Handler(Looper.getMainLooper())
    private var destroyed = false
    private val uiLanguage: String
        get() = AppLanguageResolver.resolve(
            KeyboardPreferences.read(this).appLanguage,
            resources.configuration.locales[0]?.language ?: Locale.getDefault().language,
        )

    private val translationApiKeyStore by lazy { TranslationApiKeyStore(this) }
    private val groqTranslationApiKeyStore by lazy { TranslationApiKeyStore(this, TranslationApiProvider.GROQ) }
    private var geminiTranslationClient: GeminiTranslationClient? = null
    private var groqTranslationClient: GroqTranslationClient? = null
    private var translationApiKeyStatus = ""
    private var translationKeyManagerGeneration = 0
    private var cachedTranslationApiKeySummaries: List<TranslationApiKeySummary> = emptyList()
    private var cachedGeminiTranslationApiKeySummaries: List<TranslationApiKeySummary> = emptyList()
    private var cachedGroqTranslationApiKeySummaries: List<TranslationApiKeySummary> = emptyList()

    private val groqVoiceApiKeyStore by lazy {
        VoiceTranscriptionApiKeyStore(this, VoiceTranscriptionApiKeyProvider.GROQ)
    }
    private val geminiVoiceApiKeyStore by lazy {
        VoiceTranscriptionApiKeyStore(this, VoiceTranscriptionApiKeyProvider.GEMINI)
    }
    private val cloudflareVoiceApiKeyStore by lazy {
        VoiceTranscriptionApiKeyStore(this, VoiceTranscriptionApiKeyProvider.CLOUDFLARE)
    }
    private val deepgramVoiceApiKeyStore by lazy {
        VoiceTranscriptionApiKeyStore(this, VoiceTranscriptionApiKeyProvider.DEEPGRAM)
    }
    private var voiceSettingsStatus = ""
    private var cachedGroqVoiceApiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var cachedGeminiVoiceApiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var cachedCloudflareVoiceApiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()
    private var cachedDeepgramVoiceApiKeys: List<VoiceTranscriptionApiKeySummary> = emptyList()

    private var aiApiKeyStatus = ""
    private var cachedAiApiKeySummaries: List<AiApiKeySummary> = emptyList()
    private var cachedGeminiAiApiKeySummaries: List<AiApiKeySummary> = emptyList()
    private var cachedGroqAiApiKeySummaries: List<AiApiKeySummary> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lang = Lang.fromId(KeyboardPreferences.read(this).defaultLanguage)

        settingsRoot = KeyboardRootView(this, this).apply { openFullScreenSettings() }
        // حقل التجربة وحده، بلا لوحة معاينة تحته: النقر عليه أو على
        // الزر العائم يظهر لوحة يمان الفعلية عبر خدمة الإدخال،
        // فتكتب وتصوّت وتترجم فيها كما في أي تطبيق، ولا لوحتين.
        trialField = EditText(this).apply {
            hint = getString(R.string.test_hint)
            showSoftInputOnFocus = true
            isFocusable = true
            isFocusableInTouchMode = true
            setSingleLine(false)
            minLines = 1
            maxLines = 3
            visibility = View.GONE
            elevation = dp(12).toFloat()
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(Color.WHITE)
            setOnClickListener { showRealKeyboard() }
        }
        floatingButton = TextView(this).apply {
            text = "⌨"
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(0, 150, 136))
            }
            elevation = dp(12).toFloat()
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.settings_trial_keyboard)
            setOnClickListener {
                if (imeVisible) hideRealKeyboard() else showRealKeyboard()
            }
        }

        val container = FrameLayout(this).apply {
            addView(settingsRoot, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT,
            ))
            addView(trialField, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ).apply { bottomMargin = dp(84) })
            // فوق جميع شاشات الإعدادات، واللوحة الفعلية تحتها من النظام.
            addView(floatingButton, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM or Gravity.LEFT).apply {
                leftMargin = dp(14)
                bottomMargin = dp(14)
            })
        }
        setContentView(container)
        // حالة اللوحة الفعلية من النظام نفسه: إن أخفاها المستخدم
        // بإيماءة أو رجوع النظام اختفى حقل التجربة معها، فلا تبقى
        // معاينة ولا حقل بلا لوحة.
        ViewCompat.setOnApplyWindowInsetsListener(container) { _, insets ->
            val visible = insets.isVisible(WindowInsetsCompat.Type.ime())
            if (visible) imeWasVisible = true
            if (!visible && imeWasVisible && trialVisible) {
                trialVisible = false
                imeWasVisible = false
                trialField.visibility = View.GONE
            }
            imeVisible = visible
            insets
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (FullScreenSettingsPolicy.back(imeVisible || trialVisible, panel, null, false)) {
                    FullScreenSettingsPolicy.Back.HIDE_TRIAL_KEYBOARD -> hideRealKeyboard()
                    else -> if (!settingsRoot.handleFullScreenSettingsBack()) finish()
                        else panel = "set"
                }
            }
        })
        reloadAllApiKeySummaries()
        renderAll()
    }

    override fun onResume() {
        super.onResume()
        // العودة من منتقي الخلفية أو الحساب: أعد قراءة الإعدادات والمفاتيح وطبّقها فوراً.
        if (::settingsRoot.isInitialized) {
            reloadAllApiKeySummaries()
            renderAll()
            // عاد من تفعيل يمان أو اختيارها: أظهرها الفعلية الآن.
            if (pendingTrialShow && isYamanDefaultKeyboard()) {
                pendingTrialShow = false
                showRealKeyboard()
            }
        }
    }

    override fun onDestroy() {
        destroyed = true
        translationKeyManagerGeneration++
        geminiTranslationClient?.cancel()
        groqTranslationClient?.cancel()
        geminiTranslationClient?.close()
        groqTranslationClient?.close()
        geminiTranslationClient = null
        groqTranslationClient = null
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun isYamanEnabled(): Boolean =
        imm.enabledInputMethodList.any { it.packageName == packageName }

    private fun isYamanDefaultKeyboard(): Boolean =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.startsWith("$packageName/") == true

    /**
     * إظهار لوحة يمان الفعلية نفسها على حقل التجربة عبر خدمة
     * الإدخال، لا معاينة داخل الشاشة. إن لم تكن مفعّلة فُتح
     * تفعيلها في إعدادات النظام، وإن لم تكن الافتراضية فُتح
     * منتقي اللوحات لاختيارها، فلا تظهر لوحة أخرى مكانها ولا
     * لوحتان معاً، وبعد الاختيار تظهر هي عند العودة.
     */
    private fun showRealKeyboard() {
        if (!isYamanEnabled()) {
            pendingTrialShow = true
            Toast.makeText(
                this,
                if (uiLanguage == "ar") "فعّل لوحة مفاتيح يمان أولاً لتظهر هنا حقيقية"
                else "Enable Yaman Keyboard first so it appears here for real",
                Toast.LENGTH_LONG,
            ).show()
            runCatching { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
            return
        }
        if (!isYamanDefaultKeyboard()) {
            pendingTrialShow = true
            Toast.makeText(
                this,
                if (uiLanguage == "ar") "اختر لوحة مفاتيح يمان لتظهر هنا حقيقية بصوتها وترجمتها"
                else "Choose Yaman Keyboard so it appears here with its voice and translation",
                Toast.LENGTH_LONG,
            ).show()
            imm.showInputMethodPicker()
            return
        }
        trialVisible = true
        trialField.visibility = View.VISIBLE
        floatingButton.bringToFront()
        trialField.requestFocus()
        trialField.setSelection(trialField.text.length)
        imm.showSoftInput(trialField, InputMethodManager.SHOW_IMPLICIT)
    }

    /** الرجوع يخفي اللوحة الفعلية أولاً، ثم يرجع في الإعدادات. */
    private fun hideRealKeyboard() {
        trialVisible = false
        imeWasVisible = false
        trialField.visibility = View.GONE
        imm.hideSoftInputFromWindow(trialField.windowToken, 0)
    }

    /** رسم الإعدادات من الإعدادات المحفوظة نفسها؛ اللوحة الفعلية تقرأها من النظام. */
    private fun renderAll() {
        val prefs = KeyboardPreferences.read(this)
        if (lang.id !in prefs.availableKeyboardLanguages) lang = Lang.fromId(prefs.defaultLanguage)
        val layout = if (symbols) KeyboardLayouts.symbolsFor(lang, 0, false) else lang.layout
        settingsRoot.let { root ->
            root.render(
                prefs, layout, shift, "⏎", lang,
                emptyList(), emptyList(), emptyList(), emptyList(),
                "", 0, 0, "", false, "host",
                apiKeys = cachedTranslationApiKeySummaries,
                apiKeyStatus = translationApiKeyStatus,
                apiFreeTierAcknowledged = localPrefs.getBoolean("translation_api_free_tier_ack_v1", false),
                translationGeminiApiKeys = cachedGeminiTranslationApiKeySummaries,
                translationGroqApiKeys = cachedGroqTranslationApiKeySummaries,
                translationApiProvider = selectedTranslationApiProvider(),
                aiKeys = cachedAiApiKeySummaries,
                aiGeminiKeys = cachedGeminiAiApiKeySummaries,
                aiGroqKeys = cachedGroqAiApiKeySummaries,
                aiKeyStatus = aiApiKeyStatus,
                aiProvider = selectedAiProvider(),
                voiceTranscriptionProvider = selectedVoiceProvider().storedValue,
                voiceGroqApiKeys = cachedGroqVoiceApiKeys,
                voiceGeminiApiKeys = cachedGeminiVoiceApiKeys,
                voiceCloudflareApiKeys = cachedCloudflareVoiceApiKeys,
                voiceDeepgramApiKeys = cachedDeepgramVoiceApiKeys,
                voiceTranscriptionStatus = voiceSettingsStatus,
            )
        }
        settingsRoot.setPanel(panel)
        floatingButton.bringToFront()
    }

    override fun onKey(action: KeyAction) {
        // حقل إدخال مفتاح مفتوح في الإعدادات: الكتابة له لا لحقل التجربة،
        // بنفس توجيه اللوحة (الصوت والذكاء كل الأفعال، والترجمة النصية منها).
        if (::settingsRoot.isInitialized && settingsRoot.voiceApiKeyInputFocused) {
            settingsRoot.handleVoiceApiKeyInput(action)
            return
        }
        if (::settingsRoot.isInitialized && settingsRoot.aiApiKeyInputFocused) {
            settingsRoot.handleAiApiKeyInput(action)
            return
        }
        if (::settingsRoot.isInitialized && settingsRoot.translationKeyInputFocused &&
            (action is KeyAction.Text || action == KeyAction.Space ||
                action == KeyAction.Backspace || action == KeyAction.Enter)
        ) {
            settingsRoot.handleTranslationApiKeyInput(action)
            return
        }
        val editable = trialField.text ?: return
        val start = trialField.selectionStart.coerceIn(0, editable.length)
        val end = trialField.selectionEnd.coerceIn(start, editable.length)
        when (action) {
            is KeyAction.Text -> {
                val text = if (shift != ShiftState.OFF) action.text.uppercase() else action.text
                editable.replace(start, end, text)
                trialField.setSelection((start + text.length).coerceAtMost(editable.length))
                if (shift == ShiftState.ON) { shift = ShiftState.OFF; renderAll() }
            }
            KeyAction.Space -> {
                editable.replace(start, end, " ")
                trialField.setSelection(start + 1)
            }
            KeyAction.Backspace -> {
                val deleteStart = if (start != end) start
                    else if (start > 0) Character.offsetByCodePoints(editable, start, -1) else start
                if (deleteStart < end || start == end && deleteStart < start) {
                    editable.delete(deleteStart, end)
                    trialField.setSelection(deleteStart)
                }
            }
            KeyAction.Enter -> {
                editable.replace(start, end, "\n")
                trialField.setSelection(start + 1)
            }
            KeyAction.Shift -> {
                val now = System.currentTimeMillis()
                shift = ShiftPolicy.onShortTap(shift, now, lastShiftTap)
                lastShiftTap = now
                renderAll()
            }
            KeyAction.SwitchLanguage -> {
                val prefs = KeyboardPreferences.read(this)
                val enabled = prefs.enabledKeyboardLanguages
                val next = enabled.getOrNull((enabled.indexOf(lang.id) + 1) % enabled.size.coerceAtLeast(1))
                if (next != null) { lang = Lang.fromId(next); symbols = false; renderAll() }
            }
            KeyAction.ToggleSymbolPage -> { symbols = !symbols; renderAll() }
            KeyAction.SwitchSymbols -> { symbols = true; renderAll() }
            KeyAction.SwitchLetters -> { symbols = false; renderAll() }
            else -> Unit
        }
    }

    override fun onUiAction(action: String, value: String) {
        when (action) {
            "setting" -> applySetting(value)
            "toolbar_order" -> { KeyboardPreferences.set(this, "toolbar_order", value); renderAll() }
            "appearance_reset" -> {
                KeyboardBackgroundImageStore.clear(this)
                val editor = getSharedPreferences(KeyboardPreferences.FILE, MODE_PRIVATE).edit()
                KeyboardAppearancePreferences.resetPreferences { editor.remove(it) }
                editor.apply()
                renderAll()
            }
            "keyboard_background_clear" -> { KeyboardBackgroundImageStore.clear(this); renderAll() }
            "keyboard_background_pick" -> runCatching {
                startActivity(Intent(this, KeyboardBackgroundPickerActivity::class.java))
            }
            "yaman_account_open" -> runCatching {
                startActivity(Intent(this, AccountActivity::class.java))
            }
            "height_mode" -> renderAll()
            "close_panel" -> showRealKeyboard()
            "tool" -> {
                panel = when (value) {
                    "calculator" -> "calculator"
                    "set" -> "set"
                    else -> panel
                }
                renderAll()
            }
            "translation_keys_open" -> {
                cancelTranslationKeyValidation()
                panel = "translation_keys"
                translationApiKeyStatus = ""
                reloadTranslationApiKeySummaries()
                renderAll()
            }
            "translation_keys_close" -> { panel = "set"; renderAll() }
            "translation_api_ack" -> {
                localPrefs.edit()
                    .putBoolean("translation_api_free_tier_ack_v1", value == "true")
                    .apply()
                renderAll()
            }
            "translation_provider_select" -> {
                val provider = TranslationApiProvider.fromStored(value)
                cancelTranslationKeyValidation()
                localPrefs.edit().putString(TranslationApiProvider.PREFERENCE_KEY, provider.storedValue).apply()
                translationApiKeyStatus = if (uiLanguage == "ar") {
                    "تم اختيار ${provider.displayName}. لن تُرسل الطلبات إلى المزوّد الآخر."
                } else {
                    "${provider.displayName} selected. Requests will not be sent to the other provider."
                }
                reloadTranslationApiKeySummaries()
                renderAll()
            }
            "translation_key_add" -> addTranslationApiKey(value)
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
                renderAll()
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
                renderAll()
            }
            "voice_settings_open" -> {
                panel = "voice_transcription"
                voiceSettingsStatus = ""
                reloadVoiceApiKeySummaries()
                renderAll()
                settingsRoot.showVoiceTranscriptionSettings()
            }
            "voice_settings_close" -> { panel = "set"; renderAll() }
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
            "ai_keys_close" -> { panel = "set"; renderAll() }
            "ai_provider_select" -> {
                val selected = AiAnswerProvider.fromStored(value)
                if (selected != selectedAiProvider()) {
                    localPrefs.edit().putString(AiAnswerProvider.PREFERENCE_KEY, selected.storedValue).apply()
                    aiApiKeyStatus = ""
                }
                reloadAiApiKeySummaries()
                renderAll()
            }
            "ai_key_add" -> {
                val parts = value.split('|', limit = 2)
                val targetProvider = if (parts.size == 2) AiAnswerProvider.fromStored(parts[0]) else selectedAiProvider()
                val enteredKey = if (parts.size == 2) parts[1] else value
                val saved = runCatching { aiKeyStore(targetProvider).addKey(enteredKey) }
                reloadAiApiKeySummaries()
                aiApiKeyStatus = if (saved.isSuccess) {
                    if (uiLanguage == "ar") "تم حفظ المفتاح واختياره محليًا. لم يُرسل طلب تحقق." else "Key saved and selected on this device. No validation request was sent."
                } else {
                    if (uiLanguage == "ar") "تعذّر حفظ المفتاح المحمي." else "Could not save the protected key."
                }
                renderAll()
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
                renderAll()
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
                renderAll()
            }
            "keyboard_language_selected", "temporary_language_selected" -> {
                lang = Lang.fromId(value); symbols = false; renderAll()
            }
            "shift_long_press" -> { shift = ShiftPolicy.onLongPress(shift); renderAll() }
            "number_long_press" -> if (value == "0") {
                // الصفر يبدّل صف الأرقام نفسه ويحفظ، كما في اللوحة.
                val current = KeyboardPreferences.read(this).arabicDigitRow
                KeyboardPreferences.set(this, "arabic_digit_row", (!current).toString())
                renderAll()
            }
            else -> Unit
        }
    }

    // --- مفاتيح الترجمة والصوت والذكاء: نفس منطق اللوحة ومخازنها ورسائلها ---

    private fun reloadAllApiKeySummaries() {
        reloadTranslationApiKeySummaries()
        reloadVoiceApiKeySummaries()
        reloadAiApiKeySummaries()
    }

    private fun selectedTranslationApiProvider(): TranslationApiProvider =
        TranslationApiProvider.fromStored(localPrefs.getString(TranslationApiProvider.PREFERENCE_KEY, null))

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

    private fun cancelTranslationKeyValidation() {
        geminiTranslationClient?.cancel()
        groqTranslationClient?.cancel()
    }

    /** نفس تحقق اللوحة قبل الحفظ: لا يُحفظ مفتاح الترجمة إلا بعد التحقق منه. */
    private fun addTranslationApiKey(value: String) {
        val parts = value.split('|', limit = 2)
        val provider = if (parts.size == 2) TranslationApiProvider.fromStored(parts[0]) else selectedTranslationApiProvider()
        val enteredKey = (if (parts.size == 2) parts[1] else parts[0]).trim()
        if (enteredKey.isEmpty()) {
            translationApiKeyStatus = if (uiLanguage == "ar") "أدخل مفتاح API أولاً." else "Enter an API key first."
            renderAll()
            return
        }
        translationApiKeyStatus = if (uiLanguage == "ar") "جارٍ التحقق من المفتاح…" else "Validating key…"
        renderAll()
        val managerGeneration = translationKeyManagerGeneration
        val validate: ((Boolean, String?) -> Unit) -> Unit = { callback ->
            when (provider) {
                TranslationApiProvider.GEMINI ->
                    (geminiTranslationClient ?: GeminiTranslationClient().also { geminiTranslationClient = it })
                        .validateKey(enteredKey, callback)
                TranslationApiProvider.GROQ ->
                    (groqTranslationClient ?: GroqTranslationClient().also { groqTranslationClient = it })
                        .validateKey(enteredKey, callback)
            }
        }
        validate { valid, error ->
            mainHandler.post {
                if (managerGeneration != translationKeyManagerGeneration || destroyed) return@post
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
                renderAll()
            }
        }
    }

    private fun translationApiKeyErrorText(error: String): String = when (error) {
        "invalid_key" -> if (uiLanguage == "ar") "المفتاح غير صالح أو لا يملك صلاحية الوصول." else "The key is invalid or lacks access."
        "model_unavailable" -> if (uiLanguage == "ar") "النموذج المجاني المحدد غير متاح لهذا المفتاح." else "The selected free-tier model is unavailable for this key."
        "quota_exhausted" -> if (uiLanguage == "ar") "تم بلوغ حد الاستخدام. لم يُحفظ المفتاح." else "The usage quota was reached. The key was not saved."
        "network_unavailable" -> if (uiLanguage == "ar") "تعذّر الاتصال للتحقق من المفتاح." else "Could not connect to validate the key."
        else -> if (uiLanguage == "ar") "تعذّر التحقق من المفتاح." else "Could not validate the key."
    }

    private fun selectedVoiceProvider(): VoiceTranscriptionProvider =
        VoiceTranscriptionProviderPolicy.fromStored(localPrefs.getString(VoiceTranscriptionProviderPolicy.PREFERENCE_KEY, null))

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

    private fun selectVoiceProvider(value: String) {
        val provider = VoiceTranscriptionProvider.values().firstOrNull { it.storedValue == value } ?: return
        val hasKey = voiceKeyStore(value)?.let { runCatching { it.selectedKey() }.getOrNull() != null } ?: false
        if (!VoiceTranscriptionProviderPolicy.canSelect(provider, hasKey)) {
            voiceSettingsStatus = if (uiLanguage == "ar") "أضف مفتاحًا واختره لهذا المزوّد أولًا." else "Add and select a key for this provider first."
            renderAll()
            return
        }
        localPrefs.edit().putString(VoiceTranscriptionProviderPolicy.PREFERENCE_KEY, provider.storedValue).apply()
        voiceSettingsStatus = when (provider) {
            VoiceTranscriptionProvider.ANDROID -> if (uiLanguage == "ar") "تم تفعيل الخيار الافتراضي فقط." else "Only the default provider is active."
            VoiceTranscriptionProvider.GROQ -> if (uiLanguage == "ar") "تم تفعيل Groq فقط. لا يوجد تبديل تلقائي للمفاتيح." else "Groq alone is active. API keys never rotate automatically."
            VoiceTranscriptionProvider.GEMINI -> if (uiLanguage == "ar") "تم تفعيل Gemini فقط. لا يوجد تبديل تلقائي للمفاتيح." else "Gemini alone is active. API keys never rotate automatically."
            VoiceTranscriptionProvider.CLOUDFLARE -> if (uiLanguage == "ar") "تم تفعيل Cloudflare فقط. لا يوجد تبديل تلقائي للمفاتيح." else "Cloudflare alone is active. API keys never rotate automatically."
            VoiceTranscriptionProvider.DEEPGRAM -> if (uiLanguage == "ar") "تم تفعيل Deepgram فقط. لا يوجد تبديل تلقائي للمفاتيح." else "Deepgram alone is active. API keys never rotate automatically."
        }
        renderAll()
    }

    private fun addVoiceApiKey(provider: String, rawKey: String) {
        val store = voiceKeyStore(provider)
        if (store == null || rawKey.isBlank()) {
            voiceSettingsStatus = if (uiLanguage == "ar") "أدخل مفتاح API صالحًا." else "Enter a valid API key."
            renderAll()
            return
        }
        val result = runCatching { store.addKey(rawKey) }
        reloadVoiceApiKeySummaries()
        voiceSettingsStatus = if (result.isSuccess) {
            if (uiLanguage == "ar") "حُفظ المفتاح مشفّرًا محليًا فقط. اختره يدويًا؛ لم يُرسل طلب تحقق." else "Key saved encrypted on this device. Select it manually; no validation request was sent."
        } else {
            if (uiLanguage == "ar") "تعذّر حفظ المفتاح المشفّر." else "Could not save the encrypted key."
        }
        renderAll()
    }

    private fun selectVoiceApiKey(provider: String, id: String) {
        val selected = voiceKeyStore(provider)?.let { runCatching { it.select(id) }.getOrDefault(false) } ?: false
        reloadVoiceApiKeySummaries()
        voiceSettingsStatus = if (selected) {
            if (uiLanguage == "ar") "تم اختيار المفتاح يدويًا؛ لن تُدوّر المفاتيح تلقائيًا." else "Key selected manually; keys will not rotate automatically."
        } else {
            if (uiLanguage == "ar") "تعذّر اختيار المفتاح." else "Could not select that key."
        }
        renderAll()
    }

    private fun deleteVoiceApiKey(provider: String, id: String) {
        val deleted = voiceKeyStore(provider)?.let { runCatching { it.delete(id) }.getOrDefault(false) } ?: false
        reloadVoiceApiKeySummaries()
        voiceSettingsStatus = if (deleted) {
            if (uiLanguage == "ar") "حُذف المفتاح. إذا كان المحدد، اختر مفتاحًا آخر يدويًا." else "Key deleted. If it was selected, choose another key manually."
        } else {
            if (uiLanguage == "ar") "تعذّر حذف المفتاح." else "Could not delete that key."
        }
        renderAll()
    }

    private fun selectedAiProvider(): AiAnswerProvider =
        AiAnswerProvider.fromStored(localPrefs.getString(AiAnswerProvider.PREFERENCE_KEY, null))

    private fun aiKeyStore(provider: AiAnswerProvider = selectedAiProvider()): AiApiKeyStore =
        AiApiKeyStore(this, provider)

    private fun reloadAiApiKeySummaries() {
        cachedGeminiAiApiKeySummaries = runCatching { aiKeyStore(AiAnswerProvider.GEMINI).summaries() }.getOrDefault(emptyList())
        cachedGroqAiApiKeySummaries = runCatching { aiKeyStore(AiAnswerProvider.GROQ).summaries() }.getOrDefault(emptyList())
        cachedAiApiKeySummaries = if (selectedAiProvider() == AiAnswerProvider.GROQ) {
            cachedGroqAiApiKeySummaries
        } else {
            cachedGeminiAiApiKeySummaries
        }
    }

    /** نفس حفظ اللوحة: المظهر يمسح الصورة والألوان المستقلة، والباقي يحفظ ويطبق فوراً. */
    private fun applySetting(value: String) {
        val key = value.substringBefore('|')
        val settingValue = value.substringAfter('|', "")
        if (key == "theme" || key == KeyboardAppearancePreferences.KEYBOARD_BACKGROUND_COLOR) {
            KeyboardBackgroundImageStore.clear(this)
        }
        if (key == "theme") {
            val editor = getSharedPreferences(KeyboardPreferences.FILE, MODE_PRIVATE).edit()
            KeyboardAppearancePreferences.resetPreferences { editor.remove(it) }
            editor.apply()
        }
        KeyboardPreferences.set(this, key, settingValue)
        if (key == "default_language") lang = Lang.fromId(settingValue)
        renderAll()
    }
}
