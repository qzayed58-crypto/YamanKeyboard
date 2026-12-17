package com.yaman.keyboard.ime

/**
 * ملاحظات الفرز — classification notes. Read this before adding vocabulary,
 * so every new word lands in its named class and the same rule applies:
 *
 * 1. جمع المذكر السالم (masculine sound plural, ون/ين):
 *    classified singulars live in assets/arabic_plural_salim.txt
 *    (singular, ون form, ين form). Add a new masculine plural there.
 *    Rule: no attached pronoun ever (مؤمنينهم); with ب only ين
 *    (بمؤمنين/بالمؤمنين/وبالمؤمنين); never ووبال.
 *
 * 2. جمع المؤنث السالم العاقل (rational feminine sound plural):
 *    مسلمات/مؤمنات/طالبات. NOT in the pronoun-accepting asset.
 *    Rule: و/ب attach to the base (ومسلمات/بمسلمات); no pronoun ever
 *    (مسلماتهم is an error).
 *
 * 3. جمع المؤنث السالم غير العاقل (non-rational feminine sound plural):
 *    طلبات/حفلات/سيارات, collected in
 *    assets/arabic_feminine_plural_pronoun_bases.txt. Add a new used
 *    non-rational ات plural there. Rule: pronouns bare, with و, or with
 *    direct ب (طلباتهم/وطلباتهم/بطلباتهم/حفلاتي), ت retained, never
 *    with ال/وال/بال/وبال, never طلباتم/طلباهم. No dual is generated.
 *
 * 4. المفرد (singular of every sound plural):
 *    assets/arabic_sound_plural_singulars.txt (مسلمة/مؤمنة/مسلم).
 *    Add the singular of any new plural there. ة becomes ت before a
 *    pronoun (مساعدة -> مساعدته); بالمساعدة keeps ة, no pronoun with ال.
 *
 * 5. الألف المضاعفة (doubled alif): طلباات is a useless duplicate,
 *    deleted from suggestions; طلبات remains. Do not add اا words.
 *
 * 6. ترتيب الاقتراحات (ranking): context first always, then famous
 *    bare words, then suffix/pronoun forms fill the remaining seven.
 */

/** A source-backed bare noun base; the word itself is stored once in the shared Arabic pool. */
internal data class ArabicNounPronounBase(
    val word: String,
    val gender: String,
    val number: String,
    val acceptsDefiniteArticle: Boolean,
)

/** Prefix indexes contain base references only, never prebuilt operator or pronoun forms. */
internal data class ArabicNounFormIndex(
    val bases: List<ArabicNounPronounBase>,
    val baseIdentities: Set<String>,
    val attachedStemIdentities: Set<String>,
    val baBaseIdentities: Set<String>,
    val baAttachedStemIdentities: Set<String>,
    val baseWordsByPrefix: Map<String, List<ArabicNounPronounBase>>,
    val stemsByPrefix: Map<String, List<ArabicNounPronounBase>>,
)

/** Arabic noun forms are composed at request time; no derived form is added to the pool. */
internal object ArabicNounFormPolicy {
    val pronounSuffixes: List<String> =
        listOf("هم", "نا", "ي", "ها", "ه", "هما", "كم", "ك", "كن", "كما", "هن")

    private val allowedNumbers = setOf("مفرد", "جمع", "غير محسوم")

    // Longest first, so وبال wins over و/ب when the operator is stripped.
    // ووبال/ووب appear only so the erroneous two-و forms are blocked;
    // there are never two و before ب.
    private val masculineSoundPluralOperators =
        listOf("ووبال", "وبال", "بال", "وال", "ال", "ووب", "وب", "و", "ب", "")
    private val genitiveBaOperators =
        listOf("ووبال", "وبال", "بال", "ووب", "وب", "ب")

