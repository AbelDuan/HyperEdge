package com.ziadzero.hyperedge.xposed.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.Reflect
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.min

/**
 * Authentic HyperOS edge gesture indicator hosted inside the active Launcher/GestureStub Looper.
 * Loads HyperOS's own `gesture_back_background` & `gesture_back_arrow` bitmaps directly from the
 * active Launcher resources (or peer launcher packages) and replicates `BackGestureUtils` +
 * `GestureBackArrowView` physics verbatim with smooth 120Hz chevron rotation.
 */
internal class EdgeGestureIndicatorView(context: Context) : View(context) {

    companion object {
        private val CUBIC_EASE_OUT = DecelerateInterpolator(1.5f)
        private val QUAD_EASE_OUT = DecelerateInterpolator()
        private val LAUNCHER_PACKAGES = listOf("com.mi.android.globallauncher", "com.miui.home")
        private const val TYPE_DISPLAY_OVERLAY = 2026
        private const val TYPE_MAGNIFICATION_OVERLAY = 2027
        private const val TYPE_APPLICATION_OVERLAY = 2038
    }

    private val density = context.resources.displayMetrics.density

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        isDither = true
    }
    private val fallbackBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(242, 40, 40, 42)
        style = Paint.Style.FILL
    }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        isDither = true
        alpha = 0
    }
    private val fallbackChevronPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2.0f * density
        color = Color.WHITE
    }
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 11.5f * density
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }

    private var leftBgBitmap: Bitmap? = null
    private var rightBgBitmap: Bitmap? = null
    private var arrowBitmap: Bitmap? = null

    private val bgDstRect = Rect()
    private val fallbackWavePath = Path()
    private val fallbackChevronPath = Path()
    private val badgeRect = RectF()

    private var side = EdgeSide.RIGHT
    private var anchorY = 0f
    private var direction = GestureDirection.STRAIGHT
    private var action = EdgeAction.BACK
    private var appPackage: String? = null
    private val appLabelCache = ConcurrentHashMap<String, String>()
    private var backgroundScale = 0f
    private var curArrowAlpha = 0
    private var armed = false
    private var showBadge = false
    private var showIcon = false
    private var isLongSwipe = false

    private var displayAngleDeg = 0f
    private var targetAngleDeg = 0f

    private var arrowAnimator: ValueAnimator? = null
    private var finishAnimator: ValueAnimator? = null
    private var attached = false

    init {
        visibility = GONE
        loadHyperResources(context)
    }

    private fun loadHyperResources(context: Context) {
        if (tryLoadBitmapsFromPackage(context.resources, context.packageName)) return
        for (pkg in LAUNCHER_PACKAGES) {
            if (pkg == context.packageName) continue
            val loaded = runCatching {
                val pkgCtx = context.createPackageContext(pkg, 0)
                tryLoadBitmapsFromPackage(pkgCtx.resources, pkg)
            }.getOrDefault(false)
            if (loaded) return
        }
        EdgeLog.d("Using vector fallback matching HyperOS GestureBackArrowView")
    }

    private fun tryLoadBitmapsFromPackage(res: android.content.res.Resources, pkg: String): Boolean =
        runCatching {
            val bgId = res.getIdentifier("gesture_back_background", "drawable", pkg)
            val arrowId = res.getIdentifier("gesture_back_arrow", "drawable", pkg)
            if (bgId == 0 || arrowId == 0) return false

            val leftBg = BitmapFactory.decodeResource(res, bgId) ?: return false
            val matrix = Matrix().apply {
                postScale(1f, 1f)
                postRotate(180f)
            }
            val rightBg = Bitmap.createBitmap(
                leftBg, 0, 0, leftBg.width, leftBg.height, matrix, true
            )
            val arrow = BitmapFactory.decodeResource(res, arrowId) ?: return false

            leftBgBitmap = leftBg
            rightBgBitmap = rightBg
            arrowBitmap = arrow
            EdgeLog.d(
                "Loaded native HyperOS bitmaps from $pkg " +
                    "(bg=${leftBg.width}x${leftBg.height}, arrow=${arrow.width}x${arrow.height})"
            )
            true
        }.getOrDefault(false)

    fun attachIfNeeded(wm: WindowManager, preferDisplayOverlay: Boolean = false) {
        if (attached) return
        EdgeLog.safeRun("Indicator.attach") {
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
        finishAnimator?.cancel()
        arrowAnimator?.cancel()
        runCatching { wm.removeViewImmediate(this) }
        attached = false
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
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            title = "HyperEdgeIndicator"
            runCatching {
                val current = Reflect.getIntField(this, "privateFlags")
                Reflect.setIntField(this, "privateFlags", current or 0x20000000)
            }
        }

    fun updateGesture(
        side: EdgeSide,
        downY: Float,
        direction: GestureDirection,
        action: EdgeAction,
        effectiveOffsetPx: Float,
        armed: Boolean,
        showBadge: Boolean,
        showIcon: Boolean = false,
        appPackage: String? = null,
        isLongSwipe: Boolean = false,
        triggerDistancePx: Float = 0f,
    ) {
        finishAnimator?.cancel()
        val firstShow = visibility != VISIBLE || this.side != side
        val armedChanged = this.armed != armed

        this.side = side
        // HyperOS offsets wave anchor slightly upward by 20px (GestureBackArrowView.setStartLocation)
        this.anchorY = downY - 20f
        this.direction = direction
        this.action = action
        this.appPackage = appPackage
        val baseScale = computeHyperScale(effectiveOffsetPx, triggerDistancePx)
        this.backgroundScale = if (isLongSwipe) baseScale * 1.12f else baseScale
        this.armed = armed
        this.showBadge = showBadge
        this.showIcon = showIcon
        this.isLongSwipe = isLongSwipe

        val nextTargetAngle = targetAngleFor(side, direction)
        if (firstShow) {
            displayAngleDeg = nextTargetAngle
            targetAngleDeg = nextTargetAngle
            curArrowAlpha = if (armed) 255 else 0
            arrowPaint.alpha = curArrowAlpha
        } else {
            targetAngleDeg = nextTargetAngle
            if (armedChanged) {
                startArrowAnimating(show = armed, durationMs = if (armed) 100L else 50L)
            }
        }

        if (visibility != VISIBLE) visibility = VISIBLE
        invalidate()
    }

    fun dismiss() {
        if (visibility != VISIBLE) return
        finishAnimator?.cancel()
        arrowAnimator?.cancel()
        val startScale = backgroundScale
        finishAnimator = ValueAnimator.ofFloat(startScale, 0f).apply {
            duration = 100L
            interpolator = QUAD_EASE_OUT
            addUpdateListener { anim ->
                backgroundScale = anim.animatedValue as Float
                if (anim.currentPlayTime > 0L) {
                    curArrowAlpha = 0
                    arrowPaint.alpha = 0
                }
                invalidate()
                if (anim.animatedFraction >= 0.99f) {
                    backgroundScale = 0f
                    curArrowAlpha = 0
                    arrowPaint.alpha = 0
                    isLongSwipe = false
                    visibility = GONE
                }
            }
            start()
        }
    }

    private fun startArrowAnimating(show: Boolean, durationMs: Long) {
        arrowAnimator?.cancel()
        val target = if (show) 255 else 0
        arrowAnimator = ValueAnimator.ofInt(curArrowAlpha, target).apply {
            duration = durationMs
            interpolator = CUBIC_EASE_OUT
            addUpdateListener { anim ->
                curArrowAlpha = anim.animatedValue as Int
                arrowPaint.alpha = curArrowAlpha
                invalidate()
            }
            start()
        }
    }

    /**
     * Verbatim decompiled `com.android.systemui.fsgesture.BackGestureUtils`:
     *   afterFrictionValue(v, range) = sign * (x^3 / 3 - x^2 + x) * range, x = min(|v| / range, 1)
     *   laterFriction(v, 0.8, 2.0, 0.5) on (offset / 360)
     */
    private fun computeHyperScale(offsetPx: Float, triggerDistancePx: Float): Float {
        if (offsetPx <= 0f) return 0f
        val scaleRefPx = if (triggerDistancePx > 0f) triggerDistancePx * 2.15f else 120f * density
        return laterFriction(offsetPx / scaleRefPx, threshold = 0.8f, range = 2.0f, scale = 0.5f)
    }

    private fun laterFriction(value: Float, threshold: Float, range: Float, scale: Float): Float {
        if (value < threshold) return value
        return threshold + afterFrictionValue(value - threshold, range) * scale
    }

    private fun afterFrictionValue(value: Float, range: Float): Float {
        val sign = if (value >= 0f) 1f else -1f
        val x = min(abs(value) / range, 1f)
        return sign * (x * x * x / 3f - x * x + x) * range
    }

    /**
     * `gesture_back_arrow` natively points LEFT (`<`).
     * Rotating clockwise (`+deg`) turns `<` upward (`↖`) on the Right edge, etc.
     */
    private fun targetAngleFor(side: EdgeSide, dir: GestureDirection): Float {
        return when (side) {
            EdgeSide.RIGHT -> when (dir) {
                GestureDirection.STRAIGHT -> 0f
                GestureDirection.DIAGONAL_UP -> 42f
                GestureDirection.DIAGONAL_DOWN -> -42f
            }
            EdgeSide.LEFT -> when (dir) {
                GestureDirection.STRAIGHT -> 180f
                GestureDirection.DIAGONAL_UP -> 138f
                GestureDirection.DIAGONAL_DOWN -> -138f
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (visibility != VISIBLE || backgroundScale <= 0.002f) return

        var needsNextFrame = false
        val angleDelta = normalizeSignedAngle(targetAngleDeg - displayAngleDeg)
        if (abs(angleDelta) > 0.5f) {
            displayAngleDeg = normalizeSignedAngle(displayAngleDeg + angleDelta * 0.34f)
            needsNextFrame = true
        } else {
            displayAngleDeg = targetAngleDeg
        }

        val w = width
        val h = height
        val isLeft = side == EdgeSide.LEFT
        val leftBg = leftBgBitmap
        val rightBg = rightBgBitmap
        val arrowBmp = arrowBitmap

        val drawnWidth: Float
        val cy: Float

        if (leftBg != null && rightBg != null && arrowBmp != null) {
            val bg = if (isLeft) leftBg else rightBg
            val bgH = bg.height.toFloat()
            val halfH = bgH / 2f
            cy = anchorY.coerceIn(halfH, (h - halfH).coerceAtLeast(halfH))
            drawnWidth = (bg.width * backgroundScale).coerceAtLeast(0f)
            val drawnInt = drawnWidth.toInt()
            if (isLeft) {
                bgDstRect.set(0, (cy - halfH).toInt(), drawnInt, (cy + halfH).toInt())
            } else {
                bgDstRect.set(w - drawnInt, (cy - halfH).toInt(), w, (cy + halfH).toInt())
            }
            canvas.drawBitmap(bg, null, bgDstRect, bgPaint)

            if (curArrowAlpha > 0 && backgroundScale > 0.1f) {
                val arrowCx = if (isLeft) drawnWidth / 2f else w - drawnWidth / 2f
                canvas.save()
                canvas.translate(arrowCx, cy)
                canvas.rotate(displayAngleDeg)
                if (isLongSwipe) {
                    canvas.scale(1.16f, 1.16f)
                }
                canvas.drawBitmap(
                    arrowBmp,
                    -arrowBmp.width / 2f,
                    -arrowBmp.height / 2f,
                    arrowPaint
                )
                canvas.restore()
            }
        } else {
            // Vector fallback with exact HyperOS 84x858 (~10:1) proportions
            val maxW = 28f * density
            val waveH = 286f * density
            val halfH = waveH / 2f
            cy = anchorY.coerceIn(halfH, (h - halfH).coerceAtLeast(halfH))
            drawnWidth = (maxW * backgroundScale).coerceAtLeast(0f)

            val edgeX = if (isLeft) 0f else w.toFloat()
            val sign = if (isLeft) 1f else -1f
            val peakX = edgeX + sign * drawnWidth

            fallbackWavePath.reset()
            fallbackWavePath.moveTo(edgeX, cy - halfH)
            fallbackWavePath.cubicTo(
                edgeX, cy - halfH * 0.60f,
                peakX, cy - halfH * 0.25f,
                peakX, cy
            )
            fallbackWavePath.cubicTo(
                peakX, cy + halfH * 0.25f,
                edgeX, cy + halfH * 0.60f,
                edgeX, cy + halfH
            )
            fallbackWavePath.close()
            canvas.drawPath(fallbackWavePath, fallbackBgPaint)

            if (curArrowAlpha > 0 && backgroundScale > 0.1f) {
                val arrowCx = edgeX + sign * (drawnWidth / 2f)
                val r = 5.2f * density
                fallbackChevronPaint.alpha = curArrowAlpha
                canvas.save()
                canvas.translate(arrowCx, cy)
                canvas.rotate(displayAngleDeg)
                if (isLongSwipe) {
                    canvas.scale(1.16f, 1.16f)
                }
                fallbackChevronPath.reset()
                // Points LEFT (`<`) matching `gesture_back_arrow`
                fallbackChevronPath.moveTo(r * 0.42f, -r * 0.88f)
                fallbackChevronPath.lineTo(-r * 0.42f, 0f)
                fallbackChevronPath.lineTo(r * 0.42f, r * 0.88f)
                canvas.drawPath(fallbackChevronPath, fallbackChevronPaint)
                canvas.restore()
            }
        }

        if ((showBadge || showIcon) && curArrowAlpha > 12 && backgroundScale > 0.1f && action != EdgeAction.NONE) {
            val peakX = if (isLeft) drawnWidth else w - drawnWidth
            drawActionBadge(canvas, peakX, cy, isLeft, curArrowAlpha / 255f)
        }

        if (needsNextFrame && finishAnimator?.isRunning != true) {
            postInvalidateOnAnimation()
        }
    }

    private fun normalizeSignedAngle(deg: Float): Float {
        var a = deg % 360f
        if (a > 180f) a -= 360f
        if (a < -180f) a += 360f
        return a
    }

    private fun drawActionBadge(
        canvas: Canvas,
        peakX: Float,
        cy: Float,
        isLeft: Boolean,
        presenceAlpha: Float,
    ) {
        val glyph = if (showIcon) actionGlyph(action) else ""
        val name = if (showBadge) shortLabel(action, appPackage) else ""
        val label = listOf(glyph, name).filter { it.isNotEmpty() }.joinToString(" ")
        val textW = badgeTextPaint.measureText(label)
        val padH = 12f * density
        val badgeW = textW + padH * 2f
        val badgeH = 24f * density
        val gap = 14f * density

        val bx = if (isLeft) {
            (peakX + gap).coerceAtMost(width - badgeW - 12f * density)
        } else {
            (peakX - gap - badgeW).coerceAtLeast(12f * density)
        }
        val by = (cy - badgeH / 2f).coerceIn(
            24f * density,
            (height - badgeH - 24f * density).coerceAtLeast(24f * density)
        )

        badgeRect.set(bx, by, bx + badgeW, by + badgeH)
        val badgeAlpha = ((if (isLongSwipe) 225 else 210) * presenceAlpha).toInt().coerceIn(0, 255)
        badgeBgPaint.color = if (isLongSwipe) {
            Color.argb(badgeAlpha, 28, 92, 232)
        } else {
            Color.argb(badgeAlpha, 24, 24, 28)
        }
        badgeTextPaint.alpha = (255 * presenceAlpha).toInt().coerceIn(0, 255)

        canvas.drawRoundRect(badgeRect, badgeH / 2f, badgeH / 2f, badgeBgPaint)
        val textY = badgeRect.centerY() - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
        canvas.drawText(label, badgeRect.centerX(), textY, badgeTextPaint)
    }

    /** Compact glyph per action; drawn on the pill so the swipe shows what it will do. */
    private fun actionGlyph(action: EdgeAction): String = when (action) {
        EdgeAction.NONE -> ""
        EdgeAction.BACK -> "←"
        EdgeAction.HOME -> "⌂"
        EdgeAction.RECENTS -> "▭"
        EdgeAction.PREVIOUS_APP -> "⤺"
        EdgeAction.NOTIFICATIONS -> "🔔"
        EdgeAction.CONTROL_CENTER -> "⚙"
        EdgeAction.FLOATING_WINDOW -> "▣"
        EdgeAction.ONE_HANDED -> "✋"
        EdgeAction.SPLIT_SCREEN -> "◫"
        EdgeAction.SIDEBAR -> "◨"
        EdgeAction.SCREEN_OFF -> "⏻"
        EdgeAction.SCREENSHOT -> "⛶"
        EdgeAction.LAUNCH_APP -> "▤"
        EdgeAction.FLASHLIGHT -> "🔦"
        EdgeAction.PLAY_PAUSE -> "⏯"
        EdgeAction.NEXT_TRACK -> "⏭"
        EdgeAction.PREV_TRACK -> "⏮"
        EdgeAction.VOLUME_PANEL -> "🔊"
        EdgeAction.RINGER_MODE -> "🔕"
        EdgeAction.AUTO_ROTATE -> "⟳"
        EdgeAction.ASSISTANT -> "✦"
        EdgeAction.CIRCLE_TO_SEARCH -> "◯"
    }

    private fun shortLabel(action: EdgeAction, pkg: String?): String = when (action) {
        EdgeAction.NONE -> ""
        EdgeAction.BACK -> "Back"
        EdgeAction.HOME -> "Home"
        EdgeAction.RECENTS -> "Recents"
        EdgeAction.PREVIOUS_APP -> "Prev App"
        EdgeAction.NOTIFICATIONS -> "Notifications"
        EdgeAction.CONTROL_CENTER -> "Control Center"
        EdgeAction.FLOATING_WINDOW -> "Freeform"
        EdgeAction.ONE_HANDED -> "One-Handed"
        EdgeAction.SPLIT_SCREEN -> "Split Screen"
        EdgeAction.SIDEBAR -> "Sidebar"
        EdgeAction.SCREEN_OFF -> "Screen Off"
        EdgeAction.SCREENSHOT -> "Screenshot"
        EdgeAction.LAUNCH_APP -> resolveAppLabel(pkg)
        EdgeAction.FLASHLIGHT -> "Flashlight"
        EdgeAction.PLAY_PAUSE -> "Play / Pause"
        EdgeAction.NEXT_TRACK -> "Next Track"
        EdgeAction.PREV_TRACK -> "Prev Track"
        EdgeAction.VOLUME_PANEL -> "Volume"
        EdgeAction.RINGER_MODE -> "Sound Mode"
        EdgeAction.AUTO_ROTATE -> "Auto-Rotate"
        EdgeAction.ASSISTANT -> "Assistant"
        EdgeAction.CIRCLE_TO_SEARCH -> "Circle Search"
    }

    private fun resolveAppLabel(pkg: String?): String {
        if (pkg.isNullOrBlank()) return "Open App"
        return appLabelCache.getOrPut(pkg) {
            runCatching {
                val pm = context.packageManager
                val info = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(info).toString().takeIf { it.isNotBlank() }
            }.getOrNull() ?: pkg.substringAfterLast('.')
        }
    }
}
