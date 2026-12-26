package com.example.ui.screens

import com.example.nearby.KillFeed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import com.example.ui.components.GameSettings
import com.example.ui.components.hudPosition
import com.example.ui.components.GameExtras
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.rememberUpdatedState
import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.audio.GameFeedbackEngine
import com.example.camera.PoseTargetAnalyzer
import com.example.model.DetectedTarget
import com.example.model.HitMarkerType
import com.example.model.HitZone
import com.example.model.MatchOutcome
import com.example.model.MatchUiState
import com.example.model.NormalizedBox
import com.example.model.SquadMember
import com.example.model.WeaponSpec
import com.example.nearby.NearbyPermissions
import com.example.sensors.CompassHeadingTracker
import com.example.ui.components.AngledHudPanel
import com.example.ui.components.FirstPersonGun
import com.example.ui.components.FloatingHealthBoxPopupOverlay
import com.example.ui.components.NeonActionButton
import com.example.ui.components.ShieldWallAttackerBarrier
import com.example.ui.components.ShieldWallButton
import com.example.ui.components.ShieldWallDefenderOverlay
import com.example.ui.components.StatusPulseBadge
import com.example.ui.theme.AlertRed
import com.example.ui.theme.HullSlate
import com.example.ui.theme.IceWhite
import com.example.ui.theme.IonAmber
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SilverMist
import com.example.ui.theme.VoidObsidian
import com.example.ui.viewmodel.WeaponHudState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import kotlin.math.min

