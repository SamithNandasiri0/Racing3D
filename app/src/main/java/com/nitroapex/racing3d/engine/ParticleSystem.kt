package com.nitroapex.racing3d.engine

import com.nitroapex.racing3d.core.GraphicsQuality
import com.nitroapex.racing3d.core.Mat4
import com.nitroapex.racing3d.core.MathUtil
import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.ParticleBurstEvent
import com.nitroapex.racing3d.core.ParticleBurstType
import com.nitroapex.racing3d.core.RacerState
import com.nitroapex.racing3d.core.SupercarCatalog
import com.nitroapex.racing3d.core.Vec3
import com.nitroapex.racing3d.core.WeatherType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Zero-GC pre-allocated ring-buffer particle, skidmark ribbon, taillight trail,
 * and dynamic weather system. Pure Kotlin (zero android.* dependencies).
 */
class ParticleSystem {

    companion object {
        const val MAX_PARTICLES = 1400
        const val MAX_SKID_SEGMENTS = 512
        const val MAX_TRAIL_SEGMENTS = 384

        const val MAX_ALPHA_QUADS = MAX_PARTICLES + MAX_SKID_SEGMENTS
        const val MAX_ADD_QUADS = MAX_PARTICLES + MAX_TRAIL_SEGMENTS
        const val MAX_ALPHA_VERTS = MAX_ALPHA_QUADS * 4
        const val MAX_ALPHA_INDICES = MAX_ALPHA_QUADS * 6
        const val MAX_ADD_VERTS = MAX_ADD_QUADS * 4
        const val MAX_ADD_INDICES = MAX_ADD_QUADS * 6
    }

    // Ring buffer arrays for billboard particles
    private val pActive = BooleanArray(MAX_PARTICLES)
    private val pAdditive = BooleanArray(MAX_PARTICLES)
    private val px = FloatArray(MAX_PARTICLES)
    private val py = FloatArray(MAX_PARTICLES)
    private val pz = FloatArray(MAX_PARTICLES)
    private val vx = FloatArray(MAX_PARTICLES)
    private val vy = FloatArray(MAX_PARTICLES)
    private val vz = FloatArray(MAX_PARTICLES)
    private val pLife = FloatArray(MAX_PARTICLES)
    private val pMaxLife = FloatArray(MAX_PARTICLES)
    private val pSize0 = FloatArray(MAX_PARTICLES)
    private val pSize1 = FloatArray(MAX_PARTICLES)
    private val pr = FloatArray(MAX_PARTICLES)
    private val pg = FloatArray(MAX_PARTICLES)
    private val pb = FloatArray(MAX_PARTICLES)
    private val pa = FloatArray(MAX_PARTICLES)
    private val pMode = FloatArray(MAX_PARTICLES) // 0=glow, 1=smoke, 2=streak
    private val pEmissive = FloatArray(MAX_PARTICLES)
    private val pGravity = FloatArray(MAX_PARTICLES)
    private var pCursor = 0

    // Tire skidmark ribbon ring buffer
    private val skActive = BooleanArray(MAX_SKID_SEGMENTS)
    private val skP0x = FloatArray(MAX_SKID_SEGMENTS)
    private val skP0y = FloatArray(MAX_SKID_SEGMENTS)
    private val skP0z = FloatArray(MAX_SKID_SEGMENTS)
    private val skP1x = FloatArray(MAX_SKID_SEGMENTS)
    private val skP1y = FloatArray(MAX_SKID_SEGMENTS)
    private val skP1z = FloatArray(MAX_SKID_SEGMENTS)
    private val skP2x = FloatArray(MAX_SKID_SEGMENTS)
    private val skP2y = FloatArray(MAX_SKID_SEGMENTS)
    private val skP2z = FloatArray(MAX_SKID_SEGMENTS)
    private val skP3x = FloatArray(MAX_SKID_SEGMENTS)
    private val skP3y = FloatArray(MAX_SKID_SEGMENTS)
    private val skP3z = FloatArray(MAX_SKID_SEGMENTS)
    private val skLife = FloatArray(MAX_SKID_SEGMENTS)
    private val skMaxLife = FloatArray(MAX_SKID_SEGMENTS)
    private var skCursor = 0

