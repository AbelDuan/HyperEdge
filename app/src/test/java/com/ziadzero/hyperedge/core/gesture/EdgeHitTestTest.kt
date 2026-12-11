package com.ziadzero.hyperedge.core.gesture

import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.config.HandleConfig
import com.ziadzero.hyperedge.core.model.EdgeSide
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeHitTestTest {

    private val screenW = 1080
    private val screenH = 2400
    private val density = 3.0f

    private fun testConfig(
        masterEnabled: Boolean = true,
        disableInLandscape: Boolean = true,
        leftEnabled: Boolean = true,
        rightEnabled: Boolean = true,
    ) = EdgeConfig(
        masterEnabled = masterEnabled,
        disableInLandscape = disableInLandscape,
        leftHandle = HandleConfig(enabled = leftEnabled, widthDp = 24f, heightPercent = 50f, positionPercent = 50f),
        rightHandle = HandleConfig(enabled = rightEnabled, widthDp = 24f, heightPercent = 50f, positionPercent = 50f),
    )

    @Test
    fun leftAndRightInsideBoundsMatch() {
        val cfg = testConfig()
        // 50% height centered at 50% -> y in [600f, 1800f]; 24dp * 3 = 72px
        assertTrue(EdgeHitTest.isPointInHandle(EdgeSide.LEFT, 36f, 1200f, screenW, screenH, density, cfg))
        assertTrue(EdgeHitTest.isPointInHandle(EdgeSide.RIGHT, 1044f, 1200f, screenW, screenH, density, cfg))
    }

    @Test
    fun outsideXorYReturnsFalse() {
        val cfg = testConfig()
        assertFalse(EdgeHitTest.isPointInHandle(EdgeSide.LEFT, 80f, 1200f, screenW, screenH, density, cfg))
        assertFalse(EdgeHitTest.isPointInHandle(EdgeSide.RIGHT, 1000f, 1200f, screenW, screenH, density, cfg))
        // The whole edge is grabbable; only the X band limits the hit.
        assertTrue(EdgeHitTest.isPointInHandle(EdgeSide.RIGHT, 1050f, 590f, screenW, screenH, density, cfg))
        assertTrue(EdgeHitTest.isPointInHandle(EdgeSide.RIGHT, 1050f, 1810f, screenW, screenH, density, cfg))
        assertFalse(EdgeHitTest.isPointInHandle(EdgeSide.RIGHT, 1050f, -40f, screenW, screenH, density, cfg))
    }

    @Test
    fun disabledHandleOrMasterBlocksHit() {
        assertFalse(
            EdgeHitTest.isPointInActiveHandle(
                side = EdgeSide.LEFT,
                x = 20f,
                y = 1200f,
                screenWidthPx = screenW,
                screenHeightPx = screenH,
                density = density,
                isLandscape = false,
                config = testConfig(leftEnabled = false),
            )
        )
        assertFalse(
            EdgeHitTest.isPointInActiveHandle(
                side = EdgeSide.RIGHT,
                x = 1060f,
                y = 1200f,
                screenWidthPx = screenW,
                screenHeightPx = screenH,
                density = density,
                isLandscape = false,
                config = testConfig(masterEnabled = false),
            )
        )
    }

    @Test
    fun landscapePolicyRespected() {
        assertFalse(
            EdgeHitTest.isPointInActiveHandle(
                side = EdgeSide.RIGHT,
                x = 1060f,
                y = 1200f,
                screenWidthPx = screenW,
                screenHeightPx = screenH,
                density = density,
                isLandscape = true,
                config = testConfig(disableInLandscape = true),
            )
        )
        assertTrue(
            EdgeHitTest.isPointInActiveHandle(
                side = EdgeSide.RIGHT,
                x = 1060f,
                y = 1200f,
                screenWidthPx = screenW,
                screenHeightPx = screenH,
                density = density,
                isLandscape = true,
                config = testConfig(disableInLandscape = false),
            )
        )
    }

    @Test
    fun extraBlockedAndInvalidInputsReturnFalse() {
        val cfg = testConfig()
        assertFalse(
            EdgeHitTest.isPointInActiveHandle(
                side = EdgeSide.RIGHT,
                x = 1060f,
                y = 1200f,
                screenWidthPx = screenW,
                screenHeightPx = screenH,
                density = density,
                isLandscape = false,
                config = cfg,
                extraBlocked = true,
            )
        )
        assertFalse(EdgeHitTest.isPointInActiveHandle(null, 1060f, 1200f, screenW, screenH, density, false, cfg))
        assertFalse(EdgeHitTest.isPointInHandle(EdgeSide.LEFT, 10f, 100f, 0, screenH, density, cfg))
        assertFalse(EdgeHitTest.isPointInHandle(EdgeSide.LEFT, 10f, 100f, screenW, 0, density, cfg))
        assertFalse(EdgeHitTest.isPointInHandle(EdgeSide.LEFT, 10f, 100f, screenW, screenH, 0f, cfg))
    }
}
