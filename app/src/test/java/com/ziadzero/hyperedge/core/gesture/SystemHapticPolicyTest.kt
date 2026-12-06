package com.ziadzero.hyperedge.core.gesture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemHapticPolicyTest {

    @Test
    fun enabledWhenAllSystemFlagsAllowHaptics() {
        assertTrue(SystemHapticPolicy.isSystemHapticEnabled(vibrateOn = 1, hapticFeedbackEnabled = 1, miuiHapticDisable = 0))
    }

    @Test
    fun disabledWhenMasterVibrateOnIsZero() {
        assertFalse(SystemHapticPolicy.isSystemHapticEnabled(vibrateOn = 0, hapticFeedbackEnabled = 1, miuiHapticDisable = 0))
    }

    @Test
    fun disabledWhenTouchHapticsIsZero() {
        assertFalse(SystemHapticPolicy.isSystemHapticEnabled(vibrateOn = 1, hapticFeedbackEnabled = 0, miuiHapticDisable = 0))
    }

    @Test
    fun disabledWhenMiuiHapticDisableIsSet() {
        assertFalse(SystemHapticPolicy.isSystemHapticEnabled(vibrateOn = 1, hapticFeedbackEnabled = 1, miuiHapticDisable = 1))
    }
}