    // Taillight speed light-trail ribbon ring buffer
    private val trActive = BooleanArray(MAX_TRAIL_SEGMENTS)
    private val trP0x = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trP0y = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trP0z = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trP1x = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trP1y = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trP1z = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trP2x = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trP2y = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trP2z = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trP3x = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trP3y = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trP3z = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trR = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trG = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trB = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trLife = FloatArray(MAX_TRAIL_SEGMENTS)
    private val trMaxLife = FloatArray(MAX_TRAIL_SEGMENTS)
    private var trCursor = 0

    // Pre-allocated per-racer ribbon trackers (max 8 slots, zero allocations)
    private class RacerTrailTracker {
        var racerId: String = ""
        var hasSkidPrev = false
        var skidLx = 0f; var skidLy = 0f; var skidLz = 0f
        var skidRx = 0f; var skidRy = 0f; var skidRz = 0f
        var hasLightPrev = false
        var lightLx = 0f; var lightLy = 0f; var lightLz = 0f
        var lightRx = 0f; var lightRy = 0f; var lightRz = 0f
    }

    private val trackers = Array(8) { RacerTrailTracker() }

    // Pre-allocated interleaved vertex/index output buffers for GL upload
    val alphaVertices = FloatArray(MAX_ALPHA_VERTS * MeshData.FLOATS_PER_VERTEX)
    val alphaIndices = IntArray(MAX_ALPHA_INDICES)
    var alphaVertexCount = 0
        private set
    var alphaIndexCount = 0
        private set

    val addVertices = FloatArray(MAX_ADD_VERTS * MeshData.FLOATS_PER_VERTEX)
    val addIndices = IntArray(MAX_ADD_INDICES)
    var addVertexCount = 0
        private set
    var addIndexCount = 0
        private set

    var activeParticleCount = 0
        private set

    private var rngState: Int = 0x5A17C9E3
    private var emitAccumulator = 0f
    private var weatherAccumulator = 0f

    init {
        for (q in 0 until MAX_ALPHA_QUADS) {
            val vBase = q * 4
            val iBase = q * 6
            alphaIndices[iBase] = vBase
            alphaIndices[iBase + 1] = vBase + 1
            alphaIndices[iBase + 2] = vBase + 2
            alphaIndices[iBase + 3] = vBase
            alphaIndices[iBase + 4] = vBase + 2
            alphaIndices[iBase + 5] = vBase + 3
        }
        for (q in 0 until MAX_ADD_QUADS) {
            val vBase = q * 4
            val iBase = q * 6
            addIndices[iBase] = vBase
            addIndices[iBase + 1] = vBase + 1
            addIndices[iBase + 2] = vBase + 2
            addIndices[iBase + 3] = vBase
            addIndices[iBase + 4] = vBase + 2
            addIndices[iBase + 5] = vBase + 3
        }
    }

    private fun rand01(): Float {
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngState = x
        return ((x ushr 8) and 0xFFFFFF) / 16777216f
    }

    private fun randRange(minVal: Float, maxVal: Float): Float =
        minVal + (maxVal - minVal) * rand01()

    fun clear() {
        pActive.fill(false)
        skActive.fill(false)
        trActive.fill(false)
        for (t in trackers) {
            t.racerId = ""
            t.hasSkidPrev = false
            t.hasLightPrev = false
        }
        alphaVertexCount = 0
        alphaIndexCount = 0
        addVertexCount = 0
        addIndexCount = 0
        activeParticleCount = 0
    }

