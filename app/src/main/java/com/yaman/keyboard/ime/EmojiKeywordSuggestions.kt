package com.yaman.keyboard.ime

import android.content.Context

/**
 * اقتراح الإيموجي من سياق الكلمة المكتوبة بالحروف الجذرية: الجذر الأساسي
 * ثلاثة أحرف أو حرفان، وطالما حروفه موجودة في الكلمة بترتيبها يقترح
 * الإيموجي، فبسم في يبتسم وبسامة وابتسامة، وضحك في يضحك وضحكت ومضحك،
 * ويمن في اليمن ويمني يقترح علمها، وسعود في السعودية وسعودي يقترح علمها،
 * وهههه فأكثر 😂.
 * ملف emoji_keywords.tsv: الكلمة، الإيموجي، الاسم الشائع، الجذر.
 * تحميل كسول مرة واحدة وخريطة وقائمة جذور في الذاكرة، وقناع حروف
 * لكل جذر وتخزين آخر النتائج، فلا إبطاء للكتابة.
 */
internal class EmojiKeywordSuggestions private constructor(
    private val byWord: Map<String, List<String>>,
    private val roots: List<Pair<String, String>>,
) {
    // قناع حروف كل جذر: حروف الجذور كلها 32 حرفاً فتكفي بتات Long.
    // الجذر لا يطابق كلمة إلا إذا كانت حروفه كلها فيها، ففحص القناع
    // يختصر فحص الترتيب من نحو 1395 جذراً عند كل حرف إلى المرشحين
    // القلائل الذين حروفهم في الكلمة (نحو 1-16 في كلمات شائعة)،
    // وبنفس ترتيب الملف ونفس النتيجة تماماً.
    private val rootCharBits: Map<Char, Long> = buildMap {
        for ((root, _) in roots) for (ch in root) {
            if (ch !in this && size < 63) put(ch, 1L shl size)
        }
    }
    private val rootMasks: LongArray = LongArray(roots.size) { index ->
        var mask = 0L
        for (ch in roots[index].first) mask = mask or (rootCharBits[ch] ?: 0L)
        mask
    }

    // آخر كلمات سُئل عنها: التحديث يتكرر لنفس الكلمة مع كل تغير
    // مؤشر، فلا يعاد حسابها. حد صغير فلا ذاكرة تثقل.
    private val recentResults = object : LinkedHashMap<String, List<String>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<String>>) = size > 64
    }

    fun suggestFor(typed: String): List<String> {
        val word = typed.trim()
        if (word.isEmpty()) return emptyList()
        // الهاء أكثر من ثلاث مرات ضحك، مهما طالت: هههه وهههههه.
        if (word.length >= 4 && word.all { it == 'ه' }) return listOf("🤣")
        val key = suggestionIdentityKey(word, Lang.AR)
        synchronized(recentResults) { recentResults[key]?.let { return it } }
        var wordMask = 0L
        for (ch in key) wordMask = wordMask or (rootCharBits[ch] ?: 0L)
        // الكلمة نفسها وجذرها معاً: يضحك لها 😂 و🤣، وقلب له ❤️ فقط.
        val result = byWord[key].orEmpty().toMutableList()
        // حروف الجذر موجودة في الكلمة بترتيبها، ولو تخللتها حروف أخرى
        // أو سبقتها ال وو وب ول: يبتسم فيها ب س م، وبالقهوة فيها ق ه و.
        if (result.size < 4) {
            for (index in roots.indices) {
                if (rootMasks[index] and wordMask.inv() != 0L) continue
                val (root, emoji) = roots[index]
                if (root.length > key.length || emoji in result) continue
                if (rootInOrder(root, key)) {
                    result += emoji
                    if (result.size >= 4) break
                }
            }
        }
        val frozen = result.toList()
        synchronized(recentResults) { recentResults[key] = frozen }
        return frozen
    }

    private fun rootInOrder(root: String, word: String): Boolean {
        var i = 0
        for (ch in word) {
            if (i < root.length && ch == root[i]) i++
        }
        return i == root.length
    }

    companion object {
        @Volatile internal var current: EmojiKeywordSuggestions? = null

        internal fun parse(lines: Sequence<String>): EmojiKeywordSuggestions {
            val map = LinkedHashMap<String, MutableList<String>>()
            val roots = mutableListOf<Pair<String, String>>()
            lines.forEach { line ->
                if (line.isBlank() || line.startsWith("#")) return@forEach
                val cols = line.split('\t')
                if (cols.size < 2 || cols[0].trim() == "الكلمة") return@forEach
                val word = cols[0].trim()
                val emoji = cols[1].trim()
                if (word.isEmpty() || emoji.isEmpty()) return@forEach
                val list = map.getOrPut(suggestionIdentityKey(word, Lang.AR)) { mutableListOf() }
                if (emoji !in list) list += emoji
                val root = cols.getOrNull(3)?.trim().orEmpty()
                if (root.isNotEmpty() && root != "-") {
                    val pair = suggestionIdentityKey(root, Lang.AR) to emoji
                    if (pair !in roots) roots += pair
                }
            }
            return EmojiKeywordSuggestions(map, roots)
        }

        internal fun install(context: Context): EmojiKeywordSuggestions? {
            current?.let { return it }
            return runCatching {
                context.assets.open("emoji_keywords.tsv").bufferedReader().useLines { parse(it) }
            }.getOrNull()?.also { current = it }
        }
    }
}

/**
 * سلوك نقر اقتراح الإيموجي أو العلم:
 * - أثناء كتابة الكلمة: نقر الاقتراح يستبدل الكلمة الجارية بالإيموجي،
 *   فيمن تصبح 🇾🇪 وضحك تصبح 😂.
 * - بعد نقر الكلمة نفسها أو ضغط المسافة: يبقى الاقتراح ظاهراً، ونقره
 *   يدرجه بعد الفراغ دون حذف الكلمة، فيمن 🇾🇪 وضحك 😂.
 */
internal object EmojiTapPolicy {
    data class Plan(val deleteBeforeCursor: Int, val textToCommit: String)

    fun plan(before: String, emoji: String): Plan {
        if (before.isEmpty() || before.last().isWhitespace()) {
            return Plan(0, "$emoji ")
        }
        val word = before.takeLastWhile { it.isLetter() || it.category == CharCategory.NON_SPACING_MARK }
        return if (word.isEmpty()) {
            // بعد علامة ترقيم ونحوها لا كلمة جارية تستبدل.
            Plan(0, " $emoji ")
        } else {
            Plan(word.length, "$emoji ")
        }
    }

    /** الكلمة السابقة للفراغ، لعرض إيموجيها بعد المسافة أو نقر الكلمة. */
    fun previousWord(before: String): String? {
        if (before.isEmpty() || !before.last().isWhitespace()) return null
        val word = before.trimEnd().takeLastWhile {
            it.isLetter() || it.category == CharCategory.NON_SPACING_MARK
        }
        return word.ifEmpty { null }
    }
}
