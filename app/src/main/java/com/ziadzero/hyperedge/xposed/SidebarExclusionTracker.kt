package com.ziadzero.hyperedge.xposed

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.ziadzero.hyperedge.core.gesture.SidebarExclusion
import com.ziadzero.hyperedge.core.gesture.SidebarRect
import com.ziadzero.hyperedge.core.model.EdgeSide
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Observes `Settings.Secure["sidebar_bounds"]` in-process and caches the parsed rectangles
 * so 120Hz touch handling performs zero IPC on the hot path while yielding the HyperOS Sidebar
 * region whenever the Sidebar pill moves, opens, or hides.
 */
internal object SidebarExclusionTracker {

    private const val KEY_SIDEBAR_BOUNDS = "sidebar_bounds"

    private val registered = AtomicBoolean(false)

    @Volatile
    private var currentRects: List<SidebarRect> = emptyList()

    fun ensureRegistered(context: Context) {
        if (!registered.compareAndSet(false, true)) return
        EdgeLog.safeRun("SidebarExclusionTracker.register") {
            val appCtx = context.applicationContext ?: context
            val cr = appCtx.contentResolver
            refresh(cr)
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    refresh(cr)
                }
            }
            val uri = Settings.Secure.getUriFor(KEY_SIDEBAR_BOUNDS)
            cr.registerContentObserver(uri, false, observer)
        }
    }

    private fun refresh(cr: ContentResolver) {
        val raw = runCatching { Settings.Secure.getString(cr, KEY_SIDEBAR_BOUNDS) }.getOrNull()
        currentRects = SidebarExclusion.parseBoundsJson(raw)
    }

    fun isPointInSidebarZone(x: Float, y: Float, screenWidthPx: Int, density: Float): Boolean =
        SidebarExclusion.isPointInSidebarZone(x, y, screenWidthPx, density, currentRects)

    fun isSideYInSidebarZone(side: EdgeSide, y: Float, screenWidthPx: Int, density: Float): Boolean =
        SidebarExclusion.isSideYInSidebarZone(side, y, screenWidthPx, density, currentRects)
}
