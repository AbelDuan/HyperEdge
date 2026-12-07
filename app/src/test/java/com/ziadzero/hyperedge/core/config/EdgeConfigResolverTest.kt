package com.ziadzero.hyperedge.core.config

import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.SwipeLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeConfigResolverTest {

    @Test
    fun resolve_fastPathReturnsExactGlobalInstanceWhenNoRuleMatches() {
        val global = EdgeConfig(
            triggerDistancePercent = 18f,
            appRules = mapOf(
                "com.example.game" to AppRule(mode = AppRuleMode.DISABLE),
            ),
        )
        val noMatch = EdgeConfigResolver.resolve(global, "com.other.app")
        assertSame(global, noMatch.config)
        assertFalse(noMatch.isAppDisabled)
        assertNull(noMatch.matchedPackage)

        val emptyRulesGlobal = EdgeConfig(triggerDistancePercent = 20f)
        val noRules = EdgeConfigResolver.resolve(emptyRulesGlobal, "com.example.game")
        assertSame(emptyRulesGlobal, noRules.config)
        assertFalse(noRules.isAppDisabled)
    }

    @Test
    fun resolve_disableModeSetsMasterEnabledFalseAndFlagsDisabled() {
        val global = EdgeConfig(
            masterEnabled = true,
            appRules = mapOf(
                "com.example.game" to AppRule(mode = AppRuleMode.DISABLE),
            ),
        )
        val resolved = EdgeConfigResolver.resolve(global, "com.example.game")
        assertTrue(resolved.isAppDisabled)
        assertEquals("com.example.game", resolved.matchedPackage)
        assertFalse(resolved.config.masterEnabled)
        // Other settings remain intact cleanly.
        assertEquals(global.triggerDistancePercent, resolved.config.triggerDistancePercent, 0.001f)
    }

    @Test
    fun resolve_customModeAppliesOverridesAndInheritsGlobalDefaults() {
        val baseLeft = HandleConfig.defaultLeft().copy(
            straightAction = EdgeAction.BACK,
            diagonalUpAction = EdgeAction.PREVIOUS_APP,
            longStraightAction = EdgeAction.HOME,
        )
        val baseRight = HandleConfig.defaultRight().copy(
            straightAction = EdgeAction.BACK,
            diagonalDownAction = EdgeAction.CONTROL_CENTER,
            longDiagonalUpAction = EdgeAction.SCREENSHOT,
        )
        val global = EdgeConfig(
            masterEnabled = true,
            triggerDistancePercent = 16f,
            longSwipeEnabled = true,
            longSwipeDistancePercent = 42f,
            diagonalAngleDeg = 40f,
            disableInLandscape = true,
            leftHandle = baseLeft,
            rightHandle = baseRight,
            appRules = mapOf(
                "com.google.android.youtube" to AppRule(
                    mode = AppRuleMode.CUSTOM,
                    disableLeftEdge = true,
                    disableRightEdge = false,
                    disableInLandscapeOverride = false,
                    rightOverrides = HandleActionOverrides(
                        straight = ActionSlotOverride(EdgeAction.PLAY_PAUSE),
                        longDiagonalUp = ActionSlotOverride(EdgeAction.LAUNCH_APP, "com.spotify.music"),
                    ),
                ),
            ),
        )

        val resolved = EdgeConfigResolver.resolve(global, "com.google.android.youtube")
        assertFalse(resolved.isAppDisabled)
        assertEquals("com.google.android.youtube", resolved.matchedPackage)

        // Inherited global geometry & thresholds
        assertTrue(resolved.config.masterEnabled)
        assertEquals(16f, resolved.config.triggerDistancePercent, 0.001f)
        assertEquals(42f, resolved.config.longSwipeDistancePercent, 0.001f)
        assertEquals(40f, resolved.config.diagonalAngleDeg, 0.001f)

        // Landscape override
        assertFalse(resolved.config.disableInLandscape)

        // Left disabled explicitly, right stays enabled
        assertFalse(resolved.config.leftHandle.enabled)
        assertTrue(resolved.config.rightHandle.enabled)

        // Right overrides applied; non-overridden slots inherited from global
        val effRight = resolved.config.handleFor(EdgeSide.RIGHT)
        assertEquals(EdgeAction.PLAY_PAUSE, effRight.actionFor(GestureDirection.STRAIGHT, SwipeLength.SHORT))
        assertEquals(EdgeAction.CONTROL_CENTER, effRight.actionFor(GestureDirection.DIAGONAL_DOWN, SwipeLength.SHORT))
        assertEquals(EdgeAction.LAUNCH_APP, effRight.actionFor(GestureDirection.DIAGONAL_UP, SwipeLength.LONG))
        assertEquals("com.spotify.music", effRight.appPackageFor(GestureDirection.DIAGONAL_UP, SwipeLength.LONG))
    }

    @Test
    fun sanitized_prunesNoOpAndInheritRulesAndJsonRoundTrips() {
        val original = EdgeConfig(
            appRules = mapOf(
                "com.keep.disabled" to AppRule(mode = AppRuleMode.DISABLE),
                "com.prune.inherit" to AppRule(mode = AppRuleMode.INHERIT),
                "com.prune.emptycustom" to AppRule(mode = AppRuleMode.CUSTOM),
                " com.keep.custom " to AppRule(
                    mode = AppRuleMode.CUSTOM,
                    disableLeftEdge = true,
                    disableInLandscapeOverride = false,
                    rightOverrides = HandleActionOverrides(
                        diagonalDown = ActionSlotOverride(EdgeAction.LAUNCH_APP, "com.example.notes"),
                    ),
                ),
            ),
        ).sanitized()

        assertEquals(setOf("com.keep.disabled", "com.keep.custom"), original.appRules.keys)

        val roundTripped = EdgeConfig.fromJson(original.toJson())
        assertEquals(original.appRules, roundTripped.appRules)
    }

    @Test
    fun fromJson_withoutAppRulesRemainsBackwardsCompatible() {
        val legacyJson = """{"masterEnabled":true,"triggerDistancePercent":15,"diagonalAngleDeg":35}"""
        val decoded = EdgeConfig.fromJson(legacyJson)
        assertTrue(decoded.appRules.isEmpty())
        assertEquals(15f, decoded.triggerDistancePercent, 0.001f)
    }
}
