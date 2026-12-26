package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.audio.GameFeedbackEngine
import com.example.model.HealthBoxPopup
import com.example.model.MatchUiState
import com.example.model.WeaponSpec
import com.example.nearby.NearbyPermissions
import com.example.sensors.CompassHeadingTracker
import com.example.solo.DroneOverlayItem
import com.example.solo.SoloArRenderer
import com.example.solo.SoloShotResult
import com.example.solo.SoloSnapshot
import com.example.ui.components.AngledHudPanel
import com.example.ui.components.FirstPersonGun
import com.example.ui.components.FloatingHealthBoxPopupOverlay
import com.example.ui.components.NeonActionButton
import com.example.ui.components.ShieldWallButton
import com.example.ui.components.ShieldWallDefenderOverlay
import com.example.ui.components.StatusPulseBadge
import kotlin.random.Random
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
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.google.ar.core.exceptions.UnavailableArcoreNotInstalledException
import com.google.ar.core.exceptions.UnavailableDeviceNotCompatibleException
import com.google.ar.core.exceptions.UnavailableSdkTooOldException
import com.google.ar.core.exceptions.UnavailableUserDeclinedInstallationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed interface SoloArStatus {
    data object Checking : SoloArStatus
    data object Ready : SoloArStatus
    data object DepthUnsupported : SoloArStatus
    data class ArCoreUnavailable(val reason: String?) : SoloArStatus
}

