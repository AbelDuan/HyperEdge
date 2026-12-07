package com.ziadzero.hyperedge.core.health

enum class TargetRuntimeState {
    UP_TO_DATE,
    STALE,
    RELOADING,
    FAILED,
}

data class RunningTargetInfo(
    val processName: String,
    val pid: Int,
    val uid: Int,
    val state: TargetRuntimeState,
    val loadedVersionCode: Long,
)

data class HealthInputs(
    val serviceConnected: Boolean,
    val frameworkName: String?,
    val apiVersion: Int,
    val isSystemGestureNavEnabled: Boolean,
    val isSystemUiHost: Boolean,
    val installedLaunchers: List<String>,
    val grantedScopes: List<String>,
    val runningTargets: List<RunningTargetInfo>,
    val liveSnapshots: Map<String, HostDiagnosticSnapshot>,
    val currentVersionCode: Long,
)

sealed class ModuleHealthStatus {
    data object FrameworkNotConnected : ModuleHealthStatus()
    data object SystemGesturesDisabled : ModuleHealthStatus()
    data class ScopeIncomplete(val missingPackages: List<String>) : ModuleHealthStatus()
    data class RestartRequired(val unloadedPackages: List<String>) : ModuleHealthStatus()
    data class UpdateReloadRequired(val staleProcesses: List<String>) : ModuleHealthStatus()
    data class HookDegraded(val reasons: List<String>, val affectedPackages: List<String>) : ModuleHealthStatus()
    data class Healthy(val activeTargetsCount: Int) : ModuleHealthStatus()

    val isHealthy: Boolean
        get() = this is Healthy
}

object ModuleHealthEvaluator {

    fun evaluate(inputs: HealthInputs): ModuleHealthStatus {
        if (!inputs.serviceConnected) {
            return ModuleHealthStatus.FrameworkNotConnected
        }
        if (!inputs.isSystemGestureNavEnabled) {
            return ModuleHealthStatus.SystemGesturesDisabled
        }

        val required = ModuleScopePolicy.requiredPackages(
            isSystemUiHost = inputs.isSystemUiHost,
            installedLaunchers = inputs.installedLaunchers,
        )
        val missingScopes = ModuleScopePolicy.missingScopes(required, inputs.grantedScopes)
        if (missingScopes.isNotEmpty()) {
            return ModuleHealthStatus.ScopeIncomplete(missingScopes)
        }

        val matchedByPackage = LinkedHashMap<String, List<RunningTargetInfo>>()
        val unloadedPackages = ArrayList<String>()
        for (pkg in required) {
            val matched = inputs.runningTargets.filter { target ->
                ModuleScopePolicy.matchesTargetProcess(pkg, target.processName)
            }
            if (matched.isEmpty()) {
                unloadedPackages.add(pkg)
            } else {
                matchedByPackage[pkg] = matched
            }
        }
        if (unloadedPackages.isNotEmpty()) {
            return ModuleHealthStatus.RestartRequired(unloadedPackages)
        }

        val staleProcesses = ArrayList<String>()
        for ((_, targets) in matchedByPackage) {
            for (target in targets) {
                val versionMismatch = inputs.currentVersionCode > 0L &&
                    target.loadedVersionCode > 0L &&
                    target.loadedVersionCode != inputs.currentVersionCode
                if (target.state == TargetRuntimeState.STALE ||
                    target.state == TargetRuntimeState.FAILED ||
                    versionMismatch
                ) {
                    staleProcesses.add(target.processName)
                }
            }
        }
        if (staleProcesses.isNotEmpty()) {
            return ModuleHealthStatus.UpdateReloadRequired(staleProcesses.distinct())
        }

        val reasons = ArrayList<String>()
        val affected = LinkedHashSet<String>()
        for (pkg in required) {
            val snap = inputs.liveSnapshots[pkg] ?: continue
            when (snap.gateState) {
                HostGateState.SKIPPED_3BUTTON_NAV -> {
                    affected.add(pkg)
                    reasons.add("$pkg: skipped hooks (system gesture nav disabled)")
                }
                HostGateState.INIT_FAILED -> {
                    affected.add(pkg)
                    reasons.add(snap.lastError?.let { "$pkg: $it" } ?: "$pkg: host initialization failed")
                }
                HostGateState.UNKNOWN, HostGateState.HOOKED -> Unit
            }

            if (snap.failedHookIds.isNotEmpty()) {
                affected.add(pkg)
                reasons.add("$pkg: ${snap.failedHookIds.size} failed hook(s) [${snap.failedHookIds.joinToString()}]")
            }

            val isGestureOwner = (pkg == ModuleScopePolicy.PKG_SYSTEMUI && inputs.isSystemUiHost) ||
                (pkg != ModuleScopePolicy.PKG_SYSTEMUI && !inputs.isSystemUiHost)
            if (isGestureOwner &&
                snap.hostKind == ActiveHostKind.SYSTEMUI_NATIVE &&
                !snap.leftStubAttached &&
                !snap.rightStubAttached
            ) {
                affected.add(pkg)
                reasons.add("$pkg: no gesture stub windows attached")
            }
        }

        if (reasons.isNotEmpty()) {
            return ModuleHealthStatus.HookDegraded(
                reasons = reasons.distinct(),
                affectedPackages = affected.toList(),
            )
        }

        return ModuleHealthStatus.Healthy(activeTargetsCount = matchedByPackage.size)
    }

