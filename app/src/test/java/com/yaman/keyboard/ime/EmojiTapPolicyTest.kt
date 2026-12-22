package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EmojiTapPolicyTest {
    @Test fun tapWhileTypingReplacesCurrentWord() {
        assertEquals(EmojiTapPolicy.Plan(3, "🇾🇪 "), EmojiTapPolicy.plan("يمن", "🇾🇪"))
        assertEquals(EmojiTapPolicy.Plan(3, "😂 "), EmojiTapPolicy.plan("أنا ضحك", "😂"))
        assertEquals(EmojiTapPolicy.Plan(5, "😂 "), EmojiTapPolicy.plan("يضحك", "😂"))
    }

    @Test fun tapAfterSpaceInsertsWithoutDeletingWord() {
        assertEquals(EmojiTapPolicy.Plan(0, "🇾🇪 "), EmojiTapPolicy.plan("يمن ", "🇾🇪"))
        assertEquals(EmojiTapPolicy.Plan(0, "😂 "), EmojiTapPolicy.plan("ضحك ", "😂"))
        assertEquals(EmojiTapPolicy.Plan(0, "😂 "), EmojiTapPolicy.plan("", "😂"))
    }

    @Test fun previousWordOnlyAfterSpace() {
        assertEquals("يمن", EmojiTapPolicy.previousWord("يمن "))
        assertEquals("ضحك", EmojiTapPolicy.previousWord("أنا ضحك "))
        assertNull(EmojiTapPolicy.previousWord("يمن"))
        assertNull(EmojiTapPolicy.previousWord(""))
        assertNull(EmojiTapPolicy.previousWord(" "))
    }
}