@Composable
fun SoloScreen(
    weapon: WeaponSpec,
    onExitHome: () -> Unit
) {
    BackHandler(onBack = onExitHome)

    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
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

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var arStatus by remember { mutableStateOf<SoloArStatus>(SoloArStatus.Checking) }
    var sessionRef by remember { mutableStateOf<Session?>(null) }
    var glViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }
    var snapshot by remember { mutableStateOf(SoloSnapshot()) }
    var matchWon by remember { mutableStateOf(false) }
    var matchLost by remember { mutableStateOf(false) }
    var playerHp by remember { mutableIntStateOf(SoloArRenderer.PLAYER_MAX_HP) }
    var healFeedbackText by remember { mutableStateOf<String?>(null) }
    var shieldBlockFeedback by remember { mutableStateOf(false) }

    // Compass heading + procedural audio/haptics engine
    var currentHeadingDeg by remember { mutableFloatStateOf(0f) }
    val compassTracker = remember {
        CompassHeadingTracker(context) { deg -> currentHeadingDeg = deg }
    }
    val feedbackEngine = remember { GameFeedbackEngine(context) }

    // Shield Wall state (3 uses per match, lasts 6s, blocks ±60° compass arc)
    var shieldUsesLeft by remember { mutableIntStateOf(MatchUiState.MAX_SHIELD_USES) }
    var shieldHeadingDeg by remember { mutableStateOf<Float?>(null) }
    var shieldExpiresAtMs by remember { mutableLongStateOf(0L) }
    var popupHealthBox by remember { mutableStateOf<HealthBoxPopup?>(null) }
    var nowElapsedMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    DisposableEffect(Unit) {
        compassTracker.start()
        onDispose {
            compassTracker.stop()
            feedbackEngine.release()
        }
    }

    // Weapon runtime state using the exact selected gun's stats
    var ammo by remember(weapon.id) { mutableIntStateOf(weapon.magazineSize) }
    var isReloading by remember(weapon.id) { mutableStateOf(false) }
    var reloadProgress by remember(weapon.id) { mutableStateOf(0f) }
    var isScoped by remember { mutableStateOf(false) }
    var lastShotMs by remember { mutableLongStateOf(0L) }
    var shotSeq by remember { mutableLongStateOf(0L) }
    var reloadJob by remember { mutableStateOf<Job?>(null) }
    var arRetryKey by remember { mutableIntStateOf(0) }
    var arInstallRequested by remember { mutableStateOf(false) }
    var dronesSeen by remember { mutableStateOf(false) }
    var cooldownProgress by remember { mutableStateOf(0f) }
    var hitMarkerMode by remember { mutableStateOf<SoloShotResult?>(null) }
    val muzzleFlash = remember { Animatable(0f) }
    val damageFlash = remember { Animatable(0f) }
    val healFlash = remember { Animatable(0f) }
    val shieldBlockFlash = remember { Animatable(0f) }
    val isMatchEnded = matchWon || matchLost

    // Timed floating Health Box popup every 30s, stays 8s
    LaunchedEffect(arStatus, isMatchEnded) {
        if (arStatus != SoloArStatus.Ready || isMatchEnded) return@LaunchedEffect
        var seq = 1L
        while (true) {
            delay(MatchUiState.HEALTH_BOX_INTERVAL_MS)
            if (matchWon || matchLost) break
            val id = seq++
            val popup = HealthBoxPopup(
                id = id,
                screenX = Random.nextFloat() * 0.54f + 0.16f,
                screenY = Random.nextFloat() * 0.46f + 0.22f,
                expiresAtElapsedMs = SystemClock.elapsedRealtime() + MatchUiState.HEALTH_BOX_VISIBLE_MS
            )
            popupHealthBox = popup
            delay(MatchUiState.HEALTH_BOX_VISIBLE_MS)
            if (popupHealthBox?.id == id) {
                popupHealthBox = null
            }
        }
    }

    val hasActiveAbility = (shieldExpiresAtMs > nowElapsedMs && shieldHeadingDeg != null) || popupHealthBox != null
    LaunchedEffect(hasActiveAbility, shieldExpiresAtMs, popupHealthBox?.id) {
        if (!hasActiveAbility) return@LaunchedEffect
        while (true) {
            val now = SystemClock.elapsedRealtime()
            nowElapsedMs = now
            if (shieldExpiresAtMs in 1..now) {
                shieldExpiresAtMs = 0L
                shieldHeadingDeg = null
            }
            val curPopup = popupHealthBox
            if (curPopup != null && now >= curPopup.expiresAtElapsedMs) {
                popupHealthBox = null
            }
            if (shieldHeadingDeg == null && popupHealthBox == null) break
            delay(100L)
        }
    }

    val renderer = remember {
        SoloArRenderer(
            context = context.applicationContext,
            sessionProvider = { sessionRef },
            onSnapshot = { snap ->
                mainHandler.post {
                    snapshot = snap
                    if (snap.dronesAlive > 0) dronesSeen = true
                    if (!matchLost && !matchWon && dronesSeen && snap.dronesAlive == 0) {
                        matchWon = true
                    }
                }
            },
            onPlayerDamaged = { dmg, incomingRelAngleDeg ->
                mainHandler.post {
                    if (matchWon || matchLost) return@post
                    val now = SystemClock.elapsedRealtime()
                    val savedHeading = shieldHeadingDeg
                    val incomingCompassDeg = CompassHeadingTracker.normalizeDeg(compassTracker.currentHeadingDeg + incomingRelAngleDeg)
                    val blockedByShield = savedHeading != null &&
                        shieldExpiresAtMs > now &&
                        CompassHeadingTracker.angularDistanceDeg(savedHeading, incomingCompassDeg) <= CompassHeadingTracker.SHIELD_HALF_ARC_DEG

                    if (blockedByShield) {
                        feedbackEngine.playShieldBlock()
                        scope.launch {
                            shieldBlockFeedback = true
                            shieldBlockFlash.snapTo(0.55f)
                            shieldBlockFlash.animateTo(0f, tween(300))
                            delay(240)
                            shieldBlockFeedback = false
                        }
                        return@post
                    }

                    feedbackEngine.playDamageTaken()
                    val nextHp = (playerHp - dmg).coerceAtLeast(0)
                    playerHp = nextHp
                    scope.launch {
                        damageFlash.snapTo(0.75f)
                        delay(600L)
                        damageFlash.animateTo(0f, tween(900))
                    }
                    if (nextHp <= 0) {
                        matchLost = true
                    }
                }
            }
        )
    }

    LaunchedEffect(isScoped) {
        renderer.setScoped(isScoped)
    }

    LaunchedEffect(isMatchEnded) {
        renderer.setMatchFrozen(isMatchEnded)
    }

    // Create ARCore session and strictly verify Depth API support
    LaunchedEffect(hasCameraPermission, arRetryKey) {
        if (!hasCameraPermission) return@LaunchedEffect
        if (sessionRef != null) return@LaunchedEffect
        arStatus = SoloArStatus.Checking
        try {
            if (activity != null) {
                val install = ArCoreApk.getInstance().requestInstall(activity, !arInstallRequested)
                if (install == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                    arInstallRequested = true
                    return@LaunchedEffect
                }
            }
            val newSession = Session(context)
            val supportsDepth = newSession.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
            if (!supportsDepth) {
                newSession.close()
                arStatus = SoloArStatus.DepthUnsupported
                return@LaunchedEffect
            }
            val config = Config(newSession).apply {
                depthMode = Config.DepthMode.AUTOMATIC
                focusMode = Config.FocusMode.AUTO
                updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
            }
            newSession.configure(config)
            newSession.resume()
            sessionRef = newSession
            arStatus = SoloArStatus.Ready
        } catch (_: UnavailableDeviceNotCompatibleException) {
            arStatus = SoloArStatus.DepthUnsupported
        } catch (_: UnavailableArcoreNotInstalledException) {
            arStatus = SoloArStatus.ArCoreUnavailable("Install Google Play Services for AR")
        } catch (_: UnavailableUserDeclinedInstallationException) {
            arStatus = SoloArStatus.ArCoreUnavailable("ARCore installation declined")
        } catch (_: UnavailableSdkTooOldException) {
            arStatus = SoloArStatus.ArCoreUnavailable("Update Android / ARCore services")
        } catch (e: Throwable) {
            arStatus = SoloArStatus.ArCoreUnavailable(e.localizedMessage)
        }
    }

    // Lifecycle pause/resume for ARCore session & GLSurfaceView
    DisposableEffect(lifecycleOwner, sessionRef, glViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (arInstallRequested && sessionRef == null) arRetryKey++
                    runCatching { sessionRef?.resume() }
                    glViewRef?.onResume()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    glViewRef?.onPause()
                    runCatching { sessionRef?.pause() }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            runCatching { glViewRef?.onPause() }
            runCatching { sessionRef?.pause() }
            runCatching { sessionRef?.close() }
            sessionRef = null
        }
    }

    fun triggerReload() {
        if (isReloading || ammo >= weapon.magazineSize || isMatchEnded) return
        com.example.audio.GunSounds.playReload(weapon.id)
        reloadJob = scope.launch {
            isReloading = true
            reloadProgress = 0f
            val totalMs = weapon.reloadTimeMs.coerceAtLeast(300L)
            var elapsed = 0L
            while (elapsed < totalMs) {
                delay(40L)
                elapsed = (elapsed + 40L).coerceAtMost(totalMs)
                reloadProgress = elapsed.toFloat() / totalMs.toFloat()
            }
            ammo = weapon.magazineSize
            isReloading = false
            reloadProgress = 0f
        }
    }

    fun triggerFire() {
        if (isMatchEnded || isReloading || arStatus != SoloArStatus.Ready) return
        if (ammo <= 0) {
            triggerReload()
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastShotMs < weapon.fireRateMs) return
        lastShotMs = now
        shotSeq++
        ammo = (ammo - 1).coerceAtLeast(0)
        com.example.audio.GunSounds.play(weapon.id)

        scope.launch {
            muzzleFlash.snapTo(0.45f)
            muzzleFlash.animateTo(0f, tween(130))
        }
        scope.launch {
            var elapsed = 0L
            val dur = weapon.fireRateMs
            while (elapsed < dur) {
                delay(30L)
                elapsed = (elapsed + 30L).coerceAtMost(dur)
                cooldownProgress = 1f - (elapsed.toFloat() / dur.toFloat())
            }
            cooldownProgress = 0f
        }

        val result = renderer.fireAtCrosshair(weapon.damagePoints)
        if (result == SoloShotResult.HIT || result == SoloShotResult.DESTROYED) {
            feedbackEngine.playHit(isHeadshot = result == SoloShotResult.DESTROYED)
        }
        scope.launch {
            hitMarkerMode = result
            delay(380L)
            if (hitMarkerMode == result) hitMarkerMode = null
        }

        if (ammo == 0) {
            triggerReload()
        }
    }

    fun applySoloHeal() {
        val prev = playerHp
        val next = (prev + SoloArRenderer.HEALTH_BOX_HEAL).coerceAtMost(SoloArRenderer.PLAYER_MAX_HP)
        playerHp = next
        val gained = next - prev
        val label = if (gained > 0) "+$gained HP" else "MAX HP"
        feedbackEngine.playHeal()
        scope.launch {
            healFlash.snapTo(0.55f)
            healFlash.animateTo(0f, tween(380))
        }
        scope.launch {
            healFeedbackText = label
            delay(900L)
            if (healFeedbackText == label) healFeedbackText = null
        }
    }

    fun handleHealthBoxPickup(boxId: Int) {
        if (isMatchEnded) return
        if (renderer.collectHealthBox(boxId)) {
            applySoloHeal()
        }
    }

    fun deploySoloShield() {
        if (isMatchEnded || shieldUsesLeft <= 0) return
        val now = SystemClock.elapsedRealtime()
        if (shieldHeadingDeg != null && shieldExpiresAtMs > now) return
        shieldUsesLeft = (shieldUsesLeft - 1).coerceAtLeast(0)
        shieldHeadingDeg = compassTracker.currentHeadingDeg
        shieldExpiresAtMs = now + MatchUiState.SHIELD_DURATION_MS
        nowElapsedMs = now
        feedbackEngine.playShieldDeploy()
    }

    fun restartSolo() {
        dronesSeen = false
        matchWon = false
        matchLost = false
        playerHp = SoloArRenderer.PLAYER_MAX_HP
        reloadJob?.cancel()
        ammo = weapon.magazineSize
        isReloading = false
        reloadProgress = 0f
        isScoped = false
        hitMarkerMode = null
        healFeedbackText = null
        shieldUsesLeft = MatchUiState.MAX_SHIELD_USES
        shieldHeadingDeg = null
        shieldExpiresAtMs = 0L
        popupHealthBox = null
        shieldBlockFeedback = false
        renderer.requestReset()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidObsidian)
    ) {
        when {
            !hasCameraPermission -> {
                SoloPermissionPanel(
                    deniedOnce = cameraDeniedOnce,
                    onGrant = { cameraPermLauncher.launch(Manifest.permission.CAMERA) },
                    onOpenSettings = { NearbyPermissions.openAppSettings(context) },
                    onExitHome = onExitHome
                )
            }

            arStatus is SoloArStatus.DepthUnsupported -> {
                SoloUnsupportedPanel(
                    title = stringResource(R.string.solo_depth_unsupported_title),
                    body = stringResource(R.string.solo_depth_unsupported_body),
                    onExitHome = onExitHome
                )
            }

            arStatus is SoloArStatus.ArCoreUnavailable -> {
                val extra = (arStatus as SoloArStatus.ArCoreUnavailable).reason
                SoloUnsupportedPanel(
                    title = stringResource(R.string.solo_arcore_unavailable_title),
                    body = extra ?: stringResource(R.string.solo_arcore_unavailable_body),
                    onExitHome = onExitHome
                )
            }

            arStatus is SoloArStatus.Checking -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    StatusPulseBadge(
                        label = stringResource(R.string.solo_depth_scanning),
                        color = NeonCyan,
                        isPulsing = true
                    )
                }
            }

            else -> {
                // Live ARCore + Depth API OpenGL ES 2.0 Surface
                AndroidView(
                    factory = { ctx ->
                        GLSurfaceView(ctx).apply {
                            preserveEGLContextOnPause = true
                            setEGLContextClientVersion(2)
                            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                            setRenderer(renderer)
                            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                            glViewRef = this
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Floating per-drone health bars (auto-hidden behind real walls via depth buffer)
                if (!isMatchEnded) {
                    DroneHealthBarsOverlay(overlays = snapshot.overlays)
                }

                // Interactive health box overlays (+25 HP tap when close)
                if (!isMatchEnded) {
                    HealthBoxOverlays(
                        boxes = snapshot.healthBoxOverlays,
                        onPickup = { boxId -> handleHealthBoxPickup(boxId) }
                    )
                }

                // Off-screen drone directional arrows along viewport edge
                if (!isMatchEnded) {
                    OffscreenDroneArrowsOverlay(arrows = snapshot.offscreenArrows)
                }

                // Active Shield Wall barrier on defender's screen
                val savedShieldHeading = shieldHeadingDeg
                val isShieldActive = savedShieldHeading != null && shieldExpiresAtMs > nowElapsedMs
                val shieldRemainingSec = if (isShieldActive) {
                    ((shieldExpiresAtMs - nowElapsedMs) / 1000f).coerceAtLeast(0f)
                } else {
                    0f
                }
                if (!isMatchEnded && isShieldActive && savedShieldHeading != null) {
                    ShieldWallDefenderOverlay(
                        currentHeadingDeg = currentHeadingDeg,
                        savedShieldHeadingDeg = savedShieldHeading,
                        remainingSec = shieldRemainingSec
                    )
                }

                // First-person hands + gun
                if (!isMatchEnded) {
                    FirstPersonGun(
                        weaponId = weapon.id,
                        shotSeq = shotSeq,
                        isReloading = isReloading,
                        reloadProgress = reloadProgress,
                        isScoped = isScoped
                    )
                }

                // Timed floating Health Box popup (every 30s, stays 8s)
                val activePopup = popupHealthBox?.takeIf { it.expiresAtElapsedMs > nowElapsedMs }
                if (!isMatchEnded && activePopup != null) {
                    val remSec = ((activePopup.expiresAtElapsedMs - nowElapsedMs) / 1000f).coerceAtLeast(0f)
                    FloatingHealthBoxPopupOverlay(
                        popup = activePopup,
                        remainingSec = remSec,
                        onTap = {
                            popupHealthBox = null
                            applySoloHeal()
                        }
                    )
                }

                // Center crosshair and hit marker
                if (!isMatchEnded) {
                    SoloCrosshairOverlay(
                        isScoped = isScoped,
                        isLocked = snapshot.targetedDroneId != null && !snapshot.isCrosshairBlockedByWall,
                        isBlockedByWall = snapshot.isCrosshairBlockedByWall,
                        hitResult = hitMarkerMode
                    )
                }

                // Muzzle flash edge pulse
                if (muzzleFlash.value > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        weapon.accentColor.copy(alpha = muzzleFlash.value * 0.42f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                }

                // Damage hit red vignette flash
                if (damageFlash.value > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        AlertRed.copy(alpha = damageFlash.value * 0.62f)
                                    )
                                )
                            )
                    )
                }

                // Heal pickup emerald vignette flash
                if (healFlash.value > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        SignalEmerald.copy(alpha = healFlash.value * 0.50f)
                                    )
                                )
                            )
                    )
                }

                // Shield block cyan vignette flash
                if (shieldBlockFlash.value > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        NeonCyan.copy(alpha = shieldBlockFlash.value * 0.55f)
                                    )
                                )
                            )
                    )
                }

                // --- TACTICAL HUD ---
                if (!isMatchEnded) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.displayCutout)
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        // Top bar: Home + Drone Count + Med count + Aggro/Wall alerts + Depth status
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                IconButton(
                                    onClick = onExitHome,
                                    modifier = Modifier.testTag("solo_back_button")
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
                                            contentDescription = stringResource(R.string.match_exit_home),
                                            tint = IceWhite,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                StatusPulseBadge(
                                    label = stringResource(
                                        R.string.solo_drones_left,
                                        snapshot.dronesAlive,
                                        snapshot.totalDrones
                                    ),
                                    color = if (snapshot.isAggressive) AlertRed else PlasmaMagenta,
                                    isPulsing = snapshot.isAggressive,
                                    modifier = Modifier.background(VoidObsidian.copy(alpha = 0.68f), CutCornerShape(6.dp))
                                )
                                StatusPulseBadge(
                                    label = stringResource(R.string.solo_med_count, snapshot.healthBoxesLeft),
                                    color = SignalEmerald,
                                    isPulsing = false,
                                    modifier = Modifier.background(VoidObsidian.copy(alpha = 0.68f), CutCornerShape(6.dp))
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AnimatedVisibility(
                                    visible = shieldBlockFeedback,
                                    enter = fadeIn(tween(100)),
                                    exit = fadeOut(tween(160))
                                ) {
                                    StatusPulseBadge(
                                        label = stringResource(R.string.shield_blocked),
                                        color = NeonCyan,
                                        isPulsing = true,
                                        modifier = Modifier.background(VoidObsidian.copy(alpha = 0.84f), CutCornerShape(6.dp))
                                    )
                                }
                                AnimatedVisibility(
                                    visible = snapshot.isAggressive,
                                    enter = fadeIn(tween(140)),
                                    exit = fadeOut(tween(180))
                                ) {
                                    StatusPulseBadge(
                                        label = stringResource(R.string.solo_aggro_alert),
                                        color = AlertRed,
                                        isPulsing = true,
                                        modifier = Modifier
                                            .background(VoidObsidian.copy(alpha = 0.80f), CutCornerShape(6.dp))
                                            .testTag("solo_aggro_badge")
                                    )
                                }
                                AnimatedVisibility(
                                    visible = snapshot.isCrosshairBlockedByWall || hitMarkerMode == SoloShotResult.BLOCKED_BY_WALL,
                                    enter = fadeIn(tween(100)),
                                    exit = fadeOut(tween(160))
                                ) {
                                    StatusPulseBadge(
                                        label = stringResource(R.string.solo_blocked_by_wall),
                                        color = IonAmber,
                                        isPulsing = true,
                                        modifier = Modifier.background(VoidObsidian.copy(alpha = 0.78f), CutCornerShape(6.dp))
                                    )
                                }
                            }

                            StatusPulseBadge(
                                label = if (snapshot.hasDepthMap) {
                                    stringResource(R.string.solo_depth_active)
                                } else {
                                    stringResource(R.string.solo_depth_scanning)
                                },
                                color = if (snapshot.hasDepthMap) SignalEmerald else IonAmber,
                                isPulsing = !snapshot.hasDepthMap,
                                modifier = Modifier.background(VoidObsidian.copy(alpha = 0.65f), CutCornerShape(6.dp))
                            )
                        }

                        // Heal confirmation pill near upper-center
                        AnimatedVisibility(
                            visible = healFeedbackText != null,
                            enter = fadeIn(tween(120)) + scaleIn(tween(140), initialScale = 0.9f),
                            exit = fadeOut(tween(240)),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 56.dp)
                        ) {
                            StatusPulseBadge(
                                label = healFeedbackText.orEmpty(),
                                color = SignalEmerald,
                                isPulsing = true,
                                modifier = Modifier.background(VoidObsidian.copy(alpha = 0.84f), CutCornerShape(6.dp))
                            )
                        }

                        // Right-side controls: [Shield | 2X Scope], Fire, Reload
                        Column(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ShieldWallButton(
                                    usesLeft = shieldUsesLeft,
                                    isActive = isShieldActive,
                                    remainingSec = shieldRemainingSec,
                                    enabled = !isMatchEnded,
                                    onClick = { deploySoloShield() },
                                    testTag = "solo_shield_button"
                                )

                                SoloCircleButton(
                                    label = stringResource(R.string.match_scope),
                                    icon = Icons.Default.CenterFocusStrong,
                                    accentColor = if (isScoped) NeonCyan else IceWhite,
                                    active = isScoped,
                                    onClick = { if (!isMatchEnded) isScoped = !isScoped },
                                    testTag = "solo_scope_button"
                                )
                            }

                            SoloFireButton(
                                accentColor = if (snapshot.targetedDroneId != null && !snapshot.isCrosshairBlockedByWall) {
                                    PlasmaMagenta
                                } else {
                                    weapon.accentColor
                                },
                                enabled = !isReloading && !isMatchEnded,
                                cooldownProgress = cooldownProgress,
                                onClick = { triggerFire() }
                            )

                            SoloReloadButton(
                                isReloading = isReloading,
                                progress = reloadProgress,
                                enabled = !isReloading && !isMatchEnded && ammo < weapon.magazineSize,
                                onClick = { triggerReload() }
                            )
                        }

                        // Bottom bar: Player 100 HP + Weapon Info + Ammo Count
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(end = 96.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                SoloHealthHudBar(
                                    hp = playerHp,
                                    maxHp = SoloArRenderer.PLAYER_MAX_HP
                                )

                                AngledHudPanel(
                                    borderColor = weapon.accentColor.copy(alpha = 0.65f),
                                    backgroundColor = VoidObsidian.copy(alpha = 0.78f),
                                    cornerCut = 8.dp
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = weapon.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = IceWhite
                                        )
                                        Text(
                                            text = "DMG ${weapon.damagePoints}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = weapon.accentColor
                                        )
                                    }
                                }
                            }

                            AngledHudPanel(
                                borderColor = (if (isReloading) IonAmber else weapon.accentColor).copy(alpha = 0.7f),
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
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (isReloading) {
                                                stringResource(R.string.match_reloading)
                                            } else {
                                                stringResource(R.string.match_ammo_label)
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isReloading) IonAmber else weapon.accentColor
                                        )
                                        Text(
                                            text = "$ammo / ${weapon.magazineSize}",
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
                                        val fill = if (isReloading) {
                                            reloadProgress
                                        } else {
                                            ammo.toFloat() / weapon.magazineSize.coerceAtLeast(1)
                                        }
                                        drawRoundRect(
                                            color = if (isReloading) IonAmber else weapon.accentColor,
                                            size = Size(size.width * fill.coerceIn(0f, 1f), size.height),
                                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // --- WIN OVERLAY ---
                AnimatedVisibility(
                    visible = matchWon,
                    enter = fadeIn(tween(260)) + scaleIn(tween(280), initialScale = 0.92f),
                    exit = fadeOut(tween(200))
                ) {
                    SoloWinOverlay(
                        onPlayAgain = { restartSolo() },
                        onExitHome = onExitHome
                    )
                }

                // --- LOSE OVERLAY (0 HP) ---
                AnimatedVisibility(
                    visible = matchLost,
                    enter = fadeIn(tween(260)) + scaleIn(tween(280), initialScale = 0.92f),
                    exit = fadeOut(tween(200))
                ) {
                    SoloLoseOverlay(
                        onPlayAgain = { restartSolo() },
                        onExitHome = onExitHome
                    )
                }
            }
        }
    }
}

