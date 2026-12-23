package com.ziadzero.hyperedge.xposed.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.ziadzero.hyperedge.core.gesture.TaskCardSelection
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.Reflect
import com.ziadzero.hyperedge.xposed.tasks.TaskCardItem
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Full-screen recent-task card grid shown while a long-swipe gesture keeps holding still.
 *
 * Cards are painted directly (no Compose dependency in the host process) in the system task
 * order. Portrait is the landscape page rotated 90 degrees: landscape shows 4 columns x 3 rows
 * and portrait 3 columns x 4 rows, with exactly the same card pixel dimensions, gaps, header
 * thickness, icon blob size and label size; header stays on the long edge (top in landscape,
 * left in portrait, icon first and label along the edge). Only each task's thumbnail stays
 * upright for the current screen orientation. Only cards are drawn (no global title or hint);
 * every card is fully opaque and casts a subtle layered edge shadow. The newest card is anchored to the gesture's origin bottom corner: right-edge
 * gestures put it at the bottom-right and left-edge gestures mirror it to the bottom-left; older
 * tasks fill left/right and then upward. Thumbnail areas keep the current screen aspect and
 * center-crop without large letterbox bars.
 *
 * Sliding left/right selects a card in the same row and sliding up/down selects a card in the
 * same column of the adjacent row. The card for the previous app is selected on entry.
 */
internal class TaskCardOverlayView(context: Context) : View(context) {

    companion object {
        private const val TYPE_DISPLAY_OVERLAY = 2026
        private const val TYPE_MAGNIFICATION_OVERLAY = 2027
        private const val TYPE_APPLICATION_OVERLAY = 2038
        private const val TASK_CARD_STEP_DP = 32f
        private const val GRID_COLUMNS = 4
        private const val GRID_ROWS = 3
    }

    private data class GridSpec(
        val cols: Int,
        val rows: Int,
        val cardW: Float,
        val cardH: Float,
        val headerH: Float,
        val gapX: Float,
        val gapY: Float,
        val left: Float,
        val top: Float,
        val verticalHeader: Boolean,
    )

    private val selection = TaskCardSelection()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val clipPath = Path()
    private val thumbRect = RectF()
    private val dstRect = RectF()
    private val srcRect = Rect()

    private var attached = false
    private var loading = false
    private var uiDensity = context.resources.displayMetrics.density
    private var sensitivityPercent = 100f
    private var fromLeftOrigin = false
    private var movedWhileEmptyX = 0f
    private var movedWhileEmptyY = 0f
    private var selectionChangedListener: (() -> Unit)? = null

    @Volatile
    private var items: List<TaskCardItem> = emptyList()

    @Volatile
    private var selectedTaskCache: TaskCardItem? = null

    init {
        visibility = GONE
        isClickable = false
        isFocusable = false
    }

    fun attachIfNeeded(wm: WindowManager, preferDisplayOverlay: Boolean = false) {
        if (attached) return
        EdgeLog.safeRun("TaskCards.attach") {
            val primaryType = if (preferDisplayOverlay) TYPE_DISPLAY_OVERLAY else TYPE_MAGNIFICATION_OVERLAY
            val lp = buildOverlayParams(primaryType)
            var added = runCatching { wm.addView(this, lp) }.isSuccess
            if (!added && preferDisplayOverlay) {
                lp.type = TYPE_MAGNIFICATION_OVERLAY
                added = runCatching { wm.addView(this, lp) }.isSuccess
            }
            if (!added) {
                lp.type = TYPE_APPLICATION_OVERLAY
                wm.addView(this, lp)
            }
            attached = true
        }
    }

    fun detach(wm: WindowManager) {
        if (!attached) return
        runCatching { wm.removeViewImmediate(this) }
        attached = false
        clearState()
    }

