package com.ziadzero.hyperedge.core.config

import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.SwipeLength
import org.json.JSONObject

enum class AppRuleMode(val id: String) {
    INHERIT("inherit"),
    DISABLE("disable"),
    CUSTOM("custom");

    companion object {
        fun fromId(raw: String?): AppRuleMode =
            entries.firstOrNull { it.id == raw } ?: INHERIT
    }
}

data class ActionSlotOverride(
    val action: EdgeAction,
    val appPackage: String? = null,
) {
    fun sanitized(): ActionSlotOverride {
        val cleanPkg = if (action == EdgeAction.LAUNCH_APP) {
            appPackage?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        return ActionSlotOverride(action = action, appPackage = cleanPkg)
    }

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("action", action.id)
        if (action == EdgeAction.LAUNCH_APP && !appPackage.isNullOrBlank()) {
            put("appPackage", appPackage.trim())
        }
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?): ActionSlotOverride? {
            if (obj == null || !obj.has("action")) return null
            val act = EdgeAction.fromId(obj.optString("action", EdgeAction.NONE.id))
            val pkg = obj.optString("appPackage", "").takeIf { it.isNotBlank() }
            return ActionSlotOverride(action = act, appPackage = pkg).sanitized()
        }
    }
}

data class HandleActionOverrides(
    val straight: ActionSlotOverride? = null,
    val diagonalUp: ActionSlotOverride? = null,
    val diagonalDown: ActionSlotOverride? = null,
    val longStraight: ActionSlotOverride? = null,
    val longDiagonalUp: ActionSlotOverride? = null,
    val longDiagonalDown: ActionSlotOverride? = null,
    val holdStraight: ActionSlotOverride? = null,
    val holdDiagonalUp: ActionSlotOverride? = null,
    val holdDiagonalDown: ActionSlotOverride? = null,
) {
    fun slotFor(
        direction: GestureDirection,
        length: SwipeLength = SwipeLength.SHORT,
    ): ActionSlotOverride? = when (length) {
        SwipeLength.SHORT -> when (direction) {
            GestureDirection.STRAIGHT -> straight
            GestureDirection.DIAGONAL_UP -> diagonalUp
            GestureDirection.DIAGONAL_DOWN -> diagonalDown
        }
        SwipeLength.LONG -> when (direction) {
            GestureDirection.STRAIGHT -> longStraight
            GestureDirection.DIAGONAL_UP -> longDiagonalUp
            GestureDirection.DIAGONAL_DOWN -> longDiagonalDown
        }
        SwipeLength.HOLD -> when (direction) {
            GestureDirection.STRAIGHT -> holdStraight
            GestureDirection.DIAGONAL_UP -> holdDiagonalUp
            GestureDirection.DIAGONAL_DOWN -> holdDiagonalDown
        }
    }

    fun withSlot(
        direction: GestureDirection,
        length: SwipeLength,
        override: ActionSlotOverride?,
    ): HandleActionOverrides {
        val clean = override?.sanitized()
        return when (length) {
            SwipeLength.SHORT -> when (direction) {
                GestureDirection.STRAIGHT -> copy(straight = clean)
                GestureDirection.DIAGONAL_UP -> copy(diagonalUp = clean)
                GestureDirection.DIAGONAL_DOWN -> copy(diagonalDown = clean)
            }
            SwipeLength.LONG -> when (direction) {
                GestureDirection.STRAIGHT -> copy(longStraight = clean)
                GestureDirection.DIAGONAL_UP -> copy(longDiagonalUp = clean)
                GestureDirection.DIAGONAL_DOWN -> copy(longDiagonalDown = clean)
            }
            SwipeLength.HOLD -> when (direction) {
                GestureDirection.STRAIGHT -> copy(holdStraight = clean)
                GestureDirection.DIAGONAL_UP -> copy(holdDiagonalUp = clean)
                GestureDirection.DIAGONAL_DOWN -> copy(holdDiagonalDown = clean)
            }
        }
    }

    fun countOverrides(): Int {
        var n = 0
        if (straight != null) n++
        if (diagonalUp != null) n++
        if (diagonalDown != null) n++
        if (longStraight != null) n++
        if (longDiagonalUp != null) n++
        if (longDiagonalDown != null) n++
        if (holdStraight != null) n++
        if (holdDiagonalUp != null) n++
        if (holdDiagonalDown != null) n++
        return n
    }

    fun isEmpty(): Boolean = countOverrides() == 0

    fun sanitized(): HandleActionOverrides = HandleActionOverrides(
        straight = straight?.sanitized(),
        diagonalUp = diagonalUp?.sanitized(),
        diagonalDown = diagonalDown?.sanitized(),
        longStraight = longStraight?.sanitized(),
        longDiagonalUp = longDiagonalUp?.sanitized(),
        longDiagonalDown = longDiagonalDown?.sanitized(),
        holdStraight = holdStraight?.sanitized(),
        holdDiagonalUp = holdDiagonalUp?.sanitized(),
        holdDiagonalDown = holdDiagonalDown?.sanitized(),
    )

    fun toJsonObject(): JSONObject = JSONObject().apply {
        straight?.let { put("straight", it.toJsonObject()) }
        diagonalUp?.let { put("diagonalUp", it.toJsonObject()) }
        diagonalDown?.let { put("diagonalDown", it.toJsonObject()) }
        longStraight?.let { put("longStraight", it.toJsonObject()) }
        longDiagonalUp?.let { put("longDiagonalUp", it.toJsonObject()) }
        longDiagonalDown?.let { put("longDiagonalDown", it.toJsonObject()) }
        holdStraight?.let { put("holdStraight", it.toJsonObject()) }
        holdDiagonalUp?.let { put("holdDiagonalUp", it.toJsonObject()) }
        holdDiagonalDown?.let { put("holdDiagonalDown", it.toJsonObject()) }
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?): HandleActionOverrides {
            if (obj == null) return HandleActionOverrides()
            return HandleActionOverrides(
                straight = ActionSlotOverride.fromJsonObject(obj.optJSONObject("straight")),
                diagonalUp = ActionSlotOverride.fromJsonObject(obj.optJSONObject("diagonalUp")),
                diagonalDown = ActionSlotOverride.fromJsonObject(obj.optJSONObject("diagonalDown")),
                longStraight = ActionSlotOverride.fromJsonObject(obj.optJSONObject("longStraight")),
                longDiagonalUp = ActionSlotOverride.fromJsonObject(obj.optJSONObject("longDiagonalUp")),
                longDiagonalDown = ActionSlotOverride.fromJsonObject(obj.optJSONObject("longDiagonalDown")),
                holdStraight = ActionSlotOverride.fromJsonObject(obj.optJSONObject("holdStraight")),
                holdDiagonalUp = ActionSlotOverride.fromJsonObject(obj.optJSONObject("holdDiagonalUp")),
                holdDiagonalDown = ActionSlotOverride.fromJsonObject(obj.optJSONObject("holdDiagonalDown")),
            )
        }
    }
}

