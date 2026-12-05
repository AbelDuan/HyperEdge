package com.ziadzero.hyperedge.xposed.systemui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.input.InputManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.HookRegistry
import com.ziadzero.hyperedge.xposed.Reflect
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Executes actions directly inside `com.android.systemui` using verified HyperOS & AOSP APIs.
 * Automatically collapses open Notification Shade / Control Center panels before navigation or
 * window actions and supports seamless Notifications <-> Control Center switching.
 */
internal object HyperActionExecutor {

    private const val PANEL_COLLAPSE_DELAY_MS = 150L
    private const val PANEL_SWITCH_DELAY_MS = 120L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val torchTrackerInit = AtomicBoolean(false)

    @Volatile private var torchEnabled = false
    @Volatile private var torchCameraId: String? = null
    @Volatile private var torchCallback: CameraManager.TorchCallback? = null

    @Volatile private var controlCenterRef: WeakReference<Any>? = null
    @Volatile private var shadeControllerRef: WeakReference<Any>? = null
    @Volatile private var commandQueueRef: WeakReference<Any>? = null
    @Volatile private var oneHandedRef: WeakReference<Any>? = null
    @Volatile private var soscSplitRef: WeakReference<Any>? = null

    fun installControllerHooks(registry: HookRegistry, cl: ClassLoader) {
        captureSingleton(registry, cl, "sysui.cc", "com.miui.systemui.controlcenter.ControlCenterImpl", "start") {
            controlCenterRef = WeakReference(it)
        }
        captureSingleton(registry, cl, "sysui.shade", "com.android.systemui.shade.ShadeControllerImpl", "expandToNotifications") {
            shadeControllerRef = WeakReference(it)
        }
        captureSingleton(registry, cl, "sysui.cq", "com.android.systemui.statusbar.CommandQueue", "toggleRecentApps") {
            commandQueueRef = WeakReference(it)
        }
        captureSingleton(registry, cl, "sysui.onehanded", "com.android.wm.shell.onehanded.OneHandedController", "onInit") {
            oneHandedRef = WeakReference(it)
        }
        captureSingleton(registry, cl, "sysui.sosc", "com.android.wm.shell.sosc.SoScSplitScreenController", "onInit") {
            soscSplitRef = WeakReference(it)
        }
    }

    fun saveState(out: MutableMap<String, Any>) {
        controlCenterRef?.get()?.let { out["sysui.cc"] = it }
        shadeControllerRef?.get()?.let { out["sysui.shade"] = it }
        commandQueueRef?.get()?.let { out["sysui.cq"] = it }
        oneHandedRef?.get()?.let { out["sysui.onehanded"] = it }
        soscSplitRef?.get()?.let { out["sysui.sosc"] = it }
    }

    fun restoreState(state: Map<*, *>) {
        state["sysui.cc"]?.let { controlCenterRef = WeakReference(it) }
        state["sysui.shade"]?.let { shadeControllerRef = WeakReference(it) }
        state["sysui.cq"]?.let { commandQueueRef = WeakReference(it) }
        state["sysui.onehanded"]?.let { oneHandedRef = WeakReference(it) }
        state["sysui.sosc"]?.let { soscSplitRef = WeakReference(it) }
    }

    fun initTorchTracker(context: Context) {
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

    private fun captureSingleton(
        registry: HookRegistry,
        cl: ClassLoader,
        idBase: String,
        className: String,
        anchorMethod: String,
        onCaptured: (Any) -> Unit,
    ) {
        val clazz = Reflect.findClass(className, cl) ?: return
        registry.hookAllConstructors("$idBase.ctor", clazz) { chain ->
            val result = chain.proceed()
            chain.thisObject?.let(onCaptured)
            result
        }
        registry.hookAllMethods("$idBase.method", clazz, anchorMethod) { chain ->
            chain.thisObject?.let(onCaptured)
            chain.proceed()
        }
    }

    fun execute(context: Context, action: EdgeAction, appPackage: String? = null) {
        if (action == EdgeAction.NONE) return
        EdgeLog.safeRun("Execute.${action.id}") {
            when (action) {
                EdgeAction.NONE -> Unit
                EdgeAction.BACK -> injectKey(context, KeyEvent.KEYCODE_BACK)
                EdgeAction.HOME -> runAfterPanelCollapse { performHome(context) }
                EdgeAction.RECENTS -> runAfterPanelCollapse { performRecents(context) }
                EdgeAction.PREVIOUS_APP -> runAfterPanelCollapse { performPreviousApp(context) }
                EdgeAction.NOTIFICATIONS -> performNotifications(context)
                EdgeAction.CONTROL_CENTER -> performControlCenter()
                EdgeAction.FLOATING_WINDOW -> runAfterPanelCollapse { performFloatingWindow(context) }
                EdgeAction.ONE_HANDED -> runAfterPanelCollapse { performOneHanded() }
                EdgeAction.SPLIT_SCREEN -> runAfterPanelCollapse { performSplitScreen() }
                EdgeAction.SCREEN_OFF -> performScreenOff(context)
                EdgeAction.SCREENSHOT -> performScreenshot(context)
                EdgeAction.LAUNCH_APP -> runAfterPanelCollapse { performLaunchApp(context, appPackage) }
                EdgeAction.FLASHLIGHT -> performFlashlight(context)
                EdgeAction.PLAY_PAUSE -> dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                EdgeAction.NEXT_TRACK -> dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT)
                EdgeAction.PREV_TRACK -> dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                EdgeAction.VOLUME_PANEL -> performVolumePanel(context)
                EdgeAction.RINGER_MODE -> performRingerMode(context)
                EdgeAction.AUTO_ROTATE -> performAutoRotate(context)
            }
        }
    }