    private fun buildOverlayParams(windowType: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            title = "HyperEdgeTaskCards"
            runCatching {
                val current = Reflect.getIntField(this, "privateFlags")
                Reflect.setIntField(this, "privateFlags", current or 0x20000000)
            }
        }

    /** Begin a card session immediately (shows the loading state until tasks arrive). */
    fun begin(
        sensitivity: Float,
        density: Float,
        fromLeft: Boolean,
        onSelectionChanged: (() -> Unit)? = null,
    ) {
        sensitivityPercent = sensitivity.coerceIn(40f, 300f)
        uiDensity = density.coerceAtLeast(1f)
        fromLeftOrigin = fromLeft
        selectionChangedListener = onSelectionChanged
        loading = true
        items = emptyList()
        selectedTaskCache = null
        movedWhileEmptyX = 0f
        movedWhileEmptyY = 0f
        selection.reset()
        visibility = VISIBLE
        invalidate()
    }

    fun setTasks(list: List<TaskCardItem>, initialIndex: Int) {
        loading = false
        items = list
        if (list.isNotEmpty()) {
            val grid = computeGrid(viewWidth(), viewHeight())
            selection.configure(list.size, grid.cols, initialIndex, stepPx(), fromLeftOrigin, rows = grid.rows)
        } else {
            selection.reset()
        }
        if (movedWhileEmptyX != 0f || movedWhileEmptyY != 0f) {
            selection.moveBy(movedWhileEmptyX, movedWhileEmptyY)
            movedWhileEmptyX = 0f
            movedWhileEmptyY = 0f
        }
        refreshSelectedTask()
        invalidate()
    }

    fun setThumbnail(taskId: Int, bitmap: Bitmap) {
        val index = items.indexOfFirst { it.taskId == taskId }
        if (index < 0) return
        val next = items.toMutableList()
        next[index] = next[index].copy(thumbnail = bitmap)
        items = next
        invalidate()
    }

    /**
     * Finger travel since the last move event. Left/right moves the selection inside its row;
     * up/down moves it to the card above/below in the same column.
     */
    fun moveBy(dx: Float, dy: Float) {
        if (items.isEmpty()) {
            movedWhileEmptyX += dx
            movedWhileEmptyY += dy
            return
        }
        if (selection.moveBy(dx, dy)) {
            refreshSelectedTask()
            invalidate()
            selectionChangedListener?.invoke()
        }
    }

    fun selectedTask(): TaskCardItem? = selectedTaskCache

    fun dismissNow() {
        clearState()
        if (visibility != GONE) visibility = GONE
        invalidate()
    }

    private fun clearState() {
        loading = false
        items = emptyList()
        selectedTaskCache = null
        movedWhileEmptyX = 0f
        movedWhileEmptyY = 0f
        selectionChangedListener = null
        selection.reset()
    }

    private fun refreshSelectedTask() {
        selectedTaskCache = items.getOrNull(selection.index)
    }

    private fun stepPx(): Float {
        val factor = (sensitivityPercent / 100f).coerceIn(0.4f, 3f)
        return (TASK_CARD_STEP_DP * uiDensity / factor).coerceAtLeast(4f)
    }

    private fun viewWidth(): Float =
        if (width > 0) width.toFloat() else resources.displayMetrics.widthPixels.toFloat()

