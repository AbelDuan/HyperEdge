package com.ziadzero.hyperedge.xposed

import com.ziadzero.hyperedge.xposed.launcher.LauncherGestureStubHook
import com.ziadzero.hyperedge.xposed.launcher.LauncherRecentsFixHook
import com.ziadzero.hyperedge.xposed.systemui.SystemUiHook
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.callbacks.XC_LoadPackage

class XposedEntry : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        when (lpparam.packageName) {
            PKG_SYSTEMUI -> {
                EdgeLog.d("Hooking SystemUI (${lpparam.processName})")
                SystemUiHook.init(lpparam)
            }
            PKG_MIUI_HOME, PKG_POCO_LAUNCHER -> {
                EdgeLog.d("Hooking Launcher ${lpparam.packageName}")
                LauncherGestureStubHook.init(lpparam)
                LauncherRecentsFixHook.init(lpparam)
            }
        }
    }

    companion object {
        private const val PKG_SYSTEMUI = "com.android.systemui"
        private const val PKG_MIUI_HOME = "com.miui.home"
        private const val PKG_POCO_LAUNCHER = "com.mi.android.globallauncher"
    }
}
