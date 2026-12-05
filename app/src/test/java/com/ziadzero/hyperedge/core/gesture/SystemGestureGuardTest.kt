package com.ziadzero.hyperedge.core.gesture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemGestureGuardTest {

    @Test
    fun evaluateGestureNavState_respectsHyperOsFsgSettingFirst() {
        assertTrue(SystemGestureGuard.evaluateGestureNavState(forceFsgNavBar = 1, navigationMode = 0))
        assertTrue(SystemGestureGuard.evaluateGestureNavState(forceFsgNavBar = 1, navigationMode = 2))
        assertFalse(SystemGestureGuard.evaluateGestureNavState(forceFsgNavBar = 0, navigationMode = 2))
        assertFalse(SystemGestureGuard.evaluateGestureNavState(forceFsgNavBar = 0, navigationMode = 0))
    }

    @Test
    fun evaluateGestureNavState_fallsBackToNavigationModeWhenUnset() {
        assertTrue(SystemGestureGuard.evaluateGestureNavState(forceFsgNavBar = -1, navigationMode = 2))
        assertFalse(SystemGestureGuard.evaluateGestureNavState(forceFsgNavBar = -1, navigationMode = 0))
        assertFalse(SystemGestureGuard.evaluateGestureNavState(forceFsgNavBar = -1, navigationMode = 1))
    }
}
