package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemVoiceButtonModeTest {
    @Test fun missingOrUnknownPreferencePreservesCurrentContinuousBehavior() {
        assertEquals(SystemVoiceButtonMode.CONTINUOUS, SystemVoiceButtonMode.fromStored(null))
        assertEquals(SystemVoiceButtonMode.CONTINUOUS, SystemVoiceButtonMode.fromStored("unknown"))
        assertTrue(SystemVoiceButtonMode.CONTINUOUS.repeatsAfterResult)
    }

    @Test fun singleTapRunsOnceAndDoesNotRestartAfterTheFirstResult() {
        val mode = SystemVoiceButtonMode.fromStored("single_tap")
        assertTrue(mode.startsOnTap)
        assertFalse(mode.startsOnLongPress)
        assertFalse(mode.repeatsAfterResult)
    }

    @Test fun holdToTalkStartsOnlyOnLongPressAndStopsOnRelease() {
        val mode = SystemVoiceButtonMode.fromStored("hold_to_talk")
        assertFalse(mode.startsOnTap)
        assertTrue(mode.startsOnLongPress)
        assertFalse(mode.repeatsAfterResult)
    }

    @Test fun systemVoiceOptionsAreVisibleOnlyForAndroidProvider() {
        assertTrue(SystemVoiceButtonSettingsPolicy.isVisible("android"))
        assertEquals(SystemVoiceButtonMode.entries, SystemVoiceButtonSettingsPolicy.availableModes("android"))
        assertFalse(SystemVoiceButtonSettingsPolicy.isVisible("groq"))
        assertTrue(SystemVoiceButtonSettingsPolicy.availableModes("groq").isEmpty())
    }

    @Test fun resultsFollowTheSelectedSessionMode() {
        assertEquals(SystemVoiceResultAction.RESTART, SystemVoiceSessionPolicy.afterResult(SystemVoiceButtonMode.CONTINUOUS, false))
        assertEquals(SystemVoiceResultAction.INSERT_ONCE_AND_STOP, SystemVoiceSessionPolicy.afterResult(SystemVoiceButtonMode.SINGLE_TAP, false))
        assertEquals(SystemVoiceResultAction.COLLECT_AND_RESTART, SystemVoiceSessionPolicy.afterResult(SystemVoiceButtonMode.HOLD_TO_TALK, false))
        assertEquals(SystemVoiceResultAction.FINALIZE_HOLD, SystemVoiceSessionPolicy.afterResult(SystemVoiceButtonMode.HOLD_TO_TALK, true))
    }

    @Test fun holdGestureDistinguishesTapReleaseAndCancelledHold() {
        val tap = SystemVoiceButtonHoldGesture()
        tap.onDown()
        assertEquals(SystemVoiceHoldGestureAction.NONE, tap.onRelease())

        val releasedHold = SystemVoiceButtonHoldGesture()
        releasedHold.onDown()
        assertTrue(releasedHold.onLongPress())
        assertFalse(releasedHold.onLongPress())
        assertEquals(SystemVoiceHoldGestureAction.RELEASE, releasedHold.onRelease())

        val cancelledHold = SystemVoiceButtonHoldGesture()
        cancelledHold.onDown()
        assertTrue(cancelledHold.onLongPress())
        assertEquals(SystemVoiceHoldGestureAction.CANCEL, cancelledHold.onCancel())
    }
}
