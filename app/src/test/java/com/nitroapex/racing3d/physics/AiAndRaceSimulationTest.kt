package com.nitroapex.racing3d.physics

import com.nitroapex.racing3d.core.CarUpgradeState
import com.nitroapex.racing3d.core.ConnectionMode
import com.nitroapex.racing3d.core.GhostFrame
import com.nitroapex.racing3d.core.InputState
import com.nitroapex.racing3d.core.LobbyPlayer
import com.nitroapex.racing3d.core.NitroBottleSpec
import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.ParticleBurstEvent
import com.nitroapex.racing3d.core.ParticleBurstType
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.RacePhase
import com.nitroapex.racing3d.core.StuntSymbol
import com.nitroapex.racing3d.core.SupercarCatalog
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.TrackCatalog
import com.nitroapex.racing3d.core.TrackId
import com.nitroapex.racing3d.core.TrackSpec
import com.nitroapex.racing3d.core.TrackWaypoint
import com.nitroapex.racing3d.core.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

class AiAndRaceSimulationTest {

    private fun createCompactCircuitSpec(
        defaultLaps: Int = 2,
        bottles: List<NitroBottleSpec> = emptyList()
    ): TrackSpec {
        val count = 16
        val radius = 140f
        val waypoints = (0 until count).map { i ->
            val theta = (i.toFloat() / count.toFloat()) * (Math.PI.toFloat() * 2f)
            TrackWaypoint(
                pos = Vec3(radius * sin(theta), 0f, -radius * cos(theta)),
                bankRad = 0.06f,
                halfWidth = 18f
            )
        }
        return TrackCatalog.get(TrackId.MIAMI_COAST).copy(
            defaultLaps = defaultLaps,
            waypoints = waypoints,
            ramps = emptyList(),
            boostPads = emptyList(),
            nitroBottles = bottles
        )
    }

    @Test
    fun countdownTransitionsToRacingAndAiProgressesAlongTrack() {
        val track = TrackCatalog.get(TrackId.TOKYO_NEON)
        val sim = RaceSimulation(
            trackSpec = track,
            raceMode = RaceMode.CLASSIC,
            playerCarId = SupercarId.LAMBORGHINI_HURACAN,
            playerUpgrades = CarUpgradeState(),
            playerPaintArgb = 0xFFFF9E00.toInt(),
            playerUnderglowArgb = 0xFFFFAA00.toInt(),
            playerBadge = "YOU"
        )

        assertEquals(RacePhase.COUNTDOWN, sim.phase)
        assertEquals(3, sim.getHudState().countdownNumber)
        assertEquals(6, sim.getRacersSnapshot().size)
        assertFalse(sim.isFinished())

        // Advance halfway through countdown
        repeat(90) { sim.step(1f / 60f, InputState(throttle = 1f)) }
        assertEquals(RacePhase.COUNTDOWN, sim.phase)
        assertEquals(2, sim.getHudState().countdownNumber)

        // Finish countdown -> RACING
        repeat(100) { sim.step(1f / 60f, InputState(throttle = 1f)) }
        assertEquals(RacePhase.RACING, sim.phase)
        assertEquals(RacePhase.RACING, sim.getAudioTelemetry().phase)

        // Advance 14 seconds of racing with AI drivers active
        repeat(14 * 60) { sim.step(1f / 60f, InputState(throttle = 1f)) }

        val snapshot = sim.getRacersSnapshot()
        val aiRacers = snapshot.filter { it.isAi }
        assertEquals(5, aiRacers.size)

        for (ai in aiRacers) {
            assertTrue("AI ${ai.badge} position non-finite", ai.position.x.isFinite() && ai.position.y.isFinite() && ai.position.z.isFinite())
            assertTrue("AI ${ai.badge} should progress > 350m, got ${ai.totalProgressMeters}", ai.totalProgressMeters > 350f)
            assertTrue("AI ${ai.badge} should maintain racing speed, got ${ai.speedKmh}", ai.speedKmh > 90f)
            assertTrue("AI ${ai.badge} rank valid: ${ai.rank}", ai.rank in 1..6)
        }

        val hud = sim.getHudState(pingMs = 22)
        assertEquals(6, hud.minimapDots.size)
        assertEquals(22, hud.pingMs)
        assertTrue("Ghost recorder should record frames during racing", sim.getRecordedGhostFrames().isNotEmpty())
    }

