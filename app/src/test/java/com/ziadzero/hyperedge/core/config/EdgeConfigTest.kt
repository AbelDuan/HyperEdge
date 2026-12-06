package com.ziadzero.hyperedge.core.config

import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.SwipeLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeConfigTest {

    @Test
    fun jsonRoundTrip_preservesAllFields() {
        val original = EdgeConfig(
            masterEnabled = false,
            triggerDistancePercent = 20f,
            diagonalAngleDeg = 58f,
            hapticEnabled = false,
            disableInLandscape = false,
            showActionBadge = false,
            leftHandle = HandleConfig(
                enabled = false,
                widthDp = 30f,
                heightPercent = 55f,
                positionPercent = 70f,
                alpha = 0.4f,
                straightAction = EdgeAction.HOME,
                diagonalUpAction = EdgeAction.FLOATING_WINDOW,
                diagonalDownAction = EdgeAction.LAUNCH_APP,
                diagonalDownAppPackage = "com.whatsapp",
            ),
            rightHandle = HandleConfig(
                enabled = true,
                widthDp = 22f,
                heightPercent = 40f,
                positionPercent = 58f,
                alpha = 0.25f,
                straightAction = EdgeAction.BACK,
                diagonalUpAction = EdgeAction.PLAY_PAUSE,
                diagonalDownAction = EdgeAction.FLASHLIGHT,
            ),
        )

        val decoded = EdgeConfig.fromJson(original.toJson())
        assertEquals(original, decoded)
    }

    @Test
    fun legacyJsonWithoutAppPackages_andSwitchingAwayFromLaunchApp() {
        val legacyJson = """
            {
              "masterEnabled": true,
              "leftHandle": {
                "enabled": true,
                "straightAction": "back",
                "diagonalUpAction": "previous_app",
                "diagonalDownAction": "notifications"
              }
            }
        """.trimIndent()
        val decoded = EdgeConfig.fromJson(legacyJson)
        assertNull(decoded.leftHandle.straightAppPackage)
        assertNull(decoded.leftHandle.diagonalUpAppPackage)
        assertNull(decoded.leftHandle.diagonalDownAppPackage)

        val withApp = decoded.leftHandle.withDirectionAction(
            GestureDirection.DIAGONAL_UP,
            EdgeAction.LAUNCH_APP,
            "com.android.settings",
        )
        assertEquals("com.android.settings", withApp.appPackageFor(GestureDirection.DIAGONAL_UP))

        val switchedAway = withApp.withDirectionAction(
            GestureDirection.DIAGONAL_UP,
            EdgeAction.FLASHLIGHT,
            "com.android.settings",
        )
        assertNull(switchedAway.diagonalUpAppPackage)
        assertNull(switchedAway.appPackageFor(GestureDirection.DIAGONAL_UP))
    }

    @Test
    fun verticalBounds_areClampedInsideScreen() {
        val bottomEdge = HandleConfig(heightPercent = 40f, positionPercent = 95f)
        val (top, bottom) = bottomEdge.computeVerticalBoundsPx(2000)
        assertTrue(top >= 0f)
        assertEquals(2000f, bottom, 0.01f)
        assertEquals(800f, bottom - top, 0.01f)

        val topEdge = HandleConfig(heightPercent = 40f, positionPercent = 5f)
        val (top2, bottom2) = topEdge.computeVerticalBoundsPx(2000)
        assertEquals(0f, top2, 0.01f)
        assertEquals(800f, bottom2, 0.01f)
    }

    @Test
    fun invalidJson_fallsBackToDefaults() {
        assertEquals(EdgeConfig(), EdgeConfig.fromJson("not-json"))
        assertEquals(EdgeConfig(), EdgeConfig.fromJson(null))
    }

    @Test
    fun assistantAndCircleToSearch_roundTripCleanly() {
        val original = EdgeConfig(
            leftHandle = HandleConfig(
                straightAction = EdgeAction.ASSISTANT,
                diagonalUpAction = EdgeAction.CIRCLE_TO_SEARCH,
            ),
        )
        val decoded = EdgeConfig.fromJson(original.toJson())
        assertEquals(EdgeAction.ASSISTANT, decoded.leftHandle.straightAction)
        assertEquals(EdgeAction.CIRCLE_TO_SEARCH, decoded.leftHandle.diagonalUpAction)
    }

    @Test
    fun longSwipeFields_roundTripAndSanitizeCleanly() {
        val original = EdgeConfig(
            triggerDistancePercent = 52f, // clamped independently to 45f
            longSwipeEnabled = true,
            longSwipeDistancePercent = 92f, // clamped independently to 80f
            diagonalAngleDeg = 72f, // clamped to 65f
            leftHandle = HandleConfig(
                longStraightAction = EdgeAction.SPLIT_SCREEN,
                longDiagonalUpAction = EdgeAction.LAUNCH_APP,
                longDiagonalUpAppPackage = "com.android.chrome",
                longDiagonalDownAction = EdgeAction.SCREENSHOT,
            ),
        )

        val sanitized = original.sanitized()
        assertEquals(45f, sanitized.triggerDistancePercent, 0.01f)
        assertEquals(80f, sanitized.longSwipeDistancePercent, 0.01f)
        assertEquals(65f, sanitized.diagonalAngleDeg, 0.01f)

        // Changing triggerDistancePercent must not alter longSwipeDistancePercent
        val updatedTrigger = sanitized.copy(triggerDistancePercent = 12f).sanitized()
        assertEquals(12f, updatedTrigger.triggerDistancePercent, 0.01f)
        assertEquals(80f, updatedTrigger.longSwipeDistancePercent, 0.01f)

        val decoded = EdgeConfig.fromJson(sanitized.toJson())
        assertEquals(sanitized, decoded)
        assertTrue(decoded.longSwipeEnabled)
        assertEquals(EdgeAction.SPLIT_SCREEN, decoded.leftHandle.actionFor(GestureDirection.STRAIGHT, SwipeLength.LONG))
        assertEquals("com.android.chrome", decoded.leftHandle.appPackageFor(GestureDirection.DIAGONAL_UP, SwipeLength.LONG))
        assertEquals(EdgeAction.SCREENSHOT, decoded.leftHandle.actionFor(GestureDirection.DIAGONAL_DOWN, SwipeLength.LONG))
    }

    @Test
    fun legacyJsonDpFields_migrateCleanlyToPercentages() {
        val legacy = """{"masterEnabled": true, "triggerDistanceDp": 55, "longSwipeDistanceDp": 150}"""
        val decoded = EdgeConfig.fromJson(legacy)
        assertFalse(decoded.longSwipeEnabled)
        assertEquals(55f / 394f * 100f, decoded.triggerDistancePercent, 0.2f)
        assertEquals(150f / 394f * 100f, decoded.longSwipeDistancePercent, 0.2f)
        assertEquals(EdgeAction.NONE, decoded.rightHandle.actionFor(GestureDirection.STRAIGHT, SwipeLength.LONG))
        assertNull(decoded.rightHandle.appPackageFor(GestureDirection.DIAGONAL_UP, SwipeLength.LONG))
    }
}
