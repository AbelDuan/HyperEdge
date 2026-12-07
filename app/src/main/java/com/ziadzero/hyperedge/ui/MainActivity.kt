package com.ziadzero.hyperedge.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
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
import com.ziadzero.hyperedge.BuildConfig
import com.ziadzero.hyperedge.R
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.config.EdgePrefs
import com.ziadzero.hyperedge.core.gesture.HyperOsHostMode
import com.ziadzero.hyperedge.core.gesture.SystemGestureGuard
import com.ziadzero.hyperedge.core.health.HealthInputs
import com.ziadzero.hyperedge.core.health.HostDiagnosticSnapshot
import com.ziadzero.hyperedge.core.health.ModuleHealthEvaluator
import com.ziadzero.hyperedge.core.health.ModuleHealthStatus
import com.ziadzero.hyperedge.core.health.ModuleScopePolicy
import com.ziadzero.hyperedge.service.GitHubUpdateChecker
import com.ziadzero.hyperedge.service.HostControlCoordinator
import com.ziadzero.hyperedge.service.XposedServiceController
import com.ziadzero.hyperedge.ui.theme.HyperEdgeTheme
import io.github.libxposed.service.XposedService

class MainActivity : ComponentActivity(), XposedServiceController.Listener {

    private val mainHandler = Handler(Looper.getMainLooper())

    private var configState by mutableStateOf(EdgeConfig())
    private var healthInputs by mutableStateOf(emptyHealthInputs())
    private var healthStatus by mutableStateOf<ModuleHealthStatus>(ModuleHealthStatus.FrameworkNotConnected)
    private var hasIpcSecret by mutableStateOf(false)
    private var updateState by mutableStateOf<GitHubUpdateChecker.UpdateState>(GitHubUpdateChecker.UpdateState.Idle)
    private var autoUpdateEnabled by mutableStateOf(true)
    private var includeBetaUpdates by mutableStateOf(false)

    private var cachedLaunchers: List<String> = emptyList()
    private var cachedIsSystemUiHost: Boolean = false
    private var liveSnapshotsCache: Map<String, HostDiagnosticSnapshot> = emptyMap()

