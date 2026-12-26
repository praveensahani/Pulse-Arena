package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nearby.OnlineStatus

private val Gold = Color(0xFFFFD21F)

fun pingColor(ping: Int) = when {
    ping < 0 -> Color.Gray
    ping < 120 -> Color(0xFF2EE66B)
    ping < 250 -> Gold
    else -> Color(0xFFFF5263)
}

/** Internet play: one player creates a room code, friends type it to join. */
@Composable
fun OnlinePanel(onStart: (host: Boolean, room: String) -> Unit) {
    var code by remember { mutableStateOf("") }
    val context = LocalContext.current
    val room = OnlineStatus.room
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            .background(Color(0xFF121C30), RoundedCornerShape(14.dp)).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (room.isNotEmpty()) {
            val ping = OnlineStatus.ping
            Text(
                if (ping < 0) "Server se jud rahe hain…" else "ONLINE  •  $ping ms",
                color = pingColor(ping)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(room, color = Gold, fontSize = 26.sp, letterSpacing = 4.sp)
                Spacer(Modifier.width(12.dp))
                Button(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "Pulse Arena room code: $room")
                    context.startActivity(Intent.createChooser(send, "Code bhejein"))
                }) { Text("Share") }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { text -> code = text.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(8) },
                    placeholder = { Text("Room code", color = Color.Gray) },
                    textStyle = TextStyle(color = Color.White),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = { onStart(false, code) }, enabled = code.length >= 4) { Text("Join") }
            }
            TextButton(onClick = {
                val letters = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
                onStart(true, (1..6).map { letters.random() }.joinToString(""))
            }) { Text("+ Naya online room banayein", color = Gold) }
        }
    }
}
