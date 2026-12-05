package com.ziadzero.hyperedge.xposed.systemui

import android.app.KeyguardManager
import android.content.Context
import android.content.res.Configuration
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Display
import android.view.InputChannel
import android.view.InputEvent
import android.view.InputEventReceiver
import android.view.InputMonitor
import android.view.MotionEvent
import android.view.WindowManager
import com.ziadzero.hyperedge.core.gesture.GestureEngine
import com.ziadzero.hyperedge.core.gesture.GestureEngine.GestureEvent
import com.ziadzero.hyperedge.xposed.ConfigBridge
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.SidebarExclusionTracker
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Bootstraps the SystemUI-side edge gesture monitor, curved Bezier visual indicator,
 * and action executor. Runs at native 120Hz with zero cross-process IPC during swipes.
 */
internal object SystemUiHook {

    private val bootstrapped = AtomicBoolean(false)
    private val gestureEngine = GestureEngine()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var windowManager: WindowManager? = null
    @Volatile private var inputMonitor: InputMonitor? = null
    @Volatile private var inputReceiver: InputEventReceiver? = null
    @Volatile private var indicatorView: EdgeGestureIndicatorView? = null
    @Volatile private var handlePreviewView: EdgeHandlePreviewView? = null
    @Volatile private var vibrator: Vibrator? = null
    @Volatile private var keyguardManager: KeyguardManager? = null
    @Volatile private var bypassOnDown = false

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        val cl = lpparam.classLoader
        HyperActionExecutor.installControllerHooks(cl)

