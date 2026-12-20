package com.yaman.keyboard.ime

import java.util.concurrent.Executors

/**
 * بحث المعجم والأفعال العربي بدون أن يوقف الكتابة. في الكيبورد يعمل على خيط خلفي واحد:
 * الضغطة لا تنتظر أبداً، وتُرسم النتيجة السابقة المطابقة فوراً، ثم يُعاد رسم الاقتراحات
 * عند اكتمال البحث. في الاختبارات يعمل متزامناً.
 */
internal object ArabicLexicalLookup {
    internal class Result(val nouns: List<String>, val verbs: List<String>)

    @Volatile var async: Boolean = false
    @Volatile var onReady: (() -> Unit)? = null

    private val cache = object : LinkedHashMap<String, Result>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Result>?): Boolean = size > 96
    }
    @Volatile private var last: Pair<String, Result>? = null
    @Volatile private var pendingKey: String? = null

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "arabic-lexical").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
    }

    private fun compute(prefix: String, dialects: Set<String>, limit: Int, maxCounted: Int, accept: (String) -> Boolean): Result {
        val lexicon = ArabicFunctionLexicon.current
        val nouns = lexicon?.suggest(prefix, limit, maxCounted, accept).orEmpty()
        // ما بدأ بأداة التعريف لا يكون فعلاً، فلا نبحث في الأفعال.
        if (suggestionIdentityKey(prefix, Lang.AR).removePrefix("و").removePrefix("ب").startsWith("ال")) {
            return Result(nouns, emptyList())
        }
        val variants = linkedSetOf(prefix)
        if (prefix.startsWith("ا")) {
            variants += "أ" + prefix.drop(1)
            variants += "إ" + prefix.drop(1)
        }
        val verbs = variants.flatMap { VerbSuggestions.suggestVerbCandidates(it, limit, dialects, accept, maxCounted) }.take(limit)
        return Result(nouns, verbs)
    }

    /** [acceptKey] يلخّص حالة شرط القبول (الممنوع، القاعدة…) كي لا تختلط النتائج المخزنة. */
    fun lookup(prefix: String, dialects: Set<String>, limit: Int, maxCounted: Int, acceptKey: Int, accept: (String) -> Boolean): Result {
        val key = "$prefix|$limit|$maxCounted|$acceptKey|${dialects.sorted().joinToString(",")}"
        synchronized(cache) { cache[key] }?.let { return it }
        if (!async) {
            return compute(prefix, dialects, limit, maxCounted, accept).also { synchronized(cache) { cache[key] = it } }
        }
        if (pendingKey != key) {
            pendingKey = key
            executor.execute {
                if (pendingKey != key) return@execute // طلب أقدم تجاوزته الكتابة
                val result = runCatching { compute(prefix, dialects, limit, maxCounted, accept) }
                    .getOrElse { Result(emptyList(), emptyList()) }
                synchronized(cache) { cache[key] = result }
                last = prefix to result
                if (pendingKey == key) pendingKey = null
                onReady?.invoke()
            }
        }
        // مؤقتاً: ما وصل للحرف السابق مصفّى على ما كُتب الآن.
        val previous = last ?: return Result(emptyList(), emptyList())
        val currentKey = suggestionIdentityKey(prefix, Lang.AR)
        fun keep(list: List<String>) = list.filter { suggestionIdentityKey(it, Lang.AR).startsWith(currentKey) }
        return Result(keep(previous.second.nouns), keep(previous.second.verbs))
    }
}
