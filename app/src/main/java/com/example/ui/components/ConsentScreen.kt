package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ChakraPetchFamily
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.OrbitronFamily

private val Blue = Color(0xFF0B2FD6)
private val Navy = Color(0xFF07123F)

/** Remembers that the player accepted the Terms. Raise VERSION when the Terms change. */
object Consent {
    private const val VERSION = 2
    private fun prefs(context: Context) = context.getSharedPreferences("consent", Context.MODE_PRIVATE)

    fun isAccepted(context: Context) = prefs(context).getInt("version", 0) >= VERSION

    fun accept(context: Context, under18: Boolean) {
        prefs(context).edit().putInt("version", VERSION).putBoolean("under18", under18).apply()
    }
}

/** First launch screen: safety warnings, age, agreement, then Let's Go. */
@Composable
fun ConsentScreen(onAccepted: () -> Unit) {
    val context = LocalContext.current
    var age by rememberSaveable { mutableIntStateOf(0) } // 0 = not chosen, 1 = under 18, 2 = 18+
    var agreed by rememberSaveable { mutableStateOf(false) }
    var document by rememberSaveable { mutableIntStateOf(0) } // 0 = closed, 1 = terms, 2 = privacy
    val ready = age != 0 && agreed

    Surface(Modifier.fillMaxSize(), color = Navy, contentColor = Color.White) {
        Row(
            Modifier.fillMaxSize().drawBehind {
                // Blue left panel with a slanted cyan edge.
                val top = size.width * 0.62f
                val bottom = size.width * 0.54f
                val panel = androidx.compose.ui.graphics.Path().apply {
                    moveTo(0f, 0f)
                    lineTo(top, 0f)
                    lineTo(bottom, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(panel, Brush.linearGradient(listOf(Blue, Color(0xFF0A1F99))))
                drawLine(NeonCyan, Offset(top, 0f), Offset(bottom, size.height), 3.dp.toPx())
            }.safeDrawingPadding()
        ) {
            Column(
                Modifier.weight(0.54f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column {
                    Title("BEFORE", Color.White)
                    Title("YOU PLAY", NeonCyan)
                }
                Warning(Icons.Outlined.WarningAmber, "Flashing lights may cause seizures.")
                Warning(Icons.Outlined.FavoriteBorder, "Feel unwell? Stop and get help.")
                Warning(Icons.Outlined.PanTool, "Clear space. Never while driving.")
            }
            Spacer(Modifier.weight(0.08f))
            Column(
                Modifier.weight(0.38f).fillMaxHeight().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("YOUR AGE", fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic, fontSize = 18.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AgeButton("UNDER 18", age == 1, Modifier.weight(1f)) { age = 1 }
                    AgeButton("18+", age == 2, Modifier.weight(1f)) { age = 2 }
                }
                Row(
                    Modifier.fillMaxWidth().toggleable(agreed, role = Role.Checkbox) { agreed = it }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = agreed,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(
                            checkedColor = NeonCyan, uncheckedColor = Color.White, checkmarkColor = Navy
                        )
                    )
                    Text(
                        if (age == 1) "My parent or guardian allows me to play, and I agree to the Terms & Privacy Policy"
                        else "I agree to the Terms & Privacy Policy",
                        Modifier.padding(start = 10.dp), fontSize = 13.sp
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { document = 1 }) { Text("TERMS ›", color = NeonCyan) }
                    TextButton(onClick = { document = 2 }) { Text("PRIVACY POLICY ›", color = NeonCyan) }
                }
                Button(
                    onClick = {
                        Consent.accept(context, age == 1)
                        onAccepted()
                    },
                    enabled = ready,
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonCyan, contentColor = Navy,
                        disabledContainerColor = Color(0xFF16306E), disabledContentColor = Color(0xFF7F93C8)
                    ),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("LET'S GO", fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic)
                }
            }
        }
    }

    if (document != 0) {
        AlertDialog(
            onDismissRequest = { document = 0 },
            title = { Text(if (document == 1) "Terms of Use" else "Privacy Policy") },
            text = {
                Text(
                    if (document == 1) TERMS else PRIVACY,
                    Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = { TextButton(onClick = { document = 0 }) { Text("CLOSE") } }
        )
    }
}

@Composable
private fun Title(text: String, color: Color) {
    Text(
        text, color = color, fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic,
        fontSize = 32.sp, lineHeight = 36.sp
    )
}

@Composable
private fun Warning(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = NeonCyan)
        Text(text, Modifier.padding(start = 12.dp), fontFamily = ChakraPetchFamily, fontSize = 16.sp)
    }
}

@Composable
private fun AgeButton(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp)
            .background(if (selected) NeonCyan else Color(0xFF16306E), RoundedCornerShape(4.dp))
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, color = if (selected) Navy else Color.White, textAlign = TextAlign.Center,
            fontFamily = OrbitronFamily, fontSize = 13.sp
        )
    }
}

private val TERMS = """
1. Pulse Arena is a game. The weapons, damage and health are virtual.

2. Play only in a safe, open space. Watch for stairs, traffic, furniture and people. Never play while driving, cycling or walking on a road.

3. Do not point your camera at people who have not agreed to play, and do not play where cameras are not allowed.

4. The game has flashing lights, sound and vibration. If you have epilepsy or feel dizzy or unwell, stop playing and get help.

5. If you are under 18, play only with permission from a parent or guardian.

6. Be respectful. Do not use offensive names, cheat or harass other players.

7. The game is provided as is. Features and servers may change or stop. You are responsible for playing safely.
""".trimIndent()

private val PRIVACY = """
Camera: used for aiming, AR and player detection. The game code does not save or upload camera photos or video.

Player scan: the game stores numbers describing clothing colours and shares them with players in your room. They come from your own scan, or are learned automatically when another player's shot identifies you.

Location: during a match your precise location is sent through our relay server to the other players in your room, to work out who is being aimed at. The game does not save it.

Bluetooth (optional): if you turn it on in a room, game data is also exchanged directly with players of that room who are near you. No pairing is needed.

Name and game data: your callsign and match actions are sent to other players in your room through the relay server. Anyone who has the room code can join.

Saved on your phone: game settings, your age group (under 18 or 18+) and that you accepted these terms.

Third parties: Google services used by the game (ML Kit and ARCore) may collect technical and usage data under Google's Privacy Policy: https://policies.google.com/privacy

Your choices: you can turn off permissions in Android settings, or clear the app's data to remove what is saved on your phone.
""".trimIndent()