    /**
     * Universal masculine sound-plural guard, for every classified ون/ين form:
     * an attached pronoun never follows the retained ون/ين (مؤمنينهم,
     * بمؤمنينهم, بالمؤمنينهم, وبالمؤمنينهم are never suggested), and ب —
     * directly or before ال — is genitive, so only ين is suggested
     * (بمؤمنين/بالمؤمنين/وبالمؤمنين, never بمؤمنون/بالمؤمنون/وبالمؤمنون,
     * and never ووبالمؤمنين: two و before ب is impossible).
     * [identity] and [pluralFormIdentities] are suggestionIdentityKey values.
     */
    fun isForbiddenMasculineSoundPluralForm(
        identity: String,
        pluralFormIdentities: Set<String>,
    ): Boolean {
        if (pluralFormIdentities.isEmpty()) return false
        // A lexical plural that merely begins with ب (بحارون) is not ب+plural.
        for (operator in listOf("وال", "ال", "و", "")) {
            if (operator.isNotEmpty() && !identity.startsWith(operator)) continue
            if (identity.drop(operator.length) in pluralFormIdentities) return false
        }
        for (operator in genitiveBaOperators) {
            if (!identity.startsWith(operator)) continue
            val remainder = identity.drop(operator.length)
            if (remainder.endsWith("ون") && remainder in pluralFormIdentities) return true
        }
        for (operator in masculineSoundPluralOperators) {
            if (operator.isNotEmpty() && !identity.startsWith(operator)) continue
            val remainder = identity.drop(operator.length)
            for (suffix in pronounSuffixes) {
                if (remainder.endsWith(suffix) &&
                    remainder.dropLast(suffix.length) in pluralFormIdentities
                ) return true
            }
        }
        return false
    }

    /**
     * Feminine sound plural (ات) guard. The ت is retained with every attached
     * pronoun (طلباتهم/طلباتنا, never طلباهم/طلبانا or طلباتم). و and ب
     * attach to the base itself, rational or not (ومسلمات/بمسلمات,
     * وطلبات/بطلبات), and direct ب may precede the plural plus pronoun
     * for non-rational plurals (بطلباتهم); no ال operator
     * combines with the plural plus a pronoun (الطلباتهم/بالطلباتهم).
     * Bare and و forms keep the full pronoun: طلباتهم/وطلباتهم.
     */
    fun isForbiddenFeminineSoundPluralForm(
        identity: String,
        pluralFormIdentities: Set<String>,
        expandedAtFormIdentities: Set<String> = emptySet(),
        pronounAcceptingIdentities: Set<String> = emptySet(),
    ): Boolean {
        if (pluralFormIdentities.isEmpty()) return false
        // A lexical ات plural that merely begins with ب (بطاقاتهم) is not
        // ب+plural+pronoun.
        for (operator in listOf("و", "")) {
            if (operator.isNotEmpty() && !identity.startsWith(operator)) continue
            val remainder = identity.drop(operator.length)
            if (remainder in pluralFormIdentities) return false
            for (suffix in pronounSuffixes) {
                if (remainder.endsWith(suffix) &&
                    remainder.dropLast(suffix.length) in pluralFormIdentities
                ) return false
            }
        }
        for (operator in masculineSoundPluralOperators) {
            if (operator.isNotEmpty() && !identity.startsWith(operator)) continue
            val remainder = identity.drop(operator.length)
            for (suffix in pronounSuffixes) {
                if (!remainder.endsWith(suffix)) continue
                val stem = remainder.dropLast(suffix.length)
                if (stem + "ت" in pluralFormIdentities ||
                    stem + "ت" in expandedAtFormIdentities
                ) return true
                // Rational (human) feminine plurals take no pronoun at
                // all: مسلماتهم/مؤمناتهم are errors. Only the collected
                // non-rational set (طلبات، حفلات) accepts pronouns, bare,
                // with و, or with direct ب — never with an ال operator.
                if (stem in pluralFormIdentities &&
                    stem !in pronounAcceptingIdentities
                ) return true
                if (operator in listOf("ال", "وال", "بال", "وبال", "ووبال") &&
                    stem in pluralFormIdentities
                ) return true
            }
            if (remainder.endsWith("م") &&
                (remainder.dropLast(1) in pluralFormIdentities ||
                    remainder.dropLast(1) in expandedAtFormIdentities)
            ) return true
        }
        return false
    }

    /**
     * ال at the start of a word, in any operator form (ال/وال/بال/وبال),
     * never combines with an attached pronoun at its end, for every noun —
     * masculine sound plural or not: الكتابهم/بالكتابهم/والمؤمنينهم are
     * never suggested. Lexical ال-initial words (الوجه، والدته) are exempt
     * through [lexicalIdentities], and the stem must be a known noun stem,
     * so بالتالي/والدته are not misread as operator plus pronoun.
     */
    fun isForbiddenDefiniteArticlePronounForm(
        identity: String,
        knownStemIdentities: Set<String>,
        lexicalIdentities: Set<String>,
    ): Boolean {
        if (identity in lexicalIdentities) return false
        for (operator in listOf("ووبال", "وبال", "بال", "وال", "ال")) {
            if (!identity.startsWith(operator)) continue
            val remainder = identity.drop(operator.length)
            for (suffix in pronounSuffixes) {
                if (!remainder.endsWith(suffix)) continue
                val stem = remainder.dropLast(suffix.length)
                if (stem in knownStemIdentities ||
                    (stem.endsWith("ت") && stem.dropLast(1) + "ة" in knownStemIdentities)
                ) return true
            }
        }
        return false
    }

