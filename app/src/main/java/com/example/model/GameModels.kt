package com.example.model

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.example.R
import com.example.ui.theme.IonAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NovaViolet
import com.example.ui.theme.PlasmaMagenta
import kotlin.math.abs

/**
 * Distinct high-visibility chest-band colors assigned uniquely per player in the lobby.
 * Hue values (0..360) are matched directly against sampled torso pixels during combat.
 */
enum class PlayerBandColor(
    val id: String,
    val label: String,
    val color: Color,
    val targetHue: Float,
    val maxHueDistance: Float = 26f
) {
    RED("red", "RED", Color(0xFFFF334B), 355f, 22f),
    BLUE("blue", "BLUE", Color(0xFF2B5BFF), 230f, 24f),
    GREEN("green", "GREEN", Color(0xFF1EE03C), 125f, 30f),
    YELLOW("yellow", "YELLOW", Color(0xFFFFEA1F), 55f, 20f),
    MAGENTA("magenta", "MAGENTA", Color(0xFFFF2AD4), 305f, 26f),
    CYAN("cyan", "CYAN", Color(0xFF14E6FF), 188f, 18f);

    fun hueDistance(hue: Float): Float {
        val diff = abs(hue - targetHue) % 360f
        return if (diff > 180f) 360f - diff else diff
    }

    companion object {
        fun fromId(id: String?): PlayerBandColor =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: RED

        fun assignForIndex(index: Int): PlayerBandColor =
            entries[index % entries.size]
    }
}

data class WeaponSpec(
    val id: String,
    val name: String,
    val code: String,
    val weaponClass: String,
    val cellType: String,
    val accentColor: Color,
    @DrawableRes val imageRes: Int,
    val damage: Float,
    val fireRate: Float,
    val range: Float,
    val energy: Float,
    val tagline: String,
    // Actual match combat parameters
    val damagePoints: Int,
    val fireRateMs: Long,
    val magazineSize: Int,
    val reloadTimeMs: Long
)

object WeaponCatalog {
    val weapons: List<WeaponSpec> = listOf(
        WeaponSpec(
            id = "plasma_rifle",
            name = "AK-47",
            code = "MK-IV",
            weaponClass = "ASSAULT",
            cellType = "PLASMA",
            accentColor = NeonCyan,
            imageRes = R.drawable.icon_ak,
            damage = 0.72f,
            fireRate = 0.86f,
            range = 0.78f,
            energy = 0.84f,
            tagline = "Balanced pulse carbine built for sustained lane control.",
            damagePoints = 18,
            fireRateMs = 190L,
            magazineSize = 24,
            reloadTimeMs = 1800L
        ),
        WeaponSpec(
            id = "rail_pistol",
            name = "MP5",
            code = "MK-II",
            weaponClass = "SMG",
            cellType = "COIL",
            accentColor = PlasmaMagenta,
            imageRes = R.drawable.icon_mp5,
            damage = 1.66f,
            fireRate = 0.76f,
            range = 0.62f,
            energy = 0.94f,
            tagline = "Twin-rail accelerator sidearm with snappy reloads.",
            damagePoints = 12,
            fireRateMs = 110L,
            magazineSize = 30,
            reloadTimeMs = 1300L
        ),
        WeaponSpec(
            id = "m16",
            name = "M16",
            code = "A3",
            weaponClass = "RIFLE",
            cellType = "COIL",
            accentColor = PlasmaMagenta,
            imageRes = R.drawable.icon_m16,
            damage = 1.66f,
            fireRate = 0.76f,
            range = 0.85f,
            energy = 0.94f,
            tagline = "Accurate assault rifle for longer range.",
            damagePoints = 14,
            fireRateMs = 130L,
            magazineSize = 30,
            reloadTimeMs = 1600L
        ),
        WeaponSpec(
            id = "pulse_shotgun",
            name = "USP",
            code = "MK-VII",
            weaponClass = "SIDEARM",
            cellType = "THERMAL",
            accentColor = IonAmber,
            imageRes = R.drawable.icon_pistol,
            damage = 0.92f,
            fireRate = 0.44f,
            range = 0.38f,
            energy = 0.62f,
            tagline = "Heavy sidearm with a hard kick.",
            damagePoints = 30,
            fireRateMs = 300L,
            magazineSize = 15,
            reloadTimeMs = 2300L
        ),
        WeaponSpec(
            id = "ump45",
            name = "UMP45",
            code = "MK-V",
            weaponClass = "SMG",
            cellType = "COIL",
            accentColor = NovaViolet,
            imageRes = R.drawable.icon_ump,
            damage = 0.80f,
            fireRate = 0.80f,
            range = 0.60f,
            energy = 0.75f,
            tagline = "Steady .45 submachine gun with a heavy round.",
            damagePoints = 16,
            fireRateMs = 150L,
            magazineSize = 25,
            reloadTimeMs = 2000L
        )
    )

