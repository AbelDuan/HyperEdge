package com.ziadzero.hyperedge.xposed.launcher

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Region
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.config.EdgeConfigResolver
import com.ziadzero.hyperedge.core.config.EdgePrefs
import com.ziadzero.hyperedge.core.config.ResolvedEdgeConfig
import com.ziadzero.hyperedge.core.gesture.StubRegionCalculator
import com.ziadzero.hyperedge.core.gesture.SystemGestureGuard
import com.ziadzero.hyperedge.core.health.ActiveHostKind
import com.ziadzero.hyperedge.core.health.HostGateState
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.xposed.ConfigBridge
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.HookRegistry
import com.ziadzero.hyperedge.xposed.Reflect
import com.ziadzero.hyperedge.xposed.SystemHapticFeedback
import com.ziadzero.hyperedge.xposed.diagnostics.HostDiagnostics
import com.ziadzero.hyperedge.xposed.host.EdgeGestureSessionController
import com.ziadzero.hyperedge.xposed.host.ForegroundAppTracker
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Native gesture host inside HyperOS / POCO Launcher's `GestureStubView` (`GestureStubLeft` /
 * `GestureStubRight`), ported to libxposed API 102 with atomic Hot Reload support.
 */
internal object LauncherGestureStubHook {

    private const val CLS_GESTURE_STUB_VIEW = "com.miui.home.recents.GestureStubView"
    private const val CLS_TOUCH_PROCESSOR = "com.miui.home.recents.GesturesBackTouchProcessor"
    private const val CLS_REDIRECTION_HELPER = "com.miui.home.recents.RedirectionHelper"
    private const val PKG_SYSTEMUI = "com.android.systemui"

    private const val SWIPE_STATUS_BREAK = 1
    private const val SWIPE_STATUS_NONE = 4

    private val bootstrapped = AtomicBoolean(false)

    @Volatile private var appContextRef: Context? = null
    @Volatile private var launcherClassLoader: ClassLoader? = null
    @Volatile private var stubLooper: Looper? = null
    @Volatile private var stubHandler: Handler? = null
    @Volatile private var windowManager: WindowManager? = null
    @Volatile private var leftStubRef: WeakReference<View>? = null
    @Volatile private var rightStubRef: WeakReference<View>? = null
    @Volatile private var redirectionHelperClass: Class<*>? = null
    @Volatile private var navObserver: ContentObserver? = null
    @Volatile private var currentForegroundPackage: String? = null
    @Volatile private var cachedGlobalConfig: EdgeConfig? = null
    @Volatile private var cachedFgKey: String? = "__unset__"
    @Volatile private var cachedResolvedConfig: ResolvedEdgeConfig = ResolvedEdgeConfig(EdgeConfig(), false, null)

    // Accessed strictly on stubLooper while a touch stream is active.
    private var activeProcessor: Any? = null
    private var activeStreamConfig: EdgeConfig = EdgeConfig()

    private val session = EdgeGestureSessionController(
        stationaryHoldRedirectMs = 0L,
        redirectOnBareTap = false,
        callbacks = object : EdgeGestureSessionController.Callbacks {
            override fun runOnOverlayThread(block: () -> Unit) = runOnStubThread(block)

            override fun runOnStreamThread(block: () -> Unit) = runOnStubThread(block)

            override fun postDelayedOnStreamThread(delayMs: Long, task: Runnable) {
                val handler = stubHandler
                if (handler != null) handler.postDelayed(task, delayMs) else runOnStubThread { task.run() }
            }

            override fun removeStreamCallbacks(task: Runnable) {
                stubHandler?.removeCallbacks(task)
            }

            override fun onRedirect(downEvent: MotionEvent) = requestRedirect(downEvent)

            override fun onCommit(
                action: EdgeAction,
                appPackage: String?,
                anchorView: View?,
                anchorX: Float,
                anchorY: Float,
            ) {
                val ctx = appContextRef ?: anchorView?.context?.applicationContext ?: anchorView?.context ?: return
                executeAction(ctx, anchorView, action, appPackage, anchorX, anchorY)
            }

            override fun onHapticReady(anchorView: View?) {
                val ctx = appContextRef ?: anchorView?.context ?: return
                SystemHapticFeedback.performGestureReady(ctx, anchorView, launcherClassLoader)
            }

            override fun onHapticHandUp() {
                val ctx = appContextRef ?: return
                SystemHapticFeedback.performGestureHandUp(ctx, launcherClassLoader)
            }

            override fun onStreamEnded() {
                activeProcessor?.let { proc ->
                    Reflect.setIntField(proc, "mSwipeStatus", SWIPE_STATUS_NONE)
                    Reflect.setIntField(proc, "mDragDirection", -1)
                }
                activeProcessor = null
            }
        },
    )

