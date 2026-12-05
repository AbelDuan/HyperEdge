package com.ziadzero.hyperedge.xposed.launcher

import android.content.res.Configuration
import android.view.MotionEvent
import android.view.View
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.xposed.ConfigBridge
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.SidebarExclusionTracker
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * Hooks HyperOS / POCO Launcher's `GesturesBackTouchProcessor` while intentionally leaving
 * `GestureStubView`'s native `touchableRegion` intact. Keeping the `GestureStub` overlay window
 * active prevents `ACTION_DOWN` from reaching the underlying app and hiding the soft keyboard,
 * while setting `mSwipeStatus = SWIPE_STATUS_BREAK (1)` stops HyperOS's back arrow and back trigger
 * inside our handle's vertical range.
 */
internal object LauncherGestureStubHook {

    private const val CLS_GESTURE_STUB_VIEW = "com.miui.home.recents.GestureStubView"
    private const val CLS_TOUCH_PROCESSOR = "com.miui.home.recents.GesturesBackTouchProcessor"

    private const val SWIPE_STATUS_BREAK = 1
    private const val SWIPE_STATUS_NONE = 4

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        val stubClass = XposedHelpers.findClassIfExists(CLS_GESTURE_STUB_VIEW, lpparam.classLoader)
        val processorClass = XposedHelpers.findClassIfExists(CLS_TOUCH_PROCESSOR, lpparam.classLoader)
        if (stubClass == null || processorClass == null) {
            EdgeLog.d("GestureStubView or GesturesBackTouchProcessor not found in ${lpparam.packageName}; skipping")
            return
        }

        XposedBridge.hookAllMethods(stubClass, "onAttachedToWindow", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                EdgeLog.safeRun("GestureStub.onAttachedToWindow") {
                    val view = param.thisObject as? View ?: return
                    ConfigBridge.ensureBroadcastReceiver(view.context)
                    ConfigBridge.reloadFromPrefs()
                    SidebarExclusionTracker.ensureRegistered(view.context)
                }
            }
        })

        XposedBridge.hookAllMethods(processorClass, "processPointerEvent", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                EdgeLog.safeRun("GesturesBackTouchProcessor.processPointerEvent") {
                    val event = param.args.getOrNull(0) as? MotionEvent ?: return
                    val stubView = param.args.getOrNull(1) as? View ?: return
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            if (shouldYieldToHyperEdge(stubView, event.rawY)) {
                                XposedHelpers.setIntField(param.thisObject, "mSwipeStatus", SWIPE_STATUS_BREAK)
                                XposedHelpers.setIntField(param.thisObject, "mDragDirection", -1)
                                param.result = null
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            val status = XposedHelpers.getIntField(param.thisObject, "mSwipeStatus")
                            if (status == SWIPE_STATUS_BREAK) {
                                XposedHelpers.setIntField(param.thisObject, "mSwipeStatus", SWIPE_STATUS_NONE)
                                XposedHelpers.setIntField(param.thisObject, "mDragDirection", -1)
                                param.result = null
                            }
                        }
                    }
                }
            }
        })
    }

    private fun shouldYieldToHyperEdge(stubView: View, rawY: Float): Boolean {
        val config: EdgeConfig = ConfigBridge.currentConfig
        if (!config.masterEnabled) return false

        val res = stubView.resources
        val isLandscape = res.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (isLandscape && config.disableInLandscape) return false

        val side = resolveSide(stubView) ?: return false
        val handle = config.handleFor(side)
        if (!handle.enabled) return false

        val screenWidth = readIntFieldOrDefault(stubView, "mScreenWidth", res.displayMetrics.widthPixels)
        if (SidebarExclusionTracker.isSideYInSidebarZone(side, rawY, screenWidth, res.displayMetrics.density)) {
            return false
        }

        val screenHeight = readIntFieldOrDefault(stubView, "mScreenHeight", res.displayMetrics.heightPixels)
        val (top, bottom) = handle.computeVerticalBoundsPx(screenHeight)
        return rawY in top..bottom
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
