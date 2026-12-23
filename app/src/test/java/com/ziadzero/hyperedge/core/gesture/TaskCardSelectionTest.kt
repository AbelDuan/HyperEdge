package com.ziadzero.hyperedge.core.gesture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskCardSelectionTest {

    @Test
    fun rightOrigin_horizontalStaysInRow_verticalMovesInColumn() {
        // 6 cards, 3 columns, 2 rows. Right-origin: newest (index 5) is bottom-right.
        val selection = TaskCardSelection()
        selection.configure(count = 6, cols = 3, initialIndex = 1, stepPx = 50f, fromLeft = false)

        // Row 0: index 0 (left), 1 (middle), 2 (right).
        assertTrue(selection.moveBy(-50f, 0f))
        assertEquals(0, selection.index)
        assertFalse(selection.moveBy(-80f, 0f)) // row left boundary, no wrap to bottom row
        assertEquals(0, selection.index)

        assertTrue(selection.moveBy(50f, 0f))
        assertTrue(selection.moveBy(50f, 0f))
        assertEquals(2, selection.index)
        assertFalse(selection.moveBy(80f, 0f)) // row right boundary
        assertEquals(2, selection.index)

        // Down from row 0 middle (index 1) -> row 1 middle (index 4); bottom clamps.
        selection.configure(count = 6, cols = 3, initialIndex = 1, stepPx = 50f)
        assertTrue(selection.moveBy(0f, 50f))
        assertEquals(4, selection.index)
        assertFalse(selection.moveBy(0f, 80f))
        assertEquals(4, selection.index)
        assertTrue(selection.moveBy(0f, -50f))
        assertEquals(1, selection.index)
        assertFalse(selection.moveBy(0f, -80f))
        assertEquals(1, selection.index)
    }

    @Test
    fun partialTopRow_isAlignedToTheRightForRightOrigin() {
        // 8 cards, 3 columns, 3 rows. Top row has 2 cards at columns 1 and 2.
        val selection = TaskCardSelection()
        selection.configure(count = 8, cols = 3, initialIndex = 0, stepPx = 40f, fromLeft = false)

        // index 0 is top row, column 1; right goes to index 1, left is empty/boundary.
        assertFalse(selection.moveBy(-40f, 0f))
        assertTrue(selection.moveBy(40f, 0f))
        assertEquals(1, selection.index)
        assertFalse(selection.moveBy(40f, 0f)) // top row col 2 is the end of the row

        // Down from top row column 1 -> row 1 column 1 = index 3.
        selection.configure(count = 8, cols = 3, initialIndex = 0, stepPx = 40f)
        assertTrue(selection.moveBy(0f, 40f))
        assertEquals(3, selection.index)

        // From top row right column (index 1), down = row 1 column 2 = index 4.
        selection.configure(count = 8, cols = 3, initialIndex = 1, stepPx = 40f)
        assertTrue(selection.moveBy(0f, 40f))
        assertEquals(4, selection.index)
    }

    @Test
    fun verticalIntoShortTopRowClampsToItsOccupiedColumn() {
        // 7 cards, 3 columns: top row has only index 0 at column 2 (right-origin).
        val selection = TaskCardSelection()
        selection.configure(count = 7, cols = 3, initialIndex = 1, stepPx = 30f, fromLeft = false)
        // Row 1, column 0 (index 1). Up targets row 0 column 0 -> clamps to column 2 = index 0.
        assertTrue(selection.moveBy(0f, -30f))
        assertEquals(0, selection.index)
    }

    @Test
    fun leftOrigin_mirrorsGrid_newestAtBottomLeft() {
        // 4 cards, 2 columns. Left-origin: newest (3) bottom-left, 2 bottom-right,
        // oldest (0) top-right, 1 top-left.
        val selection = TaskCardSelection()
        selection.configure(count = 4, cols = 2, initialIndex = 3, stepPx = 30f, fromLeft = true)

        // Newest is at bottom-left: left is empty, right is older card 2.
        assertFalse(selection.moveBy(-30f, 0f))
        assertTrue(selection.moveBy(30f, 0f))
        assertEquals(2, selection.index)
        assertFalse(selection.moveBy(40f, 0f)) // bottom-right boundary

        // Up from bottom-right (index 2, col 1) -> top row col 1 = oldest index 0.
        assertTrue(selection.moveBy(0f, -30f))
        assertEquals(0, selection.index)

        // Left from top-right (index 0, col 1) -> index 1; down -> newest bottom-left index 3.
        assertTrue(selection.moveBy(-30f, 0f))
        assertEquals(1, selection.index)
        // Top-left card steps down to the bottom-left (newest) card.
        assertTrue(selection.moveBy(0f, 30f))
        assertEquals(3, selection.index)
    }

    @Test
    fun movementAccumulatesPerAxis_andDiagonalMovesBothAxes() {
        val selection = TaskCardSelection()
        selection.configure(count = 9, cols = 3, initialIndex = 0, stepPx = 30f)

        // index 0 is top-left in a full 3x3 grid.
        assertFalse(selection.moveBy(20f, 10f))
        assertTrue(selection.moveBy(15f, 25f)) // both axes cross their threshold together
        assertEquals(4, selection.index) // right one (1) then down one (4)

        // 5px pending X is kept: another 20px is not enough, but 10px more crosses the step.
        assertFalse(selection.moveBy(20f, 0f))
        assertTrue(selection.moveBy(10f, 0f))
        assertEquals(5, selection.index)
    }

    @Test
    fun smallerStepForHigherSensitivitySwitchesWithLessTravel() {
        val normal = TaskCardSelection().apply { configure(6, 3, 0, 40f) }
        val fast = TaskCardSelection().apply { configure(6, 3, 0, 20f) }

        assertFalse(normal.moveBy(25f, 0f))
        assertTrue(fast.moveBy(25f, 0f))
        assertEquals(0, normal.index)
        assertEquals(1, fast.index)
    }

    @Test
    fun configureClampsInitialIndexAndIgnoresSingleItem() {
        val selection = TaskCardSelection()
        selection.configure(count = 3, cols = 2, initialIndex = 99, stepPx = 30f)
        assertEquals(2, selection.index)
        assertTrue(selection.moveBy(-30f, 0f))
        assertEquals(1, selection.index)
        assertFalse(selection.moveBy(-20f, 0f))

        selection.configure(count = 1, cols = 1, initialIndex = 4, stepPx = 30f)
        assertEquals(0, selection.index)
        assertFalse(selection.moveBy(100f, 100f))
    }

    @Test
    fun visibleLimitIsTheSameForBothOrientations() {
        assertEquals(12, TaskCardSelection.visibleLimit(2364, 1672))
        assertEquals(12, TaskCardSelection.visibleLimit(1672, 2364))
        assertEquals(12, TaskCardSelection.visibleLimit(1000, 1000))
    }

    @Test
    fun fixedThreeRowsSkipAnEmptyTopRowAndClampAtBoundaries() {
        val selection = TaskCardSelection()
        selection.configure(count = 5, cols = 4, initialIndex = 4, stepPx = 30f, rows = 3)
        assertEquals(3, selection.rows)

        assertTrue(selection.moveBy(0f, -30f))
        assertEquals(0, selection.index) // bottom-right up to the right-most cell of row 1
        assertFalse(selection.moveBy(0f, -30f)) // row 0 is empty in a fixed 3-row grid
        assertEquals(0, selection.index)
    }
}
