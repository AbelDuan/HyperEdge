package com.ziadzero.hyperedge.xposed.actions

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.ziadzero.hyperedge.xposed.EdgeLog

/**
 * 调用 MiniTouchpad 的显式广播接口。
 *
 * 把本次边缘手势的触点和所在边一起发过去，触控板就能按位置显示，
 * 并在同侧再次触发时切换开关、在另一侧触发时移动到那边。
 */
internal object TouchpadActions {
    private const val PACKAGE = "com.mitp.pad"
    private const val RECEIVER = "com.mitp.pad.PadControlReceiver"

    fun toggle(context: Context, anchorX: Float?, anchorY: Float?) {
        EdgeLog.safeRun("Touchpad.toggle") {
            val metrics = context.resources.displayMetrics
            val x = anchorX?.takeIf { it >= 0f }
            val y = anchorY?.takeIf { it >= 0f }
            val side = when {
                x == null -> null
                x < metrics.widthPixels / 2f -> "left"
                else -> "right"
            }
            val intent = Intent("com.mitp.pad.action.CONTROL")
                .setComponent(ComponentName(PACKAGE, RECEIVER))
                .putExtra("com.mitp.pad.extra.MODE", "toggle")
            if (side != null) intent.putExtra("com.mitp.pad.extra.SIDE", side)
            if (x != null) intent.putExtra("com.mitp.pad.extra.X", x)
            if (y != null) intent.putExtra("com.mitp.pad.extra.Y", y)
            if (y != null && metrics.heightPixels > 0) {
                intent.putExtra(
                    "com.mitp.pad.extra.Y_FRACTION",
                    (y / metrics.heightPixels).coerceIn(0f, 1f),
                )
            }
            context.sendBroadcast(intent)
            EdgeLog.d("Touchpad toggle side=$side x=$x y=$y screen=${metrics.widthPixels}x${metrics.heightPixels}")
        }
    }
}
