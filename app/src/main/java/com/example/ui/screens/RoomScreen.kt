package com.example.ui.screens

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.activity.compose.rememberLauncherForActivityResult
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.LobbyRole
import com.example.model.LobbyUiState
import com.example.model.SquadMember
import com.example.model.WeaponCatalog
import com.example.nearby.MAX_ROOM_PLAYERS
import com.example.nearby.NearbyPermissions
import kotlinx.coroutines.delay
import com.example.nearby.OnlineStatus
import com.example.ui.components.pingColor
import com.example.ui.theme.ChakraPetchFamily
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.SignalEmerald

private val Navy = Color(0xFF07123F)
private val Shape = RoundedCornerShape(8.dp)

/** Free For All: create or join a room by code, then wait for the host to start. */
@Composable
fun RoomScreen(
    lobby: LobbyUiState,
    boostPeers: Int,
    onBoost: () -> Unit,
    onCreate: (String) -> Unit,
    onJoin: (String) -> Unit,
    onLeave: () -> Unit,
    onStart: () -> Unit,
    onScan: () -> Unit,
    onGun: (Int) -> Unit,
    onBack: () -> Unit,
    onDismissError: () -> Unit
) {
    val inRoom = lobby.role != LobbyRole.IDLE
    val back = if (inRoom) onLeave else onBack
    BackHandler(onBack = back)
    // A guest has no squad until the host of that code replies.
    val verified = inRoom && (lobby.role == LobbyRole.HOST || lobby.connectedSquad.isNotEmpty())
    var invite by remember { mutableStateOf(false) }
    val teamMode = lobby.connectedSquad.any { it.isHost && com.example.ui.components.Teams.of(it.weaponId).isNotEmpty() }
    if (invite && teamMode) TeamInvite(OnlineStatus.room) { invite = false }
    if (invite && verified && !teamMode) InviteDialog(lobby.connectedSquad.size) { invite = false }

    Surface(Modifier.fillMaxSize(), color = Navy, contentColor = Color.White) {
        Column(
            Modifier.fillMaxSize()
                .background(Brush.linearGradient(listOf(Color(0xFF0B2FD6), Color(0xFF0A1F99), Navy)))
                .safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = back) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                }
                if (verified) {
                    Row(
                        Modifier.clip(Shape).background(Color(0x33000000))
                            .clickable { invite = true }.padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Title(OnlineStatus.room, 22, NeonCyan)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Filled.Share, "Invite", tint = Color.White)
                    }
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Title(if (verified) "FREE FOR ALL · ${lobby.connectedSquad.size}/$MAX_ROOM_PLAYERS" else "FREE FOR ALL", 14)
                    if (inRoom) {
                        val ping = OnlineStatus.ping
                        Text(if (ping < 0) "Connecting…" else "$ping ms", color = pingColor(ping), fontSize = 12.sp)
                    }
                }
            }
            lobby.errorText?.let {
                Text(
                    "$it  ✕",
                    Modifier.align(Alignment.CenterHorizontally).clickable(onClick = onDismissError).padding(4.dp),
                    color = Color(0xFFFFB4B4), fontFamily = ChakraPetchFamily
                )
            }
            if (inRoom && lobby.connectedSquad.size >= 2) BluetoothBanner(boostPeers, onBoost)
            when {
                verified && teamMode -> TeamRoom(lobby.connectedSquad, lobby.role == LobbyRole.HOST, onStart, onScan, onGun) { invite = true }
                verified -> Room(lobby, onStart, onScan, onGun) { invite = true }
                // Joining: nothing of the room is shown until its host has answered.
                inRoom -> Column(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(color = NeonCyan)
                    Text("Checking code…", fontFamily = ChakraPetchFamily)
                }
                else -> CreateOrJoin(onCreate) { code ->
                    // A team code is the room code plus A or B.
                    val side = if (code.length == 7 && code.last() in "AB") code.takeLast(1) else ""
                    com.example.ui.components.GameSettings.team = side
                    onJoin(code.dropLast(side.length))
                }
            }
        }
    }
}

