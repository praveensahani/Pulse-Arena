package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import com.example.nearby.NearbyPermissions
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LobbyScreen
import com.example.ui.screens.MatchScreen
import com.example.ui.screens.SoloScreen
import com.example.ui.theme.PulseArenaTheme
import com.example.ui.viewmodel.GameViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    viewModel.onPermissionsResult(results)
                }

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
                            HomeScreen(
                                username = appState.username,
                                selectedWeaponIndex = appState.selectedWeaponIndex,
                                usernameError = appState.usernameError,
                                onUsernameChange = viewModel::onUsernameChanged,
                                onRandomizeUsername = viewModel::randomizeUsername,
                                onWeaponSelected = viewModel::onWeaponSelected,
                                onPlayClick = {
                                    viewModel.onPlayClicked()
                                    if (!NearbyPermissions.hasAllPermissions(context)) {
                                        permissionLauncher.launch(NearbyPermissions.requiredPermissions())
                                    }
                                },
                                onSoloClick = viewModel::onSoloClicked
                            )
                        }

                        AppDestination.Lobby -> {
                            LobbyScreen(
                                username = appState.username,
                                selectedWeapon = appState.selectedWeapon,
                                hasPermissions = appState.hasPermissions,
                                permissionsDeniedOnce = appState.permissionsDeniedOnce,
                                lobbyState = lobbyState,
                                onBack = viewModel::navigateBackToHome,
                                onRequestPermissions = {
                                    permissionLauncher.launch(NearbyPermissions.requiredPermissions())
                                },
                                onOpenSettings = {
                                    NearbyPermissions.openAppSettings(context)
                                },
                                onOpenBluetoothSettings = {
                                    NearbyPermissions.openBluetoothSettings(context)
                                },
                                onOpenWifiSettings = {
                                    NearbyPermissions.openWifiSettings(context)
                                },
                                onHostClick = viewModel::hostLobby,
                                onJoinClick = viewModel::joinLobby,
                                onStopClick = viewModel::stopLobbySession,
                                onSendRequest = viewModel::sendJoinRequest,
                                onAcceptRequest = viewModel::acceptRequest,
                                onRejectRequest = viewModel::rejectRequest,
                                onStartMatch = viewModel::startMatch,
                                onDismissError = viewModel::clearLobbyError
                            )
                        }

                        AppDestination.Match -> {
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
                                onExitHome = viewModel::navigateBackToHome
                            )
                        }

                        AppDestination.Solo -> {
                            SoloScreen(
                                weapon = appState.selectedWeapon,
                                onExitHome = viewModel::navigateBackToHome
                            )
                        }
                    }
                }
            }
        }
    }
}
