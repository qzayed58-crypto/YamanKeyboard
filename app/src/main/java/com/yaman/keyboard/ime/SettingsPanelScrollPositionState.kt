package com.yaman.keyboard.ime

/** Retains settings-panel offsets independently for the main page and each subpanel. */
internal class SettingsPanelScrollPositionState {
    private val scrollYByPage = mutableMapOf<String, Int>()

    fun remember(pageKey: String, scrollY: Int) {
        if (pageKey.isNotBlank()) scrollYByPage[pageKey] = scrollY.coerceAtLeast(0)
    }

    fun scrollY(pageKey: String): Int = scrollYByPage[pageKey] ?: 0
}