    @Test
    fun obbCollisionSeparatesTransfersMomentumAndTriggersTakedown() {
        val spline = TrackSpline(TrackCatalog.get(TrackId.MIAMI_COAST))
        val attackerSpec = SupercarCatalog.get(SupercarId.BUGATTI_CHIRON_SS)
        val victimSpec = SupercarCatalog.get(SupercarId.NISSAN_GTR_NISMO)

        // 1. High-speed rear/side impact > 45 km/h
        val attacker = VehicleBody(id = "p1", badge = "YOU", spec = attackerSpec, isPlayer = true)
        val victim = VehicleBody(id = "ai1", badge = "VIPER", spec = victimSpec, isAi = true)
        attacker.placeOnTrack(spline, 100f, 0f, initialSpeedMps = 82f)
        attacker.nitroLevel = 0.25f
        victim.placeOnTrack(spline, 102.2f, 0.2f, initialSpeedMps = 25f)

        val popups = mutableListOf<StuntSymbol>()
        val bursts = mutableListOf<ParticleBurstEvent>()
        CollisionSystem.resolveAll(
            cars = listOf(attacker, victim),
            spline = spline,
            onStuntPopup = { sym, _ -> popups.add(sym) },
            onParticleBurst = { bursts.add(it) }
        )

        assertTrue("Cars should be separated after OBB resolution", attacker.position.distanceTo(victim.position) > 3.2f)
        assertTrue("Victim should be wrecked for 2.2s", victim.isWrecked)
        assertEquals(2.2f, victim.wreckTimer, 0.05f)
        assertEquals(1, attacker.takedowns)
        assertEquals(0.75f, attacker.nitroLevel, 0.02f)
        assertTrue(popups.contains(StuntSymbol.TAKEDOWN))
        assertTrue(bursts.any { it.type == ParticleBurstType.TAKEDOWN_EXPLOSION })

        // 2. Shockwave takedown even at low closing speed
        val swAttacker = VehicleBody(id = "p2", badge = "YOU", spec = attackerSpec, isPlayer = true)
        val swVictim = VehicleBody(id = "ai2", badge = "NOVA", spec = victimSpec, isAi = true)
        swAttacker.placeOnTrack(spline, 200f, 0f, initialSpeedMps = 65f)
        swAttacker.nitroStage = NitroStage.SHOCKWAVE
        swVictim.placeOnTrack(spline, 202.0f, 0.4f, initialSpeedMps = 63f)

        CollisionSystem.resolveAll(listOf(swAttacker, swVictim), spline)
        assertTrue("SHOCKWAVE contact must wreck rival", swVictim.isWrecked)
        assertEquals(1, swAttacker.takedowns)

        // 3. Smooth guardrail sliding with sparks & zero snagging
        val wallCar = VehicleBody(id = "p3", badge = "YOU", spec = attackerSpec, isPlayer = true)
        val sample = spline.sampleAtDistance(300f)
        wallCar.placeOnTrack(spline, 300f, sample.halfWidth - 0.1f, initialSpeedMps = 55f)
        wallCar.velocity = sample.forward * 54f + sample.right * 16f
        val wallBursts = mutableListOf<ParticleBurstEvent>()
        CollisionSystem.resolveAll(
            cars = listOf(wallCar),
            spline = spline,
            onParticleBurst = { wallBursts.add(it) }
        )
        assertTrue("Car must be pushed inside track width", abs(wallCar.lateralOffset) <= sample.halfWidth)
        assertTrue("Guardrail slide should preserve forward speed without snagging, kmh=${wallCar.speedKmh}", wallCar.speedKmh > 140f)
        assertTrue("Guardrail scrape should emit SPARKS", wallBursts.any { it.type == ParticleBurstType.SPARKS })
    }

