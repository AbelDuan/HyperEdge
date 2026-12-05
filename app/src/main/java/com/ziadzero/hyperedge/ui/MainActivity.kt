package com.ziadzero.hyperedge.ui

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ziadzero.hyperedge.R
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.config.EdgePrefs
import com.ziadzero.hyperedge.core.gesture.SystemGestureGuard
import com.ziadzero.hyperedge.ui.theme.HyperEdgeTheme
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : ComponentActivity() {

    private var configState by mutableStateOf(EdgeConfig())
    private var isModuleActive by mutableStateOf(false)
    private var frameworkInfo by mutableStateOf<String?>(null)
    private var isSystemGestureNavEnabled by mutableStateOf(true)

    @Volatile
    private var xposedService: XposedService? = null

    private fun obtainLocalPrefs(): SharedPreferences =
        getSharedPreferences(EdgePrefs.PREFS_NAME, Context.MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val localPrefs = obtainLocalPrefs()
        configState = EdgeConfig.fromJson(localPrefs.getString(EdgePrefs.KEY_CONFIG_JSON, null))
        isSystemGestureNavEnabled = SystemGestureGuard.isSystemGestureNavEnabled(this)

        registerXposedServiceListenerOnce()

        setContent {
            val darkTheme = isSystemInDarkTheme()
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                )
                onDispose {}
            }

            HyperEdgeTheme(darkTheme = darkTheme) {
                EdgeSettingsScreen(
                    config = configState,
                    isModuleActive = isModuleActive,
                    frameworkInfo = frameworkInfo,
                    isSystemGestureNavEnabled = isSystemGestureNavEnabled,
                    onConfigChange = { updated ->
                        val sanitized = updated.sanitized()
                        configState = sanitized
                        persistConfig(sanitized)
                    },
                    onResetDefaults = {
                        val defaults = EdgeConfig()
                        configState = defaults
                        persistConfig(defaults)
                    },
                    onRestartSystemUiAndLauncher = ::restartSystemUiAndLauncher,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isSystemGestureNavEnabled = SystemGestureGuard.isSystemGestureNavEnabled(this)
    }

    private fun registerXposedServiceListenerOnce() {
        activeActivityRef = WeakReference(this)
        if (!serviceListenerRegistered.compareAndSet(false, true)) {
            xposedService = cachedService
            cachedService?.let(::applyBoundService)
            return
        }
        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(service: XposedService) {
                cachedService = service
                activeActivityRef?.get()?.applyBoundService(service)
            }

            override fun onServiceDied(service: XposedService) {
                cachedService = null
                activeActivityRef?.get()?.handleServiceDied()
            }
        })
    }

    private fun applyBoundService(service: XposedService) {
        xposedService = service
        val infoLabel = "${service.frameworkName} · API ${service.apiVersion}"
        val remoteJson = runCatching {
            service.getRemotePreferences(EdgePrefs.PREFS_NAME).getString(EdgePrefs.KEY_CONFIG_JSON, null)
        }.getOrNull()

        runOnUiThread {
            isModuleActive = true
            frameworkInfo = infoLabel
            if (!remoteJson.isNullOrBlank()) {
                val decoded = EdgeConfig.fromJson(remoteJson)
                configState = decoded
                obtainLocalPrefs().edit().putString(EdgePrefs.KEY_CONFIG_JSON, decoded.toJson()).apply()
            } else {
                val localJson = obtainLocalPrefs().getString(EdgePrefs.KEY_CONFIG_JSON, null)
                if (!localJson.isNullOrBlank()) {
                    runCatching {
                        service.getRemotePreferences(EdgePrefs.PREFS_NAME)
                            .edit()
                            .putString(EdgePrefs.KEY_CONFIG_JSON, localJson)
                            .apply()
                    }
                }
            }
        }
    }

    private fun handleServiceDied() {
        xposedService = null
        runOnUiThread {
            isModuleActive = false
            frameworkInfo = null
        }
    }

    private fun persistConfig(config: EdgeConfig) {
        val json = config.toJson()
        obtainLocalPrefs().edit().putString(EdgePrefs.KEY_CONFIG_JSON, json).apply()
        runCatching {
            xposedService?.getRemotePreferences(EdgePrefs.PREFS_NAME)
                ?.edit()
                ?.putString(EdgePrefs.KEY_CONFIG_JSON, json)
                ?.apply()
        }
    }

    private fun restartSystemUiAndLauncher() {
        Thread {
            val ok = runCatching {
                val cmd = "killall com.android.systemui 2>/dev/null; " +
                    "am force-stop com.mi.android.globallauncher 2>/dev/null; " +
                    "am force-stop com.miui.home 2>/dev/null; true"
                val proc = ProcessBuilder("su", "-c", cmd).start()
                proc.waitFor() == 0
            }.getOrDefault(false)

            if (!ok) {
                runOnUiThread {
                    Toast.makeText(this, R.string.restart_ui_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    companion object {
        private val serviceListenerRegistered = AtomicBoolean(false)
        @Volatile private var cachedService: XposedService? = null
        @Volatile private var activeActivityRef: WeakReference<MainActivity>? = null
    }
}
