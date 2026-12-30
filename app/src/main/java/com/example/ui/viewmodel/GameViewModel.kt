package com.example.ui.viewmodel

import android.hardware.GeomagneticField
import com.example.camera.AppearanceStore
import com.example.camera.Look
import com.example.model.SquadMember
import com.example.model.Targeting
import com.example.sensors.LocationShare
import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.AppDestination
import com.example.model.CallsignSuggestions
import com.example.model.DetectedTarget
import com.example.model.HealthBoxPopup
import com.example.model.HitZone
import com.example.model.LobbyUiState
import com.example.model.MatchOutcome
import com.example.model.MatchUiState
import com.example.model.WeaponCatalog
import com.example.model.WeaponSpec
import kotlin.random.Random
import com.example.nearby.NearbyLobbyManager
import com.example.nearby.NearbyPermissions
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AppUiState(
    val username: String = "KESTREL",
    val selectedWeaponIndex: Int = 0,
    val usernameError: Boolean = false,
    val destination: AppDestination = AppDestination.Home,
    val hasPermissions: Boolean = false,
    val permissionsDeniedOnce: Boolean = false
) {
    val selectedWeapon: WeaponSpec
        get() = WeaponCatalog.weapons.getOrElse(selectedWeaponIndex) { WeaponCatalog.weapons.first() }
}

data class WeaponHudState(
    val ammo: Int = WeaponCatalog.weapons.first().magazineSize,
    val maxAmmo: Int = WeaponCatalog.weapons.first().magazineSize,
    val isReloading: Boolean = false,
    val reloadProgress: Float = 0f,
    val isScoped: Boolean = false,
    val fireCooldownProgress: Float = 0f,
    val muzzleFlashSeq: Long = 0L
)

class GameViewModel(application: Application) : AndroidViewModel(application) {

    private val lobbyManager = NearbyLobbyManager(application.applicationContext)

    private val _appState = MutableStateFlow(
        AppUiState(
            username = com.example.ui.components.GameSettings.playerName,
            hasPermissions = NearbyPermissions.hasAllPermissions(application.applicationContext)
        )
    )
    val appState: StateFlow<AppUiState> = _appState.asStateFlow()

    val lobbyState: StateFlow<LobbyUiState> = lobbyManager.uiState
    val matchState: StateFlow<MatchUiState> = lobbyManager.matchState
    val boostPeers: StateFlow<Int> = lobbyManager.boostPeers

    private val _detectedTarget = MutableStateFlow(DetectedTarget())
    val detectedTarget: StateFlow<DetectedTarget> = _detectedTarget.asStateFlow()

    private val _weaponHud = MutableStateFlow(WeaponHudState())
    val weaponHud: StateFlow<WeaponHudState> = _weaponHud.asStateFlow()

    private var reloadJob: Job? = null
    private var cooldownJob: Job? = null
    private var healthBoxJob: Job? = null
    private var shieldExpiryJob: Job? = null
    private var lastFireElapsedMs: Long = 0L
    private var healthBoxSeq: Long = 1L

    init {
        viewModelScope.launch {
            lobbyManager.matchStartedEvent.collect {
                prepareWeaponForMatch()
                _detectedTarget.value = DetectedTarget()
                startMatchTimers()
                _appState.update { it.copy(destination = AppDestination.Match) }
            }
        }
    }

    fun onUsernameChanged(newName: String) {
        val cleaned = newName
            .replace(Regex("[^A-Za-z0-9_ -]"), "")
            .take(14)
        _appState.update {
            it.copy(
                username = cleaned,
                usernameError = false
            )
        }
        if (cleaned.trim().length >= 2) {
            lobbyManager.syncLocalProfile(cleaned.trim(), _appState.value.selectedWeapon.id)
        }
    }

    fun randomizeUsername() {
        val current = _appState.value.username
        val choices = CallsignSuggestions.filterNot { it.equals(current, ignoreCase = true) }
        val next = choices.randomOrNull() ?: "VECTOR"
        onUsernameChanged(next)
    }

    fun onWeaponSelected(index: Int) {
        val clamped = index.coerceIn(0, WeaponCatalog.weapons.lastIndex)
        _appState.update { it.copy(selectedWeaponIndex = clamped) }
        val state = _appState.value
        lobbyManager.syncLocalProfile(state.username, state.selectedWeapon.id)
        prepareWeaponForMatch()
    }

