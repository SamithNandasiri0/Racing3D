package com.nitroapex.racing3d.network

import com.nitroapex.racing3d.core.DiffuserStyle
import com.nitroapex.racing3d.core.GhostFrame
import com.nitroapex.racing3d.core.LeaderboardEntry
import com.nitroapex.racing3d.core.LightKitStyle
import com.nitroapex.racing3d.core.LobbyPlayer
import com.nitroapex.racing3d.core.MathUtil
import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.RacerResultRow
import com.nitroapex.racing3d.core.RacerState
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.TrackId
import com.nitroapex.racing3d.core.Vec3
import com.nitroapex.racing3d.core.WheelStyle
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import kotlin.math.exp

object LanMessageType {
    const val DISCOVER_BEACON = "DISCOVER_BEACON"
    const val JOIN_REQ = "JOIN_REQ"
    const val JOIN_ACK = "JOIN_ACK"
    const val ROOM_STATE = "ROOM_STATE"
    const val RACE_START = "RACE_START"
    const val RACER_STATE = "RACER_STATE"
    const val TAKEDOWN = "TAKEDOWN"
    const val FINISH = "FINISH"
    const val UPDATE_CAR = "UPDATE_CAR"
    const val UPDATE_ROOM = "UPDATE_ROOM"
    const val TOGGLE_READY = "TOGGLE_READY"
    const val LEAVE = "LEAVE"
    const val PING = "PING"
    const val PONG = "PONG"
}

data class OnlineHealthStatus(
    val ok: Boolean,
    val playersOnline: Int,
    val activeRooms: Int,
    val serverTime: Long
)

data class DailyChallenge(
    val trackId: TrackId,
    val targetTimeMs: Long,
    val bonusCredits: Int,
    val dayKey: String
)

data class LanBeaconPayload(
    val roomId: String,
    val hostIp: String,
    val tcpPort: Int,
    val udpPort: Int,
    val trackId: TrackId,
    val raceMode: RaceMode,
    val playerCount: Int,
    val maxPlayers: Int = 6
)

data class LanJoinRequest(
    val playerId: String,
    val badge: String,
    val carId: SupercarId,
    val paintArgb: Int,
    val underglowArgb: Int,
    val udpPort: Int
)

data class LanJoinAck(
    val accepted: Boolean,
    val roomCode: String,
    val assignedSlot: Int,
    val hostUdpPort: Int,
    val reason: String = ""
)

data class LanRoomSnapshot(
    val roomCode: String,
    val hostId: String,
    val trackId: TrackId,
    val raceMode: RaceMode,
    val fillAi: Boolean,
    val raceStarted: Boolean,
    val players: List<LobbyPlayer>
)

data class LanRaceStart(
    val roomCode: String,
    val trackId: TrackId,
    val raceMode: RaceMode,
    val fillAi: Boolean,
    val countdownSec: Int,
    val players: List<LobbyPlayer>
)

data class TakedownPacket(
    val attackerId: String,
    val victimId: String
)

data class FinishPacket(
    val playerId: String,
    val timeMs: Long
)

data class OnlineRaceResults(
    val code: String,
    val allFinished: Boolean,
    val standings: List<RacerResultRow>
)

object NetworkProtocol {

    private const val BINARY_MAGIC_0: Byte = 0x4E // 'N'
    private const val BINARY_MAGIC_1: Byte = 0x52 // 'R'
    private const val BINARY_VERSION: Byte = 1
    private const val BINARY_TYPE_RACER_STATE: Byte = 1

    fun parseTrackId(raw: String?, fallback: TrackId = TrackId.TOKYO_NEON): TrackId =
        if (raw.isNullOrBlank()) fallback else TrackId.entries.firstOrNull { it.name == raw } ?: fallback

    fun parseCarId(raw: String?, fallback: SupercarId = SupercarId.NISSAN_GTR_NISMO): SupercarId =
        if (raw.isNullOrBlank()) fallback else SupercarId.entries.firstOrNull { it.name == raw } ?: fallback

    fun parseRaceMode(raw: String?, fallback: RaceMode = RaceMode.CLASSIC): RaceMode =
        if (raw.isNullOrBlank()) fallback else RaceMode.entries.firstOrNull { it.name == raw } ?: fallback

    fun parseNitroStage(raw: String?, fallback: NitroStage = NitroStage.NONE): NitroStage =
        if (raw.isNullOrBlank()) fallback else NitroStage.entries.firstOrNull { it.name == raw } ?: fallback

    fun parseWheelStyle(raw: String?, fallback: WheelStyle = WheelStyle.TWIN_5_SPOKE): WheelStyle =
        if (raw.isNullOrBlank()) fallback else WheelStyle.entries.firstOrNull { it.name == raw } ?: fallback

    fun parseDiffuserStyle(raw: String?, fallback: DiffuserStyle = DiffuserStyle.STOCK_AERO): DiffuserStyle =
        if (raw.isNullOrBlank()) fallback else DiffuserStyle.entries.firstOrNull { it.name == raw } ?: fallback

    fun parseLightKitStyle(raw: String?, fallback: LightKitStyle = LightKitStyle.XENON_WHITE): LightKitStyle =
        if (raw.isNullOrBlank()) fallback else LightKitStyle.entries.firstOrNull { it.name == raw } ?: fallback

    private fun safeFloat(v: Double, fallback: Float = 0f): Float {
        val f = v.toFloat()
        return if (f.isFinite()) f else fallback
    }

    private fun safeVec3(x: Double, y: Double, z: Double, fallback: Vec3 = Vec3.ZERO): Vec3 {
        val fx = x.toFloat()
        val fy = y.toFloat()
        val fz = z.toFloat()
        return if (fx.isFinite() && fy.isFinite() && fz.isFinite()) Vec3(fx, fy, fz) else fallback
    }

    // -------------------------------------------------------------------------
    // LAN JSON Discovery & Control Codecs
    // -------------------------------------------------------------------------