    fun isFeminineSoundPlural(base: ArabicNounPronounBase): Boolean =
        base.number == "جمع" && base.word.endsWith("ات")

    /** The asset stores source-line indexes plus metadata, so each lexical root exists only once. */
    fun parseSourceIndexLine(line: String, sourceRoots: List<String>): ArabicNounPronounBase? {
        val columns = line.trim().split('\t')
        if (columns.size < 3) return null
        val sourceIndex = columns[0].toIntOrNull()?.minus(1) ?: return null
        val word = sourceRoots.getOrNull(sourceIndex)?.trim().orEmpty()
        val number = columns[2].trim()
        if (word.isBlank() || number == "مثنى" || number !in allowedNumbers) return null
        return ArabicNounPronounBase(
            word = word,
            gender = columns[1].trim().ifBlank { "غير محسوم" },
            number = number,
            acceptsDefiniteArticle = true,
        )
    }

    /** One stored lexical entry: no prefix or suffix forms are returned here. */
    fun generateBareForms(base: ArabicNounPronounBase): List<String> =
        if (isEligibleBase(base)) listOf(base.word) else emptyList()

    /** Compose the 11 suffixes on the bare stem only; أل is never combined with a suffix. */
    fun generatePronounForms(
        base: ArabicNounPronounBase,
        pronounAcceptingIdentities: Set<String> = emptySet(),
    ): List<String> {
        if (!canAttachPronouns(base, pronounAcceptingIdentities)) return emptyList()
        val stem = attachedStem(base)
        return pronounSuffixes.map { suffix -> "$stem$suffix" }
    }

    /** Compose ب directly with an eligible bare base and its attached-pronoun forms. */
    fun generateBaForms(
        base: ArabicNounPronounBase,
        pronounAcceptingIdentities: Set<String> = emptySet(),
    ): List<String> {
        if (!canGenerateBaDirect(base)) return emptyList()
        if (isFeminineSoundPlural(base)) {
            // ب attaches to the base itself, rational or not
            // (بمسلمات/بطلبات); pronoun forms follow only for the
            // collected non-rational set (بطلباتهم).
            return buildList {
                add("ب${base.word}")
                addAll(generatePronounForms(base, pronounAcceptingIdentities).map { "ب$it" })
            }
        }
        return buildList {
            add("ب${base.word}")
            addAll(generatePronounForms(base, pronounAcceptingIdentities).map { "ب$it" })
        }
    }

    /** Source-stored pronouns on definite entries are excluded; valid bare-base forms remain. */
    fun forbiddenDefinitePronounForms(bases: Iterable<ArabicNounPronounBase>): Set<String> =
        bases.asSequence()
            .filter { it.acceptsDefiniteArticle && isEligibleBase(it) }
            .flatMap { base ->
                val stems = listOf(base.word, attachedStem(base)).distinct()
                val prefixes = if (base.word.startsWith("ال")) {
                    listOf("", "و", "ب", "وب")
                } else {
                    listOf("ال", "وال", "بال", "وبال")
                }
                prefixes.asSequence().flatMap { prefix ->
                    stems.asSequence().flatMap { stem ->
                        pronounSuffixes.asSequence().map { suffix -> "$prefix$stem$suffix" }
                    }
                }
            }
            .toSet()

    /** Only lexical bases are added to the shared pool. */
    fun generateSuggestionForms(bases: Iterable<ArabicNounPronounBase>): List<String> =
        bases.filter(::isEligibleBase).map(ArabicNounPronounBase::word).distinct()

