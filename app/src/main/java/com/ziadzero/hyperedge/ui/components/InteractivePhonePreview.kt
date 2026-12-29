package com.ziadzero.hyperedge.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziadzero.hyperedge.R
import com.ziadzero.hyperedge.core.config.HandleConfig
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.core.model.GestureDirection
import com.ziadzero.hyperedge.core.model.SwipeLength
import com.ziadzero.hyperedge.ui.theme.LocalHyperColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Must match GestureEngine.REFERENCE_WIDTH_DP. */
private const val SWIPE_REFERENCE_DP = 412f

@Composable
fun InteractivePhonePreview(
    config: EdgeConfig,
    selectedSide: EdgeSide,
    selectedLength: SwipeLength,
    onSelectSide: (EdgeSide) -> Unit,
    onSelectLength: (SwipeLength) -> Unit,
    onToggleHandleEnabled: (Boolean) -> Unit,
    onToggleLongSwipe: (Boolean) -> Unit,
    onPickDirection: (GestureDirection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hyper = LocalHyperColors.current
    val primary = MaterialTheme.colorScheme.primary
    val activeHandle = config.handleFor(selectedSide)
    val activeLength = if (config.longSwipeEnabled || config.holdSwipeEnabled) selectedLength else SwipeLength.SHORT
    val previewAlpha by animateFloatAsState(
        targetValue = if (config.masterEnabled) 1f else 0.45f,
        animationSpec = tween(200),
        label = "previewMasterAlpha",
    )

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, hyper.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .alpha(previewAlpha),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = config.masterEnabled) {
                        onToggleHandleEnabled(!activeHandle.enabled)
                    }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HyperIconBadge(
                    icon = HyperIcons.Swipe,
                    tint = if (activeHandle.enabled) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.handle_enabled),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(
                            if (activeHandle.enabled) R.string.section_gestures else R.string.handle_disabled_hint
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                HyperSwitch(
                    checked = activeHandle.enabled,
                    enabled = config.masterEnabled,
                    onCheckedChange = onToggleHandleEnabled,
                )
            }

            HyperDivider()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Force LTR so Left = physical left edge and Right = physical right edge
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        PhoneSilhouetteCanvas(
                            config = config,
                            selectedSide = selectedSide,
                            selectedLength = activeLength,
                            onSelectSide = onSelectSide,
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AnimatedVisibility(
                            visible = config.longSwipeEnabled,
                            enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                            exit = fadeOut(tween(140)) + shrinkVertically(tween(160)),
                        ) {
                            SwipeLengthSwitcher(
                                selectedLength = activeLength,
                                enabled = config.masterEnabled && activeHandle.enabled,
                                onSelectLength = onSelectLength,
                            )
                        }
                        PreviewDirectionChip(
                            side = selectedSide,
                            direction = GestureDirection.DIAGONAL_UP,
                            action = activeHandle.actionFor(GestureDirection.DIAGONAL_UP, activeLength),
                            appPackage = activeHandle.appPackageFor(GestureDirection.DIAGONAL_UP, activeLength),
                            enabled = config.masterEnabled && activeHandle.enabled,
                            onClick = { onPickDirection(GestureDirection.DIAGONAL_UP) },
                        )
                        PreviewDirectionChip(
                            side = selectedSide,
                            direction = GestureDirection.STRAIGHT,
                            action = activeHandle.actionFor(GestureDirection.STRAIGHT, activeLength),
                            appPackage = activeHandle.appPackageFor(GestureDirection.STRAIGHT, activeLength),
                            enabled = config.masterEnabled && activeHandle.enabled,
                            onClick = { onPickDirection(GestureDirection.STRAIGHT) },
                        )
                        PreviewDirectionChip(
                            side = selectedSide,
                            direction = GestureDirection.DIAGONAL_DOWN,
                            action = activeHandle.actionFor(GestureDirection.DIAGONAL_DOWN, activeLength),
                            appPackage = activeHandle.appPackageFor(GestureDirection.DIAGONAL_DOWN, activeLength),
                            enabled = config.masterEnabled && activeHandle.enabled,
                            onClick = { onPickDirection(GestureDirection.DIAGONAL_DOWN) },
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.preview_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HyperDivider()

            HyperToggleRow(
                icon = HyperIcons.Swipe,
                iconTint = Color(0xFF7B61FF),
                title = stringResource(R.string.toggle_long_swipe),
                subtitle = stringResource(R.string.toggle_long_swipe_sub),
                checked = config.longSwipeEnabled,
                enabled = config.masterEnabled,
                onCheckedChange = onToggleLongSwipe,
            )
        }
    }
}