    fun onPlayClicked() {
        val trimmed = _appState.value.username.trim()
        if (trimmed.length < 2) {
            _appState.update { it.copy(usernameError = true) }
            return
        }
        refreshPermissionState()
        _appState.update {
            it.copy(
                username = trimmed.uppercase(),
                usernameError = false,
                destination = AppDestination.Lobby
            )
        }
    }

    fun onSoloClicked() {
        _appState.update {
            it.copy(
                usernameError = false,
                destination = AppDestination.Solo
            )
        }
    }

    fun refreshPermissionState() {
        val granted = NearbyPermissions.hasAllPermissions(getApplication())
        _appState.update {
            it.copy(
                hasPermissions = granted,
                permissionsDeniedOnce = if (granted) false else it.permissionsDeniedOnce
            )
        }
    }

    fun onPermissionsResult(results: Map<String, Boolean>) {
        val allGranted = results.values.isNotEmpty() && results.values.all { it }
        val checkSystem = NearbyPermissions.hasAllPermissions(getApplication())
        val granted = allGranted || checkSystem
        _appState.update {
            it.copy(
                hasPermissions = granted,
                permissionsDeniedOnce = !granted
            )
        }
    }

    fun hostLobby() {
        if (!_appState.value.hasPermissions) return
        val state = _appState.value
        lobbyManager.startHosting(state.username, state.selectedWeapon.id)
    }

    fun startOnline(host: Boolean, room: String) {
        val state = _appState.value
        lobbyManager.startOnline(host, room, state.username, state.selectedWeapon.id)
    }

    fun joinLobby() {
        if (!_appState.value.hasPermissions) return
        val state = _appState.value
        lobbyManager.startJoining(state.username, state.selectedWeapon.id)
    }

    fun stopLobbySession() {
        lobbyManager.stopAll(resetToIdle = true)
    }

    fun sendJoinRequest(endpointId: String) {
        lobbyManager.sendJoinRequest(endpointId)
    }

    fun acceptRequest(endpointId: String) {
        lobbyManager.acceptRequest(endpointId)
    }

    fun rejectRequest(endpointId: String) {
        lobbyManager.rejectRequest(endpointId)
    }

    fun startBoost() = lobbyManager.startBoost()

    fun startMatch() {
        lobbyManager.startMatch()
    }

    fun clearLobbyError() {
        lobbyManager.clearError()
    }

    fun navigateBackToHome() {
        cancelWeaponJobs()
        lobbyManager.stopAll(resetToIdle = true)
        _detectedTarget.value = DetectedTarget()
        _appState.update { it.copy(destination = AppDestination.Home) }
    }

    fun quitMatchToHome() {
        returnToLobbyFromMatch()
        navigateBackToHome()
    }

    fun returnToLobbyFromMatch() {
        cancelWeaponJobs()
        _detectedTarget.value = DetectedTarget()
        _weaponHud.update { it.copy(isScoped = false, isReloading = false, reloadProgress = 0f) }
        lobbyManager.returnToLobbyFromMatch()
        _appState.update { it.copy(destination = AppDestination.Lobby) }
    }

    // --- Match screen controls ---

    fun onTargetUpdated(target: DetectedTarget) {
        _detectedTarget.value = target
    }

    fun toggleScope() {
        if (matchState.value.outcome != MatchOutcome.ACTIVE) return
        _weaponHud.update { it.copy(isScoped = !it.isScoped) }
    }

