package com.ziadzero.hyperedge.core.gesture

import com.ziadzero.hyperedge.core.config.HandleConfig
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.gesture.GestureEngine.Companion.ACTION_CANCEL
import com.ziadzero.hyperedge.core.gesture.GestureEngine.Companion.ACTION_DOWN
import com.ziadzero.hyperedge.core.gesture.GestureEngine.Companion.ACTION_MOVE
import com.ziadzero.hyperedge.core.gesture.GestureEngine.Companion.ACTION_UP
import com.ziadzero.hyperedge.core.gesture.GestureEngine.GestureEvent
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.SwipeLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureEngineTest {

    private val w = 1280
    private val h = 2772
    private val density = 3.0f
    private val config = EdgeConfig(
        masterEnabled = true,
        triggerDistancePercent = 13f, // 166.4px on 1280px wide screen
        diagonalAngleDeg = 32f,
        disableInLandscape = true,
        leftHandle = HandleConfig(
            enabled = true,
            widthDp = 20f,
            heightPercent = 50f,
            positionPercent = 60f,
            alpha = 0f,
            straightAction = EdgeAction.BACK,
            diagonalUpAction = EdgeAction.PREVIOUS_APP,
            diagonalDownAction = EdgeAction.NOTIFICATIONS,
        ),
        rightHandle = HandleConfig(
            enabled = true,
            widthDp = 20f,
            heightPercent = 50f,
            positionPercent = 60f,
            alpha = 0f,
            straightAction = EdgeAction.BACK,
            diagonalUpAction = EdgeAction.RECENTS,
            diagonalDownAction = EdgeAction.CONTROL_CENTER,
        ),
    )

    private fun send(
        engine: GestureEngine,
        action: Int,
        x: Float,
        y: Float,
        landscape: Boolean = false,
        cfg: EdgeConfig = config,
        pointers: Int = 1,
        downTimeMs: Long = 0L,
        eventTimeMs: Long = 0L,
    ): GestureEvent = engine.onMotionEvent(
        action, pointers, x, y, w, h, density, landscape, cfg, downTimeMs, eventTimeMs
    )

    @Test
    fun rightEdge_straightSwipe_commitsBack() {
        val engine = GestureEngine()
        val startY = 1600f
        assertEquals(GestureEvent.None, send(engine, ACTION_DOWN, 1270f, startY))

        val startEv = send(engine, ACTION_MOVE, 1230f, startY)
        assertTrue(startEv is GestureEvent.PilferAndStart)
        startEv as GestureEvent.PilferAndStart
        assertEquals(EdgeSide.RIGHT, startEv.side)
        assertEquals(GestureDirection.STRAIGHT, startEv.direction)

        // 190px inward > 165px threshold
        val updateEv = send(engine, ACTION_MOVE, 1080f, startY) as GestureEvent.Update
        assertTrue(updateEv.armed)
        assertTrue(updateEv.justArmed)
        assertEquals(GestureDirection.STRAIGHT, updateEv.direction)

        val commitEv = send(engine, ACTION_UP, 1080f, startY)
        assertEquals(
            GestureEvent.Commit(EdgeSide.RIGHT, GestureDirection.STRAIGHT, EdgeAction.BACK, anchorX = 1270f, anchorY = 1600f),
            commitEv
        )
    }

    @Test
    fun rightEdge_diagonalUpAndDown_classifications() {
        val engineUp = GestureEngine()
        val startY = 1600f
        send(engineUp, ACTION_DOWN, 1272f, startY)
        val pUp = send(engineUp, ACTION_MOVE, 1180f, startY - 100f)
        assertTrue(pUp is GestureEvent.PilferAndStart)
        val uUp = send(engineUp, ACTION_MOVE, 1110f, startY - 180f) as GestureEvent.Update
        assertEquals(GestureDirection.DIAGONAL_UP, uUp.direction)
        assertTrue(uUp.armed)
        assertEquals(
            GestureEvent.Commit(EdgeSide.RIGHT, GestureDirection.DIAGONAL_UP, EdgeAction.RECENTS, anchorX = 1272f, anchorY = 1600f),
            send(engineUp, ACTION_UP, 1110f, startY - 180f)
        )

        val engineDown = GestureEngine()
        send(engineDown, ACTION_DOWN, 1272f, startY)
        send(engineDown, ACTION_MOVE, 1180f, startY + 100f)
        val uDown = send(engineDown, ACTION_MOVE, 1110f, startY + 180f) as GestureEvent.Update
        assertEquals(GestureDirection.DIAGONAL_DOWN, uDown.direction)
        assertTrue(uDown.armed)
        assertEquals(
            GestureEvent.Commit(EdgeSide.RIGHT, GestureDirection.DIAGONAL_DOWN, EdgeAction.CONTROL_CENTER, anchorX = 1272f, anchorY = 1600f),
            send(engineDown, ACTION_UP, 1110f, startY + 180f)
        )
    }

    @Test
    fun steepDiagonalSwipe_62deg_activatesAndCommitsWithoutRejection() {
        val engine = GestureEngine()
        val startY = 1600f
        send(engine, ACTION_DOWN, 1272f, startY)

        // ~62 degree upward arc: dx=24px (8dp), dy=-45px (15dp) -> activates cleanly
        val startEv = send(engine, ACTION_MOVE, 1248f, startY - 45f)
        assertTrue(startEv is GestureEvent.PilferAndStart)

        // Continue steep diagonal arc: dx=125px, dy=-230px -> effOffset = min(261, 125*1.45=181.25) > 165
        val updateEv = send(engine, ACTION_MOVE, 1147f, startY - 230f) as GestureEvent.Update
        assertEquals(GestureDirection.DIAGONAL_UP, updateEv.direction)
        assertTrue(updateEv.armed)

        assertEquals(
            GestureEvent.Commit(EdgeSide.RIGHT, GestureDirection.DIAGONAL_UP, EdgeAction.RECENTS, anchorX = 1272f, anchorY = 1600f),
            send(engine, ACTION_UP, 1147f, startY - 230f)
        )
    }

    @Test
    fun slightVerticalWobbleOnStraightSwipe_staysStraight() {
        val engine = GestureEngine()
        val startY = 1600f
        send(engine, ACTION_DOWN, 1270f, startY)
        val startEv = send(engine, ACTION_MOVE, 1240f, startY - 24f) as GestureEvent.PilferAndStart
        assertEquals(GestureDirection.STRAIGHT, startEv.direction)
    }

    @Test
    fun leftEdge_diagonalUp_commitsPreviousApp() {
        val engine = GestureEngine()
        val startY = 1600f
        send(engine, ACTION_DOWN, 12f, startY)
        val started = send(engine, ACTION_MOVE, 80f, startY - 80f)
        assertTrue(started is GestureEvent.PilferAndStart)
        assertEquals(EdgeSide.LEFT, (started as GestureEvent.PilferAndStart).side)

        val armed = send(engine, ACTION_MOVE, 180f, startY - 180f) as GestureEvent.Update
        assertTrue(armed.armed)

        assertEquals(
            GestureEvent.Commit(EdgeSide.LEFT, GestureDirection.DIAGONAL_UP, EdgeAction.PREVIOUS_APP, anchorX = 12f, anchorY = 1600f),
            send(engine, ACTION_UP, 180f, startY - 180f)
        )
    }

    @Test
    fun verticalEdgeScroll_isRejectedWithoutPilfer() {
        val engine = GestureEngine()
        val startY = 1600f
        send(engine, ACTION_DOWN, 1268f, startY)
        val move = send(engine, ACTION_MOVE, 1262f, startY - 70f)
        assertEquals(GestureEvent.None, move)
        assertFalse(engine.isTrackingOrActive())
        assertEquals(GestureEvent.None, send(engine, ACTION_MOVE, 1100f, startY - 80f))
    }

    @Test
    fun spatialCancel_straightSlideBackBelowThreshold_disarmsAndCanRearmSmoothly() {
        val engine = GestureEngine()
        val startY = 1600f
        send(engine, ACTION_DOWN, 1270f, startY)
        send(engine, ACTION_MOVE, 1220f, startY)

        // Arm at 180px inward (> 165px)
        val armed = send(engine, ACTION_MOVE, 1090f, startY) as GestureEvent.Update
        assertTrue(armed.armed)

        // Slide back below 165px (to 155px..120px over 10 frames) -> stays disarmed on every frame
        var x = 1115f
        repeat(10) {
            val frame = send(engine, ACTION_MOVE, x, startY) as GestureEvent.Update
            assertFalse("Must stay disarmed below threshold at x=$x", frame.armed)
            x += 3.5f
        }

        // Slide past threshold again (185px inward) -> re-arms immediately like HyperOS
        val rearmed = send(engine, ACTION_MOVE, 1085f, startY) as GestureEvent.Update
        assertTrue(rearmed.armed)

        // Slide back below 165px and release -> Cancel
        val disarmedAgain = send(engine, ACTION_MOVE, 1120f, startY) as GestureEvent.Update
        assertFalse(disarmedAgain.armed)
        assertEquals(GestureEvent.Cancel, send(engine, ACTION_UP, 1120f, startY))
    }

    @Test
    fun spatialCancel_diagonalPullBackTowardEdge_cancelsCleanly() {
        val engine = GestureEngine()
        val startY = 1600f
        send(engine, ACTION_DOWN, 1270f, startY)
        send(engine, ACTION_MOVE, 1210f, startY - 70f)
        val armed = send(engine, ACTION_MOVE, 1110f, startY - 180f) as GestureEvent.Update
        assertTrue(armed.armed)
        assertEquals(GestureDirection.DIAGONAL_UP, armed.direction)

        // Pull horizontally back toward edge (dx=90px -> effOffset = 90*1.45 = 130.5px <= 165px) while dy stays -180px
        val disarmed = send(engine, ACTION_MOVE, 1180f, startY - 180f) as GestureEvent.Update
        assertFalse(disarmed.armed)
        assertEquals(GestureEvent.Cancel, send(engine, ACTION_UP, 1180f, startY - 180f))
    }

    @Test
    fun fastFlick_triggersLikeHyperOS() {
        val engine = GestureEngine()
        val startY = 1600f
        send(engine, ACTION_DOWN, 1270f, startY, downTimeMs = 1000L, eventTimeMs = 1000L)
        send(engine, ACTION_MOVE, 1230f, startY, downTimeMs = 1000L, eventTimeMs = 1015L)
        // Only 105px inward (< 165px), but total elapsed 35ms -> speed = 3.0 px/ms > 2.0
        val move = send(engine, ACTION_MOVE, 1165f, startY, downTimeMs = 1000L, eventTimeMs = 1030L) as GestureEvent.Update
        assertFalse(move.armed)

        assertEquals(
            GestureEvent.Commit(EdgeSide.RIGHT, GestureDirection.STRAIGHT, EdgeAction.BACK, anchorX = 1270f, anchorY = 1600f),
            send(engine, ACTION_UP, 1165f, startY, downTimeMs = 1000L, eventTimeMs = 1035L)
        )
    }

    @Test
    fun fastSwipeThenRetreat_doesNotFalseTriggerAsFlick() {
        val engine = GestureEngine()
        val startY = 1600f
        send(engine, ACTION_DOWN, 1270f, startY, downTimeMs = 1000L, eventTimeMs = 1000L)
        send(engine, ACTION_MOVE, 1230f, startY, downTimeMs = 1000L, eventTimeMs = 1010L)
        send(engine, ACTION_MOVE, 1120f, startY, downTimeMs = 1000L, eventTimeMs = 1025L) // peak 150px
        // Retreat 40px back to 110px -> retreating guard blocks fast-flick trigger
        send(engine, ACTION_MOVE, 1160f, startY, downTimeMs = 1000L, eventTimeMs = 1040L)

        assertEquals(
            GestureEvent.Cancel,
            send(engine, ACTION_UP, 1160f, startY, downTimeMs = 1000L, eventTimeMs = 1045L)
        )
    }

    @Test
    fun ignoresOutOfXBounds_landscape_andMasterDisabled() {
        val engine = GestureEngine()
        // The X band is the gate now; the vertical span no longer limits the hit.
        send(engine, ACTION_DOWN, 1100f, 150f)
        assertEquals(GestureEvent.None, send(engine, ACTION_MOVE, 900f, 150f))

        send(engine, ACTION_DOWN, 1270f, 1600f, landscape = true)
        assertEquals(GestureEvent.None, send(engine, ACTION_MOVE, 1080f, 1600f, landscape = true))

        val disabledCfg = config.copy(masterEnabled = false)
        send(engine, ACTION_DOWN, 1270f, 1600f, cfg = disabledCfg)
        assertEquals(GestureEvent.None, send(engine, ACTION_MOVE, 1080f, 1600f, cfg = disabledCfg))
    }

    @Test
    fun cancelAction_resetsActiveGesture() {
        val engine = GestureEngine()
        send(engine, ACTION_DOWN, 1270f, 1600f)
        assertTrue(send(engine, ACTION_MOVE, 1220f, 1600f) is GestureEvent.PilferAndStart)
        assertEquals(GestureEvent.Cancel, send(engine, ACTION_CANCEL, 1220f, 1600f))
        assertFalse(engine.isTrackingOrActive())
    }

    @Test
    fun longSwipe_whenEnabledAndAssigned_entersLongAndCommitsLongAction() {
        val longCfg = config.copy(
            longSwipeEnabled = true,
            longSwipeDistancePercent = 65f, // 832px on 1280px screen (past half screen)
            rightHandle = config.rightHandle.copy(
                longStraightAction = EdgeAction.SPLIT_SCREEN,
            ),
        )
        val engine = GestureEngine()
        val startY = 1600f
        send(engine, ACTION_DOWN, 1270f, startY, cfg = longCfg)
        send(engine, ACTION_MOVE, 1220f, startY, cfg = longCfg)

        // Short threshold (166.4px) -> arms SHORT
        val shortArm = send(engine, ACTION_MOVE, 1080f, startY, cfg = longCfg) as GestureEvent.Update
        assertTrue(shortArm.armed)
        assertEquals(SwipeLength.SHORT, shortArm.swipeLength)
        assertFalse(shortArm.justEnteredLong)
        assertEquals(EdgeAction.BACK, shortArm.action)

        // Past Long threshold (840px inward -> x = 430) -> enters LONG
        val longArm = send(engine, ACTION_MOVE, 430f, startY, cfg = longCfg) as GestureEvent.Update
        assertTrue(longArm.armed)
        assertEquals(SwipeLength.LONG, longArm.swipeLength)
        assertTrue(longArm.justEnteredLong)
        assertEquals(EdgeAction.SPLIT_SCREEN, longArm.action)

        assertEquals(
            GestureEvent.Commit(EdgeSide.RIGHT, GestureDirection.STRAIGHT, EdgeAction.SPLIT_SCREEN, null, SwipeLength.LONG, anchorX = 1270f, anchorY = 1600f),
            send(engine, ACTION_UP, 430f, startY, cfg = longCfg),
        )
    }

    @Test
    fun taskSwitchAction_onlyExistsInLongSwipe() {
        val longCfg = config.copy(
            longSwipeEnabled = true,
            longSwipeDistancePercent = 30f,
            rightHandle = config.rightHandle.copy(
                straightAction = EdgeAction.TASK_SWITCH, // invalid short slot must be ignored
                longStraightAction = EdgeAction.TASK_SWITCH,
            ),
        )
        val engine = GestureEngine()
        val startY = 1600f
        send(engine, ACTION_DOWN, 1270f, startY, cfg = longCfg)
        send(engine, ACTION_MOVE, 1220f, startY, cfg = longCfg)

        val shortUpdate = send(engine, ACTION_MOVE, 1080f, startY, cfg = longCfg) as GestureEvent.Update
        assertTrue(shortUpdate.armed)
        assertEquals(SwipeLength.SHORT, shortUpdate.swipeLength)
        assertEquals(EdgeAction.NONE, shortUpdate.action)

        // Past the long threshold the action becomes selectable.
        val longUpdate = send(engine, ACTION_MOVE, 800f, startY, cfg = longCfg) as GestureEvent.Update
        assertEquals(SwipeLength.LONG, longUpdate.swipeLength)
        assertEquals(EdgeAction.TASK_SWITCH, longUpdate.action)

        assertEquals(
            GestureEvent.Commit(
                EdgeSide.RIGHT,
                GestureDirection.STRAIGHT,
                EdgeAction.TASK_SWITCH,
                null,
                SwipeLength.LONG,
                anchorX = 1270f,
                anchorY = 1600f,
            ),
            send(engine, ACTION_UP, 800f, startY, cfg = longCfg),
        )
    }

    @Test
    fun longSwipe_pullBackToShort_revertsAndCommitsShortAction() {
        val longCfg = config.copy(
            longSwipeEnabled = true,
            longSwipeDistancePercent = 30f, // enter 384px, exit 352px (2.5% hysteresis)
            rightHandle = config.rightHandle.copy(
                longStraightAction = EdgeAction.SPLIT_SCREEN,
            ),
        )
        val engine = GestureEngine()
        val startY = 1600f
        send(engine, ACTION_DOWN, 1270f, startY, cfg = longCfg)
        send(engine, ACTION_MOVE, 1220f, startY, cfg = longCfg)
        val enteredLong = send(engine, ACTION_MOVE, 870f, startY, cfg = longCfg) as GestureEvent.Update
        assertEquals(SwipeLength.LONG, enteredLong.swipeLength)

        // Inside hysteresis band (360px inward -> x = 910) -> stays LONG
        val hysteresisHold = send(engine, ACTION_MOVE, 910f, startY, cfg = longCfg) as GestureEvent.Update
        assertEquals(SwipeLength.LONG, hysteresisHold.swipeLength)

        // Retreat to 250px inward (x = 1020, still > 166.4px short) -> cleanly reverts to SHORT
        val revertedShort = send(engine, ACTION_MOVE, 1020f, startY, cfg = longCfg) as GestureEvent.Update
        assertEquals(SwipeLength.SHORT, revertedShort.swipeLength)
        assertEquals(EdgeAction.BACK, revertedShort.action)

        assertEquals(
            GestureEvent.Commit(EdgeSide.RIGHT, GestureDirection.STRAIGHT, EdgeAction.BACK, null, SwipeLength.SHORT, anchorX = 1270f, anchorY = 1600f),
            send(engine, ACTION_UP, 1020f, startY, cfg = longCfg),
        )
    }

    @Test
    fun largeTriggerDistance_preventsShortFastFlickBypass() {
        val longTriggerCfg = config.copy(triggerDistancePercent = 40f) // 512px threshold, min flick 60% = 307px
        val engine = GestureEngine()
        val startY = 1600f
        send(engine, ACTION_DOWN, 1270f, startY, cfg = longTriggerCfg, downTimeMs = 1000L, eventTimeMs = 1000L)
        send(engine, ACTION_MOVE, 1230f, startY, cfg = longTriggerCfg, downTimeMs = 1000L, eventTimeMs = 1010L)
        // 105px (35dp) fast flick -> below 307px minFlickPx -> must cancel cleanly
        send(engine, ACTION_MOVE, 1165f, startY, cfg = longTriggerCfg, downTimeMs = 1000L, eventTimeMs = 1030L)
        assertEquals(
            GestureEvent.Cancel,
            send(engine, ACTION_UP, 1165f, startY, cfg = longTriggerCfg, downTimeMs = 1000L, eventTimeMs = 1035L),
        )
    }

    @Test
    fun longSwipe_whenDisabledOrUnassigned_staysShort() {
        val disabledLongCfg = config.copy(
            longSwipeEnabled = false,
            longSwipeDistancePercent = 30f,
            rightHandle = config.rightHandle.copy(longStraightAction = EdgeAction.SPLIT_SCREEN),
        )
        val engine1 = GestureEngine()
        send(engine1, ACTION_DOWN, 1270f, 1600f, cfg = disabledLongCfg)
        send(engine1, ACTION_MOVE, 1220f, 1600f, cfg = disabledLongCfg)
        val deepDisabled = send(engine1, ACTION_MOVE, 800f, 1600f, cfg = disabledLongCfg) as GestureEvent.Update
        assertEquals(SwipeLength.SHORT, deepDisabled.swipeLength)
        assertFalse(deepDisabled.justEnteredLong)

        // Enabled globally, but DIAGONAL_UP long action is NONE -> stays SHORT
        val unassignedDirCfg = config.copy(
            longSwipeEnabled = true,
            longSwipeDistancePercent = 30f,
            rightHandle = config.rightHandle.copy(longDiagonalUpAction = EdgeAction.NONE),
        )
        val engine2 = GestureEngine()
        send(engine2, ACTION_DOWN, 1270f, 1600f, cfg = unassignedDirCfg)
        send(engine2, ACTION_MOVE, 1200f, 1520f, cfg = unassignedDirCfg)
        val deepUnassigned = send(engine2, ACTION_MOVE, 800f, 1230f, cfg = unassignedDirCfg) as GestureEvent.Update
        assertEquals(GestureDirection.DIAGONAL_UP, deepUnassigned.direction)
        assertEquals(SwipeLength.SHORT, deepUnassigned.swipeLength)
    }

    @Test
    fun longSwipe_fastFlick_alwaysCommitsShort() {
        val longCfg = config.copy(
            longSwipeEnabled = true,
            longSwipeDistancePercent = 30f,
            rightHandle = config.rightHandle.copy(longStraightAction = EdgeAction.SPLIT_SCREEN),
        )
        val engine = GestureEngine()
        val startY = 1600f
        send(engine, ACTION_DOWN, 1270f, startY, cfg = longCfg, downTimeMs = 1000L, eventTimeMs = 1000L)
        send(engine, ACTION_MOVE, 1230f, startY, cfg = longCfg, downTimeMs = 1000L, eventTimeMs = 1015L)
        // 110px inward (< 166.4px) in 35ms -> fast flick
        send(engine, ACTION_MOVE, 1160f, startY, cfg = longCfg, downTimeMs = 1000L, eventTimeMs = 1030L)
        assertEquals(
            GestureEvent.Commit(EdgeSide.RIGHT, GestureDirection.STRAIGHT, EdgeAction.BACK, null, SwipeLength.SHORT, anchorX = 1270f, anchorY = 1600f),
            send(engine, ACTION_UP, 1160f, startY, cfg = longCfg, downTimeMs = 1000L, eventTimeMs = 1035L),
        )
    }

    @Test
    fun highDiagonalAngle_past45Deg_classifiesStraightAndSteepDiagonalCleanly() {
        val steepCfg = config.copy(diagonalAngleDeg = 58f)
        val engine = GestureEngine()
        val startY = 1600f
        send(engine, ACTION_DOWN, 1270f, startY, cfg = steepCfg)

        // ~49.4 degrees (dx=60, dy=-70) -> still inside 58 deg -> stays STRAIGHT
        val midStraight = send(engine, ACTION_MOVE, 1210f, startY - 70f, cfg = steepCfg) as GestureEvent.PilferAndStart
        assertEquals(GestureDirection.STRAIGHT, midStraight.direction)

        // ~68.2 degrees (dx=100, dy=-250) -> past 58 deg -> DIAGONAL_UP & armed (effOffset = min(269, 145) wait -> use dx=130, dy=-320 -> effOffset = 188.5 > 166.4)
        val diagArm = send(engine, ACTION_MOVE, 1140f, startY - 320f, cfg = steepCfg) as GestureEvent.Update
        assertEquals(GestureDirection.DIAGONAL_UP, diagArm.direction)
        assertTrue(diagArm.armed)
    }
}
