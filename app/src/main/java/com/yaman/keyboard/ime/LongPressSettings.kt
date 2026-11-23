package com.yaman.keyboard.ime

/** Actions available when one of the three configurable keys is held. */
enum class KeyLongPressAction(val storedValue: String) {
    NONE("none"),
    DELETE_BEFORE_CURSOR("delete_before_cursor"),
    CLEAR_INPUT("clear_input"),
    PROGRESSIVE_DELETE("progressive_delete");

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

    companion object {
        fun fromId(value: String?): LongPressKeyTarget? = values().firstOrNull { it.id == value }

        fun fromKeyAction(action: KeyAction): LongPressKeyTarget? =
            values().firstOrNull { it.keyAction == action }
    }
}

object KeyLongPressSettings {
    val speedOptions = listOf(10, 50, 100)

    fun normalizeSpeed(value: Int): Int = speedOptions.minByOrNull { kotlin.math.abs(it - value) } ?: 10

    fun defaultAction(target: LongPressKeyTarget): KeyLongPressAction = when (target) {
        LongPressKeyTarget.BACKSPACE -> KeyLongPressAction.PROGRESSIVE_DELETE
        LongPressKeyTarget.SPACE, LongPressKeyTarget.ENTER -> KeyLongPressAction.NONE
    }
}
