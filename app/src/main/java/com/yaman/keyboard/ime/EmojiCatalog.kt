package com.yaman.keyboard.ime

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class EmojiItem(val label: String, val before: String, val after: String = "")
data class EmojiCategory(val id: String, val icon: String, val nameAr: String, val nameEn: String)

class EmojiCatalog private constructor(private val groups: Map<String, List<EmojiItem>>) {
    fun items(category: String): List<EmojiItem> = groups[category].orEmpty()

    companion object {
        val categories = listOf(
            EmojiCategory("recent", "🕘", "الأخيرة", "Recent"),
            EmojiCategory("flowers", "🌹", "الزهور", "Flowers"),
            EmojiCategory("hearts", "♡", "القلوب", "Hearts"),
            EmojiCategory("brackets", "【】", "الأقواس", "Brackets"),
            EmojiCategory("arabic", "ع", "عربي", "Arabic"),
            EmojiCategory("smileys", "😀", "وجوه", "Smileys"),
            EmojiCategory("people", "🧑", "أشخاص", "People"),
            EmojiCategory("animals", "🐱", "حيوانات", "Animals"),
            EmojiCategory("food", "🍔", "طعام", "Food"),
            EmojiCategory("travel", "✈️", "سفر", "Travel"),
            EmojiCategory("activities", "⚽", "أنشطة", "Activities"),
            EmojiCategory("objects", "💡", "أشياء", "Objects"),
            EmojiCategory("symbols", "❤️", "رموز", "Symbols"),
            EmojiCategory("flags", "🏁", "أعلام", "Flags"),
            EmojiCategory("draw", "✏️", "رسوم", "Drawings"),
            EmojiCategory("punct", "§", "ترقيم", "Punctuation"),
            EmojiCategory("math", "∑", "رياضيات", "Math"),
            EmojiCategory("misc", "☆", "متنوعة", "Misc"),
            EmojiCategory("greek", "α", "يونانية", "Greek"),
        )

        fun load(context: Context): EmojiCatalog {
            val groups = runCatching {
                val text = context.assets.open("emoji_catalog.json").bufferedReader().use { it.readText() }
                val root = JSONObject(text)
                buildMap {
                    root.keys().forEach { key ->
                        val items = mutableListOf<EmojiItem>()
                        collect(root.get(key), items, false, false)
                        put(key, items)
                    }
                }
            }.getOrDefault(emptyMap())
            return EmojiCatalog(groups)
        }

        private fun collect(value: Any?, out: MutableList<EmojiItem>, pairMode: Boolean, labelMode: Boolean) {
            when (value) {
                is String -> out += EmojiItem(value, value)
                is JSONArray -> {
                    for (i in 0 until value.length()) {
                        val item = value.opt(i)
                        if (item is JSONArray && item.length() >= 2 && item.opt(0) is String && item.opt(1) is String) {
                            val first = item.getString(0)
                            val second = item.getString(1)
                            if (pairMode) out += EmojiItem(first + second, first, second)
                            else if (labelMode) out += EmojiItem(first, second)
                            else collect(item, out, pairMode, labelMode)
                        } else collect(item, out, pairMode, labelMode)
                    }
                }
                is JSONObject -> {
                    val nested = value.opt("i")
                    if (nested is JSONArray) collect(nested, out, value.optBoolean("pr"), value.optBoolean("sh"))
                }
            }
        }
    }
}
