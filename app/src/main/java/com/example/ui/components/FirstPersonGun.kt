package com.example.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val HIP_CANT = 9f // degrees

private class Frame(val image: ImageBitmap, val x: Int, val y: Int)

private fun load(context: Context, gun: String): Map<String, Frame> = runCatching {
    context.assets.open("guns/$gun/frames.txt").bufferedReader().readLines().associate { line ->
        val p = line.split(" ")
        val bitmap = context.assets.open("guns/$gun/${p[0]}.webp").use { BitmapFactory.decodeStream(it)!! }
        p[0] to Frame(bitmap.asImageBitmap(), p[1].toInt(), p[2].toInt())
    }
}.getOrDefault(emptyMap())

/** Army hands and gun, pre-rendered from 3D models, with recoil and phone tilt. */
@Composable
fun FirstPersonGun(
    shotSeq: Long,
    isReloading: Boolean,
    reloadProgress: Float,
    isScoped: Boolean,
    modifier: Modifier = Modifier,
    showScreenImpact: Boolean = false,
    impactColor: Color = Color.Yellow,
    weaponId: String = "plasma_rifle"
) {
    val context = LocalContext.current
    val gun = when (weaponId) {
        "rail_pistol" -> "mp5"
        "m16" -> "m16"
        "pulse_shotgun" -> "pistol"
        "ump45" -> "ump"
        else -> "ak"
    }
    var frames by remember { mutableStateOf(emptyMap<String, Frame>()) }
    LaunchedEffect(gun) { frames = withContext(Dispatchers.IO) { load(context, gun) } }

    var tilt by remember { mutableFloatStateOf(0f) }
    DisposableEffect(Unit) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                tilt += ((event.values[0] / 9.8f).coerceIn(-1f, 1f) - tilt) * 0.12f
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME)
        }
        onDispose {
            manager.unregisterListener(listener)
            GameExtras.recoil = Offset.Zero
        }
    }

    val fire = remember { Animatable(1f) }
    var side by remember { mutableFloatStateOf(1f) }
    val strength = if (gun == "mp5") 0.7f else 1.2f
    LaunchedEffect(shotSeq) {
        if (shotSeq > 0L) {
            side = if (Math.random() < 0.5) -1f else 1f
            fire.snapTo(0f)
            fire.animateTo(1f, tween(170, easing = LinearEasing)) {
                val kick = (1f - value) * strength
                GameExtras.recoil = Offset(side * kick * 7f, -kick * 18f)
            }
            GameExtras.recoil = Offset.Zero
        }
    }
    val aim by animateFloatAsState(if (isScoped && !isReloading) 1f else 0f, tween(140), label = "aim")
    // Held a little canted at the hip; AIM brings it upright.
    val cant by animateFloatAsState(if (isScoped || isReloading) 0f else 1f, tween(180), label = "cant")
    val breath by rememberInfiniteTransition(label = "breath").animateFloat(
        0f, 6.2832f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "phase"
    )

    Canvas(modifier.fillMaxSize()) {
        val aiming = aim >= 0.5f
        val t = fire.value
        val name = when {
            isReloading -> "reload_" + (reloadProgress.coerceIn(0f, 1f) * 13).roundToInt()
            aiming -> "ads"
            t < 1f -> "fire_" + (t * 6).toInt().coerceIn(0, 5)
            else -> "idle"
        }
        val frame = frames[name] ?: return@Canvas
        // Frames are drawn on a 960x540 canvas that covers the screen.
        val s = maxOf(size.width / 960f, size.height / 540f)
        val kick = (1f - t) * strength
        val calm = if (aiming) 0.25f else 1f
        val dx = (size.width - 960f * s) / 2f + (kotlin.math.cos(breath) * 4f + tilt * 22f) * calm + side * kick * 6f
        // The extra drop keeps the cut-off bottom of the picture below the screen while canted.
        val dy = (size.height - 540f * s) / 2f + kotlin.math.sin(breath * 2f) * 4f * calm + kick * 24f * calm +
            cant * 16f * s
        rotate(tilt * 4f * calm - side * kick * 0.8f - cant * HIP_CANT, Offset(size.width * 0.62f, size.height)) {
            translate(dx, dy) {
                drawImage(
                    frame.image,
                    dstOffset = IntOffset((frame.x * s).roundToInt(), (frame.y * s).roundToInt()),
                    dstSize = IntSize((frame.image.width * s).roundToInt(), (frame.image.height * s).roundToInt())
                )
            }
        }
        if (showScreenImpact && t < 1f) {
            drawCircle(impactColor.copy(alpha = 1f - t), 8f + 14f * t, center + GameExtras.recoil)
        }
    }
}
