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
 * hold. This bridge therefore runs inside the security-center process: it observes the private
 * counter written by [DockSidebarActions] and calls the very same
 * `DockWindowManager.showSidebar()` that the launcher invokes on a real sidebar gesture.
 *
 * ROM-specific anchors (`ub.l0` / `L2`) are isolated here so a HyperOS update can be repaired by
 * touching this file only.
 */
internal object DockSidebarBridge {

    private const val SERVICE_CLASS = "com.miui.gamebooster.service.DockWindowManagerService"
    private const val MANAGER_CLASS = "ub.l0"
    private const val SHOW_SIDEBAR_METHOD = "L2"

    @Volatile private var serviceRef: WeakReference<Any>? = null
    @Volatile private var managerFieldName: String? = null
    @Volatile private var observer: ContentObserver? = null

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
        EdgeLog.i("DockSidebarBridge installed in security center")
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
            val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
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
        val fieldName = resolveManagerFieldName(service)
        if (fieldName == null) {
            EdgeLog.e("DockSidebarBridge: DockWindowManager field not found on ${service.javaClass.name}")
            return
        }
        val manager = runCatching {
            Reflect.findField(service.javaClass, fieldName)?.get(service)
        }.getOrNull()
        if (manager == null) {
            EdgeLog.e("DockSidebarBridge: DockWindowManager instance is null")
            return
        }
        runCatching { Reflect.callMethod(manager, SHOW_SIDEBAR_METHOD) }
            .onSuccess { EdgeLog.i("Sidebar shown through the native dock controller") }
            .onFailure { EdgeLog.e("DockSidebarBridge: showSidebar failed", it) }
    }

    /**
     * Locates the `DockWindowManager` holder without trusting obfuscated field names: the field
     * whose declared type exposes a no-argument `showSidebar()`-shaped method is the one.
     */
    private fun resolveManagerFieldName(service: Any): String? {
        managerFieldName?.let { return it }
        for (field in service.javaClass.declaredFields) {
            val type = field.type
            if (type.name == MANAGER_CLASS ||
                type.declaredMethods.any { it.name == SHOW_SIDEBAR_METHOD && it.parameterCount == 0 }
            ) {
                runCatching { field.isAccessible = true }
                managerFieldName = field.name
                return field.name
            }
        }
        return null
    }
}
