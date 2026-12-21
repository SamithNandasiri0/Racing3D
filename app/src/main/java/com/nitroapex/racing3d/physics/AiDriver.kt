package com.nitroapex.racing3d.physics

import com.nitroapex.racing3d.core.InputState
import com.nitroapex.racing3d.core.MathUtil
import com.nitroapex.racing3d.core.NitroStage
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * Lookahead spline curvature AI driver that steers toward apexes, boost pads, active nitro bottles,
 * and ramps, brakes or drifts into sharp bends, avoids wrecked/slow rivals, fires 3-stage nitro
 * on straights, and applies gentle fair rubber-banding.
 */
class AiDriver(val slotIndex: Int) {

    private var nitroTapSeq: Int = 0
    private var shockwaveTriggerSeq: Int = 0
    private var perfectTapAttempted: Boolean = false
    private var shockwavePending: Boolean = false
    private var shockwaveTimer: Float = 0f

    private val preferredLaneOffset: Float = when (slotIndex % 5) {
        0 -> -2.4f
        1 -> 2.4f
        2 -> 0f
        3 -> -1.2f
        else -> 1.5f
    }

    val baseSkillMultiplier: Float = when (slotIndex % 5) {
        0 -> 1.01f
        1 -> 0.985f
        2 -> 0.96f
        3 -> 0.935f
        else -> 0.91f
    }

