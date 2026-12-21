package com.nitroapex.racing3d.physics

import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.ParticleBurstEvent
import com.nitroapex.racing3d.core.ParticleBurstType
import com.nitroapex.racing3d.core.StuntSymbol
import com.nitroapex.racing3d.core.Vec3
import kotlin.math.abs
import kotlin.math.max

/**
 * Handles Oriented Bounding Box (OBB) car-to-car collision separation, momentum transfer,
 * takedown rules (high-speed impact, Shockwave blast, and barrier slam), and snag-free
 * track guardrail sliding with spark bursts.
 */
object CollisionSystem {

    const val WRECK_DURATION_SEC = 2.2f
    const val TAKEDOWN_IMPACT_THRESHOLD_KMH = 45f
    const val TAKEDOWN_NITRO_REWARD = 0.5f

    fun resolveAll(
        cars: List<VehicleBody>,
        spline: TrackSpline,
        onTakedown: ((attacker: VehicleBody, victim: VehicleBody) -> Unit)? = null,
        onStuntPopup: ((StuntSymbol, String) -> Unit)? = null,
        onParticleBurst: ((ParticleBurstEvent) -> Unit)? = null
    ) {
        // 1. OBB Car-to-car collisions
        val count = cars.size
        for (i in 0 until count) {
            val a = cars[i]
            if (a.isGhost || a.isEliminated) continue
            for (j in (i + 1) until count) {
                val b = cars[j]
                if (b.isGhost || b.isEliminated) continue
                resolveCarPair(a, b, onTakedown, onStuntPopup, onParticleBurst)
            }
        }

        // 2. Smooth track barrier sliding & wall-slam takedowns
        val carsById = HashMap<String, VehicleBody>(count)
        for (car in cars) {
            carsById[car.id] = car
        }
        for (car in cars) {
            if (car.isGhost || car.isEliminated) continue
            resolveTrackBarrier(car, carsById, spline, onTakedown, onStuntPopup, onParticleBurst)
        }
    }

