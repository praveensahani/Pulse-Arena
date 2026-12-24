package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.camera.AppearanceStore
import com.example.model.SquadMember
import kotlinx.coroutines.delay

@Composable
fun LoadingScreen(onDone: () -> Unit) {
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (progress < 1f) {
            delay(40)
            progress += 0.02f
        }
        onDone()
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Image(
            painterResource(R.drawable.ic_launcher_pulse_1798029313147), null,
            Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.6f
        )
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("PULSE ARENA", color = Color.White, fontSize = 30.sp)
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text("Loading ${(progress * 100).toInt().coerceAtMost(100)}%", color = Color.White)
        }
    }
}

/** Lobby button plus "how many players have scanned" counter. */
@Composable
fun ScanLobbyButton(squad: List<SquadMember>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (squad.none { it.isLocal }) return
    AppearanceStore.version // redraw when scans arrive
    val done = squad.count { AppearanceStore.get(it.id) != null }
    Button(onClick = onClick, modifier = modifier) { Text("Apna scan karein ($done/${squad.size})") }
}
