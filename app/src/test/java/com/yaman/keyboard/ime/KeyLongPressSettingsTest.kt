package com.yaman.keyboard.ime

import com.yaman.keyboard.sync.SyncPayloadPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test fun configuredEnterBatchesStartAtOneSecondAndRepeatEachSecondUntilRelease() {
        val firstBatchAtMs = KeyLongPressSettings.longPressStartDelayMs(
            LongPressKeyTarget.ENTER, KeyLongPressAction.INSERT_BLANK_LINES,
        )
        val repeatIntervalMs = checkNotNull(KeyLongPressSettings.repeatIntervalMs(
            LongPressKeyTarget.ENTER, KeyLongPressAction.INSERT_BLANK_LINES, 10,
        ))
        fun batchTimesWhileHeld(heldDurationMs: Long): List<Long> {
            if (heldDurationMs < firstBatchAtMs) return emptyList()
            return generateSequence(firstBatchAtMs) { it + repeatIntervalMs }
                .takeWhile { it <= heldDurationMs }
                .toList()
        }

        assertEquals(emptyList<Long>(), batchTimesWhileHeld(999L))
        assertEquals(listOf(1000L), batchTimesWhileHeld(1000L))
        assertEquals(listOf(1000L, 2000L), batchTimesWhileHeld(2500L))
        assertEquals(listOf(1000L, 2000L, 3000L), batchTimesWhileHeld(3000L))
    }

    @Test fun optionalUndoWaitsOneSecondThenRestoresAboutTenCharactersPerSecond() {
        assertFalse(KeyboardPreferences.undoDeletedTextOnLongPress(LongPressKeyTarget.SPACE, KeyboardPreferences()))
        assertFalse(KeyboardPreferences.undoDeletedTextOnLongPress(LongPressKeyTarget.ENTER, KeyboardPreferences()))
        assertTrue(KeyboardPreferences.undoDeletedTextOnLongPress(
            LongPressKeyTarget.SPACE, KeyboardPreferences(spaceLongPressAction = KeyLongPressAction.UNDO_DELETED_TEXT),
        ))
        assertTrue(KeyboardPreferences.undoDeletedTextOnLongPress(
            LongPressKeyTarget.ENTER, KeyboardPreferences(enterLongPressAction = KeyLongPressAction.UNDO_DELETED_TEXT),
        ))
        assertEquals(1000L, KeyLongPressSettings.longPressStartDelayMs(
            LongPressKeyTarget.SPACE, KeyLongPressAction.SPEECH_TO_TEXT, undoDeletedTextEnabled = true,
        ))
        assertEquals(1000L, KeyLongPressSettings.longPressStartDelayMs(
            LongPressKeyTarget.ENTER, KeyLongPressAction.INSERT_BLANK_LINES, undoDeletedTextEnabled = true,
        ))
        val repeatIntervalMs = KeyLongPressSettings.repeatIntervalMs(
            LongPressKeyTarget.SPACE, KeyLongPressAction.NONE, 10, undoDeletedTextEnabled = true,
        )
        assertEquals(100L, repeatIntervalMs)
        val restorationTimes = generateSequence(1000L) { it + checkNotNull(repeatIntervalMs) }
            .takeWhile { it <= 1200L }
            .toList()
        assertEquals(listOf(1000L, 1100L, 1200L), restorationTimes)
        assertEquals(60_000L, KeyLongPressSettings.UNDO_HISTORY_RETENTION_MS)
        assertNull(LongPressKeyTarget.BACKSPACE.undoPreferenceKey)
    }

    @Test fun languagePopupAndUndoAreOnlyAvailableOnTheirApplicableKeys() {
        assertEquals(
            KeyLongPressAction.OPEN_LANGUAGE_POPUP,
            KeyLongPressSettings.normalizeAction(LongPressKeyTarget.SPACE, "open_language_popup"),
        )
        assertEquals(KeyLongPressSettings.STANDARD_LONG_PRESS_DELAY_MS, KeyLongPressSettings.longPressStartDelayMs(
            LongPressKeyTarget.SPACE, KeyLongPressAction.OPEN_LANGUAGE_POPUP,
        ))
        assertNull(KeyLongPressSettings.repeatIntervalMs(
            LongPressKeyTarget.SPACE, KeyLongPressAction.OPEN_LANGUAGE_POPUP, 10,
        ))
        assertEquals(
            KeyLongPressSettings.defaultAction(LongPressKeyTarget.ENTER),
            KeyLongPressSettings.normalizeAction(LongPressKeyTarget.ENTER, "open_language_popup"),
        )
        assertEquals(
            KeyLongPressAction.UNDO_DELETED_TEXT,
            KeyLongPressSettings.normalizeAction(LongPressKeyTarget.SPACE, "undo_deleted_text"),
        )
        assertEquals(
            KeyLongPressAction.UNDO_DELETED_TEXT,
            KeyLongPressSettings.normalizeAction(LongPressKeyTarget.ENTER, "undo_deleted_text"),
        )
        assertEquals(
            KeyLongPressSettings.defaultAction(LongPressKeyTarget.BACKSPACE),
            KeyLongPressSettings.normalizeAction(LongPressKeyTarget.BACKSPACE, "undo_deleted_text"),
        )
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
        listOf("long_press_space_undo_enabled", "long_press_enter_undo_enabled").forEach {
            assertTrue(ImeSyncPolicy.isSyncablePreference(it))
            assertTrue(it in SyncPayloadPolicy.keys)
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

    @Test fun payloadRetainsPerKeyUndoSwitchesAsBooleans() {
        val payload = SyncPayloadPolicy.captureMap(mapOf(
            "long_press_space_undo_enabled" to true,
            "long_press_enter_undo_enabled" to false,
        ))
        assertTrue(payload.getBoolean("long_press_space_undo_enabled"))
        assertFalse(payload.getBoolean("long_press_enter_undo_enabled"))
    }
}
