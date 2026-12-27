package com.example.sensors

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import com.example.model.Fix

/** GPS updates, used only while a match is running. */
class LocationShare(context: Context) {
    private val manager = context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var listener: LocationListener? = null

    @SuppressLint("MissingPermission")
    fun start(onFix: (Fix) -> Unit) {
        stop()
        var lastGpsMs = 0L
        val next = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val now = SystemClock.elapsedRealtime()
                if (location.provider == LocationManager.GPS_PROVIDER) lastGpsMs = now
                // Network positions only fill in when GPS is silent.
                else if (now - lastGpsMs < 5000L) return
                onFix(Fix(location.latitude, location.longitude, location.accuracy, now))
            }

            // Needed on Android 10 and older.
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }
        listener = next
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { provider ->
            // Fails quietly without permission or without that provider.
            runCatching { manager.requestLocationUpdates(provider, 1000L, 0f, next, Looper.getMainLooper()) }
        }
    }

    fun stop() {
        listener?.let { runCatching { manager.removeUpdates(it) } }
        listener = null
    }
}
