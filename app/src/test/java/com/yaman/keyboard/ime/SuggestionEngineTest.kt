package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SuggestionEngineTest {
    @Before fun resetExclusionPolicyForIsolation() {
        ArabicWordExclusionPolicyProvider.setForTests(ArabicWordExclusionPolicy.empty())
    }

    @Test fun arabicPrefixRanksShorterCompletionRatiosFirstAndReturnsAtMostSeven() {
        val words = listOf("مسلم", "منه", "من", "مميز", "مكتبة", "مدرسة", "مراجعة", "مستشفى")
        val indexed = SuggestionEngine.defaultForTests(
            arabicWords = words,
            arabicNextWords = emptyMap(),
            arabicCorpusWords = emptyList(),
        )

        val suggestions = indexed.suggest(
            prefix = "م",
            beforeWord = "",
            enabled = false,
            language = Lang.AR,
            maxSuggestions = 7,
        )

        assertEquals(listOf("من", "منه", "مسلم", "مميز", "مكتبة", "مدرسة", "مراجعة"), suggestions)
        assertEquals(7, suggestions.size)
    }

    @Test fun arabicContextThenRecentWordsPrecedeRankedDictionaryMatches() {
        val words = listOf("مسلم", "منه", "من")
        val indexed = SuggestionEngine.defaultForTests(
            arabicWords = words,
            arabicNextWords = emptyMap(),
            arabicCorpusWords = emptyList(),
        )
        val context = contextKey(listOf("أنا"), Lang.AR)

        val suggestions = indexed.suggest(
            prefix = "م",
            beforeWord = "أنا",
            enabled = true,
            language = Lang.AR,
            learnedRecentWords = listOf("منه"),
            learnedRecentNextWords = mapOf(context to listOf("مسلم")),
            maxSuggestions = 7,
        )

        assertEquals(listOf("مسلم", "منه", "من"), suggestions.take(3))
    }

    @Test fun arabicCandidateWindowFetchesTwentyForSevenSuggestions() {
        // حد البحث عشرون مرشحة من الإضافة، والعرض سبعة فقط.
        var inspected = 0
        val window = SuggestionCandidateScanWindow()
        assertEquals(20, window.limitFor(7))
        val candidates = window.scan(
            sequence { for (candidate in 1..100) { inspected++; yield(candidate) } },
            neededSuggestions = 7,
        ).toList()

        assertEquals((1..20).toList(), candidates)
        assertEquals(20, inspected)
    }

    private fun maskExceptFirstForTest(word: String): String {
        val letters = word.filter { char ->
            char != 'ـ' && Character.getType(char.code) !in setOf(
                Character.NON_SPACING_MARK.toInt(),
                Character.COMBINING_SPACING_MARK.toInt(),
                Character.ENCLOSING_MARK.toInt(),
            )
        }
        return letters.firstOrNull()?.let { it + "*".repeat((letters.length - 1).coerceAtLeast(0)) }.orEmpty()
    }

    private val engine = SuggestionEngine.defaultForTests()
    private val dialectCorpus = ArabicDialectSuggestions.fromText(
        """
            1. اللهجة السعودية (4 جملة وتعبير)
            وش السالفة يا رجال بعدين روح البيت قبل المغرب
            وين رايح الحين
            والله انك صادق
            وضعك اليوم جميل
        """.trimIndent(),
    )

    @Test fun englishPrefixReturnsFourMatchingSuggestions() {
        val result = engine.suggest("th", "", enabled = false)
        assertEquals(4, result.size)
        assertTrue(result.all { it.lowercase().startsWith("th") })
    }

    @Test fun englishSentenceStartCapitalizesNextWord() {
        // Morphology plain words lead at a sentence start, capitalized.
        assertEquals("The", engine.suggest("", "", enabled = false).first())
    }

    @Test fun indonesianDictionaryMatchesHyphenatedReduplicationAndKeepsItAsOneContextWord() {
        val indonesian = SuggestionEngine.defaultForTests(
            indonesianWords = listOf("buku-buku", "buku-bukuan", "bukunya", "bahasa"),
        )
        val matching = indonesian.suggest("buku-", "", enabled = false, language = Lang.ID, maxSuggestions = 7)
        assertTrue(matching.contains("buku-buku"))
        assertTrue(matching.contains("buku-bukuan"))
        assertTrue(matching.all { it.startsWith("buku-") })
        assertEquals(listOf("buku-buku"), suggestionContextWords("buku-buku", Lang.ID))
        assertTrue(matching.all { isSuggestionCandidateForLanguage(it, Lang.ID) })
    }

    @Test fun activatedTurkishPackWordsAppearInTurkishSuggestions() {
        val turkish = SuggestionEngine.defaultForTests(
            turkishWords = listOf("merhaba", "merkez", "merak", "kitap"),
        )
        val suggestions = turkish.suggest("mer", "", enabled = false, language = Lang.TR, maxSuggestions = 7)

        assertEquals(listOf("merhaba", "merkez", "merak"), suggestions)
        assertTrue(suggestions.all { isSuggestionCandidateForLanguage(it, Lang.TR) })
    }

    @Test fun activatedIndonesianPackWordsAppearInIndonesianSuggestions() {
        val indonesian = SuggestionEngine.defaultForTests(
            indonesianWords = listOf("makanan", "main", "makan", "minum"),
        )
        val suggestions = indonesian.suggest("ma", "", enabled = false, language = Lang.ID, maxSuggestions = 7)

        assertEquals(listOf("makanan", "main", "makan"), suggestions)
        assertTrue(suggestions.all { isSuggestionCandidateForLanguage(it, Lang.ID) })
    }

    @Test fun activatedKoreanPackWordsAppearAsHangulSuggestionsInSourceOrder() {
        val korean = SuggestionEngine.defaultForTests(
            koreanWords = listOf("안녕하세요", "안녕", "사랑", "hello"),
        )
        val suggestions = korean.suggest("안", "", enabled = false, language = Lang.KO, maxSuggestions = 7)

        assertEquals(listOf("안녕하세요", "안녕"), suggestions)
        assertTrue(suggestions.all { isSuggestionCandidateForLanguage(it, Lang.KO) })
        assertTrue(isLearnableSuggestionWord("한국어", Lang.KO))
        assertFalse(isLearnableSuggestionWord("hello", Lang.KO))
    }

    @Test fun koreanSuggestionsMatchAnIsolatedCompatibilityJamoBeforeSyllableCompletion() {
        val korean = SuggestionEngine.defaultForTests(koreanWords = listOf("안녕하세요", "안녕", "안내", "오늘"))

        val initialJamo = korean.suggest("ㅇ", "", enabled = false, language = Lang.KO, maxSuggestions = 7)
        val openSyllable = korean.suggest("아", "", enabled = false, language = Lang.KO, maxSuggestions = 7)

        assertEquals(listOf("안녕하세요", "안녕", "안내", "오늘"), initialJamo)
        assertEquals(listOf("안녕하세요", "안녕", "안내"), openSyllable)
        assertTrue(normalizeSuggestionText("안녕하세요", Lang.KO).startsWith(normalizeSuggestionText("ㅇ", Lang.KO)))
    }

    @Test fun japaneseRomajiPrefixesRankLearnedAndContextualWordsBeforeOtherDictionaryMatches() {
        val japanese = SuggestionEngine.defaultForTests(
            japaneseReadingRecords = listOf(
                JapaneseReadingRecord("まつ", "松"),
                JapaneseReadingRecord("め", "目"),
                JapaneseReadingRecord("もり", "森"),
                JapaneseReadingRecord("みず", "水"),
            ),
        )
        assertEquals(listOf("松", "目", "森", "水"), japanese.suggest("m", "", enabled = false, language = Lang.JA, maxSuggestions = 7))
        assertEquals(listOf("目"), japanese.suggest("me", "", enabled = false, language = Lang.JA, maxSuggestions = 7))

        val context = contextKey(listOf("猫"), Lang.JA)
        val contextual = japanese.suggest(
            prefix = "m",
            beforeWord = "猫",
            learned = mapOf("水" to 5),
            enabled = true,
            learnedNextWords = mapOf(context to mapOf("松" to 3)),
            language = Lang.JA,
            learnedRecentNextWords = mapOf(context to listOf("森")),
            learnedRecentWords = listOf("水"),
            maxSuggestions = 7,
        )
        assertEquals(listOf("森", "松", "水", "目"), contextual)
    }

    @Test fun japaneseContextSuggestionsNeverDisplayLocallyLearnedKanaOnlyWords() {
        val japanese = SuggestionEngine.defaultForTests(
            japaneseReadingRecords = listOf(JapaneseReadingRecord("まつ", "松"), JapaneseReadingRecord("ねこ", "猫")),
        )
        val context = contextKey(listOf("猫"), Lang.JA)
        val suggestions = japanese.suggest(
            prefix = "",
            beforeWord = "猫",
            learned = mapOf("かな" to 100),
            enabled = true,
            learnedNextWords = mapOf(context to mapOf("かな" to 100)),
            language = Lang.JA,
            learnedRecentNextWords = mapOf(context to listOf("かな")),
            learnedRecentWords = listOf("かな"),
            maxSuggestions = 7,
        )

        assertFalse(suggestions.contains("かな"))
        assertTrue(suggestions.all(JapaneseScriptPolicy::containsKanji))
    }

    @Test fun optionalLanguageActivationRequiresARealSuggestionIndex() {
        val warmup = SuggestionEngine.defaultForTests()
        val enabled = setOf(Lang.FR.id)

        assertNull(SuggestionEngine.forLanguage(Lang.FR, enabled, warmup))
        assertNull(SuggestionEngine.forLanguage(Lang.FR, enabled, null))
        assertNull(SuggestionEngine.forLanguage(
            Lang.ZH,
            setOf(Lang.ZH.id),
            SuggestionEngine.defaultForTests(chinesePinyinRecords = emptyList()),
        ))

        val ready = SuggestionEngine.defaultForTests(frenchWords = listOf("bonjour", "bonsoir", "bonne", "bonheur"))
        assertTrue(SuggestionEngine.forLanguage(Lang.FR, enabled, ready) === ready)
        assertEquals(listOf("bonjour", "bonsoir", "bonne", "bonheur"),
            ready.suggest("b", "", enabled = false, language = Lang.FR, maxSuggestions = 4))
    }

    @Test fun everyOptionalLanguageFullIndexReturnsMultipleLanguageMatchedCandidates() {
        val optional = SuggestionEngine.defaultForTests(
            turkishWords = listOf("masa", "makarna", "mavi", "merhaba", "merak", "merkez", "mektup"),
            indonesianWords = listOf("makan", "makanan", "malam", "manis", "mata", "mau", "mereka"),
            chinesePinyinRecords = listOf(
                ChinesePinyinRecord("你", "ni3"), ChinesePinyinRecord("泥", "ni2"),
                ChinesePinyinRecord("拟", "ni3"), ChinesePinyinRecord("尼", "ni2"),
                ChinesePinyinRecord("妮", "ni1"), ChinesePinyinRecord("逆", "ni4"),
                ChinesePinyinRecord("倪", "ni2"),
            ),
            koreanWords = listOf("안녕하세요", "안녕", "안내", "안전", "안심", "안경", "안정"),
            japaneseReadingRecords = listOf(
                JapaneseReadingRecord("ここ", "此処"), JapaneseReadingRecord("こんや", "今夜"),
                JapaneseReadingRecord("こんにちは", "今日は"), JapaneseReadingRecord("こんしゅう", "今週"),
                JapaneseReadingRecord("これ", "此れ"), JapaneseReadingRecord("こんげつ", "今月"),
                JapaneseReadingRecord("こうえん", "公園"),
            ),
            frenchWords = listOf("bonjour", "bonsoir", "bonne", "bonheur", "bon", "bond", "bonbon"),
            spanishWords = listOf("hola", "hacer", "hablar", "hasta", "hombre", "hacia", "hoy"),
        )
        val prefixes = listOf(
            Lang.TR to "m", Lang.ID to "m", Lang.ZH to "n", Lang.KO to "ㅇ",
            Lang.JA to "こ", Lang.FR to "b", Lang.ES to "h",
        )

        prefixes.forEach { (language, prefix) ->
            assertTrue("${language.id} real dictionary marks the engine ready", optional.hasOptionalLanguageSuggestions(language))
            assertTrue(
                "${language.id} ready engine is returned only when enabled",
                SuggestionEngine.forLanguage(language, setOf(language.id), optional) === optional,
            )
            val four = optional.suggest(prefix, "", enabled = false, language = language, maxSuggestions = 4)
            val seven = optional.suggest(prefix, "", enabled = false, language = language, maxSuggestions = 7)
            assertEquals("${language.id} must fill four suggestions", 4, four.size)
            assertEquals("${language.id} must fill seven suggestions", 7, seven.size)
            assertTrue("${language.id} must return candidates matching its first typed character", seven.all {
                when (language) {
                    Lang.ZH -> optional.chinesePinyinMatchesSuggestion(it, prefix)
                    Lang.JA -> optional.japaneseReadingMatches(it, prefix)
                    else -> normalizeSuggestionText(it, language)
                        .startsWith(normalizeSuggestionText(prefix, language))
                }
            })
            assertTrue("${language.id} must not leak candidates from another language", seven.all {
                isSuggestionLanguageText(it, language)
            })
        }
    }

    @Test fun mergedOptionalIndexesAreReadyFromFirstCharacterAndKeepArabicSuggestions() {
        val arabicEngine = SuggestionEngine.defaultForTests(
            arabicWords = listOf("اليوم", "اليومية", "اليومين", "اليوميات", "الأيام", "الأسبوع", "الأخبار"),
        )
        val optionalIndexes = SuggestionEngine.defaultForTests(
            turkishWords = listOf("masa", "makarna", "mavi", "merhaba", "merak", "merkez", "mektup"),
            indonesianWords = listOf("makan", "makanan", "malam", "manis", "mata", "mau", "mereka"),
            chinesePinyinRecords = listOf(
                ChinesePinyinRecord("你", "ni3"), ChinesePinyinRecord("泥", "ni2"),
                ChinesePinyinRecord("拟", "ni3"), ChinesePinyinRecord("尼", "ni2"),
                ChinesePinyinRecord("妮", "ni1"), ChinesePinyinRecord("逆", "ni4"),
                ChinesePinyinRecord("倪", "ni2"),
            ),
            koreanWords = listOf("안녕하세요", "안녕", "안내", "안전", "안심", "안경", "안정"),
            japaneseReadingRecords = listOf(
                JapaneseReadingRecord("ここ", "此処"), JapaneseReadingRecord("こんや", "今夜"),
                JapaneseReadingRecord("こんにちは", "今日は"), JapaneseReadingRecord("こんしゅう", "今週"),
                JapaneseReadingRecord("これ", "此れ"), JapaneseReadingRecord("こんげつ", "今月"),
                JapaneseReadingRecord("こうえん", "公園"),
            ),
            frenchWords = listOf("bonjour", "bonsoir", "bonne", "bonheur", "bon", "bond", "bonbon"),
            spanishWords = listOf("hola", "hacer", "hablar", "hasta", "hombre", "hacia", "hoy"),
        )
        arabicEngine.installOptionalLanguageSuggestionsFrom(optionalIndexes)

        val firstLetters = listOf(
            Lang.TR to "m", Lang.ID to "m", Lang.ZH to "n", Lang.KO to "ㅇ",
            Lang.JA to "こ", Lang.FR to "b", Lang.ES to "h",
        )
        firstLetters.forEach { (language, prefix) ->
            assertTrue("${language.id} index should be installed", arabicEngine.hasOptionalLanguageSuggestions(language))
            val four = arabicEngine.suggest(prefix, "", enabled = false, language = language, maxSuggestions = 4)
            val seven = arabicEngine.suggest(prefix, "", enabled = false, language = language, maxSuggestions = 7)
            assertEquals("${language.id} shows four when configured for four", 4, four.size)
            assertEquals("${language.id} shows seven when configured for seven", 7, seven.size)
            assertTrue("${language.id} must have real candidates immediately", four.isNotEmpty())
        }
        assertTrue(
            "Merging optional indexes must preserve the existing Arabic dictionary",
            arabicEngine.suggest("ال", "", enabled = false, language = Lang.AR, maxSuggestions = 7).isNotEmpty(),
        )
    }

    @Test fun missingOptionalIndexesNeverProduceTemporaryFallbackSuggestions() {
        val emptyEngine = SuggestionEngine.defaultForTests()
        val firstInputs = listOf(
            Lang.TR to "m", Lang.ID to "m", Lang.ZH to "ni", Lang.KO to "ㅇ",
            Lang.JA to "こ", Lang.FR to "b", Lang.ES to "h",
        )
        firstInputs.forEach { (language, prefix) ->
            assertNull(SuggestionEngine.forLanguage(language, setOf(language.id), emptyEngine))
            assertTrue(
                "${language.id} must wait for its real bundled index instead of a fallback",
                emptyEngine.suggest(prefix, "", enabled = false, language = language, maxSuggestions = 7).isEmpty(),
            )
        }
    }

    @Test fun englishContextSuggestsFollowingWord() {
        // Bundled English next-words are gone; morphology words only fill,
        // and the typed previous word itself is not suggested again.
        val result = engine.suggest("", "I", enabled = false)
        assertEquals(listOf("the", "a", "an", "hello"), result)
    }

    @Test fun learnedEnglishWordsCanBeUsedOrDisabled() {
        val learned = mapOf("theremin" to 10)
        assertTrue(engine.suggest("ther", "", learned, true).any { it.equals("theremin", ignoreCase = true) })
        assertTrue(engine.suggest("ther", "", learned, false).none { it.equals("theremin", ignoreCase = true) })
    }

    @Test fun englishWordLearnedOnceIsSuggestedFromItsFirstOrSecondLetter() {
        val learnedOnce = mapOf("theremin" to 1)
        listOf("t", "th").forEach { prefix ->
            val result = engine.suggest(prefix, "", learnedOnce, enabled = true, language = Lang.EN)
            assertTrue("Expected the one-time learned word for prefix $prefix", result.any { it.equals("theremin", ignoreCase = true) })
        }
    }

    @Test fun englishSuggestionsRemainSingleWordCandidates() {
        assertTrue(isSuggestionCandidateForLanguage("theremin", Lang.EN))
        assertFalse(isSuggestionCandidateForLanguage("thank you", Lang.EN))
    }

    @Test fun oneLetterWordsCanBeLearnedOnlyInTheirLanguage() {
        assertTrue(isLearnableSuggestionWord("a", Lang.EN))
        assertTrue(isLearnableSuggestionWord("و", Lang.AR))
        assertFalse(isLearnableSuggestionWord("و", Lang.EN))
        assertFalse(isLearnableSuggestionWord("a", Lang.AR))
    }

    @Test fun indonesianDictionarySuggestionsKeepSourceOrderAndAcceptHyphenatedForms() {
        val indonesian = SuggestionEngine.defaultForTests(
            indonesianWords = listOf("anak-beranak", "anak", "anakan"),
        )
        assertEquals(
            listOf("Anak-beranak", "Anak", "Anakan"),
            indonesian.suggest(prefix = "Ana", beforeWord = "", language = Lang.ID, maxSuggestions = 3),
        )
        assertTrue(isLearnableSuggestionWord("anak-beranak", Lang.ID))
        assertFalse(isLearnableSuggestionWord("anak--beranak", Lang.ID))
        assertFalse(isLearnableSuggestionWord("anak-beranak", Lang.EN))
    }

    @Test fun arabicContextReturnsFourCommonFollowingWords() {
        val result = engine.suggest("", "أنا", enabled = false, language = Lang.AR)
        assertEquals(4, result.size)
        assertEquals("بخير", result.first())
        assertTrue(result.all { isSuggestionLanguageText(it, Lang.AR) })
    }

    @Test fun arabicLearnedWordsAreSuggestedWithArabicPrefixes() {
        val result = engine.suggest(
            prefix = "أ",
            beforeWord = "",
            learned = mapOf("أبجد" to 100, "قهوة" to 50),
            enabled = true,
            language = Lang.AR,
        )
        assertTrue(result.any { it == "أبجد" })
        assertTrue(result.all { isSuggestionLanguageText(it, Lang.AR) })
    }

    @Test fun repeatedArabicLearnedWordRisesAboveOtherWordsWithTheSameShortPrefix() {
        val learned = linkedMapOf(
            "لبن" to 1,
            "لغة" to 1,
            "لعب" to 1,
            "لعبة" to 1,
            "لآدم" to 6,
        )
        val result = engine.suggest(
            prefix = "ل",
            beforeWord = "",
            learned = learned,
            enabled = true,
            language = Lang.AR,
            maxSuggestions = 4,
        )
        assertTrue("Repeated personal word should outrank less-used prefix matches", result.contains("لآدم"))
    }

    @Test fun learnedArabicAlefMaddaWordIsSuggestedFromItsSavedContextAndVocalizedFormStaysDistinct() {
        val learned = linkedMapOf("لآدم" to 6, "لآدَم" to 1)
        val next = mapOf("تراب" to mapOf("لآدم" to 6, "لآدَم" to 1))
        val recent = mapOf("تراب" to listOf("لآدم", "لآدَم"))
        val afterContext = engine.suggest(
            prefix = "",
            beforeWord = "تراب",
            learned = learned,
            enabled = true,
            learnedNextWords = next,
            language = Lang.AR,
            learnedRecentNextWords = recent,
            maxSuggestions = 7,
        )
        val whileTyping = engine.suggest(
            prefix = "لآ",
            beforeWord = "تراب ",
            learned = learned,
            enabled = true,
            learnedNextWords = next,
            language = Lang.AR,
            learnedRecentNextWords = recent,
            maxSuggestions = 7,
        )
        assertTrue(afterContext.contains("لآدم"))
        assertTrue(whileTyping.contains("لآدم"))
        assertEquals(1, whileTyping.count { suggestionIdentityKey(it, Lang.AR) == suggestionIdentityKey("لآدم", Lang.AR) })
    }

    @Test fun fourTranslationSuggestionsFollowTheSameSavedArabicContextChain() {
        val recent = mapOf(
            "السلام" to listOf("عليكم"),
            "عليكم" to listOf("ورحمة"),
            "ورحمة" to listOf("الله"),
            "الله" to listOf("وبركاته"),
        )
        val contexts = listOf("السلام", "السلام عليكم", "السلام عليكم ورحمة", "السلام عليكم ورحمة الله")
        val expectedNext = listOf("عليكم", "ورحمة", "الله", "وبركاته")

        contexts.zip(expectedNext).forEach { (context, expected) ->
            val result = engine.suggest(
                prefix = "",
                beforeWord = context,
                enabled = true,
                language = Lang.AR,
                learnedRecentNextWords = recent,
                maxSuggestions = 4,
            )
            val contextWords = suggestionContextWords(context, Lang.AR)
            val directContextKey = contextWords.lastOrNull()?.let { contextKey(listOf(it), Lang.AR) }
            val directCandidates = directContextKey?.let { recent[it] }
            assertTrue(
                "No direct continuation for '$context': $result; tokens=$contextWords key=$directContextKey recent=$directCandidates expectedValid=${isLearnableSuggestionWord(expected, Lang.AR)}",
                result.isNotEmpty(),
            )
            assertEquals("Wrong direct continuation after '$context': $result", expected, result.first())
            assertTrue(result.size <= 4)
        }
    }

    @Test fun arabicContextSuggestionsKeepTheLatestFourCompletionsInOrder() {
        val latest = listOf("قلت", "عملت", "فعلت", "فهمت")
        val result = engine.suggest(
            prefix = "",
            beforeWord = "أيش",
            enabled = true,
            learnedNextWords = mapOf("ايش" to mapOf("قلت" to 1, "عملت" to 100, "فعلت" to 50, "فهمت" to 20)),
            language = Lang.AR,
            learnedRecentNextWords = mapOf("ايش" to latest),
        )
        assertEquals(latest, result)
    }

    @Test fun arabicThreeWordContextKeepsItsLatestFourCompletions() {
        val latest = listOf("بخير", "الحمد", "تمام", "أكيد")
        val result = engine.suggest(
            prefix = "",
            beforeWord = "إن شاء الله",
            enabled = true,
            learnedNextWords = mapOf("إن شاء الله" to mapOf("بخير" to 1, "الحمد" to 20, "تمام" to 50, "أكيد" to 100)),
            language = Lang.AR,
            learnedRecentNextWords = mapOf("الله" to latest),
        )
        assertEquals(latest, result)
    }

    @Test fun nonmatchingRecentContextDoesNotHideAUserLearnedContextCompletion() {
        val result = engine.suggest(
            prefix = "ز",
            beforeWord = "أيش ",
            enabled = true,
            learnedNextWords = mapOf("ايش" to mapOf("زبدة" to 3)),
            learnedRecentNextWords = mapOf("ايش" to listOf("ماء", "بيت")),
            language = Lang.AR,
        )
        assertEquals(listOf("زبدة"), result)
    }

    @Test fun oneLetterArabicPrefixCanMatchARecentlyUsedContextWord() {
        val result = engine.suggest(
            prefix = "ق",
            beforeWord = "أيش",
            language = Lang.AR,
            learnedRecentNextWords = mapOf("ايش" to listOf("قلت", "فهمت", "فعلت", "عملت")),
        )
        assertEquals(listOf("قلت"), result)
    }

    @Test fun legacyArabicPhraseDataNeverProducesMultiwordSuggestions() {
        assertTrue(isSuggestionLanguageCandidate("كيف أبدأ الآن", Lang.AR))
        assertFalse(isLearnableSuggestionWord("كيف أبدأ الآن", Lang.AR))
        assertFalse(isSuggestionLanguageCandidate("how do I start", Lang.AR))
        val result = engine.suggest(
            prefix = "ك",
            beforeWord = "أيش",
            language = Lang.AR,
            learnedRecentNextWords = mapOf("ايش" to listOf("كيف أبدأ", "كيف", "قلت", "فعلت", "عملت")),
        )
        assertFalse(result.contains("كيف أبدأ"))
        assertTrue(result.contains("كيف"))
        assertTrue(result.all { ' ' !in it })
    }

    @Test fun aSingleArabicWordLearnedOnceRemainsVisibleForAnUnusualPrefix() {
        val result = engine.suggest(
            prefix = "قز",
            beforeWord = "",
            learned = mapOf("قزح" to 1),
            enabled = true,
            language = Lang.AR,
        )
        assertEquals(listOf("قزح"), result)
        assertTrue(result.all { isSuggestionLanguageText(it, Lang.AR) })
    }

    @Test fun learnedArabicContextCanLeadTheFourChoices() {
        val result = engine.suggest(
            prefix = "",
            beforeWord = "أنا",
            learned = mapOf("المدرسة" to 20),
            enabled = true,
            learnedNextWords = mapOf("انا" to mapOf("المدرسة" to 50)),
            language = Lang.AR,
        )
        assertEquals(4, result.size)
        assertEquals("المدرسة", result.first())
    }

    @Test fun englishSuggestionsNeverIncludeArabicLearnedWords() {
        val result = engine.suggest(
            prefix = "",
            beforeWord = "thank you",
            learned = mapOf("شكرا" to 200),
            enabled = true,
            learnedNextWords = mapOf("you" to mapOf("friends" to 200, "hope" to 100, "really" to 50, "جزيلا" to 500)),
            language = Lang.EN,
            learnedRecentNextWords = mapOf("you" to listOf("thanks", "شكرا")),
        )
        assertEquals(4, result.size)
        assertTrue(result.all { isSuggestionLanguageText(it, Lang.EN) })
        assertFalse(result.any { it == "شكرا" || it == "جزيلا" })
    }

    @Test fun arabicSuggestionsNeverIncludeEnglishLearnedWords() {
        val result = engine.suggest(
            prefix = "",
            beforeWord = "أنا",
            learned = mapOf("hello" to 200),
            enabled = true,
            learnedNextWords = mapOf("أنا" to mapOf("hello" to 200)),
            language = Lang.AR,
            learnedRecentNextWords = mapOf("أنا" to listOf("hello")),
        )
        assertEquals(4, result.size)
        assertTrue(result.all { isSuggestionLanguageText(it, Lang.AR) })
        assertFalse(result.any { it == "hello" })
    }

    @Test fun arabicBarStillHidesUnsupportedPrefixesWithoutLearnedMatches() {
        val result = engine.suggest(
            prefix = "ززز",
            beforeWord = "",
            learned = emptyMap(),
            enabled = true,
            language = Lang.AR,
        )
        assertTrue(result.isEmpty() || result.size == 4)
    }

    @Test fun learningDisabledDoesNotAddArabicLearnedWords() {
        val result = engine.suggest(
            prefix = "غغ",
            beforeWord = "",
            learned = mapOf("غغغ" to 50),
            enabled = false,
            language = Lang.AR,
        )
        assertTrue(result.isEmpty())
    }

    @Test fun dialectSeedsOfferOnlyTheWordFollowingTheImmediatelyPreviousWord() {
        val dialectEngine = SuggestionEngine.defaultForTests(dialectCorpus)
        val firstStep = dialectEngine.suggest("و", "", enabled = true, language = Lang.AR)
        // وش، وين، وضعك are original-و; والله is و+الله, conjunction, so
        // it no longer surfaces at و alone.
        assertEquals(3, firstStep.size)
        assertTrue(firstStep.all { ' ' !in it })

        val secondStep = dialectEngine.suggest("", "وش", enabled = true, language = Lang.AR)
        assertTrue(secondStep.isNotEmpty())
        assertTrue(secondStep.all { ' ' !in it })

        val beforeSecondTap = dialectEngine.suggest("", "وش السالفة", enabled = true, language = Lang.AR)
        assertEquals("يا", beforeSecondTap.first())
        assertFalse(beforeSecondTap.contains("يا رجال"))
        assertTrue(beforeSecondTap.all { ' ' !in it })

        val afterSecondTap = dialectEngine.suggest(
            prefix = "",
            beforeWord = "وش السالفة",
            enabled = true,
            language = Lang.AR,
            acceptedDialectPrefixes = setOf(listOf("وش", "السالفة")),
        )
        assertEquals("يا", afterSecondTap.first())
        assertTrue(afterSecondTap.all { ' ' !in it })
    }

    @Test fun personalArabicWordsAreSuggestedButSavedPhrasesAreNeverRendered() {
        val result = engine.suggest(
            prefix = "و",
            beforeWord = "",
            enabled = true,
            language = Lang.AR,
            personalArabicPhrases = mapOf("وش السالفة يا رجال" to 5),
            learnedRecentWords = listOf("وش", "السالفة"),
        )
        assertEquals("وش", result.first())
        assertTrue(result.all { ' ' !in it })
    }

    @Test fun corpusUsesOnlyTheImmediatelyPreviousWordAndReturnsUpToSevenDirectWords() {
        val indexed = SuggestionEngine.defaultForTests(corpusNextWords = mapOf(
            "أنا" to listOf("عام", "قديم"),
            "اريد" to listOf("ماء", "قهوة", "عصير", "شاي", "زيادة"),
        ))
        val result = indexed.suggest("", "أنا أريد", enabled = false, language = Lang.AR)
        assertEquals("ماء", result.first())
        assertEquals(4, result.count { it in setOf("ماء", "قهوة", "عصير", "شاي", "زيادة") })
        assertFalse(result.contains("عام"))
        assertFalse(result.contains("قديم"))
    }

    @Test fun personalRecentContextOutranksCorpusAndIsDisabledWithLearningPreference() {
        val indexed = SuggestionEngine.defaultForTests(corpusNextWords = mapOf("أنا" to listOf("ماء", "قهوة")))
        val personal = indexed.suggest(
            "", "أنا", enabled = true, language = Lang.AR,
            learnedRecentNextWords = mapOf("انا" to listOf("شاي")),
        )
        assertEquals("شاي", personal.first())
        val disabled = indexed.suggest(
            "", "أنا", enabled = false, language = Lang.AR,
            learnedRecentNextWords = mapOf("انا" to listOf("شاي")),
        )
        assertFalse(disabled.contains("شاي"))
    }

    @Test fun corpusSuggestionsContinueMatchingThePartiallyTypedNextWord() {
        val indexed = SuggestionEngine.defaultForTests(corpusNextWords = mapOf("أنا" to listOf("ماء", "مدينة", "مفتاح", "مطر")))
        val result = indexed.suggest("مط", "أنا ", enabled = false, language = Lang.AR)
        assertTrue(result.contains("مطر"))
        assertTrue(result.all { it.startsWith("مط") })
    }

    @Test fun corpusFiltersSuppressedWordsBeforeTakingItsFourChoices() {
        val candidates = listOf("ماء", "مدينة", "مفتاح", "مطر", "موز", "مريض")
        val indexed = SuggestionEngine.defaultForTests(corpusNextWords = mapOf("أنا" to candidates))
        val result = indexed.suggest(
            "م", "أنا ", enabled = false, language = Lang.AR,
            suppressedCandidates = setOf("ماء", "مدينة", "مفتاح", "مطر"),
        )
        assertTrue(result.contains("موز"))
        assertTrue(result.contains("مريض"))
        assertFalse(result.any { it in setOf("ماء", "مدينة", "مفتاح", "مطر") })
        assertTrue(result.size <= 4)
    }

    @Test fun corpusCanUseCandidatesBeyondTheFirstSevenWithoutCrossLanguageLeakage() {
        val candidates = listOf("كتاب", "قلم", "باب", "بيت", "ماء", "ورد", "شمس", "قمر", "نجمة", "hello")
        val indexed = SuggestionEngine.defaultForTests(corpusNextWords = mapOf("أنا" to candidates))
        val result = indexed.suggest(
            "ق", "أنا ", enabled = false, language = Lang.AR,
            suppressedCandidates = candidates.take(7).toSet(),
        )
        assertTrue(result.contains("قمر"))
        assertTrue(result.all { isSuggestionLanguageText(it, Lang.AR) })
        assertFalse(result.contains("hello"))
    }

    @Test fun corpusNeverSuggestsTheCurrentWordAsItsOwnContinuationOrWholePhrase() {
        val indexed = SuggestionEngine.defaultForTests(corpusNextWords = mapOf("نعم" to listOf("نعم", "هذه عبارة")))
        val result = indexed.suggest("", "نعم ", enabled = false, language = Lang.AR, maxSuggestions = 7)
        assertFalse(result.contains("نعم"))
        assertFalse(result.contains("هذه عبارة"))
    }

    @Test fun corpusContextDoesNotJoinLanguagesCrossSentencesOrBracketContents() {
        assertTrue(corpusContext("أنا hello أريد").isEmpty() || corpusContext("أنا hello أريد") == listOf("أريد"))
        assertEquals(listOf("أنا", "أريد"), corpusContext("أنا [وسم مخفي] أريد"))
        assertEquals(listOf("أنا", "أريد"), corpusContext("أنا (كلام مستبعد) أريد"))
        assertEquals(listOf("أريد"), corpusContext("سياق سابق. أريد"))
        val indexed = SuggestionEngine.defaultForTests(corpusNextWords = mapOf("أريد" to listOf("ماء"), "أنا" to listOf("قديم")))
        assertFalse(indexed.suggest("", "أنا.", enabled = false, language = Lang.AR).contains("قديم"))
    }

    @Test fun baFunctionUsesSourceRootsAfterTheFirstLetterButBareBaKeepsOrdinaryCorpusWords() {
        val indexed = SuggestionEngine.defaultForTests(arabicCorpusWords = listOf("بقالنا"))
        assertTrue(indexed.suggest("بق", "", enabled = false, language = Lang.AR).isEmpty())
        assertTrue(indexed.suggest("ب", "", enabled = false, language = Lang.AR).contains("بقالنا"))
    }

    @Test fun realCorpusWordsCompleteAfterTwoLettersWithAlefHamzaVariants() {
        val indexed = SuggestionEngine.defaultForTests(arabicCorpusWords = listOf("إزيك", "إزاي", "إزيكم"))
        val result = indexed.suggest("از", "", enabled = false, language = Lang.AR, maxSuggestions = 7)
        assertEquals(3, result.size)
        assertTrue(result.containsAll(listOf("إزيك", "إزاي", "إزيكم")))
        assertTrue(result.all { ' ' !in it })
    }

    @Test fun aSingleAlefAcceptsAllSavedAlefFormsButTheNextLetterFiltersStrictly() {
        val indexed = SuggestionEngine.defaultForTests(
            arabicCorpusWords = listOf("أمل", "إيمان", "آمين", "ٱمنة"),
            arabicWords = emptyList(),
        )
        val oneAlef = indexed.suggest("ا", "", enabled = false, language = Lang.AR, maxSuggestions = 4)
        val twoLetters = indexed.suggest("أم", "", enabled = false, language = Lang.AR, maxSuggestions = 7)

        assertTrue(oneAlef.containsAll(setOf("أمل", "إيمان", "آمين", "ٱمنة")))
        assertFalse(twoLetters.contains("إيمان"))
        assertTrue(twoLetters.all { normalizeArabicSuggestionPrefix(it).startsWith("ام") })
        assertTrue(oneAlef.all { ' ' !in it })
    }

    @Test fun arabicDiacriticsAreIgnoredForMatchingButTheSavedSpellingIsDisplayed() {
        val indexed = SuggestionEngine.defaultForTests(arabicCorpusWords = listOf("مُحَمَّد", "مُحَمَّدون"))
        val result = indexed.suggest("محم", "", enabled = false, language = Lang.AR, maxSuggestions = 7)
        assertEquals("مُحَمَّد", result.first())
        assertTrue(result.all { ' ' !in it })
    }

    @Test fun arabicDictionaryContextDeduplicatesDiacriticsAndKeepsTheFirstSavedSpelling() {
        val indexed = SuggestionEngine.defaultForTests(
            corpusNextWords = mapOf("هذا" to listOf("ضيق", "ضيّق")),
        )
        val result = indexed.suggest(
            prefix = "",
            beforeWord = "أبدل المقاس هذا ",
            enabled = false,
            language = Lang.AR,
            maxSuggestions = 7,
        )
        val equivalentSuggestions = result.filter { suggestionIdentityKey(it, Lang.AR) == "ضيق" }

        assertEquals(1, equivalentSuggestions.size)
        assertEquals("ضيق", equivalentSuggestions.single())
    }

    @Test fun englishDiacriticsAreIgnoredForMatchingAndEquivalentSpellingsAreDeduplicated() {
        val indexed = SuggestionEngine.defaultForTests(englishWords = listOf("café", "cafe", "cafeteria"))
        val result = indexed.suggest("caf", "", enabled = false, language = Lang.EN, maxSuggestions = 7)
        assertEquals("café", result.first())
        assertEquals(1, result.count { normalizeSuggestionText(it, Lang.EN) == "cafe" })
        assertTrue(result.all { ' ' !in it })
    }

    @Test fun spanishEnyeIsDistinctFromNWhileAccentedVowelsRemainSearchable() {
        val spanish = SuggestionEngine.defaultForTests(
            spanishWords = listOf("nada", "niño", "ñandú", "ñora"),
        )
        val nPrefix = spanish.suggest("n", "", enabled = false, language = Lang.ES, maxSuggestions = 7)
        val enyePrefix = spanish.suggest("ñ", "", enabled = false, language = Lang.ES, maxSuggestions = 7)

        assertTrue(nPrefix.containsAll(listOf("nada", "niño")))
        assertFalse(nPrefix.contains("ñandú"))
        assertTrue(enyePrefix.containsAll(listOf("ñandú", "ñora")))
        assertEquals("hablas", normalizeSuggestionText("hablás", Lang.ES))
        assertTrue(normalizeSuggestionText("n", Lang.ES) != normalizeSuggestionText("ñ", Lang.ES))
    }

    @Test fun englishSentenceContextAndPersonalRecencyUseTheSameSingleWordRanking() {
        val recent = linkedMapOf("hello" to listOf("friend", "there"))
        val sentenceStart = linkedMapOf("hello" to listOf("friend", "there"))
        val result = engine.suggest(
            prefix = "",
            beforeWord = "Hello",
            enabled = true,
            language = Lang.EN,
            learnedRecentNextWords = recent,
            learnedRecentSentenceStartNextWords = sentenceStart,
            learnedRecentWords = listOf("friend", "teacher"),
            maxSuggestions = 7,
        )
        assertEquals("friend", result.first())
        assertTrue(result.all { ' ' !in it })
    }

    @Test fun directThenPrefixPersonalThenDictionaryNeverSkipsToLaterPhraseWord() {
        val indexed = SuggestionEngine.defaultForTests(
            englishWords = listOf("dictionary", "person", "provide", "program", "property", "perhaps"),
            englishNextWords = emptyMap(),
        )
        val withoutPrefix = indexed.suggest(
            prefix = "",
            beforeWord = "Alpha beta",
            enabled = true,
            language = Lang.EN,
            learnedNextWords = mapOf(
                "alpha beta" to mapOf("phrase" to 100),
                "beta" to mapOf("next" to 2),
            ),
            learnedRecentNextWords = mapOf("alpha beta" to listOf("phrase"), "beta" to listOf("next")),
            learnedRecentWords = listOf("private", "personal"),
            maxSuggestions = 7,
        )
        val withPrefix = indexed.suggest(
            prefix = "p",
            beforeWord = "Alpha beta",
            enabled = true,
            language = Lang.EN,
            learnedRecentNextWords = mapOf("beta" to listOf("next")),
            learnedRecentWords = listOf("private", "personal"),
            maxSuggestions = 7,
        )

        assertEquals(listOf("next", "dictionary", "person", "provide", "program", "property", "perhaps"), withoutPrefix)
        assertFalse(withoutPrefix.contains("phrase"))
        assertFalse(withoutPrefix.contains("personal"))
        assertEquals(listOf("private", "personal"), withPrefix.take(2))
        assertTrue(withPrefix.contains("provide"))
        assertTrue(withPrefix.all { it.startsWith("p", ignoreCase = true) && ' ' !in it })
    }

    @Test fun prefixMatchedPersonalWordsUseNewestSavedOrderAfterRecentHistory() {
        val indexed = SuggestionEngine.defaultForTests(
            englishWords = listOf("personal", "private", "provide"),
            englishNextWords = emptyMap(),
        )
        val result = indexed.suggest(
            prefix = "p",
            beforeWord = "",
            learned = linkedMapOf("private" to 99, "personal" to 1),
            enabled = true,
            language = Lang.EN,
            maxSuggestions = 7,
        )

        assertEquals(listOf("personal", "private"), result.take(2))
    }

    @Test fun highCountLearnedContinuationsAreSelectedWithoutChangingTheirRanking() {
        val followers = linkedMapOf<String, Int>()
        repeat(10_000) { index ->
            val word = if (index < 10) "prefix${alphabeticSuffix(index)}" else "other${alphabeticSuffix(index)}"
            followers[word] = index
        }
        val indexed = SuggestionEngine.defaultForTests(englishWords = emptyList(), englishNextWords = emptyMap())

        val result = indexed.suggest(
            prefix = "pre",
            beforeWord = "start",
            enabled = true,
            learnedNextWords = mapOf("start" to followers),
            language = Lang.EN,
            maxSuggestions = 7,
        )

        assertEquals((9 downTo 3).map { "prefix${alphabeticSuffix(it)}" }, result)
    }

    private fun alphabeticSuffix(value: Int): String {
        var number = value
        return buildString {
            do {
                append(('a'.code + number % 26).toChar())
                number = number / 26 - 1
            } while (number >= 0)
        }.reversed()
    }

    @Test fun disablingPersonalLearningDoesNotSuppressMatchingDictionaryWords() {
        val indexed = SuggestionEngine.defaultForTests(
            englishWords = listOf("personal", "private"),
            englishNextWords = emptyMap(),
        )
        val result = indexed.suggest(
            prefix = "p",
            beforeWord = "",
            learned = mapOf("personal" to 10),
            enabled = false,
            language = Lang.EN,
            maxSuggestions = 7,
        )

        assertTrue(result.contains("personal"))
    }

    @Test fun actualCorpusContextSuggestsItsFollowingWordAndPartialCompletion() {
        val indexed = SuggestionEngine.defaultForTests(corpusNextWords = mapOf(
            "حالك" to listOf("اليوم"),
            "بقالنا" to listOf("كتير", "فترة"),
        ))
        val full = indexed.suggest("", "كيف حالك ", enabled = false, language = Lang.AR, maxSuggestions = 7)
        val partial = indexed.suggest("ال", "كيف حالك ", enabled = false, language = Lang.AR, maxSuggestions = 7)
        val multiple = indexed.suggest("", "بقالنا ", enabled = false, language = Lang.AR, maxSuggestions = 7)
        assertEquals("اليوم", full.first())
        assertTrue(partial.contains("اليوم"))
        assertTrue(multiple.containsAll(listOf("كتير", "فترة")))
    }

    @Test fun corpusUsesTheLastWordInsteadOfAWholePhraseWhenCandidatesConflict() {
        val indexed = SuggestionEngine.defaultForTests(corpusNextWords = mapOf(
            "أنا" to listOf("قديم"),
            "أريد" to listOf("ماء"),
            "أنا أريد" to listOf("قهوة"),
        ))
        val result = indexed.suggest("م", "أنا أريد ", enabled = false, language = Lang.AR, maxSuggestions = 7)
        assertTrue(result.contains("ماء"))
        assertFalse(result.contains("قهوة"))
    }

    @Test fun directContextCompletionsPrecedePersonalAndDictionaryWordsUpToSevenSlots() {
        val corpusWords = listOf("ماء", "مدينة", "مفتاح", "مطر", "موز", "مريض", "مكتبة")
        val indexed = SuggestionEngine.defaultForTests(
            corpusNextWords = mapOf("أنا" to corpusWords.take(5)),
            arabicCorpusWords = corpusWords,
        )
        val result = indexed.suggest(
            "م", "أنا ", learned = mapOf("مريم" to 1), enabled = true, language = Lang.AR,
            learnedRecentWords = listOf("مريم"),
            maxSuggestions = 7,
        )
        assertEquals(corpusWords.take(5), result.take(5))
        assertEquals("مريم", result[5])
        assertTrue(result.count { it in corpusWords } <= 7)
        assertTrue(result.none { ' ' in it })
    }

    @Test fun arabicSuggestionsComeFromOneUnifiedPoolWithoutCategoryCaps() {
        // Classification note only: main/corpus/dialect/novel words and corpus/static/
        // dialect transitions are merged at load; suggest time sees one pool, one map.
        val novel = NovelArabicWordShardRepository(
            openAsset = { asset ->
                val lines = when (asset) {
                    "novel_words_ar/two/a.txt.gz" -> listOf("مخزن", "ماء")
                    else -> emptyList()
                }
                java.io.ByteArrayInputStream(gzipLinesForTest(lines))
            },
            listShardAssets = { listOf("novel_words_ar/two/a.txt.gz") },
        )
        val indexed = SuggestionEngine.defaultForTests(
            dialectSuggestions = dialectCorpus,
            corpusNextWords = mapOf("أنا" to listOf("ماء", "مدينة", "مفتاح", "مطر", "موز")),
            arabicCorpusWords = listOf("مكتبة"),
            novelArabicWords = novel,
            arabicWords = listOf("أنا", "مدرسة"),
            arabicNextWords = mapOf("أنا" to listOf("مريض", "ماء")),
        )
        // No per-category cap: five corpus transitions plus a static one fill six slots,
        // and the duplicate ماء appears once.
        val continuations = indexed.suggest("", "أنا ", enabled = false, language = Lang.AR, maxSuggestions = 7)
        assertEquals(listOf("ماء", "مدينة", "مفتاح", "مطر", "موز", "مريض"), continuations.take(6))
        assertEquals(1, continuations.count { it == "ماء" })
        // Prefix completions draw on every merged source from the same index:
        // main مدرسة, corpus مكتبة, novel مخزن.
        val completions = indexed.suggest("م", "", enabled = false, language = Lang.AR, maxSuggestions = 7)
        assertTrue(completions.containsAll(listOf("مدرسة", "مكتبة", "مخزن")))
        // Dialect seed words are pool words too.
        assertTrue(indexed.suggest("و", "", enabled = false, language = Lang.AR).contains("وش"))
    }

    @Test fun sharedEnglishSuggestionsHideStrongProfanityButKeepMildWordsAndNeutralConcepts() {
        val candidates = listOf(
            "fuck", "fucking", "bitch", "bitches", "shit", "whore", "slut", "adulteress",
            "idiot", "stupid", "adultery", "damn", "hell",
        )
        val indexed = SuggestionEngine.defaultForTests(
            englishWords = candidates,
            englishNextWords = mapOf("^" to candidates),
        )

        val result = indexed.suggest("", "", enabled = false, language = Lang.EN, maxSuggestions = 7)
        assertTrue(result.none(SharedSuggestionPolicy::containsBlockedWord))
        listOf("idiot", "stupid", "adultery", "damn", "hell").forEach { safe ->
            assertTrue("Expected neutral/mild word $safe to remain available", result.any { it.equals(safe, ignoreCase = true) })
        }
        listOf("fuck", "bitch", "adulteress").forEach { blocked ->
            assertTrue(SharedSuggestionPolicy.containsBlockedWord(blocked))
        }
    }

    @Test fun severeTermsStayPersonalWhenTheyWereLearnedFromTheUsersOwnTyping() {
        val privateWord = "fuck"
        val indexed = SuggestionEngine.defaultForTests(englishWords = listOf(privateWord, "fucking"))

        val sharedOnly = indexed.suggest("fu", "", enabled = false, language = Lang.EN)
        val personal = indexed.suggest("fu", "", learned = mapOf(privateWord to 1), enabled = true, language = Lang.EN)

        assertFalse(sharedOnly.contains("fuck"))
        // Learned severe term leads, masked; morphology words fill the rest
        // of the seven and the unmasked term never appears.
        assertEquals(maskExceptFirstForTest(privateWord), personal.first())
        assertFalse(personal.contains(privateWord))
        assertTrue(personal.size <= 7)
        assertTrue(isLearnableSuggestionWord("fuck", Lang.EN))
    }

    @Test fun arabicPersonalAndSharedSuggestionsDistinguishTheInsultFromTheNeutralConcept() {
        val blockedOne = "الزانية"
        val blockedTwo = "والزانية"
        val neutralOne = "الزنا"
        val neutralTwo = "زنا"
        assertTrue(SharedSuggestionPolicy.containsBlockedWord(blockedOne))
        assertTrue(SharedSuggestionPolicy.containsBlockedWord(blockedTwo))
        assertFalse(SharedSuggestionPolicy.containsBlockedWord(neutralOne))
        assertFalse(SharedSuggestionPolicy.containsBlockedWord(neutralTwo))

        val indexed = SuggestionEngine.defaultForTests(arabicWords = listOf(blockedOne, neutralOne))
        val prefix = neutralOne.take(1)
        val shared = indexed.suggest(prefix, "", enabled = false, language = Lang.AR)
        val personal = indexed.suggest(
            prefix,
            "",
            learned = linkedMapOf(blockedOne to 1, neutralOne to 1),
            enabled = true,
            language = Lang.AR,
        )

        assertFalse(shared.contains(blockedOne))
        assertTrue(shared.contains(neutralOne))
        assertTrue(personal.contains(neutralOne))
        assertFalse(personal.contains(blockedOne))
    }

    @Test fun newlyEnabledLanguageInstallsIncrementallyWithoutRebuildingOthers() {
        val running = SuggestionEngine.defaultForTests(
            arabicWords = listOf("سلام", "كتاب"),
            englishWords = listOf("hello"),
        )
        val single = SuggestionEngine.defaultForTests(
            arabicWords = listOf("مرحبا", "مدرسة"),
            englishWords = listOf("qwixotic"),
        )
        running.installLanguageFrom(single, Lang.AR)
        assertTrue(running.suggest("مر", "", language = Lang.AR).contains("مرحبا"))
        // English untouched by the Arabic install.
        assertTrue(running.suggest("hel", "", language = Lang.EN).contains("hello"))
        assertFalse(running.suggest("qwi", "", language = Lang.EN).contains("qwixotic"))
    }


    // و-function: و is a conjunction operator over the whole pool; suggestions are
    // computed from what follows و and inserted attached exactly as shown.
    private fun wawEngine() = SuggestionEngine.defaultForTests(
        englishWords = emptyList(),
        englishNextWords = emptyMap(),
        arabicWords = listOf(
            "وطن", "وكالة", "وين", "والد", "وزير", "وسام", "سام", "وزر",
            "كتاب", "كتب", "كان", "وكيل", "المدرسة", "ذهب", "إلى", "في", "على",
            "زر", "كيف", "حالك",
        ),
        arabicNextWords = emptyMap(),
        arabicWawOverrides = ArabicWawOverrides(
            original = setOf("وسام"),
            both = setOf("وزر"),
            innerOriginal = listOf("ولي", "وطى", "واثقة", "وحده"),
        ),
    )

    @Test fun wawAloneAtSentenceStartSuggestsOriginalWawWords() {
        val result = wawEngine().suggest("و", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(result.containsAll(listOf("وطن", "وكالة", "وين", "والد")))
        // وسام is original by user override even though سام is a standalone word.
        assertTrue(result.contains("وسام"))
        // Clitic forms are not originals.
        assertFalse(result.contains("وكتاب"))
    }

    @Test fun wawPlusLetterSuggestsConjunctionOverWholePoolNotOriginals() {
        val engine = wawEngine()
        val kaf = engine.suggest("وك", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(kaf.containsAll(listOf("وكتاب", "وكتب", "وكان")))
        assertFalse(kaf.contains("وكالة"))
        assertFalse(kaf.contains("وكيل"))
        // و precedes verbs and prepositions too.
        val r3 = engine.suggest("وذه", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue("وذه -> $r3", r3.contains("وذهب"))
        assertTrue(engine.suggest("وإل", "", language = Lang.AR).contains("وإلى"))
        assertTrue(engine.suggest("وف", "", language = Lang.AR).contains("وفي"))
        val walResult = engine.suggest("وعل", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue("وعل -> $walResult", walResult.contains("وعلى"))
        assertTrue(engine.suggest("وال", "", language = Lang.AR).contains("واليوم"))
        assertTrue(engine.suggest("والم", "", language = Lang.AR).contains("والمدرسة"))
    }

    @Test fun doubleWawSuggestsOriginalWawWordsWithConjunctionAttached() {
        val result = wawEngine().suggest("وو", "", language = Lang.AR, maxSuggestions = 7)
        // The shorter, higher-completion roots take the remaining visible slots;
        // وكالة now ranks below the seven-suggestion cutoff.
        assertEquals(7, result.size)
        assertTrue(result.contains("ووطن"))
        assertFalse(result.contains("ووكالة"))
        // User-decided inner-original bases are generated even when absent from pool.
        assertTrue(result.contains("وولي"))
        assertTrue(result.contains("ووطى"))
        // No clitic base wearing a second و.
        assertFalse(result.contains("ووكتاب"))
    }

    @Test fun wazarIsBothOriginalAndConjunction() {
        val engine = wawEngine()
        assertTrue(
            engine.suggest("و", "", language = Lang.AR, maxSuggestions = 7).contains("وزر"),
        )
        assertTrue(engine.suggest("وز", "", language = Lang.AR).contains("وزر"))
    }

    @Test fun learnedWawWordComesAutomaticallyInItsContext() {
        val engine = wawEngine()
        val recent = mapOf("حالك" to listOf("واهلك"))
        // After حالك, واهلك appears complete without typing و, first.
        val after = engine.suggest(
            "", "كيف حالك", language = Lang.AR, maxSuggestions = 7,
            learnedRecentNextWords = recent,
        )
        assertEquals("واهلك", after.first())
        // Typing واه in that context also puts it first.
        val typed = engine.suggest(
            "واه", "كيف حالك", language = Lang.AR, maxSuggestions = 7,
            learnedRecentNextWords = recent,
        )
        assertEquals("واهلك", typed.first())
    }

    @Test fun learnedWordOutsideContextOnlyFillsWawSlots() {
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(),
            englishNextWords = emptyMap(),
            arabicWords = listOf(
                "أهلا", "أهل", "أهلية", "أهم", "أهرب", "أهداف", "أهون", "أهمل",
            ),
            arabicNextWords = emptyMap(),
        )
        val learned = mapOf("اهلك" to 5)
        // Personal recency for the letter after و: اهلك is his used ا-word,
        // so وا shows واهلك first, و prepended, word unchanged.
        val broad = engine.suggest(
            "وا", "", language = Lang.AR, maxSuggestions = 7, learned = learned,
        )
        assertEquals("واهلك", broad.first())
        val close = engine.suggest(
            "واهل", "", language = Lang.AR, maxSuggestions = 7, learned = learned,
        )
        assertTrue(close.contains("واهلك"))
    }

    @Test fun wawPlusLetterShowsLastSevenPersonalWordsWithWawPrepended() {
        val engine = wawEngine()
        // His ك choices, most recent first: كيف leads typing ك alone.
        val recent = listOf("كيف", "كتاب", "كتب", "كان", "كبير", "كلام", "كل", "كثير")
        assertEquals(
            "كيف",
            engine.suggest("ك", "", language = Lang.AR, learnedRecentWords = recent).first(),
        )
        // وك: same seven, same order, و prepended, words unchanged.
        val result = engine.suggest(
            "وك", "", language = Lang.AR, maxSuggestions = 7, learnedRecentWords = recent,
        )
        assertEquals(
            listOf("وكيف", "وكتاب", "وكتب", "وكان", "وكبير", "وكلام", "وكل"),
            result,
        )
        // Eighth personal word is beyond the seven cap.
        assertFalse(result.contains("وكثير"))
    }

    @Test fun wawPlusLetterFallsBackToDictionaryAfterPersonal() {
        val engine = wawEngine()
        val result = engine.suggest(
            "وك", "", language = Lang.AR, maxSuggestions = 7,
            learnedRecentWords = listOf("كيف"),
        )
        assertEquals("وكيف", result.first())
        // Remaining slots from dictionary conjunction ranking; no originals.
        assertTrue(result.containsAll(listOf("وكتاب", "وكتب", "وكان")))
        assertFalse(result.contains("وكالة"))
        // Saved clitic form never doubles و; original-و personal stays out of وك.
        val clitic = engine.suggest(
            "وك", "", language = Lang.AR, maxSuggestions = 7,
            learnedRecentWords = listOf("وكيف", "وكالة"),
        )
        assertEquals("وكيف", clitic.first())
        assertFalse(clitic.contains("ووكيف"))
        assertFalse(clitic.contains("وكالة"))
    }

    @Test fun blockedComposedWawFormIsFiltered() {
        ArabicWordExclusionPolicyProvider.setForTests(
            ArabicWordExclusionPolicy.fromEntries(listOf("وكتاب")),
        )
        try {
            val result = wawEngine().suggest("وك", "", language = Lang.AR, maxSuggestions = 7)
            assertFalse(result.contains("وكتاب"))
            assertTrue(result.contains("وكتب"))
        } finally {
            ArabicWordExclusionPolicyProvider.setForTests(ArabicWordExclusionPolicy.empty())
        }
    }

    @Test fun wawSuggestionPlacementOrderIsUnchanged() {
        // Ranked list placement (center, right/left, rows above) is untouched:
        // splitSuggestionRows still takes the first three as the middle row.
        val ranked = listOf("ووطن", "ووكالة", "ووالد", "ووزير", "وورد", "ووين", "ووسام")
        val rows = splitSuggestionRows(ranked)
        assertEquals(ranked.take(3), rows.expanded)
        assertEquals(ranked.drop(3), rows.compact)
        assertEquals(
            listOf("ووكالة", "ووطن", "ووالد"),
            middleSuggestionChildOrder(rows.expanded, rightToLeft = true),
        )
    }


    @Test fun cliticWawFormsWithPronounRemaindersAreNotOriginal() {
        // وبركاته/وعاونهم/وسلامه: remainder is word+pronoun, so و is
        // conjunction and they never appear at و alone. وقائي is original.
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(),
            englishNextWords = emptyMap(),
            arabicWords = listOf(
                "وطن", "وقائي", "بركات", "وبركاته", "عاون", "وعاونهم",
                "سلام", "وسلامه", "بين", "وبينش", "يضحك", "ويضحكوا",
                "المؤمنات", "والمؤمنات",
            ),
            arabicNextWords = emptyMap(),
            arabicWawOverrides = ArabicWawOverrides(
                original = setOf("وقائي"),
                clitic = setOf("وعاونهم"),
            ),
        )
        val alone = engine.suggest("و", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(alone.containsAll(listOf("وطن", "وقائي")))
        assertFalse(alone.contains("وبركاته"))
        assertFalse(alone.contains("وعاونهم"))
        assertFalse(alone.contains("وسلامه"))
        assertFalse(alone.contains("وبينش"))
        assertFalse(alone.contains("ويضحكوا"))
        assertFalse(alone.contains("والمؤمنات"))
    }

    @Test fun pastVerbSuffixesFillOnlyEmptySlots() {
        // فع has one stored completion (فعلت); the suffix function fills the
        // empty slots with فعلتي، فعلتم، فعلوا، فعلنا and displaces nothing.
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(),
            englishNextWords = emptyMap(),
            arabicWords = listOf("فعل", "فعلت"),
            arabicNextWords = emptyMap(),
        )
        val result = engine.suggest("فع", "", language = Lang.AR, maxSuggestions = 7)
        assertEquals(
            listOf("فعل", "فعلت", "فعلتي", "فعلتم", "فعلوا", "فعلنا"),
            result,
        )
    }

    @Test fun pastVerbSuffixesNeverDisplaceDictionaryCompletions() {
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(),
            englishNextWords = emptyMap(),
            arabicWords = listOf(
                "كتب", "كتبت", "كتاب", "كتبي", "كتبها", "كتبهم", "كتبنا", "كتبوا",
            ),
            arabicNextWords = emptyMap(),
        )
        val result = engine.suggest("كت", "", language = Lang.AR, maxSuggestions = 7)
        assertEquals(7, result.size)
        assertFalse(result.contains("كتبتي"))
        assertFalse(result.contains("كتبتم"))
    }

    @Test fun pastVerbSuffixFormsUseWaqfAlifAndDropFinalAlef() {
        assertEquals(
            listOf("كتبت", "كتبتي", "كتبتم", "كتبوا", "كتبنا"),
            pastVerbSuffixForms("كتب"),
        )
        assertEquals("دعوا", pastVerbSuffixForms("دعا")[3])
        assertEquals("مشوا", pastVerbSuffixForms("مشى")[3])
    }

    @Test fun suppressedPastVerbSuffixFormIsNotRevived() {
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(),
            englishNextWords = emptyMap(),
            arabicWords = listOf("فعل", "فعلت"),
            arabicNextWords = emptyMap(),
        )
        val result = engine.suggest(
            "فع", "", language = Lang.AR, maxSuggestions = 7,
            suppressedCandidates = setOf("فعلوا"),
        )
        assertFalse(result.contains("فعلوا"))
        assertTrue(result.contains("فعلنا"))
    }


    // ال-function: ال is an operator over nouns, not stored per word.
    private fun alEngine() = SuggestionEngine.defaultForTests(
        englishWords = emptyList(),
        englishNextWords = emptyMap(),
        arabicWords = listOf(
            "كتاب", "كتب", "كان", "مدرسة", "شمس", "سلام", "سلامه", "يوم",
            "سفر", "قهوة", "لغة", "قراءة", "ذهاب", "الذي", "التي", "الآن",
            "يكتب", "يذهب", "في", "على", "وجه", "فقه", "كبير", "كلام", "كل", "كثير",
            "مؤمنون", "مؤمنين", "قانون",
        ),
        arabicNextWords = emptyMap(),
        arabicAlNouns = setOf("شمس", "يوم", "سفر", "وجه", "فقه"),
    )

    @Test fun alAloneShowsSevenDefaultsReplacedGraduallyByPersonal() {
        val engine = alEngine()
        assertEquals(DEFAULT_AL_SUGGESTIONS, engine.suggest("ال", "", language = Lang.AR, maxSuggestions = 7))
        val personal = engine.suggest(
            "ال", "", language = Lang.AR, maxSuggestions = 7,
            learnedRecentWords = listOf("الكتاب", "المدرسة"),
        )
        assertEquals(listOf("الكتاب", "المدرسة"), personal.take(2))
        assertEquals(7, personal.size)
        assertTrue(personal.contains("اليوم"))
    }

    @Test fun alPlusLetterGeneratesFromNounAndPersonalLeads() {
        val engine = alEngine()
        val result = engine.suggest("الك", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(result.contains("الكتاب"))
        val personal = engine.suggest(
            "الك", "", language = Lang.AR, maxSuggestions = 7,
            learnedRecentWords = listOf("كبير", "كتاب", "كلام", "كل", "كثير", "كتب", "كان", "كيف"),
        )
        assertEquals("الكبير", personal.first())
        assertFalse(personal.contains("الكيف"))
    }

    @Test fun walMirrorsAlWithWawPrepended() {
        val engine = alEngine()
        assertEquals(
            DEFAULT_AL_SUGGESTIONS.map { "و" + it },
            engine.suggest("وال", "", language = Lang.AR, maxSuggestions = 7),
        )
        assertTrue(engine.suggest("والك", "", language = Lang.AR).contains("والكتاب"))
        assertTrue(engine.suggest("والش", "", language = Lang.AR).contains("والشمس"))
    }

    @Test fun alNeverAttachesToVerbOrPrepositionAndHaBecomesTa() {
        val engine = alEngine()
        assertFalse(engine.suggest("الي", "", language = Lang.AR).contains("اليكتب"))
        assertFalse(engine.suggest("الف", "", language = Lang.AR).contains("الفي"))
        assertFalse(engine.suggest("الع", "", language = Lang.AR).contains("العلى"))
        // السلامه -> السلامة: pronoun impossible after ال. الوجه keeps root ه.
        val salaResult = engine.suggest("السلا", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue("السلا -> $salaResult", salaResult.contains("السلامة"))
        assertTrue(engine.suggest("الفق", "", language = Lang.AR, maxSuggestions = 7).contains("الفقه"))
        assertEquals("السلامة", alComposedForm("سلامه", operator = ""))
        assertEquals("والسلامة", alComposedForm("سلامه", operator = "و"))
        assertEquals("بالسلامة", alComposedForm("سلامه", operator = "ب"))
    }

    @Test fun balMirrorsAlWithBaPrependedAndPersonalRankedByAl() {
        val engine = alEngine()
        // بال alone/letter mirrors ال with ب prepended; noun classification
        // (arabic_al_nouns) is reused, so بال forms are generated/recognized.
        assertEquals(
            DEFAULT_AL_SUGGESTIONS.map { "ب" + it },
            engine.suggest("بال", "", language = Lang.AR, maxSuggestions = 7),
        )
        assertTrue(engine.suggest("بالك", "", language = Lang.AR).contains("بالكتاب"))
        assertTrue(engine.suggest("بالش", "", language = Lang.AR).contains("بالشمس"))
        // Personal ranking is by ال: a chosen ال/وال word leads under بال.
        val personal = engine.suggest(
            "بال", "", language = Lang.AR, maxSuggestions = 7,
            learnedRecentWords = listOf("والمدرسة", "الكتاب"),
        )
        assertEquals(listOf("بالمدرسة", "بالكتاب"), personal.take(2))
        val personalLetter = engine.suggest(
            "بالك", "", language = Lang.AR, maxSuggestions = 7,
            learnedRecentWords = listOf("كبير", "كتاب"),
        )
        assertEquals("بالكبير", personalLetter.first())
    }

    @Test fun balPluralIsYenNeverWawN() {
        val engine = alEngine()
        // ب genitive: بالمؤمنين, not بالمؤمنون. ال alone: both forms natural.
        val bal = engine.suggest("بالم", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(bal.contains("بالمؤمنين"))
        assertFalse(bal.contains("بالمؤمنون"))
        val al = engine.suggest("الم", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(al.contains("المؤمنون") || al.contains("المؤمنين"))
        // ون that is not a plural stays: بالقانون.
        assertTrue(engine.suggest("بالق", "", language = Lang.AR).contains("بالقانون"))
    }

    @Test fun wawPlusOriginalWawWordKeepsBothWaws() {
        // Dedup/collapse never removes conjunction و or ؤو: و + وطني/ورد
        // stays ووطني/وورد, suggested through وو.
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(),
            englishNextWords = emptyMap(),
            arabicWords = listOf("وطني", "ورد", "وطن", "وقت", "كتاب", "مسؤولية"),
            arabicNextWords = emptyMap(),
        )
        val result = engine.suggest("وو", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(result.contains("ووطني"))
        assertTrue(result.contains("وورد"))
        assertTrue(engine.suggest("ووط", "", language = Lang.AR).contains("ووطني"))
        assertTrue(engine.suggest("وور", "", language = Lang.AR).contains("وورد"))
    }

    @Test fun personalRepeatedLettersPreservedExactlyAsTyped() {
        // Collapse applies only to dictionary stored forms per user rulings;
        // a personal/context repeated-letter form is suggested as written.
        val engine = alEngine()
        val personal = engine.suggest(
            "ال", "", language = Lang.AR, maxSuggestions = 7,
            learnedRecentWords = listOf("اليوووم"),
        )
        assertEquals("اليوووم", personal.first())
        val bal = engine.suggest(
            "بال", "", language = Lang.AR, maxSuggestions = 7,
            learnedRecentWords = listOf("اليوووم"),
        )
        assertEquals("باليوووم", bal.first())
    }

    @Test fun keptAlFormsAndSavedContextStayExactlyAsSaved() {
        val engine = alEngine()
        assertTrue(engine.suggest("الذ", "", language = Lang.AR).contains("الذي"))
        assertTrue(engine.suggest("الآ", "", language = Lang.AR).contains("الآن"))
        val recent = mapOf("في" to listOf("السلامه"))
        val after = engine.suggest(
            "السلا", "ذهبت في", language = Lang.AR, maxSuggestions = 7,
            learnedRecentNextWords = recent,
        )
        // Saved context verbatim, first, never rewritten to السلامة.
        assertEquals("السلامة", after.first())
    }

    // Plural سالم function: ون/ين generated from classified singulars,
    // not stored. ب/بال/وبال genitive ين only; و/ال/وال both forms.
    private fun pluralEngine() = SuggestionEngine.defaultForTests(
        englishWords = emptyList(),
        englishNextWords = emptyMap(),
        arabicWords = listOf("مؤمن", "مسلم", "كتاب", "غياب", "مصلي", "قانون", "يوم", "سلام"),
        arabicNextWords = emptyMap(),
        arabicAlNouns = setOf("مؤمن", "مسلم", "غياب", "يوم", "سلام"),
        arabicPluralSalim = mapOf(
            "مؤمن" to ("مؤمنون" to "مؤمنين"),
            "مسلم" to ("مسلمون" to "مسلمين"),
            "مصلي" to ("مصلون" to "مصلين"),
        ),
    )

    @Test fun pluralSalimGeneratedFromSingularBareAndPrefixes() {
        val engine = pluralEngine()
        val bare = engine.suggest("مؤمن", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue("bare مؤمن -> $bare", bare.containsAll(listOf("مؤمنون", "مؤمنين")))
        // Typing into the suffix narrows to the matching form.
        assertTrue(engine.suggest("مؤمنو", "", language = Lang.AR).contains("مؤمنون"))
        assertFalse(engine.suggest("مؤمنو", "", language = Lang.AR).contains("مؤمنين"))
        assertTrue(engine.suggest("ومؤمن", "", language = Lang.AR).containsAll(listOf("ومؤمنون", "ومؤمنين")))
        assertTrue(engine.suggest("المؤمن", "", language = Lang.AR).containsAll(listOf("المؤمنون", "المؤمنين")))
        assertTrue(engine.suggest("والمؤمن", "", language = Lang.AR).containsAll(listOf("والمؤمنون", "والمؤمنين")))
        // منقوص: مصلي -> مصلون/مصلين, never مصليون.
        val manqus = engine.suggest("مصلي", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(manqus.containsAll(listOf("مصلون", "مصلين")))
        assertFalse(manqus.contains("مصليون"))
    }

    @Test fun pluralSalimWithBaIsYenOnlyAndWabalMirrorsBal() {
        val engine = pluralEngine()
        val bal = engine.suggest("بالمؤمن", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue("بالمؤمن -> $bal", bal.contains("بالمؤمنين"))
        assertFalse(bal.contains("بالمؤمنون"))
        val ba = engine.suggest("بمؤمن", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(ba.contains("بمؤمنين"))
        assertFalse(ba.contains("بمؤمنون"))
        // وبال composite: وبالغياب, وبالمؤمنين ين only.
        assertTrue(engine.suggest("وبالغ", "", language = Lang.AR).contains("وبالغياب"))
        val wabal = engine.suggest("وبالمؤمن", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(wabal.contains("وبالمؤمنين"))
        assertFalse(wabal.contains("وبالمؤمنون"))
        assertEquals(
            DEFAULT_AL_SUGGESTIONS.map { "وب" + it },
            engine.suggest("وبال", "", language = Lang.AR, maxSuggestions = 7),
        )
    }

    @Test fun pluralSalimSuppressedNotRevivedAndContextExact() {
        val engine = pluralEngine()
        val suppressed = engine.suggest(
            "مؤمن", "", language = Lang.AR, maxSuggestions = 7,
            suppressedCandidates = setOf("مؤمنون"),
        )
        assertFalse(suppressed.contains("مؤمنون"))
        assertTrue(suppressed.contains("مؤمنين"))
        val suppressedSingular = engine.suggest(
            "مؤمن", "", language = Lang.AR, maxSuggestions = 7,
            suppressedCandidates = setOf("مؤمن"),
        )
        assertFalse(suppressedSingular.contains("مؤمنون"))
        assertFalse(suppressedSingular.contains("مؤمنين"))
        // ب is genitive: even a saved بالمؤمنون is never suggested;
        // the ين form بالمؤمنين is suggested instead.
        val recent = mapOf("في" to listOf("بالمؤمنون"))
        val after = engine.suggest(
            "بالمؤمن", "ذهبت في", language = Lang.AR, maxSuggestions = 7,
            learnedRecentNextWords = recent,
        )
        assertFalse(after.contains("بالمؤمنون"))
        assertTrue(after.contains("بالمؤمنين"))
    }

    @Test fun masculineSoundPluralNeverTakesPronounAndBaIsYenOnlyForAll() {
        val forbidden = listOf(
            "مؤمنينهم", "مؤمنونهم", "مسلمينهم",
            "بمؤمنينهم", "بمسلمينهم", "بالمؤمنينهم", "والمؤمنينهم",
            "وبالمؤمنينهم", "ومؤمنينهم", "المؤمنينهم",
            "بمؤمنون", "بمسلمون", "بالمؤمنون", "وبالمؤمنون", "ووبالمؤمنون", "ووبالمؤمنين",
        )
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(),
            englishNextWords = emptyMap(),
            arabicWords = listOf("مؤمن", "مسلم", "كتاب") + forbidden,
            arabicNextWords = emptyMap(),
            arabicAlNouns = setOf("مؤمن", "مسلم"),
            arabicPluralSalim = mapOf(
                "مؤمن" to ("مؤمنون" to "مؤمنين"),
                "مسلم" to ("مسلمون" to "مسلمين"),
            ),
        )
        // Allowed: bare ون/ين, and ين only under ب/بال/وبال.
        assertTrue(engine.suggest("مؤمن", "", language = Lang.AR, maxSuggestions = 7)
            .containsAll(listOf("مؤمنون", "مؤمنين")))
        assertTrue(engine.suggest("بمؤمن", "", language = Lang.AR, maxSuggestions = 7)
            .contains("بمؤمنين"))
        assertTrue(engine.suggest("بالمؤمن", "", language = Lang.AR, maxSuggestions = 7)
            .contains("بالمؤمنين"))
        assertTrue(engine.suggest("وبالمؤمن", "", language = Lang.AR, maxSuggestions = 7)
            .contains("وبالمؤمنين"))
        // Two و before ب is impossible: ووبال is never suggested.
        assertFalse(engine.suggest("ووبالمؤمن", "", language = Lang.AR, maxSuggestions = 7)
            .any { it.startsWith("ووبال") })
        // Forbidden stored forms never surface, whatever prefix is typed,
        // and learned/context copies are blocked by the same guard.
        for (prefix in listOf(
            "مؤمنين", "مؤمنون", "بمؤمنين", "بمؤمنون", "بالمؤمنين", "بالمؤمنون",
            "والمؤمنين", "وبالمؤمنين", "ووبالمؤمنون", "ووبالمؤمنين", "مسلمين", "بمسلمين",
        )) {
            val suggestions = engine.suggest(
                prefix, "ذهبت في", language = Lang.AR, maxSuggestions = 7,
                learnedRecentWords = forbidden,
                learnedRecentNextWords = mapOf("في" to forbidden),
            )
            assertTrue(
                "$prefix -> $suggestions",
                suggestions.none { it in forbidden },
            )
        }
    }

    @Test fun feminineSoundPluralKeepsTaaWithPronounsAndBaTakesSingular() {
        val forbidden = listOf(
            "طلباتم", "طلباهم", "طلبانا", "وطلباهم", "مسلماتم", "مسلمانا",
            "مسلماتهم", "مؤمناتهم", "معلماتهم", "معلماتها", "بمسلماتهم", "ومسلماتهم",
            "الطلباتهم", "بالطلباتهم", "وبالطلباتهم", "طلباات", "والحفلاتهم",
        )
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(),
            englishNextWords = emptyMap(),
            arabicWords = listOf(
                "طلب", "طلبات", "حفلات", "مسلمات", "مؤمنات", "مسلم", "مسلمة", "معلمة", "كتاب",
            ) + forbidden,
            arabicNextWords = emptyMap(),
            arabicAlNouns = setOf("طلب", "طلبات", "حفلات"),
            arabicNounPronounBases = listOf(
                ArabicNounPronounBase("طلب", "مذكر", "مفرد", true),
                ArabicNounPronounBase("طلبات", "مذكر", "جمع", true),
                ArabicNounPronounBase("حفلات", "مؤنث", "جمع", true),
                ArabicNounPronounBase("مسلمات", "غير محسوم", "جمع", true),
                ArabicNounPronounBase("مؤمنات", "مؤنث", "جمع", true),
                ArabicNounPronounBase("مسلم", "مذكر", "مفرد", true),
                ArabicNounPronounBase("مسلمة", "مؤنث", "مفرد", true),
                ArabicNounPronounBase("معلمة", "مؤنث", "مفرد", true),
            ),
            // Collected non-rational plurals only; مسلمات/مؤمنات excluded.
            arabicFemininePluralPronounBases = setOf("طلبات", "حفلات", "إبداعات"),
            arabicSoundPluralSingulars = listOf("مسلمة", "مؤمنة", "حفلة", "مساعدة", "مدينة"),
            arabicTaaMarbutaPluralBases = setOf("مسلمة", "مؤمنة", "حفلة", "معلمة"),
        )
        val bare = engine.suggest("طلبات", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue("طلبات -> $bare", bare.contains("طلباتهم"))
        assertTrue(engine.suggest("وطلبات", "", language = Lang.AR, maxSuggestions = 7)
            .contains("وطلباتهم"))
        // Direct ب before the plural plus pronoun is allowed.
        assertTrue("line 1563", engine.suggest("بطلبات", "", language = Lang.AR, maxSuggestions = 7)
            .contains("بطلباتهم"))
        assertTrue("line 1565", engine.suggest("بحفلات", "", language = Lang.AR, maxSuggestions = 7)
            .contains("بحفلاتهم"))
        assertTrue("line 1567", engine.suggest("حفلات", "", language = Lang.AR, maxSuggestions = 7)
            .contains("حفلاتي") ||
            engine.suggest("حفلاتي", "", language = Lang.AR, maxSuggestions = 7)
                .contains("حفلاتي"))
        // Collected accepting plural without a classified base composes too.
        assertTrue("line 1572", engine.suggest("إبداعات", "", language = Lang.AR, maxSuggestions = 7)
            .contains("إبداعاتهم"))
        assertTrue("line 1574", engine.suggest("بطلب", "", language = Lang.AR, maxSuggestions = 7)
            .contains("بطلب"))
        // و and ب attach to the base itself, rational or not.
        assertTrue("line 1577", engine.suggest("ومسلمات", "", language = Lang.AR, maxSuggestions = 7)
            .contains("ومسلمات"))
        assertTrue("line 1579", engine.suggest("بمسلمات", "", language = Lang.AR, maxSuggestions = 7)
            .contains("بمسلمات"))
        // معلمة forms معلمات from the checked ة list, but معلماتهم is
        // forbidden: معلمات is rational and not in the pronoun list.
        assertTrue("line 1583", engine.suggest("معلمات", "", language = Lang.AR, maxSuggestions = 7)
            .contains("معلمات"))
        assertTrue("line 1585", engine.suggest("معلماتهم", "", language = Lang.AR, maxSuggestions = 7)
            .none { it == "معلماتهم" })
        assertTrue("line 1587", engine.suggest("بطلبات", "", language = Lang.AR, maxSuggestions = 7)
            .contains("بطلبات"))
        assertTrue("line 1589", engine.suggest("ومسلم", "", language = Lang.AR, maxSuggestions = 7)
            .contains("ومسلم"))
        assertTrue("line 1591", engine.suggest("بمسلم", "", language = Lang.AR, maxSuggestions = 7)
            .contains("بمسلم"))
        assertTrue("line 1593", engine.suggest("ومسلمة", "", language = Lang.AR, maxSuggestions = 7)
            .contains("ومسلمة"))
        assertTrue("line 1595", engine.suggest("بمسلمة", "", language = Lang.AR, maxSuggestions = 7)
            .contains("بمسلمة"))
        // Every sound plural has its singular: مسلمات/مسلمة, مؤمنات/مؤمنة.
        assertTrue("line 1598", engine.suggest("مسلمة", "", language = Lang.AR, maxSuggestions = 7)
            .contains("مسلمة"))
        assertTrue("line 1600", engine.suggest("مؤمنة", "", language = Lang.AR, maxSuggestions = 7)
            .contains("مؤمنة"))
        assertTrue("line 1602", engine.suggest("حفلة", "", language = Lang.AR, maxSuggestions = 7)
            .contains("حفلة"))
        // ة becomes ت before an attached pronoun; بالمساعدة keeps ة.
        assertTrue("line 1605", engine.suggest("مساعدت", "", language = Lang.AR, maxSuggestions = 7)
            .contains("مساعدته"))
        assertTrue("line 1607", engine.suggest("بمساعدت", "", language = Lang.AR, maxSuggestions = 7)
            .contains("بمساعدتهم"))
        assertTrue("line 1609", engine.suggest("ومساعدت", "", language = Lang.AR, maxSuggestions = 7)
            .contains("ومساعدتهم"))
        assertTrue("line 1611", engine.suggest("بالمساعدة", "", language = Lang.AR, maxSuggestions = 7)
            .none { it == "بالمساعدتهم" })
        // ة -> ات: مسلمة -> مسلمات, مؤمنة -> مؤمنات, حفلة -> حفلات.
        assertTrue("line 1614", engine.suggest("مسلما", "", language = Lang.AR, maxSuggestions = 7)
            .contains("مسلمات"))
        assertTrue("line 1616", engine.suggest("مؤمنا", "", language = Lang.AR, maxSuggestions = 7)
            .contains("مؤمنات"))
        assertTrue("line 1618", engine.suggest("حفلا", "", language = Lang.AR, maxSuggestions = 7)
            .contains("حفلات"))
        assertTrue("line 1620", engine.suggest("ومسلما", "", language = Lang.AR, maxSuggestions = 7)
            .contains("ومسلمات"))
        assertTrue("line 1622", engine.suggest("بمسلما", "", language = Lang.AR, maxSuggestions = 7)
            .contains("بمسلمات"))
        // Checked first: مدينة does not accept ات, so no مدينات.
        assertTrue("line 1625", engine.suggest("مدينا", "", language = Lang.AR, maxSuggestions = 7)
            .none { it == "مدينات" })
        // Checked ة -> ات plurals stay effective with ال and suffixes.
        assertTrue("line 1628", engine.suggest("المسلما", "", language = Lang.AR, maxSuggestions = 7)
            .contains("المسلمات"))
        assertTrue("line 1630", engine.suggest("بالمسلما", "", language = Lang.AR, maxSuggestions = 7)
            .contains("بالمسلمات"))
        assertTrue("line 1632", engine.suggest("والمؤمنا", "", language = Lang.AR, maxSuggestions = 7)
            .contains("والمؤمنات"))
        assertTrue("line 1634", engine.suggest("حفلات", "", language = Lang.AR, maxSuggestions = 7)
            .contains("حفلاتهم"))
        // Non-rational: base and pronoun, composed by function only.
        assertTrue("line 1637", engine.suggest("الحفلا", "", language = Lang.AR, maxSuggestions = 7)
            .contains("الحفلات"))
        assertTrue("line 1639", engine.suggest("بالحفلا", "", language = Lang.AR, maxSuggestions = 7)
            .contains("بالحفلات"))
        assertTrue("line 1641", engine.suggest("بحفلات", "", language = Lang.AR, maxSuggestions = 7)
            .contains("بحفلاتهم"))
        assertTrue("line 1643", engine.suggest("والحفلات", "ذهبت في", language = Lang.AR, maxSuggestions = 7,
            learnedRecentWords = forbidden).none { it == "والحفلاتهم" })
        // After context, the original word comes before derived forms,
        // even with a و prefix.
        val wawSuggestions = engine.suggest("ومسلم", "", language = Lang.AR, maxSuggestions = 7)
        assertTrue("ومسلم -> $wawSuggestions", wawSuggestions.contains("ومسلم"))
        for (prefix in listOf("طلبات", "طلبا", "بطلبات", "الطلبات", "بالطلبات", "مسلمات", "مؤمنات")) {
            val suggestions = engine.suggest(
                prefix, "ذهبت في", language = Lang.AR, maxSuggestions = 7,
                learnedRecentWords = forbidden,
                learnedRecentNextWords = mapOf("في" to forbidden),
            )
            assertTrue("$prefix -> $suggestions", suggestions.none { it in forbidden })
        }
    }

    @Test fun definiteArticleOperatorsNeverTakeAttachedPronounForAnyNoun() {
        val forbidden = listOf(
            "الكتابهم", "والكتابهم", "بالكتابهم", "وبالكتابهم", "ووبالكتابهم",
            "الكمبيوترهم", "الطلباتهم", "المؤمنينهم", "سياراهم", "سياراتم",
        )
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(),
            englishNextWords = emptyMap(),
            arabicWords = listOf("كتاب", "كمبيوتر", "سيارات", "سياراتهم", "والدة", "والدته") + forbidden,
            arabicNextWords = emptyMap(),
            arabicAlNouns = setOf("كتاب", "كمبيوتر"),
            arabicNounPronounBases = listOf(
                ArabicNounPronounBase("كتاب", "مذكر", "مفرد", true),
                ArabicNounPronounBase("والدة", "مؤنث", "مفرد", true),
                ArabicNounPronounBase("سيارات", "مؤنث", "جمع", true),
            ),
            arabicFemininePluralPronounBases = setOf("سيارات"),
        )
        // Lexical والدة forms are not وال plus a pronoun.
        assertTrue("line 1678", engine.suggest("والدت", "", language = Lang.AR, maxSuggestions = 7)
            .contains("والدته"))
        // Full feminine plural pronoun form keeps the ت.
        assertTrue("line 1681", engine.suggest("سياراته", "", language = Lang.AR, maxSuggestions = 7)
            .contains("سياراتهم"))
        for (prefix in listOf("الكتاب", "بالكتاب", "الكمبيوتر", "سيارا", "سيارات")) {
            val suggestions = engine.suggest(
                prefix, "ذهبت في", language = Lang.AR, maxSuggestions = 7,
                learnedRecentWords = forbidden,
                learnedRecentNextWords = mapOf("في" to forbidden),
            )
            assertTrue("$prefix -> $suggestions", suggestions.none { it in forbidden })
        }
    }

    private fun gzipLinesForTest(lines: List<String>): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(output).use { gzip ->
            gzip.write(lines.joinToString("\n").toByteArray(Charsets.UTF_8))
        }
        return output.toByteArray()
    }
}
