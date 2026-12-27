package com.example.nearby

import android.content.Context
import android.util.Log
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy

/**
 * Optional Bluetooth path between players of one room who are near each other.
 * Nothing to pair: phones find each other by room code and connect by themselves.
 * Players are named by the ids the internet server gave them.
 */
class NearbyBoost(
    context: Context,
    private val room: String,
    private val myId: String,
    private val onMessage: (String, String) -> Unit,
    private val onChange: (Int) -> Unit
) {
    private val client = Nearby.getConnectionsClient(context.applicationContext)
    private val myName = "$room:$myId"
    private val found = mutableMapOf<String, String>() // endpoint -> player id
    private val linked = mutableMapOf<String, String>()
    private var stopped = false

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            val from = linked[endpointId] ?: return
            val text = String(payload.asBytes() ?: return, Charsets.UTF_8)
            if (!stopped) onMessage(from, text)
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
    }

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            val id = playerId(info.endpointName)
            if (id == null || stopped) {
                client.rejectConnection(endpointId)
                return
            }
            found[endpointId] = id
            client.acceptConnection(endpointId, payloads)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (!result.status.isSuccess || stopped) return
            linked[endpointId] = found[endpointId] ?: return
            onChange(linked.size)
        }

        override fun onDisconnected(endpointId: String) {
            if (linked.remove(endpointId) != null && !stopped) onChange(linked.size)
        }
    }

    private val discovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            val id = playerId(info.endpointName) ?: return
            found[endpointId] = id
            // Only one of the two phones asks, so requests do not cross.
            if (!stopped && myId < id && id !in linked.values) {
                client.requestConnection(myName, endpointId, lifecycle)
                    .addOnFailureListener { Log.w(TAG, "request failed", it) }
            }
        }

        override fun onEndpointLost(endpointId: String) = Unit
    }

    private fun playerId(name: String): String? =
        name.split(":").takeIf { it.size == 2 && it[0] == room && it[1] != myId }?.get(1)

    /** Low power keeps the search on Bluetooth, so Wi-Fi internet is left alone. */
    fun start(onFail: () -> Unit) {
        client.startAdvertising(
            myName, SERVICE, lifecycle,
            AdvertisingOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).setLowPower(true).build()
        ).addOnFailureListener { Log.w(TAG, "advertise failed", it); onFail() }
        client.startDiscovery(
            SERVICE, discovery,
            DiscoveryOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).setLowPower(true).build()
        ).addOnFailureListener { Log.w(TAG, "discovery failed", it); onFail() }
    }

    /** [target] is a player id or "*" for everyone near. */
    fun send(target: String, message: String) {
        val to = linked.filterValues { target == "*" || it == target }.keys.toList()
        if (to.isNotEmpty()) client.sendPayload(to, Payload.fromBytes(message.toByteArray(Charsets.UTF_8)))
    }

    fun stop() {
        stopped = true
        client.stopAdvertising()
        client.stopDiscovery()
        client.stopAllEndpoints()
        linked.clear()
    }

    private companion object {
        const val TAG = "NearbyBoost"
        const val SERVICE = "com.aistudio.pulsearena.boost"
    }
}
