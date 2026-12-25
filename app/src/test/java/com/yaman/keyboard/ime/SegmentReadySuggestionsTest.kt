package com.yaman.keyboard.ime

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * الاقتراحات الجاهزة بالمقاطع: كل حرف مقطع جديد له سبعته
 * المفضلة محسوبة سلفاً، للعربية والإنجليزية، فلا بحث عند ضغط
 * الحرف، والمتعلم يأخذ المقاعد الأولى فتصبح الجاهزة خاصة به.
 */
class SegmentReadySuggestionsTest {

    @After fun reset() {
        SegmentReadySuggestions.resetForTests()
        ArabicFunctionLexicon.current = null
    }

    @Test fun segmentKeyStripsMarksAndFoldsMaqsuraButKeepsHamza() {
        assertEquals("مسلم", SegmentReadySuggestions.arabicSegmentKey("مُسْلِم"))
        assertEquals("رئيسي", SegmentReadySuggestions.arabicSegmentKey("رئيسى"))
        assertEquals("أكتب", SegmentReadySuggestions.arabicSegmentKey("أكتب"))
        assertEquals(
            listOf("م", "مس", "مسل", "مسلم"),
            SegmentReadySuggestions.segmentsOf("مسلم"),
        )
    }

    @Test fun arabicSegmentsHaveReadyFavoritesPerLetter() {
        val file = listOf("src/main/assets", "app/src/main/assets")
            .map { File(it, "arabic_function_words.tsv") }
            .first { it.isFile }
        val nationalities = listOf("src/main/assets", "app/src/main/assets")
            .map { File(it, "nationalities.tsv") }
            .firstOrNull { it.isFile }?.readLines()
        val lexicon = file.useLines {
            ArabicFunctionLexicon.parse(it, nationalities?.asSequence())
        }
        ArabicFunctionLexicon.current = lexicon
        SegmentReadySuggestions.buildArabicNow(
            lexicon, dialects = emptySet(), coverageRule = false,
        )
        val index = SegmentReadySuggestions.arabicIndexForTests()
        assertTrue(index != null && index.segments.size > 10_000)
        // كل حرف مقطع جديد وسبعة مفضلة تتغير معه.
        val meem = SegmentReadySuggestions.arabicPool(
            lexicon, "م", emptySet(), coverageRule = false,
        )
        val muslim = SegmentReadySuggestions.arabicPool(
            lexicon, "مسلم", emptySet(), coverageRule = false,
        )
        assertTrue(meem != null && meem.first.isNotEmpty())
        assertTrue(muslim != null && muslim.first.any { it.startsWith("مسلم") })
        assertNotEquals(meem?.first?.take(7), muslim?.first?.take(7))
        // ما زاد على أربعة أحرف يأخذ قائمة مقطعه الرابع نفسها
        // وتُصفّى عند الدمج، بلا بحث جديد: مسلمات من مقطع مسلم.
        val muslimat = SegmentReadySuggestions.arabicPool(
            lexicon, "مسلمات", emptySet(), coverageRule = false,
        )
        assertEquals(muslim?.first, muslimat?.first)
        // الجنسية بلا ضمير في الجاهز أيضاً: لا يمنيينك.
        val yemen = SegmentReadySuggestions.arabicPool(
            lexicon, "يمني", emptySet(), coverageRule = false,
        )
        assertTrue(yemen?.first?.none { it == "يمنيينك" } == true)
    }

    @Test fun buildRunsAtLowPriorityAndRestoresThreadPriority() {
        // بناء الجاهزة لا ينافس الكتابة: أولوية منخفضة أثناءه
        // وتعود أولوية الخيط كما كانت بعده.
        val thread = Thread.currentThread()
        val before = thread.priority
        val inside = SegmentReadySuggestions.withBuildPriority { thread.priority }
        assertTrue(inside < Thread.NORM_PRIORITY)
        assertEquals(before, thread.priority)
    }

    @Test fun englishSegmentsHaveReadyFavoritesAndLearnedFirst() {
        val engine = SuggestionEngine.defaultForTests(
            englishWords = listOf("city", "write", "big", "happy", "book"),
            englishNextWords = emptyMap(),
        )
        SegmentReadySuggestions.buildEnglishNow(
            engine.bundledEnglishWords(), coverageRule = false,
        ) { engine.buildEnglishSegmentIndex(coverageRule = false) }
        val index = SegmentReadySuggestions.englishIndexForTests()
        assertTrue(index != null && index.segments.isNotEmpty())
        val cit = SegmentReadySuggestions.englishPool(
            engine.bundledEnglishWords(), "cit", coverageRule = false,
        ) { engine.buildEnglishSegmentIndex(coverageRule = false) }
        assertTrue(cit != null && (cit.first + cit.second).any { it == "cities" })
        // الاقتراح من الجاهز نفسه، والمتعلم أولاً فتصبح خاصة به.
        val cities = engine.suggest("cit", "", language = Lang.EN, maxSuggestions = 7)
        assertTrue(cities.toString(), "cities" in cities)
        val learnedFirst = engine.suggest(
            "cit", "",
            learned = mapOf("citadel" to 5),
            language = Lang.EN,
            maxSuggestions = 7,
        )
        assertEquals("citadel", learnedFirst.first())
    }
}
