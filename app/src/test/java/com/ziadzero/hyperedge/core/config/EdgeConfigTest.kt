package com.ziadzero.hyperedge.core.config

import com.ziadzero.hyperedge.core.model.EdgeAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeConfigTest {

    @Test
    fun jsonRoundTrip_preservesAllFields() {
        val original = EdgeConfig(
            masterEnabled = false,
            triggerDistanceDp = 64f,
            diagonalAngleDeg = 32f,
            hapticEnabled = false,
            disableInLandscape = false,
            showActionBadge = false,
            leftHandle = HandleConfig(
                enabled = false,
                widthDp = 30f,
                heightPercent = 55f,
                positionPercent = 70f,
                alpha = 0.4f,
                straightAction = EdgeAction.HOME,
                diagonalUpAction = EdgeAction.FLOATING_WINDOW,
                diagonalDownAction = EdgeAction.SCREENSHOT,
            ),
            rightHandle = HandleConfig(
                enabled = true,
                widthDp = 22f,
                heightPercent = 40f,
                positionPercent = 58f,
                alpha = 0.25f,
                straightAction = EdgeAction.BACK,
                diagonalUpAction = EdgeAction.ONE_HANDED,
                diagonalDownAction = EdgeAction.SCREEN_OFF,
            ),
        )

        val decoded = EdgeConfig.fromJson(original.toJson())
        assertEquals(original, decoded)
    }

    @Test
    fun verticalBounds_areClampedInsideScreen() {
        val bottomEdge = HandleConfig(heightPercent = 40f, positionPercent = 95f)
        val (top, bottom) = bottomEdge.computeVerticalBoundsPx(2000)
        assertTrue(top >= 0f)
        assertEquals(2000f, bottom, 0.01f)
        assertEquals(800f, bottom - top, 0.01f)

        val topEdge = HandleConfig(heightPercent = 40f, positionPercent = 5f)
        val (top2, bottom2) = topEdge.computeVerticalBoundsPx(2000)
        assertEquals(0f, top2, 0.01f)
        assertEquals(800f, bottom2, 0.01f)
    }

    @Test
    fun invalidJson_fallsBackToDefaults() {
        assertEquals(EdgeConfig(), EdgeConfig.fromJson("not-json"))
        assertEquals(EdgeConfig(), EdgeConfig.fromJson(null))
    }
}
