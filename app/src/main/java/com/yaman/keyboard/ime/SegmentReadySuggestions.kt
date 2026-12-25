package com.yaman.keyboard.ime

import java.util.concurrent.Executors

/**
 * الاقتراحات الجاهزة بالمقاطع، للعربية والإنجليزية معاً.
 *
 * دالة الفرز بالمقاطع: كل حرف يكتبه المستخدم يضيف مقطعاً جديداً،
 * فتتغير الكلمات المطابقة وتتغير سبعتها المفضلة. م -> مس -> مسل ->
 * مسلم: لكل مقطع قائمتاه المفضلتان محسوبة سلفاً في الخلفية مرة
 * واحدة عند تحميل المعجم، فعند ضغط الحرف لا بحث ولا توليد ولا فرز
 * على مسار الكتابة، بل جلب مباشر من خريطة المقاطع ثم دمج قصير
 * (المتعلم والسياق أولاً، ثم المفضلتان بالتناوب، والإيموجي بربطه
 * المباشر). ومع تعلّم كلماته وسياقه تصبح الجاهزة خاصة به هو:
 * متعلمه يأخذ المقاعد الأولى من السبعة ويزيح المفضلة العامة،
 * وتحديث التعلم في الخلفية لا أثناء ضغط الحرف.
 *
 * المقطع حتى أربعة أحرف له قائمتان عميقتان (٣٢ من كل مصدر: أسماء
 * وأفعال في العربية، قاموس ومورفولوجيا في الإنجليزية) لا سبعة فقط،
 * حتى يبقى ملء السبعة صحيحاً بعد مقاعد المتعلم والمحذوفات والسياق،
 * وحتى تُصفّى القائمة نفسها لما زاد على أربعة أحرف (مسلمات من
 * مقطع مسلم) بلا بحث جديد. القوائم تُحسب بنفس دوال البحث الحالية
 * وبنفس قواعدها وترتيبها، فالجاهز هو نتيجة البحث نفسها مقدّمة
 * سلفاً، لا قواعد أخرى.
 *
 * إعادة البناء عند تغير اللهجات أو قاعدة الربع في الخلفية؛ وحتى
 * يكتمل البناء الأول أو إعادة البناء يبقى مسار البحث الحالي احتياطاً
 * حتى لا تفرغ الاقتراحات، فإذا اكتمل الجاهز لم يُبحث على مسار
 * الكتابة أبداً في الحالة المستقرة.
 */
internal object SegmentReadySuggestions {

    /** طول المقطع الجاهز: كل حرف حتى الرابع مقطع له مفضلته. */
    internal const val MAX_SEGMENT_LENGTH = 4

    /** عمق قائمة كل مصدر في المقطع، فوق السبعة المعروضة. */
    internal const val POOL_DEPTH = 32

    private val AL_OPERATOR_PREFIXES = listOf("وبال", "ولل", "وال", "بال", "لل", "ال")

    /** قائمتا مقطع واحد: الأولى أسماء/قاموس، والثانية أفعال/مورفولوجيا. */
    internal class ReadyPool(
        val first: List<String>,
        val second: List<String>,
    )

    internal class SegmentIndex(
        val key: String,
        val segments: Map<String, ReadyPool>,
    ) {
        /** جلب مباشر: مقطع ما كُتب حتى أربعة أحرف، بلا بحث. */
        fun poolFor(typedSegmentKey: String): ReadyPool? =
            segments[typedSegmentKey.take(MAX_SEGMENT_LENGTH)]

        val poolEntryCount: Int
            get() = segments.values.sumOf { it.first.size + it.second.size }
    }

    @Volatile private var arabicIndex: SegmentIndex? = null
    @Volatile private var englishIndex: SegmentIndex? = null

    private val buildExecutor = Executors.newSingleThreadExecutor { runnable ->
        // بناء خلفية بأولوية منخفضة: لا ينافس خيط الكتابة على
        // المعالج أثناء أول كتابة أو إعادة بناء عند تغير اللهجات.
        Thread(runnable, "segment-ready-suggestions").apply {
            isDaemon = true
            priority = (Thread.NORM_PRIORITY - 3).coerceAtLeast(Thread.MIN_PRIORITY)
        }
    }
    private val buildingKeys = HashSet<String>()

