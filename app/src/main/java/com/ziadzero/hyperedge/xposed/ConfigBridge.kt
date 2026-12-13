package com.ziadzero.hyperedge.xposed

import android.content.SharedPreferences
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.config.EdgePrefs
import io.github.libxposed.api.XposedInterface
import java.util.concurrent.CopyOnWriteArrayList

internal object ConfigBridge {
    @Volatile
    var currentConfig: EdgeConfig = EdgeConfig()
        private set

    @Volatile
    private var remotePrefs: SharedPreferences? = null

    private var prefListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private val listeners = CopyOnWriteArrayList<(EdgeConfig) -> Unit>()

    fun attach(iface: XposedInterface) {
        val oldListener = prefListener
        if (oldListener != null) {
            runCatching { remotePrefs?.unregisterOnSharedPreferenceChangeListener(oldListener) }
            prefListener = null
        }

        val prefs = runCatching { iface.getRemotePreferences(EdgePrefs.PREFS_NAME) }
            .onFailure { EdgeLog.e("Failed to obtain RemotePreferences; using defaults", it) }
            .getOrNull()
        remotePrefs = prefs
        if (prefs != null) {
            currentConfig = readFromPrefs(prefs)
            EdgeLog.verbose = currentConfig.verboseLogging
            notifyListeners(currentConfig)

            val changeListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
                if (key == null || key == EdgePrefs.KEY_CONFIG_JSON) {
                    val updated = readFromPrefs(sp)
                    currentConfig = updated
                    EdgeLog.verbose = updated.verboseLogging
                    notifyListeners(updated)
                }
            }
            prefListener = changeListener
            runCatching { prefs.registerOnSharedPreferenceChangeListener(changeListener) }
        }
    }

    fun reloadFromRemotePrefs(): EdgeConfig {
        val prefs = remotePrefs ?: return currentConfig
        val updated = readFromPrefs(prefs)
        currentConfig = updated
        EdgeLog.verbose = updated.verboseLogging
        notifyListeners(updated)
        return updated
    }

    fun registerListener(listener: (EdgeConfig) -> Unit) {
        listeners.add(listener)
    }

    fun clearListeners() {
        listeners.clear()
    }

    fun detach() {
        val oldListener = prefListener
        if (oldListener != null) {
            runCatching { remotePrefs?.unregisterOnSharedPreferenceChangeListener(oldListener) }
            prefListener = null
        }
        listeners.clear()
        remotePrefs = null
    }

    private fun readFromPrefs(prefs: SharedPreferences): EdgeConfig = runCatching {
        EdgeConfig.fromJson(prefs.getString(EdgePrefs.KEY_CONFIG_JSON, null))
    }.getOrElse {
        EdgeLog.e("Failed to parse RemotePreferences config; using defaults", it)
        EdgeConfig()
    }

    private fun notifyListeners(config: EdgeConfig) {
        for (listener in listeners) {
            EdgeLog.safeRun("ConfigBridge.notify") {
                listener(config)
            }
        }
    }
}
