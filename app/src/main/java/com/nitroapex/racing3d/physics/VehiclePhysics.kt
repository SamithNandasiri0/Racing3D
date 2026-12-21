package com.nitroapex.racing3d.physics

import com.nitroapex.racing3d.core.CarUpgradeState
import com.nitroapex.racing3d.core.DiffuserStyle
import com.nitroapex.racing3d.core.InputState
import com.nitroapex.racing3d.core.LightKitStyle
import com.nitroapex.racing3d.core.MathUtil
import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.ParticleBurstEvent
import com.nitroapex.racing3d.core.ParticleBurstType
import com.nitroapex.racing3d.core.RacerState
import com.nitroapex.racing3d.core.RampType
import com.nitroapex.racing3d.core.StuntSymbol
import com.nitroapex.racing3d.core.SupercarSpec
import com.nitroapex.racing3d.core.Vec3
import com.nitroapex.racing3d.core.WheelStyle
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Mutable per-car physics state driven at 120 Hz by [VehiclePhysics] and [CollisionSystem].
 */
class VehicleBody(
    val id: String,
    val badge: String,
    val spec: SupercarSpec,
    val upgrades: CarUpgradeState = CarUpgradeState(),
    val paintArgb: Int = spec.defaultPaintArgb,
    val underglowArgb: Int = spec.defaultUnderglowArgb,
    val isPlayer: Boolean = false,
    val isRemoteHuman: Boolean = false,
    val isGhost: Boolean = false,
    val isAi: Boolean = false,
    var wheelStyle: WheelStyle = WheelStyle.TWIN_5_SPOKE,
    var diffuserStyle: DiffuserStyle = DiffuserStyle.STOCK_AERO,
    var lightKitStyle: LightKitStyle = LightKitStyle.XENON_WHITE
) {
    var position: Vec3 = Vec3.ZERO
    var velocity: Vec3 = Vec3.ZERO
    var forward: Vec3 = Vec3.FORWARD
    var up: Vec3 = Vec3.UP
    var right: Vec3 = Vec3.RIGHT

    var speedMps: Float = 0f
    val speedKmh: Float get() = speedMps * 3.6f

    var steerAngleRad: Float = 0f
    var wheelSpinRad: Float = 0f
    var chassisPitchRad: Float = 0f
    var chassisRollRad: Float = 0f
    var barrelRollRad: Float = 0f
    var flatSpinRad: Float = 0f
    var spoilerDeploy: Float = 0f
    var brakeLightIntensity: Float = 0f

    var nitroLevel: Float = 0.45f
    var nitroStage: NitroStage = NitroStage.NONE
    var inPerfectNitroZone: Boolean = false

    var isDrifting: Boolean = false
    var driftAngleRad: Float = 0f
    var isAirborne: Boolean = false
    var isWrecked: Boolean = false
    var isEliminated: Boolean = false

    var rank: Int = 1
    var lap: Int = 1
    var splineDistanceS: Float = 0f
    var lateralOffset: Float = 0f
    var splineHintIndex: Int = -1

    var unwrappedS: Float = 0f
    var totalProgressMeters: Float = 0f
    var finishTimeMs: Long = 0L
    var finished: Boolean = false
    var eliminatedTimeMs: Long = 0L

    var gear: Int = 1
    var rpmNormalized: Float = 0.2f
    var takedowns: Int = 0

    // Race / telemetry tracking
    var checkpointMask: Int = 0
    var lapStartTimeMs: Long = 0L
    var bestLapMs: Long = 0L
    var topSpeedKmhRecorded: Int = 0
    var totalDriftMeters: Float = 0f
    var wrongWayTimer: Float = 0f
    var isWrongWay: Boolean = false

    // Transient gameplay timers
    var boostPadTimer: Float = 0f
    var slipstreamFactor: Float = 0f
    var wreckTimer: Float = 0f
    var spawnShieldTimer: Float = 0f
    var recentHitById: String? = null
    var recentHitTimer: Float = 0f
    var guardSparkCooldown: Float = 0f
    var lastCollisionImpulse: Float = 0f

    // AI tuning
    var aiSkillMultiplier: Float = 1f
    var rubberBandScale: Float = 1f
    var aiNitroCooldown: Float = 0f

    // Internal nitro & stunt state
    internal var simTimeSec: Float = 0f
    internal var nitroActiveElapsed: Float = 0f
    internal var lastNitroTapSeq: Int = 0
    internal var lastShockwaveSeq: Int = 0
    internal var lastTapSimTime: Float = -10f
    internal var preTapNitroLevel: Float = 0f

    internal var airborneElapsed: Float = 0f
    internal var barrelRollVelRad: Float = 0f
    internal var flatSpinVelRad: Float = 0f
    internal var accumulatedBarrelRoll: Float = 0f
    internal var accumulatedFlatSpin: Float = 0f
    internal var prevRampQuery: RampSurfaceQuery = RampSurfaceQuery(0f, 0f, null, false, null)

    internal var driftDirection: Float = 0f
    internal var driftReleaseTimer: Float = 0f
    internal var pitchVel: Float = 0f
    internal var rollVel: Float = 0f
    internal var shiftCooldown: Float = 0f
    internal var shiftBlipTimer: Float = 0f

    fun placeOnTrack(spline: TrackSpline, s: Float, lateral: Float, initialSpeedMps: Float = 0f) {
        val sample = spline.sampleAtDistance(s)
        val clampedLat = lateral.coerceIn(-(sample.halfWidth - 0.05f), sample.halfWidth - 0.05f)
        val ramp = spline.queryRampSurface(sample.distanceS, clampedLat)
        position = sample.position + sample.right * clampedLat + sample.up * ramp.heightOffset
        forward = sample.forward
        up = sample.up
        right = forward.cross(up).normalized(sample.right)
        velocity = forward * initialSpeedMps
        speedMps = abs(initialSpeedMps)
        splineDistanceS = sample.distanceS
        lateralOffset = clampedLat
        splineHintIndex = spline.projectToSpline(position).hintIndex
        isAirborne = false
        isDrifting = false
        driftAngleRad = 0f
        barrelRollRad = 0f
        flatSpinRad = 0f
        barrelRollVelRad = 0f
        flatSpinVelRad = 0f
        accumulatedBarrelRoll = 0f
        accumulatedFlatSpin = 0f
        prevRampQuery = ramp
    }

    fun triggerWreck(durationSec: Float = 2.2f) {
        if (isWrecked || isEliminated || isGhost) return
        isWrecked = true
        wreckTimer = durationSec
        nitroStage = NitroStage.NONE
        inPerfectNitroZone = false
        isDrifting = false
        driftAngleRad = 0f
        boostPadTimer = 0f
    }

    fun applyBoostPad() {
        boostPadTimer = 1.35f
        addNitro(0.12f)
    }

    fun addNitro(amount: Float) {
        nitroLevel = (nitroLevel + amount).coerceIn(0f, 1f)
    }

    fun syncBasis() {
        forward = forward.normalized(Vec3.FORWARD)
        right = forward.cross(up).normalized(Vec3.RIGHT)
        up = right.cross(forward).normalized(Vec3.UP)
    }

    fun toRacerState(): RacerState = RacerState(
        id = id,
        badge = badge,
        carId = spec.id,
        paintArgb = paintArgb,
        underglowArgb = underglowArgb,
        isPlayer = isPlayer,
        isRemoteHuman = isRemoteHuman,
        isGhost = isGhost,
        isAi = isAi,
        position = position,
        velocity = velocity,
        forward = forward,
        up = up,
        speedKmh = speedKmh,
        steerAngleRad = steerAngleRad,
        wheelSpinRad = wheelSpinRad,
        chassisPitchRad = chassisPitchRad,
        chassisRollRad = chassisRollRad,
        barrelRollRad = barrelRollRad,
        flatSpinRad = flatSpinRad,
        spoilerDeploy = spoilerDeploy,
        brakeLightIntensity = brakeLightIntensity,
        nitroLevel = nitroLevel,
        nitroStage = nitroStage,
        inPerfectNitroZone = inPerfectNitroZone,
        isDrifting = isDrifting,
        driftAngleRad = driftAngleRad,
        isAirborne = isAirborne,
        isWrecked = isWrecked,
        isEliminated = isEliminated,
        rank = rank,
        lap = lap,
        splineDistanceS = splineDistanceS,
        totalProgressMeters = totalProgressMeters,
        finishTimeMs = finishTimeMs,
        gear = gear,
        rpmNormalized = rpmNormalized,
        takedowns = takedowns,
        wheelStyle = wheelStyle,
        diffuserStyle = diffuserStyle,
        lightKitStyle = lightKitStyle
    )
}

