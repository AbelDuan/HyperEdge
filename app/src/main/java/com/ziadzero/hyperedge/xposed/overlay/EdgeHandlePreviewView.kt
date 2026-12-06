package com.ziadzero.hyperedge.xposed.overlay

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.Reflect

/**
 * Lightweight non-touchable edge handle strip overlay.
 * Hidden automatically when opacity == 0, disabled, or in landscape when configured.
 */
internal class EdgeHandlePreviewView(context: Context) : View(context) {

    companion object {
        private const val TYPE_DISPLAY_OVERLAY = 2026
        private const val TYPE_MAGNIFICATION_OVERLAY = 2027
        private const val TYPE_APPLICATION_OVERLAY = 2038
    }

    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rect = RectF()
    private var attached = false
    private var config = EdgeConfig()

    init {
        visibility = GONE
    }

    fun attachIfNeeded(wm: WindowManager, preferDisplayOverlay: Boolean = false) {
        if (attached) return
        EdgeLog.safeRun("HandlePreview.attach") {
            val primaryType = if (preferDisplayOverlay) TYPE_DISPLAY_OVERLAY else TYPE_MAGNIFICATION_OVERLAY
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                primaryType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                title = "HyperEdgeHandles"
                runCatching {
                    val current = Reflect.getIntField(this, "privateFlags")
                    Reflect.setIntField(this, "privateFlags", current or 0x20000000)
                }
            }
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
    }

    fun applyConfig(newConfig: EdgeConfig) {
        config = newConfig
        val hasVisibleHandle = newConfig.masterEnabled && (
            (newConfig.leftHandle.enabled && newConfig.leftHandle.alpha > 0.01f) ||
                (newConfig.rightHandle.enabled && newConfig.rightHandle.alpha > 0.01f)
            )
        visibility = if (hasVisibleHandle) VISIBLE else GONE
        if (hasVisibleHandle) invalidate()
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        if (visibility == VISIBLE) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (!config.masterEnabled || visibility != VISIBLE) return
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (isLandscape && config.disableInLandscape) return

        val stripWidth = 3.5f * density
        val radius = stripWidth / 2f

        if (config.leftHandle.enabled && config.leftHandle.alpha > 0.01f) {
            val (top, bottom) = config.leftHandle.computeVerticalBoundsPx(height)
            paint.color = Color.argb((config.leftHandle.alpha * 255).toInt().coerceIn(0, 255), 140, 175, 255)
            rect.set(0f, top, stripWidth, bottom)
            canvas.drawRoundRect(rect, radius, radius, paint)
        }

        if (config.rightHandle.enabled && config.rightHandle.alpha > 0.01f) {
            val (top, bottom) = config.rightHandle.computeVerticalBoundsPx(height)
            paint.color = Color.argb((config.rightHandle.alpha * 255).toInt().coerceIn(0, 255), 140, 175, 255)
            rect.set(width - stripWidth, top, width.toFloat(), bottom)
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }
}
