package com.ziadzero.hyperedge.xposed.launcher

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.ziadzero.hyperedge.xposed.ConfigBridge
import com.ziadzero.hyperedge.xposed.EdgeLog
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.ref.WeakReference

/**
 * Fixes HyperOS 3's Recents touch-blocking glitch (~800–1030ms of dropped taps) when Recents is
 * opened via `CommandQueue.toggleRecentApps()` / `OverviewCommandHelper` rather than bottom swipe.
 *
 * Command-triggered Recents runs a standard Shell Transition via `RectFSpringAnim` with
 * `AnimType.CLOSE_TO_RECENTS` and `setMinimumVisibleChange(0.1f, ...)`, leaving an ~800ms
 * invisible sub-pixel spring tail while the closing app's leash stays layered above Launcher and
 * causes `InputDispatcher` to drop taps. Tightening the spring response/settle threshold and
 * capping the animation at ~260ms settles the transition cleanly without affecting bottom swipe.
 */
internal object LauncherRecentsFixHook {

    private const val CLS_OVERVIEW_CMD = "com.miui.home.recents.OverviewCommandHelper"
    private const val CLS_RECT_SPRING_ANIM = "com.miui.home.recents.util.RectFSpringAnim"
    private const val ANIM_TYPE_CLOSE_TO_RECENTS = "CLOSE_TO_RECENTS"

    private const val COMMAND_WINDOW_MS = 1500L
    private const val SNAPPY_DAMPING = 0.90f
    private const val SNAPPY_RESPONSE = 0.24f
    private const val SETTLE_MIN_VISIBLE_CHANGE = 2.0f
    private const val END_CAP_DELAY_MS = 260L

    private val SPRING_KEYS = arrayOf(
        "centerX",
        "centerY",
        "Width",
        "Height",
        "RadiusRatio",
        "Radius",
        "Ratio",
        "Alpha",
        "SurfaceExtAlpha",
        "appLeashBlurRadius",
    )

    @Volatile
    private var lastOverviewCommandUptimeMs: Long = 0L

    private val mainHandler = Handler(Looper.getMainLooper())

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        val overviewCmdClass = XposedHelpers.findClassIfExists(CLS_OVERVIEW_CMD, lpparam.classLoader)
        val springAnimClass = XposedHelpers.findClassIfExists(CLS_RECT_SPRING_ANIM, lpparam.classLoader)
        if (overviewCmdClass == null || springAnimClass == null) {
            EdgeLog.d(
                "OverviewCommandHelper or RectFSpringAnim not found in ${lpparam.packageName}; skipping Recents fix"
            )
            return
        }

        val commandHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                EdgeLog.safeRun("OverviewCommand.mark") {
                    if (ConfigBridge.currentConfig.masterEnabled) {
                        lastOverviewCommandUptimeMs = SystemClock.uptimeMillis()
                    }
                }
            }
        }
        XposedBridge.hookAllMethods(overviewCmdClass, "onOverviewToggle", commandHook)
        XposedBridge.hookAllMethods(overviewCmdClass, "onOverviewShown", commandHook)

        XposedBridge.hookAllMethods(springAnimClass, "setAnimParamByType", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                EdgeLog.safeRun("RectFSpringAnim.setAnimParamByType") {
                    if (!ConfigBridge.currentConfig.masterEnabled || !isRecentOverviewCommand()) return
                    val animType = param.args.getOrNull(0) as? Enum<*> ?: return
                    if (animType.name != ANIM_TYPE_CLOSE_TO_RECENTS) return

                    val anim = param.thisObject ?: return
                    for (key in SPRING_KEYS) {
                        runCatching {
                            XposedHelpers.callMethod(
                                anim,
                                "setAnimParam",
                                key,
                                SNAPPY_DAMPING,
                                SNAPPY_RESPONSE,
                                0f,
                            )
                        }
                    }
                    runCatching {
                        XposedHelpers.callMethod(
                            anim,
                            "setMinimumVisibleChange",
                            SETTLE_MIN_VISIBLE_CHANGE,
                            SETTLE_MIN_VISIBLE_CHANGE,
                            SETTLE_MIN_VISIBLE_CHANGE,
                            SETTLE_MIN_VISIBLE_CHANGE,
                        )
                    }
                }
            }
        })

        XposedBridge.hookAllMethods(springAnimClass, "startAllAnim", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                EdgeLog.safeRun("RectFSpringAnim.startAllAnim") {
                    if (!ConfigBridge.currentConfig.masterEnabled || !isRecentOverviewCommand()) return
                    val anim = param.thisObject ?: return
                    // Note: `mLastAminType` uses HyperOS's own spelling (`Amin`, not `Anim`).
                    val lastType = runCatching {
                        XposedHelpers.getObjectField(anim, "mLastAminType") as? Enum<*>
                    }.getOrNull()
                    if (lastType?.name != ANIM_TYPE_CLOSE_TO_RECENTS) return

                    lastOverviewCommandUptimeMs = 0L
                    val animRef = WeakReference(anim)
                    mainHandler.postDelayed({ finishSpringIfStillRunning(animRef) }, END_CAP_DELAY_MS)
                }
            }
        })
    }

    private fun finishSpringIfStillRunning(animRef: WeakReference<Any>) {
        EdgeLog.safeRun("RecentsSpring.endCap") {
            val anim = animRef.get() ?: return
            val started = runCatching {
                XposedHelpers.callMethod(anim, "isStart") as? Boolean
            }.getOrDefault(false) ?: false
            if (!started) return

            val active = runCatching {
                XposedHelpers.callMethod(anim, "isNotRequestEndOrCancel") as? Boolean
            }.getOrDefault(false) ?: false
            if (!active) return

            val hyperAnim = runCatching {
                XposedHelpers.getObjectField(anim, "mHyperSpringAnimation")
            }.getOrNull()
            if (hyperAnim != null) {
                val running = runCatching {
                    XposedHelpers.callMethod(hyperAnim, "isRunning") as? Boolean
                }.getOrDefault(false) ?: false
                if (!running) return
            }

            runCatching {
                XposedHelpers.callMethod(anim, "end")
            }
        }
    }

    private fun isRecentOverviewCommand(): Boolean {
        val ts = lastOverviewCommandUptimeMs
        return ts != 0L && (SystemClock.uptimeMillis() - ts) in 0..COMMAND_WINDOW_MS
    }
}
