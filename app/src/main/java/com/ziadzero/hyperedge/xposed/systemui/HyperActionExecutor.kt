package com.ziadzero.hyperedge.xposed.systemui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.xposed.EdgeLog
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference

/**
 * Executes actions directly inside `com.android.systemui` using verified HyperOS & AOSP APIs.
 * Captures live SystemUI controller singletons via parameter-count-agnostic hooks (`start`, `onInit`,
 * `hookAllConstructors`) so it stays compatible across HyperOS 1 / 2 / 3.
 */
internal object HyperActionExecutor {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var controlCenterRef: WeakReference<Any>? = null
    @Volatile private var shadeControllerRef: WeakReference<Any>? = null
    @Volatile private var commandQueueRef: WeakReference<Any>? = null
    @Volatile private var oneHandedRef: WeakReference<Any>? = null
    @Volatile private var soscSplitRef: WeakReference<Any>? = null

    fun installControllerHooks(cl: ClassLoader) {
        captureSingleton(cl, "com.miui.systemui.controlcenter.ControlCenterImpl", "start") {
            controlCenterRef = WeakReference(it)
        }
        captureSingleton(cl, "com.android.systemui.shade.ShadeControllerImpl", "expandToNotifications") {
            shadeControllerRef = WeakReference(it)
        }
        captureSingleton(cl, "com.android.systemui.statusbar.CommandQueue", "toggleRecentApps") {
            commandQueueRef = WeakReference(it)
        }
        captureSingleton(cl, "com.android.wm.shell.onehanded.OneHandedController", "onInit") {
            oneHandedRef = WeakReference(it)
        }
        captureSingleton(cl, "com.android.wm.shell.sosc.SoScSplitScreenController", "onInit") {
            soscSplitRef = WeakReference(it)
        }
    }

