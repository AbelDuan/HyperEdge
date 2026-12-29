package com.ziadzero.hyperedge.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziadzero.hyperedge.R
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.config.HandleConfig
import com.ziadzero.hyperedge.core.health.HealthInputs
import com.ziadzero.hyperedge.core.health.ModuleHealthStatus
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.SwipeLength
import com.ziadzero.hyperedge.core.update.UpdateReleaseInfo
import com.ziadzero.hyperedge.service.GitHubUpdateChecker
import com.ziadzero.hyperedge.ui.components.ActionPickerSheet
import com.ziadzero.hyperedge.ui.components.AppPickerSheet
import com.ziadzero.hyperedge.ui.components.EdgePreviewOverlay
import com.ziadzero.hyperedge.ui.components.HealthStatusBanner
import com.ziadzero.hyperedge.ui.components.HyperDivider
import com.ziadzero.hyperedge.ui.components.HyperExpandableSection
import com.ziadzero.hyperedge.ui.components.HyperIcons
import com.ziadzero.hyperedge.ui.components.HyperSideSwitcher
import com.ziadzero.hyperedge.ui.components.HyperSliderRow
import com.ziadzero.hyperedge.ui.components.HyperToggleRow
import com.ziadzero.hyperedge.ui.components.InteractivePhonePreview
import com.ziadzero.hyperedge.ui.components.MasterControlCard
import com.ziadzero.hyperedge.ui.components.PerAppRulesCard
import com.ziadzero.hyperedge.ui.components.PreviewOverlayMode
import com.ziadzero.hyperedge.ui.components.SettingsHeaderBar
import com.ziadzero.hyperedge.ui.components.UpdateAvailableBanner
import kotlin.math.roundToInt
import java.util.Locale

private const val TEMPLATE_PSEUDO_PREFIX = "__tpl__"
private const val GAME_PSEUDO_PACKAGE = "__game_mode__"

private enum class ScreenPage {
    MAIN,
    INFO,
    DIAGNOSTICS,
    PER_APP_RULES,
    APP_RULE_EDITOR,
    TEMPLATE_LIST,
    TEMPLATE_EDITOR,
    GAME_MODE_EDITOR,
}