    fun update(
        dt: Float,
        racers: List<RacerState>,
        events: List<ParticleBurstEvent>,
        weatherType: WeatherType,
        cameraPos: Vec3,
        cameraForward: Vec3,
        quality: GraphicsQuality = GraphicsQuality.ULTRA
    ) {
        val safeDt = MathUtil.clamp(dt, 0f, 0.05f)
        if (safeDt <= 0f) return

        // 1) Step existing billboard particles
        var alive = 0
        for (i in 0 until MAX_PARTICLES) {
            if (!pActive[i]) continue
            val newLife = pLife[i] - safeDt
            if (newLife <= 0f) {
                pActive[i] = false
                continue
            }
            pLife[i] = newLife
            vy[i] -= pGravity[i] * safeDt
            px[i] += vx[i] * safeDt
            py[i] += vy[i] * safeDt
            pz[i] += vz[i] * safeDt
            alive++
        }
        activeParticleCount = alive

        // 2) Step skidmark & taillight ribbon lifetimes
        for (i in 0 until MAX_SKID_SEGMENTS) {
            if (!skActive[i]) continue
            skLife[i] -= safeDt
            if (skLife[i] <= 0f) skActive[i] = false
        }
        for (i in 0 until MAX_TRAIL_SEGMENTS) {
            if (!trActive[i]) continue
            trLife[i] -= safeDt
            if (trLife[i] <= 0f) trActive[i] = false
        }

        // 3) Process burst events
        for (e in events) {
            spawnBurst(e, quality)
        }

        // 4) Continuous racer exhaust nitro, drift smoke, skidmarks, and taillight trails
        emitAccumulator += safeDt
        val emitStep = emitAccumulator >= 0.016f
        if (emitStep) emitAccumulator = 0f

        for (r in racers) {
            if (r.isEliminated || r.isGhost) continue
            val spec = SupercarCatalog.get(r.carId)
            val carMat = buildRacerMatrix(r)
            val rearZ = spec.visual.bodyLength * 0.5f
            val halfTrack = spec.visual.trackWidth * 0.5f

            if (r.isWrecked) {
                if (emitStep && rand01() < 0.7f) {
                    val smokePos = r.position + Vec3(randRange(-0.5f, 0.5f), 0.65f, randRange(-0.5f, 0.5f))
                    spawnParticle(
                        x = smokePos.x, y = smokePos.y, z = smokePos.z,
                        vx = randRange(-1.4f, 1.4f), vy = randRange(2.2f, 4.5f), vz = randRange(-1.4f, 1.4f),
                        life = randRange(0.55f, 0.95f),
                        size0 = 0.55f, size1 = 1.85f,
                        r = 0.16f, g = 0.16f, b = 0.18f, a = 0.68f,
                        mode = 1f, emissive = 1f, gravity = -0.8f, additive = false
                    )
                    if (rand01() < 0.4f) {
                        spawnParticle(
                            x = smokePos.x, y = smokePos.y, z = smokePos.z,
                            vx = randRange(-6f, 6f), vy = randRange(3f, 8f), vz = randRange(-6f, 6f),
                            life = randRange(0.25f, 0.45f),
                            size0 = 0.12f, size1 = 0.04f,
                            r = 1f, g = 0.55f, b = 0.12f, a = 1f,
                            mode = 2f, emissive = 2.4f, gravity = 14f, additive = true
                        )
                    }
                }
                resetTracker(r.id)
                continue
            }

            // Nitro flames
            if (r.nitroStage != NitroStage.NONE && emitStep) {
                val (nr, ng, nb, count, speedScale) = when (r.nitroStage) {
                    NitroStage.NORMAL -> Quintuple(0.05f, 0.85f, 1.0f, 1, 1.0f)
                    NitroStage.PERFECT -> Quintuple(0.45f, 0.98f, 1.0f, 2, 1.35f)
                    NitroStage.SHOCKWAVE -> Quintuple(0.88f, 0.12f, 1.0f, 3, 1.75f)
                    NitroStage.NONE -> Quintuple(0f, 0f, 0f, 0, 0f)
                }
                val exLocalL = if (spec.visual.dualExhaustSplit) Vec3(-spec.visual.bodyWidth * 0.28f, 0.28f, rearZ) else Vec3(-0.14f, 0.33f, rearZ)
                val exLocalR = if (spec.visual.dualExhaustSplit) Vec3(spec.visual.bodyWidth * 0.28f, 0.28f, rearZ) else Vec3(0.14f, 0.33f, rearZ)
                val exL = carMat.transformPoint(exLocalL)
                val exR = carMat.transformPoint(exLocalR)
                val backDir = -r.forward
                for (c in 0 until count) {
                    val base = if (c % 2 == 0) exL else exR
                    spawnParticle(
                        x = base.x + randRange(-0.06f, 0.06f),
                        y = base.y + randRange(-0.04f, 0.04f),
                        z = base.z + randRange(-0.06f, 0.06f),
                        vx = r.velocity.x * 0.4f + backDir.x * (9f * speedScale) + randRange(-1.2f, 1.2f),
                        vy = r.velocity.y * 0.4f + backDir.y * (9f * speedScale) + randRange(-0.5f, 0.9f),
                        vz = r.velocity.z * 0.4f + backDir.z * (9f * speedScale) + randRange(-1.2f, 1.2f),
                        life = randRange(0.12f, 0.24f),
                        size0 = 0.26f * speedScale,
                        size1 = 0.06f,
                        r = nr, g = ng, b = nb, a = 0.92f,
                        mode = 0f, emissive = 2.6f, gravity = 0f, additive = true
                    )
                }
            }

            // Drift smoke & skidmark ribbons
            val tracker = acquireTracker(r.id)
            val rearAxleZ = spec.visual.wheelbase * 0.5f
            val tireL = carMat.transformPoint(Vec3(-halfTrack, 0.03f, rearAxleZ))
            val tireR = carMat.transformPoint(Vec3(halfTrack, 0.03f, rearAxleZ))

            if (r.isDrifting && !r.isAirborne && r.speedKmh > 35f) {
                if (emitStep) {
                    for (tPos in arrayOf(tireL, tireR)) {
                        spawnParticle(
                            x = tPos.x, y = tPos.y + 0.14f, z = tPos.z,
                            vx = randRange(-1.2f, 1.2f), vy = randRange(0.8f, 2.0f), vz = randRange(-1.2f, 1.2f),
                            life = randRange(0.40f, 0.72f),
                            size0 = 0.34f, size1 = 1.25f,
                            r = 0.78f, g = 0.80f, b = 0.85f, a = 0.42f,
                            mode = 1f, emissive = 1.0f, gravity = -0.35f, additive = false
                        )
                    }
                }
                if (tracker.hasSkidPrev) {
                    val prevL = Vec3(tracker.skidLx, tracker.skidLy, tracker.skidLz)
                    if (prevL.distanceSqTo(tireL) > 0.12f) {
                        val right = r.forward.cross(r.up).normalized()
                        val halfW = spec.visual.wheelWidth * 0.48f
                        emitSkidSegment(prevL, tireL, right * halfW, r.up * 0.025f)
                        val prevR = Vec3(tracker.skidRx, tracker.skidRy, tracker.skidRz)
                        emitSkidSegment(prevR, tireR, right * halfW, r.up * 0.025f)
                        tracker.skidLx = tireL.x; tracker.skidLy = tireL.y; tracker.skidLz = tireL.z
                        tracker.skidRx = tireR.x; tracker.skidRy = tireR.y; tracker.skidRz = tireR.z
                    }
                } else {
                    tracker.hasSkidPrev = true
                    tracker.skidLx = tireL.x; tracker.skidLy = tireL.y; tracker.skidLz = tireL.z
                    tracker.skidRx = tireR.x; tracker.skidRy = tireR.y; tracker.skidRz = tireR.z
                }
            } else {
                tracker.hasSkidPrev = false
            }

            // Taillight speed light-trails
            if (r.speedKmh > 185f || r.nitroStage != NitroStage.NONE) {
                val tlY = spec.visual.bodyHeight * 0.56f
                val tlX = spec.visual.bodyWidth * 0.34f
                val tlZ = rearZ - 0.04f
                val worldL = carMat.transformPoint(Vec3(-tlX, tlY, tlZ))
                val worldR = carMat.transformPoint(Vec3(tlX, tlY, tlZ))
                if (tracker.hasLightPrev) {
                    val prevL = Vec3(tracker.lightLx, tracker.lightLy, tracker.lightLz)
                    val prevR = Vec3(tracker.lightRx, tracker.lightRy, tracker.lightRz)
                    if (prevL.distanceSqTo(worldL) > 0.15f && prevL.distanceSqTo(worldL) < 120f) {
                        val (trColR, trColG, trColB) = when (r.nitroStage) {
                            NitroStage.SHOCKWAVE -> Triple(0.88f, 0.12f, 1.0f)
                            NitroStage.PERFECT -> Triple(0.30f, 0.96f, 1.0f)
                            NitroStage.NORMAL -> Triple(0.05f, 0.80f, 1.0f)
                            NitroStage.NONE -> Triple(1.0f, 0.10f, 0.14f)
                        }
                        emitLightTrail(prevL, worldL, r.up * 0.06f, trColR, trColG, trColB)
                        emitLightTrail(prevR, worldR, r.up * 0.06f, trColR, trColG, trColB)
                        tracker.lightLx = worldL.x; tracker.lightLy = worldL.y; tracker.lightLz = worldL.z
                        tracker.lightRx = worldR.x; tracker.lightRy = worldR.y; tracker.lightRz = worldR.z
                    }
                } else {
                    tracker.hasLightPrev = true
                    tracker.lightLx = worldL.x; tracker.lightLy = worldL.y; tracker.lightLz = worldL.z
                    tracker.lightRx = worldR.x; tracker.lightRy = worldR.y; tracker.lightRz = worldR.z
                }
            } else {
                tracker.hasLightPrev = false
            }
        }

        // 5) Weather particles around camera
        if (weatherType != WeatherType.NONE) {
            weatherAccumulator += safeDt
            val densityMult = if (quality == GraphicsQuality.ULTRA) 1.0f else 0.55f
            val spawnCount = (weatherAccumulator * 140f * densityMult).toInt()
            if (spawnCount > 0) {
                weatherAccumulator = 0f
                val focus = cameraPos + cameraForward * 18f
                val countClamped = min(spawnCount, 12)
                for (i in 0 until countClamped) {
                    val sx = focus.x + randRange(-24f, 24f)
                    val sz = focus.z + randRange(-24f, 24f)
                    when (weatherType) {
                        WeatherType.NEON_RAIN -> {
                            val sy = focus.y + randRange(8f, 18f)
                            spawnParticle(
                                sx, sy, sz,
                                vx = -2.2f, vy = -28f, vz = -1.5f,
                                life = 0.65f, size0 = 0.09f, size1 = 0.09f,
                                r = 0.35f, g = 0.90f, b = 1.0f, a = 0.65f,
                                mode = 2f, emissive = 1.5f, gravity = 0f, additive = true
                            )
                        }
                        WeatherType.SNOW -> {
                            val sy = focus.y + randRange(6f, 16f)
                            spawnParticle(
                                sx, sy, sz,
                                vx = randRange(-2.5f, 2.5f), vy = randRange(-4.5f, -2.5f), vz = randRange(-2.5f, 2.5f),
                                life = 2.0f, size0 = 0.14f, size1 = 0.10f,
                                r = 0.94f, g = 0.97f, b = 1.0f, a = 0.72f,
                                mode = 0f, emissive = 1.2f, gravity = 0f, additive = true
                            )
                        }
                        WeatherType.DUST -> {
                            val sy = focus.y + randRange(-2f, 6f)
                            spawnParticle(
                                sx, sy, sz,
                                vx = randRange(3f, 7f), vy = randRange(-0.5f, 1.2f), vz = randRange(-2f, 2f),
                                life = 1.6f, size0 = 0.25f, size1 = 0.55f,
                                r = 0.95f, g = 0.68f, b = 0.42f, a = 0.25f,
                                mode = 1f, emissive = 1.0f, gravity = 0f, additive = false
                            )
                        }
                        WeatherType.EMBERS -> {
                            val sy = focus.y + randRange(-3f, 5f)
                            spawnParticle(
                                sx, sy, sz,
                                vx = randRange(-2f, 2f), vy = randRange(2.5f, 5.5f), vz = randRange(-2f, 2f),
                                life = 1.5f, size0 = 0.14f, size1 = 0.04f,
                                r = 1.0f, g = 0.38f, b = 0.05f, a = 0.92f,
                                mode = 0f, emissive = 2.6f, gravity = -0.6f, additive = true
                            )
                        }
                        WeatherType.NONE -> Unit
                    }
                }
            }
        }
    }

