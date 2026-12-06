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
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.SwipeLength
import com.ziadzero.hyperedge.ui.components.ActionPickerSheet
import com.ziadzero.hyperedge.ui.components.AppPickerSheet
import com.ziadzero.hyperedge.ui.components.EdgePreviewOverlay
import com.ziadzero.hyperedge.ui.components.GesturesDisabledBanner
import com.ziadzero.hyperedge.ui.components.HyperDivider
import com.ziadzero.hyperedge.ui.components.HyperExpandableSection
import com.ziadzero.hyperedge.ui.components.HyperIcons
import com.ziadzero.hyperedge.ui.components.HyperSideSwitcher
import com.ziadzero.hyperedge.ui.components.HyperSliderRow
import com.ziadzero.hyperedge.ui.components.HyperToggleRow
import com.ziadzero.hyperedge.ui.components.InactiveModuleBanner
import com.ziadzero.hyperedge.ui.components.InteractivePhonePreview
import com.ziadzero.hyperedge.ui.components.MasterControlCard
import com.ziadzero.hyperedge.ui.components.PreviewOverlayMode
import com.ziadzero.hyperedge.ui.components.SettingsHeaderBar
import kotlin.math.roundToInt

@Composable
fun EdgeSettingsScreen(
    config: EdgeConfig,
    isModuleActive: Boolean,
    frameworkInfo: String?,
    isSystemGestureNavEnabled: Boolean,
    onConfigChange: (EdgeConfig) -> Unit,
    onResetDefaults: () -> Unit,
    onRestartSystemUiAndLauncher: () -> Unit,
) {
    var showInfo by remember { mutableStateOf(false) }
    var showRestartDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = showInfo) {
        showInfo = false
    }

    AnimatedContent(
        targetState = showInfo,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
        label = "mainInfoNav",
    ) { infoVisible ->
        if (infoVisible) {
            InfoScreen(
                isModuleActive = isModuleActive,
                frameworkInfo = frameworkInfo,
                onBack = { showInfo = false },
                onRequestReset = { showResetDialog = true },
            )
        } else {
            MainSettingsContent(
                config = config,
                isModuleActive = isModuleActive,
                isSystemGestureNavEnabled = isSystemGestureNavEnabled,
                onConfigChange = onConfigChange,
                onRestartClick = { showRestartDialog = true },
                onInfoClick = { showInfo = true },
            )
        }
    }

    if (showRestartDialog) {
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
                    text = stringResource(R.string.restart_ui_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            dismissButton = {
                TextButton(onClick = { showRestartDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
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
    isModuleActive: Boolean,
    isSystemGestureNavEnabled: Boolean,
    onConfigChange: (EdgeConfig) -> Unit,
    onRestartClick: () -> Unit,
    onInfoClick: () -> Unit,
) {
    var selectedSide by remember { mutableStateOf(EdgeSide.RIGHT) }
    var selectedLength by remember { mutableStateOf(SwipeLength.SHORT) }
    var pickingDirection by remember { mutableStateOf<GestureDirection?>(null) }
    var pickingAppForDirection by remember { mutableStateOf<GestureDirection?>(null) }
    var previewMode by remember { mutableStateOf(PreviewOverlayMode.NONE) }
    var dimensionsExpanded by remember { mutableStateOf(false) }
    var behaviorExpanded by remember { mutableStateOf(false) }

    val activeLength = if (config.longSwipeEnabled) selectedLength else SwipeLength.SHORT

    val defaultHandle = remember { HandleConfig() }
    val defaultConfig = remember { EdgeConfig() }
    val primary = MaterialTheme.colorScheme.primary
    val activeHandle = config.handleFor(selectedSide)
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
                isModuleActive = isModuleActive,
                onRestartClick = onRestartClick,
                onInfoClick = onInfoClick,
            )

            AnimatedVisibility(
                visible = !isModuleActive,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                InactiveModuleBanner()
            }

            AnimatedVisibility(
                visible = !isSystemGestureNavEnabled,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                GesturesDisabledBanner()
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
                config = config,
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
                summary = "${activeHandle.widthDp.roundToInt()}dp · ${activeHandle.heightPercent.roundToInt()}% · ${activeHandle.positionPercent.roundToInt()}% · ${(activeHandle.alpha * 100).roundToInt()}%",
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
                    onValueChange = { v -> updateActiveHandle { it.copy(widthDp = v) } },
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
                    onValueChange = { v -> updateActiveHandle { it.copy(heightPercent = v) } },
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
                    onValueChange = { v -> updateActiveHandle { it.copy(positionPercent = v) } },
                    onDragStateChange = {
                        previewMode = if (it) PreviewOverlayMode.HANDLE_DIMENSIONS else PreviewOverlayMode.NONE
                    },
                )
                HyperSliderRow(
                    label = stringResource(R.string.slider_alpha),
                    valueText = "${(activeHandle.alpha * 100).roundToInt()}%",
                    value = activeHandle.alpha,
                    defaultValue = defaultHandle.alpha,
                    valueRange = 0f..0.75f,
                    resetTolerance = 0.01f,
                    enabled = dimEnabled,
                    onValueChange = { v -> updateActiveHandle { it.copy(alpha = v) } },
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
                summary = if (config.longSwipeEnabled) {
                    "${shortPct.roundToInt()}% · ${longPct.roundToInt()}% · ${angleDeg.roundToInt()}°"
                } else {
                    "${shortPct.roundToInt()}% · ${angleDeg.roundToInt()}°"
                },
                expanded = behaviorExpanded,
                onToggleExpand = { behaviorExpanded = !behaviorExpanded },
                enabled = config.masterEnabled,
            ) {
                HyperSliderRow(
                    label = stringResource(R.string.slider_trigger_distance),
                    valueText = "${shortPct.roundToInt()}%",
                    value = shortPct,
                    defaultValue = defaultConfig.triggerDistancePercent,
                    valueRange = 8f..45f,
                    enabled = config.masterEnabled,
                    onValueChange = { onConfigChange(config.copy(triggerDistancePercent = it)) },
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
                        onValueChange = { onConfigChange(config.copy(longSwipeDistancePercent = it)) },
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
                    onValueChange = { onConfigChange(config.copy(diagonalAngleDeg = it)) },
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
            }

            Spacer(Modifier.height(14.dp))
        }

        EdgePreviewOverlay(
            config = config,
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
