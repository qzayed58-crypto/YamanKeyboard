package com.yaman.keyboard.ime

import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import com.yaman.keyboard.translate.TranslationLanguages
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference

class YamanIME : android.inputmethodservice.InputMethodService(), KeyboardRootView.Listener {

    private var root: KeyboardRootView? = null
    private var lang = Lang.EN
    private var symbols = false
    private var harakat = false
    private var shift = ShiftState.OFF
    private var lastShiftTap = 0L
    private var activePanel: String? = null
    private var speechMessage = ""
    private var targetLanguage = "en"
    private lateinit var clipboard: ClipboardManager
    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener { savePrimaryClip() }
    private val clips = mutableListOf<ClipEntry>()
    private val recentEmojis = mutableListOf<String>()
    private val learnedWords = linkedMapOf<String, Int>()
    private val suggestionEngine by lazy { SuggestionEngine.load(this) }
    private val prefs get() = KeyboardPreferences.read(this)
    private val localPrefs by lazy { getSharedPreferences(KeyboardPreferences.FILE, Context.MODE_PRIVATE) }

    private data class ClipEntry(val text: String, var pinned: Boolean = false, val time: Long = System.currentTimeMillis())

    override fun onCreate() {
        super.onCreate()
        clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        lang = Lang.fromId(prefs.defaultLanguage)
        loadLocalData()
        targetLanguage = localPrefs.getString("translate_target", "en") ?: "en"
        active = WeakReference(this)
    }