@Composable
fun MatchScreen(
    weapon: WeaponSpec,
    squad: List<SquadMember>,
    matchState: MatchUiState,
    weaponHud: WeaponHudState,
    detectedTarget: DetectedTarget,
    onTargetDetected: (DetectedTarget) -> Unit,
    onFire: (Float) -> Unit,
    onDeployShield: (Float) -> Boolean,
    onClaimHealthBox: () -> Boolean,
    onToggleScope: () -> Unit,
    onReload: () -> Unit,
    onReturnToLobby: () -> Unit,
    onExitHome: () -> Unit
) {
    BackHandler(onBack = onReturnToLobby)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraDeniedOnce by remember { mutableStateOf(false) }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) cameraDeniedOnce = true
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Live DisplayManager-aware compass heading tracker & procedural audio/haptics engine
    var currentHeadingDeg by remember { mutableFloatStateOf(0f) }
    val compassTracker = remember {
        CompassHeadingTracker(context) { deg ->
            currentHeadingDeg = deg
        }
    }
    val feedbackEngine = remember { GameFeedbackEngine(context) }

    DisposableEffect(Unit) {
        compassTracker.start()
        onDispose {
            compassTracker.stop()
            feedbackEngine.release()
        }
    }

    // Smooth clock ticker only when a shield wall or health box popup is active
    var nowElapsedMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val hasActiveAbility = matchState.activeShields.isNotEmpty() || matchState.healthBoxPopup != null
    LaunchedEffect(hasActiveAbility) {
        if (!hasActiveAbility) return@LaunchedEffect
        while (true) {
            nowElapsedMs = SystemClock.elapsedRealtime()
            delay(100L)
        }
    }

    val localPlayer = remember(squad) { squad.firstOrNull { it.isLocal } }
    val remotePlayers = remember(squad) { squad.filter { !it.isLocal } }
    val myShield = matchState.activeShields[matchState.myPlayerId]?.takeIf { it.expiresAtElapsedMs > nowElapsedMs }
    val myShieldRemainingSec = myShield?.let { ((it.expiresAtElapsedMs - nowElapsedMs) / 1000f).coerceAtLeast(0f) } ?: 0f
    val enemyShield = detectedTarget.matchedPlayerId?.let { id ->
        matchState.activeShields[id]?.takeIf { it.expiresAtElapsedMs > nowElapsedMs }
    }
    val enemyShieldBlockedFromAngle = enemyShield != null &&
        CompassHeadingTracker.isShotBlockedByShield(enemyShield.headingDeg, currentHeadingDeg)

    // Animated screen-edge flash for firing / taking damage / healing / shield block
    LaunchedEffect(weaponHud.isReloading) {
        if (weaponHud.isReloading) com.example.audio.GunSounds.playReload()
    }
    val muzzleFlash = remember { Animatable(0f) }
    LaunchedEffect(weaponHud.muzzleFlashSeq) {
        if (weaponHud.muzzleFlashSeq > 0L) {
            com.example.audio.GunSounds.play(weapon.id)
            muzzleFlash.snapTo(0.45f)
            muzzleFlash.animateTo(0f, animationSpec = tween(140))
        }
    }

    val damageFlash = remember { Animatable(0f) }
    val healFlash = remember { Animatable(0f) }
    val shieldBlockFlash = remember { Animatable(0f) }
    var visibleHitMarker by remember { mutableStateOf<HitMarkerType?>(null) }
    var healPillText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(matchState.lastFeedback?.eventId) {
        val fb = matchState.lastFeedback ?: return@LaunchedEffect
        // Run in the screen scope so a following event cannot cancel a half-finished flash.
        scope.launch {
        when (fb.type) {
            HitMarkerType.DAMAGE_TAKEN -> {
                feedbackEngine.playDamageTaken()
                damageFlash.snapTo(0.75f)
                delay(600)
                damageFlash.animateTo(0f, animationSpec = tween(900))
            }
            HitMarkerType.BODY -> {
                feedbackEngine.playHit(isHeadshot = false)
                visibleHitMarker = fb.type
                delay(360)
                visibleHitMarker = null
            }
            HitMarkerType.HEADSHOT -> {
                feedbackEngine.playHit(isHeadshot = true)
                visibleHitMarker = fb.type
                delay(420)
                visibleHitMarker = null
            }
            HitMarkerType.SHIELD_BLOCKED -> {
                feedbackEngine.playShieldBlock()
                visibleHitMarker = fb.type
                shieldBlockFlash.snapTo(0.55f)
                shieldBlockFlash.animateTo(0f, animationSpec = tween(300))
                delay(240)
                visibleHitMarker = null
            }
            HitMarkerType.HEAL -> {
                feedbackEngine.playHeal()
                val label = if (fb.damage > 0) "+${fb.damage} HP" else "MAX HP"
                healPillText = label
                healFlash.snapTo(0.52f)
                healFlash.animateTo(0f, animationSpec = tween(360))
                delay(650)
                if (healPillText == label) healPillText = null
            }
            HitMarkerType.MISS -> Unit
        }
        }
    }

    LaunchedEffect(weaponHud.isReloading) {
        if (weaponHud.isReloading) feedbackEngine.playReload()
    }

    val activeReticleColor = when {
        enemyShieldBlockedFromAngle -> NeonCyan
        detectedTarget.crosshairHitZone == HitZone.HEAD -> PlasmaMagenta
        detectedTarget.crosshairHitZone != null -> IonAmber
        weaponHud.isScoped -> NeonCyan
        else -> IceWhite.copy(alpha = 0.88f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidObsidian)
    ) {
        // --- LAYER 1: Full-screen CameraX Preview + ML Kit Pose Detection ---
        if (hasCameraPermission) {
            CameraPoseViewport(
                remotePlayers = remotePlayers,
                isScoped = weaponHud.isScoped,
                onTargetDetected = onTargetDetected,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CameraPermissionOverlay(
                deniedOnce = cameraDeniedOnce,
                onGrant = { cameraPermLauncher.launch(Manifest.permission.CAMERA) },
                onOpenSettings = { NearbyPermissions.openAppSettings(context) },
                modifier = Modifier.fillMaxSize()
            )
        }

        // --- LAYER 2: Pose Hitboxes & Matched Player Tag Overlay ---
        if (hasCameraPermission && matchState.outcome == MatchOutcome.ACTIVE) {
            if (GameSettings.hitBox) {
            PoseHitboxOverlay(
                target = detectedTarget,
                hpByPlayerId = matchState.hpByPlayerId,
                modifier = Modifier.fillMaxSize()
            )
            }
            // Show Shield Wall barrier directly over the shielded defender on the attacker's screen
            if (enemyShield != null) {
                val enemyRemaining = ((enemyShield.expiresAtElapsedMs - nowElapsedMs) / 1000f).coerceAtLeast(0f)
                ShieldWallAttackerBarrier(
                    headBox = detectedTarget.headBox,
                    bodyBox = detectedTarget.bodyBox,
                    legBox = detectedTarget.legBox,
                    isAngleBlocked = enemyShieldBlockedFromAngle,
                    remainingSec = enemyRemaining,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // --- LAYER 2B: Defender's Own Active Shield Wall Overlay ---
        if (matchState.outcome == MatchOutcome.ACTIVE && myShield != null) {
            ShieldWallDefenderOverlay(
                currentHeadingDeg = currentHeadingDeg,
                savedShieldHeadingDeg = myShield.headingDeg,
                remainingSec = myShieldRemainingSec,
                modifier = Modifier.fillMaxSize()
            )
        }

        // --- LAYER 2D: First-person hands + gun ---
        if (hasCameraPermission && matchState.outcome == MatchOutcome.ACTIVE) {
            FirstPersonGun(
                weaponId = weapon.id,
                shotSeq = weaponHud.muzzleFlashSeq,
                isReloading = weaponHud.isReloading,
                reloadProgress = weaponHud.reloadProgress,
                isScoped = weaponHud.isScoped,
                showScreenImpact = true,
                impactColor = if (detectedTarget.crosshairHitZone != null) AlertRed else IonAmber
            )
        }

        // --- LAYER 2C: Random Timed Health Box Popup (every 30s, stays 8s) ---
        val activePopup = matchState.healthBoxPopup?.takeIf { it.expiresAtElapsedMs > nowElapsedMs }
        if (matchState.outcome == MatchOutcome.ACTIVE && activePopup != null) {
            val remSec = ((activePopup.expiresAtElapsedMs - nowElapsedMs) / 1000f).coerceAtLeast(0f)
            FloatingHealthBoxPopupOverlay(
                popup = activePopup,
                remainingSec = remSec,
                onTap = {
                    onClaimHealthBox()
                }
            )
        }

        // --- LAYER 3: Center Crosshair + Hit Marker ---
        if (hasCameraPermission && matchState.outcome == MatchOutcome.ACTIVE) {
            Box(Modifier.fillMaxSize().graphicsLayer {
                translationX = GameExtras.recoil.x
                translationY = GameExtras.recoil.y
            }, contentAlignment = Alignment.Center) {
            CrosshairOverlay(
                isScoped = weaponHud.isScoped,
                reticleColor = activeReticleColor,
                hitZone = detectedTarget.crosshairHitZone,
                hitMarker = visibleHitMarker,
                modifier = Modifier.fillMaxSize()
            )
            }
        }

        // --- LAYER 4: Subtle Muzzle, Damage, Heal & Shield Block Flashes ---
        if (muzzleFlash.value > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                weapon.accentColor.copy(alpha = muzzleFlash.value * 0.45f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
        if (damageFlash.value > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                AlertRed.copy(alpha = damageFlash.value * 0.72f)
                            )
                        )
                    )
            )
        }
        if (healFlash.value > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                SignalEmerald.copy(alpha = healFlash.value * 0.55f)
                            )
                        )
                    )
            )
        }
        if (shieldBlockFlash.value > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                NeonCyan.copy(alpha = shieldBlockFlash.value * 0.58f)
                            )
                        )
                    )
            )
        }

        // --- LAYER 5: Tactical HUD Controls ---
        if (matchState.outcome == MatchOutcome.ACTIVE) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                // TOP STRIP: Leave + Local Chest Band Pill + Enemy Status Chips
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = onReturnToLobby,
                            modifier = Modifier.testTag("match_leave_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CutCornerShape(8.dp))
                                    .background(VoidObsidian.copy(alpha = 0.72f))
                                    .border(1.dp, NeonCyan.copy(alpha = 0.5f), CutCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.match_leave),
                                    tint = IceWhite,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Remind player which chest band color they wear
                        if (localPlayer != null) {
                            StatusPulseBadge(
                                label = stringResource(R.string.match_wear_band, localPlayer.bandColor.label),
                                color = localPlayer.bandColor.color,
                                isPulsing = false,
                                modifier = Modifier.background(VoidObsidian.copy(alpha = 0.6f), CutCornerShape(6.dp))
                            )
                        }
                    }

                    // Live hit feedback pill OR heal pill OR detected torso color indicator
                    AnimatedVisibility(
                        visible = visibleHitMarker != null || healPillText != null || detectedTarget.matchedUsername != null,
                        enter = fadeIn(tween(120)),
                        exit = fadeOut(tween(180))
                    ) {
                        val text = when {
                            healPillText != null -> healPillText.orEmpty()
                            visibleHitMarker == HitMarkerType.SHIELD_BLOCKED -> stringResource(R.string.shield_blocked)
                            visibleHitMarker == HitMarkerType.HEADSHOT -> stringResource(R.string.match_headshot)
                            visibleHitMarker == HitMarkerType.BODY -> stringResource(R.string.match_body_hit)
                            detectedTarget.matchedUsername != null ->
                                "${detectedTarget.matchedUsername} • ${detectedTarget.crosshairHitZone?.name ?: "LOCKED"}"
                            else -> ""
                        }
                        val color = when {
                            healPillText != null -> SignalEmerald
                            visibleHitMarker == HitMarkerType.SHIELD_BLOCKED -> NeonCyan
                            visibleHitMarker == HitMarkerType.HEADSHOT -> PlasmaMagenta
                            visibleHitMarker == HitMarkerType.BODY -> SignalEmerald
                            else -> detectedTarget.matchedColor?.color ?: NeonCyan
                        }
                        if (text.isNotEmpty()) {
                            StatusPulseBadge(
                                label = text,
                                color = color,
                                isPulsing = true,
                                modifier = Modifier.background(VoidObsidian.copy(alpha = 0.76f), CutCornerShape(6.dp))
                            )
                        }
                    }

                    // Compact enemy HP chips (shows shield icon when that enemy's Shield Wall is active)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        remotePlayers.take(3).forEach { enemy ->
                            val hp = matchState.hpByPlayerId[enemy.id] ?: MatchUiState.MAX_HP
                            val isEnemyShielded = matchState.activeShields[enemy.id]?.let { it.expiresAtElapsedMs > nowElapsedMs } == true
                            Row(
                                modifier = Modifier
                                    .clip(CutCornerShape(6.dp))
                                    .background(VoidObsidian.copy(alpha = 0.72f))
                                    .border(
                                        1.dp,
                                        when {
                                            isEnemyShielded && hp > 0 -> NeonCyan
                                            hp > 0 -> enemy.bandColor.color.copy(alpha = 0.75f)
                                            else -> MutedSteel.copy(alpha = 0.4f)
                                        },
                                        CutCornerShape(6.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (isEnemyShielded && hp > 0) {
                                    Icon(
                                        imageVector = Icons.Default.Shield,
                                        contentDescription = stringResource(R.string.shield_enemy_up),
                                        tint = NeonCyan,
                                        modifier = Modifier.size(12.dp)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(if (hp > 0) enemy.bandColor.color else MutedSteel)
                                    )
                                }
                                Text(
                                    text = enemy.username.take(6),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (hp > 0) IceWhite else MutedSteel,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                if (GameSettings.torchButton) {
                Box(Modifier.hudPosition("torch").alpha(0.8f)) {
                    TacticalCircleButton(
                        label = "TORCH",
                        icon = Icons.Default.CenterFocusStrong,
                        accentColor = if (GameExtras.torchOn) NeonCyan else IceWhite,
                        isActive = GameExtras.torchOn,
                        sizeDp = 52,
                        onClick = { GameExtras.torchOn = !GameExtras.torchOn },
                        testTag = "match_torch_button"
                    )
                }
                }
                Box(Modifier.hudPosition("shield").alpha(0.8f)) {
                    ShieldWallButton(
                            usesLeft = matchState.shieldUsesLeft,
                            isActive = myShield != null,
                            remainingSec = myShieldRemainingSec,
                            enabled = matchState.myHp > 0 && matchState.outcome == MatchOutcome.ACTIVE,
                            onClick = {
                                if (onDeployShield(currentHeadingDeg)) {
                                    feedbackEngine.playShieldDeploy()
                                }
                            },
                            testTag = "match_shield_button"
                        )
                }
                Box(Modifier.hudPosition("scope").alpha(0.8f)) {
                    TacticalCircleButton(
                            label = stringResource(R.string.match_scope),
                            icon = Icons.Default.CenterFocusStrong,
                            accentColor = if (weaponHud.isScoped) NeonCyan else IceWhite,
                            isActive = weaponHud.isScoped,
                            sizeDp = 58,
                            onClick = onToggleScope,
                            testTag = "match_scope_button"
                        )
                }
                Box(Modifier.hudPosition("fire").alpha(0.8f)) {
                    FireTriggerButton(
                        accentColor = when {
                            enemyShieldBlockedFromAngle -> NeonCyan
                            detectedTarget.crosshairHitZone == HitZone.HEAD -> PlasmaMagenta
                            else -> weapon.accentColor
                        },
                        enabled = !weaponHud.isReloading && matchState.myHp > 0,
                        cooldownProgress = weaponHud.fireCooldownProgress,
                        onClick = { onFire(currentHeadingDeg) }
                    )
                }
                Box(Modifier.hudPosition("reload").alpha(0.8f)) {
                    ReloadCircleButton(
                        isReloading = weaponHud.isReloading,
                        progress = weaponHud.reloadProgress,
                        accentColor = IonAmber,
                        enabled = !weaponHud.isReloading && weaponHud.ammo < weaponHud.maxAmmo,
                        onClick = onReload
                    )
                }

                if (detectedTarget.crosshairHitZone != null) {
                    Text(
                        text = detectedTarget.matchedUsername ?: "PEHCHAN SAAF NAHI",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (detectedTarget.matchedUsername != null) Color(0xFFFFD21F) else Color.White,
                        modifier = Modifier.align(Alignment.Center).padding(top = 110.dp)
                    )
                }

                MatchCounters(
                    alive = matchState.hpByPlayerId.values.count { it > 0 },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 96.dp)
                )
                EliminationBanner(Modifier.align(Alignment.BottomCenter).padding(bottom = 150.dp))

                if (GameSettings.damageNumbers) {
                    DamagePopup(Modifier.align(Alignment.Center).padding(start = 90.dp, bottom = 90.dp))
                }

                // BOTTOM HUD: Health Bar (100 HP) + Ammo Count
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(end = 96.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Health Bar (100 HP)
                    HealthHudBar(
                        hp = matchState.myHp,
                        maxHp = MatchUiState.MAX_HP,
                        modifier = Modifier.widthIn(min = 210.dp, max = 280.dp)
                    )

                    // Live torso swatch hint (if a person is detected with an unmatched color)
                    if (detectedTarget.detectedSwatch != null && detectedTarget.matchedUsername == null) {
                        Row(
                            modifier = Modifier
                                .clip(CutCornerShape(6.dp))
                                .background(VoidObsidian.copy(alpha = 0.72f))
                                .border(1.dp, detectedTarget.detectedSwatch.copy(alpha = 0.6f), CutCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(detectedTarget.detectedSwatch)
                            )
                            Text(
                                text = "BAND: ${detectedTarget.detectedColorLabel ?: "?"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = IceWhite,
                                maxLines = 1
                            )
                        }
                    }

                    // Ammo counter & weapon badge
                    AmmoHudBar(
                        weapon = weapon,
                        ammo = weaponHud.ammo,
                        maxAmmo = weaponHud.maxAmmo,
                        isReloading = weaponHud.isReloading,
                        reloadProgress = weaponHud.reloadProgress
                    )
                }
            }
        }

        // --- LAYER 6: End-of-Match Overlay ("You Win" / "You Lose") ---
        AnimatedVisibility(
            visible = matchState.outcome != MatchOutcome.ACTIVE,
            enter = fadeIn(tween(260)) + scaleIn(tween(280), initialScale = 0.92f),
            exit = fadeOut(tween(200))
        ) {
            MatchOutcomeOverlay(
                outcome = matchState.outcome,
                lastEventText = matchState.lastEventText,
                onReturnToLobby = onReturnToLobby,
                onExitHome = onExitHome
            )
        }
    }
}

