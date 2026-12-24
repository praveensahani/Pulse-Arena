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
    RED("red", "RED", Color(0xFFFF334B), 0f, 22f),
    BLUE("blue", "BLUE", Color(0xFF2B8FFF), 215f, 30f),
    GREEN("green", "GREEN", Color(0xFF1EE06E), 140f, 32f),
    YELLOW("yellow", "YELLOW", Color(0xFFFFDC1F), 52f, 20f),
    ORANGE("orange", "ORANGE", Color(0xFFFF7A14), 26f, 18f),
    MAGENTA("magenta", "MAGENTA", Color(0xFFFF2AD4), 312f, 28f);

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
            name = "AR-9 ION VANGUARD",
            code = "MK-IV",
            weaponClass = "ASSAULT",
            cellType = "PLASMA",
            accentColor = NeonCyan,
            imageRes = R.drawable.img_weapon_plasma_rifle_1798029316463,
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
            name = "VX-2 MAGNUM RAIL",
            code = "MK-II",
            weaponClass = "SIDEARM",
            cellType = "COIL",
            accentColor = PlasmaMagenta,
            imageRes = R.drawable.img_weapon_rail_pistol_1798029316506,
            damage = 0.66f,
            fireRate = 0.76f,
            range = 0.62f,
            energy = 0.94f,
            tagline = "Twin-rail accelerator sidearm with snappy reloads.",
            damagePoints = 24,
            fireRateMs = 300L,
            magazineSize = 12,
            reloadTimeMs = 1300L
        ),
        WeaponSpec(
            id = "pulse_shotgun",
            name = "SG-8 BREACHER CORE",
            code = "MK-VII",
            weaponClass = "SCATTER",
            cellType = "THERMAL",
            accentColor = IonAmber,
            imageRes = R.drawable.img_weapon_pulse_shotgun_1798029317361,
            damage = 0.92f,
            fireRate = 0.44f,
            range = 0.38f,
            energy = 0.62f,
            tagline = "Heavy amber scattergun that overwhelms close sectors.",
            damagePoints = 40,
            fireRateMs = 740L,
            magazineSize = 6,
            reloadTimeMs = 2300L
        ),
        WeaponSpec(
            id = "nova_sniper",
            name = "SR-X NOVA LANCE",
            code = "MK-IX",
            weaponClass = "PRECISION",
            cellType = "VOID",
            accentColor = NovaViolet,
            imageRes = R.drawable.img_weapon_nova_sniper_1798029317111,
            damage = 0.99f,
            fireRate = 0.30f,
            range = 0.98f,
            energy = 0.70f,
            tagline = "Long-rail photon rifle engineered for pinpoint locks.",
            damagePoints = 55,
            fireRateMs = 1150L,
            magazineSize = 4,
            reloadTimeMs = 2600L
        )
    )

    fun findById(id: String): WeaponSpec =
        weapons.firstOrNull { it.id == id } ?: weapons.first()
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
        const val MAX_HP = 100
        const val MAX_SHIELD_USES = 3
        const val SHIELD_DURATION_MS = 6_000L
        const val HEALTH_BOX_INTERVAL_MS = 30_000L
        const val HEALTH_BOX_VISIBLE_MS = 8_000L
        const val HEALTH_BOX_HEAL = 25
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
