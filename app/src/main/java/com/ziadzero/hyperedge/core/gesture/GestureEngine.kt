package com.ziadzero.hyperedge.core.gesture

import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.config.HandleConfig
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.SwipeLength
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Pure Kotlin edge gesture state machine mirroring HyperOS `GesturesBackTouchProcessor`:
 * - Clean single spatial threshold (`effectiveOffsetPx > triggerPx`) for arming and instant
 *   disarming on slide-back without any sticky pull-back lockouts.
 * - Fast-flick support (`speed > 2 px/ms`) guarded by a retreat check so quick cancellations
 *   never trigger accidentally.
 * - 3-direction classification with hysteresis and diagonal offset scaling.
 */
class GestureEngine {


    companion object {
        const val ACTION_DOWN = 0
        const val ACTION_UP = 1
        const val ACTION_MOVE = 2
        const val ACTION_CANCEL = 3

        /** Typical phone width in dp; percentages are resolved against this, not the live panel. */
        private const val REFERENCE_WIDTH_DP = 412f
        private const val MIN_ACTIVATE_INWARD_DX_DP = 6.5f
        private const val MIN_ACTIVATE_DIST_DP = 10f
        private const val MIN_ACTIVATE_DIAG_DX_DP = 5.5f
        private const val VERTICAL_REJECT_DY_DP = 18f
        private const val VERTICAL_REJECT_MAX_DX_DP = 5f
        private const val OUTWARD_REJECT_DX_DP = -4f
        private const val MAX_SWIPE_ANGLE_DEG = 74f

        private const val MIN_DIAGONAL_DY_DP = 12f
        private const val DIRECTION_LOCK_MIN_DX_DP = 10f
        private const val DIRECTION_HYSTERESIS_DEG = 6f

        private const val DIAGONAL_OFFSET_GAIN = 1.45f
        private const val FAST_FLICK_SPEED_DP_PER_MS = 0.85f
        private const val FAST_FLICK_MIN_OFFSET_DP = 20f
        private const val FAST_FLICK_TRIGGER_RATIO = 0.60f
        private const val RETREAT_GUARD_DP = 8f
        /** Jitter tolerance around the long threshold once the long haptic has fired. */
        private const val LONG_LATCH_RETREAT_DP = 20f
        private const val LONG_HYSTERESIS_PERCENT = 2.5f
        private const val MIN_LONG_GAP_PERCENT = 6f
        private const val MAX_PROGRESS = 1.35f
    }

    private enum class State {
        IDLE,
        TRACKING,
        ACTIVE,
        REJECTED,
    }

    sealed interface GestureEvent {
        data object None : GestureEvent

        data class PilferAndStart(
            val side: EdgeSide,
            val downY: Float,
            val direction: GestureDirection,
            val action: EdgeAction,
            val progress: Float,
            val effectiveOffsetPx: Float,
            val appPackage: String? = null,
        ) : GestureEvent

        data class Update(
            val side: EdgeSide,
            val downY: Float,
            val direction: GestureDirection,
            val action: EdgeAction,
            val progress: Float,
            val effectiveOffsetPx: Float,
            val armed: Boolean,
            val justArmed: Boolean,
            val appPackage: String? = null,
            val swipeLength: SwipeLength = SwipeLength.SHORT,
            val justEnteredLong: Boolean = false,
            /** A hold-slot action exists and the hold tier is enabled (no distance requirement). */
            val holdEligible: Boolean = false,
        ) : GestureEvent

        data class Commit(
            val side: EdgeSide,
            val direction: GestureDirection,
            val action: EdgeAction,
            val appPackage: String? = null,
            val swipeLength: SwipeLength = SwipeLength.SHORT,
            /** Touch-down point; actions that anchor a panel to the originating edge use it. */
            val anchorX: Float = 0f,
            val anchorY: Float = 0f,
        ) : GestureEvent

        data object Cancel : GestureEvent
    }

    private var state = State.IDLE
    private var activeSide = EdgeSide.RIGHT
    private var downX = 0f
    private var downY = 0f
    private var peakEffectiveOffset = 0f
    private var lastEffectiveOffset = 0f
    private var currentDirection = GestureDirection.STRAIGHT
    private var swipeLength = SwipeLength.SHORT
    private var armed = false
    private var longLatched = false

    /**
     * Trigger distances are percentages of a fixed reference width, so the same flick fires on a
     * cover screen, an unfolded inner panel, portrait or landscape - instead of scaling with
     * whatever width the current panel happens to have.
     */
    private var densityRef = 0f

