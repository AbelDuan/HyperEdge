package com.ziadzero.hyperedge.core.gesture

import com.ziadzero.hyperedge.core.model.EdgeSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SidebarExclusionTest {

    private val screenW = 1280
    private val density = 3.25f

    @Test
    fun parseLiveHyperOsSidebarJson() {
        val rects = SidebarExclusion.parseBoundsJson("""[{"l":0,"t":1325,"r":10,"b":1535}]""")
        assertEquals(listOf(SidebarRect(0, 1325, 10, 1535)), rects)
    }

    @Test
    fun parseHandlesEmptyMalformedAndDegenerateJson() {
        assertTrue(SidebarExclusion.parseBoundsJson(null).isEmpty())
        assertTrue(SidebarExclusion.parseBoundsJson("").isEmpty())
        assertTrue(SidebarExclusion.parseBoundsJson("not json").isEmpty())
        assertTrue(SidebarExclusion.parseBoundsJson("""[{"l":0,"t":1500,"r":10,"b":1400}]""").isEmpty())
        assertTrue(SidebarExclusion.parseBoundsJson("""[{"l":0,"t":100,"r":0,"b":300}]""").isEmpty())
    }

    @Test
    fun leftSidebarZoneExcludesInsideBoundsAnd22DpMargin() {
        val rects = SidebarExclusion.parseBoundsJson("""[{"l":0,"t":1325,"r":10,"b":1535}]""")
        val marginPx = SidebarExclusion.VERTICAL_PADDING_DP * density // 71.5px

        // Direct center hit
        assertTrue(SidebarExclusion.isPointInSidebarZone(15f, 1430f, screenW, density, rects))
        // Inside upper & lower 22dp padding
        assertTrue(SidebarExclusion.isPointInSidebarZone(12f, 1325f - (marginPx - 5f), screenW, density, rects))
        assertTrue(SidebarExclusion.isPointInSidebarZone(12f, 1535f + (marginPx - 5f), screenW, density, rects))
        // Outside vertical padding -> HyperEdge handles normally
        assertFalse(SidebarExclusion.isPointInSidebarZone(12f, 1325f - (marginPx + 10f), screenW, density, rects))
        assertFalse(SidebarExclusion.isPointInSidebarZone(12f, 1535f + (marginPx + 10f), screenW, density, rects))
        // Opposite edge at same Y -> still active
        assertFalse(SidebarExclusion.isPointInSidebarZone(1265f, 1430f, screenW, density, rects))
    }

    @Test
    fun rightSidebarZoneExcludesRightSideOnly() {
        val rects = SidebarExclusion.parseBoundsJson("""[{"l":1270,"t":1100,"r":1280,"b":1320}]""")

        assertTrue(SidebarExclusion.isSideYInSidebarZone(EdgeSide.RIGHT, 1200f, screenW, density, rects))
        assertFalse(SidebarExclusion.isSideYInSidebarZone(EdgeSide.LEFT, 1200f, screenW, density, rects))
    }
}
