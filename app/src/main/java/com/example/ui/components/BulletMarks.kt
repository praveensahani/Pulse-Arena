package com.example.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.view.Surface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlin.math.tan

private class Mark(val world: FloatArray?, val born: Long)

private const val LIFE_MS = 4000L
private const val FADE_MS = 1000L
private const val MAX_MARKS = 30
private const val HALF_VIEW_DEG = 32.0 // about half the camera's width of view

/**
 * A black dot where each shot landed. The phone's turn sensor keeps the dot on the same
 * spot of the room while the camera looks around, then it fades away.
 */
@Composable
fun BulletMarks(shotSeq: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val view = LocalView.current
    val rotation = remember { FloatArray(9) }
    var hasSensor by remember { mutableStateOf(false) }
    val marks = remember { mutableStateListOf<Mark>() }
    var now by remember { mutableLongStateOf(0L) }

    DisposableEffect(Unit) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rotation, event.values)
                hasSensor = true
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        val sensor = manager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        sensor?.let { manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        onDispose { manager.unregisterListener(listener) }
    }

    // Only shots fired from now on: an old count must not leave a dot when the screen opens.
    var lastSeq by remember { mutableLongStateOf(shotSeq) }
    LaunchedEffect(shotSeq) {
        val fired = shotSeq != lastSeq && shotSeq > 0L
        lastSeq = shotSeq
        if (fired) {
            // The back camera looks along the phone's -z axis: that is where the shot goes.
            val aim = if (hasSensor) floatArrayOf(-rotation[2], -rotation[5], -rotation[8]) else null
            marks.add(Mark(aim, SystemClock.elapsedRealtime()))
            if (marks.size > MAX_MARKS) marks.removeAt(0)
        }
    }

    // Redraw every frame, but only while there is a dot to show.
    LaunchedEffect(marks.isNotEmpty()) {
        while (marks.isNotEmpty()) {
            withFrameNanos { }
            now = SystemClock.elapsedRealtime()
            marks.removeAll { now - it.born > LIFE_MS }
        }
    }

    Canvas(modifier.fillMaxSize()) {
        val time = now
        val focal = (size.width / 2f) / tan(Math.toRadians(HALF_VIEW_DEG)).toFloat()
        @Suppress("DEPRECATION")
        val turned = view.display?.rotation ?: Surface.ROTATION_90
        marks.forEach { mark ->
            var at = center
            val w = mark.world
            if (w != null) {
                // The dot's direction as the phone sees it now.
                val x = rotation[0] * w[0] + rotation[3] * w[1] + rotation[6] * w[2]
                val y = rotation[1] * w[0] + rotation[4] * w[1] + rotation[7] * w[2]
                val ahead = -(rotation[2] * w[0] + rotation[5] * w[1] + rotation[8] * w[2])
                if (ahead <= 0.2f) return@forEach
                val (right, up) = when (turned) {
                    Surface.ROTATION_90 -> -y to x
                    Surface.ROTATION_270 -> y to -x
                    Surface.ROTATION_180 -> -x to -y
                    else -> x to y
                }
                at = center + Offset(focal * right / ahead, -focal * up / ahead)
            }
            val alpha = ((LIFE_MS - (time - mark.born).coerceAtLeast(0L)).toFloat() / FADE_MS).coerceIn(0f, 1f)
            drawCircle(Color.Black.copy(alpha = 0.3f * alpha), 8.dp.toPx(), at)
            drawCircle(Color.Black.copy(alpha = 0.92f * alpha), 4.5.dp.toPx(), at)
        }
    }
}