    private fun isControlCenterExpanded(): Boolean {
        val cc = controlCenterRef?.get() ?: return false
        return runCatching {
            Reflect.callMethod(cc, "getExpanded") as? Boolean
        }.getOrDefault(false) ?: false
    }

    private fun isShadeExpanded(): Boolean {
        val shade = shadeControllerRef?.get() ?: return false
        return runCatching {
            Reflect.callMethod(shade, "isExpandedVisible") as? Boolean
        }.getOrDefault(false) ?: false
    }

    private fun collapseControlCenterIfOpen(): Boolean {
        if (!isControlCenterExpanded()) return false
        val cc = controlCenterRef?.get() ?: return false
        return runCatching {
            Reflect.callMethod(cc, "collapse", true)
            true
        }.getOrDefault(false)
    }

    private fun collapseShadeIfOpen(): Boolean {
        if (!isShadeExpanded()) return false
        val shade = shadeControllerRef?.get() ?: return false
        if (runCatching { Reflect.callMethod(shade, "collapseShade") }.isSuccess) {
            return true
        }
        return runCatching {
            Reflect.callMethod(shade, "animateCollapseShade", 0)
            true
        }.getOrDefault(false)
    }

    private fun collapseOpenPanelIfNeeded(): Boolean {
        val collapsedCc = collapseControlCenterIfOpen()
        val collapsedShade = collapseShadeIfOpen()
        return collapsedCc || collapsedShade
    }

    private fun runAfterPanelCollapse(delayMs: Long = PANEL_COLLAPSE_DELAY_MS, block: () -> Unit) {
        if (collapseOpenPanelIfNeeded()) {
            mainHandler.postDelayed({ EdgeLog.safeRun("Execute.postCollapse", block) }, delayMs)
        } else {
            block()
        }
    }

    private fun performHome(context: Context) {
        if (injectKey(context, KeyEvent.KEYCODE_HOME)) return
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(homeIntent)
    }

    private fun performRecents(context: Context) {
        val cq = commandQueueRef?.get()
        if (cq != null && runCatching { Reflect.callMethod(cq, "toggleRecentApps") }.isSuccess) {
            return
        }
        injectKey(context, KeyEvent.KEYCODE_APP_SWITCH)
    }

    @Suppress("DEPRECATION")
    private fun performPreviousApp(context: Context) {
        val am = context.getSystemService(ActivityManager::class.java) ?: return
        val tasks = runCatching { am.getRunningTasks(8) }.getOrNull().orEmpty()
        if (tasks.size >= 2) {
            val currentPkg = tasks.firstOrNull()?.topActivity?.packageName
            val prev = tasks.drop(1).firstOrNull { info ->
                val pkg = info.topActivity?.packageName
                pkg != null &&
                    pkg != currentPkg &&
                    pkg != "com.android.systemui" &&
                    pkg != "com.miui.home" &&
                    pkg != "com.mi.android.globallauncher"
            } ?: tasks[1]

            val moved = runCatching {
                am.moveTaskToFront(prev.taskId, ActivityManager.MOVE_TASK_WITH_HOME)
            }.isSuccess
            if (moved) return
        }
        performRecents(context)
    }

    private fun performNotifications(context: Context) {
        if (collapseControlCenterIfOpen()) {
            mainHandler.postDelayed(
                { EdgeLog.safeRun("ExpandNotifications") { expandNotificationsOnly(context) } },
                PANEL_SWITCH_DELAY_MS,
            )
            return
        }
        if (collapseShadeIfOpen()) return
        expandNotificationsOnly(context)
    }

    private fun expandNotificationsOnly(context: Context) {
        val shade = shadeControllerRef?.get()
        if (shade != null && runCatching { Reflect.callMethod(shade, "expandToNotifications") }.isSuccess) {
            return
        }
        val cq = commandQueueRef?.get()
        if (cq != null && runCatching { Reflect.callMethod(cq, "animateExpandNotificationsPanel") }.isSuccess) {
            return
        }
        val sbm = context.getSystemService("statusbar") ?: return
        runCatching { Reflect.callMethod(sbm, "expandNotificationsPanel") }
    }

