package com.ziadzero.hyperedge.core.gesture

import com.ziadzero.hyperedge.core.config.HandleConfig
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.gesture.GestureEngine.Companion.ACTION_CANCEL
import com.ziadzero.hyperedge.core.gesture.GestureEngine.Companion.ACTION_DOWN
import com.ziadzero.hyperedge.core.gesture.GestureEngine.Companion.ACTION_MOVE
import com.ziadzero.hyperedge.core.gesture.GestureEngine.Companion.ACTION_UP
import com.ziadzero.hyperedge.core.gesture.GestureEngine.GestureEvent
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.EdgeAction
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
        triggerDistanceDp = 55f, // 165px @ 3.0f (mirrors HyperOS 180px @ 520dpi)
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
            GestureEvent.Commit(EdgeSide.RIGHT, GestureDirection.STRAIGHT, EdgeAction.BACK),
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
            GestureEvent.Commit(EdgeSide.RIGHT, GestureDirection.DIAGONAL_UP, EdgeAction.RECENTS),
            send(engineUp, ACTION_UP, 1110f, startY - 180f)
        )

        val engineDown = GestureEngine()
        send(engineDown, ACTION_DOWN, 1272f, startY)
        send(engineDown, ACTION_MOVE, 1180f, startY + 100f)
        val uDown = send(engineDown, ACTION_MOVE, 1110f, startY + 180f) as GestureEvent.Update
        assertEquals(GestureDirection.DIAGONAL_DOWN, uDown.direction)
        assertTrue(uDown.armed)
        assertEquals(
            GestureEvent.Commit(EdgeSide.RIGHT, GestureDirection.DIAGONAL_DOWN, EdgeAction.CONTROL_CENTER),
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
            GestureEvent.Commit(EdgeSide.RIGHT, GestureDirection.DIAGONAL_UP, EdgeAction.RECENTS),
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
            GestureEvent.Commit(EdgeSide.LEFT, GestureDirection.DIAGONAL_UP, EdgeAction.PREVIOUS_APP),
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
            GestureEvent.Commit(EdgeSide.RIGHT, GestureDirection.STRAIGHT, EdgeAction.BACK),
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
    fun ignoresOutOfYBounds_landscape_andMasterDisabled() {
        val engine = GestureEngine()
        send(engine, ACTION_DOWN, 1270f, 150f)
        assertEquals(GestureEvent.None, send(engine, ACTION_MOVE, 1080f, 150f))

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
}
