package com.ziadzero.hyperedge.xposed.actions

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Handler
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.Reflect
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Handles media playback, volume/ringer, screen lock, screenshot, auto-rotate, app launch,
 * and camera torch toggle/tracking.
 */
internal object MediaAndToolActions {

    private val torchTrackerInit = AtomicBoolean(false)

    @Volatile private var torchEnabled = false
    @Volatile private var torchCameraId: String? = null
    @Volatile private var torchCallback: CameraManager.TorchCallback? = null

    fun initTorchTracker(context: Context, mainHandler: Handler) {
        if (!torchTrackerInit.compareAndSet(false, true)) return
        EdgeLog.safeRun("TorchTracker.init") {
            val cm = context.getSystemService(CameraManager::class.java) ?: return
            val id = findFlashCameraId(cm) ?: return
            torchCameraId = id
            val cb = object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (cameraId == id) {
                        torchEnabled = enabled
                    }
                }
            }
            torchCallback = cb
            cm.registerTorchCallback(cb, mainHandler)
        }
    }

    fun unregisterTorchTracker(context: Context) {
        val cb = torchCallback ?: return
        torchCallback = null
        torchTrackerInit.set(false)
        runCatching {
            context.getSystemService(CameraManager::class.java)?.unregisterTorchCallback(cb)
        }
    }

    fun performFlashlight(context: Context) {
        val cm = context.getSystemService(CameraManager::class.java) ?: return
        val id = torchCameraId ?: findFlashCameraId(cm)?.also { torchCameraId = it } ?: return
        runCatching {
            val target = !torchEnabled
            cm.setTorchMode(id, target)
            torchEnabled = target
        }
    }

    fun performScreenOff(context: Context) {
        val pm = context.getSystemService(PowerManager::class.java) ?: return
        val now = SystemClock.uptimeMillis()
        val ok = runCatching {
            Reflect.callMethod(pm, "goToSleep", now)
        }.isSuccess
        if (!ok) {
            runCatching {
                Reflect.callMethod(pm, "goToSleep", now, 0, 0)
            }
        }
    }

    fun performScreenshot(context: Context, mainHandler: Handler) {
        val helperClass = Reflect.findClass("com.android.internal.util.ScreenshotHelper", null)
        if (helperClass != null) {
            val ok = runCatching {
                val helper = Reflect.newInstance(helperClass, context)
                Reflect.callMethod(helper, "takeScreenshot", 1, mainHandler, null)
            }.isSuccess
            if (ok) return
        }
        NavigationWindowActions.injectKey(context, KeyEvent.KEYCODE_SYSRQ)
    }

    fun performLaunchApp(context: Context, appPackage: String?) {
        if (appPackage.isNullOrBlank()) return
        val launchIntent = context.packageManager.getLaunchIntentForPackage(appPackage) ?: return
        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        )
        context.startActivity(launchIntent)
    }

    fun dispatchMediaKey(context: Context, keyCode: Int) {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    fun performVolumePanel(context: Context) {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        am.adjustVolume(AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
    }

    fun performRingerMode(context: Context) {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        val next = when (am.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        val setOk = runCatching {
            am.ringerMode = next
            true
        }.getOrDefault(false)
        if (!setOk && next == AudioManager.RINGER_MODE_SILENT) {
            runCatching { am.ringerMode = AudioManager.RINGER_MODE_NORMAL }
        }
        runCatching {
            am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
        }
    }

    fun performAutoRotate(context: Context) {
        val cr = context.contentResolver ?: return
        val current = runCatching {
            Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0)
        }.getOrDefault(0)
        val next = if (current == 1) 0 else 1
        Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, next)
    }

    private fun findFlashCameraId(cm: CameraManager): String? {
        val ids = runCatching { cm.cameraIdList }.getOrNull() ?: return null
        var fallbackId: String? = null
        for (id in ids) {
            val chars = runCatching { cm.getCameraCharacteristics(id) }.getOrNull() ?: continue
            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            if (!hasFlash) continue
            if (chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK) {
                return id
            }
            if (fallbackId == null) fallbackId = id
        }
        return fallbackId
    }
}
