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
internal class ArabicFunctionLexicon private constructor(
    private val rows: List<Row>,
    // هويات صيغ الجنسية كاملة (الدولة والمذكر والمؤنث وون وين):
    // الجنسية لا يضاف إليها الضمير المتصل بأي حال أبداً.
    private val nationalityForms: Set<String> = emptySet(),
) {

    internal class Row(val word: String, val identity: String, val order: Int, val cells: List<String>)

    private val sorted: List<Row> = rows.sortedBy { it.identity }
    private val byIdentity: Map<String, List<Row>> = rows.groupBy { it.identity }

    /**
     * فهرس الصيغ المشتقة التي لا تبدأ بالأصل، مثل جمع التكسير
     * أشكال من شكل وأرصفة من رصيف وبيضاء من أبيض ومحامون من محامي:
     * البحث ببادئة الأصل وحده لا يصل إليها أبداً. تُفهرس بأول حرفين
     * من هويتها، فبحث كل حرف يفحص عشرين صفاً منها فقط.
     */
    private val derivedFormsByRow: Map<Int, List<String>> = rows.associate { row ->
        // ب وون وين والجمع والمؤنث: بسعودي ويمنيين وأرصفة تكتشف
        // بصيغتها نفسها ولو لم تبدأ بالأصل أو غابت خلية من الخلايا.
        val forms = listOf(3, 6, 7, 9, 10, 13, 17, 18).mapNotNull { index ->
            row.cells.getOrNull(index)?.takeIf { it != "-" && it.isNotEmpty() }
        }.flatMap { form ->
            // ين مجردة من ب+ين: يمنيين من بيمنيين.
            if (form.startsWith("ب") && form.endsWith("ين")) listOf(form, form.drop(1))
            else listOf(form)
        }.map { suggestionIdentityKey(it, Lang.AR) }
        row.order to forms.filter { it.isNotEmpty() && !it.startsWith(row.identity) }
    }
    private val derivedIndex: Map<String, List<Row>> = buildMap<String, MutableList<Row>> {
        for (row in rows) {
            for (form in derivedFormsByRow[row.order].orEmpty()) {
                val bucket = getOrPut(form.take(minOf(3, form.length))) { mutableListOf() }
                if (bucket.lastOrNull() !== row) bucket += row
            }
        }
    }

    /** Rows that accept ال, shortest ال-form first: the ال-function's own pool. */
    private val alRows: List<Row> = rows
        .filter { it.cells.getOrNull(0)?.takeIf { cell -> cell != "-" && cell.isNotEmpty() } != null }
        .sortedWith(compareBy<Row>({ it.cells[0].length }, { it.order }))

    /**
     * فهرس دالة الألف واللام ببادئة صيغة ال نفسها (الم، الما، المدر…):
     * بحث ال+حرف في الأصول المبدوءة بذلك الحرف أبجدياً يملأ العشرين
     * بصفوف مؤامرة ومؤتمر ومؤثر… فلا يصل أبداً إلى الماء والمدرسة
     * والمسجد، وإن كانت موجودة في البيانات. هنا تُفهرس كل بادئة من
     * صيغة ال (من ثلاثة حروف) بصفوفها مرتبة كما في [alRows]، أقصر
     * صيغة ال أولاً، فيفحص البحث عشرين صفاً منها فقط عند كل حرف.
     */
    private val alPrefixIndex: Map<String, List<Row>> =
        buildMap<String, MutableList<Row>> {
            for (row in alRows) {
                val alIdentity = suggestionIdentityKey(row.cells[0], Lang.AR)
                for (len in 3..alIdentity.length) {
                    getOrPut(alIdentity.take(len)) { mutableListOf() } += row
                }
            }
        }

    /** الكلمات الأساسية (مفردة، بلا تكرار) لتغذية مجموعة الكلمات العامة. */
    val baseWords: List<String> = rows.map(Row::word).distinct()

    /**
     * كل صيغ الأسماء الموسّعة نصوصاً، لبناء مقاطع الاقتراحات
     * الجاهزة في الخلفية مرة واحدة: مقطع كل صيغة حتى أربعة أحرف
     * له قائمتاه المفضلتان، فلا بحث عند ضغط الحرف.
     */
    internal fun expandedFormTexts(yemeniShin: Boolean): Sequence<String> =
        rows.asSequence().flatMap { row ->
            expandedForms(row, yemeniShin).asSequence().map { it.form }
        }

    private fun rowsWithPrefix(prefix: String, max: Int): List<Row> {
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
            out += sorted[i]
            i++
        }
        return out
    }

    /**
     * اقتراحات مرتبة لما كتبه المستخدم، بحد أقصى [max] (سبعة في الاستعمال الحي).
     *
     * البحث داخل الدالة المحددة: إذا بدأ المكتوب بسابقة دالة (ال، وال، بال، وبال،
     * لل، ولل، و، ب، ل) يُبحث في تلك الدالة وحدها، فال لا تبحث إلا في دالة الألف
     * واللام ومنها الكلمات. ولا يحجب ذلك الكلمات الأصلية المبدوءة بنفس الحروف:
     * ألماس تظهر مع ال، ولحن ولحم ولبن وليمون تظهر مع ل، لأن البحث يشمل دائماً
     * الكلمات الأصلية المبدوءة بما كتبه المستخدم.
     *
     * مع [applyCoverageRule] لا تخرج إلا صيغة غطّى المكتوب 25% منها (ربع حروفها) على الأقل.
     */
    // نتيجة البحث مخزّنة بمفتاحها: الكتابة والحذف يعيدان البادئات
    // نفسها، فلا يُمسح نحو 3300 صيغة موسّعة عند كل حرف من جديد.
    // حدّ 256 نتيجة، والأقدم يخرج أولاً. النتائج نفسها بلا تغيير.
    private val suggestCache = object : LinkedHashMap<String, List<String>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?) = size > 256
    }

    fun suggest(
        typed: String,
        max: Int = 7,
        applyCoverageRule: Boolean = false,
        yemeniShin: Boolean = "yemen" in SuggestionEngine.arabicEnabledDialects,
    ): List<String> {
        val cacheKey = typed + "|" + max + "|" + applyCoverageRule + "|" + yemeniShin
        synchronized(suggestCache) { suggestCache[cacheKey]?.let { return it } }
        val result = suggestUncached(typed, max, applyCoverageRule, yemeniShin)
        synchronized(suggestCache) { suggestCache[cacheKey] = result }
        return result
    }

    private fun suggestUncached(typed: String, max: Int, applyCoverageRule: Boolean, yemeniShin: Boolean): List<String> {
        val key = suggestionIdentityKey(typed, Lang.AR)
        if (key.isEmpty() || max <= 0) return emptyList()
        // حد البحث عند كل حرف: عشرون صفاً من دالة السابقة وعشرون من
        // الكلمات الأصلية المبدوءة بنفس الحروف، فلا يُفحص المعجم كله
        // ولا تتزاحم الاقتراحات؛ والعرض سبعة فقط. إن لم توجد مطابقة
        // في العشرين يُقترح الموجود ولو أقل من سبعة.
        val rowCap = ROWS_PER_LEAD
        // The determined function: the longest lead the typed text starts with.
        val lead = LEADS.firstOrNull { it.isNotEmpty() && key.startsWith(it) }
        val candidateRows = LinkedHashMap<Int, Row>()
        // ميزانية المصدر الحالي: عشرون صفاً، فلا تملأ دالة السابقة
        // مكان الكلمات الأصلية ولا العكس.
        var sourceBudgetEnd = MAX_CANDIDATE_ROWS
        fun addRow(row: Row) {
            if (candidateRows.size < minOf(MAX_CANDIDATE_ROWS, sourceBudgetEnd)) {
                candidateRows.putIfAbsent(row.order, row)
            }
        }
        fun addRowsFor(text: String) {
            for (row in rowsWithPrefix(text, rowCap)) addRow(row)
            // جمع التكسير والمؤنث وون التي لا تبدأ بالأصل: أشكال،
            // أرصفة، بيضاء، محامون. عشرون صفاً منها فقط عند كل حرف.
            var derivedAdded = 0
            for (row in derivedIndex[text.take(minOf(3, text.length))].orEmpty()) {
                if (derivedAdded >= rowCap) break
                if (derivedFormsByRow[row.order].orEmpty().any { it.startsWith(text) }) {
                    addRow(row)
                    derivedAdded++
                }
            }
            for (len in 1..minOf(text.length, MAX_WORD_LENGTH)) {
                val prefix = text.take(len)
                byIdentity[prefix]?.forEach { addRow(it) }
                // كتب داخل صيغة الجمع: السيارا من سيارة، فالألف المكتوبة
                // مكان ة الأصل، فيُكتشف صف سيارة بصيغته بالتاء أيضاً.
                if (prefix.endsWith("ا")) {
                    byIdentity[prefix.dropLast(1) + "ة"]?.forEach { addRow(it) }
                }
                // كتب داخل صيغة ة+ضمير: مهمت من مهمة، فالتاء المكتوبة
                // مكان ة الأصل، فيُكتشف صف مهمة بصيغته بالتاء أيضاً.
                if (prefix.endsWith("ت")) {
                    byIdentity[prefix.dropLast(1) + "ة"]?.forEach { addRow(it) }
                }
            }
            // الأصل نفسه قد يبدأ بما كُتب مع ألف مكان تائه: سيارا/سيارة.
            if (text.endsWith("ا")) {
                for (row in rowsWithPrefix(text.dropLast(1) + "ة", rowCap)) addRow(row)
            }
        }
        sourceBudgetEnd = candidateRows.size + ROWS_PER_LEAD
        if (lead != null) {
            val rem = key.drop(lead.length)
            if (rem.isEmpty()) {
                // Bare function prefix (ال وحدها مثلاً): the function's own pool.
                val pool = if (lead in AL_LEADS) alRows else rows
                for (row in pool.take(rowCap)) addRow(row)
            } else {
                if (lead in AL_LEADS) {
                    // دالة ال تبحث أسماء ال نفسها: الم تصل إلى الماء
                    // والمدرسة من فهرس صيغة ال، لا إلى أول عشرين أصلٍ
                    // مبدوءٍ بالميم أبجدياً (مؤامرة ومؤتمر…). وال/بال/
                    // وبال/لل/ولل ترجع إلى صيغة ال نفسها (المسلم للمسلم).
                    // عشرون صفاً فقط، وبقية الميزانية لبحث الأصل أدناه
                    // لصيغ الجمع والمؤنث (السيارات، الأشكال، المعلمون).
                    for (row in alPrefixIndex["ال$rem"].orEmpty().take(rowCap)) addRow(row)
                }
                addRowsFor(rem)
            }
        }
        // Original words starting with the typed letters are never blocked by
        // the function search (ألماس with ال, لحن/لحم/لبن/ليمون with ل).
        sourceBudgetEnd = candidateRows.size + ROWS_PER_LEAD
        addRowsFor(key)
        if (candidateRows.isEmpty()) return emptyList()
        data class Hit(val form: String, val tier: Int, val length: Int, val order: Int)
        val hits = ArrayList<Hit>()
        val seen = hashSetOf<String>()
        for (row in candidateRows.values) {
            for (expanded in expandedForms(row, yemeniShin)) {
                val identity = expanded.identity
                if (!identity.startsWith(key) || !seen.add(identity)) continue
                if (applyCoverageRule && !ArabicPrefixCoveragePolicy.covers(typed, expanded.form)) continue
                hits += Hit(expanded.form, expanded.tier, identity.length, row.order)
            }
        }
        return hits
            .sortedWith(compareBy<Hit>({ it.tier }, { it.length }, { it.order }))
            .take(max)
            .map(Hit::form)
    }

    /** صيغة مولّدة بهويتها المحسوبة مرة واحدة، فلا تعاد عند كل حرف. */
    internal class ExpandedForm(val form: String, val tier: Int, val identity: String)

    // صيغ كل صف تولّد مرة واحدة ثم تحفظ: البحث عند كل حرف كان يعيد
    // توليد نحو مئة صيغة لكل صف من أربعين صفاً مرشحاً ويعيد حساب
    // هوية كل صيغة وفحص جنسية خلاياها. الصيغ لا تتغير إلا بتشغيل
    // ضمير الشين اليمني أو إطفائه، فالمفتاح معه.
    private val expandedCache =
        java.util.concurrent.ConcurrentHashMap<Int, Pair<Boolean, List<ExpandedForm>>>()

    internal fun expandedForms(
        row: Row,
        yemeniShin: Boolean = "yemen" in SuggestionEngine.arabicEnabledDialects,
    ): List<ExpandedForm> {
        expandedCache[row.order]?.takeIf { it.first == yemeniShin }?.let { return it.second }
        val forms = expand(row, yemeniShin).map { (form, tier) ->
            ExpandedForm(form, tier, suggestionIdentityKey(form, Lang.AR))
        }
        expandedCache[row.order] = yemeniShin to forms
        return forms
    }

    /** كل صيغ الصف مع مرتبتها: 0 للأصل وما يلتصق به مباشرة، 1 لبقية المشتقات. */
    internal fun expand(
        row: Row,
        yemeniShin: Boolean = "yemen" in SuggestionEngine.arabicEnabledDialects,
    ): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        val c = row.cells
        fun cell(index: Int): String? = c.getOrNull(index)?.takeIf { it != "-" && it.isNotEmpty() }

        // الجنسية والمعروفة فقط تخرج من توليد الضمائر مفرداً وجمعاً،
        // ولا حتى ياء ونون مع ضمير: لا يمنيينك ولا مسلمك ولا مجرمونك.
        // المشتبهة تترك كما هي، فلا توسّع الحذف إليها.
        val noPronouns = row.identity in nationalityForms ||
            row.identity in KNOWN_NO_PRONOUN ||
            c.any { suggestionIdentityKey(it, Lang.AR) in nationalityForms }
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
        cell(1)?.let { out += it to 0 }            // و + الكلمة
        if (!noPronouns) cell(2)?.let { cell2 -> pronouns(cell2, yemeniShin).forEach { out += it to 1 } } // و + ضمير
        fun withWaw(form: String, tier: Int) {
            out += form to tier
            out += "و$form" to tier
        }
        // ب + الكلمة، وإن غابت الخلية للجنسية والمعروفة تولّد من الأصل:
        // بسعودي وبيمني تقال، وإنما الممنوع الضمير وحده.
        (cell(3) ?: if (noPronouns) "ب${row.word}" else null)?.let { withWaw(it, 0) }
        if (!noPronouns) cell(4)?.let { x -> pronouns(x, yemeniShin).forEach { withWaw(it, 1) } }   // ب + ضمير
        if (!noPronouns) cell(5)?.let { x -> pronouns(x, yemeniShin).forEach { withWaw(it, 1) } }   // ضمير
        cell(6)?.let { withWaw(it, 1) }           // ـون
        cell(7)?.let { withWaw(it, 1) }           // ب + ين
        cell(8)?.let { withWaw(it, 1) }           // بال + ين
        cell(9)?.let { withWaw(it, 1) }           // جمع مؤنث
        if (!noPronouns) cell(10)?.let { x -> pronouns(x, yemeniShin).forEach { withWaw(it, 1) } }  // جمع مؤنث + ضمير
        if (!noPronouns) cell(11)?.let { x -> pronouns(x, yemeniShin).forEach { withWaw(it, 1) } }  // مقصور ألف
        if (!noPronouns) cell(12)?.let { x -> pronouns(x, yemeniShin).forEach { withWaw(it, 1) } }  // مقصور ياء
        cell(13)?.let { withWaw(it, 1) }          // تأنيث بالتاء
        cell(14)?.let { withWaw(it, 0) }          // ل + الكلمة
        if (!noPronouns) cell(15)?.let { x -> pronouns(x, yemeniShin).forEach { withWaw(it, 1) } }  // ل + ضمير
        cell(16)?.let { withWaw(it, 1) }          // ل + ين
        cell(17)?.let { withWaw(it, 1) }          // ل + جمع مؤنث
        if (!noPronouns) cell(18)?.let { x -> pronouns(x, yemeniShin).forEach { withWaw(it, 1) } }  // ل + جمع مؤنث + ضمير
        cell(19)?.let { withWaw(it, 1) }          // تنوين
        // صيغ بنيوية مستعملة تولّد من الخلايا نفسها:
        // ال+جمع وب+جمع وبال+جمع ولل+جمع (السيارات، بسيارات،
        // بالسيارات، للسيارات)، وال+ون وال+ين ولل+ين وين مجردة
        // (المعلمون، المعلمين، للمعلمين، معلمين)، وين+ضمير بلا حذف
        // النون كما في اللهجة الحالية (متابعينك)، لا معلموهم ولا
        // معلميهم فحذف النون فصحى غير موجودة في كلامنا، وال+ة وب+ة
        // ول+ة وة+ضمير
        // (المديرة، بمديرة، لمديرة، مديرته).
        cell(9)?.let { plural ->
            if (!plural.startsWith("ال")) {
                out += "ال$plural" to 0
                withWaw("ب$plural", 1)
                withWaw("بال$plural", 1)
                withWaw(if (plural.startsWith("ل")) "لل" + plural.drop(1) else "لل$plural", 1)
            }
        }
        (cell(6) ?: if (noPronouns && row.word != "مطب") "${row.word}ون" else null)
            ?.let { wawNun ->
                if (!wawNun.startsWith("ال")) out += "ال$wawNun" to 0
                if (cell(6) == null) withWaw(wawNun, 1)
                // لا واو+ضمير بحذف النون: لا مستسلموك ولا متابعوك.
            }
        // ين مجردة من ب+ين، وإن غابت الخلية اشتقت من ون: يمنيون/يمنيين
        // بلا ضمير، فالجمع نفسه يقال وإنما الممنوع إلحاق الضمير به.
        (cell(7) ?: cell(6)?.takeIf { it.endsWith("ون") }
            ?.let { "ب" + it.dropLast(2) + "ين" }
            // جنسية أو معروفة بلا خلية جمع: يمني/يمنيين وسعودي/سعوديين
            // ومسلم/مسلمين باشتقاق ين من الأصل، بلا ضمير أبداً. مطب
            // جمعها مطبات فلا مطبين.
            ?: if (noPronouns && row.word != "مطب") "ب${row.word}ين" else null)?.let { baYen ->
            val yen = baYen.removePrefix("ب")
            if (yen != baYen) {
                out += "ال$yen" to 0
                withWaw(yen, 1)
                withWaw(if (yen.startsWith("ل")) "لل" + yen.drop(1) else "لل$yen", 1)
                // الجمع الذي يقبل الضمير تضاف الكاف ونحوها بشكل طبيعي
                // دون حذف النون: متابعينك، لا متابعيك ولا متابعوك.
                // ولا يقبل ين+ضمير إلا جمع ثبت شيوعه بالضمير في
                // الاستعمال (YEN_PRONOUN_PLURALS)؛ فغياب الشيوع يحذف
                // الضمير: لا مسلمينك ولا مهندسينك ولا يمنيينك.
                if (!noPronouns && row.identity in YEN_PRONOUN_PLURALS)
                    pronounsFor(yemeniShin).forEach { withWaw(yen + it, 1) }
            }
        }
        cell(13)?.let { feminine ->
            if (!feminine.startsWith("ال")) out += "ال$feminine" to 0
            if (cell(3) != null) withWaw("ب$feminine", 1)
            if (cell(14) != null) withWaw("ل$feminine", 1)
            // ة+ضمير (مديرته) فقط إن قبلت الكلمة الضمير أصلاً (خلية
            // الضمير)؛ وإلا خرجت صيغ غير مستعملة مثل سعيدته وسعوديته.
            // والمؤنث الذي يقبل الضمير وحده (مهمة/مهمته) له صفه المستقل.
            if (!noPronouns && feminine.endsWith("ة") && cell(5) != null) {
                val stem = feminine.dropLast(1) + "ت"
                pronounsFor(yemeniShin).forEach { withWaw(stem + it, 1) }
            }
        }
        return out
    }

    /** الخلية تحمل مثال الهاء (ملفه)؛ تُستبدل الهاء بكل الضمائر المتصلة. */
    private fun pronouns(example: String, yemeniShin: Boolean): List<String> {
        if (!example.endsWith("ه")) return listOf(example)
        val stem = example.dropLast(1)
        return pronounsFor(yemeniShin).mapNotNull { suffix ->
            if (suffix == "ي" && stem.endsWith("ي")) null else stem + suffix
        }
    }

    companion object {
        // عشرون صفاً من كل مصدر عند كل حرف (دالة السابقة، والأصلية).
        private const val ROWS_PER_LEAD =
            SuggestionSearchPolicy.MAX_CANDIDATES_PER_KEYSTROKE
        private const val MAX_CANDIDATE_ROWS = ROWS_PER_LEAD * 2
        private const val MAX_WORD_LENGTH = 12
        // الشين ضمير متصل للمخاطب المؤنث المفرد في اليمنية، ليس ضمير ملكية:
        // يكتب مع الاسم مضافاً إليه: قلبش وروحش وكرمش.
        // لا يظهر إلا بتفعيل اللهجة اليمنية.
        private fun pronounsFor(yemeniShin: Boolean): List<String> =
            if (yemeniShin)
                listOf("ه", "ها", "هم", "هما", "هن", "ك", "ش", "كم", "كن", "كما", "نا", "ي")
            else listOf("ه", "ها", "هم", "هما", "هن", "ك", "كم", "كن", "كما", "نا", "ي")

        // السوابق المحتملة قبل الأصل، من الأطول إلى الأقصر.
        private val LEADS = listOf("وبال", "ولل", "وال", "بال", "وب", "ول", "لل", "ال", "و", "ب", "ل")
        // سوابق دالة الألف واللام: لا تقبل إلا الكلمة مباشرة (المصدر/الاسم).
        private val AL_LEADS = setOf("وبال", "ولل", "وال", "بال", "لل", "ال")

        // معروفة فقط لا تقبل ضميراً في الاستعمال، والمشتبهة تترك:
        // مسلم ومجرم ومستسلم ومستخدم ونجار ومطب، مفرداً وجمعاً.
        private val KNOWN_NO_PRONOUN = setOf(
            "مسلم", "مسلمة", "مجرم", "مجرمة", "مستسلم", "مستسلمة",
            "مستخدم", "مستخدمة", "نجار", "مطب",
        ).mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.AR) }

        // تصنيف جموع المذكر السالمة من جهة ين+ضمير (مراجعة الشيوع
        // 2026-12-22): فُحصت 489 كلمة لها جمع ون، فلم يثبت شيوع
        // ين+ضمير إلا لهذه: 25 مقبولة بشيوع كبير في سياقات الويب
        // أو بقول المستخدم (متابعينك، مشاهدينك، معلمينهم، موظفينك،
        // مديرينك، مشتركينك، سائقينك، فنيينك، مسوقينك، مستأجرينك)،
        // و5 مشتبهة بشيوع متوسط/متعارض تُترك كما هي بانتظار قرار
        // المستخدم (طالب، مقدم، مشتري، مورد، مؤيد). الباقي 459
        // لا ين+ضمير له لغياب الشيوع أو لأنه جنسية أو معروف بلا
        // ضمير. كلمة جديدة بجمع ون لا تدخل هنا إلا إذا ثبت شيوع
        // صيغتها ين+ضمير مكتوبة بكثرة في الاستعمال؛ والشك وحده
        // لا يكفي، فالأصل المنع. ضمير المفرد منفصل لا يمسه هذا.
        private val YEN_PRONOUN_PLURALS = setOf(
            // يقبل مستخدماً بشيوع كبير:
            "معلم", "مدير", "موظف", "عامل", "مسؤول", "لاعب", "مشارك",
            "متابع", "مشاهد", "زائر", "مدرس", "مدرب", "مشجع", "والد",
            "مشرف", "مساعد", "مراسل", "ممثل", "منافس", "مشترك",
            "مستمع", "سائق", "فني", "مسوق", "مستأجر",
            // المشتبه فيه (طالب، مقدم، مشتري، مورد، مؤيد) قرر المستخدم
            // أنه لا يحتاج ضمائر، فلا يدخل هنا.
        ).mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.AR) }

        @Volatile internal var current: ArabicFunctionLexicon? = null

        internal fun parseNationalityForms(lines: Sequence<String>): Set<String> {
            val forms = hashSetOf<String>()
            lines.forEach { line ->
                if (line.isBlank() || line.startsWith("#")) return@forEach
                val cols = line.split('\t')
                if (cols[0].trim() == "الدولة") return@forEach
                // الدولة والمذكر والمؤنث وون وين، لا العلم.
                for (index in listOf(0, 2, 3, 4, 5)) {
                    cols.getOrNull(index)?.trim()?.takeIf { it.isNotEmpty() }
                        ?.let { forms += suggestionIdentityKey(it, Lang.AR) }
                }
            }
            return forms
        }

        internal fun parse(
            lines: Sequence<String>,
            nationalityLines: Sequence<String>? = null,
        ): ArabicFunctionLexicon {
            val rows = ArrayList<Row>()
            lines.forEach { line ->
                if (line.isBlank()) return@forEach
                val cols = line.split('\t')
                val word = cols[0].trim()
                if (word.isEmpty()) return@forEach
                rows += Row(word, suggestionIdentityKey(word, Lang.AR), rows.size, cols.drop(1))
            }
            return ArabicFunctionLexicon(
                rows,
                nationalityLines?.let { parseNationalityForms(it) }.orEmpty(),
            )
        }

        internal fun install(context: Context): ArabicFunctionLexicon? {
            current?.let { return it }
            EmojiKeywordSuggestions.install(context)
            return runCatching {
                val nationalities = runCatching {
                    context.assets.open("nationalities.tsv").bufferedReader()
                        .useLines { parseNationalityForms(it) }
                }.getOrDefault(emptySet())
                context.assets.open("arabic_function_words.tsv").bufferedReader().useLines { lines ->
                    ArabicFunctionLexicon(
                        parse(lines).rows,
                        nationalities,
                    )
                }
            }.getOrNull()?.also { current = it }
        }
    }
}
