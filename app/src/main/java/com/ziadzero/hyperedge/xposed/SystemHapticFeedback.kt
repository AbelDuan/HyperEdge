package com.ziadzero.hyperedge.xposed

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View
import com.ziadzero.hyperedge.core.gesture.SystemHapticPolicy

/**
 * Triggers HyperOS's authentic Back-Gesture linear-motor haptic waveforms (`HapticFeedbackCompat`
 * in Launcher and `miui.util.HapticFeedbackUtil` V2 ID `0` / Linear IDs `162` & `163`), synced
 * strictly with Android & HyperOS haptic toggles and intensity settings.
 */
internal object SystemHapticFeedback {

    private const val EXT_HAPTIC_V2_GESTURE_BACK = 0
    private const val EXT_HAPTIC_LINEAR_GESTURE_READY = 162
    private const val EXT_HAPTIC_LINEAR_GESTURE_HAND_UP = 163

    private const val CLS_LAUNCHER_HAPTIC_COMPAT = "com.miui.home.common.hapticfeedback.HapticFeedbackCompat"
    private const val CLS_MIUI_HAPTIC_UTIL = "miui.util.HapticFeedbackUtil"

    private val utilLock = Any()
    @Volatile private var miuiHapticUtil: Any? = null

    fun performGestureReady(
        context: Context,
        anchorView: View?,
        launcherClassLoader: ClassLoader? = null,
    ) {
        if (!SystemHapticPolicy.isSystemHapticEnabled(context)) return

        if (performLauncherCompat(launcherClassLoader, "performGestureReadyBack")) return
        if (performMiuiExtBackHaptic(context, isHandUp = false)) return

        val feedbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
        } else {
            HapticFeedbackConstants.GESTURE_START
        }

        if (anchorView != null && anchorView.isAttachedToWindow) {
            val handled = runCatching { anchorView.performHapticFeedback(feedbackConst) }
                .getOrDefault(false)
            if (handled) return
        }

        val vib = context.getSystemService(Vibrator::class.java) ?: return
        runCatching {
            val attrs = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
            vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK), attrs)
        }
    }

    fun performGestureHandUp(
        context: Context,
        launcherClassLoader: ClassLoader? = null,
    ) {
        if (!SystemHapticPolicy.isSystemHapticEnabled(context)) return

        if (performLauncherCompat(launcherClassLoader, "performGestureBackHandUp")) return
        performMiuiExtBackHaptic(context, isHandUp = true)
    }

    fun release() {
        val existing = synchronized(utilLock) {
            val u = miuiHapticUtil
            miuiHapticUtil = null
            u
        }
        if (existing != null) {
            runCatching { Reflect.callMethod(existing, "release") }
        }
    }

    private fun performLauncherCompat(cl: ClassLoader?, methodName: String): Boolean {
        if (cl == null) return false
        return runCatching {
            val compatClass = Reflect.findClass(CLS_LAUNCHER_HAPTIC_COMPAT, cl) ?: return false
            val instance = Reflect.callStaticMethod(compatClass, "getInstance") ?: return false
            Reflect.callMethod(instance, methodName)
            true
        }.getOrDefault(false)
    }

    private fun performMiuiExtBackHaptic(context: Context, isHandUp: Boolean): Boolean {
        val utilClass = Reflect.findClass(CLS_MIUI_HAPTIC_UTIL, context.classLoader)
            ?: Reflect.findClass(CLS_MIUI_HAPTIC_UTIL, null)
            ?: return false
        val util = getOrCreateUtil(context, utilClass) ?: return false

        val isV2 = runCatching {
            Reflect.callStaticMethod(utilClass, "isSupportHapticVersion2") as? Boolean
        }.getOrNull() ?: false

        val primaryId = if (isV2) {
            EXT_HAPTIC_V2_GESTURE_BACK
        } else if (isHandUp) {
            EXT_HAPTIC_LINEAR_GESTURE_HAND_UP
        } else {
            EXT_HAPTIC_LINEAR_GESTURE_READY
        }

        if (tryPerformExt(util, primaryId)) return true

        if (isV2) {
            val linearFallbackId = if (isHandUp) {
                EXT_HAPTIC_LINEAR_GESTURE_HAND_UP
            } else {
                EXT_HAPTIC_LINEAR_GESTURE_READY
            }
            return tryPerformExt(util, linearFallbackId)
        }
        return false
    }

    private fun tryPerformExt(util: Any, effectId: Int): Boolean {
        val supported = runCatching {
            Reflect.callMethod(util, "isSupportExtHapticFeedback", effectId) as? Boolean
        }.getOrNull() ?: false
        if (!supported) return false

        val twoArgOk = runCatching {
            Reflect.callMethod(util, "performExtHapticFeedback", effectId, false) as? Boolean
        }.getOrNull()
        if (twoArgOk != null) return twoArgOk

        return runCatching {
            Reflect.callMethod(util, "performExtHapticFeedback", effectId) as? Boolean
        }.getOrNull() ?: false
    }

    private fun getOrCreateUtil(context: Context, utilClass: Class<*>): Any? {
        miuiHapticUtil?.let { return it }
        synchronized(utilLock) {
            miuiHapticUtil?.let { return it }
            val appCtx = context.applicationContext ?: context
            val created = runCatching { Reflect.newInstance(utilClass, appCtx, false) }.getOrNull()
            miuiHapticUtil = created
            return created
        }
    }
}
