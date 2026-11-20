package com.yaman.keyboard.ime

/** Keeps picker scroll offsets across the view rebuilds used after selecting an item or section. */
internal class PickerScrollPositionState {
    private val emojiContentScrollYByCategory = mutableMapOf<String, Int>()

    var emojiCategoryStripScrollX: Int = 0
        private set

    var quranListScrollY: Int = 0
        private set

    fun rememberEmojiContentScrollY(category: String, scrollY: Int) {
        if (category.isNotBlank()) emojiContentScrollYByCategory[category] = scrollY.coerceAtLeast(0)
    }

    fun emojiContentScrollY(category: String): Int = emojiContentScrollYByCategory[category] ?: 0

    fun rememberEmojiCategoryStripScrollX(scrollX: Int) {
        emojiCategoryStripScrollX = scrollX.coerceAtLeast(0)
    }

    fun rememberQuranListScrollY(scrollY: Int) {
        quranListScrollY = scrollY.coerceAtLeast(0)
    }
}
