package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionSequenceTest {
    @Test fun arabicTypedSequenceSuggestsOnlyTheNextWordUntilItsPrefixIsEntered() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.remember("كيف", "")
        learning.remember("فعلت", "كيف")
        learning.remember("ذلك", "كيف فعلت")
        val engine = SuggestionEngine.defaultForTests(
            englishNextWords = emptyMap(),
            arabicNextWords = emptyMap(),
            arabicWords = listOf("كيف", "عام", "أنا", "كتاب", "اليوم", "بيت"),
        )

        val afterHow = suggest(engine, learning, prefix = "", beforeWord = "كيف", language = Lang.AR)
        assertEquals("فعلت", afterHow.first())
        assertFalse("A later sentence word must not jump over its predecessor", afterHow.contains("ذلك"))

        val whileTypingNextWord = suggest(engine, learning, prefix = "ذ", beforeWord = "كيف ", language = Lang.AR)
        assertEquals("ذلك", whileTypingNextWord.first())
        assertTrue(whileTypingNextWord.all { normalizeArabicSuggestionPrefix(it).startsWith("ذ") })

        val afterDid = suggest(engine, learning, prefix = "", beforeWord = "كيف فعلت ", language = Lang.AR)
        assertEquals("ذلك", afterDid.first())
        assertTrue(afterDid.all { ' ' !in it })
    }

    @Test fun arabicCompletedSentenceWordsReturnOnlyWhenDirectlyAfterTheCurrentWord() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.remember("سامحني", "")
        learning.remember("على", "سامحني")
        learning.remember("غلطي", "سامحني على")
        val engine = SuggestionEngine.defaultForTests(
            englishNextWords = emptyMap(),
            arabicNextWords = emptyMap(),
            arabicWords = listOf("سامحني", "على", "غلطي", "أنا"),
        )

        val afterMyMistake = suggest(
            engine, learning, prefix = "", beforeWord = "سامحني على غلطي ", language = Lang.AR,
        )
        assertEquals(listOf("أنا"), afterMyMistake)
        assertFalse(afterMyMistake.contains("سامحني"))
        assertFalse(afterMyMistake.contains("على"))
        assertFalse(afterMyMistake.contains("غلطي"))

        val alreadyTypedWord = suggest(
            engine, learning, prefix = "غلطي", beforeWord = "سامحني على ", language = Lang.AR,
        )
        assertFalse("A fully typed current word must not suggest itself", alreadyTypedWord.contains("غلطي"))

        learning.remember("على", "غلطي")
        val withOneRealContinuation = suggest(
            engine, learning, prefix = "", beforeWord = "سامحني على غلطي ", language = Lang.AR,
        )
        assertEquals(listOf("على", "أنا"), withOneRealContinuation)
        assertFalse(withOneRealContinuation.contains("سامحني"))
        assertFalse(withOneRealContinuation.contains("غلطي"))
    }

    @Test fun skippedVisibleArabicCandidateRemainsWhileItsPrefixStillMatches() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.remember("كيف", "")
        learning.remember("فعلت", "كيف")
        learning.remember("ذلك", "كيف فعلت")
        val engine = SuggestionEngine.defaultForTests(
            englishNextWords = emptyMap(),
            arabicNextWords = emptyMap(),
            arabicWords = listOf("ذلك", "عام", "كتاب"),
        )
        val state = SuggestionAttemptSuppressionState()
        val shown = suggest(engine, learning, prefix = "ذ", beforeWord = "كيف ", language = Lang.AR)
        state.recordDisplayed(shown, Lang.AR)
        state.noteManualInput("ذ", Lang.AR)

        val afterTypingAnotherLetter = suggest(
            engine,
            learning,
            prefix = "ذ",
            beforeWord = "كيف ",
            language = Lang.AR,
            suppressed = state.suppressedCandidates(Lang.AR, currentPrefix = "ذ"),
        )
        assertTrue(afterTypingAnotherLetter.contains("ذلك"))
    }

    @Test fun englishTypedSequenceUsesDirectTransitionsThenPrefixMatchedPersonalWords() {
        val learning = LocalSuggestionLearningData(Lang.EN)
        learning.remember("how", "")
        learning.remember("did", "how")
        learning.remember("that", "how did")
        val engine = SuggestionEngine.defaultForTests(
            englishWords = listOf("today", "there", "the", "thing", "theme", "did", "how", "book"),
            englishNextWords = emptyMap(),
        )

        val afterHow = suggest(engine, learning, prefix = "", beforeWord = "how", language = Lang.EN)
        assertEquals("did", afterHow.first())
        assertFalse("that must not appear before did is entered", afterHow.contains("that"))

        val afterTypingT = suggest(engine, learning, prefix = "t", beforeWord = "how ", language = Lang.EN)
        assertEquals("that", afterTypingT.first())
        assertTrue(afterTypingT.all { it.startsWith("t", ignoreCase = true) })

        val afterDid = suggest(engine, learning, prefix = "", beforeWord = "how did ", language = Lang.EN)
        assertEquals("that", afterDid.first())
        assertTrue(afterDid.all { ' ' !in it })
    }

    @Test fun arabicHistoryShowsOnlyTheLatestSevenImmediateFollowers() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        val followers = listOf("فعلت", "قلت", "ذهبت", "جئت", "أكلت", "شربت", "نمت", "كتبت")
        val laterWords = listOf("ذلك", "هناك", "اليوم", "غدا", "البيت", "السوق", "بسرعة", "خارجا")
        followers.zip(laterWords).forEach { (follower, later) ->
            learning.remember("كيف", "")
            learning.remember(follower, "كيف")
            learning.remember(later, "كيف $follower")
        }
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(),
            englishNextWords = emptyMap(),
            arabicWords = emptyList(),
            arabicNextWords = emptyMap(),
        )

        val afterHow = suggest(engine, learning, prefix = "", beforeWord = "كيف", language = Lang.AR)
        assertEquals(followers.takeLast(7).asReversed(), afterHow)
        assertTrue("Later sentence positions must not be suggested after كيف", afterHow.none { it in laterWords })
        assertEquals(
            listOf(laterWords.last()),
            suggest(engine, learning, prefix = "", beforeWord = "كيف ${followers.last()} ", language = Lang.AR),
        )
    }

    @Test fun englishHistoryShowsOnlyTheLatestSevenImmediateFollowers() {
        val learning = LocalSuggestionLearningData(Lang.EN)
        val followers = listOf("did", "said", "went", "came", "saw", "made", "took", "got")
        val laterWords = listOf("that", "there", "today", "home", "quickly", "away", "ready", "outside")
        followers.zip(laterWords).forEach { (follower, later) ->
            learning.remember("how", "")
            learning.remember(follower, "how")
            learning.remember(later, "how $follower")
        }
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(),
            englishNextWords = emptyMap(),
        )

        val afterHow = suggest(engine, learning, prefix = "", beforeWord = "how", language = Lang.EN)
        assertEquals(followers.takeLast(7).asReversed(), afterHow)
        assertTrue("Later sentence positions must not be suggested after how", afterHow.none { it in laterWords })
        assertEquals(
            listOf(laterWords.last()),
            suggest(engine, learning, prefix = "", beforeWord = "how ${followers.last()} ", language = Lang.EN),
        )
    }

    @Test fun bundledContextIndexesNeverAttributeLaterWordsToTheSentenceStartWord() {
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(),
            englishNextWords = mapOf(
                "how" to listOf("did", "went"),
                "how did" to listOf("that"),
                "how went" to listOf("there"),
                "did" to listOf("that"),
                "went" to listOf("there"),
            ),
            arabicWords = emptyList(),
            arabicNextWords = mapOf(
                "كيف" to listOf("فعلت", "ذهبت"),
                "كيف فعلت" to listOf("ذلك"),
                "كيف ذهبت" to listOf("هناك"),
                "فعلت" to listOf("ذلك"),
                "ذهبت" to listOf("هناك"),
            ),
        )

        // Direct followers lead; default continuations may fill behind them.
        val englishAfterHow = engine.suggest("", "how", enabled = false, language = Lang.EN, maxSuggestions = 7)
        assertEquals(listOf("did", "went"), englishAfterHow.take(2))
        assertEquals("that", engine.suggest("", "how did", enabled = false, language = Lang.EN, maxSuggestions = 7).first())
        val arabicAfterHow = engine.suggest("", "كيف", enabled = false, language = Lang.AR, maxSuggestions = 7)
        assertEquals(listOf("فعلت", "ذهبت"), arabicAfterHow.take(2))
        assertEquals("ذلك", engine.suggest("", "كيف فعلت", enabled = false, language = Lang.AR, maxSuggestions = 7).first())
    }

    @Test fun currentAndAlreadyTypedWordsAreNotRepeatedByGenericDictionaryFallback() {
        val learning = LocalSuggestionLearningData(Lang.EN)
        learning.remember("how", "")
        learning.remember("did", "how")
        val engine = SuggestionEngine.defaultForTests(
            englishWords = listOf("how", "did", "today", "there"),
            englishNextWords = emptyMap(),
        )

        val whileTypingHow = suggest(engine, learning, prefix = "how", beforeWord = "", language = Lang.EN)
        assertFalse(whileTypingHow.any { it.equals("how", ignoreCase = true) })

        val afterHow = suggest(engine, learning, prefix = "", beforeWord = "how ", language = Lang.EN)
        assertEquals(listOf("did", "today", "there"), afterHow)
        assertFalse(afterHow.any { it.equals("how", ignoreCase = true) })
    }


    @Test fun arabicRecencyOrderMostRecentFollowerFirstAndReordersOnReuse() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.remember("كيف", "")
        learning.remember("حالك", "كيف")
        learning.remember("أنت", "كيف")
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(), englishNextWords = emptyMap(),
            arabicWords = emptyList(), arabicNextWords = emptyMap(),
        )
        assertEquals(
            listOf("أنت", "حالك"),
            suggest(engine, learning, prefix = "", beforeWord = "كيف ", language = Lang.AR),
        )
        // Writing كيف حالك again makes حالك the most recent follower again.
        learning.remember("كيف", "")
        learning.remember("حالك", "كيف")
        assertEquals(
            listOf("حالك", "أنت"),
            suggest(engine, learning, prefix = "", beforeWord = "كيف ", language = Lang.AR),
        )
        // Layout: newest middle of bottom three, previous to its right (RTL
        // child order), third to its left, the rest in the row above.
        val rows = splitSuggestionRows(listOf("حالك", "أنت", "فعلت", "قلت", "ذهبت", "جئت", "أكلت"))
        assertEquals(listOf("حالك", "أنت", "فعلت"), rows.expanded)
        assertEquals(listOf("قلت", "ذهبت", "جئت", "أكلت"), rows.compact)
        assertEquals(
            listOf("أنت", "حالك", "فعلت"),
            middleSuggestionChildOrder(rows.expanded, rightToLeft = true),
        )
    }

    @Test fun arabicHamzaFormsAndDiacriticsAreLearnedAndReturnedExactly() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        val forms = listOf("أكلت", "إلى", "آدم", "مؤمن", "سائل", "كِتَابٌ")
        forms.forEach { form ->
            assertTrue("must learn $form", learning.remember(form, "كيف"))
        }
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(), englishNextWords = emptyMap(),
            arabicWords = emptyList(), arabicNextWords = emptyMap(),
        )
        val afterHow = suggest(engine, learning, prefix = "", beforeWord = "كيف ", language = Lang.AR)
        // Most recent first, exact written form preserved, diacritics included.
        assertEquals(forms.asReversed(), afterHow)
        assertTrue(learning.words.keys.contains("كِتَابٌ"))
    }

    @Test fun mixedScriptSymbolAndDigitTokensAreNeverLearned() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        assertFalse(learning.remember("كيفabc", ""))
        assertFalse(learning.remember("كيف1", ""))
        assertFalse(learning.remember("كيف!", ""))
        assertFalse(learning.remember("كيف😀", ""))
        assertTrue(learning.words.isEmpty())
        assertTrue(learning.recentNextWords.values.all { it.isEmpty() })
        // A pair across a mixed token is not learned either.
        assertTrue(learning.remember("حالك", "كيفabc"))
        assertFalse(learning.recentNextWords.containsKey("كيف"))
    }

    @Test fun blockedWordsAreNeverLearnedAndNoPairCrossesThem() {
        val blocked = "نيك"
        ArabicWordExclusionPolicyProvider.setForTests(
            ArabicWordExclusionPolicy.fromEntries(listOf(blocked)),
        )
        try {
        val learning = LocalSuggestionLearningData(Lang.AR)
        assertFalse(learning.remember(blocked, "كيف"))
        assertTrue(learning.words.keys.none { it == blocked })
        assertTrue(learning.recentNextWords.values.flatten().none { it == blocked })
        // The word after a blocked word must not be re-attributed to كيف.
        assertTrue(learning.remember("حالك", "كيف $blocked"))
        assertFalse(learning.recentNextWords["كيف"].orEmpty().contains("حالك"))
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(), englishNextWords = emptyMap(),
            arabicWords = listOf(blocked, "حالك"), arabicNextWords = mapOf("كيف" to listOf(blocked)),
        )
        val afterHow = suggest(engine, learning, prefix = "", beforeWord = "كيف ", language = Lang.AR)
        assertFalse(afterHow.contains(blocked))
        } finally {
            ArabicWordExclusionPolicyProvider.setForTests(ArabicWordExclusionPolicy.empty())
        }
    }

    @Test fun learnedContextSurvivesSerializationRoundTrip() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.remember("كيف", "")
        learning.remember("حالك", "كيف")
        learning.remember("أنت", "كيف")
        // Simulate persist + process death + reload: deep-copy the stored maps
        // into a fresh recorder, as loadLearnedData does from preferences.
        val restored = LocalSuggestionLearningData(
            Lang.AR,
            words = LinkedHashMap(learning.words),
            nextWords = LinkedHashMap(learning.nextWords.mapValues { LinkedHashMap(it.value) }),
            recentNextWords = LinkedHashMap(learning.recentNextWords.mapValues { it.value.toMutableList() }),
        )
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(), englishNextWords = emptyMap(),
            arabicWords = emptyList(), arabicNextWords = emptyMap(),
        )
        assertEquals(
            listOf("أنت", "حالك"),
            suggest(engine, restored, prefix = "", beforeWord = "كيف ", language = Lang.AR),
        )
    }


    @Test fun freshUserGetsDefaultContinuationsAfterEveryWord() {
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(), englishNextWords = emptyMap(),
            arabicWords = listOf("كيف", "حالك", "أنت", "اليوم", "بخير", "أنا", "هذا"),
            arabicNextWords = mapOf(
                "^" to listOf("أنا", "هذا", "كيف"),
                "كيف" to listOf("حالك", "أنت"),
                "أنا" to listOf("بخير", "اليوم"),
            ),
        )
        val learning = LocalSuggestionLearningData(Lang.AR)
        // Known previous word: its bundled followers first, defaults fill rest.
        val afterHow = suggest(engine, learning, prefix = "", beforeWord = "كيف ", language = Lang.AR)
        assertEquals(listOf("حالك", "أنت"), afterHow.take(2))
        assertTrue("defaults fill remaining slots", afterHow.size > 2)
        // Unknown previous word: still automatic defaults, never empty.
        val afterUnknown = suggest(engine, learning, prefix = "", beforeWord = "زقزقة ", language = Lang.AR)
        assertTrue(afterUnknown.isNotEmpty())
        assertFalse(afterUnknown.contains("زقزقة"))
    }

    @Test fun personalFollowersGraduallyDisplaceDefaults() {
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(), englishNextWords = emptyMap(),
            arabicWords = listOf("كيف", "حالك", "أنت", "فعلت", "اليوم", "بخير", "أنا", "هذا", "ماذا"),
            arabicNextWords = mapOf(
                "^" to listOf("أنا", "هذا", "ماذا"),
                "كيف" to listOf("حالك", "أنت", "فعلت"),
                "أنا" to listOf("بخير", "اليوم"),
            ),
        )
        val learning = LocalSuggestionLearningData(Lang.AR)
        val fresh = suggest(engine, learning, prefix = "", beforeWord = "كيف ", language = Lang.AR)
        assertEquals("حالك", fresh.first())

        // Learning one personal follower puts it first (middle of bottom
        // three); defaults fill the remaining slots behind it.
        learning.remember("كيف", "")
        learning.remember("يومك", "كيف")
        val onePersonal = suggest(engine, learning, prefix = "", beforeWord = "كيف ", language = Lang.AR)
        assertEquals("يومك", onePersonal.first())
        assertEquals(fresh.take(6), onePersonal.drop(1))

        // Each further personal follower pushes one more default out.
        learning.remember("أخبارك", "كيف")
        learning.remember("صحتك", "كيف")
        val threePersonal = suggest(engine, learning, prefix = "", beforeWord = "كيف ", language = Lang.AR)
        assertEquals(listOf("صحتك", "أخبارك", "يومك"), threePersonal.take(3))
        assertEquals(fresh.take(4), threePersonal.drop(3))

        // Using a default makes it personal and recency-ordered.
        learning.remember("حالك", "كيف")
        val defaultUsed = suggest(engine, learning, prefix = "", beforeWord = "كيف ", language = Lang.AR)
        assertEquals("حالك", defaultUsed.first())
        assertEquals(1, defaultUsed.count { it == "حالك" })
    }


    @Test fun deletedWordStaysDeletedAfterRestartUntilTypedAgainAsNewWord() {
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(), englishNextWords = emptyMap(),
            arabicWords = listOf("كيف", "حالك", "أنت", "أنا", "هذا"),
            arabicNextWords = mapOf(
                "^" to listOf("أنا", "هذا", "كيف"),
                "كيف" to listOf("حالك", "أنت"),
            ),
        )
        val learning = LocalSuggestionLearningData(Lang.AR)
        learning.remember("أنت", "كيف")
        repeat(3) { learning.remember("حالك", "كيف") }
        assertEquals("حالك", suggest(engine, learning, "", "كيف ", Lang.AR).first())

        // User deletes حالك from suggestions: suppression persists and the
        // learned history is erased.
        val suppression = SuggestionSuppressionState()
        suppression.suppress("حالك")
        learning.forget("حالك")
        assertFalse(learning.words.containsKey("حالك"))
        assertTrue(learning.nextWords.values.none { it.containsKey("حالك") })
        assertTrue(learning.recentNextWords.values.none { it.contains("حالك") })

        // Simulated restart: suppression restored from storage, word absent
        // from context/default suggestions and from completion.
        val restoredSuppression = SuggestionSuppressionState(suppression.hiddenCandidates())
        val afterRestart = suggest(
            engine, learning, "", "كيف ", Lang.AR,
            suppressed = restoredSuppression.hiddenCandidates(),
        )
        assertFalse(afterRestart.contains("حالك"))
        val completion = suggest(
            engine, learning, "حا", "", Lang.AR,
            suppressed = restoredSuppression.hiddenCandidates(),
        )
        assertFalse(completion.contains("حالك"))

        // He writes it himself again: suppression clears and it is learned
        // as a NEW word — fresh count and fresh recency, no old rank.
        assertTrue(restoredSuppression.clear("حالك"))
        learning.remember("حالك", "كيف")
        assertEquals(1, learning.words["حالك"])
        val relearned = suggest(engine, learning, "", "كيف ", Lang.AR)
        assertEquals("حالك", relearned.first())
        assertEquals(1, relearned.count { it == "حالك" })
    }

    @Test fun deletedDefaultNextWordStaysDeletedUntilTyped() {
        val engine = SuggestionEngine.defaultForTests(
            englishWords = emptyList(), englishNextWords = emptyMap(),
            arabicWords = listOf("كيف", "حالك", "أنت", "أنا", "هذا"),
            arabicNextWords = mapOf(
                "^" to listOf("أنا", "هذا", "كيف"),
                "كيف" to listOf("حالك", "أنت"),
            ),
        )
        val learning = LocalSuggestionLearningData(Lang.AR)
        assertEquals("حالك", suggest(engine, learning, "", "كيف ", Lang.AR).first())
        val suppression = SuggestionSuppressionState(listOf("حالك"))
        val deleted = suggest(
            engine, learning, "", "كيف ", Lang.AR,
            suppressed = suppression.hiddenCandidates(),
        )
        assertFalse(deleted.contains("حالك"))
        // Manual typing clears it; the default returns and is now personal.
        suppression.noteManualInput("كيف حالك ")
        assertFalse(suppression.isSuppressed("حالك"))
        learning.remember("حالك", "كيف")
        assertEquals("حالك", suggest(engine, learning, "", "كيف ", Lang.AR).first())
    }

    @Test fun nonArabicPersonalPrefixRecencyOutranksBundledContinuationsAndUsesIndexedPrefixWords() {
        val learning = LocalSuggestionLearningData(Lang.EN)
        learning.remember("brilliant", "")
        learning.remember("better", "")
        val engine = SuggestionEngine.defaultForTests(
            englishWords = listOf("back", "best", "both", "book"),
            englishNextWords = mapOf("is" to listOf("back", "best", "both")),
        )
        // Typing "b" after "is " must put the user's most recently used "b" words first
        // even though bundled next-words also contain "back", "best", "both".
        val suggestions = engine.suggest(
            prefix = "b",
            beforeWord = "is ",
            learned = emptyMap(),
            enabled = true,
            learnedNextWords = learning.nextWords,
            language = Lang.EN,
            learnedRecentNextWords = learning.recentNextWords,
            learnedRecentWords = learning.recentWords,
            maxSuggestions = 7,
            learnedPrefixWords = learning.wordsForPrefix("b"),
        )
        assertEquals(listOf("better", "brilliant"), suggestions.take(2))
        assertEquals(listOf("better", "brilliant", "back"), splitSuggestionRows(suggestions).expanded)
    }

    @Test fun salamContextBranchesAndNeverRepeatsSentenceWords() {
        val learning = LocalSuggestionLearningData(Lang.AR)
        fun learnSentence(text: String) {
            val words = text.split(" ")
            words.forEachIndexed { index, word ->
                learning.remember(word, words.take(index).joinToString(" "))
            }
        }
        learnSentence("السلام عليكم ورحمة الله وبركاته")
        learnSentence("السلام عليكم ماذا تفعلون")
        learnSentence("السلام عليكم أيش الأخبار")

        val engine = SuggestionEngine.defaultForTests(
            arabicWords = listOf("السلام", "عليكم", "ماذا", "ورحمة", "أيش", "كتاب", "كلام", "كيف", "جميل", "اليوم", "بخير", "الخير"),
            arabicNextWords = emptyMap(),
        )

        val afterSalam = suggest(engine, learning, "", "السلام عليكم ", Lang.AR)
        assertEquals(listOf("أيش", "ماذا", "ورحمة"), afterSalam.take(3))
        assertEquals(
            listOf("ماذا", "أيش", "ورحمة"),
            middleSuggestionChildOrder(splitSuggestionRows(afterSalam).expanded, rightToLeft = true),
        )
        assertFalse(afterSalam.contains("السلام"))
        assertFalse(afterSalam.contains("عليكم"))

        val afterWhat = engine.fillSuggestions(
            suggest(engine, learning, "", "السلام عليكم ماذا ", Lang.AR),
            "", "السلام عليكم ماذا ", Lang.AR, 7,
        )
        assertEquals("تفعلون", afterWhat.first())
        assertFalse(afterWhat.contains("ماذا"))
        assertFalse(afterWhat.contains("السلام"))
        assertFalse(afterWhat.contains("عليكم"))

        val afterRahma = engine.fillSuggestions(
            suggest(engine, learning, "", "السلام عليكم ورحمة ", Lang.AR),
            "", "السلام عليكم ورحمة ", Lang.AR, 7,
        )
        assertEquals("الله", afterRahma.first())
        assertFalse(afterRahma.contains("ورحمة"))
        assertFalse(afterRahma.contains("السلام"))
        assertFalse(afterRahma.contains("عليكم"))

        assertEquals("وبركاته", suggest(engine, learning, "", "السلام عليكم ورحمة الله ", Lang.AR).first())
        assertEquals("ورحمة", suggest(engine, learning, "و", "السلام عليكم ", Lang.AR).first())
        assertEquals("ماذا", suggest(engine, learning, "م", "السلام عليكم ", Lang.AR).first())

        val afterKaf = suggest(engine, learning, "ك", "السلام عليكم ", Lang.AR)
        assertTrue(afterKaf.isNotEmpty())
        assertTrue(afterKaf.all { normalizeArabicSuggestionPrefix(it).startsWith("ك") })
        assertFalse(afterKaf.contains("أيش"))
        assertFalse(afterKaf.contains("ماذا"))
        assertFalse(afterKaf.contains("ورحمة"))
    }

    private fun suggest(
        engine: SuggestionEngine,
        learning: LocalSuggestionLearningData,
        prefix: String,
        beforeWord: String,
        language: Lang,
        suppressed: Set<String> = emptySet(),
    ): List<String> = engine.suggest(
        prefix = prefix,
        beforeWord = beforeWord,
        learned = learning.words,
        enabled = true,
        learnedNextWords = learning.nextWords,
        language = language,
        learnedRecentNextWords = learning.recentNextWords,
        learnedRecentWords = learning.recentWords,
        maxSuggestions = 7,
        suppressedCandidates = suppressed,
    )
}
