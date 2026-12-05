package com.ziadzero.hyperedge.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziadzero.hyperedge.R
import com.ziadzero.hyperedge.core.config.HandleConfig
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.ui.components.ActionPickerSheet
import com.ziadzero.hyperedge.ui.components.AppPickerSheet
import com.ziadzero.hyperedge.ui.components.HyperDivider
import com.ziadzero.hyperedge.ui.components.HyperExpandableSection
import com.ziadzero.hyperedge.ui.components.HyperIconBadge
import com.ziadzero.hyperedge.ui.components.HyperIcons
import com.ziadzero.hyperedge.ui.components.HyperSideSwitcher
import com.ziadzero.hyperedge.ui.components.HyperSliderRow
import com.ziadzero.hyperedge.ui.components.HyperSwitch
import com.ziadzero.hyperedge.ui.components.HyperToggleRow
import com.ziadzero.hyperedge.ui.components.InteractivePhonePreview
import com.ziadzero.hyperedge.ui.theme.LocalHyperColors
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
    var pickingDirection by remember { mutableStateOf<GestureDirection?>(null) }
    var pickingAppForDirection by remember { mutableStateOf<GestureDirection?>(null) }
    var isDraggingDimension by remember { mutableStateOf(false) }
    var dimensionsExpanded by remember { mutableStateOf(false) }
    var behaviorExpanded by remember { mutableStateOf(false) }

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
            HeaderBar(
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
                onSelectSide = { selectedSide = it },
                onToggleHandleEnabled = { enabled ->
                    updateActiveHandle { it.copy(enabled = enabled) }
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
                    onDragStateChange = { isDraggingDimension = it },
                )
                HyperSliderRow(
                    label = stringResource(R.string.slider_height),
                    valueText = "${activeHandle.heightPercent.roundToInt()}%",
                    value = activeHandle.heightPercent,
                    defaultValue = defaultHandle.heightPercent,
                    valueRange = 18f..90f,
                    enabled = dimEnabled,
                    onValueChange = { v -> updateActiveHandle { it.copy(heightPercent = v) } },
                    onDragStateChange = { isDraggingDimension = it },
                )
                HyperSliderRow(
                    label = stringResource(R.string.slider_position),
                    valueText = "${activeHandle.positionPercent.roundToInt()}%",
                    value = activeHandle.positionPercent,
                    defaultValue = defaultHandle.positionPercent,
                    valueRange = 10f..90f,
                    enabled = dimEnabled,
                    onValueChange = { v -> updateActiveHandle { it.copy(positionPercent = v) } },
                    onDragStateChange = { isDraggingDimension = it },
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
                    onDragStateChange = { isDraggingDimension = it },
                )
                Spacer(Modifier.height(6.dp))
            }

            HyperExpandableSection(
                icon = HyperIcons.TuneSliders,
                iconTint = Color(0xFF16A366),
                title = stringResource(R.string.section_behavior),
                summary = "${config.triggerDistanceDp.roundToInt()}dp · ${config.diagonalAngleDeg.roundToInt()}°",
                expanded = behaviorExpanded,
                onToggleExpand = { behaviorExpanded = !behaviorExpanded },
                enabled = config.masterEnabled,
            ) {
                HyperSliderRow(
                    label = stringResource(R.string.slider_trigger_distance),
                    valueText = "${config.triggerDistanceDp.roundToInt()} dp",
                    value = config.triggerDistanceDp,
                    defaultValue = defaultConfig.triggerDistanceDp,
                    valueRange = 30f..84f,
                    enabled = config.masterEnabled,
                    onValueChange = { onConfigChange(config.copy(triggerDistanceDp = it)) },
                )
                HyperSliderRow(
                    label = stringResource(R.string.slider_diagonal_angle),
                    valueText = "${config.diagonalAngleDeg.roundToInt()}°",
                    value = config.diagonalAngleDeg,
                    defaultValue = defaultConfig.diagonalAngleDeg,
                    valueRange = 20f..45f,
                    enabled = config.masterEnabled,
                    onValueChange = { onConfigChange(config.copy(diagonalAngleDeg = it)) },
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

        // Physical screen edge handle preview (forced LTR so physical Left/Right never swap)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            EdgePreviewOverlay(
                config = config,
                highlightedSide = selectedSide,
                isDragging = isDraggingDimension,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    val dirToPick = pickingDirection
    if (dirToPick != null) {
        ActionPickerSheet(
            side = selectedSide,
            direction = dirToPick,
            currentAction = activeHandle.actionFor(dirToPick),
            onSelectAction = { chosen ->
                pickingDirection = null
                if (chosen == EdgeAction.LAUNCH_APP) {
                    pickingAppForDirection = dirToPick
                } else {
                    updateActiveHandle { h -> h.withDirectionAction(dirToPick, chosen, null) }
                }
            },
            onDismiss = { pickingDirection = null },
        )
    }

    val appDir = pickingAppForDirection
    if (appDir != null) {
        AppPickerSheet(
            selectedPackage = activeHandle.appPackageFor(appDir),
            onSelectApp = { chosenPkg ->
                updateActiveHandle { h ->
                    h.withDirectionAction(appDir, EdgeAction.LAUNCH_APP, chosenPkg)
                }
                pickingAppForDirection = null
            },
            onDismiss = { pickingAppForDirection = null },
        )
    }
}

@Composable
private fun HeaderBar(
    isModuleActive: Boolean,
    onRestartClick: () -> Unit,
    onInfoClick: () -> Unit,
) {
    val hyper = LocalHyperColors.current
    val pillBg = if (isModuleActive) hyper.successContainer else hyper.warningContainer
    val pillFg = if (isModuleActive) hyper.success else hyper.warning

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.width(10.dp))
            Surface(
                shape = CircleShape,
                color = pillBg,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(pillFg),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (isModuleActive) R.string.status_pill_active else R.string.status_pill_inactive
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = pillFg,
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HeaderActionButton(
                icon = HyperIcons.RestartSystem,
                contentDescription = stringResource(R.string.restart_ui_cd),
                onClick = onRestartClick,
            )
            HeaderActionButton(
                icon = HyperIcons.Info,
                contentDescription = stringResource(R.string.info_cd),
                onClick = onInfoClick,
            )
        }
    }
}

