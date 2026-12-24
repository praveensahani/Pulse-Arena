package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DeepSpace
import com.example.ui.theme.GridLineColor
import com.example.ui.theme.HullSlate
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.PanelElevated
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.VoidObsidian
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-screen animated sci-fi backdrop with ambient nebula glow, subtle scrolling
 * perspective grid, and a slow horizontal holographic scanline.
 */
@Composable
fun SciFiBackdrop(
    accentColor: Color = NeonCyan,
    secondaryAccent: Color = PlasmaMagenta,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "backdrop_motion")
    val gridShift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "grid_shift"
    )
    val scanY by infiniteTransition.animateFloat(
        initialValue = -0.1f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scanline"
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_pulse"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoidObsidian)
            .drawWithCache {
                val baseBrush = Brush.linearGradient(
                    colors = listOf(VoidObsidian, DeepSpace, VoidObsidian),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                )
                val primaryGlowCenter = Offset(size.width * 0.48f, size.height * 0.44f)
                val primaryGlowRadius = size.maxDimension * 0.46f
                val primaryGlowBrush = Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = 0.14f), Color.Transparent),
                    center = primaryGlowCenter,
                    radius = primaryGlowRadius
                )
                val secondaryGlowCenter = Offset(size.width * 0.92f, size.height * 0.85f)
                val secondaryGlowRadius = size.maxDimension * 0.34f
                val secondaryGlowBrush = Brush.radialGradient(
                    colors = listOf(secondaryAccent.copy(alpha = 0.08f), Color.Transparent),
                    center = secondaryGlowCenter,
                    radius = secondaryGlowRadius
                )
                val step = 52.dp.toPx()
                val horizonY = size.height * 0.80f
                val horizonBrush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        accentColor.copy(alpha = 0.04f),
                        Color.Transparent
                    ),
                    startY = horizonY - 24.dp.toPx(),
                    endY = horizonY + 48.dp.toPx()
                )
                val horizonTopLeft = Offset(0f, horizonY - 24.dp.toPx())
                val horizonSize = Size(size.width, 72.dp.toPx())
                val scanHalf = 18.dp.toPx()
                val scanSize = Size(size.width, 36.dp.toPx())

                onDrawBehind {
                    drawRect(brush = baseBrush)
                    drawCircle(
                        brush = primaryGlowBrush,
                        radius = primaryGlowRadius,
                        center = primaryGlowCenter,
                        alpha = glowPulse
                    )
                    drawCircle(
                        brush = secondaryGlowBrush,
                        radius = secondaryGlowRadius,
                        center = secondaryGlowCenter,
                        alpha = glowPulse
                    )

                    val offsetY = gridShift * step
                    var x = 0f
                    while (x <= size.width) {
                        drawLine(
                            color = GridLineColor.copy(alpha = 0.35f),
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = 1f
                        )
                        x += step
                    }
                    var y = -step + offsetY
                    while (y <= size.height + step) {
                        drawLine(
                            color = GridLineColor.copy(alpha = 0.28f),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1f
                        )
                        y += step
                    }

                    drawRect(
                        brush = horizonBrush,
                        topLeft = horizonTopLeft,
                        size = horizonSize
                    )

                    val lineCenter = size.height * scanY
                    drawRect(
                        color = accentColor.copy(alpha = 0.04f),
                        topLeft = Offset(0f, lineCenter - scanHalf),
                        size = scanSize
                    )
                }
            },
        content = content
    )
}

/**
 * Chamfered neon sci-fi container with crisp corner bracket accents.
 */
