package com.ziadzero.hyperedge.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.ziadzero.hyperedge.R
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection

enum class ActionCategory {
    NAVIGATION,
    SYSTEM,
    MEDIA,
    TOOLS,
}

object ActionMetadata {

    fun category(action: EdgeAction): ActionCategory = when (action) {
        EdgeAction.NONE,
        EdgeAction.BACK,
        EdgeAction.HOME,
        EdgeAction.RECENTS,
        EdgeAction.PREVIOUS_APP,
        EdgeAction.TASK_SWITCH,
        EdgeAction.TASK_LIST -> ActionCategory.NAVIGATION

        EdgeAction.NOTIFICATIONS,
        EdgeAction.CONTROL_CENTER,
        EdgeAction.FLOATING_WINDOW,
        EdgeAction.SPLIT_SCREEN,
        EdgeAction.SIDEBAR,
        EdgeAction.TOUCHPAD,
        EdgeAction.ONE_HANDED -> ActionCategory.SYSTEM

        EdgeAction.PLAY_PAUSE,
        EdgeAction.NEXT_TRACK,
        EdgeAction.PREV_TRACK,
        EdgeAction.VOLUME_PANEL,
        EdgeAction.RINGER_MODE -> ActionCategory.MEDIA

        EdgeAction.LAUNCH_APP,
        EdgeAction.ASSISTANT,
        EdgeAction.CIRCLE_TO_SEARCH,
        EdgeAction.FLASHLIGHT,
        EdgeAction.AUTO_ROTATE,
        EdgeAction.SCREENSHOT,
        EdgeAction.SCREEN_OFF -> ActionCategory.TOOLS
    }

    fun icon(action: EdgeAction): ImageVector = when (action) {
        EdgeAction.NONE -> HyperIcons.Block
        EdgeAction.BACK -> HyperIcons.ActionBack
        EdgeAction.HOME -> HyperIcons.Home
        EdgeAction.RECENTS -> HyperIcons.Recents
        EdgeAction.PREVIOUS_APP -> HyperIcons.PreviousApp
        EdgeAction.TASK_SWITCH,
        EdgeAction.TASK_LIST -> HyperIcons.Recents
        EdgeAction.NOTIFICATIONS -> HyperIcons.Notifications
        EdgeAction.CONTROL_CENTER -> HyperIcons.ControlCenter
        EdgeAction.FLOATING_WINDOW -> HyperIcons.FloatingWindow
        EdgeAction.ONE_HANDED -> HyperIcons.OneHanded
        EdgeAction.SPLIT_SCREEN -> HyperIcons.SplitScreen
        EdgeAction.SIDEBAR -> HyperIcons.Sidebar
        EdgeAction.TOUCHPAD -> HyperIcons.OneHanded
        EdgeAction.SCREEN_OFF -> HyperIcons.ScreenOff
        EdgeAction.SCREENSHOT -> HyperIcons.Screenshot
        EdgeAction.LAUNCH_APP -> HyperIcons.Apps
        EdgeAction.FLASHLIGHT -> HyperIcons.Flashlight
        EdgeAction.PLAY_PAUSE -> HyperIcons.PlayCircle
        EdgeAction.NEXT_TRACK -> HyperIcons.SkipNext
        EdgeAction.PREV_TRACK -> HyperIcons.SkipPrevious
        EdgeAction.VOLUME_PANEL -> HyperIcons.VolumeUp
        EdgeAction.RINGER_MODE -> HyperIcons.VolumeOff
        EdgeAction.AUTO_ROTATE -> HyperIcons.ScreenRotation
        EdgeAction.ASSISTANT -> HyperIcons.AutoAwesome
        EdgeAction.CIRCLE_TO_SEARCH -> HyperIcons.ImageSearch
    }

