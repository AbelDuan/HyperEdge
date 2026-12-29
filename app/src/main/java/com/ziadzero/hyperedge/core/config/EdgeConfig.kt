package com.ziadzero.hyperedge.core.config

import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.SwipeLength
import org.json.JSONArray
import org.json.JSONObject

object EdgePrefs {
    const val MODULE_PACKAGE = "io.github.ziadzero0.hyperedge"
    const val PREFS_NAME = "hyperedge_prefs"
    const val KEY_CONFIG_JSON = "config_json"
    const val ACTION_EXECUTE_ACTION = "io.github.ziadzero0.hyperedge.ACTION_EXECUTE_ACTION"
    const val EXTRA_ACTION_ID = "action_id"
    const val EXTRA_APP_PACKAGE = "app_package"
    const val EXTRA_ANCHOR_X = "anchor_x"
    const val EXTRA_ANCHOR_Y = "anchor_y"
    const val EXTRA_DISPLAY_ID = "display_id"
}

data class HandleConfig(
    val enabled: Boolean = true,
    val widthDp: Float = 20.1063385f,
    val heightPercent: Float = 65.1116f,
    val positionPercent: Float = 90f,
    val alpha: Float = 0f,
    val straightAction: EdgeAction = EdgeAction.BACK,
    val diagonalUpAction: EdgeAction = EdgeAction.NOTIFICATIONS,
    val diagonalDownAction: EdgeAction = EdgeAction.BACK,
    val straightAppPackage: String? = null,
    val diagonalUpAppPackage: String? = null,
    val diagonalDownAppPackage: String? = null,
    val longStraightAction: EdgeAction = EdgeAction.BACK,
    val longDiagonalUpAction: EdgeAction = EdgeAction.TOUCHPAD,
    val longDiagonalDownAction: EdgeAction = EdgeAction.PREVIOUS_APP,
    val longStraightAppPackage: String? = null,
    val longDiagonalUpAppPackage: String? = null,
    val longDiagonalDownAppPackage: String? = null,
    val holdStraightAction: EdgeAction = EdgeAction.SIDEBAR,
    val holdDiagonalUpAction: EdgeAction = EdgeAction.LAUNCH_APP,
    val holdDiagonalDownAction: EdgeAction = EdgeAction.TASK_LIST,
    val holdStraightAppPackage: String? = null,
    val holdDiagonalUpAppPackage: String? = "cn.paperfly.workbench",
    val holdDiagonalDownAppPackage: String? = null,
) {
    fun actionFor(
        direction: GestureDirection,
        length: SwipeLength = SwipeLength.SHORT,
    ): EdgeAction = when (length) {
        SwipeLength.SHORT -> when (direction) {
            GestureDirection.STRAIGHT -> straightAction
            GestureDirection.DIAGONAL_UP -> diagonalUpAction
            GestureDirection.DIAGONAL_DOWN -> diagonalDownAction
        }
        SwipeLength.LONG -> when (direction) {
            GestureDirection.STRAIGHT -> longStraightAction
            GestureDirection.DIAGONAL_UP -> longDiagonalUpAction
            GestureDirection.DIAGONAL_DOWN -> longDiagonalDownAction
        }
        SwipeLength.HOLD -> when (direction) {
            GestureDirection.STRAIGHT -> holdStraightAction
            GestureDirection.DIAGONAL_UP -> holdDiagonalUpAction
            GestureDirection.DIAGONAL_DOWN -> holdDiagonalDownAction
        }
    }

    fun hasLongActionFor(direction: GestureDirection): Boolean =
        actionFor(direction, SwipeLength.LONG) != EdgeAction.NONE

    fun appPackageFor(
        direction: GestureDirection,
        length: SwipeLength = SwipeLength.SHORT,
    ): String? {
        val raw = when (length) {
            SwipeLength.SHORT -> when (direction) {
                GestureDirection.STRAIGHT -> straightAppPackage
                GestureDirection.DIAGONAL_UP -> diagonalUpAppPackage
                GestureDirection.DIAGONAL_DOWN -> diagonalDownAppPackage
            }
            SwipeLength.LONG -> when (direction) {
                GestureDirection.STRAIGHT -> longStraightAppPackage
                GestureDirection.DIAGONAL_UP -> longDiagonalUpAppPackage
                GestureDirection.DIAGONAL_DOWN -> longDiagonalDownAppPackage
            }
            SwipeLength.HOLD -> when (direction) {
                GestureDirection.STRAIGHT -> holdStraightAppPackage
                GestureDirection.DIAGONAL_UP -> holdDiagonalUpAppPackage
                GestureDirection.DIAGONAL_DOWN -> holdDiagonalDownAppPackage
            }
        }
        return raw?.takeIf { actionFor(direction, length) == EdgeAction.LAUNCH_APP && it.isNotBlank() }
    }

    fun withDirectionAction(
        direction: GestureDirection,
        action: EdgeAction,
        appPackage: String? = null,
        length: SwipeLength = SwipeLength.SHORT,
    ): HandleConfig {
        val cleanPkg = if (action == EdgeAction.LAUNCH_APP) appPackage?.trim()?.takeIf { it.isNotEmpty() } else null
        return when (length) {
            SwipeLength.SHORT -> when (direction) {
                GestureDirection.STRAIGHT -> copy(straightAction = action, straightAppPackage = cleanPkg)
                GestureDirection.DIAGONAL_UP -> copy(diagonalUpAction = action, diagonalUpAppPackage = cleanPkg)
                GestureDirection.DIAGONAL_DOWN -> copy(diagonalDownAction = action, diagonalDownAppPackage = cleanPkg)
            }
            SwipeLength.LONG -> when (direction) {
                GestureDirection.STRAIGHT -> copy(longStraightAction = action, longStraightAppPackage = cleanPkg)
                GestureDirection.DIAGONAL_UP -> copy(longDiagonalUpAction = action, longDiagonalUpAppPackage = cleanPkg)
                GestureDirection.DIAGONAL_DOWN -> copy(longDiagonalDownAction = action, longDiagonalDownAppPackage = cleanPkg)
            }
            SwipeLength.HOLD -> when (direction) {
                GestureDirection.STRAIGHT -> copy(holdStraightAction = action, holdStraightAppPackage = cleanPkg)
                GestureDirection.DIAGONAL_UP -> copy(holdDiagonalUpAction = action, holdDiagonalUpAppPackage = cleanPkg)
                GestureDirection.DIAGONAL_DOWN -> copy(holdDiagonalDownAction = action, holdDiagonalDownAppPackage = cleanPkg)
            }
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
        straightAppPackage = cleanPackageFor(straightAction, straightAppPackage),
        diagonalUpAppPackage = cleanPackageFor(diagonalUpAction, diagonalUpAppPackage),
        diagonalDownAppPackage = cleanPackageFor(diagonalDownAction, diagonalDownAppPackage),
        longStraightAppPackage = cleanPackageFor(longStraightAction, longStraightAppPackage),
        longDiagonalUpAppPackage = cleanPackageFor(longDiagonalUpAction, longDiagonalUpAppPackage),
        longDiagonalDownAppPackage = cleanPackageFor(longDiagonalDownAction, longDiagonalDownAppPackage),
        holdStraightAppPackage = cleanPackageFor(holdStraightAction, holdStraightAppPackage),
        holdDiagonalUpAppPackage = cleanPackageFor(holdDiagonalUpAction, holdDiagonalUpAppPackage),
        holdDiagonalDownAppPackage = cleanPackageFor(holdDiagonalDownAction, holdDiagonalDownAppPackage),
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
        putAppPackageIfSet("straightAppPackage", straightAction, straightAppPackage)
        putAppPackageIfSet("diagonalUpAppPackage", diagonalUpAction, diagonalUpAppPackage)
        putAppPackageIfSet("diagonalDownAppPackage", diagonalDownAction, diagonalDownAppPackage)
        put("longStraightAction", longStraightAction.id)
        put("longDiagonalUpAction", longDiagonalUpAction.id)
        put("longDiagonalDownAction", longDiagonalDownAction.id)
        putAppPackageIfSet("longStraightAppPackage", longStraightAction, longStraightAppPackage)
        putAppPackageIfSet("longDiagonalUpAppPackage", longDiagonalUpAction, longDiagonalUpAppPackage)
        putAppPackageIfSet("longDiagonalDownAppPackage", longDiagonalDownAction, longDiagonalDownAppPackage)
        put("holdStraightAction", holdStraightAction.id)
        put("holdDiagonalUpAction", holdDiagonalUpAction.id)
        put("holdDiagonalDownAction", holdDiagonalDownAction.id)
        putAppPackageIfSet("holdStraightAppPackage", holdStraightAction, holdStraightAppPackage)
        putAppPackageIfSet("holdDiagonalUpAppPackage", holdDiagonalUpAction, holdDiagonalUpAppPackage)
        putAppPackageIfSet("holdDiagonalDownAppPackage", holdDiagonalDownAction, holdDiagonalDownAppPackage)
    }

    private fun cleanPackageFor(action: EdgeAction, pkg: String?): String? =
        if (action == EdgeAction.LAUNCH_APP) pkg?.trim()?.takeIf { it.isNotEmpty() } else null

    private fun JSONObject.putAppPackageIfSet(key: String, action: EdgeAction, pkg: String?) {
        pkg?.takeIf { action == EdgeAction.LAUNCH_APP && it.isNotBlank() }?.let { put(key, it) }
    }

    companion object {
        fun defaultLeft(): HandleConfig = HandleConfig(
            enabled = true,
            widthDp = 20f,
            heightPercent = 65.46142f,
            positionPercent = 90f,
            alpha = 0f,
            straightAction = EdgeAction.BACK,
            diagonalUpAction = EdgeAction.NOTIFICATIONS,
            diagonalDownAction = EdgeAction.BACK,
            longStraightAction = EdgeAction.BACK,
            longDiagonalUpAction = EdgeAction.TOUCHPAD,
            longDiagonalDownAction = EdgeAction.PREVIOUS_APP,
            holdStraightAction = EdgeAction.SIDEBAR,
            holdDiagonalUpAction = EdgeAction.LAUNCH_APP,
            holdDiagonalDownAction = EdgeAction.TASK_LIST,
            holdDiagonalUpAppPackage = "cn.paperfly.workbench",
        )

        fun defaultRight(): HandleConfig = HandleConfig(
            enabled = true,
            widthDp = 20.1063385f,
            heightPercent = 65.1116f,
            positionPercent = 90f,
            alpha = 0f,
            straightAction = EdgeAction.BACK,
            diagonalUpAction = EdgeAction.NOTIFICATIONS,
            diagonalDownAction = EdgeAction.BACK,
            longStraightAction = EdgeAction.BACK,
            longDiagonalUpAction = EdgeAction.TOUCHPAD,
            longDiagonalDownAction = EdgeAction.PREVIOUS_APP,
            holdStraightAction = EdgeAction.SIDEBAR,
            holdDiagonalUpAction = EdgeAction.LAUNCH_APP,
            holdDiagonalDownAction = EdgeAction.TASK_LIST,
            holdDiagonalUpAppPackage = "cn.paperfly.workbench",
        )

        fun defaultOuterRight(): HandleConfig = HandleConfig(
            enabled = true,
            widthDp = 19.905882f,
            heightPercent = 60.09727f,
            positionPercent = 90f,
            alpha = 0f,
            straightAction = EdgeAction.BACK,
            diagonalUpAction = EdgeAction.NOTIFICATIONS,
            diagonalDownAction = EdgeAction.BACK,
            longStraightAction = EdgeAction.SIDEBAR,
            longDiagonalUpAction = EdgeAction.PREVIOUS_APP,
            longDiagonalDownAction = EdgeAction.PREVIOUS_APP,
            holdStraightAction = EdgeAction.NONE,
            holdDiagonalUpAction = EdgeAction.NONE,
            holdDiagonalDownAction = EdgeAction.NONE,
            holdStraightAppPackage = null,
            holdDiagonalUpAppPackage = null,
            holdDiagonalDownAppPackage = null,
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
                longStraightAction = EdgeAction.fromId(obj.optString("longStraightAction", fallback.longStraightAction.id)),
                longDiagonalUpAction = EdgeAction.fromId(obj.optString("longDiagonalUpAction", fallback.longDiagonalUpAction.id)),
                longDiagonalDownAction = EdgeAction.fromId(obj.optString("longDiagonalDownAction", fallback.longDiagonalDownAction.id)),
                longStraightAppPackage = obj.optString("longStraightAppPackage", "").takeIf { it.isNotBlank() } ?: fallback.longStraightAppPackage,
                longDiagonalUpAppPackage = obj.optString("longDiagonalUpAppPackage", "").takeIf { it.isNotBlank() } ?: fallback.longDiagonalUpAppPackage,
                longDiagonalDownAppPackage = obj.optString("longDiagonalDownAppPackage", "").takeIf { it.isNotBlank() } ?: fallback.longDiagonalDownAppPackage,
                holdStraightAction = EdgeAction.fromId(obj.optString("holdStraightAction", fallback.holdStraightAction.id)),
                holdDiagonalUpAction = EdgeAction.fromId(obj.optString("holdDiagonalUpAction", fallback.holdDiagonalUpAction.id)),
                holdDiagonalDownAction = EdgeAction.fromId(obj.optString("holdDiagonalDownAction", fallback.holdDiagonalDownAction.id)),
                holdStraightAppPackage = obj.optString("holdStraightAppPackage", "").takeIf { it.isNotBlank() } ?: fallback.holdStraightAppPackage,
                holdDiagonalUpAppPackage = obj.optString("holdDiagonalUpAppPackage", "").takeIf { it.isNotBlank() } ?: fallback.holdDiagonalUpAppPackage,
                holdDiagonalDownAppPackage = obj.optString("holdDiagonalDownAppPackage", "").takeIf { it.isNotBlank() } ?: fallback.holdDiagonalDownAppPackage,
            ).sanitized().let { h ->
                // Migration from the 2-tier model: a long-swipe TASK_SWITCH used to open the
                // task card strip on hold. Keep that behaviour by putting TASK_LIST in the new
                // hold slot when the config predates the hold fields.
                fun migrate(direction: GestureDirection, hasHoldKey: Boolean, holdSlot: EdgeAction): EdgeAction =
                    if (!hasHoldKey && h.actionFor(direction, SwipeLength.LONG) == EdgeAction.TASK_SWITCH &&
                        holdSlot == EdgeAction.NONE
                    ) EdgeAction.TASK_LIST else holdSlot
                h.copy(
                    holdStraightAction = migrate(
                        GestureDirection.STRAIGHT, obj.has("holdStraightAction"), h.holdStraightAction,
                    ),
                    holdDiagonalUpAction = migrate(
                        GestureDirection.DIAGONAL_UP, obj.has("holdDiagonalUpAction"), h.holdDiagonalUpAction,
                    ),
                    holdDiagonalDownAction = migrate(
                        GestureDirection.DIAGONAL_DOWN, obj.has("holdDiagonalDownAction"), h.holdDiagonalDownAction,
                    ),
                )
            }
        }
    }
}

