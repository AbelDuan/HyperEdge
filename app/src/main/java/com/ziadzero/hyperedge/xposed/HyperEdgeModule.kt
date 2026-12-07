package com.ziadzero.hyperedge.xposed

import android.app.Application
import android.content.Context
import com.ziadzero.hyperedge.BuildConfig
import com.ziadzero.hyperedge.core.gesture.SystemGestureGuard
import com.ziadzero.hyperedge.core.health.HostGateState
import com.ziadzero.hyperedge.xposed.diagnostics.HostDiagnostics
import com.ziadzero.hyperedge.xposed.ipc.HostIpcEndpoint
import com.ziadzero.hyperedge.xposed.launcher.LauncherGestureStubHook
import com.ziadzero.hyperedge.xposed.launcher.LauncherRecentsFixHook
import com.ziadzero.hyperedge.xposed.systemui.SystemUiHook
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.util.concurrent.atomic.AtomicBoolean

class HyperEdgeModule : XposedModule() {

    @Volatile private var targetPackage: String? = null
    @Volatile private var targetClassLoader: ClassLoader? = null
    @Volatile private var gateAppContext: Context? = null
    @Volatile private var hooksInstalled: Boolean = false

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        EdgeLog.attach(this)
        HostDiagnostics.initProcess(pkg = "", proc = param.processName, versionCode = BuildConfig.VERSION_CODE)
        ConfigBridge.attach(this)
        HostIpcEndpoint.attach(this)
        EdgeLog.i("Loaded HyperEdge on ${frameworkName} (API ${apiVersion}) in ${param.processName}")
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        if (!param.isFirstPackage) return
        val pkg = param.packageName
        if (pkg != PKG_SYSTEMUI && pkg != PKG_MIUI_HOME && pkg != PKG_POCO_LAUNCHER) return

        val cl = param.classLoader
        targetPackage = pkg
        targetClassLoader = cl
        HostDiagnostics.setTargetPackage(pkg)
        EdgeLog.i("onPackageReady for $pkg")

        val registry = HookRegistry(this)
        installGateHook(registry, pkg, cl)
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        val state = HashMap<String, Any>()
        targetPackage?.let { state[KEY_TARGET_PKG] = it }
        targetClassLoader?.let { state[KEY_TARGET_CL] = it }
        gateAppContext?.let { state[KEY_GATE_APP_CTX] = it }
        state[KEY_HOOKS_INSTALLED] = hooksInstalled