@Composable
private fun DroneHealthBarsOverlay(overlays: List<DroneOverlayItem>) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        overlays.forEach { drone ->
            val ratio = (drone.hp.toFloat() / drone.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
            val barColor = when {
                drone.isHitFlashing -> Color.White
                ratio <= 0.35f -> AlertRed
                ratio <= 0.65f -> IonAmber
                else -> SignalEmerald
            }
            val xDp = (maxWidth * drone.screenX - 36.dp).coerceIn(8.dp, maxWidth - 80.dp)
            val yDp = (maxHeight * drone.screenY).coerceIn(48.dp, maxHeight - 80.dp)

            Column(
                modifier = Modifier
                    .padding(start = xDp, top = yDp)
                    .widthIn(min = 72.dp, max = 72.dp)
                    .clip(CutCornerShape(4.dp))
                    .background(VoidObsidian.copy(alpha = 0.72f))
                    .border(
                        width = if (drone.isTargeted || drone.isAggressive) 1.5.dp else 1.dp,
                        color = when {
                            drone.isTargeted -> PlasmaMagenta
                            drone.isAggressive -> AlertRed
                            else -> barColor.copy(alpha = 0.75f)
                        },
                        shape = CutCornerShape(4.dp)
                    )
                    .padding(horizontal = 4.dp, vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "${drone.hp} HP",
                    style = MaterialTheme.typography.labelSmall,
                    color = IceWhite,
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1A2842))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(ratio)
                            .height(4.dp)
                            .background(barColor)
                    )
                }
            }
        }
    }
}

