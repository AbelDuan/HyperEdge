package com.ziadzero.hyperedge.core.gesture

import android.content.Context
import android.provider.Settings

/**
 * Mirrors Android & HyperOS system haptic switches so HyperEdge never vibrates when system touch
 * haptics or device vibration are disabled.
 */
object SystemHapticPolicy {

    const val KEY_VIBRATE_ON = "vibrate_on"
    @Suppress("DEPRECATION")
    const val KEY_HAPTIC_FEEDBACK_ENABLED = Settings.System.HAPTIC_FEEDBACK_ENABLED
    const val KEY_MIUI_HAPTIC_DISABLE = "haptic_feedback_disable"

    fun isSystemHapticEnabled(
        vibrateOn: Int,
        hapticFeedbackEnabled: Int,
        miuiHapticDisable: Int,
    ): Boolean = vibrateOn != 0 && hapticFeedbackEnabled != 0 && miuiHapticDisable == 0

    fun isSystemHapticEnabled(context: Context): Boolean {
        val cr = context.contentResolver ?: return true
        val vibrateOn = runCatching {
            Settings.System.getInt(cr, KEY_VIBRATE_ON, 1)
        }.getOrDefault(1)
        val hapticEnabled = runCatching {
            Settings.System.getInt(cr, KEY_HAPTIC_FEEDBACK_ENABLED, 1)
        }.getOrDefault(1)
        val miuiDisable = runCatching {
            Settings.System.getInt(cr, KEY_MIUI_HAPTIC_DISABLE, 0)
        }.getOrDefault(0)
        return isSystemHapticEnabled(vibrateOn, hapticEnabled, miuiDisable)
    }
}