    @Test
    fun nitroBottlePickupAndTwelveSecondRespawn() {
        // Place bottle right ahead of Time Attack center lane (s = 8f, lat = 0f)
        val centerBottle = NitroBottleSpec(id = 77, distanceS = 8f, lateralOffset = 0f, isGold = true)
        val taSim = RaceSimulation(
            trackSpec = createCompactCircuitSpec(bottles = listOf(centerBottle)),
            raceMode = RaceMode.TIME_ATTACK,
            playerCarId = SupercarId.FERRARI_SF90,
            playerUpgrades = CarUpgradeState(),
            playerPaintArgb = 0xFFFF1E42.toInt(),
            playerUnderglowArgb = 0xFFFF006E.toInt()
        )
        assertTrue(taSim.getActiveBottleIds().contains(77))

        // Pass countdown (3.0s) and drive straight 2.8s (~30m ahead across s = 8f)
        repeat(62) { taSim.step(0.05f, InputState(throttle = 1f)) }
        repeat(60) {
            val pr = taSim.getPlayerRacer()
            val proj = taSim.spline.projectToSpline(pr.position)
            val target = taSim.spline.worldPosOnTrack(proj.distanceS + 25f, 0f, 0f)
            val toTarget = target - pr.position
            val right = pr.forward.cross(pr.up).normalized()
            val angle = atan2(toTarget.dot(right), max(1f, toTarget.dot(pr.forward)))
            taSim.step(0.05f, InputState(steer = (angle * 2.4f).coerceIn(-1f, 1f), throttle = 1f))
        }

        assertFalse("Bottle 77 should be picked up", taSim.getActiveBottleIds().contains(77))
        assertTrue("Gold bottle should boost nitro > 0.45f, got ${taSim.getPlayerRacer().nitroLevel}", taSim.getPlayerRacer().nitroLevel > 0.70f)

        // Wait 12.2 seconds for respawn while braking/stopped away from bottle
        repeat(245) { taSim.step(0.05f, InputState(throttle = 0f, brakeOrDrift = true)) }
        assertTrue("Bottle 77 should respawn after 12s", taSim.getActiveBottleIds().contains(77))
    }

    @Test
    fun eliminationModeEliminatesLastPlaceEveryTwentySeconds() {
        val sim = RaceSimulation(
            trackSpec = TrackCatalog.get(TrackId.NEVADA_CANYON),
            raceMode = RaceMode.ELIMINATION,
            playerCarId = SupercarId.MCLAREN_P1_GTR,
            playerUpgrades = CarUpgradeState(),
            playerPaintArgb = 0xFF00E5FF.toInt(),
            playerUnderglowArgb = 0xFF00F0FF.toInt()
        )

        // Pass 3s countdown + 10s racing -> no elimination yet
        repeat(62) { sim.step(0.05f, InputState(throttle = 1f)) }
        repeat(200) { sim.step(0.05f, InputState(throttle = 1f)) }
        assertTrue(sim.getRacersSnapshot().none { it.isEliminated })
        assertTrue(sim.getHudState().eliminationCountdownSec in 9..11)

        // Step another 10.5s -> 1st elimination occurs
        repeat(210) { sim.step(0.05f, InputState(throttle = 1f)) }
        val eliminated = sim.getRacersSnapshot().filter { it.isEliminated }
        assertEquals(1, eliminated.size)
        assertEquals(6, eliminated.first().rank)
    }

