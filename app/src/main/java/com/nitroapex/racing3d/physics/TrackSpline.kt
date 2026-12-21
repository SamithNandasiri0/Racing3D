package com.nitroapex.racing3d.physics

import com.nitroapex.racing3d.core.BoostPadSpec
import com.nitroapex.racing3d.core.MathUtil
import com.nitroapex.racing3d.core.RampSpec
import com.nitroapex.racing3d.core.RampType
import com.nitroapex.racing3d.core.TrackSpec
import com.nitroapex.racing3d.core.Vec3
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class SplineSample(
    val distanceS: Float,
    val position: Vec3,
    val forward: Vec3,
    val right: Vec3,
    val up: Vec3,
    val bankRad: Float,
    val halfWidth: Float,
    val curvature: Float
)

data class SplineProjection(
    val distanceS: Float,
    val lateralOffset: Float,
    val sample: SplineSample,
    val hintIndex: Int
)

data class RampSurfaceQuery(
    val heightOffset: Float,
    val rampPitchRad: Float,
    val rampType: RampType?,
    val nearRampEnd: Boolean,
    val rampSpec: RampSpec?
)

/**
 * Closed-loop 3D Catmull-Rom track spline with arc-length parameterization,
 * twist-free parallel-transport framing with seamless loop-closure correction,
 * track banking, projection, ramp/boost queries, and aspect-preserving minimap mapping.
 */
class TrackSpline(val spec: TrackSpec) {

    val nodeCount: Int
    val totalLength: Float
    val minimapPath: List<Pair<Float, Float>>

    private val nodesPos: Array<Vec3>
    private val nodesForward: Array<Vec3>
    private val nodesRight: Array<Vec3>
    private val nodesUp: Array<Vec3>
    private val nodesBank: FloatArray
    private val nodesHalfWidth: FloatArray
    private val nodesCurvature: FloatArray
    private val cumS: FloatArray

    private val mapCenterX: Float
    private val mapCenterZ: Float
    private val mapScale: Float

