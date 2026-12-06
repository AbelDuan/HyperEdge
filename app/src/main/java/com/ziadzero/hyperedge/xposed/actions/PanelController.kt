package com.ziadzero.hyperedge.xposed.actions

import android.content.Context
import android.os.Handler
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.HookRegistry
import com.ziadzero.hyperedge.xposed.Reflect
import java.lang.ref.WeakReference

/**
 * Manages HyperOS Control Center, Notification Shade, and `CommandQueue` hooks, including smooth
 * shade/control-center collapsing before navigation actions and seamless cross-panel switching.
 */
internal object PanelController {

    private const val PANEL_COLLAPSE_DELAY_MS = 150L
    private const val PANEL_SWITCH_DELAY_MS = 120L

    @Volatile private var controlCenterRef: WeakReference<Any>? = null
    @Volatile private var shadeControllerRef: WeakReference<Any>? = null
    @Volatile private var commandQueueRef: WeakReference<Any>? = null

    fun installHooks(registry: HookRegistry, cl: ClassLoader) {
        captureSingleton(registry, cl, "sysui.cc", "com.miui.systemui.controlcenter.ControlCenterImpl", "start") {
            controlCenterRef = WeakReference(it)
        }
        captureSingleton(registry, cl, "sysui.shade", "com.android.systemui.shade.ShadeControllerImpl", "expandToNotifications") {
            shadeControllerRef = WeakReference(it)
        }
        captureSingleton(registry, cl, "sysui.cq", "com.android.systemui.statusbar.CommandQueue", "toggleRecentApps") {
            commandQueueRef = WeakReference(it)
        }
    }

    fun saveState(out: MutableMap<String, Any>) {
        controlCenterRef?.get()?.let { out["sysui.cc"] = it }
        shadeControllerRef?.get()?.let { out["sysui.shade"] = it }
        commandQueueRef?.get()?.let { out["sysui.cq"] = it }
    }

    fun restoreState(state: Map<*, *>) {
        state["sysui.cc"]?.let { controlCenterRef = WeakReference(it) }
        state["sysui.shade"]?.let { shadeControllerRef = WeakReference(it) }
        state["sysui.cq"]?.let { commandQueueRef = WeakReference(it) }
    }

    fun commandQueue(): Any? = commandQueueRef?.get()

    fun runAfterCollapse(
        mainHandler: Handler,
        delayMs: Long = PANEL_COLLAPSE_DELAY_MS,
        block: () -> Unit,
    ) {
        if (collapseOpenPanelIfNeeded()) {
            mainHandler.postDelayed({ EdgeLog.safeRun("Execute.postCollapse", block) }, delayMs)
        } else {
            block()
        }
    }

    fun performNotifications(context: Context, mainHandler: Handler) {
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

    fun performControlCenter(mainHandler: Handler) {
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

    private fun expandControlCenterOnly() {
        val cc = controlCenterRef?.get()
        if (cc != null && runCatching { Reflect.callMethod(cc, "expand", true) }.isSuccess) {
            return
        }
        val cq = commandQueueRef?.get() ?: return
        runCatching { Reflect.callMethod(cq, "animateExpandSettingsPanel", *arrayOf<Any?>(null)) }
    }
}