    @Test
    fun lapProgressionCompletionAndBuildRaceResult() {
        val compactSpec = createCompactCircuitSpec(defaultLaps = 2)
        val ghostSample = listOf(
            GhostFrame(0L, 0f, 0f, -140f, 1f, 0f, 0f, 0f, 1f, 0f),
            GhostFrame(10_000L, 140f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 0f)
        )
        val sim = RaceSimulation(
            trackSpec = compactSpec,
            raceMode = RaceMode.CLASSIC,
            playerCarId = SupercarId.ASTON_MARTIN_VALKYRIE,
            playerUpgrades = CarUpgradeState(2, 2, 2, 2),
            playerPaintArgb = 0xFF1A2233.toInt(),
            playerUnderglowArgb = 0xFF00FF87.toInt(),
            playerBadge = "ACE",
            ghostFrames = ghostSample
        )

        // Snapshot includes 6 racers + 1 ghost = 7, while HUD totalRacers == 6
        assertEquals(7, sim.getRacersSnapshot().size)
        assertEquals(6, sim.getHudState().totalRacers)

        // Pass countdown
        repeat(62) { sim.step(0.05f, InputState(throttle = 1f)) }
        assertEquals(RacePhase.RACING, sim.phase)

        var sawLap2 = false
        var steps = 0
        while (!sim.isFinished() && steps < 1400) {
            val pr = sim.getPlayerRacer()
            if (pr.lap == 2) sawLap2 = true
            val proj = sim.spline.projectToSpline(pr.position)
            val aim = sim.spline.worldPosOnTrack(proj.distanceS + 26f, 0f, 0f)
            val toAim = aim - pr.position
            val right = pr.forward.cross(pr.up).normalized()
            val angle = atan2(toAim.dot(right), max(1f, toAim.dot(pr.forward)))
            sim.step(0.05f, InputState(steer = (angle * 2.5f).coerceIn(-1f, 1f), throttle = 1f))
            steps++
        }

        assertTrue("Expected race to finish 2 laps cleanly within 70s", sim.isFinished())
        assertTrue("Expected lap to reach lap 2", sawLap2)

        val result = sim.buildRaceResult(
            connectionMode = ConnectionMode.ONLINE,
            previousBestTimeMs = 999_999L
        )
        assertEquals(TrackId.MIAMI_COAST, result.trackId)
        assertEquals(RaceMode.CLASSIC, result.raceMode)
        assertEquals(ConnectionMode.ONLINE, result.connectionMode)
        assertEquals(6, result.totalRacers)
        assertEquals(6, result.standings.size)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), result.standings.map { it.rank })
        assertTrue(result.starsEarned in 1..3)
        assertTrue(result.totalTimeMs > 5_000L)
        assertTrue(result.bestLapMs in 2_000L..result.totalTimeMs)
        assertTrue(result.coinsEarned > 0)
        assertTrue(result.isNewRecord)
        assertTrue(sim.getRecordedGhostFrames().size > 20)
    }

    @Test
    fun multiplayerRemoteSyncAndRemoteTakedownWork() {
        val lobby = listOf(
            LobbyPlayer("local_1", "YOU", SupercarId.BUGATTI_CHIRON_SS, 0xFF2962FF.toInt(), 0xFF00F0FF.toInt(), 0, isHost = true, isReady = true, isLocal = true),
            LobbyPlayer("remote_2", "RIVAL", SupercarId.KOENIGSEGG_JESKO, 0xFFE8EEF5.toInt(), 0xFFFF006E.toInt(), 1, isHost = false, isReady = true, isLocal = false)
        )
        val sim = RaceSimulation(
            trackSpec = TrackCatalog.get(TrackId.MONACO_HARBOR),
            raceMode = RaceMode.CLASSIC,
            playerCarId = SupercarId.BUGATTI_CHIRON_SS,
            playerUpgrades = CarUpgradeState(),
            playerPaintArgb = 0xFF2962FF.toInt(),
            playerUnderglowArgb = 0xFF00F0FF.toInt(),
            playerBadge = "YOU",
            isMultiplayer = true,
            lobbyPlayers = lobby
        )

        repeat(62) { sim.step(0.05f, InputState(throttle = 1f)) }
        val remotePos = sim.spline.worldPosOnTrack(240f, 1.5f, 0f)
        val remoteSample = sim.spline.sampleAtDistance(240f)
        val remoteState = sim.getRacersSnapshot().first { it.id == "remote_2" }.copy(
            position = remotePos,
            forward = remoteSample.forward,
            up = remoteSample.up,
            velocity = remoteSample.forward * 80f,
            speedKmh = 288f,
            splineDistanceS = 240f,
            totalProgressMeters = 310f
        )
        sim.applyRemoteRacerStates(mapOf("remote_2" to remoteState))
        val synced = sim.getRacersSnapshot().first { it.id == "remote_2" }
        assertEquals(288f, synced.speedKmh, 1f)
        assertEquals(310f, synced.totalProgressMeters, 1f)

        sim.applyRemoteTakedown(attackerId = "local_1", victimId = "remote_2")
        val afterVictim = sim.getRacersSnapshot().first { it.id == "remote_2" }
        val afterAttacker = sim.getPlayerRacer()
        assertTrue(afterVictim.isWrecked)
        assertEquals(1, afterAttacker.takedowns)
        assertTrue(sim.drainParticleEvents().any { it.type == ParticleBurstType.TAKEDOWN_EXPLOSION })
    }

    @Test
    fun hostAuthoritativeAiSyncOverridesLocalAiDriverInMultiplayer() {
        val lobby = listOf(
            LobbyPlayer("host_1", "HOST", SupercarId.BUGATTI_CHIRON_SS, 0xFF2962FF.toInt(), 0xFF00F0FF.toInt(), 0, isHost = true, isReady = true, isLocal = false),
            LobbyPlayer("client_2", "CLIENT", SupercarId.KOENIGSEGG_JESKO, 0xFFE8EEF5.toInt(), 0xFFFF006E.toInt(), 1, isHost = false, isReady = true, isLocal = true),
            LobbyPlayer("ai_4321_1", "BOT-1", SupercarId.FERRARI_SF90, 0xFFFF1E42.toInt(), 0xFF00FF87.toInt(), 2, isHost = false, isReady = true, isLocal = false, isAi = true)
        )
        val sim = RaceSimulation(
            trackSpec = TrackCatalog.get(TrackId.MIAMI_COAST),
            raceMode = RaceMode.CLASSIC,
            playerCarId = SupercarId.KOENIGSEGG_JESKO,
            playerUpgrades = CarUpgradeState(),
            playerPaintArgb = 0xFFE8EEF5.toInt(),
            playerUnderglowArgb = 0xFFFF006E.toInt(),
            playerBadge = "CLIENT",
            isMultiplayer = true,
            lobbyPlayers = lobby
        )

        repeat(62) { sim.step(0.05f, InputState(throttle = 1f)) }
        assertEquals(1, sim.getAiRacersSnapshot().size)

        val sample = sim.spline.sampleAtDistance(420f)
        val authAiPos = sim.spline.worldPosOnTrack(420f, -2.5f, 0f)
        val hostAiState = sim.getAiRacersSnapshot().first().copy(
            position = authAiPos,
            forward = sample.forward,
            up = sample.up,
            velocity = sample.forward * 75f,
            speedKmh = 270f,
            splineDistanceS = 420f,
            totalProgressMeters = 490f
        )

        sim.applyRemoteRacerStates(mapOf("ai_4321_1" to hostAiState))
        sim.step(0.05f, InputState(throttle = 1f))

        val aiAfter = sim.getAiRacersSnapshot().first { it.id == "ai_4321_1" }
        assertTrue(aiAfter.isAi)
        assertEquals(270f, aiAfter.speedKmh, 1f)
        assertTrue("Expected authoritative AI dead-reckoning progress >= 490m, got ${aiAfter.totalProgressMeters}", aiAfter.totalProgressMeters >= 490f)
    }
}