    fun buildDiagnosticReport(
        appVersionName: String,
        deviceLabel: String,
        androidRelease: String,
        sdkInt: Int,
        inputs: HealthInputs,
        status: ModuleHealthStatus,
    ): String = buildString {
        appendLine("HyperEdge Diagnostics Report")
        appendLine("==============================")
        appendLine("App Version: v$appVersionName (code=${inputs.currentVersionCode})")
        appendLine("Device: $deviceLabel · Android $androidRelease (API $sdkInt)")
        appendLine("Framework: ${inputs.frameworkName ?: "Not connected"} (API ${inputs.apiVersion})")
        appendLine("Host Mode: ${if (inputs.isSystemUiHost) "SystemUI Native (HyperOS 4+)" else "Launcher GestureStub"}")
        appendLine("System Gesture Nav: ${if (inputs.isSystemGestureNavEnabled) "Enabled" else "Disabled (3-button)"}")
        appendLine("Health Status: ${describeStatus(status)}")
        appendLine()

        val required = ModuleScopePolicy.requiredPackages(inputs.isSystemUiHost, inputs.installedLaunchers)
        appendLine("Required Scopes (${required.size}):")
        for (pkg in required) {
            val inScope = pkg in inputs.grantedScopes
            val targets = inputs.runningTargets.filter { ModuleScopePolicy.matchesTargetProcess(pkg, it.processName) }
            val targetStr = if (targets.isEmpty()) "not running" else targets.joinToString {
                "${it.processName}(pid=${it.pid}, state=${it.state}, ver=${it.loadedVersionCode})"
            }
            appendLine("- $pkg | inScope=$inScope | $targetStr")
        }
        appendLine()

        appendLine("Live Host Snapshots (${inputs.liveSnapshots.size}):")
        if (inputs.liveSnapshots.isEmpty()) {
            appendLine("- (none received)")
        } else {
            for ((pkg, snap) in inputs.liveSnapshots) {
                val fgPart = snap.foregroundPackage?.let { ", fg=$it" }.orEmpty()
                appendLine(
                    "- $pkg: pid=${snap.pid}, gate=${snap.gateState.id}, host=${snap.hostKind.id}, " +
                        "hooks=${snap.hooksInstalledCount}, failed=${snap.failedHookIds}, " +
                        "stubs=(L=${snap.leftStubAttached}, R=${snap.rightStubAttached}, type=${snap.windowType}$fgPart)"
                )
                if (!snap.lastError.isNullOrBlank()) {
                    appendLine("  lastError: ${snap.lastError}")
                }
                for (ev in snap.recentEvents.takeLast(8)) {
                    appendLine("  [${ev.level}/${ev.tag}] ${ev.message}")
                }
            }
        }
    }

    private fun describeStatus(status: ModuleHealthStatus): String = when (status) {
        ModuleHealthStatus.FrameworkNotConnected -> "Framework not connected"
        ModuleHealthStatus.SystemGesturesDisabled -> "System gestures disabled"
        is ModuleHealthStatus.ScopeIncomplete -> "Scope incomplete (${status.missingPackages.joinToString()})"
        is ModuleHealthStatus.RestartRequired -> "Restart required (${status.unloadedPackages.joinToString()})"
        is ModuleHealthStatus.UpdateReloadRequired -> "Reload required (${status.staleProcesses.joinToString()})"
        is ModuleHealthStatus.HookDegraded -> "Degraded (${status.reasons.joinToString("; ")})"
        is ModuleHealthStatus.Healthy -> "Healthy (${status.activeTargetsCount} targets)"
    }
}
