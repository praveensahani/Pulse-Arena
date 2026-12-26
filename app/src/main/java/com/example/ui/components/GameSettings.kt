package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.audio.ThemeMusic

/** All player settings, saved on the phone. */
object GameSettings {
    private var prefs: SharedPreferences? = null
    var musicVolume by mutableFloatStateOf(1f)
    var gunVolume by mutableFloatStateOf(1f)
    var brightness by mutableFloatStateOf(-1f) // -1 = phone default
    var hitBox by mutableStateOf(false)
    var damageNumbers by mutableStateOf(true)
    var torchButton by mutableStateOf(true)

    private val defaults = mapOf(
        "torch" to Offset(0.09f, 0.32f), "shield" to Offset(0.09f, 0.47f), "scope" to Offset(0.09f, 0.62f),
        "fire" to Offset(0.88f, 0.50f), "reload" to Offset(0.88f, 0.66f)
    )
    val hud = mutableStateMapOf<String, Offset>().apply { putAll(defaults) }

    fun load(context: Context) {
        val p = context.getSharedPreferences("game_settings", Context.MODE_PRIVATE)
        prefs = p
        musicVolume = p.getFloat("music", 1f)
        ThemeMusic.restore(p.getBoolean("musicOn", true))
        gunVolume = p.getFloat("gun", 1f)
        brightness = p.getFloat("bright", -1f)
        hitBox = p.getBoolean("hitbox", false)
        damageNumbers = p.getBoolean("damage", true)
        torchButton = p.getBoolean("torchButton", true)
        defaults.forEach { (k, d) -> hud[k] = Offset(p.getFloat("${k}_x", d.x), p.getFloat("${k}_y", d.y)) }
    }

    fun save() {
        val e = prefs?.edit() ?: return
        e.putBoolean("musicOn", ThemeMusic.enabled).putFloat("music", musicVolume).putFloat("gun", gunVolume).putFloat("bright", brightness)
            .putBoolean("hitbox", hitBox).putBoolean("damage", damageNumbers).putBoolean("torchButton", torchButton)
        hud.forEach { (k, o) -> e.putFloat("${k}_x", o.x).putFloat("${k}_y", o.y) }
        e.apply()
    }

    fun resetHud() = hud.putAll(defaults)

    fun applyBrightness(activity: Activity) {
        val attributes = activity.window.attributes
        attributes.screenBrightness = brightness
        activity.window.attributes = attributes
    }
}

/** Centers a button at its saved position inside a full-screen parent. */
fun Modifier.hudPosition(key: String) = layout { measurable, constraints ->
    val item = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val at = GameSettings.hud.getValue(key)
    layout(constraints.maxWidth, constraints.maxHeight) {
        item.place(
            (at.x * constraints.maxWidth - item.width / 2f).toInt(),
            (at.y * constraints.maxHeight - item.height / 2f).toInt()
        )
    }
}

@Composable
fun SettingsDialog(onClose: () -> Unit) {
    val activity = LocalContext.current as? Activity
    var editingHud by remember { mutableStateOf(false) }
    val close = { GameSettings.save(); onClose() }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        if (editingHud) {
            HudEditor { GameSettings.save(); editingHud = false }
            return@Dialog
        }
        Surface(Modifier.fillMaxSize(), color = Color(0xFF0B1220), contentColor = Color.White) {
            Column(
                Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("SETTINGS", style = MaterialTheme.typography.headlineSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MusicDisc()
                    Text("  Disc tap karke music on/off karein")
                }
                Text("Music awaaz")
                Slider(GameSettings.musicVolume, { GameSettings.musicVolume = it; ThemeMusic.setInMatch(false) })
                Text("Gun awaaz")
                Slider(GameSettings.gunVolume, { GameSettings.gunVolume = it })
                Text("Brightness")
                Slider(
                    value = if (GameSettings.brightness < 0f) 0.5f else GameSettings.brightness,
                    onValueChange = { GameSettings.brightness = it; activity?.let(GameSettings::applyBrightness) },
                    valueRange = 0.05f..1f
                )
                Toggle("Hit box dikhayein", GameSettings.hitBox) { GameSettings.hitBox = it }
                Toggle("Damage numbers", GameSettings.damageNumbers) { GameSettings.damageNumbers = it }
                Toggle("Torch button", GameSettings.torchButton) { GameSettings.torchButton = it }
                Button(onClick = { editingHud = true }, modifier = Modifier.fillMaxWidth()) { Text("Custom HUD") }
                Text(
                    "Credits: MP5 by berkanguven, AK-47 by lokeig (CC BY-NC), FPS animations by Cransh, FPS pistol by DJMaesen, Handgun by Wilbruh. Sketchfab, CC BY 4.0.",
                    style = MaterialTheme.typography.labelSmall
                )
                OutlinedButton(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("Save aur band karein") }
            }
        }
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

/** Drag each circle to where the button should be. */
@Composable
private fun HudEditor(onDone: () -> Unit) {
    var area by remember { mutableStateOf(IntSize.Zero) }
    Box(Modifier.fillMaxSize().background(Color(0xEE0B1220)).onSizeChanged { area = it }) {
        listOf("torch", "scope", "fire", "reload").forEach { key ->
            Box(
                Modifier
                    .hudPosition(key)
                    .size(if (key == "fire") 84.dp else 58.dp)
                    .clip(CircleShape)
                    .background(Color(0x99FFD21F))
                    .pointerInput(key, area) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            if (area.width == 0 || area.height == 0) return@detectDragGestures
                            val old = GameSettings.hud.getValue(key)
                            GameSettings.hud[key] = Offset(
                                (old.x + drag.x / area.width).coerceIn(0.07f, 0.93f),
                                (old.y + drag.y / area.height).coerceIn(0.07f, 0.93f)
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) { Text(key.uppercase(), color = Color.Black, style = MaterialTheme.typography.labelSmall) }
        }
        Row(Modifier.align(Alignment.TopCenter).statusBarsPadding(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { GameSettings.resetHud() }) { Text("Reset") }
            Button(onClick = onDone) { Text("Save") }
        }
    }
}
