package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.WeaponSpec
import kotlin.math.IEEErem

private const val SIDE_VIEW = 1.5708f // model barrel points along z

/**
 * The selected weapon: drag to turn it, pinch to zoom.
 * USP and AK-47 are real 3D models, the others are flat art that tilts.
 */
@Composable
fun WeaponViewer(gun: WeaponSpec, modifier: Modifier = Modifier) {
    var dragX by remember(gun.id) { mutableFloatStateOf(0f) }
    var dragY by remember(gun.id) { mutableFloatStateOf(0f) }
    var zoom by remember(gun.id) { mutableFloatStateOf(1f) }
    var touching by remember(gun.id) { mutableStateOf(false) }

    // Finger lifted: glide back to the starting pose, by the shortest way round.
    LaunchedEffect(gun.id, touching) {
        if (touching) return@LaunchedEffect
        val turn = when (gun.id) {
            "pulse_shotgun", "plasma_rifle", "ump45", "rail_pistol", "m16" -> 628.3185f // one full circle of a 3D model in drag pixels
            else -> 0f
        }
        val x = if (turn > 0f) dragX.IEEErem(turn) else dragX
        val y = dragY
        val z = zoom
        animate(1f, 0f, animationSpec = tween(400)) { left, _ ->
            dragX = x * left
            dragY = y * left
            zoom = 1f + (z - 1f) * left
        }
    }

    Box(
        modifier.pointerInput(gun.id) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                touching = true
                do {
                    val event = awaitPointerEvent()
                    val pan = event.calculatePan()
                    dragX += pan.x
                    dragY = (dragY + pan.y).coerceIn(-50f, 50f)
                    zoom = (zoom * event.calculateZoom()).coerceIn(0.7f, 1.1f)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
                touching = false
            }
        }
    ) {
        // key: switching guns must build a new 3D view for the new model.
        key(gun.id) {
        when (gun.id) {
            "pulse_shotgun" -> AndroidView(
                factory = { Gun3DView(it, "handgun") },
                update = { it.setPose(SIDE_VIEW + dragX * 0.01f, dragY * 0.008f, zoom) },
                modifier = Modifier.fillMaxSize()
            )
            // The AK barrel points along x, so it starts side-on.
            "plasma_rifle" -> AndroidView(
                factory = { Gun3DView(it, "ak47") },
                update = { it.setPose(dragX * 0.01f, dragY * 0.008f, zoom) },
                modifier = Modifier.fillMaxSize()
            )
            "ump45" -> AndroidView(
                factory = { Gun3DView(it, "ump45") },
                update = { it.setPose(dragX * 0.01f, dragY * 0.008f, zoom) },
                modifier = Modifier.fillMaxSize()
            )
            "rail_pistol" -> AndroidView(
                factory = { Gun3DView(it, "mp5") },
                update = { it.setPose(SIDE_VIEW + dragX * 0.01f, dragY * 0.008f, zoom) },
                modifier = Modifier.fillMaxSize()
            )
            "m16" -> AndroidView(
                factory = { Gun3DView(it, "m16") },
                update = { it.setPose(SIDE_VIEW + dragX * 0.01f, dragY * 0.008f, zoom) },
                modifier = Modifier.fillMaxSize()
            )
            else -> Image(
                painterResource(gun.imageRes), gun.name,
                Modifier.fillMaxSize().graphicsLayer {
                    rotationY = (dragX * 0.2f).coerceIn(-55f, 55f)
                    rotationX = -dragY * 0.15f
                    scaleX = zoom * 0.65f
                    scaleY = zoom * 0.65f
                },
                contentScale = ContentScale.Fit
            )
        }
        }
    }
}
