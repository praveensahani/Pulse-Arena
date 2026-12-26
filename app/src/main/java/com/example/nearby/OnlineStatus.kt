package com.example.nearby

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** What the screens show about the internet link. */
object OnlineStatus {
    var room by mutableStateOf("")
    var ping by mutableIntStateOf(-1)

    fun reset() {
        room = ""
        ping = -1
    }
}