    private fun viewHeight(): Float =
        if (height > 0) height.toFloat() else resources.displayMetrics.heightPixels.toFloat()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0 && items.isNotEmpty()) {
            val grid = computeGrid(w.toFloat(), h.toFloat())
            if (grid.cols != selection.cols || grid.rows != selection.rows) {
                selection.configure(items.size, grid.cols, selection.index, stepPx(), fromLeftOrigin, rows = grid.rows)
            }
        }
    }

    /**
     * Build the card page once in landscape coordinates, then for a portrait screen rotate that
     * whole page 90 degrees: the same grid becomes 3 columns x 4 rows, every card keeps the same
     * size (the landscape 563x483 card becomes 483x563), and header thicknesses, gaps, icon sizes
     * and label sizing stay the same. Only the thumbnail image content stays upright for the
     * current screen orientation.
     */
    private fun computeGrid(w: Float, h: Float): GridSpec {
        val density = uiDensity
        val landscape = w >= h
        val lw = max(w, h)
        val lh = min(w, h)
        val baseCols = 4
        val baseRows = 3
        val side = 12f * density
        val baseGapX = 9f * density
        val baseGapY = 8f * density
        val areaW = (lw - side * 2f).coerceAtLeast(1f)
        val areaH = lh.coerceAtLeast(1f)
        val baseAspect = (lw / lh).coerceIn(1f, 2.4f)
        val minHeader = 27f * density
        val headerRatio = 0.15f
        val maxCardW = lh * 0.34f
        val baseCellW = ((areaW - (baseCols - 1) * baseGapX) / baseCols).coerceAtLeast(1f)
        val baseCellH = ((areaH - (baseRows - 1) * baseGapY) / baseRows).coerceAtLeast(1f)
        fun headerFor(longSide: Float): Float = max(longSide * headerRatio, minHeader)

        var baseCardW = min(baseCellW, maxCardW)
        if (baseCardW / baseAspect + headerFor(baseCardW) > baseCellH) {
            var byHeight = (baseCellH - minHeader) * baseAspect
            if (byHeight < 1f) byHeight = 1f
            if (headerFor(byHeight) > minHeader + 0.01f) {
                byHeight = baseCellH / (1f / baseAspect + headerRatio)
            }
            baseCardW = min(baseCardW, byHeight)
        }
        baseCardW = baseCardW.coerceAtLeast(1f)
        val baseCardH = min(baseCardW / baseAspect + headerFor(baseCardW), baseCellH)
        val baseHeader = headerFor(baseCardW)
        val baseGridW = baseCols * baseCardW + (baseCols - 1) * baseGapX
        val baseGridH = baseRows * baseCardH + (baseRows - 1) * baseGapY
        if (landscape) {
            return GridSpec(
                cols = baseCols,
                rows = baseRows,
                cardW = baseCardW,
                cardH = baseCardH,
                headerH = baseHeader,
                gapX = baseGapX,
                gapY = baseGapY,
                left = (w - baseGridW) / 2f,
                top = (h - baseGridH) / 2f,
                verticalHeader = false,
            )
        }
        // Rotate the landscape page: 4x3 becomes 3x4, card width/height swap, gaps swap, and the
        // top header strip becomes a left vertical strip of the same thickness.
        val cardW = baseCardH
        val cardH = baseCardW
        val gapX = baseGapY
        val gapY = baseGapX
        val cols = baseRows
        val rows = baseCols
        val gridW = cols * cardW + (cols - 1) * gapX
        val gridH = rows * cardH + (rows - 1) * gapY
        return GridSpec(
            cols = cols,
            rows = rows,
            cardW = cardW,
            cardH = cardH,
            headerH = baseHeader,
            gapX = gapX,
            gapY = gapY,
            left = (w - gridW) / 2f,
            top = (h - gridH) / 2f,
            verticalHeader = true,
        )
    }

    override fun onDraw(canvas: Canvas) {
        if (visibility != VISIBLE) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawColor(0x99000000.toInt())
        val zh = Locale.getDefault().language.startsWith("zh")

        if (loading || items.isEmpty()) {
            drawCenteredMessage(
                canvas,
                w / 2f,
                h / 2f,
                if (zh) "正在载入最近任务…" else "Loading recent tasks…",
                16f * uiDensity,
            )
            return
        }

        val grid = computeGrid(w, h)
        if (grid.cols != selection.cols || grid.rows != selection.rows) {
            selection.configure(items.size, grid.cols, selection.index, stepPx(), fromLeftOrigin, rows = grid.rows)
            refreshSelectedTask()
        }
        val selectedIndex = selection.index
        // Non-selected cards first; the selected card is drawn last so its outline stays on top.
        val order = items.indices.sortedBy { if (it == selectedIndex) 1 else 0 }
        for (index in order) {
            // Items are in system order (oldest -> newest). Fill from the bottom row upward and
            // anchor the newest card at the bottom corner of the gesture's origin side.
            val offsetFromNewest = items.lastIndex - index
            val row = grid.rows - 1 - offsetFromNewest / grid.cols
            val slot = offsetFromNewest % grid.cols
            val col = if (fromLeftOrigin) slot else grid.cols - 1 - slot
            drawCard(canvas, grid, items[index], col, row, selected = index == selectedIndex)
        }
    }

    private fun drawCard(
        canvas: Canvas,
        grid: GridSpec,
        item: TaskCardItem,
        col: Int,
        row: Int,
        selected: Boolean,
    ) {
        val left = grid.left + col * (grid.cardW + grid.gapX)
        val top = grid.top + row * (grid.cardH + grid.gapY)
        val right = left + grid.cardW
        val bottom = top + grid.cardH
        val radius = max(6f * uiDensity, grid.cardW * 0.055f)
        val alpha = 1f

        drawCardShadow(canvas, left, top, right, bottom, radius)
        canvas.save()
        clipPath.reset()
        clipPath.addRoundRect(left, top, right, bottom, radius, radius, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // Card base + header.
        paint.style = Paint.Style.FILL
        paint.color = withAlpha(0xFF1B1D24.toInt(), alpha)
        canvas.drawRect(left, top, right, bottom, paint)

        // Thumbnail area: below the horizontal header in landscape, or to the right of the
        // vertical header strip in portrait. Center-crop avoids letterbox bars.
        if (grid.verticalHeader) {
            thumbRect.set(left + grid.headerH, top, right, bottom)
        } else {
            thumbRect.set(left, top + grid.headerH, right, bottom)
        }
        val thumb = item.thumbnail
        if (thumb != null && !thumb.isRecycled) {
            bitmapPaint.alpha = (255 * alpha).toInt()
            drawCenterCrop(canvas, thumb, thumbRect)
        } else {
            paint.color = withAlpha(0xFF08090C.toInt(), alpha)
            canvas.drawRect(thumbRect, paint)
            textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.textSize = 10.5f * uiDensity
            textPaint.color = withAlpha(0xFF9DA0AA.toInt(), alpha)
            val message = if (Locale.getDefault().language.startsWith("zh")) "加载缩略图" else "Loading preview"
            val baseline = thumbRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f
            canvas.drawText(message, thumbRect.centerX(), baseline, textPaint)
        }

        // App icon + name header: along the long top edge in landscape, or along the left long
        // edge (rotated to read downward) in portrait.
        val pad = 7f * uiDensity
        if (!grid.verticalHeader) {
            val iconSize = minOf(grid.headerH * 0.62f, 26f * uiDensity)
            val iconTop = top + (grid.headerH - iconSize) / 2f
            item.icon?.let { icon ->
                bitmapPaint.alpha = (255 * alpha).toInt()
                dstRect.set(left + pad, iconTop, left + pad + iconSize, iconTop + iconSize)
                canvas.drawBitmap(icon, null, dstRect, bitmapPaint)
            }
            val labelLeft = left + pad + iconSize + 6f * uiDensity
            val labelRight = right - pad
            val labelWidth = (labelRight - labelLeft).coerceAtLeast(1f)
            textPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.textSize = minOf(grid.headerH * 0.42f, 15.5f * uiDensity)
                .coerceAtLeast(11f * uiDensity)
            textPaint.color = withAlpha(0xFFFFFFFF.toInt(), alpha)
            val label = TextUtils.ellipsize(item.label, textPaint, labelWidth, TextUtils.TruncateAt.END)
            val baseline = top + grid.headerH / 2f - (textPaint.ascent() + textPaint.descent()) / 2f
            canvas.drawText(label.toString(), labelLeft, baseline, textPaint)
        } else {
            val stripWidth = grid.headerH
            val iconSize = minOf(stripWidth * 0.62f, 26f * uiDensity)
            val iconLeft = left + (stripWidth - iconSize) / 2f
            val iconTop = top + pad
            item.icon?.let { icon ->
                bitmapPaint.alpha = (255 * alpha).toInt()
                dstRect.set(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)
                canvas.drawBitmap(icon, null, dstRect, bitmapPaint)
            }
            val textStartY = iconTop + iconSize + 6f * uiDensity
            val available = bottom - pad - textStartY
            if (available > 1f) {
                textPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                textPaint.textAlign = Paint.Align.LEFT
                textPaint.textSize = minOf(stripWidth * 0.42f, 15.5f * uiDensity)
                    .coerceAtLeast(11f * uiDensity)
                textPaint.color = withAlpha(0xFFFFFFFF.toInt(), alpha)
                val label = TextUtils.ellipsize(
                    item.label,
                    textPaint,
                    available,
                    TextUtils.TruncateAt.END,
                )
                val metrics = textPaint.fontMetrics
                canvas.save()
                canvas.translate(left + stripWidth / 2f, textStartY)
                canvas.rotate(90f)
                canvas.drawText(
                    label.toString(),
                    0f,
                    -(metrics.ascent + metrics.descent) / 2f,
                    textPaint,
                )
                canvas.restore()
            }
        }

        canvas.restore()

        // Card outline.
        if (selected) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3.2f * uiDensity
            paint.color = 0xFFC9B8FF.toInt()
            val inset = 1.4f * uiDensity
            canvas.drawRoundRect(left + inset, top + inset, right - inset, bottom - inset, radius, radius, paint)
        } else {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.7f * uiDensity
            paint.color = withAlpha(0xFFFFFFFF.toInt(), alpha * 0.14f)
            canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint)
        }
    }

    /** A small layered edge shadow gives each opaque card a subtle 3D lift. */
    private fun drawCardShadow(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        radius: Float,
    ) {
        val step = 0.55f * uiDensity
        val drop = 1.0f * uiDensity
        paint.style = Paint.Style.FILL
        paint.color = 0x11000000
        for (layer in 5 downTo 1) {
            val grow = step * layer
            canvas.drawRoundRect(
                left - grow,
                top - grow + drop,
                right + grow,
                bottom + grow + drop,
                radius + grow,
                radius + grow,
                paint,
            )
        }
    }

    private fun drawCenterCrop(canvas: Canvas, bitmap: Bitmap, dst: RectF) {
        val targetRatio = dst.width() / dst.height().coerceAtLeast(1f)
        val sourceRatio = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
        if (sourceRatio > targetRatio) {
            val cropW = (bitmap.height * targetRatio).toInt().coerceIn(1, bitmap.width)
            val x = (bitmap.width - cropW) / 2
            srcRect.set(x, 0, x + cropW, bitmap.height)
        } else {
            val cropH = (bitmap.width / targetRatio).toInt().coerceIn(1, bitmap.height)
            val y = (bitmap.height - cropH) / 2
            srcRect.set(0, y, bitmap.width, y + cropH)
        }
        canvas.drawBitmap(bitmap, srcRect, dst, bitmapPaint)
    }

    private fun drawCenteredMessage(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        message: String,
        sizePx: Float,
    ) {
        textPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = sizePx
        textPaint.color = 0xFFF2F3F7.toInt()
        canvas.drawText(
            message,
            cx,
            cy - (textPaint.ascent() + textPaint.descent()) / 2f,
            textPaint,
        )
    }

    private fun withAlpha(color: Int, factor: Float): Int {
        val alpha = (Color.alpha(color) * factor).toInt().coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (alpha shl 24)
    }
}