    fun fireWeapon(attackerHeadingDeg: Float = 0f) {
        val match = matchState.value
        if (match.outcome != MatchOutcome.ACTIVE || match.myHp <= 0) return

        val weapon = _appState.value.selectedWeapon
        val hud = _weaponHud.value
        if (hud.isReloading) return

        if (hud.ammo <= 0) {
            reloadWeapon()
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (now - lastFireElapsedMs < weapon.fireRateMs) return
        lastFireElapsedMs = now

        val remainingAmmo = (hud.ammo - 1).coerceAtLeast(0)
        _weaponHud.update {
            it.copy(
                ammo = remainingAmmo,
                fireCooldownProgress = 1f,
                muzzleFlashSeq = it.muzzleFlashSeq + 1L
            )
        }
        startFireCooldown(weapon.fireRateMs)

        // Check if crosshair is inside an enemy hit box with a matched chest-band color
        val target = _detectedTarget.value
        val zone: HitZone? = target.crosshairHitZone
        // Location and clothes decide who is really in that direction.
        com.example.nearby.KillFeed.shots++
        val picked = if (zone != null) pickTarget(target.matchedPlayerId, attackerHeadingDeg)?.takeIf {
            // Team mates are recognised like anyone else, but take no damage.
            val side = com.example.ui.components.GameSettings.team
            side.isEmpty() || com.example.ui.components.Teams.of(it.weaponId) != side
        } else null
        if (picked != null) com.example.nearby.KillFeed.hits++
        val targetId = picked?.id
        val targetName = picked?.username ?: "TARGET"

        if (zone != null && targetId != null) {
            val isHeadshot = zone.isHeadshot
            val dmg = if (isHeadshot) weapon.damagePoints * 2 else weapon.damagePoints
            com.example.ui.components.GameExtras.showDamage(dmg, isHeadshot, targetName)
            lobbyManager.reportHit(
                targetPlayerId = targetId,
                targetName = targetName,
                damage = dmg,
                isHeadshot = isHeadshot,
                attackerHeadingDeg = attackerHeadingDeg
            )
        } else {
            lobbyManager.emitMissFeedback()
        }

        if (remainingAmmo == 0) {
            reloadWeapon()
        }
    }

    fun shareLook(data: String) = lobbyManager.shareLook(data)

    private val locationShare = LocationShare(application)
    // Clothes waiting for a second matching sighting before they are shared.
    private val unconfirmedLooks = mutableMapOf<String, Pair<Long, Look>>()

    /**
     * The player a shot lands on, or null. The camera has already seen a person;
     * GPS narrows down who is that way and clothing colours choose between them.
     */
    private fun pickTarget(cameraMatch: String?, headingDeg: Float): SquadMember? {
        val hp = matchState.value.hpByPlayerId
        val opponents = lobbyState.value.connectedSquad.filter { !it.isLocal && (hp[it.id] ?: 1) > 0 }
        val now = SystemClock.elapsedRealtime()
        val mine = lobbyManager.myFix
        // The compass points at magnetic north, GPS bearings at true north.
        val declination = mine?.let {
            GeomagneticField(it.lat.toFloat(), it.lon.toFloat(), 0f, System.currentTimeMillis()).declination
        } ?: 0f
        val area = Targeting.inFront(
            mine, headingDeg + declination,
            opponents.associate { it.id to lobbyManager.positionOf(it.id) }, now
        )

        val seenText = AppearanceStore.capture()
        val seen = seenText?.let(AppearanceStore::parse)
        val scores = area.candidates.mapNotNull { id ->
            val saved = AppearanceStore.get(id)
            if (seen != null && saved != null) id to seen.similarity(saved) else null
        }.sortedByDescending { it.second }

        val id = when {
            area.candidates.size == 1 -> {
                // One person that way, unless the clothes clearly belong to somebody else.
                val only = area.candidates[0]
                only.takeIf { scores.isEmpty() || scores[0].second >= 0.4f }
            }
            scores.isNotEmpty() -> {
                val margin = scores[0].second - (scores.getOrNull(1)?.second ?: 0f)
                scores[0].first.takeIf { scores[0].second >= 0.55f && margin >= 0.10f }
            }
            else -> cameraMatch?.takeIf { it in area.candidates } // chest colour band
        } ?: return null

        val trusted = area.located == id || opponents.size == 1
        if (trusted && seen != null && seenText != null && AppearanceStore.get(id) == null) {
            val earlier = unconfirmedLooks[id]
            if (earlier == null || seen.similarity(earlier.second) < 0.55f) {
                unconfirmedLooks[id] = now to seen
            } else if (now - earlier.first >= 1000L) {
                unconfirmedLooks.remove(id)
                lobbyManager.shareSeenLook(id, seenText)
            }
        }
        return opponents.firstOrNull { it.id == id }
    }

    fun deployShield(headingDeg: Float): Boolean {
        return lobbyManager.activateShield(headingDeg)
    }

    fun claimHealthBox(): Boolean {
        val popup = matchState.value.healthBoxPopup ?: return false
        if (SystemClock.elapsedRealtime() > popup.expiresAtElapsedMs) {
            _matchStatePopupClear()
            return false
        }
        _matchStatePopupClear()
        lobbyManager.reportHeal(MatchUiState.HEALTH_BOX_HEAL)
        return true
    }

    fun reloadWeapon() {
        val weapon = _appState.value.selectedWeapon
        val hud = _weaponHud.value
        if (hud.isReloading || hud.ammo >= weapon.magazineSize) return
        if (matchState.value.outcome != MatchOutcome.ACTIVE) return

        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            _weaponHud.update { it.copy(isReloading = true, reloadProgress = 0f) }
            val totalMs = weapon.reloadTimeMs.coerceAtLeast(300L)
            val stepMs = 40L
            var elapsed = 0L
            while (elapsed < totalMs) {
                delay(stepMs)
                elapsed = (elapsed + stepMs).coerceAtMost(totalMs)
                _weaponHud.update {
                    it.copy(reloadProgress = elapsed.toFloat() / totalMs.toFloat())
                }
            }
            _weaponHud.update {
                it.copy(
                    ammo = weapon.magazineSize,
                    maxAmmo = weapon.magazineSize,
                    isReloading = false,
                    reloadProgress = 0f
                )
            }
        }
    }