    private fun obtainLocalPrefs(): SharedPreferences =
        getSharedPreferences(EdgePrefs.PREFS_NAME, Context.MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val localPrefs = obtainLocalPrefs()
        configState = EdgeConfig.fromJson(localPrefs.getString(EdgePrefs.KEY_CONFIG_JSON, null))
        cachedIsSystemUiHost = HyperOsHostMode.shouldHostInSystemUi(this)
        cachedLaunchers = detectInstalledLaunchers()
        autoUpdateEnabled = GitHubUpdateChecker.isAutoCheckEnabled(this)
        includeBetaUpdates = GitHubUpdateChecker.isIncludePrereleases(this)
        updateState = GitHubUpdateChecker.loadCachedState(this)

        recomputeHealth(queryLive = false)
        XposedServiceController.registerListener(this)
        GitHubUpdateChecker.checkForUpdates(this, force = false) { updateState = it }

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
                    healthInputs = healthInputs,
                    healthStatus = healthStatus,
                    hasIpcSecret = hasIpcSecret,
                    updateState = updateState,
                    autoUpdateEnabled = autoUpdateEnabled,
                    includeBetaUpdates = includeBetaUpdates,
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
                    onRestartSystemUiAndLauncher = ::restartHosts,
                    onHotReloadTargets = ::hotReloadTargets,
                    onRequestScope = ::requestMissingScopes,
                    onOpenNavSettings = ::openNavigationSettings,
                    onRefreshDiagnostics = { recomputeHealth(queryLive = true) },
                    onCopyDiagnosticReport = ::copyDiagnosticReport,
                    onCheckUpdates = {
                        GitHubUpdateChecker.checkForUpdates(this, force = true) { updateState = it }
                    },
                    onOpenReleaseUrl = ::openUrlInBrowser,
                    onSkipUpdateVersion = { tag ->
                        GitHubUpdateChecker.skipVersion(this, tag)
                        updateState = GitHubUpdateChecker.loadCachedState(this)
                    },
                    onToggleAutoUpdate = { enabled ->
                        autoUpdateEnabled = enabled
                        GitHubUpdateChecker.setAutoCheckEnabled(this, enabled)
                        if (enabled) {
                            GitHubUpdateChecker.checkForUpdates(this, force = false) { updateState = it }
                        }
                    },
                    onToggleBetaUpdates = { enabled ->
                        includeBetaUpdates = enabled
                        GitHubUpdateChecker.setIncludePrereleases(this, enabled)
                        GitHubUpdateChecker.checkForUpdates(this, force = true) { updateState = it }
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        recomputeHealth(queryLive = XposedServiceController.isConnected)
    }

    override fun onDestroy() {
        XposedServiceController.unregisterListener(this)
        super.onDestroy()
    }

    override fun onServiceBound(service: XposedService) {
        val remoteJson = XposedServiceController.readRemoteConfigJson()
        runOnUiThread {
            if (!remoteJson.isNullOrBlank()) {
                val decoded = EdgeConfig.fromJson(remoteJson)
                configState = decoded
                obtainLocalPrefs().edit().putString(EdgePrefs.KEY_CONFIG_JSON, decoded.toJson()).apply()
            } else {
                val localJson = obtainLocalPrefs().getString(EdgePrefs.KEY_CONFIG_JSON, null)
                if (!localJson.isNullOrBlank()) {
                    XposedServiceController.writeRemoteConfigJson(localJson)
                }
            }
            recomputeHealth(queryLive = true)
        }
    }

    override fun onServiceDied() {
        runOnUiThread {
            liveSnapshotsCache = emptyMap()
            recomputeHealth(queryLive = false)
        }
    }

    private fun persistConfig(config: EdgeConfig) {
        val json = config.toJson()
        obtainLocalPrefs().edit().putString(EdgePrefs.KEY_CONFIG_JSON, json).apply()
        XposedServiceController.writeRemoteConfigJson(json)
    }

    private fun recomputeHealth(queryLive: Boolean) {
        val required = ModuleScopePolicy.requiredPackages(cachedIsSystemUiHost, cachedLaunchers)
        val inputs = HealthInputs(
            serviceConnected = XposedServiceController.isConnected,
            frameworkName = XposedServiceController.frameworkName,
            apiVersion = XposedServiceController.apiVersion,
            isSystemGestureNavEnabled = SystemGestureGuard.isSystemGestureNavEnabled(this),
            isSystemUiHost = cachedIsSystemUiHost,
            installedLaunchers = cachedLaunchers,
            grantedScopes = XposedServiceController.getGrantedScopes(),
            runningTargets = XposedServiceController.getRunningTargets(),
            liveSnapshots = liveSnapshotsCache,
            currentVersionCode = BuildConfig.VERSION_CODE.toLong(),
        )
        healthInputs = inputs
        hasIpcSecret = !XposedServiceController.ipcSecret.isNullOrBlank()
        healthStatus = ModuleHealthEvaluator.evaluate(inputs)

        if (queryLive && inputs.serviceConnected) {
            val activePkgs = required.filter { pkg ->
                inputs.runningTargets.any { rt -> ModuleScopePolicy.matchesTargetProcess(pkg, rt.processName) }
            }
            if (activePkgs.isEmpty()) {
                liveSnapshotsCache = emptyMap()
                val cleared = inputs.copy(liveSnapshots = emptyMap())
                healthInputs = cleared
                healthStatus = ModuleHealthEvaluator.evaluate(cleared)
            } else {
                HostControlCoordinator.queryLiveDiagnostics(
                    context = this,
                    targetPackages = activePkgs,
                    ipcSecret = XposedServiceController.ipcSecret,
                ) { snapshots ->
                    liveSnapshotsCache = snapshots
                    val refreshed = inputs.copy(
                        grantedScopes = XposedServiceController.getGrantedScopes(),
                        runningTargets = XposedServiceController.getRunningTargets(),
                        liveSnapshots = snapshots,
                    )
                    healthInputs = refreshed
                    healthStatus = ModuleHealthEvaluator.evaluate(refreshed)
                }
            }
        }
    }

    private fun requestMissingScopes(missingPackages: List<String>) {
        XposedServiceController.requestMissingScopes(missingPackages) { _, error ->
            runOnUiThread {
                if (error == null) {
                    Toast.makeText(this, R.string.scope_request_sent, Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, getString(R.string.scope_request_failed, error), Toast.LENGTH_SHORT).show()
                }
                mainHandler.postDelayed({ recomputeHealth(queryLive = true) }, 600L)
            }
        }
    }

    private fun hotReloadTargets() {
        XposedServiceController.hotReloadRunningTargets { ok, fail, errMsg ->
            runOnUiThread {
                val msg = if (fail == 0) {
                    getString(R.string.hot_reload_success, ok)
                } else {
                    getString(R.string.hot_reload_partial, errMsg ?: "unknown")
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                mainHandler.postDelayed({ recomputeHealth(queryLive = true) }, 700L)
            }
        }
    }

    private fun restartHosts() {
        val required = ModuleScopePolicy.requiredPackages(cachedIsSystemUiHost, cachedLaunchers)
        HostControlCoordinator.restartHosts(
            context = this,
            requiredPackages = required,
            runningTargets = XposedServiceController.getRunningTargets(),
            ipcSecret = XposedServiceController.ipcSecret,
        ) { outcome ->
            val message = when (outcome) {
                is HostControlCoordinator.RestartOutcome.RestartedRootless ->
                    getString(R.string.restart_success_rootless)
                is HostControlCoordinator.RestartOutcome.RestartedWithRoot ->
                    getString(R.string.restart_success_root)
                is HostControlCoordinator.RestartOutcome.NeedsManualRestart ->
                    getString(R.string.restart_manual_needed, outcome.packages.joinToString())
            }
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            mainHandler.postDelayed({ recomputeHealth(queryLive = true) }, 2200L)
        }
    }

    private fun openNavigationSettings() {
        val candidates = listOf(
            Intent("android.settings.SYSTEM_NAVIGATION_SETTINGS"),
            Intent("com.android.settings.GESTURE_NAVIGATION_SETTINGS"),
            Intent(Settings.ACTION_DISPLAY_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in candidates) {
            if (intent.resolveActivity(packageManager) != null) {
                runCatching { startActivity(intent) }.onSuccess { return }
            }
        }
    }

    private fun openUrlInBrowser(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    private fun copyDiagnosticReport() {
        val report = ModuleHealthEvaluator.buildDiagnosticReport(
            appVersionName = BuildConfig.VERSION_NAME,
            deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidRelease = Build.VERSION.RELEASE ?: "",
            sdkInt = Build.VERSION.SDK_INT,
            inputs = healthInputs,
            status = healthStatus,
        )
        val cm = getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText("HyperEdge Diagnostics", report))
        Toast.makeText(this, R.string.diag_report_copied, Toast.LENGTH_SHORT).show()
    }

    private fun detectInstalledLaunchers(): List<String> =
        ModuleScopePolicy.LAUNCHER_PACKAGES.filter { pkg ->
            runCatching {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(pkg, 0)
                true
            }.getOrDefault(false)
        }

    private fun emptyHealthInputs() = HealthInputs(
        serviceConnected = false,
        frameworkName = null,
        apiVersion = 0,
        isSystemGestureNavEnabled = true,
        isSystemUiHost = false,
        installedLaunchers = emptyList(),
        grantedScopes = emptyList(),
        runningTargets = emptyList(),
        liveSnapshots = emptyMap(),
        currentVersionCode = BuildConfig.VERSION_CODE.toLong(),
    )
}
