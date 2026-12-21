package com.nitroapex.racing3d.network

import android.content.Context
import com.nitroapex.racing3d.core.ConnectionMode
import com.nitroapex.racing3d.core.DiscoveredLanRoom
import com.nitroapex.racing3d.core.GhostFrame
import com.nitroapex.racing3d.core.LeaderboardEntry
import com.nitroapex.racing3d.core.LobbyState
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.RacerState
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.TrackId
import com.nitroapex.racing3d.security.SecurityPatchInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Unified multiplayer coordinator bridging:
 * - Online real-time WebSocket rooms, matchmaking, leaderboards, ghosts & health checks
 * - Offline zero-internet Wi-Fi LAN P2P discovery (NSD + UDP broadcast) & TCP/UDP rooms
 * - 60 Hz dead-reckoning remote racer interpolation across network jitter
 */
class MultiplayerCoordinator(context: Context? = null) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val interpolator = RemoteRacerInterpolator()

    private val _remoteRacerStates = MutableStateFlow<Map<String, RacerState>>(emptyMap())
    val remoteRacerStates: StateFlow<Map<String, RacerState>> = _remoteRacerStates.asStateFlow()

    @Volatile private var interpolationJob: Job? = null

    private val onlineClient = OnlineMultiplayerClient { remoteState ->
        interpolator.pushRemoteState(remoteState)
        if (interpolationJob == null) {
            _remoteRacerStates.value = interpolator.getSnapshot()
        }
    }

    private val lanManager = LanMultiplayerManager(context) { remoteState ->
        interpolator.pushRemoteState(remoteState)
        if (interpolationJob == null) {
            _remoteRacerStates.value = interpolator.getSnapshot()
        }
    }

    private val connectionModeFlow = MutableStateFlow(ConnectionMode.OFFLINE)

    val lobbyState: StateFlow<LobbyState> = combine(
        connectionModeFlow,
        onlineClient.lobbyState,
        lanManager.lobbyState
    ) { mode, onlineLobby, lanLobby ->
        if (mode == ConnectionMode.ONLINE) {
            onlineLobby.copy(connectionMode = ConnectionMode.ONLINE)
        } else {
            lanLobby.copy(connectionMode = ConnectionMode.OFFLINE)
        }
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = LobbyState(connectionMode = ConnectionMode.OFFLINE)
    )

    val serverHealthOnline: StateFlow<Boolean> = onlineClient.serverHealthOnline

    init {
        scope.launch {
            lobbyState
                .map { it.inRoom && it.raceStarted }
                .distinctUntilChanged()
                .collect { racing ->
                    if (racing) {
                        startInterpolationLoop()
                    } else {
                        stopInterpolationLoop()
                    }
                }
        }
    }

    fun drainTakedownEvents(): List<Pair<String, String>> =
        if (connectionModeFlow.value == ConnectionMode.ONLINE) {
            onlineClient.drainTakedownEvents()
        } else {
            lanManager.drainTakedownEvents()
        }

    fun setConnectionMode(mode: ConnectionMode, serverUrl: String) {
        val prevMode = connectionModeFlow.value
        onlineClient.setServerUrl(serverUrl)

        if (mode == ConnectionMode.OFFLINE) {
            if (prevMode != ConnectionMode.OFFLINE) {
                onlineClient.disconnect()
                clearRaceBuffers()
            }
            connectionModeFlow.value = ConnectionMode.OFFLINE
        } else {
            if (prevMode != ConnectionMode.ONLINE) {
                lanManager.stopDiscovery()
                lanManager.leaveRoom()
                clearRaceBuffers()
            }
            connectionModeFlow.value = ConnectionMode.ONLINE
            onlineClient.connect()
            scope.launch {
                onlineClient.checkHealth()
            }
        }
    }

    fun configureLocalPlayer(
        playerId: String,
        badge: String,
        carId: SupercarId,
        paintArgb: Int,
        underglowArgb: Int
    ) {
        onlineClient.setLocalPlayer(playerId, badge, carId, paintArgb, underglowArgb)
        lanManager.setLocalPlayer(playerId, badge, carId, paintArgb, underglowArgb)
    }

    suspend fun checkOnlineHealth(): Boolean = onlineClient.checkHealth()

    fun quickMatch(trackId: TrackId, raceMode: RaceMode) {
        if (connectionModeFlow.value != ConnectionMode.ONLINE) return
        clearRaceBuffers()
        onlineClient.quickMatch(trackId, raceMode)
    }

    fun createRoom(trackId: TrackId, raceMode: RaceMode, fillAi: Boolean) {
        clearRaceBuffers()
        if (connectionModeFlow.value == ConnectionMode.ONLINE) {
            onlineClient.createRoom(trackId, raceMode, fillAi)
        } else {
            lanManager.createRoom(trackId, raceMode, fillAi)
        }
    }

    fun joinOnlineRoom(code: String) {
        if (connectionModeFlow.value != ConnectionMode.ONLINE) return
        clearRaceBuffers()
        onlineClient.joinRoom(code)
    }

    fun joinLanRoom(room: DiscoveredLanRoom) {
        if (connectionModeFlow.value != ConnectionMode.OFFLINE) {
            onlineClient.disconnect()
            connectionModeFlow.value = ConnectionMode.OFFLINE
        }
        clearRaceBuffers()
        lanManager.joinRoom(room)
    }

    fun startLanDiscovery() {
        if (connectionModeFlow.value == ConnectionMode.OFFLINE) {
            lanManager.startDiscovery()
        }
    }

    fun stopLanDiscovery() {
        lanManager.stopDiscovery()
    }

    fun updateRoomSettings(trackId: TrackId, raceMode: RaceMode, fillAi: Boolean) {
        if (connectionModeFlow.value == ConnectionMode.ONLINE) {
            onlineClient.updateRoomSettings(trackId, raceMode, fillAi)
        } else {
            lanManager.updateRoomSettings(trackId, raceMode, fillAi)
        }
    }

    fun toggleReady() {
        if (connectionModeFlow.value == ConnectionMode.ONLINE) {
            onlineClient.toggleReady()
        } else {
            lanManager.toggleReady()
        }
    }

    fun requestStartRace() {
        clearRaceBuffers()
        if (connectionModeFlow.value == ConnectionMode.ONLINE) {
            onlineClient.requestStartRace()
        } else {
            lanManager.requestStartRace()
        }
    }

    fun sendLocalRacerState(state: RacerState) {
        if (connectionModeFlow.value == ConnectionMode.ONLINE) {
            onlineClient.sendRacerState(state)
        } else {
            lanManager.sendLocalRacerState(state)
        }
    }

    fun sendHostAiRacerStates(aiStates: List<RacerState>) {
        if (aiStates.isEmpty()) return
        if (connectionModeFlow.value == ConnectionMode.ONLINE) {
            onlineClient.sendHostAiRacerStates(aiStates)
        } else {
            lanManager.sendHostAiRacerStates(aiStates)
        }
    }

    fun sendTakedown(victimId: String) {
        if (connectionModeFlow.value == ConnectionMode.ONLINE) {
            onlineClient.sendTakedown(victimId)
        } else {
            lanManager.sendTakedown(victimId)
        }
    }

    fun sendRaceFinish(timeMs: Long) {
        if (connectionModeFlow.value == ConnectionMode.ONLINE) {
            onlineClient.sendRaceFinish(timeMs)
        } else {
            lanManager.sendRaceFinish(timeMs)
        }
    }

    fun leaveRoom() {
        stopInterpolationLoop()
        clearRaceBuffers()
        if (connectionModeFlow.value == ConnectionMode.ONLINE) {
            onlineClient.leaveRoom()
        } else {
            lanManager.leaveRoom()
        }
    }

    fun release() {
        stopInterpolationLoop()
        clearRaceBuffers()
        lanManager.release()
        onlineClient.release()
        scope.cancel()
    }

    suspend fun fetchLeaderboard(trackId: TrackId): List<LeaderboardEntry> =
        onlineClient.fetchLeaderboard(trackId)

    suspend fun fetchOnlineGhost(trackId: TrackId): List<GhostFrame> =
        onlineClient.fetchGhost(trackId)

    suspend fun submitOnlineScore(
        trackId: TrackId,
        badge: String,
        carId: SupercarId,
        timeMs: Long,
        ghostFrames: List<GhostFrame>
    ): Int = onlineClient.submitScore(trackId, badge, carId, timeMs, ghostFrames)

    suspend fun fetchDailyChallenge(): DailyChallenge? =
        onlineClient.fetchDailyChallenge()

    suspend fun fetchSecurityPatchInfo(): SecurityPatchInfo? =
        onlineClient.fetchSecurityPatchInfo()

    // -------------------------------------------------------------------------
    // Internal Interpolation Management
    // -------------------------------------------------------------------------

    private fun startInterpolationLoop() {
        if (interpolationJob?.isActive == true) return
        interpolationJob = scope.launch {
            var lastNs = System.nanoTime()
            while (isActive) {
                delay(16L)
                val nowNs = System.nanoTime()
                val dt = ((nowNs - lastNs) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.1f)
                lastNs = nowNs
                _remoteRacerStates.value = interpolator.step(dt)
            }
        }
    }

    private fun stopInterpolationLoop() {
        interpolationJob?.cancel()
        interpolationJob = null
    }

    private fun clearRaceBuffers() {
        interpolator.clear()
        _remoteRacerStates.value = emptyMap()
        onlineClient.drainTakedownEvents()
        lanManager.drainTakedownEvents()
    }
}
