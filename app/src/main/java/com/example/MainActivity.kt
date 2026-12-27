package com.example

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.ui.components.SelfScan
import com.example.ui.components.LoadingScreen
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.AppDestination
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MatchScreen
import com.example.ui.screens.SoloScreen
import com.example.ui.theme.PulseArenaTheme
import com.example.ui.viewmodel.GameViewModel

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        com.example.audio.ThemeMusic.start(this)
    }

    override fun onStop() {
        com.example.audio.ThemeMusic.pause()
        com.example.ui.components.GameSettings.save()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.audio.GunSounds.init(this)
        com.example.ui.components.GameSettings.load(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            PulseArenaTheme {
                val viewModel: GameViewModel = viewModel()
                val appState by viewModel.appState.collectAsStateWithLifecycle()
                val lobbyState by viewModel.lobbyState.collectAsStateWithLifecycle()
                val matchState by viewModel.matchState.collectAsStateWithLifecycle()
                val weaponHud by viewModel.weaponHud.collectAsStateWithLifecycle()
                val detectedTarget by viewModel.detectedTarget.collectAsStateWithLifecycle()
                val context = LocalContext.current
                val lifecycleOwner = LocalLifecycleOwner.current

                // Refresh permission status whenever user returns from system settings
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshPermissionState()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                var loading by rememberSaveable { mutableStateOf(true) }
                AnimatedContent(
                    targetState = appState.destination,
                    transitionSpec = {
                        (fadeIn(tween(260)) + slideInHorizontally(tween(280)) { it / 10 })
                            .togetherWith(
                                fadeOut(tween(200)) + slideOutHorizontally(tween(260)) { -it / 10 }
                            )
                    },
                    label = "screen_transition"
                ) { destination ->
                    when (destination) {
                        AppDestination.Home -> {
                            com.example.ui.screens.ArenaHomeScreen(
                                username = appState.username,
                                selectedWeaponIndex = appState.selectedWeaponIndex,
                                usernameError = appState.usernameError,
                                onUsernameChange = viewModel::onUsernameChanged,
                                onRandomizeUsername = viewModel::randomizeUsername,
                                onWeaponSelected = viewModel::onWeaponSelected,
                                onPlayClick = viewModel::onPlayClicked,
                                onSoloClick = viewModel::onSoloClicked
                            )
                        }

                        AppDestination.Lobby -> {
                            var scanning by remember { mutableStateOf(false) }
                            com.example.ui.components.ResendScan(lobbyState, viewModel::shareLook)
                            val boostPeers by viewModel.boostPeers.collectAsStateWithLifecycle()
                            com.example.ui.screens.RoomScreen(
                                boostPeers = boostPeers,
                                onBoost = viewModel::startBoost,
                                lobby = lobbyState,
                                onCreate = { viewModel.startOnline(true, it) },
                                onJoin = { viewModel.startOnline(false, it) },
                                onLeave = viewModel::stopLobbySession,
                                onStart = viewModel::startMatch,
                                onScan = { scanning = true },
                                onGun = { step ->
                                    viewModel.onWeaponSelected(
                                        (appState.selectedWeaponIndex + step).mod(com.example.model.WeaponCatalog.weapons.size)
                                    )
                                },
                                onBack = viewModel::navigateBackToHome,
                                onDismissError = viewModel::clearLobbyError
                            )
                            androidx.activity.compose.BackHandler(enabled = scanning) { scanning = false }
                            if (scanning) {
                                SelfScan(
                                    onScanned = { com.example.ui.components.GameExtras.myScan = it; viewModel.shareLook(it) },
                                    onClose = { scanning = false }
                                )
                            }
                        }

                        AppDestination.Match -> {
                            androidx.compose.foundation.layout.Box {
                            MatchScreen(
                                weapon = appState.selectedWeapon,
                                squad = lobbyState.connectedSquad,
                                matchState = matchState,
                                weaponHud = weaponHud,
                                detectedTarget = detectedTarget,
                                onTargetDetected = viewModel::onTargetUpdated,
                                onFire = viewModel::fireWeapon,
                                onDeployShield = viewModel::deployShield,
                                onClaimHealthBox = viewModel::claimHealthBox,
                                onToggleScope = viewModel::toggleScope,
                                onReload = viewModel::reloadWeapon,
                                onReturnToLobby = viewModel::returnToLobbyFromMatch,
                                onExitHome = viewModel::quitMatchToHome
                            )
                            }
                        }

                        AppDestination.Solo -> {
                            SoloScreen(
                                weapon = appState.selectedWeapon,
                                onExitHome = viewModel::navigateBackToHome
                            )
                        }
                    }
                }
                // First launch only; the loading screen is drawn above it.
                var accepted by rememberSaveable { mutableStateOf(com.example.ui.components.Consent.isAccepted(context)) }
                var needAccess by rememberSaveable { mutableStateOf(!com.example.ui.components.hasGameAccess(context)) }
                if (!accepted) com.example.ui.components.ConsentScreen { accepted = true }
                else if (needAccess) com.example.ui.components.GameAccessScreen {
                    needAccess = false
                    viewModel.refreshPermissionState()
                }
                if (loading) LoadingScreen {
                    loading = false
                    com.example.audio.ThemeMusic.ready = true
                    com.example.audio.ThemeMusic.start(this@MainActivity)
                }
                LaunchedEffect(appState.destination) {
                    com.example.audio.ThemeMusic.setInMatch(appState.destination == AppDestination.Match)
                }
            }
        }
    }
}