@Composable
private fun SoloCrosshairOverlay(
    isScoped: Boolean,
    isLocked: Boolean,
    isBlockedByWall: Boolean,
    hitResult: SoloShotResult?
) {
    val reticleColor = when {
        isBlockedByWall -> IonAmber
        isLocked -> PlasmaMagenta
        isScoped -> NeonCyan
        else -> IceWhite.copy(alpha = 0.9f)
    }
    Canvas(modifier = Modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val center = Offset(cx, cy)

        val gap = if (isLocked) 6.dp.toPx() else 10.dp.toPx()
        val len = 12.dp.toPx()
        val stroke = if (isLocked) 2.5.dp.toPx() else 2.dp.toPx()
        if (!isScoped) {
            drawLine(reticleColor, Offset(cx - gap - len, cy), Offset(cx - gap, cy), stroke, StrokeCap.Round)
            drawLine(reticleColor, Offset(cx + gap, cy), Offset(cx + gap + len, cy), stroke, StrokeCap.Round)
            drawLine(reticleColor, Offset(cx, cy - gap - len), Offset(cx, cy - gap), stroke, StrokeCap.Round)
            drawLine(reticleColor, Offset(cx, cy + gap), Offset(cx, cy + gap + len), stroke, StrokeCap.Round)
        }
        drawCircle(reticleColor, radius = 2.5.dp.toPx(), center = center)

        if (hitResult == SoloShotResult.HIT || hitResult == SoloShotResult.DESTROYED) {
            val hmColor = if (hitResult == SoloShotResult.DESTROYED) PlasmaMagenta else SignalEmerald
            val d1 = 8.dp.toPx()
            val d2 = 20.dp.toPx()
            drawLine(hmColor, Offset(cx - d2, cy - d2), Offset(cx - d1, cy - d1), 3.dp.toPx(), StrokeCap.Round)
            drawLine(hmColor, Offset(cx + d1, cy - d1), Offset(cx + d2, cy - d2), 3.dp.toPx(), StrokeCap.Round)
            drawLine(hmColor, Offset(cx - d2, cy + d2), Offset(cx - d1, cy + d1), 3.dp.toPx(), StrokeCap.Round)
            drawLine(hmColor, Offset(cx + d1, cy + d1), Offset(cx + d2, cy + d2), 3.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
private fun SoloCircleButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "solo_btn_scale"
    )
    Column(
        modifier = Modifier
            .scale(scale)
            .size(58.dp)
            .testTag(testTag)
            .clip(CircleShape)
            .background(if (active) accentColor.copy(alpha = 0.28f) else VoidObsidian.copy(alpha = 0.72f))
            .border(
                width = if (active) 2.dp else 1.2.dp,
                color = accentColor.copy(alpha = if (active) 1f else 0.65f),
                shape = CircleShape
            )
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = accentColor),
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = accentColor, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = accentColor, maxLines = 1)
    }
}

