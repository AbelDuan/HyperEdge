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
    private const val PREPARE_METHOD = "K"
    private const val EXPAND_METHOD = "q7"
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
        val bounds = expandBounds(service, gestureAnchorY(service))
        val prepared = runCatching { Reflex.callNoArgBoolean(binder, PREPARE_METHOD) }.getOrNull()
        EdgeLog.i("Sidebar prepare canShow=$prepared bounds=${bounds.contentToString()}")
        mainHandler.postDelayed({ expand(binder, bounds, 1) }, PREPARE_DELAY_MS)
    }

    /**
     * Expands the panel and, if the first attempt is swallowed by the wrapper's own
     * create/animate race (`dockViewAdded:false` on a cold process), expands once more.
     */
    private fun expand(binder: Any, bounds: IntArray, attempt: Int) {
        runCatching { Reflex.callExpand(binder, EXPAND_METHOD, bounds) }
            .onFailure { EdgeLog.e("DockSidebarBridge: expand failed", it) }
            .onSuccess { EdgeLog.i("Sidebar expand attempt=$attempt bounds=${bounds.contentToString()}") }

        mainHandler.postDelayed({
            val shown = runCatching { Reflex.callNoArgBoolean(binder, IS_SHOWN_METHOD) }.getOrNull()
            if (shown == false && attempt < MAX_EXPAND_ATTEMPTS) {
                EdgeLog.i("Sidebar not visible yet, expanding again")
                expand(binder, bounds, attempt + 1)
            } else if (shown == true) {
                EdgeLog.i("Sidebar is on screen")
            }
        }, VERIFY_DELAY_MS)
    }

    private fun gestureAnchorY(service: Any): Int {
        val context = service as? Context ?: return -1
        return Settings.Global.getInt(context.contentResolver, DockSidebarActions.ANCHOR_KEY, -1)
    }

    /**
     * Anchor rectangle for the panel, in priority order: where the user's finger was, the live
     * `DockAssistantView` handle, the bound recorded in secure settings, then a left-edge box.
     */
    private fun expandBounds(service: Any, anchorY: Int): IntArray {
        val (screenWidth, screenHeight) = screenSize(service)
        val handleWidth = (28 * density(service)).toInt().coerceIn(6, screenWidth)
        val handleHeight = (screenHeight * 0.26f).toInt().coerceAtLeast(96)
        if (anchorY in 1 until screenHeight) {
            return handleBox(anchorY, handleWidth, handleHeight, screenHeight)
        }
        handleWindowBounds()?.let { return it }
        storedBounds(service)?.let { rect ->
            val centerY = rect[1] + rect[3] / 2
            return handleBox(centerY, handleWidth, handleHeight, screenHeight)
        }
        return handleBox(screenHeight / 2, handleWidth, handleHeight, screenHeight)
    }

    /** The dock manager anchors the panel on the *center* of the given rectangle. */
    private fun handleBox(centerY: Int, width: Int, height: Int, screenHeight: Int): IntArray {
        val top = (centerY - height / 2).coerceIn(0, (screenHeight - height).coerceAtLeast(0))
        return intArrayOf(0, top, width, height)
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
        val raw = Settings.Secure.getString(context.contentResolver, "sidebar_bounds")
            ?: return@runCatching null
        val first = JSONArray(raw).optJSONObject(0) ?: return@runCatching null
        val rect = Rect(first.optInt("l"), first.optInt("t"), first.optInt("r"), first.optInt("b"))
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

        fun callExpand(target: Any, name: String, bounds: IntArray) {
            for (method in methods(target)) {
                val types = method.parameterTypes
                if (method.name == name && types.size == 5 && types.all { it == java.lang.Integer.TYPE }) {
                    method.isAccessible = true
                    val radius = (bounds[2].coerceAtMost(bounds[3]) / 2).coerceAtLeast(1)
                    method.invoke(target, bounds[0], bounds[1], bounds[2], bounds[3], radius)
                    return
                }
            }
            throw NoSuchMethodException("${target.javaClass.name}.$name(int x5)")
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
