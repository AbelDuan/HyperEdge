package com.ziadzero.hyperedge.xposed.systemui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import com.ziadzero.hyperedge.core.config.EdgePrefs
import com.ziadzero.hyperedge.core.gesture.HyperOsHostMode
import com.ziadzero.hyperedge.core.health.ActiveHostKind
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.xposed.ConfigBridge
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.HookRegistry
import com.ziadzero.hyperedge.xposed.diagnostics.HostDiagnostics
import java.util.concurrent.atomic.AtomicBoolean

/**
 * SystemUI entry point: captures SystemUI controller singletons, executes committed [EdgeAction]s
 * across all HyperOS versions (via broadcast from Launcher on HyperOS 1–3), and hosts native
 * `type=2026` (`type=2027` fallback) gesture stub windows via [SystemUiGestureStubHost] on HyperOS 4+.
 */
internal object SystemUiHook {

    private val bootstrapped = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var appContextRef: Context? = null
    @Volatile private var actionReceiver: BroadcastReceiver? = null

    fun init(registry: HookRegistry, cl: ClassLoader, appContext: Context) {
        HyperActionExecutor.installControllerHooks(registry, cl)
        bootstrapOnce(appContext)
    }

    fun onHotReloading(out: MutableMap<String, Any>) {
        SystemUiGestureStubHost.stop()
        HyperActionExecutor.saveState(out)
        val ctx = appContextRef
        if (ctx != null) {
            out["sysui.appContext"] = ctx
            HyperActionExecutor.unregisterTorchTracker(ctx)
            actionReceiver?.let { r -> runCatching { ctx.unregisterReceiver(r) } }
        }
        actionReceiver = null
        bootstrapped.set(false)
    }

    fun onHotReloaded(registry: HookRegistry, cl: ClassLoader, state: Map<*, *>?) {
        if (state != null) {
            HyperActionExecutor.restoreState(state)
        }
        HyperActionExecutor.installControllerHooks(registry, cl)
        val ctx = state?.get("sysui.appContext") as? Context ?: return
        bootstrapped.set(false)
        bootstrapOnce(ctx)
    }

    private fun bootstrapOnce(context: Context) {
        if (!bootstrapped.compareAndSet(false, true)) return
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        val runBootstrap = Runnable {
            EdgeLog.safeRun("SystemUiHook.bootstrap") {
                ConfigBridge.reloadFromRemotePrefs()
                HyperActionExecutor.initTorchTracker(appContext)

                if (actionReceiver == null) {
                    val filter = IntentFilter(EdgePrefs.ACTION_EXECUTE_ACTION)
                    val receiver = object : BroadcastReceiver() {
                        override fun onReceive(ctx: Context?, intent: Intent?) {
                            if (!ConfigBridge.currentConfig.masterEnabled) return
                            val action = EdgeAction.fromId(intent?.getStringExtra(EdgePrefs.EXTRA_ACTION_ID))
                            if (action == EdgeAction.NONE) return
                            val appPkg = intent?.getStringExtra(EdgePrefs.EXTRA_APP_PACKAGE)
                            val anchorX = intent?.getFloatExtra(EdgePrefs.EXTRA_ANCHOR_X, -1f) ?: -1f
                            val anchorY = intent?.getFloatExtra(EdgePrefs.EXTRA_ANCHOR_Y, -1f) ?: -1f
                            val displayId = intent?.getIntExtra(EdgePrefs.EXTRA_DISPLAY_ID, -1) ?: -1
                            if (Looper.myLooper() == Looper.getMainLooper()) {
                                HyperActionExecutor.execute(appContext, action, appPkg, anchorX, anchorY, displayId)
                            } else {
                                mainHandler.post {
                                    HyperActionExecutor.execute(appContext, action, appPkg, anchorX, anchorY, displayId)
                                }
                            }
                        }
                    }
                    appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
                    actionReceiver = receiver
                }
                if (HyperOsHostMode.shouldHostInSystemUi(appContext)) {
                    HostDiagnostics.setHostKind(ActiveHostKind.SYSTEMUI_NATIVE)
                    EdgeLog.i("Host mode: SystemUI (HyperOS 4+)")
                    SystemUiGestureStubHost.start(appContext)
                } else {
                    HostDiagnostics.setHostKind(ActiveHostKind.SYSTEMUI_ACTION_ONLY)
                    EdgeLog.i("Host mode: Launcher (SystemUI action receiver active)")
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runBootstrap.run()
        } else {
            mainHandler.post(runBootstrap)
        }
    }
}