/**
 * 120 Hz Asphalt-Nitro-style 3D vehicle physics engine featuring Pacejka lateral grip,
 * high-angle drifting with nitro recharge, sequential multi-gear transmission,
 * 3-stage nitro / shockwave, slipstream drafting, and 3D ballistic ramp stunts.
 */
object VehiclePhysics {
    const val FIXED_DT = 1f / 120f
    const val GRAVITY = 17.0f
    const val DRIFT_NITRO_RATE = 0.17f

    fun step(
        car: VehicleBody,
        dt: Float,
        input: InputState,
        spline: TrackSpline,
        onStuntPopup: ((StuntSymbol, String) -> Unit)? = null,
        onParticleBurst: ((ParticleBurstEvent) -> Unit)? = null
    ) {
        val safeDt = dt.coerceIn(0f, 0.25f)
        if (safeDt <= 0f) return
        var remaining = safeDt
        while (remaining > FIXED_DT * 1.05f) {
            stepSubstep(car, FIXED_DT, input, spline, onStuntPopup, onParticleBurst)
            remaining -= FIXED_DT
        }
        stepSubstep(car, remaining, input, spline, onStuntPopup, onParticleBurst)
    }

    fun stepSubstep(
        car: VehicleBody,
        dt: Float,
        rawInput: InputState,
        spline: TrackSpline,
        onStuntPopup: ((StuntSymbol, String) -> Unit)? = null,
        onParticleBurst: ((ParticleBurstEvent) -> Unit)? = null
    ) {
        if (dt <= 0f || car.isEliminated) return
        car.simTimeSec += dt

        val input = rawInput.copy(
            steer = MathUtil.clamp(rawInput.steer, -1f, 1f),
            throttle = MathUtil.clamp01(rawInput.throttle)
        )

        if (car.spawnShieldTimer > 0f) car.spawnShieldTimer = max(0f, car.spawnShieldTimer - dt)
        if (car.boostPadTimer > 0f) car.boostPadTimer = max(0f, car.boostPadTimer - dt)
        if (car.recentHitTimer > 0f) {
            car.recentHitTimer = max(0f, car.recentHitTimer - dt)
            if (car.recentHitTimer <= 0f) car.recentHitById = null
        }
        if (car.guardSparkCooldown > 0f) car.guardSparkCooldown = max(0f, car.guardSparkCooldown - dt)
        if (car.shiftCooldown > 0f) car.shiftCooldown = max(0f, car.shiftCooldown - dt)
        if (car.shiftBlipTimer > 0f) car.shiftBlipTimer = max(0f, car.shiftBlipTimer - dt)
        if (car.aiNitroCooldown > 0f) car.aiNitroCooldown = max(0f, car.aiNitroCooldown - dt)

        // Handle wrecked state and auto-respawn onto track centerline.
        if (car.isWrecked) {
            stepWrecked(car, dt, spline)
            return
        }

        // 1. Nitro 3-stage state machine
        updateNitroState(car, dt, input, onStuntPopup, onParticleBurst)

        // 2. Project current pose onto track spline
        val proj = spline.projectToSpline(car.position, car.splineHintIndex)
        car.splineDistanceS = proj.distanceS
        car.lateralOffset = proj.lateralOffset
        car.splineHintIndex = proj.hintIndex
        val sample = proj.sample
        val rampQuery = spline.queryRampSurface(proj.distanceS, proj.lateralOffset)

        // 3. Speed & target performance envelope
        val baseTopMps = (car.spec.effectiveTopSpeedKmh(car.upgrades) / 3.6f) *
            car.aiSkillMultiplier * car.rubberBandScale
        var nitroSpeedMult = when (car.nitroStage) {
            NitroStage.NONE -> 1.00f
            NitroStage.NORMAL -> 1.14f
            NitroStage.PERFECT -> 1.23f
            NitroStage.SHOCKWAVE -> 1.35f
        }
        var nitroAccelMult = when (car.nitroStage) {
            NitroStage.NONE -> 1.00f
            NitroStage.NORMAL -> 1.38f
            NitroStage.PERFECT -> 1.62f
            NitroStage.SHOCKWAVE -> 2.05f
        }
        if (car.boostPadTimer > 0f) {
            nitroSpeedMult = max(nitroSpeedMult, 1.24f)
            nitroAccelMult *= 1.40f
        }
        if (car.slipstreamFactor > 0f) {
            nitroSpeedMult += 0.08f * car.slipstreamFactor
            nitroAccelMult += 0.20f * car.slipstreamFactor
            car.addNitro(0.06f * car.slipstreamFactor * dt)
        }
        val maxAllowedMps = baseTopMps * nitroSpeedMult

        // 4. Airborne vs Grounded simulation
        if (car.isAirborne) {
            stepAirborne(car, dt, spline, proj, rampQuery, onStuntPopup, onParticleBurst)
        } else {
            stepGrounded(
                car, dt, input, spline, proj, sample, rampQuery,
                baseTopMps, maxAllowedMps, nitroAccelMult, onParticleBurst
            )
        }

        car.prevRampQuery = rampQuery
        car.speedMps = car.velocity.length()
        if (car.speedKmh.toInt() > car.topSpeedKmhRecorded) {
            car.topSpeedKmhRecorded = car.speedKmh.toInt()
        }

        // 5. Update sequential transmission & active aero spoiler
        updateTransmissionAndAero(car, dt, input, baseTopMps)

        // 6. Sanitize against any numeric anomaly
        sanitizeCarState(car, spline)
    }

