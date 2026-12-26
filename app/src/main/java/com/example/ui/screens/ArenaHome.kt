package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.WeaponCatalog
import com.example.model.WeaponSpec
import com.example.ui.components.SettingsDialog
import com.example.ui.components.WeaponViewer
import com.example.ui.theme.ChakraPetchFamily
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.SignalEmerald

private val Navy = Color(0xFF07123F)
private val Panel = Color(0x33FFFFFF)
private val Shape = RoundedCornerShape(6.dp)
private val Tabs = listOf("HOME", "WEAPON", "STORE")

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
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var choosingMode by rememberSaveable { mutableStateOf(false) }
    val guns = WeaponCatalog.weapons
    val index = selectedWeaponIndex.coerceIn(0, guns.lastIndex)
    val gun = guns[index]
    val goHome = {
        choosingMode = false
        tab = 0
    }
    BackHandler(enabled = choosingMode || tab != 0, onBack = goHome)

    Box(
        Modifier.fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFF0B2FD6), Color(0xFF0A1F99), Navy)))
    ) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            // Top bar: logo, tabs in the middle, settings on the right
            Box(Modifier.fillMaxWidth().height(48.dp)) {
                Image(
                    painterResource(R.drawable.logo), "Pulse Arena",
                    Modifier.align(Alignment.CenterStart).size(40.dp).clip(Shape)
                )
                Row(Modifier.align(Alignment.Center)) {
                    Tabs.forEachIndexed { i, label ->
                        TabLabel(label, i == tab) {
                            tab = i
                            choosingMode = false
                        }
                    }
                }
                IconButton(onClick = { settings = true }, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Filled.Settings, "Settings", tint = Color.White)
                }
            }

            val body = Modifier.weight(1f).fillMaxWidth()
            when {
                choosingMode -> ModeChooser(
                    username, usernameError, onUsernameChange, onRandomizeUsername,
                    onBack = goHome, onSolo = onSoloClick, onFreeForAll = onPlayClick, modifier = body
                )
                tab == 0 -> HomeTab(gun, body) { choosingMode = true }
                tab == 1 -> WeaponTab(guns, index, body) {
                    com.example.audio.GunSounds.tick()
                    onWeaponSelected(it)
                }
                else -> Box(body, contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Heading("STORE", 28)
                        Text("Jald aa raha hai", color = Color.White, fontFamily = ChakraPetchFamily)
                    }
                }
            }
        }
    }
    if (settings) SettingsDialog { settings = false }
}

@Composable
private fun Heading(text: String, size: Int, modifier: Modifier = Modifier) {
    Text(
        text, modifier, color = Color.White, fontSize = size.sp,
        fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic
    )
}

@Composable
private fun TabLabel(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            label, color = if (selected) Color.White else Color(0xFFAFC0F0),
            fontFamily = OrbitronFamily, fontSize = 13.sp
        )
        Spacer(Modifier.height(4.dp))
        Box(Modifier.width(28.dp).height(2.dp).background(if (selected) NeonCyan else Color.Transparent))
    }
}

/** Weapon name, the weapon in the middle and only the PLAY button. */
@Composable
private fun HomeTab(gun: WeaponSpec, modifier: Modifier, onPlay: () -> Unit) {
    Box(modifier) {
        WeaponViewer(gun, Modifier.fillMaxSize().padding(horizontal = 60.dp, vertical = 24.dp))
        Heading(gun.name, 28, Modifier.align(Alignment.TopStart))
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(gun.weaponClass, color = NeonCyan, fontFamily = ChakraPetchFamily, fontSize = 12.sp)
            Heading(gun.code, 18)
        }
        Button(
            onClick = onPlay, shape = Shape,
            colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald, contentColor = Navy),
            modifier = Modifier.align(Alignment.BottomEnd).width(220.dp).height(58.dp)
        ) { Text("PLAY", fontSize = 24.sp, fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic) }
    }
}

