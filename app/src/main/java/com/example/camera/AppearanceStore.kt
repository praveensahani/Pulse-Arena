package com.example.camera

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/** Clothing color signature of one person. Numbers only, never a photo. */
class Look(val torso: FloatArray, val legs: FloatArray?) {
    fun similarity(other: Look): Float {
        fun overlap(a: FloatArray, b: FloatArray): Float {
            // Blur neighboring colors so small lighting changes still match.
            fun soft(h: FloatArray) = FloatArray(15) { i ->
                if (i < 12) {
                    h[i] * 0.5f + (h[(i + 1) % 12] + h[(i + 11) % 12]) * 0.25f
                } else {
                    h[i] * 0.6f + (h[12] + h[13] + h[14] - h[i]) * 0.2f
                }
            }
            val x = soft(a)
            val y = soft(b)
            var sum = 0f
            for (i in x.indices) sum += min(x[i], y[i])
            return sum
        }
        val top = overlap(torso, other.torso)
        return if (legs != null && other.legs != null) {
            top * 0.65f + overlap(legs, other.legs) * 0.35f
        } else {
            top
        }
    }
}

/** Kept in memory only and cleared when the match screen closes. */
object AppearanceStore {
    private val looks = ConcurrentHashMap<String, Look>()

    @Volatile
    private var seen: Pair<Long, Look>? = null

    fun see(look: Look) {
        seen = SystemClock.elapsedRealtime() to look
    }

    /** Saves the person currently under the crosshair. */
    fun scan(playerId: String): Boolean {
        val (time, look) = seen ?: return false
        if (SystemClock.elapsedRealtime() - time > 600L) return false
        looks[playerId] = look
        seen = null
        return true
    }

    /** Bumped on every change so the UI redraws. */
    var version by mutableIntStateOf(0)
        private set

    fun parse(data: String): Look? {
        val parts = data.split(";")
        val numbers = parts.map { p -> p.split(",").mapNotNull { it.toFloatOrNull() }.toFloatArray() }
        if (numbers.isEmpty() || numbers.any { it.size != 15 }) return null
        return Look(numbers[0], numbers.getOrNull(1))
    }

    fun put(playerId: String, data: String): Boolean {
        looks[playerId] = parse(data) ?: return false
        version++
        return true
    }

    /** Latest person under the crosshair as text for sending, or null. */
    fun capture(): String? {
        val (time, look) = seen ?: return null
        if (SystemClock.elapsedRealtime() - time > 600L) return null
        return listOfNotNull(look.torso, look.legs).joinToString(";") { it.joinToString(",") }
    }

    fun export(): Map<String, String> = looks.mapValues { (_, look) ->
        listOfNotNull(look.torso, look.legs).joinToString(";") { it.joinToString(",") }
    }

    fun rename(oldId: String, newId: String) {
        looks.remove(newId)
        looks.remove(oldId)?.let { looks[newId] = it }
        version++
    }

    fun get(playerId: String): Look? = looks[playerId]

    fun clear() { // room data only; own scan is kept in GameExtras
        looks.clear()
        seen = null
        version++
    }
}