@Composable
private fun SoloFireButton(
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
        label = "solo_fire_scale"
    )
    val effective = if (enabled) accentColor else MutedSteel
    Box(
        modifier = Modifier
            .scale(scale)
            .size(84.dp)
            .testTag("solo_fire_button")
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
            drawCircle(effective.copy(alpha = 0.45f), style = Stroke(width = stroke))
            drawArc(
                color = effective,
                startAngle = -90f,
                sweepAngle = 360f * (1f - cooldownProgress.coerceIn(0f, 1f)),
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
private fun SoloReloadButton(
    isReloading: Boolean,
    progress: Float,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val effective = if (isReloading || enabled) IonAmber else MutedSteel
    Box(
        modifier = Modifier
            .size(58.dp)
            .testTag("solo_reload_button")
            .clip(CircleShape)
            .background(VoidObsidian.copy(alpha = 0.72f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(effective.copy(alpha = 0.35f), style = Stroke(width = 2.dp.toPx()))
            if (isReloading) {
                drawArc(
                    color = IonAmber,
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
private fun SoloPermissionPanel(
    deniedOnce: Boolean,
    onGrant: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitHome: () -> Unit
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidObsidian),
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
                Icon(Icons.Default.CameraAlt, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(34.dp))
                Text(stringResource(R.string.match_cam_perm_title), style = MaterialTheme.typography.titleLarge, color = IceWhite)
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
                        onClick = onGrant
                    )
                    if (deniedOnce) {
                        NeonActionButton(
                            text = stringResource(R.string.lobby_perm_settings),
                            icon = Icons.Default.Settings,
                            accentColor = IonAmber,
                            outlined = true,
                            onClick = { NearbyPermissions.openAppSettings(context) }
                        )
                    }
                    NeonActionButton(
                        text = stringResource(R.string.match_exit_home),
                        accentColor = PlasmaMagenta,
                        outlined = true,
                        onClick = onExitHome
                    )
                }
            }
        }
    }
}

@Composable
private fun SoloUnsupportedPanel(
    title: String,
    body: String,
    onExitHome: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidObsidian),
        contentAlignment = Alignment.Center
    ) {
        AngledHudPanel(
            borderColor = IonAmber.copy(alpha = 0.78f),
            backgroundColor = HullSlate.copy(alpha = 0.94f),
            cornerCut = 16.dp,
            modifier = Modifier.widthIn(max = 500.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.LayersClear,
                    contentDescription = null,
                    tint = IonAmber,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = IonAmber,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("solo_depth_unsupported_title")
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SilverMist,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(2.dp))
                NeonActionButton(
                    text = stringResource(R.string.match_exit_home),
                    icon = Icons.Default.Home,
                    accentColor = NeonCyan,
                    contentColor = VoidObsidian,
                    onClick = onExitHome,
                    testTag = "solo_unsupported_home_btn"
                )
            }
        }
    }
}