@Composable
fun AngledHudPanel(
    modifier: Modifier = Modifier,
    borderColor: Color = NeonCyan.copy(alpha = 0.42f),
    backgroundColor: Color = HullSlate.copy(alpha = 0.84f),
    cornerCut: Dp = 12.dp,
    showCornerBrackets: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = remember(cornerCut) {
        CutCornerShape(topStart = cornerCut, bottomEnd = cornerCut, topEnd = 4.dp, bottomStart = 4.dp)
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .border(width = 1.dp, color = borderColor, shape = shape)
            .drawBehind {
                if (showCornerBrackets) {
                    val bracketLen = 10.dp.toPx()
                    val stroke = 2.dp.toPx()
                    val tickColor = borderColor.copy(alpha = minOf(1f, borderColor.alpha + 0.45f))
                    // Top-right tick
                    drawLine(
                        color = tickColor,
                        start = Offset(size.width - bracketLen, 1f),
                        end = Offset(size.width - 1f, 1f),
                        strokeWidth = stroke
                    )
                    drawLine(
                        color = tickColor,
                        start = Offset(size.width - 1f, 1f),
                        end = Offset(size.width - 1f, bracketLen),
                        strokeWidth = stroke
                    )
                    // Bottom-left tick
                    drawLine(
                        color = tickColor,
                        start = Offset(1f, size.height - bracketLen),
                        end = Offset(1f, size.height - 1f),
                        strokeWidth = stroke
                    )
                    drawLine(
                        color = tickColor,
                        start = Offset(1f, size.height - 1f),
                        end = Offset(bracketLen, size.height - 1f),
                        strokeWidth = stroke
                    )
                }
            },
        content = content
    )
}

/**
 * Primary chamfered neon button with spring press scale, glow aura, and ripple feedback.
 */
@Composable
fun NeonActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = NeonCyan,
    contentColor: Color = VoidObsidian,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    outlined: Boolean = false,
    testTag: String = ""
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
        label = "btn_scale"
    )
    val shape = remember { CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp, topEnd = 3.dp, bottomStart = 3.dp) }

    val infiniteTransition = rememberInfiniteTransition(label = "btn_glow")
    val shimmerX by infiniteTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "btn_shimmer"
    )

    val effectiveAccent = if (enabled) accentColor else MutedSteel
    val effectiveContent = when {
        !enabled -> MutedSteel
        outlined -> accentColor
        else -> contentColor
    }

    Box(
        modifier = modifier
            .scale(scale)
            .heightIn(min = 48.dp)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
            .clip(shape)
            .background(
                if (outlined) {
                    if (enabled) effectiveAccent.copy(alpha = 0.12f) else PanelElevated.copy(alpha = 0.35f)
                } else {
                    if (enabled) effectiveAccent else PanelElevated.copy(alpha = 0.55f)
                }
            )
            .border(
                width = if (outlined) 1.5.dp else 1.dp,
                color = if (enabled) effectiveAccent.copy(alpha = if (outlined) 0.85f else 1f) else MutedSteel.copy(alpha = 0.4f),
                shape = shape
            )
            .drawBehind {
                if (enabled && !outlined) {
                    val startX = size.width * (shimmerX - 0.18f)
                    val endX = size.width * (shimmerX + 0.18f)
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.28f),
                                Color.Transparent
                            ),
                            start = Offset(startX, 0f),
                            end = Offset(endX, size.height)
                        )
                    )
                }
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ripple(color = if (outlined) effectiveAccent else Color.White),
                onClick = onClick
            )
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = effectiveContent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = effectiveContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Animated pulsing status chip (STANDBY / HOSTING / SCANNING / LINKED).
 */
