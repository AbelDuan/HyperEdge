package com.ziadzero.hyperedge.core.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleScopePolicyTest {

    @Test
    fun hyperOs4_requiresOnlySystemUiEvenIfLauncherInstalled() {
        val required = ModuleScopePolicy.requiredPackages(
            isSystemUiHost = true,
            installedLaunchers = listOf(ModuleScopePolicy.PKG_MIUI_HOME, ModuleScopePolicy.PKG_POCO_LAUNCHER),
        )
        assertEquals(listOf(ModuleScopePolicy.PKG_SYSTEMUI), required)
    }

    @Test
    fun hyperOs3_withPocoLauncher_requiresSystemUiAndPoco() {
        val required = ModuleScopePolicy.requiredPackages(
            isSystemUiHost = false,
            installedLaunchers = listOf(ModuleScopePolicy.PKG_POCO_LAUNCHER),
        )
        assertEquals(
            listOf(ModuleScopePolicy.PKG_SYSTEMUI, ModuleScopePolicy.PKG_POCO_LAUNCHER),
            required,
        )
    }

    @Test
    fun hyperOs3_withEmptyLauncherProbe_fallsBackToMiuiHome() {
        val required = ModuleScopePolicy.requiredPackages(
            isSystemUiHost = false,
            installedLaunchers = emptyList(),
        )
        assertEquals(
            listOf(ModuleScopePolicy.PKG_SYSTEMUI, ModuleScopePolicy.PKG_MIUI_HOME),
            required,
        )
    }

    @Test
    fun missingScopes_filtersOnlyMissingRequiredPackages() {
        val required = listOf(ModuleScopePolicy.PKG_SYSTEMUI, ModuleScopePolicy.PKG_MIUI_HOME)
        assertEquals(
            listOf(ModuleScopePolicy.PKG_MIUI_HOME),
            ModuleScopePolicy.missingScopes(required, listOf(ModuleScopePolicy.PKG_SYSTEMUI)),
        )
        assertEquals(
            emptyList<String>(),
            ModuleScopePolicy.missingScopes(required, required),
        )
    }

    @Test
    fun matchesTargetProcess_handlesExactAndSubprocess() {
        assertTrue(ModuleScopePolicy.matchesTargetProcess("com.android.systemui", "com.android.systemui"))
        assertTrue(ModuleScopePolicy.matchesTargetProcess("com.android.systemui", "com.android.systemui:screenshot"))
        assertFalse(ModuleScopePolicy.matchesTargetProcess("com.android.systemui", "com.android.systemui.extra"))
    }
}