/** Optional: shown once two players are in. Only Bluetooth has to be on; no pairing. */
@Composable
private fun ColumnScope.BluetoothBanner(peers: Int, onBoost: () -> Unit) {
    val context = LocalContext.current
    fun ready() = NearbyPermissions.hasBoostPermissions(context) && NearbyPermissions.isBluetoothEnabled(context)
    val turnOn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (ready()) onBoost()
    }
    fun enable() {
        if (NearbyPermissions.isBluetoothEnabled(context)) onBoost()
        else runCatching { turnOn.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (NearbyPermissions.hasBoostPermissions(context)) enable()
    }
    // Already on and allowed: connect by itself.
    LaunchedEffect(peers < 0) {
        while (peers < 0) {
            if (ready()) onBoost()
            delay(2000L)
        }
    }
    Text(
        when {
            peers < 0 -> "On Bluetooth for better Experience  ›"
            peers == 0 -> "Bluetooth ON · searching for nearby players…"
            else -> "Bluetooth ON · $peers connected nearby"
        },
        Modifier.align(Alignment.CenterHorizontally).clip(Shape)
            .background(Color(0x33000000))
            .clickable(enabled = peers < 0) {
                val needed = NearbyPermissions.boostPermissions()
                if (NearbyPermissions.hasBoostPermissions(context) || needed.isEmpty()) enable() else ask.launch(needed)
            }
            .padding(horizontal = 12.dp, vertical = 4.dp),
        color = if (peers > 0) SignalEmerald else NeonCyan,
        fontFamily = ChakraPetchFamily, fontSize = 13.sp
    )
}

@Composable
private fun Title(text: String, size: Int, color: Color = Color.White) {
    Text(text, color = color, fontSize = size.sp, fontFamily = OrbitronFamily, fontStyle = FontStyle.Italic)
}

@Composable
private fun ColumnScope.CreateOrJoin(onCreate: (String) -> Unit, onJoin: (String) -> Unit) {
    var joining by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf("") }

    val context = LocalContext.current
    var scanError by remember { mutableStateOf<String?>(null) }
    // The scanner is part of the app and reads the code on the phone itself.
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents ?: return@rememberLauncherForActivityResult
        val found = QR_TEXT.matchEntire(text)?.groupValues?.get(1)
        if (found != null) onJoin(found) else scanError = "This is not a Pulse Arena QR"
    }
    fun scanQr() {
        scanError = null
        scanner.launch(
            ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt("Scan the room QR").setBeepEnabled(false)
        )
    }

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
        BigButton("SCAN QR", Color(0xFF1B2F66), NeonCyan) { scanQr() }
        scanError?.let { Text(it, color = Color(0xFFFFB4B4), fontFamily = ChakraPetchFamily) }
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
private fun ColumnScope.Room(lobby: LobbyUiState, onStart: () -> Unit, onScan: () -> Unit, onGun: (Int) -> Unit, onInvite: () -> Unit) {
    val isHost = lobby.role == LobbyRole.HOST
    val players = lobby.connectedSquad

    Row(
        Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        repeat(MAX_ROOM_PLAYERS) { i ->
            Slot(i + 1, players.getOrNull(i), Modifier.weight(1f).fillMaxHeight(), onGun, onInvite)
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = onScan) { Text("Scan yourself", color = Color.White) }
        Spacer(Modifier.weight(1f))
        if (isHost) {
            BigButton(
                if (players.size < 2) "PLAY · NEEDS 2 PLAYERS" else "PLAY",
                SignalEmerald, Navy, enabled = players.size >= 2,
                modifier = Modifier.width(280.dp), onClick = onStart
            )
        } else {
            Text("Waiting for the host to press PLAY", fontFamily = ChakraPetchFamily)
        }
    }
}

private val SlotArt = listOf(
    R.drawable.slot_1, R.drawable.slot_2, R.drawable.slot_3,
    R.drawable.slot_4, R.drawable.slot_5, R.drawable.slot_6
)