data class AppRule(
    /**
     * Template this rule was applied from, if any. Purely informational: applying a template copies
     * its content, so tweaking a template later does not silently rewrite unrelated apps.
     */
    val templateId: String? = null,
    val mode: AppRuleMode = AppRuleMode.INHERIT,
    val disableLeftEdge: Boolean = false,
    val disableRightEdge: Boolean = false,
    val disableInLandscapeOverride: Boolean? = null,
    val leftOverrides: HandleActionOverrides = HandleActionOverrides(),
    val rightOverrides: HandleActionOverrides = HandleActionOverrides(),
) {
    fun overridesFor(side: EdgeSide): HandleActionOverrides = when (side) {
        EdgeSide.LEFT -> leftOverrides
        EdgeSide.RIGHT -> rightOverrides
    }

    fun withHandleOverrides(side: EdgeSide, updated: HandleActionOverrides): AppRule = when (side) {
        EdgeSide.LEFT -> copy(leftOverrides = updated)
        EdgeSide.RIGHT -> copy(rightOverrides = updated)
    }

    fun isEffectiveNoOp(): Boolean {
        if (mode == AppRuleMode.INHERIT) return true
        if (mode == AppRuleMode.DISABLE) return false
        return !disableLeftEdge &&
            !disableRightEdge &&
            disableInLandscapeOverride == null &&
            leftOverrides.isEmpty() &&
            rightOverrides.isEmpty()
    }

    fun totalOverrideCount(): Int {
        if (mode != AppRuleMode.CUSTOM) return 0
        var count = leftOverrides.countOverrides() + rightOverrides.countOverrides()
        if (disableLeftEdge) count++
        if (disableRightEdge) count++
        if (disableInLandscapeOverride != null) count++
        return count
    }

    fun sanitized(): AppRule = when (mode) {
        AppRuleMode.INHERIT -> AppRule(mode = AppRuleMode.INHERIT)
        AppRuleMode.DISABLE -> AppRule(mode = AppRuleMode.DISABLE)
        AppRuleMode.CUSTOM -> copy(
            leftOverrides = leftOverrides.sanitized(),
            rightOverrides = rightOverrides.sanitized(),
        )
    }

    fun toJsonObject(): JSONObject = JSONObject().apply {
        templateId?.let { put("templateId", it) }
        put("mode", mode.id)
        if (mode == AppRuleMode.CUSTOM) {
            if (disableLeftEdge) put("disableLeft", true)
            if (disableRightEdge) put("disableRight", true)
            disableInLandscapeOverride?.let { put("disableInLandscape", it) }
            if (!leftOverrides.isEmpty()) put("left", leftOverrides.toJsonObject())
            if (!rightOverrides.isEmpty()) put("right", rightOverrides.toJsonObject())
        }
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?): AppRule? {
            if (obj == null) return null
            val mode = AppRuleMode.fromId(obj.optString("mode", AppRuleMode.INHERIT.id))
            val templateId = obj.optString("templateId", "").trim().takeIf { it.isNotEmpty() }
            val rule = when (mode) {
                AppRuleMode.INHERIT -> AppRule(mode = AppRuleMode.INHERIT, templateId = templateId)
                AppRuleMode.DISABLE -> AppRule(mode = AppRuleMode.DISABLE, templateId = templateId)
                AppRuleMode.CUSTOM -> AppRule(
                    templateId = templateId,
                    mode = AppRuleMode.CUSTOM,
                    disableLeftEdge = obj.optBoolean("disableLeft", false),
                    disableRightEdge = obj.optBoolean("disableRight", false),
                    disableInLandscapeOverride = if (obj.has("disableInLandscape") && !obj.isNull("disableInLandscape")) {
                        obj.optBoolean("disableInLandscape")
                    } else {
                        null
                    },
                    leftOverrides = HandleActionOverrides.fromJsonObject(obj.optJSONObject("left")),
                    rightOverrides = HandleActionOverrides.fromJsonObject(obj.optJSONObject("right")),
                )
            }
            return rule.sanitized().takeUnless { it.isEffectiveNoOp() }
        }
    }
}

/** Reusable per-app rule template: create once, apply to many packages. */
data class RuleTemplate(
    val id: String,
    val name: String,
    val rule: AppRule,
) {
    fun sanitized(): RuleTemplate = copy(
        id = id.trim(),
        name = name.trim().take(40).ifEmpty { "Template" },
        rule = rule.sanitized(),
    )

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("rule", rule.toJsonObject())
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?): RuleTemplate? {
            if (obj == null) return null
            val id = obj.optString("id", "").trim().ifEmpty { return null }
            val name = obj.optString("name", "").trim().ifEmpty { id }
            val rule = AppRule.fromJsonObject(obj.optJSONObject("rule")) ?: return null
            return RuleTemplate(id = id, name = name, rule = rule).sanitized()
        }
    }
}