    /** Guard lexical bases beginning with بال/وال from the legacy أل parser. */
    fun originalArticleOperatorConfusableKeys(
        bases: Iterable<ArabicNounPronounBase>,
        pronounAcceptingIdentities: Set<String> = emptySet(),
    ): Set<String> =
        bases.asSequence()
            .filter { it.word.startsWith("بال") || it.word.startsWith("وال") }
            .flatMap { base ->
                (listOf(base.word) +
                    generatePronounForms(base, pronounAcceptingIdentities) +
                    generateBaForms(base, pronounAcceptingIdentities)).asSequence()
                    .flatMap { form -> sequenceOf(form, "و$form") }
            }
            .mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.AR) }

    /** Base-only prefix index; attached stems are indexed as references back to their roots. */
    fun buildIndex(
        bases: Iterable<ArabicNounPronounBase>,
        pronounAcceptingIdentities: Set<String> = emptySet(),
    ): ArabicNounFormIndex {
        val eligible = bases.filter(::isEligibleBase).distinctBy { suggestionIdentityKey(it.word, Lang.AR) }
        val basePrefixes = linkedMapOf<String, MutableList<ArabicNounPronounBase>>()
        val stemPrefixes = linkedMapOf<String, MutableList<ArabicNounPronounBase>>()
        eligible.forEach { base ->
            addPrefixes(basePrefixes, suggestionIdentityKey(base.word, Lang.AR), base)
            addPrefixes(stemPrefixes, suggestionIdentityKey(attachedStem(base), Lang.AR), base)
        }
        return ArabicNounFormIndex(
            bases = eligible,
            baseIdentities = eligible.mapTo(hashSetOf()) { suggestionIdentityKey(it.word, Lang.AR) },
            attachedStemIdentities = eligible.mapTo(hashSetOf()) {
                suggestionIdentityKey(attachedStem(it), Lang.AR)
            },
            baBaseIdentities = eligible.filter(::canGenerateBaDirect)
                .mapTo(hashSetOf()) { suggestionIdentityKey(it.word, Lang.AR) },
            baAttachedStemIdentities = eligible
                .filter { canAttachPronouns(it, pronounAcceptingIdentities) }
                .mapTo(hashSetOf()) { suggestionIdentityKey(attachedStem(it), Lang.AR) },
            baseWordsByPrefix = basePrefixes.mapValues { it.value.toList() },
            stemsByPrefix = stemPrefixes.mapValues { it.value.distinctBy { base -> suggestionIdentityKey(base.word, Lang.AR) } },
        )
    }

    /** Bases whose bare or attached stem could complete the typed fragment. */
    fun candidateBases(index: ArabicNounFormIndex, typedFragment: String): List<ArabicNounPronounBase> {
        val fragment = suggestionIdentityKey(typedFragment, Lang.AR)
        if (fragment.isEmpty()) return emptyList()
        val candidates = linkedMapOf<String, ArabicNounPronounBase>()
        index.baseWordsByPrefix[fragment].orEmpty().forEach {
            candidates.putIfAbsent(suggestionIdentityKey(it.word, Lang.AR), it)
        }
        index.stemsByPrefix[fragment].orEmpty().forEach {
            candidates.putIfAbsent(suggestionIdentityKey(it.word, Lang.AR), it)
        }
        for (suffix in pronounSuffixes) {
            if (!fragment.endsWith(suffix) || fragment.length <= suffix.length) continue
            val stemPrefix = fragment.dropLast(suffix.length)
            index.stemsByPrefix[stemPrefix].orEmpty().forEach {
                candidates.putIfAbsent(suggestionIdentityKey(it.word, Lang.AR), it)
            }
            index.baseWordsByPrefix[stemPrefix].orEmpty().forEach {
                candidates.putIfAbsent(suggestionIdentityKey(it.word, Lang.AR), it)
            }
        }
        return candidates.values.toList()
    }

    fun attachedStem(base: ArabicNounPronounBase): String {
        if (base.word.endsWith('ة')) return base.word.dropLast(1) + 'ت'
        if (base.number == "جمع" && (base.word.endsWith("ون") || base.word.endsWith("ين"))) {
            return base.word.dropLast(1)
        }
        return base.word
    }

    fun isEligibleBase(base: ArabicNounPronounBase): Boolean =
        base.word.isNotBlank() && base.number != "مثنى" && base.number in allowedNumbers

    /**
     * Literal أل-initial entries and masculine ون/ين plurals never receive
     * attached pronouns. Feminine ات plurals do only when collected as
     * non-rational (طلباتهم/حفلاتنا); rational مسلمات/مؤمنات never do.
     */
    private fun canAttachPronouns(
        base: ArabicNounPronounBase,
        pronounAcceptingIdentities: Set<String> = emptySet(),
    ): Boolean =
        isEligibleBase(base) && !base.word.startsWith("ال") &&
            (base.number != "جمع" ||
                (isFeminineSoundPlural(base) &&
                    suggestionIdentityKey(base.word, Lang.AR) in pronounAcceptingIdentities))

    private fun canGenerateBaDirect(base: ArabicNounPronounBase): Boolean =
        isEligibleBase(base) && base.acceptsDefiniteArticle && !base.word.startsWith("ال")

    private fun addPrefixes(
        target: MutableMap<String, MutableList<ArabicNounPronounBase>>,
        identity: String,
        base: ArabicNounPronounBase,
    ) {
        for (length in 1..identity.length) {
            target.getOrPut(identity.take(length)) { mutableListOf() }.add(base)
        }
    }
}
