package com.yaman.keyboard.sync

import com.yaman.keyboard.ime.ArabicWordExclusionPolicy
import com.yaman.keyboard.ime.ArabicWordExclusionPolicyProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SyncPayloadPolicyTest {
    @Test fun payloadCoversThePersonalizationCategoriesRequestedForSync() {
        listOf("key_height", "theme", "font_size", "toolbar_order", "learned_words_ar",
            "learned_next_words_en", "learned_chinese_pinyin", "suppressed_suggestions", "recent_emojis",
            "quran_history", SyncPayloadPolicy.SHORTCUTS_KEY).forEach {
            assertTrue("missing sync personalization key: $it", it in SyncPayloadPolicy.keys)
        }
        assertFalse("a user-editable Google Search URL must not be synced", "google_search_url" in SyncPayloadPolicy.keys)
    }

    @Test fun allowlistNeverIncludesClipboardOrCredentials() {
        assertTrue("theme" in SyncPayloadPolicy.keys)
        assertTrue("toolbar_order" in SyncPayloadPolicy.keys)
        assertTrue("learned_words_ar" in SyncPayloadPolicy.keys)
        assertTrue("suppressed_suggestions" in SyncPayloadPolicy.keys)
        listOf("clipboard_history", "translation_api_keys", "api_key", "api_keys", "ai_api_keys",
            "ai_api_key", "gemini_api_key", "ai_api_keys.enc", "access_token", "refresh_token",
            "community_sharing", "community_notice_shown").forEach {
            assertFalse("unexpected sync key: $it", it in SyncPayloadPolicy.keys)
        }
    }

    @Test fun captureIncludesKnownPreferencesAndLearningButDropsOtherKeysAndUnsupportedTypes() {
        val payload = SyncPayloadPolicy.captureMap(mapOf(
            "theme" to "ocean", "learn_words" to true, "key_height" to 54,
            "learned_words_ar" to "{\"مرحبا\":2}", "clipboard_history" to "private text",
            "learned_chinese_pinyin" to "{\"words\":{\"ma\":{\"马上\":2}}}",
            "community_sharing" to true, "translation_api_key" to "secret", "ai_api_keys" to "encrypted store",
            "gemini_api_key" to "secret", "unknown" to "ignored",
            "toolbar_order" to setOf("set", "clip"), "suppressed_suggestions" to setOf("candidate"),
            "key_gap" to listOf(1, 2),
        ))
        assertEquals("ocean", payload.getString("theme"))
        assertEquals(true, payload.getBoolean("learn_words"))
        assertEquals("{\"مرحبا\":2}", payload.getString("learned_words_ar"))
        assertTrue(payload.has("learned_chinese_pinyin"))
        assertTrue(payload.has("toolbar_order"))
        assertEquals("candidate", payload.getJSONArray("suppressed_suggestions").getString(0))
        assertFalse(payload.has("clipboard_history"))
        assertFalse(payload.has("community_sharing"))
        assertFalse(payload.has("translation_api_key"))
        assertFalse(payload.has("ai_api_keys"))
        assertFalse(payload.has("gemini_api_key"))
        assertFalse(payload.has("unknown"))
        assertFalse(payload.has("key_gap"))
    }

    @Test fun captureScrubsExcludedLearningWordsAndContextsButKeepsOtherEntries() = withTestExclusions {
        val payload = SyncPayloadPolicy.captureMap(mapOf(
            "learned_words_ar" to "{\"fixture\":2,\"safe\":1}",
            "learned_next_words_ar" to "{\"hello\":\"{\\\"fixture\\\":3,\\\"safe\\\":2}\",\"fixture context\":\"{\\\"safe\\\":1}\"}",
            "learned_recent_next_words_ar" to "{\"hello\":[\"fixture\",\"safe\"],\"fixture context\":[\"safe\"]}",
            "learned_emoji_contexts_en" to "{\"trigger|fixture\":{\"🙂\":2},\"trigger|safe\":{\"🙂\":1}}",
            "favorite_arabic_dialect_phrases" to "{\"fixture phrase\":2,\"safe phrase\":1}",
        ))

        assertEquals("{\"safe\":1}", payload.getString("learned_words_ar"))
        val transitions = JSONObject(payload.getString("learned_next_words_ar"))
        assertFalse(transitions.has("fixture context"))
        assertEquals("{\"safe\":2}", transitions.getString("hello"))
        val recent = JSONObject(payload.getString("learned_recent_next_words_ar"))
        assertEquals("[\"safe\"]", recent.getJSONArray("hello").toString())
        assertFalse(recent.has("fixture context"))
        val emojis = JSONObject(payload.getString("learned_emoji_contexts_en"))
        assertFalse(emojis.has("trigger|fixture"))
        assertTrue(emojis.has("trigger|safe"))
        val favorites = JSONObject(payload.getString("favorite_arabic_dialect_phrases"))
        assertFalse(favorites.has("fixture phrase"))
        assertTrue(favorites.has("safe phrase"))
    }

    @Test fun mergeScrubsOldExcludedCloudEntriesAndFlagsThemWithoutReintroducingThem() = withTestExclusions {
        val rawRemote = JSONObject().put("learned_words_ar", "{\"fixture\":4,\"safe\":3}")
        val local = JSONObject().put("learned_words_ar", "{\"fixture\":2,\"local\":1}")

        assertTrue(SyncPayloadPolicy.hasExcludedLearningData(rawRemote))
        val cleanRemote = SyncPayloadPolicy.sanitize(rawRemote)
        assertFalse(SyncPayloadPolicy.hasExcludedLearningData(cleanRemote))
        val merged = SyncMerge.merge(local, rawRemote)
        val words = JSONObject(merged.getString("learned_words_ar"))

        assertFalse(words.has("fixture"))
        assertEquals(3, words.getInt("safe"))
        assertEquals(1, words.getInt("local"))
    }

    @Test fun stringSetsUseStablePayloadOrder() {
        val forward = SyncPayloadPolicy.captureMap(mapOf("enabled_keyboard_languages" to linkedSetOf("en", "ar")))
        val reverse = SyncPayloadPolicy.captureMap(mapOf("enabled_keyboard_languages" to linkedSetOf("ar", "en")))
        assertEquals("[\"ar\",\"en\"]", forward.getJSONArray("enabled_keyboard_languages").toString())
        assertTrue(SyncMerge.equivalent(forward, reverse))
    }

    @Test fun learnedCountsMergeByMaximumAndPreserveNestedCounts() {
        val result = SyncMerge.merge(JSONObject().put("learned_words_ar", "{\"مرحبا\":4}")
            .put("learned_next_words_ar", "{\"hi\":{\"there\":2}}"),
            JSONObject().put("learned_words_ar", "{\"مرحبا\":7,\"أهلا\":1}")
                .put("learned_next_words_ar", "{\"hi\":{\"there\":5}}"))
        assertEquals(7, JSONObject(result.getString("learned_words_ar")).getInt("مرحبا"))
        assertEquals(5, JSONObject(JSONObject(result.getString("learned_next_words_ar")).getString("hi")).getInt("there"))
    }

    @Test fun chinesePinyinPersonalChoicesMergeCountsWithoutLosingSyllableSequences() {
        val local = "{\"words\":{\"ma\":{\"马上\":4}},\"next\":{\"ma\":{\"shang4|上\":2}}}"
        val remote = "{\"words\":{\"ma\":{\"马\":3}},\"next\":{\"ma\":{\"shang4|上\":5}}}"
        val result = SyncMerge.merge(
            JSONObject().put("learned_chinese_pinyin", local),
            JSONObject().put("learned_chinese_pinyin", remote),
        )
        val merged = JSONObject(result.getString("learned_chinese_pinyin"))
        val words = merged.getJSONObject("words").getJSONObject("ma")
        val next = merged.getJSONObject("next").getJSONObject("ma")
        assertEquals(4, words.getInt("马上"))
        assertEquals(3, words.getInt("马"))
        assertEquals(5, next.getInt("shang4|上"))
    }

    @Test fun newerChinesePinyinClearTombstoneDoesNotResurrectRemoteChoices() {
        val local = "{\"clearedAt\":20,\"words\":{},\"next\":{}}"
        val remote = "{\"clearedAt\":10,\"words\":{\"ma\":{\"马上\":4}},\"next\":{}}"

        val result = SyncMerge.merge(
            JSONObject().put("learned_chinese_pinyin", local),
            JSONObject().put("learned_chinese_pinyin", remote),
        )
        val merged = JSONObject(result.getString("learned_chinese_pinyin"))

        assertEquals(20, merged.getLong("clearedAt"))
        assertEquals(0, merged.getJSONObject("words").length())
    }

    @Test fun chinesePinyinMergeKeepsOnlySevenHighestRankedChoicesPerPinyin() {
        val localChoices = JSONObject()
        val remoteChoices = JSONObject()
        repeat(5) { index -> localChoices.put(String(Character.toChars(0x4e00 + index)), index + 1) }
        repeat(5) { index -> remoteChoices.put(String(Character.toChars(0x4e05 + index)), index + 6) }
        val local = JSONObject().put("words", JSONObject().put("ma", localChoices)).put("next", JSONObject()).toString()
        val remote = JSONObject().put("words", JSONObject().put("ma", remoteChoices)).put("next", JSONObject()).toString()

        val result = SyncMerge.merge(
            JSONObject().put("learned_chinese_pinyin", local),
            JSONObject().put("learned_chinese_pinyin", remote),
        )
        val choices = JSONObject(result.getString("learned_chinese_pinyin")).getJSONObject("words").getJSONObject("ma")

        assertEquals(7, choices.length())
        assertFalse(choices.has(String(Character.toChars(0x4e00))))
        assertTrue(choices.has(String(Character.toChars(0x4e09))))
    }

    @Test fun settingConflictIsExplicitAndRemoteValueNotSilentlyReplaced() {
        val merged = SyncMerge.merge(JSONObject().put("theme", "ocean"), JSONObject().put("theme", "midnight"))
        assertEquals("midnight", merged.getString("theme"))
        assertEquals("ocean", merged.getJSONObject("_settings_conflict").getJSONObject("theme").getString("local"))
    }

    @Test fun equivalentIgnoresObjectKeyOrderButNotValues() {
        assertTrue(SyncMerge.equivalent(JSONObject("{\"b\":2,\"a\":{\"z\":1,\"x\":0}}"),
            JSONObject("{\"a\":{\"x\":0,\"z\":1},\"b\":2}")))
        assertFalse(SyncMerge.equivalent(JSONObject("{\"a\":1}"), JSONObject("{\"a\":2}")))
    }

    @Test fun disjointLearningChangesMergeAndRetainNestedCountsAsObjects() {
        val merged = SyncMerge.merge(JSONObject().put("learned_next_words_ar", "{\"hi\":{\"there\":2},\"new\":1}"),
            JSONObject().put("learned_next_words_ar", "{\"hi\":{\"there\":5},\"cloud\":3}"))
        val learned = JSONObject(merged.getString("learned_next_words_ar"))
        assertEquals(5, JSONObject(learned.getString("hi")).getInt("there"))
        assertEquals(1, learned.getInt("new"))
        assertEquals(3, learned.getInt("cloud"))
    }

    @Test fun shortcutSnapshotsAreNotSilentlyDiscardedOnDivergence() {
        val local = JSONObject().put(SyncPayloadPolicy.SHORTCUTS_KEY, JSONObject().put("en-97", "local"))
        val remote = JSONObject().put(SyncPayloadPolicy.SHORTCUTS_KEY, JSONObject().put("en-97", "cloud"))
        assertTrue(SyncMerge.merge(local, remote).getJSONObject("_settings_conflict").has(SyncPayloadPolicy.SHORTCUTS_KEY))
    }

    @Test fun cloudRestorePreservesLocalEditsAndDeletionsMadeAfterSnapshot() {
        val snapshot = JSONObject().put("theme", "old").put("font_size", 16)
            .put(SyncPayloadPolicy.SHORTCUTS_KEY, JSONObject().put("en-97", "old"))
        val current = JSONObject().put("theme", "new")
            .put(SyncPayloadPolicy.SHORTCUTS_KEY, JSONObject().put("en-97", "new"))
        val cloud = JSONObject().put("theme", "cloud").put("font_size", 20)
            .put(SyncPayloadPolicy.SHORTCUTS_KEY, JSONObject().put("en-97", "cloud"))

        val result = SyncMerge.preserveChangesSince(snapshot, current, cloud)
        assertEquals("new", result.getString("theme"))
        assertFalse("an intervening local deletion must not be undone", result.has("font_size"))
        assertEquals("new", result.getJSONObject(SyncPayloadPolicy.SHORTCUTS_KEY).getString("en-97"))
    }

    @Test fun restoreKeepsCloudValuesForKeysUnchangedSinceSnapshot() {
        val snapshot = JSONObject().put("theme", "same")
        val current = JSONObject(snapshot.toString())
        val cloud = JSONObject().put("theme", "cloud").put("font_size", 20)

        val result = SyncMerge.preserveChangesSince(snapshot, current, cloud)
        assertEquals("cloud", result.getString("theme"))
        assertEquals(20, result.getInt("font_size"))
    }
    @Test fun restorePreservesConcurrentLearningAndShortcutEdits() {
        val snapshot = JSONObject().put("learned_words_en", "{\"old\":1}")
            .put(SyncPayloadPolicy.SHORTCUTS_KEY, JSONObject().put("en-97", "before"))
        val current = JSONObject().put("learned_words_en", "{\"new\":2}")
            .put(SyncPayloadPolicy.SHORTCUTS_KEY, JSONObject().put("en-97", "after"))
        val cloud = JSONObject().put("learned_words_en", "{\"cloud\":3}")
            .put(SyncPayloadPolicy.SHORTCUTS_KEY, JSONObject().put("en-97", "remote"))
        val preserved = SyncMerge.preserveChangesSince(snapshot, current, cloud)
        assertEquals("{\"new\":2}", preserved.getString("learned_words_en"))
        assertEquals("after", preserved.getJSONObject(SyncPayloadPolicy.SHORTCUTS_KEY).getString("en-97"))
    }

    @Test fun payloadPolicyCannotCaptureClipboardOrAuthEvenWhenPresentAlongsidePersonalization() {
        val data = SyncPayloadPolicy.captureMap(mapOf("theme" to "dark", "clipboard_history" to "private",
            "access_token" to "token", "refresh_token" to "refresh", "api_key" to "secret",
            "ai_api_keys" to "encrypted-key-store", "gemini_api_key" to "private"))
        assertEquals("dark", data.getString("theme"))
        listOf("clipboard_history", "access_token", "refresh_token", "api_key", "ai_api_keys", "gemini_api_key")
            .forEach { assertFalse(data.has(it)) }
    }

    private inline fun withTestExclusions(block: () -> Unit) {
        val previous = ArabicWordExclusionPolicyProvider.current()
        ArabicWordExclusionPolicyProvider.setForTests(ArabicWordExclusionPolicy.fromEntries(listOf("fixture")))
        try {
            block()
        } finally {
            ArabicWordExclusionPolicyProvider.setForTests(previous)
        }
    }

}
