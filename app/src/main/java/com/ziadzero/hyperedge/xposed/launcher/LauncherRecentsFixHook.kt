package com.ziadzero.hyperedge.xposed.launcher

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.ziadzero.hyperedge.xposed.ConfigBridge
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.HookRegistry
import com.ziadzero.hyperedge.xposed.Reflect
import java.lang.ref.WeakReference

/**
 * Fixes HyperOS 3's Recents touch-blocking glitch (~800–1030ms of dropped taps) when Recents is
 * opened via `CommandQueue.toggleRecentApps()` / `OverviewCommandHelper` rather than bottom swipe.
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

    fun init(registry: HookRegistry, cl: ClassLoader) {
        val overviewCmdClass = Reflect.findClass(CLS_OVERVIEW_CMD, cl)
        val springAnimClass = Reflect.findClass(CLS_RECT_SPRING_ANIM, cl)
        if (overviewCmdClass == null || springAnimClass == null) {
            EdgeLog.d("OverviewCommandHelper or RectFSpringAnim not found; skipping Recents fix")
            return
        }

        registry.hookAllMethods("launcher.recents.toggle", overviewCmdClass, "onOverviewToggle") { chain ->
            EdgeLog.safeRun("OverviewCommand.mark") {
                if (ConfigBridge.currentConfig.masterEnabled) {
                    lastOverviewCommandUptimeMs = SystemClock.uptimeMillis()
                }
            }
            chain.proceed()
        }

        registry.hookAllMethods("launcher.recents.shown", overviewCmdClass, "onOverviewShown") { chain ->
            EdgeLog.safeRun("OverviewCommand.mark") {
                if (ConfigBridge.currentConfig.masterEnabled) {
                    lastOverviewCommandUptimeMs = SystemClock.uptimeMillis()
                }
            }
            chain.proceed()
        }

        registry.hookAllMethods("launcher.recents.setAnimParamByType", springAnimClass, "setAnimParamByType") { chain ->
            val result = chain.proceed()
            EdgeLog.safeRun("RectFSpringAnim.setAnimParamByType") {
                if (!ConfigBridge.currentConfig.masterEnabled || !isRecentOverviewCommand()) return@safeRun
                val animType = chain.args.getOrNull(0) as? Enum<*> ?: return@safeRun
                if (animType.name != ANIM_TYPE_CLOSE_TO_RECENTS) return@safeRun

                val anim = chain.thisObject ?: return@safeRun
                for (key in SPRING_KEYS) {
                    runCatching {
                        Reflect.callMethod(anim, "setAnimParam", key, SNAPPY_DAMPING, SNAPPY_RESPONSE, 0f)
                    }
                }
                runCatching {
                    Reflect.callMethod(
                        anim,
                        "setMinimumVisibleChange",
                        SETTLE_MIN_VISIBLE_CHANGE,
                        SETTLE_MIN_VISIBLE_CHANGE,
                        SETTLE_MIN_VISIBLE_CHANGE,
                        SETTLE_MIN_VISIBLE_CHANGE,
                    )
                }
            }
            result
        }

        registry.hookAllMethods("launcher.recents.startAllAnim", springAnimClass, "startAllAnim") { chain ->
            val result = chain.proceed()
            EdgeLog.safeRun("RectFSpringAnim.startAllAnim") {
                if (!ConfigBridge.currentConfig.masterEnabled || !isRecentOverviewCommand()) return@safeRun
                val anim = chain.thisObject ?: return@safeRun
                // Note: `mLastAminType` uses HyperOS's own spelling (`Amin`, not `Anim`).
                val lastType = runCatching {
                    Reflect.getObjectField(anim, "mLastAminType") as? Enum<*>
                }.getOrNull()
                if (lastType?.name != ANIM_TYPE_CLOSE_TO_RECENTS) return@safeRun

                lastOverviewCommandUptimeMs = 0L
                val animRef = WeakReference(anim)
                mainHandler.postDelayed({ finishSpringIfStillRunning(animRef) }, END_CAP_DELAY_MS)
            }
            result
        }
    }

    private fun finishSpringIfStillRunning(animRef: WeakReference<Any>) {
        EdgeLog.safeRun("RecentsSpring.endCap") {
            val anim = animRef.get() ?: return
            val started = runCatching {
                Reflect.callMethod(anim, "isStart") as? Boolean
            }.getOrDefault(false) ?: false
            if (!started) return

            val active = runCatching {
                Reflect.callMethod(anim, "isNotRequestEndOrCancel") as? Boolean
            }.getOrDefault(false) ?: false
            if (!active) return

            val hyperAnim = runCatching {
                Reflect.getObjectField(anim, "mHyperSpringAnimation")
            }.getOrNull()
            if (hyperAnim != null) {
                val running = runCatching {
                    Reflect.callMethod(hyperAnim, "isRunning") as? Boolean
                }.getOrDefault(false) ?: false
                if (!running) return
            }

            runCatching {
                Reflect.callMethod(anim, "end")
            }
        }
    }

    private fun isRecentOverviewCommand(): Boolean {
        val ts = lastOverviewCommandUptimeMs
        return ts != 0L && (SystemClock.uptimeMillis() - ts) in 0..COMMAND_WINDOW_MS
    }
}