    fun encodeLanBeaconJson(beacon: LanBeaconPayload): String =
        JSONObject()
            .put("type", LanMessageType.DISCOVER_BEACON)
            .put("roomId", beacon.roomId)
            .put("hostIp", beacon.hostIp)
            .put("tcpPort", beacon.tcpPort)
            .put("udpPort", beacon.udpPort)
            .put("trackId", beacon.trackId.name)
            .put("raceMode", beacon.raceMode.name)
            .put("playerCount", beacon.playerCount)
            .put("maxPlayers", beacon.maxPlayers)
            .toString()

    fun decodeLanBeaconJson(json: String, senderIp: String = ""): LanBeaconPayload? {
        return try {
            val obj = JSONObject(json)
            if (obj.optString("type") != LanMessageType.DISCOVER_BEACON) return null
            val roomId = obj.optString("roomId").trim()
            if (roomId.isEmpty()) return null
            val ipFromJson = obj.optString("hostIp").trim()
            val hostIp = if (ipFromJson.isNotEmpty() && ipFromJson != "0.0.0.0") ipFromJson else senderIp
            val tcpPort = obj.optInt("tcpPort", 0)
            val udpPort = obj.optInt("udpPort", 0)
            if (hostIp.isEmpty() || tcpPort <= 0 || udpPort <= 0) return null
            LanBeaconPayload(
                roomId = roomId,
                hostIp = hostIp,
                tcpPort = tcpPort,
                udpPort = udpPort,
                trackId = parseTrackId(obj.optString("trackId")),
                raceMode = parseRaceMode(obj.optString("raceMode")),
                playerCount = obj.optInt("playerCount", 1).coerceIn(1, 6),
                maxPlayers = obj.optInt("maxPlayers", 6).coerceIn(1, 6)
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun encodeLanJoinReqJson(req: LanJoinRequest): String =
        JSONObject()
            .put("type", LanMessageType.JOIN_REQ)
            .put("playerId", req.playerId)
            .put("badge", req.badge)
            .put("carId", req.carId.name)
            .put("paintArgb", req.paintArgb)
            .put("underglowArgb", req.underglowArgb)
            .put("udpPort", req.udpPort)
            .toString()

    fun decodeLanJoinReqJson(json: String): LanJoinRequest? {
        return try {
            val obj = JSONObject(json)
            if (obj.optString("type") != LanMessageType.JOIN_REQ) return null
            val playerId = obj.optString("playerId").trim()
            if (playerId.isEmpty()) return null
            LanJoinRequest(
                playerId = playerId,
                badge = obj.optString("badge", "RACER").ifBlank { "RACER" },
                carId = parseCarId(obj.optString("carId")),
                paintArgb = obj.optLong("paintArgb", 0xFF00E5FFL).toInt(),
                underglowArgb = obj.optLong("underglowArgb", 0xFF00F0FFL).toInt(),
                udpPort = obj.optInt("udpPort", 0)
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun encodeLanJoinAckJson(ack: LanJoinAck): String =
        JSONObject()
            .put("type", LanMessageType.JOIN_ACK)
            .put("accepted", ack.accepted)
            .put("roomCode", ack.roomCode)
            .put("assignedSlot", ack.assignedSlot)
            .put("hostUdpPort", ack.hostUdpPort)
            .put("reason", ack.reason)
            .toString()

    fun decodeLanJoinAckJson(json: String): LanJoinAck? {
        return try {
            val obj = JSONObject(json)
            if (obj.optString("type") != LanMessageType.JOIN_ACK) return null
            LanJoinAck(
                accepted = obj.optBoolean("accepted", false),
                roomCode = obj.optString("roomCode", ""),
                assignedSlot = obj.optInt("assignedSlot", -1),
                hostUdpPort = obj.optInt("hostUdpPort", 0),
                reason = obj.optString("reason", "")
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun encodeLobbyPlayersArray(players: List<LobbyPlayer>): JSONArray {
        val arr = JSONArray()
        for (p in players) {
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("badge", p.badge)
                    .put("carId", p.carId.name)
                    .put("paintArgb", p.paintArgb)
                    .put("underglowArgb", p.underglowArgb)
                    .put("slotIndex", p.slotIndex)
                    .put("isHost", p.isHost)
                    .put("isReady", p.isReady)
                    .put("isAi", p.isAi)
            )
        }
        return arr
    }

    fun decodeLobbyPlayers(arr: JSONArray?, localPlayerId: String): List<LobbyPlayer> {
        if (arr == null) return emptyList()
        val list = ArrayList<LobbyPlayer>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id").trim()
            if (id.isEmpty()) continue
            val isAi = o.optBoolean("isAi", false)
            list.add(
                LobbyPlayer(
                    id = id,
                    badge = o.optString("badge", "RACER"),
                    carId = parseCarId(o.optString("carId")),
                    paintArgb = o.optLong("paintArgb", 0xFF00E5FFL).toInt(),
                    underglowArgb = o.optLong("underglowArgb", 0xFF00F0FFL).toInt(),
                    slotIndex = o.optInt("slotIndex", i),
                    isHost = o.optBoolean("isHost", false),
                    isReady = o.optBoolean("isReady", false),
                    isLocal = !isAi && id == localPlayerId,
                    isAi = isAi
                )
            )
        }
        return list.sortedBy { it.slotIndex }
    }

    fun encodeLanRoomStateJson(room: LanRoomSnapshot): String =
        JSONObject()
            .put("type", LanMessageType.ROOM_STATE)
            .put("code", room.roomCode)
            .put("hostId", room.hostId)
            .put("trackId", room.trackId.name)
            .put("raceMode", room.raceMode.name)
            .put("fillAi", room.fillAi)
            .put("raceStarted", room.raceStarted)
            .put("players", encodeLobbyPlayersArray(room.players))
            .toString()

    fun decodeLanRoomStateJson(json: String, localPlayerId: String = ""): LanRoomSnapshot? {
        return try {
            val obj = JSONObject(json)
            if (obj.optString("type") != LanMessageType.ROOM_STATE) return null
            decodeRoomSnapshotObject(obj, localPlayerId)
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeRoomSnapshotObject(obj: JSONObject, localPlayerId: String): LanRoomSnapshot? {
        val code = obj.optString("code", obj.optString("roomCode", "")).trim()
        if (code.isEmpty()) return null
        return LanRoomSnapshot(
            roomCode = code,
            hostId = obj.optString("hostId", ""),
            trackId = parseTrackId(obj.optString("trackId")),
            raceMode = parseRaceMode(obj.optString("raceMode")),
            fillAi = obj.optBoolean("fillAi", true),
            raceStarted = obj.optBoolean("raceStarted", false),
            players = decodeLobbyPlayers(obj.optJSONArray("players"), localPlayerId)
        )
    }

    fun encodeLanRaceStartJson(start: LanRaceStart): String =
        JSONObject()
            .put("type", LanMessageType.RACE_START)
            .put("code", start.roomCode)
            .put("trackId", start.trackId.name)
            .put("raceMode", start.raceMode.name)
            .put("fillAi", start.fillAi)
            .put("countdownSec", start.countdownSec)
            .put("players", encodeLobbyPlayersArray(start.players))
            .toString()

    fun decodeLanRaceStartJson(json: String, localPlayerId: String = ""): LanRaceStart? {
        return try {
            val obj = JSONObject(json)
            if (obj.optString("type") != LanMessageType.RACE_START) return null
            LanRaceStart(
                roomCode = obj.optString("code", obj.optString("roomCode", "")),
                trackId = parseTrackId(obj.optString("trackId")),
                raceMode = parseRaceMode(obj.optString("raceMode")),
                fillAi = obj.optBoolean("fillAi", true),
                countdownSec = obj.optInt("countdownSec", 3),
                players = decodeLobbyPlayers(obj.optJSONArray("players"), localPlayerId)
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun encodeLanTakedownJson(pkt: TakedownPacket): String =
        JSONObject()
            .put("type", LanMessageType.TAKEDOWN)
            .put("attackerId", pkt.attackerId)
            .put("victimId", pkt.victimId)
            .toString()

    fun decodeLanTakedownJson(json: String): TakedownPacket? {
        return try {
            val obj = JSONObject(json)
            if (obj.optString("type") != LanMessageType.TAKEDOWN) return null
            val attackerId = obj.optString("attackerId").trim()
            val victimId = obj.optString("victimId").trim()
            if (attackerId.isEmpty() || victimId.isEmpty()) return null
            TakedownPacket(attackerId, victimId)
        } catch (_: Throwable) {
            null
        }
    }

    fun encodeLanFinishJson(pkt: FinishPacket): String =
        JSONObject()
            .put("type", LanMessageType.FINISH)
            .put("playerId", pkt.playerId)
            .put("timeMs", pkt.timeMs)
            .toString()

    fun decodeLanFinishJson(json: String): FinishPacket? {
        return try {
            val obj = JSONObject(json)
            if (obj.optString("type") != LanMessageType.FINISH) return null
            val playerId = obj.optString("playerId").trim()
            if (playerId.isEmpty()) return null
            FinishPacket(playerId, obj.optLong("timeMs", 0L).coerceAtLeast(0L))
        } catch (_: Throwable) {
            null
        }
    }

    fun encodeLanUpdateCarJson(
        playerId: String,
        badge: String,
        carId: SupercarId,
        paintArgb: Int,
        underglowArgb: Int
    ): String =
        JSONObject()
            .put("type", LanMessageType.UPDATE_CAR)
            .put("playerId", playerId)
            .put("badge", badge)
            .put("carId", carId.name)
            .put("paintArgb", paintArgb)
            .put("underglowArgb", underglowArgb)
            .toString()

    fun encodeLanToggleReadyJson(playerId: String, ready: Boolean? = null): String {
        val obj = JSONObject()
            .put("type", LanMessageType.TOGGLE_READY)
            .put("playerId", playerId)
        if (ready != null) obj.put("ready", ready)
        return obj.toString()
    }

    fun encodeLanLeaveJson(playerId: String): String =
        JSONObject()
            .put("type", LanMessageType.LEAVE)
            .put("playerId", playerId)
            .toString()

    fun encodeLanPingJson(clientTime: Long): String =
        JSONObject()
            .put("type", LanMessageType.PING)
            .put("clientTime", clientTime)
            .toString()

    fun encodeLanPongJson(clientTime: Long, serverTime: Long): String =
        JSONObject()
            .put("type", LanMessageType.PONG)
            .put("clientTime", clientTime)
            .put("serverTime", serverTime)
            .toString()

    // -------------------------------------------------------------------------
    // RacerState JSON Codec (used for WebSocket relay & JSON LAN fallback)
    // -------------------------------------------------------------------------

    fun encodeRacerStateJson(state: RacerState): JSONObject =
        JSONObject()
            .put("id", state.id)
            .put("badge", state.badge)
            .put("carId", state.carId.name)
            .put("paintArgb", state.paintArgb)
            .put("underglowArgb", state.underglowArgb)
            .put("isPlayer", state.isPlayer)
            .put("isRemoteHuman", state.isRemoteHuman)
            .put("isGhost", state.isGhost)
            .put("isAi", state.isAi)
            .put("x", state.position.x.toDouble())
            .put("y", state.position.y.toDouble())
            .put("z", state.position.z.toDouble())
            .put("vx", state.velocity.x.toDouble())
            .put("vy", state.velocity.y.toDouble())
            .put("vz", state.velocity.z.toDouble())
            .put("fx", state.forward.x.toDouble())
            .put("fy", state.forward.y.toDouble())
            .put("fz", state.forward.z.toDouble())
            .put("ux", state.up.x.toDouble())
            .put("uy", state.up.y.toDouble())
            .put("uz", state.up.z.toDouble())
            .put("speedKmh", state.speedKmh.toDouble())
            .put("steerAngleRad", state.steerAngleRad.toDouble())
            .put("wheelSpinRad", state.wheelSpinRad.toDouble())
            .put("chassisPitchRad", state.chassisPitchRad.toDouble())
            .put("chassisRollRad", state.chassisRollRad.toDouble())
            .put("barrelRollRad", state.barrelRollRad.toDouble())
            .put("flatSpinRad", state.flatSpinRad.toDouble())
            .put("spoilerDeploy", state.spoilerDeploy.toDouble())
            .put("brakeLightIntensity", state.brakeLightIntensity.toDouble())
            .put("nitroLevel", state.nitroLevel.toDouble())
            .put("nitroStage", state.nitroStage.name)
            .put("inPerfectNitroZone", state.inPerfectNitroZone)
            .put("isDrifting", state.isDrifting)
            .put("driftAngleRad", state.driftAngleRad.toDouble())
            .put("isAirborne", state.isAirborne)
            .put("isWrecked", state.isWrecked)
            .put("isEliminated", state.isEliminated)
            .put("rank", state.rank)
            .put("lap", state.lap)
            .put("splineDistanceS", state.splineDistanceS.toDouble())
            .put("totalProgressMeters", state.totalProgressMeters.toDouble())
            .put("finishTimeMs", state.finishTimeMs)
            .put("gear", state.gear)
            .put("rpmNormalized", state.rpmNormalized.toDouble())
            .put("takedowns", state.takedowns)
            .put("wheelStyle", state.wheelStyle.name)
            .put("diffuserStyle", state.diffuserStyle.name)
            .put("lightKitStyle", state.lightKitStyle.name)

    fun decodeRacerStateJson(obj: JSONObject, fallbackId: String = ""): RacerState? {
        val id = obj.optString("id", fallbackId).trim()
        if (id.isEmpty()) return null
        val pos = safeVec3(obj.optDouble("x", 0.0), obj.optDouble("y", 0.0), obj.optDouble("z", 0.0))
        val vel = safeVec3(obj.optDouble("vx", 0.0), obj.optDouble("vy", 0.0), obj.optDouble("vz", 0.0))
        val fwd = safeVec3(obj.optDouble("fx", 0.0), obj.optDouble("fy", 0.0), obj.optDouble("fz", -1.0), Vec3.FORWARD)
            .normalized(Vec3.FORWARD)
        val up = safeVec3(obj.optDouble("ux", 0.0), obj.optDouble("uy", 1.0), obj.optDouble("uz", 0.0), Vec3.UP)
            .normalized(Vec3.UP)

        return RacerState(
            id = id,
            badge = obj.optString("badge", "RACER"),
            carId = parseCarId(obj.optString("carId")),
            paintArgb = obj.optLong("paintArgb", 0xFF00E5FFL).toInt(),
            underglowArgb = obj.optLong("underglowArgb", 0xFF00F0FFL).toInt(),
            isPlayer = obj.optBoolean("isPlayer", false),
            isRemoteHuman = obj.optBoolean("isRemoteHuman", false),
            isGhost = obj.optBoolean("isGhost", false),
            isAi = obj.optBoolean("isAi", false),
            position = pos,
            velocity = vel,
            forward = fwd,
            up = up,
            speedKmh = safeFloat(obj.optDouble("speedKmh", 0.0)),
            steerAngleRad = safeFloat(obj.optDouble("steerAngleRad", 0.0)),
            wheelSpinRad = safeFloat(obj.optDouble("wheelSpinRad", 0.0)),
            chassisPitchRad = safeFloat(obj.optDouble("chassisPitchRad", 0.0)),
            chassisRollRad = safeFloat(obj.optDouble("chassisRollRad", 0.0)),
            barrelRollRad = safeFloat(obj.optDouble("barrelRollRad", 0.0)),
            flatSpinRad = safeFloat(obj.optDouble("flatSpinRad", 0.0)),
            spoilerDeploy = safeFloat(obj.optDouble("spoilerDeploy", 0.0)),
            brakeLightIntensity = safeFloat(obj.optDouble("brakeLightIntensity", 0.0)),
            nitroLevel = safeFloat(obj.optDouble("nitroLevel", 0.45)),
            nitroStage = parseNitroStage(obj.optString("nitroStage")),
            inPerfectNitroZone = obj.optBoolean("inPerfectNitroZone", false),
            isDrifting = obj.optBoolean("isDrifting", false),
            driftAngleRad = safeFloat(obj.optDouble("driftAngleRad", 0.0)),
            isAirborne = obj.optBoolean("isAirborne", false),
            isWrecked = obj.optBoolean("isWrecked", false),
            isEliminated = obj.optBoolean("isEliminated", false),
            rank = obj.optInt("rank", 1).coerceIn(1, 6),
            lap = obj.optInt("lap", 1).coerceAtLeast(1),
            splineDistanceS = safeFloat(obj.optDouble("splineDistanceS", 0.0)),
            totalProgressMeters = safeFloat(obj.optDouble("totalProgressMeters", 0.0)),
            finishTimeMs = obj.optLong("finishTimeMs", 0L).coerceAtLeast(0L),
            gear = obj.optInt("gear", 1).coerceIn(1, 8),
            rpmNormalized = safeFloat(obj.optDouble("rpmNormalized", 0.2)),
            takedowns = obj.optInt("takedowns", 0).coerceAtLeast(0),
            wheelStyle = parseWheelStyle(obj.optString("wheelStyle")),
            diffuserStyle = parseDiffuserStyle(obj.optString("diffuserStyle")),
            lightKitStyle = parseLightKitStyle(obj.optString("lightKitStyle"))
        )
    }

    fun encodeRacerStatePacketJson(state: RacerState): String =
        JSONObject()
            .put("type", LanMessageType.RACER_STATE)
            .put("state", encodeRacerStateJson(state))
            .toString()

    fun decodeRacerStatePacketJson(json: String): RacerState? {
        return try {
            val obj = JSONObject(json)
            if (obj.optString("type") != LanMessageType.RACER_STATE) return null
            val stateObj = obj.optJSONObject("state") ?: obj
            decodeRacerStateJson(stateObj)
        } catch (_: Throwable) {
            null
        }
    }

    // -------------------------------------------------------------------------
    // Compact Binary UDP Codec for 25 Hz RACER_STATE Telemetry
    // -------------------------------------------------------------------------

    fun isBinaryPacket(bytes: ByteArray, length: Int = bytes.size): Boolean =
        length >= 4 && bytes[0] == BINARY_MAGIC_0 && bytes[1] == BINARY_MAGIC_1

    fun encodeRacerStateUdpBinary(
        state: RacerState,
        timestampMs: Long = System.currentTimeMillis()
    ): ByteArray {
        val idBytes = state.id.toByteArray(StandardCharsets.UTF_8)
        val badgeBytes = state.badge.toByteArray(StandardCharsets.UTF_8)
        val idLen = idBytes.size.coerceAtMost(64)
        val badgeLen = badgeBytes.size.coerceAtMost(32)

        // Fixed header + scalars + 26 floats = 6 + 1 + idLen + 1 + badgeLen + 5 + 2 + 4 + 4 + 8 + 8 + 26*4
        val totalLen = 39 + idLen + badgeLen + 26 * 4
        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.BIG_ENDIAN)

        buf.put(BINARY_MAGIC_0)
        buf.put(BINARY_MAGIC_1)
        buf.put(BINARY_VERSION)
        buf.put(BINARY_TYPE_RACER_STATE)

        var flags = 0
        if (state.isPlayer) flags = flags or (1 shl 0)
        if (state.isRemoteHuman) flags = flags or (1 shl 1)
        if (state.isGhost) flags = flags or (1 shl 2)
        if (state.isAi) flags = flags or (1 shl 3)
        if (state.inPerfectNitroZone) flags = flags or (1 shl 4)
        if (state.isDrifting) flags = flags or (1 shl 5)
        if (state.isAirborne) flags = flags or (1 shl 6)
        if (state.isWrecked) flags = flags or (1 shl 7)
        buf.put(flags.toByte())

        var flags2 = 0
        if (state.isEliminated) flags2 = flags2 or 1
        flags2 = flags2 or ((state.wheelStyle.ordinal and 0x03) shl 1)
        flags2 = flags2 or ((state.diffuserStyle.ordinal and 0x03) shl 3)
        flags2 = flags2 or ((state.lightKitStyle.ordinal and 0x07) shl 5)
        buf.put(flags2.toByte())

        buf.put(idLen.toByte())
        buf.put(idBytes, 0, idLen)
        buf.put(badgeLen.toByte())
        buf.put(badgeBytes, 0, badgeLen)

        buf.put(state.carId.ordinal.toByte())
        buf.put(state.nitroStage.ordinal.toByte())
        buf.put(state.rank.coerceIn(1, 127).toByte())
        buf.put(state.lap.coerceIn(1, 127).toByte())
        buf.put(state.gear.coerceIn(1, 127).toByte())
        buf.putShort(state.takedowns.coerceIn(0, 32767).toShort())

        buf.putInt(state.paintArgb)
        buf.putInt(state.underglowArgb)
        buf.putLong(state.finishTimeMs)
        buf.putLong(timestampMs)

        buf.putFloat(state.position.x)
        buf.putFloat(state.position.y)
        buf.putFloat(state.position.z)
        buf.putFloat(state.velocity.x)
        buf.putFloat(state.velocity.y)
        buf.putFloat(state.velocity.z)
        buf.putFloat(state.forward.x)
        buf.putFloat(state.forward.y)
        buf.putFloat(state.forward.z)
        buf.putFloat(state.up.x)
        buf.putFloat(state.up.y)
        buf.putFloat(state.up.z)

        buf.putFloat(state.speedKmh)
        buf.putFloat(state.steerAngleRad)
        buf.putFloat(state.wheelSpinRad)
        buf.putFloat(state.chassisPitchRad)
        buf.putFloat(state.chassisRollRad)
        buf.putFloat(state.barrelRollRad)
        buf.putFloat(state.flatSpinRad)
        buf.putFloat(state.spoilerDeploy)
        buf.putFloat(state.brakeLightIntensity)
        buf.putFloat(state.nitroLevel)
        buf.putFloat(state.driftAngleRad)
        buf.putFloat(state.splineDistanceS)
        buf.putFloat(state.totalProgressMeters)
        buf.putFloat(state.rpmNormalized)

        return buf.array()
    }

    fun decodeRacerStateUdpBinary(bytes: ByteArray, length: Int = bytes.size): RacerState? {
        if (length < 144 || !isBinaryPacket(bytes, length)) return null
        return try {
            val buf = ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.BIG_ENDIAN)
            buf.get() // M0
            buf.get() // M1
            val version = buf.get()
            val pktType = buf.get()
            if (version != BINARY_VERSION || pktType != BINARY_TYPE_RACER_STATE) return null

            val flags = buf.get().toInt() and 0xFF
            val flags2 = buf.get().toInt() and 0xFF

            val idLen = buf.get().toInt() and 0xFF
            if (buf.remaining() < idLen + 1) return null
            val idBytes = ByteArray(idLen)
            buf.get(idBytes)
            val id = String(idBytes, StandardCharsets.UTF_8)
            if (id.isEmpty()) return null

            val badgeLen = buf.get().toInt() and 0xFF
            if (buf.remaining() < badgeLen + 31 + 26 * 4) return null
            val badgeBytes = ByteArray(badgeLen)
            buf.get(badgeBytes)
            val badge = String(badgeBytes, StandardCharsets.UTF_8)

            val carOrd = (buf.get().toInt() and 0xFF).coerceIn(0, SupercarId.entries.lastIndex)
            val nitroOrd = (buf.get().toInt() and 0xFF).coerceIn(0, NitroStage.entries.lastIndex)
            val rank = (buf.get().toInt() and 0xFF).coerceIn(1, 6)
            val lap = (buf.get().toInt() and 0xFF).coerceAtLeast(1)
            val gear = (buf.get().toInt() and 0xFF).coerceIn(1, 8)
            val takedowns = buf.getShort().toInt().coerceAtLeast(0)

            val paintArgb = buf.getInt()
            val underglowArgb = buf.getInt()
            val finishTimeMs = buf.getLong().coerceAtLeast(0L)
            buf.getLong() // timestampMs

            val px = buf.getFloat(); val py = buf.getFloat(); val pz = buf.getFloat()
            val vx = buf.getFloat(); val vy = buf.getFloat(); val vz = buf.getFloat()
            val fx = buf.getFloat(); val fy = buf.getFloat(); val fz = buf.getFloat()
            val ux = buf.getFloat(); val uy = buf.getFloat(); val uz = buf.getFloat()

            val speedKmh = buf.getFloat()
            val steerAngleRad = buf.getFloat()
            val wheelSpinRad = buf.getFloat()
            val chassisPitchRad = buf.getFloat()
            val chassisRollRad = buf.getFloat()
            val barrelRollRad = buf.getFloat()
            val flatSpinRad = buf.getFloat()
            val spoilerDeploy = buf.getFloat()
            val brakeLightIntensity = buf.getFloat()
            val nitroLevel = buf.getFloat()
            val driftAngleRad = buf.getFloat()
            val splineDistanceS = buf.getFloat()
            val totalProgressMeters = buf.getFloat()
            val rpmNormalized = buf.getFloat()

            val pos = Vec3(px, py, pz)
            val vel = Vec3(vx, vy, vz)
            val fwd = Vec3(fx, fy, fz).normalized(Vec3.FORWARD)
            val up = Vec3(ux, uy, uz).normalized(Vec3.UP)

            if (!px.isFinite() || !py.isFinite() || !pz.isFinite() || !speedKmh.isFinite()) {
                return null
            }

            RacerState(
                id = id,
                badge = badge,
                carId = SupercarId.entries[carOrd],
                paintArgb = paintArgb,
                underglowArgb = underglowArgb,
                isPlayer = (flags and (1 shl 0)) != 0,
                isRemoteHuman = (flags and (1 shl 1)) != 0,
                isGhost = (flags and (1 shl 2)) != 0,
                isAi = (flags and (1 shl 3)) != 0,
                position = pos,
                velocity = vel,
                forward = fwd,
                up = up,
                speedKmh = speedKmh,
                steerAngleRad = if (steerAngleRad.isFinite()) steerAngleRad else 0f,
                wheelSpinRad = if (wheelSpinRad.isFinite()) wheelSpinRad else 0f,
                chassisPitchRad = if (chassisPitchRad.isFinite()) chassisPitchRad else 0f,
                chassisRollRad = if (chassisRollRad.isFinite()) chassisRollRad else 0f,
                barrelRollRad = if (barrelRollRad.isFinite()) barrelRollRad else 0f,
                flatSpinRad = if (flatSpinRad.isFinite()) flatSpinRad else 0f,
                spoilerDeploy = if (spoilerDeploy.isFinite()) spoilerDeploy else 0f,
                brakeLightIntensity = if (brakeLightIntensity.isFinite()) brakeLightIntensity else 0f,
                nitroLevel = if (nitroLevel.isFinite()) nitroLevel else 0f,
                nitroStage = NitroStage.entries[nitroOrd],
                inPerfectNitroZone = (flags and (1 shl 4)) != 0,
                isDrifting = (flags and (1 shl 5)) != 0,
                driftAngleRad = if (driftAngleRad.isFinite()) driftAngleRad else 0f,
                isAirborne = (flags and (1 shl 6)) != 0,
                isWrecked = (flags and (1 shl 7)) != 0,
                isEliminated = (flags2 and 1) != 0,
                rank = rank,
                lap = lap,
                splineDistanceS = if (splineDistanceS.isFinite()) splineDistanceS else 0f,
                totalProgressMeters = if (totalProgressMeters.isFinite()) totalProgressMeters else 0f,
                finishTimeMs = finishTimeMs,
                gear = gear,
                rpmNormalized = if (rpmNormalized.isFinite()) rpmNormalized else 0.2f,
                takedowns = takedowns,
                wheelStyle = WheelStyle.entries.getOrElse((flags2 shr 1) and 0x03) { WheelStyle.TWIN_5_SPOKE },
                diffuserStyle = DiffuserStyle.entries.getOrElse((flags2 shr 3) and 0x03) { DiffuserStyle.STOCK_AERO },
                lightKitStyle = LightKitStyle.entries.getOrElse((flags2 shr 5) and 0x07) { LightKitStyle.XENON_WHITE }
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeUdpRacerState(bytes: ByteArray, length: Int = bytes.size): RacerState? {
        if (length <= 0) return null
        return if (isBinaryPacket(bytes, length)) {
            decodeRacerStateUdpBinary(bytes, length)
        } else {
            val text = String(bytes, 0, length, StandardCharsets.UTF_8)
            decodeRacerStatePacketJson(text)
        }
    }

    // -------------------------------------------------------------------------
    // Online WebSocket & REST JSON Codecs
    // -------------------------------------------------------------------------

    fun encodeWsHello(
        playerId: String,
        badge: String,
        carId: SupercarId,
        paintArgb: Int,
        underglowArgb: Int
    ): String =
        JSONObject()
            .put("type", "hello")
            .put("playerId", playerId)
            .put("badge", badge)
            .put("carId", carId.name)
            .put("paintArgb", paintArgb)
            .put("underglowArgb", underglowArgb)
            .toString()

    fun encodeWsQuickMatch(
        trackId: TrackId,
        raceMode: RaceMode,
        carId: SupercarId,
        badge: String,
        paintArgb: Int,
        underglowArgb: Int
    ): String =
        JSONObject()
            .put("type", "quick_match")
            .put("trackId", trackId.name)
            .put("raceMode", raceMode.name)
            .put("carId", carId.name)
            .put("badge", badge)
            .put("paintArgb", paintArgb)
            .put("underglowArgb", underglowArgb)
            .toString()

    fun encodeWsCreateRoom(trackId: TrackId, raceMode: RaceMode, fillAi: Boolean): String =
        JSONObject()
            .put("type", "create_room")
            .put("trackId", trackId.name)
            .put("raceMode", raceMode.name)
            .put("fillAi", fillAi)
            .toString()

    fun encodeWsJoinRoom(code: String): String =
        JSONObject()
            .put("type", "join_room")
            .put("code", code.trim())
            .toString()

    fun encodeWsLeaveRoom(): String =
        JSONObject().put("type", "leave_room").toString()

    fun encodeWsUpdateCar(
        carId: SupercarId,
        paintArgb: Int,
        underglowArgb: Int,
        badge: String
    ): String =
        JSONObject()
            .put("type", "update_car")
            .put("carId", carId.name)
            .put("paintArgb", paintArgb)
            .put("underglowArgb", underglowArgb)
            .put("badge", badge)
            .toString()

    fun encodeWsUpdateRoom(trackId: TrackId, raceMode: RaceMode, fillAi: Boolean): String =
        JSONObject()
            .put("type", "update_room")
            .put("trackId", trackId.name)
            .put("raceMode", raceMode.name)
            .put("fillAi", fillAi)
            .toString()

    fun encodeWsToggleReady(ready: Boolean? = null): String {
        val obj = JSONObject().put("type", "toggle_ready")
        if (ready != null) obj.put("ready", ready)
        return obj.toString()
    }

    fun encodeWsStartRace(): String =
        JSONObject().put("type", "start_race").toString()

    fun encodeWsState(state: RacerState): String =
        JSONObject()
            .put("type", "state")
            .put("state", encodeRacerStateJson(state))
            .toString()

    fun encodeWsTakedown(victimId: String): String =
        JSONObject()
            .put("type", "takedown")
            .put("victimId", victimId)
            .toString()

    fun encodeWsFinish(timeMs: Long): String =
        JSONObject()
            .put("type", "finish")
            .put("timeMs", timeMs)
            .toString()

    fun encodeWsPing(clientTime: Long): String =
        JSONObject()
            .put("type", "ping")
            .put("clientTime", clientTime)
            .toString()

    fun decodeOnlineRaceResults(obj: JSONObject, localPlayerId: String): OnlineRaceResults? {
        val arr = obj.optJSONArray("standings") ?: return null
        val rows = ArrayList<RacerResultRow>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val id = s.optString("id")
            val isAi = s.optBoolean("isAi", false)
            rows.add(
                RacerResultRow(
                    rank = s.optInt("rank", i + 1),
                    id = id,
                    badge = s.optString("badge", "RACER"),
                    carId = parseCarId(s.optString("carId")),
                    isPlayer = !isAi && id == localPlayerId,
                    isRemoteHuman = !isAi && id != localPlayerId,
                    timeMs = s.optLong("timeMs", 0L),
                    eliminated = s.optBoolean("eliminated", false)
                )
            )
        }
        return OnlineRaceResults(
            code = obj.optString("code", ""),
            allFinished = obj.optBoolean("allFinished", false),
            standings = rows
        )
    }

    fun decodeHealthResponse(json: String): OnlineHealthStatus? {
        return try {
            val obj = JSONObject(json)
            OnlineHealthStatus(
                ok = obj.optBoolean("ok", false),
                playersOnline = obj.optInt("playersOnline", 0),
                activeRooms = obj.optInt("activeRooms", 0),
                serverTime = obj.optLong("serverTime", 0L)
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeLeaderboardResponse(json: String): List<LeaderboardEntry> {
        return try {
            val obj = JSONObject(json)
            val arr = obj.optJSONArray("entries") ?: return emptyList()
            val entries = ArrayList<LeaderboardEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                entries.add(
                    LeaderboardEntry(
                        rank = item.optInt("rank", i + 1),
                        badge = item.optString("badge", "RACER"),
                        carId = parseCarId(item.optString("carId")),
                        timeMs = item.optLong("timeMs", 0L)
                    )
                )
            }
            entries
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun decodeGhostResponse(json: String): List<GhostFrame> {
        return try {
            val obj = JSONObject(json)
            val arr = obj.optJSONArray("frames") ?: return emptyList()
            val frames = ArrayList<GhostFrame>(arr.length())
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                val frame = GhostFrame(
                    timeMs = f.optLong("timeMs", 0L),
                    x = safeFloat(f.optDouble("x", 0.0)),
                    y = safeFloat(f.optDouble("y", 0.0)),
                    z = safeFloat(f.optDouble("z", 0.0)),
                    fx = safeFloat(f.optDouble("fx", 0.0), 0f),
                    fy = safeFloat(f.optDouble("fy", 0.0), 0f),
                    fz = safeFloat(f.optDouble("fz", -1.0), -1f),
                    ux = safeFloat(f.optDouble("ux", 0.0), 0f),
                    uy = safeFloat(f.optDouble("uy", 1.0), 1f),
                    uz = safeFloat(f.optDouble("uz", 0.0), 0f)
                )
                frames.add(frame)
            }
            frames
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun encodeScoreSubmissionBody(
        badge: String,
        carId: SupercarId,
        timeMs: Long,
        ghostFrames: List<GhostFrame>
    ): String {
        val framesArr = JSONArray()
        for (f in ghostFrames) {
            framesArr.put(
                JSONObject()
                    .put("timeMs", f.timeMs)
                    .put("x", f.x.toDouble())
                    .put("y", f.y.toDouble())
                    .put("z", f.z.toDouble())
                    .put("fx", f.fx.toDouble())
                    .put("fy", f.fy.toDouble())
                    .put("fz", f.fz.toDouble())
                    .put("ux", f.ux.toDouble())
                    .put("uy", f.uy.toDouble())
                    .put("uz", f.uz.toDouble())
            )
        }
        return JSONObject()
            .put("badge", badge)
            .put("carId", carId.name)
            .put("timeMs", timeMs)
            .put("ghostFrames", framesArr)
            .toString()
    }

    fun decodeScoreSubmissionRank(json: String): Int {
        return try {
            val obj = JSONObject(json)
            obj.optInt("rank", -1)
        } catch (_: Throwable) {
            -1
        }
    }

    fun decodeDailyChallengeResponse(json: String): DailyChallenge? {
        return try {
            val obj = JSONObject(json)
            val trackRaw = obj.optString("trackId")
            val dayKey = obj.optString("dayKey")
            if (trackRaw.isEmpty() || dayKey.isEmpty()) return null
            DailyChallenge(
                trackId = parseTrackId(trackRaw),
                targetTimeMs = obj.optLong("targetTimeMs", 0L),
                bonusCredits = obj.optInt("bonusCredits", 0),
                dayKey = dayKey
            )
        } catch (_: Throwable) {
            null
        }
    }
}

/**
 * Dead-reckoning + smooth exponential blending across 20-25 Hz network jitter.
 * Thread-safe so network receive threads can push updates while the 60 Hz render/sync loop steps.
 */
class RemoteRacerInterpolator(
    private val positionBlendRate: Float = 14f,
    private val scalarBlendRate: Float = 16f,
    private val maxExtrapolationMs: Long = 250L,
    private val snapThresholdMeters: Float = 75f
) {
    private data class Entry(
        var latestState: RacerState,
        var receivedAtMs: Long,
        var displayState: RacerState
    )

    private val lock = Any()
    private val entries = LinkedHashMap<String, Entry>()

    fun pushRemoteState(state: RacerState, nowMs: Long = System.currentTimeMillis()) {
        if (!state.position.x.isFinite() || !state.position.y.isFinite() || !state.position.z.isFinite()) {
            return
        }
        val normalized = state.copy(
            isPlayer = false,
            isRemoteHuman = !state.isAi && !state.isGhost,
            forward = state.forward.normalized(Vec3.FORWARD),
            up = state.up.normalized(Vec3.UP)
        )
        synchronized(lock) {
            val existing = entries[normalized.id]
            if (existing == null) {
                entries[normalized.id] = Entry(
                    latestState = normalized,
                    receivedAtMs = nowMs,
                    displayState = normalized
                )
            } else {
                val prevWasWrecked = existing.latestState.isWrecked
                existing.latestState = normalized
                existing.receivedAtMs = nowMs
                val transitionedToWreck = normalized.isWrecked && !prevWasWrecked
                if (transitionedToWreck ||
                    existing.displayState.position.distanceTo(normalized.position) > snapThresholdMeters
                ) {
                    existing.displayState = normalized
                }
            }
        }
    }

    fun removeRacer(id: String) {
        synchronized(lock) {
            entries.remove(id)
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
        }
    }

    fun step(dt: Float, nowMs: Long = System.currentTimeMillis()): Map<String, RacerState> {
        val clampedDt = dt.coerceIn(0f, 0.1f)
        val posAlpha = if (clampedDt <= 0f) 0f else (1f - exp(-positionBlendRate * clampedDt)).coerceIn(0f, 1f)
        val rotAlpha = if (clampedDt <= 0f) 0f else (1f - exp(-scalarBlendRate * clampedDt)).coerceIn(0f, 1f)

        synchronized(lock) {
            if (entries.isEmpty()) return emptyMap()
            val out = LinkedHashMap<String, RacerState>(entries.size)
            for ((id, entry) in entries) {
                val target = entry.latestState
                val cur = entry.displayState

                val ageMs = (nowMs - entry.receivedAtMs).coerceIn(0L, maxExtrapolationMs)
                val extrapSec = ageMs / 1000f
                val shouldExtrapolate = !target.isWrecked && !target.isEliminated && target.finishTimeMs == 0L
                val deadReckonedPos = if (shouldExtrapolate) {
                    target.position + target.velocity * extrapSec
                } else {
                    target.position
                }

                val blendedPos = if (posAlpha > 0f) cur.position.lerp(deadReckonedPos, posAlpha) else cur.position
                val blendedVel = if (posAlpha > 0f) cur.velocity.lerp(target.velocity, posAlpha) else cur.velocity
                val blendedFwd = if (rotAlpha > 0f) {
                    cur.forward.lerp(target.forward, rotAlpha).normalized(target.forward)
                } else {
                    cur.forward
                }
                val blendedUp = if (rotAlpha > 0f) {
                    cur.up.lerp(target.up, rotAlpha).normalized(target.up)
                } else {
                    cur.up
                }

                val speedKmh = MathUtil.lerp(cur.speedKmh, target.speedKmh, rotAlpha)
                val wheelSpinAdvance = (speedKmh / 3.6f) / 0.36f * clampedDt

                val next = target.copy(
                    position = blendedPos,
                    velocity = blendedVel,
                    forward = blendedFwd,
                    up = blendedUp,
                    speedKmh = speedKmh,
                    steerAngleRad = MathUtil.lerpAngleRad(cur.steerAngleRad, target.steerAngleRad, rotAlpha),
                    wheelSpinRad = (cur.wheelSpinRad + wheelSpinAdvance) % MathUtil.TWO_PI_F,
                    chassisPitchRad = MathUtil.lerpAngleRad(cur.chassisPitchRad, target.chassisPitchRad, rotAlpha),
                    chassisRollRad = MathUtil.lerpAngleRad(cur.chassisRollRad, target.chassisRollRad, rotAlpha),
                    barrelRollRad = MathUtil.lerpAngleRad(cur.barrelRollRad, target.barrelRollRad, rotAlpha),
                    flatSpinRad = MathUtil.lerpAngleRad(cur.flatSpinRad, target.flatSpinRad, rotAlpha),
                    spoilerDeploy = MathUtil.lerp(cur.spoilerDeploy, target.spoilerDeploy, rotAlpha),
                    brakeLightIntensity = MathUtil.lerp(cur.brakeLightIntensity, target.brakeLightIntensity, rotAlpha),
                    nitroLevel = MathUtil.lerp(cur.nitroLevel, target.nitroLevel, rotAlpha),
                    driftAngleRad = MathUtil.lerpAngleRad(cur.driftAngleRad, target.driftAngleRad, rotAlpha),
                    splineDistanceS = if (kotlin.math.abs(target.splineDistanceS - cur.splineDistanceS) > 250f) {
                        target.splineDistanceS
                    } else {
                        MathUtil.lerp(cur.splineDistanceS, target.splineDistanceS, posAlpha)
                    },
                    totalProgressMeters = MathUtil.lerp(cur.totalProgressMeters, target.totalProgressMeters, posAlpha),
                    rpmNormalized = MathUtil.lerp(cur.rpmNormalized, target.rpmNormalized, rotAlpha)
                )
                entry.displayState = next
                out[id] = next
            }
            return out
        }
    }

    fun getSnapshot(): Map<String, RacerState> {
        synchronized(lock) {
            if (entries.isEmpty()) return emptyMap()
            val out = LinkedHashMap<String, RacerState>(entries.size)
            for ((id, entry) in entries) {
                out[id] = entry.displayState
            }
            return out
        }
    }
}
