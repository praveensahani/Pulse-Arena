package com.example.audio

import android.content.Context
import android.media.MediaPlayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.R

/** Looping theme song. The user's on/off choice lasts while the app is open. */
object ThemeMusic {
    private var player: MediaPlayer? = null
    var enabled by mutableStateOf(true)
        private set

    /** True once the loading screen has finished. */
    var ready = false

    fun restore(on: Boolean) {
        enabled = on
    }

    fun start(context: Context) {
        if (!ready) return
        if (player == null) {
            player = MediaPlayer.create(context.applicationContext, R.raw.theme_song)?.apply { isLooping = true }
        }
        if (enabled) {
            setInMatch(false)
            player?.start()
        }
    }

    fun pause() {
        player?.takeIf { it.isPlaying }?.pause()
    }

    fun toggle() {
        enabled = !enabled
        com.example.ui.components.GameSettings.save()
        if (enabled) player?.start() else pause()
    }

    /** Quieter during a match so gun sounds stay clear. */
    fun setInMatch(inMatch: Boolean) {
        val volume = (if (inMatch) 0.2f else 1f) * com.example.ui.components.GameSettings.musicVolume
        player?.setVolume(volume, volume)
    }
}
