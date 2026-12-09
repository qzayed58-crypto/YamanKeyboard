package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeSyncPolicyTest {
    @Test fun syncableSettingsAndLearningAreRecognized() {
        listOf("key_height", "key_gap", "font_size", "font_weight", "theme", "quran_display_style", "default_language",
            "enabled_keyboard_languages", "app_language", "learn_words", "seven_suggestions",
            "enter_blank_line_count",
            "toolbar_order", "learned_words_en", "learned_words_ar",
            "learned_next_words_en", "learned_recent_next_words_ar", "learned_emoji_contexts_en",
            "translate_target", "recent_translate_targets", "recent_emojis", "quran_history", "suppressed_suggestions",
            "arabic_dialect_profile", "favorite_arabic_dialect_phrases").forEach {
            assertTrue("expected sync scope: $it", ImeSyncPolicy.isSyncablePreference(it))
        }
    }

    @Test fun privateAndTransientStoresAreNeverSyncTriggers() {
        listOf("clipboard_history", ClipboardHistoryCapacity.PREFERENCE_KEY, "keyboard_background_image_path", "translation_api_keys", "translation_api_key", "api_key",
            "access_token", "refresh_token", "community_sharing",
            "community_notice_shown", "unknown_preference", "learned_words_fr", "learned_chinese_pinyin").forEach {
            assertFalse("must remain outside sync scope: $it", ImeSyncPolicy.isSyncablePreference(it))
        }
        listOf("learned_words_ja", "learned_next_words_ja", "learned_recent_next_words_ja").forEach {
            assertFalse("Japanese learning must remain on this device: $it", ImeSyncPolicy.isSyncablePreference(it))
        }
    }
}