    override fun onCreateInputView(): View = KeyboardRootView(this, this).also { root = it; refresh() }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        lang = Lang.fromId(prefs.defaultLanguage)
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        symbols = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE
        harakat = false
        activePanel = null
        shift = ShiftState.OFF
        autoCap()
        runCatching { clipboard.addPrimaryClipChangedListener(clipboardListener) }
        refresh()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        runCatching { clipboard.removePrimaryClipChangedListener(clipboardListener) }
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        runCatching { clipboard.removePrimaryClipChangedListener(clipboardListener) }
        if (active?.get() === this) active = null
        super.onDestroy()
    }

    override fun onKey(action: KeyAction) {
        val ic = currentInputConnection ?: return
        when (action) {
            is KeyAction.Text -> {
                val t = if (shift != ShiftState.OFF && lang.latin) action.text.uppercase() else action.text
                if (t.length == 1 && t in listOf(",", ".", "!", "?", ":", ";", "،", "؛", "؟") &&
                    ic.getTextBeforeCursor(1, 0)?.toString() == " ") ic.deleteSurroundingText(1, 0)
                ic.commitText(t, 1)
                harakat = false
                if (shift == ShiftState.ON) shift = ShiftState.OFF
                autoCap()
            }
            KeyAction.Space -> {
                learnCompletedWord()
                ic.commitText(" ", 1)
                autoCap()
            }
            KeyAction.Backspace -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            KeyAction.Enter -> handleEnter()
            KeyAction.Shift -> {
                val now = SystemClock.uptimeMillis()
                shift = when {
                    now - lastShiftTap < 350 -> ShiftState.CAPS
                    shift == ShiftState.OFF -> ShiftState.ON
                    else -> ShiftState.OFF
                }
                lastShiftTap = now
            }
            KeyAction.SwitchSymbols -> symbols = true
            KeyAction.SwitchHarakat -> harakat = true
            KeyAction.SwitchLetters -> { symbols = false; harakat = false }
            KeyAction.SwitchLanguage -> {
                lang = if (lang == Lang.EN) Lang.AR else Lang.EN
                harakat = false; symbols = false; shift = ShiftState.OFF
                autoCap()
            }
        }
        if (action != KeyAction.SwitchLanguage && action != KeyAction.SwitchSymbols && action != KeyAction.SwitchHarakat && action != KeyAction.SwitchLetters) activePanel = null
        refresh()
    }

    override fun onUiAction(action: String, value: String) {
        when (action) {
            "tool" -> {
                val id = when (value) { "tr" -> "translate"; else -> value }
                activePanel = if (activePanel == id) null else id
                if (id == "clip") savePrimaryClip()
            }
            "setting" -> {
                val key = value.substringBefore('|')
                val v = value.substringAfter('|', "")
                KeyboardPreferences.set(this, key, v)
                if (key == "default_language") lang = Lang.fromId(v)
            }
            "toolbar_order" -> KeyboardPreferences.set(this, "toolbar_order", value)
            "suggest" -> acceptSuggestion(value)
            "clip_paste" -> {
                clipAt(value.toIntOrNull())?.let { currentInputConnection?.commitText(it.text, 1) }
                activePanel = null
            }
            "clip_pin" -> {
                val entry = clipAt(value.toIntOrNull())
                entry?.pinned = !(entry?.pinned ?: false)
                saveClips(); activePanel = "clip"
            }
            "clip_delete" -> { clipAt(value.toIntOrNull())?.let { clips.remove(it) }; saveClips(); activePanel = "clip" }
            "emoji_insert" -> insertEmoji(value, "")
            "emoji_pair" -> {
                val parts = value.split('\u0000', limit = 2)
                if (parts.size == 2) insertEmoji(parts[0], parts[1])
            }
            "translate_target" -> { targetLanguage = value; localPrefs.edit().putString("translate_target", value).apply() }
            "translate" -> openTranslation(value)
            "dictate" -> startDictation()
        }
        refresh()
    }

    private fun handleEnter() {
        val info = currentInputEditorInfo
        if (info == null) { sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER); return }
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        val noEnterAction = (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        val multiline = (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        if (!noEnterAction && !multiline && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED)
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

    private fun enterLabel(): String = when (currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)) {
        EditorInfo.IME_ACTION_GO -> "Go"
        EditorInfo.IME_ACTION_SEARCH -> "🔍"
        EditorInfo.IME_ACTION_SEND -> "Send"
        EditorInfo.IME_ACTION_NEXT -> "Next"
        EditorInfo.IME_ACTION_DONE -> "Done"
        else -> "⏎"
    }

    private fun refresh() {
        val v = root ?: return
        val prefs = prefs
        val layout = if (harakat) KeyboardLayouts.harakat else if (symbols) KeyboardLayouts.symbols else lang.layout
        v.render(prefs, layout, shift, enterLabel(), lang, currentSuggestions(prefs), visibleClips().map { it.text to it.pinned },
            recentEmojis.toList(), translationText(), speechMessage)
        v.setPanel(activePanel)
    }

    private fun currentSuggestions(prefs: KeyboardPreferences): List<String> {
        if (lang != Lang.EN || symbols || harakat || prefs.fontSize < 1) return emptyList()
        val ic = currentInputConnection ?: return emptyList()
        val type = currentInputEditorInfo?.inputType ?: 0
        val variation = type and InputType.TYPE_MASK_VARIATION
        val cls = type and InputType.TYPE_MASK_CLASS
        if (cls != InputType.TYPE_CLASS_TEXT || variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            ic.getSelectedText(0)?.isNotEmpty() == true) return emptyList()
        val before = ic.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        if (before.isEmpty()) return suggestionEngine.suggest("", "", learnedWords, prefs.learnWords)
        val match = Regex("[A-Za-z][A-Za-z']*$").find(before)
        val prefix = match?.value.orEmpty()
        val context = if (prefix.isEmpty()) before else before.dropLast(prefix.length)
        return suggestionEngine.suggest(prefix, context, learnedWords, prefs.learnWords)
    }

    private fun acceptSuggestion(word: String) {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        val m = Regex("[A-Za-z][A-Za-z']*$").find(before)
        val prefixLength = m?.value?.length ?: 0
        ic.deleteSurroundingText(prefixLength, 0)
        if (prefixLength == 0 && before.isNotEmpty() && !before.last().isWhitespace() && before.last() !in "([{\"") ic.commitText(" ", 1)
        ic.commitText(word, 1)
        ic.commitText(" ", 1)
        if (prefs.learnWords) remember(word)
        shift = ShiftState.OFF; autoCap(); activePanel = null
    }

    private fun learnCompletedWord() {
        if (!prefs.learnWords) return
        val before = currentInputConnection?.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        val word = Regex("([A-Za-z][A-Za-z']*)[^A-Za-z']*$").find(before)?.groupValues?.getOrNull(1) ?: return
        remember(word)
    }

    private fun remember(word: String) {
        if (!prefs.learnWords || word.length < 2) return
        val key = word.lowercase()
        learnedWords[key] = ((learnedWords[key] ?: 0) + 1).coerceAtMost(1000)
        localPrefs.edit().putString("learned_words", JSONObject(learnedWords as Map<*, *>).toString()).apply()
    }

    private fun insertEmoji(before: String, after: String) {
        val ic = currentInputConnection ?: return
        ic.commitText(before + after, 1)
        if (after.isNotEmpty()) {
            repeat(after.codePointCount(0, after.length)) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT) }
        }
        recentEmojis.remove(before + after)
        recentEmojis.add(0, before + after)
        while (recentEmojis.size > 48) recentEmojis.removeAt(recentEmojis.lastIndex)
        localPrefs.edit().putString("recent_emojis", JSONArray(recentEmojis).toString()).apply()
        activePanel = "emo"
    }

    private fun openTranslation(text: String) {
        val chosen = text.ifBlank { translationText() }
        if (chosen.isBlank()) {
            speechMessage = if (prefs.appLanguage == "ar") "حدّد نصاً أولاً." else "Select text first."
            return
        }
        val url = "https://translate.google.com/?sl=${TranslationLanguages.AUTO}&tl=${Uri.encode(targetLanguage)}&text=${Uri.encode(chosen)}&op=translate"
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Toast.makeText(this, "Could not open Google Translate", Toast.LENGTH_SHORT).show() }
        activePanel = null
    }

    private fun translationText(): String {
        val ic = currentInputConnection ?: return ""
        ic.getSelectedText(0)?.toString()?.takeIf { it.isNotBlank() }?.let { return it }
        return ic.getTextBeforeCursor(300, 0)?.toString()?.trim()?.takeLast(300).orEmpty()
    }

    private fun startDictation() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (lang == Lang.AR) "ar-SA" else "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            val result = Intent(this@YamanIME, SpeechResultReceiver::class.java).setAction(SpeechResultReceiver.ACTION_RESULT)
            val mutability = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val pending = PendingIntent.getBroadcast(this@YamanIME, 971, result,
                PendingIntent.FLAG_UPDATE_CURRENT or mutability)
            putExtra(RecognizerIntent.EXTRA_RESULTS_PENDINGINTENT, pending)
            putExtra(RecognizerIntent.EXTRA_RESULTS_PENDINGINTENT_BUNDLE, Bundle())
        }
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            speechMessage = if (prefs.appLanguage == "ar") "جارٍ فتح خدمة الإملاء…" else "Opening the device speech service…"
        } catch (_: Exception) {
            speechMessage = if (prefs.appLanguage == "ar") "لا تتوفر خدمة إملاء على هذا الجهاز." else "No speech service is available on this device."
            Toast.makeText(this, speechMessage, Toast.LENGTH_LONG).show()
        }
    }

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

    private fun isSensitiveInput(): Boolean {
        val type = currentInputEditorInfo?.inputType ?: return false
        val cls = type and InputType.TYPE_MASK_CLASS
        val variation = type and InputType.TYPE_MASK_VARIATION
        return (cls == InputType.TYPE_CLASS_TEXT && variation in setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )) || (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    private fun visibleClips(): List<ClipEntry> = clips.sortedWith(compareByDescending<ClipEntry> { it.pinned }.thenByDescending { it.time })
    private fun clipAt(index: Int?): ClipEntry? = index?.let { visibleClips().getOrNull(it) }

    private fun saveClips() {
        val array = JSONArray()
        clips.forEach { array.put(JSONObject().put("text", it.text).put("pin", it.pinned).put("time", it.time)) }
        localPrefs.edit().putString("clipboard_history", array.toString()).apply()
    }

    private fun loadLocalData() {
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
        runCatching {
            val o = JSONObject(localPrefs.getString("learned_words", "{}"))
            o.keys().forEach { learnedWords[it] = o.optInt(it) }
        }
    }

    private fun onSpeechText(text: String) {
        if (text.isNotBlank()) {
            currentInputConnection?.commitText(text, 1)
            speechMessage = if (prefs.appLanguage == "ar") "تم إدراج النص." else "Text inserted."
        } else speechMessage = if (prefs.appLanguage == "ar") "لم يتم التعرف على كلام." else "No speech was recognized."
        activePanel = "mic"; refresh()
    }

    companion object {
        private var active: WeakReference<YamanIME>? = null
        fun acceptSpeechResult(text: String?) { active?.get()?.onSpeechText(text.orEmpty()) }
    }
}
