package com.yaman.keyboard.ime

import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo

class YamanIME : InputMethodService(), KeyboardView.Listener {

    private var view: KeyboardView? = null
    private var lang = Lang.EN
    private var symbols = false
    private var harakat = false
    private var shift = ShiftState.OFF
    private var lastShiftTap = 0L
    private val prefs by lazy { getSharedPreferences("yaman_prefs", MODE_PRIVATE) }

    override fun onCreate() {
        super.onCreate()
        lang = Lang.fromId(prefs.getString("lang", "en"))
    }

    override fun onCreateInputView(): View =
        KeyboardView(this).also { it.listener = this; view = it; refresh() }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        symbols = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE
        harakat = false
        shift = ShiftState.OFF
        autoCap()
        refresh()
    }

    override fun onKey(action: KeyAction) {
        val ic = currentInputConnection ?: return
        when (action) {
            is KeyAction.Text -> {
                val t = if (shift != ShiftState.OFF && lang.latin) action.text.uppercase() else action.text
                ic.commitText(t, 1)
                harakat = false
                if (shift == ShiftState.ON) shift = ShiftState.OFF
                autoCap()
            }
            KeyAction.Space -> { ic.commitText(" ", 1); autoCap() }
            // sendDownUpKeyEvents deletes a selection if present and handles surrogate pairs.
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
                harakat = false
                prefs.edit().putString("lang", lang.id).apply()
                symbols = false
                shift = ShiftState.OFF
                autoCap()
            }
        }
        refresh()
    }

    private fun handleEnter() {
        val info = currentInputEditorInfo
        if (info == null) { sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER); return }
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        val noEnterAction = (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        val multiline = (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        if (!noEnterAction && !multiline &&
            action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
        ) currentInputConnection.performEditorAction(action)
        else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    private fun autoCap() {
        if (lang.latin && !symbols && shift == ShiftState.OFF) {
            val info = currentInputEditorInfo ?: return
            val caps = currentInputConnection?.getCursorCapsMode(info.inputType) ?: 0
            if (caps != 0) shift = ShiftState.ON
        }
    }

    private fun enterLabel(): String =
        when (currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)) {
            EditorInfo.IME_ACTION_GO -> "Go"
            EditorInfo.IME_ACTION_SEARCH -> "🔍"
            EditorInfo.IME_ACTION_SEND -> "Send"
            EditorInfo.IME_ACTION_NEXT -> "Next"
            EditorInfo.IME_ACTION_DONE -> "Done"
            else -> "⏎"
        }

    private fun refresh() {
        view?.let {
            it.layout = if (harakat) KeyboardLayouts.harakat
                else if (symbols) KeyboardLayouts.symbols else lang.layout
            it.shift = shift
            it.enterLabel = enterLabel()
            it.spaceLabel = lang.displayName
        }
    }
}
