package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JapaneseKanaVariantPolicyTest {
    @Test
    fun smallKanaMappingsMatchTheExistingTenCharacterPalette() {
        assertEquals(
            listOf("ぁ", "ぃ", "ぅ", "ぇ", "ぉ", "ゃ", "ゅ", "ょ", "っ", "ゎ"),
            listOf("あ", "い", "う", "え", "お", "や", "ゆ", "よ", "つ", "わ")
                .flatMap { JapaneseKanaVariantPolicy.optionsFor(it) }
                .filter { it in setOf("ぁ", "ぃ", "ぅ", "ぇ", "ぉ", "ゃ", "ゅ", "ょ", "っ", "ゎ") },
        )
    }

    @Test
    fun dakutenUsesOnlyTheCorrectKSTHRowsAndU() {
        val bases = listOf("う", "か", "き", "く", "け", "こ", "さ", "し", "す", "せ", "そ", "た", "ち", "つ", "て", "と", "は", "ひ", "ふ", "へ", "ほ")
        val voiced = listOf("ゔ", "が", "ぎ", "ぐ", "げ", "ご", "ざ", "じ", "ず", "ぜ", "ぞ", "だ", "ぢ", "づ", "で", "ど", "ば", "び", "ぶ", "べ", "ぼ")
        bases.zip(voiced).forEach { (base, expected) ->
            assertEquals(expected, JapaneseKanaVariantPolicy.applyMark(base, JapaneseKanaVariantPolicy.DAKUTEN))
        }
        assertNull(JapaneseKanaVariantPolicy.applyMark("な", JapaneseKanaVariantPolicy.DAKUTEN))
    }

    @Test
    fun handakutenAppliesOnlyToTheHRow() {
        listOf("は" to "ぱ", "ひ" to "ぴ", "ふ" to "ぷ", "へ" to "ぺ", "ほ" to "ぽ")
            .forEach { (base, expected) ->
                assertEquals(expected, JapaneseKanaVariantPolicy.applyMark(base, JapaneseKanaVariantPolicy.HANDAKUTEN))
            }
        assertNull(JapaneseKanaVariantPolicy.applyMark("か", JapaneseKanaVariantPolicy.HANDAKUTEN))
        assertNull(JapaneseKanaVariantPolicy.applyMark("あ", JapaneseKanaVariantPolicy.HANDAKUTEN))
    }

    @Test
    fun popupOptionsPutTheSmallKanaFirstAndIncludeOnlyValidVoicedForms() {
        assertEquals(listOf("ぅ", "ゔ"), JapaneseKanaVariantPolicy.optionsFor("う"))
        assertEquals(listOf("っ", "づ"), JapaneseKanaVariantPolicy.optionsFor("つ"))
        assertEquals(listOf("ば", "ぱ"), JapaneseKanaVariantPolicy.optionsFor("は"))
        assertEquals(listOf("ぁ"), JapaneseKanaVariantPolicy.optionsFor("あ"))
        assertTrue(JapaneseKanaVariantPolicy.hasVariants("ほ"))
        assertFalse(JapaneseKanaVariantPolicy.hasVariants("な"))
        assertTrue(JapaneseKanaVariantPolicy.LONG_PRESS_DELAY_MS in 300L..350L)
    }
}