    private fun spawnBurst(e: ParticleBurstEvent, quality: GraphicsQuality) {
        val qMult = if (quality == GraphicsQuality.ULTRA) 1.0f else 0.65f
        val col = RgbaColor.fromArgb(e.colorArgb)
        val p = e.position
        val dir = e.direction.normalized(Vec3.UP)
        when (e.type) {
            ParticleBurstType.NITRO_IGNITE -> {
                val n = max(8, (18 * e.intensity * qMult).toInt())
                for (i in 0 until n) {
                    spawnParticle(
                        p.x, p.y + 0.3f, p.z,
                        dir.x * 12f + randRange(-3f, 3f), randRange(-1f, 3f), dir.z * 12f + randRange(-3f, 3f),
                        randRange(0.20f, 0.38f), 0.36f, 0.08f,
                        col.r, col.g, col.b, 0.95f,
                        mode = 0f, emissive = 2.6f, gravity = 0f, additive = true
                    )
                }
            }
            ParticleBurstType.SHOCKWAVE_BLAST -> {
                val n = max(16, (36 * e.intensity * qMult).toInt())
                for (i in 0 until n) {
                    val a = (i.toFloat() / n.toFloat()) * MathUtil.TWO_PI_F
                    val spd = randRange(12f, 24f)
                    spawnParticle(
                        p.x, p.y + 0.45f, p.z,
                        cos(a) * spd, randRange(0.5f, 4.5f), sin(a) * spd,
                        randRange(0.32f, 0.55f), 0.55f, 0.14f,
                        0.88f, 0.14f, 1.0f, 0.98f,
                        mode = 0f, emissive = 3.0f, gravity = 2f, additive = true
                    )
                }
            }
            ParticleBurstType.SPARKS -> {
                val n = max(10, (22 * e.intensity * qMult).toInt())
                for (i in 0 until n) {
                    spawnParticle(
                        p.x, p.y + 0.3f, p.z,
                        dir.x * 6f + randRange(-8f, 8f), randRange(2f, 9f), dir.z * 6f + randRange(-8f, 8f),
                        randRange(0.25f, 0.55f), 0.14f, 0.04f,
                        1.0f, randRange(0.55f, 0.85f), 0.18f, 1.0f,
                        mode = 2f, emissive = 2.8f, gravity = 18f, additive = true
                    )
                }
            }
            ParticleBurstType.LANDING_DUST -> {
                val n = max(8, (16 * e.intensity * qMult).toInt())
                for (i in 0 until n) {
                    val a = randRange(0f, MathUtil.TWO_PI_F)
                    val spd = randRange(3f, 8f)
                    spawnParticle(
                        p.x, p.y + 0.15f, p.z,
                        cos(a) * spd, randRange(0.8f, 2.6f), sin(a) * spd,
                        randRange(0.45f, 0.85f), 0.45f, 1.6f,
                        0.82f, 0.84f, 0.88f, 0.45f,
                        mode = 1f, emissive = 1.0f, gravity = -0.5f, additive = false
                    )
                }
            }
            ParticleBurstType.TAKEDOWN_EXPLOSION -> {
                val nFire = max(16, (30 * e.intensity * qMult).toInt())
                for (i in 0 until nFire) {
                    val a = randRange(0f, MathUtil.TWO_PI_F)
                    val spd = randRange(5f, 16f)
                    spawnParticle(
                        p.x, p.y + 0.5f, p.z,
                        cos(a) * spd, randRange(2f, 11f), sin(a) * spd,
                        randRange(0.35f, 0.72f), 0.65f, 0.18f,
                        1.0f, randRange(0.30f, 0.70f), 0.08f, 0.98f,
                        mode = 0f, emissive = 3.0f, gravity = 6f, additive = true
                    )
                }
                val nSmoke = max(8, (14 * qMult).toInt())
                for (i in 0 until nSmoke) {
                    spawnParticle(
                        p.x + randRange(-0.8f, 0.8f), p.y + 0.6f, p.z + randRange(-0.8f, 0.8f),
                        randRange(-3f, 3f), randRange(2.5f, 6.5f), randRange(-3f, 3f),
                        randRange(0.75f, 1.35f), 0.85f, 2.8f,
                        0.16f, 0.16f, 0.18f, 0.75f,
                        mode = 1f, emissive = 1.0f, gravity = -1.2f, additive = false
                    )
                }
            }
        }
    }

