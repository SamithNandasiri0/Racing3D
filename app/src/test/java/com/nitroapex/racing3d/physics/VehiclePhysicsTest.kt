package com.nitroapex.racing3d.physics

import com.nitroapex.racing3d.core.CarUpgradeState
import com.nitroapex.racing3d.core.InputState
import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.ParticleBurstEvent
import com.nitroapex.racing3d.core.ParticleBurstType
import com.nitroapex.racing3d.core.RampSpec
import com.nitroapex.racing3d.core.RampType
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class VehiclePhysicsTest {

    private fun createStraightFriendlyOvalTrack(
        ramps: List<RampSpec> = emptyList()
    ): TrackSpec {
        val count = 64
        val radius = 12000f
        val waypoints = (0 until count).map { i ->
            val theta = (i.toFloat() / count.toFloat()) * (Math.PI.toFloat() * 2f)
            TrackWaypoint(
                pos = Vec3(radius * sin(theta), 0f, -radius * cos(theta)),
                bankRad = 0f,
                halfWidth = 30f
            )
        }
        return TrackCatalog.get(TrackId.TOKYO_NEON).copy(
            waypoints = waypoints,
            ramps = ramps,
            boostPads = emptyList(),
            nitroBottles = emptyList()
        )
    }

    @Test
    fun accelerationShiftsThroughGearsAndDeploysSpoiler() {
        val spline = TrackSpline(createStraightFriendlyOvalTrack())
        val spec = SupercarCatalog.get(SupercarId.NISSAN_GTR_NISMO)
        val car = VehicleBody(id = "p1", badge = "YOU", spec = spec, isPlayer = true)
        car.placeOnTrack(spline, 0f, 0f, initialSpeedMps = 0f)

        val input = InputState(steer = 0f, throttle = 1f, brakeOrDrift = false)
        var maxGearSeen = 1
        repeat(10 * 120) {
            VehiclePhysics.stepSubstep(car, VehiclePhysics.FIXED_DT, input, spline)
            if (car.gear > maxGearSeen) maxGearSeen = car.gear
            assertTrue(car.rpmNormalized in 0f..1f)
            assertFiniteCar(car)
        }

        assertTrue("Expected multi-gear upshifts, maxGearSeen=$maxGearSeen", maxGearSeen >= 5)
        assertTrue("Expected speed > 260 km/h, got ${car.speedKmh}", car.speedKmh > 260f)
        assertTrue("Expected active spoiler deployment, got ${car.spoilerDeploy}", car.spoilerDeploy > 0.35f)
    }

    @Test
    fun driftEngagesHighAngleChargesNitroAndCounterSteerExits() {
        val spline = TrackSpline(createStraightFriendlyOvalTrack())
        val spec = SupercarCatalog.get(SupercarId.PORSCHE_911_GT3_RS)
        val car = VehicleBody(id = "p1", badge = "YOU", spec = spec, isPlayer = true)
        car.placeOnTrack(spline, 0f, 0f, initialSpeedMps = 55f) // 198 km/h
        car.nitroLevel = 0.10f

        val driftInput = InputState(steer = 0.85f, throttle = 1f, brakeOrDrift = true)
        var enteredDrift = false
        var maxDriftAngle = 0f
        repeat(120) { // 1.0s sustained drift
            VehiclePhysics.stepSubstep(car, VehiclePhysics.FIXED_DT, driftInput, spline)
            if (car.isDrifting) enteredDrift = true
            maxDriftAngle = maxOf(maxDriftAngle, abs(car.driftAngleRad))
        }

        assertTrue("Car should enter drift state", enteredDrift)
        assertTrue("Expected high-angle drift, got $maxDriftAngle", maxDriftAngle > 0.12f)
        assertTrue("Expected drift meters > 15m, got ${car.totalDriftMeters}", car.totalDriftMeters > 15f)
        assertTrue(
            "Drift should recharge nitro at >= +0.17f/s; level=${car.nitroLevel}",
            car.nitroLevel >= 0.26f
        )

        // Counter-steer exit
        val counterInput = InputState(steer = -0.90f, throttle = 1f, brakeOrDrift = false)
        repeat(60) {
            VehiclePhysics.stepSubstep(car, VehiclePhysics.FIXED_DT, counterInput, spline)
        }
        assertFalse("Counter-steer should cleanly exit drift", car.isDrifting)
    }

    @Test
    fun threeStageNitroNormalPerfectAndShockwave() {
        val spline = TrackSpline(createStraightFriendlyOvalTrack())
        val spec = SupercarCatalog.get(SupercarId.KOENIGSEGG_JESKO)
        val car = VehicleBody(id = "p1", badge = "YOU", spec = spec, isPlayer = true)
        car.placeOnTrack(spline, 0f, 0f, initialSpeedMps = 75f)

        val popups = mutableListOf<StuntSymbol>()
        val bursts = mutableListOf<ParticleBurstEvent>()

        // 1. Below 0.15f threshold cannot activate Normal nitro
        car.nitroLevel = 0.10f
        VehiclePhysics.stepSubstep(
            car,
            VehiclePhysics.FIXED_DT,
            InputState(throttle = 1f, nitroTapSeq = 1),
            spline,
            onStuntPopup = { sym, _ -> popups.add(sym) },
            onParticleBurst = { bursts.add(it) }
        )
        assertEquals(NitroStage.NONE, car.nitroStage)

        // 2. >= 0.15f activates NORMAL -> opens Perfect Nitro zone -> second tap triggers PERFECT
        car.nitroLevel = 0.75f
        VehiclePhysics.stepSubstep(
            car,
            VehiclePhysics.FIXED_DT,
            InputState(throttle = 1f, nitroTapSeq = 2),
            spline,
            onStuntPopup = { sym, _ -> popups.add(sym) },
            onParticleBurst = { bursts.add(it) }
        )
        assertEquals(NitroStage.NORMAL, car.nitroStage)

        // Step 0.25s into Perfect Nitro window
        repeat(30) {
            VehiclePhysics.stepSubstep(
                car,
                VehiclePhysics.FIXED_DT,
                InputState(throttle = 1f, nitroTapSeq = 2),
                spline
            )
        }
        assertTrue("Expected inPerfectNitroZone == true after 0.25s", car.inPerfectNitroZone)

        // Tap again inside Perfect Nitro window -> PERFECT
        VehiclePhysics.stepSubstep(
            car,
            VehiclePhysics.FIXED_DT,
            InputState(throttle = 1f, nitroTapSeq = 3),
            spline,
            onStuntPopup = { sym, _ -> popups.add(sym) },
            onParticleBurst = { bursts.add(it) }
        )
        assertEquals(NitroStage.PERFECT, car.nitroStage)
        assertTrue(popups.contains(StuntSymbol.PERFECT_NITRO))

        // 3. Double-tap below 0.95f must NOT trigger Shockwave
        car.nitroStage = NitroStage.NONE
        car.nitroLevel = 0.85f
        VehiclePhysics.stepSubstep(
            car,
            VehiclePhysics.FIXED_DT,
            InputState(throttle = 1f, nitroTapSeq = 4),
            spline
        )
        VehiclePhysics.stepSubstep(
            car,
            VehiclePhysics.FIXED_DT,
            InputState(throttle = 1f, nitroTapSeq = 5, shockwaveTriggerSeq = 1),
            spline
        )
        assertNotEquals(NitroStage.SHOCKWAVE, car.nitroStage)

        // 4. Double-tap at >= 0.95f triggers SHOCKWAVE purple blast
        car.nitroStage = NitroStage.NONE
        car.nitroLevel = 1.0f
        popups.clear()
        bursts.clear()
        VehiclePhysics.stepSubstep(
            car,
            VehiclePhysics.FIXED_DT,
            InputState(throttle = 1f, nitroTapSeq = 6, shockwaveTriggerSeq = 1),
            spline,
            onStuntPopup = { sym, _ -> popups.add(sym) },
            onParticleBurst = { bursts.add(it) }
        )
        repeat(6) {
            VehiclePhysics.stepSubstep(
                car,
                VehiclePhysics.FIXED_DT,
                InputState(throttle = 1f, nitroTapSeq = 6, shockwaveTriggerSeq = 1),
                spline
            )
        }
        VehiclePhysics.stepSubstep(
            car,
            VehiclePhysics.FIXED_DT,
            InputState(throttle = 1f, nitroTapSeq = 7, shockwaveTriggerSeq = 2),
            spline,
            onStuntPopup = { sym, _ -> popups.add(sym) },
            onParticleBurst = { bursts.add(it) }
        )
        assertEquals(NitroStage.SHOCKWAVE, car.nitroStage)
        assertTrue(popups.contains(StuntSymbol.SHOCKWAVE))
        assertTrue(bursts.any { it.type == ParticleBurstType.SHOCKWAVE_BLAST })
    }

    @Test
    fun barrelRollAndFlatJumpAirborneStuntsAndLanding() {
        val ramps = listOf(
            RampSpec(
                distanceS = 120f,
                lateralOffset = 0f,
                halfWidth = 3.5f,
                length = 18f,
                height = 2.9f,
                type = RampType.BARREL_ROLL
            ),
            RampSpec(
                distanceS = 900f,
                lateralOffset = 0f,
                halfWidth = 4.5f,
                length = 22f,
                height = 2.5f,
                type = RampType.FLAT_JUMP
            )
        )
        val spline = TrackSpline(createStraightFriendlyOvalTrack(ramps))
        val spec = SupercarCatalog.get(SupercarId.MCLAREN_P1_GTR)
        val car = VehicleBody(id = "p1", badge = "YOU", spec = spec, isPlayer = true)
        car.placeOnTrack(spline, 85f, 0f, initialSpeedMps = 62f)
        car.nitroLevel = 0.20f

        val popups = mutableListOf<StuntSymbol>()
        val bursts = mutableListOf<ParticleBurstEvent>()
        var sawAirborne = false
        var maxBarrelRoll = 0f
        var landedAfterAirborne = false
        var landingPitch = 0f

        val straightInput = InputState(steer = 0f, throttle = 1f, brakeOrDrift = false)
        repeat(3 * 120) {
            VehiclePhysics.stepSubstep(
                car,
                VehiclePhysics.FIXED_DT,
                straightInput,
                spline,
                onStuntPopup = { sym, _ -> popups.add(sym) },
                onParticleBurst = { bursts.add(it) }
            )
            if (car.isAirborne) {
                sawAirborne = true
                maxBarrelRoll = maxOf(maxBarrelRoll, abs(car.barrelRollRad))
            } else if (sawAirborne && !landedAfterAirborne) {
                landedAfterAirborne = true
                landingPitch = car.chassisPitchRad
            }
        }

        assertTrue("Car should launch airborne off BARREL_ROLL ramp", sawAirborne)
        assertTrue("Car should spin barrelRollRad during flight, max=$maxBarrelRoll", maxBarrelRoll > 3.5f)
        assertTrue("Car should land cleanly within 3s", landedAfterAirborne)
        assertTrue("Landing should emit BARREL_ROLL stunt popup", popups.contains(StuntSymbol.BARREL_ROLL))
        assertTrue("Landing should emit LANDING_DUST particle burst", bursts.any { it.type == ParticleBurstType.LANDING_DUST })
        assertTrue("Landing should trigger suspension pitch compression, pitch=$landingPitch", landingPitch < 0f)
        assertTrue("Landing barrel roll should refill nitro, nitro=${car.nitroLevel}", car.nitroLevel > 0.40f)

        // Now test FLAT_JUMP with drift spin
        popups.clear()
        car.placeOnTrack(spline, 875f, 0f, initialSpeedMps = 60f)
        var sawFlatAir = false
        var maxFlatSpin = 0f
        var landedFlat = false
        repeat(3 * 120) { stepIdx ->
            // Drift while approaching & launching off flat jump ramp (first 0.55s)
            val inp = if (stepIdx < 66) {
                InputState(steer = 0.8f, throttle = 1f, brakeOrDrift = true)
            } else {
                InputState(steer = 0f, throttle = 1f, brakeOrDrift = false)
            }
            VehiclePhysics.stepSubstep(
                car,
                VehiclePhysics.FIXED_DT,
                inp,
                spline,
                onStuntPopup = { sym, _ -> popups.add(sym) }
            )
            if (car.isAirborne) {
                sawFlatAir = true
                maxFlatSpin = maxOf(maxFlatSpin, abs(car.flatSpinRad))
            } else if (sawFlatAir && !landedFlat) {
                landedFlat = true
            }
        }

        assertTrue("Car should launch off FLAT_JUMP ramp", sawFlatAir)
        assertTrue("Drifting into FLAT_JUMP should impart flat spin, max=$maxFlatSpin", maxFlatSpin > 3.5f)
        assertTrue("Car should land from FLAT_JUMP", landedFlat)
        assertTrue("Landing flat spin should emit FLAT_SPIN popup", popups.contains(StuntSymbol.FLAT_SPIN))
    }

    @Test
    fun allEightSupercarsStayFiniteUnderExtremeManeuvers() {
        val spline = TrackSpline(TrackCatalog.get(TrackId.TOKYO_NEON))
        for ((idx, spec) in SupercarCatalog.allCars.withIndex()) {
            val car = VehicleBody(
                id = "car_$idx",
                badge = spec.shortCode,
                spec = spec,
                upgrades = CarUpgradeState(3, 3, 3, 3)
            )
            car.placeOnTrack(spline, idx * 45f, 0f, initialSpeedMps = 35f)
            car.nitroLevel = 1.0f

            for (step in 0 until 4 * 120) {
                val steer = sin(step * 0.08f)
                val drift = (step / 60) % 2 == 1
                val input = InputState(
                    steer = steer,
                    throttle = if (step % 150 < 130) 1f else 0f,
                    brakeOrDrift = drift,
                    nitroTapSeq = if (step == 10 || step == 15) step else 0,
                    shockwaveTriggerSeq = if (step == 15) 1 else 0
                )
                VehiclePhysics.stepSubstep(car, VehiclePhysics.FIXED_DT, input, spline)
                CollisionSystem.resolveAll(listOf(car), spline)
                assertFiniteCar(car)
            }
        }
    }

    private fun assertFiniteCar(car: VehicleBody) {
        assertFiniteVec(car.position)
        assertFiniteVec(car.velocity)
        assertFiniteVec(car.forward)
        assertFiniteVec(car.up)
        assertFiniteVec(car.right)
        assertTrue(car.speedMps.isFinite() && car.speedMps >= 0f)
        assertTrue(car.rpmNormalized.isFinite() && car.rpmNormalized in 0f..1f)
        assertTrue(car.nitroLevel.isFinite() && car.nitroLevel in 0f..1f)
        assertTrue(car.chassisPitchRad.isFinite() && car.chassisRollRad.isFinite())
        assertTrue(car.barrelRollRad.isFinite() && car.flatSpinRad.isFinite())
    }

    private fun assertFiniteVec(v: Vec3) {
        assertTrue("Non-finite Vec3: $v", v.x.isFinite() && v.y.isFinite() && v.z.isFinite())
    }
}