    fun accentColor(action: EdgeAction, isDark: Boolean): Color = when (action) {
        EdgeAction.NONE -> if (isDark) Color(0xFF8E8E93) else Color(0xFF7A808D)

        EdgeAction.BACK,
        EdgeAction.HOME,
        EdgeAction.RECENTS,
        EdgeAction.PREVIOUS_APP,
        EdgeAction.TASK_SWITCH,
        EdgeAction.TASK_LIST -> if (isDark) Color(0xFF3B8DFF) else Color(0xFF0D84FF)

        EdgeAction.NOTIFICATIONS,
        EdgeAction.CONTROL_CENTER -> if (isDark) Color(0xFF30D18A) else Color(0xFF16A366)

        EdgeAction.FLOATING_WINDOW,
        EdgeAction.SPLIT_SCREEN,
        EdgeAction.SIDEBAR -> if (isDark) Color(0xFFA77BFF) else Color(0xFF7C4DFF)
        EdgeAction.TOUCHPAD -> if (isDark) Color(0xFF2DD4BF) else Color(0xFF0D9488)

        EdgeAction.ONE_HANDED,
        EdgeAction.AUTO_ROTATE -> if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)

        EdgeAction.PLAY_PAUSE,
        EdgeAction.NEXT_TRACK,
        EdgeAction.PREV_TRACK -> if (isDark) Color(0xFFF472B6) else Color(0xFFDB2777)

        EdgeAction.VOLUME_PANEL,
        EdgeAction.RINGER_MODE -> if (isDark) Color(0xFF2DD4BF) else Color(0xFF0D9488)

        EdgeAction.LAUNCH_APP -> if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
        EdgeAction.ASSISTANT -> if (isDark) Color(0xFF818CF8) else Color(0xFF4F46E5)
        EdgeAction.CIRCLE_TO_SEARCH -> if (isDark) Color(0xFF34D399) else Color(0xFF059669)
        EdgeAction.FLASHLIGHT,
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
    EdgeAction.TASK_SWITCH -> stringResource(R.string.action_task_switch)
    EdgeAction.TASK_LIST -> stringResource(R.string.action_task_list)
    EdgeAction.NOTIFICATIONS -> stringResource(R.string.action_notifications)
    EdgeAction.CONTROL_CENTER -> stringResource(R.string.action_control_center)
    EdgeAction.FLOATING_WINDOW -> stringResource(R.string.action_floating_window)
    EdgeAction.ONE_HANDED -> stringResource(R.string.action_one_handed)
    EdgeAction.SPLIT_SCREEN -> stringResource(R.string.action_split_screen)
    EdgeAction.SIDEBAR -> stringResource(R.string.action_sidebar)
    EdgeAction.TOUCHPAD -> stringResource(R.string.action_touchpad)
    EdgeAction.SCREEN_OFF -> stringResource(R.string.action_screen_off)
    EdgeAction.SCREENSHOT -> stringResource(R.string.action_screenshot)
    EdgeAction.LAUNCH_APP -> stringResource(R.string.action_launch_app)
    EdgeAction.FLASHLIGHT -> stringResource(R.string.action_flashlight)
    EdgeAction.PLAY_PAUSE -> stringResource(R.string.action_play_pause)
    EdgeAction.NEXT_TRACK -> stringResource(R.string.action_next_track)
    EdgeAction.PREV_TRACK -> stringResource(R.string.action_prev_track)
    EdgeAction.VOLUME_PANEL -> stringResource(R.string.action_volume_panel)
    EdgeAction.RINGER_MODE -> stringResource(R.string.action_ringer_mode)
    EdgeAction.AUTO_ROTATE -> stringResource(R.string.action_auto_rotate)
    EdgeAction.ASSISTANT -> stringResource(R.string.action_assistant)
    EdgeAction.CIRCLE_TO_SEARCH -> stringResource(R.string.action_circle_to_search)
}

@Composable
fun resolveActionDisplayLabel(action: EdgeAction, appPackage: String?): String {
    if (action != EdgeAction.LAUNCH_APP || appPackage.isNullOrBlank()) {
        return actionLabel(action)
    }
    val context = LocalContext.current
    val resolved = remember(appPackage) {
        runCatching {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(appPackage, 0)
            pm.getApplicationLabel(info).toString().takeIf { it.isNotBlank() }
        }.getOrNull()
    }
    return resolved ?: actionLabel(action)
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
    ActionCategory.MEDIA -> stringResource(R.string.cat_media)
    ActionCategory.TOOLS -> stringResource(R.string.cat_tools)
}
