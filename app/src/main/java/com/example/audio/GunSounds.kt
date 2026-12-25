package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.R

/** One recorded-style gunshot file per weapon. */
object GunSounds {
    private var pool: SoundPool? = null
    private var ids: Map<String, Int> = emptyMap()

    fun init(context: Context) {
        if (pool != null) return
        val app = context.applicationContext
        val soundPool = SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
        ids = mapOf(
            "plasma_rifle" to soundPool.load(app, R.raw.gun_rifle, 1),
            "rail_pistol" to soundPool.load(app, R.raw.gun_pistol, 1),
            "pulse_shotgun" to soundPool.load(app, R.raw.gun_shotgun, 1),
            "nova_sniper" to soundPool.load(app, R.raw.gun_sniper, 1)
        )
        pool = soundPool
    }

    fun play(weaponId: String) {
        val id = ids[weaponId] ?: return
        val v = com.example.ui.components.GameSettings.gunVolume
        pool?.play(id, v, v, 1, 0, 1f)
    }
}
