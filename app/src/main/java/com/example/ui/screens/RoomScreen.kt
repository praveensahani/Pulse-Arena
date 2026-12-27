package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.LobbyRole
import com.example.model.LobbyUiState
import com.example.model.SquadMember
import com.example.model.WeaponCatalog
import com.example.nearby.MAX_ROOM_PLAYERS
import com.example.nearby.OnlineStatus
import com.example.ui.components.pingColor
import com.example.ui.theme.ChakraPetchFamily
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.SignalEmerald

private val Navy = Color(0xFF07123F)
private val Panel = Color(0x26FFFFFF)
private val Shape = RoundedCornerShape(8.dp)

/** Free For All: create or join a room by code, then wait for the host to start. */
@Composable
fun RoomScreen(
    lobby: LobbyUiState,
    onCreate: (String) -> Unit,
    onJoin: (String) -> Unit,
    onLeave: () -> Unit,
    onStart: () -> Unit,
    onScan: () -> Unit,
    onBack: () -> Unit,
    onDismissError: () -> Unit
) {
    val inRoom = lobby.role != LobbyRole.IDLE
    val back = if (inRoom) onLeave else onBack
    BackHandler(onBack = back)

    Surface(Modifier.fillMaxSize(), color = Navy, contentColor = Color.White) {
        Column(
            Modifier.fillMaxSize()
                .background(Brush.linearGradient(listOf(Color(0xFF0B2FD6), Color(0xFF0A1F99), Navy)))
                .safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = back) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                }
                Title("FREE FOR ALL", 18)
                Spacer(Modifier.weight(1f))
                if (inRoom) {
                    val ping = OnlineStatus.ping
                    Text(
                        if (ping < 0) "Jud rahe hain…" else "$ping ms",
                        color = pingColor(ping), fontSize = 12.sp
                    )
                }
            }
            lobby.errorText?.let {
                Text(
                    "$it  ✕",
                    Modifier.align(Alignment.CenterHorizontally).clickable(onClick = onDismissError).padding(4.dp),
                    color = Color(0xFFFFB4B4), fontFamily = ChakraPetchFamily
                )
            }
            if (inRoom) Room(lobby, onStart, onScan) else CreateOrJoin(onCreate, onJoin)
        }
    }
}

@Composable
private fun Title(text: String, size: Int, color: Color = Color.White) {
    Text(text, color = color, fontSize = size.sp, fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic)
}

@Composable
private fun ColumnScope.CreateOrJoin(onCreate: (String) -> Unit, onJoin: (String) -> Unit) {
    var joining by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf("") }

    Column(
        Modifier.weight(1f).align(Alignment.CenterHorizontally).width(320.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BigButton("CREATE ROOM", SignalEmerald, Navy) {
            val letters = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            onCreate((1..6).map { letters.random() }.joinToString(""))
        }
        BigButton("JOIN ROOM", Color(0xFF1B2F66), Color.White) { joining = true }
        if (joining) {
            OutlinedTextField(
                value = code,
                onValueChange = { text ->
                    code = text.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(8)
                },
                placeholder = { Text("Enter Code", color = Color.LightGray) },
                textStyle = TextStyle(color = Color.White, fontSize = 20.sp, letterSpacing = 4.sp),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            BigButton("JOIN", NeonCyan, Navy, enabled = code.length >= 4) { onJoin(code) }
        }
    }
}

@Composable
private fun BigButton(
    text: String,
    container: Color,
    content: Color,
    enabled: Boolean = true,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onClick: () -> Unit
) {
    Button(
        onClick = onClick, enabled = enabled, shape = Shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = container, contentColor = content,
            disabledContainerColor = Color(0xFF16306E), disabledContentColor = Color(0xFF7F93C8)
        ),
        modifier = modifier.height(50.dp)
    ) { Text(text, fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic) }
}

@Composable
private fun ColumnScope.Room(lobby: LobbyUiState, onStart: () -> Unit, onScan: () -> Unit) {
    val context = LocalContext.current
    val isHost = lobby.role == LobbyRole.HOST
    val players = lobby.connectedSquad

    Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        Text("CODE  ", fontFamily = ChakraPetchFamily)
        Title(OnlineStatus.room, 28, NeonCyan)
        IconButton(onClick = {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "Pulse Arena room code: ${OnlineStatus.room}")
            context.startActivity(Intent.createChooser(send, "Code bhejein"))
        }) { Icon(Icons.Filled.Share, "Share code", tint = Color.White) }
    }

    Row(
        Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        repeat(MAX_ROOM_PLAYERS) { i ->
            Slot(i + 1, players.getOrNull(i), Modifier.weight(1f).fillMaxHeight())
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (players.isNotEmpty()) {
            OutlinedButton(onClick = onScan) { Text("Apna scan", color = Color.White) }
        }
        Text(
            "${players.size}/$MAX_ROOM_PLAYERS players",
            Modifier.weight(1f), fontFamily = ChakraPetchFamily
        )
        if (isHost) {
            BigButton(
                if (players.size < 2) "2 PLAYERS CHAHIYE" else "START",
                SignalEmerald, Navy, enabled = players.size >= 2,
                modifier = Modifier.width(240.dp), onClick = onStart
            )
        } else {
            Text(
                if (players.isEmpty()) "Room dhoondh rahe hain…" else "Host ke START ka wait karein",
                fontFamily = ChakraPetchFamily
            )
        }
    }
}

/** One of the six places: player number, name, gun and Host/Player tag. */
@Composable
private fun Slot(number: Int, player: SquadMember?, modifier: Modifier) {
    Column(
        modifier.clip(Shape).background(Panel)
            .border(
                if (player?.isLocal == true) 2.dp else 1.dp,
                if (player?.isLocal == true) NeonCyan else Color(0x55FFFFFF), Shape
            )
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text("PLAYER $number", fontSize = 9.sp, fontFamily = OrbitronFamily, maxLines = 1)
        if (player == null) {
            Icon(Icons.Filled.Add, "Empty", tint = NeonCyan)
            Spacer(Modifier.height(12.dp))
        } else {
            val gun = WeaponCatalog.findById(player.weaponId)
            Text(
                player.username, fontFamily = ChakraPetchFamily, fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(gun.imageRes), gun.name, Modifier.fillMaxWidth().height(50.dp))
                Text(gun.name, fontSize = 9.sp, maxLines = 1)
            }
            Text(
                if (player.isHost) "HOST" else "PLAYER",
                color = if (player.isHost) Color(0xFFFF9A7A) else SignalEmerald,
                fontSize = 11.sp, fontFamily = OrbitronFamily
            )
        }
    }
}
