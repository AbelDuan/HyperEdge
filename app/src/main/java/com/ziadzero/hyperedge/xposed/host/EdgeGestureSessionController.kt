package com.ziadzero.hyperedge.xposed.host

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.gesture.EdgeHitTest
import com.ziadzero.hyperedge.core.gesture.GestureEngine
import com.ziadzero.hyperedge.core.gesture.GestureEngine.GestureEvent
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.SwipeLength
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.overlay.EdgeGestureIndicatorView
import com.ziadzero.hyperedge.xposed.overlay.EdgeHandlePreviewView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Shared touch-stream, single-tick haptic gating, stationary-hold redirect, and overlay lifecycle
 * controller used by both native gesture hosts:
 * - `LauncherGestureStubHook` (HyperOS 1–3)
 * - `SystemUiGestureStubHost` (HyperOS 4+)
 */
internal class EdgeGestureSessionController(
    private val stationaryHoldRedirectMs: Long = 0L,
    private val redirectOnBareTap: Boolean = false,
    private val callbacks: Callbacks,
) {

    interface Callbacks {
        fun runOnOverlayThread(block: () -> Unit)
        fun postDelayedOnStreamThread(delayMs: Long, task: Runnable) {}
        fun removeStreamCallbacks(task: Runnable) {}
        fun onRedirect(downEvent: MotionEvent)
        fun onCommit(
            action: EdgeAction,
            appPackage: String?,
            anchorView: View?,
            /** Touch-down point of the gesture (the edge it originated from). */
            anchorX: Float,
            anchorY: Float,
        )
        fun onHapticReady(anchorView: View?)
        fun onHapticHandUp()
        fun onStreamEnded() {}
    }

    private val gestureEngine = GestureEngine()

    @Volatile private var indicatorView: EdgeGestureIndicatorView? = null
    @Volatile private var handlePreviewView: EdgeHandlePreviewView? = null

    // Touch stream state accessed strictly on the host's touch/stream looper.
    private var handlingStream = false
    private var hapticFiredInStream = false
    private var longHapticFiredInStream = false
    private var savedDownEvent: MotionEvent? = null
    private var holdRedirectRunnable: Runnable? = null
    private var activeAnchorView: View? = null

    val isHandlingStream: Boolean
        get() = handlingStream

    fun attachOverlays(
        context: Context,
        wm: WindowManager,
        initialConfig: EdgeConfig,
        preferDisplayOverlay: Boolean = false,
    ) {
        EdgeLog.safeRun("SessionController.attachOverlays") {
            val indicator = EdgeGestureIndicatorView(context).also {
                it.attachIfNeeded(wm, preferDisplayOverlay)
            }
            val preview = EdgeHandlePreviewView(context).also {
                it.attachIfNeeded(wm, preferDisplayOverlay)
                it.applyConfig(initialConfig)
            }
            indicatorView = indicator
            handlePreviewView = preview
        }
    }

    fun updatePreview(config: EdgeConfig, visible: Boolean = true) {
        if (visible) {
            handlePreviewView?.applyConfig(config)
        } else {
            handlePreviewView?.visibility = View.GONE
        }
    }

    fun detachOverlays(
        wm: WindowManager?,
        overlayLooper: Looper?,
        overlayHandler: Handler?,
        timeoutMs: Long = 250L,
    ) {
        val ind = indicatorView
        val prv = handlePreviewView
        indicatorView = null
        handlePreviewView = null
        abortStream(dismissIndicator = false)

        if (wm != null && (ind != null || prv != null)) {
            if (overlayLooper != null && overlayHandler != null && Looper.myLooper() != overlayLooper) {
                val latch = CountDownLatch(1)
                overlayHandler.post {
                    runCatching {
                        ind?.detach(wm)
                        prv?.detach(wm)
                    }
                    latch.countDown()
                }
                runCatching { latch.await(timeoutMs, TimeUnit.MILLISECONDS) }
            } else {
                ind?.detach(wm)
                prv?.detach(wm)
            }
        }
    }

    fun abortStream(dismissIndicator: Boolean = true) {
        cancelHoldRedirect()
        recycleSavedDown()
        handlingStream = false
        hapticFiredInStream = false
        longHapticFiredInStream = false
        activeAnchorView = null
        gestureEngine.reset()
        callbacks.onStreamEnded()
        if (dismissIndicator) {
            callbacks.runOnOverlayThread { indicatorView?.dismiss() }
        }
    }

    fun onActionDown(
        event: MotionEvent,
        side: EdgeSide?,
        screenW: Int,
        screenH: Int,
        density: Float,
        isLandscape: Boolean,
        config: EdgeConfig,
        anchorView: View?,
        extraBlocked: Boolean = false,
    ): Boolean {
        cancelHoldRedirect()
        hapticFiredInStream = false
        longHapticFiredInStream = false
        recycleSavedDown()
        activeAnchorView = null

        if (!EdgeHitTest.isPointInActiveHandle(
                side = side,
                x = event.rawX,
                y = event.rawY,
                screenWidthPx = screenW,
                screenHeightPx = screenH,
                density = density,
                isLandscape = isLandscape,
                config = config,
                extraBlocked = extraBlocked,
            )
        ) {
            handlingStream = false
            gestureEngine.reset()
            return false
        }

        handlingStream = true
        activeAnchorView = anchorView
        savedDownEvent = MotionEvent.obtain(event)
        gestureEngine.onMotionEvent(
            actionMasked = MotionEvent.ACTION_DOWN,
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

        if (stationaryHoldRedirectMs > 0L) {
            val holdTask = Runnable {
                holdRedirectRunnable = null
                if (handlingStream && gestureEngine.isTracking()) {
                    val toRedirect = savedDownEvent
                    handlingStream = false
                    hapticFiredInStream = false
                    longHapticFiredInStream = false
                    savedDownEvent = null
                    activeAnchorView = null
                    gestureEngine.reset()
                    callbacks.onStreamEnded()
                    if (toRedirect != null) {
                        callbacks.onRedirect(toRedirect)
                        toRedirect.recycle()
                    }
                }
            }
            holdRedirectRunnable = holdTask
            callbacks.postDelayedOnStreamThread(stationaryHoldRedirectMs, holdTask)
        }
        return true
    }

    fun onActionMove(
        event: MotionEvent,
        screenW: Int,
        screenH: Int,
        density: Float,
        isLandscape: Boolean,
        config: EdgeConfig,
    ): Boolean {
        if (!handlingStream) return false

        val result = gestureEngine.onMotionEvent(
            actionMasked = MotionEvent.ACTION_MOVE,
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
            cancelHoldRedirect()
            val toRedirect = savedDownEvent
            handlingStream = false
            hapticFiredInStream = false
            longHapticFiredInStream = false
            savedDownEvent = null
            activeAnchorView = null
            callbacks.onStreamEnded()
            callbacks.runOnOverlayThread { indicatorView?.dismiss() }
            if (toRedirect != null) {
                callbacks.onRedirect(toRedirect)
                toRedirect.recycle()
            }
            return true
        }

        when (result) {
            is GestureEvent.PilferAndStart -> {
                cancelHoldRedirect()
                callbacks.runOnOverlayThread {
                    indicatorView?.updateGesture(
                        side = result.side,
                        downY = result.downY,
                        direction = result.direction,
                        action = result.action,
                        effectiveOffsetPx = result.effectiveOffsetPx,
                        armed = false,
                        showBadge = config.showActionBadge,
                        appPackage = result.appPackage,
                        triggerDistancePx = screenW * (config.triggerDistancePercent / 100f),
                    )
                }
            }

            is GestureEvent.Update -> {
                cancelHoldRedirect()
                val anchor = activeAnchorView
                if (result.justEnteredLong && config.hapticEnabled && !longHapticFiredInStream) {
                    longHapticFiredInStream = true
                    hapticFiredInStream = true
                    callbacks.runOnOverlayThread { callbacks.onHapticHandUp() }
                } else if (result.justArmed && config.hapticEnabled && !hapticFiredInStream) {
                    hapticFiredInStream = true
                    callbacks.runOnOverlayThread { callbacks.onHapticReady(anchor) }
                }
                val longActive = result.swipeLength == SwipeLength.LONG
                callbacks.runOnOverlayThread {
                    indicatorView?.updateGesture(
                        side = result.side,
                        downY = result.downY,
                        direction = result.direction,
                        action = result.action,
                        effectiveOffsetPx = result.effectiveOffsetPx,
                        armed = result.armed,
                        showBadge = config.showActionBadge,
                        appPackage = result.appPackage,
                        isLongSwipe = longActive,
                        triggerDistancePx = screenW * (config.triggerDistancePercent / 100f),
                    )
                }
            }

            GestureEvent.Cancel -> {
                cancelHoldRedirect()
                callbacks.runOnOverlayThread { indicatorView?.dismiss() }
            }

            GestureEvent.None, is GestureEvent.Commit -> Unit
        }
        return true
    }

    fun onActionUpOrCancel(
        event: MotionEvent,
        screenW: Int,
        screenH: Int,
        density: Float,
        isLandscape: Boolean,
        config: EdgeConfig,
    ): Boolean {
        if (!handlingStream) return false

        cancelHoldRedirect()
        val actionMasked = event.actionMasked
        val wasTrackingOnly = actionMasked == MotionEvent.ACTION_UP && gestureEngine.isTracking()
        val result = gestureEngine.onMotionEvent(
            actionMasked = actionMasked,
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

        val toRedirect = savedDownEvent
        val alreadyFiredHaptic = hapticFiredInStream
        val anchor = activeAnchorView
        handlingStream = false
        hapticFiredInStream = false
        longHapticFiredInStream = false
        savedDownEvent = null
        activeAnchorView = null

        callbacks.onStreamEnded()
        callbacks.runOnOverlayThread { indicatorView?.dismiss() }

        if (redirectOnBareTap && wasTrackingOnly) {
            if (toRedirect != null) {
                callbacks.onRedirect(toRedirect)
            }
        } else if (result is GestureEvent.Commit) {
            if (config.hapticEnabled && !alreadyFiredHaptic) {
                callbacks.runOnOverlayThread { callbacks.onHapticHandUp() }
            }
            callbacks.onCommit(
                result.action, result.appPackage, anchor, result.anchorX, result.anchorY,
            )
        }
        toRedirect?.recycle()
        return true
    }

    private fun cancelHoldRedirect() {
        holdRedirectRunnable?.let { callbacks.removeStreamCallbacks(it) }
        holdRedirectRunnable = null
    }

    private fun recycleSavedDown() {
        savedDownEvent?.recycle()
        savedDownEvent = null
    }
}
