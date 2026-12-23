package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EmojiTapPolicyTest {
    @Test fun tapWhileTypingReplacesCurrentWord() {
        assertEquals(EmojiTapPolicy.Plan(3, "🇾🇪 "), EmojiTapPolicy.plan("يمن", "🇾🇪"))
        assertEquals(EmojiTapPolicy.Plan(3, "😂 "), EmojiTapPolicy.plan("أنا ضحك", "😂"))
        assertEquals(EmojiTapPolicy.Plan(4, "😂 "), EmojiTapPolicy.plan("يضحك", "😂"))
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

    @Test fun emojiSuggestionBoundsLimitStrip() {
        // حد صارم: إيموجيان على الأكثر، والكلمات تبقى كلها بترتيبها.
        assertEquals(
            listOf("🇾🇪", "يمن", "😂", "ضحك"),
            EmojiSuggestionBounds.limit(listOf("🇾🇪", "يمن", "😂", "🤣", "ضحك", "❤️")),
        )
        assertEquals(true, EmojiSuggestionBounds.isEmojiOnly("😂"))
        assertEquals(true, EmojiSuggestionBounds.isEmojiOnly("🇾🇪"))
        assertEquals(false, EmojiSuggestionBounds.isEmojiOnly("ضحك"))
        assertEquals(false, EmojiSuggestionBounds.isEmojiOnly("؟"))
    }

    @Test fun searchSuggestionsCarryNoEmoji() {
        // حد البحث: حروف البحث خارج لوحة الإيموجي تقترح كلمات فقط،
        // فلا يظل إيموجي معلّقاً بالأزرار أثناء الكتابة في البحث.
        assertEquals(
            listOf("يمن", "ضحك", "؟"),
            EmojiSuggestionBounds.withoutEmoji(listOf("🇾🇪", "يمن", "😂", "ضحك", "؟", "❤️")),
        )
    }
}
