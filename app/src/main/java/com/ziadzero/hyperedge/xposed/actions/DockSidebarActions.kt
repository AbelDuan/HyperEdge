package com.ziadzero.hyperedge.xposed.actions

import android.content.Context
import android.provider.Settings
import com.ziadzero.hyperedge.xposed.EdgeLog

/**
 * Requests the native HyperOS sidebar ("侧边应用栏" / GlobalDock) from inside `system_server`'s
 * SystemUI process.
 *
 * The sidebar itself is rendered by `com.miui.securitycenter`
 * (`com.miui.gamebooster.service.DockWindowManagerService` -> `DockWindowManager.showSidebar()`).
 * Its binder (`com.miui.sidebar.ISidebarOverlay`) is guarded by
 * `com.miui.securitycenter.permission.ACCESS_SECURITY_CENTER_PROVIDER`, which only the launcher
 * and the security center itself hold, so SystemUI cannot bind it directly.
 *
 * SystemUI *does* hold `android.permission.WRITE_SECURE_SETTINGS`, so the request is forwarded
 * through a private `Settings.Global` counter. [com.ziadzero.hyperedge.xposed.dock.DockSidebarBridge]
 * observes that key inside the security-center process and invokes the native entry point there,
 * which keeps the action on the exact code path the launcher itself uses.
 */
internal object DockSidebarActions {

    /** Global settings key polled by the security-center bridge; only the counter value matters. */
    const val SETTING_KEY = "hyperedge_sidebar_request"

    /** Screen-space touch that opened the gesture; the bridge uses X to pick the edge. */
    const val ANCHOR_X_KEY = "hyperedge_sidebar_anchor_x"
    const val ANCHOR_KEY = "hyperedge_sidebar_anchor_y"

    fun requestSidebar(context: Context, anchorX: Float? = null, anchorY: Float? = null) {
        val resolver = context.contentResolver
        val next = Settings.Global.getInt(resolver, SETTING_KEY, 0) + 1
        runCatching {
            if (anchorY != null && anchorY > 0f) {
                Settings.Global.putInt(resolver, ANCHOR_KEY, anchorY.toInt())
            }
            if (anchorX != null && anchorX >= 0f) {
                Settings.Global.putInt(resolver, ANCHOR_X_KEY, anchorX.toInt())
            }
            Settings.Global.putInt(resolver, SETTING_KEY, next)
            EdgeLog.d("Sidebar request dispatched (#$next, anchor=${anchorX?.toInt() ?: -1},${anchorY?.toInt() ?: -1})")
        }.onFailure {
            EdgeLog.e("Sidebar request rejected by settings provider", it)
        }
    }
}
