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
 * counter written by [DockSidebarActions] and replays the launcher's own call on the overlay
 * binder.
 *
 * What the native gesture does (captured from a real swipe on HyperOS 3 / Android 17):
 *
 * ```
 * showNewDockFromLauncher x:1127 y:346 w:52 h:115 r:17   isLeft:false   // right edge
 * showNewDockFromLauncher x:45   y:351 w:52 h:115 r:17   isLeft:true    // left edge
 * ```
 *
 * That is a 16dp × 35dp anchor bar inset 13dp from the edge, 105dp from the top, at density 3.28.
 * `DockWindowManager.hideOrShowSidebar()` is *not* used: it only toggles the visibility of the
 * already-built container (which surfaces the small trigger bar, not the panel) and returns early
 * whenever the wrapper already exists.
 *
 * ROM-specific anchors are declared here so a HyperOS update can be repaired by touching this
 * file only.
 */
internal object DockSidebarBridge {

    private const val SERVICE_CLASS = "com.miui.gamebooster.service.DockWindowManagerService"
    private const val OVERLAY_BINDER_TYPE = "SidebarOverlayBinder"
    private const val PREPARE_METHOD = "K"

    /**
     * ROM renames the obfuscated binder methods between builds: OS4.0.100.1 shipped
     * `showNewDockSidebar` as `x7` and `isNewDockShowing` as `E1`, while earlier builds used `q7`
     * and `C1`. Resolve by signature against both known names so a HyperOS update does not need a
     * code change just because ProGuard shuffled the letters again.
     */
    private val EXPAND_METHOD_NAMES = listOf("q7", "x7")
    private val IS_SHOWN_METHOD_NAMES = listOf("C1", "E1")
    private const val VERIFY_DELAY_MS = 600L
    private const val MAX_EXPAND_ATTEMPTS = 2

