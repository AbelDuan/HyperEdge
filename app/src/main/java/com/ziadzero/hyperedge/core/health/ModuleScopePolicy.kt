package com.ziadzero.hyperedge.core.health

/**
 * Single source of truth defining which target packages HyperEdge requires in its LSPosed/Vector
 * scope and how running process names map back to those packages.
 */
object ModuleScopePolicy {

    const val PKG_SYSTEMUI = "com.android.systemui"
    const val PKG_MIUI_HOME = "com.miui.home"
    const val PKG_POCO_LAUNCHER = "com.mi.android.globallauncher"

    val LAUNCHER_PACKAGES: List<String> = listOf(PKG_MIUI_HOME, PKG_POCO_LAUNCHER)

    fun requiredPackages(
        isSystemUiHost: Boolean,
        installedLaunchers: List<String>,
    ): List<String> {
        if (isSystemUiHost) {
            return listOf(PKG_SYSTEMUI)
        }
        val launchers = installedLaunchers
            .distinct()
            .filter { it in LAUNCHER_PACKAGES }
            .ifEmpty { listOf(PKG_MIUI_HOME) }
        return listOf(PKG_SYSTEMUI) + launchers
    }

    fun missingScopes(
        required: List<String>,
        grantedScopes: Collection<String>,
    ): List<String> {
        val grantedSet = grantedScopes.toHashSet()
        return required.filter { it !in grantedSet }
    }

    fun matchesTargetProcess(packageName: String, processName: String): Boolean {
        return processName == packageName || processName.startsWith("$packageName:")
    }
}