    private fun captureSingleton(
        cl: ClassLoader,
        className: String,
        anchorMethod: String,
        onCaptured: (Any) -> Unit,
    ) {
        val clazz = XposedHelpers.findClassIfExists(className, cl) ?: return
        XposedBridge.hookAllConstructors(clazz, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                param.thisObject?.let(onCaptured)
            }
        })
        XposedBridge.hookAllMethods(clazz, anchorMethod, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                param.thisObject?.let(onCaptured)
            }
        })
    }

    fun execute(context: Context, action: EdgeAction) {
        if (action == EdgeAction.NONE) return
        EdgeLog.safeRun("Execute.${action.id}") {
            when (action) {
                EdgeAction.NONE -> Unit
                EdgeAction.BACK -> injectKey(context, KeyEvent.KEYCODE_BACK)
                EdgeAction.HOME -> performHome(context)
                EdgeAction.RECENTS -> performRecents(context)
                EdgeAction.PREVIOUS_APP -> performPreviousApp(context)
                EdgeAction.NOTIFICATIONS -> performNotifications(context)
                EdgeAction.CONTROL_CENTER -> performControlCenter()
                EdgeAction.FLOATING_WINDOW -> performFloatingWindow(context)
                EdgeAction.ONE_HANDED -> performOneHanded()
                EdgeAction.SPLIT_SCREEN -> performSplitScreen()
                EdgeAction.SCREEN_OFF -> performScreenOff(context)
                EdgeAction.SCREENSHOT -> performScreenshot(context)
            }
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
        if (cq != null && runCatching { XposedHelpers.callMethod(cq, "toggleRecentApps") }.isSuccess) {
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
        val shade = shadeControllerRef?.get()
        if (shade != null) {
            val isExpanded = runCatching {
                XposedHelpers.callMethod(shade, "isExpandedVisible") as? Boolean
            }.getOrDefault(false) ?: false
            if (isExpanded) {
                if (runCatching { XposedHelpers.callMethod(shade, "collapseShade") }.isSuccess) return
            } else {
                if (runCatching { XposedHelpers.callMethod(shade, "expandToNotifications") }.isSuccess) return
            }
        }
        val cq = commandQueueRef?.get()
        if (cq != null && runCatching { XposedHelpers.callMethod(cq, "animateExpandNotificationsPanel") }.isSuccess) {
            return
        }
        val sbm = context.getSystemService("statusbar") ?: return
        runCatching { XposedHelpers.callMethod(sbm, "expandNotificationsPanel") }
    }

    private fun performControlCenter() {
        val cc = controlCenterRef?.get()
        if (cc != null) {
            val expanded = runCatching {
                XposedHelpers.callMethod(cc, "getExpanded") as? Boolean
            }.getOrDefault(false) ?: false
            val ok = runCatching {
                if (expanded) {
                    XposedHelpers.callMethod(cc, "collapse", true)
                } else {
                    XposedHelpers.callMethod(cc, "expand", true)
                }
            }.isSuccess
            if (ok) return
        }
        val cq = commandQueueRef?.get() ?: return
        runCatching { XposedHelpers.callMethod(cq, "animateExpandSettingsPanel", *arrayOf<Any?>(null)) }
    }

    private fun performFloatingWindow(context: Context) {
        val mwUtils = XposedHelpers.findClassIfExists(
            "android.util.MiuiMultiWindowUtils",
            context.classLoader
        ) ?: runCatching { Class.forName("android.util.MiuiMultiWindowUtils") }.getOrNull()
        if (mwUtils == null) {
            EdgeLog.d("MiuiMultiWindowUtils not found")
            return
        }
        val started = runCatching {
            XposedHelpers.callStaticMethod(mwUtils, "startSmallFreeformForControlCenter", context)
        }.isSuccess
        if (!started) {
            runCatching {
                XposedHelpers.callStaticMethod(mwUtils, "startSmallFreeform", context)
            }
        }
    }

    private fun performOneHanded() {
        val ohc = oneHandedRef?.get() ?: return
        val inOneHanded = runCatching {
            val state = XposedHelpers.getObjectField(ohc, "mState")
            XposedHelpers.callMethod(state, "isInOneHanded") as? Boolean
        }.getOrDefault(false) ?: false

        if (inOneHanded) {
            runCatching { XposedHelpers.callMethod(ohc, "stopOneHanded") }
        } else {
            runCatching { XposedHelpers.callMethod(ohc, "startOneHanded") }
        }
    }

    private fun performSplitScreen() {
        val cq = commandQueueRef?.get()
        if (cq != null && runCatching { XposedHelpers.callMethod(cq, "toggleSplitScreen") }.isSuccess) {
            return
        }
        val sosc = soscSplitRef?.get() ?: return
        runCatching { XposedHelpers.callMethod(sosc, "splitPrimaryTask", 0, 0) }
    }

    private fun performScreenOff(context: Context) {
        val pm = context.getSystemService(PowerManager::class.java) ?: return
        val now = SystemClock.uptimeMillis()
        val ok = runCatching {
            XposedHelpers.callMethod(pm, "goToSleep", now)
        }.isSuccess
        if (!ok) {
            runCatching {
                XposedHelpers.callMethod(pm, "goToSleep", now, 0, 0)
            }
        }
    }

    private fun performScreenshot(context: Context) {
        val helperClass = runCatching {
            Class.forName("com.android.internal.util.ScreenshotHelper")
        }.getOrNull()
        if (helperClass != null) {
            val ok = runCatching {
                val helper = XposedHelpers.newInstance(helperClass, context)
                XposedHelpers.callMethod(helper, "takeScreenshot", 1, mainHandler, null)
            }.isSuccess
            if (ok) return
        }
        injectKey(context, KeyEvent.KEYCODE_SYSRQ)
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
            val okDown = XposedHelpers.callMethod(im, "injectInputEvent", down, 0) as Boolean
            val okUp = XposedHelpers.callMethod(im, "injectInputEvent", up, 0) as Boolean
            okDown && okUp
        }.getOrDefault(false)
    }
}