    private fun stepWrecked(car: VehicleBody, dt: Float, spline: TrackSpline) {
        car.wreckTimer -= dt
        car.velocity = car.velocity * max(0f, 1f - 3.2f * dt)
        car.position += car.velocity * dt
        val proj = spline.projectToSpline(car.position, car.splineHintIndex)
        val surface = proj.sample.position + proj.sample.right * proj.lateralOffset
        if (car.position.y < surface.y) {
            car.position = car.position.withY(surface.y)
        }
        car.speedMps = car.velocity.length()
        car.rpmNormalized = MathUtil.lerp(car.rpmNormalized, 0.16f, dt * 8f)
        car.brakeLightIntensity = 1f
        car.spoilerDeploy = MathUtil.lerp(car.spoilerDeploy, 0f, dt * 6f)

        if (car.wreckTimer <= 0f) {
            car.isWrecked = false
            car.wreckTimer = 0f
            car.spawnShieldTimer = 1.6f
            car.placeOnTrack(
                spline = spline,
                s = proj.distanceS,
                lateral = proj.lateralOffset.coerceIn(-(proj.sample.halfWidth - 2.4f), proj.sample.halfWidth - 2.4f),
                initialSpeedMps = 36f
            )
            car.nitroLevel = max(car.nitroLevel, 0.25f)
            car.gear = min(3, car.spec.gearRatios.size)
        }
    }

