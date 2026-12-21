package com.nitroapex.racing3d.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.nitroapex.racing3d.core.ConnectionMode
import com.nitroapex.racing3d.core.DiscoveredLanRoom
import com.nitroapex.racing3d.core.LobbyPlayer
import com.nitroapex.racing3d.core.LobbyState
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.RacerState
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.TrackId
import com.nitroapex.racing3d.security.NetworkSecurityValidator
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
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/**
 * Zero-internet Wi-Fi LAN P2P multiplayer manager:
 * - Discovery via NsdManager (_nitroapex._tcp.) + UDP broadcast beacons on port 45888
 * - Reliable room control & events over TCP
 * - 25 Hz vehicle telemetry over compact binary UDP packets
 */
class LanMultiplayerManager(
    private val context: Context? = null,
    private val onRemoteRacerState: (RacerState) -> Unit = {}
) {
    companion object {
        const val NSD_SERVICE_TYPE = "_nitroapex._tcp."
        const val DISCOVERY_UDP_PORT = 45888
        private const val BEACON_INTERVAL_MS = 900L
        private const val ROOM_TTL_MS = 4500L
        private const val TELEMETRY_INTERVAL_MS = 40L // 25 Hz
        private const val AI_TELEMETRY_INTERVAL_MS = 100L // 10 Hz
        private const val MAX_PLAYERS = 6
    }

    private data class HostPeer(
        val id: String,
        var badge: String,
        var carId: SupercarId,
        var paintArgb: Int,
        var underglowArgb: Int,
        var slotIndex: Int,
        var isReady: Boolean,
        val tcpSocket: Socket,
        val writer: PrintWriter,
        var udpAddress: InetSocketAddress?
    )

    private data class DiscoveredEntry(
        val room: DiscoveredLanRoom,
        val lastSeenMs: Long
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _lobbyState = MutableStateFlow(LobbyState(connectionMode = ConnectionMode.OFFLINE))
    val lobbyState: StateFlow<LobbyState> = _lobbyState.asStateFlow()

    private val takedownQueue = ConcurrentLinkedQueue<Pair<String, String>>()

    // Local player metadata
    @Volatile private var localPlayerId: String = "local_p1"
    @Volatile private var localBadge: String = "APEX"
    @Volatile private var localCarId: SupercarId = SupercarId.NISSAN_GTR_NISMO
    @Volatile private var localPaintArgb: Int = 0xFF00E5FF.toInt()
    @Volatile private var localUnderglowArgb: Int = 0xFF00F0FF.toInt()

    // Discovery state
    private val discoveredMap = ConcurrentHashMap<String, DiscoveredEntry>()
    private var discoveryUdpSocket: DatagramSocket? = null
    private var discoveryJob: Job? = null
    private var pruneJob: Job? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private val isDiscovering = AtomicBoolean(false)

    // NSD state
    private val nsdManager: NsdManager? by lazy {
        try {
            context?.applicationContext?.getSystemService(Context.NSD_SERVICE) as? NsdManager
        } catch (_: Throwable) {
            null
        }
    }
    private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null
    private val nsdResolving = AtomicBoolean(false)

    // Host state
    private var hostServerSocket: ServerSocket? = null
    private var hostUdpSocket: DatagramSocket? = null
    private var hostAcceptJob: Job? = null
    private var hostBeaconJob: Job? = null
    private var hostUdpRecvJob: Job? = null
    private val hostPeers = ConcurrentHashMap<String, HostPeer>()
    private val hostLock = Any()
    @Volatile private var hostedRoomCode: String = ""
    @Volatile private var hostedTrackId: TrackId = TrackId.TOKYO_NEON
    @Volatile private var hostedRaceMode: RaceMode = RaceMode.CLASSIC
    @Volatile private var hostedFillAi: Boolean = true
    @Volatile private var hostedRaceStarted: Boolean = false
    @Volatile private var localHostReady: Boolean = false

    // Client state
    private var clientTcpSocket: Socket? = null
    private var clientWriter: PrintWriter? = null
    private var clientUdpSocket: DatagramSocket? = null
    private var clientTcpJob: Job? = null
    private var clientUdpJob: Job? = null
    private var clientPingJob: Job? = null
    @Volatile private var remoteHostUdpAddress: InetSocketAddress? = null
    @Volatile private var isHosting: Boolean = false
    @Volatile private var isClientConnected: Boolean = false

    private val lastTelemetrySentMs = AtomicLong(0L)
    private val lastAiTelemetrySentMs = AtomicLong(0L)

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

        if (isHosting) {
            broadcastHostRoomState()
        } else if (isClientConnected) {
            sendClientTcpLine(
                NetworkProtocol.encodeLanUpdateCarJson(
                    playerId = localPlayerId,
                    badge = localBadge,
                    carId = localCarId,
                    paintArgb = localPaintArgb,
                    underglowArgb = localUnderglowArgb
                )
            )
        }
    }

    fun drainTakedownEvents(): List<Pair<String, String>> {
        val list = ArrayList<Pair<String, String>>()
        while (true) {
            val ev = takedownQueue.poll() ?: break
            list.add(ev)
        }
        return list
    }

    fun startDiscovery() {
        if (!isDiscovering.compareAndSet(false, true)) return
        acquireMulticastLock()
        _lobbyState.update {
            it.copy(
                connectionMode = ConnectionMode.OFFLINE,
                isSearching = !it.inRoom,
                statusSymbolCode = if (it.inRoom) it.statusSymbolCode else "LAN_SCAN"
            )
        }

        discoveryJob = scope.launch {
            runUdpDiscoveryListener()
        }
        pruneJob = scope.launch {
            while (isActive && isDiscovering.get()) {
                delay(1500L)
                pruneStaleRooms()
            }
        }
        startNsdDiscovery()
    }

    fun stopDiscovery() {
        if (!isDiscovering.compareAndSet(true, false)) return
        stopNsdDiscovery()
        discoveryJob?.cancel()
        discoveryJob = null
        pruneJob?.cancel()
        pruneJob = null
        try {
            discoveryUdpSocket?.close()
        } catch (_: Throwable) {
        }
        discoveryUdpSocket = null
        releaseMulticastLock()
        _lobbyState.update {
            it.copy(
                isSearching = false,
                statusSymbolCode = if (it.inRoom) it.statusSymbolCode else "IDLE"
            )
        }
    }

    fun createRoom(trackId: TrackId, raceMode: RaceMode, fillAi: Boolean) {
        stopDiscovery()
        leaveRoom()
        scope.launch {
            try {
                acquireMulticastLock()
                val tcpSrv = ServerSocket(0)
                val udpSock = DatagramSocket(0).apply { broadcast = true }
                val code = Random.nextInt(1000, 10000).toString()

                hostServerSocket = tcpSrv
                hostUdpSocket = udpSock
                hostedRoomCode = code
                hostedTrackId = trackId
                hostedRaceMode = raceMode
                hostedFillAi = fillAi
                hostedRaceStarted = false
                localHostReady = false
                isHosting = true
                isClientConnected = false

                broadcastHostRoomState()

                hostAcceptJob = scope.launch { runHostTcpAccept(tcpSrv) }
                hostUdpRecvJob = scope.launch { runHostUdpRelay(udpSock) }
                hostBeaconJob = scope.launch {
                    runHostBeaconLoop(code, tcpSrv.localPort, udpSock.localPort)
                }
                registerNsdService(code, tcpSrv.localPort, udpSock.localPort, trackId, raceMode, 1)
            } catch (_: Throwable) {
                leaveRoom()
                _lobbyState.update { it.copy(statusSymbolCode = "LAN_ERR") }
            }
        }
    }

    fun joinRoom(room: DiscoveredLanRoom) {
        if (!NetworkSecurityValidator.isPrivateLanIpv4(room.hostIp)) {
            _lobbyState.update { it.copy(isSearching = false, statusSymbolCode = "LAN_ERR") }
            return
        }
        leaveRoom()
        stopDiscovery()
        _lobbyState.update {
            it.copy(
                connectionMode = ConnectionMode.OFFLINE,
                isSearching = true,
                statusSymbolCode = "LAN_JOIN"
            )
        }

        scope.launch {
            try {
                val tcp = Socket()
                tcp.connect(InetSocketAddress(room.hostIp, room.tcpPort), 4000)
                tcp.tcpNoDelay = true
                val writer = PrintWriter(OutputStreamWriter(tcp.getOutputStream(), StandardCharsets.UTF_8), true)
                val udp = DatagramSocket(0)

                clientTcpSocket = tcp
                clientWriter = writer
                clientUdpSocket = udp
                remoteHostUdpAddress = InetSocketAddress(room.hostIp, room.udpPort)
                isClientConnected = true
                isHosting = false

                val req = NetworkProtocol.encodeLanJoinReqJson(
                    LanJoinRequest(
                        playerId = localPlayerId,
                        badge = localBadge,
                        carId = localCarId,
                        paintArgb = localPaintArgb,
                        underglowArgb = localUnderglowArgb,
                        udpPort = udp.localPort
                    )
                )
                writer.println(req)

                clientUdpJob = scope.launch { runClientUdpReceiver(udp) }
                clientPingJob = scope.launch { runClientPingLoop() }
                clientTcpJob = scope.launch { runClientTcpReader(tcp, room.hostIp) }
            } catch (_: Throwable) {
                leaveRoom()
                _lobbyState.update { it.copy(isSearching = false, statusSymbolCode = "LAN_ERR") }
            }
        }
    }

    fun updateRoomSettings(trackId: TrackId, raceMode: RaceMode, fillAi: Boolean) {
        if (!isHosting || hostedRaceStarted) return
        hostedTrackId = trackId
        hostedRaceMode = raceMode
        hostedFillAi = fillAi
        broadcastHostRoomState()
    }

    fun toggleReady() {
        if (isHosting) {
            localHostReady = !localHostReady
            broadcastHostRoomState()
        } else if (isClientConnected) {
            sendClientTcpLine(NetworkProtocol.encodeLanToggleReadyJson(localPlayerId))
        }
    }

    fun requestStartRace() {
        if (!isHosting || hostedRaceStarted) return
        hostedRaceStarted = true
        hostBeaconJob?.cancel()
        hostBeaconJob = null
        unregisterNsdService()

        val gridPlayers = buildHostGridPlayers()
        val startPkt = LanRaceStart(
            roomCode = hostedRoomCode,
            trackId = hostedTrackId,
            raceMode = hostedRaceMode,
            fillAi = hostedFillAi,
            countdownSec = 3,
            players = gridPlayers
        )
        val encoded = NetworkProtocol.encodeLanRaceStartJson(startPkt)
        broadcastHostTcpLine(encoded)

        _lobbyState.update {
            it.copy(
                connectionMode = ConnectionMode.OFFLINE,
                isConnected = true,
                isSearching = false,
                inRoom = true,
                roomCode = hostedRoomCode,
                isHost = true,
                trackId = hostedTrackId,
                raceMode = hostedRaceMode,
                fillWithAi = hostedFillAi,
                raceStartingCountdown = 3,
                raceStarted = true,
                players = gridPlayers,
                statusSymbolCode = "RACING"
            )
        }
    }

    fun sendLocalRacerState(state: RacerState) {
        if (!isHosting && !isClientConnected) return
        val now = System.currentTimeMillis()
        val prev = lastTelemetrySentMs.get()
        if (now - prev < TELEMETRY_INTERVAL_MS) return
        if (!lastTelemetrySentMs.compareAndSet(prev, now)) return

        val bytes = NetworkProtocol.encodeRacerStateUdpBinary(state, now)
        scope.launch {
            if (isHosting) {
                val sock = hostUdpSocket ?: return@launch
                for (peer in hostPeers.values) {
                    val addr = peer.udpAddress ?: continue
                    try {
                        sock.send(DatagramPacket(bytes, bytes.size, addr))
                    } catch (_: Throwable) {
                    }
                }
            } else if (isClientConnected) {
                val sock = clientUdpSocket ?: return@launch
                val addr = remoteHostUdpAddress ?: return@launch
                try {
                    sock.send(DatagramPacket(bytes, bytes.size, addr))
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun sendHostAiRacerStates(aiStates: List<RacerState>) {
        if (!isHosting || aiStates.isEmpty() || hostPeers.isEmpty()) return
        val now = System.currentTimeMillis()
        val prev = lastAiTelemetrySentMs.get()
        if (now - prev < AI_TELEMETRY_INTERVAL_MS) return
        if (!lastAiTelemetrySentMs.compareAndSet(prev, now)) return

        val packets = aiStates.map { ai ->
            NetworkProtocol.encodeRacerStateUdpBinary(
                ai.copy(isPlayer = false, isRemoteHuman = false, isAi = true),
                now
            )
        }
        scope.launch {
            val sock = hostUdpSocket ?: return@launch
            for (peer in hostPeers.values) {
                val addr = peer.udpAddress ?: continue
                for (bytes in packets) {
                    try {
                        sock.send(DatagramPacket(bytes, bytes.size, addr))
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    fun sendTakedown(victimId: String) {
        if (!isHosting && !isClientConnected) return
        val msg = NetworkProtocol.encodeLanTakedownJson(TakedownPacket(localPlayerId, victimId))
        if (isHosting) {
            broadcastHostTcpLine(msg)
        } else {
            sendClientTcpLine(msg)
        }
    }

    fun sendRaceFinish(timeMs: Long) {
        if (!isHosting && !isClientConnected) return
        val msg = NetworkProtocol.encodeLanFinishJson(FinishPacket(localPlayerId, timeMs))
        if (isHosting) {
            broadcastHostTcpLine(msg)
        } else {
            sendClientTcpLine(msg)
        }
    }

    fun leaveRoom() {
        val wasClient = isClientConnected
        val writerToClose = clientWriter
        val tcpToClose = clientTcpSocket
        val leaveLine = if (wasClient) NetworkProtocol.encodeLanLeaveJson(localPlayerId) else null

        isHosting = false
        isClientConnected = false
        hostedRaceStarted = false
        hostedRoomCode = ""
        remoteHostUdpAddress = null
        clientTcpSocket = null
        clientWriter = null

        unregisterNsdService()
        hostBeaconJob?.cancel(); hostBeaconJob = null
        hostAcceptJob?.cancel(); hostAcceptJob = null
        hostUdpRecvJob?.cancel(); hostUdpRecvJob = null

        for (peer in hostPeers.values) {
            try { peer.tcpSocket.close() } catch (_: Throwable) {}
        }
        hostPeers.clear()

        try { hostServerSocket?.close() } catch (_: Throwable) {}
        hostServerSocket = null
        try { hostUdpSocket?.close() } catch (_: Throwable) {}
        hostUdpSocket = null

        clientPingJob?.cancel(); clientPingJob = null
        clientTcpJob?.cancel(); clientTcpJob = null
        clientUdpJob?.cancel(); clientUdpJob = null
        if (leaveLine != null && (writerToClose != null || tcpToClose != null)) {
            scope.launch {
                try {
                    writerToClose?.println(leaveLine)
                    writerToClose?.flush()
                } catch (_: Throwable) {
                } finally {
                    try { tcpToClose?.close() } catch (_: Throwable) {}
                }
            }
        } else {
            try { tcpToClose?.close() } catch (_: Throwable) {}
        }
        try { clientUdpSocket?.close() } catch (_: Throwable) {}
        clientUdpSocket = null

        if (!isDiscovering.get()) {
            releaseMulticastLock()
        }

        _lobbyState.update {
            it.copy(
                connectionMode = ConnectionMode.OFFLINE,
                isConnected = false,
                isSearching = isDiscovering.get(),
                inRoom = false,
                roomCode = "",
                isHost = false,
                raceStartingCountdown = -1,
                raceStarted = false,
                players = emptyList(),
                pingMs = -1,
                statusSymbolCode = if (isDiscovering.get()) "LAN_SCAN" else "IDLE"
            )
        }
    }

    fun release() {
        stopDiscovery()
        leaveRoom()
        scope.cancel()
    }

    // -------------------------------------------------------------------------
    // Internal Host & Client Loops
    // -------------------------------------------------------------------------

    private fun buildHostPlayersList(): List<LobbyPlayer> {
        val list = ArrayList<LobbyPlayer>(hostPeers.size + 1)
        list.add(
            LobbyPlayer(
                id = localPlayerId,
                badge = localBadge,
                carId = localCarId,
                paintArgb = localPaintArgb,
                underglowArgb = localUnderglowArgb,
                slotIndex = 0,
                isHost = true,
                isReady = localHostReady,
                isLocal = true,
                isAi = false
            )
        )
        for (peer in hostPeers.values.sortedBy { it.slotIndex }) {
            list.add(
                LobbyPlayer(
                    id = peer.id,
                    badge = peer.badge,
                    carId = peer.carId,
                    paintArgb = peer.paintArgb,
                    underglowArgb = peer.underglowArgb,
                    slotIndex = peer.slotIndex,
                    isHost = false,
                    isReady = peer.isReady,
                    isLocal = false,
                    isAi = false
                )
            )
        }
        return list.sortedBy { it.slotIndex }
    }

    private fun buildHostGridPlayers(): List<LobbyPlayer> {
        val humans = buildHostPlayersList().mapIndexed { idx, p ->
            p.copy(slotIndex = idx, isReady = true)
        }
        val grid = ArrayList<LobbyPlayer>(MAX_PLAYERS)
        grid.addAll(humans)
        if (hostedFillAi) {
            var aiNum = 1
            for (slot in humans.size until MAX_PLAYERS) {
                val car = SupercarId.entries[(slot + 2) % SupercarId.entries.size]
                grid.add(
                    LobbyPlayer(
                        id = "lan_ai_$aiNum",
                        badge = "BOT-$aiNum",
                        carId = car,
                        paintArgb = 0xFF00E5FF.toInt(),
                        underglowArgb = 0xFF00F0FF.toInt(),
                        slotIndex = slot,
                        isHost = false,
                        isReady = true,
                        isLocal = false,
                        isAi = true
                    )
                )
                aiNum++
            }
        }
        return grid
    }

    private fun broadcastHostRoomState() {
        val players = buildHostPlayersList()
        val snap = LanRoomSnapshot(
            roomCode = hostedRoomCode,
            hostId = localPlayerId,
            trackId = hostedTrackId,
            raceMode = hostedRaceMode,
            fillAi = hostedFillAi,
            raceStarted = hostedRaceStarted,
            players = players
        )
        broadcastHostTcpLine(NetworkProtocol.encodeLanRoomStateJson(snap))
        _lobbyState.update {
            it.copy(
                connectionMode = ConnectionMode.OFFLINE,
                isConnected = true,
                isSearching = false,
                inRoom = true,
                roomCode = hostedRoomCode,
                isHost = true,
                trackId = hostedTrackId,
                raceMode = hostedRaceMode,
                fillWithAi = hostedFillAi,
                raceStarted = hostedRaceStarted,
                players = players,
                pingMs = 0,
                statusSymbolCode = if (hostedRaceStarted) "RACING" else "IN_ROOM"
            )
        }
    }

    private fun broadcastHostTcpLine(line: String, excludeId: String? = null) {
        scope.launch {
            for (peer in hostPeers.values) {
                if (peer.id == excludeId) continue
                try {
                    peer.writer.println(line)
                } catch (_: Throwable) {
                }
            }
        }
    }

    private suspend fun runHostTcpAccept(serverSocket: ServerSocket) {
        while (scope.isActive && isHosting && !serverSocket.isClosed) {
            try {
                val clientSock = serverSocket.accept()
                clientSock.tcpNoDelay = true
                scope.launch { handleHostPeerConnection(clientSock) }
            } catch (_: Throwable) {
                if (!isHosting || serverSocket.isClosed) break
            }
        }
    }

    private suspend fun handleHostPeerConnection(socket: Socket) {
        var registeredPeer: HostPeer? = null
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
            val writer = PrintWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)

            while (scope.isActive && isHosting && !socket.isClosed) {
                val line = readBoundedLine(reader) ?: break
                if (line.isBlank()) continue
                val obj = try {
                    JSONObject(line)
                } catch (_: Throwable) {
                    continue
                }
                when (obj.optString("type")) {
                    LanMessageType.JOIN_REQ -> {
                        val req = NetworkProtocol.decodeLanJoinReqJson(line) ?: continue
                        var ack: LanJoinAck
                        synchronized(hostLock) {
                            val usedSlots = hostPeers.values.map { it.slotIndex }.toSet() + 0
                            val freeSlot = (1 until MAX_PLAYERS).firstOrNull { it !in usedSlots }
                            if (hostedRaceStarted || freeSlot == null) {
                                ack = LanJoinAck(
                                    accepted = false,
                                    roomCode = hostedRoomCode,
                                    assignedSlot = -1,
                                    hostUdpPort = hostUdpSocket?.localPort ?: 0,
                                    reason = if (hostedRaceStarted) "RACE_IN_PROGRESS" else "ROOM_FULL"
                                )
                            } else {
                                val udpAddr = if (req.udpPort > 0) {
                                    InetSocketAddress(socket.inetAddress, req.udpPort)
                                } else {
                                    null
                                }
                                val peer = HostPeer(
                                    id = req.playerId,
                                    badge = req.badge,
                                    carId = req.carId,
                                    paintArgb = req.paintArgb,
                                    underglowArgb = req.underglowArgb,
                                    slotIndex = freeSlot,
                                    isReady = false,
                                    tcpSocket = socket,
                                    writer = writer,
                                    udpAddress = udpAddr
                                )
                                hostPeers[peer.id] = peer
                                registeredPeer = peer
                                ack = LanJoinAck(
                                    accepted = true,
                                    roomCode = hostedRoomCode,
                                    assignedSlot = freeSlot,
                                    hostUdpPort = hostUdpSocket?.localPort ?: 0
                                )
                            }
                        }
                        writer.println(NetworkProtocol.encodeLanJoinAckJson(ack))
                        if (!ack.accepted) break
                        broadcastHostRoomState()
                    }

                    LanMessageType.UPDATE_CAR -> {
                        val peer = registeredPeer ?: continue
                        peer.badge = obj.optString("badge", peer.badge)
                        peer.carId = NetworkProtocol.parseCarId(obj.optString("carId"), peer.carId)
                        peer.paintArgb = obj.optLong("paintArgb", peer.paintArgb.toLong()).toInt()
                        peer.underglowArgb = obj.optLong("underglowArgb", peer.underglowArgb.toLong()).toInt()
                        broadcastHostRoomState()
                    }

                    LanMessageType.TOGGLE_READY -> {
                        val peer = registeredPeer ?: continue
                        peer.isReady = if (obj.has("ready")) obj.optBoolean("ready", !peer.isReady) else !peer.isReady
                        broadcastHostRoomState()
                    }

                    LanMessageType.TAKEDOWN -> {
                        val pkt = NetworkProtocol.decodeLanTakedownJson(line) ?: continue
                        if (pkt.attackerId != localPlayerId) {
                            takedownQueue.offer(pkt.attackerId to pkt.victimId)
                        }
                        broadcastHostTcpLine(line, excludeId = pkt.attackerId)
                    }

                    LanMessageType.FINISH -> {
                        val pkt = NetworkProtocol.decodeLanFinishJson(line) ?: continue
                        broadcastHostTcpLine(line, excludeId = pkt.playerId)
                    }

                    LanMessageType.PING -> {
                        val ct = obj.optLong("clientTime", System.currentTimeMillis())
                        writer.println(NetworkProtocol.encodeLanPongJson(ct, System.currentTimeMillis()))
                    }

                    LanMessageType.LEAVE -> break
                }
            }
        } catch (_: Throwable) {
        } finally {
            registeredPeer?.let { peer ->
                hostPeers.remove(peer.id)
                if (isHosting) broadcastHostRoomState()
            }
            try { socket.close() } catch (_: Throwable) {}
        }
    }

    private suspend fun runHostUdpRelay(udpSocket: DatagramSocket) {
        val buf = ByteArray(2048)
        while (scope.isActive && isHosting && !udpSocket.isClosed) {
            try {
                val packet = DatagramPacket(buf, buf.size)
                udpSocket.receive(packet)
                val state = NetworkProtocol.decodeUdpRacerState(packet.data, packet.length) ?: continue
                if (state.id == localPlayerId) continue

                hostPeers[state.id]?.let { peer ->
                    peer.udpAddress = InetSocketAddress(packet.address, packet.port)
                }

                val normalized = state.copy(isPlayer = false, isRemoteHuman = !state.isAi)
                onRemoteRacerState(normalized)

                val relayData = packet.data.copyOf(packet.length)
                for (other in hostPeers.values) {
                    if (other.id == state.id) continue
                    val addr = other.udpAddress ?: continue
                    try {
                        udpSocket.send(DatagramPacket(relayData, relayData.size, addr))
                    } catch (_: Throwable) {
                    }
                }
            } catch (_: Throwable) {
                if (!isHosting || udpSocket.isClosed) break
            }
        }
    }

    private suspend fun runHostBeaconLoop(code: String, tcpPort: Int, udpPort: Int) {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply { broadcast = true }
            while (scope.isActive && isHosting && !hostedRaceStarted) {
                val localIp = resolveLocalWifiIpv4() ?: "0.0.0.0"
                val beacon = LanBeaconPayload(
                    roomId = code,
                    hostIp = localIp,
                    tcpPort = tcpPort,
                    udpPort = udpPort,
                    trackId = hostedTrackId,
                    raceMode = hostedRaceMode,
                    playerCount = (1 + hostPeers.size).coerceAtMost(MAX_PLAYERS),
                    maxPlayers = MAX_PLAYERS
                )
                val payload = NetworkProtocol.encodeLanBeaconJson(beacon).toByteArray(StandardCharsets.UTF_8)
                for (bcast in resolveBroadcastAddresses()) {
                    try {
                        socket.send(DatagramPacket(payload, payload.size, bcast, DISCOVERY_UDP_PORT))
                    } catch (_: Throwable) {
                    }
                }
                delay(BEACON_INTERVAL_MS)
            }
        } catch (_: Throwable) {
        } finally {
            try { socket?.close() } catch (_: Throwable) {}
        }
    }

    private fun sendClientTcpLine(line: String) {
        scope.launch {
            try {
                clientWriter?.println(line)
            } catch (_: Throwable) {
            }
        }
    }

    private suspend fun runClientPingLoop() {
        while (scope.isActive && isClientConnected) {
            sendClientTcpLine(NetworkProtocol.encodeLanPingJson(System.currentTimeMillis()))
            delay(2000L)
        }
    }

    private suspend fun runClientTcpReader(socket: Socket, hostIp: String) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
            while (scope.isActive && isClientConnected && !socket.isClosed) {
                val line = readBoundedLine(reader) ?: break
                if (line.isBlank()) continue
                val obj = try {
                    JSONObject(line)
                } catch (_: Throwable) {
                    continue
                }
                when (obj.optString("type")) {
                    LanMessageType.JOIN_ACK -> {
                        val ack = NetworkProtocol.decodeLanJoinAckJson(line) ?: continue
                        if (!ack.accepted) {
                            val code = ack.reason.ifBlank { "LAN_REFUSED" }
                            leaveRoom()
                            _lobbyState.update { it.copy(statusSymbolCode = code) }
                            return
                        }
                        if (ack.hostUdpPort > 0) {
                            remoteHostUdpAddress = InetSocketAddress(hostIp, ack.hostUdpPort)
                        }
                    }

                    LanMessageType.ROOM_STATE -> {
                        val snap = NetworkProtocol.decodeLanRoomStateJson(line, localPlayerId) ?: continue
                        _lobbyState.update {
                            it.copy(
                                connectionMode = ConnectionMode.OFFLINE,
                                isConnected = true,
                                isSearching = false,
                                inRoom = true,
                                roomCode = snap.roomCode,
                                isHost = snap.hostId == localPlayerId,
                                trackId = snap.trackId,
                                raceMode = snap.raceMode,
                                fillWithAi = snap.fillAi,
                                raceStarted = snap.raceStarted,
                                players = snap.players,
                                statusSymbolCode = if (snap.raceStarted) "RACING" else "IN_ROOM"
                            )
                        }
                    }

                    LanMessageType.RACE_START -> {
                        val start = NetworkProtocol.decodeLanRaceStartJson(line, localPlayerId) ?: continue
                        _lobbyState.update {
                            it.copy(
                                connectionMode = ConnectionMode.OFFLINE,
                                isConnected = true,
                                isSearching = false,
                                inRoom = true,
                                roomCode = start.roomCode,
                                trackId = start.trackId,
                                raceMode = start.raceMode,
                                fillWithAi = start.fillAi,
                                raceStartingCountdown = start.countdownSec,
                                raceStarted = true,
                                players = start.players,
                                statusSymbolCode = "RACING"
                            )
                        }
                    }

                    LanMessageType.TAKEDOWN -> {
                        val pkt = NetworkProtocol.decodeLanTakedownJson(line) ?: continue
                        if (pkt.attackerId != localPlayerId) {
                            takedownQueue.offer(pkt.attackerId to pkt.victimId)
                        }
                    }

                    LanMessageType.PONG -> {
                        val clientTime = obj.optLong("clientTime", 0L)
                        if (clientTime > 0L) {
                            val rtt = (System.currentTimeMillis() - clientTime).toInt().coerceIn(1, 9999)
                            _lobbyState.update { it.copy(pingMs = rtt) }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        } finally {
            if (isClientConnected) {
                leaveRoom()
            }
        }
    }

    private suspend fun runClientUdpReceiver(udpSocket: DatagramSocket) {
        val buf = ByteArray(2048)
        while (scope.isActive && isClientConnected && !udpSocket.isClosed) {
            try {
                val packet = DatagramPacket(buf, buf.size)
                udpSocket.receive(packet)
                val state = NetworkProtocol.decodeUdpRacerState(packet.data, packet.length) ?: continue
                if (state.id == localPlayerId) continue
                onRemoteRacerState(state.copy(isPlayer = false, isRemoteHuman = !state.isAi))
            } catch (_: Throwable) {
                if (!isClientConnected || udpSocket.isClosed) break
            }
        }
    }

    private suspend fun runUdpDiscoveryListener() {
        var sock: DatagramSocket? = null
        try {
            sock = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 1000
                bind(InetSocketAddress(DISCOVERY_UDP_PORT))
            }
            discoveryUdpSocket = sock
            val buf = ByteArray(2048)
            while (scope.isActive && isDiscovering.get() && !sock.isClosed) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    sock.receive(packet)
                    val json = String(packet.data, 0, packet.length, StandardCharsets.UTF_8)
                    val senderIp = packet.address?.hostAddress ?: ""
                    val beacon = NetworkProtocol.decodeLanBeaconJson(json, senderIp) ?: continue
                    if (isHosting && beacon.roomId == hostedRoomCode) continue
                    if (!NetworkSecurityValidator.isPrivateLanIpv4(beacon.hostIp)) continue

                    val room = DiscoveredLanRoom(
                        roomId = beacon.roomId,
                        hostIp = beacon.hostIp,
                        tcpPort = beacon.tcpPort,
                        udpPort = beacon.udpPort,
                        trackId = beacon.trackId,
                        raceMode = beacon.raceMode,
                        playerCount = beacon.playerCount,
                        maxPlayers = beacon.maxPlayers
                    )
                    discoveredMap[room.roomId] = DiscoveredEntry(room, System.currentTimeMillis())
                    publishDiscoveredRooms()
                } catch (_: SocketTimeoutException) {
                    // Normal timeout to allow cancellation check
                }
            }
        } catch (_: Throwable) {
            // Port may be unavailable in headless tests; NSD still works if present
        } finally {
            try { sock?.close() } catch (_: Throwable) {}
            if (discoveryUdpSocket === sock) discoveryUdpSocket = null
        }
    }

    private fun pruneStaleRooms() {
        val now = System.currentTimeMillis()
        var changed = false
        val iter = discoveredMap.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (now - entry.value.lastSeenMs > ROOM_TTL_MS) {
                iter.remove()
                changed = true
            }
        }
        if (changed) publishDiscoveredRooms()
    }

    private fun publishDiscoveredRooms() {
        val list = discoveredMap.values
            .map { it.room }
            .sortedBy { it.roomId }
        _lobbyState.update { it.copy(discoveredLanRooms = list) }
    }

    // -------------------------------------------------------------------------
    // Android NsdManager & WifiManager.MulticastLock Helpers
    // -------------------------------------------------------------------------

    private fun registerNsdService(
        roomCode: String,
        tcpPort: Int,
        udpPort: Int,
        trackId: TrackId,
        raceMode: RaceMode,
        playerCount: Int
    ) {
        val mgr = nsdManager ?: return
        unregisterNsdService()
        try {
            val info = NsdServiceInfo().apply {
                serviceName = "NitroApex_$roomCode"
                serviceType = NSD_SERVICE_TYPE
                port = tcpPort
                setAttribute("roomId", roomCode)
                setAttribute("udpPort", udpPort.toString())
                setAttribute("trackId", trackId.name)
                setAttribute("raceMode", raceMode.name)
                setAttribute("playerCount", playerCount.toString())
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            }
            nsdRegistrationListener = listener
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Throwable) {
        }
    }

    private fun unregisterNsdService() {
        val mgr = nsdManager ?: return
        val listener = nsdRegistrationListener ?: return
        nsdRegistrationListener = null
        try {
            mgr.unregisterService(listener)
        } catch (_: Throwable) {
        }
    }

    private fun startNsdDiscovery() {
        val mgr = nsdManager ?: return
        stopNsdDiscovery()
        try {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    stopNsdDiscovery()
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    if (!serviceInfo.serviceType.contains("_nitroapex._tcp")) return
                    if (isHosting && serviceInfo.serviceName.endsWith("_$hostedRoomCode")) return
                    if (!nsdResolving.compareAndSet(false, true)) return
                    try {
                        @Suppress("DEPRECATION")
                        mgr.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                                nsdResolving.set(false)
                            }

                            override fun onServiceResolved(resolved: NsdServiceInfo) {
                                nsdResolving.set(false)
                                @Suppress("DEPRECATION")
                                val hostIp = resolved.host?.hostAddress ?: return
                                if (!NetworkSecurityValidator.isPrivateLanIpv4(hostIp)) return
                                val attrs = resolved.attributes
                                val roomId = attrs["roomId"]?.let { String(it, StandardCharsets.UTF_8) }
                                    ?: resolved.serviceName.removePrefix("NitroApex_")
                                if (isHosting && roomId == hostedRoomCode) return
                                val udpPort = attrs["udpPort"]
                                    ?.let { String(it, StandardCharsets.UTF_8).toIntOrNull() }
                                    ?: resolved.port
                                val track = NetworkProtocol.parseTrackId(
                                    attrs["trackId"]?.let { String(it, StandardCharsets.UTF_8) }
                                )
                                val mode = NetworkProtocol.parseRaceMode(
                                    attrs["raceMode"]?.let { String(it, StandardCharsets.UTF_8) }
                                )
                                val pCount = attrs["playerCount"]
                                    ?.let { String(it, StandardCharsets.UTF_8).toIntOrNull() }
                                    ?: 1

                                val room = DiscoveredLanRoom(
                                    roomId = roomId,
                                    hostIp = hostIp,
                                    tcpPort = resolved.port,
                                    udpPort = udpPort,
                                    trackId = track,
                                    raceMode = mode,
                                    playerCount = pCount.coerceIn(1, MAX_PLAYERS),
                                    maxPlayers = MAX_PLAYERS
                                )
                                discoveredMap[room.roomId] = DiscoveredEntry(room, System.currentTimeMillis())
                                publishDiscoveredRooms()
                            }
                        })
                    } catch (_: Throwable) {
                        nsdResolving.set(false)
                    }
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                    val roomId = serviceInfo.serviceName.removePrefix("NitroApex_")
                    if (discoveredMap.remove(roomId) != null) {
                        publishDiscoveredRooms()
                    }
                }
            }
            nsdDiscoveryListener = listener
            mgr.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Throwable) {
        }
    }

    private fun stopNsdDiscovery() {
        val mgr = nsdManager ?: return
        val listener = nsdDiscoveryListener ?: return
        nsdDiscoveryListener = null
        try {
            mgr.stopServiceDiscovery(listener)
        } catch (_: Throwable) {
        }
    }

    private fun acquireMulticastLock() {
        try {
            if (multicastLock == null) {
                val wifi = context?.applicationContext?.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                multicastLock = wifi?.createMulticastLock("nitroapex_lan_discovery")?.apply {
                    setReferenceCounted(false)
                }
            }
            multicastLock?.let { lock ->
                if (!lock.isHeld) lock.acquire()
            }
        } catch (_: Throwable) {
        }
    }

    private fun releaseMulticastLock() {
        try {
            multicastLock?.let { lock ->
                if (lock.isHeld) lock.release()
            }
        } catch (_: Throwable) {
        }
    }

    private fun resolveLocalWifiIpv4(): String? {
        return try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (iface in ifaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        return addr.hostAddress
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun resolveBroadcastAddresses(): List<InetAddress> {
        val out = LinkedHashSet<InetAddress>()
        try {
            out.add(InetAddress.getByName("255.255.255.255"))
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces != null && ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                for (ia in iface.interfaceAddresses) {
                    ia.broadcast?.let { out.add(it) }
                }
            }
        } catch (_: Throwable) {
        }
        return out.toList()
    }

    private fun readBoundedLine(reader: BufferedReader, maxChars: Int = 8192): String? {
        val sb = StringBuilder()
        while (true) {
            val chInt = reader.read()
            if (chInt == -1) {
                return if (sb.isEmpty()) null else sb.toString()
            }
            val ch = chInt.toChar()
            if (ch == '\n') return sb.toString()
            if (ch == '\r') continue
            if (sb.length < maxChars) {
                sb.append(ch)
            } else {
                throw java.io.IOException("Line exceeded $maxChars chars")
            }
        }
    }
}
