package com.example.nearby

import com.example.model.Fix
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.model.ActiveShield
import com.example.model.ConnectionRequest
import com.example.model.DiscoveredPeer
import com.example.model.HitFeedback
import com.example.model.HitMarkerType
import com.example.model.LobbyRole
import com.example.model.LobbyUiState
import com.example.model.MatchOutcome
import com.example.model.MatchUiState
import com.example.camera.AppearanceStore
import com.example.model.PlayerBandColor
import com.example.model.SquadMember
import com.example.model.WeaponCatalog
import com.example.sensors.CompassHeadingTracker
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong

/**
 * Manages local P2P_STAR sessions using Google Play Services Nearby Connections API.
 * Preserves full lobby functionality (host/join, requests, roster with unique chest colors)
 * and runs host-authoritative match HP, damage, elimination, and win/loss sync.
 */
/** Most players in one room. The relay server (server/worker.js) enforces the same limit. */
const val MAX_ROOM_PLAYERS = 6

class NearbyLobbyManager(context: Context) {

    private val appContext: Context = context.applicationContext

    private val connectionsClient: ConnectionsClient by lazy {
        Nearby.getConnectionsClient(appContext)
    }

    private val _uiState = MutableStateFlow(LobbyUiState())
    val uiState: StateFlow<LobbyUiState> = _uiState.asStateFlow()

    private val _matchState = MutableStateFlow(MatchUiState())
    val matchState: StateFlow<MatchUiState> = _matchState.asStateFlow()

    private val _matchStartedEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val matchStartedEvent: SharedFlow<Unit> = _matchStartedEvent.asSharedFlow()

    private var localUsername: String = "PILOT"
    // Client only: the player id the host assigned to this phone.
    private var assignedPlayerId: String? = null
    private var localWeaponId: String = WeaponCatalog.weapons.first().id
    private var hasActiveSession: Boolean = false
    private var isInMatch: Boolean = false
    private val feedbackSeq = AtomicLong(1L)

    // Tracks metadata and assigned unique band color per endpoint
    private val peerProfiles = mutableMapOf<String, PeerProfile>()
    private val peerColorByEndpoint = mutableMapOf<String, PlayerBandColor>()
    private val connectedEndpoints = linkedSetOf<String>()

    // Host migration
    private var successorId: String? = null
    private var roomTag: String = (100000..999999).random().toString()
    private var migratingClient = false
    private var rejoinId: String? = null
    private var hostColor = PlayerBandColor.RED
    private val pendingRejoin = mutableMapOf<String, SquadMember>()
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    // Host-authoritative HP map and active directional shields keyed by stable player ID
    private val hostHpMap = mutableMapOf<String, Int>()
    private val hostShieldMap = mutableMapOf<String, ActiveShield>()
    private var matchHadMultiplePlayers: Boolean = false

    private data class PeerProfile(
        val username: String,
        val weaponId: String
    )