    /**
     * مفتاح المقطع العربي: تُنزع العلامات والتطويل وتُطوى الألف
     * المقصورة إلى ياء كما في هوية الاقتراحات، وتبقى الهمزة كما هي
     * لأن أكتب غير اكتب في الأفعال.
     */
    internal fun arabicSegmentKey(text: String): String {
        val out = StringBuilder(text.length)
        for (char in text.trim()) {
            when {
                char == 'ـ' -> Unit
                char == 'ى' -> out.append('ي')
                isSegmentCombiningMark(char) -> Unit
                else -> out.append(char)
            }
        }
        return out.toString()
    }

    private fun isSegmentCombiningMark(char: Char): Boolean {
        if (char.code < 0x0300) return false
        val type = Character.getType(char.code)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt()
    }

    /** مقاطع كلمة واحدة: حرف، حرفان، ثلاثة، أربعة. */
    internal fun segmentsOf(segmentKey: String): List<String> =
        (1..minOf(MAX_SEGMENT_LENGTH, segmentKey.length)).map { segmentKey.take(it) }

    // مفتاحا المقطع مخزنان بهوية مدخلاتهما: بناؤهما (فرز اللهجات
    // ودمجها نصاً) عند كل حرف تخصيص بلا تغير ما دامت الإعدادات
    // والمعجم نفسيهما. سباق benign: إعادة حساب المفتاح نفسه فقط.
    @Volatile private var cachedArabicKey:
        Pair<Triple<ArabicFunctionLexicon, Set<String>, Boolean>, String>? = null
    @Volatile private var cachedEnglishKey:
        Pair<Pair<List<String>, Boolean>, String>? = null

    private fun arabicKey(
        lexicon: ArabicFunctionLexicon,
        dialects: Set<String>,
        coverageRule: Boolean,
    ): String {
        val cached = cachedArabicKey
        if (cached != null && cached.first.first === lexicon &&
            cached.first.second === dialects && cached.first.third == coverageRule
        ) return cached.second
        val key = "ar|" + System.identityHashCode(lexicon) + "|" +
            dialects.sorted().joinToString(",") + "|" + coverageRule
        cachedArabicKey = Triple(lexicon, dialects, coverageRule) to key
        return key
    }

    private fun englishKey(words: List<String>, coverageRule: Boolean): String {
        val cached = cachedEnglishKey
        if (cached != null && cached.first.first === words &&
            cached.first.second == coverageRule
        ) return cached.second
        val key = "en|" + System.identityHashCode(words) + "|" + words.size + "|" + coverageRule
        cachedEnglishKey = (words to coverageRule) to key
        return key
    }

    /**
     * خفض أولوية خيط البناء الحالي أثناء بناء المقاطع ثم إعادتها،
     * مع تنازل دوري للخيط الرئيسي: البناء أكثر من عشرة آلاف مقطع
     * عربي، ولا يحق له مزاحمة أول حروف يكتبها المستخدم.
     */
    internal fun <T> withBuildPriority(block: () -> T): T {
        val thread = Thread.currentThread()
        val previous = thread.priority
        thread.priority = (Thread.NORM_PRIORITY - 3).coerceAtLeast(Thread.MIN_PRIORITY)
        return try {
            block()
        } finally {
            thread.priority = previous
        }
    }

    /** تنازل قصير كل بضع مئات مقطع أثناء البناء لصالح الكتابة. */
    internal fun yieldDuringBuild(index: Int) {
        if (index % 256 == 255) Thread.yield()
    }

    /**
     * جاهز العربية إن كان مبنياً للهجات وقاعدة الربع الحاليتين،
     * وإلا يُجدول بناؤه في الخلفية ويُرجع null فيبقى البحث الحالي
     * احتياطاً حتى يكتمل، ثم لا بحث على مسار الكتابة.
     */
    internal fun arabicPool(
        lexicon: ArabicFunctionLexicon,
        typedPrefix: String,
        dialects: Set<String>,
        coverageRule: Boolean,
    ): ReadyPool? {
        val key = arabicKey(lexicon, dialects, coverageRule)
        val index = arabicIndex
        if (index == null || index.key != key) {
            scheduleBuild(key) { buildArabic(lexicon, dialects, coverageRule) }
            return null
        }
        return index.poolFor(arabicSegmentKey(typedPrefix)) ?: EMPTY_POOL
    }