    private fun spawnParticle(
        x: Float, y: Float, z: Float,
        vx: Float, vy: Float, vz: Float,
        life: Float, size0: Float, size1: Float,
        r: Float, g: Float, b: Float, a: Float,
        mode: Float, emissive: Float, gravity: Float, additive: Boolean
    ) {
        val idx = pCursor
        pCursor = (pCursor + 1) % MAX_PARTICLES
        pActive[idx] = true
        pAdditive[idx] = additive
        px[idx] = x; py[idx] = y; pz[idx] = z
        this.vx[idx] = vx; this.vy[idx] = vy; this.vz[idx] = vz
        pLife[idx] = life; pMaxLife[idx] = max(0.01f, life)
        pSize0[idx] = size0; pSize1[idx] = size1
        pr[idx] = r; pg[idx] = g; pb[idx] = b; pa[idx] = a
        pMode[idx] = mode
        pEmissive[idx] = emissive
        pGravity[idx] = gravity
    }

    private fun emitSkidSegment(p0: Vec3, p1: Vec3, halfWidthVec: Vec3, lift: Vec3) {
        val idx = skCursor
        skCursor = (skCursor + 1) % MAX_SKID_SEGMENTS
        skActive[idx] = true
        val a = p0 - halfWidthVec + lift
        val b = p0 + halfWidthVec + lift
        val c = p1 + halfWidthVec + lift
        val d = p1 - halfWidthVec + lift
        skP0x[idx] = a.x; skP0y[idx] = a.y; skP0z[idx] = a.z
        skP1x[idx] = b.x; skP1y[idx] = b.y; skP1z[idx] = b.z
        skP2x[idx] = c.x; skP2y[idx] = c.y; skP2z[idx] = c.z
        skP3x[idx] = d.x; skP3y[idx] = d.y; skP3z[idx] = d.z
        skLife[idx] = 7.5f
        skMaxLife[idx] = 7.5f
    }

