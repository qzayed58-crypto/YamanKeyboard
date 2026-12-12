package com.yaman.keyboard.ime

/** Activation and session behavior for the Android system voice button only. */
enum class SystemVoiceButtonMode(val storedValue: String) {
    CONTINUOUS("continuous"),
    SINGLE_TAP("single_tap"),
    HOLD_TO_TALK("hold_to_talk");

    val startsOnTap: Boolean get() = this != HOLD_TO_TALK
    val startsOnLongPress: Boolean get() = this == HOLD_TO_TALK
    val repeatsAfterResult: Boolean get() = this == CONTINUOUS

    companion object {
        const val PREFERENCE_KEY = "system_voice_button_mode_v1"

        fun fromStored(value: String?): SystemVoiceButtonMode =
            entries.firstOrNull { it.storedValue == value } ?: CONTINUOUS
    }
}

internal object SystemVoiceButtonSettingsPolicy {
    fun isVisible(voiceProvider: String): Boolean = voiceProvider == "android"

    fun availableModes(voiceProvider: String): List<SystemVoiceButtonMode> =
        if (isVisible(voiceProvider)) SystemVoiceButtonMode.entries else emptyList()
}

internal enum class SystemVoiceResultAction {
    RESTART,
    INSERT_ONCE_AND_STOP,
    COLLECT_AND_RESTART,
    FINALIZE_HOLD,
}

internal object SystemVoiceSessionPolicy {
    fun afterResult(mode: SystemVoiceButtonMode?, holdReleased: Boolean): SystemVoiceResultAction = when (mode) {
        SystemVoiceButtonMode.SINGLE_TAP -> SystemVoiceResultAction.INSERT_ONCE_AND_STOP
        SystemVoiceButtonMode.HOLD_TO_TALK -> if (holdReleased) {
            SystemVoiceResultAction.FINALIZE_HOLD
        } else {
            SystemVoiceResultAction.COLLECT_AND_RESTART
        }
        SystemVoiceButtonMode.CONTINUOUS, null -> SystemVoiceResultAction.RESTART
    }
}

internal enum class SystemVoiceHoldGestureAction { NONE, RELEASE, CANCEL }

internal class SystemVoiceButtonHoldGesture {
    private var pressed = false
    private var started = false

    fun onDown() {
        pressed = true
        started = false
    }

    fun onLongPress(): Boolean {
        if (!pressed || started) return false
        started = true
        return true
    }

    fun onRelease(): SystemVoiceHoldGestureAction {
        if (!pressed) return SystemVoiceHoldGestureAction.NONE
        pressed = false
        val didStart = started
        started = false
        return if (didStart) SystemVoiceHoldGestureAction.RELEASE else SystemVoiceHoldGestureAction.NONE
    }

    fun onCancel(): SystemVoiceHoldGestureAction {
        if (!pressed) return SystemVoiceHoldGestureAction.NONE
        pressed = false
        val didStart = started
        started = false
        return if (didStart) SystemVoiceHoldGestureAction.CANCEL else SystemVoiceHoldGestureAction.NONE
    }
}
