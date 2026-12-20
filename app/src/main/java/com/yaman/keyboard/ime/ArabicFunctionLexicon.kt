package com.yaman.keyboard.ime

import android.content.Context

/**
 * معجم الدوال العربي: كل صف كلمة أساسية واحدة، وكل ما يلتصق بها (و، ب، ل، ال،
 * الضمائر، الجمع، التأنيث، المقصور، التنوين) يُولَّد عند الطلب فقط من خلايا الصف.
 *
 * ملف arabic_function_words.tsv: عمود الكلمة ثم 20 عموداً، "-" يعني لا تقبل.
 * ترتيب الأعمدة (بعد الكلمة): 0 ال (والمشتقات من خلية "ال")، 1 و، 2 و+ضمير، 3 ب،
 * 4 ب+ضمير، 5 ضمير، 6 جمع مذكر ون، 7 ب+ين، 8 بال+ين، 9 جمع مؤنث، 10 جمع مؤنث+ضمير،
 * 11 مقصور ألف+ضمير، 12 مقصور ياء+ضمير، 13 تأنيث بالتاء، 14 ل، 15 ل+ضمير، 16 ل+ين،
 * 17 ل+جمع مؤنث، 18 ل+جمع مؤنث+ضمير، 19 تنوين.
 */
internal class ArabicFunctionLexicon private constructor(private val rows: List<Row>) {

    internal class Row(val word: String, val identity: String, val order: Int, val cells: List<String>)

    private val sorted: List<Row> = rows.sortedBy { it.identity }
    private val byIdentity: Map<String, List<Row>> = rows.groupBy { it.identity }

    /** الكلمات الأساسية (مفردة، بلا تكرار) لتغذية مجموعة الكلمات العامة. */
    val baseWords: List<String> = rows.map(Row::word).distinct()

