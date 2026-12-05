package com.ziadzero.hyperedge.core.gesture

import com.ziadzero.hyperedge.core.config.HandleConfig
import com.ziadzero.hyperedge.core.model.EdgeSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StubRegionCalculatorTest {

    private val density = 3.25f
    private val screenH = 2772
    private val nativeWidth = 62
    private val nativeTop = 304
    private val nativeBottom = 2693

    @Test
    fun inactiveStates_preserveNativeWidthAndSingleNativeRect() {
        val wideHandle = HandleConfig(enabled = true, widthDp = 36f, heightPercent = 48f, positionPercent = 62f)

        // Master disabled
        assertEquals(
            nativeWidth,
            StubRegionCalculator.computeDesiredWindowWidthPx(nativeWidth, wideHandle, false, false, true, density)
        )
        assertEquals(
            listOf(IntRect(0, nativeTop, nativeWidth, nativeBottom)),
            StubRegionCalculator.computeTouchableRects(
                EdgeSide.LEFT, 0, nativeWidth, screenH, nativeWidth, nativeTop, nativeBottom,
                wideHandle, false, false, true, density
            )
        )

        // Handle disabled on RIGHT edge
        val disabledHandle = wideHandle.copy(enabled = false)
        assertEquals(
            nativeWidth,
            StubRegionCalculator.computeDesiredWindowWidthPx(nativeWidth, disabledHandle, true, false, true, density)
        )
        assertEquals(
            listOf(IntRect(1218, nativeTop, 1280, nativeBottom)),
            StubRegionCalculator.computeTouchableRects(
                EdgeSide.RIGHT, 1218, nativeWidth, screenH, nativeWidth, nativeTop, nativeBottom,
                disabledHandle, true, false, true, density
            )
        )

        // Disabled in landscape
        assertFalse(StubRegionCalculator.isHyperEdgeActiveOnSide(wideHandle, true, isLandscape = true, disableInLandscape = true))
        assertTrue(StubRegionCalculator.isHyperEdgeActiveOnSide(wideHandle, true, isLandscape = true, disableInLandscape = false))
        assertEquals(
            nativeWidth,
            StubRegionCalculator.computeDesiredWindowWidthPx(nativeWidth, wideHandle, true, true, true, density)
        )
    }

    @Test
    fun handleWiderThanNative_widensWindowAndSplitsIntoThreeSlicesOnLeftAndRight() {
        // 36dp * 3.25 = 117px > 62px
        val wideHandle = HandleConfig(enabled = true, widthDp = 36f, heightPercent = 48f, positionPercent = 62f)
        val desiredW = StubRegionCalculator.computeDesiredWindowWidthPx(
            nativeWidth, wideHandle, masterEnabled = true, isLandscape = false, disableInLandscape = true, density = density
        )
        assertEquals(117, desiredW)

        val (hTopF, hBottomF) = wideHandle.computeVerticalBoundsPx(screenH)
        val hTop = kotlin.math.round(hTopF).toInt()
        val hBottom = kotlin.math.round(hBottomF).toInt()

        // LEFT edge (windowLeft = 0, windowWidth = 117)
        val leftRects = StubRegionCalculator.computeTouchableRects(
            EdgeSide.LEFT, 0, desiredW, screenH, nativeWidth, nativeTop, nativeBottom,
            wideHandle, true, false, true, density
        )
        assertEquals(
            listOf(
                IntRect(0, nativeTop, 62, hTop),
                IntRect(0, hTop, 117, hBottom),
                IntRect(0, hBottom, 62, nativeBottom),
            ),
            leftRects
        )

        // RIGHT edge (windowLeft = 1280 - 117 = 1163, windowWidth = 117)
        val rightRects = StubRegionCalculator.computeTouchableRects(
            EdgeSide.RIGHT, 1163, desiredW, screenH, nativeWidth, nativeTop, nativeBottom,
            wideHandle, true, false, true, density
        )
        assertEquals(
            listOf(
                IntRect(1218, nativeTop, 1280, hTop),
                IntRect(1163, hTop, 1280, hBottom),
                IntRect(1218, hBottom, 1280, nativeBottom),
            ),
            rightRects
        )
    }

    @Test
    fun handleNarrowerThanNative_keepsNativeWindowWidthAndShrinksMiddleSlice() {
        // 12dp * 3.25 = 39px < 62px
        val narrowHandle = HandleConfig(enabled = true, widthDp = 12f, heightPercent = 48f, positionPercent = 62f)
        val desiredW = StubRegionCalculator.computeDesiredWindowWidthPx(
            nativeWidth, narrowHandle, masterEnabled = true, isLandscape = false, disableInLandscape = true, density = density
        )
        assertEquals(nativeWidth, desiredW)

        val (hTopF, hBottomF) = narrowHandle.computeVerticalBoundsPx(screenH)
        val hTop = kotlin.math.round(hTopF).toInt()
        val hBottom = kotlin.math.round(hBottomF).toInt()

        val leftRects = StubRegionCalculator.computeTouchableRects(
            EdgeSide.LEFT, 0, desiredW, screenH, nativeWidth, nativeTop, nativeBottom,
            narrowHandle, true, false, true, density
        )
        assertEquals(
            listOf(
                IntRect(0, nativeTop, 62, hTop),
                IntRect(0, hTop, 39, hBottom),
                IntRect(0, hBottom, 62, nativeBottom),
            ),
            leftRects
        )

        val rightRects = StubRegionCalculator.computeTouchableRects(
            EdgeSide.RIGHT, 1218, desiredW, screenH, nativeWidth, nativeTop, nativeBottom,
            narrowHandle, true, false, true, density
        )
        assertEquals(
            listOf(
                IntRect(1218, nativeTop, 1280, hTop),
                IntRect(1241, hTop, 1280, hBottom),
                IntRect(1218, hBottom, 1280, nativeBottom),
            ),
            rightRects
        )
    }

    @Test
    fun handleExtendingAboveOrBelowNativeRegion_producesValidTwoRectUnion() {
        // High handle: extends above nativeTop (304px)
        val topHandle = HandleConfig(enabled = true, widthDp = 24f, heightPercent = 30f, positionPercent = 18f)
        val (topF1, botF1) = topHandle.computeVerticalBoundsPx(screenH)
        val hTop1 = kotlin.math.round(topF1).toInt()
        val hBot1 = kotlin.math.round(botF1).toInt()
        assertTrue(hTop1 < nativeTop)

        val desiredW1 = StubRegionCalculator.computeDesiredWindowWidthPx(
            nativeWidth, topHandle, true, false, true, density
        )
        assertEquals(78, desiredW1)
        val topRects = StubRegionCalculator.computeTouchableRects(
            EdgeSide.LEFT, 0, desiredW1, screenH, nativeWidth, nativeTop, nativeBottom,
            topHandle, true, false, true, density
        )
        assertEquals(
            listOf(
                IntRect(0, hTop1, 78, hBot1),
                IntRect(0, hBot1, 62, nativeBottom),
            ),
            topRects
        )

        // Low handle: extends below nativeBottom (2693px)
        val bottomHandle = HandleConfig(enabled = true, widthDp = 24f, heightPercent = 30f, positionPercent = 85f)
        val (topF2, botF2) = bottomHandle.computeVerticalBoundsPx(screenH)
        val hTop2 = kotlin.math.round(topF2).toInt()
        val hBot2 = kotlin.math.round(botF2).toInt()
        assertTrue(hBot2 > nativeBottom)

        val lowRects = StubRegionCalculator.computeTouchableRects(
            EdgeSide.RIGHT, 1280 - desiredW1, desiredW1, screenH, nativeWidth, nativeTop, nativeBottom,
            bottomHandle, true, false, true, density
        )
        assertEquals(
            listOf(
                IntRect(1218, nativeTop, 1280, hTop2),
                IntRect(1202, hTop2, 1280, hBot2),
            ),
            lowRects
        )
    }
}