    fun init(registry: HookRegistry, cl: ClassLoader) {
        launcherClassLoader = cl
        HostDiagnostics.setHostKind(ActiveHostKind.LAUNCHER_STUB)
        val stubClass = Reflect.findClass(CLS_GESTURE_STUB_VIEW, cl)
        val processorClass = Reflect.findClass(CLS_TOUCH_PROCESSOR, cl)
        if (stubClass == null || processorClass == null) {
            HostDiagnostics.setGateState(HostGateState.INIT_FAILED)
            EdgeLog.e("GestureStubView or GesturesBackTouchProcessor not found in Launcher")
            return
        }
        redirectionHelperClass = Reflect.findClass(CLS_REDIRECTION_HELPER, cl)

        registry.hookAllMethods("launcher.stub.attached", stubClass, "onAttachedToWindow") { chain ->
            val result = chain.proceed()
            EdgeLog.safeRun("GestureStub.onAttachedToWindow") {
                val view = chain.thisObject as? View ?: return@safeRun
                trackStubView(view)
                bootstrapOnce(view)
                refreshStubLayoutAndRegion(view, resolveCurrent(ConfigBridge.currentConfig).config)
            }
            result
        }

        registry.hookAllMethods("launcher.stub.windowParam", stubClass, "getGestureStubWindowParam") { chain ->
            val result = chain.proceed()
            EdgeLog.safeRun("GestureStub.getGestureStubWindowParam") {
                val stubView = chain.thisObject as? View ?: return@safeRun
                val lp = result as? WindowManager.LayoutParams ?: return@safeRun
                val side = resolveSide(stubView) ?: return@safeRun
                val config = resolveCurrent(ConfigBridge.currentConfig).config
                val dm = stubView.resources.displayMetrics
                val isLandscape =
                    stubView.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                val nativeWidth = readIntFieldOrDefault(stubView, "mGestureStubSize", lp.width)
                lp.width = StubRegionCalculator.computeDesiredWindowWidthPx(
                    nativeStubWidthPx = nativeWidth,
                    handle = config.handleFor(side),
                    masterEnabled = config.masterEnabled,
                    isLandscape = isLandscape,
                    disableInLandscape = config.disableInLandscape,
                    density = dm.density,
                )
            }
            result
        }

        registry.hookAllMethods("launcher.stub.touchRegion", stubClass, "updateTouchRegion") { chain ->
            val result = chain.proceed()
            EdgeLog.safeRun("GestureStub.updateTouchRegion") {
                val stubView = chain.thisObject as? View ?: return@safeRun
                val insetsInfo = chain.args.getOrNull(0) ?: return@safeRun
                val side = resolveSide(stubView) ?: return@safeRun
                val lastRegion = runCatching {
                    Reflect.getObjectField(stubView, "mLastTouchableRegion") as? Region
                }.getOrNull() ?: return@safeRun
                val natBounds = lastRegion.bounds
                val nativeWidth = readIntFieldOrDefault(stubView, "mGestureStubSize", stubView.width)
                val res = stubView.resources
                val dm = res.displayMetrics
                val (_, screenH) = currentScreenSize(stubView)
                val isLandscape = res.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                val config = resolveCurrent(ConfigBridge.currentConfig).config
                val rects = StubRegionCalculator.computeTouchableRects(
                    side = side,
                    windowLeft = stubView.left,
                    windowWidth = stubView.width,
                    screenHeight = screenH,
                    nativeStubWidthPx = nativeWidth,
                    nativeTop = natBounds.top,
                    nativeBottom = natBounds.bottom,
                    handle = config.handleFor(side),
                    masterEnabled = config.masterEnabled,
                    isLandscape = isLandscape,
                    disableInLandscape = config.disableInLandscape,
                    density = dm.density,
                )
                val customRegion = Region()
                for (r in rects) {
                    customRegion.op(r.left, r.top, r.right, r.bottom, Region.Op.UNION)
                }
                Reflect.callMethod(insetsInfo, "setTouchableRegion", customRegion)
            }
            result
        }

        registry.hookAllMethods("launcher.stub.processPointer", processorClass, "processPointerEvent") { chain ->
            var skipOriginal = false
            EdgeLog.safeRun("GesturesBackTouchProcessor.processPointerEvent") {
                val event = chain.args.getOrNull(0) as? MotionEvent ?: return@safeRun
                val stubView = chain.args.getOrNull(1) as? View ?: return@safeRun
                val processor = chain.thisObject ?: return@safeRun
                val action = event.actionMasked
                val (screenW, screenH) = currentScreenSize(stubView)
                val res = stubView.resources
                val density = res.displayMetrics.density
                val isLandscape = res.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

                when (action) {
                    MotionEvent.ACTION_DOWN -> {
                        activeProcessor = null
                        val effectiveConfig = resolveCurrent(ConfigBridge.currentConfig).config
                        activeStreamConfig = effectiveConfig
                        val handled = session.onActionDown(
                            event = event,
                            side = resolveSide(stubView),
                            screenW = screenW,
                            screenH = screenH,
                            density = density,
                            isLandscape = isLandscape,
                            config = effectiveConfig,
                            anchorView = stubView,
                        )
                        if (handled) {
                            activeProcessor = processor
                            Reflect.setIntField(processor, "mSwipeStatus", SWIPE_STATUS_BREAK)
                            Reflect.setIntField(processor, "mDragDirection", -1)
                            skipOriginal = true
                        }
                    }

                    MotionEvent.ACTION_MOVE -> {
                        if (session.onActionMove(event, screenW, screenH, density, isLandscape, activeStreamConfig)) {
                            skipOriginal = true
                        }
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (session.onActionUpOrCancel(event, screenW, screenH, density, isLandscape, activeStreamConfig)) {
                            skipOriginal = true
                        }
                    }
                }
            }
            if (skipOriginal) null else chain.proceed()
        }
    }

