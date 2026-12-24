package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Dangerous
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.solo.HealthBoxOverlayItem
import com.example.solo.OffscreenDroneArrow
import com.example.ui.components.AngledHudPanel
import com.example.ui.components.NeonActionButton
import com.example.ui.theme.AlertRed
import com.example.ui.theme.HullSlate
import com.example.ui.theme.IceWhite
import com.example.ui.theme.IonAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.VoidObsidian
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Edge-clamped directional arrows pointing toward drones outside the camera viewport.
 */
@Composable
fun OffscreenDroneArrowsOverlay(arrows: List<OffscreenDroneArrow>) {
    if (arrows.isEmpty()) return

    val pulse by rememberInfiniteTransition(label = "offscreen_arrow_pulse").animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "arrow_alpha"
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        if (wPx <= 0f || hPx <= 0f) return@BoxWithConstraints

        val rx = (wPx * 0.36f).coerceAtLeast(80f)
        val ry = (hPx * 0.34f).coerceAtLeast(60f)
        val cx = wPx * 0.46f // slight left bias so arrows clear right-side combat buttons
        val cy = hPx * 0.50f

        arrows.forEach { arrow ->
            val dx = cos(arrow.angleRad)
            val dy = sin(arrow.angleRad)
            val xPx = (cx + dx * rx).coerceIn(56f, wPx - 130f)
            val yPx = (cy + dy * ry).coerceIn(72f, hPx - 96f)
            val arrowColor = if (arrow.isAggressive) AlertRed else NeonCyan
            val alpha = if (arrow.isAggressive) pulse else 0.92f
            val deg = Math.toDegrees(arrow.angleRad.toDouble()).toFloat()

            Column(
                modifier = Modifier
                    .offset { IntOffset((xPx - 36f).roundToInt(), (yPx - 36f).roundToInt()) }
                    .testTag("solo_offscreen_arrow_${arrow.id}"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Canvas(modifier = Modifier.size(34.dp)) {
                    rotate(degrees = deg) {
                        val path = Path().apply {
                            moveTo(size.width * 0.94f, size.height * 0.5f)
                            lineTo(size.width * 0.16f, size.height * 0.12f)
                            lineTo(size.width * 0.36f, size.height * 0.5f)
                            lineTo(size.width * 0.16f, size.height * 0.88f)
                            close()
                        }
                        drawPath(path = path, color = arrowColor.copy(alpha = alpha))
                        drawPath(
                            path = path,
                            color = IceWhite.copy(alpha = alpha * 0.9f),
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                    }
                }
                Text(
                    text = String.format(Locale.US, "%.1fm", arrow.distanceM),
                    style = MaterialTheme.typography.labelSmall,
                    color = arrowColor,
                    modifier = Modifier
                        .clip(CutCornerShape(4.dp))
                        .background(VoidObsidian.copy(alpha = 0.72f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
    }
}

/**
 * Interactive floating overlays anchored over visible 3D health boxes.
 * When within pickup range, players tap the badge to recover +25 HP.
 */
@Composable
fun HealthBoxOverlays(
    boxes: List<HealthBoxOverlayItem>,
    onPickup: (Int) -> Unit
) {
    if (boxes.isEmpty()) return

    val pulse by rememberInfiniteTransition(label = "med_box_pulse").animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(620, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "med_scale"
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        boxes.forEach { box ->
            val xDp = (maxWidth * box.screenX - 58.dp).coerceIn(8.dp, maxWidth - 124.dp)
            val yDp = (maxHeight * box.screenY - 24.dp).coerceIn(56.dp, maxHeight - 92.dp)
            val distText = String.format(Locale.US, "%.1fm", box.distanceM)

            if (box.canPickup) {
                Box(
                    modifier = Modifier
                        .padding(start = xDp, top = yDp)
                        .minimumInteractiveComponentSize()
                        .scale(pulse)
                        .clip(CutCornerShape(8.dp))
                        .background(SignalEmerald.copy(alpha = 0.92f))
                        .border(1.5.dp, IceWhite, CutCornerShape(8.dp))
                        .clickable { onPickup(box.id) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("solo_health_box_pickup"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.solo_pickup_hp),
                            tint = VoidObsidian,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.solo_pickup_hp),
                            style = MaterialTheme.typography.labelMedium,
                            color = VoidObsidian,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .padding(start = xDp, top = yDp)
                        .clip(CutCornerShape(6.dp))
                        .background(VoidObsidian.copy(alpha = 0.72f))
                        .border(1.dp, SignalEmerald.copy(alpha = 0.75f), CutCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MedicalServices,
                        contentDescription = null,
                        tint = SignalEmerald,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = distText,
                        style = MaterialTheme.typography.labelSmall,
                        color = SignalEmerald,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun SoloHealthHudBar(
    hp: Int,
    maxHp: Int,
    modifier: Modifier = Modifier
) {
    val hpRatio = (hp.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
    val hpColor = when {
        hp <= 30 -> AlertRed
        hp <= 60 -> IonAmber
        else -> SignalEmerald
    }
    AngledHudPanel(
        borderColor = hpColor.copy(alpha = 0.78f),
        backgroundColor = VoidObsidian.copy(alpha = 0.80f),
        cornerCut = 10.dp,
        modifier = modifier.widthIn(min = 170.dp, max = 220.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.match_hp_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = hpColor
                )
                Text(
                    text = "$hp / $maxHp",
                    style = MaterialTheme.typography.labelLarge,
                    color = IceWhite,
                    modifier = Modifier.testTag("solo_hp_text")
                )
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            ) {
                drawRoundRect(
                    color = Color(0xFF1A2842),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
                drawRoundRect(
                    color = hpColor,
                    size = Size(size.width * hpRatio, size.height),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }
        }
    }
}

@Composable
fun SoloLoseOverlay(
    onPlayAgain: () -> Unit,
    onExitHome: () -> Unit
) {
    val pulse by rememberInfiniteTransition(label = "solo_lose_pulse").animateFloat(
        initialValue = 0.94f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lose_scale"
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidObsidian.copy(alpha = 0.85f)),
        contentAlignment = Alignment.Center
    ) {
        AngledHudPanel(
            borderColor = AlertRed.copy(alpha = 0.92f),
            backgroundColor = HullSlate.copy(alpha = 0.96f),
            cornerCut = 18.dp,
            modifier = Modifier.widthIn(min = 360.dp, max = 480.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Dangerous,
                    contentDescription = null,
                    tint = AlertRed,
                    modifier = Modifier
                        .size(48.dp)
                        .scale(pulse)
                )
                Text(
                    text = stringResource(R.string.match_you_lose),
                    style = MaterialTheme.typography.displayMedium,
                    color = AlertRed,
                    modifier = Modifier.testTag("solo_lose_title")
                )
                Text(
                    text = stringResource(R.string.solo_lose_sub),
                    style = MaterialTheme.typography.labelLarge,
                    color = IceWhite
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NeonActionButton(
                        text = stringResource(R.string.solo_play_again),
                        icon = Icons.Default.Replay,
                        accentColor = NeonCyan,
                        outlined = true,
                        onClick = onPlayAgain,
                        testTag = "solo_lose_retry_btn"
                    )
                    NeonActionButton(
                        text = stringResource(R.string.match_exit_home),
                        icon = Icons.Default.Home,
                        accentColor = AlertRed,
                        contentColor = VoidObsidian,
                        onClick = onExitHome,
                        testTag = "solo_lose_home_btn"
                    )
                }
            }
        }
    }
}