@Composable
private fun CameraPoseViewport(
    remotePlayers: List<SquadMember>,
    isScoped: Boolean,
    onTargetDetected: (DetectedTarget) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember { PoseTargetAnalyzer(onTargetDetected) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    LaunchedEffect(GameExtras.torchOn, cameraRef) {
        cameraRef?.cameraControl?.enableTorch(GameExtras.torchOn)
    }
    DisposableEffect(Unit) { onDispose { GameExtras.torchOn = false } }

    LaunchedEffect(remotePlayers) {
        analyzer.updateRemotePlayers(remotePlayers)
    }

    // Apply live 2x optical/digital zoom smoothly when Scope is toggled
    LaunchedEffect(isScoped, cameraRef) {
        val cam = cameraRef ?: return@LaunchedEffect
        val maxZoom = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 2f
        val targetZoom = if (isScoped) min(2f, maxZoom) else 1f
        runCatching { cam.cameraControl.setZoomRatio(targetZoom) }
    }

    DisposableEffect(Unit) {
        onDispose {
            val providerFuture = ProcessCameraProvider.getInstance(context)
            providerFuture.addListener(
                { runCatching { providerFuture.get().unbindAll() } },
                ContextCompat.getMainExecutor(context)
            )
            analyzer.close()
            analyzerExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                scaleType = PreviewView.ScaleType.FILL_CENTER
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            }

            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                runCatching {
                    val cameraProvider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also {
                            it.setAnalyzer(analyzerExecutor, analyzer)
                        }

                    cameraProvider.unbindAll()
                    cameraRef = cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                }
            }, ContextCompat.getMainExecutor(ctx))

            previewView
        },
        modifier = modifier.onSizeChanged { size ->
            analyzer.updateViewportSize(size.width.toFloat(), size.height.toFloat())
        }
    )
}

