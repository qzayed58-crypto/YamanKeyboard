package com.yaman.keyboard.ime

/** Translation work stays active, but its intermediate progress labels are not shown in the keyboard. */
internal fun translationProgressStatusForDisplay(state: String): String = when (state) {
    "detecting", "translating" -> ""
    else -> state
}
