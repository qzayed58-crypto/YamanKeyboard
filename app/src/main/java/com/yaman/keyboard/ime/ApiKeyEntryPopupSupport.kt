package com.yaman.keyboard.ime

import android.content.ClipboardManager
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.PopupWindow

/** Inserts clipboard text directly into a key field without routing it through the host editor. */
internal fun pasteLatestClipboardText(context: Context, input: EditText) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val text = clipboard.primaryClip
        ?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)
        ?.text
        ?.toString()
        ?: return
    val editable = input.text ?: return
    val selectionStart = input.selectionStart.takeIf { it >= 0 } ?: editable.length
    val selectionEnd = input.selectionEnd.takeIf { it >= 0 } ?: selectionStart
    val start = minOf(selectionStart, selectionEnd).coerceIn(0, editable.length)
    val end = maxOf(selectionStart, selectionEnd).coerceIn(0, editable.length)
    editable.replace(start, end, text)
    input.setSelection((start + text.length).coerceIn(0, editable.length))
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