@Composable
private fun PoseHitboxOverlay(
    target: DetectedTarget,
    hpByPlayerId: Map<String, Int>,
    modifier: Modifier = Modifier
) {
    val boxColor = target.matchedColor?.color ?: NeonCyan.copy(alpha = 0.72f)
    val enemyHp = target.matchedPlayerId?.let { hpByPlayerId[it] } ?: MatchUiState.MAX_HP

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            fun drawHitbox(box: NormalizedBox, strokeColor: Color, highlighted: Boolean) {
                val left = box.left * size.width
                val top = box.top * size.height
                val width = (box.right - box.left) * size.width
                val height = (box.bottom - box.top) * size.height
                if (width <= 2f || height <= 2f) return

                if (highlighted) {
                    drawRect(
                        color = strokeColor.copy(alpha = 0.16f),
                        topLeft = Offset(left, top),
                        size = Size(width, height)
                    )
                }
                drawRect(
                    color = strokeColor.copy(alpha = if (highlighted) 0.95f else 0.55f),
                    topLeft = Offset(left, top),
                    size = Size(width, height),
                    style = Stroke(width = if (highlighted) 2.5.dp.toPx() else 1.5.dp.toPx())
                )
            }

            target.legBox?.let {
                drawHitbox(
                    box = it,
                    strokeColor = boxColor,
                    highlighted = target.crosshairHitZone == HitZone.LEGS
                )
            }
            target.bodyBox?.let {
                drawHitbox(
                    box = it,
                    strokeColor = boxColor,
                    highlighted = target.crosshairHitZone == HitZone.BODY
                )
            }
            target.headBox?.let {
                drawHitbox(
                    box = it,
                    strokeColor = if (target.crosshairHitZone == HitZone.HEAD) PlasmaMagenta else IonAmber,
                    highlighted = target.crosshairHitZone == HitZone.HEAD
                )
            }
            // Subtle torso band sample reticle
            target.torsoSampleBox?.let { box ->
                val left = box.left * size.width
                val top = box.top * size.height
                val width = (box.right - box.left) * size.width
                val height = (box.bottom - box.top) * size.height
                drawRect(
                    color = (target.detectedSwatch ?: boxColor).copy(alpha = 0.7f),
                    topLeft = Offset(left, top),
                    size = Size(width, height),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
        }

        // Floating nameplate above head box when a remote player is matched by chest band color
        if (target.matchedUsername != null && target.headBox != null) {
            val anchorX = ((target.headBox.left + target.headBox.right) / 2f).coerceIn(0.15f, 0.85f)
            val anchorY = (target.headBox.top - 0.08f).coerceIn(0.10f, 0.78f)
            androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val xDp = maxWidth * anchorX - 60.dp
                val yDp = maxHeight * anchorY
                Column(
                    modifier = Modifier
                        .padding(start = xDp.coerceAtLeast(8.dp), top = yDp)
                        .clip(CutCornerShape(6.dp))
                        .background(VoidObsidian.copy(alpha = 0.8f))
                        .border(1.dp, boxColor, CutCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "${target.matchedUsername}",
                        style = MaterialTheme.typography.labelSmall,
                        color = boxColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun CrosshairOverlay(
    isScoped: Boolean,
    reticleColor: Color,
    hitZone: HitZone?,
    hitMarker: HitMarkerType?,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val center = Offset(cx, cy)

        // Center tactical crosshair lines (hidden while aiming through the gun sight)
        val gap = if (hitZone != null) 7.dp.toPx() else 10.dp.toPx()
        val length = 12.dp.toPx()
        val stroke = if (hitZone != null) 2.5.dp.toPx() else 2.dp.toPx()

        if (!isScoped) {
            drawLine(reticleColor, Offset(cx - gap - length, cy), Offset(cx - gap, cy), stroke, StrokeCap.Round)
            drawLine(reticleColor, Offset(cx + gap, cy), Offset(cx + gap + length, cy), stroke, StrokeCap.Round)
            drawLine(reticleColor, Offset(cx, cy - gap - length), Offset(cx, cy - gap), stroke, StrokeCap.Round)
            drawLine(reticleColor, Offset(cx, cy + gap), Offset(cx, cy + gap + length), stroke, StrokeCap.Round)
        }
        drawCircle(reticleColor, radius = 2.5.dp.toPx(), center = center)

        // Hit-marker X flash
        if (hitMarker == HitMarkerType.BODY || hitMarker == HitMarkerType.HEADSHOT) {
            val hmColor = if (hitMarker == HitMarkerType.HEADSHOT) PlasmaMagenta else SignalEmerald
            val d1 = 8.dp.toPx()
            val d2 = 20.dp.toPx()
            val hmStroke = 3.dp.toPx()
            drawLine(hmColor, Offset(cx - d2, cy - d2), Offset(cx - d1, cy - d1), hmStroke, StrokeCap.Round)
            drawLine(hmColor, Offset(cx + d1, cy - d1), Offset(cx + d2, cy - d2), hmStroke, StrokeCap.Round)
            drawLine(hmColor, Offset(cx - d2, cy + d2), Offset(cx - d1, cy + d1), hmStroke, StrokeCap.Round)
            drawLine(hmColor, Offset(cx + d1, cy + d1), Offset(cx + d2, cy + d2), hmStroke, StrokeCap.Round)
        }
    }
}

@Composable
private fun TacticalCircleButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    isActive: Boolean,
    sizeDp: Int,
    onClick: () -> Unit,
    testTag: String
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "tactical_scale"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .scale(scale)
            .size(sizeDp.dp)
            .testTag(testTag)
            .clip(CircleShape)
            .background(if (isActive) accentColor.copy(alpha = 0.28f) else VoidObsidian.copy(alpha = 0.72f))
            .border(
                width = if (isActive) 2.dp else 1.2.dp,
                color = accentColor.copy(alpha = if (isActive) 1f else 0.65f),
                shape = CircleShape
            )
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = accentColor),
                onClick = onClick
            ),
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accentColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accentColor,
            maxLines = 1
        )
    }
}

