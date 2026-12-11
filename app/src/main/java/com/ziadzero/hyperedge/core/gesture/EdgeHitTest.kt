package com.ziadzero.hyperedge.core.gesture

import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.model.EdgeSide

/**
 * Pure-Kotlin handle bounds hit-testing shared by [GestureEngine] and both native gesture hosts
 * (Launcher `GestureStubView` on HyperOS 1–3 and SystemUI `type=2027` window on HyperOS 4+).
 *
 * Future extension point: per-app blacklist/override policies can pass either a pre-resolved
 * per-app [EdgeConfig] or set `extraBlocked = true` at `ACTION_DOWN`.
 */
object EdgeHitTest {

    fun isPointInHandle(
        side: EdgeSide,
        x: Float,
        y: Float,
        screenWidthPx: Int,
        screenHeightPx: Int,
        density: Float,
        config: EdgeConfig,
    ): Boolean {
        if (screenWidthPx <= 0 || screenHeightPx <= 0 || density <= 0f) return false
        val handle = config.handleFor(side)
        if (!handle.enabled) return false

        val widthPx = handle.widthDp * density
        val xMatch = when (side) {
            EdgeSide.LEFT -> x in 0f..widthPx
            EdgeSide.RIGHT -> x in (screenWidthPx - widthPx)..screenWidthPx.toFloat()
        }
        if (!xMatch) return false

        // The handle rectangle is a visual anchor, not a hit gate: the whole edge is grabbable.
        // Gating on the handle's vertical span dropped every swipe that started near the bottom
        // or top - most visibly on a landscape panel, where the span shrank to 48% of a much
        // shorter side while the finger still started low.
        return y in 0f..screenHeightPx.toFloat()
    }

    fun isPointInActiveHandle(
        side: EdgeSide?,
        x: Float,
        y: Float,
        screenWidthPx: Int,
        screenHeightPx: Int,
        density: Float,
        isLandscape: Boolean,
        config: EdgeConfig,
        extraBlocked: Boolean = false,
    ): Boolean {
        if (side == null || extraBlocked) return false
        if (!StubRegionCalculator.isHyperEdgeActiveOnSide(
                handle = config.handleFor(side),
                masterEnabled = config.masterEnabled,
                isLandscape = isLandscape,
                disableInLandscape = config.disableInLandscape,
            )
        ) {
            return false
        }
        return isPointInHandle(
            side = side,
            x = x,
            y = y,
            screenWidthPx = screenWidthPx,
            screenHeightPx = screenHeightPx,
            density = density,
            config = config,
        )
    }
}
