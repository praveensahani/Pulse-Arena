package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Low-latency procedural sci-fi sound effects and haptic feedback engine.
 * Synthesizes PCM waveforms once at startup so no external audio assets are needed.
 */
class GameFeedbackEngine(context: Context) {

    private val appContext = context.applicationContext
    private val audioExecutor = Executors.newSingleThreadExecutor()

    private val vibrator: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (_: Throwable) {
        null
    }

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    @Volatile private var released = false
    @Volatile private var firePcm: ShortArray? = null
    @Volatile private var reloadPcm: ShortArray? = null
    @Volatile private var hitPcm: ShortArray? = null
    @Volatile private var headshotPcm: ShortArray? = null
    @Volatile private var damagePcm: ShortArray? = null
    @Volatile private var healPcm: ShortArray? = null
    @Volatile private var shieldDeployPcm: ShortArray? = null
    @Volatile private var shieldBlockPcm: ShortArray? = null

    init {
        audioExecutor.execute {
            firePcm = synthesizeFire()
            reloadPcm = synthesizeReload()
            hitPcm = synthesizeHit(high = false)
            headshotPcm = synthesizeHit(high = true)
            damagePcm = synthesizeDamage()
            healPcm = synthesizeHeal()
            shieldDeployPcm = synthesizeShieldDeploy()
            shieldBlockPcm = synthesizeShieldBlock()
        }
    }

    fun playFire(fireRateMs: Long = 250L) {
        // Slow heavy guns sound deeper, fast guns sharper.
        playPcm(firePcm, volume = 0.72f, pitch = (500f / (fireRateMs + 250f)).coerceIn(0.55f, 1.5f))
        vibrateOneShot(durationMs = 48L, amplitude = 255)
    }

    fun playReload() {
        playPcm(reloadPcm, volume = 0.65f)
        vibratePattern(longArrayOf(0L, 18L, 65L, 28L), intArrayOf(0, 120, 0, 180))
    }

    fun playHit(isHeadshot: Boolean = false) {
        playPcm(if (isHeadshot) headshotPcm else hitPcm, volume = 0.80f)
        if (isHeadshot) {
            vibratePattern(longArrayOf(0L, 30L, 35L, 45L), intArrayOf(0, 220, 0, 255))
        } else {
            vibrateOneShot(durationMs = 42L, amplitude = 190)
        }
    }

    fun playDamageTaken() {
        playPcm(damagePcm, volume = 0.78f)
        vibrateOneShot(durationMs = 85L, amplitude = 240)
    }

    fun playHeal() {
        playPcm(healPcm, volume = 0.74f)
        vibratePattern(longArrayOf(0L, 28L, 55L, 32L), intArrayOf(0, 110, 0, 160))
    }

    fun playShieldDeploy() {
        playPcm(shieldDeployPcm, volume = 0.70f)
        vibratePattern(longArrayOf(0L, 45L, 30L, 40L), intArrayOf(0, 150, 0, 210))
    }

    fun playShieldBlock() {
        playPcm(shieldBlockPcm, volume = 0.76f)
        vibrateOneShot(durationMs = 38L, amplitude = 220)
    }

