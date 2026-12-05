package com.ziadzero.hyperedge.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.ziadzero.hyperedge.R
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.EdgeAction

enum class ActionCategory {
    NAVIGATION,
    SYSTEM,
    SCREEN,
}

object ActionMetadata {

    fun category(action: EdgeAction): ActionCategory = when (action) {
        EdgeAction.NONE,
        EdgeAction.BACK,
        EdgeAction.HOME,
        EdgeAction.RECENTS,
        EdgeAction.PREVIOUS_APP -> ActionCategory.NAVIGATION

        EdgeAction.NOTIFICATIONS,
        EdgeAction.CONTROL_CENTER,
        EdgeAction.FLOATING_WINDOW,
        EdgeAction.SPLIT_SCREEN -> ActionCategory.SYSTEM

        EdgeAction.ONE_HANDED,
        EdgeAction.SCREEN_OFF,
        EdgeAction.SCREENSHOT -> ActionCategory.SCREEN
    }

    fun icon(action: EdgeAction): ImageVector = when (action) {
        EdgeAction.NONE -> HyperIcons.Block
        EdgeAction.BACK -> HyperIcons.ActionBack
        EdgeAction.HOME -> HyperIcons.Home
        EdgeAction.RECENTS -> HyperIcons.Recents
        EdgeAction.PREVIOUS_APP -> HyperIcons.PreviousApp
        EdgeAction.NOTIFICATIONS -> HyperIcons.Notifications
        EdgeAction.CONTROL_CENTER -> HyperIcons.ControlCenter
        EdgeAction.FLOATING_WINDOW -> HyperIcons.FloatingWindow
        EdgeAction.ONE_HANDED -> HyperIcons.OneHanded
        EdgeAction.SPLIT_SCREEN -> HyperIcons.SplitScreen
        EdgeAction.SCREEN_OFF -> HyperIcons.ScreenOff
        EdgeAction.SCREENSHOT -> HyperIcons.Screenshot
    }

    fun accentColor(action: EdgeAction, isDark: Boolean): Color = when (action) {
        EdgeAction.NONE -> if (isDark) Color(0xFF8E8E93) else Color(0xFF7A808D)
        EdgeAction.BACK,
        EdgeAction.HOME,
        EdgeAction.RECENTS,
        EdgeAction.PREVIOUS_APP -> if (isDark) Color(0xFF3B8DFF) else Color(0xFF0D84FF)

        EdgeAction.NOTIFICATIONS,
        EdgeAction.CONTROL_CENTER -> if (isDark) Color(0xFF30D18A) else Color(0xFF16A366)

        EdgeAction.FLOATING_WINDOW,
        EdgeAction.SPLIT_SCREEN -> if (isDark) Color(0xFFA77BFF) else Color(0xFF7C4DFF)

        EdgeAction.ONE_HANDED -> if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
        EdgeAction.SCREEN_OFF -> if (isDark) Color(0xFFFF9F43) else Color(0xFFE67E22)
        EdgeAction.SCREENSHOT -> if (isDark) Color(0xFFFF6B8A) else Color(0xFFE11D48)
    }

    /**
     * Returns physically accurate directional arrows that never flip in RTL locales:
     * swiping from the physical right edge always points West/NorthWest/SouthWest,
     * and swiping from the physical left edge always points East/NorthEast/SouthEast.
     */
    fun directionIcon(side: EdgeSide, direction: GestureDirection): ImageVector = when (side) {
        EdgeSide.RIGHT -> when (direction) {
            GestureDirection.STRAIGHT -> HyperIcons.West
            GestureDirection.DIAGONAL_UP -> HyperIcons.NorthWest
            GestureDirection.DIAGONAL_DOWN -> HyperIcons.SouthWest
        }
        EdgeSide.LEFT -> when (direction) {
            GestureDirection.STRAIGHT -> HyperIcons.East
            GestureDirection.DIAGONAL_UP -> HyperIcons.NorthEast
            GestureDirection.DIAGONAL_DOWN -> HyperIcons.SouthEast
        }
    }
}

@Composable
fun actionLabel(action: EdgeAction): String = when (action) {
    EdgeAction.NONE -> stringResource(R.string.action_none)
    EdgeAction.BACK -> stringResource(R.string.action_back)
    EdgeAction.HOME -> stringResource(R.string.action_home)
    EdgeAction.RECENTS -> stringResource(R.string.action_recents)
    EdgeAction.PREVIOUS_APP -> stringResource(R.string.action_previous_app)
    EdgeAction.NOTIFICATIONS -> stringResource(R.string.action_notifications)
    EdgeAction.CONTROL_CENTER -> stringResource(R.string.action_control_center)
    EdgeAction.FLOATING_WINDOW -> stringResource(R.string.action_floating_window)
    EdgeAction.ONE_HANDED -> stringResource(R.string.action_one_handed)
    EdgeAction.SPLIT_SCREEN -> stringResource(R.string.action_split_screen)
    EdgeAction.SCREEN_OFF -> stringResource(R.string.action_screen_off)
    EdgeAction.SCREENSHOT -> stringResource(R.string.action_screenshot)
}

@Composable
fun directionLabel(direction: GestureDirection): String = when (direction) {
    GestureDirection.STRAIGHT -> stringResource(R.string.dir_straight)
    GestureDirection.DIAGONAL_UP -> stringResource(R.string.dir_diagonal_up)
    GestureDirection.DIAGONAL_DOWN -> stringResource(R.string.dir_diagonal_down)
}

@Composable
fun categoryLabel(category: ActionCategory): String = when (category) {
    ActionCategory.NAVIGATION -> stringResource(R.string.cat_navigation)
    ActionCategory.SYSTEM -> stringResource(R.string.cat_system)
    ActionCategory.SCREEN -> stringResource(R.string.cat_screen)
}