    private fun emitLightTrail(p0: Vec3, p1: Vec3, halfHeightVec: Vec3, r: Float, g: Float, b: Float) {
        val idx = trCursor
        trCursor = (trCursor + 1) % MAX_TRAIL_SEGMENTS
        trActive[idx] = true
        val a = p0 - halfHeightVec
        val bPt = p0 + halfHeightVec
        val c = p1 + halfHeightVec
        val d = p1 - halfHeightVec
        trP0x[idx] = a.x; trP0y[idx] = a.y; trP0z[idx] = a.z
        trP1x[idx] = bPt.x; trP1y[idx] = bPt.y; trP1z[idx] = bPt.z
        trP2x[idx] = c.x; trP2y[idx] = c.y; trP2z[idx] = c.z
        trP3x[idx] = d.x; trP3y[idx] = d.y; trP3z[idx] = d.z
        trR[idx] = r; trG[idx] = g; trB[idx] = b
        trLife[idx] = 0.24f
        trMaxLife[idx] = 0.24f
    }

    private fun acquireTracker(racerId: String): RacerTrailTracker {
        for (t in trackers) {
            if (t.racerId == racerId) return t
        }
        for (t in trackers) {
            if (t.racerId.isEmpty()) {
                t.racerId = racerId
                t.hasSkidPrev = false
                t.hasLightPrev = false
                return t
            }
        }
        val fallback = trackers[0]
        fallback.racerId = racerId
        fallback.hasSkidPrev = false
        fallback.hasLightPrev = false
        return fallback
    }