@Composable
private fun SoloWinOverlay(
    onPlayAgain: () -> Unit,
    onExitHome: () -> Unit
) {
    val pulse by rememberInfiniteTransition(label = "solo_win_pulse").animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "win_scale"
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidObsidian.copy(alpha = 0.82f)),
        contentAlignment = Alignment.Center
    ) {
        AngledHudPanel(
            borderColor = SignalEmerald.copy(alpha = 0.9f),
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
                    imageVector = Icons.Default.EmojiEvents,
                    contentDescription = null,
                    tint = SignalEmerald,
                    modifier = Modifier
                        .size(48.dp)
                        .scale(pulse)
                )
                Text(
                    text = stringResource(R.string.match_you_win),
                    style = MaterialTheme.typography.displayMedium,
                    color = SignalEmerald,
                    modifier = Modifier.testTag("solo_win_title")
                )
                Text(
                    text = stringResource(R.string.solo_win_sub),
                    style = MaterialTheme.typography.labelLarge,
                    color = IceWhite
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NeonActionButton(
                        text = stringResource(R.string.solo_play_again),
                        icon = Icons.Default.Replay,
                        accentColor = NeonCyan,
                        outlined = true,
                        onClick = onPlayAgain,
                        testTag = "solo_play_again_btn"
                    )
                    NeonActionButton(
                        text = stringResource(R.string.match_exit_home),
                        icon = Icons.Default.Home,
                        accentColor = SignalEmerald,
                        contentColor = VoidObsidian,
                        onClick = onExitHome,
                        testTag = "solo_win_home_btn"
                    )
                }
            }
        }
    }
}