@Composable
private fun SwipeLengthSwitcher(
    selectedLength: SwipeLength,
    enabled: Boolean,
    onSelectLength: (SwipeLength) -> Unit,
) {
    val hyper = LocalHyperColors.current
    val primary = MaterialTheme.colorScheme.primary
    val longAccent = Color(0xFF7B61FF)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = hyper.subtleFill,
        border = BorderStroke(0.75.dp, hyper.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .alpha(if (enabled) 1f else 0.55f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            listOf(
                SwipeLength.SHORT to R.string.swipe_length_short,
                SwipeLength.LONG to R.string.swipe_length_long,
                SwipeLength.HOLD to R.string.swipe_length_hold,
            ).forEach { (len, labelRes) ->
                val isSelected = selectedLength == len
                val activeTint = if (len != SwipeLength.SHORT) longAccent else primary
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (isSelected) activeTint.copy(alpha = if (hyper.isDark) 0.24f else 0.14f) else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable(enabled = enabled) { onSelectLength(len) },
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) activeTint else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 7.dp, horizontal = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewDirectionChip(
    side: EdgeSide,
    direction: GestureDirection,
    action: EdgeAction,
    appPackage: String?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val hyper = LocalHyperColors.current
    val tint = ActionMetadata.accentColor(action, hyper.isDark)
    val assigned = action != EdgeAction.NONE

    Surface(
        shape = RoundedCornerShape(15.dp),
        color = hyper.subtleFill,
        border = BorderStroke(0.75.dp, hyper.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.55f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = ActionMetadata.directionIcon(side, direction),
                contentDescription = null,
                tint = if (assigned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = directionLabel(direction),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = resolveActionDisplayLabel(action, appPackage),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (assigned) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (assigned) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(tint.copy(alpha = if (assigned) 0.14f else 0.08f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ActionMetadata.icon(action),
                    contentDescription = null,
                    tint = if (assigned) tint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
private fun PhoneSilhouetteCanvas(
    config: EdgeConfig,
    selectedSide: EdgeSide,
    selectedLength: SwipeLength,
    onSelectSide: (EdgeSide) -> Unit,
) {
    val hyper = LocalHyperColors.current
    val primary = MaterialTheme.colorScheme.primary
    val onSurfaceVar = MaterialTheme.colorScheme.onSurfaceVariant
    val frameFillTop = if (hyper.isDark) Color(0xFF101218) else Color(0xFFF6F8FC)
    val frameFillBottom = if (hyper.isDark) Color(0xFF181C26) else Color(0xFFE9EEF7)
    val bezelColor = if (hyper.isDark) Color(0xFF343640) else Color(0xFFCFD6E4)

    // Read here: DrawScope is not a composable context.
    val panelWidthDp = LocalConfiguration.current.screenWidthDp.toFloat().coerceAtLeast(200f)

    val animatedAngle by animateFloatAsState(
        targetValue = config.diagonalAngleDeg,
        animationSpec = tween(100),
        label = "previewAngle",
    )
    val animatedTrigger by animateFloatAsState(
        targetValue = config.triggerDistancePercent,
        animationSpec = tween(100),
        label = "previewTrigger",
    )
    val animatedLongTrigger by animateFloatAsState(
        targetValue = config.longSwipeDistancePercent,
        animationSpec = tween(100),
        label = "previewLongTrigger",
    )

    Box(
        modifier = Modifier
            .size(width = 114.dp, height = 212.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val tappedSide = if (offset.x < size.width / 2f) EdgeSide.LEFT else EdgeSide.RIGHT
                    onSelectSide(tappedSide)
                }
            },
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val corner = 20.dp.toPx()

            drawRoundRect(
                brush = Brush.verticalGradient(listOf(frameFillTop, frameFillBottom)),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(corner, corner),
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.42f),
                    radius = w * 0.65f,
                ),
                radius = w * 0.65f,
                center = Offset(w * 0.5f, h * 0.42f),
            )

            drawRoundRect(
                color = bezelColor,
                topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                size = Size(w - 2.dp.toPx(), h - 2.dp.toPx()),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = 1.6.dp.toPx()),
            )

            drawCircle(
                color = bezelColor.copy(alpha = 0.9f),
                radius = 2.6.dp.toPx(),
                center = Offset(w / 2f, 9.5.dp.toPx()),
            )
            drawRoundRect(
                color = bezelColor.copy(alpha = 0.85f),
                topLeft = Offset(w * 0.34f, h - 8.dp.toPx()),
                size = Size(w * 0.32f, 2.5.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            )

            val padV = 14.dp.toPx()
            val usableH = (h - padV * 2f).coerceAtLeast(1f)

            fun drawEdgeHandle(handle: HandleConfig, side: EdgeSide) {
                val isSelected = side == selectedSide
                val (topRel, bottomRel) = handle.computeVerticalBoundsPx(usableH.toInt())
                val topY = padV + topRel
                val barH = (bottomRel - topRel).coerceAtLeast(10.dp.toPx())
                val scaledW = (handle.widthDp / 48f).coerceIn(0.25f, 1f) * 8.dp.toPx() + 3.dp.toPx()
                val x = if (side == EdgeSide.LEFT) 2.5.dp.toPx() else w - 2.5.dp.toPx() - scaledW

                val barColor = when {
                    !handle.enabled -> onSurfaceVar.copy(alpha = 0.25f)
                    isSelected -> primary
                    else -> onSurfaceVar.copy(alpha = 0.45f)
                }

                if (handle.enabled) {
                    drawRoundRect(
                        color = barColor.copy(alpha = if (isSelected) 0.92f else 0.55f),
                        topLeft = Offset(x, topY),
                        size = Size(scaledW, barH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    )
                    if (isSelected) {
                        drawRoundRect(
                            color = primary.copy(alpha = 0.22f),
                            topLeft = Offset(
                                if (side == EdgeSide.LEFT) x else x - 3.dp.toPx(),
                                topY - 2.dp.toPx(),
                            ),
                            size = Size(scaledW + 3.dp.toPx(), barH + 4.dp.toPx()),
                            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                        )
                    }
                } else {
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x, topY),
                        size = Size(scaledW, barH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                        style = Stroke(
                            width = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f)),
                        ),
                    )
                }

                if (isSelected && handle.enabled) {
                    val midY = topY + barH / 2f
                    val startX = if (side == EdgeSide.LEFT) x + scaledW + 4.dp.toPx() else x - 4.dp.toPx()
                    val dirSign = if (side == EdgeSide.LEFT) 1f else -1f

                    val rayAccent = if (selectedLength != SwipeLength.SHORT) Color(0xFF7B61FF) else primary
                    // Same physical distance the engine uses: percent x 412dp, expressed as a
                    // fraction of this panel's width so the picture matches the real threshold.
                    val rayLen = if (selectedLength != SwipeLength.SHORT) {
                        val longPx = SWIPE_REFERENCE_DP * (animatedLongTrigger / 100f)
                        w * (longPx / panelWidthDp).coerceIn(0.06f, 0.94f)
                    } else {
                        val shortPx = SWIPE_REFERENCE_DP * (animatedTrigger / 100f)
                        w * (shortPx / panelWidthDp).coerceIn(0.06f, 0.94f)
                    }

                    val sectorRadius = rayLen * 0.72f
                    val sweepStart = if (side == EdgeSide.LEFT) -animatedAngle else 180f - animatedAngle
                    drawArc(
                        color = rayAccent.copy(alpha = 0.14f),
                        startAngle = sweepStart,
                        sweepAngle = animatedAngle * 2f,
                        useCenter = true,
                        topLeft = Offset(startX - sectorRadius, midY - sectorRadius),
                        size = Size(sectorRadius * 2f, sectorRadius * 2f),
                    )

                    fun drawRay(action: EdgeAction, dyFactor: Float, dxFactor: Float) {
                        val endX = startX + dirSign * rayLen * dxFactor
                        val endY = midY + rayLen * dyFactor
                        val assigned = action != EdgeAction.NONE
                        val rayColor = if (assigned) rayAccent else onSurfaceVar.copy(alpha = 0.35f)
                        val strokeW = if (assigned) 2.dp.toPx() else 1.2.dp.toPx()
                        val dash = if (assigned) null else PathEffect.dashPathEffect(floatArrayOf(6f, 5f))

                        drawLine(
                            color = rayColor,
                            start = Offset(startX, midY),
                            end = Offset(endX, endY),
                            strokeWidth = strokeW,
                            cap = StrokeCap.Round,
                            pathEffect = dash,
                        )

                        if (assigned) {
                            val vecX = endX - startX
                            val vecY = endY - midY
                            val len = hypot(vecX, vecY).coerceAtLeast(1f)
                            val ux = vecX / len
                            val uy = vecY / len
                            val headLen = 5.5.dp.toPx()
                            val px = -uy
                            val py = ux
                            val tip = Offset(endX, endY)
                            val leftWing = Offset(
                                endX - ux * headLen + px * (headLen * 0.65f),
                                endY - uy * headLen + py * (headLen * 0.65f),
                            )
                            val rightWing = Offset(
                                endX - ux * headLen - px * (headLen * 0.65f),
                                endY - uy * headLen - py * (headLen * 0.65f),
                            )
                            val arrowPath = Path().apply {
                                moveTo(leftWing.x, leftWing.y)
                                lineTo(tip.x, tip.y)
                                lineTo(rightWing.x, rightWing.y)
                            }
                            drawPath(
                                path = arrowPath,
                                color = rayColor,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round),
                            )
                        }
                    }

                    val visualDiagRad = ((animatedAngle + 86f) / 2f).coerceAtMost(76f) * (PI.toFloat() / 180f)
                    drawRay(handle.actionFor(GestureDirection.DIAGONAL_UP, selectedLength), -sin(visualDiagRad), cos(visualDiagRad))
                    drawRay(handle.actionFor(GestureDirection.STRAIGHT, selectedLength), 0f, 1f)
                    drawRay(handle.actionFor(GestureDirection.DIAGONAL_DOWN, selectedLength), sin(visualDiagRad), cos(visualDiagRad))
                }
            }

            val otherSide = if (selectedSide == EdgeSide.LEFT) EdgeSide.RIGHT else EdgeSide.LEFT
            drawEdgeHandle(config.handleFor(otherSide), otherSide)
            drawEdgeHandle(config.handleFor(selectedSide), selectedSide)
        }
    }
}
