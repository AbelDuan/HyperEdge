package com.ziadzero.hyperedge.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziadzero.hyperedge.R
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.ui.theme.LocalHyperColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun SettingsHeaderBar(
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
internal fun InactiveModuleBanner() {
    StatusWarningBanner(
        title = stringResource(R.string.status_inactive),
        description = stringResource(R.string.status_inactive_desc),
    )
}

@Composable
internal fun GesturesDisabledBanner() {
    StatusWarningBanner(
        title = stringResource(R.string.gestures_disabled_title),
        description = stringResource(R.string.gestures_disabled_desc),
    )
}

@Composable
private fun StatusWarningBanner(
    title: String,
    description: String,
) {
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
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = hyper.warning,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
internal fun MasterControlCard(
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

internal enum class PreviewOverlayMode {
    NONE,
    HANDLE_DIMENSIONS,
    SHORT_SWIPE_DISTANCE,
    LONG_SWIPE_DISTANCE,
    DIAGONAL_ANGLE,
}

@Composable
internal fun EdgePreviewOverlay(
    config: EdgeConfig,
    highlightedSide: EdgeSide,
    mode: PreviewOverlayMode,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val longAccent = Color(0xFF7B61FF)
    val visible = mode != PreviewOverlayMode.NONE
    var lastActiveMode by remember { mutableStateOf(PreviewOverlayMode.HANDLE_DIMENSIONS) }
    if (visible) {
        lastActiveMode = mode
    }
    val activeMode = if (visible) mode else lastActiveMode

    val dragBoost by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(180),
        label = "edgeDragBoost",
    )
    val guideTransition = rememberInfiniteTransition(label = "edgeSwipeGuide")
    val swipePhase by guideTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "swipePhase",
    )

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Canvas(modifier = modifier) {
            if (!config.masterEnabled || dragBoost <= 0.01f) return@Canvas
            val screenH = size.height.toInt()
            if (screenH <= 0) return@Canvas

            val handle = config.handleFor(highlightedSide)
            if (!handle.enabled) return@Canvas

            val isLeft = highlightedSide == EdgeSide.LEFT
            val dirSign = if (isLeft) 1f else -1f
            val edgeX = if (isLeft) 0f else size.width
            val (top, bottom) = handle.computeVerticalBoundsPx(screenH)
            val bandH = (bottom - top).coerceAtLeast(6f)
            val midY = (top + bottom) / 2f

            val touchW = handle.widthDp.dp.toPx()
            val maxReach = (size.width - 16.dp.toPx()).coerceAtLeast(touchW)
            val shortPx = (size.width * (config.triggerDistancePercent / 100f)).coerceIn(touchW, maxReach)
            val effectiveLongPct = maxOf(config.longSwipeDistancePercent, config.triggerDistancePercent + 6f)
            val longPx = (size.width * (effectiveLongPct / 100f)).coerceIn(shortPx, maxReach)

            fun drawAnimatedArrowGuide(
                totalPx: Float,
                shortThresholdPx: Float,
                isLongMode: Boolean,
            ) {
                val headProgress = swipePhase.coerceIn(0f, 1f)
                val tailProgress = ((headProgress - 0.35f) / 0.65f).coerceIn(0f, 1f)
                val fadeAlpha = when {
                    headProgress > 0.85f -> ((1f - headProgress) / 0.15f).coerceIn(0f, 1f)
                    headProgress < 0.12f -> (headProgress / 0.12f).coerceIn(0f, 1f)
                    else -> 1f
                } * dragBoost

                val curDist = totalPx * headProgress
                val tailDist = totalPx * (tailProgress * 0.4f)
                val crossedLong = isLongMode && curDist >= shortThresholdPx
                val guideColor = (if (crossedLong) longAccent else accent).copy(alpha = 0.92f * fadeAlpha)

                val startPt = Offset(edgeX + dirSign * tailDist, midY)
                val tipPt = Offset(edgeX + dirSign * curDist, midY)
                drawLine(
                    color = guideColor,
                    start = startPt,
                    end = tipPt,
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )

                fun drawChevronAt(tipX: Float, alphaMult: Float) {
                    val r = 7.dp.toPx()
                    val chevPath = Path().apply {
                        moveTo(tipX - dirSign * r, midY - r * 0.85f)
                        lineTo(tipX, midY)
                        lineTo(tipX - dirSign * r, midY + r * 0.85f)
                    }
                    drawPath(
                        path = chevPath,
                        color = guideColor.copy(alpha = guideColor.alpha * alphaMult),
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }

                if (curDist > 6.dp.toPx()) {
                    drawChevronAt(tipPt.x, 1f)
                    if (crossedLong) {
                        drawChevronAt(tipPt.x - dirSign * 7.dp.toPx(), 0.72f)
                    }
                }
            }

            when (activeMode) {
                PreviewOverlayMode.NONE, PreviewOverlayMode.HANDLE_DIMENSIONS -> Unit

                PreviewOverlayMode.SHORT_SWIPE_DISTANCE -> {
                    val bandLeft = if (isLeft) 0f else size.width - shortPx
                    drawRect(
                        color = accent.copy(alpha = 0.14f * dragBoost),
                        topLeft = Offset(bandLeft, top),
                        size = Size(shortPx, bandH),
                    )
                    val lineX = edgeX + dirSign * shortPx
                    drawLine(
                        color = accent.copy(alpha = 0.90f * dragBoost),
                        start = Offset(lineX, top),
                        end = Offset(lineX, bottom),
                        strokeWidth = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    if (config.longSwipeEnabled) {
                        val longLineX = edgeX + dirSign * longPx
                        drawLine(
                            color = longAccent.copy(alpha = 0.45f * dragBoost),
                            start = Offset(longLineX, top),
                            end = Offset(longLineX, bottom),
                            strokeWidth = 1.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                        )
                    }
                    drawAnimatedArrowGuide(totalPx = shortPx, shortThresholdPx = shortPx, isLongMode = false)
                }

                PreviewOverlayMode.LONG_SWIPE_DISTANCE -> {
                    val bandLeft = if (isLeft) 0f else size.width - longPx
                    drawRect(
                        color = longAccent.copy(alpha = 0.14f * dragBoost),
                        topLeft = Offset(bandLeft, top),
                        size = Size(longPx, bandH),
                    )
                    val shortLineX = edgeX + dirSign * shortPx
                    drawLine(
                        color = accent.copy(alpha = 0.55f * dragBoost),
                        start = Offset(shortLineX, top),
                        end = Offset(shortLineX, bottom),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                    )
                    val longLineX = edgeX + dirSign * longPx
                    drawLine(
                        color = longAccent.copy(alpha = 0.92f * dragBoost),
                        start = Offset(longLineX, top),
                        end = Offset(longLineX, bottom),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawAnimatedArrowGuide(totalPx = longPx, shortThresholdPx = shortPx, isLongMode = true)
                }

                PreviewOverlayMode.DIAGONAL_ANGLE -> {
                    val angleDeg = config.diagonalAngleDeg
                    val radius = maxOf(shortPx, 130.dp.toPx()).coerceAtMost(size.width - 20.dp.toPx())
                    val startAngle = if (isLeft) -angleDeg else 180f - angleDeg
                    drawArc(
                        color = accent.copy(alpha = 0.16f * dragBoost),
                        startAngle = startAngle,
                        sweepAngle = angleDeg * 2f,
                        useCenter = true,
                        topLeft = Offset(edgeX - radius, midY - radius),
                        size = Size(radius * 2f, radius * 2f),
                    )
                    val boundRad = angleDeg * (PI.toFloat() / 180f)
                    val bx = edgeX + dirSign * radius * cos(boundRad)
                    val byUp = midY - radius * sin(boundRad)
                    val byDown = midY + radius * sin(boundRad)
                    val boundaryDash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                    drawLine(
                        color = accent.copy(alpha = 0.85f * dragBoost),
                        start = Offset(edgeX, midY),
                        end = Offset(bx, byUp),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = boundaryDash,
                    )
                    drawLine(
                        color = accent.copy(alpha = 0.85f * dragBoost),
                        start = Offset(edgeX, midY),
                        end = Offset(bx, byDown),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = boundaryDash,
                    )
                    drawLine(
                        color = accent.copy(alpha = 0.9f * dragBoost),
                        start = Offset(edgeX, midY),
                        end = Offset(edgeX + dirSign * (radius * 0.88f), midY),
                        strokeWidth = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    val diagCenterRad = ((angleDeg + 90f) / 2f).coerceAtMost(78f) * (PI.toFloat() / 180f)
                    val diagLen = radius * 0.88f
                    drawLine(
                        color = longAccent.copy(alpha = 0.85f * dragBoost),
                        start = Offset(edgeX, midY),
                        end = Offset(edgeX + dirSign * diagLen * cos(diagCenterRad), midY - diagLen * sin(diagCenterRad)),
                        strokeWidth = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = longAccent.copy(alpha = 0.85f * dragBoost),
                        start = Offset(edgeX, midY),
                        end = Offset(edgeX + dirSign * diagLen * cos(diagCenterRad), midY + diagLen * sin(diagCenterRad)),
                        strokeWidth = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }

            val fillAlpha = (0.36f * dragBoost).coerceIn(0f, 0.45f)
            val x = if (isLeft) 0f else size.width - touchW
            val barRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
            val rectSize = Size(touchW, bandH)
            drawRoundRect(
                color = accent.copy(alpha = fillAlpha),
                topLeft = Offset(x, top),
                size = rectSize,
                cornerRadius = barRadius,
            )
            drawRoundRect(
                color = accent.copy(alpha = 0.85f * dragBoost),
                topLeft = Offset(x, top),
                size = rectSize,
                cornerRadius = barRadius,
                style = Stroke(width = 1.5.dp.toPx()),
            )
        }
    }
}
