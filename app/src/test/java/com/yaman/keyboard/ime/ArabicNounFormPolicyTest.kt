package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ArabicNounFormPolicyTest {
    @Test
    fun basesReferenceTheFullAlSourceAndExcludeOnlyConfirmedDualEntries() {
        val root = findRepositoryRoot()
        val sourceRoots = File(root, "app/src/main/assets/arabic_al_nouns.txt")
            .readLines(Charsets.UTF_8).map(String::trim).filter(String::isNotEmpty)
        val indexLines = File(root, "app/src/main/assets/arabic_noun_form_base_indices.tsv")
            .readLines(Charsets.UTF_8).filter(String::isNotBlank)
        val bases = indexLines.mapNotNull { ArabicNounFormPolicy.parseSourceIndexLine(it, sourceRoots) }

        assertEquals(10_956, sourceRoots.size)
        assertEquals(10_835, bases.size)
        assertEquals(10_835, indexLines.map { it.substringBefore('\t') }.toSet().size)
        assertEquals(10_835, bases.map { suggestionIdentityKey(it.word, Lang.AR) }.toSet().size)
        assertTrue(bases.all { it.number in setOf("مفرد", "جمع", "غير محسوم") && it.acceptsDefiniteArticle })
        assertFalse(bases.any { it.number == "مثنى" })
        assertTrue(bases.all { it.word in sourceRoots })
        assertTrue(bases.none { it.word.startsWith("ال") })
        assertTrue(bases.any { it.word == "مواقف" && it.number == "جمع" })
        val soundMasculinePluralForms = File(root, "app/src/main/assets/arabic_plural_salim.txt")
            .readLines(Charsets.UTF_8)
            .flatMap { line ->
                val columns = line.split('\t')
                if (columns.size == 3) columns.drop(1) else emptyList()
            }
            .toSet()
        val indexedSoundMasculinePlurals = bases.filter { it.word in soundMasculinePluralForms }
        assertTrue("The noun function index includes known sound masculine plurals", indexedSoundMasculinePlurals.isNotEmpty())
        assertTrue(
            "Known sound masculine plural outputs are indexed as plurals",
            indexedSoundMasculinePlurals.all { it.number == "جمع" },
        )
        assertTrue("سوريين is classified as a masculine plural", bases.any { it.word == "سوريين" && it.gender == "مذكر" && it.number == "جمع" })
        assertTrue("يمنيين is classified as a masculine plural", bases.any { it.word == "يمنيين" && it.gender == "مذكر" && it.number == "جمع" })
        val correctedRoots = mapOf(
            "الهي" to "إلهي", "الماس" to "ألماس", "الحاد" to "إلحاد",
            "التزامات" to "إلتزامات", "التهاب" to "إلتهاب", "التهابات" to "إلتهابات",
            "الأم" to "أم", "التقاء" to "إلتقاء", "التواء" to "إلتواء",
            "الغاز" to "غاز", "التزام" to "إلتزام", "التفاف" to "إلتفاف",
            "التحاق" to "إلتحاق", "التفات" to "إلتفات", "السلكية" to "سلكية",
            "خزآئن" to "خزائن",
        )
        correctedRoots.forEach { (old, corrected) ->
            assertFalse("obsolete source form remains: $old", old in sourceRoots)
            assertTrue("corrected source root is missing: $corrected", corrected in sourceRoots)
            assertTrue("corrected root is missing from the function index: $corrected", bases.any { it.word == corrected })
        }
        assertFalse("the deleted standalone أل entry remains", "ال" in sourceRoots)
        assertFalse("the deleted الزمة entry remains", "الزمة" in sourceRoots)
        assertTrue("ألماس is indexed as a root, not a literal ال-prefixed root", bases.any { it.word == "ألماس" })
        assertTrue("خزائن is indexed as a feminine plural", bases.any { it.word == "خزائن" && it.gender == "مؤنث" && it.number == "جمع" })
        assertTrue("أم is indexed using the corrected spelling", bases.any { it.word == "أم" })
        assertFalse("the normalized duplicate ام is not a second function base", bases.any { it.word == "ام" })
        assertTrue("the corrected spelling remains an indexed noun base", bases.any { it.word == "إلبوم" })
        assertFalse(sourceRoots.any { it in setOf("البوم", "الب", "الزم", "إلزم", "ال", "الزمة", "السلكية") })
        assertTrue(bases.any { it.word == "والدة" })
        assertEquals(
            listOf("هم", "نا", "ي", "ها", "ه", "هما", "كم", "ك", "كن", "كما", "هن"),
            ArabicNounFormPolicy.pronounSuffixes,
        )
        assertFalse(File(root, "app/src/main/assets/arabic_pronoun_noun_bases_b.tsv").exists())
        assertFalse(File(root, "app/src/main/assets/arabic_pronoun_noun_bases_manual.tsv").exists())
    }

    @Test
    fun hamzaInitialAlmasIsABareRootAndCanUseAlBaAndPronounFunctions() {
        val almas = base("ألماس", acceptsAl = true)
        val engine = engineFor(
            almas,
            words = listOf("ألماس", "بألماس", "والماس", "وبالماس", "ألماسه", "بألماسه", "الألماس"),
        )

        assertEquals(listOf("ألماس"), ArabicNounFormPolicy.generateBareForms(almas))
        assertTrue(ArabicNounFormPolicy.generateBaForms(almas).containsAll(listOf("بألماس", "بألماسه")))
        assertTrue(ArabicNounFormPolicy.generatePronounForms(almas).contains("ألماسه"))
        val forbiddenForms = ArabicNounFormPolicy.forbiddenDefinitePronounForms(listOf(almas))
        assertTrue(forbiddenForms.containsAll(listOf("الألماسه", "والألماسه", "بالألماسه", "وبالألماسه")))
        assertFalse("ألماس is not mistaken for a root already beginning with ال", almas.word.startsWith("ال"))
        assertFalse("bare-root pronouns remain allowed", "ألماسه" in forbiddenForms)
        assertEquals(listOf("ألماس"), engine.arabicPoolWordsForTests())
        assertContains(engine, "ألما", "ألماسه")
        assertContains(engine, "بألما", "بألماسه")
        assertContains(engine, "الألما", "الألماس")
        assertContains(engine, "وبالألما", "وبالألماس")
    }

    @Test
    fun correctedIlbumUsesTheExistingArticleFunctionsAndGeneralWaw() {
        val ilbum = base("إلبوم", acceptsAl = true)
        val engine = engineFor(ilbum, words = listOf("إلبوم"))

        assertContains(engine, "الإلب", "الإلبوم")
        assertContains(engine, "بالإلب", "بالإلبوم")
        assertContains(engine, "والإلب", "والإلبوم")
        assertContains(engine, "وبالإلب", "وبالإلبوم")
        assertContains(engine, "بإلب", "بإلبوم")
        assertContains(engine, "وإلب", "وإلبوم")
        assertContains(engine, "إلبوم", "إلبومه")
    }

    @Test
    fun ilzimIsOnlyAnOrdinaryDictionaryWordAndTheGeneralWawWrapsIt() {
        val root = findRepositoryRoot()
        val sourceRoots = File(root, "app/src/main/assets/arabic_al_nouns.txt")
            .readLines(Charsets.UTF_8).map(String::trim)
        val baseRows = File(root, "app/src/main/assets/arabic_noun_form_base_indices.tsv")
            .readLines(Charsets.UTF_8)
        val dictionary = File(root, "app/src/main/assets/suggestion_words_ar.txt")
            .readLines(Charsets.UTF_8)
        val prebuiltPool = File(root, "app/src/main/assets/suggestion_words_ar_pool.txt")
            .readLines(Charsets.UTF_8)
        val corpus = File(root, "app/src/main/assets/suggestion_words_ar_corpus.txt")
            .readLines(Charsets.UTF_8)
        val engine = SuggestionEngine.defaultForTests(arabicWords = listOf("إلزم"), arabicNextWords = emptyMap())

        assertTrue("إلزم" in dictionary)
        assertTrue("إلزم" in prebuiltPool)
        assertFalse("the malformed الب entry is removed from the general pool", "الب" in prebuiltPool)
        assertTrue("إلبوم" in corpus)
        assertTrue("إلبوم is carried into the prebuilt suggestion pool", "إلبوم" in prebuiltPool)
        assertFalse("البوم" in corpus)
        assertFalse(sourceRoots.contains("إلزم"))
        assertFalse(sourceRoots.contains("الزم"))
        assertFalse(baseRows.any { it.contains("إلزم") || it.contains("الزم") })
        assertContains(engine, "إل", "إلزم")
        assertContains(engine, "وإل", "وإلزم")
        assertTrue("the ordinary word is not added to the ب-function", suggestions(engine, "بإل").none { it == "بإلزم" })
        assertTrue("the ordinary word is not added to the أل-function", suggestions(engine, "الإل").none { it == "الإلزم" })
        assertTrue("no noun-pronoun form is generated for this verb", suggestions(engine, "إلزم").none { it == "إلزمه" })
    }

    @Test
    fun rootsAreStoredOnceAndAllFunctionFormsAreComposedOnDemand() {
        val book = base("كتاب", acceptsAl = true)
        val sourceForms = listOf(
            "كتاب", "بكتاب", "وكتاب", "وبكتاب", "الكتاب", "والكتاب", "بالكتاب", "وبالكتاب",
            "كتابي", "كتابهم", "بكتابي", "بكتابهم", "وكتابي", "وكتابهم", "وبكتابي", "وبكتابهم",
            "الكتابهم", "والكتابهم", "بالكتابهم", "وبالكتابهم",
        )
        val engine = engineFor(book, words = sourceForms)
        val stored = engine.arabicPoolWordsForTests()

        assertEquals(listOf("كتاب"), stored)
        assertEquals(1, stored.count { it == "كتاب" })
        assertTrue(ArabicNounFormPolicy.generateSuggestionForms(listOf(book)) == listOf("كتاب"))
        assertEquals(11, ArabicNounFormPolicy.generatePronounForms(book).size)
        assertTrue(ArabicNounFormPolicy.generatePronounForms(book).containsAll(listOf("كتابي", "كتابهم")))
        assertEquals(12, ArabicNounFormPolicy.generateBaForms(book).size)
        assertTrue(ArabicNounFormPolicy.generateBaForms(book).containsAll(listOf("بكتاب", "بكتابي", "بكتابهم")))
        assertFalse(ArabicNounFormPolicy.generateBaForms(book).any { it.startsWith("بال") || it.startsWith("وبال") })

        assertContains(engine, "كتا", "كتابهم")
        assertContains(engine, "بك", "بكتاب")
        assertContains(engine, "وكت", "وكتاب")
        assertContains(engine, "وكتاب", "وكتابهم")
        assertContains(engine, "بكت", "بكتابهم")
        assertContains(engine, "وكت", "وكتابهم")
        assertContains(engine, "كتاب", "كتابهم")
        assertContains(engine, "بكتاب", "بكتابهم")
        assertContains(engine, "وكتاب", "وكتابهم")
        val matchingPronouns = suggestions(engine, "كتابه")
        assertTrue("suffix typing only returns forms matching the typed prefix", matchingPronouns.all { it.startsWith("كتابه") })
        assertTrue("the typed h branch has matching continuations", matchingPronouns.contains("كتابهم"))
        assertFalse(matchingPronouns.contains("كتابنا"))
        assertContains(engine, "الكت", "الكتاب")
        assertContains(engine, "بالكت", "بالكتاب")
        assertContains(engine, "وبالكت", "وبالكتاب")
        assertFalse("direct واو+باء+bare root is forbidden", "وبكتاب" in suggestions(engine, "وبك"))
        assertFalse("direct واو+باء+root+pronoun is forbidden", "وبكتابه" in suggestions(engine, "وبكت"))
        listOf("الكتابهم", "والكتابهم", "بالكتابهم", "وبالكتابهم").forEach { forbidden ->
            assertFalse("$forbidden must not be suggested", forbidden in suggestions(engine, forbidden.removeSuffix("هم")))
        }
    }

    @Test
    fun baPrefixSearchesAllAlBasesByTheRemainderNotOneExample() {
        val root = findRepositoryRoot()
        val sourceRoots = File(root, "app/src/main/assets/arabic_al_nouns.txt")
            .readLines(Charsets.UTF_8).map(String::trim).filter(String::isNotEmpty)
        val bases = File(root, "app/src/main/assets/arabic_noun_form_base_indices.tsv")
            .readLines(Charsets.UTF_8).mapNotNull { ArabicNounFormPolicy.parseSourceIndexLine(it, sourceRoots) }
        val engine = SuggestionEngine.defaultForTests(
            arabicWords = sourceRoots,
            arabicNextWords = emptyMap(),
            arabicAlNouns = bases.mapTo(linkedSetOf()) { it.word },
            arabicNounPronounBases = bases,
        )
        val expected = rankByPrefixCompletionRatio(
            "بك",
            bases.filter { it.word.startsWith("ك") }.map { "ب${it.word}" },
            Lang.AR,
        ).take(7)
        val result = suggestions(engine, "بك")

        assertTrue(bases.count { it.word.startsWith("ك") } > 7)
        assertEquals(expected, result)
        assertTrue(result.all { it.startsWith("بك") })
        assertTrue(result.map { it.removePrefix("ب") }.all { word -> bases.any { it.word == word } })
    }

    @Test
    fun recentBaUseRanksBasesButDecaysOutOfTheSevenAndNeverPinsAtBareBa() {
        val roots = listOf("كتاب", "كلام", "كبير", "كوب", "كلمة", "كأس", "كنز", "كوكب")
            .map { base(it, acceptsAl = true) }
        val engine = engineFor(*roots.toTypedArray(), words = roots.map { it.word })

        val recentBook = suggestions(engine, "بك", learnedRecentWords = listOf("بكتاب"), enabled = true)
        assertEquals("بكتاب", recentBook.first())

        val laterUses = listOf("بكلام", "بكبير", "بكوب", "بكلمة", "بكأس", "بكنز", "بكوكب", "بكتاب")
        val decayed = suggestions(engine, "بك", learnedRecentWords = laterUses, enabled = true)
        assertEquals(7, decayed.size)
        assertFalse("the older Ba root decays out of the first seven", "بكتاب" in decayed)

        val ordinaryBaWords = engineFor(
            base("كتاب", acceptsAl = true),
            words = listOf("باب", "بيت", "بنت", "كتاب"),
        )
        val bareBa = suggestions(ordinaryBaWords, "ب", learnedRecentWords = listOf("بكتاب"), enabled = true)
        assertEquals(listOf("باب", "بيت", "بنت", "بكتاب"), bareBa)

        val fullSlots = engineFor(
            base("كتاب", acceptsAl = true),
            words = listOf("كتاب", "كتابان", "كتابين", "كتابات", "كتابجديد", "كتابقديم", "كتابمفيد", "كتابسهل"),
        )
        val ordinaryFull = suggestions(fullSlots, "كتاب")
        assertEquals(7, ordinaryFull.size)
        assertFalse("pronouns do not displace seven ordinary completions", ordinaryFull.contains("كتابهم"))

        val sevenOrdinaryBaWords = listOf("باب", "بيت", "بنت", "بكر", "بشر", "بدر", "بعض")
        val fullBareBa = engineFor(
            base("كتاب", acceptsAl = true),
            words = sevenOrdinaryBaWords + "كتاب",
        )
        assertEquals(sevenOrdinaryBaWords, suggestions(fullBareBa, "ب", learnedRecentWords = listOf("بكتاب"), enabled = true))
        assertFalse("recent Ba forms never displace ordinary matches", "بكتاب" in suggestions(fullBareBa, "ب", learnedRecentWords = listOf("بكتاب"), enabled = true))
    }

    @Test
    fun dualBasesAreExcludedFromPronounBaAndTheRuntimeIndex() {
        val dual = base("كتابان", number = "مثنى", acceptsAl = true)
        assertFalse(ArabicNounFormPolicy.isEligibleBase(dual))
        assertTrue(ArabicNounFormPolicy.generateBareForms(dual).isEmpty())
        assertTrue(ArabicNounFormPolicy.generatePronounForms(dual).isEmpty())
        assertTrue(ArabicNounFormPolicy.generateBaForms(dual).isEmpty())
        assertTrue(ArabicNounFormPolicy.buildIndex(listOf(dual)).bases.isEmpty())
        assertEquals(null, ArabicNounFormPolicy.parseSourceIndexLine("1\tمذكر\tمثنى", listOf("كتابان")))
        assertEquals(null, ArabicNounFormPolicy.parseSourceIndexLine("2\tمذكر\tمفرد", listOf("كتاب")))
    }

    @Test
    fun pluralBasesNeverReceiveAttachedPronounsWithOrWithoutBa() {
        val syrians = base("سوريين", gender = "مذكر", number = "جمع", acceptsAl = true)
        val yemenis = base("يمنيين", gender = "مذكر", number = "جمع", acceptsAl = true)

        listOf(syrians, yemenis).forEach { plural ->
            assertTrue("${plural.word} receives no attached pronoun", ArabicNounFormPolicy.generatePronounForms(plural).isEmpty())
            assertEquals(listOf("ب${plural.word}"), ArabicNounFormPolicy.generateBaForms(plural))
        }
        val engine = engineFor(
            syrians,
            yemenis,
            words = listOf("سوريين", "يمنيين", "سوريينهم", "يمنيينهم", "بسوريينهم", "بيمنيينهم"),
        )

        assertEquals(listOf("سوريين", "يمنيين"), engine.arabicPoolWordsForTests())
        assertFalse("سوريينهم is not suggested", "سوريينهم" in suggestions(engine, "سوريين"))
        assertFalse("بسوريينهم is not suggested", "بسوريينهم" in suggestions(engine, "بسوريين"))
        assertFalse("يمنيينهم is not suggested", "يمنيينهم" in suggestions(engine, "يمنيين"))
        assertFalse("بيمنيينهم is not suggested", "بيمنيينهم" in suggestions(engine, "بيمنيين"))
    }

    @Test
    fun taaMarbutaChangesOnlyInAttachedPronounCompositions() {
        val obedience = base("طاعة", gender = "مؤنث", acceptsAl = true)
        val coffee = base("قهوة", gender = "مؤنث", acceptsAl = true)

        assertEquals(listOf("طاعة"), ArabicNounFormPolicy.generateBareForms(obedience))
        assertTrue(ArabicNounFormPolicy.generatePronounForms(obedience).containsAll(listOf("طاعتي", "طاعته", "طاعتها")))
        assertTrue(ArabicNounFormPolicy.generatePronounForms(coffee).contains("قهوتي"))
        assertTrue(ArabicNounFormPolicy.generateBaForms(obedience).containsAll(listOf("بطاعة", "بطاعته", "بطاعتي")))
        val engine = engineFor(
            obedience,
            words = listOf("طاعة", "طاعتي", "طاعته", "طاعتها", "بطاعة", "بطاعته", "وطاعته", "وبطاعته"),
        )
        assertEquals(listOf("طاعة"), engine.arabicPoolWordsForTests())
        assertContains(engine, "طاع", "طاعته")
        assertContains(engine, "طاعت", "طاعتي")
        assertContains(engine, "طاعت", "طاعته")
        assertContains(engine, "طاعة", "طاعتي")
        assertContains(engine, "بطاعت", "بطاعته")
        assertContains(engine, "بطاعة", "بطاعتي")
        assertFalse("و+ب+bare root+pronoun is forbidden", "وبطاعته" in suggestions(engine, "وبطاع"))
        assertFalse("و+ب+bare root+pronoun remains forbidden", "وبطاعتي" in suggestions(engine, "وبطاع"))

        val coffeeEngine = engineFor(coffee, words = listOf("قهوة", "قهوتي"))
        assertEquals(listOf("قهوة"), coffeeEngine.arabicPoolWordsForTests())
        assertContains(coffeeEngine, "قهوة", "قهوتي")
        val partialCoffeeMatches = suggestions(coffeeEngine, "قهو")
        assertEquals("ordinary root remains ahead of generated pronouns", "قهوة", partialCoffeeMatches.first())
        assertEquals("generated forms fill the six remaining slots", 7, partialCoffeeMatches.size)
        assertTrue("the matching pronoun is suggested before ة is typed", "قهوتي" in partialCoffeeMatches)
    }

    @Test
    fun nounPronounFormsAreNotIndependentPoolEntriesButComposeForMatchingPrefixes() {
        val face = base("وجه", acceptsAl = true)
        val engine = engineFor(
            face,
            words = listOf("وجه", "وجهه", "وجههم", "ووجهه", "بوجهه", "الوجههم", "قلم", "قلمهم"),
        )

        assertEquals(listOf("وجه", "قلم", "قلمهم"), engine.arabicPoolWordsForTests())
        assertContains(engine, "وجه", "وجهه")
        assertContains(engine, "وجه", "وجههم")
        assertContains(engine, "ووجه", "ووجهه")
        assertContains(engine, "بوجه", "بوجهه")
        assertFalse("أل+pronoun remains forbidden", "الوجههم" in suggestions(engine, "الوجه"))

        val yaaEngine = engineFor(base("كتاب", acceptsAl = true), words = listOf("كتاب", "كتابيات"))
        val yaaMatches = suggestions(yaaEngine, "كتابي")
        assertEquals("ordinary matching words keep their rank", "كتابيات", yaaMatches.first())
        assertTrue("the exact first-person yaa form fills a remaining slot", "كتابي" in yaaMatches)
        assertTrue("no nonmatching pronoun form appears after typing ي", yaaMatches.all { it.startsWith("كتابي") })

        val dual = base("رجلين", number = "مثنى", acceptsAl = true)
        val dualEngine = engineFor(
            dual,
            words = listOf(
                "رجلين", "رجلينهم", "الرجلينهم", "والرجلينهم", "بالرجلينهم", "وبالرجلينهم",
            ),
        )
        assertEquals(listOf("رجلين"), dualEngine.arabicPoolWordsForTests())
        assertFalse("dual pronouns are not generated", "رجلينهم" in suggestions(dualEngine, "رجلين"))
        listOf("الرجلينهم", "والرجلينهم", "بالرجلينهم", "وبالرجلينهم").forEach { forbidden ->
            assertFalse(
                "dual definite-article pronoun form is blocked: $forbidden",
                forbidden in suggestions(dualEngine, forbidden.removeSuffix("هم")),
            )
        }
    }

    @Test
    fun directWawAndBaStaySeparateWhileWawBaAlRemainsAvailable() {
        val book = base("كتاب", acceptsAl = true)
        val love = base("حب", acceptsAl = true)
        val peace = base("سلام", acceptsAl = true)
        val engine = engineFor(book, love, peace, words = listOf("كتاب", "حب", "سلام", "قلم", "وقلم", "وكتاب", "وكتابهم", "بكتاب", "بسلام", "وبكتاب", "وبكتابهم"))

        assertEquals(listOf("كتاب", "حب", "سلام", "قلم"), engine.arabicPoolWordsForTests())
        assertContains(engine, "وق", "وقلم")
        assertContains(engine, "وك", "وكتاب")
        assertContains(engine, "وكتاب", "وكتابهم")
        assertContains(engine, "بك", "بكتاب")
        assertContains(engine, "بسل", "بسلام")
        assertContains(engine, "ح", "حب")
        assertContains(engine, "وسل", "وسلام")
        assertContains(engine, "وسل", "وسلامه")
        assertFalse("direct واو+باء+bare root is forbidden", "وبكتاب" in suggestions(engine, "وبك"))
        assertFalse("direct واو+باء+root+pronoun is forbidden", "وبكتابهم" in suggestions(engine, "وبكت"))
        assertFalse("وبحب is not generated by stacking operators", "وبحب" in suggestions(engine, "وبح"))
        assertContains(engine, "وبالكت", "وبالكتاب")
        assertContains(engine, "وبالسل", "وبالسلام")
    }

    @Test
    fun directWawBaNounFormsAreBlockedAcrossSourceContextAndPersonalLearning() {
        val forbidden = listOf(
            "وبكتاب", "وبكتابهم", "وبأقلام", "وبمؤمنين", "وبمؤمنينهم",
            "وبطلبات", "وبطلباتهم", "وبمعلمات", "وبمعلماتهم",
        )
        val allowed = listOf("وبالكتاب", "وبالمؤمنين", "وبالطلبات", "وبعيد")
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(),
            englishNextWords = emptyMap(),
            arabicWords = listOf(
                "كتاب", "أقلام", "مؤمن", "مؤمنون", "مؤمنين", "طلبات", "معلمة", "معلمات", "بعيد",
            ) + forbidden + allowed,
            arabicNextWords = mapOf("ذهبت" to (forbidden + allowed)),
            arabicAlNouns = setOf("كتاب", "أقلام", "مؤمن", "مؤمنين", "طلبات", "معلمة"),
            arabicPluralSalim = mapOf("مؤمن" to ("مؤمنون" to "مؤمنين")),
            arabicNounPronounBases = listOf(
                base("كتاب", acceptsAl = true),
                base("أقلام", number = "جمع", acceptsAl = true),
                base("مؤمن", acceptsAl = true),
                base("مؤمنين", number = "جمع", acceptsAl = true),
                base("طلبات", gender = "مؤنث", number = "جمع", acceptsAl = true),
                base("معلمة", gender = "مؤنث", acceptsAl = true),
                base("بعيد", acceptsAl = false),
            ),
            // «طلبات» accepts pronouns; «معلمات» is generated from ة but is
            // intentionally absent from the independent pronoun whitelist.
            arabicFemininePluralPronounBases = setOf("طلبات"),
            arabicTaaMarbutaPluralBases = setOf("معلمة"),
        )

        assertFalse("the stored direct source form is removed from the pool", "وبكتاب" in engine.arabicPoolWordsForTests())

        val bundled = engine.suggest("", "ذهبت ", enabled = false, language = Lang.AR, maxSuggestions = 40)
        assertTrue("bundled context must not restore direct و+ب noun/plural forms: $bundled", bundled.none(forbidden::contains))
        assertTrue("the separate وبالـ route stays available: $bundled", bundled.containsAll(allowed))

        val personalNextWords = mapOf(contextKey(listOf("ذهبت"), Lang.AR) to (forbidden + allowed))
        val learned = engine.suggest(
            "", "ذهبت ", enabled = true, language = Lang.AR, maxSuggestions = 40,
            learnedRecentNextWords = personalNextWords,
        )
        assertTrue("personal transitions must not restore direct و+ب forms: $learned", learned.none(forbidden::contains))
        assertTrue("personal transitions preserve وبالـ and waw-only forms: $learned", learned.containsAll(allowed))

        val learnedPrefix = engine.suggest(
            "وبك", "", enabled = true, language = Lang.AR, maxSuggestions = 40,
            learnedRecentWords = listOf("بكتاب", "وبكتاب"),
        )
        assertTrue("personal prefix words must pass the same guard: $learnedPrefix", learnedPrefix.none(forbidden::contains))
    }

    @Test
    fun originalInitialLettersSurviveFunctionFilteringAndPronounsStillCompose() {
        val walida = base("والدة", gender = "مؤنث", acceptsAl = true)
        val balto = base("بالطو", acceptsAl = false)
        val engine = engineFor(walida, balto, words = listOf("والدة", "والدته", "بالطو", "وبالطو"))

        assertTrue("والدة is a lexical base, not واو+أل", "والدة" in engine.arabicPoolWordsForTests())
        assertTrue("بالطو is a lexical base, not ب+أل", "بالطو" in engine.arabicPoolWordsForTests())
        assertFalse("the stored واو+pronoun form is removed", "والدته" in engine.arabicPoolWordsForTests())
        assertContains(engine, "والد", "والدته")
        assertContains(engine, "والدت", "والدته")
        assertContains(engine, "بالط", "بالطو")
        assertContains(engine, "وبالط", "وبالطو")
        assertContains(engine, "وبالط", "وبالطوه")
        assertContains(engine, "بالطو", "بالطوه")
        assertContains(engine, "وبالطو", "وبالطوه")
        assertFalse(ArabicNounFormPolicy.generateBaForms(balto).isNotEmpty())
    }

    @Test
    fun basesWithoutAlEligibilityDoNotReceiveBaAndAlPronounFormsStayBlocked() {
        val baghdad = base("بغداد", acceptsAl = false)
        val book = base("كتاب", acceptsAl = true)
        assertFalse(
            "a root without أل eligibility must not enter the أل+pronoun blocklist",
            "البغدادها" in ArabicNounFormPolicy.forbiddenDefinitePronounForms(listOf(baghdad)),
        )
        val engine = engineFor(
            baghdad,
            book,
            words = listOf("بغداد", "كتاب", "ببغداد", "وببغداد", "الكتابهم", "وبالكتابهم"),
        )

        assertTrue(ArabicNounFormPolicy.generateBaForms(baghdad).isEmpty())
        assertFalse("ببغداد" in suggestions(engine, "ببغ"))
        assertFalse("وببغداد" in suggestions(engine, "وببغ"))
        assertFalse("الكتابهم" in suggestions(engine, "الكتاب"))
        assertFalse("وبالكتابهم" in suggestions(engine, "وبالكتاب"))
        assertTrue("bare-root pronouns match even before the whole root is typed", "بغدادها" in suggestions(engine, "بغد"))
        assertTrue("bare pronouns still compose", "بغدادها" in suggestions(engine, "بغداد"))
    }

    @Test
    fun lateArabicInstallationCopiesBaseIndexesAndNeverCopiesDerivedForms() {
        val book = base("كتاب", acceptsAl = true)
        val source = engineFor(
            book,
            words = listOf("كتاب", "بكتاب", "كتابهم", "وكتابهم", "الكتاب", "الكتابهم"),
        )
        val destination = SuggestionEngine.defaultForTests(arabicWords = emptyList(), arabicNextWords = emptyMap())

        destination.installLanguageFrom(source, Lang.AR)

        assertEquals(listOf("كتاب"), destination.arabicPoolWordsForTests())
        assertContains(destination, "بك", "بكتاب")
        assertContains(destination, "كتا", "كتابهم")
        assertContains(destination, "كتاب", "كتابهم")
        assertContains(destination, "بكتاب", "بكتابهم")
        assertFalse("late installation does not restore direct و+ب+root", "وبكتاب" in suggestions(destination, "وبك"))
        assertFalse("late installation does not restore direct و+ب+root+pronoun", "وبكتابهم" in suggestions(destination, "وبكت"))
        assertContains(destination, "الكت", "الكتاب")
        assertContains(destination, "وبالكت", "وبالكتاب")
        assertFalse("الكتابهم" in suggestions(destination, "الكتاب"))
    }

    private fun assertContains(engine: SuggestionEngine, prefix: String, expected: String) {
        assertTrue("$expected should be composed for prefix $prefix", expected in suggestions(engine, prefix))
    }

    private fun suggestions(
        engine: SuggestionEngine,
        prefix: String,
        learnedRecentWords: List<String> = emptyList(),
        enabled: Boolean = false,
    ): List<String> = engine.suggest(
        prefix = prefix,
        beforeWord = "",
        enabled = enabled,
        language = Lang.AR,
        maxSuggestions = 40,
        learnedRecentWords = learnedRecentWords,
    )

    private fun engineFor(
        vararg bases: ArabicNounPronounBase,
        words: List<String> = bases.map(ArabicNounPronounBase::word),
    ) = SuggestionEngine.defaultForTests(
        arabicWords = words,
        arabicNextWords = emptyMap(),
        arabicAlNouns = bases.filter(ArabicNounPronounBase::acceptsDefiniteArticle)
            .map(ArabicNounPronounBase::word).toSet(),
        arabicNounPronounBases = bases.toList(),
    )

    private fun base(
        word: String,
        gender: String = "مذكر",
        number: String = "مفرد",
        acceptsAl: Boolean,
    ) = ArabicNounPronounBase(
        word = word,
        gender = gender,
        number = number,
        acceptsDefiniteArticle = acceptsAl,
    )

    private fun findRepositoryRoot(): File = listOf(File("."), File(".."), File("../.."))
        .map { it.canonicalFile }
        .firstOrNull { File(it, "app/src/main/assets/arabic_noun_form_base_indices.tsv").isFile }
        ?: error("Could not find repository root from ${File(".").canonicalPath}")
}
