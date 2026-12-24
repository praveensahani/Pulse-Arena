package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.location.LocationManagerCompat
import com.example.R
import com.example.audio.ThemeMusic

/** Spinning record: tap to stop or play the song. */
@Composable
fun MusicDisc() {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(ThemeMusic.enabled) {
        while (ThemeMusic.enabled) {
            angle.animateTo(angle.value + 360f, tween(4000, easing = LinearEasing))
        }
    }
    Image(
        painterResource(R.drawable.disc_art),
        contentDescription = if (ThemeMusic.enabled) "Music off karein" else "Music on karein",
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(52.dp)
            .rotate(angle.value % 360f)
            .clip(CircleShape)
            .border(2.dp, Color(0xFFFFD21F), CircleShape)
            .clickable { ThemeMusic.toggle() }
            .alpha(if (ThemeMusic.enabled) 1f else 0.5f)
    )
}

object LocationGate {
    var askUser by mutableStateOf(false)

    fun run(context: Context, action: () -> Unit) {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (LocationManagerCompat.isLocationEnabled(manager)) action() else askUser = true
    }
}

@Composable
fun LocationDialog() {
    if (!LocationGate.askUser) return
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = { LocationGate.askUser = false },
        title = { Text("Location on karein") },
        text = { Text("Aas-paas ke players dhoondhne ke liye phone ki Location on honi chahiye. On karke dobara Host ya Join dabayein.") },
        confirmButton = {
            TextButton(onClick = {
                LocationGate.askUser = false
                context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }) { Text("On karein") }
        },
        dismissButton = { TextButton(onClick = { LocationGate.askUser = false }) { Text("Abhi nahi") } }
    )
}
