package com.ziadzero.hyperedge.xposed

import de.robv.android.xposed.XposedBridge

internal object EdgeLog {
    private const val PREFIX = "[HyperEdge]"

    fun d(msg: String) {
        XposedBridge.log("$PREFIX $msg")
    }

    fun e(msg: String, t: Throwable? = null) {
        XposedBridge.log("$PREFIX ERROR: $msg")
        if (t != null) XposedBridge.log(t)
    }

    inline fun safeRun(tag: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            e(tag, t)
        }
    }
}
