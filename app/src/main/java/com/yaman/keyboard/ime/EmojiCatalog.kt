package com.yaman.keyboard.ime

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

const val EMOJI_LONG_PRESS_TIMEOUT_MS = 330L
val EMOJI_REPEAT_COUNTS = listOf(10, 20, 50, 100)

enum class EmojiRepeatOrientation(val storedValue: String, val separator: String) {
    HORIZONTAL("horizontal", ""),
    VERTICAL("vertical", "\n");

    companion object {
        const val PREFERENCE_KEY = "emoji_repeat_orientation"

        fun fromStoredValue(value: String?): EmojiRepeatOrientation =
            values().firstOrNull { it.storedValue == value } ?: HORIZONTAL
    }
}

data class EmojiItem(val label: String, val before: String, val after: String = "")
data class EmojiCategory(val id: String, val icon: String, val nameAr: String, val nameEn: String)
enum class EmojiGridStyle { STANDARD, FLOWERS, FLOWER_PAIRS, PACKAGES, PAIRS, DECORATIONS }
data class EmojiSection(val heading: String, val style: EmojiGridStyle, val items: List<EmojiItem>)

fun emojiGridColumnCount(style: EmojiGridStyle): Int = when (style) {
    EmojiGridStyle.STANDARD -> 8
    EmojiGridStyle.FLOWERS -> 2
    EmojiGridStyle.FLOWER_PAIRS -> 1
    EmojiGridStyle.PACKAGES -> 1
    EmojiGridStyle.PAIRS -> 4
    EmojiGridStyle.DECORATIONS -> 1
}

fun emojiGridCellMaxLines(style: EmojiGridStyle): Int =
    when (style) {
        EmojiGridStyle.STANDARD, EmojiGridStyle.FLOWER_PAIRS -> 1
        EmojiGridStyle.DECORATIONS -> 8
        else -> 2
    }

fun repeatedEmojiInsertion(
    before: String,
    after: String,
    count: Int,
    orientation: EmojiRepeatOrientation = EmojiRepeatOrientation.HORIZONTAL,
): String {
    if (count <= 0) return ""
    val insertion = if (after.isEmpty()) before else before + after
    return List(count) { insertion }.joinToString(orientation.separator)
}

fun emojiGridStyleFor(category: String, isPairs: Boolean, isPackages: Boolean): EmojiGridStyle = when {
    category == "flowers" && isPairs -> EmojiGridStyle.FLOWER_PAIRS
    category == "flowers" && isPackages -> EmojiGridStyle.PACKAGES
    category == "flowers" -> EmojiGridStyle.FLOWERS
    isPairs -> EmojiGridStyle.PAIRS
    isPackages -> EmojiGridStyle.PACKAGES
    else -> EmojiGridStyle.STANDARD
}

/** Counts visible grapheme clusters without splitting flags, modifiers, or ZWJ emoji. */
fun emojiGraphemeCount(value: String): Int = emojiGraphemeClusters(value).count { it.isNotBlank() }

fun isSingleRecentEmoji(value: String): Boolean = value.isNotEmpty() && emojiGraphemeCount(value) == 1

fun isSingleRecentEmoji(item: EmojiItem): Boolean = item.after.isEmpty() && isSingleRecentEmoji(item.before)

fun isCompositeEmojiItem(item: EmojiItem): Boolean = item.before.isNotEmpty() && !isSingleRecentEmoji(item)

fun emojiItemOrderKey(item: EmojiItem): String = "${item.before}\u0000${item.after}"

/** Moves only previously selected composite items to the front of their own section. */
fun reorderCompositeEmojiItems(items: List<EmojiItem>, recentKeys: List<String>): List<EmojiItem> {
    val compositeByKey = items.filter(::isCompositeEmojiItem).associateBy(::emojiItemOrderKey)
    val prioritized = recentKeys.distinct().mapNotNull(compositeByKey::get)
    val prioritizedKeys = prioritized.mapTo(mutableSetOf(), ::emojiItemOrderKey)
    return prioritized + items.filterNot { emojiItemOrderKey(it) in prioritizedKeys }
}

private fun emojiGraphemeClusters(value: String): List<String> {
    val clusters = mutableListOf<String>()
    val current = StringBuilder()
    var joinNext = false
    var regionalIndicators = 0
    var index = 0
    while (index < value.length) {
        val cp = value.codePointAt(index)
        val regional = cp in 0x1F1E6..0x1F1FF
        val type = Character.getType(cp)
        val extender = cp == 0xFE0E || cp == 0xFE0F ||
            type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt() ||
            cp in 0x1F3FB..0x1F3FF || cp in 0xE0020..0xE007F
        val attach = current.isNotEmpty() &&
            (cp == 0x200D || joinNext || extender || (regional && regionalIndicators % 2 == 1))
        if (!attach) {
            if (current.isNotEmpty()) clusters += current.toString()
            current.setLength(0)
            regionalIndicators = 0
        }
        current.appendCodePoint(cp)
        if (regional) regionalIndicators++ else if (!extender && cp != 0x200D) regionalIndicators = 0
        joinNext = cp == 0x200D
        index += Character.charCount(cp)
    }
    if (current.isNotEmpty()) clusters += current.toString()
    return clusters
}

