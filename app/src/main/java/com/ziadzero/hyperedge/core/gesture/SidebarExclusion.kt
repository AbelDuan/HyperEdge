package com.ziadzero.hyperedge.core.gesture

import com.ziadzero.hyperedge.core.model.EdgeSide
import org.json.JSONArray

data class SidebarRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

/**
 * Pure-Kotlin parser and hit-test helper for HyperOS's live `Settings.Secure["sidebar_bounds"]`
 * JSON array (e.g. `[{"l":0,"t":1325,"r":10,"b":1535}]`), ensuring the HyperOS Sidebar pill
 * retains priority over HyperEdge handles in its edge region.
 */
object SidebarExclusion {

    const val VERTICAL_PADDING_DP = 22f

    fun parseBoundsJson(raw: String?): List<SidebarRect> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val result = ArrayList<SidebarRect>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val left = obj.optInt("l", 0)
                val top = obj.optInt("t", 0)
                val right = obj.optInt("r", 0)
                val bottom = obj.optInt("b", 0)
                if (bottom > top && right > left) {
                    result.add(SidebarRect(left, top, right, bottom))
                }
            }
            result
        }.getOrElse { emptyList() }
    }

    fun isSideYInSidebarZone(
        side: EdgeSide,
        y: Float,
        screenWidthPx: Int,
        density: Float,
        rects: List<SidebarRect>,
    ): Boolean {
        if (rects.isEmpty() || screenWidthPx <= 0) return false
        val padPx = VERTICAL_PADDING_DP * density
        val halfW = screenWidthPx / 2f
        return rects.any { r ->
            val rectSide = if ((r.left + r.right) / 2f < halfW) EdgeSide.LEFT else EdgeSide.RIGHT
            rectSide == side && y >= (r.top - padPx) && y <= (r.bottom + padPx)
        }
    }

    fun isPointInSidebarZone(
        x: Float,
        y: Float,
        screenWidthPx: Int,
        density: Float,
        rects: List<SidebarRect>,
    ): Boolean {
        if (rects.isEmpty() || screenWidthPx <= 0) return false
        val side = if (x < screenWidthPx / 2f) EdgeSide.LEFT else EdgeSide.RIGHT
        return isSideYInSidebarZone(side, y, screenWidthPx, density, rects)
    }
}