    fun onHotReloading(out: MutableMap<String, Any>) {
        ForegroundAppTracker.stop()
        currentForegroundPackage = null
        cachedGlobalConfig = null
        cachedFgKey = "__unset__"
        SystemHapticFeedback.release()
        launcherClassLoader = null
        appContextRef?.let { ctx ->
            out["launcher.appContext"] = ctx
            navObserver?.let { obs -> runCatching { ctx.contentResolver?.unregisterContentObserver(obs) } }
        }
        navObserver = null
        leftStubRef?.get()?.let { out["launcher.leftStub"] = it }
        rightStubRef?.get()?.let { out["launcher.rightStub"] = it }
        stubLooper?.let { out["launcher.stubLooper"] = it }

        bootstrapped.set(false)
        session.detachOverlays(windowManager, stubLooper, stubHandler)
    }

    fun onHotReloaded(registry: HookRegistry, cl: ClassLoader, state: Map<*, *>?) {
        init(registry, cl)
        val appCtx = state?.get("launcher.appContext") as? Context ?: return
        val savedLooper = state["launcher.stubLooper"] as? Looper ?: Looper.getMainLooper()
        (state["launcher.leftStub"] as? View)?.let { leftStubRef = WeakReference(it) }
        (state["launcher.rightStub"] as? View)?.let { rightStubRef = WeakReference(it) }

        bootstrapped.set(false)
        bootstrapWithContextAndLooper(appCtx, savedLooper)
        runOnStubThread {
            refreshAllStubs(resolveCurrent(ConfigBridge.currentConfig).config)
        }
    }

    private fun trackStubView(view: View) {
        when (resolveSide(view)) {
            EdgeSide.LEFT -> {
                leftStubRef = WeakReference(view)
                HostDiagnostics.setStubAttachment(EdgeSide.LEFT, true)
            }
            EdgeSide.RIGHT -> {
                rightStubRef = WeakReference(view)
                HostDiagnostics.setStubAttachment(EdgeSide.RIGHT, true)
            }
            null -> Unit
        }
    }