    fun isTrackingOrActive(): Boolean = state == State.TRACKING || state == State.ACTIVE

    private fun swipeReference(): Float =
        REFERENCE_WIDTH_DP * (if (densityRef > 0f) densityRef else 3f)

    fun isTracking(): Boolean = state == State.TRACKING

    fun reset() {
        state = State.IDLE
        armed = false
        peakEffectiveOffset = 0f
        lastEffectiveOffset = 0f
        currentDirection = GestureDirection.STRAIGHT
        swipeLength = SwipeLength.SHORT
        longLatched = false
    }

    fun onMotionEvent(
        actionMasked: Int,
        pointerCount: Int,
        x: Float,
        y: Float,
        screenWidthPx: Int,
        screenHeightPx: Int,
        density: Float,
        isLandscape: Boolean,
        config: EdgeConfig,
        downTimeMs: Long = 0L,
        eventTimeMs: Long = 0L,
    ): GestureEvent {
        if (screenWidthPx <= 0 || screenHeightPx <= 0 || density <= 0f) {
            reset()
            return GestureEvent.None
        }

        if (actionMasked == ACTION_DOWN) {
            return handleDown(x, y, screenWidthPx, screenHeightPx, density, isLandscape, config)
        }

        if (state == State.IDLE || state == State.REJECTED) {
            if (actionMasked == ACTION_UP || actionMasked == ACTION_CANCEL) {
                reset()
            }
            return GestureEvent.None
        }

        if (actionMasked == ACTION_CANCEL || pointerCount > 1) {
            val wasActive = state == State.ACTIVE
            reset()
            return if (wasActive) GestureEvent.Cancel else GestureEvent.None
        }

        return when (actionMasked) {
            ACTION_MOVE -> handleMove(x, y, screenWidthPx, density, config)
            ACTION_UP -> handleUp(config, screenWidthPx, downTimeMs, eventTimeMs, density)
            else -> GestureEvent.None
        }
    }

    private fun handleDown(
        x: Float,
        y: Float,
        screenWidthPx: Int,
        screenHeightPx: Int,
        density: Float,
        isLandscape: Boolean,
        config: EdgeConfig,
    ): GestureEvent {
        reset()
        densityRef = density
        if (!config.masterEnabled) return GestureEvent.None
        if (isLandscape && config.disableInLandscape) return GestureEvent.None

        val leftHit = EdgeHitTest.isPointInHandle(EdgeSide.LEFT, x, y, screenWidthPx, screenHeightPx, density, config)
        val rightHit = EdgeHitTest.isPointInHandle(EdgeSide.RIGHT, x, y, screenWidthPx, screenHeightPx, density, config)
        val side = when {
            leftHit -> EdgeSide.LEFT
            rightHit -> EdgeSide.RIGHT
            else -> return GestureEvent.None
        }

        state = State.TRACKING
        activeSide = side
        downX = x
        downY = y
        peakEffectiveOffset = 0f
        lastEffectiveOffset = 0f
        currentDirection = GestureDirection.STRAIGHT
        swipeLength = SwipeLength.SHORT
        armed = false
        return GestureEvent.None
    }

