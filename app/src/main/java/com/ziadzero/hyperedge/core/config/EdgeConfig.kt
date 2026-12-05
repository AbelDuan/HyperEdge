package com.ziadzero.hyperedge.core.config

import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.EdgeAction
import org.json.JSONObject

object EdgePrefs {
    const val MODULE_PACKAGE = "com.ziadzero.hyperedge"
    const val PREFS_NAME = "hyperedge_prefs"
    const val KEY_CONFIG_JSON = "config_json"
    const val ACTION_EXECUTE_ACTION = "com.ziadzero.hyperedge.ACTION_EXECUTE_ACTION"
    const val EXTRA_ACTION_ID = "action_id"
    const val EXTRA_APP_PACKAGE = "app_package"
}

data class HandleConfig(
    val enabled: Boolean = true,
    val widthDp: Float = 20f,
    val heightPercent: Float = 48f,
    val positionPercent: Float = 62f,
    val alpha: Float = 0f,
    val straightAction: EdgeAction = EdgeAction.BACK,
    val diagonalUpAction: EdgeAction = EdgeAction.RECENTS,
    val diagonalDownAction: EdgeAction = EdgeAction.CONTROL_CENTER,
    val straightAppPackage: String? = null,
    val diagonalUpAppPackage: String? = null,
    val diagonalDownAppPackage: String? = null,
) {
    fun actionFor(direction: GestureDirection): EdgeAction = when (direction) {
        GestureDirection.STRAIGHT -> straightAction
        GestureDirection.DIAGONAL_UP -> diagonalUpAction
        GestureDirection.DIAGONAL_DOWN -> diagonalDownAction
    }

    fun appPackageFor(direction: GestureDirection): String? = when (direction) {
        GestureDirection.STRAIGHT -> straightAppPackage
        GestureDirection.DIAGONAL_UP -> diagonalUpAppPackage
        GestureDirection.DIAGONAL_DOWN -> diagonalDownAppPackage
    }?.takeIf { actionFor(direction) == EdgeAction.LAUNCH_APP && it.isNotBlank() }

    fun withDirectionAction(
        direction: GestureDirection,
        action: EdgeAction,
        appPackage: String? = null,
    ): HandleConfig {
        val cleanPkg = if (action == EdgeAction.LAUNCH_APP) appPackage?.trim()?.takeIf { it.isNotEmpty() } else null
        return when (direction) {
            GestureDirection.STRAIGHT -> copy(straightAction = action, straightAppPackage = cleanPkg)
            GestureDirection.DIAGONAL_UP -> copy(diagonalUpAction = action, diagonalUpAppPackage = cleanPkg)
            GestureDirection.DIAGONAL_DOWN -> copy(diagonalDownAction = action, diagonalDownAppPackage = cleanPkg)
        }
    }

    /**
     * Computes clamped [topPx, bottomPx] vertical touch bounds in screen coordinates.
     * `positionPercent` defines the center of the handle along the screen height.
     */
    fun computeVerticalBoundsPx(screenHeightPx: Int): Pair<Float, Float> {
        if (screenHeightPx <= 0) return 0f to 0f
        val clampedHeightPct = heightPercent.coerceIn(10f, 95f)
        val clampedPosPct = positionPercent.coerceIn(5f, 95f)
        val hPx = screenHeightPx * (clampedHeightPct / 100f)
        val centerPx = screenHeightPx * (clampedPosPct / 100f)
        var top = centerPx - hPx / 2f
        var bottom = centerPx + hPx / 2f
        if (top < 0f) {
            bottom -= top
            top = 0f
        }
        if (bottom > screenHeightPx) {
            val overflow = bottom - screenHeightPx
            top = (top - overflow).coerceAtLeast(0f)
            bottom = screenHeightPx.toFloat()
        }
        return top to bottom
    }

    fun sanitized(): HandleConfig = copy(
        widthDp = widthDp.coerceIn(10f, 56f),
        heightPercent = heightPercent.coerceIn(10f, 95f),
        positionPercent = positionPercent.coerceIn(5f, 95f),
        alpha = alpha.coerceIn(0f, 0.9f),
        straightAppPackage = if (straightAction == EdgeAction.LAUNCH_APP) {
            straightAppPackage?.trim()?.takeIf { it.isNotEmpty() }
        } else null,
        diagonalUpAppPackage = if (diagonalUpAction == EdgeAction.LAUNCH_APP) {
            diagonalUpAppPackage?.trim()?.takeIf { it.isNotEmpty() }
        } else null,
        diagonalDownAppPackage = if (diagonalDownAction == EdgeAction.LAUNCH_APP) {
            diagonalDownAppPackage?.trim()?.takeIf { it.isNotEmpty() }
        } else null,
    )

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        put("widthDp", widthDp.toDouble())
        put("heightPercent", heightPercent.toDouble())
        put("positionPercent", positionPercent.toDouble())
        put("alpha", alpha.toDouble())
        put("straightAction", straightAction.id)
        put("diagonalUpAction", diagonalUpAction.id)
        put("diagonalDownAction", diagonalDownAction.id)
        straightAppPackage?.takeIf { straightAction == EdgeAction.LAUNCH_APP && it.isNotBlank() }?.let {
            put("straightAppPackage", it)
        }
        diagonalUpAppPackage?.takeIf { diagonalUpAction == EdgeAction.LAUNCH_APP && it.isNotBlank() }?.let {
            put("diagonalUpAppPackage", it)
        }
        diagonalDownAppPackage?.takeIf { diagonalDownAction == EdgeAction.LAUNCH_APP && it.isNotBlank() }?.let {
            put("diagonalDownAppPackage", it)
        }
    }

    companion object {
        fun defaultLeft(): HandleConfig = HandleConfig(
            enabled = true,
            widthDp = 20f,
            heightPercent = 48f,
            positionPercent = 62f,
            alpha = 0f,
            straightAction = EdgeAction.BACK,
            diagonalUpAction = EdgeAction.PREVIOUS_APP,
            diagonalDownAction = EdgeAction.NOTIFICATIONS,
        )

        fun defaultRight(): HandleConfig = HandleConfig(
            enabled = true,
            widthDp = 20f,
            heightPercent = 48f,
            positionPercent = 62f,
            alpha = 0f,
            straightAction = EdgeAction.BACK,
            diagonalUpAction = EdgeAction.RECENTS,
            diagonalDownAction = EdgeAction.CONTROL_CENTER,
        )

        fun fromJsonObject(obj: JSONObject?, fallback: HandleConfig): HandleConfig {
            if (obj == null) return fallback
            return HandleConfig(
                enabled = obj.optBoolean("enabled", fallback.enabled),
                widthDp = obj.optDouble("widthDp", fallback.widthDp.toDouble()).toFloat(),
                heightPercent = obj.optDouble("heightPercent", fallback.heightPercent.toDouble()).toFloat(),
                positionPercent = obj.optDouble("positionPercent", fallback.positionPercent.toDouble()).toFloat(),
                alpha = obj.optDouble("alpha", fallback.alpha.toDouble()).toFloat(),
                straightAction = EdgeAction.fromId(obj.optString("straightAction", fallback.straightAction.id)),
                diagonalUpAction = EdgeAction.fromId(obj.optString("diagonalUpAction", fallback.diagonalUpAction.id)),
                diagonalDownAction = EdgeAction.fromId(obj.optString("diagonalDownAction", fallback.diagonalDownAction.id)),
                straightAppPackage = obj.optString("straightAppPackage", "").takeIf { it.isNotBlank() } ?: fallback.straightAppPackage,
                diagonalUpAppPackage = obj.optString("diagonalUpAppPackage", "").takeIf { it.isNotBlank() } ?: fallback.diagonalUpAppPackage,
                diagonalDownAppPackage = obj.optString("diagonalDownAppPackage", "").takeIf { it.isNotBlank() } ?: fallback.diagonalDownAppPackage,
            ).sanitized()
        }
    }
}

