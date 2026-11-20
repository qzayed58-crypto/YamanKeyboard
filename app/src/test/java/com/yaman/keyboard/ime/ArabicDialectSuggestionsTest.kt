package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicDialectSuggestionsTest {
    private val corpus = ArabicDialectSuggestions.fromText(
        """
            1. اللهجة السعودية (3 جملة وتعبير)
            وش السالفة يا رجال
            الجو اليوم جميل جدا
            انا رايح السوق الحين
            2. اللهجة المصرية (3 جملة وتعبير)
            ايه الاخبار يا صاحبي
            الجو اليوم حلو اوي
            انا رايح الشغل دلوقتي
        """.trimIndent(),
    )

    @Test fun parsesDialectSectionsWithoutInventingMissingRows() {
        assertEquals(6, corpus.phraseCount)
        assertEquals(setOf("السعودية", "المصرية"), corpus.dialectNames)
    }

    @Test fun seedSuggestionsAreAlwaysSingleWordsAtFirstAndSecondStep() {
        val first = corpus.nextWords(emptyList(), "و", sentenceStart = true, dialectProfile = emptyMap())
        assertTrue(first.isNotEmpty())
        assertTrue(first.all { ' ' !in it.text })

        val second = corpus.nextWords(listOf("وش"), "", sentenceStart = false, dialectProfile = emptyMap())
        assertTrue(second.any { it.text == "السالفة" })
        assertTrue(second.all { ' ' !in it.text })
    }

    @Test fun remainingPhraseIsUnavailableUntilTwoWordsWereAccepted() {
        val context = listOf("وش", "السالفة")
        assertTrue(corpus.remainingPhrases(context, emptySet(), emptyMap()).isEmpty())
        assertTrue(corpus.remainingPhrases(context, setOf(listOf("وش")), emptyMap()).isEmpty())
        assertEquals(
            listOf("يا رجال"),
            corpus.remainingPhrases(context, setOf(listOf("وش", "السالفة")), emptyMap()).map { it.text },
        )
    }

    @Test fun acceptedPrefixOnlyAppliesToTheCurrentSuggestionTrail() {
        val trail = listOf("وش", "السالفة")
        val accepted = setOf(trail)
        assertEquals(accepted, activeDialectPrefixes(listOf("قبل", "وش", "السالفة"), trail, accepted))
        assertTrue(activeDialectPrefixes(listOf("وش", "السالفة", "ثاني"), trail, accepted).isEmpty())
        assertTrue(activeDialectPrefixes(emptyList(), trail, accepted).isEmpty())
        assertTrue(activeDialectPrefixes(listOf("وش"), listOf("وش"), accepted).isEmpty())
    }

    @Test fun localUsageEvidenceFavorsTheMatchingDialectWithoutRetainingText() {
        val evidence = corpus.evidenceFor(listOf("وش", "السالفة"), listOf("يا"))
        assertTrue((evidence["السعودية"] ?: 0) > (evidence["المصرية"] ?: 0))
        assertFalse(evidence.keys.any { it.contains("وش") || it.contains("السالفة") })
    }

    @Test fun onlyPhrasesActuallyPresentInTheCorpusCanBeFavorited() {
        assertTrue(corpus.containsPhrase("وش السالفة يا رجال"))
        assertTrue(corpus.phrasesEndingWith(listOf("قبل", "وش", "السالفة", "يا", "رجال")).contains("وش السالفة يا رجال"))
        assertFalse(corpus.containsPhrase("وش السالفة يا صديقي"))
    }

    @Test fun aLongAcceptedRemainderFindsTheCompletedCorpusFavoriteWithoutLearningUnsafeText() {
        val longCorpus = ArabicDialectSuggestions.fromText("""
            1. اللهجة السعودية (1 جملة وتعبير)
            وش السالفة يا رجال بعدين روح البيت قبل المغرب
        """.trimIndent())
        assertEquals(
            listOf("وش السالفة يا رجال بعدين روح البيت قبل المغرب"),
            completedDialectFavorites(longCorpus, "وش السالفة ", "يا رجال بعدين روح البيت قبل المغرب"),
        )
        assertTrue(completedDialectFavorites(longCorpus, "وش السالفة ", "يا رجال بعدين روح البيت قبل 5").isEmpty())
        assertTrue(completedDialectFavorites(longCorpus, "عنوان@مثال ", "يا رجال بعدين روح البيت قبل المغرب").isEmpty())
        assertTrue(completedDialectFavorites(longCorpus, "وش السالفة ", "عبارة أخرى غير موجودة تماما هنا").isEmpty())
    }

    @Test fun localDialectProfileChangesRankingForAnAmbiguousContext() {
        val neutral = corpus.nextWords(listOf("الجو", "اليوم"), "", sentenceStart = false, dialectProfile = emptyMap()).first().text
        val saudi = corpus.nextWords(listOf("الجو", "اليوم"), "", sentenceStart = false, dialectProfile = mapOf("السعودية" to 20, "المصرية" to 1)).first().text
        val egyptian = corpus.nextWords(listOf("الجو", "اليوم"), "", sentenceStart = false, dialectProfile = mapOf("السعودية" to 1, "المصرية" to 20)).first().text
        assertTrue(setOf("جميل", "حلو").contains(neutral))
        assertEquals("جميل", saudi)
        assertEquals("حلو", egyptian)
    }
}
