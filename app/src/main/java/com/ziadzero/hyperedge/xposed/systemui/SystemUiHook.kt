package com.ziadzero.hyperedge.xposed.systemui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import com.ziadzero.hyperedge.core.config.EdgePrefs
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.xposed.ConfigBridge
import com.ziadzero.hyperedge.xposed.EdgeLog
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Minimal SystemUI host responsible only for capturing SystemUI controller singletons and executing
 * committed `EdgeAction` commands dispatched from Launcher's `GestureStubView` host.
 */
internal object SystemUiHook {

    private val bootstrapped = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        val cl = lpparam.classLoader
        HyperActionExecutor.installControllerHooks(cl)

        val sysUiAppClass = XposedHelpers.findClassIfExists(
            "com.android.systemui.SystemUIApplication",
            cl
        )
        if (sysUiAppClass != null) {
            XposedBridge.hookAllMethods(sysUiAppClass, "onCreate", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val app = param.thisObject as? Context ?: return
                    bootstrapOnce(app)
                }
            })
        }

        val shadeClass = XposedHelpers.findClassIfExists(
            "com.android.systemui.shade.ShadeControllerImpl",
            cl
        )
        if (shadeClass != null) {
            XposedBridge.hookAllConstructors(shadeClass, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val ctx = runCatching {
                        XposedHelpers.getObjectField(param.thisObject, "mContext") as? Context
                    }.getOrNull() ?: return
                    bootstrapOnce(ctx)
                }
            })
        }
    }

    private fun bootstrapOnce(context: Context) {
        if (!bootstrapped.compareAndSet(false, true)) return
        val appContext = context.applicationContext ?: context
        val runBootstrap = Runnable {
            EdgeLog.safeRun("SystemUiHook.bootstrap") {
                ConfigBridge.ensureBroadcastReceiver(appContext)
                ConfigBridge.reloadFromPrefs()

                val filter = IntentFilter(EdgePrefs.ACTION_EXECUTE_ACTION)
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        if (!ConfigBridge.currentConfig.masterEnabled) return
                        val action = EdgeAction.fromId(intent?.getStringExtra(EdgePrefs.EXTRA_ACTION_ID))
                        if (action == EdgeAction.NONE) return
                        if (Looper.myLooper() == Looper.getMainLooper()) {
                            HyperActionExecutor.execute(appContext, action)
                        } else {
                            mainHandler.post { HyperActionExecutor.execute(appContext, action) }
                        }
                    }
                }
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
                EdgeLog.d("SystemUI action receiver active")
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runBootstrap.run()
        } else {
            mainHandler.post(runBootstrap)
        }
    }
}
