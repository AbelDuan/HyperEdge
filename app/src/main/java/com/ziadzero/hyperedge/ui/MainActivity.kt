package com.ziadzero.hyperedge.ui

import android.content.Context
import android.content.Intent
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
import com.ziadzero.hyperedge.ui.theme.HyperEdgeTheme

class MainActivity : ComponentActivity() {

    private var configState by mutableStateOf(EdgeConfig())
    private var isModuleActive by mutableStateOf(false)

    @Suppress("DEPRECATION")
    private fun obtainPrefs(): SharedPreferences {
        return try {
            val worldPrefs = getSharedPreferences(EdgePrefs.PREFS_NAME, Context.MODE_WORLD_READABLE)
            isModuleActive = true
            worldPrefs
        } catch (_: SecurityException) {
            isModuleActive = false
            getSharedPreferences(EdgePrefs.PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefs = obtainPrefs()
        configState = EdgeConfig.fromJson(prefs.getString(EdgePrefs.KEY_CONFIG_JSON, null))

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
                    onConfigChange = { updated ->
                        val sanitized = updated.sanitized()
                        configState = sanitized
                        persistAndBroadcast(sanitized)
                    },
                    onResetDefaults = {
                        val defaults = EdgeConfig()
                        configState = defaults
                        persistAndBroadcast(defaults)
                    },
                    onRestartSystemUiAndLauncher = ::restartSystemUiAndLauncher,
                )
            }
        }
    }

    private fun persistAndBroadcast(config: EdgeConfig) {
        val json = config.toJson()
        obtainPrefs().edit().putString(EdgePrefs.KEY_CONFIG_JSON, json).apply()
        sendBroadcast(
            Intent(EdgePrefs.ACTION_CONFIG_UPDATED).apply {
                putExtra(EdgePrefs.EXTRA_CONFIG_JSON, json)
            }
        )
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
}
