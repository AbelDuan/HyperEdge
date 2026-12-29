package com.ziadzero.hyperedge.xposed.host

import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.gesture.EdgeHitTest
import com.ziadzero.hyperedge.core.gesture.GestureEngine
import com.ziadzero.hyperedge.core.gesture.GestureEngine.GestureEvent
import com.ziadzero.hyperedge.core.gesture.TaskCardSelection
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.SwipeLength
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.actions.NavigationWindowActions
import com.ziadzero.hyperedge.xposed.overlay.EdgeGestureIndicatorView
import com.ziadzero.hyperedge.xposed.overlay.EdgeHandlePreviewView
import com.ziadzero.hyperedge.xposed.overlay.TaskCardOverlayView
import com.ziadzero.hyperedge.xposed.tasks.TaskCardItem
import com.ziadzero.hyperedge.xposed.tasks.TaskCardsListener
import com.ziadzero.hyperedge.xposed.tasks.TaskCardsLoader
import com.ziadzero.hyperedge.xposed.tasks.TaskSwitchIme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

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

    private companion object {
        /** Finger movement below this is resting jitter, not an intent to keep swiping. */
        const val TASK_HOLD_MOVE_SLOP_DP = 2.5f

        /** Long-swipe hold: finger movement allowed while the long action waits to fire. */
        const val LONG_HOLD_MOVE_SLOP_DP = 10f
    }

    interface Callbacks {
        fun runOnOverlayThread(block: () -> Unit)
        fun runOnStreamThread(block: () -> Unit)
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
    @Volatile private var taskCardOverlayView: TaskCardOverlayView? = null
    @Volatile private var overlayAppContext: Context? = null

    // Touch stream state accessed strictly on the host's touch/stream looper.
    private var handlingStream = false
    private var hapticFiredInStream = false
    private var longHapticFiredInStream = false
    private var savedDownEvent: MotionEvent? = null
    private var holdRedirectRunnable: Runnable? = null
    private var activeAnchorView: View? = null
    private var longHoldRunnable: Runnable? = null
    private var longHoldAnchorX = 0f
    private var longHoldAnchorY = 0f
    private var longHoldAction: EdgeAction = EdgeAction.NONE
    private var longHoldPackage: String? = null
    private var longHoldReady = false
    private var longHoldFired = false
    private var taskHoldRunnable: Runnable? = null
    private var taskHoldAnchorX = 0f
    private var taskHoldAnchorY = 0f
    private var taskHoldSensitivity = 100f
    private var taskHoldDensity = 3f
    private var taskHoldDelayMs = 180L
    private var taskHoldIdleTimeoutMs = 2000L
    private var taskCardIdleTimeoutMs = 2000L
    private var taskCardIdleRunnable: Runnable? = null
    @Volatile private var taskCardDisplayId = Display.DEFAULT_DISPLAY
    private var taskCardsPreloaded = false
    private var suppressStreamUntilUp = false
    private var lastStreamRawX = 0f
    private var lastStreamRawY = 0f
    private var cardLastX = 0f
    private var cardLastY = 0f
    private var streamFromLeft = false

    @Volatile private var cardModeActive = false
    @Volatile private var cardGeneration = 0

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
            val cards = TaskCardOverlayView(context).also {
                it.attachIfNeeded(wm, preferDisplayOverlay)
            }
            indicatorView = indicator
            handlePreviewView = preview
            taskCardOverlayView = cards
            overlayAppContext = context.applicationContext ?: context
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
        val cards = taskCardOverlayView
        indicatorView = null
        handlePreviewView = null
        taskCardOverlayView = null
        overlayAppContext = null
        abortStream(dismissIndicator = false)

        if (wm != null && (ind != null || prv != null || cards != null)) {
            if (overlayLooper != null && overlayHandler != null && Looper.myLooper() != overlayLooper) {
                val latch = CountDownLatch(1)
                overlayHandler.post {
                    runCatching {
                        ind?.detach(wm)
                        prv?.detach(wm)
                        cards?.detach(wm)
                    }
                    latch.countDown()
                }
                runCatching { latch.await(timeoutMs, TimeUnit.MILLISECONDS) }
            } else {
                ind?.detach(wm)
                prv?.detach(wm)
                cards?.detach(wm)
            }
        }
    }

    fun abortStream(dismissIndicator: Boolean = true) {
        cancelHoldRedirect()
        cancelTaskHold()
        cancelTaskCardIdleTimeout()
        taskCardsPreloaded = false
        suppressStreamUntilUp = false
        recycleSavedDown()
        handlingStream = false
        hapticFiredInStream = false
        longHapticFiredInStream = false
        activeAnchorView = null
        cardModeActive = false
        cardGeneration++
        gestureEngine.reset()
        callbacks.onStreamEnded()
        callbacks.runOnOverlayThread {
            if (dismissIndicator) indicatorView?.dismiss()
            taskCardOverlayView?.dismissNow()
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
        cancelTaskHold()
        cancelTaskCardIdleTimeout()
        cancelLongHold()
        longHoldReady = false
        longHoldFired = false
        taskCardsPreloaded = false
        suppressStreamUntilUp = false
        streamFromLeft = side == EdgeSide.LEFT
        hapticFiredInStream = false
        longHapticFiredInStream = false
        recycleSavedDown()
        activeAnchorView = null
        lastStreamRawX = event.rawX
        lastStreamRawY = event.rawY
        if (cardModeActive) {
            cardModeActive = false
            cardGeneration++
            callbacks.runOnOverlayThread { taskCardOverlayView?.dismissNow() }
        }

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
        if (suppressStreamUntilUp) return true
        lastStreamRawX = event.rawX
        lastStreamRawY = event.rawY

        // Once the long-swipe card strip is up, the rest of the touch stream only moves the
        // card selection; it must not feed GestureEngine (which would commit on release).
        if (cardModeActive) {
            val dx = event.rawX - cardLastX
            val dy = event.rawY - cardLastY
            cardLastX = event.rawX
            cardLastY = event.rawY
            if (dx != 0f || dy != 0f) {
                callbacks.runOnOverlayThread { taskCardOverlayView?.moveBy(dx, dy) }
            }
            return true
        }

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
            cancelTaskHold()
            cancelLongHold()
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
                maybePreloadTaskCards(result.side, result.direction, config)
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
                        hideIndicator = config.hideGestureIndicator,
                    )
                }
            }

            is GestureEvent.Update -> {
                cancelHoldRedirect()
                maybePreloadTaskCards(result.side, result.direction, config)
                val anchor = activeAnchorView
                // Three tiers, each taps when it becomes releasable:
                //  - short: justArmed;
                //  - long (immediate long slot): justEnteredLong;
                //  - long hold: when the hold delay elapses (tapLongHoldReady).
                val longActionNow = config.handleFor(result.side)
                    .actionFor(result.direction, SwipeLength.LONG)
                if (result.justEnteredLong && longActionNow != EdgeAction.NONE &&
                    config.hapticEnabled && !longHapticFiredInStream
                ) {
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
                        hideIndicator = config.hideGestureIndicator,
                    )
                }
                updateLongHoldCandidate(result, event.rawX, event.rawY, density, config)
            }

            GestureEvent.Cancel -> {
                cancelHoldRedirect()
                cancelTaskHold()
                cancelLongHold()
                callbacks.runOnOverlayThread { indicatorView?.dismiss() }
            }

            GestureEvent.None, is GestureEvent.Commit -> cancelTaskHold()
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
        if (suppressStreamUntilUp) {
            suppressStreamUntilUp = false
            handlingStream = false
            return true
        }
        if (cardModeActive) {
            return finishTaskCardMode(event.actionMasked == MotionEvent.ACTION_CANCEL)
        }

        cancelHoldRedirect()
        cancelTaskHold()
        cancelLongHold()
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
            // Three tiers: short and long commit immediately; a held long swipe commits the HOLD
            // slot when it holds an action (the hold delay already tapped and made it ready),
            // otherwise it falls back to the immediate long slot. Multi-task list opens its card
            // strip on hold and finishes through finishTaskCardMode, never here.
            val handle = config.handleFor(result.side)
            val holdAction = if (config.longSwipeEnabled && longHoldReady &&
                result.swipeLength == SwipeLength.LONG
            ) {
                handle.actionFor(result.direction, SwipeLength.HOLD)
            } else {
                EdgeAction.NONE
            }
            val usingHold = holdAction != EdgeAction.NONE
            val action = if (usingHold) holdAction else result.action
            val appPackage = if (usingHold) {
                handle.appPackageFor(result.direction, SwipeLength.HOLD)
            } else {
                result.appPackage
            }
            if (action != EdgeAction.NONE && !longHoldFired) {
                if (config.hapticEnabled && !alreadyFiredHaptic) {
                    callbacks.runOnOverlayThread { callbacks.onHapticHandUp() }
                }
                callbacks.onCommit(
                    action, appPackage, anchor, result.anchorX, result.anchorY,
                )
            }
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

    // ------------------------------------------------------------ long-swipe task cards

    private fun cancelTaskHold() {
        taskHoldRunnable?.let { callbacks.removeStreamCallbacks(it) }
        taskHoldRunnable = null
    }

    /**
     * Long-swipe hold: once the finger is in the long zone it must rest within
     * [LONG_HOLD_MOVE_SLOP_DP] for [EdgeConfig.longSwipeHoldDelayMs] milliseconds before the
     * long action becomes releasable. At that moment the module taps once (haptic = "release
     * now fires this"); releasing before the tap does nothing. Moving past the slop resets both
     * the timer and the ready state. The HOLD slot runs on the same long distance/angle and
     * only adds this hold; TASK_LIST uses it to open the recent-task card strip.
     */
    private fun updateLongHoldCandidate(
        result: GestureEvent.Update,
        rawX: Float,
        rawY: Float,
        density: Float,
        config: EdgeConfig,
    ) {
        val delayMs = config.longSwipeHoldDelayMs
        val handle = config.handleFor(result.side)
        val holdAction = handle.actionFor(result.direction, SwipeLength.HOLD)
        val longAction = handle.actionFor(result.direction, SwipeLength.LONG)
        val inLongZone = config.longSwipeEnabled && result.swipeLength == SwipeLength.LONG &&
            (longAction != EdgeAction.NONE || holdAction != EdgeAction.NONE)
        if (!inLongZone || holdAction == EdgeAction.NONE) {
            cancelLongHold()
            longHoldReady = false
            longHoldAction = EdgeAction.NONE
            return
        }
        if (longHoldFired) {
            cancelLongHold()
            return
        }
        val holdPackage = handle.appPackageFor(result.direction, SwipeLength.HOLD)
        // Hold settings shared by every long action: multi-task opens its card strip on the same
        // tap that makes other long actions releasable.
        taskHoldSensitivity = config.taskSwitchSensitivityPercent
        taskHoldDensity = density
        taskHoldDelayMs = delayMs.toLong()
        taskHoldIdleTimeoutMs = config.taskCardIdleTimeoutMs.coerceIn(1000, 3000).toLong()
        if (delayMs <= 0) {
            cancelLongHold()
            if (!longHoldReady) {
                longHoldReady = true
                longHoldAction = holdAction
                longHoldPackage = holdPackage
                tapLongHoldReady(config.hapticEnabled)
                if (holdAction == EdgeAction.TASK_LIST) {
                    enterTaskCardMode()
                } else if (config.longSwipeHoldAutoFire) {
                    fireLongHoldAction(holdAction, holdPackage)
                }
            }
            return
        }
        val slop = LONG_HOLD_MOVE_SLOP_DP * density
        val dx = rawX - longHoldAnchorX
        val dy = rawY - longHoldAnchorY
        val moved = dx * dx + dy * dy > slop * slop || longHoldAction != holdAction
        val existing = longHoldRunnable
        if (existing != null) {
            if (moved) {
                callbacks.removeStreamCallbacks(existing)
                longHoldRunnable = null
                longHoldReady = false
                scheduleLongHold(rawX, rawY, delayMs, holdAction, holdPackage, config.hapticEnabled, config.longSwipeHoldAutoFire)
            }
            return
        }
        if (longHoldReady) {
            if (moved) {
                longHoldReady = false
                scheduleLongHold(rawX, rawY, delayMs, holdAction, holdPackage, config.hapticEnabled, config.longSwipeHoldAutoFire)
            }
            return
        }
        scheduleLongHold(rawX, rawY, delayMs, holdAction, holdPackage, config.hapticEnabled, config.longSwipeHoldAutoFire)
    }

    private fun scheduleLongHold(
        rawX: Float,
        rawY: Float,
        delayMs: Int,
        holdAction: EdgeAction,
        holdPackage: String?,
        hapticEnabled: Boolean,
        autoFire: Boolean,
    ) {
        longHoldAnchorX = rawX
        longHoldAnchorY = rawY
        longHoldAction = holdAction
        longHoldPackage = holdPackage
        val task = Runnable {
            longHoldRunnable = null
            if (!handlingStream || cardModeActive) return@Runnable
            if (longHoldAction == EdgeAction.NONE) return@Runnable
            longHoldReady = true
            tapLongHoldReady(hapticEnabled)
            if (longHoldAction == EdgeAction.TASK_LIST) {
                enterTaskCardMode()
            } else if (autoFire) {
                fireLongHoldAction(longHoldAction, longHoldPackage)
            }
        }
        longHoldRunnable = task
        callbacks.postDelayedOnStreamThread(delayMs.toLong(), task)
    }

    /** Auto-fire mode: execute the hold action right after its tap; release then does nothing. */
    private fun fireLongHoldAction(action: EdgeAction, pkg: String?) {
        if (longHoldFired || action == EdgeAction.NONE || action == EdgeAction.TASK_LIST) return
        longHoldFired = true
        val down = savedDownEvent
        callbacks.runOnOverlayThread { indicatorView?.dismiss() }
        callbacks.onCommit(action, pkg, activeAnchorView, down?.rawX ?: 0f, down?.rawY ?: 0f)
    }

    /** One tap when the long action becomes releasable; consumed so release does not tap again. */
    private fun tapLongHoldReady(hapticEnabled: Boolean) {
        if (!hapticEnabled) return
        longHapticFiredInStream = true
        hapticFiredInStream = true
        callbacks.runOnOverlayThread { callbacks.onHapticHandUp() }
    }

    private fun cancelLongHold() {
        longHoldRunnable?.let { callbacks.removeStreamCallbacks(it) }
        longHoldRunnable = null
    }

    private fun enterTaskCardMode() {
        if (cardModeActive || !handlingStream) return
        val context = overlayAppContext ?: return
        val sensitivity = taskHoldSensitivity
        val density = taskHoldDensity
        val delayMs = taskHoldDelayMs
        val generation = ++cardGeneration
        cardModeActive = true
        cardLastX = lastStreamRawX
        cardLastY = lastStreamRawY
        taskCardIdleTimeoutMs = taskHoldIdleTimeoutMs
        EdgeLog.i(
            "TaskCards: 长滑停驻进入卡片选择 (延迟=${delayMs}ms, 灵敏度=${sensitivity.roundToInt()}%, " +
                "起点=${if (streamFromLeft) "左" else "右"})",
        )
        val dm = context.resources.displayMetrics
        val maxCards = TaskCardSelection.visibleLimit(dm.widthPixels, dm.heightPixels)
        val initial = TaskCardsLoader.load(context, maxCards, object : TaskCardsListener {
            override fun onTaskList(items: List<TaskCardItem>, initialIndex: Int) {
                applyTaskList(items, initialIndex, generation)
            }

            override fun onThumbnail(taskId: Int, bitmap: Bitmap) {
                callbacks.runOnOverlayThread {
                    if (!cardModeActive || generation != cardGeneration) return@runOnOverlayThread
                    taskCardOverlayView?.setThumbnail(taskId, bitmap)
                }
            }
        })
        callbacks.runOnOverlayThread {
            indicatorView?.dismiss()
            taskCardDisplayId = taskCardOverlayView?.display?.displayId ?: Display.DEFAULT_DISPLAY
            taskCardOverlayView?.begin(sensitivity, density, streamFromLeft) {
                onTaskCardSelectionChanged(generation)
            }
            if (initial != null) {
                taskCardOverlayView?.setTasks(initial.items, initial.initialIndex)
                callbacks.runOnStreamThread {
                    if (cardModeActive && generation == cardGeneration) {
                        scheduleTaskCardIdleTimeout(generation)
                    }
                }
            }
        }
    }

    private fun applyTaskList(
        items: List<TaskCardItem>,
        initialIndex: Int,
        generation: Int,
    ) {
        callbacks.runOnOverlayThread {
            if (!cardModeActive || generation != cardGeneration) return@runOnOverlayThread
            taskCardOverlayView?.setTasks(items, initialIndex)
            callbacks.runOnStreamThread {
                if (cardModeActive && generation == cardGeneration) {
                    scheduleTaskCardIdleTimeout(generation)
                }
            }
        }
    }

    private fun maybePreloadTaskCards(
        side: EdgeSide,
        direction: com.ziadzero.hyperedge.core.model.GestureDirection,
        config: EdgeConfig,
    ) {
        if (taskCardsPreloaded || !config.longSwipeEnabled) return
        val handle = config.handleFor(side)
        if (!handle.enabled) return
        if (handle.actionFor(direction, SwipeLength.HOLD) != EdgeAction.TASK_LIST) return
        val context = overlayAppContext ?: return
        taskCardsPreloaded = true
        val dm = context.resources.displayMetrics
        TaskCardsLoader.preload(
            context,
            TaskCardSelection.visibleLimit(dm.widthPixels, dm.heightPixels),
        )
    }

    private fun onTaskCardSelectionChanged(generation: Int) {
        callbacks.runOnStreamThread {
            if (cardModeActive && generation == cardGeneration) {
                scheduleTaskCardIdleTimeout(generation)
            }
        }
    }

    private fun scheduleTaskCardIdleTimeout(generation: Int) {
        cancelTaskCardIdleTimeout()
        val task = Runnable {
            taskCardIdleRunnable = null
            if (cardModeActive && generation == cardGeneration && handlingStream) {
                EdgeLog.i("TaskCards: 选中项 ${taskCardIdleTimeoutMs}ms 未变化，自动退出")
                finishTaskCardMode(canceled = true, swallowUntilUp = true)
            }
        }
        taskCardIdleRunnable = task
        callbacks.postDelayedOnStreamThread(taskCardIdleTimeoutMs, task)
    }

    private fun cancelTaskCardIdleTimeout() {
        taskCardIdleRunnable?.let { callbacks.removeStreamCallbacks(it) }
        taskCardIdleRunnable = null
    }

    private fun finishTaskCardMode(canceled: Boolean, swallowUntilUp: Boolean = false): Boolean {
        cancelHoldRedirect()
        cancelTaskHold()
        cancelTaskCardIdleTimeout()
        val selectedTask = taskCardOverlayView?.selectedTask()
        val context = overlayAppContext
        val toRedirect = savedDownEvent
        savedDownEvent = null
        if (swallowUntilUp) {
            suppressStreamUntilUp = true
            handlingStream = true
        } else {
            suppressStreamUntilUp = false
            handlingStream = false
        }
        hapticFiredInStream = false
        longHapticFiredInStream = false
        activeAnchorView = null
        gestureEngine.reset()
        cardModeActive = false
        cardGeneration++
        callbacks.onStreamEnded()
        callbacks.runOnOverlayThread {
            taskCardOverlayView?.dismissNow()
            indicatorView?.dismiss()
        }
        toRedirect?.recycle()

        if (canceled) {
            EdgeLog.i("TaskCards: 手势取消，关闭卡片")
            return true
        }
        if (selectedTask != null && context != null) {
            EdgeLog.i("TaskCards: 松手切换到 task=${selectedTask.taskId} (alive=${selectedTask.alive})")
            activateSelectedTask(context, selectedTask)
            TaskSwitchIme.scheduleAfterTaskSwitch(context, taskCardDisplayId)
        } else if (context != null) {
            EdgeLog.i("TaskCards: 尚未选中任务，回退上一个应用")
            NavigationWindowActions.performPreviousApp(context, null)
            TaskSwitchIme.scheduleAfterTaskSwitch(context, taskCardDisplayId)
        }
        return true
    }

    /**
     * Switch to an existing task the same way the system Recents does, via
     * IActivityTaskManager.startActivityFromRecents(taskId, options). This resumes the task's
     * current top activity with its saved state; unlike moveTaskToFront() + a baseIntent launch
     * it does not drop a multi-activity meeting task back to its transparent root activity.
     * Only a task with no live activities is launched from its baseIntent.
     */
    private fun activateSelectedTask(context: Context, selected: TaskCardItem) {
        if (selected.alive) {
            if (startTaskFromRecents(selected.taskId)) return
            if (switchToTask(context, selected.taskId)) return
            EdgeLog.warn("TaskCards: 切换存活任务 ${selected.taskId} 失败")
            NavigationWindowActions.performPreviousApp(context, null)
            return
        }
        if (launchTask(context, selected)) {
            EdgeLog.i("TaskCards: task=${selected.taskId} 没有存活的活动，已按 baseIntent 启动")
            return
        }
        EdgeLog.warn("TaskCards: 切换任务失败，回退上一个应用")
        NavigationWindowActions.performPreviousApp(context, null)
    }

    private fun startTaskFromRecents(taskId: Int): Boolean = runCatching {
        val atmClass = Class.forName("android.app.ActivityTaskManager")
        val service = atmClass.getMethod("getService").invoke(null) ?: return@runCatching false
        val iface = Class.forName("android.app.IActivityTaskManager")
        val method = iface.getMethod(
            "startActivityFromRecents",
            Int::class.javaPrimitiveType,
            android.os.Bundle::class.java,
        )
        val options = ActivityOptions.makeBasic().toBundle()
        val result = method.invoke(service, taskId, options) as? Int ?: return@runCatching false
        if (result >= 0) return@runCatching true
        EdgeLog.warn("TaskCards: startActivityFromRecents($taskId) 返回 $result")
        false
    }.getOrElse { error ->
        EdgeLog.warn("TaskCards: startActivityFromRecents($taskId) 异常 (${error.javaClass.simpleName})")
        false
    }

    private fun switchToTask(context: Context, taskId: Int): Boolean = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return@runCatching false
        am.moveTaskToFront(taskId, ActivityManager.MOVE_TASK_WITH_HOME)
        true
    }.getOrElse { error ->
        EdgeLog.warn("TaskCards: moveTaskToFront 异常 (${error.javaClass.simpleName})")
        false
    }

    private fun launchTask(context: Context, selected: TaskCardItem): Boolean {
        val intent = selected.launchIntent?.let { Intent(it) }
            ?: context.packageManager.getLaunchIntentForPackage(selected.packageName)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse { error ->
            EdgeLog.warn("TaskCards: 启动任务 ${selected.taskId} 失败 (${error.javaClass.simpleName})")
            false
        }
    }
}
