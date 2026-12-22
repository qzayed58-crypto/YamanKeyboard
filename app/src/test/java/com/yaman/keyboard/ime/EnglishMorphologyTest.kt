package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnglishMorphologyTest {

    @Test fun pluralAndThirdPersonSWithYToIesAndEs() {
        assertEquals("cities", EnglishMorphology.englishPluralSForm("city"))
        assertEquals("boxes", EnglishMorphology.englishPluralSForm("box"))
        assertEquals("books", EnglishMorphology.englishPluralSForm("book"))
        assertEquals("studies", EnglishMorphology.englishThirdPersonSForm("study"))
        assertEquals("watches", EnglishMorphology.englishThirdPersonSForm("watch"))
        assertEquals("has", EnglishMorphology.englishThirdPersonSForm("have"))
        assertEquals("is", EnglishMorphology.englishThirdPersonSForm("be"))
    }

    @Test fun ingDirectEDropDoublingAndBeException() {
        assertEquals("walking", EnglishMorphology.englishIngForm("walk"))
        assertEquals("writing", EnglishMorphology.englishIngForm("write"))
        assertEquals("running", EnglishMorphology.englishIngForm("run"))
        assertEquals("being", EnglishMorphology.englishIngForm("be"))
        assertEquals("dying", EnglishMorphology.englishIngForm("die"))
        assertEquals("seeing", EnglishMorphology.englishIngForm("see"))
    }

    @Test fun regularPastEdOnlyForRegularVerbs() {
        assertEquals("walked", EnglishMorphology.englishRegularPastEdForm("walk"))
        assertEquals("studied", EnglishMorphology.englishRegularPastEdForm("study"))
        assertEquals("stopped", EnglishMorphology.englishRegularPastEdForm("stop"))
        assertEquals("loved", EnglishMorphology.englishRegularPastEdForm("love"))
        // Irregular verbs take no ed function.
        assertFalse(
            EnglishMorphology.englishFormsOf("write").any {
                it.first == "englishRegularPastEdForm"
            },
        )
        assertFalse(
            EnglishMorphology.englishFormsOf("run").any {
                it.first == "englishRegularPastEdForm"
            },
        )
    }

    @Test fun comparativeSuperlativeWithDoublingAndYToI() {
        assertEquals("bigger", EnglishMorphology.englishComparativeErForm("big"))
        assertEquals("biggest", EnglishMorphology.englishSuperlativeEstForm("big"))
        assertEquals("happier", EnglishMorphology.englishComparativeErForm("happy"))
        assertEquals("happiest", EnglishMorphology.englishSuperlativeEstForm("happy"))
        // Long adjectives take no er/est function.
        assertFalse(
            EnglishMorphology.englishFormsOf("beautiful").any {
                it.first == "englishComparativeErForm"
            },
        )
    }

    @Test fun adverbLyWithYToI() {
        assertEquals("quickly", EnglishMorphology.englishAdverbLyForm("quick"))
        assertEquals("happily", EnglishMorphology.englishAdverbLyForm("happy"))
        assertEquals("gently", EnglishMorphology.englishAdverbLyForm("gentle"))
        assertEquals("truly", EnglishMorphology.englishAdverbLyForm("true"))
    }

    @Test fun possessiveUnReNessAgentFulLessAbleAttachedOneWord() {
        assertEquals("book's", EnglishMorphology.englishPossessiveApostropheSForm("book"))
        assertEquals("unhappy", EnglishMorphology.englishUnPrefixForm("happy"))
        assertEquals("rewrite", EnglishMorphology.englishRePrefixForm("write"))
        assertEquals("happiness", EnglishMorphology.englishNessNounForm("happy"))
        assertEquals("teacher", EnglishMorphology.englishAgentErNounForm("teach"))
        assertEquals("runner", EnglishMorphology.englishAgentErNounForm("run"))
        assertEquals("beautiful", EnglishMorphology.englishFulAdjectiveForm("beauty"))
        assertEquals("hopeless", EnglishMorphology.englishLessAdjectiveForm("hope"))
        assertEquals("readable", EnglishMorphology.englishAbleAdjectiveForm("read"))
        assertEquals("reliable", EnglishMorphology.englishAbleAdjectiveForm("rely"))
        // Every generated form is one attached word, never two words.
        for (word in EnglishMorphology.englishFirstClassifiedWords(50)) {
            for ((_, form) in EnglishMorphology.englishFormsOf(word)) {
                assertFalse(form, form.contains(' '))
            }
        }
    }

    @Test fun candidatesRespectPrefixAndTwentyFivePercentRule() {
        assertTrue("cities" in EnglishMorphology.englishMorphologyCandidates("cit", 7))
        assertTrue("writing" in EnglishMorphology.englishMorphologyCandidates("writ", 7))
        assertTrue("bigger" in EnglishMorphology.englishMorphologyCandidates("big", 7))
        assertTrue("unhappy" in EnglishMorphology.englishMorphologyCandidates("unh", 7))
        // One letter is under 25% of writing, so it is not suggested yet;
        // two letters are over a quarter of it, so it is.
        assertFalse("writing" in EnglishMorphology.englishMorphologyCandidates("w", 7))
        assertTrue("writing" in EnglishMorphology.englishMorphologyCandidates("wr", 7))
    }

    @Test fun engineSuggestsGeneratedFormsWithinSevenLearnedFirst() {
        val engine = SuggestionEngine.defaultForTests(
            englishWords = listOf("city", "write", "big", "happy", "book"),
            englishNextWords = emptyMap(),
        )
        val cities = engine.suggest("cit", "", language = Lang.EN, maxSuggestions = 7)
        assertTrue(cities.toString(), "cities" in cities)
        assertTrue(cities.size <= 7)
        val writing = engine.suggest("writ", "", language = Lang.EN, maxSuggestions = 7)
        assertTrue(writing.toString(), "writing" in writing)
        val learnedFirst = engine.suggest(
            "cit", "",
            learned = mapOf("citadel" to 5),
            language = Lang.EN,
            maxSuggestions = 7,
        )
        assertEquals("citadel", learnedFirst.first())
    }

    @Test fun phoneTechWordsAndWideLetterShrink() {
        // settings كانت غائبة، وdata وbattery موجودتان أصلاً.
        for (word in listOf("settings", "data", "battery", "notifications",
            "storage", "speakers", "browsers", "servers", "USB", "GPS")) {
            assertTrue(word, word in EnglishMorphology.englishAllSuggestionForms())
        }
        // set بمضاعفة الحرف تولّد setting صحيحة لا seting.
        assertEquals("setting", EnglishMorphology.englishIngForm("set"))
        // الدالة الموحدة: programmer عشرة حروف وكل m بعرض حرفين فتصير
        // اثني عشر، وسعة أربع خانات نحو 10.2 حرف فيصغر خطها وتظهر كاملة.
        assertEquals(16f * (654f / (4 * 16f)) / 12f, suggestionTextSize(16f, "programmer", slots = 4), 0.01f)
        assertEquals(16f, suggestionTextSize(16f, "settings", slots = 4), 0.01f)
        // program كان موجوداً لكنه لم يكن في دالة اسم الفاعل er،
        // فلم تكن programmer تتولد أصلاً؛ الآن تتولد وتظهر ضمن السبعة.
        assertEquals("programmer", EnglishMorphology.englishAgentErNounForm("program"))
        assertEquals("programmable", EnglishMorphology.englishAbleAdjectiveForm("program"))
        assertTrue("programmer" in EnglishMorphology.englishMorphologyCandidates("program", 7))
        assertTrue("programmer" in EnglishMorphology.englishMorphologyCandidates("programm", 7))
    }

    @Test fun everyListedFunctionFormActuallyGenerates() {
        // كلمات مدرجة في دوالها لكن أصلها لم يكن موجوداً فلا تتولد:
        // impulsive وdefective وharmonize وletterless وpocketless،
        // وصيغة من مشتق ثانٍ confidentially، وإملاء dully لا dullly.
        for (word in listOf("impulse", "impulsive", "defect", "defective",
            "harmony", "harmonize", "letterless", "pocketless",
            "confidentially", "winner", "unemployed")) {
            assertTrue(word, word in EnglishMorphology.englishAllSuggestionForms())
        }
        assertEquals("dully", EnglishMorphology.englishAdverbLyForm("dull"))
        assertEquals("shrilly", EnglishMorphology.englishAdverbLyForm("shrill"))
        assertEquals("sightseer", EnglishMorphology.englishAgentErNounForm("sightsee"))
        assertEquals("disagreeable", EnglishMorphology.englishAbleAdjectiveForm("disagree"))
        assertEquals("boogieing", EnglishMorphology.englishIngForm("boogie"))
        assertFalse("dullly" in EnglishMorphology.englishAllSuggestionForms())
    }

    @Test fun classifiedCountBrandsAndNoDuplicateWithinSeven() {
        assertEquals(10566, EnglishMorphology.englishClassifiedWordCount())
        // No two-word compound is ever a suggestion: each word stands alone.
        assertTrue(EnglishMorphology.englishAllSuggestionForms().none { it.contains(' ') })
        for (single in listOf("Saudi", "Arabia", "Pacific", "conditioner", "Islam",
            "Judaism", "Christianity", "Buddhism", "Hinduism", "Eid", "Hajj",
            "Hanukkah", "Diwali", "Passover")) {
            assertTrue(single, single in EnglishMorphology.englishAllSuggestionForms())
        }
        assertTrue("south" in EnglishMorphology.englishMorphologyCandidates("sout", 7))
        assertTrue("Saudi" in EnglishMorphology.englishMorphologyCandidates("saud", 7))
        // Famous program names are plain words with no forms at all.
        for (brand in listOf("Facebook", "WhatsApp", "Instagram", "TikTok", "Snapchat",
            "Gemini", "Claude", "ChatGPT", "YouTube", "Telegram")) {
            assertTrue(brand, brand in EnglishMorphology.englishAllSuggestionForms())
            assertTrue(brand, EnglishMorphology.englishFormsOf(brand).isEmpty())
        }
        assertTrue("Facebook" in EnglishMorphology.englishMorphologyCandidates("face", 7))
        // Proper nouns keep their capital letter as written.
        for (proper in listOf("Monday", "January", "March", "May", "English", "Arabic",
            "Yemen", "London", "Cairo", "I")) {
            assertTrue(proper, proper in EnglishMorphology.englishAllSuggestionForms())
        }
        assertTrue("Monday" in EnglishMorphology.englishMorphologyCandidates("mond", 7))
        assertTrue("Yemen" in EnglishMorphology.englishMorphologyCandidates("yem", 7))
        assertTrue("ChatGPT" in EnglishMorphology.englishMorphologyCandidates("chat", 7))
        // No word twice within the seven, identical letters or only case apart.
        for (prefix in listOf("a", "b", "c", "s", "t", "w", "tw", "saf", "thre", "in", "st")) {
            val candidates = EnglishMorphology.englishMorphologyCandidates(prefix, 7)
            assertTrue(prefix, candidates.size <= 7)
            assertEquals(prefix, candidates.size, candidates.map { it.lowercase() }.distinct().size)
        }
    }
}
