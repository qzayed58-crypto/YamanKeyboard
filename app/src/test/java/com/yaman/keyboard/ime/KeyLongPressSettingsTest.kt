package com.yaman.keyboard.ime

import com.yaman.keyboard.sync.SyncPayloadPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyLongPressSettingsTest {
    @Test fun eachKeyHasAnIndependentDefaultAndSpeedChoices() {
        assertEquals(KeyLongPressAction.NONE, KeyLongPressSettings.defaultAction(LongPressKeyTarget.SPACE))
        assertEquals(KeyLongPressAction.NONE, KeyLongPressSettings.defaultAction(LongPressKeyTarget.ENTER))
        assertEquals(KeyLongPressAction.PROGRESSIVE_DELETE, KeyLongPressSettings.defaultAction(LongPressKeyTarget.BACKSPACE))
        assertEquals(listOf(10, 50, 100), KeyLongPressSettings.speedOptions)
        assertEquals(10, KeyLongPressSettings.normalizeSpeed(10))
        assertEquals(50, KeyLongPressSettings.normalizeSpeed(47))
        assertEquals(100, KeyLongPressSettings.normalizeSpeed(100))
        assertEquals(10, KeyLongPressSettings.DEFAULT_BLANK_LINE_COUNT)
        assertEquals(1, KeyLongPressSettings.normalizeBlankLineCount(0))
        assertEquals(1000, KeyLongPressSettings.normalizeBlankLineCount(1200))
        assertEquals("\n\n\n", KeyLongPressSettings.blankLineInsertion(3))
        assertEquals(1000L, KeyLongPressSettings.longPressStartDelayMs(
            LongPressKeyTarget.ENTER, KeyLongPressAction.INSERT_BLANK_LINES,
        ))
        assertEquals(1000L, KeyLongPressSettings.repeatIntervalMs(
            LongPressKeyTarget.ENTER, KeyLongPressAction.INSERT_BLANK_LINES, 10,
        ))
        assertEquals(10L, KeyLongPressSettings.repeatIntervalMs(
            LongPressKeyTarget.BACKSPACE, KeyLongPressAction.PROGRESSIVE_DELETE, 100,
        ))
    }

    @Test fun unknownStoredActionsFallBackToTheProvidedKeyDefault() {
        assertEquals(KeyLongPressAction.NONE, KeyLongPressAction.fromStored("unknown"))
        assertEquals(
            KeyLongPressAction.PROGRESSIVE_DELETE,
            KeyLongPressAction.fromStored("unknown", KeyLongPressSettings.defaultAction(LongPressKeyTarget.BACKSPACE)),
        )
        assertEquals(KeyLongPressAction.NONE, KeyLongPressAction.fromStored("none"))
        assertEquals(KeyLongPressAction.CLEAR_INPUT, KeyLongPressAction.fromStored("clear_input"))
    }

    @Test fun systemSpeechToTextIsOffByDefaultAndOnlyAllowedOnSpace() {
        assertEquals(KeyLongPressAction.NONE, KeyLongPressSettings.defaultAction(LongPressKeyTarget.SPACE))
        assertEquals(
            KeyLongPressAction.SPEECH_TO_TEXT,
            KeyLongPressSettings.normalizeAction(LongPressKeyTarget.SPACE, "speech_to_text"),
        )
        assertEquals(
            KeyLongPressAction.NONE,
            KeyLongPressSettings.normalizeAction(LongPressKeyTarget.ENTER, "speech_to_text"),
        )
        assertEquals(
            KeyLongPressAction.PROGRESSIVE_DELETE,
            KeyLongPressSettings.normalizeAction(LongPressKeyTarget.BACKSPACE, "speech_to_text"),
        )
    }

    @Test fun blankLineInsertionIsOnlyAllowedForEnter() {
        assertEquals(
            KeyLongPressAction.INSERT_BLANK_LINES,
            KeyLongPressSettings.normalizeAction(LongPressKeyTarget.ENTER, "insert_blank_lines"),
        )
        assertEquals(
            KeyLongPressSettings.defaultAction(LongPressKeyTarget.SPACE),
            KeyLongPressSettings.normalizeAction(LongPressKeyTarget.SPACE, "insert_blank_lines"),
        )
        assertEquals(
            KeyLongPressSettings.defaultAction(LongPressKeyTarget.BACKSPACE),
            KeyLongPressSettings.normalizeAction(LongPressKeyTarget.BACKSPACE, "insert_blank_lines"),
        )
    }

    @Test fun allLongPressPreferencesAreSyncablePersonalizationNotSecrets() {
        val keys = LongPressKeyTarget.values().flatMap { listOf(it.actionPreferenceKey, it.speedPreferenceKey) }
        (keys + KeyLongPressSettings.BLANK_LINE_INCREMENT_PREFERENCE_KEY).forEach {
            assertTrue(ImeSyncPolicy.isSyncablePreference(it))
            assertTrue("missing from payload: $it", it in SyncPayloadPolicy.keys)
        }
        assertFalse("API keys must remain private", "api_key" in SyncPayloadPolicy.keys)
    }

    @Test fun payloadRetainsActionStringsAndPerKeySpeeds() {
        val payload = SyncPayloadPolicy.captureMap(mapOf(
            LongPressKeyTarget.SPACE.actionPreferenceKey to "clear_input",
            LongPressKeyTarget.SPACE.speedPreferenceKey to 50,
            LongPressKeyTarget.ENTER.actionPreferenceKey to "none",
            KeyLongPressSettings.BLANK_LINE_INCREMENT_PREFERENCE_KEY to 25,
            LongPressKeyTarget.BACKSPACE.actionPreferenceKey to "progressive_delete",
            LongPressKeyTarget.BACKSPACE.speedPreferenceKey to 100,
        ))
        assertEquals("clear_input", payload.getString(LongPressKeyTarget.SPACE.actionPreferenceKey))
        assertEquals(50, payload.getInt(LongPressKeyTarget.SPACE.speedPreferenceKey))
        assertEquals("none", payload.getString(LongPressKeyTarget.ENTER.actionPreferenceKey))
        assertEquals(25, payload.getInt(KeyLongPressSettings.BLANK_LINE_INCREMENT_PREFERENCE_KEY))
        assertEquals("progressive_delete", payload.getString(LongPressKeyTarget.BACKSPACE.actionPreferenceKey))
        assertEquals(100, payload.getInt(LongPressKeyTarget.BACKSPACE.speedPreferenceKey))
    }
}