    private fun updateNitroState(
        car: VehicleBody,
        dt: Float,
        input: InputState,
        onStuntPopup: ((StuntSymbol, String) -> Unit)?,
        onParticleBurst: ((ParticleBurstEvent) -> Unit)?
    ) {
        val shockTriggered = input.shockwaveTriggerSeq != car.lastShockwaveSeq
        val tapTriggered = input.nitroTapSeq != car.lastNitroTapSeq
        car.lastShockwaveSeq = input.shockwaveTriggerSeq
        car.lastNitroTapSeq = input.nitroTapSeq

        val fastDoubleTap = tapTriggered &&
            car.nitroStage == NitroStage.NORMAL &&
            (car.simTimeSec - car.lastTapSimTime) <= 0.35f &&
            car.preTapNitroLevel >= 0.95f

        if ((shockTriggered && (car.nitroLevel >= 0.95f || (car.preTapNitroLevel >= 0.95f && (car.simTimeSec - car.lastTapSimTime) <= 0.36f))) ||
            fastDoubleTap
        ) {
            if (car.nitroStage != NitroStage.SHOCKWAVE) {
                car.nitroStage = NitroStage.SHOCKWAVE
                car.inPerfectNitroZone = false
                car.nitroActiveElapsed = 0f
                car.lastTapSimTime = car.simTimeSec
                onStuntPopup?.invoke(StuntSymbol.SHOCKWAVE, "")
                onParticleBurst?.invoke(
                    ParticleBurstEvent(
                        type = ParticleBurstType.SHOCKWAVE_BLAST,
                        position = car.position + car.up * 0.6f,
                        direction = -car.forward,
                        colorArgb = 0xFFE100FF.toInt(),
                        intensity = 1.6f
                    )
                )
            }
        } else if (tapTriggered) {
            when (car.nitroStage) {
                NitroStage.NONE -> {
                    if (car.nitroLevel >= 0.15f) {
                        car.preTapNitroLevel = car.nitroLevel
                        car.lastTapSimTime = car.simTimeSec
                        car.nitroStage = NitroStage.NORMAL
                        car.nitroActiveElapsed = 0f
                        car.inPerfectNitroZone = false
                        onParticleBurst?.invoke(
                            ParticleBurstEvent(
                                type = ParticleBurstType.NITRO_IGNITE,
                                position = car.position - car.forward * (car.spec.visual.bodyLength * 0.48f) + car.up * 0.45f,
                                direction = -car.forward,
                                colorArgb = 0xFF00F0FF.toInt(),
                                intensity = 1.0f
                            )
                        )
                    }
                }

                NitroStage.NORMAL -> {
                    if (car.inPerfectNitroZone) {
                        car.nitroStage = NitroStage.PERFECT
                        car.inPerfectNitroZone = false
                        onStuntPopup?.invoke(StuntSymbol.PERFECT_NITRO, "")
                        onParticleBurst?.invoke(
                            ParticleBurstEvent(
                                type = ParticleBurstType.NITRO_IGNITE,
                                position = car.position - car.forward * (car.spec.visual.bodyLength * 0.48f) + car.up * 0.45f,
                                direction = -car.forward,
                                colorArgb = 0xFFFFAA00.toInt(),
                                intensity = 1.35f
                            )
                        )
                    } else if (car.nitroActiveElapsed > 0.35f) {
                        car.nitroStage = NitroStage.NONE
                        car.inPerfectNitroZone = false
                    }
                    car.lastTapSimTime = car.simTimeSec
                }

                NitroStage.PERFECT -> {
                    car.nitroStage = NitroStage.NONE
                    car.inPerfectNitroZone = false
                    car.lastTapSimTime = car.simTimeSec
                }

                NitroStage.SHOCKWAVE -> Unit
            }
        }

        if (car.nitroStage == NitroStage.NORMAL) {
            car.nitroActiveElapsed += dt
            car.inPerfectNitroZone = car.nitroActiveElapsed in 0.16f..1.10f && car.nitroLevel > 0.05f
        } else {
            car.inPerfectNitroZone = false
        }

        val baseDrain = when (car.nitroStage) {
            NitroStage.NONE -> 0f
            NitroStage.NORMAL -> 0.20f
            NitroStage.PERFECT -> 0.16f
            NitroStage.SHOCKWAVE -> 0.30f
        }
        if (baseDrain > 0f) {
            val upgradeDrainFactor = 1f / (1f + car.upgrades.nitroLevel * 0.04f)
            val nitroEfficiency = 85f / max(60f, car.spec.effectiveNitro(car.upgrades))
            car.nitroLevel = max(0f, car.nitroLevel - baseDrain * upgradeDrainFactor * nitroEfficiency * dt)
            if (car.nitroLevel <= 0.001f) {
                car.nitroLevel = 0f
                car.nitroStage = NitroStage.NONE
                car.inPerfectNitroZone = false
            }
        }
    }