/** Default "游戏" rule template (matches the operator's current configuration). */
private fun defaultGameTemplate(): RuleTemplate = RuleTemplate(
    id = "tmxk2ue7h",
    name = "游戏",
    rule = AppRule(
        mode = AppRuleMode.CUSTOM,
        leftOverrides = HandleActionOverrides(
            diagonalUp = ActionSlotOverride(EdgeAction.NONE),
            diagonalDown = ActionSlotOverride(EdgeAction.NONE),
            longStraight = ActionSlotOverride(EdgeAction.SIDEBAR),
            longDiagonalUp = ActionSlotOverride(EdgeAction.NONE),
            longDiagonalDown = ActionSlotOverride(EdgeAction.NONE),
        ),
        rightOverrides = HandleActionOverrides(
            diagonalUp = ActionSlotOverride(EdgeAction.NONE),
            diagonalDown = ActionSlotOverride(EdgeAction.NONE),
            longDiagonalUp = ActionSlotOverride(EdgeAction.NONE),
            longDiagonalDown = ActionSlotOverride(EdgeAction.NONE),
        ),
    ),
)

data class EdgeConfig(
    val masterEnabled: Boolean = true,
    val triggerDistancePercent: Float = 30.427225f,
    val longSwipeEnabled: Boolean = true,
    val longSwipeDistancePercent: Float = 56.25425f,
    /**
     * How long the finger must stay still at the long-swipe position before the long action
     * fires. 0 disables the wait (the long action commits on release as before).
     */
    val longSwipeHoldDelayMs: Int = 119,
    /** true: the hold action fires as soon as the delay elapses (after the tap); false: wait for release. */
    val longSwipeHoldAutoFire: Boolean = true,
    /**
     * Swipe-then-hold tier: no distance threshold at all. Any swipe that has activated can be
     * held still for the delay; independent from the long swipe.
     */
    val holdSwipeEnabled: Boolean = true,
    val diagonalAngleDeg: Float = 29.362745f,
    val hapticEnabled: Boolean = true,
    val disableInLandscape: Boolean = false,
    val showActionBadge: Boolean = false,
    /** Write per-gesture debug traces to logcat; off in normal use. */
    val verboseLogging: Boolean = false,
    /**
     * Cover-screen distance overrides. The inner panel and the cover panel have different
     * densities and widths, so one percentage pair cannot feel identical on both; null keeps the
     * global value for that panel.
     */
    val outerScreenTriggerPercent: Float? = 24.795097f,
    val outerScreenLongSwipePercent: Float? = 38.235294f,
    /** Cover-panel handle geometry, per side; null keeps the global handle. */
    val outerLeftHandle: HandleConfig? = null,
    val outerRightHandle: HandleConfig? = HandleConfig.defaultOuterRight(),
    val leftHandle: HandleConfig = HandleConfig.defaultLeft(),
    val rightHandle: HandleConfig = HandleConfig.defaultRight(),
    val appRules: Map<String, AppRule> = emptyMap(),
    /** Reusable rule templates; applying one copies its content into the selected apps. */
    val templates: List<RuleTemplate> = listOf(defaultGameTemplate()),
    /** Packages the user marked as games on top of the system's own game flags. */
    val customGamePackages: Set<String> = setOf("com.tencent.jkchess", "com.droiddeck.launcher"),
    /** Rule template applied to game packages that have no explicit rule of their own. */
    val gameTemplateId: String? = "tmxk2ue7h",
    /** Standalone game-mode rule; takes precedence over [gameTemplateId] for game packages. */
    val gameRule: AppRule? = null,
    /**
     * Recent-task card strip sensitivity, 100 = 32dp of finger travel per card.
     * Higher values need less movement to switch cards.
     */
    val taskSwitchSensitivityPercent: Float = 99.90196f,
    /**
     * How long the finger must stay resting after entering a long swipe before the recent-task
     * card grid opens. A long swipe released immediately still switches to the previous app.
     */
    val taskCardTriggerDelayMs: Int = 185,
    /**
     * While the recent-task grid is open, exit it automatically when the selected card has not
     * changed for this long. Valid range 1000..3000 ms; default 2000 ms.
     */
    val taskCardIdleTimeoutMs: Int = 1691,
    /** When true the entire edge-gesture indicator animation is suppressed. */
    val hideGestureIndicator: Boolean = false,
) {
    /** Applies the cover-screen overrides when the gesture runs on the small panel. */
    fun forPanel(innerPanel: Boolean): EdgeConfig {
        if (innerPanel) return this
        if (outerLeftHandle == null && outerRightHandle == null && outerScreenTriggerPercent == null) return this
        return copy(
            leftHandle = outerLeftHandle ?: leftHandle,
            rightHandle = outerRightHandle ?: rightHandle,
            triggerDistancePercent = outerScreenTriggerPercent ?: triggerDistancePercent,
            longSwipeDistancePercent = outerScreenLongSwipePercent ?: longSwipeDistancePercent,
        )
    }

    fun handleFor(side: EdgeSide): HandleConfig = when (side) {
        EdgeSide.LEFT -> leftHandle
        EdgeSide.RIGHT -> rightHandle
    }

    fun ruleFor(packageName: String?): AppRule? {
        val pkg = packageName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return appRules[pkg]
    }

    fun templateById(id: String?): RuleTemplate? =
        id?.let { tid -> templates.firstOrNull { it.id == tid } }

    /** Copies a template's rule into every selected package, tagging which template was used. */
    fun applyTemplate(templateId: String, packages: Collection<String>): EdgeConfig {
        val template = templateById(templateId) ?: return this
        val next = LinkedHashMap(appRules)
        for (raw in packages) {
            val pkg = raw.trim()
            if (pkg.isEmpty()) continue
            next[pkg] = template.rule.copy(templateId = template.id)
        }
        return copy(appRules = next)
    }

    fun saveTemplate(name: String, rule: AppRule): Pair<EdgeConfig, String> {
        val id = "t" + System.currentTimeMillis().toString(36)
        val template = RuleTemplate(id = id, name = name, rule = rule.copy(templateId = null)).sanitized()
        return copy(templates = templates + template) to id
    }

    fun withTemplateRule(templateId: String, rule: AppRule): EdgeConfig = copy(
        templates = templates.map { if (it.id == templateId) it.copy(rule = rule) else it },
    )

    fun updateTemplate(templateId: String, name: String, rule: AppRule): EdgeConfig = copy(
        templates = templates.map {
            if (it.id == templateId) it.copy(name = name.trim().take(40).ifEmpty { it.name }, rule = rule) else it
        },
    )

    fun deleteTemplate(templateId: String): EdgeConfig = copy(
        templates = templates.filterNot { it.id == templateId },
        appRules = appRules.mapValues { (_, r) -> if (r.templateId == templateId) r.copy(templateId = null) else r },
    )

    /** System game flag plus the user's own markings. */
    fun isGamePackage(pkg: String, systemIsGame: Boolean): Boolean =
        systemIsGame || customGamePackages.contains(pkg)

    fun setCustomGamePackage(pkg: String, game: Boolean): EdgeConfig {
        val p = pkg.trim()
        if (p.isEmpty()) return this
        val next = HashSet(customGamePackages)
        if (game) next.add(p) else next.remove(p)
        return copy(customGamePackages = next)
    }

    fun withAppRule(packageName: String, rule: AppRule?): EdgeConfig {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return this
        val next = LinkedHashMap<String, AppRule>(appRules)
        val cleaned = rule?.sanitized()?.takeUnless { it.isEffectiveNoOp() }
        if (cleaned == null) {
            next.remove(pkg)
        } else {
            next[pkg] = cleaned
        }
        return copy(appRules = next)
    }

    fun sanitized(): EdgeConfig {
        val cleanRules = LinkedHashMap<String, AppRule>(appRules.size)
        for ((rawPkg, rawRule) in appRules) {
            val pkg = rawPkg.trim()
            if (pkg.isEmpty()) continue
            val cleaned = rawRule.sanitized()
            if (!cleaned.isEffectiveNoOp()) {
                cleanRules[pkg] = cleaned
            }
        }
        return copy(
            triggerDistancePercent = triggerDistancePercent.coerceIn(8f, 45f),
            longSwipeDistancePercent = longSwipeDistancePercent.coerceIn(20f, 80f),
            longSwipeHoldDelayMs = longSwipeHoldDelayMs.coerceIn(0, 1500),
            diagonalAngleDeg = diagonalAngleDeg.coerceIn(15f, 65f),
            leftHandle = leftHandle.sanitized(),
            rightHandle = rightHandle.sanitized(),
            outerScreenTriggerPercent = outerScreenTriggerPercent?.coerceIn(8f, 45f),
            outerScreenLongSwipePercent = outerScreenLongSwipePercent?.coerceIn(20f, 80f),
            outerLeftHandle = outerLeftHandle?.sanitized(),
            outerRightHandle = outerRightHandle?.sanitized(),
            taskSwitchSensitivityPercent = taskSwitchSensitivityPercent.coerceIn(40f, 300f),
            taskCardTriggerDelayMs = taskCardTriggerDelayMs.coerceIn(80, 600),
            taskCardIdleTimeoutMs = taskCardIdleTimeoutMs.coerceIn(1000, 3000),
            appRules = cleanRules,
            templates = templates.mapNotNull { it.sanitized().takeIf { t -> t.id.isNotEmpty() } },
            customGamePackages = customGamePackages.mapNotNull { it.trim().takeIf(String::isNotEmpty) }.toSet(),
        )
    }

    fun toJson(): String = JSONObject().apply {
        put("masterEnabled", masterEnabled)
        put("triggerDistancePercent", triggerDistancePercent.toDouble())
        put("longSwipeEnabled", longSwipeEnabled)
        put("longSwipeDistancePercent", longSwipeDistancePercent.toDouble())
        put("longSwipeHoldDelayMs", longSwipeHoldDelayMs)
        put("longSwipeHoldAutoFire", longSwipeHoldAutoFire)
        put("holdSwipeEnabled", holdSwipeEnabled)
        put("diagonalAngleDeg", diagonalAngleDeg.toDouble())
        put("hapticEnabled", hapticEnabled)
        put("disableInLandscape", disableInLandscape)
        put("showActionBadge", showActionBadge)
        put("verboseLogging", verboseLogging)
        outerScreenTriggerPercent?.let { put("outerScreenTriggerPercent", it.toDouble()) }
        outerScreenLongSwipePercent?.let { put("outerScreenLongSwipePercent", it.toDouble()) }
        outerLeftHandle?.let { put("outerLeftHandle", it.toJsonObject()) }
        outerRightHandle?.let { put("outerRightHandle", it.toJsonObject()) }
        put("leftHandle", leftHandle.toJsonObject())
        put("rightHandle", rightHandle.toJsonObject())
        if (templates.isNotEmpty()) {
            val arr = JSONArray()
            for (t in templates) arr.put(t.toJsonObject())
            put("templates", arr)
        }
        gameTemplateId?.let { put("gameTemplateId", it) }
        gameRule?.let { put("gameRule", it.toJsonObject()) }
        put("taskSwitchSensitivityPercent", taskSwitchSensitivityPercent.toDouble())
        put("taskCardTriggerDelayMs", taskCardTriggerDelayMs)
        put("taskCardIdleTimeoutMs", taskCardIdleTimeoutMs)
        put("hideGestureIndicator", hideGestureIndicator)
        if (customGamePackages.isNotEmpty()) {
            val arr = JSONArray()
            for (pkg in customGamePackages) arr.put(pkg)
            put("customGames", arr)
        }
        if (appRules.isNotEmpty()) {
            val rulesObj = JSONObject()
            for ((pkg, rule) in appRules) {
                val cleaned = rule.sanitized()
                if (pkg.isNotBlank() && !cleaned.isEffectiveNoOp()) {
                    rulesObj.put(pkg, cleaned.toJsonObject())
                }
            }
            if (rulesObj.length() > 0) {
                put("appRules", rulesObj)
            }
        }
    }.toString()

    companion object {
        private const val LEGACY_REFERENCE_WIDTH_DP = 394.0

        private fun parseTemplates(arr: JSONArray?): List<RuleTemplate> {
            if (arr == null) return emptyList()
            val out = ArrayList<RuleTemplate>(arr.length())
            for (i in 0 until arr.length()) {
                RuleTemplate.fromJsonObject(arr.optJSONObject(i))?.let(out::add)
            }
            return out
        }

        private fun parseStringSet(arr: JSONArray?): Set<String> {
            if (arr == null) return emptySet()
            val out = LinkedHashSet<String>(arr.length())
            for (i in 0 until arr.length()) {
                arr.optString(i, "").trim().takeIf { it.isNotEmpty() }?.let(out::add)
            }
            return out
        }

        fun fromJson(raw: String?): EdgeConfig {
            if (raw.isNullOrBlank()) return EdgeConfig()
            return runCatching {
                val obj = JSONObject(raw)
                val shortPct = when {
                    obj.has("triggerDistancePercent") ->
                        obj.optDouble("triggerDistancePercent", 14.0).toFloat()
                    obj.has("triggerDistanceDp") ->
                        (obj.optDouble("triggerDistanceDp", 55.0) / LEGACY_REFERENCE_WIDTH_DP * 100.0).toFloat()
                    else -> 14f
                }
                val longPct = when {
                    obj.has("longSwipeDistancePercent") ->
                        obj.optDouble("longSwipeDistancePercent", 38.0).toFloat()
                    obj.has("longSwipeDistanceDp") ->
                        (obj.optDouble("longSwipeDistanceDp", 150.0) / LEGACY_REFERENCE_WIDTH_DP * 100.0).toFloat()
                    else -> 38f
                }
                val parsedRules = LinkedHashMap<String, AppRule>()
                val rulesObj = obj.optJSONObject("appRules")
                if (rulesObj != null) {
                    val keys = rulesObj.keys()
                    while (keys.hasNext()) {
                        val pkg = keys.next()?.trim().orEmpty()
                        if (pkg.isEmpty()) continue
                        AppRule.fromJsonObject(rulesObj.optJSONObject(pkg))?.let { rule ->
                            parsedRules[pkg] = rule
                        }
                    }
                }
                EdgeConfig(
                    masterEnabled = obj.optBoolean("masterEnabled", true),
                    triggerDistancePercent = shortPct,
                    longSwipeEnabled = obj.optBoolean("longSwipeEnabled", false),
                    longSwipeHoldDelayMs = obj.optInt("longSwipeHoldDelayMs", 300),
                    longSwipeHoldAutoFire = obj.optBoolean("longSwipeHoldAutoFire", false),
                    holdSwipeEnabled = obj.optBoolean("holdSwipeEnabled", true),
                    longSwipeDistancePercent = longPct,
                    diagonalAngleDeg = obj.optDouble("diagonalAngleDeg", 32.0).toFloat(),
                    hapticEnabled = obj.optBoolean("hapticEnabled", true),
                    disableInLandscape = obj.optBoolean("disableInLandscape", true),
                    showActionBadge = obj.optBoolean("showActionBadge", false),
                    verboseLogging = obj.optBoolean("verboseLogging", false),
                    outerScreenTriggerPercent = if (obj.has("outerScreenTriggerPercent")) {
                        obj.optDouble("outerScreenTriggerPercent").toFloat()
                    } else {
                        null
                    },
                    outerScreenLongSwipePercent = if (obj.has("outerScreenLongSwipePercent")) {
                        obj.optDouble("outerScreenLongSwipePercent").toFloat()
                    } else {
                        null
                    },
                    outerLeftHandle = obj.optJSONObject("outerLeftHandle")?.let {
                        HandleConfig.fromJsonObject(it, HandleConfig.defaultLeft())
                    },
                    outerRightHandle = obj.optJSONObject("outerRightHandle")?.let {
                        HandleConfig.fromJsonObject(it, HandleConfig.defaultRight())
                    },
                    leftHandle = HandleConfig.fromJsonObject(
                        obj.optJSONObject("leftHandle"),
                        HandleConfig.defaultLeft(),
                    ),
                    rightHandle = HandleConfig.fromJsonObject(
                        obj.optJSONObject("rightHandle"),
                        HandleConfig.defaultRight(),
                    ),
                    appRules = parsedRules,
                    templates = parseTemplates(obj.optJSONArray("templates")),
                    customGamePackages = parseStringSet(obj.optJSONArray("customGames")),
                    gameTemplateId = obj.optString("gameTemplateId", "").trim().takeIf { it.isNotEmpty() },
                    gameRule = AppRule.fromJsonObject(obj.optJSONObject("gameRule")),
                    taskSwitchSensitivityPercent = obj.optDouble(
                        "taskSwitchSensitivityPercent",
                        100.0,
                    ).toFloat(),
                    taskCardTriggerDelayMs = obj.optInt("taskCardTriggerDelayMs", 180),
                    taskCardIdleTimeoutMs = obj.optInt("taskCardIdleTimeoutMs", 2000),
                    hideGestureIndicator = obj.optBoolean(
                        "hideGestureIndicator",
                        obj.optString("gestureIndicatorMode", "full") == "hidden",
                    ),
                ).sanitized()
            }.getOrElse { EdgeConfig() }
        }
    }
}