@Composable
fun EdgeSettingsScreen(
    config: EdgeConfig,
    healthInputs: HealthInputs,
    healthStatus: ModuleHealthStatus,
    hasIpcSecret: Boolean,
    updateState: GitHubUpdateChecker.UpdateState,
    autoUpdateEnabled: Boolean,
    includeBetaUpdates: Boolean,
    onConfigChange: (EdgeConfig) -> Unit,
    onResetDefaults: () -> Unit,
    onRestartSystemUiAndLauncher: () -> Unit,
    onHotReloadTargets: () -> Unit,
    onRequestScope: (List<String>) -> Unit,
    onOpenNavSettings: () -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onCopyDiagnosticReport: () -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenReleaseUrl: (String) -> Unit,
    onSkipUpdateVersion: (String) -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onToggleBetaUpdates: (Boolean) -> Unit,
) {
    var currentPage by rememberSaveable { mutableStateOf(ScreenPage.MAIN) }
    var diagnosticsReturnTo by remember { mutableStateOf(ScreenPage.MAIN) }
    var editingAppTarget by remember { mutableStateOf<AppRuleTarget?>(null) }
    var editingTemplateId by remember { mutableStateOf<String?>(null) }
    var showRestartDialog by rememberSaveable { mutableStateOf(false) }
    var showResetDialog by rememberSaveable { mutableStateOf(false) }
    var inspectingUpdate by remember { mutableStateOf<UpdateReleaseInfo?>(null) }

    BackHandler(enabled = currentPage != ScreenPage.MAIN) {
        currentPage = when (currentPage) {
            ScreenPage.APP_RULE_EDITOR -> ScreenPage.PER_APP_RULES
            ScreenPage.TEMPLATE_EDITOR -> ScreenPage.TEMPLATE_LIST
            ScreenPage.GAME_MODE_EDITOR -> ScreenPage.TEMPLATE_LIST
            ScreenPage.TEMPLATE_LIST -> ScreenPage.PER_APP_RULES
            ScreenPage.PER_APP_RULES -> ScreenPage.MAIN
            ScreenPage.DIAGNOSTICS -> diagnosticsReturnTo
            ScreenPage.INFO -> ScreenPage.MAIN
            ScreenPage.MAIN -> ScreenPage.MAIN
        }
    }

    AnimatedContent(
        targetState = currentPage,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
        label = "screenNav",
    ) { page ->
        when (page) {
            ScreenPage.INFO -> InfoScreen(
                isModuleActive = healthInputs.serviceConnected,
                frameworkInfo = if (healthInputs.serviceConnected && !healthInputs.frameworkName.isNullOrBlank()) {
                    "${healthInputs.frameworkName} · API ${healthInputs.apiVersion}"
                } else {
                    null
                },
                healthStatus = healthStatus,
                updateState = updateState,
                autoUpdateEnabled = autoUpdateEnabled,
                includeBetaUpdates = includeBetaUpdates,
                onBack = { currentPage = ScreenPage.MAIN },
                onOpenDiagnostics = {
                    onRefreshDiagnostics()
                    diagnosticsReturnTo = ScreenPage.INFO
                    currentPage = ScreenPage.DIAGNOSTICS
                },
                onCheckUpdates = onCheckUpdates,
                onOpenUpdateDetails = { inspectingUpdate = it },
                onToggleAutoUpdate = onToggleAutoUpdate,
                onToggleBetaUpdates = onToggleBetaUpdates,
                onRequestReset = { showResetDialog = true },
            )

            ScreenPage.DIAGNOSTICS -> DiagnosticsScreen(
                healthInputs = healthInputs,
                healthStatus = healthStatus,
                onBack = { currentPage = diagnosticsReturnTo },
                onRefresh = onRefreshDiagnostics,
                onCopyReport = onCopyDiagnosticReport,
                onRequestScope = onRequestScope,
                onHotReload = onHotReloadTargets,
                onRestart = onRestartSystemUiAndLauncher,
                onOpenNavSettings = onOpenNavSettings,
            )

            ScreenPage.MAIN -> MainSettingsContent(
                config = config,
                healthStatus = healthStatus,
                updateState = updateState,
                onConfigChange = onConfigChange,
                onRestartClick = { showRestartDialog = true },
                onInfoClick = { currentPage = ScreenPage.INFO },
                onOpenPerAppRules = { currentPage = ScreenPage.PER_APP_RULES },
                onRequestScope = onRequestScope,
                onHotReload = onHotReloadTargets,
                onRestartHosts = onRestartSystemUiAndLauncher,
                onOpenNavSettings = onOpenNavSettings,
                onOpenDiagnostics = {
                    onRefreshDiagnostics()
                    diagnosticsReturnTo = ScreenPage.MAIN
                    currentPage = ScreenPage.DIAGNOSTICS
                },
                onInspectUpdate = { inspectingUpdate = it },
                onDismissUpdate = onSkipUpdateVersion,
            )

            ScreenPage.PER_APP_RULES -> PerAppRulesScreen(
                config = config,
                onBack = { currentPage = ScreenPage.MAIN },
                onConfigChange = onConfigChange,
                onOpenTemplates = { currentPage = ScreenPage.TEMPLATE_LIST },
                onSelectApp = { target ->
                    editingAppTarget = target
                    currentPage = ScreenPage.APP_RULE_EDITOR
                },
            )

            ScreenPage.TEMPLATE_LIST -> TemplateListScreen(
                config = config,
                onBack = { currentPage = ScreenPage.PER_APP_RULES },
                onConfigChange = onConfigChange,
                onEditTemplate = { id ->
                    editingTemplateId = id
                    currentPage = ScreenPage.TEMPLATE_EDITOR
                },
                onEditGameMode = { currentPage = ScreenPage.GAME_MODE_EDITOR },
            )

            ScreenPage.TEMPLATE_EDITOR -> {
                val template = config.templateById(editingTemplateId)
                if (template != null) {
                    AppRuleEditorScreen(
                        target = AppRuleTarget(
                            packageName = TEMPLATE_PSEUDO_PREFIX + template.id,
                            label = template.name,
                            icon = null,
                            isGame = false,
                        ),
                        globalConfig = config.copy(
                            appRules = config.appRules + (TEMPLATE_PSEUDO_PREFIX + template.id to template.rule),
                        ),
                        onUpdateRule = { newRule ->
                            onConfigChange(
                                config.withTemplateRule(
                                    template.id,
                                    newRule ?: com.ziadzero.hyperedge.core.config.AppRule(
                                        mode = com.ziadzero.hyperedge.core.config.AppRuleMode.INHERIT,
                                    ),
                                ),
                            )
                        },
                        onBack = { currentPage = ScreenPage.TEMPLATE_LIST },
                    )
                } else {
                    currentPage = ScreenPage.TEMPLATE_LIST
                }
            }

            ScreenPage.GAME_MODE_EDITOR -> AppRuleEditorScreen(
                target = AppRuleTarget(
                    packageName = GAME_PSEUDO_PACKAGE,
                    label = stringResource(R.string.template_game_mode),
                    icon = null,
                    isGame = false,
                ),
                globalConfig = config.copy(
                    appRules = config.appRules + (
                        GAME_PSEUDO_PACKAGE to (config.gameRule
                            ?: com.ziadzero.hyperedge.core.config.AppRule(
                                mode = com.ziadzero.hyperedge.core.config.AppRuleMode.CUSTOM,
                            ))
                        ),
                ),
                onUpdateRule = { newRule ->
                    onConfigChange(
                        config.copy(
                            gameRule = newRule ?: com.ziadzero.hyperedge.core.config.AppRule(
                                mode = com.ziadzero.hyperedge.core.config.AppRuleMode.INHERIT,
                            ),
                        ),
                    )
                },
                onBack = { currentPage = ScreenPage.TEMPLATE_LIST },
            )

            ScreenPage.APP_RULE_EDITOR -> {
                val target = editingAppTarget
                if (target != null) {
                    AppRuleEditorScreen(
                        target = target,
                        globalConfig = config,
                        onUpdateRule = { newRule ->
                            onConfigChange(config.withAppRule(target.packageName, newRule))
                        },
                        onBack = { currentPage = ScreenPage.PER_APP_RULES },
                    )
                } else {
                    currentPage = ScreenPage.PER_APP_RULES
                }
            }
        }
    }

    if (showRestartDialog) {
        val canRootlessRestart = healthInputs.runningTargets.isNotEmpty() && hasIpcSecret
        val canHotReload = healthInputs.runningTargets.isNotEmpty()
        AlertDialog(
            onDismissRequest = { showRestartDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = stringResource(R.string.restart_ui_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = stringResource(
                        if (canRootlessRestart) R.string.restart_ui_body_rootless else R.string.restart_ui_body_fallback
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showRestartDialog = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    if (canHotReload) {
                        TextButton(
                            onClick = {
                                showRestartDialog = false
                                onHotReloadTargets()
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.restart_hot_reload),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRestartDialog = false
                        onRestartSystemUiAndLauncher()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.restart_ui_confirm),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
        )
    }

    val releaseToView = inspectingUpdate
    if (releaseToView != null) {
        AlertDialog(
            onDismissRequest = { inspectingUpdate = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.update_dialog_title, releaseToView.version.normalizedTag),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (releaseToView.isPrerelease) {
                        Text(
                            text = stringResource(R.string.update_dialog_prerelease),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val notes = releaseToView.notes.ifBlank {
                        stringResource(R.string.update_dialog_no_notes)
                    }
                    Text(
                        text = notes.take(1600),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        inspectingUpdate = null
                        onSkipUpdateVersion(releaseToView.tagName)
                    },
                ) {
                    Text(stringResource(R.string.update_action_skip))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        inspectingUpdate = null
                        onOpenReleaseUrl(releaseToView.htmlUrl)
                    },
                ) {
                    Text(
                        text = stringResource(R.string.update_action_open_github),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = stringResource(R.string.reset_confirm_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.reset_confirm_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        onResetDefaults()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.action_confirm_reset),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
        )
    }
}

@Composable
private fun MainSettingsContent(
    config: EdgeConfig,
    healthStatus: ModuleHealthStatus,
    updateState: GitHubUpdateChecker.UpdateState,
    onConfigChange: (EdgeConfig) -> Unit,
    onRestartClick: () -> Unit,
    onInfoClick: () -> Unit,
    onOpenPerAppRules: () -> Unit,
    onRequestScope: (List<String>) -> Unit,
    onHotReload: () -> Unit,
    onRestartHosts: () -> Unit,
    onOpenNavSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onInspectUpdate: (UpdateReleaseInfo) -> Unit,
    onDismissUpdate: (String) -> Unit,
) {
    var selectedSide by rememberSaveable { mutableStateOf(EdgeSide.RIGHT) }
    var selectedLength by rememberSaveable { mutableStateOf(SwipeLength.SHORT) }
    var pickingDirection by remember { mutableStateOf<GestureDirection?>(null) }
    var pickingAppForDirection by remember { mutableStateOf<GestureDirection?>(null) }
    var previewMode by rememberSaveable { mutableStateOf(PreviewOverlayMode.NONE) }
    var editingOuterPanel by rememberSaveable { mutableStateOf(false) }
    var dimensionsExpanded by rememberSaveable { mutableStateOf(false) }
    var behaviorExpanded by rememberSaveable { mutableStateOf(false) }

    val activeLength = if (config.longSwipeEnabled || config.holdSwipeEnabled) selectedLength else SwipeLength.SHORT

    val defaultHandle = remember { HandleConfig() }
    val defaultConfig = remember { EdgeConfig() }
    val primary = MaterialTheme.colorScheme.primary
    val localConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val onInnerPanel = minOf(localConfig.screenWidthDp, localConfig.screenHeightDp) >= 500
    val activeHandle = config.handleFor(selectedSide)
    // A second panel only exists on a foldable. Without it the cover overrides are meaningless, so
    // the screen shows a single set of values instead of two.
    val panelContext = androidx.compose.ui.platform.LocalContext.current
    val displayManager = remember(panelContext) {
        panelContext.getSystemService(android.hardware.display.DisplayManager::class.java)
    }
    val hasCoverPanel = remember(displayManager) {
        (displayManager?.displays?.size ?: 1) >= 2
    }

    val activeOuterHandle = if (!hasCoverPanel) {
        null
    } else if (selectedSide == EdgeSide.LEFT) {
        config.outerLeftHandle
    } else {
        config.outerRightHandle
    }
    val outerTriggerActive = hasCoverPanel && config.outerScreenTriggerPercent != null

    // While any cover-panel override is on, the preview and its distance overlays must show the
    // cover values, otherwise the diagram sits still while the sliders move.
    // The preview mirrors whichever panel the user is editing right now: dragging a global slider
    // must animate the global handle, dragging a cover slider must animate the cover one.
    val previewConfig = if (editingOuterPanel) config.forPanel(innerPanel = false) else config
    val updateOuterHandle: ((HandleConfig) -> HandleConfig) -> Unit = { transform ->
        val base = activeOuterHandle ?: activeHandle
        val updated = transform(base)
        onConfigChange(
            if (selectedSide == EdgeSide.LEFT) config.copy(outerLeftHandle = updated)
            else config.copy(outerRightHandle = updated)
        )
    }
    val updateActiveHandle: ((HandleConfig) -> HandleConfig) -> Unit = { transform ->
        val updated = transform(activeHandle)
        onConfigChange(
            if (selectedSide == EdgeSide.LEFT) config.copy(leftHandle = updated)
            else config.copy(rightHandle = updated)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsHeaderBar(
                healthStatus = healthStatus,
                onRestartClick = onRestartClick,
                onInfoClick = onInfoClick,
            )

            AnimatedVisibility(
                visible = healthStatus !is ModuleHealthStatus.Healthy,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                HealthStatusBanner(
                    status = healthStatus,
                    onRequestScope = onRequestScope,
                    onHotReload = onHotReload,
                    onRestart = onRestartHosts,
                    onOpenNavSettings = onOpenNavSettings,
                    onOpenDiagnostics = onOpenDiagnostics,
                )
            }

            val availableUpdate = (updateState as? GitHubUpdateChecker.UpdateState.UpdateAvailable)
                ?.takeIf { !it.isSkipped }
                ?.release
            AnimatedVisibility(
                visible = availableUpdate != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                if (availableUpdate != null) {
                    UpdateAvailableBanner(
                        release = availableUpdate,
                        onOpenDetails = { onInspectUpdate(availableUpdate) },
                        onDismiss = { onDismissUpdate(availableUpdate.tagName) },
                    )
                }
            }

            MasterControlCard(
                config = config,
                onToggle = { onConfigChange(config.copy(masterEnabled = it)) },
            )

            HyperSideSwitcher(
                selectedSide = selectedSide,
                leftEnabled = config.leftHandle.enabled,
                rightEnabled = config.rightHandle.enabled,
                onSelectSide = { selectedSide = it },
            )

            InteractivePhonePreview(
                config = previewConfig,
                selectedSide = selectedSide,
                selectedLength = activeLength,
                onSelectSide = { selectedSide = it },
                onSelectLength = { selectedLength = it },
                onToggleHandleEnabled = { enabled ->
                    updateActiveHandle { it.copy(enabled = enabled) }
                },
                onToggleLongSwipe = { enabled ->
                    if (!enabled) selectedLength = SwipeLength.SHORT
                    onConfigChange(config.copy(longSwipeEnabled = enabled))
                },
                onPickDirection = { pickingDirection = it },
            )

            HyperExpandableSection(
                icon = HyperIcons.Ruler,
                iconTint = primary,
                title = stringResource(R.string.section_dimensions),
                summary = run {
                    val shown = if (editingOuterPanel) previewConfig.handleFor(selectedSide) else activeHandle
                    "${shown.widthDp.roundToInt()}dp · ${shown.heightPercent.roundToInt()}% · " +
                        "${shown.positionPercent.roundToInt()}% · ${(shown.alpha * 100).roundToInt()}%"
                },
                expanded = dimensionsExpanded,
                onToggleExpand = { dimensionsExpanded = !dimensionsExpanded },
                enabled = config.masterEnabled && activeHandle.enabled,
            ) {
                val dimEnabled = config.masterEnabled && activeHandle.enabled
                HyperSliderRow(
                    label = stringResource(R.string.slider_width),
                    valueText = "${activeHandle.widthDp.roundToInt()} dp",
                    value = activeHandle.widthDp,
                    defaultValue = defaultHandle.widthDp,
                    valueRange = 12f..48f,
                    enabled = dimEnabled,
                    onValueChange = { v ->
                        editingOuterPanel = false
                        updateActiveHandle { it.copy(widthDp = v) }
                    },
                    onDragStateChange = {
                        previewMode = if (it) PreviewOverlayMode.HANDLE_DIMENSIONS else PreviewOverlayMode.NONE
                    },
                )
                HyperSliderRow(
                    label = stringResource(R.string.slider_height),
                    valueText = "${activeHandle.heightPercent.roundToInt()}%",
                    value = activeHandle.heightPercent,
                    defaultValue = defaultHandle.heightPercent,
                    valueRange = 18f..90f,
                    enabled = dimEnabled,
                    onValueChange = { v ->
                        editingOuterPanel = false
                        updateActiveHandle { it.copy(heightPercent = v) }
                    },
                    onDragStateChange = {
                        previewMode = if (it) PreviewOverlayMode.HANDLE_DIMENSIONS else PreviewOverlayMode.NONE
                    },
                )
                HyperSliderRow(
                    label = stringResource(R.string.slider_position),
                    valueText = "${activeHandle.positionPercent.roundToInt()}%",
                    value = activeHandle.positionPercent,
                    defaultValue = defaultHandle.positionPercent,
                    valueRange = 10f..90f,
                    enabled = dimEnabled,
                    onValueChange = { v ->
                        editingOuterPanel = false
                        updateActiveHandle { it.copy(positionPercent = v) }
                    },
                    onDragStateChange = {
                        previewMode = if (it) PreviewOverlayMode.HANDLE_DIMENSIONS else PreviewOverlayMode.NONE
                    },
                )
                HyperDivider()
                if (hasCoverPanel) {
                HyperToggleRow(
                    icon = HyperIcons.ScreenRotation,
                    iconTint = Color(0xFF4C8DFF),
                    title = stringResource(R.string.toggle_outer_size),
                    subtitle = stringResource(R.string.toggle_outer_size_sub),
                    checked = activeOuterHandle != null,
                    enabled = dimEnabled,
                    onCheckedChange = { on ->
                        editingOuterPanel = on
                        onConfigChange(
                            if (on) {
                                if (selectedSide == EdgeSide.LEFT) config.copy(outerLeftHandle = activeHandle)
                                else config.copy(outerRightHandle = activeHandle)
                            } else {
                                if (selectedSide == EdgeSide.LEFT) config.copy(outerLeftHandle = null)
                                else config.copy(outerRightHandle = null)
                            },
                        )
                    },
                )
                }
                val outerHandle = activeOuterHandle
                if (outerHandle != null) {
                    HyperSliderRow(
                        label = stringResource(R.string.outer_prefix, stringResource(R.string.slider_width)),
                        valueText = "${outerHandle.widthDp.roundToInt()} dp",
                        value = outerHandle.widthDp,
                        defaultValue = defaultHandle.widthDp,
                        valueRange = 12f..48f,
                        enabled = dimEnabled,
                        onValueChange = { v ->
                            editingOuterPanel = true
                            updateOuterHandle { it.copy(widthDp = v) }
                        },
                        onDragStateChange = {
                            previewMode = if (it) PreviewOverlayMode.HANDLE_DIMENSIONS else PreviewOverlayMode.NONE
                        },
                    )
                    HyperSliderRow(
                        label = stringResource(R.string.outer_prefix, stringResource(R.string.slider_height)),
                        valueText = "${outerHandle.heightPercent.roundToInt()}%",
                        value = outerHandle.heightPercent,
                        defaultValue = defaultHandle.heightPercent,
                        valueRange = 18f..90f,
                        enabled = dimEnabled,
                        onValueChange = { v ->
                            editingOuterPanel = true
                            updateOuterHandle { it.copy(heightPercent = v) }
                        },
                        onDragStateChange = {
                            previewMode = if (it) PreviewOverlayMode.HANDLE_DIMENSIONS else PreviewOverlayMode.NONE
                        },
                    )
                    HyperSliderRow(
                        label = stringResource(R.string.outer_prefix, stringResource(R.string.slider_position)),
                        valueText = "${outerHandle.positionPercent.roundToInt()}%",
                        value = outerHandle.positionPercent,
                        defaultValue = defaultHandle.positionPercent,
                        valueRange = 10f..90f,
                        enabled = dimEnabled,
                        onValueChange = { v ->
                            editingOuterPanel = true
                            updateOuterHandle { it.copy(positionPercent = v) }
                        },
                        onDragStateChange = {
                            previewMode = if (it) PreviewOverlayMode.HANDLE_DIMENSIONS else PreviewOverlayMode.NONE
                        },
                    )
                }
                HyperSliderRow(
                    label = stringResource(R.string.slider_alpha),
                    valueText = "${(activeHandle.alpha * 100).roundToInt()}%",
                    value = activeHandle.alpha,
                    defaultValue = defaultHandle.alpha,
                    valueRange = 0f..0.75f,
                    resetTolerance = 0.01f,
                    enabled = dimEnabled,
                    onValueChange = { v ->
                        editingOuterPanel = false
                        updateActiveHandle { it.copy(alpha = v) }
                    },
                    onDragStateChange = {
                        previewMode = if (it) PreviewOverlayMode.HANDLE_DIMENSIONS else PreviewOverlayMode.NONE
                    },
                )
                Spacer(Modifier.height(6.dp))
            }

            val shortPct = config.triggerDistancePercent.coerceIn(8f, 45f)
            val longPct = config.longSwipeDistancePercent.coerceIn(20f, 80f)
            val angleDeg = config.diagonalAngleDeg.coerceIn(15f, 65f)
            HyperExpandableSection(
                icon = HyperIcons.TuneSliders,
                iconTint = Color(0xFF16A366),
                title = stringResource(R.string.section_behavior),
                summary = buildString {
                    append("${shortPct.roundToInt()}%")
                    if (config.longSwipeEnabled) append(" · ${longPct.roundToInt()}%")
                    if (config.holdSwipeEnabled) {
                        append(" · ${config.holdSwipeDistancePercent.coerceIn(4f, 80f).roundToInt()}%")
                    }
                    append(" · ${angleDeg.roundToInt()}°")
                },
                expanded = behaviorExpanded,
                onToggleExpand = { behaviorExpanded = !behaviorExpanded },
                enabled = config.masterEnabled,
            ) {
                Text(
                    text = when {
                        !hasCoverPanel -> stringResource(R.string.panel_single_hint)
                        !outerTriggerActive -> stringResource(R.string.panel_shared_hint)
                        onInnerPanel -> stringResource(R.string.panel_split_hint)
                        else -> stringResource(R.string.panel_now_outer)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
                HyperSliderRow(
                    label = if (!outerTriggerActive) {
                        stringResource(R.string.slider_trigger_distance)
                    } else {
                        stringResource(R.string.slider_trigger_distance) + " · " + stringResource(R.string.panel_inner)
                    },
                    valueText = "${shortPct.roundToInt()}%",
                    value = shortPct,
                    defaultValue = defaultConfig.triggerDistancePercent,
                    valueRange = 8f..45f,
                    enabled = config.masterEnabled,
                    onValueChange = {
                            editingOuterPanel = false
                            onConfigChange(config.copy(triggerDistancePercent = it))
                        },
                    onDragStateChange = {
                        previewMode = if (it) PreviewOverlayMode.SHORT_SWIPE_DISTANCE else PreviewOverlayMode.NONE
                    },
                )
                AnimatedVisibility(
                    visible = config.longSwipeEnabled,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    HyperSliderRow(
                        label = stringResource(R.string.slider_long_swipe_distance),
                        valueText = "${longPct.roundToInt()}%",
                        value = longPct,
                        defaultValue = defaultConfig.longSwipeDistancePercent,
                        valueRange = 20f..80f,
                        enabled = config.masterEnabled,
                        onValueChange = {
                            editingOuterPanel = false
                            onConfigChange(config.copy(longSwipeDistancePercent = it))
                        },
                        onDragStateChange = {
                            previewMode = if (it) PreviewOverlayMode.LONG_SWIPE_DISTANCE else PreviewOverlayMode.NONE
                        },
                    )
                }
                HyperToggleRow(
                    icon = HyperIcons.TouchApp,
                    iconTint = Color(0xFF7C4DFF),
                    title = stringResource(R.string.toggle_hold_swipe),
                    subtitle = stringResource(R.string.toggle_hold_swipe_sub),
                    checked = config.holdSwipeEnabled,
                    enabled = config.masterEnabled,
                    onCheckedChange = { on -> onConfigChange(config.copy(holdSwipeEnabled = on)) },
                )
                AnimatedVisibility(
                    visible = config.holdSwipeEnabled,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    val holdPct = config.holdSwipeDistancePercent.coerceIn(4f, 80f)
                    HyperSliderRow(
                        label = stringResource(R.string.slider_hold_swipe_distance),
                        valueText = "${holdPct.roundToInt()}%",
                        value = holdPct,
                        defaultValue = defaultConfig.holdSwipeDistancePercent,
                        valueRange = 4f..80f,
                        enabled = config.masterEnabled,
                        onValueChange = {
                            editingOuterPanel = false
                            onConfigChange(config.copy(holdSwipeDistancePercent = it))
                        },
                        onDragStateChange = {
                            previewMode = if (it) PreviewOverlayMode.LONG_SWIPE_DISTANCE else PreviewOverlayMode.NONE
                        },
                    )
                }
                AnimatedVisibility(
                    visible = config.holdSwipeEnabled,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    val holdMs = config.longSwipeHoldDelayMs.coerceIn(0, 1500).toFloat()
                    HyperSliderRow(
                        label = stringResource(R.string.slider_long_swipe_hold),
                        valueText = if (holdMs <= 0f) stringResource(R.string.slider_long_swipe_hold_off) else "${holdMs.roundToInt()} ms",
                        value = holdMs,
                        defaultValue = 300f,
                        valueRange = 0f..1500f,
                        resetTolerance = 1f,
                        enabled = config.masterEnabled,
                        onValueChange = {
                            onConfigChange(config.copy(longSwipeHoldDelayMs = it.roundToInt()))
                        },
                    )
                }
                AnimatedVisibility(
                    visible = config.holdSwipeEnabled,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    HyperToggleRow(
                        icon = HyperIcons.AutoAwesome,
                        iconTint = primary,
                        title = stringResource(R.string.toggle_long_swipe_hold_auto),
                        subtitle = stringResource(R.string.toggle_long_swipe_hold_auto_sub),
                        checked = config.longSwipeHoldAutoFire,
                        enabled = config.masterEnabled,
                        onCheckedChange = { on -> onConfigChange(config.copy(longSwipeHoldAutoFire = on)) },
                    )
                }
                AnimatedVisibility(
                    visible = config.longSwipeEnabled || config.holdSwipeEnabled,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    val taskSensitivity = config.taskSwitchSensitivityPercent.coerceIn(40f, 300f)
                    HyperSliderRow(
                        label = stringResource(R.string.slider_task_switch_sensitivity),
                        valueText = "${taskSensitivity.roundToInt()}%",
                        value = taskSensitivity,
                        defaultValue = defaultConfig.taskSwitchSensitivityPercent,
                        valueRange = 40f..300f,
                        enabled = config.masterEnabled,
                        onValueChange = {
                            onConfigChange(config.copy(taskSwitchSensitivityPercent = it))
                        },
                    )
                }
                AnimatedVisibility(
                    visible = config.longSwipeEnabled || config.holdSwipeEnabled,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    val idleTimeout = config.taskCardIdleTimeoutMs.coerceIn(1000, 3000)
                    HyperSliderRow(
                        label = stringResource(R.string.slider_task_card_idle_timeout),
                        valueText = String.format(Locale.US, "%.1f s", idleTimeout / 1000f),
                        value = idleTimeout / 1000f,
                        defaultValue = defaultConfig.taskCardIdleTimeoutMs / 1000f,
                        valueRange = 1f..3f,
                        enabled = config.masterEnabled,
                        onValueChange = {
                            onConfigChange(config.copy(taskCardIdleTimeoutMs = (it * 1000f).roundToInt()))
                        },
                    )
                }
                HyperDivider()
                if (hasCoverPanel) {
                HyperToggleRow(
                    icon = HyperIcons.ScreenRotation,
                    iconTint = Color(0xFF4C8DFF),
                    title = stringResource(R.string.toggle_outer_override),
                    subtitle = stringResource(R.string.toggle_outer_override_sub),
                    checked = config.outerScreenTriggerPercent != null,
                    enabled = config.masterEnabled,
                    onCheckedChange = { on ->
                        editingOuterPanel = on
                        onConfigChange(
                            if (on) {
                                config.copy(
                                    outerScreenTriggerPercent = config.triggerDistancePercent,
                                    outerScreenLongSwipePercent = config.longSwipeDistancePercent,
                                )
                            } else {
                                config.copy(
                                    outerScreenTriggerPercent = null,
                                    outerScreenLongSwipePercent = null,
                                )
                            },
                        )
                    },
                )
                }
                val outerShort = config.outerScreenTriggerPercent
                if (outerShort != null) {
                    HyperSliderRow(
                        label = stringResource(R.string.slider_outer_trigger),
                        valueText = "${outerShort.roundToInt()}%",
                        value = outerShort,
                        defaultValue = defaultConfig.triggerDistancePercent,
                        valueRange = 8f..45f,
                        enabled = config.masterEnabled,
                        onValueChange = {
                            editingOuterPanel = true
                            onConfigChange(config.copy(outerScreenTriggerPercent = it))
                        },
                        onDragStateChange = {
                            previewMode = if (it) PreviewOverlayMode.SHORT_SWIPE_DISTANCE else PreviewOverlayMode.NONE
                        },
                    )
                }
                val outerLong = config.outerScreenLongSwipePercent
                if (outerShort != null && outerLong != null && config.longSwipeEnabled) {
                    HyperSliderRow(
                        label = stringResource(R.string.slider_outer_long_swipe),
                        valueText = "${outerLong.roundToInt()}%",
                        value = outerLong,
                        defaultValue = defaultConfig.longSwipeDistancePercent,
                        valueRange = 20f..80f,
                        enabled = config.masterEnabled,
                        onValueChange = {
                            editingOuterPanel = true
                            onConfigChange(config.copy(outerScreenLongSwipePercent = it))
                        },
                        onDragStateChange = {
                            previewMode = if (it) PreviewOverlayMode.LONG_SWIPE_DISTANCE else PreviewOverlayMode.NONE
                        },
                    )
                }
                HyperSliderRow(
                    label = stringResource(R.string.slider_diagonal_angle),
                    valueText = "${angleDeg.roundToInt()}°",
                    value = angleDeg,
                    defaultValue = defaultConfig.diagonalAngleDeg,
                    valueRange = 15f..65f,
                    enabled = config.masterEnabled,
                    onValueChange = {
                            editingOuterPanel = false
                            onConfigChange(config.copy(diagonalAngleDeg = it))
                        },
                    onDragStateChange = {
                        previewMode = if (it) PreviewOverlayMode.DIAGONAL_ANGLE else PreviewOverlayMode.NONE
                    },
                )
                HyperDivider()
                HyperToggleRow(
                    icon = HyperIcons.Vibration,
                    iconTint = Color(0xFF16A366),
                    title = stringResource(R.string.toggle_haptic),
                    subtitle = stringResource(R.string.toggle_haptic_sub),
                    checked = config.hapticEnabled,
                    enabled = config.masterEnabled,
                    onCheckedChange = { onConfigChange(config.copy(hapticEnabled = it)) },
                )
                HyperDivider()
                HyperToggleRow(
                    icon = HyperIcons.ScreenRotation,
                    iconTint = Color(0xFFFF9F43),
                    title = stringResource(R.string.toggle_landscape),
                    subtitle = stringResource(R.string.toggle_landscape_sub),
                    checked = config.disableInLandscape,
                    enabled = config.masterEnabled,
                    onCheckedChange = { onConfigChange(config.copy(disableInLandscape = it)) },
                )
                HyperDivider()
                HyperToggleRow(
                    icon = HyperIcons.Tag,
                    iconTint = Color(0xFFA77BFF),
                    title = stringResource(R.string.toggle_badge),
                    subtitle = stringResource(R.string.toggle_badge_sub),
                    checked = config.showActionBadge,
                    enabled = config.masterEnabled,
                    onCheckedChange = { onConfigChange(config.copy(showActionBadge = it)) },
                )
                HyperDivider()
                HyperToggleRow(
                    icon = HyperIcons.Swipe,
                    iconTint = Color(0xFF4C8DFF),
                    title = stringResource(R.string.setting_gesture_indicator),
                    subtitle = stringResource(R.string.setting_gesture_indicator_sub),
                    checked = config.hideGestureIndicator,
                    enabled = config.masterEnabled,
                    onCheckedChange = { onConfigChange(config.copy(hideGestureIndicator = it)) },
                )
                HyperDivider()
                HyperToggleRow(
                    icon = HyperIcons.Info,
                    iconTint = Color(0xFF8892A6),
                    title = stringResource(R.string.toggle_verbose_log),
                    subtitle = stringResource(R.string.toggle_verbose_log_sub),
                    checked = config.verboseLogging,
                    enabled = true,
                    onCheckedChange = { onConfigChange(config.copy(verboseLogging = it)) },
                )

            }

            PerAppRulesCard(
                configuredCount = config.appRules.size,
                enabled = config.masterEnabled,
                onClick = onOpenPerAppRules,
            )

            Spacer(Modifier.height(14.dp))
        }

        EdgePreviewOverlay(
            config = previewConfig,
            highlightedSide = selectedSide,
            mode = previewMode,
            modifier = Modifier.fillMaxSize(),
        )
    }

    val dirToPick = pickingDirection
    if (dirToPick != null) {
        ActionPickerSheet(
            side = selectedSide,
            direction = dirToPick,
            swipeLength = activeLength,
            currentAction = activeHandle.actionFor(dirToPick, activeLength),
            onSelectAction = { chosen ->
                pickingDirection = null
                if (chosen == EdgeAction.LAUNCH_APP) {
                    pickingAppForDirection = dirToPick
                } else {
                    updateActiveHandle { h -> h.withDirectionAction(dirToPick, chosen, null, activeLength) }
                }
            },
            onDismiss = { pickingDirection = null },
        )
    }

    val appDir = pickingAppForDirection
    if (appDir != null) {
        AppPickerSheet(
            selectedPackage = activeHandle.appPackageFor(appDir, activeLength),
            onSelectApp = { chosenPkg ->
                updateActiveHandle { h ->
                    h.withDirectionAction(appDir, EdgeAction.LAUNCH_APP, chosenPkg, activeLength)
                }
                pickingAppForDirection = null
            },
            onDismiss = { pickingAppForDirection = null },
        )
    }
}