    fun findById(id: String): WeaponSpec =
        weapons.firstOrNull { it.id == id.substringBefore('~') } ?: weapons.first()
}

sealed interface AppDestination {
    data object Home : AppDestination
    data object Lobby : AppDestination
    data object Match : AppDestination
    data object Solo : AppDestination
}

enum class LobbyRole {
    IDLE,
    HOST,
    CLIENT
}

data class DiscoveredPeer(
    val endpointId: String,
    val username: String,
    val weaponId: String,
    val isRequestSent: Boolean = false,
    val isConnected: Boolean = false
)

data class ConnectionRequest(
    val endpointId: String,
    val username: String,
    val weaponId: String,
    val authDigits: String
)

data class SquadMember(
    val id: String,
    val username: String,
    val weaponId: String,
    val colorId: String = PlayerBandColor.RED.id,
    val isHost: Boolean,
    val isLocal: Boolean
) {
    val bandColor: PlayerBandColor
        get() = PlayerBandColor.fromId(colorId)
}

data class LobbyUiState(
    val role: LobbyRole = LobbyRole.IDLE,
    val isAdvertising: Boolean = false,
    val isDiscovering: Boolean = false,
    val statusText: String = "Ready for P2P_STAR link",
    val errorText: String? = null,
    val isRadioIssue: Boolean = false,
    val discoveredPeers: List<DiscoveredPeer> = emptyList(),
    val incomingRequests: List<ConnectionRequest> = emptyList(),
    val connectedSquad: List<SquadMember> = emptyList(),
    val pendingOutgoingEndpointId: String? = null,
    val connectedHostEndpointId: String? = null
) {
    val hasRemotePlayers: Boolean
        get() = connectedSquad.any { !it.isLocal }
}

enum class HitZone(val isHeadshot: Boolean) {
    HEAD(true),
    BODY(false),
    LEGS(false)
}

data class NormalizedBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    fun contains(x: Float, y: Float): Boolean =
        x in left..right && y in top..bottom
}

data class DetectedTarget(
    val headBox: NormalizedBox? = null,
    val bodyBox: NormalizedBox? = null,
    val legBox: NormalizedBox? = null,
    val torsoSampleBox: NormalizedBox? = null,
    val matchedPlayerId: String? = null,
    val matchedUsername: String? = null,
    val matchedColor: PlayerBandColor? = null,
    val detectedSwatch: Color? = null,
    val detectedColorLabel: String? = null,
    val crosshairHitZone: HitZone? = null,
    val matchConfidence: Float = 0f
)

enum class MatchOutcome {
    ACTIVE,
    WIN,
    LOSE
}

enum class HitMarkerType {
    BODY,
    HEADSHOT,
    MISS,
    DAMAGE_TAKEN,
    SHIELD_BLOCKED,
    HEAL
}

data class ActiveShield(
    val playerId: String,
    val headingDeg: Float,
    val expiresAtElapsedMs: Long
)

data class HealthBoxPopup(
    val id: Long,
    val screenX: Float, // 0..1 normalized
    val screenY: Float, // 0..1 normalized
    val expiresAtElapsedMs: Long
)

data class HitFeedback(
    val type: HitMarkerType,
    val damage: Int = 0,
    val targetName: String? = null,
    val eventId: Long = 0L
)

data class MatchUiState(
    val hpByPlayerId: Map<String, Int> = emptyMap(),
    val myPlayerId: String = "host",
    val myHp: Int = MAX_HP,
    val outcome: MatchOutcome = MatchOutcome.ACTIVE,
    val winnerName: String? = null,
    val lastFeedback: HitFeedback? = null,
    val lastEventText: String? = null,
    val shieldUsesLeft: Int = MAX_SHIELD_USES,
    val activeShields: Map<String, ActiveShield> = emptyMap(),
    val healthBoxPopup: HealthBoxPopup? = null
) {
    companion object {
        const val MAX_HP = 400
        const val MAX_SHIELD_USES = 3
        const val SHIELD_DURATION_MS = 6_000L
        const val HEALTH_BOX_INTERVAL_MS = 20_000L
        const val HEALTH_BOX_VISIBLE_MS = 10_000L
        const val HEALTH_BOX_HEAL = 60
    }
}

val CallsignSuggestions: List<String> = listOf(
    "KESTREL",
    "VORTEX",
    "CIPHER",
    "NYX_09",
    "VECTOR",
    "ORION",
    "PULSE",
    "SPECTRE",
    "AXIS",
    "SOLARIS",
    "ZENITH",
    "NOVA_X"
)