data class EdgeConfig(
    val masterEnabled: Boolean = true,
    val triggerDistanceDp: Float = 55f,
    val diagonalAngleDeg: Float = 32f,
    val hapticEnabled: Boolean = true,
    val disableInLandscape: Boolean = true,
    val showActionBadge: Boolean = false,
    val leftHandle: HandleConfig = HandleConfig.defaultLeft(),
    val rightHandle: HandleConfig = HandleConfig.defaultRight(),
) {
    fun handleFor(side: EdgeSide): HandleConfig = when (side) {
        EdgeSide.LEFT -> leftHandle
        EdgeSide.RIGHT -> rightHandle
    }

    fun sanitized(): EdgeConfig = copy(
        triggerDistanceDp = triggerDistanceDp.coerceIn(24f, 96f),
        diagonalAngleDeg = diagonalAngleDeg.coerceIn(18f, 45f),
        leftHandle = leftHandle.sanitized(),
        rightHandle = rightHandle.sanitized(),
    )

    fun toJson(): String = JSONObject().apply {
        put("masterEnabled", masterEnabled)
        put("triggerDistanceDp", triggerDistanceDp.toDouble())
        put("diagonalAngleDeg", diagonalAngleDeg.toDouble())
        put("hapticEnabled", hapticEnabled)
        put("disableInLandscape", disableInLandscape)
        put("showActionBadge", showActionBadge)
        put("leftHandle", leftHandle.toJsonObject())
        put("rightHandle", rightHandle.toJsonObject())
    }.toString()

    companion object {
        fun fromJson(raw: String?): EdgeConfig {
            if (raw.isNullOrBlank()) return EdgeConfig()
            return runCatching {
                val obj = JSONObject(raw)
                EdgeConfig(
                    masterEnabled = obj.optBoolean("masterEnabled", true),
                    triggerDistanceDp = obj.optDouble("triggerDistanceDp", 55.0).toFloat(),
                    diagonalAngleDeg = obj.optDouble("diagonalAngleDeg", 32.0).toFloat(),
                    hapticEnabled = obj.optBoolean("hapticEnabled", true),
                    disableInLandscape = obj.optBoolean("disableInLandscape", true),
                    showActionBadge = obj.optBoolean("showActionBadge", false),
                    leftHandle = HandleConfig.fromJsonObject(
                        obj.optJSONObject("leftHandle"),
                        HandleConfig.defaultLeft(),
                    ),
                    rightHandle = HandleConfig.fromJsonObject(
                        obj.optJSONObject("rightHandle"),
                        HandleConfig.defaultRight(),
                    ),
                ).sanitized()
            }.getOrElse { EdgeConfig() }
        }
    }
}