    private fun performControlCenter() {
        if (collapseShadeIfOpen()) {
            mainHandler.postDelayed(
                { EdgeLog.safeRun("ExpandControlCenter") { expandControlCenterOnly() } },
                PANEL_SWITCH_DELAY_MS,
            )
            return
        }
        if (collapseControlCenterIfOpen()) return
        expandControlCenterOnly()
    }

    private fun expandControlCenterOnly() {
        val cc = controlCenterRef?.get()
        if (cc != null && runCatching { Reflect.callMethod(cc, "expand", true) }.isSuccess) {
            return
        }
        val cq = commandQueueRef?.get() ?: return
        runCatching { Reflect.callMethod(cq, "animateExpandSettingsPanel", *arrayOf<Any?>(null)) }
    }

    private fun performFloatingWindow(context: Context) {
        val mwUtils = Reflect.findClass("android.util.MiuiMultiWindowUtils", context.classLoader)
            ?: Reflect.findClass("android.util.MiuiMultiWindowUtils", null)
        if (mwUtils == null) {
            EdgeLog.d("MiuiMultiWindowUtils not found")
            return
        }
        val started = runCatching {
            Reflect.callStaticMethod(mwUtils, "startSmallFreeformForControlCenter", context)
        }.isSuccess
        if (!started) {
            runCatching {
                Reflect.callStaticMethod(mwUtils, "startSmallFreeform", context)
            }
        }
    }

    private fun performOneHanded() {
        val ohc = oneHandedRef?.get() ?: return
        val inOneHanded = runCatching {
            val state = Reflect.getObjectField(ohc, "mState") ?: return@runCatching false
            Reflect.callMethod(state, "isInOneHanded") as? Boolean
        }.getOrDefault(false) ?: false

        if (inOneHanded) {
            runCatching { Reflect.callMethod(ohc, "stopOneHanded") }
        } else {
            runCatching { Reflect.callMethod(ohc, "startOneHanded") }
        }
    }

    private fun performSplitScreen() {
        val cq = commandQueueRef?.get()
        if (cq != null && runCatching { Reflect.callMethod(cq, "toggleSplitScreen") }.isSuccess) {
            return
        }
        val sosc = soscSplitRef?.get() ?: return
        runCatching { Reflect.callMethod(sosc, "splitPrimaryTask", 0, 0) }
    }

    private fun performScreenOff(context: Context) {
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

    private fun performScreenshot(context: Context) {
        val helperClass = Reflect.findClass("com.android.internal.util.ScreenshotHelper", null)
        if (helperClass != null) {
            val ok = runCatching {
                val helper = Reflect.newInstance(helperClass, context)
                Reflect.callMethod(helper, "takeScreenshot", 1, mainHandler, null)
            }.isSuccess
            if (ok) return
        }
        injectKey(context, KeyEvent.KEYCODE_SYSRQ)
    }

    private fun performLaunchApp(context: Context, appPackage: String?) {
        if (appPackage.isNullOrBlank()) return
        val launchIntent = context.packageManager.getLaunchIntentForPackage(appPackage) ?: return
        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        )
        context.startActivity(launchIntent)
    }

    private fun performFlashlight(context: Context) {
        val cm = context.getSystemService(CameraManager::class.java) ?: return
        val id = torchCameraId ?: findFlashCameraId(cm)?.also { torchCameraId = it } ?: return
        runCatching {
            val target = !torchEnabled
            cm.setTorchMode(id, target)
            torchEnabled = target
        }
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

    private fun dispatchMediaKey(context: Context, keyCode: Int) {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun performVolumePanel(context: Context) {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        am.adjustVolume(AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
    }

    private fun performRingerMode(context: Context) {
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

    private fun performAutoRotate(context: Context) {
        val cr = context.contentResolver ?: return
        val current = runCatching {
            Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0)
        }.getOrDefault(0)
        val next = if (current == 1) 0 else 1
        Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, next)
    }

    private fun injectKey(context: Context, keyCode: Int): Boolean {
        val im = context.getSystemService(InputManager::class.java) ?: return false
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(
            now, now, KeyEvent.ACTION_DOWN, keyCode, 0, 0,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
            KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD
        )
        val up = KeyEvent(
            now, now, KeyEvent.ACTION_UP, keyCode, 0, 0,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
            KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD
        )
        return runCatching {
            val okDown = Reflect.callMethod(im, "injectInputEvent", down, 0) as Boolean
            val okUp = Reflect.callMethod(im, "injectInputEvent", up, 0) as Boolean
            okDown && okUp
        }.getOrDefault(false)
    }
}