    private fun prepareWeaponForMatch() {
        cancelWeaponJobs()
        val weapon = _appState.value.selectedWeapon
        lastFireElapsedMs = 0L
        _weaponHud.value = WeaponHudState(
            ammo = weapon.magazineSize,
            maxAmmo = weapon.magazineSize,
            isReloading = false,
            reloadProgress = 0f,
            isScoped = false,
            fireCooldownProgress = 0f
        )
    }

    private fun startFireCooldown(durationMs: Long) {
        cooldownJob?.cancel()
        cooldownJob = viewModelScope.launch {
            val stepMs = 30L
            var elapsed = 0L
            while (elapsed < durationMs) {
                delay(stepMs)
                elapsed = (elapsed + stepMs).coerceAtMost(durationMs)
                val remaining = 1f - (elapsed.toFloat() / durationMs.toFloat())
                _weaponHud.update { it.copy(fireCooldownProgress = remaining.coerceAtLeast(0f)) }
            }
            _weaponHud.update { it.copy(fireCooldownProgress = 0f) }
        }
    }

    private fun startMatchTimers() {
        unconfirmedLooks.clear()
        locationShare.start(lobbyManager::sharePosition)
        healthBoxJob?.cancel()
        shieldExpiryJob?.cancel()

        // Health Box appears at a random screen spot every 30 seconds and stays for 8 seconds
        healthBoxJob = viewModelScope.launch {
            while (true) {
                delay(MatchUiState.HEALTH_BOX_INTERVAL_MS)
                val cur = matchState.value
                if (cur.outcome != MatchOutcome.ACTIVE) break
                if (cur.myHp <= 0) continue

                val id = healthBoxSeq++
                val rx = Random.nextFloat() * 0.56f + 0.16f
                val ry = Random.nextFloat() * 0.48f + 0.22f
                val popup = HealthBoxPopup(
                    id = id,
                    screenX = rx,
                    screenY = ry,
                    expiresAtElapsedMs = SystemClock.elapsedRealtime() + MatchUiState.HEALTH_BOX_VISIBLE_MS
                )
                lobbyManager.setHealthBoxPopup(popup)
                delay(MatchUiState.HEALTH_BOX_VISIBLE_MS)
                if (matchState.value.healthBoxPopup?.id == id) {
                    lobbyManager.setHealthBoxPopup(null)
                }
            }
        }

        shieldExpiryJob = viewModelScope.launch {
            while (true) {
                delay(200L)
                lobbyManager.pruneExpiredShields()
            }
        }
    }

    private fun _matchStatePopupClear() {
        lobbyManager.setHealthBoxPopup(null)
    }

    private fun cancelWeaponJobs() {
        locationShare.stop()
        reloadJob?.cancel()
        reloadJob = null
        cooldownJob?.cancel()
        cooldownJob = null
        healthBoxJob?.cancel()
        healthBoxJob = null
        shieldExpiryJob?.cancel()
        shieldExpiryJob = null
    }

    override fun onCleared() {
        cancelWeaponJobs()
        lobbyManager.stopAll(resetToIdle = false)
        super.onCleared()
    }
}
