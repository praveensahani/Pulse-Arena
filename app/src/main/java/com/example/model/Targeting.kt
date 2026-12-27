package com.example.model

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** One phone's position. accuracyM is Android's own estimate of the error. */
data class Fix(val lat: Double, val lon: Double, val accuracyM: Float, val timeMs: Long)

/**
 * Which players can be in the direction of a shot. Pure maths, no Android.
 * It only rules a player out when both positions are fresh and far enough apart to trust.
 */
object Targeting {
    private const val FRESH_MS = 6000L
    private const val BASE_HALF_ANGLE = 25.0 // compass and aiming error, degrees

    data class Result(
        val candidates: List<String>,
        /** Set when GPS itself points at exactly one player, safe enough to learn their clothes. */
        val located: String?
    )

    fun distanceM(a: Fix, b: Fix): Double {
        val (east, north) = offset(a, b)
        return sqrt(east * east + north * north)
    }

    /** Compass bearing from a to b: 0 = north, 90 = east. */
    fun bearingDeg(a: Fix, b: Fix): Double {
        val (east, north) = offset(a, b)
        return (atan2(east, north) * 180 / PI + 360) % 360
    }

    private fun offset(a: Fix, b: Fix): Pair<Double, Double> {
        val metresPerDegree = 111_320.0
        val east = (b.lon - a.lon) * metresPerDegree * cos((a.lat + b.lat) / 2 * PI / 180)
        val north = (b.lat - a.lat) * metresPerDegree
        return east to north
    }

    fun inFront(me: Fix?, headingDeg: Float, others: Map<String, Fix?>, nowMs: Long): Result {
        val mine = me?.takeIf { nowMs - it.timeMs <= FRESH_MS }
        val candidates = mutableListOf<String>()
        val informative = mutableSetOf<String>()
        for ((id, fix) in others) {
            val theirs = fix?.takeIf { nowMs - it.timeMs <= FRESH_MS }
            if (mine == null || theirs == null) {
                candidates += id // unknown position: never rule out
                continue
            }
            val distance = distanceM(mine, theirs)
            val error = sqrt((mine.accuracyM * mine.accuracyM + theirs.accuracyM * theirs.accuracyM).toDouble())
            if (distance <= error) {
                candidates += id // closer than the GPS error: direction means nothing
                continue
            }
            val half = BASE_HALF_ANGLE + asin(error / distance) * 180 / PI
            val diff = Math.abs((bearingDeg(mine, theirs) - headingDeg + 540) % 360 - 180)
            if (diff <= half) {
                candidates += id
                informative += id
            }
        }
        return Result(candidates, candidates.singleOrNull()?.takeIf { it in informative })
    }
}