    private fun stepGrounded(
        car: VehicleBody,
        dt: Float,
        input: InputState,
        spline: TrackSpline,
        proj: SplineProjection,
        sample: SplineSample,
        rampQuery: RampSurfaceQuery,
        baseTopMps: Float,
        maxAllowedMps: Float,
        nitroAccelMult: Float,
        onParticleBurst: ((ParticleBurstEvent) -> Unit)?
    ) {
        // Check ramp launch edge before ground clamping!
        val prevRamp = car.prevRampQuery
        val currentFwdSpeed = car.velocity.dot(car.forward)
        val leftRampLip = prevRamp.rampType != null &&
            (prevRamp.nearRampEnd && (rampQuery.rampType == null || rampQuery.heightOffset < prevRamp.heightOffset - 0.35f))
        if (leftRampLip && currentFwdSpeed * 3.6f > 60f) {
            launchFromRamp(car, prevRamp, sample, currentFwdSpeed)
            return
        }

        // Align surface normal with road banking + ramp pitch
        var targetUp = sample.up
        if (rampQuery.rampType != null && rampQuery.rampPitchRad > 0.001f) {
            val cp = cos(rampQuery.rampPitchRad)
            val sp = sin(rampQuery.rampPitchRad)
            targetUp = (sample.up * cp - sample.forward * sp).normalized(sample.up)
        }
        car.up = car.up.lerp(targetUp, min(1f, dt * 16f)).normalized(targetUp)
        // Project forward perpendicular to new up
        car.forward = (car.forward - car.up * car.forward.dot(car.up)).normalized(sample.forward)
        car.right = car.forward.cross(car.up).normalized(sample.right)

        val preVFwd = car.velocity.dot(car.forward)
        val currentKmh = abs(preVFwd) * 3.6f

        // Drift state machine
        val wantsSteer = abs(input.steer) > 0.18f
        if (!car.isDrifting) {
            if (input.brakeOrDrift && wantsSteer && currentKmh > 60f) {
                car.isDrifting = true
                car.driftDirection = sign(input.steer)
                car.driftReleaseTimer = 0f
            }
        } else {
            val counterSteer = input.steer * car.driftDirection < -0.25f
            if (currentKmh < 40f) {
                car.isDrifting = false
                car.driftDirection = 0f
            } else if (counterSteer) {
                car.driftReleaseTimer += dt * 2.5f
                if (abs(car.driftAngleRad) < 0.10f || car.driftReleaseTimer > 0.22f) {
                    car.isDrifting = false
                    car.driftDirection = 0f
                    // Crisp counter-steer exit traction snap
                    car.velocity = car.forward * max(preVFwd, car.velocity.length() * 0.96f)
                }
            } else if (!input.brakeOrDrift) {
                car.driftReleaseTimer += dt
                if (car.driftReleaseTimer > 0.22f && abs(car.driftAngleRad) < 0.18f) {
                    car.isDrifting = false
                    car.driftDirection = 0f
                } else if (car.driftReleaseTimer > 0.55f) {
                    car.isDrifting = false
                    car.driftDirection = 0f
                }
            } else {
                car.driftReleaseTimer = 0f
            }
        }

        // Visual front wheel steering angle
        val handlingMult = car.spec.effectiveHandling(car.upgrades) / 80f
        val speedSteerScale = MathUtil.lerp(1.0f, 0.56f, MathUtil.clamp01(currentKmh / 360f))
        val targetSteerVisual = input.steer * (if (car.isDrifting) 0.46f else 0.36f * speedSteerScale)
        car.steerAngleRad = MathUtil.lerp(car.steerAngleRad, targetSteerVisual, min(1f, dt * 16f))

        // Yaw angular rate
        val maxYawRate = (1.30f + 0.34f * handlingMult) * speedSteerScale
        val yawRate = if (car.isDrifting) {
            val driftSteerBlend = input.steer * 0.68f + car.driftDirection * 0.42f
            driftSteerBlend * maxYawRate * 1.28f
        } else {
            val lowSpeedRamp = MathUtil.clamp01(abs(preVFwd) / 6f)
            input.steer * maxYawRate * lowSpeedRamp
        }

        // Preserve pre-rotation velocity components for crisp non-drift tracking,
        // and project AFTER chassis rotation during drift so real inertial slip develops.
        val preVLat = car.velocity.dot(car.right)

        // Rotate car forward and right around car.up
        val dYaw = yawRate * dt
        if (abs(dYaw) > 1e-6f) {
            val cy = cos(dYaw)
            val sy = sin(dYaw)
            car.forward = (car.forward * cy + car.right * sy).normalized(car.forward)
            car.right = car.forward.cross(car.up).normalized(car.right)
        }

        val vFwd = if (car.isDrifting) car.velocity.dot(car.forward) else preVFwd
        val vLat = if (car.isDrifting) car.velocity.dot(car.right) else preVLat

        // Longitudinal drive, braking, and calibrated aerodynamic drag
        val accelScale = car.spec.effectiveAccel(car.upgrades) / 80f
        val baseDriveAccel = 17.5f * accelScale
        val dragK = (0.45f * baseDriveAccel) / max(100f, baseTopMps * baseTopMps)

        val isBraking = input.brakeOrDrift && !car.isDrifting
        car.brakeLightIntensity = when {
            isBraking -> 1.0f
            car.isDrifting -> 0.7f
            input.throttle < 0.05f && vFwd > 5f -> 0.4f
            else -> 0f
        }

        val speedRatio = (vFwd / max(1f, maxAllowedMps)).coerceIn(0f, 1.35f)
        val gearCount = max(1, car.spec.gearRatios.size)
        val gearTorqueBonus = 1f + 0.14f * (gearCount - car.gear).toFloat() / gearCount.toFloat()
        val shiftTorqueMul = if (car.shiftBlipTimer > 0f) 0.88f else 1f

        var driveAccel = if (isBraking) {
            if (vFwd > 0.5f) -34f else 0f
        } else {
            val envelope = max(0f, 1f - 0.55f * speedRatio)
            val effectiveThrottle = if (car.nitroStage != NitroStage.NONE) max(0.85f, input.throttle) else input.throttle
            baseDriveAccel * nitroAccelMult * gearTorqueBonus * shiftTorqueMul * envelope * effectiveThrottle
        }

        // Prevent nitro/boost from pushing above maxAllowedMps
        if (vFwd > maxAllowedMps && driveAccel > 0f) {
            driveAccel = 0f
        }

        val aeroDragAccel = dragK * vFwd * abs(vFwd)
        val rollingResistance = if (abs(vFwd) > 0.2f) 0.65f * sign(vFwd) else 0f
        val driftScrub = if (car.isDrifting && car.nitroStage == NitroStage.NONE) {
            0.09f * abs(sin(car.driftAngleRad)) * vFwd
        } else {
            0f
        }
        val slopeGravityAccel = -GRAVITY * car.forward.y

        var newVFwd = vFwd + (driveAccel - aeroDragAccel - rollingResistance - driftScrub + slopeGravityAccel) * dt
        if (isBraking && vFwd >= 0f && newVFwd < 0f) {
            newVFwd = 0f
        }

        // Pacejka Magic Formula lateral tire force
        val alpha = atan2(-vLat, max(3f, abs(vFwd)))
        val pacejkaB = if (car.isDrifting) 3.4f else 6.8f
        val pacejkaC = 1.45f
        val pacejkaE = 0.30f
        val bx = pacejkaB * alpha
        val pacejkaShape = sin(pacejkaC * atan(bx - pacejkaE * (bx - atan(bx))))
        val downforceAccel = (car.spec.downforceFactor * 0.0022f * vFwd * abs(vFwd)) /
            max(0.6f, car.spec.massKg / 1400f)
        val muPeak = (if (car.isDrifting) 0.72f else 2.28f) * handlingMult
        val maxLatAccel = (9.81f + downforceAccel) * muPeak
        val latAccel = maxLatAccel * pacejkaShape

        var newVLat = vLat + latAccel * dt
        if (!car.isDrifting && abs(vLat) > 0.001f && sign(newVLat) != sign(vLat) && abs(input.steer) < 0.05f) {
            newVLat = 0f
        }

        // Bound maximum drift slip angle cleanly so cars remain controllably balanced
        val currentDriftAngle = atan2(-newVLat, max(5f, newVFwd))
        if (car.isDrifting) {
            val clampedAngle = currentDriftAngle.coerceIn(-0.68f, 0.68f)
            if (abs(currentDriftAngle - clampedAngle) > 1e-4f && newVFwd > 5f) {
                newVLat = -newVFwd * kotlin.math.tan(clampedAngle)
            }
            car.driftAngleRad = clampedAngle

            // Asphalt drift nitro refill (+0.17f/s) & drift distance tracking
            if (currentKmh > 55f) {
                val nitroStatMult = 0.92f + 0.08f * (car.spec.effectiveNitro(car.upgrades) / 80f)
                car.addNitro(max(DRIFT_NITRO_RATE, DRIFT_NITRO_RATE * nitroStatMult) * dt)
                car.totalDriftMeters += abs(newVFwd) * dt
            }
        } else {
            car.driftAngleRad = MathUtil.lerp(car.driftAngleRad, currentDriftAngle.coerceIn(-0.22f, 0.22f), min(1f, dt * 14f))
        }

        // Reconstruct world velocity along road plane
        car.velocity = car.forward * newVFwd + car.right * newVLat

        // Integrate position and snap vertically onto road / ramp surface
        car.position += car.velocity * dt
        val postProj = spline.projectToSpline(car.position, car.splineHintIndex)
        car.splineDistanceS = postProj.distanceS
        car.lateralOffset = postProj.lateralOffset
        car.splineHintIndex = postProj.hintIndex

        val postRamp = spline.queryRampSurface(postProj.distanceS, postProj.lateralOffset)
        val targetSurfacePos = postProj.sample.position +
            postProj.sample.right * postProj.lateralOffset +
            postProj.sample.up * postRamp.heightOffset
        val verticalGap = (car.position - targetSurfacePos).dot(postProj.sample.up)

        // Launch off ramp lip or steep downhill crest if car exits ramp or lifts > 0.65m above road
        val rampAtLip = when {
            rampQuery.rampType != null && postRamp.rampType == null -> rampQuery
            prevRamp.rampType != null && postRamp.rampType == null && prevRamp.nearRampEnd -> prevRamp
            else -> null
        }
        if (rampAtLip != null && newVFwd * 3.6f > 60f) {
            launchFromRamp(car, rampAtLip, postProj.sample, newVFwd)
        } else if (verticalGap > 0.65f && postRamp.rampType == null && newVFwd * 3.6f > 180f) {
            car.isAirborne = true
            car.airborneElapsed = 0f
            car.barrelRollVelRad = 0f
            car.flatSpinVelRad = 0f
        } else {
            car.position -= postProj.sample.up * verticalGap
        }

        // Check boost pad trigger
        if (car.boostPadTimer <= 0f) {
            val pad = spline.queryBoostPad(postProj.distanceS, postProj.lateralOffset)
            if (pad != null) {
                car.applyBoostPad()
                onParticleBurst?.invoke(
                    ParticleBurstEvent(
                        type = ParticleBurstType.NITRO_IGNITE,
                        position = car.position + car.up * 0.3f,
                        direction = -car.forward,
                        colorArgb = 0xFF00F0FF.toInt(),
                        intensity = 1.25f
                    )
                )
            }
        }

        // Wheel spin & spring-damped suspension pitch/roll
        car.wheelSpinRad = (car.wheelSpinRad + (newVFwd / max(0.25f, car.spec.visual.wheelRadius)) * dt) %
            MathUtil.TWO_PI_F

        val longAccel = (newVFwd - vFwd) / dt
        val targetPitch = MathUtil.clamp(longAccel * 0.0028f + postRamp.rampPitchRad * 0.55f, -0.14f, 0.24f)
        val targetRoll = MathUtil.clamp(-latAccel * 0.0032f, -0.11f, 0.11f)
        stepSuspensionSprings(car, dt, targetPitch, targetRoll)
    }

