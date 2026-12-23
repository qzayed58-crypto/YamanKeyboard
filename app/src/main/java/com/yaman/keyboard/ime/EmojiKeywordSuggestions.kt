package com.yaman.keyboard.ime

import android.content.Context

/**
 * اقتراح الإيموجي بربط مباشر فقط، بلا بحث في أي قائمة:
 * معرّف الإيموجي هو الكلمة أو الجذر الذي وُضع له في
 * emoji_keywords.tsv (الكلمة، الإيموجي، الاسم الشائع، الجذر)،
 * فإذا كتب الشخص الكلمة أو الجذر بحق جُلب إيموجيها من الخريطة
 * بمفتاحها مباشرة: يمن 🇾🇪 وسعود 🇸🇦 وبسم 😊 وضحك 😂 وقلب ❤️،
 * وهههه فأكثر 🤣. لا مرور على جذور ولا فحص حروف متتابعة في
 * كلمة أطول، فلا تعليق بالأزرار أثناء الكتابة.
 * التجريد الوحيد المسموح أل وأخواتها (ال، وال، بال، وبال، لل،
 * ولل) لأنها ليست من الكلمة: القلب وبالقهوة يجلبان بمفتاح
 * قلب وقهوة مباشرة، وهو جلب واحد آخر لا بحث.
 * تحميل كسول مرة واحدة وخريطة واحدة في الذاكرة.
 */
internal class EmojiKeywordSuggestions private constructor(
    private val byWordOrRoot: Map<String, List<String>>,
) {
    fun suggestFor(typed: String): List<String> {
        val word = typed.trim()
        if (word.isEmpty()) return emptyList()
        // الهاء أكثر من ثلاث مرات ضحك، مهما طالت: هههه وهههههه.
        if (word.length >= 4 && word.all { it == 'ه' }) return listOf("🤣")
        val key = suggestionIdentityKey(word, Lang.AR)
        byWordOrRoot[key]?.let { return it }
        // أل وأخواتها ليست من الكلمة: جلب مباشر بمفتاحها دونها.
        for (prefix in DEFINITE_PREFIXES) {
            if (key.length > prefix.length && key.startsWith(prefix)) {
                byWordOrRoot[key.removePrefix(prefix)]?.let { return it }
            }
        }
        return emptyList()
    }

    companion object {
        private val DEFINITE_PREFIXES = listOf("وبال", "ولل", "وال", "بال", "لل", "ال")

        @Volatile internal var current: EmojiKeywordSuggestions? = null

        internal fun parse(lines: Sequence<String>): EmojiKeywordSuggestions {
            // خريطة واحدة: الكلمة مفتاح، والجذر مفتاح آخر لنفس
            // الإيموجي، فأيهما كتبه الشخص بحق ظهر إيموجيه.
            val map = LinkedHashMap<String, MutableList<String>>()
            fun add(key: String, emoji: String) {
                val list = map.getOrPut(key) { mutableListOf() }
                if (emoji !in list && list.size < 4) list += emoji
            }
            lines.forEach { line ->
                if (line.isBlank() || line.startsWith("#")) return@forEach
                val cols = line.split('\t')
                if (cols.size < 2 || cols[0].trim() == "الكلمة") return@forEach
                val word = cols[0].trim()
                val emoji = cols[1].trim()
                if (word.isEmpty() || emoji.isEmpty()) return@forEach
                // كل رمز ديني غير الإسلام لا يُقترح أبداً، ورموز الإسلام وحدها تبقى.
                if (isBannedNonIslamicReligiousEmoji(emoji)) return@forEach
                add(suggestionIdentityKey(word, Lang.AR), emoji)
                val root = cols.getOrNull(3)?.trim().orEmpty()
                if (root.isNotEmpty() && root != "-") {
                    add(suggestionIdentityKey(root, Lang.AR), emoji)
                }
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

/**
 * حدود صارمة لاقتراح الإيموجي حتى لا يعلّق بالأزرار:
 * - لا أكثر من إيموجيين في الشريط دفعة واحدة.
 * - الإيموجي وحده يُرسم بلا حشوة خط داخل خليته المقصوصة.
 * - إيموجي الكلمة السابقة يظهر بعد الفراغ مباشرة فقط ويختفي
 *   عند أول حرف جديد، فلا يلتصق بالشريط أثناء الكتابة.
 */
internal object EmojiSuggestionBounds {
    const val MAX_EMOJI_SUGGESTIONS = 2

    fun isEmojiOnly(text: String): Boolean {
        if (text.isBlank()) return false
        var hasSymbol = false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val type = Character.getType(cp)
            if (Character.isLetterOrDigit(cp)) return false
            if (type == Character.OTHER_SYMBOL.toInt() ||
                type == Character.MODIFIER_SYMBOL.toInt() || cp >= 0x1F000 ||
                cp in 0x2600..0x27BF
            ) hasSymbol = true
            i += Character.charCount(cp)
        }
        return hasSymbol
    }

    /** يبقي أول إيموجيين فقط ويحذف ما زاد، بترتيب الظهور نفسه. */
    fun limit(candidates: List<String>): List<String> {
        var emojiSeen = 0
        return candidates.filter { candidate ->
            if (!isEmojiOnly(candidate)) true
            else ++emojiSeen <= MAX_EMOJI_SUGGESTIONS
        }
    }

    /**
     * حد البحث: أثناء كتابة حروف البحث خارج لوحة الإيموجي لا
     * يدخل اقتراح إيموجي بالجذور شريط الاقتراحات أصلاً، فلا
     * يظل معلّقاً بالأزرار بينما يُبحث عن الحروف. الكلمات وحدها.
     */
    fun withoutEmoji(candidates: List<String>): List<String> =
        candidates.filterNot(::isEmojiOnly)
}