    private val endpointDiscoveryCallback: EndpointDiscoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (migratingClient) {
                if (decodeEndpointName(info.endpointName).username == "~$roomTag") {
                    connectionsClient.requestConnection(
                        encodeEndpointName(localUsername, localWeaponId), endpointId, connectionLifecycleCallback
                    )
                }
                return
            }
            val profile = decodeEndpointName(info.endpointName)
            peerProfiles[endpointId] = profile
            _uiState.update { state ->
                val updated = state.discoveredPeers
                    .filterNot { it.endpointId == endpointId }
                    .plus(
                        DiscoveredPeer(
                            endpointId = endpointId,
                            username = profile.username,
                            weaponId = profile.weaponId,
                            isRequestSent = state.pendingOutgoingEndpointId == endpointId,
                            isConnected = endpointId in connectedEndpoints
                        )
                    )
                state.copy(
                    discoveredPeers = updated,
                    statusText = "Found ${updated.size} nearby host${if (updated.size == 1) "" else "s"}"
                )
            }
        }

        override fun onEndpointLost(endpointId: String) {
            if (endpointId !in connectedEndpoints) {
                peerProfiles.remove(endpointId)
            }
            _uiState.update { state ->
                val updated = state.discoveredPeers.filterNot { it.endpointId == endpointId }
                val pending = if (state.pendingOutgoingEndpointId == endpointId) {
                    null
                } else {
                    state.pendingOutgoingEndpointId
                }
                state.copy(
                    discoveredPeers = updated,
                    pendingOutgoingEndpointId = pending,
                    statusText = if (updated.isEmpty()) {
                        "Scanning for nearby hosts…"
                    } else {
                        "Found ${updated.size} nearby host${if (updated.size == 1) "" else "s"}"
                    }
                )
            }
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            val bytes = payload.asBytes() ?: return
            val message = String(bytes, StandardCharsets.UTF_8)
            handlePayloadMessage(endpointId, message)
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            // Small control packets complete immediately.
        }
    }

    private val connectionLifecycleCallback: ConnectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, connectionInfo: ConnectionInfo) {
            val profile = decodeEndpointName(connectionInfo.endpointName)
            peerProfiles[endpointId] = profile
            val state = _uiState.value

            // During migration both sides reconnect without a prompt.
            val returning = state.role == LobbyRole.HOST &&
                pendingRejoin.values.any { it.username == profile.username }
            if (migratingClient || returning) {
                connectionsClient.acceptConnection(endpointId, payloadCallback)
                return
            }

            // On the client that explicitly tapped REQUEST for this host, accept immediately
            // so the host's Accept/Decline is the single confirmation step.
            if (state.role == LobbyRole.CLIENT && state.pendingOutgoingEndpointId == endpointId) {
                connectionsClient.acceptConnection(endpointId, payloadCallback)
                    .addOnFailureListener { e ->
                        Log.e(TAG, "Client accept failed", e)
                        _uiState.update {
                            it.copy(
                                pendingOutgoingEndpointId = null,
                                errorText = formatNearbyError(e),
                                statusText = "Handshake failed"
                            )
                        }
                    }
                _uiState.update {
                    it.copy(statusText = "Waiting for ${profile.username} to accept…")
                }
                return
            }

            // Host (or unexpected incoming request) shows an explicit Accept / Decline prompt.
            val request = ConnectionRequest(
                endpointId = endpointId,
                username = profile.username,
                weaponId = profile.weaponId,
                authDigits = connectionInfo.authenticationDigits
            )
            _uiState.update { current ->
                val updatedRequests = current.incomingRequests
                    .filterNot { it.endpointId == endpointId }
                    .plus(request)
                current.copy(
                    incomingRequests = updatedRequests,
                    statusText = "Request from ${profile.username}"
                )
            }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            handleResult(endpointId, result.status.statusCode)
        }

        override fun onDisconnected(endpointId: String) {
            handleDisconnected(endpointId)
        }
    }

    /** The host vanished mid-match: the successor takes over, the others reconnect to it. */
    private fun migrateHost() {
        val me = assignedPlayerId ?: return
        val successor = successorId ?: return
        successorId = null
        val squad = _uiState.value.connectedSquad.filterNot { it.isHost }
        connectionsClient.stopAllEndpoints()
        connectedEndpoints.clear()
        mainHandler.removeCallbacksAndMessages(null)

        if (me == successor) {
            val mine = squad.firstOrNull { it.id == me }
            hostColor = mine?.bandColor ?: PlayerBandColor.RED
            pendingRejoin.clear()
            squad.filter { it.id != me }.forEach { pendingRejoin[it.id] = it }

            hostHpMap.clear()
            hostHpMap.putAll(_matchState.value.hpByPlayerId.filterKeys { it != HOST_ID })
            hostHpMap[HOST_ID] = hostHpMap.remove(me) ?: _matchState.value.myHp
            hostShieldMap.clear()
            isInMatch = true
            matchHadMultiplePlayers = true
            assignedPlayerId = null
            AppearanceStore.rename(me, HOST_ID)

            _uiState.update {
                it.copy(
                    role = LobbyRole.HOST,
                    connectedHostEndpointId = null,
                    connectedSquad = listOf(localMember(isHost = true, color = hostColor)),
                    statusText = "You are the new host"
                )
            }
            _matchState.update { it.copy(myPlayerId = HOST_ID, lastEventText = "YOU ARE THE NEW HOST") }
            updateHostMatchUi()
            connectionsClient.startAdvertising(
                encodeEndpointName("~$roomTag", localWeaponId),
                SERVICE_ID,
                connectionLifecycleCallback,
                AdvertisingOptions.Builder().setStrategy(Strategy.P2P_STAR).build()
            ).addOnFailureListener { e -> Log.e(TAG, "Migration advertising failed", e) }

            // Players who never come back are out.
            mainHandler.postDelayed({
                pendingRejoin.keys.forEach { hostHpMap[it] = 0 }
                pendingRejoin.clear()
                updateHostMatchUi()
                broadcastHpSnapshot()
                evaluateWinnerOnHost()
            }, 20_000L)
        } else {
            rejoinId = me
            migratingClient = true
            _uiState.update { it.copy(connectedHostEndpointId = null, statusText = "Host left, reconnecting…") }
            _matchState.update { it.copy(lastEventText = "HOST LEFT, RECONNECTING…") }
            connectionsClient.stopDiscovery()
            connectionsClient.startDiscovery(
                SERVICE_ID,
                endpointDiscoveryCallback,
                DiscoveryOptions.Builder().setStrategy(Strategy.P2P_STAR).build()
            ).addOnFailureListener { e -> Log.e(TAG, "Migration discovery failed", e) }
            mainHandler.postDelayed({
                if (migratingClient) {
                    migratingClient = false
                    connectionsClient.stopDiscovery()
                    _matchState.update { it.copy(lastEventText = "NEW HOST NOT FOUND") }
                }
            }, 20_000L)
        }
    }

    fun syncLocalProfile(username: String, weaponId: String) {
        localUsername = sanitizeName(username)
        localWeaponId = "$weaponId~${com.example.ui.components.GameSettings.level}~${com.example.ui.components.GameSettings.team}"
        val currentState = _uiState.value
        if (currentState.role == LobbyRole.HOST) {
            rebuildAndBroadcastHostRoster()
        } else if (currentState.connectedHostEndpointId != null) {
            sendProfileToHost(currentState.connectedHostEndpointId)
        }
    }

    private fun handleResult(endpointId: String, statusCode: Int) {
            val profile = peerProfiles[endpointId]
                ?: PeerProfile("PILOT", WeaponCatalog.weapons.first().id)
            _uiState.update { current ->
                current.copy(
                    incomingRequests = current.incomingRequests.filterNot { it.endpointId == endpointId }
                )
            }

            when (statusCode) {
                ConnectionsStatusCodes.STATUS_OK -> {
                    connectedEndpoints.add(endpointId)
                    if (migratingClient) {
                        migratingClient = false
                        connectionsClient.stopDiscovery()
                        sendProfileToHost(endpointId)
                        connectionsClient.sendPayload(
                            endpointId,
                            Payload.fromBytes("REJOIN|$rejoinId".toByteArray(StandardCharsets.UTF_8))
                        )
                        _uiState.update { it.copy(connectedHostEndpointId = endpointId, statusText = "New host linked") }
                        return
                    }
                    val role = _uiState.value.role
                    if (role == LobbyRole.HOST) {
                        assignUniqueColorIfMissing(endpointId)
                        rebuildAndBroadcastHostRoster()
                        _uiState.update { state ->
                            state.copy(
                                errorText = null,
                                statusText = "Linked with ${profile.username} (${connectedEndpoints.size} connected)"
                            )
                        }
                    } else {
                        // Client connected to host; stop active discovery to stabilize link.
                        connectionsClient.stopDiscovery()
                        sendProfileToHost(endpointId)
                        _uiState.update { state ->
                            state.copy(
                                isDiscovering = false,
                                pendingOutgoingEndpointId = null,
                                connectedHostEndpointId = endpointId,
                                errorText = null,
                                discoveredPeers = state.discoveredPeers.map {
                                    if (it.endpointId == endpointId) {
                                        it.copy(isConnected = true, isRequestSent = false)
                                    } else {
                                        it
                                    }
                                },
                                connectedSquad = listOf(
                                    SquadMember(
                                        id = HOST_ID,
                                        username = profile.username,
                                        weaponId = profile.weaponId,
                                        colorId = PlayerBandColor.RED.id,
                                        isHost = true,
                                        isLocal = false
                                    ),
                                    SquadMember(
                                        id = LOCAL_PENDING_ID,
                                        username = localUsername,
                                        weaponId = localWeaponId,
                                        colorId = PlayerBandColor.BLUE.id,
                                        isHost = false,
                                        isLocal = true
                                    )
                                ),
                                statusText = "Linked to ${profile.username}"
                            )
                        }
                    }
                }

                ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED -> {
                    _uiState.update { state ->
                        state.copy(
                            pendingOutgoingEndpointId = if (state.pendingOutgoingEndpointId == endpointId) {
                                null
                            } else {
                                state.pendingOutgoingEndpointId
                            },
                            discoveredPeers = state.discoveredPeers.map {
                                if (it.endpointId == endpointId) it.copy(isRequestSent = false) else it
                            },
                            statusText = "Request declined by ${profile.username}"
                        )
                    }
                }

                else -> {
                    _uiState.update { state ->
                        state.copy(
                            pendingOutgoingEndpointId = if (state.pendingOutgoingEndpointId == endpointId) {
                                null
                            } else {
                                state.pendingOutgoingEndpointId
                            },
                            discoveredPeers = state.discoveredPeers.map {
                                if (it.endpointId == endpointId) it.copy(isRequestSent = false) else it
                            },
                            errorText = "Connection failed (${statusCode})",
                            statusText = "Link attempt failed"
                        )
                    }
                }
            }
        }

    private fun handleDisconnected(endpointId: String) {
            val lostName = peerProfiles[endpointId]?.username ?: "Pilot"
            connectedEndpoints.remove(endpointId)
            peerColorByEndpoint.remove(endpointId)
            val role = _uiState.value.role
            if (role == LobbyRole.HOST) {
                if (isInMatch) {
                    hostHpMap[endpointId] = 0
                    broadcastHpSnapshot()
                    evaluateWinnerOnHost()
                }
                rebuildAndBroadcastHostRoster()
                _uiState.update { state ->
                    state.copy(
                        incomingRequests = state.incomingRequests.filterNot { it.endpointId == endpointId },
                        statusText = "$lostName left the squad"
                    )
                }
            } else {
                val wasHost = _uiState.value.connectedHostEndpointId == endpointId
                val match = _matchState.value
                if (wasHost && online == null && successorId != null && match.outcome == MatchOutcome.ACTIVE &&
                    match.hpByPlayerId.isNotEmpty()
                ) {
                    migrateHost()
                    return
                }
                _uiState.update { state ->
                    state.copy(
                        connectedHostEndpointId = if (wasHost) null else state.connectedHostEndpointId,
                        connectedSquad = if (wasHost) {
                            listOf(localMember(isHost = false, color = PlayerBandColor.RED))
                        } else {
                            state.connectedSquad.filterNot { it.id == endpointId }
                        },
                        discoveredPeers = state.discoveredPeers.map {
                            if (it.endpointId == endpointId) {
                                it.copy(isConnected = false, isRequestSent = false)
                            } else {
                                it
                            }
                        },
                        statusText = if (wasHost) "Disconnected from host $lostName" else "$lostName disconnected"
                    )
                }
            }
        }

    private var online: OnlineLink? = null

    // Latest positions of the players in this room, kept only in memory.
    private val positions = java.util.concurrent.ConcurrentHashMap<String, Fix>()
    var myFix: Fix? = null
        private set

    fun positionOf(playerId: String): Fix? = positions[playerId]

    fun sharePosition(fix: Fix) {
        myFix = fix
        net("*", "POS|${fix.lat}|${fix.lon}|${fix.accuracyM}")
    }

    /** Clothes seen on a player that GPS singled out. Never replaces their own scan. */
    fun shareSeenLook(playerId: String, data: String) {
        if (_uiState.value.role == LobbyRole.HOST) {
            if (AppearanceStore.get(playerId) == null && AppearanceStore.put(playerId, data)) broadcastLooks()
        } else {
            val host = _uiState.value.connectedHostEndpointId ?: return
            transmit(host, Payload.fromBytes("SEEN|$playerId|$data".toByteArray(StandardCharsets.UTF_8)))
        }
    }

    private fun onPosition(from: String, parts: List<String>) {
        val id = if (from == _uiState.value.connectedHostEndpointId) HOST_ID else from
        if (_uiState.value.connectedSquad.none { it.id == id && !it.isLocal }) return
        val lat = parts.getOrNull(1)?.toDoubleOrNull() ?: return
        val lon = parts.getOrNull(2)?.toDoubleOrNull() ?: return
        val accuracy = parts.getOrNull(3)?.toFloatOrNull() ?: return
        positions[id] = Fix(lat, lon, accuracy, SystemClock.elapsedRealtime())
    }

    private fun transmit(to: String, payload: Payload) {
        if (online == null) {
            connectionsClient.sendPayload(to, payload)
        } else {
            val bytes = payload.asBytes() ?: return
            net(to, String(bytes, StandardCharsets.UTF_8))
        }
    }

    private fun transmit(to: List<String>, payload: Payload) {
        val link = online
        if (link != null && to.size > 1 && to.size == connectedEndpoints.size) {
            // One upload for the whole room; the server copies it to everyone.
            payload.asBytes()?.let { net("*", String(it, StandardCharsets.UTF_8)) }
        } else {
            to.forEach { transmit(it, payload) }
        }
    }

    private var myOnlineId: String? = null

    // Optional Bluetooth path. Every message goes both ways and the first copy wins,
    // so near players keep playing when the internet is slow or gone.
    private var boost: NearbyBoost? = null
    private val _boostPeers = MutableStateFlow(-1) // -1 off, else players linked over Bluetooth
    val boostPeers: StateFlow<Int> = _boostPeers.asStateFlow()

    private var sendSeq = 0L
    private val seen = mutableSetOf<String>()
    private val newest = mutableMapOf<String, Long>()
    private val lastHeard = mutableMapOf<String, Long>()
    private var lastEcho = 0L
    private var linkDown = false

    private fun net(target: String, message: String) {
        val wrapped = "#${++sendSeq}|$message"
        online?.send(target, wrapped)
        boost?.send(target, wrapped)
    }

    /** Null when this message already arrived by the other path or is out of date. */
    private fun unwrap(from: String, message: String): String? {
        if (!message.startsWith("#")) return message
        val bar = message.indexOf('|')
        val n = message.substring(1, bar.coerceAtLeast(1)).toLongOrNull() ?: return null
        lastHeard[from] = SystemClock.elapsedRealtime()
        if (!seen.add("$from:$n")) return null
        val body = message.substring(bar + 1)
        val kind = body.substringBefore('|')
        if (kind == "HP" || kind == "ROSTER" || kind == "POS") {
            // A late copy must not undo newer state.
            if (n < (newest["$from:$kind"] ?: 0L)) return null
            newest["$from:$kind"] = n
        }
        return body
    }

    /** Call once Bluetooth is on and allowed. Safe to call again. */
    fun startBoost() {
        val me = myOnlineId ?: return
        if (boost != null || online == null) return
        val created = NearbyBoost(
            appContext, OnlineStatus.room, me,
            onMessage = { from, text -> mainHandler.post { if (online != null) onOnlineMessage(from, text) } },
            onChange = { count -> mainHandler.post { if (boost != null) _boostPeers.value = count } }
        )
        boost = created
        _boostPeers.value = 0
        created.start(onFail = { mainHandler.post { if (boost === created) stopBoost() } })
    }

    fun stopBoost() {
        boost?.stop()
        boost = null
        _boostPeers.value = -1
    }

    // ---- who is still there ----

    private fun resetPresence() {
        val now = SystemClock.elapsedRealtime()
        connectedEndpoints.forEach { lastHeard[it] = now }
        _uiState.value.connectedHostEndpointId?.let { lastHeard[it] = now }
        lastEcho = now
    }

    private fun heartbeat(link: OnlineLink) {
        if (link !== online) return
        net("*", "HB")
        checkPresence()
        if (link === online) mainHandler.postDelayed({ heartbeat(link) }, 2000L)
    }

    private fun checkPresence() {
        if (!isInMatch) return
        val match = _matchState.value
        val now = SystemClock.elapsedRealtime()
        val isHost = _uiState.value.role == LobbyRole.HOST
        val contested = match.hpByPlayerId.values.count { it > 0 } > 1
        if (!contested || (!isHost && match.outcome != MatchOutcome.ACTIVE)) return
        val peers = if (isHost) connectedEndpoints.toList()
        else listOfNotNull(_uiState.value.connectedHostEndpointId)
        val silent = peers.filter { now - (lastHeard[it] ?: now) > SILENCE_MS }
        val allSilent = silent.size == peers.size
        val iAmOffline = allSilent && (linkDown || now - lastEcho > SILENCE_MS)
        // Blame the others only when my own side is proven to work, or someone else still answers.
        val myLinkWorks = !linkDown && now - lastEcho < 5_000L
        when {
            iAmOffline && match.outcome == MatchOutcome.ACTIVE -> endMatchNow(false, "CONNECTION LOST", "Internet connection lost")
            silent.isEmpty() || (!myLinkWorks && allSilent) -> Unit
            isHost -> silent.forEach { dropPeer(it) }
            else -> hostGone()
        }
    }

    /** Host side: a player stopped answering, so he is out of the match. */
    private fun dropPeer(id: String) {
        val name = peerProfiles[id]?.username ?: "PILOT"
        net(id, "DROPPED")
        handleDisconnected(id)
        announceIfWon("$name LOST CONNECTION")
    }

    private fun announceIfWon(text: String) {
        if (_matchState.value.outcome == MatchOutcome.WIN) _matchState.update { it.copy(lastEventText = text) }
    }

    /** A guest lost the host, so nobody can referee the rest of the match. */
    private fun hostGone() {
        val match = _matchState.value
        val host = _uiState.value.connectedHostEndpointId
        val others = match.hpByPlayerId.count { (id, hp) ->
            hp > 0 && id != match.myPlayerId && id != HOST_ID && id != host
        }
        val won = match.myHp > 0 && others == 0
        endMatchNow(won, if (won) "HOST LOST CONNECTION" else "HOST LEFT, MATCH OVER", "The host left")
    }

    /** Shows the result, then closes the room but leaves the result on screen. */
    private fun endMatchNow(won: Boolean, text: String, lobbyText: String) {
        _matchState.update {
            it.copy(
                outcome = if (won) MatchOutcome.WIN else MatchOutcome.LOSE,
                winnerName = if (won) localUsername else it.winnerName,
                lastEventText = text
            )
        }
        stopAll(resetToIdle = false)
        _uiState.value = LobbyUiState(errorText = lobbyText, statusText = "Online room closed")
    }

    private fun onPeerLeftServer(id: String) {
        // Still within Bluetooth reach: the heartbeat decides, not the server.
        if (isInMatch && boost != null && SystemClock.elapsedRealtime() - (lastHeard[id] ?: 0L) < 5000L &&
            (_boostPeers.value > 0)
        ) return
        val isHost = _uiState.value.role == LobbyRole.HOST
        val isHostId = !isHost && id == _uiState.value.connectedHostEndpointId
        when {
            isHostId && !isInMatch -> leaveWithError("The host closed the room")
            isHostId && _matchState.value.outcome == MatchOutcome.ACTIVE -> hostGone()
            isHost && isInMatch && id in connectedEndpoints -> dropPeer(id)
            id in connectedEndpoints -> handleDisconnected(id)
        }
    }

    /** A message to our own id comes straight back, which measures the ping. */
    private fun measurePing(link: OnlineLink) {
        if (link !== online) return
        myOnlineId?.let { link.send(it, "PING|${android.os.SystemClock.elapsedRealtime()}") }
        mainHandler.postDelayed({ measurePing(link) }, 3000L)
    }

    /** Creates or joins an internet room. */
    fun startOnline(host: Boolean, room: String, username: String, weaponId: String) {
        stopAll(resetToIdle = true)
        localUsername = sanitizeName(username)
        localWeaponId = "$weaponId~${com.example.ui.components.GameSettings.level}~${com.example.ui.components.GameSettings.team}"
        isInMatch = false
        hasActiveSession = true
        _uiState.value = LobbyUiState(
            role = if (host) LobbyRole.HOST else LobbyRole.CLIENT,
            connectedSquad = if (host) listOf(localMember(isHost = true, color = PlayerBandColor.RED)) else emptyList(),
            isAdvertising = host,
            statusText = "Online room $room"
        )
        myOnlineId = null
        OnlineStatus.room = room
        online = OnlineLink(
            room,
            onMessage = { link, from, message ->
                mainHandler.post { if (link === online) onOnlineMessage(from, message) }
            },
            onFail = { link, code ->
                mainHandler.post { if (link === online) onOnlineLost(code) }
            }
        )
    }

    private fun onOnlineMessage(from: String, raw: String) {
        if (from == myOnlineId && !raw.startsWith("PING")) return
        val message = unwrap(from, raw) ?: return
        if (message == "HB") return
        if (message == "DROPPED") {
            if (isInMatch && from == _uiState.value.connectedHostEndpointId &&
                _matchState.value.outcome == MatchOutcome.ACTIVE
            ) endMatchNow(false, "CONNECTION LOST", "Connection was lost")
            return
        }
        val isHost = _uiState.value.role == LobbyRole.HOST
        val parts = message.split("|")
        val weapon = parts.getOrNull(2) ?: localWeaponId
        when {
            from == "server" && parts[0] == "YOU" -> {
                myOnlineId = parts.getOrNull(1)
                online?.let { measurePing(it); heartbeat(it) }
                if (!isHost) {
                    net("*", "JOIN|$localUsername|$localWeaponId")
                    // A wrong code opens an empty room, so give up if no host answers.
                    val link = online
                    mainHandler.postDelayed({
                        if (link === online && connectedEndpoints.isEmpty()) {
                            leaveWithError("Room not found or match already started. Check the code.")
                        }
                    }, 8000L)
                }
            }
            parts[0] == "PING" -> {
                if (from == myOnlineId) {
                    lastEcho = SystemClock.elapsedRealtime()
                    val sent = parts.getOrNull(1)?.toLongOrNull() ?: return
                    OnlineStatus.ping = (android.os.SystemClock.elapsedRealtime() - sent).toInt()
                }
            }
            from == "server" && parts[0] == "LEFT" -> parts.getOrNull(1)?.let { onPeerLeftServer(it) }
            from == "server" -> Unit
            parts[0] == "POS" -> onPosition(from, parts)
            parts[0] == "JOIN" -> if (isHost && !isInMatch && connectedEndpoints.size < MAX_ROOM_PLAYERS - 1) {
                peerProfiles[from] = PeerProfile(sanitizeName(parts.getOrElse(1) { "PILOT" }), weapon)
                net(from, "HOSTIS|$localUsername|$localWeaponId")
                handleResult(from, ConnectionsStatusCodes.STATUS_OK)
            }
            parts[0] == "HOSTIS" -> if (!isHost && from !in connectedEndpoints) {
                peerProfiles[from] = PeerProfile(parts.getOrElse(1) { "HOST" }, weapon)
                handleResult(from, ConnectionsStatusCodes.STATUS_OK)
            }
            else -> handlePayloadMessage(from, message)
        }
    }

    private fun onOnlineLost(code: Int?) {
        if (linkDown) return
        OnlineStatus.ping = -1
        // In a match, Bluetooth may still reach the others; the heartbeat decides.
        if (code != 403 && isInMatch) {
            linkDown = true
            checkPresence()
            return
        }
        // The server answers 403 when the room already has the maximum players.
        leaveWithError(if (code == 403) "Room is full" else "Internet connection lost")
    }

    private fun leaveWithError(message: String) {
        stopAll(resetToIdle = true)
        _uiState.update { it.copy(errorText = message, statusText = "Online room closed") }
    }

    fun startHosting(username: String, weaponId: String) {
        if (hasActiveSession) {
            stopAll(resetToIdle = false)
        }
        localUsername = sanitizeName(username)
        localWeaponId = "$weaponId~${com.example.ui.components.GameSettings.level}~${com.example.ui.components.GameSettings.team}"
        isInMatch = false

        val preflightError = checkRadioPreflight()
        if (preflightError != null) {
            Log.w(TAG, "startHosting blocked: $preflightError")
            _uiState.value = LobbyUiState(
                role = LobbyRole.IDLE,
                isRadioIssue = true,
                errorText = preflightError,
                statusText = "Wireless radio unavailable"
            )
            return
        }

        val options = AdvertisingOptions.Builder()
            .setStrategy(Strategy.P2P_STAR)
            .build()

        hasActiveSession = true
        _uiState.value = LobbyUiState(
            role = LobbyRole.HOST,
            isAdvertising = false,
            connectedSquad = listOf(localMember(isHost = true, color = PlayerBandColor.RED)),
            statusText = "Initializing P2P_STAR beacon…"
        )

        connectionsClient.startAdvertising(
            encodeEndpointName(localUsername, localWeaponId),
            SERVICE_ID,
            connectionLifecycleCallback,
            options
        ).addOnSuccessListener {
            _uiState.update {
                it.copy(
                    isAdvertising = true,
                    isRadioIssue = false,
                    errorText = null,
                    statusText = "Broadcasting as $localUsername…"
                )
            }
        }.addOnFailureListener { e ->
            hasActiveSession = false
            val radioIssue = isRadioFailure(e)
            val msg = formatNearbyError(e)
            if (radioIssue) {
                Log.w(TAG, "startAdvertising radio unavailable: $msg")
            } else {
                Log.e(TAG, "startAdvertising failed", e)
            }
            _uiState.update {
                it.copy(
                    role = LobbyRole.IDLE,
                    isAdvertising = false,
                    isRadioIssue = radioIssue,
                    connectedSquad = emptyList(),
                    errorText = msg,
                    statusText = if (radioIssue) "Wireless radio unavailable" else "Unable to start hosting"
                )
            }
        }
    }

    fun startJoining(username: String, weaponId: String) {
        if (hasActiveSession) {
            stopAll(resetToIdle = false)
        }
        localUsername = sanitizeName(username)
        localWeaponId = "$weaponId~${com.example.ui.components.GameSettings.level}~${com.example.ui.components.GameSettings.team}"
        isInMatch = false

        val preflightError = checkRadioPreflight()
        if (preflightError != null) {
            Log.w(TAG, "startJoining blocked: $preflightError")
            _uiState.value = LobbyUiState(
                role = LobbyRole.IDLE,
                isRadioIssue = true,
                errorText = preflightError,
                statusText = "Wireless radio unavailable"
            )
            return
        }

        val options = DiscoveryOptions.Builder()
            .setStrategy(Strategy.P2P_STAR)
            .build()

        hasActiveSession = true
        _uiState.value = LobbyUiState(
            role = LobbyRole.CLIENT,
            isDiscovering = false,
            connectedSquad = listOf(localMember(isHost = false, color = PlayerBandColor.BLUE)),
            statusText = "Starting P2P_STAR scanner…"
        )

        connectionsClient.startDiscovery(
            SERVICE_ID,
            endpointDiscoveryCallback,
            options
        ).addOnSuccessListener {
            _uiState.update {
                it.copy(
                    isDiscovering = true,
                    isRadioIssue = false,
                    errorText = null,
                    statusText = "Scanning for nearby hosts…"
                )
            }
        }.addOnFailureListener { e ->
            hasActiveSession = false
            val radioIssue = isRadioFailure(e)
            val msg = formatNearbyError(e)
            if (radioIssue) {
                Log.w(TAG, "startDiscovery radio unavailable: $msg")
            } else {
                Log.e(TAG, "startDiscovery failed", e)
            }
            _uiState.update {
                it.copy(
                    role = LobbyRole.IDLE,
                    isDiscovering = false,
                    isRadioIssue = radioIssue,
                    connectedSquad = emptyList(),
                    errorText = msg,
                    statusText = if (radioIssue) "Wireless radio unavailable" else "Unable to scan nearby"
                )
            }
        }
    }

    fun sendJoinRequest(endpointId: String) {
        val target = _uiState.value.discoveredPeers.firstOrNull { it.endpointId == endpointId }
            ?: return

        _uiState.update { state ->
            state.copy(
                pendingOutgoingEndpointId = endpointId,
                errorText = null,
                discoveredPeers = state.discoveredPeers.map {
                    if (it.endpointId == endpointId) it.copy(isRequestSent = true) else it
                },
                statusText = "Requesting link with ${target.username}…"
            )
        }

        connectionsClient.requestConnection(
            encodeEndpointName(localUsername, localWeaponId),
            endpointId,
            connectionLifecycleCallback
        ).addOnFailureListener { e ->
            Log.e(TAG, "requestConnection failed", e)
            _uiState.update { state ->
                state.copy(
                    pendingOutgoingEndpointId = null,
                    errorText = formatNearbyError(e),
                    discoveredPeers = state.discoveredPeers.map {
                        if (it.endpointId == endpointId) it.copy(isRequestSent = false) else it
                    },
                    statusText = "Could not reach ${target.username}"
                )
            }
        }
    }

    fun acceptRequest(endpointId: String) {
        val req = _uiState.value.incomingRequests.firstOrNull { it.endpointId == endpointId }
        connectionsClient.acceptConnection(endpointId, payloadCallback)
            .addOnSuccessListener {
                _uiState.update { state ->
                    state.copy(
                        incomingRequests = state.incomingRequests.filterNot { it.endpointId == endpointId },
                        statusText = "Linking with ${req?.username ?: "pilot"}…"
                    )
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "acceptConnection failed", e)
                _uiState.update {
                    it.copy(
                        incomingRequests = it.incomingRequests.filterNot { r -> r.endpointId == endpointId },
                        errorText = formatNearbyError(e),
                        statusText = "Failed to accept request"
                    )
                }
            }
    }

    fun rejectRequest(endpointId: String) {
        connectionsClient.rejectConnection(endpointId)
        _uiState.update { state ->
            state.copy(
                incomingRequests = state.incomingRequests.filterNot { it.endpointId == endpointId },
                statusText = "Request declined"
            )
        }
    }

    fun startMatch() {
        val state = _uiState.value
        if (state.role != LobbyRole.HOST || connectedEndpoints.isEmpty()) return

        initializeMatchStateOnHost()
        isInMatch = true
        resetPresence()
        rebuildAndBroadcastHostRoster()

        val startPayload = Payload.fromBytes(CMD_START_MATCH.toByteArray(StandardCharsets.UTF_8))
        transmit(connectedEndpoints.toList(), startPayload)
        broadcastHpSnapshot()

        if (online == null) connectionsClient.stopAdvertising()
        _uiState.update {
            it.copy(
                isAdvertising = false,
                statusText = "Match live!"
            )
        }
        _matchStartedEvent.tryEmit(Unit)
    }

    /**
     * Sends damage to a detected enemy player with the attacker's current compass heading
     * so the host can check ±60° Shield Wall directional blocking.
     */
    fun reportHit(
        targetPlayerId: String,
        targetName: String,
        damage: Int,
        isHeadshot: Boolean,
        attackerHeadingDeg: Float
    ) {
        val currentMatch = _matchState.value
        if (currentMatch.outcome != MatchOutcome.ACTIVE || currentMatch.myHp <= 0) return

        val role = _uiState.value.role
        val normalizedHeading = CompassHeadingTracker.normalizeDeg(attackerHeadingDeg)
        if (role == LobbyRole.HOST) {
            applyDamageOnHost(
                targetId = targetPlayerId,
                damage = damage,
                isHeadshot = isHeadshot,
                attackerId = HOST_ID,
                attackerName = localUsername,
                attackerHeadingDeg = normalizedHeading
            )
        } else {
            val hostEndpointId = _uiState.value.connectedHostEndpointId ?: return
            val cmd = "$PREFIX_DMG${sanitizeToken(targetPlayerId)}|$damage|${if (isHeadshot) "1" else "0"}|${sanitizeToken(localUsername)}|${normalizedHeading.toInt()}"
            transmit(
                hostEndpointId,
                Payload.fromBytes(cmd.toByteArray(StandardCharsets.UTF_8))
            )
            // Only emit optimistic hit marker if target isn't currently shielded from our angle
            val targetShield = currentMatch.activeShields[targetPlayerId]
            val now = SystemClock.elapsedRealtime()
            val blockedLocally = targetShield != null &&
                targetShield.expiresAtElapsedMs > now &&
                CompassHeadingTracker.isShotBlockedByShield(targetShield.headingDeg, normalizedHeading)
            emitLocalFeedback(
                HitFeedback(
                    type = when {
                        blockedLocally -> HitMarkerType.SHIELD_BLOCKED
                        isHeadshot -> HitMarkerType.HEADSHOT
                        else -> HitMarkerType.BODY
                    },
                    damage = if (blockedLocally) 0 else damage,
                    targetName = targetName,
                    eventId = feedbackSeq.getAndIncrement()
                )
            )
        }
    }

    /**
     * Deploys a 6-second directional Shield Wall locked to the player's current compass bearing.
     * Each player gets 3 uses per match.
     */
    fun activateShield(headingDeg: Float): Boolean {
        val currentMatch = _matchState.value
        val now = SystemClock.elapsedRealtime()
        if (currentMatch.outcome != MatchOutcome.ACTIVE || currentMatch.myHp <= 0) return false
        if (currentMatch.shieldUsesLeft <= 0) return false
        val existing = currentMatch.activeShields[currentMatch.myPlayerId]
        if (existing != null && existing.expiresAtElapsedMs > now) return false

        val normalizedHeading = CompassHeadingTracker.normalizeDeg(headingDeg)
        val expiresAt = now + MatchUiState.SHIELD_DURATION_MS
        val shield = ActiveShield(
            playerId = currentMatch.myPlayerId,
            headingDeg = normalizedHeading,
            expiresAtElapsedMs = expiresAt
        )

        _matchState.update { state ->
            state.copy(
                shieldUsesLeft = (state.shieldUsesLeft - 1).coerceAtLeast(0),
                activeShields = state.activeShields + (state.myPlayerId to shield)
            )
        }

        val role = _uiState.value.role
        if (role == LobbyRole.HOST) {
            hostShieldMap[HOST_ID] = shield
            val cmd = "$PREFIX_SHIELD$HOST_ID|${normalizedHeading.toInt()}|${MatchUiState.SHIELD_DURATION_MS}"
            if (connectedEndpoints.isNotEmpty()) {
                transmit(
                    connectedEndpoints.toList(),
                    Payload.fromBytes(cmd.toByteArray(StandardCharsets.UTF_8))
                )
            }
        } else {
            val hostEndpointId = _uiState.value.connectedHostEndpointId
            if (hostEndpointId != null) {
                val cmd = "$PREFIX_SHIELD${sanitizeToken(currentMatch.myPlayerId)}|${normalizedHeading.toInt()}|${MatchUiState.SHIELD_DURATION_MS}"
                transmit(
                    hostEndpointId,
                    Payload.fromBytes(cmd.toByteArray(StandardCharsets.UTF_8))
                )
            }
        }
        return true
    }

    /**
     * Requests a health box heal (host-authoritative, capped at 100 HP).
     */
    fun reportHeal(amount: Int) {
        val currentMatch = _matchState.value
        if (currentMatch.outcome != MatchOutcome.ACTIVE || currentMatch.myHp <= 0 || amount <= 0) return

        val role = _uiState.value.role
        if (role == LobbyRole.HOST) {
            applyHealOnHost(HOST_ID, amount)
        } else {
            val hostEndpointId = _uiState.value.connectedHostEndpointId ?: return
            val cmd = "$PREFIX_HEAL${sanitizeToken(currentMatch.myPlayerId)}|$amount"
            transmit(
                hostEndpointId,
                Payload.fromBytes(cmd.toByteArray(StandardCharsets.UTF_8))
            )
            emitLocalFeedback(
                HitFeedback(
                    type = HitMarkerType.HEAL,
                    damage = amount,
                    eventId = feedbackSeq.getAndIncrement()
                )
            )
        }
    }

    fun pruneExpiredShields() {
        val now = SystemClock.elapsedRealtime()
        hostShieldMap.entries.removeAll { it.value.expiresAtElapsedMs <= now }
        _matchState.update { state ->
            if (state.activeShields.values.any { it.expiresAtElapsedMs <= now }) {
                state.copy(activeShields = state.activeShields.filterValues { it.expiresAtElapsedMs > now })
            } else {
                state
            }
        }
    }

    fun setHealthBoxPopup(popup: com.example.model.HealthBoxPopup?) {
        _matchState.update { it.copy(healthBoxPopup = popup) }
    }

    fun emitMissFeedback() {
        emitLocalFeedback(
            HitFeedback(
                type = HitMarkerType.MISS,
                damage = 0,
                eventId = feedbackSeq.getAndIncrement()
            )
        )
    }

    private fun eliminateOnHost(playerId: String) {
        if (!isInMatch || (hostHpMap[playerId] ?: 0) <= 0) return
        if (hostHpMap.values.count { it > 0 } <= 1) return
        hostHpMap[playerId] = 0
        updateHostMatchUi()
        broadcastHpSnapshot()
        evaluateWinnerOnHost()
    }

    fun returnToLobbyFromMatch() {
        val state = _uiState.value
        if (state.role == LobbyRole.HOST) {
            // Host leaves the fight but keeps refereeing until the others finish.
            eliminateOnHost(HOST_ID)
        } else {
            val hostEndpointId = state.connectedHostEndpointId
            if (hostEndpointId != null && _matchState.value.outcome == MatchOutcome.ACTIVE) {
                transmit(
                    hostEndpointId,
                    Payload.fromBytes(CMD_LEFT_MATCH.toByteArray(StandardCharsets.UTF_8))
                )
            }
            isInMatch = false
        }
        if (state.role == LobbyRole.HOST && online == null) {
            val options = AdvertisingOptions.Builder()
                .setStrategy(Strategy.P2P_STAR)
                .build()
            connectionsClient.startAdvertising(
                encodeEndpointName(localUsername, localWeaponId),
                SERVICE_ID,
                connectionLifecycleCallback,
                options
            ).addOnSuccessListener {
                _uiState.update {
                    it.copy(
                        isAdvertising = true,
                        statusText = "Hosting squad (${connectedEndpoints.size} linked)"
                    )
                }
            }
        }
        _matchState.value = MatchUiState()
    }

    fun stopAll(resetToIdle: Boolean = true) {
        val wasOnline = online != null
        positions.clear()
        myFix = null
        stopBoost()
        sendSeq = 0L
        seen.clear()
        newest.clear()
        lastHeard.clear()
        linkDown = false
        online?.close()
        online = null
        OnlineStatus.reset()
        if (hasActiveSession && wasOnline) {
            hasActiveSession = false
        }
        if (hasActiveSession) {
            connectionsClient.stopAdvertising()
            connectionsClient.stopDiscovery()
            connectionsClient.stopAllEndpoints()
            hasActiveSession = false
        }
        isInMatch = false
        connectedEndpoints.clear()
        peerProfiles.clear()
        peerColorByEndpoint.clear()
        AppearanceStore.clear()
        hostHpMap.clear()
        hostShieldMap.clear()
        assignedPlayerId = null
        successorId = null
        migratingClient = false
        hostColor = PlayerBandColor.RED
        pendingRejoin.clear()
        mainHandler.removeCallbacksAndMessages(null)
        if (resetToIdle) {
            _uiState.value = LobbyUiState()
            _matchState.value = MatchUiState()
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorText = null, isRadioIssue = false) }
    }

    // --- Host-authoritative match state management ---

    private fun initializeMatchStateOnHost() {
        hostHpMap.clear()
        hostShieldMap.clear()
        hostHpMap[HOST_ID] = MatchUiState.MAX_HP
        connectedEndpoints.forEach { epId ->
            hostHpMap[epId] = MatchUiState.MAX_HP
        }
        matchHadMultiplePlayers = hostHpMap.size >= 2
        _matchState.value = MatchUiState(
            hpByPlayerId = hostHpMap.toMap(),
            myPlayerId = HOST_ID,
            myHp = MatchUiState.MAX_HP,
            outcome = MatchOutcome.ACTIVE,
            shieldUsesLeft = MatchUiState.MAX_SHIELD_USES,
            activeShields = emptyMap()
        )
    }

    private fun applyDamageOnHost(
        targetId: String,
        damage: Int,
        isHeadshot: Boolean,
        attackerId: String,
        attackerName: String,
        attackerHeadingDeg: Float? = null
    ) {
        if (!isInMatch || damage <= 0) return
        val attackerHp = hostHpMap[attackerId] ?: return
        if (attackerHp <= 0) return
        val currentTargetHp = hostHpMap[targetId] ?: return
        if (currentTargetHp <= 0) return

        val now = SystemClock.elapsedRealtime()
        hostShieldMap.entries.removeAll { it.value.expiresAtElapsedMs <= now }
        val targetShield = hostShieldMap[targetId]
        val targetName = _uiState.value.connectedSquad
            .firstOrNull { it.id == targetId }?.username ?: "PILOT"

        // Block damage if defender has an active Shield Wall facing the attacker (±60°)
        if (targetShield != null && attackerHeadingDeg != null &&
            CompassHeadingTracker.isShotBlockedByShield(targetShield.headingDeg, attackerHeadingDeg)
        ) {
            val blockedCmd = "$PREFIX_SHIELD_BLOCKED${sanitizeToken(targetId)}|${sanitizeToken(attackerId)}|${sanitizeToken(targetName)}"
            if (connectedEndpoints.isNotEmpty()) {
                transmit(
                    connectedEndpoints.toList(),
                    Payload.fromBytes(blockedCmd.toByteArray(StandardCharsets.UTF_8))
                )
            }
            if (attackerId == HOST_ID || targetId == HOST_ID) {
                emitLocalFeedback(
                    HitFeedback(
                        type = HitMarkerType.SHIELD_BLOCKED,
                        damage = 0,
                        targetName = targetName,
                        eventId = feedbackSeq.getAndIncrement()
                    )
                )
            }
            updateHostMatchUi(eventText = "$targetName SHIELD BLOCKED $attackerName")
            return
        }

        val updatedHp = (currentTargetHp - damage).coerceAtLeast(0)
        hostHpMap[targetId] = updatedHp
        if (updatedHp == 0) {
            KillFeed.add(targetName, attackerName, attackerId == HOST_ID)
            if (connectedEndpoints.isNotEmpty()) {
                val cmd = "KILL|$attackerId|${sanitizeToken(attackerName)}|${sanitizeToken(targetName)}"
                transmit(
                    connectedEndpoints.toList(),
                    Payload.fromBytes(cmd.toByteArray(StandardCharsets.UTF_8))
                )
            }
        }

        // If host fired the shot, show crisp hit marker on host
        if (attackerId == HOST_ID) {
            emitLocalFeedback(
                HitFeedback(
                    type = if (isHeadshot) HitMarkerType.HEADSHOT else HitMarkerType.BODY,
                    damage = damage,
                    targetName = targetName,
                    eventId = feedbackSeq.getAndIncrement()
                )
            )
        } else if (targetId == HOST_ID) {
            emitLocalFeedback(
                HitFeedback(
                    type = HitMarkerType.DAMAGE_TAKEN,
                    damage = damage,
                    targetName = attackerName,
                    eventId = feedbackSeq.getAndIncrement()
                )
            )
        }

        val eventText = if (isHeadshot) {
            "$attackerName HEADSHOT $targetName (-$damage)"
        } else {
            "$attackerName hit $targetName (-$damage)"
        }

        updateHostMatchUi(eventText = eventText)
        broadcastHpSnapshot(eventText = eventText)
        evaluateWinnerOnHost()
    }

    private fun applyHealOnHost(playerId: String, amount: Int) {
        if (!isInMatch || amount <= 0) return
        val currentHp = hostHpMap[playerId] ?: return
        if (currentHp <= 0) return

        val nextHp = (currentHp + amount).coerceAtMost(MatchUiState.MAX_HP)
        hostHpMap[playerId] = nextHp
        val gained = nextHp - currentHp
        val playerName = _uiState.value.connectedSquad
            .firstOrNull { it.id == playerId }?.username ?: "PILOT"

        if (playerId == HOST_ID) {
            emitLocalFeedback(
                HitFeedback(
                    type = HitMarkerType.HEAL,
                    damage = gained,
                    eventId = feedbackSeq.getAndIncrement()
                )
            )
        }
        val eventText = if (gained > 0) "$playerName healed +$gained HP" else "$playerName at MAX HP"
        updateHostMatchUi(eventText = eventText)
        broadcastHpSnapshot(eventText = eventText)
    }

    private fun evaluateWinnerOnHost() {
        if (!matchHadMultiplePlayers) return
        val aliveEntries = hostHpMap.entries.filter { it.value > 0 }
        // In team mode the match also ends when only one side is left standing.
        val sides = aliveEntries.map { e ->
            com.example.ui.components.Teams.of(_uiState.value.connectedSquad.firstOrNull { it.id == e.key }?.weaponId)
        }
        val oneSide = sides.isNotEmpty() && sides.first().isNotEmpty() && sides.distinct().size == 1
        if (aliveEntries.size == 1 || oneSide) {
            val winnerId = aliveEntries.first().key
            val winnerName = _uiState.value.connectedSquad
                .firstOrNull { it.id == winnerId }?.username ?: "PILOT"
            val winnerCmd = "$PREFIX_WINNER${sanitizeToken(winnerId)}|${sanitizeToken(winnerName)}"
            if (connectedEndpoints.isNotEmpty()) {
                transmit(
                    connectedEndpoints.toList(),
                    Payload.fromBytes(winnerCmd.toByteArray(StandardCharsets.UTF_8))
                )
            }
            applyWinnerLocally(winnerId, winnerName)
        }
    }

    private fun updateHostMatchUi(eventText: String? = null) {
        val myHp = hostHpMap[HOST_ID] ?: 0
        _matchState.update { state ->
            val outcome = when {
                state.outcome == MatchOutcome.WIN -> MatchOutcome.WIN
                myHp <= 0 -> MatchOutcome.LOSE
                else -> state.outcome
            }
            state.copy(
                hpByPlayerId = hostHpMap.toMap(),
                myPlayerId = HOST_ID,
                myHp = myHp,
                outcome = outcome,
                lastEventText = eventText ?: state.lastEventText
            )
        }
    }

    private fun broadcastHpSnapshot(eventText: String = "") {
        if (connectedEndpoints.isEmpty()) return
        val serialized = hostHpMap.entries.joinToString(";") { "${sanitizeToken(it.key)}:${it.value}" }
        val msg = "$PREFIX_HP$serialized|${sanitizeToken(eventText)}"
        transmit(
            connectedEndpoints.toList(),
            Payload.fromBytes(msg.toByteArray(StandardCharsets.UTF_8))
        )
    }

    private fun applyWinnerLocally(winnerId: String, winnerName: String) {
        _matchState.update { state ->
            val outcome = when {
                state.myPlayerId == winnerId && state.myHp > 0 -> MatchOutcome.WIN
                state.myHp <= 0 -> MatchOutcome.LOSE
                else -> MatchOutcome.LOSE
            }
            state.copy(
                outcome = outcome,
                winnerName = winnerName,
                lastEventText = "$winnerName WINS THE MATCH!"
            )
        }
    }

    private fun emitLocalFeedback(feedback: HitFeedback) {
        _matchState.update { it.copy(lastFeedback = feedback) }
    }

    // --- Payload handling ---

    private fun handlePayloadMessage(endpointId: String, message: String) {
        when {
            message == CMD_START_MATCH -> {
                isInMatch = true
                resetPresence()
                val localId = _uiState.value.connectedSquad
                    .firstOrNull { it.isLocal }?.id ?: LOCAL_PENDING_ID
                val initialHp = _uiState.value.connectedSquad
                    .associate { it.id to MatchUiState.MAX_HP }
                _matchState.value = MatchUiState(
                    hpByPlayerId = initialHp,
                    myPlayerId = localId,
                    myHp = MatchUiState.MAX_HP,
                    outcome = MatchOutcome.ACTIVE
                )
                _uiState.update { it.copy(statusText = "Match live!") }
                _matchStartedEvent.tryEmit(Unit)
            }

            message.startsWith("KILL|") -> {
                val parts = message.split("|")
                if (parts.size == 4 && _uiState.value.role == LobbyRole.CLIENT) {
                    KillFeed.add(parts[3], parts[2], parts[1] == assignedPlayerId)
                }
            }

            message.startsWith("NEXT|") -> {
                val parts = message.split("|")
                if (parts.size == 3) {
                    successorId = parts[1]
                    roomTag = parts[2]
                }
            }

            message.startsWith("REJOIN|") -> {
                val oldId = message.removePrefix("REJOIN|")
                val member = pendingRejoin.remove(oldId) ?: return
                hostHpMap[endpointId] = hostHpMap.remove(oldId) ?: 0
                peerColorByEndpoint[endpointId] = member.bandColor
                AppearanceStore.rename(oldId, endpointId)
                rebuildAndBroadcastHostRoster()
                broadcastHpSnapshot("${member.username} RECONNECTED")
                updateHostMatchUi()
            }

            message.startsWith("SEEN|") -> {
                val parts = message.split("|")
                if (parts.size == 3 && _uiState.value.role == LobbyRole.HOST && parts[1] != endpointId) {
                    shareSeenLook(parts[1], parts[2])
                }
            }

            message.startsWith("LOOK|") -> {
                val parts = message.split("|")
                if (parts.size < 3) return
                if (_uiState.value.role == LobbyRole.HOST) {
                    // Trust the sender's connection, not the id written in the message.
                    if (AppearanceStore.put(endpointId, parts[2])) broadcastLooks()
                } else {
                    AppearanceStore.put(parts[1], parts[2])
                }
            }

            message.startsWith(PREFIX_PROFILE) -> {
                val body = message.removePrefix(PREFIX_PROFILE)
                val profile = decodeEndpointName(body)
                peerProfiles[endpointId] = profile
                if (_uiState.value.role == LobbyRole.HOST) {
                    assignUniqueColorIfMissing(endpointId)
                    rebuildAndBroadcastHostRoster()
                }
            }

            message.startsWith(PREFIX_YOU) -> {
                if (_uiState.value.role == LobbyRole.CLIENT) {
                    assignedPlayerId = sanitizeToken(message.removePrefix(PREFIX_YOU))
                }
            }

            message == CMD_LEFT_MATCH -> {
                if (_uiState.value.role == LobbyRole.HOST) {
                    val name = peerProfiles[endpointId]?.username ?: "PILOT"
                    eliminateOnHost(endpointId)
                    announceIfWon("$name LEFT THE MATCH")
                }
            }

            message.startsWith(PREFIX_ROSTER) -> {
                val body = message.removePrefix(PREFIX_ROSTER)
                val members = parseRosterPayload(body)
                if (members.isNotEmpty()) {
                    _uiState.update { it.copy(connectedSquad = members) }
                    val myMember = members.firstOrNull { it.isLocal }
                    if (myMember != null) {
                        _matchState.update { it.copy(myPlayerId = myMember.id) }
                    }
                }
            }

            message.startsWith(PREFIX_DMG) -> {
                if (_uiState.value.role != LobbyRole.HOST) return
                val parts = message.removePrefix(PREFIX_DMG).split("|")
                if (parts.size < 4) return
                val targetId = parts[0]
                val dmg = parts[1].toIntOrNull() ?: return
                val isHead = parts[2] == "1"
                val attackerName = parts[3]
                val attackerHeadingDeg = parts.getOrNull(4)?.toFloatOrNull()
                applyDamageOnHost(
                    targetId = targetId,
                    damage = dmg,
                    isHeadshot = isHead,
                    attackerId = endpointId,
                    attackerName = attackerName,
                    attackerHeadingDeg = attackerHeadingDeg
                )
            }

            message.startsWith(PREFIX_SHIELD) -> {
                val parts = message.removePrefix(PREFIX_SHIELD).split("|")
                if (parts.size < 3) return
                val playerId = parts[0]
                val headingDeg = parts[1].toFloatOrNull() ?: return
                val durationMs = (parts[2].toLongOrNull() ?: MatchUiState.SHIELD_DURATION_MS)
                    .coerceIn(500L, MatchUiState.SHIELD_DURATION_MS)
                val shield = ActiveShield(
                    playerId = playerId,
                    headingDeg = CompassHeadingTracker.normalizeDeg(headingDeg),
                    expiresAtElapsedMs = SystemClock.elapsedRealtime() + durationMs
                )
                if (_uiState.value.role == LobbyRole.HOST) {
                    hostShieldMap[playerId] = shield
                    // Relay to all other clients so attackers render the shield wall over this player
                    val others = connectedEndpoints.filter { it != endpointId }
                    if (others.isNotEmpty()) {
                        transmit(
                            others,
                            Payload.fromBytes(message.toByteArray(StandardCharsets.UTF_8))
                        )
                    }
                }
                _matchState.update { state ->
                    state.copy(activeShields = state.activeShields + (playerId to shield))
                }
            }

            message.startsWith(PREFIX_SHIELD_BLOCKED) -> {
                val parts = message.removePrefix(PREFIX_SHIELD_BLOCKED).split("|")
                val targetId = parts.getOrNull(0) ?: return
                val attackerId = parts.getOrNull(1) ?: return
                val targetName = parts.getOrNull(2) ?: "PILOT"
                val myId = _matchState.value.myPlayerId
                if (myId == targetId || myId == attackerId) {
                    emitLocalFeedback(
                        HitFeedback(
                            type = HitMarkerType.SHIELD_BLOCKED,
                            damage = 0,
                            targetName = targetName,
                            eventId = feedbackSeq.getAndIncrement()
                        )
                    )
                }
            }

            message.startsWith(PREFIX_HEAL) -> {
                if (_uiState.value.role != LobbyRole.HOST) return
                val parts = message.removePrefix(PREFIX_HEAL).split("|")
                val playerId = parts.getOrNull(0) ?: return
                val amount = (parts.getOrNull(1)?.toIntOrNull() ?: return)
                    .coerceIn(1, MatchUiState.HEALTH_BOX_HEAL)
                applyHealOnHost(playerId, amount)
            }

            message.startsWith(PREFIX_HP) -> {
                val payloadBody = message.removePrefix(PREFIX_HP)
                val segments = payloadBody.split("|")
                val hpPart = segments.getOrNull(0).orEmpty()
                val eventText = segments.getOrNull(1)?.takeIf { it.isNotBlank() }

                val parsedHp = mutableMapOf<String, Int>()
                hpPart.split(";").forEach { entry ->
                    val kv = entry.split(":")
                    if (kv.size == 2) {
                        val id = kv[0]
                        val hp = kv[1].toIntOrNull()
                        if (id.isNotBlank() && hp != null) {
                            parsedHp[id] = hp.coerceIn(0, MatchUiState.MAX_HP)
                        }
                    }
                }
                if (parsedHp.isEmpty()) return

                _matchState.update { state ->
                    val myId = state.myPlayerId
                    val prevHp = state.myHp
                    val newHp = parsedHp[myId] ?: prevHp
                    val feedback = if (newHp < prevHp) {
                        HitFeedback(
                            type = HitMarkerType.DAMAGE_TAKEN,
                            damage = prevHp - newHp,
                            eventId = feedbackSeq.getAndIncrement()
                        )
                    } else {
                        state.lastFeedback
                    }
                    val outcome = when {
                        state.outcome == MatchOutcome.WIN -> MatchOutcome.WIN
                        newHp <= 0 -> MatchOutcome.LOSE
                        else -> state.outcome
                    }
                    state.copy(
                        hpByPlayerId = parsedHp,
                        myHp = newHp,
                        outcome = outcome,
                        lastFeedback = feedback,
                        lastEventText = eventText ?: state.lastEventText
                    )
                }
            }

            message.startsWith(PREFIX_WINNER) -> {
                val parts = message.removePrefix(PREFIX_WINNER).split("|")
                val winnerId = parts.getOrNull(0) ?: return
                val winnerName = parts.getOrNull(1) ?: "PILOT"
                applyWinnerLocally(winnerId, winnerName)
            }
        }
    }

    private fun assignUniqueColorIfMissing(endpointId: String): PlayerBandColor {
        peerColorByEndpoint[endpointId]?.let { return it }
        val used = peerColorByEndpoint.values.toMutableSet().apply { add(PlayerBandColor.RED) }
        val chosen = PlayerBandColor.entries.firstOrNull { it !in used }
            ?: PlayerBandColor.assignForIndex(peerColorByEndpoint.size + 1)
        peerColorByEndpoint[endpointId] = chosen
        return chosen
    }

    private fun sendProfileToHost(hostEndpointId: String) {
        val msg = PREFIX_PROFILE + encodeEndpointName(localUsername, localWeaponId)
        transmit(
            hostEndpointId,
            Payload.fromBytes(msg.toByteArray(StandardCharsets.UTF_8))
        )
    }

    private fun rebuildAndBroadcastHostRoster() {
        val roster = buildList {
            add(localMember(isHost = true, color = hostColor))
            connectedEndpoints.forEach { epId ->
                val profile = peerProfiles[epId]
                    ?: PeerProfile("PILOT", WeaponCatalog.weapons.first().id)
                val color = assignUniqueColorIfMissing(epId)
                add(
                    SquadMember(
                        id = epId,
                        username = profile.username,
                        weaponId = profile.weaponId,
                        colorId = color.id,
                        isHost = false,
                        isLocal = false
                    )
                )
            }
        }
        _uiState.update { it.copy(connectedSquad = roster) }

        if (connectedEndpoints.isNotEmpty()) {
            val serialized = roster.joinToString(";") { member ->
                "${sanitizeToken(member.username)}:${sanitizeToken(member.weaponId)}:${if (member.isHost) "1" else "0"}:${sanitizeToken(member.id)}:${sanitizeToken(member.colorId)}"
            }
            val payload = Payload.fromBytes((PREFIX_ROSTER + serialized).toByteArray(StandardCharsets.UTF_8))
            // Tell every phone which roster entry is its own (usernames can be identical).
            connectedEndpoints.forEach { epId ->
                transmit(
                    epId,
                    Payload.fromBytes((PREFIX_YOU + epId).toByteArray(StandardCharsets.UTF_8))
                )
            }
            transmit(connectedEndpoints.toList(), payload)
            broadcastLooks()
            transmit(
                connectedEndpoints.toList(),
                Payload.fromBytes("NEXT|${connectedEndpoints.first()}|$roomTag".toByteArray(StandardCharsets.UTF_8))
            )
        }
    }

    /** Sends this phone's own scan to the host, which forwards it to everyone. */
    fun shareLook(data: String) {
        if (_uiState.value.role == LobbyRole.HOST) {
            if (AppearanceStore.put(HOST_ID, data)) broadcastLooks()
        } else {
            val me = _uiState.value.connectedSquad.firstOrNull { it.isLocal }?.id ?: return
            val host = _uiState.value.connectedHostEndpointId ?: return
            AppearanceStore.put(me, data)
            transmit(
                host, Payload.fromBytes("LOOK|$me|$data".toByteArray(StandardCharsets.UTF_8))
            )
        }
    }

    private fun broadcastLooks() {
        if (connectedEndpoints.isEmpty()) return
        AppearanceStore.export().forEach { (id, data) ->
            transmit(
                connectedEndpoints.toList(),
                Payload.fromBytes("LOOK|$id|$data".toByteArray(StandardCharsets.UTF_8))
            )
        }
    }

    private fun parseRosterPayload(body: String): List<SquadMember> {
        if (body.isBlank()) return emptyList()
        return body.split(";").mapIndexedNotNull { idx, entry ->
            val parts = entry.split(":")
            if (parts.size < 3) return@mapIndexedNotNull null
            val name = parts[0].ifBlank { "PILOT" }
            val weaponId = parts[1].ifBlank { WeaponCatalog.weapons.first().id }
            val isHost = parts[2] == "1"
            val id = parts.getOrNull(3) ?: if (isHost) HOST_ID else name
            val colorId = parts.getOrNull(4) ?: PlayerBandColor.assignForIndex(idx).id
            val myId = assignedPlayerId
            val isLocal = !isHost &&
                if (myId != null) id == myId else name.equals(localUsername, ignoreCase = true)
            SquadMember(
                id = id,
                username = name,
                weaponId = weaponId,
                colorId = colorId,
                isHost = isHost,
                isLocal = isLocal
            )
        }
    }

    private fun localMember(isHost: Boolean, color: PlayerBandColor) = SquadMember(
        id = if (isHost) HOST_ID else LOCAL_PENDING_ID,
        username = localUsername,
        weaponId = localWeaponId,
        colorId = color.id,
        isHost = isHost,
        isLocal = true
    )

    private fun encodeEndpointName(username: String, weaponId: String): String =
        "${sanitizeToken(username)}|${sanitizeToken(weaponId)}"

    private fun decodeEndpointName(raw: String): PeerProfile {
        val parts = raw.split("|")
        val name = parts.getOrNull(0)?.trim().takeUnless { it.isNullOrEmpty() } ?: "PILOT"
        val weaponId = parts.getOrNull(1)?.trim().takeUnless { it.isNullOrEmpty() }
            ?: WeaponCatalog.weapons.first().id
        return PeerProfile(username = name, weaponId = weaponId)
    }

    private fun sanitizeName(raw: String): String =
        raw.trim().replace("|", "").replace(":", "").replace(";", "").take(14).ifBlank { "PILOT" }

    private fun sanitizeToken(raw: String): String =
        raw.replace("|", "").replace(":", "").replace(";", "").trim()

    private fun checkRadioPreflight(): String? {
        val btAvailable = NearbyPermissions.isBluetoothAvailable(appContext)
        val btOn = NearbyPermissions.isBluetoothEnabled(appContext)
        val wifiOn = NearbyPermissions.isWifiEnabled(appContext)
        return when {
            !btAvailable && !wifiOn ->
                "No Bluetooth radio detected and Wi-Fi is off. Turn on Wi-Fi or test on a real device."
            btAvailable && !btOn && !wifiOn ->
                "Turn on Bluetooth and Wi-Fi to host or join nearby players."
            btAvailable && !btOn ->
                "Turn on Bluetooth to start a P2P_STAR link."
            else -> null
        }
    }

    private fun isRadioFailure(error: Exception): Boolean {
        return error is ApiException && (
            error.statusCode == ConnectionsStatusCodes.STATUS_RADIO_ERROR ||
                error.statusCode == ConnectionsStatusCodes.STATUS_BLUETOOTH_ERROR
            )
    }

    private fun formatNearbyError(error: Exception): String {
        return when (error) {
            is ApiException -> when (error.statusCode) {
                ConnectionsStatusCodes.STATUS_RADIO_ERROR ->
                    "Radio unavailable (8007). Turn on Bluetooth & Wi-Fi (physical devices required for P2P)."
                ConnectionsStatusCodes.STATUS_BLUETOOTH_ERROR ->
                    "Enable Bluetooth and try again."
                ConnectionsStatusCodes.STATUS_ALREADY_ADVERTISING ->
                    "Already hosting a beacon."
                ConnectionsStatusCodes.STATUS_ALREADY_DISCOVERING ->
                    "Already scanning nearby."
                ConnectionsStatusCodes.MISSING_PERMISSION_BLUETOOTH_SCAN,
                ConnectionsStatusCodes.MISSING_PERMISSION_BLUETOOTH_ADVERTISE,
                ConnectionsStatusCodes.MISSING_PERMISSION_BLUETOOTH_CONNECT,
                ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_FINE_LOCATION,
                ConnectionsStatusCodes.MISSING_PERMISSION_NEARBY_WIFI_DEVICES ->
                    "Missing required Nearby permission."
                else -> "Nearby error (${error.statusCode})"
            }
            else -> error.localizedMessage ?: "Connection unavailable"
        }
    }

    companion object {
        private const val TAG = "NearbyLobbyManager"
        private const val SILENCE_MS = 10_000L
        private const val SERVICE_ID = "com.aistudio.pulsearena.p2p"
        const val HOST_ID = "host_node"
        private const val LOCAL_PENDING_ID = "local_pending"
        private const val CMD_START_MATCH = "START_MATCH"
        private const val CMD_LEFT_MATCH = "LEFT_MATCH"
        private const val PREFIX_YOU = "YOU|"
        private const val PREFIX_ROSTER = "ROSTER|"
        private const val PREFIX_PROFILE = "PROFILE|"
        private const val PREFIX_DMG = "DMG|"
        private const val PREFIX_HP = "HP|"
        private const val PREFIX_WINNER = "WINNER|"
        private const val PREFIX_SHIELD = "SHIELD|"
        private const val PREFIX_SHIELD_BLOCKED = "SBLK|"
        private const val PREFIX_HEAL = "HEAL|"
    }
}
