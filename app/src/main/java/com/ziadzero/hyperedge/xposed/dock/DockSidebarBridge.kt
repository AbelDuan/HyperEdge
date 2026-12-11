package com.ziadzero.hyperedge.xposed.dock

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.HookRegistry
import com.ziadzero.hyperedge.xposed.Reflect
import com.ziadzero.hyperedge.xposed.actions.DockSidebarActions
import java.lang.ref.WeakReference

/**
 * Security-center side of the native HyperOS sidebar ("侧边应用栏" / GlobalDock) action.
 *
 * HyperOS renders the sidebar inside `com.miui.securitycenter`. Its only entry point is
 * `com.miui.sidebar.ISidebarOverlay` exposed by
 * `com.miui.gamebooster.service.DockWindowManagerService`, guarded by
 * `com.miui.securitycenter.permission.ACCESS_SECURITY_CENTER_PROVIDER`, which SystemUI does not
 * hold. This bridge therefore runs inside the security-center process, observes the private
 * counter written by [DockSidebarActions] and replays the launcher's own sequence on the overlay
 * binder.
 *
 * Launcher sequence (both on `ISidebarOverlay`):
 * 1. `K()` — canShowNewDock(): prepares the sidebar wrapper.
 * 2. `q7(x, y, w, h, radius)` — showNewDockSidebar(): anchors and expands the panel.
 *
 * `DockWindowManager.showSidebar()` (`L2`) is deliberately *not* used: it returns immediately
 * unless `toolbox_invocation_method == SIDEBAR` or the dock type is the game/video toolbox, so it
 * can never expand the sidebar while the user has the swipe-gesture summon mode selected.
 *
 * The anchor rectangle comes from the gesture that triggered the action (screen-space Y of the
 * finger), so the panel appears where the user swiped instead of at a hardcoded slot.
 *
 * ROM-specific anchors are declared here so a HyperOS update can be repaired by touching this
 * file only.
 */
internal object DockSidebarBridge {

    private const val SERVICE_CLASS = "com.miui.gamebooster.service.DockWindowManagerService"
    private const val OVERLAY_BINDER_TYPE = "SidebarOverlayBinder"
    private const val MANAGER_CLASS = "ub.l0"
    private const val PREPARE_METHOD = "K"
    private const val SHOW_METHOD = "L0"
    private const val IS_SHOWN_METHOD = "C1"
    private const val PREPARE_DELAY_MS = 320L
    private const val VERIFY_DELAY_MS = 520L
    private const val MAX_EXPAND_ATTEMPTS = 2

    @Volatile private var serviceRef: WeakReference<Any>? = null
    @Volatile private var observer: ContentObserver? = null

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    fun installHooks(registry: HookRegistry, cl: ClassLoader) {
        val serviceClass = Reflect.findClass(SERVICE_CLASS, cl)
        if (serviceClass == null) {
            EdgeLog.e("DockSidebarBridge: $SERVICE_CLASS not found")
            return
        }
        val onCreate = serviceClass.declaredMethods
            .firstOrNull { it.name == "onCreate" && it.parameterCount == 0 }
        if (onCreate == null) {
            EdgeLog.e("DockSidebarBridge: $SERVICE_CLASS.onCreate not found")
            return
        }
        registry.hook("dock.onCreate", onCreate) { chain ->
            val result = chain.proceed()
            chain.thisObject?.let { service -> attach(service as? Context, service) }
            result
        }
        installLauncherTraceHook(registry, serviceClass)
        EdgeLog.i("DockSidebarBridge installed in security center")
    }

    /**
     * Read-only trace of the launcher's own expand call, so the system placement arguments can be
     * observed on a device where the native gesture is available. Logs only; the call proceeds
     * untouched.
     */
    private fun installLauncherTraceHook(registry: HookRegistry, serviceClass: Class<*>) {
        val binderClass = runCatching {
            Class.forName(serviceClass.name + "\$" + OVERLAY_BINDER_TYPE, false, serviceClass.classLoader)
        }.getOrNull()
        if (binderClass == null) {
            EdgeLog.e("DockSidebarBridge: ${OVERLAY_BINDER_TYPE} class not found for tracing")
            return
        }
        val expand = binderClass.declaredMethods.firstOrNull { method ->
            method.parameterCount == 5 && method.parameterTypes.all { it == java.lang.Integer.TYPE }
        }
        if (expand == null) {
            EdgeLog.e("DockSidebarBridge: launcher expand method not found")
            return
        }
        registry.hook("dock.launcherExpand", expand) { chain ->
            val args = chain.args
            EdgeLog.i(
                "Launcher sidebar expand: x=${args.getOrNull(0)} y=${args.getOrNull(1)} " +
                    "w=${args.getOrNull(2)} h=${args.getOrNull(3)} r=${args.getOrNull(4)}"
            )
            chain.proceed()
        }
    }