@Composable
fun StatusPulseBadge(
    label: String,
    color: Color,
    isPulsing: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "badge_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_alpha"
    )
    val shape = remember { CutCornerShape(6.dp) }

    Row(
        modifier = modifier
            .clip(shape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.55f), shape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .alpha(if (isPulsing) pulse else 1f)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Segmented sci-fi LED stat bar with smooth animated fill.
 */
@Composable
fun WeaponStatBar(
    label: String,
    value: Float,
    accentColor: Color,
    modifier: Modifier = Modifier,
    segments: Int = 10
) {
    val animatedValue by animateFloatAsState(
        targetValue = value.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 260f),
        label = "stat_fill_$label"
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MutedSteel,
            modifier = Modifier.width(34.dp),
            maxLines = 1
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
        ) {
            val gap = 3.dp.toPx()
            val segWidth = (size.width - gap * (segments - 1)) / segments
            val filledFloat = animatedValue * segments
            for (i in 0 until segments) {
                val x = i * (segWidth + gap)
                val fillAmount = (filledFloat - i).coerceIn(0f, 1f)
                // Inactive track
                drawRoundRect(
                    color = Color(0xFF1A2842),
                    topLeft = Offset(x, 0f),
                    size = Size(segWidth, size.height),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                )
                if (fillAmount > 0f) {
                    drawRoundRect(
                        color = accentColor.copy(alpha = 0.45f + 0.55f * fillAmount),
                        topLeft = Offset(x, 0f),
                        size = Size(segWidth * fillAmount, size.height),
                        cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "${(animatedValue * 100).toInt()}",
            style = MaterialTheme.typography.labelSmall,
            color = IceWhite,
            modifier = Modifier.width(26.dp),
            maxLines = 1
        )
    }
}

/**
 * Live animated concentric radar sweep used in the P2P_STAR Lobby panel.
 */
@Composable
fun AnimatedRadarPulse(
    accentColor: Color,
    isActive: Boolean,
    peerCount: Int,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "radar")
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_sweep"
    )
    val ping by infiniteTransition.animateFloat(
        initialValue = 0.15f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_ping"
    )

    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)

        // Concentric grid rings
        for (fraction in listOf(0.32f, 0.64f, 0.96f)) {
            drawCircle(
                color = accentColor.copy(alpha = if (isActive) 0.25f else 0.12f),
                radius = radius * fraction,
                center = center,
                style = Stroke(width = 1.2.dp.toPx())
            )
        }

        // Crosshair axes
        drawLine(
            color = accentColor.copy(alpha = 0.14f),
            start = Offset(center.x - radius, center.y),
            end = Offset(center.x + radius, center.y),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = accentColor.copy(alpha = 0.14f),
            start = Offset(center.x, center.y - radius),
            end = Offset(center.x, center.y + radius),
            strokeWidth = 1.dp.toPx()
        )

        if (isActive) {
            // Expanding ping ring
            drawCircle(
                color = accentColor.copy(alpha = (1f - ping) * 0.55f),
                radius = radius * ping,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )

            // Rotating radar sweep arc
            rotate(degrees = sweepAngle, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0f to Color.Transparent,
                        0.72f to Color.Transparent,
                        1.0f to accentColor.copy(alpha = 0.42f),
                        center = center
                    ),
                    startAngle = 270f,
                    sweepAngle = 90f,
                    useCenter = true,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f)
                )
                drawLine(
                    color = accentColor.copy(alpha = 0.9f),
                    start = center,
                    end = Offset(center.x + radius, center.y),
                    strokeWidth = 1.8.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        // Blips representing nearby/linked pilots
        val blipCount = peerCount.coerceAtMost(6)
        for (i in 0 until blipCount) {
            val angleRad = Math.toRadians((i * 62 + 35).toDouble())
            val dist = radius * (0.44f + (i % 2) * 0.28f)
            val bx = center.x + (cos(angleRad) * dist).toFloat()
            val by = center.y + (sin(angleRad) * dist).toFloat()
            drawCircle(
                color = accentColor.copy(alpha = 0.35f),
                radius = 7.dp.toPx(),
                center = Offset(bx, by)
            )
            drawCircle(
                color = accentColor,
                radius = 3.2.dp.toPx(),
                center = Offset(bx, by)
            )
        }

        // Center beacon core
        drawCircle(
            color = accentColor.copy(alpha = if (isActive) 0.28f else 0.14f),
            radius = 10.dp.toPx(),
            center = center
        )
        drawCircle(
            color = if (isActive) IceWhite else accentColor.copy(alpha = 0.6f),
            radius = 4.dp.toPx(),
            center = center
        )
    }
}