    private fun resetTracker(racerId: String) {
        for (t in trackers) {
            if (t.racerId == racerId) {
                t.hasSkidPrev = false
                t.hasLightPrev = false
                return
            }
        }
    }

    /**
     * Populates pre-allocated [alphaVertices] and [addVertices] buffers for GL drawing.
     * Zero allocations per call.
     */
    fun buildRenderGeometry(cameraRight: Vec3, cameraUp: Vec3) {
        var alphaQuads = 0
        var addQuads = 0

        // 1) Skidmark ribbons -> Alpha pass
        for (i in 0 until MAX_SKID_SEGMENTS) {
            if (!skActive[i] || alphaQuads >= MAX_ALPHA_QUADS) continue
            val t = skLife[i] / skMaxLife[i]
            val a = 0.55f * t
            writeQuadVertices(
                alphaVertices, alphaQuads,
                skP0x[i], skP0y[i], skP0z[i],
                skP1x[i], skP1y[i], skP1z[i],
                skP2x[i], skP2y[i], skP2z[i],
                skP3x[i], skP3y[i], skP3z[i],
                0.05f, 0.05f, 0.06f, a,
                mode = 3f, emissive = 1f
            )
            alphaQuads++
        }

        // 2) Taillight speed trails -> Additive pass
        for (i in 0 until MAX_TRAIL_SEGMENTS) {
            if (!trActive[i] || addQuads >= MAX_ADD_QUADS) continue
            val t = trLife[i] / trMaxLife[i]
            writeQuadVertices(
                addVertices, addQuads,
                trP0x[i], trP0y[i], trP0z[i],
                trP1x[i], trP1y[i], trP1z[i],
                trP2x[i], trP2y[i], trP2z[i],
                trP3x[i], trP3y[i], trP3z[i],
                trR[i], trG[i], trB[i], 0.85f * t,
                mode = 3f, emissive = 2.0f
            )
            addQuads++
        }

        // 3) Billboard particles -> Alpha or Additive pass
        for (i in 0 until MAX_PARTICLES) {
            if (!pActive[i]) continue
            val ageNorm = 1f - (pLife[i] / pMaxLife[i])
            val size = MathUtil.lerp(pSize0[i], pSize1[i], ageNorm)
            val fade = 1f - ageNorm * ageNorm
            val alpha = pa[i] * fade

            val cx = px[i]
            val cy = py[i]
            val cz = pz[i]

            // Elongate rain/sparks along velocity direction
            val rx: Float
            val ry: Float
            val rz: Float
            val ux: Float
            val uy: Float
            val uz: Float
            if (pMode[i] > 1.5f && pMode[i] < 2.5f) {
                rx = cameraRight.x * (size * 0.45f)
                ry = cameraRight.y * (size * 0.45f)
                rz = cameraRight.z * (size * 0.45f)
                ux = vx[i] * 0.035f + cameraUp.x * size
                uy = vy[i] * 0.035f + cameraUp.y * size
                uz = vz[i] * 0.035f + cameraUp.z * size
            } else {
                rx = cameraRight.x * size
                ry = cameraRight.y * size
                rz = cameraRight.z * size
                ux = cameraUp.x * size
                uy = cameraUp.y * size
                uz = cameraUp.z * size
            }

            if (pAdditive[i]) {
                if (addQuads >= MAX_ADD_QUADS) continue
                writeQuadVertices(
                    addVertices, addQuads,
                    cx - rx - ux, cy - ry - uy, cz - rz - uz,
                    cx + rx - ux, cy + ry - uy, cz + rz - uz,
                    cx + rx + ux, cy + ry + uy, cz + rz + uz,
                    cx - rx + ux, cy - ry + uy, cz - rz + uz,
                    pr[i], pg[i], pb[i], alpha,
                    pMode[i], pEmissive[i]
                )
                addQuads++
            } else {
                if (alphaQuads >= MAX_ALPHA_QUADS) continue
                writeQuadVertices(
                    alphaVertices, alphaQuads,
                    cx - rx - ux, cy - ry - uy, cz - rz - uz,
                    cx + rx - ux, cy + ry - uy, cz + rz - uz,
                    cx + rx + ux, cy + ry + uy, cz + rz + uz,
                    cx - rx + ux, cy - ry + uy, cz - rz + uz,
                    pr[i], pg[i], pb[i], alpha,
                    pMode[i], pEmissive[i]
                )
                alphaQuads++
            }
        }

        alphaVertexCount = alphaQuads * 4
        alphaIndexCount = alphaQuads * 6
        addVertexCount = addQuads * 4
        addIndexCount = addQuads * 6
    }

