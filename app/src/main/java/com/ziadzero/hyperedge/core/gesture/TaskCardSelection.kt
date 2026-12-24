package com.ziadzero.hyperedge.core.gesture

/**
 * Pure 2D selection math for the recent-task card grid.
 *
 * The items keep the system order from oldest (index 0) to newest (last index), and the grid is
 * anchored at the bottom corner on the gesture's origin side:
 * - gesture from the right edge: the newest card is at the bottom-right; older cards run to its
 *   left and then continue in rows above, so rows read older -> newer from left to right.
 * - gesture from the left edge: mirror image, the newest card is at the bottom-left and older
 *   cards run to its right, then in rows above.
 *
 * Left/right finger travel moves the selection to the visual card on that side inside its row;
 * up/down finger travel moves it to the same column in the adjacent row (clamped to the last
 * occupied column of a shorter top row). [stepPx] is the finger travel for one card step on
 * either axis at the current sensitivity.
 */
class TaskCardSelection {

    companion object {
        /** Same 12 nearest tasks in both orientations; portrait rotates the page to 3x4. */
        const val LANDSCAPE_VISIBLE_LIMIT = 12
        const val PORTRAIT_VISIBLE_LIMIT = 12

        /** Both orientations show the same 4x3 page of nearest tasks. */
        @Suppress("UNUSED_PARAMETER")
        fun visibleLimit(width: Int, height: Int): Int = LANDSCAPE_VISIBLE_LIMIT
    }

    var count: Int = 0
        private set

    var cols: Int = 1
        private set

    var rows: Int = 0
        private set

    var index: Int = 0
        private set

    var stepPx: Float = 1f
        private set

    var fromLeft: Boolean = false
        private set

    private var pendingX: Float = 0f
    private var pendingY: Float = 0f

    fun configure(
        count: Int,
        cols: Int,
        initialIndex: Int,
        stepPx: Float,
        fromLeft: Boolean = false,
        rows: Int = -1,
    ) {
        this.count = count.coerceAtLeast(0)
        this.cols = cols.coerceIn(1, this.count.coerceAtLeast(1))
        val autoRows = if (this.count == 0) 0 else (this.count + this.cols - 1) / this.cols
        this.rows = if (this.count == 0) 0 else if (rows > 0) maxOf(rows, autoRows) else autoRows
        this.index = if (this.count == 0) 0 else initialIndex.coerceIn(0, this.count - 1)
        this.stepPx = stepPx.coerceAtLeast(1f)
        this.fromLeft = fromLeft
        pendingX = 0f
        pendingY = 0f
    }

    /** Adds finger travel in both axes; returns true when the selected card changed. */
    fun moveBy(dx: Float, dy: Float): Boolean {
        if (count <= 1) return false
        pendingX += dx
        pendingY += dy
        var changed = false

        while (pendingX >= stepPx) {
            val target = horizontalTarget(1)
            if (target < 0) break
            index = target
            pendingX -= stepPx
            changed = true
        }
        while (pendingX <= -stepPx) {
            val target = horizontalTarget(-1)
            if (target < 0) break
            index = target
            pendingX += stepPx
            changed = true
        }
        while (pendingY >= stepPx) {
            val target = verticalTarget(1)
            if (target < 0) break
            index = target
            pendingY -= stepPx
            changed = true
        }
        while (pendingY <= -stepPx) {
            val target = verticalTarget(-1)
            if (target < 0) break
            index = target
            pendingY += stepPx
            changed = true
        }

        // Do not store travel that was spent pushing against a grid boundary.
        if (pendingX > 0f && horizontalTarget(1) < 0) pendingX = 0f
        if (pendingX < 0f && horizontalTarget(-1) < 0) pendingX = 0f
        if (pendingY > 0f && verticalTarget(1) < 0) pendingY = 0f
        if (pendingY < 0f && verticalTarget(-1) < 0) pendingY = 0f
        return changed
    }

    /**
     * Visual cell (row from top, col from the left edge of this row) of a system-order index.
     * A partial row uses compact columns 0 until rowCardCount(row); the overlay centers that
     * row inside the screen. Full rows keep the original columns and therefore the same layout.
     */
    internal fun cellOf(itemIndex: Int): IntArray {
        val offsetFromNewest = count - 1 - itemIndex
        val row = rows - 1 - offsetFromNewest / cols
        val slot = offsetFromNewest % cols
        val rowCount = rowCardCount(row)
        val col = if (fromLeft) slot else rowCount - 1 - slot
        return intArrayOf(row, col)
    }

    /** Cards in this row from the top, after the bottom-up fill order. */
    internal fun rowCardCount(row: Int): Int {
        if (row !in 0 until rows) return 0
        return (count - (rows - 1 - row) * cols).coerceIn(0, cols)
    }

    /** System-order index occupying (row, col), or -1 when that cell is empty/out of range. */
    private fun indexAt(row: Int, col: Int): Int {
        if (row !in 0 until rows) return -1
        val rowCount = rowCardCount(row)
        if (rowCount <= 0 || col !in 0 until rowCount) return -1
        val slot = if (fromLeft) col else rowCount - 1 - col
        val offsetFromNewest = (rows - 1 - row) * cols + slot
        val itemIndex = count - 1 - offsetFromNewest
        return if (itemIndex in 0 until count) itemIndex else -1
    }

    /** Occupied visual columns (compact, from zero) of a row. */
    private fun occupiedCols(row: Int): IntRange {
        val rowCount = rowCardCount(row)
        return if (rowCount <= 0) IntRange.EMPTY else 0 until rowCount
    }

    private fun horizontalTarget(direction: Int): Int {
        val cell = cellOf(index)
        return indexAt(cell[0], cell[1] + direction)
    }

    private fun verticalTarget(direction: Int): Int {
        val cell = cellOf(index)
        val targetRow = cell[0] + direction
        if (targetRow !in 0 until rows) return -1
        val range = occupiedCols(targetRow)
        if (range.isEmpty()) return -1
        val targetCol = cell[1].coerceIn(range.first, range.last)
        return indexAt(targetRow, targetCol)
    }

    fun reset() {
        count = 0
        cols = 1
        rows = 0
        index = 0
        fromLeft = false
        pendingX = 0f
        pendingY = 0f
    }
}
