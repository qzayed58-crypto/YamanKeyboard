package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JapaneseRomajiComposerTest {
    @Test fun composesCommonWords() {
        assertEquals("こんにちは", JapaneseRomajiComposer.compose("konnichiwa"))
        assertEquals("にほん", JapaneseRomajiComposer.compose("nihon"))
        assertEquals("しんじゅく", JapaneseRomajiComposer.compose("shinjuku"))
        assertEquals("がっこう", JapaneseRomajiComposer.compose("gakkou"))
    }

    @Test fun preservesIncompletePrefixesUntilMoreInputArrives() {
        assertEquals("k", JapaneseRomajiComposer.compose("k"))
        assertEquals("sh", JapaneseRomajiComposer.compose("sh"))
        assertEquals("ky", JapaneseRomajiComposer.compose("ky"))
        assertEquals("x", JapaneseRomajiComposer.compose("x"))
        assertEquals("ん", JapaneseRomajiComposer.compose("n")) // compose is a committed, stateless form

        val composer = JapaneseRomajiComposer()
        assertEquals("n", composer.append('n'))
        assertEquals("な", composer.append('a'))
    }

    @Test fun exposesRawRomajiWhileRenderingCompletedKana() {
        val composer = JapaneseRomajiComposer()
        assertEquals("m", composer.append('m'))
        assertEquals("m", composer.rawInput)
        assertEquals("め", composer.append('e'))
        assertEquals("me", composer.rawInput)
    }

    @Test fun handlesNBoundaryAndYoonAmbiguity() {
        assertEquals("n", JapaneseRomajiComposer().append('n'))
        assertEquals("な", JapaneseRomajiComposer.compose("na"))
        assertEquals("にゃ", JapaneseRomajiComposer.compose("nya"))
        assertEquals("んな", JapaneseRomajiComposer.compose("nna"))
        assertEquals("ん", JapaneseRomajiComposer.compose("nn"))
        assertEquals("ん", JapaneseRomajiComposer.compose("n'"))
    }

    @Test fun supportsVariantsAndSmallKana() {
        assertEquals("しちつふじ", JapaneseRomajiComposer.compose("sitituhuzi"))
        assertEquals("しゃちゃ", JapaneseRomajiComposer.compose("syatya"))
        assertEquals("ふぁふぃふぇふぉ", JapaneseRomajiComposer.compose("fafifefo"))
        assertEquals("ぁぃぅぇぉゃゅょっゎ", JapaneseRomajiComposer.compose("xaxixuxexoxyaxyuxyoltsuxwa"))
    }

    @Test fun backspaceRemovesOneRawKeyAndRecomposes() {
        val composer = JapaneseRomajiComposer()
        "gakkou".forEach { composer.append(it) }
        assertEquals("がっこう", composer.text)
        assertEquals("がっこ", composer.backspace())
        assertEquals("がっk", composer.backspace())
        assertEquals("がk", composer.backspace())
        assertEquals("が", composer.backspace())
        assertEquals("g", composer.backspace())
        assertEquals("", composer.backspace())
        assertTrue(composer.isEmpty)
    }

    @Test fun finishCommitsTrailingNWithoutClearingRawState() {
        val composer = JapaneseRomajiComposer()
        "nihon".forEach { composer.append(it) }
        assertEquals("にほn", composer.text)
        assertEquals("にほん", composer.finish())
        assertTrue(!composer.isEmpty)
        assertEquals("にほ", composer.backspace())
        assertEquals("にほ", composer.finish())
    }

    @Test fun clearResetsTextAndFinalization() {
        val composer = JapaneseRomajiComposer()
        "kan".forEach { composer.append(it) }
        composer.finish()
        composer.clear()
        assertEquals("", composer.text)
        assertTrue(composer.isEmpty)
        assertEquals("き", composer.append('k').let { composer.append('i') })
    }

    @Test fun failedFinalCommitRestoresPreviousVisibleText() {
        var editorText = "にほn"
        val replaced = replaceJapaneseCompositionText(
            previous = "にほn",
            finalized = "にほん",
            deletePrevious = { editorText = ""; true },
            commitText = { value ->
                if (value == "にほん") false else { editorText += value; true }
            },
        )

        assertFalse(replaced)
        assertEquals("にほn", editorText)
    }
}