    init {
        val waypoints = spec.waypoints
        require(waypoints.size >= 3) { "TrackSpec must contain at least 3 waypoints" }

        val n = waypoints.size
        nodeCount = n * SUBDIVISIONS_PER_SEGMENT

        val rawPos = Array(nodeCount) { Vec3.ZERO }
        val rawFwd = Array(nodeCount) { Vec3.FORWARD }
        val rawBank = FloatArray(nodeCount)
        val rawHalfW = FloatArray(nodeCount)

        for (i in 0 until n) {
            val w0 = waypoints[(i - 1 + n) % n]
            val w1 = waypoints[i]
            val w2 = waypoints[(i + 1) % n]
            val w3 = waypoints[(i + 2) % n]

            for (sub in 0 until SUBDIVISIONS_PER_SEGMENT) {
                val idx = i * SUBDIVISIONS_PER_SEGMENT + sub
                val t = sub.toFloat() / SUBDIVISIONS_PER_SEGMENT.toFloat()
                rawPos[idx] = MathUtil.catmullRom(w0.pos, w1.pos, w2.pos, w3.pos, t)
                rawFwd[idx] = catmullRomTangent(w0.pos, w1.pos, w2.pos, w3.pos, t)
                rawBank[idx] = catmullRomScalar(w0.bankRad, w1.bankRad, w2.bankRad, w3.bankRad, t)
                    .coerceIn(-0.45f, 0.45f)
                rawHalfW[idx] = catmullRomScalar(w0.halfWidth, w1.halfWidth, w2.halfWidth, w3.halfWidth, t)
                    .coerceAtLeast(5.0f)
            }
        }

        // Normalize tangents with chord fallback if derivative is ever degenerate.
        for (j in 0 until nodeCount) {
            if (rawFwd[j].lengthSq() < 1e-8f) {
                val prev = rawPos[(j - 1 + nodeCount) % nodeCount]
                val next = rawPos[(j + 1) % nodeCount]
                rawFwd[j] = (next - prev).normalized(Vec3.FORWARD)
            } else {
                rawFwd[j] = rawFwd[j].normalized(Vec3.FORWARD)
            }
        }

        // Arc-length table closing from nodeCount - 1 back to 0.
        cumS = FloatArray(nodeCount + 1)
        cumS[0] = 0f
        for (j in 1..nodeCount) {
            val a = rawPos[j - 1]
            val b = rawPos[j % nodeCount]
            cumS[j] = cumS[j - 1] + a.distanceTo(b)
        }
        totalLength = max(1f, cumS[nodeCount])

        // Parallel transport frame around the closed loop.
        val ptUp = Array(nodeCount + 1) { Vec3.UP }
        val f0 = rawFwd[0]
        val refUp = if (abs(f0.dot(Vec3.UP)) > 0.98f) Vec3.RIGHT else Vec3.UP
        val r0 = f0.cross(refUp).normalized(Vec3.RIGHT)
        ptUp[0] = r0.cross(f0).normalized(Vec3.UP)

        for (j in 1..nodeCount) {
            val prevF = rawFwd[(j - 1) % nodeCount]
            val currF = rawFwd[j % nodeCount]
            val prevU = ptUp[j - 1]

            val axis = prevF.cross(currF)
            val sinA = axis.length()
            val cosA = prevF.dot(currF).coerceIn(-1f, 1f)

            val transportedU = when {
                sinA > 1e-6f -> rotateAroundUnitAxis(prevU, axis / sinA, cosA, sinA)
                cosA < 0f -> -prevU
                else -> prevU
            }

            val currR = currF.cross(transportedU).normalized(Vec3.RIGHT)
            ptUp[j] = currR.cross(currF).normalized(Vec3.UP)
        }

        // Measure closed-loop holonomy twist between ptUp[nodeCount] and ptUp[0] around f0.
        val uEnd = ptUp[nodeCount]
        val uStart = ptUp[0]
        val cosTwist = uEnd.dot(uStart).coerceIn(-1f, 1f)
        val sinTwist = f0.dot(uEnd.cross(uStart))
        val totalTwistRad = atan2(sinTwist, cosTwist)

        nodesPos = rawPos
        nodesForward = rawFwd
        nodesRight = Array(nodeCount) { Vec3.RIGHT }
        nodesUp = Array(nodeCount) { Vec3.UP }
        nodesBank = rawBank
        nodesHalfWidth = rawHalfW
        nodesCurvature = FloatArray(nodeCount)

        for (j in 0 until nodeCount) {
            val fwd = nodesForward[j]
            val frac = cumS[j] / totalLength
            val twistCorrection = totalTwistRad * frac
            val unbankedUp = if (abs(twistCorrection) > 1e-6f) {
                rotateAroundUnitAxis(ptUp[j], fwd, cos(twistCorrection), sin(twistCorrection))
            } else {
                ptUp[j]
            }

            val rOrtho = fwd.cross(unbankedUp).normalized(Vec3.RIGHT)
            val uOrtho = rOrtho.cross(fwd).normalized(Vec3.UP)

            // Apply track banking around -forward (matching Mat4.rotationZ(bankRad)).
            val bank = nodesBank[j]
            val cb = cos(bank)
            val sb = sin(bank)
            val bankedUpRaw = (uOrtho * cb - rOrtho * sb).normalized(uOrtho)
            val finalRight = fwd.cross(bankedUpRaw).normalized(rOrtho)
            val finalUp = finalRight.cross(fwd).normalized(bankedUpRaw)

            nodesRight[j] = finalRight
            nodesUp[j] = finalUp
        }

        // Signed lateral curvature (1/m): positive turns toward +right (clockwise).
        for (j in 0 until nodeCount) {
            val prevIdx = (j - 1 + nodeCount) % nodeCount
            val nextIdx = (j + 1) % nodeCount
            val dsPrev = if (j == 0) cumS[nodeCount] - cumS[nodeCount - 1] else cumS[j] - cumS[j - 1]
            val dsNext = cumS[j + 1] - cumS[j]
            val ds = max(0.01f, dsPrev + dsNext)
            val dFwd = nodesForward[nextIdx] - nodesForward[prevIdx]
            nodesCurvature[j] = dFwd.dot(nodesRight[j]) / ds
        }

        // Compute uniform aspect-preserving minimap bounds in [0.08, 0.92].
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        for (p in nodesPos) {
            minX = min(minX, p.x)
            maxX = max(maxX, p.x)
            minZ = min(minZ, p.z)
            maxZ = max(maxZ, p.z)
        }
        mapCenterX = (minX + maxX) * 0.5f
        mapCenterZ = (minZ + maxZ) * 0.5f
        val span = max(maxX - minX, maxZ - minZ).coerceAtLeast(1f)
        mapScale = 0.84f / span

        val path = ArrayList<Pair<Float, Float>>(nodeCount / 4 + 1)
        var j = 0
        while (j < nodeCount) {
            path.add(normalizeToMinimap(nodesPos[j]))
            j += 4
        }
        minimapPath = path
    }

