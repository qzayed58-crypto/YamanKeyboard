package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** حارسات مسار الكتابة: لا قراءة IPC ولا إعادة إعدادات بلا حاجة. */
class TypingPathPolicyTest {

    @Test fun selectionPositionProvesNonEmptyWithoutReadingText() {
        assertTrue(TypingPathPolicy.selectionProvesNonEmpty(1, 1))
        assertTrue(TypingPathPolicy.selectionProvesNonEmpty(0, 3))
        assertFalse(TypingPathPolicy.selectionProvesNonEmpty(0, 0))
        assertFalse(TypingPathPolicy.selectionProvesNonEmpty(-1, -1))
    }

    @Test fun onlyCommasReadTextAfterCursorForTrailingSpace() {
        listOf(",", "،", "，", "、").forEach {
            assertTrue(TypingPathPolicy.isCommaText(it))
        }
        listOf("a", "م", ".", "!", "؟", ",,", "").forEach {
            assertFalse(TypingPathPolicy.isCommaText(it))
        }
    }

    @Test fun typedLetterSkipsAutoCapUnlessCapCharactersRequested() {
        assertTrue(TypingPathPolicy.shouldSkipAutoCapAfterTypedText("a", false))
        assertTrue(TypingPathPolicy.shouldSkipAutoCapAfterTypedText("7", false))
        assertFalse(TypingPathPolicy.shouldSkipAutoCapAfterTypedText("a", true))
        // الترقيم والمسافة يمران بفحص التكبير الكامل كما كانا.
        assertFalse(TypingPathPolicy.shouldSkipAutoCapAfterTypedText(".", false))
        assertFalse(TypingPathPolicy.shouldSkipAutoCapAfterTypedText(",", false))
        assertFalse(TypingPathPolicy.shouldSkipAutoCapAfterTypedText(" ", false))
        assertFalse(TypingPathPolicy.shouldSkipAutoCapAfterTypedText("", false))
    }

    @Test fun learningAndClipboardWritesDoNotInvalidateCachedPreferences() {
        listOf(
            "punct_last_ar", "learned_words_ar", "learned_next_words_en",
            "emoji_category_order", "arabic_dialect_profile",
            "favorite_arabic_dialect_phrases", "clipboard_history",
            "quran_history", "recent_emojis", "suppressed_suggestions",
            "translate_target", "recent_translate_targets",
        ).forEach {
            assertFalse(it, TypingPathPolicy.preferenceKeyAffectsCachedPreferences(it))
        }
        // مفاتيح الإعدادات الحقيقية تبطل الكاش كما كانت.
        listOf(
            "theme", "key_height", "dialect_yemen", "alef_swap",
            "enabled_keyboard_languages", "keyboard_background_image_path",
            null,
        ).forEach {
            assertTrue("$it", TypingPathPolicy.preferenceKeyAffectsCachedPreferences(it))
        }
    }

    @Test fun deletedTextComesFromBeforeSnapshot() {
        assertEquals("م", TypingPathPolicy.deletedTextFromBeforeSnapshot("مسلم"))
        assertEquals("a", TypingPathPolicy.deletedTextFromBeforeSnapshot("ba"))
        assertNull(TypingPathPolicy.deletedTextFromBeforeSnapshot(""))
    }
}