    private fun rowsWithPrefix(prefix: String, max: Int, eligible: (Row) -> Boolean): List<Row> {
        if (prefix.isEmpty()) return emptyList()
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid].identity < prefix) lo = mid + 1 else hi = mid
        }
        val out = ArrayList<Row>()
        var i = lo
        while (i < sorted.size && sorted[i].identity.startsWith(prefix) && out.size < max) {
            if (eligible(sorted[i])) out += sorted[i]
            i++
        }
        return out
    }

    private class Candidate(val row: Row, val lead: String, val remLength: Int)

    /**
     * اقتراحات لما كتبه المستخدم بترتيب الإدخال في الجدول. المكتوب يحدد الدالة المبحوث فيها:
     * السابقة (و، ب، ل، ال، لل…) تختار عمود دالتها فقط، ولا تُفتح دوال اللواحق (ضمير، جمع،
     * تأنيث، تنوين) إلا بعد أن يكتب المستخدم الكلمة الأساسية كاملة.
     */
    fun suggest(
        typed: String,
        max: Int = 40,
        maxCounted: Int = Int.MAX_VALUE,
        accept: (String) -> Boolean = { true },
    ): List<String> {
        val key = suggestionIdentityKey(typed, Lang.AR)
        if (key.isEmpty()) return emptyList()
        // قاعدة النسبة: الكلمة الأطول مما يسمح به المكتوب لا تُبحث ولا تُلمس صفوفها.
        val eligible: (Row) -> Boolean = { row ->
            maxCounted == Int.MAX_VALUE || ArabicPrefixCoveragePolicy.countedLength(row.word) <= maxCounted
        }
        val candidates = LinkedHashMap<String, Candidate>()
        fun consider(row: Row, lead: String, rem: String) {
            candidates.putIfAbsent("${row.order}|$lead", Candidate(row, lead, rem.length))
        }
        for (lead in LEADS) {
            if (!key.startsWith(lead)) continue
            val rem = key.drop(lead.length)
            if (rem.isEmpty()) continue
            for (row in rowsWithPrefix(rem, ROWS_PER_LEAD, eligible)) consider(row, lead, rem)
            for (len in 1..minOf(rem.length, MAX_WORD_LENGTH)) {
                byIdentity[rem.take(len)]?.forEach { if (eligible(it)) consider(it, lead, rem) }
            }
        }
        if (candidates.isEmpty()) return emptyList()
        // الصفوف بترتيب الإدخال، وتُوسَّع واحداً بعد واحد حتى يكتمل العدد ثم يتوقف البحث.
        val hits = ArrayList<String>()
        val seen = hashSetOf<String>()
        for (candidate in candidates.values.sortedBy { it.row.order }) {
            for (form in expand(candidate.row, candidate.lead, candidate.remLength)) {
                if (maxCounted != Int.MAX_VALUE && form.length > maxCounted + 6) continue
                val head = suggestionIdentityKey(form.take(key.length + 2), Lang.AR)
                if (!head.startsWith(key) || !seen.add(form) || !accept(form)) continue
                hits += form
                if (hits.size >= max) return hits
            }
        }
        return hits
    }

    /**
     * صيغ الصف للسابقة [lead] فقط. اللواحق تُفتح حين يبلغ ما كُتب بعد السابقة طول الكلمة.
     */
    internal fun expand(row: Row, lead: String, remLength: Int): List<String> {
        val out = ArrayList<String>()
        val c = row.cells
        fun cell(index: Int): String? = c.getOrNull(index)?.takeIf { it != "-" && it.isNotEmpty() }
        val suffixOpen = remLength >= row.identity.length
        when (lead) {
            "", "و" -> {
                val waw = lead == "و"
                fun put(form: String) { out += if (waw) "و$form" else form }
                put(row.word)
                if (suffixOpen) {
                    cell(5)?.let { pronouns(it).forEach(::put) }
                    cell(6)?.let(::put)
                    cell(9)?.let(::put)
                    cell(10)?.let { pronouns(it).forEach(::put) }
                    cell(11)?.let { pronouns(it).forEach(::put) }
                    cell(12)?.let { pronouns(it).forEach(::put) }
                    cell(13)?.let(::put)
                    cell(19)?.let(::put)
                }
            }
            "ب", "وب" -> {
                val waw = lead == "وب"
                fun put(form: String) { out += if (waw) "و$form" else form }
                cell(3)?.let(::put)
                if (suffixOpen) {
                    cell(4)?.let { pronouns(it).forEach(::put) }
                    cell(7)?.let(::put)
                }
            }
            "ل", "ول" -> {
                val waw = lead == "ول"
                fun put(form: String) { out += if (waw) "و$form" else form }
                cell(14)?.let(::put)
                if (suffixOpen) {
                    cell(15)?.let { pronouns(it).forEach(::put) }
                    cell(16)?.let(::put)
                    cell(17)?.let(::put)
                    cell(18)?.let { pronouns(it).forEach(::put) }
                }
            }
            "ال", "وال", "بال", "وبال", "لل", "ولل" -> {
                cell(0)?.let { al ->
                    val stem = al.drop(1)
                    val lamForm = if (stem.getOrNull(1) == 'ل') stem else "ل$stem"
                    out += when (lead) {
                        "ال" -> al
                        "وال" -> "و$al"
                        "بال" -> "ب$al"
                        "وبال" -> "وب$al"
                        "لل" -> lamForm
                        else -> "و$lamForm"
                    }
                }
                if (lead == "بال" || lead == "وبال") {
                    cell(8)?.let { out += if (lead == "وبال") "و$it" else it }
                }
                if (lead == "لل" || lead == "ولل") {
                    cell(14)?.let { out += if (lead == "ولل") "و$it" else it }
                    if (suffixOpen) {
                        cell(15)?.let { x -> pronouns(x).forEach { out += if (lead == "ولل") "و$it" else it } }
                        cell(16)?.let { out += if (lead == "ولل") "و$it" else it }
                    }
                }
            }
        }
        return out
    }

    /** الخلية تحمل مثال الهاء (ملفه)؛ تُستبدل الهاء بكل الضمائر المتصلة. */
    private fun pronouns(example: String): List<String> {
        if (!example.endsWith("ه")) return listOf(example)
        val stem = example.dropLast(1)
        return PRONOUNS.mapNotNull { suffix ->
            if (suffix == "ي" && stem.endsWith("ي")) null else stem + suffix
        }
    }

    companion object {
        private const val ROWS_PER_LEAD = 30
        private const val MAX_WORD_LENGTH = 12
        private val PRONOUNS = listOf("ه", "ها", "هم", "هما", "هن", "ك", "كم", "كن", "كما", "نا", "ي")

        // السوابق المحتملة قبل الأصل، من الأطول إلى الأقصر.
        private val LEADS = listOf("وبال", "ولل", "وال", "بال", "وب", "ول", "لل", "ال", "و", "ب", "ل", "")

        @Volatile internal var current: ArabicFunctionLexicon? = null


        internal fun parse(lines: Sequence<String>): ArabicFunctionLexicon {
            val rows = ArrayList<Row>()
            lines.forEach { line ->
                if (line.isBlank()) return@forEach
                val cols = line.split('\t')
                val word = cols[0].trim()
                if (word.isEmpty()) return@forEach
                rows += Row(word, suggestionIdentityKey(word, Lang.AR), rows.size, cols.drop(1))
            }
            return ArabicFunctionLexicon(rows)
        }

        internal fun install(context: Context): ArabicFunctionLexicon? {
            current?.let { return it }
            return runCatching {
                context.assets.open("arabic_function_words.tsv").bufferedReader().useLines { parse(it) }
            }.getOrNull()?.also { current = it }
        }
    }
}
