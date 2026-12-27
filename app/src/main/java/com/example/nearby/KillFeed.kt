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

    var shots = 0
    var hits = 0
    var paid = false
    /** Player ids in the order they were eliminated. */
    val out = androidx.compose.runtime.mutableStateListOf<String>()

    fun add(victim: String, killer: String, byMe: Boolean) {
        if (byMe) myKills++
        message = "$victim eliminated by $killer"
        seq++
    }

    fun reset() {
        myKills = 0
        shots = 0
        hits = 0
        paid = false
        out.clear()
        message = ""
        seq = 0L
    }
}