    private fun bootstrapOnce(view: View) {
        val looper = view.handler?.looper ?: Looper.myLooper() ?: Looper.getMainLooper()
        val appCtx = view.context.applicationContext ?: view.context
        bootstrapWithContextAndLooper(appCtx, looper)
    }

    private fun bootstrapWithContextAndLooper(appCtx: Context, looper: Looper) {
        if (!bootstrapped.compareAndSet(false, true)) return
        val handler = Handler(looper)
        appContextRef = appCtx
        stubLooper = looper
        stubHandler = handler

        val initialConfig = ConfigBridge.reloadFromRemotePrefs()
        windowManager = appCtx.getSystemService(WindowManager::class.java)
        ForegroundAppTracker.syncEnabled(appCtx, initialConfig.appRules.isNotEmpty(), ::handleForegroundPackageChanged)
        currentForegroundPackage = ForegroundAppTracker.currentPackage

        runOnStubThread {
            val targetWm = windowManager ?: return@runOnStubThread
            session.attachOverlays(appCtx, targetWm, resolveCurrent(initialConfig).config)
        }

        ConfigBridge.registerListener { newConfig ->
            ForegroundAppTracker.syncEnabled(appCtx, newConfig.appRules.isNotEmpty(), ::handleForegroundPackageChanged)
            currentForegroundPackage = ForegroundAppTracker.currentPackage
            runOnStubThread {
                applyResolvedUi(newConfig)
            }
        }
        registerGestureNavObserver(appCtx, handler)
        EdgeLog.d("Launcher native GestureStub host active")
    }

    private fun handleForegroundPackageChanged(pkg: String?) {
        currentForegroundPackage = pkg
        runOnStubThread {
            applyResolvedUi(ConfigBridge.currentConfig)
        }
    }

    private fun applyResolvedUi(globalConfig: EdgeConfig) {
        val ctx = appContextRef
        val enabled = ctx == null || SystemGestureGuard.isSystemGestureNavEnabled(ctx)
        val effective = resolveCurrent(globalConfig).config
        session.updatePreview(effective, visible = enabled)
        refreshAllStubs(effective)
    }

    private fun resolveCurrent(globalConfig: EdgeConfig): ResolvedEdgeConfig {
        val fg = currentForegroundPackage
        if (globalConfig === cachedGlobalConfig && fg == cachedFgKey) {
            return cachedResolvedConfig
        }
        val next = EdgeConfigResolver.resolve(globalConfig, fg)
        cachedGlobalConfig = globalConfig
        cachedFgKey = fg
        cachedResolvedConfig = next
        return next
    }

