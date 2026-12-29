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
            "rail_pistol" to soundPool.load(app, R.raw.gun_mp5, 1),
            "pulse_shotgun" to soundPool.load(app, R.raw.gun_pistol, 1),
            "ump45" to soundPool.load(app, R.raw.gun_ump, 1),
            "m16" to soundPool.load(app, R.raw.gun_m16, 1)
        )
        reload = soundPool.load(app, R.raw.gun_reload, 1)
        m16Reload = soundPool.load(app, R.raw.m16_reload, 1)
        uspCock = soundPool.load(app, R.raw.usp_cock, 1)
        akReload = soundPool.load(app, R.raw.ak_reload, 1)
        umpReload = soundPool.load(app, R.raw.ump_reload, 1)
        vibrator = app.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
        pool = soundPool
    }

    private var reload = 0
    private var m16Reload = 0
    private var uspCock = 0
    private var akReload = 0
    private var umpReload = 0
    private var vibrator: android.os.Vibrator? = null

    /** Light tap, used when the gun is changed. */
    fun tick() {
        if (!com.example.ui.components.GameSettings.vibrationOn) return
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            vibrator?.vibrate(android.os.VibrationEffect.createOneShot(25L, 90))
        }
    }

    fun playReload(weaponId: String) {
        val id = when (weaponId) {
            "pulse_shotgun" -> uspCock
            "plasma_rifle" -> akReload
            "ump45" -> umpReload
            "m16" -> m16Reload
            else -> reload
        }
        val v = if (com.example.ui.components.GameSettings.soundOn) com.example.ui.components.GameSettings.gunVolume else 0f
        pool?.play(id, v, v, 1, 0, 1f)
    }

    fun play(weaponId: String) {
        // Heavier guns shake longer and harder.
        val (ms, power) = when (weaponId) {
            "rail_pistol" -> 22L to 110
            "pulse_shotgun" -> 60L to 200
            else -> 45L to 180
        }
        if (!com.example.ui.components.GameSettings.vibrationOn) {
            // Vibration switched off in the menu.
        } else if (android.os.Build.VERSION.SDK_INT >= 26) {
            vibrator?.vibrate(android.os.VibrationEffect.createOneShot(ms, power))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(ms)
        }
        val id = ids[weaponId] ?: return
        val v = if (com.example.ui.components.GameSettings.soundOn) com.example.ui.components.GameSettings.gunVolume else 0f
        pool?.play(id, v, v, 1, 0, 1f)
    }
}
