package com.yaman.keyboard.ime

/** Keeps picker offsets for panel reopenings and layout restoration. */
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

/** Reuse the current grid after item insertion; rebuild only for a category or recent-items change. */
internal fun shouldRebuildEmojiGrid(
    displayedCategory: String?,
    selectedCategory: String,
    renderedRecentItems: List<String>,
    currentRecentItems: List<String>,
): Boolean = displayedCategory != selectedCategory ||
    (selectedCategory == "recent" && renderedRecentItems != currentRecentItems)
