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
            var sum = 0f
            for (i in a.indices) sum += min(a[i], b[i])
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

    fun put(playerId: String, data: String): Boolean {
        val parts = data.split(";")
        val numbers = parts.map { p -> p.split(",").mapNotNull { it.toFloatOrNull() }.toFloatArray() }
        if (numbers.isEmpty() || numbers.any { it.size != 15 }) return false
        looks[playerId] = Look(numbers[0], numbers.getOrNull(1))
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

    fun get(playerId: String): Look? = looks[playerId]

    fun clear() {
        looks.clear()
        seen = null
        version++
    }
}
