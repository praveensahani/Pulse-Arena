package com.example.ui.components

import androidx.compose.runtime.*
import com.example.model.LobbyUiState
import kotlinx.coroutines.delay

/** Screen state that lives as long as the app process. */
object GameExtras {
    var recoil by mutableStateOf(androidx.compose.ui.geometry.Offset.Zero)
    var torchOn by mutableStateOf(false)
    var damageText by mutableStateOf("")
    var damageHead by mutableStateOf(false)
    var damageSeq by mutableLongStateOf(0L)
    var myScan: String? = null

    fun showDamage(amount: Int, head: Boolean, name: String) {
        damageText = "$name  -$amount"
        damageHead = head
        damageSeq++
    }
}

/** A scan made once is sent again in every new room. */
@Composable
fun ResendScan(lobby: LobbyUiState, onShareScan: (String) -> Unit) {
    val me = lobby.connectedSquad.firstOrNull { it.isLocal }?.id
    LaunchedEffect(me, lobby.connectedSquad.size) {
        delay(1500)
        val scan = GameExtras.myScan
        if (me != null && scan != null) onShareScan(scan)
    }
}