    // Anchor bar geometry measured from the stock launcher call at density 3.28.
    private const val ANCHOR_MARGIN_DP = 13f
    private const val ANCHOR_WIDTH_DP = 16f
    private const val ANCHOR_HEIGHT_DP = 35f
    private const val ANCHOR_TOP_DP = 105f
    private const val ANCHOR_RADIUS_DP = 5f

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
     * Read-only trace of the launcher's own expand call, so the system placement arguments stay
     * observable on a device where the native gesture is available. Logs only; the call proceeds
     * untouched.
     */
    private fun installLauncherTraceHook(registry: HookRegistry, serviceClass: Class<*>) {
        val binderClass = runCatching {
            Class.forName(serviceClass.name + "\$" + OVERLAY_BINDER_TYPE, false, serviceClass.classLoader)
        }.getOrNull()
        if (binderClass == null) {
            EdgeLog.e("DockSidebarBridge: $OVERLAY_BINDER_TYPE class not found for tracing")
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
        if (binder == null) {
            EdgeLog.e("DockSidebarBridge: ${OVERLAY_BINDER_TYPE} field not found on ${service.javaClass.name}")
            return
        }
        // The wrapper and its app list live on across opens. Re-running prepare/show while the
        // panel is already on screen rebuilds that state and makes the next open wait for the
        // list again, so leave an open panel untouched.
        val alreadyShown = runCatching { Reflex.callNoArgBoolean(binder, IS_SHOWN_METHOD_NAMES) }.getOrNull()
        if (alreadyShown == true) {
            EdgeLog.i("Sidebar already on screen; keep the existing panel")
            return
        }
        val bounds = anchorBounds(service)
        val prepared = runCatching { Reflex.callNoArgBoolean(binder, listOf(PREPARE_METHOD)) }
            .getOrElse {
                EdgeLog.e("DockSidebarBridge: prepare failed", it)
                return
            }
        EdgeLog.i("Sidebar prepare canShow=$prepared bounds=${bounds.contentToString()}")
        if (!prepared) return
        // K() posts the wrapper preparation on the main handler. Posting immediately queues the
        // expand behind it instead of adding a blind 260ms sleep before every open.
        mainHandler.post { expand(binder, bounds, 1) }
    }

    /**
     * Expands the panel exactly like the stock gesture, then verifies through
     * `isNewDockShowing()`. The wrapper is already prepared (K() runs first on this looper), so
     * the retry only covers a transition that has not become visible within [VERIFY_DELAY_MS].
     */
    private fun expand(binder: Any, bounds: IntArray, attempt: Int) {
        val radius = (ANCHOR_RADIUS_DP * densityOf(serviceRef?.get())).toInt().coerceAtLeast(1)
        runCatching { Reflex.callExpand(binder, EXPAND_METHOD_NAMES, bounds, radius) }
            .onFailure { EdgeLog.e("DockSidebarBridge: expand failed", it) }
            .onSuccess { EdgeLog.i("Sidebar expand attempt=$attempt") }

        mainHandler.postDelayed({
            val shown = runCatching { Reflex.callNoArgBoolean(binder, IS_SHOWN_METHOD_NAMES) }.getOrNull()
            if (shown == false && attempt < MAX_EXPAND_ATTEMPTS) {
                EdgeLog.i("Sidebar not visible yet, expanding again")
                expand(binder, bounds, attempt + 1)
            } else if (shown == true) {
                EdgeLog.i("Sidebar is on screen")
            }
        }, VERIFY_DELAY_MS)
    }

    /**
     * Anchor bar on the edge the gesture came from, at the height the finger was.
     *
     * The stock launcher always passes its own handle slot (y = 105dp) because the native gesture
     * starts on that handle. HyperEdge gestures can start anywhere on the edge, so the bar follows
     * the touch: the dock manager anchors the panel on the *center* of this rectangle.
     */
    private fun anchorBounds(service: Any): IntArray {
        val context = service as? Context ?: return intArrayOf(45, 346, 52, 115)
        val metrics = context.resources.displayMetrics
        val density = metrics.density
        val screenWidth = metrics.widthPixels
        val screenHeight = metrics.heightPixels
        val resolver = context.contentResolver
        val anchorX = Settings.Global.getInt(resolver, DockSidebarActions.ANCHOR_X_KEY, -1)
        val anchorY = Settings.Global.getInt(resolver, DockSidebarActions.ANCHOR_KEY, -1)
        val fromLeftEdge = anchorX < 0 || anchorX < screenWidth / 2
        val margin = (ANCHOR_MARGIN_DP * density).toInt()
        val width = (ANCHOR_WIDTH_DP * density).toInt().coerceAtLeast(1)
        val height = (ANCHOR_HEIGHT_DP * density).toInt().coerceAtLeast(1)
        val fallbackCenterY = (ANCHOR_TOP_DP * density).toInt() + height / 2
        val centerY = if (anchorY in 1 until screenHeight) anchorY else fallbackCenterY
        val top = (centerY - height / 2).coerceIn(0, (screenHeight - height).coerceAtLeast(0))
        val x = if (fromLeftEdge) margin else (screenWidth - margin - width).coerceAtLeast(0)
        return intArrayOf(x, top, width, height)
    }

    private fun densityOf(service: Any?): Float {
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

        fun callNoArgBoolean(target: Any, names: List<String>): Boolean {
            for (method in methods(target)) {
                if (method.name in names && method.parameterCount == 0 &&
                    method.returnType == java.lang.Boolean.TYPE
                ) {
                    method.isAccessible = true
                    return method.invoke(target) as? Boolean ?: false
                }
            }
            throw NoSuchMethodException("${target.javaClass.name}.$names()")
        }

        fun callExpand(target: Any, names: List<String>, bounds: IntArray, radius: Int) {
            for (method in methods(target)) {
                val types = method.parameterTypes
                if (method.name in names && types.size == 5 && types.all { it == java.lang.Integer.TYPE }) {
                    method.isAccessible = true
                    method.invoke(target, bounds[0], bounds[1], bounds[2], bounds[3], radius)
                    return
                }
            }
            throw NoSuchMethodException("${target.javaClass.name}.$names(int x5)")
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
