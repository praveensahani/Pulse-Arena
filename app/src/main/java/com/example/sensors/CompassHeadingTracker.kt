package com.example.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Tracks the device's real-world magnetic compass azimuth (0..360°) adjusted
 * properly for landscape/portrait display rotation using DisplayManager.
 * Uses TYPE_ROTATION_VECTOR with an accelerometer+magnetometer fallback.
 */
class CompassHeadingTracker(
    context: Context,
    private val onHeadingChanged: (Float) -> Unit = {}
) : SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val displayManager = appContext.getSystemService(DisplayManager::class.java)

    private val rotationSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val rotMatrix = FloatArray(9)
    private val remappedMatrix = FloatArray(9)
    private val orientation = FloatArray(3)
    private val gravity = FloatArray(3)
    private val geomagnetic = FloatArray(3)
    private var hasGravity = false
    private var hasMag = false

    private var smoothSin = 0f
    private var smoothCos = 1f
    private var initialized = false
    private var registered = false

    @Volatile
    var currentHeadingDeg: Float = 0f
        private set

    fun start() {
        if (registered) return
        registered = true
        if (rotationSensor != null) {
            sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_GAME)
        } else {
            if (accelSensor != null) {
                sensorManager.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_GAME)
            }
            if (magSensor != null) {
                sensorManager.registerListener(this, magSensor, SensorManager.SENSOR_DELAY_GAME)
            }
        }
    }

    fun stop() {
        if (!registered) return
        registered = false
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val validMatrix = when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                true
            }
            Sensor.TYPE_ACCELEROMETER -> {
                System.arraycopy(event.values, 0, gravity, 0, 3)
                hasGravity = true
                if (hasMag) SensorManager.getRotationMatrix(rotMatrix, null, gravity, geomagnetic) else false
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                System.arraycopy(event.values, 0, geomagnetic, 0, 3)
                hasMag = true
                if (hasGravity) SensorManager.getRotationMatrix(rotMatrix, null, gravity, geomagnetic) else false
            }
            else -> false
        }

        if (!validMatrix) return

        // Where the back camera points. Stays correct when the phone is held upright to aim.
        val east = -rotMatrix[2]
        val north = -rotMatrix[5]
        if (east * east + north * north > 0.1f) {
            publish(((Math.toDegrees(atan2(east.toDouble(), north.toDouble())).toFloat()) + 360f) % 360f)
            return
        }

        // Phone lying nearly flat: use the top edge instead.
        val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val (axisX, axisY) = when (rotation) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }

        SensorManager.remapCoordinateSystem(rotMatrix, axisX, axisY, remappedMatrix)
        SensorManager.getOrientation(remappedMatrix, orientation)

        publish(((Math.toDegrees(orientation[0].toDouble()).toFloat()) + 360f) % 360f)
    }

    private fun publish(rawDeg: Float) {
        val rad = Math.toRadians(rawDeg.toDouble())
        val s = sin(rad).toFloat()
        val c = cos(rad).toFloat()

        if (!initialized) {
            smoothSin = s
            smoothCos = c
            initialized = true
        } else {
            val alpha = 0.24f
            smoothSin += alpha * (s - smoothSin)
            smoothCos += alpha * (c - smoothCos)
        }

        val smoothed = ((Math.toDegrees(atan2(smoothSin.toDouble(), smoothCos.toDouble())).toFloat()) + 360f) % 360f
        currentHeadingDeg = smoothed
        onHeadingChanged(smoothed)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // No-op
    }

    companion object {
        const val SHIELD_HALF_ARC_DEG = 60f

        /**
         * Returns unsigned shortest angular distance (0..180°) between two compass bearings.
         */
        fun angularDistanceDeg(aDeg: Float, bDeg: Float): Float {
            val diff = abs(normalizeDeg(aDeg) - normalizeDeg(bDeg))
            return if (diff > 180f) 360f - diff else diff
        }

        /**
         * Returns signed shortest angle (-180..180°) from currentHeading to targetHeading.
         * Positive means target is clockwise (to the right) of current look direction.
         */
        fun signedAngleDeltaDeg(currentDeg: Float, targetDeg: Float): Float {
            var diff = (normalizeDeg(targetDeg) - normalizeDeg(currentDeg)) % 360f
            if (diff > 180f) diff -= 360f
            if (diff < -180f) diff += 360f
            return diff
        }

        fun normalizeDeg(deg: Float): Float = ((deg % 360f) + 360f) % 360f

        /**
         * True if a shot fired by an attacker facing [attackerHeadingDeg] hits
         * the protected ±60° arc of a defender's shield placed at [defenderShieldHeadingDeg].
         */
        fun isShotBlockedByShield(
            defenderShieldHeadingDeg: Float,
            attackerHeadingDeg: Float,
            halfArcDeg: Float = SHIELD_HALF_ARC_DEG
        ): Boolean {
            val shotOriginFromDefender = normalizeDeg(attackerHeadingDeg + 180f)
            return angularDistanceDeg(defenderShieldHeadingDeg, shotOriginFromDefender) <= halfArcDeg
        }
    }
}
