package com.ziadzero.hyperedge.xposed

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.config.EdgePrefs
import de.robv.android.xposed.XSharedPreferences
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

internal object ConfigBridge {
    @Volatile
    var currentConfig: EdgeConfig = loadInitialFromPrefs()
        private set

    private val receiverRegistered = AtomicBoolean(false)
    private val listeners = CopyOnWriteArrayList<(EdgeConfig) -> Unit>()

    private fun loadInitialFromPrefs(): EdgeConfig = runCatching {
        val prefs = XSharedPreferences(EdgePrefs.MODULE_PACKAGE, EdgePrefs.PREFS_NAME)
        prefs.makeWorldReadable()
        prefs.reload()
        EdgeConfig.fromJson(prefs.getString(EdgePrefs.KEY_CONFIG_JSON, null))
    }.getOrElse {
        EdgeLog.e("Failed to read XSharedPreferences; using defaults", it)
        EdgeConfig()
    }

    fun reloadFromPrefs(): EdgeConfig {
        val updated = loadInitialFromPrefs()
        currentConfig = updated
        notifyListeners(updated)
        return updated
    }

    fun registerListener(listener: (EdgeConfig) -> Unit) {
        listeners.add(listener)
    }

    fun ensureBroadcastReceiver(context: Context) {
        if (!receiverRegistered.compareAndSet(false, true)) return
        EdgeLog.safeRun("ConfigBridge.registerReceiver") {
            val appCtx = context.applicationContext ?: context
            val filter = IntentFilter(EdgePrefs.ACTION_CONFIG_UPDATED)
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val json = intent?.getStringExtra(EdgePrefs.EXTRA_CONFIG_JSON)
                    val newConfig = if (!json.isNullOrBlank()) {
                        EdgeConfig.fromJson(json)
                    } else {
                        loadInitialFromPrefs()
                    }
                    currentConfig = newConfig
                    notifyListeners(newConfig)
                }
            }
            appCtx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        }
    }

    private fun notifyListeners(config: EdgeConfig) {
        for (listener in listeners) {
            EdgeLog.safeRun("ConfigBridge.notify") {
                listener(config)
            }
        }
    }
}
