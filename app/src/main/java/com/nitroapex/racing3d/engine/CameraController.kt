package com.nitroapex.racing3d.engine

import com.nitroapex.racing3d.core.CameraMode
import com.nitroapex.racing3d.core.Mat4
import com.nitroapex.racing3d.core.MathUtil
import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.ParticleBurstEvent
import com.nitroapex.racing3d.core.ParticleBurstType
import com.nitroapex.racing3d.core.RacePhase
import com.nitroapex.racing3d.core.RacerState
import com.nitroapex.racing3d.core.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class CameraOutput(
    val viewMatrix: Mat4,
    val projMatrix: Mat4,
    val eye: Vec3,
    val target: Vec3,
    val up: Vec3,
    val right: Vec3,
    val forward: Vec3,
    val fovDeg: Float,
    val speedBlur: Float,
    val shockwavePulse: Float
)

/**
 * Pure-Kotlin spring-damped 3D camera controller supporting:
 * - CHASE_CLOSE, CHASE_FAR, BUMPER
 * - Speed FOV expansion (58..82 deg)
 * - Corner roll banking, trauma shake, takedown zoom pulse, airborne framing
 * - Countdown crane sweep & finish victory orbit
 * - Interactive 360-deg Showroom turntable with drag yaw/pitch, auto-orbit, and car switch swoop
 */
class CameraController {

    var mode: CameraMode = CameraMode.CHASE_CLOSE

    // Race smoothing state
    private var initializedRace = false
    private var smoothEye = Vec3(0f, 3f, 8f)
    private var smoothTarget = Vec3.ZERO
    private var smoothUp = Vec3.UP
    private var smoothFov = 60f
    private var smoothRollRad = 0f
    private var airBlend = 0f
    private var trauma = 0f
    private var takedownPulse = 0f
    private var shockwavePulse = 0f
    private var shakeClock = 0f
    private var finishOrbitAngle = 0f
    private var countdownTimer = 0f
    private var prevPhase: RacePhase? = null

    // Showroom turntable state
    private var showroomYaw = 0.68f
    private var showroomPitch = 0.24f
    private var showroomDist = 5.45f
    private var showroomTargetDist = 5.45f
    private var showroomIdleTimer = 2.0f
    private var showroomSwoopTimer = 0f
    private var smoothShowroomEye = Vec3(3.4f, 1.45f, 4.2f)
    private var smoothShowroomTarget = Vec3(0f, 0.58f, 0f)

    fun resetRaceCamera(player: RacerState? = null) {
        initializedRace = false
        trauma = 0f
        takedownPulse = 0f
        shockwavePulse = 0f
        airBlend = 0f
        smoothRollRad = 0f
        smoothFov = 60f
        finishOrbitAngle = 0.55f
        countdownTimer = 0f
        prevPhase = null
        if (player != null) {
            smoothEye = player.position - player.forward * 5.2f + player.up * 2.0f
            smoothTarget = player.position + player.forward * 6.0f + player.up * 0.9f
            smoothUp = player.up
        }
    }

    fun triggerShowroomCarSwoop() {
        showroomSwoopTimer = 0.75f
        showroomYaw += 0.52f
    }

    fun onShowroomTouchDrag(deltaX: Float, deltaY: Float) {
        showroomYaw -= deltaX * 0.0068f
        showroomPitch = MathUtil.clamp(showroomPitch + deltaY * 0.0052f, 0.12f, 0.72f)
        showroomIdleTimer = 0f
    }

    fun cycleMode(): CameraMode {
        mode = when (mode) {
            CameraMode.CHASE_CLOSE -> CameraMode.CHASE_FAR
            CameraMode.CHASE_FAR -> CameraMode.BUMPER
            CameraMode.BUMPER -> CameraMode.CHASE_CLOSE
        }
        return mode
    }

    fun addTrauma(amount: Float) {
        trauma = MathUtil.clamp01(trauma + amount)
    }