    fun sampleAtDistance(s: Float): SplineSample {
        val ws = MathUtil.wrapDistance(s, totalLength)
        val idx = findSegmentIndex(ws)
        val segLen = max(1e-5f, cumS[idx + 1] - cumS[idx])
        val u = ((ws - cumS[idx]) / segLen).coerceIn(0f, 1f)
        val nextIdx = (idx + 1) % nodeCount

        val pos = nodesPos[idx].lerp(nodesPos[nextIdx], u)
        val fwd = nodesForward[idx].lerp(nodesForward[nextIdx], u).normalized(nodesForward[idx])
        val upRaw = nodesUp[idx].lerp(nodesUp[nextIdx], u).normalized(nodesUp[idx])
        val right = fwd.cross(upRaw).normalized(nodesRight[idx])
        val up = right.cross(fwd).normalized(nodesUp[idx])
        val bank = MathUtil.lerp(nodesBank[idx], nodesBank[nextIdx], u)
        val hw = MathUtil.lerp(nodesHalfWidth[idx], nodesHalfWidth[nextIdx], u)
        val curv = MathUtil.lerp(nodesCurvature[idx], nodesCurvature[nextIdx], u)

        return SplineSample(
            distanceS = ws,
            position = pos,
            forward = fwd,
            right = right,
            up = up,
            bankRad = bank,
            halfWidth = hw,
            curvature = curv
        )
    }

    fun worldPosOnTrack(s: Float, lateralOffset: Float, heightOffset: Float = 0f): Vec3 {
        val sample = sampleAtDistance(s)
        return sample.position + sample.right * lateralOffset + sample.up * heightOffset
    }

    fun projectToSpline(pos: Vec3, hintIndex: Int = -1): SplineProjection {
        var bestIdx = 0
        var bestT = 0f
        var bestDistSq = Float.POSITIVE_INFINITY

        if (hintIndex in 0 until nodeCount) {
            for (offset in -18..18) {
                val idx = ((hintIndex + offset) % nodeCount + nodeCount) % nodeCount
                val nextIdx = (idx + 1) % nodeCount
                val a = nodesPos[idx]
                val b = nodesPos[nextIdx]
                val ab = b - a
                val abLenSq = ab.lengthSq()
                val t = if (abLenSq > 1e-8f) ((pos - a).dot(ab) / abLenSq).coerceIn(0f, 1f) else 0f
                val closest = a + ab * t
                val distSq = pos.distanceSqTo(closest)
                if (distSq < bestDistSq) {
                    bestDistSq = distSq
                    bestIdx = idx
                    bestT = t
                }
            }
        }

        // Fall back to full loop scan if no hint or point is far from hinted segment.
        if (hintIndex !in 0 until nodeCount || bestDistSq > 45f * 45f) {
            bestDistSq = Float.POSITIVE_INFINITY
            for (idx in 0 until nodeCount) {
                val nextIdx = (idx + 1) % nodeCount
                val a = nodesPos[idx]
                val b = nodesPos[nextIdx]
                val ab = b - a
                val abLenSq = ab.lengthSq()
                val t = if (abLenSq > 1e-8f) ((pos - a).dot(ab) / abLenSq).coerceIn(0f, 1f) else 0f
                val closest = a + ab * t
                val distSq = pos.distanceSqTo(closest)
                if (distSq < bestDistSq) {
                    bestDistSq = distSq
                    bestIdx = idx
                    bestT = t
                }
            }
        }

        var refinedS = MathUtil.wrapDistance(
            cumS[bestIdx] + bestT * (cumS[bestIdx + 1] - cumS[bestIdx]),
            totalLength
        )
        var sample = sampleAtDistance(refinedS)

        for (iter in 0 until 2) {
            val ds = (pos - sample.position).dot(sample.forward)
            if (abs(ds) < 1e-4f) break
            val candidateS = MathUtil.wrapDistance(refinedS + ds.coerceIn(-12f, 12f), totalLength)
            val candidateSample = sampleAtDistance(candidateS)
            val candidateErr = abs((pos - candidateSample.position).dot(candidateSample.forward))
            if (candidateErr <= abs(ds) + 1e-3f) {
                refinedS = candidateS
                sample = candidateSample
            } else {
                break
            }
        }

        val lateralOffset = (pos - sample.position).dot(sample.right)
        val refinedIdx = findSegmentIndex(refinedS)
        return SplineProjection(
            distanceS = refinedS,
            lateralOffset = lateralOffset,
            sample = sample,
            hintIndex = refinedIdx
        )
    }