    private fun resolveCarPair(
        a: VehicleBody,
        b: VehicleBody,
        onTakedown: ((VehicleBody, VehicleBody) -> Unit)?,
        onStuntPopup: ((StuntSymbol, String) -> Unit)?,
        onParticleBurst: ((ParticleBurstEvent) -> Unit)?
    ) {
        val halfHA = a.spec.visual.bodyHeight * 0.5f
        val halfHB = b.spec.visual.bodyHeight * 0.5f
        if (abs(a.position.y - b.position.y) > halfHA + halfHB + 0.65f) return

        val halfLA = a.spec.visual.bodyLength * 0.5f
        val halfWA = a.spec.visual.bodyWidth * 0.5f
        val halfLB = b.spec.visual.bodyLength * 0.5f
        val halfWB = b.spec.visual.bodyWidth * 0.5f

        val maxBroad = halfLA + halfLB + 1.5f
        val delta = b.position - a.position
        if (delta.lengthSq() > maxBroad * maxBroad) return

        val avgUp = (a.up + b.up).normalized(Vec3.UP)
        val deltaHoriz = delta - avgUp * delta.dot(avgUp)

        val fwdSep = abs(deltaHoriz.dot(a.forward))
        val latSep = abs(deltaHoriz.dot(a.right))
        val rearEndShunt = fwdSep > (halfWA + halfWB) * 0.85f && latSep < (halfWA + halfWB) * 0.65f

        val axes = arrayOf(a.forward, a.right, b.forward, b.right)
        var minOverlap = Float.POSITIVE_INFINITY
        var minAxis = Vec3.RIGHT

        for (rawAxis in axes) {
            val horizAxis = (rawAxis - avgUp * rawAxis.dot(avgUp))
            if (horizAxis.lengthSq() < 1e-6f) continue
            val axis = horizAxis.normalized()

            val rA = abs(a.forward.dot(axis)) * halfLA + abs(a.right.dot(axis)) * halfWA
            val rB = abs(b.forward.dot(axis)) * halfLB + abs(b.right.dot(axis)) * halfWB
            val dist = abs(deltaHoriz.dot(axis))
            val overlap = rA + rB - dist
            if (overlap <= 0f) return

            if (overlap < minOverlap) {
                minOverlap = overlap
                minAxis = if (deltaHoriz.dot(axis) < 0f) -axis else axis
            }
        }

        if (rearEndShunt) {
            val shuntAxis = (a.forward - avgUp * a.forward.dot(avgUp)).normalized(a.forward)
            val rA = abs(a.forward.dot(shuntAxis)) * halfLA + abs(a.right.dot(shuntAxis)) * halfWA
            val rB = abs(b.forward.dot(shuntAxis)) * halfLB + abs(b.right.dot(shuntAxis)) * halfWB
            val shuntOverlap = rA + rB - abs(deltaHoriz.dot(shuntAxis))
            if (shuntOverlap > 0f) {
                minOverlap = shuntOverlap
                minAxis = if (deltaHoriz.dot(shuntAxis) < 0f) -shuntAxis else shuntAxis
            }
        }

        if (!minOverlap.isFinite() || minOverlap <= 0f) return

        val invMassA = 1f / max(500f, a.spec.massKg)
        val invMassB = 1f / max(500f, b.spec.massKg)
        val invMassSum = invMassA + invMassB

        // Separate overlapping OBBs cleanly
        val push = minAxis * (minOverlap * 1.02f)
        a.position -= push * (invMassA / invMassSum)
        b.position += push * (invMassB / invMassSum)

        val relVel = b.velocity - a.velocity
        val velAlongNormal = relVel.dot(minAxis)
        val closingKmh = max(0f, -velAlongNormal) * 3.6f
        val relSpeedKmh = relVel.length() * 3.6f
        val effectiveImpactKmh = max(closingKmh, relSpeedKmh * 0.78f)

        if (velAlongNormal < 0f) {
            val restitution = 0.42f
            val jImpulse = -(1f + restitution) * velAlongNormal / invMassSum
            val impulseVec = minAxis * jImpulse
            a.velocity -= impulseVec * invMassA
            b.velocity += impulseVec * invMassB
            a.speedMps = a.velocity.length()
            b.speedMps = b.velocity.length()
        }

        val normImp = (max(effectiveImpactKmh, 15f) / 70f).coerceIn(0.15f, 1.5f)
        a.lastCollisionImpulse = max(a.lastCollisionImpulse, normImp)
        b.lastCollisionImpulse = max(b.lastCollisionImpulse, normImp)

        val contactPos = (a.position + b.position) * 0.5f + avgUp * 0.5f
        onParticleBurst?.invoke(
            ParticleBurstEvent(
                type = ParticleBurstType.SPARKS,
                position = contactPos,
                direction = avgUp,
                colorArgb = 0xFFFFC44D.toInt(),
                intensity = (effectiveImpactKmh / 80f).coerceIn(0.5f, 1.4f)
            )
        )

        if (a.isWrecked || b.isWrecked || a.spawnShieldTimer > 0f || b.spawnShieldTimer > 0f) {
            return
        }

        val aggA = a.velocity.dot(minAxis) + a.speedMps * 0.25f +
            (if (a.nitroStage == NitroStage.SHOCKWAVE) 55f else if (a.nitroStage != NitroStage.NONE) 10f else 0f) +
            (if (a.isPlayer) 2f else 0f)
        val aggB = b.velocity.dot(-minAxis) + b.speedMps * 0.25f +
            (if (b.nitroStage == NitroStage.SHOCKWAVE) 55f else if (b.nitroStage != NitroStage.NONE) 10f else 0f) +
            (if (b.isPlayer) 2f else 0f)

        val (attacker, victim) = if (aggA >= aggB) a to b else b to a
        victim.recentHitById = attacker.id
        victim.recentHitTimer = 1.3f

        val aShockwave = a.nitroStage == NitroStage.SHOCKWAVE && b.nitroStage != NitroStage.SHOCKWAVE
        val bShockwave = b.nitroStage == NitroStage.SHOCKWAVE && a.nitroStage != NitroStage.SHOCKWAVE
        val shockwaveHit = aShockwave || bShockwave
        val involvesHuman = a.isPlayer || b.isPlayer || a.isRemoteHuman || b.isRemoteHuman
        val impactLimitKmh = if (involvesHuman) TAKEDOWN_IMPACT_THRESHOLD_KMH else 92f
        val highSpeedHit = closingKmh > impactLimitKmh ||
            (effectiveImpactKmh > impactLimitKmh && closingKmh > 16f)

        if (shockwaveHit || highSpeedHit) {
            val realAttacker = when {
                aShockwave -> a
                bShockwave -> b
                else -> attacker
            }
            val realVictim = if (realAttacker === a) b else a
            executeTakedown(realAttacker, realVictim, onTakedown, onStuntPopup, onParticleBurst)
        }
    }

