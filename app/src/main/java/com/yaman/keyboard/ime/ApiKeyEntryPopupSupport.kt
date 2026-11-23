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

/** Shows a non-modal entry popup immediately above the keyboard so its keys remain tappable. */
internal fun PopupWindow.showAboveKeyboard(keyboard: View) {
    val popupWidth = width.takeIf { it > 0 } ?: keyboard.width
    if (popupWidth <= 0) return
    contentView.measure(
        View.MeasureSpec.makeMeasureSpec(popupWidth, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
    )
    val popupHeight = contentView.measuredHeight.coerceAtLeast(1)
    isFocusable = false
    setOverlapAnchor(true)
    showAsDropDown(keyboard, 0, -popupHeight, Gravity.CENTER_HORIZONTAL)
}

/** Shows a non-modal key-entry window near the screen top while leaving the keyboard visible below. */
internal fun PopupWindow.showTopCentered(anchor: View, topInsetDp: Int = 32) {
    val popupWidth = width.takeIf { it > 0 } ?: anchor.width
    if (popupWidth <= 0) return
    contentView.measure(
        View.MeasureSpec.makeMeasureSpec(popupWidth, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
    )
    isFocusable = false
    val topInset = (topInsetDp * anchor.resources.displayMetrics.density + 0.5f).toInt()
    showAtLocation(anchor, Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, topInset)
}