    fun queryRampSurface(s: Float, lateralOffset: Float): RampSurfaceQuery {
        val ws = MathUtil.wrapDistance(s, totalLength)
        for (ramp in spec.ramps) {
            val deltaS = MathUtil.signedSplineDelta(ramp.distanceS, ws, totalLength)
            if (deltaS < 0f || deltaS > ramp.length) continue
            if (abs(lateralOffset - ramp.lateralOffset) > ramp.halfWidth + 0.55f) continue

            val u = (deltaS / max(0.5f, ramp.length)).coerceIn(0f, 1f)
            return when (ramp.type) {
                RampType.FLAT_JUMP -> {
                    val h = ramp.height * (0.35f * u + 0.65f * u * u)
                    val slope = (ramp.height / max(0.5f, ramp.length)) * (0.35f + 1.30f * u)
                    RampSurfaceQuery(
                        heightOffset = h,
                        rampPitchRad = atan(slope),
                        rampType = ramp.type,
                        nearRampEnd = u >= 0.80f,
                        rampSpec = ramp
                    )
                }

                RampType.BARREL_ROLL -> {
                    val sideSign = if (ramp.lateralOffset >= 0f) 1f else -1f
                    val latNorm = ((lateralOffset - ramp.lateralOffset) / max(0.5f, ramp.halfWidth))
                        .coerceIn(-1f, 1f)
                    val latCurve = 0.72f + 0.28f * ((latNorm * sideSign + 1f) * 0.5f)
                    val h = ramp.height * (0.25f * u + 0.75f * u * u) * latCurve
                    val slope = (ramp.height * latCurve / max(0.5f, ramp.length)) * (0.25f + 1.50f * u)
                    RampSurfaceQuery(
                        heightOffset = h,
                        rampPitchRad = atan(slope),
                        rampType = ramp.type,
                        nearRampEnd = u >= 0.78f,
                        rampSpec = ramp
                    )
                }
            }
        }
        return RampSurfaceQuery(0f, 0f, null, nearRampEnd = false, rampSpec = null)
    }

    fun queryBoostPad(s: Float, lateralOffset: Float): BoostPadSpec? {
        val ws = MathUtil.wrapDistance(s, totalLength)
        for (pad in spec.boostPads) {
            val deltaS = MathUtil.signedSplineDelta(pad.distanceS, ws, totalLength)
            if (deltaS in 0f..pad.length && abs(lateralOffset - pad.lateralOffset) <= pad.width * 0.5f + 0.6f) {
                return pad
            }
        }
        return null
    }

    fun normalizeToMinimap(pos: Vec3): Pair<Float, Float> {
        val nx = (0.5f + (pos.x - mapCenterX) * mapScale).coerceIn(0f, 1f)
        val ny = (0.5f + (pos.z - mapCenterZ) * mapScale).coerceIn(0f, 1f)
        return nx to ny
    }

    private fun findSegmentIndex(wrappedS: Float): Int {
        var lo = 0
        var hi = nodeCount - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (cumS[mid] <= wrappedS) {
                if (wrappedS < cumS[mid + 1] || mid == nodeCount - 1) {
                    return mid
                }
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return 0
    }

    companion object {
        const val SUBDIVISIONS_PER_SEGMENT = 24

        private fun catmullRomScalar(v0: Float, v1: Float, v2: Float, v3: Float, t: Float): Float {
            val t2 = t * t
            val t3 = t2 * t
            return 0.5f * (
                (2f * v1) +
                    (-v0 + v2) * t +
                    (2f * v0 - 5f * v1 + 4f * v2 - v3) * t2 +
                    (-v0 + 3f * v1 - 3f * v2 + v3) * t3
                )
        }

        private fun catmullRomTangent(p0: Vec3, p1: Vec3, p2: Vec3, p3: Vec3, t: Float): Vec3 {
            val t2 = t * t
            val d = (p2 - p0) +
                (p0 * 2f - p1 * 5f + p2 * 4f - p3) * (2f * t) +
                (-p0 + p1 * 3f - p2 * 3f + p3) * (3f * t2)
            return d * 0.5f
        }

        private fun rotateAroundUnitAxis(v: Vec3, unitAxis: Vec3, cosA: Float, sinA: Float): Vec3 {
            return v * cosA + unitAxis.cross(v) * sinA + unitAxis * (unitAxis.dot(v) * (1f - cosA))
        }
    }
}
