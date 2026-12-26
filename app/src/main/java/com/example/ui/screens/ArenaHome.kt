package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.WeaponCatalog
import com.example.ui.components.SettingsDialog

private val Gold = Color(0xFFFFD21F)
private val Panel = Color(0x99101A2E)
private val Cut = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp)

@Composable
fun ArenaHomeScreen(
    username: String,
    selectedWeaponIndex: Int,
    usernameError: Boolean,
    onUsernameChange: (String) -> Unit,
    onRandomizeUsername: () -> Unit,
    onWeaponSelected: (Int) -> Unit,
    onPlayClick: () -> Unit,
    onSoloClick: () -> Unit
) {
    var settings by remember { mutableStateOf(false) }
    val guns = WeaponCatalog.weapons
    val index = selectedWeaponIndex.coerceIn(0, guns.lastIndex)
    val gun = guns[index]
    fun pick(next: Int) {
        com.example.audio.GunSounds.tick()
        onWeaponSelected((next + guns.size) % guns.size)
    }

    Box(
        Modifier.fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFF070B16), Color(0xFF14284D), Color(0xFF0A0F1E))))
    ) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            // Top bar: title, player name, settings
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("PULSE ", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
                Text("ARENA", color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
                Spacer(Modifier.weight(1f))
                OutlinedTextField(
                    value = username,
                    onValueChange = onUsernameChange,
                    singleLine = true,
                    isError = usernameError,
                    textStyle = TextStyle(color = Color.White),
                    placeholder = { Text("Guest name", color = Color.Gray) },
                    modifier = Modifier.width(180.dp)
                )
                TextButton(onClick = onRandomizeUsername) { Text("NEW", color = Gold) }
                IconButton(onClick = { settings = true }) {
                    Icon(Icons.Filled.Settings, "Settings", tint = Color.White)
                }
            }

            // Gun showcase
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(170.dp).background(Panel, Cut).padding(14.dp)) {
                    Text(gun.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Stat("DAMAGE", gun.damagePoints / 100f)
                    Stat("SPEED", 1f - gun.fireRateMs / 1300f)
                    Stat("AMMO", gun.magazineSize / 32f)
                }
                TextButton(onClick = { pick(index - 1) }) { Text("‹", color = Gold, fontSize = 44.sp) }
                if (gun.id == "pulse_shotgun") {
                    Turntable(Modifier.weight(1f).fillMaxHeight())
                } else {
                    Image(
                        painterResource(gun.imageRes), gun.name,
                        Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Fit
                    )
                }
                TextButton(onClick = { pick(index + 1) }) { Text("›", color = Gold, fontSize = 44.sp) }
            }

            // Actions
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                Text("${index + 1} / ${guns.size}", color = Color.Gray)
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = onSoloClick, shape = Cut, modifier = Modifier.width(150.dp).height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF243656), contentColor = Color.White)
                ) { Text("SOLO", fontWeight = FontWeight.Bold) }
                Button(
                    onClick = onPlayClick, shape = Cut, modifier = Modifier.width(220.dp).height(58.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black)
                ) { Text("PLAY", fontSize = 24.sp, fontWeight = FontWeight.Black) }
            }
        }
    }
    if (settings) SettingsDialog { settings = false }
}

@Composable
private fun Stat(label: String, value: Float) {
    Text(label, color = Color(0xFF9FB0D0), fontSize = 11.sp)
    LinearProgressIndicator(
        progress = { value.coerceIn(0.08f, 1f) },
        modifier = Modifier.fillMaxWidth().height(6.dp),
        color = Gold,
        trackColor = Color(0x33FFFFFF)
    )
    Spacer(Modifier.height(6.dp))
}

/** Rotating 3D view made from pre-rendered frames. */
@Composable
private fun Turntable(modifier: Modifier) {
    val context = LocalContext.current
    var frames by remember { mutableStateOf(emptyList<ImageBitmap>()) }
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        frames = withContext(Dispatchers.IO) {
            (0 until 24).map { n ->
                context.assets.open("show/usp/$n.webp").use { BitmapFactory.decodeStream(it)!!.asImageBitmap() }
            }
        }
        while (true) {
            delay(90)
            index = (index + 1) % 24
        }
    }
    frames.getOrNull(index)?.let { Image(it, "USP 3D", modifier, contentScale = ContentScale.Fit) }
}
