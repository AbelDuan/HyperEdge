package com.ziadzero.hyperedge.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziadzero.hyperedge.R
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.ui.theme.LocalHyperColors
import kotlin.math.abs

@Composable
fun HyperSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val hyper = LocalHyperColors.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else hyper.inactiveSwitch,
        animationSpec = tween(180),
        label = "switchTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 3.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.78f),
        label = "switchThumb",
    )

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = modifier
                .alpha(if (enabled) 1f else 0.45f)
                .size(width = 48.dp, height = 27.dp)
                .clip(CircleShape)
                .background(trackColor)
                .clickable(
                    enabled = enabled,
                    role = Role.Switch,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onCheckedChange(!checked) },
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(21.dp)
                    .shadow(elevation = 2.dp, shape = CircleShape, clip = false)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}

@Composable
fun HyperIconBadge(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun HyperSection(
    title: String? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val hyper = LocalHyperColors.current
    val contentAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.48f,
        animationSpec = tween(180),
        label = "sectionAlpha",
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.75.dp, hyper.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .alpha(contentAlpha),
        ) {
            Column(content = content)
        }
    }
}

@Composable
fun HyperExpandableSection(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    summary: String,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val hyper = LocalHyperColors.current
    val cardAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.48f,
        animationSpec = tween(180),
        label = "expandSectionAlpha",
    )
    val chevronRot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(200),
        label = "chevronRot",
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, hyper.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(cardAlpha),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = enabled, onClick = onToggleExpand)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HyperIconBadge(icon = icon, tint = iconTint)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = HyperIcons.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRot),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(200)) + fadeOut(tween(140)),
            ) {
                Column {
                    HyperDivider()
                    content()
                }
            }
        }
    }
}

@Composable
fun HyperDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 18.dp),
        thickness = 0.6.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
    )
}

@Composable
fun HyperToggleRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HyperIconBadge(icon = icon, tint = iconTint)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        HyperSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}

/**
 * Authentic HyperOS 3 capsule progress slider with a visible default-value notch on the track
 * and an inline one-tap reset button whenever the current value differs from its default.
 */
