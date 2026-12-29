package com.ziadzero.hyperedge.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ziadzero.hyperedge.R
import com.ziadzero.hyperedge.core.config.ActionSlotOverride
import com.ziadzero.hyperedge.core.config.AppRule
import com.ziadzero.hyperedge.core.config.AppRuleMode
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.SwipeLength
import com.ziadzero.hyperedge.ui.components.ActionMetadata
import com.ziadzero.hyperedge.ui.components.ActionPickerSheet
import com.ziadzero.hyperedge.ui.components.AppPickerSheet
import com.ziadzero.hyperedge.ui.components.HyperDivider
import com.ziadzero.hyperedge.ui.components.HyperIconBadge
import com.ziadzero.hyperedge.ui.components.HyperIcons
import com.ziadzero.hyperedge.ui.components.HyperSection
import com.ziadzero.hyperedge.ui.components.HyperSideSwitcher
import com.ziadzero.hyperedge.ui.components.HyperToggleRow
import com.ziadzero.hyperedge.ui.components.directionLabel
import com.ziadzero.hyperedge.ui.components.resolveActionDisplayLabel
import com.ziadzero.hyperedge.ui.theme.LocalHyperColors

private val LongSwipeViolet = Color(0xFF7B61FF)

@Composable
fun AppRuleEditorScreen(
    target: AppRuleTarget,
    globalConfig: EdgeConfig,
    onUpdateRule: (AppRule?) -> Unit,
    onBack: () -> Unit,
) {
    val hyper = LocalHyperColors.current
    val primary = MaterialTheme.colorScheme.primary
    val storedRule = globalConfig.ruleFor(target.packageName) ?: AppRule(mode = AppRuleMode.INHERIT)

    // Keep CUSTOM tab selected locally even before the first override is chosen.
    val gameTemplate = if (target.isGame) globalConfig.templateById(globalConfig.gameTemplateId) else null
    val gameTemplateDrives = gameTemplate != null &&
        (storedRule.mode == AppRuleMode.INHERIT ||
            storedRule.copy(templateId = null).sanitized() == gameTemplate.rule.copy(templateId = null).sanitized())
    // A template-driven game opens on "follow the template" instead of looking like the user had
    // already picked Custom.
    var activeMode by remember(target.packageName, gameTemplateDrives) {
        mutableStateOf(if (gameTemplateDrives) AppRuleMode.INHERIT else storedRule.mode)
    }
    val workingRule = if (activeMode == AppRuleMode.CUSTOM && storedRule.mode != AppRuleMode.CUSTOM) {
        AppRule(mode = AppRuleMode.CUSTOM)
    } else {
        storedRule
    }

    var selectedSide by remember { mutableStateOf(EdgeSide.RIGHT) }
    var selectedLength by remember { mutableStateOf(SwipeLength.SHORT) }
    var pickingDirection by remember { mutableStateOf<GestureDirection?>(null) }
    var pickingAppForDirection by remember { mutableStateOf<GestureDirection?>(null) }

    val activeLength = if (globalConfig.longSwipeEnabled || globalConfig.holdSwipeEnabled) selectedLength else SwipeLength.SHORT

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
            if (target.icon != null) {
                Image(
                    bitmap = target.icon,
                    contentDescription = null,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.width(10.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = target.label,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = target.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (storedRule.mode != AppRuleMode.INHERIT || activeMode != AppRuleMode.INHERIT) {
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.75.dp, hyper.cardBorder),
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .clickable {
                            activeMode = AppRuleMode.INHERIT
                            onUpdateRule(null)
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = HyperIcons.Undo,
                            contentDescription = stringResource(R.string.per_app_clear_rule),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }

        if (gameTemplateDrives) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = primary.copy(alpha = if (hyper.isDark) 0.16f else 0.09f),
                border = BorderStroke(0.75.dp, primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.per_app_game_template_active, gameTemplate!!.name),
                        style = MaterialTheme.typography.bodyMedium,
                        color = primary,
                    )
                    Text(
                        text = stringResource(R.string.per_app_game_template_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        HyperSection(title = stringResource(R.string.per_app_mode_section)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ModeOptionPill(
                    label = if (gameTemplateDrives) {
                        stringResource(R.string.per_app_mode_game_template)
                    } else {
                        stringResource(R.string.per_app_mode_inherit)
                    },
                    selected = activeMode == AppRuleMode.INHERIT,
                    accent = primary,
                    onClick = {
                        activeMode = AppRuleMode.INHERIT
                        onUpdateRule(null)
                    },
                    modifier = Modifier.weight(1f),
                )
                ModeOptionPill(
                    label = stringResource(R.string.per_app_mode_disable),
                    selected = activeMode == AppRuleMode.DISABLE,
                    accent = MaterialTheme.colorScheme.error,
                    onClick = {
                        activeMode = AppRuleMode.DISABLE
                        onUpdateRule(AppRule(mode = AppRuleMode.DISABLE))
                    },
                    modifier = Modifier.weight(1f),
                )
                ModeOptionPill(
                    label = stringResource(R.string.per_app_mode_custom),
                    selected = activeMode == AppRuleMode.CUSTOM,
                    accent = primary,
                    onClick = {
                        activeMode = AppRuleMode.CUSTOM
                        if (storedRule.mode == AppRuleMode.DISABLE) {
                            onUpdateRule(null)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        AnimatedVisibility(
            visible = activeMode == AppRuleMode.DISABLE,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HyperIconBadge(icon = HyperIcons.Block, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.per_app_disable_explain),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = activeMode == AppRuleMode.CUSTOM,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HyperSection(title = stringResource(R.string.per_app_edges_section)) {
                    HyperToggleRow(
                        icon = HyperIcons.West,
                        iconTint = Color(0xFF0284C7),
                        title = stringResource(R.string.per_app_disable_left),
                        checked = workingRule.disableLeftEdge,
                        onCheckedChange = { checked ->
                            onUpdateRule(workingRule.copy(mode = AppRuleMode.CUSTOM, disableLeftEdge = checked))
                        },
                    )
                    HyperDivider()
                    HyperToggleRow(
                        icon = HyperIcons.East,
                        iconTint = Color(0xFF0284C7),
                        title = stringResource(R.string.per_app_disable_right),
                        checked = workingRule.disableRightEdge,
                        onCheckedChange = { checked ->
                            onUpdateRule(workingRule.copy(mode = AppRuleMode.CUSTOM, disableRightEdge = checked))
                        },
                    )
                    HyperDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HyperIconBadge(icon = HyperIcons.ScreenRotation, tint = Color(0xFFFF9F43))
                            Spacer(Modifier.width(14.dp))
                            Text(
                                text = stringResource(R.string.per_app_landscape_label),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ModeOptionPill(
                                label = stringResource(R.string.per_app_landscape_inherit),
                                selected = workingRule.disableInLandscapeOverride == null,
                                accent = primary,
                                onClick = {
                                    onUpdateRule(
                                        workingRule.copy(
                                            mode = AppRuleMode.CUSTOM,
                                            disableInLandscapeOverride = null,
                                        )
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            )
                            ModeOptionPill(
                                label = stringResource(R.string.per_app_landscape_disable),
                                selected = workingRule.disableInLandscapeOverride == true,
                                accent = Color(0xFFFF9F43),
                                onClick = {
                                    onUpdateRule(
                                        workingRule.copy(
                                            mode = AppRuleMode.CUSTOM,
                                            disableInLandscapeOverride = true,
                                        )
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            )
                            ModeOptionPill(
                                label = stringResource(R.string.per_app_landscape_allow),
                                selected = workingRule.disableInLandscapeOverride == false,
                                accent = hyper.success,
                                onClick = {
                                    onUpdateRule(
                                        workingRule.copy(
                                            mode = AppRuleMode.CUSTOM,
                                            disableInLandscapeOverride = false,
                                        )
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                HyperSideSwitcher(
                    selectedSide = selectedSide,
                    leftEnabled = !workingRule.disableLeftEdge,
                    rightEnabled = !workingRule.disableRightEdge,
                    onSelectSide = { selectedSide = it },
                )

                HyperSection(title = stringResource(R.string.per_app_actions_section)) {
                    if (globalConfig.longSwipeEnabled || globalConfig.holdSwipeEnabled) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ModeOptionPill(
                                label = stringResource(R.string.swipe_length_short),
                                selected = activeLength == SwipeLength.SHORT,
                                accent = primary,
                                onClick = { selectedLength = SwipeLength.SHORT },
                                modifier = Modifier.weight(1f),
                            )
                            ModeOptionPill(
                                label = stringResource(R.string.swipe_length_long),
                                selected = activeLength == SwipeLength.LONG,
                                accent = LongSwipeViolet,
                                onClick = { selectedLength = SwipeLength.LONG },
                                modifier = Modifier.weight(1f),
                            )
                            ModeOptionPill(
                                label = stringResource(R.string.swipe_length_hold),
                                selected = activeLength == SwipeLength.HOLD,
                                accent = LongSwipeViolet,
                                onClick = { selectedLength = SwipeLength.HOLD },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        HyperDivider()
                    }

                    val baseHandle = globalConfig.handleFor(selectedSide)
                    val overrides = workingRule.overridesFor(selectedSide)

                    GestureDirection.entries.forEachIndexed { idx, dir ->
                        if (idx > 0) HyperDivider()
                        val overrideSlot = overrides.slotFor(dir, activeLength)
                        val globalAction = baseHandle.actionFor(dir, activeLength)
                        val globalPkg = baseHandle.appPackageFor(dir, activeLength)
                        val globalLabel = resolveActionDisplayLabel(globalAction, globalPkg)
                        val effectiveAction = overrideSlot?.action ?: globalAction
                        val effectiveLabel = if (overrideSlot != null) {
                            resolveActionDisplayLabel(overrideSlot.action, overrideSlot.appPackage)
                        } else {
                            stringResource(R.string.per_app_default_prefix, globalLabel)
                        }
                        val rowAccent = if (overrideSlot != null) {
                            if (activeLength != SwipeLength.SHORT) LongSwipeViolet else primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { pickingDirection = dir }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HyperIconBadge(
                                icon = ActionMetadata.directionIcon(selectedSide, dir),
                                tint = rowAccent,
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = directionLabel(dir),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = effectiveLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (overrideSlot != null) rowAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (overrideSlot != null) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            HyperIconBadge(
                                icon = ActionMetadata.icon(effectiveAction),
                                tint = if (overrideSlot != null) rowAccent else ActionMetadata.accentColor(effectiveAction, hyper.isDark),
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
    }

    val dirToPick = pickingDirection
    if (dirToPick != null) {
        val baseHandle = globalConfig.handleFor(selectedSide)
        val overrides = workingRule.overridesFor(selectedSide)
        val existingSlot = overrides.slotFor(dirToPick, activeLength)
        val globalAction = baseHandle.actionFor(dirToPick, activeLength)
        val globalLabel = resolveActionDisplayLabel(globalAction, baseHandle.appPackageFor(dirToPick, activeLength))

        ActionPickerSheet(
            side = selectedSide,
            direction = dirToPick,
            swipeLength = activeLength,
            currentAction = existingSlot?.action ?: globalAction,
            showInheritOption = true,
            isInherited = existingSlot == null,
            inheritedActionLabel = globalLabel,
            onSelectInherit = {
                pickingDirection = null
                val nextOverrides = overrides.withSlot(dirToPick, activeLength, null)
                onUpdateRule(workingRule.copy(mode = AppRuleMode.CUSTOM).withHandleOverrides(selectedSide, nextOverrides))
            },
            onSelectAction = { chosen ->
                pickingDirection = null
                if (chosen == EdgeAction.LAUNCH_APP) {
                    pickingAppForDirection = dirToPick
                } else {
                    val nextOverrides = overrides.withSlot(dirToPick, activeLength, ActionSlotOverride(chosen, null))
                    onUpdateRule(workingRule.copy(mode = AppRuleMode.CUSTOM).withHandleOverrides(selectedSide, nextOverrides))
                }
            },
            onDismiss = { pickingDirection = null },
        )
    }

    val appDir = pickingAppForDirection
    if (appDir != null) {
        val overrides = workingRule.overridesFor(selectedSide)
        val currentPkg = overrides.slotFor(appDir, activeLength)?.appPackage
        AppPickerSheet(
            selectedPackage = currentPkg,
            onSelectApp = { chosenPkg ->
                val nextOverrides = overrides.withSlot(
                    appDir,
                    activeLength,
                    ActionSlotOverride(EdgeAction.LAUNCH_APP, chosenPkg),
                )
                onUpdateRule(workingRule.copy(mode = AppRuleMode.CUSTOM).withHandleOverrides(selectedSide, nextOverrides))
                pickingAppForDirection = null
            },
            onDismiss = { pickingAppForDirection = null },
        )
    }
}

@Composable
private fun ModeOptionPill(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hyper = LocalHyperColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = if (hyper.isDark) 0.22f else 0.12f) else hyper.subtleFill,
        border = BorderStroke(
            width = if (selected) 1.25.dp else 0.75.dp,
            color = if (selected) accent else hyper.cardBorder,
        ),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
