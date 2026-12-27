package com.example.ui.components

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.audio.ThemeMusic
import com.example.ui.theme.ChakraPetchFamily
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.SignalEmerald

/** All player settings, saved on the phone. */
object GameSettings {
    private var prefs: SharedPreferences? = null
    var musicVolume by mutableFloatStateOf(1f)
    var gunVolume by mutableFloatStateOf(1f)
    var hitBox by mutableStateOf(false)
    var soundOn by mutableStateOf(true)
    var vibrationOn by mutableStateOf(true)
    var damageNumbers by mutableStateOf(true)
    var torchButton by mutableStateOf(true)

    private val defaults = mapOf(
        "torch" to Offset(0.09f, 0.42f), "shield" to Offset(0.19f, 0.52f), "scope" to Offset(0.09f, 0.70f),
        "fire" to Offset(0.87f, 0.68f), "reload" to Offset(0.87f, 0.38f)
    )
    val hud = mutableStateMapOf<String, Offset>().apply { putAll(defaults) }

    var playerName by mutableStateOf("PILOT")

    var creature by mutableStateOf("")
    var pet by mutableStateOf("")

    fun load(context: Context) {
        val p = context.getSharedPreferences("game_settings", Context.MODE_PRIVATE)
        prefs = p
        playerName = p.getString("name", null) ?: run {
            val fresh = listOf("KESTREL", "VECTOR", "FALCON", "VIPER", "RAVEN", "COBRA").random() + (10..99).random()
            p.edit().putString("name", fresh).apply()
            fresh
        }
        creature = p.getString("creature", "").orEmpty()
        pet = p.getString("pet", "").orEmpty()
        musicVolume = p.getFloat("music", 1f)
        ThemeMusic.restore(p.getBoolean("musicOn", true))
        gunVolume = p.getFloat("gun", 1f)
        hitBox = p.getBoolean("hitbox", false)
        soundOn = p.getBoolean("sound", true)
        vibrationOn = p.getBoolean("vibration", true)
        damageNumbers = p.getBoolean("damage", true)
        torchButton = p.getBoolean("torchButton", true)
        defaults.forEach { (k, d) -> hud[k] = Offset(p.getFloat("${k}2_x", d.x), p.getFloat("${k}2_y", d.y)) }
    }

    fun save() {
        val e = prefs?.edit() ?: return
        e.putString("name", playerName)
        e.putString("creature", creature)
        e.putString("pet", pet)
        e.putBoolean("musicOn", ThemeMusic.enabled).putFloat("music", musicVolume).putFloat("gun", gunVolume)
            .putBoolean("hitbox", hitBox).putBoolean("sound", soundOn).putBoolean("vibration", vibrationOn).putBoolean("damage", damageNumbers).putBoolean("torchButton", torchButton)
        hud.forEach { (k, o) -> e.putFloat("${k}2_x", o.x).putFloat("${k}2_y", o.y) }
        e.apply()
    }

    fun resetHud() = hud.putAll(defaults)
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

private val Navy = Color(0xFF07123F)
private val Panel = Color(0x33000000)
private val Shape = RoundedCornerShape(8.dp)

/** Same look as the home screen: blue gradient, italic headings, panels and a green button. */
@Composable
fun SettingsDialog(onClose: () -> Unit) {
    var editingHud by remember { mutableStateOf(false) }
    val close = { GameSettings.save(); onClose() }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        if (editingHud) {
            HudEditor { GameSettings.save(); editingHud = false }
            return@Dialog
        }
        Surface(Modifier.fillMaxSize(), color = Navy, contentColor = Color.White) {
            Column(
                Modifier.background(Brush.linearGradient(listOf(Color(0xFF0B2FD6), Color(0xFF0A1F99), Navy)))
                    .safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                    }
                    Text("SETTINGS", fontSize = 22.sp, fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic)
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = close, shape = Shape,
                        colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald, contentColor = Navy)
                    ) { Text("SAVE", fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic) }
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Section("SOUND", Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MusicDisc()
                            Label("  Tap the disc for music on/off")
                        }
                        Volume("Music volume", GameSettings.musicVolume) {
                            GameSettings.musicVolume = it
                            ThemeMusic.setInMatch(false)
                        }
                        Volume("Gun volume", GameSettings.gunVolume) { GameSettings.gunVolume = it }
                        Toggle("Gun sound", GameSettings.soundOn) { GameSettings.soundOn = it }
                        Toggle("Vibration", GameSettings.vibrationOn) { GameSettings.vibrationOn = it }
                    }
                    Section("GAME", Modifier.weight(1f)) {
                        var name by remember { mutableStateOf(GameSettings.playerName) }
                        OutlinedTextField(
                            value = name,
                            onValueChange = { text ->
                                name = text.replace(Regex("[^A-Za-z0-9_ -]"), "").take(14)
                                // A name needs two characters; until then the old one stays.
                                if (name.trim().length >= 2) GameSettings.playerName = name.trim().uppercase()
                            },
                            label = { Text("Username") }, singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Toggle("Hit box", GameSettings.hitBox) { GameSettings.hitBox = it }
                        Toggle("Damage numbers", GameSettings.damageNumbers) { GameSettings.damageNumbers = it }
                        Toggle("Torch button", GameSettings.torchButton) { GameSettings.torchButton = it }
                        Button(
                            onClick = { editingHud = true }, shape = Shape, modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1B2F66), contentColor = Color.White)
                        ) { Text("CUSTOM HUD", fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic) }
                        Text(
                            "Credits: MP5 by berkanguven. Butterfly Revamp by topomega3 (CC BY 4.0). Coyote by AnimalMesh 3D (CC BY-NC 4.0). Eurasian Robin by Nestaeric (CC BY 4.0), AK-47 by lokeig (CC BY-NC), FPS animations by Cransh, FPS pistol and FPS SMG by DJMaesen, Handgun by Wilbruh, UMP-45mm by BRAVO6Ghost. Sketchfab, CC BY 4.0.",
                            color = Color(0xFFAFC0F0), fontSize = 10.sp, lineHeight = 14.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxHeight().background(Panel, Shape).border(1.dp, Color(0x33FFFFFF), Shape)
            .verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, color = NeonCyan, fontSize = 14.sp, fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic)
        content()
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Color.White, fontSize = 14.sp, fontFamily = ChakraPetchFamily)
}

@Composable
private fun Volume(label: String, value: Float, onChange: (Float) -> Unit) {
    Column {
        Label(label)
        Slider(
            value, onChange,
            colors = SliderDefaults.colors(
                thumbColor = NeonCyan, activeTrackColor = NeonCyan, inactiveTrackColor = Color(0x33FFFFFF)
            )
        )
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.weight(1f))
        Switch(
            checked, onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White, checkedTrackColor = SignalEmerald,
                uncheckedThumbColor = Color(0xFFAFC0F0), uncheckedTrackColor = Color(0x33000000)
            )
        )
    }
}

/** Drag each circle to where the button should be. */
@Composable
private fun HudEditor(onDone: () -> Unit) {
    var area by remember { mutableStateOf(IntSize.Zero) }
    Box(Modifier.fillMaxSize().background(Color(0xEE0B1220)).onSizeChanged { area = it }) {
        listOf("torch", "shield", "scope", "fire", "reload").forEach { key ->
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
            ) { Text(if (key == "scope") "AIM" else key.uppercase(), color = Color.Black, style = MaterialTheme.typography.labelSmall) }
        }
        Row(Modifier.align(Alignment.TopCenter).statusBarsPadding(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { GameSettings.resetHud() }) { Text("Reset") }
            Button(onClick = onDone) { Text("Save") }
        }
    }
}