    fun computeInput(
        car: VehicleBody,
        allCars: List<VehicleBody>,
        spline: TrackSpline,
        activeBottleIds: Set<Int>,
        playerProgressMeters: Float?,
        dt: Float
    ): InputState {
        if (car.isWrecked || car.isEliminated) {
            shockwavePending = false
            return InputState(
                steer = 0f,
                throttle = 0f,
                brakeOrDrift = false,
                nitroTapSeq = nitroTapSeq,
                shockwaveTriggerSeq = shockwaveTriggerSeq
            )
        }

        // 1. Gentle, fair rubber-banding against human player
        if (playerProgressMeters != null && !car.isPlayer) {
            val gap = car.totalProgressMeters - playerProgressMeters
            val targetRubber = when {
                gap < -70f -> 1f + MathUtil.clamp((-gap - 70f) / 360f, 0f, 0.11f)
                gap > 110f -> 1f - MathUtil.clamp((gap - 110f) / 360f, 0f, 0.08f)
                else -> 1.0f
            }
            car.rubberBandScale = MathUtil.lerp(car.rubberBandScale, targetRubber, MathUtil.clamp01(dt * 2.5f))
        }

        // 2. Multi-point lookahead spline curvature sampling
        val d1 = 15f + car.speedMps * 0.34f
        val d2 = 34f + car.speedMps * 0.62f
        val d3 = 58f + car.speedMps * 0.85f

        val s1 = spline.sampleAtDistance(car.splineDistanceS + d1)
        val s2 = spline.sampleAtDistance(car.splineDistanceS + d2)
        val s3 = spline.sampleAtDistance(car.splineDistanceS + d3)

        val maxAbsCurv = max(abs(s1.curvature), max(abs(s2.curvature), abs(s3.curvature)))
        val safeHalf = max(3.0f, s1.halfWidth - 2.2f)

        // 3. Determine optimal target lateral offset (apex + pickups/ramps + obstacle avoidance)
        var targetLat = preferredLaneOffset * 0.55f
        if (abs(s2.curvature) > 0.004f) {
            targetLat = sign(s2.curvature) * (safeHalf * 0.58f)
        }

        if (maxAbsCurv < 0.015f) {
            var bestScore = 0f
            var bestFeatureLat = targetLat

            for (pad in spline.spec.boostPads) {
                val ds = MathUtil.signedSplineDelta(car.splineDistanceS, pad.distanceS, spline.totalLength)
                if (ds in 6f..65f) {
                    val latCost = abs(pad.lateralOffset - car.lateralOffset)
                    if (latCost < 7.5f) {
                        val score = 14f - latCost - ds * 0.08f
                        if (score > bestScore) {
                            bestScore = score
                            bestFeatureLat = pad.lateralOffset
                        }
                    }
                }
            }

            if (car.nitroLevel < 0.92f) {
                for (bottle in spline.spec.nitroBottles) {
                    if (!activeBottleIds.contains(bottle.id)) continue
                    val ds = MathUtil.signedSplineDelta(car.splineDistanceS, bottle.distanceS, spline.totalLength)
                    if (ds in 6f..60f) {
                        val latCost = abs(bottle.lateralOffset - car.lateralOffset)
                        if (latCost < 7.0f) {
                            val value = if (bottle.isGold) 15f else 10f
                            val score = value - latCost - ds * 0.08f
                            if (score > bestScore) {
                                bestScore = score
                                bestFeatureLat = bottle.lateralOffset
                            }
                        }
                    }
                }
            }

            if (car.speedKmh > 130f && car.nitroLevel < 0.88f) {
                for (ramp in spline.spec.ramps) {
                    val ds = MathUtil.signedSplineDelta(car.splineDistanceS, ramp.distanceS, spline.totalLength)
                    if (ds in 8f..68f) {
                        val latCost = abs(ramp.lateralOffset - car.lateralOffset)
                        if (latCost < 6.0f) {
                            val score = 11.5f - latCost - ds * 0.08f
                            if (score > bestScore) {
                                bestScore = score
                                bestFeatureLat = ramp.lateralOffset
                            }
                        }
                    }
                }
            }

            if (bestScore > 0f) {
                targetLat = bestFeatureLat
            }
        }

        // Avoid wrecked or blocking cars ahead
        for (other in allCars) {
            if (other === car || other.isGhost || other.isEliminated) continue
            val aheadDist = MathUtil.signedSplineDelta(car.splineDistanceS, other.splineDistanceS, spline.totalLength)
            if (aheadDist in 2.5f..38f) {
                val latDiff = other.lateralOffset - targetLat
                val isHazard = other.isWrecked || other.speedMps < car.speedMps - 7f
                val clearance = if (other.isWrecked) 3.4f else 2.6f
                if (abs(latDiff) < clearance && (isHazard || aheadDist < 16f)) {
                    val leftOption = other.lateralOffset - clearance - 0.6f
                    val rightOption = other.lateralOffset + clearance + 0.6f
                    targetLat = when {
                        abs(rightOption) <= safeHalf && (abs(leftOption) > safeHalf || targetLat >= other.lateralOffset) ->
                            rightOption
                        abs(leftOption) <= safeHalf -> leftOption
                        else -> -sign(other.lateralOffset.takeIf { it != 0f } ?: 1f) * (safeHalf * 0.72f)
                    }
                }
            }
        }

        targetLat = MathUtil.clamp(targetLat, -safeHalf, safeHalf)

        // 4. Aim steering toward lookahead point
        val aimPos = spline.worldPosOnTrack(car.splineDistanceS + d1, targetLat, 0f)
        val toAim = aimPos - car.position
        val fwdComp = toAim.dot(car.forward)
        val rightComp = toAim.dot(car.right)
        val angleErr = atan2(rightComp, max(1f, fwdComp))
        val steer = MathUtil.clamp(angleErr * 2.65f, -1f, 1f)

        // 5. Brake or drift into sharp bends (never over-brake below racing pace)
        val handlingG = 21f * (car.spec.effectiveHandling(car.upgrades) / 80f)
        val safeSpeedMps = max(29f, sqrt(handlingG / max(0.002f, maxAbsCurv)))

        var brakeOrDrift = false
        var throttle = 1.0f
        if (car.speedKmh > 108f) {
            if (maxAbsCurv > 0.0095f && car.speedMps > safeSpeedMps * 1.05f && abs(steer) > 0.28f) {
                brakeOrDrift = true
                throttle = if (car.speedMps > safeSpeedMps * 1.35f) 0.65f else 0.92f
            } else if (maxAbsCurv > 0.013f && car.speedMps > safeSpeedMps * 1.25f) {
                brakeOrDrift = true
                throttle = 0.50f
            }
        }

        // 6. Nitro & Shockwave triggers on straights
        if (shockwavePending) {
            shockwaveTimer -= dt
            if (shockwaveTimer <= 0f) {
                nitroTapSeq++
                shockwaveTriggerSeq++
                shockwavePending = false
            }
        } else if (car.inPerfectNitroZone && !perfectTapAttempted && maxAbsCurv < 0.010f) {
            perfectTapAttempted = true
            if (slotIndex % 4 != 3) {
                nitroTapSeq++
            }
        } else if (car.nitroStage == NitroStage.NONE &&
            maxAbsCurv < 0.0075f &&
            !brakeOrDrift &&
            !car.isDrifting &&
            car.aiNitroCooldown <= 0f
        ) {
            if (car.nitroLevel >= 0.95f) {
                nitroTapSeq++
                shockwavePending = true
                shockwaveTimer = 0.06f
                car.aiNitroCooldown = 1.5f
            } else if (car.nitroLevel >= 0.42f && car.speedKmh > 110f) {
                nitroTapSeq++
                perfectTapAttempted = false
                car.aiNitroCooldown = 1.2f
            }
        }

        return InputState(
            steer = steer,
            throttle = throttle,
            brakeOrDrift = brakeOrDrift,
            nitroTapSeq = nitroTapSeq,
            shockwaveTriggerSeq = shockwaveTriggerSeq
        )
    }
}
