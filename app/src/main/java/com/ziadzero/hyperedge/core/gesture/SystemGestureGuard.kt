package com.ziadzero.hyperedge.core.gesture

import android.content.Context
import android.provider.Settings

/**
 * Checks whether system full-screen edge gestures are active so HyperEdge skips injecting hooks
 * cleanly when the user switches to 3-button navigation.
 */
object SystemGestureGuard {
    const val KEY_FORCE_FSG_NAV_BAR = "force_fsg_nav_bar"
    const val KEY_NAVIGATION_MODE = "navigation_mode"
    const val NAV_MODE_GESTURAL = 2

    fun evaluateGestureNavState(forceFsgNavBar: Int, navigationMode: Int): Boolean = when (forceFsgNavBar) {
        1 -> true
        0 -> false
        else -> navigationMode == NAV_MODE_GESTURAL
    }

    fun isSystemGestureNavEnabled(context: Context): Boolean {
        val cr = context.contentResolver ?: return true
        val fsg = runCatching { Settings.Global.getInt(cr, KEY_FORCE_FSG_NAV_BAR, -1) }.getOrDefault(-1)
        val navMode = runCatching { Settings.Secure.getInt(cr, KEY_NAVIGATION_MODE, NAV_MODE_GESTURAL) }
            .getOrDefault(NAV_MODE_GESTURAL)
        return evaluateGestureNavState(fsg, navMode)
    }
}
