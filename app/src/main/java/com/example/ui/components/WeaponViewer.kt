package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.WeaponSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SIDE_VIEW = 1.5708f // model barrel points along z

/**
 * The selected weapon: drag to turn it, pinch to zoom.
 * USP is a real 3D model, AK-47 uses 12 rendered angles, the others are flat art that tilts.
 */
@Composable
fun WeaponViewer(gun: WeaponSpec, modifier: Modifier = Modifier) {
    var dragX by remember(gun.id) { mutableFloatStateOf(0f) }
    var dragY by remember(gun.id) { mutableFloatStateOf(0f) }
    var zoom by remember(gun.id) { mutableFloatStateOf(1f) }

    Box(
        modifier.pointerInput(gun.id) {
            detectTransformGestures { _, pan, pinch, _ ->
                dragX += pan.x
                dragY = (dragY + pan.y).coerceIn(-150f, 150f)
                zoom = (zoom * pinch).coerceIn(0.7f, 1.5f)
            }
        }
    ) {
        when (gun.id) {
            "pulse_shotgun" -> AndroidView(
                factory = { Gun3DView(it, "handgun") },
                update = { it.setPose(SIDE_VIEW + dragX * 0.01f, dragY * 0.008f, zoom) },
                modifier = Modifier.fillMaxSize()
            )
            "plasma_rifle" -> FrameSpin(dragX, zoom)
            else -> Image(
                painterResource(gun.imageRes), gun.name,
                Modifier.fillMaxSize().graphicsLayer {
                    rotationY = (dragX * 0.2f).coerceIn(-55f, 55f)
                    rotationX = -dragY * 0.15f
                    scaleX = zoom
                    scaleY = zoom
                },
                contentScale = ContentScale.Fit
            )
        }
    }
}

@Composable
private fun FrameSpin(dragX: Float, zoom: Float) {
    val context = LocalContext.current
    var frames by remember { mutableStateOf(emptyList<ImageBitmap>()) }
    LaunchedEffect(Unit) {
        frames = withContext(Dispatchers.IO) {
            (0 until 12).map { n ->
                context.assets.open("spin/plasma_rifle/$n.webp")
                    .use { BitmapFactory.decodeStream(it)!!.asImageBitmap() }
            }
        }
    }
    frames.getOrNull(Math.floorMod((dragX / 40f).toInt(), 12))?.let {
        Image(
            it, "AK-47",
            Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom },
            contentScale = ContentScale.Fit
        )
    }
}
