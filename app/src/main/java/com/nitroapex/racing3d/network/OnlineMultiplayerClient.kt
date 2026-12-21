package com.nitroapex.racing3d.network

import com.nitroapex.racing3d.BuildConfig
import com.nitroapex.racing3d.core.ConnectionMode
import com.nitroapex.racing3d.core.GhostFrame
import com.nitroapex.racing3d.core.LeaderboardEntry
import com.nitroapex.racing3d.core.LobbyState
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.RacerState
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.TrackId
import com.nitroapex.racing3d.security.NetworkSecurityValidator
import com.nitroapex.racing3d.security.SecurityPatchInfo
import com.nitroapex.racing3d.security.SecurityPatchManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Online REST + OkHttp WebSocket client:
 * - Async REST leaderboards, ghosts, health check, daily challenge on Dispatchers.IO
 * - Real-time WebSocket room & 20 Hz telemetry relay with automatic RTT ping measurement
 * - Graceful reconnect & offline error handling (never crashes when server is unreachable)
 */
class OnlineMultiplayerClient(
    private val onRemoteRacerState: (RacerState) -> Unit = {}
) {
    companion object {
        private const val TELEMETRY_INTERVAL_MS = 50L // 20 Hz
        private const val AI_TELEMETRY_INTERVAL_MS = 100L // 10 Hz
        private const val PING_INTERVAL_MS = 3000L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val restClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT))
        .addInterceptor { chain ->
            // Privacy hardening: strip device details and pin fixed non-identifying User-Agent
            val req = chain.request().newBuilder()
                .header("User-Agent", NetworkSecurityValidator.PRIVACY_USER_AGENT)
                .build()
            chain.proceed(req)
        }
        .build()

    private val wsClient = restClient.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val _lobbyState = MutableStateFlow(LobbyState(connectionMode = ConnectionMode.ONLINE))
    val lobbyState: StateFlow<LobbyState> = _lobbyState.asStateFlow()

    private val _serverHealthOnline = MutableStateFlow(false)
    val serverHealthOnline: StateFlow<Boolean> = _serverHealthOnline.asStateFlow()

    private val takedownQueue = ConcurrentLinkedQueue<Pair<String, String>>()
    private val pendingCommands = ConcurrentLinkedQueue<String>()

    @Volatile private var httpBaseUrl: String = "http://10.0.2.2:8080"
    @Volatile private var localPlayerId: String = "online_p1"
    @Volatile private var localBadge: String = "APEX"
    @Volatile private var localCarId: SupercarId = SupercarId.NISSAN_GTR_NISMO
    @Volatile private var localPaintArgb: Int = 0xFF00E5FF.toInt()
    @Volatile private var localUnderglowArgb: Int = 0xFF00F0FF.toInt()

    @Volatile private var activeWebSocket: WebSocket? = null
    @Volatile private var shouldStayConnected: Boolean = false
    @Volatile private var isSocketOpen: Boolean = false
    @Volatile private var reconnectAttempt: Int = 0
    private val isConnecting = AtomicBoolean(false)
    private val released = AtomicBoolean(false)

    private var pingJob: Job? = null
    private var reconnectJob: Job? = null
    private val lastTelemetrySentMs = AtomicLong(0L)
    private val lastAiTelemetrySentMs = AtomicLong(0L)

    fun setServerUrl(serverUrl: String) {
        val normalized = normalizeHttpBaseUrl(serverUrl)
        if (normalized == httpBaseUrl) return
        httpBaseUrl = normalized
        if (shouldStayConnected) {
            reconnectImmediate()
        }
    }

    fun setLocalPlayer(
        playerId: String,
        badge: String,
        carId: SupercarId,
        paintArgb: Int,
        underglowArgb: Int
    ) {
        localPlayerId = playerId
        localBadge = badge
        localCarId = carId
        localPaintArgb = paintArgb
        localUnderglowArgb = underglowArgb

        if (isSocketOpen) {
            sendWsText(
                NetworkProtocol.encodeWsUpdateCar(
                    carId = localCarId,
                    paintArgb = localPaintArgb,
                    underglowArgb = localUnderglowArgb,
                    badge = localBadge
                )
            )
        }
    }

    fun drainTakedownEvents(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        while (true) {
            val item = takedownQueue.poll() ?: break
            out.add(item)
        }
        return out
    }

    fun connect() {
        if (released.get()) return
        shouldStayConnected = true
        if (isSocketOpen || !isConnecting.compareAndSet(false, true)) return

        reconnectJob?.cancel()
        reconnectJob = null

        _lobbyState.update {
            it.copy(
                connectionMode = ConnectionMode.ONLINE,
                statusSymbolCode = if (it.inRoom) it.statusSymbolCode else "CONNECTING"
            )
        }

        try {
            val wsUrl = toWsUrl(httpBaseUrl)
            val request = Request.Builder().url(wsUrl).build()
            activeWebSocket = wsClient.newWebSocket(request, createSocketListener())
        } catch (_: Throwable) {
            isConnecting.set(false)
            isSocketOpen = false
            _serverHealthOnline.value = false
            _lobbyState.update {
                it.copy(
                    isConnected = false,
                    isSearching = false,
                    statusSymbolCode = "OFFLINE"
                )
            }
            scheduleReconnect()
        }
    }

    fun disconnect() {
        shouldStayConnected = false
        reconnectAttempt = 0
        reconnectJob?.cancel()
        reconnectJob = null
        pingJob?.cancel()
        pingJob = null
        pendingCommands.clear()
        isConnecting.set(false)
        isSocketOpen = false

        try {
            activeWebSocket?.close(1000, "Client disconnect")
        } catch (_: Throwable) {
        }
        activeWebSocket = null

        _lobbyState.update {
            it.copy(
                connectionMode = ConnectionMode.ONLINE,
                isConnected = false,
                isSearching = false,
                inRoom = false,
                roomCode = "",
                isHost = false,
                raceStartingCountdown = -1,
                raceStarted = false,
                players = emptyList(),
                pingMs = -1,
                statusSymbolCode = "IDLE"
            )
        }
    }

    private fun reconnectImmediate() {
        try {
            activeWebSocket?.close(1000, "Server URL changed")
        } catch (_: Throwable) {
        }
        activeWebSocket = null
        isSocketOpen = false
        isConnecting.set(false)
        pingJob?.cancel()
        pingJob = null
        connect()
    }

    fun quickMatch(trackId: TrackId, raceMode: RaceMode) {
        _lobbyState.update {
            it.copy(
                connectionMode = ConnectionMode.ONLINE,
                isSearching = true,
                trackId = trackId,
                raceMode = raceMode,
                statusSymbolCode = "SEARCHING"
            )
        }
        enqueueOrSend(
            NetworkProtocol.encodeWsQuickMatch(
                trackId = trackId,
                raceMode = raceMode,
                carId = localCarId,
                badge = localBadge,
                paintArgb = localPaintArgb,
                underglowArgb = localUnderglowArgb
            )
        )
    }

    fun createRoom(trackId: TrackId, raceMode: RaceMode, fillAi: Boolean) {
        _lobbyState.update {
            it.copy(
                connectionMode = ConnectionMode.ONLINE,
                isSearching = true,
                trackId = trackId,
                raceMode = raceMode,
                fillWithAi = fillAi,
                statusSymbolCode = "CREATING"
            )
        }
        enqueueOrSend(NetworkProtocol.encodeWsCreateRoom(trackId, raceMode, fillAi))
    }

    fun joinRoom(code: String) {
        val clean = code.trim()
        if (clean.isEmpty()) return
        _lobbyState.update {
            it.copy(
                connectionMode = ConnectionMode.ONLINE,
                isSearching = true,
                statusSymbolCode = "JOINING"
            )
        }
        enqueueOrSend(NetworkProtocol.encodeWsJoinRoom(clean))
    }

    fun updateRoomSettings(trackId: TrackId, raceMode: RaceMode, fillAi: Boolean) {
        enqueueOrSend(NetworkProtocol.encodeWsUpdateRoom(trackId, raceMode, fillAi))
    }

    fun toggleReady() {
        enqueueOrSend(NetworkProtocol.encodeWsToggleReady())
    }

    fun requestStartRace() {
        enqueueOrSend(NetworkProtocol.encodeWsStartRace())
    }

    fun sendRacerState(state: RacerState) {
        if (!isSocketOpen) return
        val now = System.currentTimeMillis()
        val prev = lastTelemetrySentMs.get()
        if (now - prev < TELEMETRY_INTERVAL_MS) return
        if (!lastTelemetrySentMs.compareAndSet(prev, now)) return

        sendWsText(NetworkProtocol.encodeWsState(state))
    }

    fun sendHostAiRacerStates(aiStates: List<RacerState>) {
        if (!isSocketOpen || aiStates.isEmpty() || !_lobbyState.value.isHost) return
        val now = System.currentTimeMillis()
        val prev = lastAiTelemetrySentMs.get()
        if (now - prev < AI_TELEMETRY_INTERVAL_MS) return
        if (!lastAiTelemetrySentMs.compareAndSet(prev, now)) return

        for (ai in aiStates) {
            val normalized = ai.copy(isPlayer = false, isRemoteHuman = false, isAi = true)
            sendWsText(NetworkProtocol.encodeWsState(normalized))
        }
    }

    fun sendTakedown(victimId: String) {
        if (!isSocketOpen) return
        sendWsText(NetworkProtocol.encodeWsTakedown(victimId))
    }

    fun sendRaceFinish(timeMs: Long) {
        if (!isSocketOpen) return
        sendWsText(NetworkProtocol.encodeWsFinish(timeMs))
    }

    fun leaveRoom() {
        pendingCommands.clear()
        if (isSocketOpen) {
            sendWsText(NetworkProtocol.encodeWsLeaveRoom())
        }
        _lobbyState.update {
            it.copy(
                connectionMode = ConnectionMode.ONLINE,
                isSearching = false,
                inRoom = false,
                roomCode = "",
                isHost = false,
                raceStartingCountdown = -1,
                raceStarted = false,
                players = emptyList(),
                statusSymbolCode = if (isSocketOpen) "CONNECTED" else "OFFLINE"
            )
        }
    }

    fun release() {
        released.set(true)
        disconnect()
        scope.cancel()
        try {
            restClient.dispatcher.executorService.shutdown()
            restClient.connectionPool.evictAll()
        } catch (_: Throwable) {
        }
    }

    // -------------------------------------------------------------------------
    // Async REST API (Dispatchers.IO)
    // -------------------------------------------------------------------------

    suspend fun checkHealth(): Boolean = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$httpBaseUrl/api/health")
                .get()
                .build()
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    _serverHealthOnline.value = false
                    return@withContext false
                }
                val body = resp.body?.string().orEmpty()
                val health = NetworkProtocol.decodeHealthResponse(body)
                val ok = health?.ok == true
                _serverHealthOnline.value = ok
                ok
            }
        } catch (_: Throwable) {
            _serverHealthOnline.value = false
            false
        }
    }

    suspend fun fetchLeaderboard(trackId: TrackId): List<LeaderboardEntry> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$httpBaseUrl/api/leaderboards/${trackId.name}")
                .get()
                .build()
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                _serverHealthOnline.value = true
                NetworkProtocol.decodeLeaderboardResponse(resp.body?.string().orEmpty())
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun fetchGhost(trackId: TrackId): List<GhostFrame> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$httpBaseUrl/api/ghosts/${trackId.name}")
                .get()
                .build()
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                _serverHealthOnline.value = true
                NetworkProtocol.decodeGhostResponse(resp.body?.string().orEmpty())
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun submitScore(
        trackId: TrackId,
        badge: String,
        carId: SupercarId,
        timeMs: Long,
        ghostFrames: List<GhostFrame>
    ): Int = withContext(Dispatchers.IO) {
        try {
            val payload = NetworkProtocol.encodeScoreSubmissionBody(badge, carId, timeMs, ghostFrames)
            val req = Request.Builder()
                .url("$httpBaseUrl/api/leaderboards/${trackId.name}")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext -1
                _serverHealthOnline.value = true
                NetworkProtocol.decodeScoreSubmissionRank(resp.body?.string().orEmpty())
            }
        } catch (_: Throwable) {
            -1
        }
    }

    suspend fun fetchDailyChallenge(): DailyChallenge? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$httpBaseUrl/api/daily")
                .get()
                .build()
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                _serverHealthOnline.value = true
                NetworkProtocol.decodeDailyChallengeResponse(resp.body?.string().orEmpty())
            }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun fetchSecurityPatchInfo(): SecurityPatchInfo? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$httpBaseUrl/api/security/patch-info")
                .get()
                .build()
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                SecurityPatchManager.decodePatchInfoJson(resp.body?.string().orEmpty())
            }
        } catch (_: Throwable) {
            null
        }
    }

    // -------------------------------------------------------------------------
    // Internal WebSocket Helpers
    // -------------------------------------------------------------------------

    private fun enqueueOrSend(jsonText: String) {
        if (isSocketOpen) {
            sendWsText(jsonText)
        } else {
            pendingCommands.offer(jsonText)
            connect()
        }
    }

    private fun sendWsText(jsonText: String): Boolean {
        val ws = activeWebSocket ?: return false
        return try {
            ws.send(jsonText)
        } catch (_: Throwable) {
            false
        }
    }

    private fun createSocketListener(): WebSocketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (webSocket !== activeWebSocket) return
            isConnecting.set(false)
            isSocketOpen = true
            reconnectAttempt = 0
            _serverHealthOnline.value = true

            webSocket.send(
                NetworkProtocol.encodeWsHello(
                    playerId = localPlayerId,
                    badge = localBadge,
                    carId = localCarId,
                    paintArgb = localPaintArgb,
                    underglowArgb = localUnderglowArgb
                )
            )

            while (true) {
                val cmd = pendingCommands.poll() ?: break
                webSocket.send(cmd)
            }

            _lobbyState.update {
                it.copy(
                    connectionMode = ConnectionMode.ONLINE,
                    isConnected = true,
                    statusSymbolCode = if (it.inRoom) it.statusSymbolCode else "CONNECTED"
                )
            }

            startPingLoop()
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (webSocket !== activeWebSocket) return
            handleServerMessage(text)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            try {
                webSocket.close(1000, null)
            } catch (_: Throwable) {
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (webSocket !== activeWebSocket) return
            onSocketDisconnected()
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (webSocket !== activeWebSocket) return
            _serverHealthOnline.value = false
            onSocketDisconnected()
        }
    }

    private fun onSocketDisconnected() {
        isConnecting.set(false)
        isSocketOpen = false
        activeWebSocket = null
        pendingCommands.clear()
        pingJob?.cancel()
        pingJob = null

        _lobbyState.update {
            it.copy(
                isConnected = false,
                isSearching = false,
                pingMs = -1,
                statusSymbolCode = "OFFLINE"
            )
        }

        if (shouldStayConnected && !released.get()) {
            scheduleReconnect()
        }
    }

    private fun scheduleReconnect() {
        if (!shouldStayConnected || released.get()) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val backoffMs = (1500L shl reconnectAttempt.coerceAtMost(3)).coerceAtMost(15000L)
            reconnectAttempt++
            delay(backoffMs)
            if (shouldStayConnected && !released.get() && !isSocketOpen) {
                connect()
            }
        }
    }

    private fun startPingLoop() {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isActive && isSocketOpen) {
                sendWsText(NetworkProtocol.encodeWsPing(System.currentTimeMillis()))
                delay(PING_INTERVAL_MS)
            }
        }
    }

    private fun handleServerMessage(text: String) {
        val obj = try {
            JSONObject(text)
        } catch (_: Throwable) {
            return
        }

        when (obj.optString("type")) {
            "hello_ack" -> {
                _lobbyState.update {
                    it.copy(
                        isConnected = true,
                        statusSymbolCode = if (it.inRoom) it.statusSymbolCode else "CONNECTED"
                    )
                }
            }

            "room_state" -> {
                val room = NetworkProtocol.decodeRoomSnapshotObject(obj, localPlayerId) ?: return
                _lobbyState.update {
                    it.copy(
                        connectionMode = ConnectionMode.ONLINE,
                        isConnected = true,
                        isSearching = false,
                        inRoom = true,
                        roomCode = room.roomCode,
                        isHost = room.hostId == localPlayerId,
                        trackId = room.trackId,
                        raceMode = room.raceMode,
                        fillWithAi = room.fillAi,
                        raceStarted = room.raceStarted,
                        players = room.players,
                        statusSymbolCode = if (room.raceStarted) "RACING" else "IN_ROOM"
                    )
                }
            }

            "race_started" -> {
                val code = obj.optString("code", _lobbyState.value.roomCode)
                val trackId = NetworkProtocol.parseTrackId(obj.optString("trackId"), _lobbyState.value.trackId)
                val raceMode = NetworkProtocol.parseRaceMode(obj.optString("raceMode"), _lobbyState.value.raceMode)
                val fillAi = obj.optBoolean("fillAi", _lobbyState.value.fillWithAi)
                val countdown = obj.optInt("countdownSec", 3)
                val players = NetworkProtocol.decodeLobbyPlayers(obj.optJSONArray("players"), localPlayerId)

                _lobbyState.update {
                    it.copy(
                        connectionMode = ConnectionMode.ONLINE,
                        isConnected = true,
                        isSearching = false,
                        inRoom = true,
                        roomCode = code,
                        trackId = trackId,
                        raceMode = raceMode,
                        fillWithAi = fillAi,
                        raceStartingCountdown = countdown,
                        raceStarted = true,
                        players = players,
                        statusSymbolCode = "RACING"
                    )
                }
            }

            "state" -> {
                val senderId = obj.optString("playerId")
                val stateObj = obj.optJSONObject("state") ?: return
                val decoded = NetworkProtocol.decodeRacerStateJson(stateObj, senderId) ?: return
                if (decoded.id == localPlayerId) return
                onRemoteRacerState(decoded.copy(isPlayer = false, isRemoteHuman = !decoded.isAi))
            }

            "takedown" -> {
                val attackerId = obj.optString("attackerId").trim()
                val victimId = obj.optString("victimId").trim()
                if (attackerId.isNotEmpty() && victimId.isNotEmpty() && attackerId != localPlayerId) {
                    takedownQueue.offer(attackerId to victimId)
                }
            }

            "pong" -> {
                val clientTime = obj.optLong("clientTime", 0L)
                if (clientTime > 0L) {
                    val rtt = (System.currentTimeMillis() - clientTime).toInt().coerceIn(1, 9999)
                    _lobbyState.update { it.copy(pingMs = rtt) }
                }
            }

            "error" -> {
                val errCode = obj.optString("code", "ERR").ifBlank { "ERR" }
                _lobbyState.update {
                    it.copy(
                        isSearching = false,
                        statusSymbolCode = errCode
                    )
                }
            }

            "left_room" -> {
                _lobbyState.update {
                    it.copy(
                        inRoom = false,
                        roomCode = "",
                        isHost = false,
                        raceStartingCountdown = -1,
                        raceStarted = false,
                        players = emptyList(),
                        statusSymbolCode = "CONNECTED"
                    )
                }
            }
        }
    }

    private fun normalizeHttpBaseUrl(raw: String): String {
        val allowCleartext = try {
            BuildConfig.DEBUG
        } catch (_: Throwable) {
            true
        }
        return NetworkSecurityValidator.sanitizeServerUrl(raw, allowCleartextNonLoopback = allowCleartext)
            ?: "http://10.0.2.2:8080"
    }

    private fun toWsUrl(httpBase: String): String {
        val base = when {
            httpBase.startsWith("https://", ignoreCase = true) -> "wss://${httpBase.substring(8)}"
            httpBase.startsWith("http://", ignoreCase = true) -> "ws://${httpBase.substring(7)}"
            else -> "ws://$httpBase"
        }
        return "$base/ws"
    }
}
