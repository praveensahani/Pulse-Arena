package com.example.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Position of one cropped frame on the 1280 x 720 reference screen. */
private data class FrameBox(val x: Int, val y: Int, val w: Int, val h: Int)

private val FRAME_BOXES: Map<String, FrameBox> = mapOf(
    "idle" to FrameBox(712, 456, 436, 404),
    "ads" to FrameBox(487, 358, 793, 502),
    "fire_0" to FrameBox(725, 428, 383, 432),
    "fire_1" to FrameBox(740, 396, 410, 464),
    "fire_2" to FrameBox(719, 437, 506, 423),
    "fire_3" to FrameBox(718, 440, 463, 420),
    "fire_4" to FrameBox(716, 447, 436, 413),
    "fire_5" to FrameBox(713, 455, 434, 405),
    "reload_00" to FrameBox(718, 467, 430, 393),
    "reload_01" to FrameBox(636, 520, 455, 340),
    "reload_02" to FrameBox(501, 521, 616, 339),
    "reload_03" to FrameBox(395, 485, 884, 375),
    "reload_04" to FrameBox(667, 466, 613, 394),
    "reload_05" to FrameBox(695, 508, 436, 352),
    "reload_06" to FrameBox(725, 569, 396, 291),
    "reload_07" to FrameBox(732, 565, 420, 295),
    "reload_08" to FrameBox(730, 540, 550, 320),
    "reload_09" to FrameBox(713, 458, 567, 402),
    "reload_10" to FrameBox(707, 407, 573, 453),
    "reload_11" to FrameBox(714, 417, 442, 443),
    "reload_12" to FrameBox(721, 431, 385, 429),
    "reload_13" to FrameBox(560, 436, 552, 424),
    "reload_14" to FrameBox(506, 436, 600, 424),
    "reload_15" to FrameBox(607, 433, 496, 427),
    "reload_16" to FrameBox(607, 425, 497, 435),
    "reload_17" to FrameBox(588, 409, 620, 451),
    "reload_18" to FrameBox(613, 361, 633, 499),
    "reload_19" to FrameBox(543, 371, 737, 489),
    "reload_20" to FrameBox(395, 370, 850, 490),
    "reload_21" to FrameBox(460, 390, 602, 470),
    "reload_22" to FrameBox(549, 401, 503, 459),
    "reload_23" to FrameBox(620, 457, 490, 403),
    "reload_24" to FrameBox(655, 487, 510, 373),
    "reload_25" to FrameBox(697, 483, 464, 377),
    "reload_26" to FrameBox(708, 466, 448, 394),
    "reload_27" to FrameBox(712, 456, 436, 404)
)

private const val FIRE_FRAMES = 6
private const val RELOAD_FRAMES = 28

private suspend fun loadGunFrames(context: Context): Map<String, ImageBitmap> =
    withContext(Dispatchers.IO) {
        FRAME_BOXES.keys.mapNotNull { name ->
            runCatching {
                context.assets.open("gun/$name.webp").use { stream ->
                    name to BitmapFactory.decodeStream(stream)!!.asImageBitmap()
                }
            }.getOrNull()
        }.toMap()
    }

/**
 * First-person soldier hands + pistol drawn at the bottom of the screen.
 * Handles idle breathing, fire animation with recoil and muzzle flash, reload
 * animation, and aim-down-sights (scope) using the same gun.
 *
 * @param shotSeq increases by one for every shot fired.
 * @param showScreenImpact draws a fading dot at the crosshair after each shot.
 */
