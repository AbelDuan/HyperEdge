package com.ziadzero.hyperedge.core.config

import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.GestureDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeConfigTest {

    @Test
    fun jsonRoundTrip_preservesAllFields() {
        val original = EdgeConfig(
            masterEnabled = false,
            triggerDistanceDp = 64f,
            diagonalAngleDeg = 32f,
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
}
