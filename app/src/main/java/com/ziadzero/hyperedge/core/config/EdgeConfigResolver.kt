package com.ziadzero.hyperedge.core.config

import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.SwipeLength

data class ResolvedEdgeConfig(
    val config: EdgeConfig,
    val isAppDisabled: Boolean,
    val matchedPackage: String?,
)

/**
 * Pure-Kotlin resolver merging per-app [AppRule] patches over the global [EdgeConfig].
 * Preserves inheritance for every field not explicitly overridden by the app's rule and offers a
 * zero-allocation fast path when no rule matches.
 */
object EdgeConfigResolver {

    fun resolve(
        globalConfig: EdgeConfig,
        foregroundPackage: String?,
        systemIsGame: Boolean = false,
    ): ResolvedEdgeConfig {
        if (foregroundPackage.isNullOrBlank()) {
            return ResolvedEdgeConfig(config = globalConfig, isAppDisabled = false, matchedPackage = null)
        }

        // Explicit per-app rule wins; games fall back to the game template when one is chosen.
        val explicit = globalConfig.appRules[foregroundPackage]
        val rule = explicit ?: run {
            if (!globalConfig.isGamePackage(foregroundPackage, systemIsGame)) return@run null
            globalConfig.gameRule ?: globalConfig.templateById(globalConfig.gameTemplateId)?.rule
        }
        if (rule == null && explicit == null && globalConfig.appRules.isEmpty()) {
            return ResolvedEdgeConfig(config = globalConfig, isAppDisabled = false, matchedPackage = null)
        }
        if (rule == null || rule.mode == AppRuleMode.INHERIT) {
            return ResolvedEdgeConfig(
                config = globalConfig,
                isAppDisabled = false,
                matchedPackage = null,
            )
        }

        return when (rule.mode) {
            AppRuleMode.INHERIT -> ResolvedEdgeConfig(globalConfig, isAppDisabled = false, matchedPackage = null)

            AppRuleMode.DISABLE -> ResolvedEdgeConfig(
                config = globalConfig.copy(masterEnabled = false),
                isAppDisabled = true,
                matchedPackage = foregroundPackage,
            )

            AppRuleMode.CUSTOM -> {
                if (rule.isEffectiveNoOp()) {
                    return ResolvedEdgeConfig(globalConfig, isAppDisabled = false, matchedPackage = null)
                }
                val mergedLeft = mergeHandle(
                    base = globalConfig.leftHandle,
                    forceDisableEdge = rule.disableLeftEdge,
                    overrides = rule.leftOverrides,
                )
                val mergedRight = mergeHandle(
                    base = globalConfig.rightHandle,
                    forceDisableEdge = rule.disableRightEdge,
                    overrides = rule.rightOverrides,
                )
                val mergedLandscape = rule.disableInLandscapeOverride ?: globalConfig.disableInLandscape
                ResolvedEdgeConfig(
                    config = globalConfig.copy(
                        disableInLandscape = mergedLandscape,
                        leftHandle = mergedLeft,
                        rightHandle = mergedRight,
                    ),
                    isAppDisabled = false,
                    matchedPackage = foregroundPackage,
                )
            }
        }
    }

    private fun mergeHandle(
        base: HandleConfig,
        forceDisableEdge: Boolean,
        overrides: HandleActionOverrides,
    ): HandleConfig {
        var result = if (forceDisableEdge) base.copy(enabled = false) else base
        if (overrides.isEmpty()) return result

        for (length in SwipeLength.entries) {
            for (dir in GestureDirection.entries) {
                val slot = overrides.slotFor(dir, length) ?: continue
                result = result.withDirectionAction(dir, slot.action, slot.appPackage, length)
            }
        }
        return result
    }
}