@Composable
fun FirstPersonGun(
    shotSeq: Long,
    isReloading: Boolean,
    reloadProgress: Float,
    isScoped: Boolean,
    modifier: Modifier = Modifier,
    showScreenImpact: Boolean = false,
    impactColor: Color = Color(0xFFFFB020)
) {
    val context = LocalContext.current.applicationContext
    val frames by produceState(initialValue = emptyMap<String, ImageBitmap>(), key1 = context) {
        value = loadGunFrames(context)
    }

    val fireClock = remember { Animatable(1f) }
    val recoil = remember { Animatable(0f) }
    val impact = remember { Animatable(0f) }

    LaunchedEffect(shotSeq) {
        if (shotSeq > 0L) {
            fireClock.snapTo(0f)
            fireClock.animateTo(1f, tween(durationMillis = 220, easing = LinearEasing))
        }
    }
    LaunchedEffect(shotSeq) {
        if (shotSeq > 0L) {
            recoil.snapTo(1f)
            recoil.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 380f))
        }
    }
    LaunchedEffect(shotSeq) {
        if (shotSeq > 0L && showScreenImpact) {
            impact.snapTo(1f)
            impact.animateTo(0f, tween(durationMillis = 1200))
        }
    }

    val aim by animateFloatAsState(
        targetValue = if (isScoped && !isReloading) 1f else 0f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "gun_aim"
    )
    val breath by rememberInfiniteTransition(label = "gun_breath").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart),
        label = "gun_breath_phase"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val aiming = aim >= 0.5f
        val fireT = fireClock.value
        val frameName = when {
            isReloading -> {
                val i = (reloadProgress.coerceIn(0f, 1f) * (RELOAD_FRAMES - 1)).roundToInt()
                "reload_" + i.toString().padStart(2, '0')
            }
            aiming -> "ads"
            fireT < 1f -> "fire_" + (fireT * FIRE_FRAMES).toInt().coerceIn(0, FIRE_FRAMES - 1)
            else -> "idle"
        }
        val image = frames[frameName]
        val box = FRAME_BOXES[frameName]

        val s = size.height / 720f
        val originX = size.width / 2f - 640f * s
        val kick = recoil.value
        val sway = if (aiming) 0.0015f else 0.005f

        // Hip pose sits slightly raised; while moving into aim it slides toward the centre.
        val slideX = if (aiming) (1f - aim) * 0.07f * size.height else -aim * 0.20f * size.height
        val slideY = if (aiming) (1f - aim) * 0.08f * size.height else -0.07f * size.height - aim * 0.10f * size.height
        val dx = slideX + sin(breath) * sway * size.height
        val dy = slideY + sin(breath * 2f) * sway * size.height +
            kick * (if (aiming) 0.018f else 0.04f) * size.height

        val sightX = if (aiming) 41f * s else 0f
        val sightY = if (aiming) -4f * s else 0f

        if (image != null && box != null) {
            withTransform({
                translate(dx + sightX, dy + sightY)
                val grow = 1f + kick * (if (aiming) 0.03f else 0.07f)
                scale(
                    scaleX = grow,
                    scaleY = grow,
                    pivot = Offset(size.width / 2f, size.height)
                )
                rotate(
                    degrees = if (aiming) 0f else -kick * 3.5f,
                    pivot = Offset(size.width * 0.62f, size.height)
                )
            }) {
                drawImage(
                    image = image,
                    dstOffset = IntOffset(
                        (originX + box.x * s).roundToInt(),
                        (box.y * s).roundToInt()
                    ),
                    dstSize = IntSize((box.w * s).roundToInt(), (box.h * s).roundToInt())
                )
            }
        }

        // Muzzle flash for the first part of each shot
        if (!isReloading && fireT < 0.35f) {
            val muzzleX = originX + 1280f * s * (if (aiming) 0.476f else 0.578f) + dx
            val muzzleY = 720f * s * (if (aiming) 0.55f else 0.672f) + dy
            val center = Offset(muzzleX, muzzleY)
            val radius = size.height * (if (aiming) 0.05f else 0.09f)
            val alpha = 1f - fireT / 0.35f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = alpha),
                        Color(0xFFFFC247).copy(alpha = alpha * 0.85f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }

        if (showScreenImpact && impact.value > 0.01f) {
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(impactColor.copy(alpha = impact.value * 0.35f), 10.dp.toPx(), center)
            drawCircle(impactColor.copy(alpha = impact.value), 4.dp.toPx(), center)
        }
    }
}