/** Armory: preview, stats and the row of weapons to pick from. */
@Composable
private fun WeaponTab(
    guns: List<WeaponSpec>,
    index: Int,
    modifier: Modifier,
    onSelect: (Int) -> Unit
) {
    val gun = guns[index]
    Column(modifier) {
        Row(Modifier.weight(1f)) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                WeaponViewer(gun, Modifier.fillMaxSize())
                Heading(gun.name, 22)
            }
            Column(
                Modifier.width(210.dp).fillMaxHeight().verticalScroll(rememberScrollState())
                    .background(Color(0x33000000), Shape).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Stat("DAMAGE", "${gun.damagePoints}", gun.damagePoints / 60f)
                Stat("FIRE RATE", "${60000 / gun.fireRateMs} RPM", 60000f / gun.fireRateMs / 600f)
                Stat("MAG", "${gun.magazineSize}", gun.magazineSize / 30f)
                Stat("RELOAD", "${gun.reloadTimeMs / 1000f} S", 1f - gun.reloadTimeMs / 3200f)
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            itemsIndexed(guns) { i, item ->
                val selected = i == index
                Column(
                    Modifier.width(130.dp).clip(Shape)
                        .background(if (selected) Color(0xFF0E8F6A) else Panel)
                        .border(2.dp, if (selected) SignalEmerald else Color.Transparent, Shape)
                        .clickable { onSelect(i) }
                        .padding(6.dp)
                ) {
                    Box(Modifier.fillMaxWidth().height(48.dp)) {
                        Image(painterResource(item.imageRes), null, Modifier.fillMaxSize())
                        if (selected) Icon(
                            Icons.Filled.CheckCircle, "Selected", tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(item.name, color = Color.White, fontFamily = OrbitronFamily, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, fill: Float) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color(0xFFAFC0F0), fontSize = 11.sp)
            Text(value, color = Color.White, fontSize = 11.sp)
        }
        LinearProgressIndicator(
            progress = { fill.coerceIn(0.08f, 1f) },
            modifier = Modifier.fillMaxWidth().height(5.dp),
            color = NeonCyan,
            trackColor = Panel
        )
    }
}

@Composable
private fun ModeChooser(
    username: String,
    usernameError: Boolean,
    onUsernameChange: (String) -> Unit,
    onRandomizeUsername: () -> Unit,
    onBack: () -> Unit,
    onSolo: () -> Unit,
    onFreeForAll: () -> Unit,
    modifier: Modifier
) {
    var teamsSoon by remember { mutableStateOf(false) }
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
            }
            Heading("CHOOSE MODE", 20)
            Spacer(Modifier.weight(1f))
            OutlinedTextField(
                value = username,
                onValueChange = onUsernameChange,
                singleLine = true,
                isError = usernameError,
                textStyle = TextStyle(color = Color.White),
                placeholder = { Text("Guest name", color = Color.LightGray) },
                modifier = Modifier.width(170.dp)
            )
            TextButton(onClick = onRandomizeUsername) { Text("NEW", color = NeonCyan) }
        }
        Row(
            Modifier.weight(1f).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val card = Modifier.weight(1f).fillMaxHeight()
            ModeCard("SOLO", listOf(Color(0xFFFF9D2E), Color(0xFFE0382B)), card, onSolo) { DroneArt() }
            ModeCard("FREE FOR ALL", listOf(Color(0xFFFF4FB0), Color(0xFF6A1B9A)), card, onFreeForAll) {
                listOf(35f, -35f).forEach {
                    Image(painterResource(R.drawable.icon_ak), null, Modifier.fillMaxSize().rotate(it))
                }
            }
            ModeCard(
                if (teamsSoon) "TEAMS • JALD" else "TEAMS",
                listOf(Color(0xFF2456F0), Color(0xFF101C6B)), card, { teamsSoon = true }
            ) { Icon(Icons.Filled.Groups, null, tint = NeonCyan, modifier = Modifier.size(96.dp)) }
        }
    }
}

@Composable
private fun ModeCard(
    title: String,
    colors: List<Color>,
    modifier: Modifier,
    onClick: () -> Unit,
    art: @Composable BoxScope.() -> Unit
) {
    Column(
        modifier.clip(Shape).background(Brush.verticalGradient(colors)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center, content = art)
        Heading(title, 16, Modifier.padding(10.dp))
    }
}

/** Simple drawing of an enemy drone for the Solo card. */
@Composable
private fun DroneArt() {
    Canvas(Modifier.fillMaxSize()) {
        val u = size.minDimension / 10f
        fun at(x: Float, y: Float) = Offset(center.x + x * u, center.y + y * u)
        listOf(-1f, 1f).forEach { side ->
            drawLine(Navy, at(0f, 0f), at(3.4f * side, -1.2f), 0.5f * u)
            drawOval(Navy, at(3.4f * side - 1.4f, -1.8f), androidx.compose.ui.geometry.Size(2.8f * u, 0.6f * u))
        }
        val body = Path().apply {
            val points = listOf(at(-2f, -0.6f), at(2f, -0.6f), at(1.2f, 1.4f), at(-1.2f, 1.4f))
            moveTo(points[0].x, points[0].y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
            close()
        }
        drawPath(body, Navy)
        drawCircle(Color(0xFFFF4D61), 0.55f * u, at(0f, 0.3f))
    }
}
