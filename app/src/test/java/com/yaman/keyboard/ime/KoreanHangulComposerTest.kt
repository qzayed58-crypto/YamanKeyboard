package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KoreanHangulComposerTest {
    @Test fun composesCommonWordsIncludingCodaResyllabification() {
        assertEquals("한글", KoreanHangulComposer.compose("ㅎㅏㄴㄱㅡㄹ"))
        assertEquals("사랑", KoreanHangulComposer.compose("ㅅㅏㄹㅏㅇ"))
        assertEquals("안녕하세요", KoreanHangulComposer.compose("ㅇㅏㄴㄴㅕㅇㅎㅏㅅㅔㅇㅛ"))
    }

    @Test fun composesCompoundVowelsAndFinalConsonantClusters() {
        assertEquals("과", KoreanHangulComposer.compose("ㄱㅗㅏ"))
        assertEquals("읽어", KoreanHangulComposer.compose("ㅇㅣㄹㄱㅇㅓ"))
        assertEquals("의", KoreanHangulComposer.compose("ㅇㅡㅣ"))
    }

    @Test fun standaloneJamoRemainVisibleUntilTheyCanCompose() {
        assertEquals("ㄱ", KoreanHangulComposer.compose("ㄱ"))
        assertEquals("ㅏ", KoreanHangulComposer.compose("ㅏ"))
        assertEquals("ㅏㄱ", KoreanHangulComposer.compose("ㅏㄱ"))
    }

    @Test fun backspaceRecomposesThePendingInput() {
        val composer = KoreanHangulComposer()
        assertEquals("ㅎ", composer.append("ㅎ"))
        assertEquals("하", composer.append("ㅏ"))
        assertEquals("한", composer.append("ㄴ"))
        assertEquals("하", composer.backspace())
        assertEquals("ㅎ", composer.backspace())
        assertEquals("", composer.backspace())
        assertTrue(composer.isEmpty)
    }

    @Test fun shiftMappingsFollowTheStandardKoreanTwoSetLayout() {
        assertEquals("ㅃ", KoreanHangulComposer.shiftedKey("ㅂ"))
        assertEquals("ㅉ", KoreanHangulComposer.shiftedKey("ㅈ"))
        assertEquals("ㄸ", KoreanHangulComposer.shiftedKey("ㄷ"))
        assertEquals("ㄲ", KoreanHangulComposer.shiftedKey("ㄱ"))
        assertEquals("ㅆ", KoreanHangulComposer.shiftedKey("ㅅ"))
        assertEquals("ㅒ", KoreanHangulComposer.shiftedKey("ㅐ"))
        assertEquals("ㅖ", KoreanHangulComposer.shiftedKey("ㅔ"))
        assertNull(KoreanHangulComposer.shiftedKey("ㅁ"))
    }

    @Test fun koreanPackIsOptionalAndCarriesTheReviewedVocabularyCount() {
        assertEquals(79_358, KoreanLanguagePackPolicy.WORD_COUNT)
        assertEquals(listOf("en", "ar"), KoreanLanguagePackPolicy.availableLanguageIds())
        assertEquals(listOf("en", "ar", "tr", "id", "zh", "ko"), KoreanLanguagePackPolicy.availableLanguageIds(
            turkishInstalled = true,
            indonesianInstalled = true,
            chineseInstalled = true,
            koreanInstalled = true,
        ))
        assertTrue(KoreanHangulComposer.isInputJamo("ㄱ"))
        assertTrue(!KoreanHangulComposer.isInputJamo("x"))
    }
}
