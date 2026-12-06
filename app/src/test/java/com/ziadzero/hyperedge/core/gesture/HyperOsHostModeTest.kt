package com.ziadzero.hyperedge.core.gesture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HyperOsHostModeTest {

    @Test
    fun hyperOs3WithJavaDexHostsInLauncher() {
        assertFalse(HyperOsHostMode.shouldHostInSystemUi(hyperOsMajor = 3, sdkInt = 36, miuiHomeHasJavaDex = true))
    }

    @Test
    fun hyperOs4Android17WithoutDexHostsInSystemUi() {
        assertTrue(HyperOsHostMode.shouldHostInSystemUi(hyperOsMajor = 4, sdkInt = 37, miuiHomeHasJavaDex = false))
    }

    @Test
    fun hyperOs4PropAloneHostsInSystemUi() {
        assertTrue(HyperOsHostMode.shouldHostInSystemUi(hyperOsMajor = 4, sdkInt = 36, miuiHomeHasJavaDex = null))
    }

    @Test
    fun unknownPropAndNativeOnlyLauncherHostsInSystemUi() {
        assertTrue(HyperOsHostMode.shouldHostInSystemUi(hyperOsMajor = 0, sdkInt = 36, miuiHomeHasJavaDex = false))
    }

    @Test
    fun unknownPropWithJavaDexStaysInLauncher() {
        assertFalse(HyperOsHostMode.shouldHostInSystemUi(hyperOsMajor = 0, sdkInt = 36, miuiHomeHasJavaDex = true))
    }
}
