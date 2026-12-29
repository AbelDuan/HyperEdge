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

    fun performHome(context: Context, displayId: Int = INVALID_DISPLAY_ID) {
        if (injectKey(context, KeyEvent.KEYCODE_HOME, displayId)) return
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(homeIntent)
    }

    fun performRecents(context: Context, commandQueue: Any?, displayId: Int = INVALID_DISPLAY_ID) {
        if (commandQueue != null && runCatching { Reflect.callMethod(commandQueue, "toggleRecentApps") }.isSuccess) {
            return
        }
        injectKey(context, KeyEvent.KEYCODE_APP_SWITCH, displayId)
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

    /**
     * Mirrors `com.android.systemui.navigationbar.gestural.EdgeBackGestureHandler.sendEvent`:
     * a synthetic BACK/HOME key must carry the display it was triggered on. Without that the
     * dispatcher resolves the key against its default display, so on a foldable the gesture
     * vibrates but the focused app on the other panel never receives the key.
     */
    fun injectKey(context: Context, keyCode: Int, displayId: Int = INVALID_DISPLAY_ID): Boolean {
        val im = context.getSystemService(InputManager::class.java) ?: return false
        val resolvedDisplayId = if (displayId >= 0) {
            displayId
        } else {
            runCatching { context.display?.displayId }.getOrNull() ?: android.view.Display.DEFAULT_DISPLAY
        }
        val now = SystemClock.uptimeMillis()
        val down = makeInjectedKey(now, KeyEvent.ACTION_DOWN, keyCode, resolvedDisplayId)
        val up = makeInjectedKey(now, KeyEvent.ACTION_UP, keyCode, resolvedDisplayId)
        val ok = runCatching {
            val okDown = Reflect.callMethod(im, "injectInputEvent", down, 0) as Boolean
            val okUp = Reflect.callMethod(im, "injectInputEvent", up, 0) as Boolean
            okDown && okUp
        }.getOrDefault(false)
        EdgeLog.i("injectKey code=$keyCode display=$resolvedDisplayId ok=$ok")
        return ok
    }

    private fun makeInjectedKey(now: Long, action: Int, keyCode: Int, displayId: Int): KeyEvent {
        val event = KeyEvent(
            now, now, action, keyCode, 0, 0,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
            KeyEvent.FLAG_FROM_SYSTEM or KeyEvent.FLAG_VIRTUAL_HARD_KEY,
            // Same source the ROM's EdgeBackGestureHandler uses: KEYBOARD | BUTTON class.
            // SYSTEMUI sends 257 (0x101); SOURCE_KEYBOARD alone (0x100) has no class bits.
            InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_CLASS_BUTTON,
        )
        Reflect.callMethod(event, "setDisplayId", displayId)
        return event
    }

    private const val INVALID_DISPLAY_ID = -1
}
