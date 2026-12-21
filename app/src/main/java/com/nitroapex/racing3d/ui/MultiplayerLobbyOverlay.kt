package com.nitroapex.racing3d.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nitroapex.racing3d.core.ConnectionMode
import com.nitroapex.racing3d.core.DiscoveredLanRoom
import com.nitroapex.racing3d.core.LobbyPlayer
import com.nitroapex.racing3d.core.LobbyState
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.SupercarCatalog
import com.nitroapex.racing3d.core.SupercarSpec
import com.nitroapex.racing3d.core.TrackCatalog
import com.nitroapex.racing3d.core.TrackId

@Composable
fun MultiplayerLobbyOverlay(
    lobbyState: LobbyState,
    selectedCarSpec: SupercarSpec,
    serverUrl: String,
    isOnlineHealthy: Boolean,
    onBack: () -> Unit,
    onToggleConnectionMode: () -> Unit,
    onUpdateServerUrl: (String) -> Unit,
    onQuickMatch: () -> Unit,
    onCreateRoom: () -> Unit,
    onJoinOnlineRoom: (String) -> Unit,
    onHostLanRoom: () -> Unit,
    onRefreshLanDiscovery: () -> Unit,
    onJoinLanRoom: (DiscoveredLanRoom) -> Unit,
    onSelectTrack: (TrackId) -> Unit,
    onSelectRaceMode: (RaceMode) -> Unit,
    onToggleFillAi: () -> Unit,
    onToggleReady: () -> Unit,
    onStartRace: () -> Unit,
    onLeaveRoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    var codeInput by remember { mutableStateOf("") }
    var showServerUrlDialog by remember { mutableStateOf(false) }

    val isOnline = lobbyState.connectionMode == ConnectionMode.ONLINE
    val modeAccent = if (isOnline) NitroColors.NeonCyan else NitroColors.NitroAmber

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(modeAccent.copy(alpha = 0.14f), NitroColors.DeepVoid.copy(alpha = 0.96f))
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NitroIconButton(
                        onClick = { if (lobbyState.inRoom) onLeaveRoom() else onBack() },
                        contentDescription = if (lobbyState.inRoom) "Leave room" else "Back",
                        glowColor = modeAccent,
                        modifier = Modifier.size(40.dp)
                    ) {
                        ChevronLeftIcon(modifier = Modifier.size(20.dp))
                    }

                    // Online / Offline Switch Pill
                    val statusLed = when {
                        !isOnline -> NitroColors.NitroAmber
                        lobbyState.isConnected || isOnlineHealthy -> NitroColors.Emerald
                        else -> NitroColors.RaceRed
                    }
                    NitroIconButton(
                        onClick = onToggleConnectionMode,
                        contentDescription = if (isOnline) "Online mode" else "Offline Wi-Fi mode",
                        enabled = !lobbyState.inRoom,
                        glowColor = modeAccent,
                        highlighted = true,
                        modifier = Modifier.height(40.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            if (isOnline) {
                                OnlineGlobeIcon(modifier = Modifier.size(20.dp), tint = NitroColors.NeonCyan)
                            } else {
                                OfflinePlaneIcon(modifier = Modifier.size(20.dp), tint = NitroColors.NitroAmber)
                            }
                            StatusLedDot(color = statusLed, pulse = isOnline && (lobbyState.isConnected || isOnlineHealthy))
                            if (lobbyState.pingMs >= 0) {
                                Text(
                                    text = "${lobbyState.pingMs}ms",
                                    style = NitroTypography.MicroBadge.copy(
                                        color = if (lobbyState.pingMs < 80) NitroColors.Emerald else NitroColors.NitroAmber
                                    )
                                )
                            }
                        }
                    }

                    if (isOnline && !lobbyState.inRoom) {
                        NitroIconButton(
                            onClick = { showServerUrlDialog = true },
                            contentDescription = "Edit server address",
                            glowColor = NitroColors.NeonCyan,
                            modifier = Modifier.size(40.dp)
                        ) {
                            EditIpIcon(modifier = Modifier.size(20.dp))
                        }
                    }

                    if (lobbyState.statusSymbolCode.isNotEmpty() && lobbyState.statusSymbolCode != "IDLE") {
                        val isErr = lobbyState.statusSymbolCode == "LAN_ERR" || lobbyState.statusSymbolCode == "OFFLINE"
                        val isBusy = lobbyState.statusSymbolCode == "CONNECTING" ||
                            lobbyState.statusSymbolCode == "LAN_SCAN" ||
                            lobbyState.statusSymbolCode == "LAN_JOIN"
                        val badgeAccent = when {
                            isErr -> NitroColors.RaceRed
                            lobbyState.statusSymbolCode == "RACING" -> NitroColors.Emerald
                            isBusy -> NitroColors.NitroAmber
                            else -> modeAccent
                        }
                        Row(
                            modifier = Modifier
                                .nitroGlassPanel(
                                    shape = NitroCutShapeSmall,
                                    glowColor = badgeAccent,
                                    fillAlpha = 0.78f
                                )
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            when {
                                isErr -> WarningArrowIcon(modifier = Modifier.size(16.dp), tint = badgeAccent)
                                lobbyState.statusSymbolCode == "RACING" -> FlagCheckeredIcon(modifier = Modifier.size(16.dp), tint = badgeAccent)
                                isBusy -> WifiSignalIcon(bars = 2, modifier = Modifier.size(16.dp), tint = badgeAccent)
                                else -> CheckIcon(modifier = Modifier.size(16.dp), tint = badgeAccent)
                            }
                            StatusLedDot(color = badgeAccent, pulse = isBusy, size = 6.dp)
                        }
                    }
                }

                // Current Car Pill + Room Code Pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (lobbyState.inRoom && lobbyState.roomCode.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .nitroGlassPanel(
                                    shape = NitroCutShapeSmall,
                                    glowColor = NitroColors.NitroAmber,
                                    highlightAccent = true
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            KeyIcon(modifier = Modifier.size(15.dp), tint = NitroColors.NitroAmber)
                            Text(
                                text = "#${lobbyState.roomCode}",
                                style = NitroTypography.NumericMedium.copy(color = NitroColors.NitroAmber)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .nitroGlassPanel(
                                shape = NitroCutShapeSmall,
                                glowColor = Color(selectedCarSpec.carClass.accentArgb),
                                fillAlpha = 0.85f
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CarClassHexagon(carClass = selectedCarSpec.carClass, size = 24.dp)
                        Text(
                            text = selectedCarSpec.shortCode,
                            style = NitroTypography.CompactCode
                        )
                    }
                }
            }

            // Main Body: Pre-Room vs Active Room
            if (!lobbyState.inRoom) {
                if (isOnline) {
                    OnlinePreRoomPanel(
                        isSearching = lobbyState.isSearching,
                        codeInput = codeInput,
                        onAppendDigit = { digit ->
                            if (codeInput.length < 4) codeInput += digit
                        },
                        onBackspace = {
                            if (codeInput.isNotEmpty()) codeInput = codeInput.dropLast(1)
                        },
                        onQuickMatch = onQuickMatch,
                        onCreateRoom = onCreateRoom,
                        onJoinCode = {
                            if (codeInput.length == 4) {
                                onJoinOnlineRoom(codeInput)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else {
                    OfflineLanPreRoomPanel(
                        discoveredRooms = lobbyState.discoveredLanRooms,
                        isSearching = lobbyState.isSearching,
                        onHostLanRoom = onHostLanRoom,
                        onRefresh = onRefreshLanDiscovery,
                        onJoinLanRoom = onJoinLanRoom,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            } else {
                ActiveRoomPanel(
                    lobbyState = lobbyState,
                    onSelectTrack = onSelectTrack,
                    onSelectRaceMode = onSelectRaceMode,
                    onToggleFillAi = onToggleFillAi,
                    onToggleReady = onToggleReady,
                    onStartRace = onStartRace,
                    onLeaveRoom = onLeaveRoom,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }

        // Minimal Server URL Input Dialog
        if (showServerUrlDialog) {
            ServerUrlDialog(
                initialUrl = serverUrl,
                onDismiss = { showServerUrlDialog = false },
                onConfirm = { updated ->
                    onUpdateServerUrl(updated)
                    showServerUrlDialog = false
                }
            )
        }
    }
}

@Composable
private fun OnlinePreRoomPanel(
    isSearching: Boolean,
    codeInput: String,
    onAppendDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onQuickMatch: () -> Unit,
    onCreateRoom: () -> Unit,
    onJoinCode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val searchPulse = rememberPulseAlpha(0.45f, 1f, 650)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Left: Quick Match + Create Room
        Column(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight()
                .nitroGlassPanel(
                    shape = NitroCutShapeLarge,
                    glowColor = NitroColors.NeonCyan,
                    fillAlpha = 0.84f
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NitroIconButton(
                onClick = onQuickMatch,
                contentDescription = "Quick match",
                glowColor = NitroColors.NeonCyan.copy(alpha = if (isSearching) searchPulse else 1f),
                highlighted = true,
                shape = NitroCutShapeMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SpeedBoltIcon(modifier = Modifier.size(30.dp), tint = NitroColors.NeonCyan)
                    OnlineGlobeIcon(modifier = Modifier.size(30.dp), tint = NitroColors.PureWhite)
                    if (isSearching) {
                        StatusLedDot(NitroColors.Emerald, pulse = true, size = 10.dp)
                    }
                }
            }

            NitroIconButton(
                onClick = onCreateRoom,
                contentDescription = "Create room",
                glowColor = NitroColors.NitroAmber,
                highlighted = true,
                shape = NitroCutShapeMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PlusIcon(modifier = Modifier.size(26.dp), tint = NitroColors.NitroAmber)
                    KeyIcon(modifier = Modifier.size(30.dp), tint = NitroColors.NitroAmber)
                }
            }
        }

        // Right: 4-digit Numeric Keypad for Join Room Code
        Column(
            modifier = Modifier
                .weight(1.05f)
                .fillMaxHeight()
                .nitroGlassPanel(
                    shape = NitroCutShapeLarge,
                    glowColor = NitroColors.ElectricBlue,
                    fillAlpha = 0.84f
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 4-Digit Display Slots
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                KeyIcon(modifier = Modifier.size(18.dp), tint = NitroColors.NeonCyan)
                for (i in 0 until 4) {
                    val ch = codeInput.getOrNull(i)?.toString() ?: "•"
                    val filled = i < codeInput.length
                    Box(
                        modifier = Modifier
                            .size(width = 38.dp, height = 34.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (filled) NitroColors.NeonCyan.copy(alpha = 0.16f) else Color(0x30FFFFFF))
                            .border(
                                width = 1.2.dp,
                                color = if (filled) NitroColors.NeonCyan else NitroColors.GlassStrokeMuted,
                                shape = RoundedCornerShape(6.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = ch,
                            style = NitroTypography.NumericLarge.copy(
                                fontSize = 18.sp,
                                color = if (filled) NitroColors.NeonCyan else NitroColors.MutedSilver
                            )
                        )
                    }
                }
            }

            // Keypad Grid: 1-9, Backspace, 0, Join
            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9")
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                rows.forEach { rowDigits ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowDigits.forEach { digit ->
                            KeypadDigitButton(
                                label = digit,
                                onClick = { onAppendDigit(digit) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }

                // Bottom row: Backspace, 0, Join
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NitroIconButton(
                        onClick = onBackspace,
                        contentDescription = "Backspace",
                        glowColor = NitroColors.RaceRed,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        ChevronLeftIcon(modifier = Modifier.size(18.dp), tint = NitroColors.RaceRed)
                    }

                    KeypadDigitButton(
                        label = "0",
                        onClick = { onAppendDigit("0") },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )

                    NitroIconButton(
                        onClick = onJoinCode,
                        contentDescription = "Join room",
                        enabled = codeInput.length == 4,
                        glowColor = NitroColors.Emerald,
                        highlighted = codeInput.length == 4,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        PlayIcon(
                            modifier = Modifier.size(18.dp),
                            tint = if (codeInput.length == 4) NitroColors.Emerald else NitroColors.MutedSilver
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeypadDigitButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    NitroIconButton(
        onClick = onClick,
        glowColor = NitroColors.GlassStroke,
        modifier = modifier
    ) {
        Text(
            text = label,
            style = NitroTypography.NumericMedium.copy(fontSize = 16.sp)
        )
    }
}

@Composable
private fun OfflineLanPreRoomPanel(
    discoveredRooms: List<DiscoveredLanRoom>,
    isSearching: Boolean,
    onHostLanRoom: () -> Unit,
    onRefresh: () -> Unit,
    onJoinLanRoom: (DiscoveredLanRoom) -> Unit,
    modifier: Modifier = Modifier
) {
    val radarPulse = rememberPulseAlpha(0.35f, 1f, 700)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Left: Host Wi-Fi Room + Scan Refresh
        Column(
            modifier = Modifier
                .weight(0.78f)
                .fillMaxHeight()
                .nitroGlassPanel(
                    shape = NitroCutShapeLarge,
                    glowColor = NitroColors.NitroAmber,
                    fillAlpha = 0.84f
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NitroIconButton(
                onClick = onHostLanRoom,
                contentDescription = "Host Wi-Fi room",
                glowColor = NitroColors.NitroAmber,
                highlighted = true,
                shape = NitroCutShapeMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    WifiSignalIcon(bars = 3, modifier = Modifier.size(28.dp), tint = NitroColors.NitroAmber)
                    PlusIcon(modifier = Modifier.size(22.dp), tint = NitroColors.PureWhite)
                }
            }

            NitroIconButton(
                onClick = onRefresh,
                contentDescription = "Scan Wi-Fi rooms",
                glowColor = NitroColors.NeonCyan,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RestartIcon(modifier = Modifier.size(20.dp), tint = NitroColors.NeonCyan)
                    WifiSignalIcon(
                        bars = 2,
                        modifier = Modifier.size(20.dp),
                        tint = NitroColors.NeonCyan.copy(alpha = if (isSearching) radarPulse else 1f)
                    )
                }
            }
        }

        // Right: Discovered LAN Rooms List
        Box(
            modifier = Modifier
                .weight(1.22f)
                .fillMaxHeight()
                .nitroGlassPanel(
                    shape = NitroCutShapeLarge,
                    glowColor = NitroColors.NeonCyan,
                    fillAlpha = 0.84f
                )
                .padding(12.dp)
        ) {
            if (discoveredRooms.isEmpty()) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WifiSignalIcon(
                        bars = 3,
                        modifier = Modifier.size(44.dp),
                        tint = NitroColors.NitroAmber.copy(alpha = radarPulse)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusLedDot(NitroColors.NitroAmber, pulse = true)
                        StatusLedDot(NitroColors.NeonCyan, pulse = true)
                        StatusLedDot(NitroColors.NitroAmber, pulse = true)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(discoveredRooms) { room ->
                        val track = TrackCatalog.get(room.trackId)
                        val accent = Color(track.biome.accentNeonArgb)
                        NitroIconButton(
                            onClick = { onJoinLanRoom(room) },
                            glowColor = accent,
                            highlighted = true,
                            shape = NitroCutShapeSmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    WifiSignalIcon(bars = 3, modifier = Modifier.size(20.dp), tint = NitroColors.Emerald)
                                    Text(
                                        text = "#${room.roomId}",
                                        style = NitroTypography.NumericMedium.copy(color = NitroColors.NitroAmber)
                                    )
                                    TrackBiomeEmblem(
                                        sceneryTheme = track.biome.sceneryTheme,
                                        accentColor = accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = track.code,
                                        style = NitroTypography.CompactCode.copy(color = accent)
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    when (room.raceMode) {
                                        RaceMode.CLASSIC -> FlagCheckeredIcon(Modifier.size(16.dp), NitroColors.NeonCyan)
                                        RaceMode.TIME_ATTACK -> StopwatchIcon(Modifier.size(16.dp), NitroColors.NitroAmber)
                                        RaceMode.ELIMINATION -> EliminationIcon(Modifier.size(16.dp), NitroColors.RaceRed)
                                    }
                                    Text(
                                        text = "${room.playerCount}/${room.maxPlayers}",
                                        style = NitroTypography.NumericMedium.copy(color = NitroColors.PureWhite)
                                    )
                                    PlayIcon(modifier = Modifier.size(16.dp), tint = NitroColors.Emerald)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveRoomPanel(
    lobbyState: LobbyState,
    onSelectTrack: (TrackId) -> Unit,
    onSelectRaceMode: (RaceMode) -> Unit,
    onToggleFillAi: () -> Unit,
    onToggleReady: () -> Unit,
    onStartRace: () -> Unit,
    onLeaveRoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val localPlayer = lobbyState.players.firstOrNull { it.isLocal }
    val localReady = localPlayer?.isReady == true
    val selectedTrack = TrackCatalog.get(lobbyState.trackId)
    val trackAccent = Color(selectedTrack.biome.accentNeonArgb)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Left: 6 Grid Slot Cards (2 columns x 3 rows)
        Column(
            modifier = Modifier
                .weight(1.2f)
                .fillMaxHeight()
                .nitroGlassPanel(
                    shape = NitroCutShapeLarge,
                    glowColor = NitroColors.NeonCyan,
                    fillAlpha = 0.84f
                )
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (row in 0 until 3) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (col in 0 until 2) {
                        val slotIndex = row * 2 + col
                        val occupant = lobbyState.players.firstOrNull { it.slotIndex == slotIndex }
                            ?: lobbyState.players.getOrNull(slotIndex)
                        GridSlotCard(
                            slotNumber = slotIndex + 1,
                            player = occupant,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }

        // Right: Host Settings + Room Actions
        Column(
            modifier = Modifier
                .weight(0.9f)
                .fillMaxHeight()
                .nitroGlassPanel(
                    shape = NitroCutShapeLarge,
                    glowColor = trackAccent,
                    fillAlpha = 0.84f
                )
                .padding(10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Track Selector Row (6 biome chips)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TrackCatalog.allTracks.forEach { track ->
                        val active = track.id == lobbyState.trackId
                        val accent = Color(track.biome.accentNeonArgb)
                        val interaction = remember { MutableInteractionSource() }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(NitroCutShapeSmall)
                                .background(if (active) accent.copy(alpha = 0.24f) else Color(0x22FFFFFF))
                                .border(
                                    width = if (active) 1.5.dp else 0.8.dp,
                                    color = if (active) accent else Color(0x30FFFFFF),
                                    shape = NitroCutShapeSmall
                                )
                                .clickable(
                                    interactionSource = interaction,
                                    indication = null,
                                    enabled = lobbyState.isHost
                                ) { onSelectTrack(track.id) }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            TrackBiomeEmblem(
                                sceneryTheme = track.biome.sceneryTheme,
                                accentColor = if (active) accent else NitroColors.MutedSilver,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = track.code,
                                style = NitroTypography.MicroBadge.copy(
                                    color = if (active) accent else NitroColors.MutedSilver
                                )
                            )
                        }
                    }
                }

                // Race Mode + AI Backfill Toggle Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .nitroGlassPanel(
                                shape = NitroCutShapeSmall,
                                glowColor = NitroColors.GlassStroke,
                                fillAlpha = 0.6f
                            )
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        LobbyModeButton(
                            selected = lobbyState.raceMode == RaceMode.CLASSIC,
                            enabled = lobbyState.isHost,
                            accent = NitroColors.NeonCyan,
                            contentDescription = "Classic mode",
                            onClick = { onSelectRaceMode(RaceMode.CLASSIC) },
                            modifier = Modifier.weight(1f)
                        ) {
                            FlagCheckeredIcon(
                                modifier = Modifier.size(18.dp),
                                tint = if (lobbyState.raceMode == RaceMode.CLASSIC) NitroColors.NeonCyan else NitroColors.MutedSilver
                            )
                        }
                        LobbyModeButton(
                            selected = lobbyState.raceMode == RaceMode.TIME_ATTACK,
                            enabled = lobbyState.isHost,
                            accent = NitroColors.NitroAmber,
                            contentDescription = "Time Attack mode",
                            onClick = { onSelectRaceMode(RaceMode.TIME_ATTACK) },
                            modifier = Modifier.weight(1f)
                        ) {
                            StopwatchIcon(
                                modifier = Modifier.size(18.dp),
                                tint = if (lobbyState.raceMode == RaceMode.TIME_ATTACK) NitroColors.NitroAmber else NitroColors.MutedSilver
                            )
                        }
                        LobbyModeButton(
                            selected = lobbyState.raceMode == RaceMode.ELIMINATION,
                            enabled = lobbyState.isHost,
                            accent = NitroColors.RaceRed,
                            contentDescription = "Elimination mode",
                            onClick = { onSelectRaceMode(RaceMode.ELIMINATION) },
                            modifier = Modifier.weight(1f)
                        ) {
                            EliminationIcon(
                                modifier = Modifier.size(18.dp),
                                tint = if (lobbyState.raceMode == RaceMode.ELIMINATION) NitroColors.RaceRed else NitroColors.MutedSilver
                            )
                        }
                    }

                    // AI Backfill Toggle
                    NitroIconButton(
                        onClick = onToggleFillAi,
                        contentDescription = "Toggle AI racers",
                        enabled = lobbyState.isHost,
                        glowColor = if (lobbyState.fillWithAi) NitroColors.Emerald else NitroColors.MutedSilver,
                        highlighted = lobbyState.fillWithAi,
                        modifier = Modifier.size(width = 58.dp, height = 42.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            BotAiIcon(
                                modifier = Modifier.size(18.dp),
                                tint = if (lobbyState.fillWithAi) NitroColors.Emerald else NitroColors.MutedSilver
                            )
                            StatusLedDot(
                                color = if (lobbyState.fillWithAi) NitroColors.Emerald else NitroColors.MutedSilver,
                                size = 6.dp
                            )
                        }
                    }
                }
            }

            // Countdown indicator if starting
            if (lobbyState.raceStartingCountdown >= 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .nitroGlassPanel(
                            shape = NitroCutShapeSmall,
                            glowColor = NitroColors.NitroAmber,
                            highlightAccent = true
                        )
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = lobbyState.raceStartingCountdown.toString(),
                        style = NitroTypography.NumericLarge.copy(color = NitroColors.NitroAmber)
                    )
                }
            }

            // Bottom Room Action Bar: Leave, Ready, Start (host)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NitroIconButton(
                    onClick = onLeaveRoom,
                    contentDescription = "Leave room",
                    glowColor = NitroColors.RaceRed,
                    modifier = Modifier.size(48.dp)
                ) {
                    LeaveExitIcon(modifier = Modifier.size(22.dp))
                }

                NitroIconButton(
                    onClick = onToggleReady,
                    contentDescription = "Toggle ready",
                    glowColor = if (localReady) NitroColors.Emerald else NitroColors.NeonCyan,
                    highlighted = localReady,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    CheckIcon(
                        modifier = Modifier.size(24.dp),
                        tint = if (localReady) NitroColors.Emerald else NitroColors.MutedSilver
                    )
                }

                if (lobbyState.isHost) {
                    val startPulse = rememberPulseAlpha(0.6f, 1f, 750)
                    NitroIconButton(
                        onClick = onStartRace,
                        contentDescription = "Start race",
                        glowColor = NitroColors.NitroAmber.copy(alpha = startPulse),
                        highlighted = true,
                        modifier = Modifier
                            .weight(1.1f)
                            .height(48.dp)
                    ) {
                        PlayIcon(modifier = Modifier.size(24.dp), tint = NitroColors.NitroAmber)
                    }
                }
            }
        }
    }
}

@Composable
private fun GridSlotCard(
    slotNumber: Int,
    player: LobbyPlayer?,
    modifier: Modifier = Modifier
) {
    if (player == null) {
        Box(
            modifier = modifier
                .clip(NitroCutShapeSmall)
                .background(Color(0x18FFFFFF))
                .border(1.dp, Color(0x28FFFFFF), NitroCutShapeSmall)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = "0$slotNumber",
                style = NitroTypography.CompactCode.copy(color = NitroColors.MutedSilver.copy(alpha = 0.5f))
            )
        }
    } else {
        val car = SupercarCatalog.get(player.carId)
        val borderColor = when {
            player.isLocal -> NitroColors.NeonCyan
            player.isHost -> NitroColors.NitroAmber
            player.isAi -> NitroColors.MutedSilver
            else -> NitroColors.GlassStroke
        }
        Row(
            modifier = modifier
                .nitroGlassPanel(
                    shape = NitroCutShapeSmall,
                    glowColor = borderColor,
                    highlightAccent = player.isLocal,
                    fillAlpha = 0.85f
                )
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(24.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(player.paintArgb))
                )
                if (player.isAi) {
                    BotAiIcon(modifier = Modifier.size(17.dp), tint = NitroColors.MutedSilver)
                } else {
                    SinglePlayerIcon(
                        modifier = Modifier.size(17.dp),
                        tint = if (player.isLocal) NitroColors.NeonCyan else NitroColors.PureWhite
                    )
                }
                Column {
                    Text(
                        text = player.badge,
                        style = NitroTypography.CompactCode.copy(
                            color = if (player.isLocal) NitroColors.NeonCyan else NitroColors.PureWhite
                        )
                    )
                    Text(
                        text = car.shortCode,
                        style = NitroTypography.MicroBadge.copy(color = Color(car.carClass.accentArgb))
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                CarClassHexagon(carClass = car.carClass, size = 20.dp)
                if (player.isReady || player.isAi) {
                    CheckIcon(modifier = Modifier.size(15.dp), tint = NitroColors.Emerald)
                } else {
                    StatusLedDot(color = NitroColors.MutedSilver, size = 7.dp)
                }
            }
        }
    }
}

@Composable
private fun LobbyModeButton(
    selected: Boolean,
    enabled: Boolean,
    accent: Color,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .semantics { this.contentDescription = contentDescription }
            .height(36.dp)
            .clip(NitroCutShapeSmall)
            .background(if (selected) accent.copy(alpha = 0.22f) else Color.Transparent)
            .border(
                width = if (selected) 1.2.dp else 0.dp,
                color = if (selected) accent else Color.Transparent,
                shape = NitroCutShapeSmall
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun ServerUrlDialog(
    initialUrl: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var draft by remember(initialUrl) { mutableStateOf(initialUrl) }
    val backdropInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xBA03050C))
            .clickable(interactionSource = backdropInteraction, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        val cardInteraction = remember { MutableInteractionSource() }
        Column(
            modifier = Modifier
                .width(360.dp)
                .nitroGlassPanel(
                    shape = NitroCutShapeMedium,
                    glowColor = NitroColors.NeonCyan,
                    fillAlpha = 0.95f
                )
                .clickable(interactionSource = cardInteraction, indication = null, onClick = {})
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EditIpIcon(modifier = Modifier.size(20.dp))
                OnlineGlobeIcon(modifier = Modifier.size(18.dp))
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0x66000000))
                    .border(1.2.dp, NitroColors.NeonCyan.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    cursorBrush = SolidColor(NitroColors.NeonCyan),
                    textStyle = NitroTypography.CompactCode.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = NitroColors.PureWhite
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
            ) {
                NitroIconButton(
                    onClick = onDismiss,
                    contentDescription = "Cancel",
                    glowColor = NitroColors.RaceRed,
                    modifier = Modifier.size(width = 64.dp, height = 38.dp)
                ) {
                    CloseIcon(modifier = Modifier.size(16.dp), tint = NitroColors.RaceRed)
                }

                NitroIconButton(
                    onClick = { onConfirm(draft.trim()) },
                    contentDescription = "Save server address",
                    enabled = draft.isNotBlank(),
                    glowColor = NitroColors.Emerald,
                    highlighted = true,
                    modifier = Modifier.size(width = 78.dp, height = 38.dp)
                ) {
                    CheckIcon(modifier = Modifier.size(20.dp), tint = NitroColors.Emerald)
                }
            }
        }
    }
}