@Composable
private fun FireTriggerButton(
    accentColor: Color,
    enabled: Boolean,
    cooldownProgress: Float,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 650f),
        label = "fire_scale"
    )
    val effective = if (enabled) accentColor else MutedSteel

    val fire by rememberUpdatedState(onClick)
    LaunchedEffect(pressed) {
        if (pressed) {
            kotlinx.coroutines.delay(220)
            while (true) {
                fire()
                kotlinx.coroutines.delay(40)
            }
        }
    }

    Box(
        modifier = Modifier
            .scale(scale)
            .size(84.dp)
            .testTag("match_fire_button")
            .clip(CircleShape)
            .background(effective.copy(alpha = if (enabled) 0.25f else 0.12f))
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = ripple(color = Color.White),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 3.dp.toPx()
            drawCircle(
                color = effective.copy(alpha = 0.45f),
                style = Stroke(width = stroke)
            )
            val sweep = 360f * (1f - cooldownProgress.coerceIn(0f, 1f))
            drawArc(
                color = effective,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.GpsFixed,
                contentDescription = stringResource(R.string.match_fire),
                tint = if (enabled) IceWhite else MutedSteel,
                modifier = Modifier.size(26.dp)
            )
            Text(
                text = stringResource(R.string.match_fire),
                style = MaterialTheme.typography.labelMedium,
                color = if (enabled) IceWhite else MutedSteel,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ReloadCircleButton(
    isReloading: Boolean,
    progress: Float,
    accentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val effective = if (isReloading || enabled) accentColor else MutedSteel
    Box(
        modifier = Modifier
            .size(58.dp)
            .testTag("match_reload_button")
            .clip(CircleShape)
            .background(VoidObsidian.copy(alpha = 0.72f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = effective.copy(alpha = 0.35f),
                style = Stroke(width = 2.dp.toPx())
            )
            if (isReloading) {
                drawArc(
                    color = accentColor,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = stringResource(R.string.match_reload),
                tint = effective,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (isReloading) "${(progress * 100).toInt()}%" else "RLD",
                style = MaterialTheme.typography.labelSmall,
                color = effective,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun HealthHudBar(
    hp: Int,
    maxHp: Int,
    modifier: Modifier = Modifier
) {
    val ratio = (hp.toFloat() / maxHp.toFloat()).coerceIn(0f, 1f)
    val animatedRatio by animateFloatAsState(
        targetValue = ratio,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 240f),
        label = "hp_ratio"
    )
    val hpColor = when {
        ratio <= 0.3f -> AlertRed
        ratio <= 0.6f -> IonAmber
        else -> SignalEmerald
    }

    AngledHudPanel(
        borderColor = hpColor.copy(alpha = 0.7f),
        backgroundColor = VoidObsidian.copy(alpha = 0.78f),
        cornerCut = 10.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.match_hp_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = hpColor
                )
                Text(
                    text = "$hp / $maxHp",
                    style = MaterialTheme.typography.titleLarge,
                    color = IceWhite
                )
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(18.dp)
            ) {
                drawRoundRect(
                    color = Color(0xFF1A2842),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                drawRoundRect(
                    color = hpColor,
                    size = Size(size.width * animatedRatio, size.height),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
            }
        }
    }
}

@Composable
private fun AmmoHudBar(
    weapon: WeaponSpec,
    ammo: Int,
    maxAmmo: Int,
    isReloading: Boolean,
    reloadProgress: Float
) {
    val ammoColor = when {
        isReloading -> IonAmber
        ammo <= (maxAmmo * 0.25f).toInt().coerceAtLeast(1) -> AlertRed
        else -> weapon.accentColor
    }
    AngledHudPanel(
        borderColor = ammoColor.copy(alpha = 0.7f),
        backgroundColor = VoidObsidian.copy(alpha = 0.78f),
        cornerCut = 10.dp,
        modifier = Modifier.widthIn(min = 165.dp, max = 210.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isReloading) {
                        stringResource(R.string.match_reloading)
                    } else {
                        stringResource(R.string.match_ammo_label)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = ammoColor
                )
                Text(
                    text = "$ammo / $maxAmmo",
                    style = MaterialTheme.typography.labelLarge,
                    color = IceWhite
                )
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            ) {
                drawRoundRect(
                    color = Color(0xFF1A2842),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
                val fill = if (isReloading) reloadProgress else (ammo.toFloat() / maxAmmo.coerceAtLeast(1))
                drawRoundRect(
                    color = ammoColor,
                    size = Size(size.width * fill.coerceIn(0f, 1f), size.height),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }
        }
    }
}

@Composable
private fun CameraPermissionOverlay(
    deniedOnce: Boolean,
    onGrant: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(VoidObsidian),
        contentAlignment = Alignment.Center
    ) {
        AngledHudPanel(
            borderColor = NeonCyan.copy(alpha = 0.65f),
            backgroundColor = HullSlate.copy(alpha = 0.94f),
            modifier = Modifier.widthIn(max = 460.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = null,
                    tint = NeonCyan,
                    modifier = Modifier.size(34.dp)
                )
                Text(
                    text = stringResource(R.string.match_cam_perm_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = IceWhite,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.match_cam_perm_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SilverMist,
                    textAlign = TextAlign.Center
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NeonActionButton(
                        text = stringResource(R.string.match_cam_perm_grant),
                        accentColor = NeonCyan,
                        contentColor = VoidObsidian,
                        onClick = onGrant,
                        testTag = "grant_camera_button"
                    )
                    if (deniedOnce) {
                        NeonActionButton(
                            text = stringResource(R.string.lobby_perm_settings),
                            icon = Icons.Default.Settings,
                            accentColor = IonAmber,
                            outlined = true,
                            onClick = onOpenSettings
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchOutcomeOverlay(
    outcome: MatchOutcome,
    lastEventText: String?,
    onReturnToLobby: () -> Unit,
    onExitHome: () -> Unit
) {
    val isWin = outcome == MatchOutcome.WIN
    val accent = if (isWin) SignalEmerald else AlertRed

    val pulse by rememberInfiniteTransition(label = "outcome_pulse").animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "outcome_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidObsidian.copy(alpha = 0.82f)),
        contentAlignment = Alignment.Center
    ) {
        AngledHudPanel(
            borderColor = accent.copy(alpha = 0.9f),
            backgroundColor = HullSlate.copy(alpha = 0.95f),
            cornerCut = 18.dp,
            modifier = Modifier.widthIn(min = 360.dp, max = 480.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = if (isWin) Icons.Default.EmojiEvents else Icons.Default.Warning,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier
                        .size(48.dp)
                        .scale(pulse)
                )
                Text(
                    text = if (isWin) {
                        stringResource(R.string.match_you_win)
                    } else {
                        stringResource(R.string.match_you_lose)
                    },
                    style = MaterialTheme.typography.displayMedium,
                    color = accent,
                    modifier = Modifier.testTag("match_outcome_title")
                )
                Text(
                    text = if (isWin) {
                        stringResource(R.string.match_win_sub)
                    } else {
                        stringResource(R.string.match_lose_sub)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = IceWhite
                )
                if (!lastEventText.isNullOrBlank()) {
                    Text(
                        text = lastEventText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverMist,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NeonActionButton(
                        text = stringResource(R.string.match_return_lobby),
                        accentColor = NeonCyan,
                        outlined = true,
                        onClick = onReturnToLobby,
                        testTag = "outcome_return_lobby_btn"
                    )
                    NeonActionButton(
                        text = stringResource(R.string.match_exit_home),
                        icon = Icons.Default.Home,
                        accentColor = accent,
                        contentColor = VoidObsidian,
                        onClick = onExitHome,
                        testTag = "outcome_home_btn"
                    )
                }
            }
        }
    }
}

@Composable
private fun DamagePopup(modifier: Modifier) {
    val rise = remember { Animatable(1f) }
    LaunchedEffect(GameExtras.damageSeq) {
        if (GameExtras.damageSeq > 0L) {
            rise.snapTo(0f)
            rise.animateTo(1f, tween(700))
        }
    }
    if (rise.value < 1f) {
        Text(
            text = GameExtras.damageText,
            style = MaterialTheme.typography.titleMedium,
            color = if (GameExtras.damageHead) Color(0xFFFFD21F) else Color.White,
            modifier = modifier.offset(y = (-40 * rise.value).dp).alpha(1f - rise.value)
        )
    }
}

/** Small Free Fire style counter at the top. */
@Composable
private fun MatchCounters(alive: Int, modifier: Modifier) {
    DisposableEffect(Unit) { onDispose { KillFeed.reset() } }
    Text(
        text = "ALIVE $alive   |   KILL ${KillFeed.myKills}" +
            (com.example.nearby.OnlineStatus.ping.takeIf { it >= 0 }?.let { "   |   $it ms" } ?: ""),
        style = MaterialTheme.typography.labelMedium,
        color = Color.White,
        modifier = modifier
            .background(Color(0x99000000), RoundedCornerShape(6.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp)
    )
}

/** Shows who eliminated whom for two seconds. */
@Composable
private fun EliminationBanner(modifier: Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(KillFeed.seq) {
        if (KillFeed.seq > 0L) {
            visible = true
            kotlinx.coroutines.delay(2000)
            visible = false
        }
    }
    if (visible) {
        Text(
            text = KillFeed.message,
            style = MaterialTheme.typography.titleSmall,
            color = Color(0xFFFFD21F),
            modifier = modifier
                .background(Color(0xB3000000), RoundedCornerShape(6.dp))
                .padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }
}