    private fun playPcm(pcm: ShortArray?, volume: Float, pitch: Float = 1f) {
        if (released || pcm == null || !com.example.ui.components.GameSettings.soundOn) return
        audioExecutor.execute {
            if (released) return@execute
            runCatching {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(audioAttributes)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(SAMPLE_RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(pcm, 0, pcm.size)
                track.setVolume(volume)
                track.playbackRate = (SAMPLE_RATE * pitch).toInt()
                track.play()

                val durationMs = (pcm.size * 1000L / SAMPLE_RATE / pitch).toLong() + 60L
                Thread.sleep(durationMs)
                track.stop()
                track.release()
            }
        }
    }

    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        if (!com.example.ui.components.GameSettings.vibrationOn) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255)))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(durationMs)
            }
        }
    }

    private fun vibratePattern(timings: LongArray, amplitudes: IntArray) {
        if (!com.example.ui.components.GameSettings.vibrationOn) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(timings, -1)
            }
        }
    }

    fun release() {
        released = true
        audioExecutor.shutdownNow()
    }

    private fun synthesizeFire(): ShortArray {
        val len = (SAMPLE_RATE * 0.13).toInt()
        val out = ShortArray(len)
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 28.0)
            val freq = 980.0 * exp(-t * 16.0) + 120.0
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val laser = sin(phase)
            val noise = (Random.nextDouble(-1.0, 1.0)) * exp(-t * 55.0)
            val sample = (laser * 0.72 + noise * 0.45) * env * 0.85
            out[i] = toPcm16(sample)
        }
        return out
    }

    private fun synthesizeReload(): ShortArray {
        val len = (SAMPLE_RATE * 0.24).toInt()
        val out = ShortArray(len)
        for (i in 0 until len) {
            val t = i.toDouble() / SAMPLE_RATE
            val click1 = if (t < 0.05) sin(2.0 * PI * 420.0 * t) * exp(-t * 95.0) else 0.0
            val click2 = if (t in 0.11..0.19) {
                val lt = t - 0.11
                (sin(2.0 * PI * 760.0 * lt) * 0.75 + sin(2.0 * PI * 1140.0 * lt) * 0.35) * exp(-lt * 65.0)
            } else 0.0
            out[i] = toPcm16((click1 + click2) * 0.8)
        }
        return out
    }

    private fun synthesizeHit(high: Boolean): ShortArray {
        val len = (SAMPLE_RATE * 0.14).toInt()
        val out = ShortArray(len)
        val f1 = if (high) 1280.0 else 760.0
        val f2 = if (high) 1760.0 else 520.0
        for (i in 0 until len) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 24.0)
            val s = if (t < 0.055) sin(2.0 * PI * f1 * t) else sin(2.0 * PI * f2 * t)
            out[i] = toPcm16(s * env * 0.85)
        }
        return out
    }

    private fun synthesizeDamage(): ShortArray {
        val len = (SAMPLE_RATE * 0.19).toInt()
        val out = ShortArray(len)
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 16.0)
            val freq = 190.0 * exp(-t * 7.0) + 55.0
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val thud = sin(phase) * 0.85 + Random.nextDouble(-1.0, 1.0) * exp(-t * 35.0) * 0.3
            out[i] = toPcm16(thud * env * 0.9)
        }
        return out
    }

    private fun synthesizeHeal(): ShortArray {
        val len = (SAMPLE_RATE * 0.34).toInt()
        val out = ShortArray(len)
        val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.5) // C5-E5-G5-C6 chime
        for (i in 0 until len) {
            val t = i.toDouble() / SAMPLE_RATE
            val idx = ((t / 0.075).toInt()).coerceIn(0, notes.lastIndex)
            val lt = t - idx * 0.075
            val env = exp(-lt * 11.0) * exp(-t * 2.2)
            val s = sin(2.0 * PI * notes[idx] * t) * 0.75 + sin(2.0 * PI * notes[idx] * 2.0 * t) * 0.22
            out[i] = toPcm16(s * env * 0.78)
        }
        return out
    }

    private fun synthesizeShieldDeploy(): ShortArray {
        val len = (SAMPLE_RATE * 0.28).toInt()
        val out = ShortArray(len)
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = (1.0 - exp(-t * 38.0)) * exp(-t * 7.5)
            val freq = 220.0 + t * 1450.0
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val hum = sin(phase) * 0.65 + sin(phase * 1.5) * 0.32
            out[i] = toPcm16(hum * env * 0.85)
        }
        return out
    }

    private fun synthesizeShieldBlock(): ShortArray {
        val len = (SAMPLE_RATE * 0.16).toInt()
        val out = ShortArray(len)
        for (i in 0 until len) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 22.0)
            val metallic = sin(2.0 * PI * 980.0 * t) * 0.5 +
                sin(2.0 * PI * 1480.0 * t) * 0.35 +
                sin(2.0 * PI * 2210.0 * t) * 0.2
            out[i] = toPcm16(metallic * env * 0.88)
        }
        return out
    }

    private fun toPcm16(sample: Double): Short =
        (sample.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()

    companion object {
        private const val SAMPLE_RATE = 22050
    }
}
