package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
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
private val XpNeeded = listOf(250, 500, 1000, 2000, 5000, 10000, 25000)
private val XpByRank = listOf(125, 100, 75, 50, 35, 25)
private val CoinsByRank = listOf(6, 4, 3, 2, 1, 1)
private val Night = Color(0xFF0B1B52)

/** Level, XP into that level, and XP the level needs (0 at the last level). */
internal fun levelOf(total: Int): Triple<Int, Int, Int> {
    var left = total
    XpNeeded.forEachIndexed { i, need ->
        if (left < need) return Triple(i + 1, left, need)
        left -= need
    }
    return Triple(8, 0, 0)
}

private fun Context.progress() = getSharedPreferences("progress", Context.MODE_PRIVATE)

private val RankNames = listOf(
    "BRONZE", "SILVER", "GOLD", "PLATINUM", "DIAMOND", "MASTER", "ELITE MASTER", "GRAND MASTER"
)
/** Where each badge picture has its ribbon, as a fraction of its height. */
private val Ribbon = listOf(0.74f, 0.74f, 0.74f, 0.75f, 0.75f, 0.83f, 0.76f, 0.775f)
private val BadgeArt = listOf(
    R.drawable.rank_1, R.drawable.rank_2, R.drawable.rank_3, R.drawable.rank_4,
    R.drawable.rank_5, R.drawable.rank_6, R.drawable.rank_7, R.drawable.rank_8
)

/** A rank badge; large ones carry the rank name on the ribbon. */
@Composable
fun Badge(level: Int, size: Dp) {
    val i = level.coerceIn(1, 8) - 1
    Box(Modifier.size(size), contentAlignment = Alignment.TopCenter) {
        Image(painterResource(BadgeArt[i]), RankNames[i], Modifier.fillMaxSize())
        if (size >= 90.dp) Text(
            RankNames[i], color = Color.White, fontWeight = FontWeight.Black, maxLines = 1,
            fontSize = (size.value * 0.062f).sp,
            style = TextStyle(shadow = Shadow(Color.Black, blurRadius = 6f)),
            modifier = Modifier.offset(y = size * (Ribbon[i] - 0.05f))
        )
    }
}

@Composable
private fun Coins(amount: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.p_coin), "P coins", Modifier.size(28.dp))
        Text(" $amount", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

/** The player's badge on the home screen; tap to open the Rank tab. */
@Composable
fun HomeBadge(modifier: Modifier, onClick: () -> Unit) {
    Row(modifier.clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Badge(GameSettings.level, 46.dp)
        Text(" " + RankNames[GameSettings.level - 1], color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Coin balance with a plus button that opens the Store. */
@Composable
fun CoinChip(onStore: () -> Unit) {
    val coins = LocalContext.current.progress().getInt("coins", 0)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Coins("$coins")
        Text(
            "+", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black,
            modifier = Modifier.clickable(onClick = onStore).padding(horizontal = 10.dp)
        )
    }
}

/** All eight ranks in one line, with what the next one still needs. */
@Composable
fun RankTab(modifier: Modifier) {
    val (level, into, need) = levelOf(LocalContext.current.progress().getInt("xp", 0))
    val list = rememberLazyListState((level - 2).coerceAtLeast(0))
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("YOUR RANK: ${RankNames[level - 1]}", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
        Text(
            if (need == 0) "Highest rank reached" else "${need - into} XP more for ${RankNames[level]}  ($into/$need)",
            color = Color.White, fontSize = 13.sp
        )
        LinearProgressIndicator(
            progress = { if (need == 0) 1f else into.toFloat() / need },
            modifier = Modifier.padding(6.dp).width(280.dp).height(8.dp)
        )
        LazyRow(
            Modifier.weight(1f).fillMaxWidth(), state = list,
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            items(8) { i ->
                Column(
                    Modifier.background(if (i + 1 == level) Color(0x553E7BFF) else Color.Transparent).padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.alpha(if (i < level) 1f else 0.4f)) { Badge(i + 1, 130.dp) }
                    Text("RANK ${i + 1} · ${RankNames[i]}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(if (i == 0) "Start" else "${XpNeeded[i - 1]} XP from ${RankNames[i - 1]}", color = Color.White, fontSize = 11.sp)
                }
            }
        }
    }
}

/** Podium for 5 seconds (or until Continue), then this player's rewards. */
@Composable
fun ResultScreens(ranked: List<SquadMember>, onPlayAgain: () -> Unit, onHome: () -> Unit) {
    val context = LocalContext.current
    // In team mode every winner is paid as first and every loser as fourth.
    val winners = Teams.of(ranked.firstOrNull()?.weaponId)
    val mine = if (winners.isEmpty()) ranked.indexOfFirst { it.isLocal }.coerceIn(0, 5)
        else if (Teams.of(ranked.firstOrNull { it.isLocal }?.weaponId) == winners) 0 else 3
    var rewards by remember { mutableStateOf(false) }
    var total by remember { mutableIntStateOf(context.progress().getInt("xp", 0)) }
    LaunchedEffect(Unit) {
        // Paid once per match, saved at once.
        if (!KillFeed.paid) {
            KillFeed.paid = true
            val saved = context.progress()
            total = saved.getInt("xp", 0) + XpByRank[mine]
            GameSettings.level = levelOf(total).first
            saved.edit().putInt("xp", total).putInt("coins", saved.getInt("coins", 0) + CoinsByRank[mine]).apply()
        }
        delay(5000)
        rewards = true
    }
    Column(
        Modifier.fillMaxSize().background(Night).clickable(enabled = false) {}.safeDrawingPadding().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(if (mine == 0) "VICTORY" else if (winners.isNotEmpty()) "DEFEAT" else "RANK ${mine + 1}", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black)
        if (!rewards && winners.isNotEmpty()) {
            Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                listOf(true, false).forEach { won ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (won) "WINNER TEAM" else "LOSE TEAM", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                        ranked.filter { (Teams.of(it.weaponId) == winners) == won }.forEach { p ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(painterResource(WeaponCatalog.findById(p.weaponId).imageRes), null, Modifier.size(90.dp, 56.dp))
                                Text(if (p.isLocal) "${p.username} (YOU)" else p.username, color = Color.White, fontSize = 15.sp)
                            }
                        }
                    }
                }
            }
            Button(onClick = { rewards = true }) { Text("CONTINUE") }
        } else if (!rewards) {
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