    private fun launchFromRamp(
        car: VehicleBody,
        rampQuery: RampSurfaceQuery,
        sample: SplineSample,
        fwdSpeed: Float
    ) {
        car.isAirborne = true
        car.airborneElapsed = 0f
        car.barrelRollRad = 0f
        car.flatSpinRad = 0f
        car.accumulatedBarrelRoll = 0f
        car.accumulatedFlatSpin = 0f

        val pitch = max(0.18f, rampQuery.rampPitchRad)
        val launchUpSpeed = MathUtil.clamp(6.0f + fwdSpeed * sin(pitch) * 0.28f, 7.0f, 12.8f)
        val horizVel = car.velocity - sample.up * car.velocity.dot(sample.up)
        car.velocity = horizVel + sample.up * launchUpSpeed

        when (rampQuery.rampType) {
            RampType.BARREL_ROLL -> {
                val rampLat = rampQuery.rampSpec?.lateralOffset ?: 0f
                val rollSign = if (rampLat < 0f) -1f else 1f
                car.barrelRollVelRad = rollSign * 7.4f
                car.flatSpinVelRad = 0f
            }

            RampType.FLAT_JUMP -> {
                car.barrelRollVelRad = 0f
                if (car.isDrifting || abs(car.driftAngleRad) > 0.14f) {
                    val spinSign = if (car.driftDirection != 0f) car.driftDirection else if (car.driftAngleRad >= 0f) 1f else -1f
                    car.flatSpinVelRad = spinSign * 6.8f
                } else {
                    car.flatSpinVelRad = 0f
                }
            }

            null -> {
                car.barrelRollVelRad = 0f
                car.flatSpinVelRad = 0f
            }
        }
        car.isDrifting = false
    }

