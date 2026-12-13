package com.ziadzero.hyperedge.xposed

import android.util.Log
import com.ziadzero.hyperedge.xposed.diagnostics.HostDiagnostics
import io.github.libxposed.api.XposedInterface

internal object EdgeLog {
    private const val TAG = "HyperEdge"

    @Volatile
    private var xposed: XposedInterface? = null

    /**
     * Debug chatter (per-touch traces, rejection reasons, window rebuilds) is off unless the user
     * turns it on; errors always go through. Release builds should not fill logcat.
     */
    @Volatile
    var verbose: Boolean = false

    fun attach(iface: XposedInterface) {
        xposed = iface
    }

    fun i(msg: String) {
        if (!verbose) return
        val xp = xposed
        if (xp != null) {
            runCatching { xp.log(Log.INFO, TAG, msg) }
        }
        Log.i(TAG, msg)
    }

    /** Lifecycle-level lines worth keeping even with verbose logging off (load, attach, skip). */
    fun warn(msg: String) {
        val xp = xposed
        if (xp != null) {
            runCatching { xp.log(Log.INFO, TAG, msg) }
        }
        Log.i(TAG, msg)
    }

    fun d(msg: String) {
        if (!verbose) return
        val xp = xposed
        if (xp != null) {
            runCatching { xp.log(Log.DEBUG, TAG, msg) }
                .onFailure { Log.d(TAG, msg) }
        } else {
            Log.d(TAG, msg)
        }
    }

    fun e(msg: String, t: Throwable? = null) {
        runCatching { HostDiagnostics.recordError(TAG, msg, t) }
        val xp = xposed
        if (xp != null) {
            if (t != null) {
                runCatching { xp.log(Log.ERROR, TAG, msg, t) }
            } else {
                runCatching { xp.log(Log.ERROR, TAG, msg) }
            }
        }
        Log.e(TAG, msg, t)
    }

    inline fun safeRun(tag: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            e(tag, t)
        }
    }
}
