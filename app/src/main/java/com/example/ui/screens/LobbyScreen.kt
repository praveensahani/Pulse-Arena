package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ConnectionRequest
import com.example.model.DiscoveredPeer
import com.example.model.LobbyRole
import com.example.model.LobbyUiState
import com.example.model.SquadMember
import com.example.model.WeaponCatalog
import com.example.model.WeaponSpec
import com.example.ui.components.AngledHudPanel
import com.example.ui.components.AnimatedRadarPulse
import com.example.ui.components.NeonActionButton
import com.example.ui.components.SciFiBackdrop
import com.example.ui.components.StatusPulseBadge
import com.example.ui.theme.AlertRed
import com.example.ui.theme.HullSlate
import com.example.ui.theme.IceWhite
import com.example.ui.theme.IonAmber
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.PanelElevated
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SilverMist
import com.example.ui.theme.VoidObsidian

@Composable
fun LobbyScreen(
    username: String,
    selectedWeapon: WeaponSpec,
    hasPermissions: Boolean,
    permissionsDeniedOnce: Boolean,
    lobbyState: LobbyUiState,
    onBack: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onHostClick: () -> Unit,
    onJoinClick: () -> Unit,
    onStopClick: () -> Unit,
    onSendRequest: (String) -> Unit,
    onAcceptRequest: (String) -> Unit,
    onRejectRequest: (String) -> Unit,
    onStartMatch: () -> Unit,
    onDismissError: () -> Unit
) {
    BackHandler(onBack = onBack)

    val modeAccent by animateColorAsState(
        targetValue = when (lobbyState.role) {
            LobbyRole.HOST -> NeonCyan
            LobbyRole.CLIENT -> PlasmaMagenta
            LobbyRole.IDLE -> selectedWeapon.accentColor
        },
        animationSpec = tween(300),
        label = "lobby_accent"
    )

    val badgeLabel = when {
        lobbyState.role == LobbyRole.HOST && lobbyState.isAdvertising -> stringResource(R.string.lobby_hosting_badge)
        lobbyState.role == LobbyRole.CLIENT && lobbyState.connectedHostEndpointId != null -> stringResource(R.string.lobby_connected)
        lobbyState.role == LobbyRole.CLIENT && lobbyState.isDiscovering -> stringResource(R.string.lobby_scanning_badge)
        else -> stringResource(R.string.lobby_idle_badge)
    }

    val badgeColor = when {
        lobbyState.role == LobbyRole.HOST && lobbyState.isAdvertising -> SignalEmerald
        lobbyState.role == LobbyRole.CLIENT && lobbyState.connectedHostEndpointId != null -> SignalEmerald
        lobbyState.role == LobbyRole.CLIENT && lobbyState.isDiscovering -> PlasmaMagenta
        else -> IonAmber
    }

    val isRadarActive = lobbyState.isAdvertising || lobbyState.isDiscovering || lobbyState.hasRemotePlayers

    SciFiBackdrop(
        accentColor = modeAccent,
        secondaryAccent = NeonCyan
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // --- TOP HEADER ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("lobby_back_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CutCornerShape(8.dp))
                                .background(HullSlate.copy(alpha = 0.85f))
                                .border(1.dp, modeAccent.copy(alpha = 0.45f), CutCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.lobby_back),
                                tint = IceWhite,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Column {
                        Text(
                            text = stringResource(R.string.lobby_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = IceWhite,
                            maxLines = 1
                        )
                        Text(
                            text = stringResource(R.string.lobby_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = modeAccent.copy(alpha = 0.85f),
                            maxLines = 1
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Local pilot badge
                    Row(
                        modifier = Modifier
                            .clip(CutCornerShape(8.dp))
                            .background(HullSlate.copy(alpha = 0.85f))
                            .border(1.dp, selectedWeapon.accentColor.copy(alpha = 0.45f), CutCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CutCornerShape(2.dp))
                                .background(selectedWeapon.accentColor)
                        )
                        Text(
                            text = username,
                            style = MaterialTheme.typography.labelMedium,
                            color = IceWhite,
                            maxLines = 1
                        )
                    }

                    StatusPulseBadge(
                        label = badgeLabel,
                        color = badgeColor,
                        isPulsing = isRadarActive
                    )

                    if (lobbyState.role != LobbyRole.IDLE) {
                        IconButton(
                            onClick = onStopClick,
                            modifier = Modifier.testTag("lobby_stop_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CutCornerShape(8.dp))
                                    .background(AlertRed.copy(alpha = 0.14f))
                                    .border(1.dp, AlertRed.copy(alpha = 0.65f), CutCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Stop,
                                    contentDescription = stringResource(R.string.lobby_stop),
                                    tint = AlertRed,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // --- MAIN BODY: Permission Gate OR Dual-Pane Tactical Lobby ---
            if (!hasPermissions) {
                PermissionGatePanel(
                    deniedOnce = permissionsDeniedOnce,
                    accentColor = modeAccent,
                    onGrantClick = onRequestPermissions,
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            } else {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // LEFT PANE: HOST / JOIN controls + Live Animated Radar
                    AngledHudPanel(
                        borderColor = modeAccent.copy(alpha = 0.5f),
                        modifier = Modifier
                            .weight(0.42f)
                            .fillMaxHeight()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                NeonActionButton(
                                    text = stringResource(R.string.lobby_host),
                                    icon = Icons.Default.CellTower,
                                    accentColor = NeonCyan,
                                    contentColor = VoidObsidian,
                                    outlined = lobbyState.role != LobbyRole.HOST,
                                    onClick = onHostClick,
                                    testTag = "lobby_host_button",
                                    modifier = Modifier.weight(1f)
                                )
                                NeonActionButton(
                                    text = stringResource(R.string.lobby_join),
                                    icon = Icons.Default.Radar,
                                    accentColor = PlasmaMagenta,
                                    contentColor = IceWhite,
                                    outlined = lobbyState.role != LobbyRole.CLIENT,
                                    onClick = onJoinClick,
                                    testTag = "lobby_join_button",
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val blipCount = if (lobbyState.role == LobbyRole.HOST) {
                                    lobbyState.incomingRequests.size +
                                        lobbyState.connectedSquad.count { !it.isLocal }
                                } else {
                                    lobbyState.discoveredPeers.size
                                }
                                AnimatedRadarPulse(
                                    accentColor = modeAccent,
                                    isActive = isRadarActive,
                                    peerCount = blipCount,
                                    modifier = Modifier.size(136.dp)
                                )
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = lobbyState.statusText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = IceWhite,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "WEAPON: ${selectedWeapon.name}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = selectedWeapon.accentColor.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // RIGHT PANE: Requests + Connected Squad + Nearby Pilots
                    AngledHudPanel(
                        borderColor = modeAccent.copy(alpha = 0.38f),
                        modifier = Modifier
                            .weight(0.58f)
                            .fillMaxHeight()
                    ) {
                        LobbyDirectoryPane(
                            lobbyState = lobbyState,
                            accentColor = modeAccent,
                            onSendRequest = onSendRequest,
                            onAcceptRequest = onAcceptRequest,
                            onRejectRequest = onRejectRequest
                        )
                    }
                }
            }

            // --- BOTTOM COMMAND BAR ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (lobbyState.errorText != null) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CutCornerShape(6.dp))
                            .background(AlertRed.copy(alpha = 0.14f))
                            .border(1.dp, AlertRed.copy(alpha = 0.55f), CutCornerShape(6.dp))
                            .padding(start = 10.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = lobbyState.errorText,
                            style = MaterialTheme.typography.labelSmall,
                            color = AlertRed,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (lobbyState.isRadioIssue) {
                            NeonActionButton(
                                text = stringResource(R.string.lobby_open_bt),
                                accentColor = IonAmber,
                                outlined = true,
                                onClick = onOpenBluetoothSettings,
                                testTag = "open_bluetooth_settings_btn"
                            )
                            NeonActionButton(
                                text = stringResource(R.string.lobby_open_wifi),
                                accentColor = NeonCyan,
                                outlined = true,
                                onClick = onOpenWifiSettings,
                                testTag = "open_wifi_settings_btn"
                            )
                        }
                        IconButton(onClick = onDismissError) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss error",
                                tint = AlertRed,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                } else {
                    Text(
                        text = when {
                            lobbyState.role == LobbyRole.HOST && !lobbyState.hasRemotePlayers ->
                                stringResource(R.string.lobby_need_player)
                            lobbyState.role == LobbyRole.HOST ->
                                "SQUAD READY: ${lobbyState.connectedSquad.size} PILOTS"
                            lobbyState.role == LobbyRole.CLIENT && lobbyState.connectedHostEndpointId != null ->
                                stringResource(R.string.lobby_waiting_host)
                            else -> "P2P_STAR // LOCAL WIRELESS"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (lobbyState.hasRemotePlayers) SignalEmerald else MutedSteel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                when {
                    lobbyState.role == LobbyRole.HOST -> {
                        NeonActionButton(
                            text = stringResource(R.string.lobby_start_match),
                            icon = Icons.Default.RocketLaunch,
                            accentColor = SignalEmerald,
                            contentColor = VoidObsidian,
                            enabled = lobbyState.hasRemotePlayers,
                            onClick = onStartMatch,
                            testTag = "start_match_button",
                            modifier = Modifier.widthIn(min = 196.dp)
                        )
                    }

                    lobbyState.role == LobbyRole.CLIENT && lobbyState.connectedHostEndpointId != null -> {
                        WaitingForHostPill()
                    }

                    else -> {
                        Spacer(modifier = Modifier.width(1.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionGatePanel(
    deniedOnce: Boolean,
    accentColor: Color,
    onGrantClick: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        AngledHudPanel(
            borderColor = IonAmber.copy(alpha = 0.65f),
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = IonAmber,
                    modifier = Modifier.size(36.dp)
                )
                Text(
                    text = stringResource(R.string.lobby_perm_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = IceWhite,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (deniedOnce) {
                        stringResource(R.string.lobby_perm_denied_hint)
                    } else {
                        stringResource(R.string.lobby_perm_desc)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = SilverMist,
                    textAlign = TextAlign.Center
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NeonActionButton(
                        text = stringResource(R.string.lobby_perm_grant),
                        accentColor = accentColor,
                        contentColor = VoidObsidian,
                        onClick = onGrantClick,
                        testTag = "grant_permissions_button"
                    )
                    if (deniedOnce) {
                        NeonActionButton(
                            text = stringResource(R.string.lobby_perm_settings),
                            icon = Icons.Default.Settings,
                            accentColor = IonAmber,
                            outlined = true,
                            onClick = onOpenSettings,
                            testTag = "open_settings_button"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LobbyDirectoryPane(
    lobbyState: LobbyUiState,
    accentColor: Color,
    onSendRequest: (String) -> Unit,
    onAcceptRequest: (String) -> Unit,
    onRejectRequest: (String) -> Unit
) {
    val showEmptyState = lobbyState.incomingRequests.isEmpty() &&
        lobbyState.discoveredPeers.isEmpty() &&
        lobbyState.connectedSquad.size <= 1

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("lobby_directory_list"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Incoming connection requests (Host gate)
        if (lobbyState.incomingRequests.isNotEmpty()) {
            item(key = "hdr_requests") {
                SectionHeader(
                    title = stringResource(R.string.lobby_requests_header),
                    count = lobbyState.incomingRequests.size,
                    color = PlasmaMagenta
                )
            }
            items(
                items = lobbyState.incomingRequests,
                key = { "req_${it.endpointId}" }
            ) { request ->
                IncomingRequestCard(
                    request = request,
                    onAccept = { onAcceptRequest(request.endpointId) },
                    onReject = { onRejectRequest(request.endpointId) },
                    modifier = Modifier.animateItem()
                )
            }
        }

        // Connected Squad Roster
        if (lobbyState.connectedSquad.isNotEmpty() && lobbyState.role != LobbyRole.IDLE) {
            item(key = "hdr_squad") {
                SectionHeader(
                    title = stringResource(R.string.lobby_squad_header),
                    count = lobbyState.connectedSquad.size,
                    color = SignalEmerald
                )
            }
            items(
                items = lobbyState.connectedSquad,
                key = { "squad_${it.id}_${it.username}" }
            ) { member ->
                SquadMemberCard(
                    member = member,
                    modifier = Modifier.animateItem()
                )
            }
        }

        // Discovered nearby hosts (Client mode)
        if (lobbyState.role == LobbyRole.CLIENT && lobbyState.discoveredPeers.isNotEmpty()) {
            item(key = "hdr_nearby") {
                SectionHeader(
                    title = stringResource(R.string.lobby_nearby_header),
                    count = lobbyState.discoveredPeers.size,
                    color = NeonCyan
                )
            }
            items(
                items = lobbyState.discoveredPeers,
                key = { "peer_${it.endpointId}" }
            ) { peer ->
                DiscoveredPeerCard(
                    peer = peer,
                    onSendRequest = { onSendRequest(peer.endpointId) },
                    modifier = Modifier.animateItem()
                )
            }
        }

        // Friendly empty state when waiting
        if (showEmptyState) {
            item(key = "empty_state") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp, horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.WifiTethering,
                        contentDescription = null,
                        tint = accentColor.copy(alpha = 0.65f),
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = when (lobbyState.role) {
                            LobbyRole.HOST -> stringResource(R.string.lobby_empty_host)
                            LobbyRole.CLIENT -> stringResource(R.string.lobby_empty_join)
                            LobbyRole.IDLE -> stringResource(R.string.lobby_empty_idle)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverMist,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    color: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
        Text(
            text = "[$count]",
            style = MaterialTheme.typography.labelSmall,
            color = color.copy(alpha = 0.75f)
        )
    }
}

@Composable
private fun IncomingRequestCard(
    request: ConnectionRequest,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    modifier: Modifier = Modifier
) {
    val weapon = WeaponCatalog.findById(request.weaponId)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp, topEnd = 3.dp, bottomStart = 3.dp))
            .background(PlasmaMagenta.copy(alpha = 0.14f))
            .border(
                width = 1.2.dp,
                color = PlasmaMagenta.copy(alpha = 0.75f),
                shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp, topEnd = 3.dp, bottomStart = 3.dp)
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            WeaponMiniThumb(weapon = weapon)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = request.username,
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${weapon.name} • CODE ${request.authDigits}",
                    style = MaterialTheme.typography.labelSmall,
                    color = PlasmaMagenta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(
                onClick = onReject,
                modifier = Modifier.testTag("reject_request_btn")
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CutCornerShape(6.dp))
                        .background(AlertRed.copy(alpha = 0.16f))
                        .border(1.dp, AlertRed.copy(alpha = 0.7f), CutCornerShape(6.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.lobby_reject),
                        tint = AlertRed,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            NeonActionButton(
                text = stringResource(R.string.lobby_accept),
                icon = Icons.Default.Check,
                accentColor = SignalEmerald,
                contentColor = VoidObsidian,
                onClick = onAccept,
                testTag = "accept_request_btn"
            )
        }
    }
}

@Composable
private fun DiscoveredPeerCard(
    peer: DiscoveredPeer,
    onSendRequest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val weapon = WeaponCatalog.findById(peer.weaponId)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp, topEnd = 3.dp, bottomStart = 3.dp))
            .background(PanelElevated.copy(alpha = 0.65f))
            .border(
                width = 1.dp,
                color = if (peer.isConnected) SignalEmerald.copy(alpha = 0.65f) else NeonCyan.copy(alpha = 0.35f),
                shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp, topEnd = 3.dp, bottomStart = 3.dp)
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            WeaponMiniThumb(weapon = weapon)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = peer.username,
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = weapon.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = weapon.accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        when {
            peer.isConnected -> {
                StatusPulseBadge(
                    label = stringResource(R.string.lobby_connected),
                    color = SignalEmerald,
                    isPulsing = false
                )
            }
            peer.isRequestSent -> {
                StatusPulseBadge(
                    label = stringResource(R.string.lobby_request_sent),
                    color = IonAmber,
                    isPulsing = true
                )
            }
            else -> {
                NeonActionButton(
                    text = stringResource(R.string.lobby_send_request),
                    icon = Icons.Default.Send,
                    accentColor = NeonCyan,
                    contentColor = VoidObsidian,
                    onClick = onSendRequest,
                    testTag = "send_request_btn"
                )
            }
        }
    }
}

@Composable
private fun SquadMemberCard(
    member: SquadMember,
    modifier: Modifier = Modifier
) {
    val weapon = WeaponCatalog.findById(member.weaponId)
    val band = member.bandColor
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp, topEnd = 3.dp, bottomStart = 3.dp))
            .background(HullSlate.copy(alpha = 0.9f))
            .border(
                width = 1.2.dp,
                color = band.color.copy(alpha = 0.65f),
                shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp, topEnd = 3.dp, bottomStart = 3.dp)
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            WeaponMiniThumb(weapon = weapon)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = member.username,
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = weapon.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = weapon.accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusPulseBadge(
                label = stringResource(R.string.match_wear_band, band.label),
                color = band.color,
                isPulsing = false
            )
            if (member.isHost) {
                StatusPulseBadge(
                    label = stringResource(R.string.lobby_host_tag),
                    color = IonAmber,
                    isPulsing = false
                )
            }
            if (member.isLocal) {
                StatusPulseBadge(
                    label = stringResource(R.string.lobby_you_tag),
                    color = NeonCyan,
                    isPulsing = false
                )
            } else if (!member.isHost) {
                Icon(
                    imageVector = Icons.Default.Link,
                    contentDescription = stringResource(R.string.lobby_connected),
                    tint = SignalEmerald,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun WeaponMiniThumb(weapon: WeaponSpec) {
    Box(
        modifier = Modifier
            .size(width = 58.dp, height = 34.dp)
            .clip(CutCornerShape(6.dp))
            .background(VoidObsidian)
            .border(1.dp, weapon.accentColor.copy(alpha = 0.45f), CutCornerShape(6.dp))
            .padding(2.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = weapon.imageRes),
            contentDescription = weapon.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun WaitingForHostPill() {
    val infiniteTransition = rememberInfiniteTransition(label = "waiting_host")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "wait_alpha"
    )
    Row(
        modifier = Modifier
            .alpha(alpha)
            .clip(CutCornerShape(10.dp))
            .background(PlasmaMagenta.copy(alpha = 0.14f))
            .border(1.dp, PlasmaMagenta.copy(alpha = 0.65f), CutCornerShape(10.dp))
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.lobby_waiting_host),
            style = MaterialTheme.typography.labelLarge,
            color = PlasmaMagenta,
            maxLines = 1
        )
    }
}
