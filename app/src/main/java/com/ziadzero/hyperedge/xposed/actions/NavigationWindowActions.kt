package com.ziadzero.hyperedge.xposed.actions

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.HookRegistry
import com.ziadzero.hyperedge.xposed.Reflect
import java.lang.ref.WeakReference

/**
 * Handles navigation and windowing actions (Home, Recents, Previous App, Floating Window,
 * One-Handed mode, Split Screen, and key injection).
 */
internal object NavigationWindowActions {

    @Volatile private var oneHandedRef: WeakReference<Any>? = null
    @Volatile private var soscSplitRef: WeakReference<Any>? = null

    fun installHooks(registry: HookRegistry, cl: ClassLoader) {
        captureSingleton(registry, cl, "sysui.onehanded", "com.android.wm.shell.onehanded.OneHandedController", "onInit") {
            oneHandedRef = WeakReference(it)
        }
        captureSingleton(registry, cl, "sysui.sosc", "com.android.wm.shell.sosc.SoScSplitScreenController", "onInit") {
            soscSplitRef = WeakReference(it)
        }
    }

    fun saveState(out: MutableMap<String, Any>) {
        oneHandedRef?.get()?.let { out["sysui.onehanded"] = it }
        soscSplitRef?.get()?.let { out["sysui.sosc"] = it }
    }

    fun restoreState(state: Map<*, *>) {
        state["sysui.onehanded"]?.let { oneHandedRef = WeakReference(it) }
        state["sysui.sosc"]?.let { soscSplitRef = WeakReference(it) }
    }

    fun performHome(context: Context) {
        if (injectKey(context, KeyEvent.KEYCODE_HOME)) return
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(homeIntent)
    }

    fun performRecents(context: Context, commandQueue: Any?) {
        if (commandQueue != null && runCatching { Reflect.callMethod(commandQueue, "toggleRecentApps") }.isSuccess) {
            return
        }
        injectKey(context, KeyEvent.KEYCODE_APP_SWITCH)
    }

    @Suppress("DEPRECATION")
    fun performPreviousApp(context: Context, commandQueue: Any?) {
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
        performRecents(context, commandQueue)
    }

    fun performFloatingWindow(context: Context) {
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

    fun performOneHanded() {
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

    fun performSplitScreen(commandQueue: Any?) {
        if (commandQueue != null && runCatching { Reflect.callMethod(commandQueue, "toggleSplitScreen") }.isSuccess) {
            return
        }
        val sosc = soscSplitRef?.get() ?: return
        runCatching { Reflect.callMethod(sosc, "splitPrimaryTask", 0, 0) }
    }

    fun injectKey(context: Context, keyCode: Int): Boolean {
        val im = context.getSystemService(InputManager::class.java) ?: return false
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(
            now, now, KeyEvent.ACTION_DOWN, keyCode, 0, 0,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
            KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD,
        )
        val up = KeyEvent(
            now, now, KeyEvent.ACTION_UP, keyCode, 0, 0,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
            KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD,
        )
        return runCatching {
            val okDown = Reflect.callMethod(im, "injectInputEvent", down, 0) as Boolean
            val okUp = Reflect.callMethod(im, "injectInputEvent", up, 0) as Boolean
            okDown && okUp
        }.getOrDefault(false)
    }
}