    private fun writeQuadVertices(
        buf: FloatArray,
        quadIdx: Int,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        r: Float, g: Float, b: Float, a: Float,
        mode: Float, emissive: Float
    ) {
        var off = quadIdx * 4 * MeshData.FLOATS_PER_VERTEX
        // v0 (0,0)
        buf[off++] = x0; buf[off++] = y0; buf[off++] = z0
        buf[off++] = 0f; buf[off++] = 1f; buf[off++] = 0f
        buf[off++] = 0f; buf[off++] = 0f
        buf[off++] = r; buf[off++] = g; buf[off++] = b; buf[off++] = a
        buf[off++] = mode; buf[off++] = emissive
        // v1 (1,0)
        buf[off++] = x1; buf[off++] = y1; buf[off++] = z1
        buf[off++] = 0f; buf[off++] = 1f; buf[off++] = 0f
        buf[off++] = 1f; buf[off++] = 0f
        buf[off++] = r; buf[off++] = g; buf[off++] = b; buf[off++] = a
        buf[off++] = mode; buf[off++] = emissive
        // v2 (1,1)
        buf[off++] = x2; buf[off++] = y2; buf[off++] = z2
        buf[off++] = 0f; buf[off++] = 1f; buf[off++] = 0f
        buf[off++] = 1f; buf[off++] = 1f
        buf[off++] = r; buf[off++] = g; buf[off++] = b; buf[off++] = a
        buf[off++] = mode; buf[off++] = emissive
        // v3 (0,1)
        buf[off++] = x3; buf[off++] = y3; buf[off++] = z3
        buf[off++] = 0f; buf[off++] = 1f; buf[off++] = 0f
        buf[off++] = 0f; buf[off++] = 1f
        buf[off++] = r; buf[off++] = g; buf[off++] = b; buf[off++] = a
        buf[off++] = mode; buf[off++] = emissive
    }

    private fun buildRacerMatrix(r: RacerState): Mat4 {
        val base = Mat4.fromBasisAndTranslation(r.forward, r.up, r.position)
        val attitude = Mat4.rotationY(r.flatSpinRad) *
            Mat4.rotationZ(r.barrelRollRad + r.chassisRollRad) *
            Mat4.rotationX(-r.chassisPitchRad)
        return base * attitude
    }

    private data class Quintuple(
        val a: Float,
        val b: Float,
        val c: Float,
        val d: Int,
        val e: Float
    )
}
