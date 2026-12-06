package com.ziadzero.hyperedge.core.gesture

import android.content.Context
import android.os.Build
import java.util.zip.ZipFile

/**
 * Determines whether edge gesture capture should be hosted natively inside `com.android.systemui`
 * (HyperOS 4+ where `com.miui.home` is pure Rust/Flutter with no Java DEX) or inside Launcher's
 * Java `GestureStubView` (HyperOS 1/2/3).
 */
object HyperOsHostMode {

    const val HYPEROS_RUST_LAUNCHER_MAJOR = 4
    const val ANDROID_17_SDK = 37

    fun shouldHostInSystemUi(
        hyperOsMajor: Int,
        sdkInt: Int,
        miuiHomeHasJavaDex: Boolean?,
    ): Boolean {
        if (hyperOsMajor >= HYPEROS_RUST_LAUNCHER_MAJOR) return true
        if (sdkInt >= ANDROID_17_SDK) return true
        if (miuiHomeHasJavaDex == false) return true
        return false
    }

    fun shouldHostInSystemUi(context: Context): Boolean {
        val major = readHyperOsMajorVersion()
        val sdk = Build.VERSION.SDK_INT
        if (major >= HYPEROS_RUST_LAUNCHER_MAJOR || sdk >= ANDROID_17_SDK) {
            return true
        }
        val hasDex = probeMiuiHomeHasDex(context)
        return shouldHostInSystemUi(major, sdk, hasDex)
    }

    private fun readHyperOsMajorVersion(): Int {
        return runCatching {
            val sp = Class.forName("android.os.SystemProperties")
            val getInt = sp.getMethod("getInt", String::class.java, Int::class.javaPrimitiveType)
            getInt.invoke(null, "ro.mi.os.version.code", 0) as? Int ?: 0
        }.getOrDefault(0)
    }

    private fun probeMiuiHomeHasDex(context: Context): Boolean? {
        return runCatching {
            val pm = context.packageManager ?: return null
            val appInfo = runCatching { pm.getApplicationInfo("com.miui.home", 0) }.getOrNull()
                ?: return null
            val apkPath = appInfo.sourceDir ?: return null
            ZipFile(apkPath).use { zip ->
                zip.getEntry("classes.dex") != null
            }
        }.getOrNull()
    }
}
