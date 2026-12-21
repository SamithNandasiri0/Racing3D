package com.nitroapex.racing3d.network

import com.nitroapex.racing3d.core.DiffuserStyle
import com.nitroapex.racing3d.core.GhostFrame
import com.nitroapex.racing3d.core.LightKitStyle
import com.nitroapex.racing3d.core.LobbyPlayer
import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.RacerState
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.TrackId
import com.nitroapex.racing3d.core.Vec3
import com.nitroapex.racing3d.core.WheelStyle
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiplayerProtocolTest {

    @Test
    fun lanBeaconRoundTripAndSenderIpFallback() {
        val beacon = LanBeaconPayload(
            roomId = "4829",
            hostIp = "192.168.1.44",
            tcpPort = 41234,
            udpPort = 41235,
            trackId = TrackId.ICELAND_VOLCANO,
            raceMode = RaceMode.ELIMINATION,
            playerCount = 3,
            maxPlayers = 6
        )
        val encoded = NetworkProtocol.encodeLanBeaconJson(beacon)
        val decoded = NetworkProtocol.decodeLanBeaconJson(encoded)
        assertNotNull(decoded)
        assertEquals(beacon, decoded)

        // When hostIp in JSON is 0.0.0.0, senderIp from DatagramPacket is used
        val zeroIpBeacon = NetworkProtocol.encodeLanBeaconJson(beacon.copy(hostIp = "0.0.0.0"))
        val fallbackDecoded = NetworkProtocol.decodeLanBeaconJson(zeroIpBeacon, senderIp = "192.168.43.1")
        assertNotNull(fallbackDecoded)
        assertEquals("192.168.43.1", fallbackDecoded?.hostIp)
    }

    @Test
    fun lanControlPacketsRoundTrip() {
        val joinReq = LanJoinRequest(
            playerId = "p_99",
            badge = "VIPER",
            carId = SupercarId.KOENIGSEGG_JESKO,
            paintArgb = 0xFFE100FF.toInt(),
            underglowArgb = 0xFF00FF87.toInt(),
            udpPort = 50500
        )
        val decodedReq = NetworkProtocol.decodeLanJoinReqJson(NetworkProtocol.encodeLanJoinReqJson(joinReq))
        assertEquals(joinReq, decodedReq)

        val joinAck = LanJoinAck(
            accepted = true,
            roomCode = "7712",
            assignedSlot = 2,
            hostUdpPort = 51001,
            reason = ""
        )
        val decodedAck = NetworkProtocol.decodeLanJoinAckJson(NetworkProtocol.encodeLanJoinAckJson(joinAck))
        assertEquals(joinAck, decodedAck)

        val players = listOf(
            LobbyPlayer(
                id = "host_1",
                badge = "APEX",
                carId = SupercarId.BUGATTI_CHIRON_SS,
                paintArgb = 0xFF2962FF.toInt(),
                underglowArgb = 0xFF00F0FF.toInt(),
                slotIndex = 0,
                isHost = true,
                isReady = true,
                isLocal = false,
                isAi = false
            ),
            LobbyPlayer(
                id = "p_99",
                badge = "VIPER",
                carId = SupercarId.KOENIGSEGG_JESKO,
                paintArgb = 0xFFE100FF.toInt(),
                underglowArgb = 0xFF00FF87.toInt(),
                slotIndex = 1,
                isHost = false,
                isReady = true,
                isLocal = true,
                isAi = false
            )
        )
        val roomSnap = LanRoomSnapshot(
            roomCode = "7712",
            hostId = "host_1",
            trackId = TrackId.MONACO_HARBOR,
            raceMode = RaceMode.CLASSIC,
            fillAi = true,
            raceStarted = false,
            players = players
        )
        val decodedRoom = NetworkProtocol.decodeLanRoomStateJson(
            NetworkProtocol.encodeLanRoomStateJson(roomSnap),
            localPlayerId = "p_99"
        )
        assertEquals(roomSnap, decodedRoom)

        val raceStart = LanRaceStart(
            roomCode = "7712",
            trackId = TrackId.MONACO_HARBOR,
            raceMode = RaceMode.CLASSIC,
            fillAi = true,
            countdownSec = 3,
            players = players
        )
        val decodedStart = NetworkProtocol.decodeLanRaceStartJson(
            NetworkProtocol.encodeLanRaceStartJson(raceStart),
            localPlayerId = "p_99"
        )
        assertEquals(raceStart, decodedStart)

        val td = TakedownPacket("host_1", "p_99")
        assertEquals(td, NetworkProtocol.decodeLanTakedownJson(NetworkProtocol.encodeLanTakedownJson(td)))

        val fin = FinishPacket("p_99", 84210L)
        assertEquals(fin, NetworkProtocol.decodeLanFinishJson(NetworkProtocol.encodeLanFinishJson(fin)))
    }

    @Test
    fun racerStateBinaryUdpAndJsonRoundTrip() {
        val sample = RacerState(
            id = "racer_7",
            badge = "NOVA",
            carId = SupercarId.ASTON_MARTIN_VALKYRIE,
            paintArgb = 0xFFFF1E42.toInt(),
            underglowArgb = 0xFFFFAA00.toInt(),
            isPlayer = true,
            isRemoteHuman = false,
            isGhost = false,
            isAi = false,
            position = Vec3(142.5f, 12.75f, -310.25f),
            velocity = Vec3(45.2f, 1.5f, -68.4f),
            forward = Vec3(0.6f, 0f, -0.8f).normalized(),
            up = Vec3(0f, 1f, 0f),
            speedKmh = 398.6f,
            steerAngleRad = -0.24f,
            wheelSpinRad = 4.15f,
            chassisPitchRad = 0.05f,
            chassisRollRad = -0.09f,
            barrelRollRad = 2.1f,
            flatSpinRad = 1.4f,
            spoilerDeploy = 0.92f,
            brakeLightIntensity = 0.15f,
            nitroLevel = 0.88f,
            nitroStage = NitroStage.SHOCKWAVE,
            inPerfectNitroZone = true,
            isDrifting = true,
            driftAngleRad = 0.42f,
            isAirborne = true,
            isWrecked = false,
            isEliminated = false,
            rank = 2,
            lap = 2,
            splineDistanceS = 1480.25f,
            totalProgressMeters = 3320.5f,
            finishTimeMs = 59420L,
            gear = 7,
            rpmNormalized = 0.94f,
            takedowns = 3
        )

        // Binary UDP round-trip
        val udpBytes = NetworkProtocol.encodeRacerStateUdpBinary(sample, timestampMs = 123456L)
        assertTrue(NetworkProtocol.isBinaryPacket(udpBytes))
        val decodedBin = NetworkProtocol.decodeUdpRacerState(udpBytes)
        assertNotNull(decodedBin)
        requireNotNull(decodedBin)
        assertEquals(sample.id, decodedBin.id)
        assertEquals(sample.badge, decodedBin.badge)
        assertEquals(sample.carId, decodedBin.carId)
        assertEquals(sample.paintArgb, decodedBin.paintArgb)
        assertEquals(sample.underglowArgb, decodedBin.underglowArgb)
        assertEquals(sample.nitroStage, decodedBin.nitroStage)
        assertEquals(sample.inPerfectNitroZone, decodedBin.inPerfectNitroZone)
        assertEquals(sample.isDrifting, decodedBin.isDrifting)
        assertEquals(sample.isAirborne, decodedBin.isAirborne)
        assertEquals(sample.rank, decodedBin.rank)
        assertEquals(sample.lap, decodedBin.lap)
        assertEquals(sample.gear, decodedBin.gear)
        assertEquals(sample.takedowns, decodedBin.takedowns)
        assertEquals(sample.finishTimeMs, decodedBin.finishTimeMs)
        assertEquals(sample.position.x, decodedBin.position.x, 1e-4f)
        assertEquals(sample.position.z, decodedBin.position.z, 1e-4f)
        assertEquals(sample.speedKmh, decodedBin.speedKmh, 1e-3f)
        assertEquals(sample.barrelRollRad, decodedBin.barrelRollRad, 1e-4f)

        // JSON packet round-trip + decodeUdpRacerState auto-detection
        val jsonPacket = NetworkProtocol.encodeRacerStatePacketJson(sample)
        val decodedJson = NetworkProtocol.decodeUdpRacerState(jsonPacket.toByteArray(Charsets.UTF_8))
        assertNotNull(decodedJson)
        assertEquals(sample.id, decodedJson?.id)
        assertEquals(sample.speedKmh, decodedJson?.speedKmh ?: 0f, 1e-3f)
        assertEquals(sample.nitroStage, decodedJson?.nitroStage)
    }

    @Test
    fun onlineRestAndWebSocketCodecsRoundTrip() {
        val healthJson = """{"ok":true,"playersOnline":12,"activeRooms":3,"serverTime":1700000000000}"""
        val health = NetworkProtocol.decodeHealthResponse(healthJson)
        assertNotNull(health)
        assertTrue(health!!.ok)
        assertEquals(12, health.playersOnline)
        assertEquals(3, health.activeRooms)

        val lbJson = """{"entries":[{"rank":1,"badge":"RYU","carId":"KOENIGSEGG_JESKO","timeMs":54280}]}"""
        val lb = NetworkProtocol.decodeLeaderboardResponse(lbJson)
        assertEquals(1, lb.size)
        assertEquals("RYU", lb[0].badge)
        assertEquals(SupercarId.KOENIGSEGG_JESKO, lb[0].carId)
        assertEquals(54280L, lb[0].timeMs)

        val frames = listOf(
            GhostFrame(100L, 1f, 2f, 3f, 0f, 0f, -1f, 0f, 1f, 0f)
        )
        val submitBody = NetworkProtocol.encodeScoreSubmissionBody("ACE", SupercarId.FERRARI_SF90, 51200L, frames)
        val parsedSubmit = JSONObject(submitBody)
        assertEquals("ACE", parsedSubmit.getString("badge"))
        assertEquals("FERRARI_SF90", parsedSubmit.getString("carId"))
        assertEquals(51200L, parsedSubmit.getLong("timeMs"))
        assertEquals(1, parsedSubmit.getJSONArray("ghostFrames").length())
        assertEquals(2, NetworkProtocol.decodeScoreSubmissionRank("""{"rank":2,"entries":[]}"""))

        val ghostResp = NetworkProtocol.decodeGhostResponse("""{"frames":${parsedSubmit.getJSONArray("ghostFrames")}}""")
        assertEquals(1, ghostResp.size)
        assertEquals(3f, ghostResp[0].z, 1e-4f)

        val daily = NetworkProtocol.decodeDailyChallengeResponse(
            """{"trackId":"TOKYO_NEON","targetTimeMs":58000,"bonusCredits":6000,"dayKey":"2026-12-16"}"""
        )
        assertNotNull(daily)
        assertEquals(TrackId.TOKYO_NEON, daily?.trackId)
        assertEquals(6000, daily?.bonusCredits)

        val wsState = JSONObject(
            NetworkProtocol.encodeWsState(
                RacerState(
                    id = "p_1",
                    badge = "P1",
                    carId = SupercarId.MCLAREN_P1_GTR,
                    paintArgb = 0xFF00E5FF.toInt(),
                    underglowArgb = 0xFF00F0FF.toInt(),
                    isPlayer = true,
                    speedKmh = 310f
                )
            )
        )
        assertEquals("state", wsState.getString("type"))
        val decodedInner = NetworkProtocol.decodeRacerStateJson(wsState.getJSONObject("state"))
        assertEquals(310f, decodedInner?.speedKmh ?: 0f, 1e-3f)
    }

    @Test
    fun remoteRacerInterpolatorDeadReckonsAndSmoothlyConverges() {
        val interpolator = RemoteRacerInterpolator()
        val t0 = 10_000L

        val initial = RacerState(
            id = "remote_1",
            badge = "R1",
            carId = SupercarId.FERRARI_SF90,
            paintArgb = 0xFFFF1E42.toInt(),
            underglowArgb = 0xFFFF006E.toInt(),
            isPlayer = true,
            position = Vec3(0f, 0f, 0f),
            velocity = Vec3(0f, 0f, -50f), // moving 50 m/s along -Z
            forward = Vec3(0f, 0f, -1f),
            up = Vec3(0f, 1f, 0f),
            speedKmh = 180f,
            nitroLevel = 0.5f
        )

        interpolator.pushRemoteState(initial, nowMs = t0)
        val snap0 = interpolator.getSnapshot()["remote_1"]
        assertNotNull(snap0)
        assertFalse(snap0!!.isPlayer)
        assertTrue(snap0.isRemoteHuman)
        assertEquals(0f, snap0.position.z, 1e-4f)

        // Advance 100ms without new packet -> dead-reckoning targets z = -5.0f, smoothly moving toward it
        var cur = snap0
        for (i in 1..6) {
            val map = interpolator.step(dt = 1f / 60f, nowMs = t0 + i * 16L)
            cur = map["remote_1"]!!
        }
        assertTrue("Expected car to dead-reckon forward along -Z, was ${cur.position.z}", cur.position.z < -1.0f)
        assertTrue("Expected smooth dead-reckoning within bounds, was ${cur.position.z}", cur.position.z > -6.0f)
        assertTrue(cur.position.z.isFinite())

        // Extrapolation caps at 250ms (50 m/s * 0.25s = -12.5m), even after 2 seconds of packet loss
        var afterDrop = cur
        for (i in 1..30) {
            afterDrop = interpolator.step(dt = 0.05f, nowMs = t0 + 2000L)["remote_1"]!!
        }
        assertEquals(-12.5f, afterDrop.position.z, 0.5f)

        // Wrecked racer must NOT extrapolate further
        interpolator.pushRemoteState(
            initial.copy(position = Vec3(0f, 0f, -20f), velocity = Vec3(0f, 0f, -50f), isWrecked = true),
            nowMs = t0 + 3000L
        )
        val wreckedStep = interpolator.step(dt = 0.05f, nowMs = t0 + 3200L)["remote_1"]!!
        assertEquals(-20f, wreckedStep.position.z, 0.5f)

        // Teleport snap guard (> 75m snaps directly)
        interpolator.pushRemoteState(
            initial.copy(position = Vec3(500f, 0f, -500f)),
            nowMs = t0 + 4000L
        )
        val snapped = interpolator.getSnapshot()["remote_1"]!!
        assertEquals(500f, snapped.position.x, 1e-3f)

        interpolator.removeRacer("remote_1")
        assertNull(interpolator.getSnapshot()["remote_1"])
    }

    @Test
    fun hostAiBinaryPacketAndLapWrapInterpolationPreservesFlags() {
        val aiSample = RacerState(
            id = "lan_ai_2",
            badge = "BOT-2",
            carId = SupercarId.MCLAREN_P1_GTR,
            paintArgb = 0xFFFF9E00.toInt(),
            underglowArgb = 0xFF00F0FF.toInt(),
            isPlayer = false,
            isRemoteHuman = false,
            isGhost = false,
            isAi = true,
            position = Vec3(12f, 0f, -20f),
            velocity = Vec3(0f, 0f, -60f),
            forward = Vec3(0f, 0f, -1f),
            up = Vec3(0f, 1f, 0f),
            speedKmh = 216f,
            splineDistanceS = 1990f,
            totalProgressMeters = 2060f
        )

        val encoded = NetworkProtocol.encodeRacerStateUdpBinary(aiSample, timestampMs = 5000L)
        val decoded = NetworkProtocol.decodeUdpRacerState(encoded)
        assertNotNull(decoded)
        requireNotNull(decoded)
        assertEquals("lan_ai_2", decoded.id)
        assertTrue(decoded.isAi)
        assertFalse(decoded.isRemoteHuman)
        assertFalse(decoded.isPlayer)

        val interpolator = RemoteRacerInterpolator()
        interpolator.pushRemoteState(decoded, nowMs = 10_000L)
        interpolator.pushRemoteState(
            decoded.copy(splineDistanceS = 8f, totalProgressMeters = 2078f, lap = 2),
            nowMs = 10_100L
        )
        val stepped = interpolator.step(dt = 0.016f, nowMs = 10_100L)["lan_ai_2"]
        assertNotNull(stepped)
        requireNotNull(stepped)
        assertTrue(stepped.isAi)
        assertFalse(stepped.isRemoteHuman)
        assertEquals(8f, stepped.splineDistanceS, 1e-3f)
    }

    @Test
    fun customizationStylesRoundTripAcrossBinaryUdpAndJsonCodecs() {
        for (wheel in WheelStyle.entries) {
            for (diffuser in DiffuserStyle.entries) {
                for (lightKit in LightKitStyle.entries) {
                    val sample = RacerState(
                        id = "custom_racer",
                        badge = "APEX7",
                        carId = SupercarId.KOENIGSEGG_JESKO,
                        paintArgb = 0xFFFFC933.toInt(),
                        underglowArgb = lightKit.underglowArgb,
                        isPlayer = false,
                        isRemoteHuman = true,
                        position = Vec3(4f, 0.2f, -35f),
                        velocity = Vec3(0f, 0f, -80f),
                        forward = Vec3(0f, 0f, -1f),
                        up = Vec3(0f, 1f, 0f),
                        speedKmh = 288f,
                        wheelStyle = wheel,
                        diffuserStyle = diffuser,
                        lightKitStyle = lightKit
                    )

                    val udpBytes = NetworkProtocol.encodeRacerStateUdpBinary(sample, timestampMs = 12345L)
                    val udpDecoded = NetworkProtocol.decodeUdpRacerState(udpBytes)
                    assertNotNull(udpDecoded)
                    requireNotNull(udpDecoded)
                    assertEquals(wheel, udpDecoded.wheelStyle)
                    assertEquals(diffuser, udpDecoded.diffuserStyle)
                    assertEquals(lightKit, udpDecoded.lightKitStyle)

                    val jsonObj = NetworkProtocol.encodeRacerStateJson(sample)
                    val jsonDecoded = NetworkProtocol.decodeRacerStateJson(jsonObj)
                    assertNotNull(jsonDecoded)
                    requireNotNull(jsonDecoded)
                    assertEquals(wheel, jsonDecoded.wheelStyle)
                    assertEquals(diffuser, jsonDecoded.diffuserStyle)
                    assertEquals(lightKit, jsonDecoded.lightKitStyle)
                }
            }
        }
    }
}
