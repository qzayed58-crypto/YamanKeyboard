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

    @Test fun kafSuggestsAtTwentyFivePercent() {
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

    @Test fun fourthAndFifthBatchesUseOnlyTheirUsedFunctions() {
        // تفاصيل وحسناء وكرم من أمثلة المستخدم، بدوالها المناسبة.
        assertTrue("تفاصيل should appear", lexicon.suggest("تفاصي", 80).contains("تفاصيل"))
        assertTrue("حسناء should appear", lexicon.suggest("حسنا", 80).contains("حسناء"))
        assertTrue("حسناوات should appear", lexicon.suggest("حسنا", 80).contains("حسناوات"))
        assertFalse("لكرم should not appear: كرم بلا لام", lexicon.suggest("لكر", 80).contains("لكرم"))
        // دب مفرد فقط: لا ضمائر ولا لام نكرة، ونقول بدب والدب.
        val dubb = lexicon.suggest("دب", 80)
        assertTrue("دب should appear", dubb.contains("دب"))
        assertTrue("بدب should appear", lexicon.suggest("بدب", 80).contains("بدب"))
        assertTrue("الدب should appear", lexicon.suggest("الدب", 80).contains("الدب"))
        assertFalse("دبه should not appear: دب بلا ضمائر", dubb.contains("دبه"))
        assertFalse("لدب should not appear: دب بلا لام", lexicon.suggest("لدب", 80).contains("لدب"))
        // سلم بلا ألف ولام: لا السلم.
        assertFalse("السلم should not appear: سلم بلا ألف ولام", lexicon.suggest("السلم", 80).contains("السلم"))
        assertTrue("سلم should appear", lexicon.suggest("سلم", 80).contains("سلم"))
        // التأنيث بالتاء من المذكر: حلو/حلوة ومدني/مدنية، بلا ضمير ولا لام للصفة.
        assertTrue("حلوة should appear from حلو", lexicon.suggest("حلو", 80).contains("حلوة"))
        val madani = lexicon.suggest("مدني", 80)
        assertTrue("مدنية should appear from مدني", madani.contains("مدنية"))
        assertTrue("مدنيون should appear from مدني", madani.contains("مدنيون"))
        assertFalse("مدنيه should not appear: الصفة بلا ضمير", madani.contains("مدنيه"))
        // لمدني صيغة صحيحة من مدن (لام + مدن + ياء المتكلم)، لا من الصفة مدني،
        // فتُفحص لام الصفة بصفة لا مشترك لفظي لها: شفاف بلا لام.
        assertTrue("لمدني should appear from مدن", lexicon.suggest("لمدني", 80).contains("لمدني"))
        assertFalse("لشفاف should not appear: الصفة بلا لام", lexicon.suggest("لشفا", 80).contains("لشفاف"))
    }

    @Test fun fifthBatchVerbsKeepTheirUsedFormsOnly() {
        // اللازم بلا مفعول به، وما لا أمر مستعمل له يرجع فارغاً.
        assertTrue(VerbSuggestions.suggestPresentForms("تفاعل").contains("يتفاعل"))
        assertTrue(VerbSuggestions.suggestImperativeForms("تفاعل").contains("تفاعل"))
        assertTrue(VerbSuggestions.suggestObjectForms("تفاعل").isEmpty())
        assertTrue(VerbSuggestions.suggestPresentForms("انقطع").contains("ينقطع"))
        assertTrue(VerbSuggestions.suggestImperativeForms("انقطع").isEmpty())
        assertTrue(VerbSuggestions.suggestObjectForms("سقط").isEmpty())
        assertTrue(VerbSuggestions.suggestImperativeForms("سقط").contains("اسقط"))
        // المتعدي بمفعول به.
        assertTrue(VerbSuggestions.suggestObjectForms("ألهم").contains("ألهمه"))
        assertTrue(VerbSuggestions.suggestPresentObjectForms("ألهم").contains("يلهمه"))
        assertTrue(VerbSuggestions.suggestObjectForms("منح").contains("منحه"))
        assertTrue(VerbSuggestions.suggestObjectForms("انتخب").contains("انتخبه"))
        // تحدى: يتحدى وتحداه، وأمره تحدَّ.
        assertTrue(VerbSuggestions.suggestPresentForms("تحدى").contains("يتحدى"))
        assertTrue(VerbSuggestions.suggestObjectForms("تحدى").contains("تحداه"))
        assertTrue(VerbSuggestions.suggestImperativeForms("تحدى").contains("تحدَّ"))
    }

    @Test fun dialectSwitchHidesItsVerbForms() {
        val on = VerbSuggestions.suggestVerbCandidates("شاي", 5, setOf("yemen"))
        val off = VerbSuggestions.suggestVerbCandidates("شاي", 5, setOf("gulf"))
        assertTrue(on.isNotEmpty())
        assertFalse(off.any { it.startsWith("شاي") })
    }
}
