package com.yaman.keyboard.ime

/** Actions available when one of the three configurable keys is held. */
enum class KeyLongPressAction(val storedValue: String) {
    NONE("none"),
    DELETE_BEFORE_CURSOR("delete_before_cursor"),
    CLEAR_INPUT("clear_input"),
    INSERT_BLANK_LINES("insert_blank_lines"),
    SPEECH_TO_TEXT("speech_to_text"),
    PROGRESSIVE_DELETE("progressive_delete"),
    OPEN_LANGUAGE_POPUP("open_language_popup"),
    UNDO_DELETED_TEXT("undo_deleted_text");

    companion object {
        fun fromStored(value: String?, fallback: KeyLongPressAction = NONE): KeyLongPressAction =
            values().firstOrNull { it.storedValue == value } ?: fallback
    }
}

/** The same independent settings are stored for each target key. */
enum class LongPressKeyTarget(
    val id: String,
    val arabicName: String,
    val englishName: String,
    val keyAction: KeyAction,
) {
    SPACE("space", "زر المسافة", "Space key", KeyAction.Space),
    ENTER("enter", "زر الإدخال", "Enter key", KeyAction.Enter),
    BACKSPACE("backspace", "زر الحذف", "Backspace key", KeyAction.Backspace);

    val actionPreferenceKey: String get() = "long_press_${id}_action"
    val speedPreferenceKey: String get() = "long_press_${id}_speed"
    val undoPreferenceKey: String? get() = when (this) {
        SPACE, ENTER -> "long_press_${id}_undo_enabled"
        BACKSPACE -> null
    }

    companion object {
        fun fromId(value: String?): LongPressKeyTarget? = values().firstOrNull { it.id == value }

        fun fromKeyAction(action: KeyAction): LongPressKeyTarget? =
            values().firstOrNull { it.keyAction == action }
    }
}

object KeyLongPressSettings {
    const val BLANK_LINE_INCREMENT_PREFERENCE_KEY = "enter_blank_line_count"
    const val DEFAULT_BLANK_LINE_COUNT = 10
    const val MIN_BLANK_LINE_COUNT = 1
    const val MAX_BLANK_LINE_COUNT = 1000
    const val BLANK_LINE_REPEAT_INTERVAL_MS = 1000L
    const val UNDO_LONG_PRESS_START_DELAY_MS = 1000L
    const val UNDO_REPEAT_INTERVAL_MS = 1000L
    const val UNDO_HISTORY_RETENTION_MS = 60_000L
    const val STANDARD_LONG_PRESS_DELAY_MS = 400L
    const val DELETE_BEFORE_CURSOR_LONG_PRESS_DELAY_MS = 300L
    val speedOptions = listOf(10, 50, 100)

    fun normalizeSpeed(value: Int): Int = speedOptions.minByOrNull { kotlin.math.abs(it - value) } ?: 10

    fun normalizeBlankLineCount(value: Int): Int = value.coerceIn(MIN_BLANK_LINE_COUNT, MAX_BLANK_LINE_COUNT)

    fun blankLineInsertion(count: Int): String = "\n".repeat(normalizeBlankLineCount(count))

    fun longPressStartDelayMs(
        target: LongPressKeyTarget,
        action: KeyLongPressAction,
        undoDeletedTextEnabled: Boolean = false,
    ): Long = when {
        undoDeletedTextEnabled && target.undoPreferenceKey != null -> UNDO_LONG_PRESS_START_DELAY_MS
        action == KeyLongPressAction.DELETE_BEFORE_CURSOR -> DELETE_BEFORE_CURSOR_LONG_PRESS_DELAY_MS
        target == LongPressKeyTarget.ENTER && action == KeyLongPressAction.INSERT_BLANK_LINES -> BLANK_LINE_REPEAT_INTERVAL_MS
        else -> STANDARD_LONG_PRESS_DELAY_MS
    }

    fun repeatIntervalMs(
        target: LongPressKeyTarget,
        action: KeyLongPressAction,
        speed: Int,
        undoDeletedTextEnabled: Boolean = false,
    ): Long? = when {
        undoDeletedTextEnabled && target.undoPreferenceKey != null -> UNDO_REPEAT_INTERVAL_MS
        action == KeyLongPressAction.PROGRESSIVE_DELETE -> (1000L / normalizeSpeed(speed)).coerceAtLeast(1L)
        target == LongPressKeyTarget.ENTER && action == KeyLongPressAction.INSERT_BLANK_LINES -> BLANK_LINE_REPEAT_INTERVAL_MS
        else -> null
    }

    fun defaultAction(target: LongPressKeyTarget): KeyLongPressAction = when (target) {
        LongPressKeyTarget.BACKSPACE -> KeyLongPressAction.PROGRESSIVE_DELETE
        LongPressKeyTarget.SPACE, LongPressKeyTarget.ENTER -> KeyLongPressAction.NONE
    }

    fun normalizeAction(target: LongPressKeyTarget, value: String?): KeyLongPressAction {
        val action = KeyLongPressAction.fromStored(value, defaultAction(target))
        return when {
            action == KeyLongPressAction.SPEECH_TO_TEXT && target != LongPressKeyTarget.SPACE -> defaultAction(target)
            action == KeyLongPressAction.INSERT_BLANK_LINES && target != LongPressKeyTarget.ENTER -> defaultAction(target)
            action == KeyLongPressAction.OPEN_LANGUAGE_POPUP && target != LongPressKeyTarget.SPACE -> defaultAction(target)
            action == KeyLongPressAction.UNDO_DELETED_TEXT && target == LongPressKeyTarget.BACKSPACE -> defaultAction(target)
            else -> action
        }
    }
}