    private fun resolveTrackBarrier(
        car: VehicleBody,
        carsById: Map<String, VehicleBody>,
        spline: TrackSpline,
        onTakedown: ((VehicleBody, VehicleBody) -> Unit)?,
        onStuntPopup: ((StuntSymbol, String) -> Unit)?,
        onParticleBurst: ((ParticleBurstEvent) -> Unit)?
    ) {
        val proj = spline.projectToSpline(car.position, car.splineHintIndex)
        car.splineDistanceS = proj.distanceS
        car.lateralOffset = proj.lateralOffset
        car.splineHintIndex = proj.hintIndex

        val halfCarW = car.spec.visual.bodyWidth * 0.5f
        val lateralLimit = (proj.sample.halfWidth - halfCarW - 0.15f) +
            (if (car.isAirborne) 4.0f else 0f)

        if (abs(proj.lateralOffset) <= lateralLimit) return

        val sideSign = if (proj.lateralOffset > 0f) 1f else -1f
        val penetration = abs(proj.lateralOffset) - lateralLimit
        val wallOutward = proj.sample.right * sideSign

        car.position -= wallOutward * penetration
        car.lateralOffset = sideSign * lateralLimit

        val outwardSpeed = car.velocity.dot(wallOutward)
        if (outwardSpeed > 0f) {
            // Slide smoothly along the guardrail without snagging forward speed.
            car.velocity -= wallOutward * (outwardSpeed * 1.12f)
            val scrapeDamping = 1f - (outwardSpeed * 0.002f).coerceIn(0f, 0.05f)
            car.velocity = car.velocity * scrapeDamping
            car.speedMps = car.velocity.length()

            val noseIntoWall = car.forward.dot(wallOutward)
            if (noseIntoWall > 0.05f) {
                car.forward = (car.forward - wallOutward * (noseIntoWall * 0.85f))
                    .normalized(proj.sample.forward)
                car.syncBasis()
            }

            val wallImpactKmh = outwardSpeed * 3.6f
            if (wallImpactKmh > 12f) {
                car.lastCollisionImpulse = max(
                    car.lastCollisionImpulse,
                    (wallImpactKmh / 65f).coerceIn(0.15f, 1.3f)
                )
            }

            if ((wallImpactKmh > 10f || car.speedKmh > 55f) && car.guardSparkCooldown <= 0f) {
                car.guardSparkCooldown = 0.055f
                val sparkPos = car.position + wallOutward * (halfCarW * 0.9f) + proj.sample.up * 0.4f
                onParticleBurst?.invoke(
                    ParticleBurstEvent(
                        type = ParticleBurstType.SPARKS,
                        position = sparkPos,
                        direction = (-wallOutward + proj.sample.up * 0.45f).normalized(),
                        colorArgb = 0xFFFFB84D.toInt(),
                        intensity = (car.speedKmh / 240f).coerceIn(0.6f, 1.4f)
                    )
                )
            }

            // Wall-slam takedown if bumped into the barrier by an aggressive rival recently.
            val hitById = car.recentHitById
            if (!car.isWrecked && car.spawnShieldTimer <= 0f && hitById != null && car.recentHitTimer > 0f) {
                val attacker = carsById[hitById]
                val wallSlamThreshold = if (attacker != null && (attacker.isPlayer || attacker.isRemoteHuman || car.isPlayer)) 22f else 48f
                if (attacker != null && !attacker.isWrecked && !attacker.isEliminated && wallImpactKmh > wallSlamThreshold) {
                    car.recentHitById = null
                    car.recentHitTimer = 0f
                    executeTakedown(attacker, car, onTakedown, onStuntPopup, onParticleBurst)
                }
            }
        }
    }

    fun executeTakedown(
        attacker: VehicleBody,
        victim: VehicleBody,
        onTakedown: ((VehicleBody, VehicleBody) -> Unit)? = null,
        onStuntPopup: ((StuntSymbol, String) -> Unit)? = null,
        onParticleBurst: ((ParticleBurstEvent) -> Unit)? = null
    ) {
        if (victim.isWrecked || victim.isEliminated || victim.isGhost) return
        victim.triggerWreck(WRECK_DURATION_SEC)
        attacker.addNitro(TAKEDOWN_NITRO_REWARD)
        attacker.takedowns += 1

        onParticleBurst?.invoke(
            ParticleBurstEvent(
                type = ParticleBurstType.TAKEDOWN_EXPLOSION,
                position = victim.position + victim.up * 0.7f,
                direction = Vec3.UP,
                colorArgb = attacker.underglowArgb,
                intensity = 1.6f
            )
        )

        if (attacker.isPlayer) {
            onStuntPopup?.invoke(StuntSymbol.TAKEDOWN, victim.badge)
        }

        onTakedown?.invoke(attacker, victim)
    }
}
