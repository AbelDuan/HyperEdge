package com.ziadzero.hyperedge.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.ziadzero.hyperedge.BuildConfig
import com.ziadzero.hyperedge.R
import com.ziadzero.hyperedge.core.gesture.HyperOsHostMode
import com.ziadzero.hyperedge.core.health.ModuleHealthStatus
import com.ziadzero.hyperedge.core.update.UpdateReleaseInfo
import com.ziadzero.hyperedge.service.GitHubUpdateChecker
import com.ziadzero.hyperedge.ui.components.HyperDivider
import com.ziadzero.hyperedge.ui.components.HyperIconBadge
import com.ziadzero.hyperedge.ui.components.HyperIcons
import com.ziadzero.hyperedge.ui.components.HyperSection
import com.ziadzero.hyperedge.ui.components.HyperToggleRow
import com.ziadzero.hyperedge.ui.theme.LocalHyperColors

@Composable
fun InfoScreen(
    isModuleActive: Boolean,
    frameworkInfo: String?,
    healthStatus: ModuleHealthStatus,
    updateState: GitHubUpdateChecker.UpdateState,
    autoUpdateEnabled: Boolean,
    includeBetaUpdates: Boolean,
    onBack: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenUpdateDetails: (UpdateReleaseInfo) -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onToggleBetaUpdates: (Boolean) -> Unit,
    onRequestReset: () -> Unit,
) {
    val hyper = LocalHyperColors.current
    val primary = MaterialTheme.colorScheme.primary
    val context = LocalContext.current
    val isSystemUiHost = remember(context) { HyperOsHostMode.shouldHostInSystemUi(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(13.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.75.dp, hyper.cardBorder),
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = HyperIcons.ArrowBack,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.info_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.75.dp, hyper.cardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF0C172B), Color(0xFF102952), Color(0xFF1C5AE8))
                            )
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        imageVector = HyperIcons.AppMark,
                        contentDescription = stringResource(R.string.app_name),
                        modifier = Modifier.size(64.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodySmall,
                    color = primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.info_upstream_base, BuildConfig.UPSTREAM_BASE),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.xposed_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        HyperSection {
            InfoKeyValueRow(
                label = stringResource(R.string.info_developer),
                value = BuildConfig.DEVELOPER_NAME,
                valueColor = primary,
                underlined = true,
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/" + BuildConfig.UPSTREAM_REPO),
                            )
                        )
                    }
                },
            )
            HyperDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.REPO_URL))
                            )
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.info_github),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.info_repo_name),
                        style = MaterialTheme.typography.bodyMedium,
                        color = primary,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = HyperIcons.ChevronRight,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            HyperDivider()
            InfoKeyValueRow(
                label = stringResource(R.string.info_status),
                value = if (isModuleActive && !frameworkInfo.isNullOrBlank()) {
                    frameworkInfo
                } else {
                    stringResource(if (isModuleActive) R.string.status_active else R.string.status_inactive)
                },
                valueColor = if (isModuleActive) hyper.success else hyper.warning,
            )
            HyperDivider()
            InfoKeyValueRow(
                label = stringResource(R.string.info_host_mode),
                value = stringResource(
                    if (isSystemUiHost) R.string.info_host_systemui else R.string.info_host_launcher
                ),
            )
            HyperDivider()
            InfoKeyValueRow(
                label = stringResource(R.string.info_scopes),
                value = stringResource(
                    if (isSystemUiHost) R.string.info_scopes_val_h4 else R.string.info_scopes_val
                ),
            )
            HyperDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenDiagnostics)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.info_diagnostics),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val isHealthy = healthStatus is ModuleHealthStatus.Healthy
                    Text(
                        text = stringResource(
                            if (isHealthy) R.string.info_diagnostics_healthy else R.string.info_diagnostics_issue
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isHealthy) hyper.success else hyper.warning,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = HyperIcons.ChevronRight,
                        contentDescription = null,
                        tint = if (isHealthy) hyper.success else hyper.warning,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        HyperSection(title = stringResource(R.string.info_updates_section)) {
            val updateSubtitle = when (updateState) {
                GitHubUpdateChecker.UpdateState.Idle -> stringResource(R.string.info_update_tap)
                GitHubUpdateChecker.UpdateState.Checking -> stringResource(R.string.info_update_checking)
                GitHubUpdateChecker.UpdateState.UpToDate ->
                    stringResource(R.string.info_update_uptodate, BuildConfig.VERSION_NAME)
                is GitHubUpdateChecker.UpdateState.UpdateAvailable ->
                    stringResource(R.string.info_update_available, updateState.release.version.normalizedTag)
                is GitHubUpdateChecker.UpdateState.Error ->
                    stringResource(R.string.info_update_error, updateState.message)
            }
            val updateColor = when (updateState) {
                is GitHubUpdateChecker.UpdateState.UpdateAvailable -> primary
                is GitHubUpdateChecker.UpdateState.Error -> hyper.warning
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = updateState !is GitHubUpdateChecker.UpdateState.Checking) {
                        if (updateState is GitHubUpdateChecker.UpdateState.UpdateAvailable) {
                            onOpenUpdateDetails(updateState.release)
                        } else {
                            onCheckUpdates()
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HyperIconBadge(icon = HyperIcons.SystemUpdate, tint = primary)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.info_check_updates),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = updateSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = updateColor,
                        fontWeight = if (updateState is GitHubUpdateChecker.UpdateState.UpdateAvailable) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Normal
                        },
                    )
                }
                Icon(
                    imageVector = HyperIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp),
                )
            }
            HyperDivider()
            HyperToggleRow(
                icon = HyperIcons.RestartSystem,
                iconTint = hyper.success,
                title = stringResource(R.string.info_auto_update),
                subtitle = stringResource(R.string.info_auto_update_sub),
                checked = autoUpdateEnabled,
                onCheckedChange = onToggleAutoUpdate,
            )
            HyperDivider()
            HyperToggleRow(
                icon = HyperIcons.HealthShield,
                iconTint = Color(0xFF7B61FF),
                title = stringResource(R.string.info_beta_updates),
                subtitle = stringResource(R.string.info_beta_updates_sub),
                checked = includeBetaUpdates,
                onCheckedChange = onToggleBetaUpdates,
            )
        }

        HyperSection(title = stringResource(R.string.info_maintenance)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onRequestReset)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HyperIconBadge(
                    icon = HyperIcons.ResetDefaults,
                    tint = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    text = stringResource(R.string.reset_defaults),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = HyperIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun InfoKeyValueRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: (() -> Unit)? = null,
    underlined: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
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
            textDecoration = if (underlined) TextDecoration.Underline else null,
            fontWeight = FontWeight.Medium,
        )
    }
}
