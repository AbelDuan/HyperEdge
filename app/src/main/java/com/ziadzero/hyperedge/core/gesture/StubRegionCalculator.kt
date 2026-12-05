package com.ziadzero.hyperedge.core.gesture

import com.ziadzero.hyperedge.core.config.HandleConfig
import com.ziadzero.hyperedge.core.model.EdgeSide
import kotlin.math.roundToInt

data class IntRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

/**
 * Pure-Kotlin helper computing `GestureStubView` window widths and composite `TouchableRegion`
 * rectangles so HyperEdge's configured handle bounds merge cleanly with HyperOS's native back
 * zone without losing Z-order priority or `SystemGestureExclusionListener` handling.
 */
object StubRegionCalculator {

    fun isHyperEdgeActiveOnSide(
        handle: HandleConfig,
        masterEnabled: Boolean,
        isLandscape: Boolean,
        disableInLandscape: Boolean,
    ): Boolean = masterEnabled && handle.enabled && !(isLandscape && disableInLandscape)

    fun computeDesiredWindowWidthPx(
        nativeStubWidthPx: Int,
        handle: HandleConfig,
        masterEnabled: Boolean,
        isLandscape: Boolean,
        disableInLandscape: Boolean,
        density: Float,
    ): Int {
        val native = nativeStubWidthPx.coerceAtLeast(1)
        if (!isHyperEdgeActiveOnSide(handle, masterEnabled, isLandscape, disableInLandscape)) {
            return native
        }
        val handleW = (handle.widthDp * density).roundToInt().coerceAtLeast(1)
        return maxOf(native, handleW)
    }

    fun computeTouchableRects(
        side: EdgeSide,
        windowLeft: Int,
        windowWidth: Int,
        screenHeight: Int,
        nativeStubWidthPx: Int,
        nativeTop: Int,
        nativeBottom: Int,
        handle: HandleConfig,
        masterEnabled: Boolean,
        isLandscape: Boolean,
        disableInLandscape: Boolean,
        density: Float,
    ): List<IntRect> {
        if (windowWidth <= 0 || screenHeight <= 0) return emptyList()

        fun edgeXRange(w: Int): Pair<Int, Int> {
            val clampedW = w.coerceIn(1, windowWidth)
            return when (side) {
                EdgeSide.LEFT -> windowLeft to (windowLeft + clampedW)
                EdgeSide.RIGHT -> (windowLeft + windowWidth - clampedW) to (windowLeft + windowWidth)
            }
        }

        val (natL, natR) = edgeXRange(nativeStubWidthPx)
        val natT = nativeTop.coerceIn(0, screenHeight)
        val natB = nativeBottom.coerceIn(natT, screenHeight)

        if (!isHyperEdgeActiveOnSide(handle, masterEnabled, isLandscape, disableInLandscape)) {
            return if (natB > natT) listOf(IntRect(natL, natT, natR, natB)) else emptyList()
        }

        val (topF, bottomF) = handle.computeVerticalBoundsPx(screenHeight)
        val hT = topF.roundToInt().coerceIn(0, screenHeight)
        val hB = bottomF.roundToInt().coerceIn(hT, screenHeight)
        val handleW = (handle.widthDp * density).roundToInt().coerceAtLeast(1)
        val (hL, hR) = edgeXRange(handleW)

        val rects = ArrayList<IntRect>(3)
        val upperBottom = minOf(natB, hT)
        if (natT < upperBottom) {
            rects.add(IntRect(natL, natT, natR, upperBottom))
        }
        if (hB > hT) {
            rects.add(IntRect(hL, hT, hR, hB))
        }
        val lowerTop = maxOf(natT, hB)
        if (lowerTop < natB) {
            rects.add(IntRect(natL, lowerTop, natR, natB))
        }
        return rects
    }
}
