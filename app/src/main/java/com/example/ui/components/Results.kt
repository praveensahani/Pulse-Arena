package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.model.SquadMember
import com.example.model.WeaponCatalog
import com.example.nearby.KillFeed
import kotlinx.coroutines.delay

/** XP needed to leave levels 1 to 7. Level 8 is the last. */
private val XpNeeded = listOf(250, 500, 1000, 2000, 5000, 10000, 10000)
private val XpByRank = listOf(125, 100, 75, 50, 35, 25)
private val CoinsByRank = listOf(6, 4, 3, 2, 1, 1)
private val BadgeColors = listOf(
    0xFF8D6E63, 0xFF90A4AE, 0xFFFFB300, 0xFF26A69A, 0xFF29B6F6, 0xFF7E57C2, 0xFFE53935, 0xFFFF4081
)
private val Night = Color(0xFF0B1B52)

/** Level, XP into that level, and XP the level needs (0 at the last level). */
private fun levelOf(total: Int): Triple<Int, Int, Int> {
    var left = total
    XpNeeded.forEachIndexed { i, need ->
        if (left < need) return Triple(i + 1, left, need)
        left -= need
    }
    return Triple(8, 0, 0)
}

private fun Context.progress() = getSharedPreferences("progress", Context.MODE_PRIVATE)

@Composable
private fun Badge(level: Int, size: Dp) {
    val shape = CutCornerShape(30)
    Box(
        Modifier.size(size).background(Color(BadgeColors[level - 1]), shape).border(2.dp, Color.White, shape),
        contentAlignment = Alignment.Center
    ) { Text("$level", color = Color.White, fontSize = (size.value * 0.45f).sp, fontWeight = FontWeight.Black) }
}

@Composable
private fun Coins(amount: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.p_coin), "P coins", Modifier.size(28.dp))
        Text(" $amount", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

/** Badge and coins on the home screen; tap to see all eight badges. */
@Composable
fun ProfileChip(modifier: Modifier) {
    val saved = LocalContext.current.progress()
    val level = levelOf(saved.getInt("xp", 0)).first
    var all by remember { mutableStateOf(false) }
    Row(
        modifier.clickable { all = true },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Badge(level, 32.dp)
        Coins("${saved.getInt("coins", 0)}")
    }
    if (all) Dialog(onDismissRequest = { all = false }) {
        Column(Modifier.background(Night).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("BADGES", color = Color.White, fontWeight = FontWeight.Bold)
            (1..8).chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { Box(Modifier.alpha(if (it <= level) 1f else 0.3f)) { Badge(it, 48.dp) } }
                }
            }
        }
    }
}

/** Podium for 5 seconds (or until Continue), then this player's rewards. */
@Composable
fun ResultScreens(ranked: List<SquadMember>, onPlayAgain: () -> Unit, onHome: () -> Unit) {
    val context = LocalContext.current
    val mine = ranked.indexOfFirst { it.isLocal }.coerceIn(0, 5)
    var rewards by remember { mutableStateOf(false) }
    var total by remember { mutableIntStateOf(context.progress().getInt("xp", 0)) }
    LaunchedEffect(Unit) {
        // Paid once per match, saved at once.
        if (!KillFeed.paid) {
            KillFeed.paid = true
            val saved = context.progress()
            total = saved.getInt("xp", 0) + XpByRank[mine]
            saved.edit().putInt("xp", total).putInt("coins", saved.getInt("coins", 0) + CoinsByRank[mine]).apply()
        }
        delay(5000)
        rewards = true
    }
    Column(
        Modifier.fillMaxSize().background(Night).clickable(enabled = false) {}.safeDrawingPadding().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(if (mine == 0) "VICTORY" else "RANK ${mine + 1}", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black)
        if (!rewards) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val height = maxHeight
                Row(Modifier.fillMaxSize(), Arrangement.spacedBy(6.dp), Alignment.Bottom) {
                    // Winner in the middle, lower ranks further out and smaller.
                    listOf(5, 3, 1, 0, 2, 4).filter { it < ranked.size }.forEach { i ->
                        val player = ranked[i]
                        val scale = 1f - i * 0.1f
                        Column(Modifier.weight(scale), horizontalAlignment = Alignment.CenterHorizontally) {
                            Image(
                                painterResource(WeaponCatalog.findById(player.weaponId).imageRes), null,
                                Modifier.fillMaxWidth().height(height * 0.3f * scale)
                            )
                            Text(player.username, color = Color.White, fontSize = 13.sp, maxLines = 1)
                            if (player.isLocal) Text("YOU", color = Color(0xFF00E676), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Box(
                                Modifier.fillMaxWidth().height(height * 0.4f * scale)
                                    .background(if (i == 0) Color(0xFF2962FF) else Color(0xFF1E3A6E)),
                                contentAlignment = Alignment.Center
                            ) { Text("${i + 1}", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black) }
                        }
                    }
                }
            }
            Button(onClick = { rewards = true }) { Text("CONTINUE") }
        } else {
            val (level, into, need) = levelOf(total)
            val accuracy = if (KillFeed.shots == 0) 0 else KillFeed.hits * 100 / KillFeed.shots
            Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(24.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    ranked.getOrNull(mine)?.let {
                        Image(
                            painterResource(WeaponCatalog.findById(it.weaponId).imageRes), null,
                            Modifier.fillMaxWidth().weight(1f, fill = false).height(160.dp)
                        )
                    }
                    Text(
                        "KILLS ${KillFeed.myKills}   RANK ${mine + 1}   ACCURACY $accuracy%",
                        color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Coins("+${CoinsByRank[mine]}")
                    Text("+${XpByRank[mine]} XP", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Badge(level, 36.dp)
                        LinearProgressIndicator(
                            progress = { if (need == 0) 1f else into.toFloat() / need },
                            modifier = Modifier.weight(1f).height(10.dp)
                        )
                        Text(if (need == 0) "MAX" else "$into/$need", color = Color.White, fontSize = 12.sp)
                    }
                }
            }
            Row(Modifier.align(Alignment.End), Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onHome) { Text("HOME", color = Color.White) }
                Button(onClick = onPlayAgain) { Text("PLAY AGAIN") }
            }
        }
    }
}
