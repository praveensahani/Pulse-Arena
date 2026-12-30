package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.SquadMember
import com.example.model.WeaponCatalog
import com.example.ui.components.Badge
import com.example.ui.components.GameSettings
import com.example.ui.components.Teams

/** Three blue cards against three red ones. */
@Composable
fun ColumnScope.TeamRoom(
    players: List<SquadMember>, isHost: Boolean, onStart: () -> Unit, onScan: () -> Unit,
    onGun: (Int) -> Unit, onInvite: () -> Unit
) {
    val a = players.filter { Teams.of(it.weaponId) == "A" }
    val b = players.filter { Teams.of(it.weaponId) == "B" }
    val mine = GameSettings.team
    fun join(team: String) { GameSettings.team = team; onGun(0) }
    // A guest without a side, or fourth on a full side, moves over.
    LaunchedEffect(players) {
        if (mine.isEmpty()) join(if (a.size <= b.size) "A" else "B")
        else if ((if (mine == "A") a else b).indexOfFirst { it.isLocal } >= 3) join(if (mine == "A") "B" else "A")
    }
    Row(Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(6.dp)) {
        listOf("A" to a, "B" to b).forEach { (team, list) ->
            repeat(3) { i ->
                val p = list.getOrNull(i)
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    val w = minOf(maxWidth, maxHeight * 0.69f)
                    val h = w / 0.69f
                    Box(Modifier.size(w, h).clickable(enabled = p == null) { if (team == mine) onInvite() else join(team) }) {
                        Image(painterResource(if (team == "A") R.drawable.team_blue else R.drawable.team_red), null, Modifier.fillMaxSize())
                        fun area(top: Float, height: Float) = Modifier.offset(y = h * top).fillMaxWidth().height(h * height)
                        Box(area(0.04f, 0.13f), Alignment.Center) { Label("0${i + 1}", (w.value * 0.16f)) }
                        if (p == null) {
                            Box(area(0.56f, 0.2f), Alignment.Center) { Label(if (team == mine) "+" else "SWITCH", w.value * 0.13f) }
                        } else {
                            Image(painterResource(WeaponCatalog.findById(p.weaponId).imageRes), null, area(0.25f, 0.22f).padding(horizontal = w * 0.08f))
                            Column(area(0.54f, 0.23f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Badge(p.weaponId.split('~').getOrNull(1)?.toIntOrNull() ?: 1, w * 0.26f)
                                Label(p.username, w.value * 0.11f)
                            }
                            Box(area(0.835f, 0.11f), Alignment.Center) { Label(if (p.isHost) "HOST" else "READY", w.value * 0.11f) }
                            if (p.isLocal) Row(area(0.38f, 0.14f), Arrangement.SpaceBetween) {
                                listOf(-1 to " ‹ ", 1 to " › ").forEach { (step, arrow) ->
                                    Text(arrow, Modifier.clickable { onGun(step) }, color = Color.White, fontSize = (w.value * 0.2f).sp)
                                }
                            }
                        }
                    }
                }
            }
            if (team == "A") Box(Modifier.fillMaxHeight(), Alignment.Center) { Label("VS", 20f) }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = onScan) { Text("Scan yourself", color = Color.White) }
        Spacer(Modifier.weight(1f))
        val ready = a.size in 1..3 && b.size in 1..3
        if (isHost) Button(onClick = onStart, enabled = ready) { Text(if (ready) "PLAY ${a.size} VS ${b.size}" else "BOTH TEAMS NEED PLAYERS") }
        else Text("Waiting for the host to press PLAY", color = Color.White)
    }
}

@Composable
private fun Label(text: String, size: Float) =
    Text(text, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Black, maxLines = 1)

/** One code and QR for each side. */
@Composable
fun TeamInvite(room: String, onClose: () -> Unit) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Row(Modifier.background(Color(0xFF0B1B52)).padding(16.dp), Arrangement.spacedBy(32.dp)) {
            listOf("A" to "BLUE TEAM", "B" to "RED TEAM").forEach { (team, name) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Label(name, 16f)
                    val qr = remember(room) { qrBitmap("PULSEARENA:$room$team").asImageBitmap() }
                    Image(qr, name, Modifier.padding(6.dp).size(140.dp))
                    Label(room + team, 26f)
                    Button(onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, "Join $name in Pulse Arena! Code: $room$team")
                        context.startActivity(Intent.createChooser(send, "Share code"))
                    }) { Text("SHARE") }
                }
            }
        }
    }
}