    private fun stepAirborne(
        car: VehicleBody,
        dt: Float,
        spline: TrackSpline,
        proj: SplineProjection,
        rampQuery: RampSurfaceQuery,
        onStuntPopup: ((StuntSymbol, String) -> Unit)?,
        onParticleBurst: ((ParticleBurstEvent) -> Unit)?
    ) {
        car.airborneElapsed += dt

        // Gravity & mild air drag
        car.velocity += Vec3(0f, -GRAVITY - 0.15f * car.velocity.y, 0f) * dt
        car.position += car.velocity * dt

        // Stunt rotations
        if (abs(car.barrelRollVelRad) > 0.01f) {
            val dRoll = car.barrelRollVelRad * dt
            car.barrelRollRad += dRoll
            car.accumulatedBarrelRoll += abs(dRoll)
        }
        if (abs(car.flatSpinVelRad) > 0.01f) {
            val dSpin = car.flatSpinVelRad * dt
            car.flatSpinRad += dSpin
            car.accumulatedFlatSpin += abs(dSpin)
        }

        // Level chassis attitude gently in air
        car.up = car.up.lerp(proj.sample.up, min(1f, dt * 3.5f)).normalized(Vec3.UP)
        car.forward = (car.forward - car.up * car.forward.dot(car.up)).normalized(proj.sample.forward)
        car.right = car.forward.cross(car.up).normalized(proj.sample.right)
        car.wheelSpinRad = (car.wheelSpinRad + (car.speedMps * 0.7f / max(0.25f, car.spec.visual.wheelRadius)) * dt) %
            MathUtil.TWO_PI_F

        val postProj = spline.projectToSpline(car.position, car.splineHintIndex)
        car.splineDistanceS = postProj.distanceS
        car.lateralOffset = postProj.lateralOffset
        car.splineHintIndex = postProj.hintIndex

        val postRamp = spline.queryRampSurface(postProj.distanceS, postProj.lateralOffset)
        val groundPos = postProj.sample.position +
            postProj.sample.right * postProj.lateralOffset +
            postProj.sample.up * postRamp.heightOffset
        val heightAbove = (car.position - groundPos).dot(postProj.sample.up)
        val verticalVel = car.velocity.dot(postProj.sample.up)

        // Check clean ground touchdown
        if (car.airborneElapsed > 0.14f && heightAbove <= 0.06f && verticalVel <= 0.5f) {
            car.position = groundPos
            if (verticalVel < 0f) {
                car.velocity -= postProj.sample.up * verticalVel
            }
            car.isAirborne = false

            // Suspension landing compression
            car.pitchVel -= 1.35f
            car.chassisPitchRad = -0.09f

            // Stunt completion rewards
            val barrelRolls = if (car.accumulatedBarrelRoll >= 4.4f) {
                max(1, ((car.accumulatedBarrelRoll + 1.1f) / MathUtil.TWO_PI_F).toInt())
            } else {
                0
            }
            val flatSpins = if (car.accumulatedFlatSpin >= 4.4f) {
                max(1, ((car.accumulatedFlatSpin + 1.1f) / MathUtil.TWO_PI_F).toInt())
            } else {
                0
            }

            if (barrelRolls >= 1) {
                car.addNitro(0.28f * barrelRolls)
                onStuntPopup?.invoke(StuntSymbol.BARREL_ROLL, "${barrelRolls * 360}")
            }
            if (flatSpins >= 1) {
                car.addNitro(0.24f * flatSpins)
                onStuntPopup?.invoke(StuntSymbol.FLAT_SPIN, "${flatSpins * 360}")
            }

            car.barrelRollRad = 0f
            car.flatSpinRad = 0f
            car.barrelRollVelRad = 0f
            car.flatSpinVelRad = 0f
            car.accumulatedBarrelRoll = 0f
            car.accumulatedFlatSpin = 0f

            onParticleBurst?.invoke(
                ParticleBurstEvent(
                    type = ParticleBurstType.LANDING_DUST,
                    position = car.position,
                    direction = postProj.sample.up,
                    colorArgb = 0xFFD8DEE9.toInt(),
                    intensity = 1.0f
                )
            )
        } else {
            stepSuspensionSprings(car, dt, 0.08f, 0f)
        }
    }

