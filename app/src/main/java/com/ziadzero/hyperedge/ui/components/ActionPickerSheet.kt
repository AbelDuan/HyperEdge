package com.ziadzero.hyperedge.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ziadzero.hyperedge.R
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.SwipeLength
import com.ziadzero.hyperedge.ui.theme.LocalHyperColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionPickerSheet(
    side: EdgeSide,
    direction: GestureDirection,
    swipeLength: SwipeLength = SwipeLength.SHORT,
    currentAction: EdgeAction,
    showInheritOption: Boolean = false,
    isInherited: Boolean = false,
    inheritedActionLabel: String? = null,
    onSelectInherit: (() -> Unit)? = null,
    onSelectAction: (EdgeAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val primary = MaterialTheme.colorScheme.primary
    val grouped = ActionCategory.entries.map { cat ->
        cat to EdgeAction.entries.filter { action ->
            ActionMetadata.category(action) == cat &&
                // Multi-task actions are tier-specific: TASK_SWITCH switches from the immediate
                // long slot, TASK_LIST opens the card strip from the long-hold slot.
                when (action) {
                    EdgeAction.TASK_SWITCH -> swipeLength == SwipeLength.LONG
                    EdgeAction.TASK_LIST -> swipeLength == SwipeLength.HOLD
                    else -> true
                }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HyperIconBadge(
                    icon = ActionMetadata.directionIcon(side, direction),
                    tint = primary,
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    val sideTitle = stringResource(
                        if (side == EdgeSide.LEFT) R.string.tab_left_handle else R.string.tab_right_handle
                    )
                    val lengthSuffix = when (swipeLength) {
                        SwipeLength.LONG -> " · ${stringResource(R.string.swipe_length_long)}"
                        SwipeLength.HOLD -> " · ${stringResource(R.string.swipe_length_hold)}"
                        else -> ""
                    }
                    Text(
                        text = "$sideTitle · ${directionLabel(direction)}$lengthSuffix",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.choose_action),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (showInheritOption && onSelectInherit != null) {
                    item(key = "inherit_default") {
                        InheritActionBannerTile(
                            inheritedLabel = inheritedActionLabel ?: actionLabel(currentAction),
                            selected = isInherited,
                            onClick = onSelectInherit,
                        )
                    }
                }
                grouped.forEach { (category, actions) ->
                    item(key = "header_${category.name}") {
                        Text(
                            text = categoryLabel(category),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp),
                        )
                    }
                    val rows = actions.chunked(2)
                    items(
                        items = rows,
                        key = { row -> "${category.name}_${row.joinToString("_") { it.name }}" },
                    ) { rowActions ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowActions.forEach { action ->
                                ActionTile(
                                    action = action,
                                    selected = !isInherited && action == currentAction,
                                    onClick = { onSelectAction(action) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (rowActions.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun InheritActionBannerTile(
    inheritedLabel: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val hyper = LocalHyperColors.current
    val primary = MaterialTheme.colorScheme.primary
    val containerColor = if (selected) {
        primary.copy(alpha = if (hyper.isDark) 0.18f else 0.09f)
    } else {
        hyper.subtleFill
    }
    val border = if (selected) {
        BorderStroke(1.5.dp, primary)
    } else {
        BorderStroke(0.75.dp, hyper.cardBorder)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HyperIconBadge(
                icon = HyperIcons.Undo,
                tint = primary,
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.action_use_default_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) primary else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.action_use_default_desc, inheritedLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = HyperIcons.CheckCircle,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ActionTile(
    action: EdgeAction,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hyper = LocalHyperColors.current
    val primary = MaterialTheme.colorScheme.primary
    val accent = ActionMetadata.accentColor(action, hyper.isDark)

    val containerColor = if (selected) {
        primary.copy(alpha = if (hyper.isDark) 0.18f else 0.09f)
    } else {
        hyper.subtleFill
    }
    val border = if (selected) {
        BorderStroke(1.5.dp, primary)
    } else {
        BorderStroke(0.75.dp, hyper.cardBorder)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = border,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HyperIconBadge(
                icon = ActionMetadata.icon(action),
                tint = if (selected) primary else accent,
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = actionLabel(action),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = HyperIcons.CheckCircle,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
