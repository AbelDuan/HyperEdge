package com.ziadzero.hyperedge.core.model

enum class EdgeSide {
    LEFT,
    RIGHT,
}

enum class GestureDirection {
    STRAIGHT,
    DIAGONAL_UP,
    DIAGONAL_DOWN,
}

/**
 * Swipe distance tier per direction: standard [SHORT] swipe or deeper [LONG] swipe.
 */
enum class SwipeLength {
    SHORT,
    LONG,
    /** Long-swipe distance, but held still for the hold delay before it can fire. */
    HOLD,
}

enum class EdgeAction(val id: String) {
    NONE("none"),
    BACK("back"),
    HOME("home"),
    RECENTS("recents"),
    PREVIOUS_APP("previous_app"),
    /** Long-swipe: switches straight back to the previous app on release. */
    TASK_SWITCH("task_switch"),
    /** Long-swipe hold: opens the recent-task card strip once the hold delay elapses. */
    TASK_LIST("task_list"),
    NOTIFICATIONS("notifications"),
    CONTROL_CENTER("control_center"),
    FLOATING_WINDOW("floating_window"),
    ONE_HANDED("one_handed"),
    SPLIT_SCREEN("split_screen"),
    SIDEBAR("sidebar"),
    TOUCHPAD("touchpad"),
    SCREEN_OFF("screen_off"),
    SCREENSHOT("screenshot"),
    LAUNCH_APP("launch_app"),
    FLASHLIGHT("flashlight"),
    PLAY_PAUSE("play_pause"),
    NEXT_TRACK("next_track"),
    PREV_TRACK("prev_track"),
    VOLUME_PANEL("volume_panel"),
    RINGER_MODE("ringer_mode"),
    AUTO_ROTATE("auto_rotate"),
    ASSISTANT("assistant"),
    CIRCLE_TO_SEARCH("circle_to_search");

    companion object {
        fun fromId(id: String?): EdgeAction =
            entries.firstOrNull { it.id == id } ?: NONE
    }
}
