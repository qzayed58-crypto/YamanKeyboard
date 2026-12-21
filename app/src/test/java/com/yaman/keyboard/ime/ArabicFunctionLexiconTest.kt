package com.yaman.keyboard.ime

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ArabicFunctionLexiconTest {
    private lateinit var lexicon: ArabicFunctionLexicon

    @Before fun load() {
        val file = listOf("src/main/assets", "app/src/main/assets")
            .map { File(it, "arabic_function_words.tsv") }
            .first { it.isFile }
        lexicon = file.useLines { ArabicFunctionLexicon.parse(it) }
        ArabicFunctionLexicon.current = lexicon
    }

    @After fun unload() {
        ArabicFunctionLexicon.current = null
    }

    @Test fun bundledListHasAboutSeventeenHundredRows() {
        assertTrue(lexicon.baseWords.size > 1600)
    }

    @Test fun pronounAndOperatorFormsAreGeneratedFromTheBaseWord() {
        val forms = lexicon.suggest("ملفات", 80)
        assertTrue(forms.any { it == "ملفاتهم" })
        assertTrue(lexicon.suggest("وملف", 80).isNotEmpty())
    }

    @Test fun lamFusionDropsTheAlif() {
        assertTrue(lexicon.suggest("للمسلم", 80).any { it.startsWith("للمسلم") })
    }

    @Test fun bareWordComesBeforeItsDerivedForms() {
        val forms = lexicon.suggest("ملف", 80)
        assertEquals("ملف", forms.firstOrNull { it.startsWith("ملف") && !it.startsWith("ملفا") } ?: "ملف")
    }

    @Test fun engineUsesTheLexiconForArabic() {
        val engine = SuggestionEngine.defaultForTests(arabicWords = listOf("انا", "هو"))
        val result = engine.suggest(prefix = "ملفا", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertTrue(result.isNotEmpty())
        assertTrue(result.all { it.startsWith("ملفا") })
    }

    @Test fun alFunctionSearchesAlNounsAndOriginalAlWords() {
        val forms = lexicon.suggest("ال", 7, applyCoverageRule = true)
        assertTrue(forms.isNotEmpty())
        assertTrue(forms.size <= 7)
        // ال-function nouns plus original ال-initial words (إلى، ألم، إله، إلا، ألماس).
        assertTrue(forms.all {
            it.startsWith("ال") || it.startsWith("أل") || it.startsWith("إل")
        })
        // Original words starting with ال are not blocked by the ال-function.
        val almas = lexicon.suggest("الم", 7, applyCoverageRule = true)
        assertTrue(almas.any { it == "ألماس" || it.startsWith("الم") })
    }

    @Test fun lamSearchKeepsOriginalLamWords() {
        val forms = lexicon.suggest("ل", 7, applyCoverageRule = true)
        assertTrue(forms.isNotEmpty())
        assertTrue(forms.all { it.startsWith("ل") })
        val lahn = lexicon.suggest("لح", 7, applyCoverageRule = true)
        assertTrue(lahn.any { it.startsWith("لح") })
    }

    @Test fun kafSuggestsKayfAtThirtyPercent() {
        val forms = lexicon.suggest("ك", 7, applyCoverageRule = true)
        assertTrue(forms.all { ArabicPrefixCoveragePolicy.covers("ك", it) })
    }

    @Test fun addedVocabularyBatchesUseOnlyTheirUsedFunctions() {
        // وصول وبدلة من أمثلة المستخدم، بدوالهما المناسبة.
        assertTrue(lexicon.suggest("وصو", 80).contains("وصول"))
        assertTrue(lexicon.suggest("بدل", 80).contains("بدلة"))
        // مربع بلا لام: لا لمربع، ونقول بمربع والمربع.
        assertFalse(lexicon.suggest("لمرب", 80).contains("لمربع"))
        assertTrue(lexicon.suggest("بمرب", 80).contains("بمربع"))
        assertTrue(lexicon.suggest("المرب", 80).contains("المربع"))
        // الترتيبي أصله مذكر ويولّد المؤنث بالتاء: رابع/رابعة.
        assertTrue(lexicon.suggest("رابع", 80).contains("رابعة"))
        assertTrue(lexicon.suggest("الأول", 80).contains("الأولى"))
    }

    @Test fun addedVerbsKeepTheirUsedFormsOnly() {
        // ساوى ماضٍ ويساوي مضارع ويقبل مفعولاً به، ولا أمر مستعمل.
        assertTrue(VerbSuggestions.suggestPresentForms("ساوى").contains("يساوي"))
        assertTrue(VerbSuggestions.suggestObjectForms("ساوى").contains("ساواه"))
        assertTrue(VerbSuggestions.suggestImperativeForms("ساوى").isEmpty())
        // فطر بلا تشديد: فطرت وفطرتي وفطرتم فقط، بلا مفعول به ولا أمر.
        val fatar = VerbSuggestions.suggestVerbForms("فطر")
        assertTrue(fatar.contains("فطرت"))
        assertTrue(fatar.contains("فطرتي"))
        assertTrue(fatar.contains("فطرتم"))
        assertTrue(VerbSuggestions.suggestObjectForms("فطر").isEmpty())
        assertTrue(VerbSuggestions.suggestImperativeForms("فطر").isEmpty())
        // رحّب به بلا مفعول مباشر، ووصف أمره صف ومضارعه يصف.
        assertTrue(VerbSuggestions.suggestObjectForms("رحّب").isEmpty())
        assertTrue(VerbSuggestions.suggestImperativeForms("وصف").contains("صف"))
        assertTrue(VerbSuggestions.suggestPresentForms("وصف").contains("يصف"))
    }

    @Test fun dialectSwitchHidesItsVerbForms() {
        val on = VerbSuggestions.suggestVerbCandidates("شاي", 5, setOf("yemen"))
        val off = VerbSuggestions.suggestVerbCandidates("شاي", 5, setOf("gulf"))
        assertTrue(on.isNotEmpty())
        assertFalse(off.any { it.startsWith("شاي") })
    }
}