    private fun handleMove(
        x: Float,
        y: Float,
        screenWidthPx: Int,
        density: Float,
        config: EdgeConfig,
    ): GestureEvent {
        val inwardDx = if (activeSide == EdgeSide.LEFT) x - downX else downX - x
        val dy = y - downY
        val dist = hypot(inwardDx, dy)
        val angleDeg = (atan2(-dy.toDouble(), inwardDx.toDouble()) * 180.0 / PI).toFloat()

        if (state == State.TRACKING) {
            val outwardRejectPx = OUTWARD_REJECT_DX_DP * density
            val verticalRejectDyPx = VERTICAL_REJECT_DY_DP * density
            val verticalRejectMaxDxPx = VERTICAL_REJECT_MAX_DX_DP * density

            if (inwardDx < outwardRejectPx ||
                (abs(dy) > verticalRejectDyPx && inwardDx < verticalRejectMaxDxPx)
            ) {
                state = State.REJECTED
                return GestureEvent.None
            }

            val minInwardPx = MIN_ACTIVATE_INWARD_DX_DP * density
            val minDistPx = MIN_ACTIVATE_DIST_DP * density
            val minDiagDxPx = MIN_ACTIVATE_DIAG_DX_DP * density
            val maxSwipeAngleDeg = maxOf(MAX_SWIPE_ANGLE_DEG, (config.diagonalAngleDeg + 18f).coerceAtMost(82f))
            val canActivate = (inwardDx >= minInwardPx || (dist >= minDistPx && inwardDx >= minDiagDxPx)) &&
                abs(angleDeg) <= maxSwipeAngleDeg

            if (canActivate) {
                state = State.ACTIVE
                val effOffset = computeEffectiveOffset(inwardDx, dist)
                lastEffectiveOffset = effOffset
                peakEffectiveOffset = effOffset
                currentDirection = classifyDirection(angleDeg, dy, density, config.diagonalAngleDeg, previous = null)
                val triggerPx = swipeReference() * (config.triggerDistancePercent / 100f)
                val progress = (effOffset / triggerPx).coerceIn(0f, MAX_PROGRESS)
                val handle = config.handleFor(activeSide)
                val action = actionFor(handle, currentDirection, SwipeLength.SHORT)
                val appPackage = handle.appPackageFor(currentDirection)
                return GestureEvent.PilferAndStart(
                    side = activeSide,
                    downY = downY,
                    direction = currentDirection,
                    action = action,
                    progress = progress,
                    effectiveOffsetPx = effOffset,
                    appPackage = appPackage,
                )
            }
            return GestureEvent.None
        }

        // State.ACTIVE
        if (inwardDx >= DIRECTION_LOCK_MIN_DX_DP * density) {
            currentDirection = classifyDirection(angleDeg, dy, density, config.diagonalAngleDeg, currentDirection)
        }

        val effOffset = computeEffectiveOffset(inwardDx, dist)
        lastEffectiveOffset = effOffset
        if (effOffset > peakEffectiveOffset) {
            peakEffectiveOffset = effOffset
        }

        val triggerPx = swipeReference() * (config.triggerDistancePercent / 100f)
        val wasArmed = armed
        armed = effOffset > triggerPx
        val justArmed = !wasArmed && armed
        val progress = (effOffset / triggerPx).coerceIn(0f, MAX_PROGRESS)
        val handle = config.handleFor(activeSide)

        val longCandidate = config.longSwipeEnabled &&
            handle.actionFor(currentDirection, SwipeLength.LONG) != EdgeAction.NONE
        val effectiveLongPct = maxOf(
            config.longSwipeDistancePercent,
            config.triggerDistancePercent + MIN_LONG_GAP_PERCENT,
        )
        val longEnterPx = swipeReference() * (effectiveLongPct / 100f)
        val longExitPx = swipeReference() * (
            (effectiveLongPct - LONG_HYSTERESIS_PERCENT).coerceAtLeast(config.triggerDistancePercent + 2f) / 100f
            )
        val prevLength = swipeLength
        swipeLength = when {
            !armed || !longCandidate -> SwipeLength.SHORT
            prevLength == SwipeLength.LONG -> if (effOffset >= longExitPx) SwipeLength.LONG else SwipeLength.SHORT
            else -> if (effOffset >= longEnterPx) SwipeLength.LONG else SwipeLength.SHORT
        }
        val justEnteredLong = prevLength != SwipeLength.LONG && swipeLength == SwipeLength.LONG
        // Once the long-swipe haptic has fired, the gesture stays long: a small retreat right
        // before lifting used to silently downgrade it to the short action the user had already
        // been told they left.
        if (justEnteredLong) longLatched = true
        // Keep the length once the long haptic fired, but only against small jitter near the
        // threshold: a deliberate pull-back (well past the peak) still reverts to the short action,
        // which is what the stock hysteresis test encodes.
        val longRetreatPx = peakEffectiveOffset - effOffset
        if (longLatched && longRetreatPx <= LONG_LATCH_RETREAT_DP * density) {
            swipeLength = SwipeLength.LONG
        }

        val action = actionFor(handle, currentDirection, swipeLength)
        val appPackage = handle.appPackageFor(currentDirection, swipeLength)
        // Swipe-and-hold has no distance threshold: any active gesture qualifies; only how long
        // the finger rests (handled by the session timer) decides.
        val holdAction = handle.actionFor(currentDirection, SwipeLength.HOLD)
        val holdEligible = config.holdSwipeEnabled && holdAction != EdgeAction.NONE

        return GestureEvent.Update(
            side = activeSide,
            downY = downY,
            direction = currentDirection,
            action = action,
            progress = progress,
            effectiveOffsetPx = effOffset,
            armed = armed,
            justArmed = justArmed,
            appPackage = appPackage,
            swipeLength = swipeLength,
            justEnteredLong = justEnteredLong,
            holdEligible = holdEligible,
        )
    }

