package com.example.nearby

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Eliminations of the current match, as this phone heard them. */
object KillFeed {
    var myKills by mutableIntStateOf(0)
        private set
    var message by mutableStateOf("")
        private set
    var seq by mutableLongStateOf(0L)
        private set

    fun add(victim: String, killer: String, byMe: Boolean) {
        if (byMe) myKills++
        message = "$victim eliminated by $killer"
        seq++
    }

    fun reset() {
        myKills = 0
        message = ""
        seq = 0L
    }
}