    private fun registerGestureNavObserver(appCtx: Context, handler: Handler) {
        EdgeLog.safeRun("LauncherGestureStub.navObserver") {
            val cr = appCtx.contentResolver ?: return
            val observer = object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) {
                    applyResolvedUi(ConfigBridge.currentConfig)
                }
            }
            cr.registerContentObserver(
                Settings.Global.getUriFor(SystemGestureGuard.KEY_FORCE_FSG_NAV_BAR),
                false,
                observer,
            )
            navObserver = observer
        }
    }

    private fun runOnStubThread(block: () -> Unit) {
        val looper = stubLooper
        val handler = stubHandler
        if (looper == null || handler == null || Looper.myLooper() == looper) {
            block()
        } else {
            handler.post { EdgeLog.safeRun("LauncherGestureStub.post", block) }
        }
    }

    private fun refreshAllStubs(config: EdgeConfig) {
        leftStubRef?.get()?.let { refreshStubLayoutAndRegion(it, config) }
        rightStubRef?.get()?.let { refreshStubLayoutAndRegion(it, config) }
    }

    private fun refreshStubLayoutAndRegion(stubView: View, config: EdgeConfig) {
        if (!stubView.isAttachedToWindow) return
        val renderFullScreen = runCatching {
            Reflect.getBooleanField(stubView, "mRenderFullScreen")
        }.getOrDefault(false)
        if (renderFullScreen) return

        val side = resolveSide(stubView) ?: return
        val res = stubView.resources
        val isLandscape = res.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val nativeWidth = readIntFieldOrDefault(stubView, "mGestureStubSize", stubView.width)
        val desiredWidth = StubRegionCalculator.computeDesiredWindowWidthPx(
            nativeStubWidthPx = nativeWidth,
            handle = config.handleFor(side),
            masterEnabled = config.masterEnabled,
            isLandscape = isLandscape,
            disableInLandscape = config.disableInLandscape,
            density = res.displayMetrics.density,
        )

        val lp = runCatching {
            Reflect.getObjectField(stubView, "mGestureStubParams") as? WindowManager.LayoutParams
        }.getOrNull()
        if (lp != null && lp.width != desiredWidth) {
            lp.width = desiredWidth
            val wm = runCatching {
                Reflect.getObjectField(stubView, "mWindowManager") as? WindowManager
            }.getOrNull() ?: windowManager
            runCatching { wm?.updateViewLayout(stubView, lp) }
        }

        stubView.requestLayout()
        runCatching { Reflect.callMethod(stubView, "tryRequestTransparentRegionForParent") }
    }

    private fun executeAction(
        appCtx: Context,
        stubView: View?,
        action: EdgeAction,
        appPackage: String?,
        anchorX: Float,
        anchorY: Float,
    ) {
        if (action == EdgeAction.NONE) return
        if (action == EdgeAction.BACK && stubView != null) {
            val handledNatively = runCatching {
                Reflect.callMethod(stubView, "injectBackKeyEvent", false)
            }.isSuccess
            if (handledNatively) return
        }
        val intent = Intent(EdgePrefs.ACTION_EXECUTE_ACTION).apply {
            setPackage(PKG_SYSTEMUI)
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            putExtra(EdgePrefs.EXTRA_ACTION_ID, action.id)
            if (!appPackage.isNullOrBlank()) {
                putExtra(EdgePrefs.EXTRA_APP_PACKAGE, appPackage)
            }
            // Keep the touch-down point so edge-anchored actions (sidebar/touchpad) use the
            // originating side, not wherever the finger happened to lift.
            putExtra(EdgePrefs.EXTRA_ANCHOR_X, anchorX)
            putExtra(EdgePrefs.EXTRA_ANCHOR_Y, anchorY)
            putExtra(EdgePrefs.EXTRA_DISPLAY_ID, stubView?.display?.displayId ?: -1)
        }
        appCtx.sendBroadcast(intent)
    }

    private fun requestRedirect(downEvent: MotionEvent) {
        val helperCls = redirectionHelperClass ?: return
        runCatching {
            val instance = Reflect.getStaticObjectField(helperCls, "INSTANCE") ?: return
            Reflect.callMethod(instance, "requestRedirect", downEvent)
        }
    }

    private fun currentScreenSize(stubView: View): Pair<Int, Int> {
        // Same coordinate space as the touch events; WindowMetrics can report install-orientation
        // bounds on a foldable and shift the edge bands.
        val dm = stubView.resources.displayMetrics
        if (dm.widthPixels > 0 && dm.heightPixels > 0) {
            return dm.widthPixels to dm.heightPixels
        }
        val bounds = (stubView.context.getSystemService(android.view.WindowManager::class.java)
            ?: windowManager)?.currentWindowMetrics?.bounds
        return (bounds?.width() ?: stubView.width) to (bounds?.height() ?: stubView.height)
    }

    private fun resolveSide(stubView: View): EdgeSide? {
        val pos = runCatching { Reflect.getIntField(stubView, "mGestureStubPos") }.getOrNull() ?: return null
        val suffix = runCatching {
            Reflect.callMethod(stubView, "getPosStringSuffix", pos) as? String
        }.getOrNull()
        return when {
            suffix?.contains("Left", ignoreCase = true) == true -> EdgeSide.LEFT
            suffix?.contains("Right", ignoreCase = true) == true -> EdgeSide.RIGHT
            pos == 0 -> EdgeSide.LEFT
            pos == 1 -> EdgeSide.RIGHT
            else -> null
        }
    }

    private fun readIntFieldOrDefault(target: Any, fieldName: String, fallback: Int): Int {
        val v = runCatching { Reflect.getIntField(target, fieldName) }.getOrDefault(0)
        return if (v > 0) v else fallback
    }
}