@Composable
private fun HeaderActionButton(
    icon: ImageVector,
    contentDescription: String,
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
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun InactiveModuleBanner() {
    val hyper = LocalHyperColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = hyper.warningContainer,
        border = BorderStroke(0.75.dp, hyper.warning.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HyperIconBadge(
                icon = HyperIcons.Warning,
                tint = hyper.warning,
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = stringResource(R.string.status_inactive),
                    style = MaterialTheme.typography.titleMedium,
                    color = hyper.warning,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.status_inactive_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
private fun GesturesDisabledBanner() {
    val hyper = LocalHyperColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = hyper.warningContainer,
        border = BorderStroke(0.75.dp, hyper.warning.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HyperIconBadge(
                icon = HyperIcons.Warning,
                tint = hyper.warning,
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = stringResource(R.string.gestures_disabled_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = hyper.warning,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.gestures_disabled_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
private fun MasterControlCard(
    config: EdgeConfig,
    onToggle: (Boolean) -> Unit,
) {
    val hyper = LocalHyperColors.current
    val primary = MaterialTheme.colorScheme.primary

    val stateSummaryRes = when {
        !config.masterEnabled -> R.string.master_state_paused
        config.leftHandle.enabled && config.rightHandle.enabled -> R.string.master_state_both
        config.leftHandle.enabled -> R.string.master_state_left
        config.rightHandle.enabled -> R.string.master_state_right
        else -> R.string.master_state_paused
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, hyper.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable { onToggle(!config.masterEnabled) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HyperIconBadge(
                icon = HyperIcons.TouchApp,
                tint = if (config.masterEnabled) primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.master_enable),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(stateSummaryRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (config.masterEnabled && (config.leftHandle.enabled || config.rightHandle.enabled)) {
                        primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.width(12.dp))
            HyperSwitch(
                checked = config.masterEnabled,
                onCheckedChange = onToggle,
            )
        }
    }
}

@Composable
private fun EdgePreviewOverlay(
    config: EdgeConfig,
    highlightedSide: EdgeSide,
    isDragging: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val dragBoost by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = tween(180),
        label = "edgeDragBoost",
    )

    Canvas(modifier = modifier) {
        if (!config.masterEnabled || dragBoost <= 0.01f) return@Canvas
        val screenH = size.height.toInt()
        if (screenH <= 0) return@Canvas

        fun drawHandle(handle: HandleConfig, side: EdgeSide) {
            if (!handle.enabled || side != highlightedSide) return
            val (top, bottom) = handle.computeVerticalBoundsPx(screenH)
            val touchW = handle.widthDp.dp.toPx()
            val fillAlpha = (0.36f * dragBoost).coerceIn(0f, 0.45f)

            val x = if (side == EdgeSide.LEFT) 0f else size.width - touchW
            val radius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
            val rectSize = Size(touchW, (bottom - top).coerceAtLeast(6f))
            drawRoundRect(
                color = accent.copy(alpha = fillAlpha),
                topLeft = Offset(x, top),
                size = rectSize,
                cornerRadius = radius,
            )
            drawRoundRect(
                color = accent.copy(alpha = 0.85f * dragBoost),
                topLeft = Offset(x, top),
                size = rectSize,
                cornerRadius = radius,
                style = Stroke(width = 1.5.dp.toPx()),
            )
        }

        drawHandle(config.leftHandle, EdgeSide.LEFT)
        drawHandle(config.rightHandle, EdgeSide.RIGHT)
    }
}
