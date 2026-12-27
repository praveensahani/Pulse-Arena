package com.example.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.nearby.NearbyPermissions
import com.example.ui.theme.ChakraPetchFamily
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.SignalEmerald

private val Navy = Color(0xFF07123F)

private fun granted(context: Context, permission: String) =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/** True when both permissions this screen asks for are already allowed. */
fun hasGameAccess(context: Context) =
    granted(context, Manifest.permission.CAMERA) &&
        granted(context, Manifest.permission.ACCESS_FINE_LOCATION)

/** Asks for camera and precise location; GO unlocks only when both are allowed. */
@Composable
fun GameAccessScreen(onGo: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var camera by remember { mutableStateOf(granted(context, Manifest.permission.CAMERA)) }
    var location by remember { mutableStateOf(granted(context, Manifest.permission.ACCESS_FINE_LOCATION)) }
    // Set when Android will no longer show its popup, so the button opens Settings instead.
    var cameraBlocked by remember { mutableStateOf(false) }
    var locationBlocked by remember { mutableStateOf(false) }

    fun refresh() {
        camera = granted(context, Manifest.permission.CAMERA)
        location = granted(context, Manifest.permission.ACCESS_FINE_LOCATION)
    }

    fun blocked(permission: String) = (context as? Activity)?.let {
        !ActivityCompat.shouldShowRequestPermissionRationale(it, permission)
    } ?: false

    val cameraRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        refresh()
        cameraBlocked = !ok && blocked(Manifest.permission.CAMERA)
    }
    val locationRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh()
        locationBlocked = !location && blocked(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    // Re-check after the player comes back from Settings.
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    val enableCamera = {
        if (cameraBlocked) NearbyPermissions.openAppSettings(context)
        else cameraRequest.launch(Manifest.permission.CAMERA)
    }
    val enableLocation = {
        if (locationBlocked) NearbyPermissions.openAppSettings(context)
        else locationRequest.launch(
            arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
        )
    }

    Surface(Modifier.fillMaxSize(), color = Navy, contentColor = Color.White) {
        Column(
            Modifier.fillMaxSize()
                .background(Brush.linearGradient(listOf(Color(0xFF0B2FD6), Color(0xFF0A1F99), Navy)))
                .safeDrawingPadding().padding(20.dp)
        ) {
            Row(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Heading("GAME", Color.White)
                    Heading("ACCESS", NeonCyan)
                }
                AccessCard(
                    Icons.Outlined.PhotoCamera, "CAMERA",
                    "Used to aim, see the room and detect players.",
                    camera, cameraBlocked, Modifier.weight(1f), enableCamera
                )
                AccessCard(
                    Icons.Outlined.LocationOn, "LOCATION",
                    "Used in a match to know who you aim at. Choose \"Precise\".",
                    location, locationBlocked, Modifier.weight(1f), enableLocation
                )
            }
            Button(
                onClick = {
                    when {
                        !camera -> enableCamera()
                        !location -> enableLocation()
                        else -> onGo()
                    }
                },
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald, contentColor = Navy),
                modifier = Modifier.align(Alignment.End).padding(top = 12.dp).widthIn(min = 220.dp).height(48.dp)
            ) {
                Text(
                    when {
                        !camera -> "ENABLE CAMERA"
                        !location -> "ENABLE LOCATION"
                        else -> "GO"
                    },
                    fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic
                )
            }
        }
    }
}

@Composable
private fun Heading(text: String, color: Color) {
    Text(
        text, color = color, fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic,
        fontSize = 28.sp, lineHeight = 34.sp
    )
}

@Composable
private fun AccessCard(
    icon: ImageVector,
    title: String,
    description: String,
    ready: Boolean,
    blocked: Boolean,
    modifier: Modifier,
    onEnable: () -> Unit
) {
    Column(
        modifier
            .background(Color(0x33FFFFFF), RoundedCornerShape(8.dp))
            .border(1.dp, if (ready) SignalEmerald else Color(0x66FFFFFF), RoundedCornerShape(8.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Icon(icon, null, tint = NeonCyan)
            Text(
                if (ready) "READY" else "OFF",
                color = if (ready) SignalEmerald else Color.White,
                fontFamily = OrbitronFamily, fontSize = 12.sp
            )
        }
        Text(title, fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic, fontSize = 15.sp)
        Text(description, fontFamily = ChakraPetchFamily, fontSize = 13.sp)
        if (!ready) {
            TextButton(onClick = onEnable) {
                Text(if (blocked) "OPEN SETTINGS" else "ENABLE $title", color = NeonCyan)
            }
        }
    }
}