    fun updateShowroom(dt: Float, aspect: Float, garageFocus: Boolean): CameraOutput {
        val safeDt = MathUtil.clamp(dt, 0.001f, 0.05f)
        showroomIdleTimer += safeDt
        if (showroomIdleTimer > 1.35f) {
            val autoSpeed = if (garageFocus) 0.24f else 0.32f
            showroomYaw += autoSpeed * safeDt
        }

        if (showroomSwoopTimer > 0f) {
            showroomSwoopTimer = max(0f, showroomSwoopTimer - safeDt)
        }
        val swoopBoost = sin((showroomSwoopTimer / 0.75f) * PI.toFloat()) * 1.45f
        showroomTargetDist = (if (garageFocus) 4.65f else 5.55f) + swoopBoost
        showroomDist = MathUtil.lerp(showroomDist, showroomTargetDist, 1f - exp(-7.5f * safeDt))

        val focusHeight = if (garageFocus) 0.48f else 0.58f
        val desiredTarget = Vec3(0f, focusHeight, if (garageFocus) 0.15f else 0f)

        val cosP = cos(showroomPitch)
        val sinP = sin(showroomPitch)
        val desiredEye = Vec3(
            showroomDist * cosP * sin(showroomYaw),
            focusHeight + showroomDist * sinP,
            showroomDist * cosP * cos(showroomYaw)
        )

        val k = 1f - exp(-10f * safeDt)
        smoothShowroomEye = smoothShowroomEye.lerp(desiredEye, k)
        smoothShowroomTarget = smoothShowroomTarget.lerp(desiredTarget, k)

        val fov = if (garageFocus) 46f else 50f
        val view = Mat4.lookAt(smoothShowroomEye, smoothShowroomTarget, Vec3.UP)
        val proj = Mat4.perspective(fov, aspect, 0.12f, 220f)
        val fwd = (smoothShowroomTarget - smoothShowroomEye).normalized()
        val right = fwd.cross(Vec3.UP).normalized()
        val up = right.cross(fwd).normalized()

        return CameraOutput(
            viewMatrix = view,
            projMatrix = proj,
            eye = smoothShowroomEye,
            target = smoothShowroomTarget,
            up = up,
            right = right,
            forward = fwd,
            fovDeg = fov,
            speedBlur = 0f,
            shockwavePulse = 0f
        )
    }

