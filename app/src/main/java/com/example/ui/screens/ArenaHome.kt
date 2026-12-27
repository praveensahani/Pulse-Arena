package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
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
private val Tabs = listOf("HOME", "WEAPON", "ITEMS", "STORE")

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
            // Top bar: tabs in the middle, settings on the right
            Box(Modifier.fillMaxWidth().height(48.dp)) {
                com.example.ui.components.ProfileChip(Modifier.align(Alignment.CenterStart))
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
                    onBack = goHome, onSolo = onSoloClick, onFreeForAll = onPlayClick, modifier = body
                )
                tab == 0 -> HomeTab(gun, body) { choosingMode = true }
                tab == 2 -> ItemsTab(body)
                tab == 1 -> WeaponTab(guns, index, body) {
                    com.example.audio.GunSounds.tick()
                    onWeaponSelected(it)
                }
                else -> Box(body, contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Heading("STORE", 28)
                        Text("Coming soon", color = Color.White, fontFamily = ChakraPetchFamily)
                    }
                }
            }
        }
    }
    if (settings) SettingsDialog {
        settings = false
        onUsernameChange(com.example.ui.components.GameSettings.playerName)
    }
}

@Composable
private fun Heading(text: String, size: Int, modifier: Modifier = Modifier, color: Color = Color.White) {
    Text(
        text, modifier, color = color, fontSize = size.sp,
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
        Row(Modifier.fillMaxSize().padding(horizontal = 40.dp)) {
            WeaponViewer(gun, Modifier.weight(1f).fillMaxHeight())
            com.example.ui.components.Creatures.find(com.example.ui.components.GameSettings.creature)?.let {
                com.example.ui.components.CreatureViewer(it, Modifier.weight(0.6f).fillMaxHeight().padding(bottom = 64.dp))
            }
            com.example.ui.components.Creatures.findPet(com.example.ui.components.GameSettings.pet)?.let {
                com.example.ui.components.CreatureViewer(it, Modifier.weight(0.4f).fillMaxHeight(0.6f).align(Alignment.Bottom).padding(bottom = 64.dp))
            }
        }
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

/** Items: creatures and pets. Turn one round, tap a picture to use it. */
@Composable
private fun ItemsTab(modifier: Modifier) {
    val settings = com.example.ui.components.GameSettings
    val items = com.example.ui.components.Creatures
    var pets by rememberSaveable { mutableStateOf(false) }
    val list = if (pets) items.pets else items.all
    val id = if (pets) settings.pet else settings.creature
    val chosen = list.firstOrNull { it.id == id }
    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            chosen?.let { com.example.ui.components.CreatureViewer(it, Modifier.fillMaxSize()) }
            Heading(chosen?.name ?: if (pets) "NO PET" else "NO CREATURE", 24)
            Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("CREATURES", "PETS").forEachIndexed { i, label ->
                    Text(
                        label, color = if (pets == (i == 1)) NeonCyan else Color.White, fontSize = 14.sp,
                        fontFamily = OrbitronFamily, modifier = Modifier.clickable { pets = i == 1 }.padding(8.dp)
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf(null) + list).forEach { item ->
                Box(
                    Modifier.size(72.dp)
                        .background(if (item?.id == chosen?.id) SignalEmerald.copy(alpha = 0.5f) else Panel, Shape)
                        .clickable {
                            if (pets) settings.pet = item?.id.orEmpty() else settings.creature = item?.id.orEmpty()
                            settings.save()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (item == null) Text("NONE", color = Color.White, fontSize = 12.sp)
                    else Image(painterResource(item.picture), item.name, Modifier.fillMaxSize())
                }
            }
        }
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
private fun ModeChooser(onBack: () -> Unit, onSolo: () -> Unit, onFreeForAll: () -> Unit, modifier: Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
            }
            Heading("CHOOSE ", 20)
            Heading("MODE", 20, color = NeonCyan)
        }
        Row(Modifier.weight(1f).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ModeCard(R.drawable.mode_solo, "Solo drone mode", Modifier.weight(1f), onSolo)
            ModeCard(R.drawable.mode_ffa, "Free for all", Modifier.weight(1f), onFreeForAll)
            TeamsCard(Modifier.weight(2f).fillMaxHeight())
        }
    }
}

/** Team play is not built yet, so its two buttons stay off. */
@Composable
private fun TeamsCard(modifier: Modifier) {
    Column(
        modifier.background(Panel, Shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Heading("TEAMS", 24)
        Text("Coming soon", color = NeonCyan, fontFamily = ChakraPetchFamily)
        listOf("CREATE ROOM", "JOIN ROOM").forEach {
            Button(onClick = {}, enabled = false, shape = Shape, modifier = Modifier.fillMaxWidth()) {
                Text(it, fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic)
            }
        }
    }
}

@Composable
private fun ModeCard(@DrawableRes art: Int, label: String, modifier: Modifier, onClick: () -> Unit) {
    Image(
        painterResource(art), label,
        modifier.fillMaxHeight().clickable(onClick = onClick),
        contentScale = ContentScale.Fit
    )
}
