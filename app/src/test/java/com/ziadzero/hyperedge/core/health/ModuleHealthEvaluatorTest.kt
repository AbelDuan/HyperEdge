package com.ziadzero.hyperedge.core.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleHealthEvaluatorTest {

    private fun healthyInputs(): HealthInputs = HealthInputs(
        serviceConnected = true,
        frameworkName = "Vector",
        apiVersion = 102,
        isSystemGestureNavEnabled = true,
        isSystemUiHost = false,
        installedLaunchers = listOf(ModuleScopePolicy.PKG_MIUI_HOME),
        grantedScopes = listOf(ModuleScopePolicy.PKG_SYSTEMUI, ModuleScopePolicy.PKG_MIUI_HOME),
        runningTargets = listOf(
            RunningTargetInfo(ModuleScopePolicy.PKG_SYSTEMUI, 1001, 1000, TargetRuntimeState.UP_TO_DATE, 104000),
            RunningTargetInfo(ModuleScopePolicy.PKG_MIUI_HOME, 1002, 1000, TargetRuntimeState.UP_TO_DATE, 104000),
        ),
        liveSnapshots = mapOf(
            ModuleScopePolicy.PKG_SYSTEMUI to HostDiagnosticSnapshot(
                packageName = ModuleScopePolicy.PKG_SYSTEMUI,
                processName = ModuleScopePolicy.PKG_SYSTEMUI,
                pid = 1001,
                moduleVersionCode = 104000,
                gateState = HostGateState.HOOKED,
                hostKind = ActiveHostKind.SYSTEMUI_ACTION_ONLY,
                hooksInstalledCount = 5,
            ),
            ModuleScopePolicy.PKG_MIUI_HOME to HostDiagnosticSnapshot(
                packageName = ModuleScopePolicy.PKG_MIUI_HOME,
                processName = ModuleScopePolicy.PKG_MIUI_HOME,
                pid = 1002,
                moduleVersionCode = 104000,
                gateState = HostGateState.HOOKED,
                hostKind = ActiveHostKind.LAUNCHER_STUB,
                hooksInstalledCount = 4,
                leftStubAttached = true,
                rightStubAttached = true,
            ),
        ),
        currentVersionCode = 104000,
    )

    @Test
    fun healthyInputs_returnsHealthy() {
        val status = ModuleHealthEvaluator.evaluate(healthyInputs())
        assertEquals(ModuleHealthStatus.Healthy(activeTargetsCount = 2), status)
    }

    @Test
    fun priorityOrder_frameworkNotConnectedBeatsAll() {
        val status = ModuleHealthEvaluator.evaluate(
            healthyInputs().copy(
                serviceConnected = false,
                isSystemGestureNavEnabled = false,
                grantedScopes = emptyList(),
            )
        )
        assertEquals(ModuleHealthStatus.FrameworkNotConnected, status)
    }

    @Test
    fun priorityOrder_systemGesturesDisabledBeatsScopeIncomplete() {
        val status = ModuleHealthEvaluator.evaluate(
            healthyInputs().copy(
                isSystemGestureNavEnabled = false,
                grantedScopes = emptyList(),
            )
        )
        assertEquals(ModuleHealthStatus.SystemGesturesDisabled, status)
    }

    @Test
    fun missingScope_returnsScopeIncomplete() {
        val status = ModuleHealthEvaluator.evaluate(
            healthyInputs().copy(grantedScopes = listOf(ModuleScopePolicy.PKG_SYSTEMUI))
        )
        assertEquals(
            ModuleHealthStatus.ScopeIncomplete(listOf(ModuleScopePolicy.PKG_MIUI_HOME)),
            status,
        )
    }

    @Test
    fun missingRunningTarget_returnsRestartRequired() {
        val status = ModuleHealthEvaluator.evaluate(
            healthyInputs().copy(
                runningTargets = listOf(
                    RunningTargetInfo(ModuleScopePolicy.PKG_SYSTEMUI, 1001, 1000, TargetRuntimeState.UP_TO_DATE, 104000),
                )
            )
        )
        assertEquals(
            ModuleHealthStatus.RestartRequired(listOf(ModuleScopePolicy.PKG_MIUI_HOME)),
            status,
        )
    }

    @Test
    fun staleTargetOrVersionMismatch_returnsUpdateReloadRequired() {
        val status = ModuleHealthEvaluator.evaluate(
            healthyInputs().copy(
                runningTargets = listOf(
                    RunningTargetInfo(ModuleScopePolicy.PKG_SYSTEMUI, 1001, 1000, TargetRuntimeState.STALE, 103099),
                    RunningTargetInfo(ModuleScopePolicy.PKG_MIUI_HOME, 1002, 1000, TargetRuntimeState.UP_TO_DATE, 104000),
                )
            )
        )
        assertEquals(
            ModuleHealthStatus.UpdateReloadRequired(listOf(ModuleScopePolicy.PKG_SYSTEMUI)),
            status,
        )
    }

    @Test
    fun failedHookOrDetachedSystemUiNativeStub_returnsHookDegraded() {
        val failedHookStatus = ModuleHealthEvaluator.evaluate(
            healthyInputs().copy(
                liveSnapshots = mapOf(
                    ModuleScopePolicy.PKG_MIUI_HOME to HostDiagnosticSnapshot(
                        packageName = ModuleScopePolicy.PKG_MIUI_HOME,
                        processName = ModuleScopePolicy.PKG_MIUI_HOME,
                        pid = 1002,
                        moduleVersionCode = 104000,
                        gateState = HostGateState.INIT_FAILED,
                        failedHookIds = listOf("launcher.stub.attached"),
                        lastError = "Class not found",
                    )
                )
            )
        )
        assertTrue(failedHookStatus is ModuleHealthStatus.HookDegraded)

        val detachedH4 = ModuleHealthEvaluator.evaluate(
            healthyInputs().copy(
                isSystemUiHost = true,
                grantedScopes = listOf(ModuleScopePolicy.PKG_SYSTEMUI),
                runningTargets = listOf(
                    RunningTargetInfo(ModuleScopePolicy.PKG_SYSTEMUI, 1001, 1000, TargetRuntimeState.UP_TO_DATE, 104000),
                ),
                liveSnapshots = mapOf(
                    ModuleScopePolicy.PKG_SYSTEMUI to HostDiagnosticSnapshot(
                        packageName = ModuleScopePolicy.PKG_SYSTEMUI,
                        processName = ModuleScopePolicy.PKG_SYSTEMUI,
                        pid = 1001,
                        moduleVersionCode = 104000,
                        gateState = HostGateState.HOOKED,
                        hostKind = ActiveHostKind.SYSTEMUI_NATIVE,
                        leftStubAttached = false,
                        rightStubAttached = false,
                    )
                ),
            )
        )
        assertTrue(detachedH4 is ModuleHealthStatus.HookDegraded)
    }

    @Test
    fun transientRuntimeErrorWithHealthyGate_remainsHealthy() {
        val status = ModuleHealthEvaluator.evaluate(
            healthyInputs().copy(
                liveSnapshots = mapOf(
                    ModuleScopePolicy.PKG_MIUI_HOME to HostDiagnosticSnapshot(
                        packageName = ModuleScopePolicy.PKG_MIUI_HOME,
                        processName = ModuleScopePolicy.PKG_MIUI_HOME,
                        pid = 1002,
                        moduleVersionCode = 104000,
                        gateState = HostGateState.HOOKED,
                        hostKind = ActiveHostKind.LAUNCHER_STUB,
                        hooksInstalledCount = 4,
                        leftStubAttached = true,
                        rightStubAttached = true,
                        lastError = "One-off action failure",
                    )
                )
            )
        )
        assertTrue(status is ModuleHealthStatus.Healthy)
    }

    @Test
    fun hostDiagnosticSnapshot_jsonRoundTripPreservesAllFields() {
        val original = HostDiagnosticSnapshot(
            packageName = ModuleScopePolicy.PKG_SYSTEMUI,
            processName = ModuleScopePolicy.PKG_SYSTEMUI,
            pid = 4321,
            moduleVersionCode = 104000,
            gateState = HostGateState.HOOKED,
            hostKind = ActiveHostKind.SYSTEMUI_NATIVE,
            hooksInstalledCount = 6,
            failedHookIds = listOf("sysui.foo"),
            leftStubAttached = true,
            rightStubAttached = false,
            windowType = 2026,
            lastError = "Sample error",
            lastErrorTimeMs = 1796500000000L,
            foregroundPackage = "com.example.game",
            recentEvents = listOf(
                DiagnosticEvent(1796500000001L, "I", "Stub", "Added LEFT type=2026"),
            ),
        )
        val parsed = HostDiagnosticSnapshot.fromJson(original.toJson())
        assertNotNull(parsed)
        assertEquals(original, parsed)
    }
}