    fun updateRace(
        dt: Float,
        player: RacerState,
        phase: RacePhase,
        countdownNumber: Int,
        events: List<ParticleBurstEvent>,
        aspect: Float
    ): CameraOutput {
        val safeDt = MathUtil.clamp(dt, 0.001f, 0.05f)
        shakeClock += safeDt

        // Process visual feedback impulses from race events
        for (e in events) {
            val d = e.position.distanceTo(player.position)
            if (d < 16f) {
                when (e.type) {
                    ParticleBurstType.SPARKS -> addTrauma(0.28f * e.intensity)
                    ParticleBurstType.LANDING_DUST -> addTrauma(0.32f * e.intensity)
                    ParticleBurstType.SHOCKWAVE_BLAST -> {
                        addTrauma(0.55f)
                        shockwavePulse = 1.0f
                    }
                    ParticleBurstType.TAKEDOWN_EXPLOSION -> {
                        addTrauma(0.75f)
                        takedownPulse = 1.0f
                    }
                    ParticleBurstType.NITRO_IGNITE -> {
                        addTrauma(0.14f)
                    }
                }
            }
        }
        if (player.nitroStage == NitroStage.SHOCKWAVE) {
            shockwavePulse = max(shockwavePulse, 0.65f)
        }

        trauma = max(0f, trauma - safeDt * 1.45f)
        takedownPulse = max(0f, takedownPulse - safeDt * 1.85f)
        shockwavePulse = max(0f, shockwavePulse - safeDt * 1.35f)

        val fwd = player.forward.normalized(Vec3.FORWARD)
        val trackUp = player.up.normalized(Vec3.UP)
        val right = fwd.cross(trackUp).normalized(Vec3.RIGHT)
        val orthoUp = right.cross(fwd).normalized(Vec3.UP)

        // Blend horizon stability while airborne so barrel rolls & flat spins stay readable
        val targetAirBlend = if (player.isAirborne) 1f else 0f
        airBlend = MathUtil.lerp(airBlend, targetAirBlend, 1f - exp(-5.5f * safeDt))
        val stabilizedUp = orthoUp.lerp(Vec3.UP, airBlend * 0.72f).normalized()

        val speedNorm = MathUtil.clamp01(player.speedKmh / 440f)
        val nitroFovBonus = when (player.nitroStage) {
            NitroStage.NONE -> 0f
            NitroStage.NORMAL -> 4.2f
            NitroStage.PERFECT -> 6.0f
            NitroStage.SHOCKWAVE -> 8.0f
        }
        val baseFov = when (mode) {
            CameraMode.CHASE_CLOSE -> 58f + speedNorm * 16f + nitroFovBonus
            CameraMode.CHASE_FAR -> 60f + speedNorm * 14f + nitroFovBonus
            CameraMode.BUMPER -> 64f + speedNorm * 16f + nitroFovBonus
        } - takedownPulse * 4.5f
        val targetFov = MathUtil.clamp(baseFov, 58f, 82f)
        smoothFov = MathUtil.lerp(smoothFov, targetFov, 1f - exp(-6.5f * safeDt))

        val desiredEye: Vec3
        val desiredTarget: Vec3
        val desiredUp: Vec3
        var posStiffness = 11f
        var lookStiffness = 15f

        when (phase) {
            RacePhase.COUNTDOWN -> {
                if (prevPhase != RacePhase.COUNTDOWN) countdownTimer = 0f
                countdownTimer += safeDt
                // Dramatic crane sweep from front-quarter low angle into chase camera as 3..2..1 -> GO
                val sweepProgress = MathUtil.clamp01(countdownTimer / 3.2f)
                val angle = MathUtil.lerp(2.45f, 0f, MathUtil.smoothStep(0f, 1f, sweepProgress))
                val radius = MathUtil.lerp(5.8f, 4.9f, sweepProgress)
                val camHeight = MathUtil.lerp(1.45f, 1.85f, sweepProgress)
                val localOffset = (right * sin(angle) + fwd * (-cos(angle))) * radius + orthoUp * camHeight
                desiredEye = player.position + localOffset
                desiredTarget = player.position + fwd * MathUtil.lerp(0.8f, 7.0f, sweepProgress) + orthoUp * 0.85f
                desiredUp = orthoUp
                posStiffness = 8.5f
                lookStiffness = 10f
            }

            RacePhase.FINISHED -> {
                finishOrbitAngle += safeDt * 0.55f
                val orbitR = 6.2f
                desiredEye = player.position +
                    (right * sin(finishOrbitAngle) - fwd * cos(finishOrbitAngle)) * orbitR +
                    Vec3.UP * 2.15f
                desiredTarget = player.position + Vec3.UP * 0.75f
                desiredUp = Vec3.UP
                posStiffness = 6f
                lookStiffness = 10f
            }

            RacePhase.RACING -> {
                val (distBack, heightUp, lookAhead) = when (mode) {
                    CameraMode.CHASE_CLOSE -> Triple(
                        4.85f + speedNorm * 0.55f + airBlend * 1.45f - takedownPulse * 0.65f,
                        1.72f + airBlend * 0.55f,
                        7.8f
                    )
                    CameraMode.CHASE_FAR -> Triple(
                        6.85f + speedNorm * 0.75f + airBlend * 1.65f - takedownPulse * 0.8f,
                        2.45f + airBlend * 0.60f,
                        9.6f
                    )
                    CameraMode.BUMPER -> Triple(
                        -1.55f,
                        0.92f,
                        18.0f
                    )
                }

                if (mode == CameraMode.BUMPER) {
                    desiredEye = player.position - fwd * distBack + orthoUp * heightUp
                    desiredTarget = player.position + fwd * lookAhead + orthoUp * 0.65f
                    desiredUp = stabilizedUp
                    posStiffness = 28f
                    lookStiffness = 28f
                } else {
                    // Slight lateral lag when drifting so rear tail slides visibly into frame
                    val driftLag = right * (-MathUtil.clamp(player.driftAngleRad, -0.6f, 0.6f) * 1.35f)
                    desiredEye = player.position - fwd * distBack + stabilizedUp * heightUp + driftLag
                    desiredTarget = player.position + fwd * lookAhead + stabilizedUp * 0.95f
                    desiredUp = stabilizedUp
                }
            }
        }
        prevPhase = phase

        if (!initializedRace) {
            smoothEye = desiredEye
            smoothTarget = desiredTarget
            smoothUp = desiredUp
            initializedRace = true
        } else {
            val kp = 1f - exp(-posStiffness * safeDt)
            val kt = 1f - exp(-lookStiffness * safeDt)
            smoothEye = smoothEye.lerp(desiredEye, kp)
            smoothTarget = smoothTarget.lerp(desiredTarget, kt)
            smoothUp = smoothUp.lerp(desiredUp, kt).normalized()
        }

        // Corner roll banking
        val targetRoll = if (phase == RacePhase.RACING) {
            val driftRoll = MathUtil.clamp(player.driftAngleRad * 0.16f, -0.11f, 0.11f)
            val steerRoll = MathUtil.clamp(player.steerAngleRad * speedNorm * 0.10f, -0.07f, 0.07f)
            (driftRoll + steerRoll) * (1f - airBlend * 0.7f)
        } else {
            0f
        }
        smoothRollRad = MathUtil.lerp(smoothRollRad, targetRoll, 1f - exp(-7.5f * safeDt))

        // Trauma shake + subtle high-speed engine rumble
        val speedShake = if (phase == RacePhase.RACING && speedNorm > 0.70f) (speedNorm - 0.70f) * 0.045f else 0f
        val shakeMag = trauma * trauma * 0.34f + speedShake
        val shakeX = sin(shakeClock * 43.0f) * shakeMag
        val shakeY = cos(shakeClock * 37.0f) * shakeMag * 0.8f
        val shakeRoll = sin(shakeClock * 51.0f) * (trauma * trauma * 0.055f)

        val camFwd = (smoothTarget - smoothEye).normalized(fwd)
        val camRightBase = camFwd.cross(smoothUp).normalized(right)
        val camUpBase = camRightBase.cross(camFwd).normalized(smoothUp)

        val totalRoll = smoothRollRad + shakeRoll
        val cr = cos(totalRoll)
        val sr = sin(totalRoll)
        val rolledRight = (camRightBase * cr + camUpBase * sr).normalized()
        val rolledUp = (camUpBase * cr - camRightBase * sr).normalized()

        val finalEye = smoothEye + rolledRight * shakeX + rolledUp * shakeY
        val finalTarget = smoothTarget + rolledRight * (shakeX * 0.35f) + rolledUp * (shakeY * 0.35f)

        val view = Mat4.lookAt(finalEye, finalTarget, rolledUp)
        val proj = Mat4.perspective(smoothFov, aspect, 0.18f, 1250f)

        val speedBlur = if (phase == RacePhase.RACING) {
            val nitroBoost = if (player.nitroStage != NitroStage.NONE) 0.25f else 0f
            MathUtil.clamp01((player.speedKmh - 190f) / 240f + nitroBoost)
        } else {
            0f
        }

        return CameraOutput(
            viewMatrix = view,
            projMatrix = proj,
            eye = finalEye,
            target = finalTarget,
            up = rolledUp,
            right = rolledRight,
            forward = camFwd,
            fovDeg = smoothFov,
            speedBlur = speedBlur,
            shockwavePulse = shockwavePulse
        )
    }
}