        // Hook SystemUIApplication.onCreate (fallback: ControlCenterImpl.start / ShadeControllerImpl.start)
        val sysUiAppClass = XposedHelpers.findClassIfExists(
            "com.android.systemui.SystemUIApplication",
            cl
        )
        if (sysUiAppClass != null) {
            XposedBridge.hookAllMethods(sysUiAppClass, "onCreate", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val app = param.thisObject as? Context ?: return
                    bootstrapOnce(app)
                }
            })
        }

        // Secondary fallback anchor in case SystemUIApplication class differs on a ROM
        val shadeClass = XposedHelpers.findClassIfExists(
            "com.android.systemui.shade.ShadeControllerImpl",
            cl
        )
        if (shadeClass != null) {
            XposedBridge.hookAllConstructors(shadeClass, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val ctx = runCatching {
                        XposedHelpers.getObjectField(param.thisObject, "mContext") as? Context
                    }.getOrNull() ?: return
                    bootstrapOnce(ctx)
                }
            })
        }

        // Defensive AOSP EdgeBackGestureHandler guard for 3rd-party launchers
        hookAospEdgeBackFallback(cl)
    }

    private fun bootstrapOnce(context: Context) {
        if (!bootstrapped.compareAndSet(false, true)) return
        val appContext = context.applicationContext ?: context
        val runBootstrap = Runnable {
            EdgeLog.safeRun("SystemUiHook.bootstrap") {
                ConfigBridge.ensureBroadcastReceiver(appContext)
                ConfigBridge.reloadFromPrefs()
                SidebarExclusionTracker.ensureRegistered(appContext)

                vibrator = appContext.getSystemService(Vibrator::class.java)
                keyguardManager = appContext.getSystemService(KeyguardManager::class.java)

                val wm = appContext.getSystemService(WindowManager::class.java)
                windowManager = wm
                if (wm != null) {
                    val indicator = EdgeGestureIndicatorView(appContext).also { it.attachIfNeeded(wm) }
                    val preview = EdgeHandlePreviewView(appContext).also {
                        it.attachIfNeeded(wm)
                        it.applyConfig(ConfigBridge.currentConfig)
                    }
                    indicatorView = indicator
                    handlePreviewView = preview
                    ConfigBridge.registerListener { newConfig ->
                        preview.post { preview.applyConfig(newConfig) }
                    }
                }

                startInputMonitor(appContext)
                EdgeLog.d("SystemUI edge gesture engine active")
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runBootstrap.run()
        } else {
            mainHandler.post(runBootstrap)
        }
    }

    private fun startInputMonitor(appContext: Context) {
        val im = appContext.getSystemService(InputManager::class.java) ?: return
        val monitor = XposedHelpers.callMethod(
            im,
            "monitorGestureInput",
            "hyperedge-gesture",
            Display.DEFAULT_DISPLAY
        ) as? InputMonitor ?: return

        val channel: InputChannel = monitor.inputChannel ?: return
        inputMonitor = monitor

        inputReceiver = object : InputEventReceiver(channel, Looper.getMainLooper()) {
            override fun onInputEvent(event: InputEvent) {
                try {
                    if (event is MotionEvent) {
                        handleMotionEvent(appContext, event)
                    }
                } catch (t: Throwable) {
                    EdgeLog.e("InputEventReceiver", t)
                } finally {
                    finishInputEvent(event, false)
                }
            }
        }
    }

    private fun handleMotionEvent(context: Context, event: MotionEvent) {
        val action = event.actionMasked
        val res = context.resources
        val dm = res.displayMetrics
        val bounds = windowManager?.currentWindowMetrics?.bounds
        val screenW = bounds?.width()?.takeIf { it > 0 } ?: dm.widthPixels
        val screenH = bounds?.height()?.takeIf { it > 0 } ?: dm.heightPixels

        if (action == MotionEvent.ACTION_DOWN) {
            bypassOnDown = (keyguardManager?.isKeyguardLocked == true) ||
                SidebarExclusionTracker.isPointInSidebarZone(
                    x = event.rawX,
                    y = event.rawY,
                    screenWidthPx = screenW,
                    density = dm.density,
                )
        }
        if (bypassOnDown) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                bypassOnDown = false
                gestureEngine.reset()
                indicatorView?.dismiss()
            }
            return
        }

        val isLandscape = res.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val config = ConfigBridge.currentConfig

        val result = gestureEngine.onMotionEvent(
            actionMasked = action,
            pointerCount = event.pointerCount,
            x = event.rawX,
            y = event.rawY,
            screenWidthPx = screenW,
            screenHeightPx = screenH,
            density = dm.density,
            isLandscape = isLandscape,
            config = config,
            downTimeMs = event.downTime,
            eventTimeMs = event.eventTime,
        )

        when (result) {
            GestureEvent.None -> Unit
            is GestureEvent.PilferAndStart -> {
                runCatching { inputMonitor?.pilferPointers() }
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
            is GestureEvent.Update -> {
                if (result.justArmed && config.hapticEnabled) {
                    triggerTick()
                }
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
            is GestureEvent.Commit -> {
                indicatorView?.dismiss()
                HyperActionExecutor.execute(context, result.action)
            }
            GestureEvent.Cancel -> {
                indicatorView?.dismiss()
            }
        }
    }

    private fun triggerTick() {
        val vib = vibrator ?: return
        runCatching {
            vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
        }
    }

    private fun hookAospEdgeBackFallback(cl: ClassLoader) {
        val edgeBackClass = XposedHelpers.findClassIfExists(
            "com.android.systemui.navigationbar.gestural.EdgeBackGestureHandler",
            cl
        ) ?: return

        XposedBridge.hookAllMethods(edgeBackClass, "isWithinTouchRegion", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.result != true) return
                val x = (param.args.getOrNull(0) as? Number)?.toInt() ?: return
                val y = (param.args.getOrNull(1) as? Number)?.toInt() ?: return
                val config = ConfigBridge.currentConfig
                if (!config.masterEnabled) return
                val ctx = runCatching {
                    XposedHelpers.getObjectField(param.thisObject, "mContext") as? Context
                }.getOrNull() ?: return
                val dm = ctx.resources.displayMetrics
                if (SidebarExclusionTracker.isPointInSidebarZone(x.toFloat(), y.toFloat(), dm.widthPixels, dm.density)) {
                    return
                }
                val isLeft = x < dm.widthPixels / 2
                val handle = if (isLeft) config.leftHandle else config.rightHandle
                if (!handle.enabled) return
                val (top, bottom) = handle.computeVerticalBoundsPx(dm.heightPixels)
                if (y.toFloat() in top..bottom) {
                    param.result = false
                }
            }
        })
    }
}
