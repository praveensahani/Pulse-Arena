package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OrbitronFamily
import kotlinx.coroutines.delay

/** See-through round button used for AIM, FIRE, reload and the small abilities. */
@Composable
fun HudButton(
    label: String,
    size: Dp,
    onClick: () -> Unit,
    testTag: String,
    enabled: Boolean = true,
    active: Boolean = false,
    accent: Color = Color.White,
    progress: Float = -1f, // ring from 0 to 1, or -1 for a plain ring
    autoRepeat: Boolean = false,
    content: (@Composable () -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.9f else 1f, label = "hud_scale")
    val click by rememberUpdatedState(onClick)
    LaunchedEffect(pressed) {
        if (pressed && autoRepeat) {
            delay(220)
            while (true) {
                click()
                delay(40)
            }
        }
    }
    val colour = if (enabled) accent else Color.Gray
    Box(
        Modifier.scale(scale).size(size).testTag(testTag).clip(CircleShape)
            .background(if (active) colour.copy(alpha = 0.35f) else Color(0x33000000))
            .clickable(interaction, null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize().padding(2.dp)) {
            drawCircle(colour.copy(alpha = 0.55f), style = Stroke(2.5.dp.toPx()))
            if (progress >= 0f) drawArc(
                colour, -90f, 360f * progress.coerceIn(0f, 1f), false,
                style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        if (content != null) content() else Text(
            label, color = colour.copy(alpha = 0.95f), fontFamily = OrbitronFamily,
            fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.17f).sp, maxLines = 1
        )
    }
}

@Composable
fun HudReloadButton(isReloading: Boolean, progress: Float, enabled: Boolean, testTag: String, onClick: () -> Unit) {
    HudButton(
        "RELOAD", 62.dp, onClick, testTag, enabled = enabled || isReloading,
        progress = if (isReloading) progress else -1f
    ) {
        Icon(
            Icons.Filled.Refresh, "Reload",
            tint = if (enabled || isReloading) Color.White else Color.Gray,
            modifier = Modifier.size(32.dp)
        )
    }
}

/** Upright bar at the screen edge: health on the left, ammo on the right. */
@Composable
fun VerticalHudBar(value: Int, max: Int, showMax: Boolean, color: Color, modifier: Modifier = Modifier) {
    val ratio = (value.toFloat() / max.coerceAtLeast(1)).coerceIn(0f, 1f)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (showMax) "$value/$max" else "$value",
            color = Color.White, fontFamily = OrbitronFamily, fontSize = 12.sp
        )
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier.width(10.dp).height(130.dp).clip(RoundedCornerShape(5.dp))
                .background(Color(0x66000000))
                .border(1.dp, Color(0x99FFFFFF), RoundedCornerShape(5.dp))
                .padding(2.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                Modifier.fillMaxWidth().fillMaxHeight(ratio).clip(RoundedCornerShape(3.dp))
                    .background(if (ratio <= 0.3f) Color(0xFFFF4D4D) else color)
            )
        }
    }
}

@Composable
fun PauseButton(testTag: String, onClick: () -> Unit) {
    HudButton("MENU", 42.dp, onClick, testTag) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(2) { Box(Modifier.width(4.dp).height(15.dp).background(Color.White)) }
        }
    }
}

/**
 * Menu over the fight. [onLobby] is only for online matches, which keep running behind it;
 * they also get the hit box switch.
 */
@Composable
fun FightMenu(onResume: () -> Unit, onHome: () -> Unit, onLobby: (() -> Unit)? = null) {
    val online = onLobby != null
    var editingHud by remember { mutableStateOf(false) }
    if (editingHud) {
        val done = { GameSettings.save(); editingHud = false }
        androidx.activity.compose.BackHandler(onBack = done)
        HudEditor(done)
        return
    }
    Box(
        // Swallows touches so the buttons underneath cannot be pressed.
        Modifier.fillMaxSize().background(Color(0x99000000)).swallowTaps(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier.widthIn(max = 520.dp).padding(16.dp).clip(RoundedCornerShape(12.dp))
                .background(Color(0xF2142547)).padding(18.dp).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Column(Modifier.width(200.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (online) "MENU" else "PAUSED", color = Color.White,
                    fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic, fontSize = 24.sp
                )
                if (online) Text("Match in progress", color = Color(0xFFAFC0F0), fontSize = 12.sp)
                MenuButton("RESUME", Color(0xFF17934F), onResume, "menu_resume") {
                    Icon(Icons.Filled.PlayArrow, null)
                }
                if (onLobby != null) MenuButton("BACK TO ROOM", Color(0xFF233A66), onLobby, "menu_lobby")
                MenuButton("HOME", Color(0xFF233A66), onHome, "menu_home") {
                    Icon(Icons.Filled.Home, null)
                }
            }
            Column(Modifier.width(220.dp), verticalArrangement = Arrangement.Center) {
                MenuSwitch("Gun sound", GameSettings.soundOn) { GameSettings.soundOn = it; GameSettings.save() }
                MenuSwitch("Vibration", GameSettings.vibrationOn) { GameSettings.vibrationOn = it; GameSettings.save() }
                if (online) MenuSwitch("Hit Box", GameSettings.hitBox) { GameSettings.hitBox = it; GameSettings.save() }
                if (online) MenuSwitch("Torch", GameExtras.torchOn) { GameExtras.torchOn = it }
                MenuButton("EDIT HUD", Color(0xFF233A66), { editingHud = true }, "menu_edit_hud")
            }
        }
    }
}

@Composable
private fun MenuButton(
    text: String, color: Color, onClick: () -> Unit, testTag: String, icon: @Composable () -> Unit = {}
) {
    Button(
        onClick, Modifier.fillMaxWidth().testTag(testTag), shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White)
    ) {
        icon()
        Text("  $text", fontFamily = OrbitronFamily, fontSize = 12.sp)
    }
}

@Composable
private fun MenuSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Color.White, fontFamily = OrbitronFamily, fontSize = 13.sp)
        Switch(checked, onChange)
    }
}

/** Keeps touches away from whatever is underneath without cancelling taps on top. */
@Composable
internal fun Modifier.swallowTaps(): Modifier =
    clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}
