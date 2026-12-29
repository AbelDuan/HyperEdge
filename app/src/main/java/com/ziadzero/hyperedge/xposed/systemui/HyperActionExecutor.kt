package com.ziadzero.hyperedge.xposed.systemui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.HookRegistry
import com.ziadzero.hyperedge.xposed.actions.AssistActions
import com.ziadzero.hyperedge.xposed.actions.DockSidebarActions
import com.ziadzero.hyperedge.xposed.actions.MediaAndToolActions
import com.ziadzero.hyperedge.xposed.actions.NavigationWindowActions
import com.ziadzero.hyperedge.xposed.actions.PanelController
import com.ziadzero.hyperedge.xposed.actions.TouchpadActions

/**
 * Facade executing committed [EdgeAction]s inside `com.android.systemui`, coordinating panel
 * collapse before navigation/windowing/assistant triggers across dedicated action modules.
 */
internal object HyperActionExecutor {

    private val mainHandler = Handler(Looper.getMainLooper())

    fun installControllerHooks(registry: HookRegistry, cl: ClassLoader) {
        PanelController.installHooks(registry, cl)
        NavigationWindowActions.installHooks(registry, cl)
        AssistActions.installHooks(registry, cl)
    }

    fun saveState(out: MutableMap<String, Any>) {
        PanelController.saveState(out)
        NavigationWindowActions.saveState(out)
        AssistActions.saveState(out)
    }

    fun restoreState(state: Map<*, *>) {
        PanelController.restoreState(state)
        NavigationWindowActions.restoreState(state)
        AssistActions.restoreState(state)
    }

    fun initTorchTracker(context: Context) {
        MediaAndToolActions.initTorchTracker(context, mainHandler)
    }

    fun unregisterTorchTracker(context: Context) {
        MediaAndToolActions.unregisterTorchTracker(context)
    }

    fun execute(
        context: Context,
        action: EdgeAction,
        appPackage: String? = null,
        anchorX: Float? = null,
        anchorY: Float? = null,
        displayId: Int = -1,
    ) {
        if (action == EdgeAction.NONE) return
        EdgeLog.i("ActionExecutor: action=${action.id} pkg=${appPackage ?: "-"}")
        EdgeLog.safeRun("Execute.${action.id}") {
            when (action) {
                EdgeAction.NONE -> Unit
                EdgeAction.BACK -> NavigationWindowActions.injectKey(context, KeyEvent.KEYCODE_BACK, displayId)
                EdgeAction.HOME -> PanelController.runAfterCollapse(mainHandler) {
                    NavigationWindowActions.performHome(context, displayId)
                }
                EdgeAction.RECENTS -> PanelController.runAfterCollapse(mainHandler) {
                    NavigationWindowActions.performRecents(context, PanelController.commandQueue(), displayId)
                }
                EdgeAction.PREVIOUS_APP -> PanelController.runAfterCollapse(mainHandler) {
                    NavigationWindowActions.performPreviousApp(context, PanelController.commandQueue())
                }
                // Long swipe + immediate release: same semantics as PREVIOUS_APP.
                // Holding still keeps the gesture in the session controller's card mode instead.
                EdgeAction.TASK_SWITCH -> PanelController.runAfterCollapse(mainHandler) {
                    NavigationWindowActions.performPreviousApp(context, PanelController.commandQueue())
                }
                // Normally handled by the gesture session's card mode; this path only fires when
                // the strip could not open (missing overlay context), so fall back to Recents.
                EdgeAction.TASK_LIST -> PanelController.runAfterCollapse(mainHandler) {
                    NavigationWindowActions.performRecents(context, PanelController.commandQueue())
                }
                EdgeAction.NOTIFICATIONS -> PanelController.performNotifications(context, mainHandler)
                EdgeAction.CONTROL_CENTER -> PanelController.performControlCenter(mainHandler)
                EdgeAction.FLOATING_WINDOW -> PanelController.runAfterCollapse(mainHandler) {
                    NavigationWindowActions.performFloatingWindow(context)
                }
                EdgeAction.ONE_HANDED -> PanelController.runAfterCollapse(mainHandler) {
                    NavigationWindowActions.performOneHanded()
                }
                EdgeAction.SPLIT_SCREEN -> PanelController.runAfterCollapse(mainHandler) {
                    NavigationWindowActions.performSplitScreen(PanelController.commandQueue())
                }
                EdgeAction.SIDEBAR -> PanelController.runAfterCollapse(mainHandler) {
                    DockSidebarActions.requestSidebar(context, anchorX, anchorY)
                }
                EdgeAction.TOUCHPAD -> PanelController.runAfterCollapse(mainHandler) {
                    TouchpadActions.toggle(context, anchorX, anchorY)
                }
                EdgeAction.SCREEN_OFF -> MediaAndToolActions.performScreenOff(context)
                EdgeAction.SCREENSHOT -> MediaAndToolActions.performScreenshot(context, mainHandler)
                EdgeAction.LAUNCH_APP -> PanelController.runAfterCollapse(mainHandler) {
                    MediaAndToolActions.performLaunchApp(context, appPackage)
                }
                EdgeAction.FLASHLIGHT -> MediaAndToolActions.performFlashlight(context)
                EdgeAction.PLAY_PAUSE -> MediaAndToolActions.dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                EdgeAction.NEXT_TRACK -> MediaAndToolActions.dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT)
                EdgeAction.PREV_TRACK -> MediaAndToolActions.dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                EdgeAction.VOLUME_PANEL -> MediaAndToolActions.performVolumePanel(context)
                EdgeAction.RINGER_MODE -> MediaAndToolActions.performRingerMode(context)
                EdgeAction.AUTO_ROTATE -> MediaAndToolActions.performAutoRotate(context)
                EdgeAction.ASSISTANT -> PanelController.runAfterCollapse(mainHandler) {
                    AssistActions.performAssistant(context)
                }
                EdgeAction.CIRCLE_TO_SEARCH -> PanelController.runAfterCollapse(mainHandler) {
                    AssistActions.scheduleCircleToSearch(context, mainHandler)
                }
            }
        }
    }
}