    /** جاهز الإنجليزية بالمثل: مقطع حتى أربعة أحرف، جلب مباشر. */
    internal fun englishPool(
        words: List<String>,
        typedPrefixKey: String,
        coverageRule: Boolean,
        build: () -> SegmentIndex,
    ): ReadyPool? {
        val key = englishKey(words, coverageRule)
        val index = englishIndex
        if (index == null || index.key != key) {
            scheduleBuild(key) {
                val built = build()
                englishIndex = SegmentIndex(key, built.segments)
            }
            return null
        }
        return index.poolFor(typedPrefixKey) ?: EMPTY_POOL
    }

    /** بناء متزامن عند تحميل المحرك في الخلفية، فلا يدفع أول حرف كلفته. */
    internal fun buildArabicNow(
        lexicon: ArabicFunctionLexicon,
        dialects: Set<String>,
        coverageRule: Boolean,
    ) {
        val key = arabicKey(lexicon, dialects, coverageRule)
        if (arabicIndex?.key == key) return
        withBuildPriority { buildArabic(lexicon, dialects, coverageRule) }
    }

    internal fun buildEnglishNow(
        words: List<String>,
        coverageRule: Boolean,
        build: () -> SegmentIndex,
    ) {
        val key = englishKey(words, coverageRule)
        if (englishIndex?.key == key) return
        val built = withBuildPriority { build() }
        englishIndex = SegmentIndex(key, built.segments)
    }

    /** للاختبارات: الفهرسان الحاليان وحجمهما. */
    internal fun arabicIndexForTests(): SegmentIndex? = arabicIndex
    internal fun englishIndexForTests(): SegmentIndex? = englishIndex
    internal fun resetForTests() {
        arabicIndex = null
        englishIndex = null
        cachedArabicKey = null
        cachedEnglishKey = null
        synchronized(buildingKeys) { buildingKeys.clear() }
    }

    private val EMPTY_POOL = ReadyPool(emptyList(), emptyList())

    private fun scheduleBuild(key: String, build: () -> Unit) {
        synchronized(buildingKeys) {
            if (!buildingKeys.add(key)) return
        }
        buildExecutor.execute {
            try {
                build()
            } finally {
                synchronized(buildingKeys) { buildingKeys.remove(key) }
            }
        }
    }

    /**
     * بناء مقاطع العربية: مقاطع كل صيغ الأسماء الموسّعة وصيغ
     * الأفعال الأساسية حتى أربعة أحرف، ولكل مقطع قائمتاه بنفس
     * دوال البحث الحالية وعمق ٣٢ من كل مصدر.
     */
    private fun buildArabic(
        lexicon: ArabicFunctionLexicon,
        dialects: Set<String>,
        coverageRule: Boolean,
    ) {
        val key = arabicKey(lexicon, dialects, coverageRule)
        val yemeniShin = "yemen" in dialects
        val segments = HashSet<String>()
        for (form in lexicon.expandedFormTexts(yemeniShin)) {
            segments += segmentsOf(arabicSegmentKey(form))
        }
        for (form in VerbSuggestions.segmentFormTexts(dialects)) {
            segments += segmentsOf(arabicSegmentKey(form))
        }
        // السوابق وحدها مقاطع أيضاً: ال، وال، بال، وبال، لل، ولل، و، ب، ل.
        segments += listOf("ال", "وال", "بال", "وبال", "لل", "ولل", "و", "ب", "ل")
        val built = HashMap<String, ReadyPool>(segments.size * 2)
        var segmentIndex = 0
        for (segment in segments) {
            yieldDuringBuild(segmentIndex++)
            if (segment.isEmpty()) continue
            val nouns = lexicon.suggest(segment, POOL_DEPTH, coverageRule, yemeniShin)
            val alFunction = AL_OPERATOR_PREFIXES.any { segment.startsWith(it) }
            val verbs = if (alFunction) {
                emptyList()
            } else {
                val variants = linkedSetOf(segment)
                if (segment.startsWith("ا")) {
                    variants += "أ" + segment.drop(1)
                    variants += "إ" + segment.drop(1)
                }
                val collected = LinkedHashSet<String>()
                for (variant in variants) {
                    if (collected.size >= POOL_DEPTH) break
                    collected += VerbSuggestions.suggestVerbCandidates(
                        variant,
                        POOL_DEPTH - collected.size,
                        dialects,
                    ) { form ->
                        !coverageRule ||
                            ArabicPrefixCoveragePolicy.covers(segment, form)
                    }
                }
                collected.toList()
            }
            if (nouns.isNotEmpty() || verbs.isNotEmpty()) {
                built[segment] = ReadyPool(nouns, verbs)
            }
        }
        arabicIndex = SegmentIndex(key, built)
    }
}