    private fun stepSuspensionSprings(car: VehicleBody, dt: Float, targetPitch: Float, targetRoll: Float) {
        val kSpring = 55f
        val cDamp = 11f
        val pitchAcc = (targetPitch - car.chassisPitchRad) * kSpring - car.pitchVel * cDamp
        car.pitchVel += pitchAcc * dt
        car.chassisPitchRad = MathUtil.clamp(car.chassisPitchRad + car.pitchVel * dt, -0.18f, 0.28f)

        val rollAcc = (targetRoll - car.chassisRollRad) * kSpring - car.rollVel * cDamp
        car.rollVel += rollAcc * dt
        car.chassisRollRad = MathUtil.clamp(car.chassisRollRad + car.rollVel * dt, -0.15f, 0.15f)
    }

    private fun updateTransmissionAndAero(car: VehicleBody, dt: Float, input: InputState, baseTopMps: Float) {
        val ratios = car.spec.gearRatios
        val numGears = max(1, ratios.size)
        car.gear = car.gear.coerceIn(1, numGears)
        val topRatio = ratios.last()
        val currRatio = ratios[car.gear - 1]

        val rawRpm = (car.speedMps / max(1f, baseTopMps)) * (currRatio / max(0.1f, topRatio)) * 0.94f
        val loadBonus = if (car.isAirborne || car.isDrifting) input.throttle * 0.12f else input.throttle * 0.05f
        val targetRpm = MathUtil.clamp(0.18f + rawRpm + loadBonus, 0.16f, 1.0f)
        car.rpmNormalized = MathUtil.lerp(car.rpmNormalized, targetRpm, min(1f, dt * 18f))

        if (car.shiftCooldown <= 0f) {
            if (car.gear < numGears && rawRpm > 0.91f && car.speedMps > 5f) {
                car.gear++
                car.shiftCooldown = 0.16f
                car.shiftBlipTimer = 0.08f
            } else if (car.gear > 1) {
                val lowerRatio = ratios[car.gear - 2]
                val lowerRpm = (car.speedMps / max(1f, baseTopMps)) * (lowerRatio / max(0.1f, topRatio)) * 0.94f
                if (rawRpm < 0.42f && lowerRpm < 0.85f) {
                    car.gear--
                    car.shiftCooldown = 0.16f
                }
            }
        }

        // Active aerodynamic spoiler deployment
        val speedDeploy = MathUtil.smoothStep(75f, 240f, car.speedKmh) * 0.65f
        val activeDeploy = when {
            car.brakeLightIntensity > 0.5f -> 1.0f
            car.nitroStage != NitroStage.NONE -> 0.95f
            car.isDrifting -> 0.85f
            else -> speedDeploy
        }
        car.spoilerDeploy = MathUtil.lerp(car.spoilerDeploy, activeDeploy.coerceIn(0f, 1f), min(1f, dt * 9f))
    }

    private fun sanitizeCarState(car: VehicleBody, spline: TrackSpline) {
        if (!car.position.x.isFinite() || !car.position.y.isFinite() || !car.position.z.isFinite() ||
            !car.velocity.x.isFinite() || !car.velocity.y.isFinite() || !car.velocity.z.isFinite() ||
            !car.forward.x.isFinite() || !car.up.x.isFinite()
        ) {
            car.placeOnTrack(spline, car.splineDistanceS, 0f, 25f)
        }
    }
}
