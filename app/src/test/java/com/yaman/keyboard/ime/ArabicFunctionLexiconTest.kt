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
        // كما في التثبيت الحقيقي: الجنسية تحمل مع المعجم فتخرج من
        // توليد الضمائر، وتبقى بسعودي وبيمني بلا ضمير.
        val nationalities = listOf("src/main/assets", "app/src/main/assets")
            .map { File(it, "nationalities.tsv") }
            .firstOrNull { it.isFile }?.readLines()
        lexicon = file.useLines { ArabicFunctionLexicon.parse(it, nationalities?.asSequence()) }
        ArabicFunctionLexicon.current = lexicon
    }

    @After fun unload() {
        ArabicFunctionLexicon.current = null
    }

    @Test fun bundledListHasAboutSeventeenHundredRows() {
        assertTrue(lexicon.baseWords.size > 1600)
    }

    @Test fun brokenPluralsAndFemininesAreDiscoveredByTheirOwnLetters() {
        // جمع التكسير لا يبدأ بالأصل: أشكال من شكل وأرصفة من رصيف،
        // وبيضاء من أبيض، وفتيات لا فتاات. وأرصفة بلا ضمير متصل:
        // لا يقال أرصفته ولا أرصفتها، رصيف وأرصفة فقط.
        assertTrue(lexicon.suggest("أشكا", 7).contains("أشكال"))
        assertTrue(lexicon.suggest("الأشكا", 7).contains("الأشكال"))
        assertTrue(lexicon.suggest("أرص", 7).contains("أرصفة"))
        assertFalse(lexicon.suggest("أرصفت", 80).any { it.startsWith("أرصفت") && it != "أرصفة" })
        assertTrue(lexicon.suggest("بيضا", 7).contains("بيضاء"))
        assertTrue(lexicon.suggest("فتيا", 7).contains("فتيات"))
        assertFalse(lexicon.suggest("فتاا", 80).contains("فتاات"))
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

    @Test fun fullyTypedWordStaysAloneWhenNoCompletionRemains() {
        // كتب مسلمات حتى التاء الأخيرة ولم يبقَ إكمال أحق، فتبقى
        // مسلمات وحدها في الاقتراحات حتى ينقر عليها أو يضغط مسافة.
        val engine = SuggestionEngine.defaultForTests(arabicWords = listOf("انا", "هو"))
        val result = engine.suggest(prefix = "مسلمات", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertEquals(listOf("مسلمات"), result)
    }

    @Test fun typedWordDoesNotCrowdOutItsDerivatives() {
        // كتب مسلم فلا يُقترح مسلم نفسه، لأن مسلمة ومسلمون ومسلمين
        // أحق منه، ولو بقيت أماكن فارغة في السبعة.
        val engine = SuggestionEngine.defaultForTests(arabicWords = listOf("انا", "هو"))
        val result = engine.suggest(prefix = "مسلم", beforeWord = "", language = Lang.AR, maxSuggestions = 7)
        assertFalse("مسلم" in result)
        assertTrue("مسلمة" in result)
        assertTrue("مسلمون" in result)
        assertTrue("مسلمين" in result)
    }

    @Test fun alFunctionSearchesAlNounsAndOriginalAlWords() {
        val forms = lexicon.suggest("ال", 7, applyCoverageRule = true)
        assertTrue(forms.isNotEmpty())
        assertTrue(forms.size <= 7)
        // ال-function nouns plus original ال-initial words (إلى، ألم، إله، إلا، ألماس).
        assertTrue(forms.all {
            it.startsWith("ال") || it.startsWith("أل") || it.startsWith("إل") || it.startsWith("آل")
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
        assertTrue("لكرم should appear: كرم تقبل اللام", lexicon.suggest("لكر", 80).contains("لكرم"))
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

    @Test fun transitiveVerbsTakeObjectPronounsAndIntransitivesDoNot() {
        // عصّب متعدٍّ: عصّبني وعصّبته، ومثله لمس وجاوب وتزوج.
        assertTrue(VerbSuggestions.suggestObjectForms("عصّب").contains("عصّبني"))
        assertTrue(VerbSuggestions.suggestObjectForms("عصّب").contains("عصّبته"))
        assertTrue(VerbSuggestions.suggestObjectForms("لمس").contains("لمسه"))
        assertTrue(VerbSuggestions.suggestObjectForms("جاوب").contains("جاوبني"))
        assertTrue(VerbSuggestions.suggestObjectForms("تزوج").contains("تزوجها"))
        assertTrue(VerbSuggestions.suggestObjectForms("جاب").contains("جابه"))
        assertTrue(VerbSuggestions.suggestObjectForms("أتى").contains("أتاه"))
        // ما يتعدى بحرف جر لا مفعول به له.
        assertTrue(VerbSuggestions.suggestObjectForms("تسبب").isEmpty())
        assertTrue(VerbSuggestions.suggestObjectForms("دردش").isEmpty())
        assertTrue(VerbSuggestions.suggestObjectForms("أفرج").isEmpty())
        assertTrue(VerbSuggestions.suggestObjectForms("غامر").isEmpty())
        // انـ كما كانت، بلا انستخدم وانختار، وانغلق وانعطى فقط مما أضيف.
        assertTrue(VerbSuggestions.suggestInForms("استخدم").isEmpty())
        assertTrue(VerbSuggestions.suggestInForms("اختار").isEmpty())
        assertTrue(VerbSuggestions.suggestInForms("أغلق").contains("انغلق"))
        assertTrue(VerbSuggestions.suggestInForms("أعطى").contains("انعطى"))
        assertTrue(VerbSuggestions.suggestInForms("هرب").isEmpty())
        assertTrue(VerbSuggestions.suggestImperativeForms("كان").isEmpty())
        assertTrue(VerbSuggestions.suggestImperativeForms("مات").isEmpty())
        assertTrue(VerbSuggestions.suggestImperativeForms("أخذ").contains("خذ"))
        assertTrue(VerbSuggestions.suggestImperativeForms("وفى").contains("في"))
        // قلّد مستعمل بمفعوله قلّدني، وتقلّد غير مستعمل فلا يدخل.
        assertTrue(VerbSuggestions.suggestObjectForms("قلّد").contains("قلّدني"))
        assertTrue(VerbSuggestions.suggestVerbForms("تقلّد").isEmpty())
        // مطابقة بلا شدة وتقديم المفعول به: عصبت تظهر عصّبتني وعصّبتهم
        // ضمن السبعة، بلا تكرار.
        val assabt = VerbSuggestions.suggestVerbCandidates("عصبت", 7)
        assertTrue(assabt.toString(), "عصّبتني" in assabt)
        assertTrue(assabt.toString(), "عصّبتهم" in assabt)
        assertEquals(assabt.size, assabt.distinct().size)
        val assabtShadda = VerbSuggestions.suggestVerbCandidates("عصّبت", 7)
        assertTrue(assabtShadda.toString(), "عصّبتهم" in assabtShadda)
    }

    @Test fun lexiconWordsUseOnlyTheirUsedFunctions() {
        // ال+جمع وال+ون وال+ة وضمائر الجمع والمؤنث.
        assertTrue(lexicon.suggest("السيارا", 80).contains("السيارات"))
        assertTrue(lexicon.suggest("للسيارا", 80).contains("للسيارات"))
        assertTrue(lexicon.suggest("المعلمو", 80).contains("المعلمون"))
        assertTrue(lexicon.suggest("معلمينه", 80).contains("معلمينهم"))
        assertTrue(lexicon.suggest("المدير", 80).contains("المديرة"))
        assertTrue(lexicon.suggest("مديرت", 80).contains("مديرته"))
        // لام وباء ناقصتان أضيفتا، وما لا يقبل ال أخرج منها.
        assertTrue(lexicon.suggest("لالتهاب", 80).contains("لالتهاب"))
        assertTrue(lexicon.suggest("بسعودي", 80).contains("بسعودي"))
        assertTrue(lexicon.suggest("طالبو", 80).contains("طالبون"))
        assertFalse(lexicon.suggest("الرمضا", 80).contains("الرمضان"))
        assertFalse(lexicon.suggest("الجهن", 80).contains("الجهنم"))
        assertFalse(lexicon.suggest("لمربع", 80).contains("لمربع"))
        assertTrue(lexicon.suggest("لمربعات", 80).contains("لمربعات"))
        assertFalse(lexicon.suggest("واحدت", 80).contains("واحدته"))
        // أمثلة المستخدم: بناء وبناية ومباني وشبر أضيفت، وطاقة وسفر وذراع موجودة.
        assertTrue(lexicon.suggest("بنا", 80).contains("بناء"))
        assertTrue(lexicon.suggest("بناي", 80).contains("بناية"))
        assertTrue(lexicon.suggest("مبان", 80).contains("مباني"))
        assertTrue(lexicon.suggest("شب", 80).contains("شبر"))
        assertTrue(lexicon.suggest("طاق", 80).contains("طاقة"))
        assertTrue(lexicon.suggest("ذراع", 80).contains("ذراع"))
    }

    @Test fun simpleMissing2500UseTheirUsedFunctionsOnly() {
        // محمد بلا تصريف ولا دوال، والاثنين بالاثنين وللاثنين بلا الالاثنين.
        assertEquals(listOf("محمد"), lexicon.suggest("محمد", 80))
        assertTrue(lexicon.suggest("الاثن", 80).contains("الاثنين"))
        assertTrue(lexicon.suggest("بالاثن", 80).contains("بالاثنين"))
        assertTrue(lexicon.suggest("للاثن", 80).contains("للاثنين"))
        assertFalse(lexicon.suggest("الالاثن", 80).contains("الالاثنين"))
        // مضاعف ومضاعفات ومضاعفة وإضعاف، ومسوقات، وجامع وجوامع، وكيبورد.
        assertTrue(lexicon.suggest("مضاعف", 80).contains("مضاعفات"))
        assertTrue(lexicon.suggest("مضاعف", 80).contains("مضاعفة"))
        assertTrue(lexicon.suggest("إضعا", 80).contains("إضعاف"))
        assertTrue(lexicon.suggest("مسوق", 80).contains("مسوقات"))
        assertTrue(lexicon.suggest("جوام", 80).contains("جوامع"))
        assertTrue(lexicon.suggest("كيبو", 80).contains("كيبورد"))
        assertTrue(lexicon.suggest("بروجكتر", 80).isEmpty())
        // الضحك يقبل ال، ولا بضحك ولا لضحك، ومضحوك ومرمي صفتان.
        assertTrue(lexicon.suggest("الضح", 80).contains("الضحك"))
        assertFalse(lexicon.suggest("بضح", 80).contains("بضحك"))
        assertFalse(lexicon.suggest("لضح", 80).contains("لضحك"))
        assertTrue(lexicon.suggest("مضح", 80).contains("مضحوك"))
        assertTrue(lexicon.suggest("مرم", 80).contains("مرمي"))
        // برّر من تبرير بمفعوله، وضاعف أمره ومضارعه، ولا ألبس.
        assertTrue(VerbSuggestions.suggestObjectForms("برّر").contains("برّرني"))
        assertTrue(VerbSuggestions.suggestPresentForms("برّر").contains("يبرّر"))
        assertTrue(VerbSuggestions.suggestImperativeForms("ضاعف").contains("ضاعف"))
        assertTrue(VerbSuggestions.suggestPresentForms("ضاعف").contains("يضاعف"))
        assertTrue(VerbSuggestions.suggestVerbForms("ألبس").isEmpty())
        assertTrue(VerbSuggestions.suggestObjectForms("لبّس").contains("لبّسني"))
        // تفعّل وفعّل بأمر بصيغة الماضي، لا ألف زائدة.
        assertTrue(VerbSuggestions.suggestImperativeForms("توسّع").contains("توسّع"))
        assertFalse(VerbSuggestions.suggestImperativeForms("توسّع").contains("اتوسّع"))
        assertTrue(VerbSuggestions.suggestImperativeForms("أثّث").contains("أثّث"))
        // أغمي وأصيب مبنيان للمجهول فقط، واستاء يستاء، ونسي انسَ، وصاد صد ويصيد.
        assertEquals(listOf("أغمي"), VerbSuggestions.suggestVerbForms("أغمي"))
        assertTrue(VerbSuggestions.suggestPresentForms("أغمي").contains("يغمى"))
        assertEquals(listOf("أصيب"), VerbSuggestions.suggestVerbForms("أصيب"))
        assertTrue(VerbSuggestions.suggestPresentForms("أصيب").contains("يصاب"))
        assertTrue(VerbSuggestions.suggestPresentForms("استاء").contains("يستاء"))
        assertTrue(VerbSuggestions.suggestImperativeForms("نسي").contains("انسَ"))
        assertTrue(VerbSuggestions.suggestImperativeForms("صاد").contains("صد"))
        assertTrue(VerbSuggestions.suggestPresentForms("صاد").contains("يصيد"))
        // سبعة فقط وبلا تكرار، وقاعدة 25%.
        val seven = lexicon.suggest("ال", 7, applyCoverageRule = true)
        assertTrue(seven.size <= 7)
        assertEquals(seven.size, seven.distinct().size)
    }

    @Test fun dialectSwitchHidesItsVerbForms() {
        val on = VerbSuggestions.suggestVerbCandidates("شاي", 5, setOf("yemen"))
        val off = VerbSuggestions.suggestVerbCandidates("شاي", 5, setOf("gulf"))
        assertTrue(on.isNotEmpty())
        assertFalse(off.any { it.startsWith("شاي") })
    }
}