/** One of the six cards: name under the number, gun in the middle, HOST or READY at the bottom. */
@Composable
private fun Slot(number: Int, player: SquadMember?, modifier: Modifier, onGun: (Int) -> Unit, onInvite: () -> Unit) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val w = minOf(maxWidth, maxHeight * CARD_RATIO)
        val h = w / CARD_RATIO
        val small = (w.value * 0.1f).sp
        Box(Modifier.size(w, h).clickable(enabled = player == null, onClick = onInvite)) {
            Image(
                painterResource(SlotArt[number - 1]), "Player $number",
                Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds
            )
            if (player == null) {
                Box(Modifier.cardArea(w, h, 0.25f, 0.5f, 0.75f, 0.72f), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Add, "Invite", Modifier.fillMaxSize(), tint = Color.White)
                }
            } else {
                val gun = WeaponCatalog.findById(player.weaponId)
                Box(Modifier.cardArea(w, h, 0.08f, 0.3f, 0.92f, 0.4f), contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                    com.example.ui.components.Badge(player.weaponId.split('~').getOrNull(1)?.toIntOrNull() ?: 1, w * 0.2f)
                    Text(
                        player.username, color = if (player.isLocal) NeonCyan else Color.White,
                        fontSize = small, fontFamily = OrbitronFamily, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    }
                }
                Image(
                    painterResource(gun.imageRes), gun.name,
                    Modifier.cardArea(w, h, 0.08f, 0.43f, 0.92f, 0.81f)
                        .background(Brush.radialGradient(listOf(Color(0x55FFFFFF), Color.Transparent))),
                    contentScale = ContentScale.Fit
                )
                // Only your own card can change its gun.
                if (player.isLocal) {
                    listOf(-1 to "‹", 1 to "›").forEach { (step, arrow) ->
                        val left = if (step < 0) 0.08f else 0.7f
                        Box(
                            Modifier.cardArea(w, h, left, 0.72f, left + 0.22f, 0.83f)
                                .background(Color(0x66000000), Shape).clickable { onGun(step) },
                            contentAlignment = Alignment.Center
                        ) { Text(arrow, color = Color.White, fontSize = (w.value * 0.18f).sp) }
                    }
                }
                Box(Modifier.cardArea(w, h, 0.08f, 0.845f, 0.92f, 0.94f), contentAlignment = Alignment.Center) {
                    Text(
                        if (player.isHost) "HOST" else "READY",
                        color = Color.White, fontSize = small, fontFamily = OrbitronFamily, maxLines = 1
                    )
                }
            }
        }
    }
}

/** Code, QR and WhatsApp share for the room. */
@Composable
private fun InviteDialog(count: Int, onClose: () -> Unit) {
    val context = LocalContext.current
    val room = OnlineStatus.room
    val qr = remember(room) { qrBitmap("PULSEARENA:$room").asImageBitmap() }
    fun share(app: String?) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Join me in Pulse Arena! Room code: $room")
        // Without WhatsApp, fall back to the normal share list.
        val direct = app != null && runCatching { context.startActivity(Intent(send).setPackage(app)) }.isSuccess
        if (!direct) context.startActivity(Intent.createChooser(send, "Share code"))
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Row(
            Modifier.clip(Shape).background(Navy).padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(qr, "Room QR", Modifier.size(180.dp))
            Column(Modifier.width(260.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Title("INVITE PLAYERS", 16)
                Title(room, 34, NeonCyan)
                Text("$count/$MAX_ROOM_PLAYERS joined", color = Color.White, fontFamily = ChakraPetchFamily)
                BigButton("WHATSAPP", SignalEmerald, Navy) { share("com.whatsapp") }
                BigButton("SHARE", Color(0xFF1B2F66), Color.White) { share(null) }
                BigButton("DONE", Color(0xFF1B2F66), NeonCyan, onClick = onClose)
            }
        }
    }
}

internal fun qrBitmap(text: String): Bitmap {
    val size = 480
    val bits = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size) {
        if (bits.get(it % size, it / size)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

private val QR_TEXT = Regex("PULSEARENA:([A-Z0-9]{4,8})")

private const val CARD_RATIO = 360f / 640f

/** Places something on a card by fractions of its width and height. */
private fun Modifier.cardArea(w: Dp, h: Dp, left: Float, top: Float, right: Float, bottom: Float) =
    offset(w * left, h * top).size(w * (right - left), h * (bottom - top))