    fun detach(context: Context?) {
        val current = observer ?: return
        observer = null
        runCatching { context?.contentResolver?.unregisterContentObserver(current) }
    }

    private fun attach(context: Context?, service: Any) {
        serviceRef = WeakReference(service)
        if (context == null) return
        detach(context)
        runCatching {
            val obs = object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean) {
                    showSidebar()
                }
            }
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(DockSidebarActions.SETTING_KEY),
                false,
                obs,
            )
            observer = obs
            EdgeLog.i("DockSidebarBridge observing ${DockSidebarActions.SETTING_KEY}")
        }.onFailure { EdgeLog.e("DockSidebarBridge observer registration failed", it) }
    }

    private fun showSidebar() {
        val service = serviceRef?.get()
        if (service == null) {
            EdgeLog.e("DockSidebarBridge: dock service not attached yet")
            return
        }
        val binder = resolveOverlayBinder(service)
        val manager = resolveManager(service)
        if (binder == null || manager == null) {
            EdgeLog.e(
                "DockSidebarBridge: anchors missing (binder=${binder != null}, manager=${manager != null})"
            )
            return
        }
        val prepared = runCatching { Reflex.callNoArgBoolean(binder, PREPARE_METHOD) }.getOrNull()
        EdgeLog.i("Sidebar prepare canShow=$prepared")
        mainHandler.postDelayed({ expand(binder, manager, 1) }, PREPARE_DELAY_MS)
    }

    /**
     * Shows the panel through `DockWindowManager.hideOrShowSidebar(true, false)` — the exact call
     * the system makes for the native gesture. It computes its own placement, which is why no
     * anchor rectangle is passed; passing one (the old `q7` path) put the panel wherever the
     * finger happened to be instead of the system slot.
     */
    private fun expand(binder: Any, manager: Any, attempt: Int) {
        runCatching { Reflex.callShow(manager, SHOW_METHOD) }
            .onFailure { EdgeLog.e("DockSidebarBridge: show failed", it) }
            .onSuccess { EdgeLog.i("Sidebar show attempt=$attempt") }

        mainHandler.postDelayed({
            val shown = runCatching { Reflex.callNoArgBoolean(binder, IS_SHOWN_METHOD) }.getOrNull()
            if (shown == false && attempt < MAX_EXPAND_ATTEMPTS) {
                EdgeLog.i("Sidebar not visible yet, showing again")
                expand(binder, manager, attempt + 1)
            } else if (shown == true) {
                EdgeLog.i("Sidebar is on screen")
            }
        }, VERIFY_DELAY_MS)
    }

    /** `com.miui.dock.DockWindowManager` (R8: `ub.l0`) — the object that owns the panel. */
    private fun resolveManager(service: Any): Any? {
        for (field in service.javaClass.declaredFields) {
            val type = field.type
            val looksLikeManager = type.name == MANAGER_CLASS ||
                type.declaredMethods.any { it.name == SHOW_METHOD && it.parameterCount == 2 }
            if (!looksLikeManager) continue
            runCatching { field.isAccessible = true }
            val value = runCatching { field.get(service) }.getOrNull()
            if (value != null) return value
        }
        return null
    }

    /** The `SidebarOverlayBinder` (a service field) is what the launcher talks to. */
    private fun resolveOverlayBinder(service: Any): Any? {
        for (field in service.javaClass.declaredFields) {
            if (!field.type.simpleName.contains(OVERLAY_BINDER_TYPE, ignoreCase = true)) continue
            runCatching { field.isAccessible = true }
            val value = runCatching { field.get(service) }.getOrNull()
            if (value != null) return value
        }
        return null
    }

    /** Thin reflection helpers for the obfuscated AIDL shim above. */
    private object Reflex {

        fun callNoArgBoolean(target: Any, name: String): Boolean {
            for (method in methods(target)) {
                if (method.name == name && method.parameterCount == 0 &&
                    method.returnType == java.lang.Boolean.TYPE
                ) {
                    method.isAccessible = true
                    return method.invoke(target) as? Boolean ?: false
                }
            }
            throw NoSuchMethodException("${target.javaClass.name}.$name()")
        }

        fun callShow(target: Any, name: String) {
            for (method in methods(target)) {
                val types = method.parameterTypes
                if (method.name == name && types.size == 2 &&
                    types[0] == java.lang.Boolean.TYPE && types[1] == java.lang.Boolean.TYPE
                ) {
                    method.isAccessible = true
                    method.invoke(target, true, false)
                    return
                }
            }
            throw NoSuchMethodException("${target.javaClass.name}.$name(boolean, boolean)")
        }

        private fun methods(target: Any): List<java.lang.reflect.Method> {
            val result = ArrayList<java.lang.reflect.Method>()
            var cursor: Class<*>? = target.javaClass
            while (cursor != null) {
                result.addAll(cursor.declaredMethods)
                cursor = cursor.superclass
            }
            return result
        }
    }
}
