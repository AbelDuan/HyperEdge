package com.ziadzero.hyperedge.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ziadzero.hyperedge.BuildConfig
import com.ziadzero.hyperedge.R
import com.ziadzero.hyperedge.core.health.HealthInputs
import com.ziadzero.hyperedge.core.health.HostDiagnosticSnapshot
import com.ziadzero.hyperedge.core.health.ModuleHealthStatus
import com.ziadzero.hyperedge.core.health.ModuleScopePolicy
import com.ziadzero.hyperedge.ui.components.HealthStatusBanner
import com.ziadzero.hyperedge.ui.components.HyperDivider
import com.ziadzero.hyperedge.ui.components.HyperIconBadge
import com.ziadzero.hyperedge.ui.components.HyperIcons
import com.ziadzero.hyperedge.ui.components.HyperSection
import com.ziadzero.hyperedge.ui.theme.LocalHyperColors

@Composable
fun DiagnosticsScreen(
    healthInputs: HealthInputs,
    healthStatus: ModuleHealthStatus,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCopyReport: () -> Unit,
    onRequestScope: (List<String>) -> Unit,
    onHotReload: () -> Unit,
    onRestart: () -> Unit,
    onOpenNavSettings: () -> Unit,
) {
    val hyper = LocalHyperColors.current
    val primary = MaterialTheme.colorScheme.primary
    val requiredPackages = ModuleScopePolicy.requiredPackages(
        isSystemUiHost = healthInputs.isSystemUiHost,
        installedLaunchers = healthInputs.installedLaunchers,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DiagIconButton(icon = HyperIcons.ArrowBack, cd = null, onClick = onBack)
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.diag_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            DiagIconButton(
                icon = HyperIcons.RestartSystem,
                cd = stringResource(R.string.diag_refresh),
                onClick = onRefresh,
            )
            Spacer(Modifier.width(8.dp))
            DiagIconButton(
                icon = HyperIcons.ContentCopy,
                cd = stringResource(R.string.diag_copy_report),
                onClick = onCopyReport,
            )
        }

        if (healthStatus is ModuleHealthStatus.Healthy) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = hyper.successContainer,
                border = BorderStroke(0.75.dp, hyper.success.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HyperIconBadge(icon = HyperIcons.CheckCircle, tint = hyper.success)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.info_diagnostics_healthy),
                            style = MaterialTheme.typography.titleMedium,
                            color = hyper.success,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${healthStatus.activeTargetsCount} / ${requiredPackages.size} target(s) active",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        } else {
            HealthStatusBanner(
                status = healthStatus,
                onRequestScope = onRequestScope,
                onHotReload = onHotReload,
                onRestart = onRestart,
                onOpenNavSettings = onOpenNavSettings,
                onOpenDiagnostics = onRefresh,
                showDiagnosticsFallbackAction = false,
            )
        }

        HyperSection(title = stringResource(R.string.diag_section_env)) {
            DiagKeyValueRow(
                label = stringResource(R.string.diag_app_version),
                value = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            )
            HyperDivider()
            DiagKeyValueRow(
                label = stringResource(R.string.info_status),
                value = if (healthInputs.serviceConnected && !healthInputs.frameworkName.isNullOrBlank()) {
                    "${healthInputs.frameworkName} · API ${healthInputs.apiVersion}"
                } else {
                    stringResource(R.string.status_inactive)
                },
                valueColor = if (healthInputs.serviceConnected) hyper.success else hyper.warning,
            )
            HyperDivider()
            DiagKeyValueRow(
                label = stringResource(R.string.info_host_mode),
                value = stringResource(
                    if (healthInputs.isSystemUiHost) R.string.info_host_systemui else R.string.info_host_launcher
                ),
            )
            HyperDivider()
            DiagKeyValueRow(
                label = stringResource(R.string.diag_nav_mode),
                value = stringResource(
                    if (healthInputs.isSystemGestureNavEnabled) R.string.diag_nav_gestures else R.string.diag_nav_buttons
                ),
                valueColor = if (healthInputs.isSystemGestureNavEnabled) hyper.success else hyper.warning,
            )
        }

        HyperSection(title = stringResource(R.string.diag_section_targets)) {
            requiredPackages.forEachIndexed { idx, pkg ->
                if (idx > 0) HyperDivider()
                val inScope = pkg in healthInputs.grantedScopes
                val running = healthInputs.runningTargets.firstOrNull {
                    ModuleScopePolicy.matchesTargetProcess(pkg, it.processName)
                }
                val snapshot = healthInputs.liveSnapshots[pkg]

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = friendlyPkgName(pkg),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = pkg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = stringResource(
                                if (inScope) R.string.diag_scope_granted else R.string.diag_scope_missing
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (inScope) hyper.success else hyper.warning,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (running != null) {
                                stringResource(R.string.diag_running_pid, running.pid, running.state.name)
                            } else {
                                stringResource(R.string.diag_not_running)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = if (snapshot != null) {
                                stringResource(R.string.diag_live_pong, snapshot.hooksInstalledCount)
                            } else {
                                stringResource(R.string.diag_live_no_pong)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (snapshot != null) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    if (snapshot != null) {
                        val typeSuffix = if (snapshot.windowType > 0) " (type=${snapshot.windowType})" else ""
                        val fgSuffix = snapshot.foregroundPackage?.let { " · fg=$it" }.orEmpty()
                        Text(
                            text = stringResource(
                                R.string.diag_stubs_attached,
                                if (snapshot.leftStubAttached) "✓" else "✗",
                                if (snapshot.rightStubAttached) "✓" else "✗",
                                typeSuffix,
                            ) + " · ${snapshot.hostKind.id}$fgSuffix",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        val allIssues = collectIssuesAndEvents(healthInputs.liveSnapshots)
        HyperSection(title = stringResource(R.string.diag_section_events)) {
            if (allIssues.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.diag_no_issues),
                        style = MaterialTheme.typography.bodyMedium,
                        color = hyper.success,
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((isError, line) in allIssues) {
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun DiagIconButton(
    icon: ImageVector,
    cd: String?,
    onClick: () -> Unit,
) {
    val hyper = LocalHyperColors.current
    Surface(
        shape = RoundedCornerShape(13.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, hyper.cardBorder),
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(13.dp))
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = cd,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun DiagKeyValueRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun friendlyPkgName(pkg: String): String = when (pkg) {
    ModuleScopePolicy.PKG_SYSTEMUI -> "System UI"
    ModuleScopePolicy.PKG_MIUI_HOME -> "System Launcher"
    ModuleScopePolicy.PKG_POCO_LAUNCHER -> "POCO Launcher"
    else -> pkg
}

private fun collectIssuesAndEvents(
    snapshots: Map<String, HostDiagnosticSnapshot>,
): List<Pair<Boolean, String>> {
    val out = ArrayList<Pair<Boolean, String>>()
    for ((pkg, snap) in snapshots) {
        val shortPkg = friendlyPkgName(pkg)
        if (snap.failedHookIds.isNotEmpty()) {
            out.add(true to "[$shortPkg] Failed hooks: ${snap.failedHookIds.joinToString()}")
        }
        if (!snap.lastError.isNullOrBlank()) {
            out.add(true to "[$shortPkg] ${snap.lastError}")
        }
        for (ev in snap.recentEvents.takeLast(8)) {
            out.add((ev.level == "E") to "[$shortPkg/${ev.level}/${ev.tag}] ${ev.message}")
        }
    }
    return out
}
