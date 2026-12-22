package com.yaman.keyboard.ime

import android.content.Context

/**
 * اقتراح الإيموجي من سياق الكلمة المكتوبة: اسم الدولة والجنسية يقترحان
 * العلم، وضحك ويضحك وهههه فأكثر 😂، وقلب وحب ❤️ و🌹.
 * ملف emoji_keywords.tsv: الكلمة، الإيموجي، الاسم الشائع.
 * تحميل كسول مرة واحدة وخريطة في الذاكرة، فلا إبطاء للكتابة:
 * البحث مطابقة كاملة للكلمة المكتوبة في الخريطة فقط.
 */
internal class EmojiKeywordSuggestions private constructor(
    private val byWord: Map<String, List<String>>,
) {
    fun suggestFor(typed: String): List<String> {
        val word = typed.trim()
        if (word.isEmpty()) return emptyList()
        // الهاء أكثر من ثلاث مرات ضحك، مهما طالت: هههه وهههههه.
        if (word.length >= 4 && word.all { it == 'ه' }) return listOf("😂")
        return byWord[suggestionIdentityKey(word, Lang.AR)].orEmpty()
    }

    companion object {
        @Volatile internal var current: EmojiKeywordSuggestions? = null

        internal fun parse(lines: Sequence<String>): EmojiKeywordSuggestions {
            val map = LinkedHashMap<String, MutableList<String>>()
            lines.forEach { line ->
                if (line.isBlank() || line.startsWith("#")) return@forEach
                val cols = line.split('\t')
                if (cols.size < 2 || cols[0].trim() == "الكلمة") return@forEach
                val word = cols[0].trim()
                val emoji = cols[1].trim()
                if (word.isEmpty() || emoji.isEmpty()) return@forEach
                val list = map.getOrPut(suggestionIdentityKey(word, Lang.AR)) { mutableListOf() }
                if (emoji !in list) list += emoji
            }
            return EmojiKeywordSuggestions(map)
        }

        internal fun install(context: Context): EmojiKeywordSuggestions? {
            current?.let { return it }
            return runCatching {
                context.assets.open("emoji_keywords.tsv").bufferedReader().useLines { parse(it) }
            }.getOrNull()?.also { current = it }
        }
    }
}