    private fun handleUp(
        config: EdgeConfig,
        screenWidthPx: Int,
        downTimeMs: Long,
        eventTimeMs: Long,
        density: Float,
    ): GestureEvent {
        val wasActive = state == State.ACTIVE
        val elapsedMs = if (eventTimeMs > downTimeMs) eventTimeMs - downTimeMs else 0L
        val isRetreating = (peakEffectiveOffset - lastEffectiveOffset) >= RETREAT_GUARD_DP * density
        val triggerPx = swipeReference() * (config.triggerDistancePercent / 100f)
        val minFlickPx = maxOf(FAST_FLICK_MIN_OFFSET_DP * density, triggerPx * FAST_FLICK_TRIGGER_RATIO)
        val speedDpPerMs = if (elapsedMs > 0L && density > 0f) {
            (lastEffectiveOffset / density) / elapsedMs.toFloat()
        } else {
            0f
        }
        val fastFlick = elapsedMs > 0L &&
            !isRetreating &&
            lastEffectiveOffset >= minFlickPx &&
            speedDpPerMs > FAST_FLICK_SPEED_DP_PER_MS

        val shouldCommit = wasActive && (armed || fastFlick)
        val side = activeSide
        val dir = currentDirection
        val anchorX = downX
        val anchorY = downY
        val handle = config.handleFor(side)
        // A long zone only exists when the LONG slot actually holds an action. Otherwise a
        // slightly longer swipe must still resolve to the short action instead of dying in an
        // empty long tier.
        val resolvedLength = if (armed && config.longSwipeEnabled &&
            handle.actionFor(dir, SwipeLength.LONG) != EdgeAction.NONE
        ) {
            swipeLength
        } else {
            SwipeLength.SHORT
        }
        val action = actionFor(handle, dir, resolvedLength)
        val appPackage = handle.appPackageFor(dir, resolvedLength)
        reset()
        return when {
            shouldCommit -> GestureEvent.Commit(
                side, dir, action, appPackage, resolvedLength, anchorX, anchorY,
            )
            wasActive -> GestureEvent.Cancel
            else -> GestureEvent.None
        }
    }

    private fun computeEffectiveOffset(inwardDx: Float, dist: Float): Float =
        if (inwardDx <= 0f) 0f else minOf(dist, inwardDx * DIAGONAL_OFFSET_GAIN)

    /** Task cards only exist in the long-swipe tier; never show or commit them as short actions. */
    private fun actionFor(
        handle: HandleConfig,
        direction: GestureDirection,
        length: SwipeLength,
    ): EdgeAction {
        val action = handle.actionFor(direction, length)
        return when {
            action == EdgeAction.TASK_SWITCH && length != SwipeLength.LONG -> EdgeAction.NONE
            action == EdgeAction.TASK_LIST && length != SwipeLength.HOLD -> EdgeAction.NONE
            else -> action
        }
    }

    private fun classifyDirection(
        angleDeg: Float,
        dy: Float,
        density: Float,
        thresholdDeg: Float,
        previous: GestureDirection?,
    ): GestureDirection {
        val enterUp = thresholdDeg
        val enterDown = -thresholdDeg
        val exitUp = (thresholdDeg - DIRECTION_HYSTERESIS_DEG).coerceAtLeast(8f)
        val exitDown = -exitUp
        val minDiagDyPx = MIN_DIAGONAL_DY_DP * density

        return when (previous) {
            GestureDirection.DIAGONAL_UP -> when {
                angleDeg >= exitUp -> GestureDirection.DIAGONAL_UP
                angleDeg <= enterDown && dy >= minDiagDyPx -> GestureDirection.DIAGONAL_DOWN
                else -> GestureDirection.STRAIGHT
            }

            GestureDirection.DIAGONAL_DOWN -> when {
                angleDeg <= exitDown -> GestureDirection.DIAGONAL_DOWN
                angleDeg >= enterUp && -dy >= minDiagDyPx -> GestureDirection.DIAGONAL_UP
                else -> GestureDirection.STRAIGHT
            }

            GestureDirection.STRAIGHT, null -> when {
                angleDeg >= enterUp && -dy >= minDiagDyPx -> GestureDirection.DIAGONAL_UP
                angleDeg <= enterDown && dy >= minDiagDyPx -> GestureDirection.DIAGONAL_DOWN
                else -> GestureDirection.STRAIGHT
            }
        }
    }
}
