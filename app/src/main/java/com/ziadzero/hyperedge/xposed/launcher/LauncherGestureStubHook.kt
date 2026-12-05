package com.ziadzero.hyperedge.xposed.launcher

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Region
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.config.EdgePrefs
import com.ziadzero.hyperedge.core.gesture.GestureEngine
import com.ziadzero.hyperedge.core.gesture.GestureEngine.GestureEvent
import com.ziadzero.hyperedge.core.gesture.StubRegionCalculator
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.xposed.ConfigBridge
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.overlay.EdgeGestureIndicatorView
import com.ziadzero.hyperedge.xposed.overlay.EdgeHandlePreviewView
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Native gesture host inside HyperOS / POCO Launcher's `GestureStubView` (`GestureStubLeft` /
 * `GestureStubRight`). By running inside `GestureStubView` instead of a global SPY monitor:
 * - HyperEdge inherits WindowManager Z-order below `DockAssistantView` (Sidebar) & `MiuiBubbles`
 *   (docked Floating Windows).
 * - `GestureStubView` & `libmiinputflinger.so` (`PenetrateType::GESTURE_STUB`) natively handle
 *   `SystemGestureExclusionListener`, lockscreen/status-bar/NoBack blocking, quick taps, >=150ms
 *   long presses, and vertical scrolls without stealing touches.
 * - Visual feedback & haptic ticks run on `GestureStubView`'s own Looper thread at 120Hz with zero
 *   IPC; only committed non-Back actions are dispatched to SystemUI via foreground broadcast.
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

    @Volatile private var stubLooper: Looper? = null
    @Volatile private var stubHandler: Handler? = null
    @Volatile private var windowManager: WindowManager? = null
    @Volatile private var indicatorView: EdgeGestureIndicatorView? = null
    @Volatile private var handlePreviewView: EdgeHandlePreviewView? = null
    @Volatile private var vibrator: Vibrator? = null
    @Volatile private var leftStubRef: WeakReference<View>? = null
    @Volatile private var rightStubRef: WeakReference<View>? = null
    @Volatile private var redirectionHelperClass: Class<*>? = null

    // Touch stream state accessed strictly on stubLooper.
    private var handlingCurrentStream = false
    private var savedDownEvent: MotionEvent? = null

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        val cl = lpparam.classLoader
        val stubClass = XposedHelpers.findClassIfExists(CLS_GESTURE_STUB_VIEW, cl)
        val processorClass = XposedHelpers.findClassIfExists(CLS_TOUCH_PROCESSOR, cl)
        if (stubClass == null || processorClass == null) {
            EdgeLog.d("GestureStubView or GesturesBackTouchProcessor not found in ${lpparam.packageName}; skipping")
            return
        }
        redirectionHelperClass = XposedHelpers.findClassIfExists(CLS_REDIRECTION_HELPER, cl)

        XposedBridge.hookAllMethods(stubClass, "onAttachedToWindow", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                EdgeLog.safeRun("GestureStub.onAttachedToWindow") {
                    val view = param.thisObject as? View ?: return
                    when (resolveSide(view)) {
                        EdgeSide.LEFT -> leftStubRef = WeakReference(view)
                        EdgeSide.RIGHT -> rightStubRef = WeakReference(view)
                        null -> Unit
                    }
                    bootstrapOnce(view)
                    refreshStubLayoutAndRegion(view, ConfigBridge.currentConfig)
                }
            }
        })

        XposedBridge.hookAllMethods(stubClass, "getGestureStubWindowParam", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                EdgeLog.safeRun("GestureStub.getGestureStubWindowParam") {
                    val stubView = param.thisObject as? View ?: return
                    val lp = param.result as? WindowManager.LayoutParams ?: return
                    val side = resolveSide(stubView) ?: return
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
            }
        })

        XposedBridge.hookAllMethods(stubClass, "updateTouchRegion", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                EdgeLog.safeRun("GestureStub.updateTouchRegion") {
                    val stubView = param.thisObject as? View ?: return
                    val insetsInfo = param.args.getOrNull(0) ?: return
                    val side = resolveSide(stubView) ?: return
                    val lastRegion = runCatching {
                        XposedHelpers.getObjectField(stubView, "mLastTouchableRegion") as? Region
                    }.getOrNull() ?: return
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
                    XposedHelpers.callMethod(insetsInfo, "setTouchableRegion", customRegion)
                }
            }
        })

        XposedBridge.hookAllMethods(processorClass, "processPointerEvent", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                EdgeLog.safeRun("GesturesBackTouchProcessor.processPointerEvent") {
                    val event = param.args.getOrNull(0) as? MotionEvent ?: return
                    val stubView = param.args.getOrNull(1) as? View ?: return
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
                            return
                        }

                        handlingCurrentStream = true
                        savedDownEvent = MotionEvent.obtain(event)
                        XposedHelpers.setIntField(param.thisObject, "mSwipeStatus", SWIPE_STATUS_BREAK)
                        XposedHelpers.setIntField(param.thisObject, "mDragDirection", -1)
                        param.result = null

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
                        return
                    }

                    if (!handlingCurrentStream) return

                    when (action) {
                        MotionEvent.ACTION_MOVE -> {
                            param.result = null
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
                                XposedHelpers.setIntField(param.thisObject, "mSwipeStatus", SWIPE_STATUS_NONE)
                                XposedHelpers.setIntField(param.thisObject, "mDragDirection", -1)
                                runOnStubThread { indicatorView?.dismiss() }
                                return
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
                            XposedHelpers.setIntField(param.thisObject, "mSwipeStatus", SWIPE_STATUS_NONE)
                            XposedHelpers.setIntField(param.thisObject, "mDragDirection", -1)
                            param.result = null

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
                                executeAction(stubView, result.action)
                            }
                        }
                    }
                }
            }
        })
    }

    private fun bootstrapOnce(view: View) {
        if (!bootstrapped.compareAndSet(false, true)) return
        val looper = view.handler?.looper ?: Looper.myLooper() ?: Looper.getMainLooper()
        val handler = Handler(looper)
        stubLooper = looper
        stubHandler = handler

        val appCtx = view.context.applicationContext ?: view.context
        ConfigBridge.ensureBroadcastReceiver(appCtx)
        ConfigBridge.reloadFromPrefs()

        vibrator = appCtx.getSystemService(Vibrator::class.java)
        val wm = appCtx.getSystemService(WindowManager::class.java)
        windowManager = wm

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
        EdgeLog.d("Launcher native GestureStub host active")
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
            XposedHelpers.getBooleanField(stubView, "mRenderFullScreen")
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
            XposedHelpers.getObjectField(stubView, "mGestureStubParams") as? WindowManager.LayoutParams
        }.getOrNull()
        if (lp != null && lp.width != desiredWidth) {
            lp.width = desiredWidth
            val wm = runCatching {
                XposedHelpers.getObjectField(stubView, "mWindowManager") as? WindowManager
            }.getOrNull() ?: windowManager
            runCatching { wm?.updateViewLayout(stubView, lp) }
        }

        stubView.requestLayout()
        runCatching { XposedHelpers.callMethod(stubView, "tryRequestTransparentRegionForParent") }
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

    private fun executeAction(stubView: View, action: EdgeAction) {
        if (action == EdgeAction.NONE) return
        if (action == EdgeAction.BACK) {
            val handledNatively = runCatching {
                XposedHelpers.callMethod(stubView, "injectBackKeyEvent", false)
            }.isSuccess
            if (handledNatively) return
        }
        val appCtx = stubView.context.applicationContext ?: stubView.context
        val intent = Intent(EdgePrefs.ACTION_EXECUTE_ACTION).apply {
            setPackage(PKG_SYSTEMUI)
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            putExtra(EdgePrefs.EXTRA_ACTION_ID, action.id)
        }
        appCtx.sendBroadcast(intent)
    }

    private fun requestRedirect(downEvent: MotionEvent?) {
        if (downEvent == null) return
        val helperCls = redirectionHelperClass ?: return
        runCatching {
            val instance = helperCls.getField("INSTANCE").get(null)
            XposedHelpers.callMethod(instance, "requestRedirect", downEvent)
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
        val pos = runCatching { XposedHelpers.getIntField(stubView, "mGestureStubPos") }.getOrNull() ?: return null
        val suffix = runCatching {
            XposedHelpers.callMethod(stubView, "getPosStringSuffix", pos) as? String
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
        val v = runCatching { XposedHelpers.getIntField(target, fieldName) }.getOrDefault(0)
        return if (v > 0) v else fallback
    }
}