@Composable
fun HyperSliderRow(
    label: String,
    valueText: String,
    value: Float,
    defaultValue: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    resetTolerance: Float = 0.5f,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
    onDragStateChange: (Boolean) -> Unit = {},
) {
    val hyper = LocalHyperColors.current
    val primary = MaterialTheme.colorScheme.primary
    val onSurfaceVar = MaterialTheme.colorScheme.onSurfaceVariant
    val layoutDir = LocalLayoutDirection.current
    val isRtl = layoutDir == LayoutDirection.Rtl

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-4f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val defaultFraction = ((defaultValue - valueRange.start) / span).coerceIn(0f, 1f)
    val isModified = enabled && abs(value - defaultValue) > resetTolerance

    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnDragStateChange by rememberUpdatedState(onDragStateChange)

    fun mapXToValue(x: Float, widthPx: Float): Float {
        if (widthPx <= 0f) return valueRange.start
        val raw = (x / widthPx).coerceIn(0f, 1f)
        val frac = if (isRtl) 1f - raw else raw
        return (valueRange.start + frac * span).coerceIn(valueRange.start, valueRange.endInclusive)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedVisibility(
                    visible = isModified,
                    enter = fadeIn(tween(140)),
                    exit = fadeOut(tween(120)),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = hyper.subtleFill,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable(enabled = enabled) {
                                latestOnValueChange(defaultValue)
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = HyperIcons.Undo,
                                contentDescription = stringResource(R.string.reset_slider_cd),
                                tint = onSurfaceVar,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = primary.copy(alpha = 0.12f),
                ) {
                    Text(
                        text = valueText,
                        style = MaterialTheme.typography.labelLarge,
                        color = primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .pointerInput(enabled, valueRange, isRtl) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        latestOnValueChange(mapXToValue(offset.x, size.width.toFloat()))
                    }
                }
                .pointerInput(enabled, valueRange, isRtl) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            latestOnDragStateChange(true)
                            latestOnValueChange(mapXToValue(offset.x, size.width.toFloat()))
                        },
                        onDragEnd = { latestOnDragStateChange(false) },
                        onDragCancel = { latestOnDragStateChange(false) },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            latestOnValueChange(mapXToValue(change.position.x, size.width.toFloat()))
                        },
                    )
                },
        ) {
            val w = size.width
            val h = size.height
            val radius = CornerRadius(h / 2f, h / 2f)
            val capsulePath = Path().apply {
                addRoundRect(RoundRect(0f, 0f, w, h, radius, radius))
            }

            clipPath(capsulePath) {
                // HyperOS 3 SeekBar track background (#1AFFFFFF dark / #14000000 light)
                drawRect(color = hyper.sliderTrack)

                // Pure smooth HyperOS capsule progress fill (zero vertical bars / no artifact at 0%)
                val fillWidth = (fraction * w).coerceIn(0f, w)
                val fillColor = if (enabled) primary else hyper.inactiveSwitch
                if (fraction > 0.001f && fillWidth > 0.5f) {
                    val fillLeft = if (isRtl) w - fillWidth else 0f
                    drawRoundRect(
                        color = fillColor,
                        topLeft = Offset(fillLeft, 0f),
                        size = Size(fillWidth, h),
                        cornerRadius = radius,
                    )
                }

                // Only show the subtle default-value dot when slider has moved away from its default
                if (isModified) {
                    val pad = h / 2f
                    val rawTickX = if (isRtl) w * (1f - defaultFraction) else w * defaultFraction
                    val tickX = rawTickX.coerceIn(pad, (w - pad).coerceAtLeast(pad))
                    val tickCovered = if (isRtl) {
                        tickX >= (w - fillWidth)
                    } else {
                        tickX <= fillWidth
                    }
                    val dotColor = if (tickCovered) {
                        Color.White.copy(alpha = 0.55f)
                    } else {
                        onSurfaceVar.copy(alpha = 0.45f)
                    }
                    drawCircle(
                        color = dotColor,
                        radius = 2.5.dp.toPx(),
                        center = Offset(tickX, h / 2f),
                    )
                }
            }
        }
    }
}

@Composable
fun HyperSideSwitcher(
    selectedSide: EdgeSide,
    leftEnabled: Boolean,
    rightEnabled: Boolean,
    onSelectSide: (EdgeSide) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hyper = LocalHyperColors.current
    val primary = MaterialTheme.colorScheme.primary

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(0.75.dp, hyper.cardBorder),
            modifier = modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            BoxWithConstraints(modifier = Modifier.padding(4.dp)) {
                val tabWidth = maxWidth / 2f
                val indicatorX by animateDpAsState(
                    targetValue = if (selectedSide == EdgeSide.LEFT) 0.dp else tabWidth,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.85f),
                    label = "sideTabIndicator",
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = if (hyper.isDark) 0.dp else 2.dp,
                    border = if (hyper.isDark) BorderStroke(0.75.dp, hyper.cardBorder) else null,
                    modifier = Modifier
                        .offset(x = indicatorX)
                        .width(tabWidth)
                        .fillMaxHeight(),
                ) {}

                Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
                    SideTabItem(
                        label = stringResource(R.string.tab_left_handle),
                        selected = selectedSide == EdgeSide.LEFT,
                        handleEnabled = leftEnabled,
                        primary = primary,
                        onClick = { onSelectSide(EdgeSide.LEFT) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    SideTabItem(
                        label = stringResource(R.string.tab_right_handle),
                        selected = selectedSide == EdgeSide.RIGHT,
                        handleEnabled = rightEnabled,
                        primary = primary,
                        onClick = { onSelectSide(EdgeSide.RIGHT) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SideTabItem(
    label: String,
    selected: Boolean,
    handleEnabled: Boolean,
    primary: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val textColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(150),
        label = "sideTabText",
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(
                    when {
                        handleEnabled && selected -> primary
                        handleEnabled -> primary.copy(alpha = 0.55f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    }
                ),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
        )
    }
}