/** Adds visual separation without splitting variation selectors, modifiers, flags, or ZWJ emoji. */
fun spacedEmojiSequence(value: String): String = emojiGraphemeClusters(value).joinToString(" ")

internal fun parseDecorationSections(text: String): List<EmojiSection> {
    val sections = mutableListOf<EmojiSection>()
    val items = mutableListOf<EmojiItem>()
    val itemLines = mutableListOf<String>()
    var heading = ""

    fun finishItem() {
        if (itemLines.isEmpty()) return
        val payload = itemLines.joinToString("\n")
        itemLines.clear()
        if (payload.isNotBlank()) items += EmojiItem(label = payload, before = payload)
    }

    fun finishSection() {
        finishItem()
        if (heading.isNotBlank() && items.isNotEmpty()) {
            sections += EmojiSection(heading, EmojiGridStyle.DECORATIONS, items.toList())
            items.clear()
        } else if (heading.isBlank()) {
            items.clear()
        }
    }

    text.lineSequence().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.startsWith("###") && trimmed.endsWith("###")) {
            finishSection()
            heading = trimmed.removePrefix("###").removeSuffix("###").trim()
        } else if (line.isBlank()) {
            finishItem()
        } else {
            itemLines += line
        }
    }
    finishSection()
    return sections
}

class EmojiCatalog private constructor(private val groups: Map<String, List<EmojiSection>>) {
    fun sections(category: String): List<EmojiSection> = groups[category].orEmpty()
    fun items(category: String): List<EmojiItem> = sections(category).flatMap { it.items }

    companion object {
        val categories = listOf(
            EmojiCategory("recent", "🕘", "الأخيرة", "Recent"),
            EmojiCategory("ibdaa", "✿", "إبداع", "Ibdaa"),
            EmojiCategory("rumooz", "✧", "زخارف", "Decorations"),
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
                    val keys = root.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        put(key, parseSections(root.opt(key), key))
                    }
                }
            }.getOrDefault(emptyMap())
            val allGroups = groups.toMutableMap()
            listOf(
                "ibdaa" to "ibdaa_decorations.txt",
                "rumooz" to "rumooz_decorations.txt",
            ).forEach { (category, assetName) ->
                runCatching {
                    context.assets.open(assetName).bufferedReader().use { it.readText() }
                }.getOrNull()?.let { text ->
                    val decorations = parseDecorationSections(text)
                    if (decorations.isNotEmpty()) allGroups[category] = decorations
                }
            }
            return EmojiCatalog(allGroups)
        }

        private fun parseSections(value: Any?, category: String): List<EmojiSection> = when (value) {
            is JSONArray -> {
                if (value.length() > 0 && value.opt(0) is JSONObject) {
                    buildList {
                        for (i in 0 until value.length()) {
                            val obj = value.optJSONObject(i) ?: continue
                            add(parseSection(obj, category))
                        }
                    }
                } else {
                    val style = emojiGridStyleFor(category, false, false)
                    listOf(EmojiSection("", style, parseItems(value, style, false)))
                }
            }
            is JSONObject -> listOf(parseSection(value, category))
            else -> emptyList()
        }

        private fun parseSection(section: JSONObject, category: String): EmojiSection {
            val style = emojiGridStyleFor(category, section.optBoolean("pr"), section.optBoolean("pk"))
            val entries = section.optJSONArray("i") ?: JSONArray()
            return EmojiSection(
                heading = section.optString("h", ""),
                style = style,
                items = parseItems(entries, style, section.optBoolean("sh")),
            )
        }

        private fun parseItems(array: JSONArray, style: EmojiGridStyle, labelMode: Boolean): List<EmojiItem> = buildList {
            for (i in 0 until array.length()) {
                when (val value = array.opt(i)) {
                    is String -> add(EmojiItem(value, value))
                    is JSONArray -> {
                        if (value.length() >= 2 && value.opt(0) is String && value.opt(1) is String) {
                            val first = value.getString(0)
                            val second = value.getString(1)
                            when {
                                style == EmojiGridStyle.PAIRS -> add(EmojiItem("$first $second", first, second))
                                labelMode -> add(EmojiItem(first, second))
                                else -> {
                                    add(EmojiItem(first, first))
                                    add(EmojiItem(second, second))
                                }
                            }
                        } else {
                            for (j in 0 until value.length()) {
                                val nested = value.optString(j, "")
                                if (nested.isNotEmpty()) add(EmojiItem(nested, nested))
                            }
                        }
                    }
                }
            }
        }
    }
}
