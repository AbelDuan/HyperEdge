package com.ziadzero.hyperedge.xposed.launcher

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Region
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.config.EdgePrefs
import com.ziadzero.hyperedge.core.gesture.GestureEngine
import com.ziadzero.hyperedge.core.gesture.GestureEngine.GestureEvent
import com.ziadzero.hyperedge.core.gesture.StubRegionCalculator
import com.ziadzero.hyperedge.core.gesture.SystemGestureGuard
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.xposed.ConfigBridge
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.HookRegistry
import com.ziadzero.hyperedge.xposed.Reflect
import com.ziadzero.hyperedge.xposed.overlay.EdgeGestureIndicatorView
import com.ziadzero.hyperedge.xposed.overlay.EdgeHandlePreviewView
import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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

    private val gestureEngine = GestureEngine()
    private val bootstrapped = AtomicBoolean(false)

    @Volatile private var appContextRef: Context? = null
    @Volatile private var stubLooper: Looper? = null
    @Volatile private var stubHandler: Handler? = null
    @Volatile private var windowManager: WindowManager? = null
    @Volatile private var indicatorView: EdgeGestureIndicatorView? = null
    @Volatile private var handlePreviewView: EdgeHandlePreviewView? = null
    @Volatile private var vibrator: Vibrator? = null
    @Volatile private var leftStubRef: WeakReference<View>? = null
    @Volatile private var rightStubRef: WeakReference<View>? = null
    @Volatile private var redirectionHelperClass: Class<*>? = null
    @Volatile private var navObserver: ContentObserver? = null

    // Touch stream state accessed strictly on stubLooper.
    private var handlingCurrentStream = false
    private var savedDownEvent: MotionEvent? = null

    fun init(registry: HookRegistry, cl: ClassLoader) {
        val stubClass = Reflect.findClass(CLS_GESTURE_STUB_VIEW, cl)
        val processorClass = Reflect.findClass(CLS_TOUCH_PROCESSOR, cl)
        if (stubClass == null || processorClass == null) {
            EdgeLog.d("GestureStubView or GesturesBackTouchProcessor not found; skipping")
            return
        }
        redirectionHelperClass = Reflect.findClass(CLS_REDIRECTION_HELPER, cl)

        registry.hookAllMethods("launcher.stub.attached", stubClass, "onAttachedToWindow") { chain ->
            val result = chain.proceed()
            EdgeLog.safeRun("GestureStub.onAttachedToWindow") {
                val view = chain.thisObject as? View ?: return@safeRun
                trackStubView(view)
                bootstrapOnce(view)
                refreshStubLayoutAndRegion(view, ConfigBridge.currentConfig)
            }
            result
        }

        registry.hookAllMethods("launcher.stub.windowParam", stubClass, "getGestureStubWindowParam") { chain ->
            val result = chain.proceed()
            EdgeLog.safeRun("GestureStub.getGestureStubWindowParam") {
                val stubView = chain.thisObject as? View ?: return@safeRun
                val lp = result as? WindowManager.LayoutParams ?: return@safeRun
                val side = resolveSide(stubView) ?: return@safeRun
                val config = ConfigBridge.currentConfig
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
                val config = ConfigBridge.currentConfig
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
                val config = ConfigBridge.currentConfig

                if (action == MotionEvent.ACTION_DOWN) {
                    recycleSavedDown()
                    val side = resolveSide(stubView)
                    if (!shouldHandleInHyperEdge(
                            side = side,
                            rawX = event.rawX,
                            rawY = event.rawY,
                            screenWidthPx = screenW,
                            screenHeightPx = screenH,
                            density = density,
                            isLandscape = isLandscape,
                            config = config,
                        )
                    ) {
                        handlingCurrentStream = false
                        gestureEngine.reset()
                        return@safeRun
                    }

                    handlingCurrentStream = true
                    savedDownEvent = MotionEvent.obtain(event)
                    Reflect.setIntField(processor, "mSwipeStatus", SWIPE_STATUS_BREAK)
                    Reflect.setIntField(processor, "mDragDirection", -1)
                    skipOriginal = true

                    gestureEngine.onMotionEvent(
                        actionMasked = action,
                        pointerCount = event.pointerCount,
                        x = event.rawX,
                        y = event.rawY,
                        screenWidthPx = screenW,
                        screenHeightPx = screenH,
                        density = density,
                        isLandscape = isLandscape,
                        config = config,
                        downTimeMs = event.downTime,
                        eventTimeMs = event.eventTime,
                    )
                    return@safeRun
                }

                if (!handlingCurrentStream) return@safeRun

                skipOriginal = true
                when (action) {
                    MotionEvent.ACTION_MOVE -> {
                        val result = gestureEngine.onMotionEvent(
                            actionMasked = action,
                            pointerCount = event.pointerCount,
                            x = event.rawX,
                            y = event.rawY,
                            screenWidthPx = screenW,
                            screenHeightPx = screenH,
                            density = density,
                            isLandscape = isLandscape,
                            config = config,
                            downTimeMs = event.downTime,
                            eventTimeMs = event.eventTime,
                        )
                        if (!gestureEngine.isTrackingOrActive()) {
                            requestRedirect(savedDownEvent)
                            handlingCurrentStream = false
                            recycleSavedDown()
                            Reflect.setIntField(processor, "mSwipeStatus", SWIPE_STATUS_NONE)
                            Reflect.setIntField(processor, "mDragDirection", -1)
                            runOnStubThread { indicatorView?.dismiss() }
                            return@safeRun
                        }
                        when (result) {
                            is GestureEvent.PilferAndStart -> {
                                runOnStubThread {
                                    indicatorView?.updateGesture(
                                        side = result.side,
                                        downY = result.downY,
                                        direction = result.direction,
                                        action = result.action,
                                        effectiveOffsetPx = result.effectiveOffsetPx,
                                        armed = false,
                                        showBadge = config.showActionBadge,
                                        appPackage = result.appPackage,
                                    )
                                }
                            }
                            is GestureEvent.Update -> {
                                if (result.justArmed && config.hapticEnabled) {
                                    triggerTick()
                                }
                                runOnStubThread {
                                    indicatorView?.updateGesture(
                                        side = result.side,
                                        downY = result.downY,
                                        direction = result.direction,
                                        action = result.action,
                                        effectiveOffsetPx = result.effectiveOffsetPx,
                                        armed = result.armed,
                                        showBadge = config.showActionBadge,
                                        appPackage = result.appPackage,
                                    )
                                }
                            }
                            GestureEvent.Cancel -> runOnStubThread { indicatorView?.dismiss() }
                            GestureEvent.None, is GestureEvent.Commit -> Unit
                        }
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        handlingCurrentStream = false
                        recycleSavedDown()
                        Reflect.setIntField(processor, "mSwipeStatus", SWIPE_STATUS_NONE)
                        Reflect.setIntField(processor, "mDragDirection", -1)

                        val result = gestureEngine.onMotionEvent(
                            actionMasked = action,
                            pointerCount = event.pointerCount,
                            x = event.rawX,
                            y = event.rawY,
                            screenWidthPx = screenW,
                            screenHeightPx = screenH,
                            density = density,
                            isLandscape = isLandscape,
                            config = config,
                            downTimeMs = event.downTime,
                            eventTimeMs = event.eventTime,
                        )
                        runOnStubThread { indicatorView?.dismiss() }
                        if (result is GestureEvent.Commit) {
                            executeAction(stubView, result.action, result.appPackage)
                        }
                    }
                }
            }
            if (skipOriginal) null else chain.proceed()
        }
    }

    fun onHotReloading(out: MutableMap<String, Any>) {
        appContextRef?.let { ctx ->
            out["launcher.appContext"] = ctx
            navObserver?.let { obs -> runCatching { ctx.contentResolver?.unregisterContentObserver(obs) } }
        }
        navObserver = null
        leftStubRef?.get()?.let { out["launcher.leftStub"] = it }
        rightStubRef?.get()?.let { out["launcher.rightStub"] = it }
        stubLooper?.let { out["launcher.stubLooper"] = it }

        val wm = windowManager
        val ind = indicatorView
        val prv = handlePreviewView
        indicatorView = null
        handlePreviewView = null
        handlingCurrentStream = false
        recycleSavedDown()
        bootstrapped.set(false)

        if (wm != null && (ind != null || prv != null)) {
            val looper = stubLooper
            val handler = stubHandler
            if (looper != null && handler != null && Looper.myLooper() != looper) {
                val latch = CountDownLatch(1)
                handler.post {
                    runCatching {
                        ind?.detach(wm)
                        prv?.detach(wm)
                    }
                    latch.countDown()
                }
                runCatching { latch.await(250L, TimeUnit.MILLISECONDS) }
            } else {
                ind?.detach(wm)
                prv?.detach(wm)
            }
        }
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
            refreshAllStubs(ConfigBridge.currentConfig)
        }
    }

    private fun trackStubView(view: View) {
        when (resolveSide(view)) {
            EdgeSide.LEFT -> leftStubRef = WeakReference(view)
            EdgeSide.RIGHT -> rightStubRef = WeakReference(view)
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

        ConfigBridge.reloadFromRemotePrefs()
        vibrator = appCtx.getSystemService(Vibrator::class.java)
        windowManager = appCtx.getSystemService(WindowManager::class.java)

        runOnStubThread {
            EdgeLog.safeRun("LauncherGestureStub.attachOverlays") {
                val targetWm = windowManager ?: return@safeRun
                val indicator = EdgeGestureIndicatorView(appCtx).also { it.attachIfNeeded(targetWm) }
                val preview = EdgeHandlePreviewView(appCtx).also {
                    it.attachIfNeeded(targetWm)
                    it.applyConfig(ConfigBridge.currentConfig)
                }
                indicatorView = indicator
                handlePreviewView = preview
            }
        }

        ConfigBridge.registerListener { newConfig ->
            runOnStubThread {
                handlePreviewView?.applyConfig(newConfig)
                refreshAllStubs(newConfig)
            }
        }
        registerGestureNavObserver(appCtx, handler)
        EdgeLog.d("Launcher native GestureStub host active")
    }

    private fun registerGestureNavObserver(appCtx: Context, handler: Handler) {
        EdgeLog.safeRun("LauncherGestureStub.navObserver") {
            val cr = appCtx.contentResolver ?: return
            val observer = object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) {
                    val enabled = SystemGestureGuard.isSystemGestureNavEnabled(appCtx)
                    if (!enabled) {
                        handlePreviewView?.visibility = View.GONE
                    } else {
                        handlePreviewView?.applyConfig(ConfigBridge.currentConfig)
                    }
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

    private fun shouldHandleInHyperEdge(
        side: EdgeSide?,
        rawX: Float,
        rawY: Float,
        screenWidthPx: Int,
        screenHeightPx: Int,
        density: Float,
        isLandscape: Boolean,
        config: EdgeConfig,
    ): Boolean {
        if (side == null || screenWidthPx <= 0 || screenHeightPx <= 0) return false
        val handle = config.handleFor(side)
        if (!StubRegionCalculator.isHyperEdgeActiveOnSide(
                handle = handle,
                masterEnabled = config.masterEnabled,
                isLandscape = isLandscape,
                disableInLandscape = config.disableInLandscape,
            )
        ) {
            return false
        }
        val widthPx = handle.widthDp * density
        val xMatch = when (side) {
            EdgeSide.LEFT -> rawX in 0f..widthPx
            EdgeSide.RIGHT -> rawX in (screenWidthPx - widthPx)..screenWidthPx.toFloat()
        }
        if (!xMatch) return false
        val (top, bottom) = handle.computeVerticalBoundsPx(screenHeightPx)
        return rawY in top..bottom
    }

    private fun executeAction(stubView: View, action: EdgeAction, appPackage: String?) {
        if (action == EdgeAction.NONE) return
        if (action == EdgeAction.BACK) {
            val handledNatively = runCatching {
                Reflect.callMethod(stubView, "injectBackKeyEvent", false)
            }.isSuccess
            if (handledNatively) return
        }
        val appCtx = stubView.context.applicationContext ?: stubView.context
        val intent = Intent(EdgePrefs.ACTION_EXECUTE_ACTION).apply {
            setPackage(PKG_SYSTEMUI)
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            putExtra(EdgePrefs.EXTRA_ACTION_ID, action.id)
            if (!appPackage.isNullOrBlank()) {
                putExtra(EdgePrefs.EXTRA_APP_PACKAGE, appPackage)
            }
        }
        appCtx.sendBroadcast(intent)
    }

    private fun requestRedirect(downEvent: MotionEvent?) {
        if (downEvent == null) return
        val helperCls = redirectionHelperClass ?: return
        runCatching {
            val instance = Reflect.getStaticObjectField(helperCls, "INSTANCE") ?: return
            Reflect.callMethod(instance, "requestRedirect", downEvent)
        }
    }

    private fun recycleSavedDown() {
        savedDownEvent?.recycle()
        savedDownEvent = null
    }

    private fun triggerTick() {
        val vib = vibrator ?: return
        runCatching {
            vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
        }
    }

    private fun currentScreenSize(stubView: View): Pair<Int, Int> {
        val dm = stubView.resources.displayMetrics
        val bounds = windowManager?.currentWindowMetrics?.bounds
        val w = bounds?.width()?.takeIf { it > 0 } ?: dm.widthPixels
        val h = bounds?.height()?.takeIf { it > 0 } ?: dm.heightPixels
        return w to h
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
