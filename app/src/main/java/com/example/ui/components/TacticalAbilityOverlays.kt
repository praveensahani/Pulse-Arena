package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.HealthBoxPopup
import com.example.model.MatchUiState
import com.example.model.NormalizedBox
import com.example.sensors.CompassHeadingTracker
import com.example.ui.theme.IceWhite
import com.example.ui.theme.IonAmber
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.VoidObsidian
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Translucent hexagonal energy Shield Wall shown on the defender's screen.
 * Tracks live compass difference from the saved wall direction so the barrier
 * stays anchored visually to the protected ±60° compass arc.
 */
@Composable
fun ShieldWallDefenderOverlay(
    currentHeadingDeg: Float,
    savedShieldHeadingDeg: Float,
    remainingSec: Float,
    modifier: Modifier = Modifier
) {
    val deltaDeg = CompassHeadingTracker.signedAngleDeltaDeg(currentHeadingDeg, savedShieldHeadingDeg)
    val isFacingShield = kotlin.math.abs(deltaDeg) <= CompassHeadingTracker.SHIELD_HALF_ARC_DEG

    val shimmer by rememberInfiniteTransition(label = "shield_wall_shimmer").animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shield_shimmer_alpha"
    )

    val shiftFraction = (deltaDeg / 90f).coerceIn(-0.85f, 0.85f)
    val wallColor = if (isFacingShield) NeonCyan else IonAmber

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val centerX = w * (0.5f + shiftFraction * 0.68f)
            val wallW = w * (if (isFacingShield) 0.78f else 0.42f)
            val wallTop = h * 0.14f
            val wallBottom = h * 0.84f
            val left = centerX - wallW / 2f
            val right = centerX + wallW / 2f
            val corner = 34.dp.toPx()

            val panelPath = Path().apply {
                moveTo(left + corner, wallTop)
                lineTo(right - corner, wallTop)
                lineTo(right, wallTop + corner)
                lineTo(right, wallBottom - corner)
                lineTo(right - corner, wallBottom)
                lineTo(left + corner, wallBottom)
                lineTo(left, wallBottom - corner)
                lineTo(left, wallTop + corner)
                close()
            }

            // Soft glowing shield field
            drawPath(
                path = panelPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        wallColor.copy(alpha = 0.08f * shimmer),
                        wallColor.copy(alpha = 0.22f * shimmer),
                        wallColor.copy(alpha = 0.10f * shimmer)
                    ),
                    startY = wallTop,
                    endY = wallBottom
                )
            )

            // Subtle hexagonal energy grid lines inside the barrier
            val hexR = 32.dp.toPx()
            val stepX = hexR * 1.75f
            val stepY = hexR * 1.5f
            var row = 0
            var y = wallTop + hexR
            while (y < wallBottom - hexR * 0.5f) {
                val xOffset = if (row % 2 == 0) 0f else stepX * 0.5f
                var x = left + hexR + xOffset
                while (x < right - hexR * 0.5f) {
                    val hex = Path().apply {
                        for (i in 0 until 6) {
                            val a = Math.toRadians((60 * i - 30).toDouble())
                            val px = x + (hexR * 0.72f * cos(a)).toFloat()
                            val py = y + (hexR * 0.72f * sin(a)).toFloat()
                            if (i == 0) moveTo(px, py) else lineTo(px, py)
                        }
                        close()
                    }
                    drawPath(
                        path = hex,
                        color = wallColor.copy(alpha = 0.18f * shimmer),
                        style = Stroke(width = 1.dp.toPx())
                    )
                    x += stepX
                }
                y += stepY
                row++
            }

            // Crisp luminous border frame
            drawPath(
                path = panelPath,
                color = wallColor.copy(alpha = 0.85f * shimmer),
                style = Stroke(width = 2.6.dp.toPx())
            )
            // Inner highlight rim
            drawLine(
                color = IceWhite.copy(alpha = 0.5f * shimmer),
                start = Offset(left + corner * 1.2f, wallTop + 5.dp.toPx()),
                end = Offset(right - corner * 1.2f, wallTop + 5.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Top-center compact shield status badge showing timer & saved compass heading
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 56.dp)
                .clip(CutCornerShape(6.dp))
                .background(VoidObsidian.copy(alpha = 0.78f))
                .border(1.2.dp, wallColor.copy(alpha = 0.85f), CutCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .testTag("shield_active_banner"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = wallColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = String.format(Locale.US, "SHIELD %.1fs • %d°", remainingSec.coerceAtLeast(0f), savedShieldHeadingDeg.roundToInt()),
                style = MaterialTheme.typography.labelSmall,
                color = IceWhite,
                fontWeight = FontWeight.Bold
            )
            if (!isFacingShield) {
                Text(
                    text = if (deltaDeg > 0f) "→" else "←",
                    style = MaterialTheme.typography.labelMedium,
                    color = IonAmber,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Translucent hexagonal Shield Wall rendered directly over a shielded defender
 * on the attacker's camera screen.
 */
@Composable
fun ShieldWallAttackerBarrier(
    headBox: NormalizedBox?,
    bodyBox: NormalizedBox?,
    legBox: NormalizedBox?,
    isAngleBlocked: Boolean,
    remainingSec: Float,
    modifier: Modifier = Modifier
) {
    val boxes = listOfNotNull(headBox, bodyBox, legBox)
    if (boxes.isEmpty()) return

    val leftN = (boxes.minOf { it.left } - 0.03f).coerceIn(0f, 1f)
    val rightN = (boxes.maxOf { it.right } + 0.03f).coerceIn(0f, 1f)
    val topN = (boxes.minOf { it.top } - 0.02f).coerceIn(0f, 1f)
    val bottomN = (boxes.maxOf { it.bottom } + 0.02f).coerceIn(0f, 1f)

    val barrierColor = if (isAngleBlocked) NeonCyan else IonAmber

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val l = leftN * size.width
            val r = rightN * size.width
            val t = topN * size.height
            val b = bottomN * size.height
            val w = (r - l).coerceAtLeast(12f)
            val h = (b - t).coerceAtLeast(24f)
            val cut = (minOf(w, h) * 0.16f).coerceAtMost(24.dp.toPx())

            val path = Path().apply {
                moveTo(l + cut, t)
                lineTo(r - cut, t)
                lineTo(r, t + cut)
                lineTo(r, b - cut)
                lineTo(r - cut, b)
                lineTo(l + cut, b)
                lineTo(l, b - cut)
                lineTo(l, t + cut)
                close()
            }

            drawPath(
                path = path,
                color = barrierColor.copy(alpha = if (isAngleBlocked) 0.34f else 0.14f)
            )
            // Diagonal energy scanlines
            val step = 18.dp.toPx()
            var y = t + step
            while (y < b) {
                drawLine(
                    color = barrierColor.copy(alpha = 0.28f),
                    start = Offset(l + 4f, y),
                    end = Offset(r - 4f, y - 6f),
                    strokeWidth = 1.2.dp.toPx()
                )
                y += step
            }
            drawPath(
                path = path,
                color = barrierColor.copy(alpha = 0.95f),
                style = Stroke(width = 3.dp.toPx())
            )
        }

        // Badge indicating shield timer & whether the attacker's current side is blocked or open
        val xDp = (maxWidth * ((leftN + rightN) / 2f) - 56.dp).coerceIn(8.dp, maxWidth - 120.dp)
        val yDp = (maxHeight * bottomN + 4.dp).coerceIn(48.dp, maxHeight - 84.dp)
        Row(
            modifier = Modifier
                .padding(start = xDp, top = yDp)
                .clip(CutCornerShape(5.dp))
                .background(VoidObsidian.copy(alpha = 0.85f))
                .border(1.dp, barrierColor, CutCornerShape(5.dp))
                .padding(horizontal = 7.dp, vertical = 3.dp)
                .testTag("attacker_enemy_shield_badge"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = barrierColor,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = if (isAngleBlocked) {
                    stringResource(R.string.shield_active_secs, remainingSec.coerceAtLeast(0f))
                } else {
                    stringResource(R.string.shield_flank_open)
                },
                style = MaterialTheme.typography.labelSmall,
                color = barrierColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

/**
 * Right-side tactical Shield Wall button: shows remaining uses (3..0) or active countdown ring.
 */
@Composable
fun ShieldWallButton(
    usesLeft: Int,
    isActive: Boolean,
    remainingSec: Float,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "shield_btn_scale"
    )
    val accentColor = when {
        isActive -> NeonCyan
        usesLeft > 0 && enabled -> NeonCyan
        else -> MutedSteel
    }
    val progress = if (isActive) {
        (remainingSec / (MatchUiState.SHIELD_DURATION_MS / 1000f)).coerceIn(0f, 1f)
    } else {
        0f
    }

    Box(
        modifier = Modifier
            .scale(scale)
            .size(58.dp)
            .testTag(testTag)
            .clip(CircleShape)
            .background(if (isActive) NeonCyan.copy(alpha = 0.30f) else VoidObsidian.copy(alpha = 0.74f))
            .clickable(
                enabled = enabled && !isActive && usesLeft > 0,
                interactionSource = interaction,
                indication = ripple(color = NeonCyan),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = accentColor.copy(alpha = if (isActive) 0.4f else 0.62f),
                style = Stroke(width = if (isActive) 2.dp.toPx() else 1.4.dp.toPx())
            )
            if (isActive) {
                drawArc(
                    color = NeonCyan,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = stringResource(R.string.shield_button),
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (isActive) {
                    String.format(Locale.US, "%.0fs", remainingSec.coerceAtLeast(0f))
                } else {
                    "x$usesLeft"
                },
                style = MaterialTheme.typography.labelSmall,
                color = accentColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

/**
 * Timed Health Box popup placed at a random safe screen spot for 8 seconds.
 * Tapping recovers +25 HP (max 100).
 */
@Composable
fun FloatingHealthBoxPopupOverlay(
    popup: HealthBoxPopup,
    remainingSec: Float,
    onTap: () -> Unit
) {
    val pulse by rememberInfiniteTransition(label = "popup_hb_pulse").animateFloat(
        initialValue = 0.94f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "popup_hb_scale"
    )
    val ratio = (remainingSec / (MatchUiState.HEALTH_BOX_VISIBLE_MS / 1000f)).coerceIn(0f, 1f)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val xPx = (wPx * popup.screenX).coerceIn(72f, wPx - 140f)
        val yPx = (hPx * popup.screenY).coerceIn(84f, hPx - 120f)

        Box(
            modifier = Modifier
                .offset { IntOffset((xPx - 42f).roundToInt(), (yPx - 42f).roundToInt()) }
                .scale(pulse)
                .size(84.dp)
                .clip(CircleShape)
                .background(VoidObsidian.copy(alpha = 0.86f))
                .clickable(onClick = onTap)
                .testTag("match_health_box"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = SignalEmerald.copy(alpha = 0.30f),
                    style = Stroke(width = 3.dp.toPx())
                )
                drawArc(
                    color = SignalEmerald,
                    startAngle = -90f,
                    sweepAngle = 360f * ratio,
                    useCenter = false,
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Default.MedicalServices,
                    contentDescription = stringResource(R.string.health_box_tap),
                    tint = SignalEmerald,
                    modifier = Modifier.size(26.dp)
                )
                Text(
                    text = "+25 HP",
                    style = MaterialTheme.typography.labelSmall,
                    color = IceWhite,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = String.format(Locale.US, "%.0fs", remainingSec.coerceAtLeast(0f)),
                    style = MaterialTheme.typography.labelSmall,
                    color = SignalEmerald,
                    maxLines = 1
                )
            }
        }
    }
}
