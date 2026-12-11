package com.ziadzero.hyperedge.xposed.dock

import android.content.Context
import android.database.ContentObserver
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.HookRegistry
import com.ziadzero.hyperedge.xposed.Reflect
import com.ziadzero.hyperedge.xposed.actions.DockSidebarActions
import java.lang.ref.WeakReference
import org.json.JSONArray

/**
 * Security-center side of the native HyperOS sidebar ("侧边应用栏" / GlobalDock) action.
 *
 * HyperOS renders the sidebar inside `com.miui.securitycenter`. Its only entry point is
 * `com.miui.sidebar.ISidebarOverlay` exposed by
 * `com.miui.gamebooster.service.DockWindowManagerService`, guarded by
 * `com.miui.securitycenter.permission.ACCESS_SECURITY_CENTER_PROVIDER`, which SystemUI does not
 * hold. This bridge therefore runs inside the security-center process: it observes the private
 * counter written by [DockSidebarActions] and replays the launcher's own two-step sequence on the
 * overlay binder, so no gesture is faked and no permission is bypassed.
 *
 * Sequence used by the real edge swipe (both calls are on `ISidebarOverlay`):
 * 1. `K()` — canShowNewDock(): prepares the sidebar wrapper.
 * 2. `q7(x, y, w, h, radius)` — showNewDockSidebar(): anchors and expands the panel.
 *
 * `DockWindowManager.showSidebar()` (`L2`) is *not* used: it bails out unless
 * `toolbox_invocation_method == SIDEBAR` or the dock type is the game/video toolbox, so it can
 * never expand the sidebar while the user has the swipe-gesture summon mode selected.
 *
 * ROM-specific anchors are declared here so a HyperOS update can be repaired by touching this
 * file only.
 */
internal object DockSidebarBridge {

    private const val SERVICE_CLASS = "com.miui.gamebooster.service.DockWindowManagerService"
    private const val OVERLAY_BINDER_TYPE = "SidebarOverlayBinder"
    private const val PREPARE_METHOD = "K"
    private const val EXPAND_METHOD = "q7"
    private const val PREPARE_DELAY_MS = 300L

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
        if (binder == null) {
            EdgeLog.e("DockSidebarBridge: ${OVERLAY_BINDER_TYPE} field not found on ${service.javaClass.name}")
            return
        }
        val bounds = expandBounds(service)
        val prepared = runCatching { Reflex.callNoArgBoolean(binder, PREPARE_METHOD) }.getOrNull()
        EdgeLog.i("Sidebar prepare: canShow=$prepared bounds=${bounds.contentToString()}")
        // K() prepares the wrapper asynchronously; expand once it exists.
        mainHandler.postDelayed({
            runCatching {
                Reflex.callExpand(binder, EXPAND_METHOD, bounds)
                EdgeLog.i("Sidebar expand dispatched")
            }.onFailure { EdgeLog.e("DockSidebarBridge: expand failed", it) }
        }, PREPARE_DELAY_MS)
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

    /**
     * Anchor rectangle for the panel: the live `DockAssistantView` handle when present, then the
     * bound recorded in secure settings, then a sane left-edge box.
     */
    private fun expandBounds(service: Any): IntArray {
        handleWindowBounds()?.let { return it }
        storedBounds(service)?.let { return it }
        val (width, height) = screenSize(service)
        val handleWidth = (40 * density(service)).toInt().coerceAtLeast(1)
        val handleHeight = (height / 4).coerceAtLeast(1)
        return intArrayOf(0, (height - handleHeight) / 2, handleWidth, handleHeight)
    }

    private fun handleWindowBounds(): IntArray? = runCatching {
        val globalClass = Class.forName("android.view.WindowManagerGlobal")
        val instance = Reflect.callStaticMethod(globalClass, "getInstance") ?: return@runCatching null
        val views = Reflect.getObjectField(instance, "mViews") as? Collection<*> ?: return@runCatching null
        for (item in views) {
            val view = item as? View ?: continue
            if (!view.javaClass.simpleName.contains("DockAssistant", ignoreCase = true)) continue
            if (view.width <= 0 || view.height <= 0) continue
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            return@runCatching intArrayOf(location[0], location[1], view.width, view.height)
        }
        null
    }.getOrNull()

    private fun storedBounds(service: Any): IntArray? = runCatching {
        val context = service as? Context ?: return@runCatching null
        val raw = Settings.Secure.getString(context.contentResolver, "sidebar_bounds") ?: return@runCatching null
        val rect = Rect()
        val array = JSONArray(raw)
        val first = array.optJSONObject(0) ?: return@runCatching null
        rect.set(
            first.optInt("l"),
            first.optInt("t"),
            first.optInt("r"),
            first.optInt("b"),
        )
        if (rect.width() <= 0 || rect.height() <= 0) return@runCatching null
        intArrayOf(rect.left, rect.top, rect.width(), rect.height())
    }.getOrNull()

    private fun screenSize(service: Any): Pair<Int, Int> {
        val context = service as? Context ?: return 1080 to 2400
        val metrics = context.resources.displayMetrics
        return metrics.widthPixels to metrics.heightPixels
    }

    private fun density(service: Any): Float {
        val context = service as? Context ?: return 3f
        return context.resources.displayMetrics.density
    }

    /** Thin reflection helpers for the two obfuscated AIDL shims used above. */
    private object Reflex {

        fun callNoArgBoolean(target: Any, name: String): Boolean {
            var cursor: Class<*>? = target.javaClass
            while (cursor != null) {
                for (method in cursor.declaredMethods) {
                    if (method.name == name && method.parameterCount == 0 &&
                        method.returnType == java.lang.Boolean.TYPE
                    ) {
                        method.isAccessible = true
                        return method.invoke(target) as? Boolean ?: false
                    }
                }
                cursor = cursor.superclass
            }
            throw NoSuchMethodException("${target.javaClass.name}.$name()")
        }

        fun callExpand(target: Any, name: String, bounds: IntArray) {
            var cursor: Class<*>? = target.javaClass
            while (cursor != null) {
                for (method in cursor.declaredMethods) {
                    val types = method.parameterTypes
                    if (method.name == name && types.size == 5 &&
                        types.all { it == java.lang.Integer.TYPE }
                    ) {
                        method.isAccessible = true
                        method.invoke(target, bounds[0], bounds[1], bounds[2], bounds[3], radiusPx(bounds))
                        return
                    }
                }
                cursor = cursor.superclass
            }
            throw NoSuchMethodException("${target.javaClass.name}.$name(int x5)")
        }

        private fun radiusPx(bounds: IntArray): Int = (bounds[2].coerceAtMost(bounds[3]) / 4).coerceAtLeast(1)
    }
}
