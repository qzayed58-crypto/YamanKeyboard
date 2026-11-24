package com.yaman.keyboard.ime

import android.content.ClipboardManager
import android.content.Context
import android.text.InputFilter
import android.text.Spanned
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.PopupWindow

/** Removes code points in the Arabic Unicode script, preserving all other API-key characters. */
internal object ApiKeyInputPolicy {
    data class Insertion(val text: String, val cursor: Int)

    fun withoutArabic(source: CharSequence): String {
        val result = StringBuilder(source.length)
        var index = 0
        while (index < source.length) {
            val codePoint = Character.codePointAt(source, index)
            val count = Character.charCount(codePoint)
            if (Character.UnicodeScript.of(codePoint) != Character.UnicodeScript.ARABIC) {
                result.append(source, index, index + count)
            }
            index += count
        }
        return result.toString()
    }

    fun replaceSelection(current: String, selectionStart: Int, selectionEnd: Int, source: CharSequence): Insertion {
        val start = minOf(selectionStart, selectionEnd).coerceIn(0, current.length)
        val end = maxOf(selectionStart, selectionEnd).coerceIn(0, current.length)
        val accepted = withoutArabic(source)
        return Insertion(current.substring(0, start) + accepted + current.substring(end), start + accepted.length)
    }
}

internal object ApiKeyUiPalette {
    /** Fixed green with sufficient contrast for white selected-provider labels in every theme. */
    val SELECTED_PROVIDER_GREEN: Int = 0xFF1B7F41.toInt()
}

/** Android input filter used by both hardware/custom typing and clipboard replacement paths. */
internal class ApiKeyInputFilter : InputFilter {
    override fun filter(source: CharSequence, start: Int, end: Int, dest: Spanned, dstart: Int, dend: Int): CharSequence? {
        val requested = source.subSequence(start, end)
        val accepted = ApiKeyInputPolicy.withoutArabic(requested)
        return if (accepted.length == end - start) null else accepted
    }
}

/** Inserts clipboard text directly into a key field without routing it through the host editor. */
internal fun pasteLatestClipboardText(context: Context, input: EditText) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val text = clipboard.primaryClip
        ?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)
        ?.text
        ?.toString()
        ?: return
    insertApiKeyText(input, text)
}

/** Inserts every non-Arabic clipboard character at the current selection and keeps the field open. */
internal fun insertApiKeyText(input: EditText, source: CharSequence) {
    val editable = input.text ?: return
    val start = input.selectionStart.takeIf { it >= 0 } ?: editable.length
    val end = input.selectionEnd.takeIf { it >= 0 } ?: start
    val insertion = ApiKeyInputPolicy.replaceSelection(editable.toString(), start, end, source)
    editable.replace(0, editable.length, insertion.text)
    input.setSelection(insertion.cursor.coerceIn(0, editable.length))
}

/** Shows the entry above the keyboard's top row, just like the phrase editor. */
internal fun PopupWindow.showAboveKeyboard(keyboard: View, popupHost: View, topRow: View) {
    val popupWidth = width.takeIf { it > 0 } ?: keyboard.width
    if (popupWidth <= 0) return
    contentView.measure(
        View.MeasureSpec.makeMeasureSpec(popupWidth, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
    )
    val popupHeight = contentView.measuredHeight.coerceAtLeast(1)
    val keyboardOnScreen = IntArray(2)
    val topRowOnScreen = IntArray(2)
    val hostOnScreen = IntArray(2)
    val hostInWindow = IntArray(2)
    keyboard.getLocationOnScreen(keyboardOnScreen)
    topRow.getLocationOnScreen(topRowOnScreen)
    popupHost.getLocationOnScreen(hostOnScreen)
    popupHost.getLocationInWindow(hostInWindow)
    val windowOnScreenX = hostOnScreen[0] - hostInWindow[0]
    val windowOnScreenY = hostOnScreen[1] - hostInWindow[1]
    val gap = (6 * keyboard.resources.displayMetrics.density + 0.5f).toInt()
    val left = keyboardOnScreen[0] + (keyboard.width - popupWidth) / 2 - windowOnScreenX
    val top = topRowOnScreen[1] - popupHeight - gap - windowOnScreenY
    isFocusable = false
    setClippingEnabled(false)
    showAtLocation(popupHost, Gravity.TOP or Gravity.LEFT, left, top)
}