        if (hooksInstalled) {
            when (targetPackage) {
                PKG_SYSTEMUI -> SystemUiHook.onHotReloading(state)
                PKG_MIUI_HOME, PKG_POCO_LAUNCHER -> LauncherGestureStubHook.onHotReloading(state)
            }
        }
        HostIpcEndpoint.unregister(gateAppContext)
        HostIpcEndpoint.detach()
        ConfigBridge.detach()
        param.setSavedInstanceState(state)
        return true
    }

    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        EdgeLog.attach(this)
        HostDiagnostics.resetForHotReload()
        ConfigBridge.attach(this)
        HostIpcEndpoint.attach(this)

        val state = param.savedInstanceState as? Map<*, *>
        val restoredPkg = state?.get(KEY_TARGET_PKG) as? String ?: targetPackage
        val restoredCl = state?.get(KEY_TARGET_CL) as? ClassLoader ?: targetClassLoader
        val restoredAppCtx = state?.get(KEY_GATE_APP_CTX) as? Context ?: gateAppContext
        val wasInstalled = state?.get(KEY_HOOKS_INSTALLED) as? Boolean ?: false

        targetPackage = restoredPkg
        targetClassLoader = restoredCl
        gateAppContext = restoredAppCtx
        hooksInstalled = wasInstalled
        if (!restoredPkg.isNullOrBlank()) {
            HostDiagnostics.setTargetPackage(restoredPkg)
            if (restoredAppCtx != null) {
                HostIpcEndpoint.register(restoredAppCtx, restoredPkg)
            }
        }

        val registry = HookRegistry(this, param.oldHookHandles)
        if (restoredPkg != null && restoredCl != null) {
            installGateHook(registry, restoredPkg, restoredCl, alreadyGated = true)
            if (wasInstalled) {
                HostDiagnostics.setGateState(HostGateState.HOOKED)
                when (restoredPkg) {
                    PKG_SYSTEMUI -> SystemUiHook.onHotReloaded(registry, restoredCl, state)
                    PKG_MIUI_HOME, PKG_POCO_LAUNCHER -> {
                        LauncherGestureStubHook.onHotReloaded(registry, restoredCl, state)
                        LauncherRecentsFixHook.init(registry, restoredCl)
                    }
                }
            }
        }
        registry.finishAndUnhookStale()
        EdgeLog.d("Hot reloaded HyperEdge cleanly in $restoredPkg (installed=$wasInstalled)")
    }

    private fun installGateHook(
        registry: HookRegistry,
        pkg: String,
        cl: ClassLoader,
        alreadyGated: Boolean = false,
    ) {
        val gatedOnce = AtomicBoolean(alreadyGated)
        val onCreate = runCatching { Application::class.java.getDeclaredMethod("onCreate") }
            .onFailure {
                HostDiagnostics.setGateState(HostGateState.INIT_FAILED)
                EdgeLog.e("Application.onCreate missing for gate hook", it)
            }
            .getOrNull() ?: return
        registry.hook(ID_GATE_ON_CREATE, onCreate) { chain ->
            if (gatedOnce.compareAndSet(false, true)) {
                try {
                    val app = chain.thisObject as? Context
                    val appCtx = app?.applicationContext ?: app
                    if (appCtx != null) {
                        gateAppContext = appCtx
                        HostIpcEndpoint.register(appCtx, pkg)
                    }
                    if (app != null && !SystemGestureGuard.isSystemGestureNavEnabled(app)) {
                        HostDiagnostics.setGateState(HostGateState.SKIPPED_3BUTTON_NAV)
                        EdgeLog.i("System full-screen gestures are disabled; skipping hooks in $pkg")
                    } else if (app != null) {
                        val hookReg = HookRegistry(this)
                        when (pkg) {
                            PKG_SYSTEMUI -> {
                                hooksInstalled = true
                                EdgeLog.i("Hooking SystemUI")
                                SystemUiHook.init(hookReg, cl, app)
                                HostDiagnostics.setGateState(HostGateState.HOOKED)
                            }
                            PKG_MIUI_HOME, PKG_POCO_LAUNCHER -> {
                                hooksInstalled = true
                                EdgeLog.i("Hooking Launcher $pkg")
                                LauncherGestureStubHook.init(hookReg, cl)
                                LauncherRecentsFixHook.init(hookReg, cl)
                                if (HostDiagnostics.snapshot().gateState == HostGateState.UNKNOWN) {
                                    HostDiagnostics.setGateState(HostGateState.HOOKED)
                                }
                            }
                        }
                    }
                } catch (t: Throwable) {
                    HostDiagnostics.setGateState(HostGateState.INIT_FAILED)
                    EdgeLog.e("HyperEdgeModule.gate failed in $pkg", t)
                }
            }
            chain.proceed()
        }
    }

    companion object {
        private const val PKG_SYSTEMUI = "com.android.systemui"
        private const val PKG_MIUI_HOME = "com.miui.home"
        private const val PKG_POCO_LAUNCHER = "com.mi.android.globallauncher"

        private const val ID_GATE_ON_CREATE = "hyperedge.gate.appOnCreate"
        private const val KEY_TARGET_PKG = "hyperedge.targetPkg"
        private const val KEY_TARGET_CL = "hyperedge.targetCl"
        private const val KEY_GATE_APP_CTX = "hyperedge.gateAppCtx"
        private const val KEY_HOOKS_INSTALLED = "hyperedge.hooksInstalled"
    }
}
