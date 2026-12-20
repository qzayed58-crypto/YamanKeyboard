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

    /**
     * اقتراحات مرتبة لما كتبه المستخدم. الأصل أولاً (بالسوابق و/ب/ل/ال)، ثم المشتقات
     * من الأقصر إلى الأطول.
     */
    fun suggest(
        typed: String,
        max: Int = 40,
        maxCounted: Int = Int.MAX_VALUE,
        accept: (String) -> Boolean = { true },
    ): List<String> {
        val key = suggestionIdentityKey(typed, Lang.AR)
        if (key.isEmpty()) return emptyList()
        val candidateRows = LinkedHashMap<Int, Row>()
        // قاعدة النسبة: الكلمة الأطول مما يسمح به المكتوب لا تُبحث ولا تُلمس صفوفها.
        val eligible: (Row) -> Boolean = { row ->
            maxCounted == Int.MAX_VALUE || ArabicPrefixCoveragePolicy.countedLength(row.word) <= maxCounted
        }
        for (lead in LEADS) {
            if (!key.startsWith(lead)) continue
            val rem = key.drop(lead.length)
            if (rem.isEmpty()) continue
            for (row in rowsWithPrefix(rem, ROWS_PER_LEAD, eligible)) candidateRows.putIfAbsent(row.order, row)
            for (len in 1..minOf(rem.length, MAX_WORD_LENGTH)) {
                byIdentity[rem.take(len)]?.forEach { if (eligible(it)) candidateRows.putIfAbsent(it.order, it) }
            }
        }
        if (candidateRows.isEmpty()) return emptyList()
        // الصفوف بترتيب الإدخال، وتُوسَّع واحداً بعد واحد حتى يكتمل العدد المطلوب ثم يتوقف البحث.
        val hits = ArrayList<String>()
        val seen = hashSetOf<String>()
        val articleTyped = isArticleTyped(key)
        for (row in candidateRows.values.sortedBy { it.order }) {
            // ما بدأ بـ"ال" يُبحث في دالة ال وحدها، إلا الكلمات التي تبدأ بـ"ال" أصلاً كالماس.
            val articleOnly = articleTyped && !row.identity.startsWith("ال")
            for ((form, _) in expand(row, articleOnly)) {
                // أطول من الحد حتى مع السوابق (و/ب/ل/ال): لا نلمسه.
                if (maxCounted != Int.MAX_VALUE && form.length > maxCounted + 6) continue
                // تطبيع بداية الصيغة فقط: يكفي للمقارنة ويوفر آلاف التحويلات في كل ضغطة.
                val head = suggestionIdentityKey(form.take(key.length + 2), Lang.AR)
                if (!head.startsWith(key) || !seen.add(form) || !accept(form)) continue
                hits += form
                if (hits.size >= max) return hits
            }
        }
        return hits
    }

    /** كل صيغ الصف مع مرتبتها: 0 للأصل وما يلتصق به مباشرة، 1 لبقية المشتقات. */
    internal fun expand(row: Row, articleOnly: Boolean = false): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        val c = row.cells
        fun cell(index: Int): String? = c.getOrNull(index)?.takeIf { it != "-" && it.isNotEmpty() }

        out += row.word to 0
        // ال وأخواتها: ال، وال، بال، وبال، لل، ولل
        cell(0)?.let { al ->
            val stem = al.drop(1)
            val lamForm = if (stem.getOrNull(1) == 'ل') stem else "ل$stem"
            out += al to 0
            out += "و$al" to 0
            out += "ب$al" to 0
            out += "وب$al" to 0
            out += lamForm to 0
            out += "و$lamForm" to 0
        }
        if (articleOnly) return out
        cell(1)?.let { out += it to 0 }            // و + الكلمة
        cell(2)?.let { cell2 -> pronouns(cell2).forEach { out += it to 1 } } // و + ضمير
        fun withWaw(form: String, tier: Int) {
            out += form to tier
            out += "و$form" to tier
        }
        cell(3)?.let { withWaw(it, 0) }           // ب
        cell(4)?.let { x -> pronouns(x).forEach { withWaw(it, 1) } }   // ب + ضمير
        cell(5)?.let { x -> pronouns(x).forEach { withWaw(it, 1) } }   // ضمير
        cell(6)?.let { withWaw(it, 1) }           // ـون
        cell(7)?.let { withWaw(it, 1) }           // ب + ين
        cell(8)?.let { withWaw(it, 1) }           // بال + ين
        cell(9)?.let { withWaw(it, 1) }           // جمع مؤنث
        cell(10)?.let { x -> pronouns(x).forEach { withWaw(it, 1) } }  // جمع مؤنث + ضمير
        cell(11)?.let { x -> pronouns(x).forEach { withWaw(it, 1) } }  // مقصور ألف
        cell(12)?.let { x -> pronouns(x).forEach { withWaw(it, 1) } }  // مقصور ياء
        cell(13)?.let { withWaw(it, 1) }          // تأنيث بالتاء
        cell(14)?.let { withWaw(it, 0) }          // ل + الكلمة
        cell(15)?.let { x -> pronouns(x).forEach { withWaw(it, 1) } }  // ل + ضمير
        cell(16)?.let { withWaw(it, 1) }          // ل + ين
        cell(17)?.let { withWaw(it, 1) }          // ل + جمع مؤنث
        cell(18)?.let { x -> pronouns(x).forEach { withWaw(it, 1) } }  // ل + جمع مؤنث + ضمير
        cell(19)?.let { withWaw(it, 1) }          // تنوين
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

        /** هل بدأ المكتوب بأداة التعريف (ال، وال، بال، وبال)؟ */
        internal fun isArticleTyped(identityKey: String): Boolean {
            var rest = identityKey
            if (rest.startsWith("و")) rest = rest.drop(1)
            if (rest.startsWith("ب")) rest = rest.drop(1)
            return rest.startsWith("ال")
        }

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
