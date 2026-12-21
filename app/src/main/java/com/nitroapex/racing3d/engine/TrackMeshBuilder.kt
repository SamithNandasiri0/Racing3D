package com.nitroapex.racing3d.engine

import com.nitroapex.racing3d.core.Mat4
import com.nitroapex.racing3d.core.MathUtil
import com.nitroapex.racing3d.core.RampSpec
import com.nitroapex.racing3d.core.RampType
import com.nitroapex.racing3d.core.SceneryTheme
import com.nitroapex.racing3d.core.TrackSpec
import com.nitroapex.racing3d.core.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class TrackSplineSample(
    val distanceS: Float,
    val position: Vec3,
    val forward: Vec3,
    val right: Vec3,
    val up: Vec3,
    val bankRad: Float,
    val halfWidth: Float,
    val curvature: Float
)

data class BottleAnchor(
    val id: Int,
    val centerPos: Vec3,
    val up: Vec3,
    val isGold: Boolean
)

data class TrackBuildResult(
    val trackMesh: MeshData,
    val sceneryMesh: MeshData,
    val bottleMeshBlue: MeshData,
    val bottleMeshGold: MeshData,
    val countdownOrbMesh: MeshData,
    val countdownOrbPositions: List<Vec3>,
    val bottlePositions: Map<Int, Vec3>,
    val bottleAnchors: List<BottleAnchor>,
    val splineSamples: List<TrackSplineSample>,
    val totalLength: Float
)

/**
 * Pure-Kotlin closed-loop Catmull-Rom track & biome geometry generator.
 * Uses 24 subdivisions per waypoint segment with twist-free parallel transport
 * and loop-closure banking aligned to Mat4.rotationZ(bankRad).
 */
object TrackMeshBuilder {

    const val SUBDIVISIONS_PER_SEGMENT = 24

    fun buildTrack(spec: TrackSpec): TrackBuildResult {
        val (samples, cumLengths, totalLength) = evaluateClosedLoopSpline(spec)

        val trackMb = MeshBuilder(14000, 26000)
        val sceneryMb = MeshBuilder(16000, 30000)

        buildRoadCurbsGuardrailsAndChevrons(trackMb, spec, samples, totalLength)
        buildStartFinishLine(trackMb, samples, totalLength)
        buildRamps(trackMb, spec, samples, cumLengths, totalLength)
        buildBoostPads(trackMb, spec, samples, cumLengths, totalLength)

        val orbPositions = buildStartFinishGantry(sceneryMb, spec, samples)
        buildBiomeScenery(sceneryMb, spec, samples)

        val bottleAnchors = spec.nitroBottles.map { b ->
            val s = sampleAtDistance(samples, cumLengths, totalLength, b.distanceS)
            val center = s.position + s.right * b.lateralOffset + s.up * 1.15f
            BottleAnchor(
                id = b.id,
                centerPos = center,
                up = s.up,
                isGold = b.isGold
            )
        }
        val bottlePositions = bottleAnchors.associate { it.id to it.centerPos }

        val bottleBlue = buildNitroBottleMesh(isGold = false)
        val bottleGold = buildNitroBottleMesh(isGold = true)
        val orbMesh = buildCountdownOrbMesh()

        return TrackBuildResult(
            trackMesh = trackMb.build(),
            sceneryMesh = sceneryMb.build(),
            bottleMeshBlue = bottleBlue,
            bottleMeshGold = bottleGold,
            countdownOrbMesh = orbMesh,
            countdownOrbPositions = orbPositions,
            bottlePositions = bottlePositions,
            bottleAnchors = bottleAnchors,
            splineSamples = samples,
            totalLength = totalLength
        )
    }

    private data class EvaluatedSpline(
        val samples: List<TrackSplineSample>,
        val cumLengths: FloatArray,
        val totalLength: Float
    )

    private fun evaluateClosedLoopSpline(spec: TrackSpec): EvaluatedSpline {
        val wps = spec.waypoints
        val n = wps.size
        val totalSamples = n * SUBDIVISIONS_PER_SEGMENT

        val positions = ArrayList<Vec3>(totalSamples)
        val banks = FloatArray(totalSamples)
        val halfWidths = FloatArray(totalSamples)

        for (i in 0 until n) {
            val w0 = wps[(i - 1 + n) % n]
            val w1 = wps[i]
            val w2 = wps[(i + 1) % n]
            val w3 = wps[(i + 2) % n]
            for (sub in 0 until SUBDIVISIONS_PER_SEGMENT) {
                val t = sub.toFloat() / SUBDIVISIONS_PER_SEGMENT.toFloat()
                positions.add(MathUtil.catmullRom(w0.pos, w1.pos, w2.pos, w3.pos, t))
                banks[i * SUBDIVISIONS_PER_SEGMENT + sub] = catmullRomScalar(
                    w0.bankRad, w1.bankRad, w2.bankRad, w3.bankRad, t
                )
                halfWidths[i * SUBDIVISIONS_PER_SEGMENT + sub] = max(
                    6.0f,
                    catmullRomScalar(w0.halfWidth, w1.halfWidth, w2.halfWidth, w3.halfWidth, t)
                )
            }
        }

        // Arc lengths (totalSamples + 1 entries so cumLengths[totalSamples] = totalLength)
        val cumLengths = FloatArray(totalSamples + 1)
        var acc = 0f
        for (k in 0 until totalSamples) {
            cumLengths[k] = acc
            val next = (k + 1) % totalSamples
            acc += positions[k].distanceTo(positions[next])
        }
        cumLengths[totalSamples] = acc
        val totalLength = max(1f, acc)

        // Smooth C1 central-difference tangents
        val forwards = Array(totalSamples) { k ->
            val prev = positions[(k - 1 + totalSamples) % totalSamples]
            val next = positions[(k + 1) % totalSamples]
            (next - prev).normalized(Vec3.FORWARD)
        }

        // Twist-free parallel transport frame around loop
        val baseUps = Array(totalSamples) { Vec3.UP }
        run {
            var up = Vec3.UP
            var right = forwards[0].cross(up)
            if (right.lengthSq() < 1e-6f) right = forwards[0].cross(Vec3.RIGHT)
            right = right.normalized()
            up = right.cross(forwards[0]).normalized()
            baseUps[0] = up

            for (k in 1 until totalSamples) {
                up = parallelTransport(up, forwards[k - 1], forwards[k])
                baseUps[k] = up
            }

            // Close loop back to sample 0 to measure accumulated holonomy twist
            val closedUp = parallelTransport(baseUps[totalSamples - 1], forwards[totalSamples - 1], forwards[0])
            val sinTwist = baseUps[0].cross(closedUp).dot(forwards[0])
            val cosTwist = MathUtil.clamp(baseUps[0].dot(closedUp), -1f, 1f)
            val totalTwist = atan2(sinTwist, cosTwist)

            for (k in 1 until totalSamples) {
                val frac = k.toFloat() / totalSamples.toFloat()
                val rotated = rotateAroundAxis(baseUps[k], forwards[k], -totalTwist * frac)
                val r = forwards[k].cross(rotated).normalized()
                baseUps[k] = r.cross(forwards[k]).normalized()
            }
        }

        // Apply banking matching Mat4.rotationZ(bankRad):
        // bankedRight = right * cos(b) + up * sin(b)
        // bankedUp    = up * cos(b) - right * sin(b)
        val samples = ArrayList<TrackSplineSample>(totalSamples)
        for (k in 0 until totalSamples) {
            val f = forwards[k]
            val u0 = baseUps[k]
            val r0 = f.cross(u0).normalized()
            val uOrtho = r0.cross(f).normalized()
            val b = banks[k]
            val cb = cos(b)
            val sb = sin(b)
            val bankedRight = (r0 * cb + uOrtho * sb).normalized()
            val bankedUp = (uOrtho * cb - r0 * sb).normalized()

            val prevF = forwards[(k - 1 + totalSamples) % totalSamples]
            val nextF = forwards[(k + 1) % totalSamples]
            val segLen = max(0.5f, positions[(k + 1) % totalSamples].distanceTo(positions[(k - 1 + totalSamples) % totalSamples]))
            val turnVec = nextF - prevF
            val signedTurn = MathUtil.clamp(turnVec.dot(r0), -2f, 2f) / segLen

            samples.add(
                TrackSplineSample(
                    distanceS = cumLengths[k],
                    position = positions[k],
                    forward = f,
                    right = bankedRight,
                    up = bankedUp,
                    bankRad = b,
                    halfWidth = halfWidths[k],
                    curvature = signedTurn
                )
            )
        }

        return EvaluatedSpline(samples, cumLengths, totalLength)
    }

    fun sampleAtDistance(
        samples: List<TrackSplineSample>,
        cumLengths: FloatArray,
        totalLength: Float,
        rawS: Float
    ): TrackSplineSample {
        val s = MathUtil.wrapDistance(rawS, totalLength)
        val n = samples.size
        var lo = 0
        var hi = n - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (cumLengths[mid] <= s) lo = mid else hi = mid - 1
        }
        val next = (lo + 1) % n
        val s0 = cumLengths[lo]
        val s1 = cumLengths[lo + 1]
        val span = max(1e-4f, s1 - s0)
        val t = MathUtil.clamp01((s - s0) / span)
        val a = samples[lo]
        val b = samples[next]
        val fwd = a.forward.lerp(b.forward, t).normalized()
        val up = a.up.lerp(b.up, t).normalized()
        val right = fwd.cross(up).normalized()
        val orthoUp = right.cross(fwd).normalized()
        return TrackSplineSample(
            distanceS = s,
            position = a.position.lerp(b.position, t),
            forward = fwd,
            right = right,
            up = orthoUp,
            bankRad = MathUtil.lerp(a.bankRad, b.bankRad, t),
            halfWidth = MathUtil.lerp(a.halfWidth, b.halfWidth, t),
            curvature = MathUtil.lerp(a.curvature, b.curvature, t)
        )
    }

    private fun catmullRomScalar(a: Float, b: Float, c: Float, d: Float, t: Float): Float {
        val t2 = t * t
        val t3 = t2 * t
        return 0.5f * (
            (2f * b) +
                (-a + c) * t +
                (2f * a - 5f * b + 4f * c - d) * t2 +
                (-a + 3f * b - 3f * c + d) * t3
            )
    }

    private fun parallelTransport(vec: Vec3, fromDir: Vec3, toDir: Vec3): Vec3 {
        val axis = fromDir.cross(toDir)
        val axisLen = axis.length()
        if (axisLen < 1e-6f) return vec
        val dot = MathUtil.clamp(fromDir.dot(toDir), -1f, 1f)
        val angle = atan2(axisLen, dot)
        return rotateAroundAxis(vec, axis / axisLen, angle)
    }

    private fun rotateAroundAxis(v: Vec3, unitAxis: Vec3, angleRad: Float): Vec3 {
        val c = cos(angleRad)
        val s = sin(angleRad)
        return v * c + unitAxis.cross(v) * s + unitAxis * (unitAxis.dot(v) * (1f - c))
    }

    private fun buildRoadCurbsGuardrailsAndChevrons(
        mb: MeshBuilder,
        spec: TrackSpec,
        samples: List<TrackSplineSample>,
        totalLength: Float
    ) {
        val n = samples.size
        // Alpha 0.92f tags asphalt in TRACK_PBR; alpha 1.0f for curbs/guardrails
        val asphaltColor = RgbaColor.fromArgb(spec.biome.asphaltTintArgb, alphaOverride = 0.92f)
        val accentColor = RgbaColor.fromArgb(spec.biome.accentNeonArgb, alphaOverride = 1.0f)
        val curbRed = when (spec.biome.sceneryTheme) {
            SceneryTheme.TOKYO_CYBER, SceneryTheme.MIAMI_PALMS -> accentColor
            else -> RgbaColor(0.88f, 0.14f, 0.16f, 1f)
        }
        val curbWhite = RgbaColor(0.90f, 0.92f, 0.95f, 1f)
        val barrierMetal = RgbaColor(0.24f, 0.27f, 0.34f, 1f)
        val barrierGlass = RgbaColor(0.55f, 0.72f, 0.88f, 1f)
        val roadDeckUnderside = RgbaColor(0.08f, 0.09f, 0.12f, 1f)

        val curbWidth = 0.95f
        val curbHeight = 0.08f
        val barrierHeight = 1.15f
        val barrierThick = 0.38f

        var chevronCooldown = 0

        for (k in 0 until n) {
            val s0 = samples[k]
            val s1 = samples[(k + 1) % n]
            val v0 = s0.distanceS
            val v1 = if (k == n - 1) totalLength else s1.distanceS

            val hw0 = s0.halfWidth
            val hw1 = s1.halfWidth

            // 1) Main banked asphalt surface (left to right)
            val aL0 = s0.position - s0.right * hw0
            val aR0 = s0.position + s0.right * hw0
            val aL1 = s1.position - s1.right * hw1
            val aR1 = s1.position + s1.right * hw1

            val iAL0 = mb.addVertex(aL0, s0.up, 0f, v0, asphaltColor, 0.68f, 0f)
            val iAR0 = mb.addVertex(aR0, s0.up, 1f, v0, asphaltColor, 0.68f, 0f)
            val iAR1 = mb.addVertex(aR1, s1.up, 1f, v1, asphaltColor, 0.68f, 0f)
            val iAL1 = mb.addVertex(aL1, s1.up, 0f, v1, asphaltColor, 0.68f, 0f)
            mb.addQuadIndices(iAL0, iAR0, iAR1, iAL1)

            // Under-bridge dark deck apron so elevated segments look solid from underneath
            val bL0 = aL0 - s0.right * (curbWidth + barrierThick) - s0.up * 0.65f
            val bR0 = aR0 + s0.right * (curbWidth + barrierThick) - s0.up * 0.65f
            val bL1 = aL1 - s1.right * (curbWidth + barrierThick) - s1.up * 0.65f
            val bR1 = aR1 + s1.right * (curbWidth + barrierThick) - s1.up * 0.65f
            mb.addQuad(bR0, bL0, bL1, bR1, roadDeckUnderside, 0.85f)

            // 2) Alternating rumble curbs
            val curbCol = if ((k / 2) % 2 == 0) curbRed else curbWhite
            // Left curb
            val lcIn0 = aL0
            val lcOut0 = aL0 - s0.right * curbWidth + s0.up * curbHeight
            val lcIn1 = aL1
            val lcOut1 = aL1 - s1.right * curbWidth + s1.up * curbHeight
            mb.addQuad(lcOut0, lcIn0, lcIn1, lcOut1, curbCol, 0.50f)
            // Right curb
            val rcIn0 = aR0
            val rcOut0 = aR0 + s0.right * curbWidth + s0.up * curbHeight
            val rcIn1 = aR1
            val rcOut1 = aR1 + s1.right * curbWidth + s1.up * curbHeight
            mb.addQuad(rcIn0, rcOut0, rcOut1, rcIn1, curbCol, 0.50f)

            // 3) Outer guardrails (lower steel + mid glass/metal + neon top rail + underside wall)
            // Left barrier
            val lbBotIn0 = lcOut0
            val lbMidIn0 = lcOut0 + s0.up * (barrierHeight * 0.55f)
            val lbTopIn0 = lcOut0 + s0.up * barrierHeight
            val lbTopOut0 = lbTopIn0 - s0.right * barrierThick
            val lbBotOut0 = bL0

            val lbBotIn1 = lcOut1
            val lbMidIn1 = lcOut1 + s1.up * (barrierHeight * 0.55f)
            val lbTopIn1 = lcOut1 + s1.up * barrierHeight
            val lbTopOut1 = lbTopIn1 - s1.right * barrierThick
            val lbBotOut1 = bL1

            mb.addQuad(lbMidIn0, lbBotIn0, lbBotIn1, lbMidIn1, barrierMetal, 0.28f)
            mb.addQuad(lbTopIn0, lbMidIn0, lbMidIn1, lbTopIn1, barrierGlass, 0.14f)
            mb.addQuad(lbTopOut0, lbTopIn0, lbTopIn1, lbTopOut1, accentColor, 0.20f, emissive = 1.15f)
            mb.addQuad(lbBotOut0, lbTopOut0, lbTopOut1, lbBotOut1, barrierMetal, 0.35f)

            // Right barrier
            val rbBotIn0 = rcOut0
            val rbMidIn0 = rcOut0 + s0.up * (barrierHeight * 0.55f)
            val rbTopIn0 = rcOut0 + s0.up * barrierHeight
            val rbTopOut0 = rbTopIn0 + s0.right * barrierThick
            val rbBotOut0 = bR0

            val rbBotIn1 = rcOut1
            val rbMidIn1 = rcOut1 + s1.up * (barrierHeight * 0.55f)
            val rbTopIn1 = rcOut1 + s1.up * barrierHeight
            val rbTopOut1 = rbTopIn1 + s1.right * barrierThick
            val rbBotOut1 = bR1

            mb.addQuad(rbBotIn0, rbMidIn0, rbMidIn1, rbBotIn1, barrierMetal, 0.28f)
            mb.addQuad(rbMidIn0, rbTopIn0, rbTopIn1, rbMidIn1, barrierGlass, 0.14f)
            mb.addQuad(rbTopIn0, rbTopOut0, rbTopOut1, rbTopIn1, accentColor, 0.20f, emissive = 1.15f)
            mb.addQuad(rbTopOut0, rbBotOut0, rbBotOut1, rbTopOut1, barrierMetal, 0.35f)

            // Stanchion posts every 3 samples
            if (k % 3 == 0) {
                val lpBase = lcOut0 - s0.right * (barrierThick * 0.5f)
                mb.addCylinder(lpBase, lpBase + s0.up * (barrierHeight + 0.12f), 0.10f, 0.08f, 6, barrierMetal, 0.32f, cap0 = false)
                val rpBase = rcOut0 + s0.right * (barrierThick * 0.5f)
                mb.addCylinder(rpBase, rpBase + s0.up * (barrierHeight + 0.12f), 0.10f, 0.08f, 6, barrierMetal, 0.32f, cap0 = false)
            }

            // 4) Pulsing chevron turn arrows on sharp bends (alpha = 0.72f triggers pulse in TRACK_PBR)
            if (chevronCooldown > 0) {
                chevronCooldown--
            } else if (abs(s0.curvature) > 0.0085f) {
                val turningRight = s0.curvature > 0f
                val outerSide = if (turningRight) -1f else 1f
                val panelCenter = s0.position +
                    s0.right * (outerSide * (hw0 + curbWidth + 0.25f)) +
                    s0.up * (barrierHeight + 1.1f)
                val signFaceDir = -s0.forward
                val panelRight = (if (turningRight) s0.right else -s0.right)
                val chevCol = RgbaColor(1.0f, 0.42f, 0.08f, 0.72f)
                val bgCol = RgbaColor(0.06f, 0.08f, 0.12f, 1.0f)

                val p0 = panelCenter - panelRight * 1.1f - s0.up * 0.65f + signFaceDir * 0.05f
                val p1 = panelCenter + panelRight * 1.1f - s0.up * 0.65f + signFaceDir * 0.05f
                val p2 = panelCenter + panelRight * 1.1f + s0.up * 0.65f + signFaceDir * 0.05f
                val p3 = panelCenter - panelRight * 1.1f + s0.up * 0.65f + signFaceDir * 0.05f
                mb.addQuad(p0, p1, p2, p3, bgCol, 0.40f, doubleSided = true)

                // Bright arrow chevron in front of backing board
                val arrowTip = panelCenter + (if (turningRight) s0.right else -s0.right) * 0.55f + signFaceDir * 0.12f
                val arrowTop = panelCenter - (if (turningRight) s0.right else -s0.right) * 0.40f + s0.up * 0.42f + signFaceDir * 0.12f
                val arrowBot = panelCenter - (if (turningRight) s0.right else -s0.right) * 0.40f - s0.up * 0.42f + signFaceDir * 0.12f
                val arrowInner = panelCenter - (if (turningRight) s0.right else -s0.right) * 0.10f + signFaceDir * 0.12f
                mb.addQuad(arrowBot, arrowTip, arrowTop, arrowInner, chevCol, 0.20f, emissive = 1.85f, doubleSided = true)

                chevronCooldown = 3
            }
        }
    }

    private fun buildStartFinishLine(
        mb: MeshBuilder,
        samples: List<TrackSplineSample>,
        totalLength: Float
    ) {
        val s0 = samples[0]
        val hw = s0.halfWidth * 0.92f
        val cols = 12
        val rows = 2
        val stepU = (hw * 2f) / cols
        val lineLen = 3.2f
        val rowLen = lineLen / rows

        for (r in 0 until rows) {
            val zOff0 = -lineLen * 0.5f + r * rowLen
            val zOff1 = zOff0 + rowLen
            for (c in 0 until cols) {
                val xOff0 = -hw + c * stepU
                val xOff1 = xOff0 + stepU
                val isWhite = (r + c) % 2 == 0
                val col = if (isWhite) RgbaColor(0.95f, 0.97f, 1.0f, 1f) else RgbaColor(0.06f, 0.07f, 0.09f, 1f)
                val lift = s0.up * 0.025f
                val p0 = s0.position + s0.right * xOff0 + s0.forward * zOff0 + lift
                val p1 = s0.position + s0.right * xOff1 + s0.forward * zOff0 + lift
                val p2 = s0.position + s0.right * xOff1 + s0.forward * zOff1 + lift
                val p3 = s0.position + s0.right * xOff0 + s0.forward * zOff1 + lift
                mb.addQuad(p0, p1, p2, p3, col, 0.42f, emissive = if (isWhite) 0.2f else 0f)
            }
        }
    }

    private fun buildRamps(
        mb: MeshBuilder,
        spec: TrackSpec,
        samples: List<TrackSplineSample>,
        cumLengths: FloatArray,
        totalLength: Float
    ) {
        val accent = RgbaColor.fromArgb(spec.biome.accentNeonArgb, alphaOverride = 1f)
        val rampDeck = RgbaColor(0.16f, 0.19f, 0.26f, 1f)
        val rampRail = if (spec.biome.sceneryTheme == SceneryTheme.NEVADA_MESA) {
            RgbaColor(1.0f, 0.55f, 0.05f, 1f)
        } else {
            accent
        }

        val longSegs = 10
        val latSegs = 4

        for (ramp in spec.ramps) {
            // DistanceS is START of ramp: [distanceS, distanceS + length]
            val grid = Array(longSegs + 1) { Array(latSegs + 1) { Vec3.ZERO } }
            val ups = Array(longSegs + 1) { Vec3.UP }
            val rights = Array(longSegs + 1) { Vec3.RIGHT }

            for (i in 0..longSegs) {
                val u = i.toFloat() / longSegs.toFloat()
                val s = ramp.distanceS + u * ramp.length
                val sample = sampleAtDistance(samples, cumLengths, totalLength, s)
                ups[i] = sample.up
                rights[i] = sample.right
                val longProfile = 0.22f * u + 0.78f * u * u

                for (j in 0..latSegs) {
                    val v = j.toFloat() / latSegs.toFloat() // 0..1 across width
                    val latLocal = (v - 0.5f) * 2f * ramp.halfWidth
                    val h = when (ramp.type) {
                        RampType.FLAT_JUMP -> ramp.height * longProfile
                        RampType.BARREL_ROLL -> {
                            // Curved side-kicker rising smoothly toward the outer kick side
                            val kickT = if (ramp.lateralOffset >= 0f) v else (1f - v)
                            val curved = 0.28f + 0.92f * kickT.pow(1.55f)
                            ramp.height * longProfile * curved
                        }
                    }
                    grid[i][j] = sample.position +
                        sample.right * (ramp.lateralOffset + latLocal) +
                        sample.up * (h + 0.02f)
                }
            }

            // Ramp top surface
            for (i in 0 until longSegs) {
                for (j in 0 until latSegs) {
                    val isCenterStripe = (j == 1 || j == 2)
                    val deckCol = if (isCenterStripe && i % 2 == 1) rampRail else rampDeck
                    val em = if (isCenterStripe && i % 2 == 1) 1.35f else 0.05f
                    mb.addQuad(grid[i][j], grid[i][j + 1], grid[i + 1][j + 1], grid[i + 1][j], deckCol, 0.35f, emissive = em)
                }
            }

            // Left & right structural side skirts down to road + glowing neon top edges
            for (i in 0 until longSegs) {
                val s0 = sampleAtDistance(samples, cumLengths, totalLength, ramp.distanceS + (i.toFloat() / longSegs) * ramp.length)
                val s1 = sampleAtDistance(samples, cumLengths, totalLength, ramp.distanceS + ((i + 1).toFloat() / longSegs) * ramp.length)
                val lBase0 = s0.position + s0.right * (ramp.lateralOffset - ramp.halfWidth)
                val lBase1 = s1.position + s1.right * (ramp.lateralOffset - ramp.halfWidth)
                mb.addQuad(lBase0, grid[i][0], grid[i + 1][0], lBase1, rampDeck, 0.45f)

                val rBase0 = s0.position + s0.right * (ramp.lateralOffset + ramp.halfWidth)
                val rBase1 = s1.position + s1.right * (ramp.lateralOffset + ramp.halfWidth)
                mb.addQuad(grid[i][latSegs], rBase0, rBase1, grid[i + 1][latSegs], rampDeck, 0.45f)

                // Neon side rail strips
                mb.addCylinder(grid[i][0], grid[i + 1][0], 0.09f, 0.09f, 6, rampRail, 0.18f, emissive = 1.6f)
                mb.addCylinder(grid[i][latSegs], grid[i + 1][latSegs], 0.09f, 0.09f, 6, rampRail, 0.18f, emissive = 1.6f)
            }

            // Back launch wall
            val sEnd = sampleAtDistance(samples, cumLengths, totalLength, ramp.distanceS + ramp.length)
            for (j in 0 until latSegs) {
                val b0 = sEnd.position + sEnd.right * (ramp.lateralOffset + ((j.toFloat() / latSegs) - 0.5f) * 2f * ramp.halfWidth)
                val b1 = sEnd.position + sEnd.right * (ramp.lateralOffset + (((j + 1).toFloat() / latSegs) - 0.5f) * 2f * ramp.halfWidth)
                mb.addQuad(grid[longSegs][j], b0, b1, grid[longSegs][j + 1], rampDeck, 0.55f)
            }
        }
    }

    private fun buildBoostPads(
        mb: MeshBuilder,
        spec: TrackSpec,
        samples: List<TrackSplineSample>,
        cumLengths: FloatArray,
        totalLength: Float
    ) {
        // Alpha 0.82f tags animated boost chevrons in TRACK_PBR
        val padCol = RgbaColor(0.05f, 0.92f, 1.0f, 0.82f)
        val segs = 4
        for (pad in spec.boostPads) {
            val hw = pad.width * 0.5f
            for (i in 0 until segs) {
                val u0 = i.toFloat() / segs.toFloat()
                val u1 = (i + 1).toFloat() / segs.toFloat()
                val s0 = sampleAtDistance(samples, cumLengths, totalLength, pad.distanceS + u0 * pad.length)
                val s1 = sampleAtDistance(samples, cumLengths, totalLength, pad.distanceS + u1 * pad.length)

                val p0 = s0.position + s0.right * (pad.lateralOffset - hw) + s0.up * 0.04f
                val p1 = s0.position + s0.right * (pad.lateralOffset + hw) + s0.up * 0.04f
                val p2 = s1.position + s1.right * (pad.lateralOffset + hw) + s1.up * 0.04f
                val p3 = s1.position + s1.right * (pad.lateralOffset - hw) + s1.up * 0.04f

                val a = mb.addVertex(p0, s0.up, 0f, u0, padCol, 0.22f, 1.6f)
                val b = mb.addVertex(p1, s0.up, 1f, u0, padCol, 0.22f, 1.6f)
                val c = mb.addVertex(p2, s1.up, 1f, u1, padCol, 0.22f, 1.6f)
                val d = mb.addVertex(p3, s1.up, 0f, u1, padCol, 0.22f, 1.6f)
                mb.addQuadIndices(a, b, c, d)
            }
        }
    }

    private fun buildStartFinishGantry(
        mb: MeshBuilder,
        spec: TrackSpec,
        samples: List<TrackSplineSample>
    ): List<Vec3> {
        val s0 = samples[0]
        val hw = s0.halfWidth + 2.2f
        val gantryHeight = 7.6f
        val towerDark = RgbaColor(0.11f, 0.13f, 0.17f, 1f)
        val towerAccent = RgbaColor.fromArgb(spec.biome.accentNeonArgb, alphaOverride = 1f)

        val xf = Mat4.fromBasisAndTranslation(s0.forward, s0.up, s0.position)

        // Left & right swept pillars
        for (side in floatArrayOf(-1f, 1f)) {
            mb.addBox(
                center = Vec3(side * hw, gantryHeight * 0.5f, 0f),
                size = Vec3(1.1f, gantryHeight + 0.6f, 1.6f),
                color = towerDark, matRoughness = 0.30f, transform = xf
            )
            mb.addBox(
                center = Vec3(side * (hw - 0.56f), gantryHeight * 0.52f, 0f),
                size = Vec3(0.14f, gantryHeight * 0.84f, 0.32f),
                color = towerAccent, matRoughness = 0.18f, emissive = 1.6f, transform = xf
            )
        }

        // Overhead cantilevered bridge beam
        mb.addBox(
            center = Vec3(0f, gantryHeight, 0f),
            size = Vec3(hw * 2f + 1.4f, 1.45f, 1.8f),
            color = towerDark, matRoughness = 0.28f, transform = xf
        )
        // Glowing neon header strip facing grid
        mb.addBox(
            center = Vec3(0f, gantryHeight + 0.45f, 0.92f),
            size = Vec3(hw * 1.75f, 0.24f, 0.12f),
            color = towerAccent, matRoughness = 0.15f, emissive = 1.85f, transform = xf
        )

        // Signal pod housing for 4 countdown orbs
        mb.addBox(
            center = Vec3(0f, gantryHeight - 0.25f, 0.85f),
            size = Vec3(6.8f, 1.05f, 0.65f),
            color = RgbaColor(0.05f, 0.06f, 0.08f, 1f),
            matRoughness = 0.35f,
            transform = xf
        )

        // Compute world positions for the 4 countdown signal orbs (visible both ahead and behind)
        val orbLocalXs = floatArrayOf(-2.25f, -0.75f, 0.75f, 2.25f)
        return orbLocalXs.map { ox ->
            xf.transformPoint(Vec3(ox, gantryHeight - 0.25f, 1.15f))
        }
    }

    private fun buildCountdownOrbMesh(): MeshData {
        val mb = MeshBuilder(120, 220)
        mb.addSphere(
            center = Vec3.ZERO,
            radius = 0.42f,
            stacks = 10,
            slices = 14,
            color = RgbaColor.PAINT_MASK, // Uses uPaintColor in CAR_PBR for dynamic red/amber/green!
            matRoughness = 0.12f,
            emissive = 1.40f
        )
        return mb.build()
    }

    private fun buildNitroBottleMesh(isGold: Boolean): MeshData {
        val mb = MeshBuilder(120, 240)
        val bodyCol = if (isGold) {
            RgbaColor(1.0f, 0.74f, 0.08f, 1.0f)
        } else {
            RgbaColor(0.05f, 0.90f, 1.0f, 1.0f)
        }
        val capCol = RgbaColor(0.86f, 0.90f, 0.95f, 1.0f)
        val scale = if (isGold) 1.24f else 1.0f

        // Faceted hexagonal crystal flask centered at (0,0,0)
        mb.addCylinder(
            p0 = Vec3(0f, -0.52f * scale, 0f),
            p1 = Vec3(0f, 0.28f * scale, 0f),
            r0 = 0.30f * scale,
            r1 = 0.34f * scale,
            segments = 6,
            color = bodyCol,
            matRoughness = 0.14f,
            emissive = if (isGold) 1.75f else 1.45f
        )
        // Tapered crystal shoulder + neck
        mb.addCylinder(
            p0 = Vec3(0f, 0.28f * scale, 0f),
            p1 = Vec3(0f, 0.56f * scale, 0f),
            r0 = 0.34f * scale,
            r1 = 0.14f * scale,
            segments = 6,
            color = bodyCol,
            matRoughness = 0.14f,
            emissive = if (isGold) 1.75f else 1.45f
        )
        // Metallic nozzle cap
        mb.addCylinder(
            p0 = Vec3(0f, 0.56f * scale, 0f),
            p1 = Vec3(0f, 0.74f * scale, 0f),
            r0 = 0.16f * scale,
            r1 = 0.14f * scale,
            segments = 8,
            color = capCol,
            matRoughness = 0.16f,
            emissive = 0.35f
        )
        // Base ring
        mb.addCylinder(
            p0 = Vec3(0f, -0.64f * scale, 0f),
            p1 = Vec3(0f, -0.52f * scale, 0f),
            r0 = 0.24f * scale,
            r1 = 0.30f * scale,
            segments = 6,
            color = capCol,
            matRoughness = 0.20f,
            emissive = 0.25f
        )
        return mb.build()
    }

    private fun isClearOfTrack(
        pos: Vec3,
        samples: List<TrackSplineSample>,
        extraMargin: Float
    ): Boolean {
        // Check every 2nd sample for fast clearance verification (road width ~22m, spacing ~7m)
        for (i in samples.indices step 2) {
            val s = samples[i]
            val dx = pos.x - s.position.x
            val dz = pos.z - s.position.z
            val minDist = s.halfWidth + extraMargin
            if (dx * dx + dz * dz < minDist * minDist && abs(pos.y - s.position.y) < 16f) {
                return false
            }
        }
        return true
    }

    private fun deterministicRand(seed: Int): Float {
        val x = sin(seed * 12.9898f + 78.233f) * 43758.5453f
        return x - kotlin.math.floor(x)
    }

    private fun buildBiomeScenery(
        mb: MeshBuilder,
        spec: TrackSpec,
        samples: List<TrackSplineSample>
    ) {
        when (spec.biome.sceneryTheme) {
            SceneryTheme.TOKYO_CYBER -> buildTokyoScenery(mb, spec, samples)
            SceneryTheme.NEVADA_MESA -> buildNevadaScenery(mb, samples)
            SceneryTheme.ALPINE_PEAKS -> buildAlpineScenery(mb, spec, samples)
            SceneryTheme.MIAMI_PALMS -> buildMiamiScenery(mb, spec, samples)
            SceneryTheme.ICELAND_LAVA -> buildIcelandScenery(mb, samples)
            SceneryTheme.MONACO_MARINA -> buildMonacoScenery(mb, spec, samples)
        }
    }

    private fun buildTokyoScenery(mb: MeshBuilder, spec: TrackSpec, samples: List<TrackSplineSample>) {
        val glassTower = RgbaColor(0.08f, 0.11f, 0.19f, 0.82f) // alpha 0.82 enables procedural glowing windows!
        val darkSteel = RgbaColor(0.09f, 0.11f, 0.16f, 1.0f)
        val neonCyan = RgbaColor(0.0f, 0.94f, 1.0f, 1.0f)
        val neonMagenta = RgbaColor(1.0f, 0.12f, 0.58f, 1.0f)

        // Neon skyscrapers flanking both sides of the expressway
        for (k in samples.indices step 6) {
            val s = samples[k]
            for (side in floatArrayOf(-1f, 1f)) {
                val r1 = deterministicRand(k * 7 + (if (side > 0) 1 else 2))
                val r2 = deterministicRand(k * 13 + (if (side > 0) 3 else 4))
                val w = 14f + r1 * 16f
                val d = 14f + r2 * 18f
                val h = 42f + r1 * 105f
                val distOut = s.halfWidth + 13f + w * 0.5f + r2 * 18f
                val basePos = s.position + s.right * (side * distOut)
                val center = Vec3(basePos.x, basePos.y - 20f + h * 0.5f, basePos.z)
                if (!isClearOfTrack(Vec3(basePos.x, s.position.y, basePos.z), samples, w * 0.55f + 4f)) continue

                val xf = Mat4.fromBasisAndTranslation(s.forward, Vec3.UP, center)
                mb.addBox(Vec3.ZERO, Vec3(w, h, d), glassTower, 0.25f, transform = xf)

                // Rooftop neon crown trim & spire
                val trimCol = if ((k + (if (side > 0) 1 else 0)) % 2 == 0) neonCyan else neonMagenta
                mb.addBox(
                    Vec3(0f, h * 0.5f + 0.6f, 0f),
                    Vec3(w * 0.92f, 1.2f, d * 0.92f),
                    trimCol, 0.18f, emissive = 1.65f, transform = xf
                )
                if (r1 > 0.55f) {
                    mb.addCylinder(
                        Vec3(center.x, center.y + h * 0.5f, center.z),
                        Vec3(center.x, center.y + h * 0.5f + 18f, center.z),
                        0.45f, 0.12f, 6, trimCol, 0.2f, emissive = 1.5f
                    )
                }
            }

            // Illuminated overhead Tokyo expressway steel arches spanning road
            if (k % 36 == 18) {
                val span = s.halfWidth + 3.2f
                val archH = 9.8f
                val xf = Mat4.fromBasisAndTranslation(s.forward, s.up, s.position)
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBox(Vec3(side * span, archH * 0.5f, 0f), Vec3(1.1f, archH, 1.4f), darkSteel, 0.30f, transform = xf)
                }
                mb.addBox(Vec3(0f, archH, 0f), Vec3(span * 2f + 1.4f, 1.2f, 1.6f), darkSteel, 0.30f, transform = xf)
                mb.addBox(Vec3(0f, archH - 0.5f, 0.85f), Vec3(span * 1.85f, 0.28f, 0.12f), neonCyan, 0.15f, emissive = 1.8f, transform = xf)
            }
        }
    }

    private fun buildNevadaScenery(mb: MeshBuilder, samples: List<TrackSplineSample>) {
        val redRock = RgbaColor(0.68f, 0.30f, 0.18f, 1.0f)
        val mesaOchre = RgbaColor(0.78f, 0.42f, 0.22f, 1.0f)
        val darkCliff = RgbaColor(0.46f, 0.20f, 0.14f, 1.0f)
        val desertFloor = RgbaColor(0.55f, 0.34f, 0.22f, 1.0f)

        // Wide desert canyon floor plane beneath track
        mb.addQuad(
            Vec3(-700f, -18f, 700f), Vec3(700f, -18f, 700f),
            Vec3(700f, -18f, -700f), Vec3(-700f, -18f, -700f),
            desertFloor, 0.94f
        )

        for (k in samples.indices step 8) {
            val s = samples[k]
            for (side in floatArrayOf(-1f, 1f)) {
                val r1 = deterministicRand(k * 11 + (if (side > 0) 5 else 9))
                val r2 = deterministicRand(k * 19 + (if (side > 0) 2 else 7))
                val radius = 12f + r1 * 22f
                val height = 22f + r2 * 48f
                val distOut = s.halfWidth + 14f + radius + r1 * 26f
                val pos = s.position + s.right * (side * distOut)
                if (!isClearOfTrack(pos, samples, radius + 4f)) continue

                // Stepped sandstone mesa tiers
                val baseY = pos.y - 25f
                mb.addCylinder(
                    Vec3(pos.x, baseY, pos.z),
                    Vec3(pos.x, baseY + height * 0.65f, pos.z),
                    radius * 1.15f, radius * 0.85f, 7, redRock, 0.92f
                )
                mb.addCylinder(
                    Vec3(pos.x, baseY + height * 0.65f, pos.z),
                    Vec3(pos.x, baseY + height, pos.z),
                    radius * 0.72f, radius * 0.52f, 7, mesaOchre, 0.90f
                )
            }

            // Dramatic natural red-rock canyon arches over track
            if (k % 54 == 24) {
                val span = s.halfWidth + 5.5f
                val archH = 12.5f
                val xf = Mat4.fromBasisAndTranslation(s.forward, s.up, s.position)
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBox(Vec3(side * span, archH * 0.45f, 0f), Vec3(4.5f, archH + 10f, 5.5f), darkCliff, 0.92f, transform = xf)
                }
                mb.addBox(Vec3(0f, archH, 0f), Vec3(span * 2f + 5f, 3.8f, 5.2f), redRock, 0.90f, transform = xf)
            }
        }
    }

    private fun buildAlpineScenery(mb: MeshBuilder, spec: TrackSpec, samples: List<TrackSplineSample>) {
        val slateRock = RgbaColor(0.28f, 0.33f, 0.40f, 1.0f)
        val snowWhite = RgbaColor(0.92f, 0.96f, 1.0f, 1.0f)
        val pineGreen = RgbaColor(0.11f, 0.29f, 0.19f, 1.0f)
        val trunkBrown = RgbaColor(0.28f, 0.18f, 0.12f, 1.0f)
        val concrete = RgbaColor(0.45f, 0.48f, 0.52f, 1.0f)
        val tunnelNeon = RgbaColor(0.0f, 0.92f, 1.0f, 1.0f)

        // Snow-capped mountain peaks & alpine pine forests
        for (k in samples.indices step 7) {
            val s = samples[k]
            for (side in floatArrayOf(-1f, 1f)) {
                val r1 = deterministicRand(k * 17 + (if (side > 0) 1 else 4))
                val r2 = deterministicRand(k * 23 + (if (side > 0) 6 else 8))
                val distOut = s.halfWidth + 24f + r1 * 40f
                val peakPos = s.position + s.right * (side * distOut)
                val peakR = 24f + r2 * 26f
                val peakH = 48f + r1 * 68f
                if (isClearOfTrack(peakPos, samples, peakR * 0.78f)) {
                    val baseY = peakPos.y - 25f
                    mb.addCylinder(
                        Vec3(peakPos.x, baseY, peakPos.z),
                        Vec3(peakPos.x, baseY + peakH * 0.62f, peakPos.z),
                        peakR, peakR * 0.38f, 7, slateRock, 0.88f
                    )
                    mb.addCone(
                        Vec3(peakPos.x, baseY + peakH * 0.60f, peakPos.z),
                        Vec3(peakPos.x, baseY + peakH, peakPos.z),
                        peakR * 0.40f, 7, snowWhite, 0.72f
                    )
                }

                // Roadside evergreen pines closer to track
                val treePos = s.position + s.right * (side * (s.halfWidth + 6.5f + r2 * 8f))
                if (isClearOfTrack(treePos, samples, 3.8f)) {
                    val ty = treePos.y - 1.5f
                    mb.addCylinder(Vec3(treePos.x, ty, treePos.z), Vec3(treePos.x, ty + 3.0f, treePos.z), 0.35f, 0.25f, 6, trunkBrown, 0.90f)
                    mb.addCone(Vec3(treePos.x, ty + 2.5f, treePos.z), Vec3(treePos.x, ty + 7.5f, treePos.z), 2.3f, 7, pineGreen, 0.85f)
                    mb.addCone(Vec3(treePos.x, ty + 5.2f, treePos.z), Vec3(treePos.x, ty + 10.2f, treePos.z), 1.6f, 7, snowWhite.lerp(pineGreen, 0.5f), 0.80f)
                }
            }
        }

        // Reinforced avalanche snow-shed tunnel frames along back mountain stretch
        val tunnelStart = (samples.size * 0.42f).toInt()
        val tunnelEnd = (samples.size * 0.50f).toInt()
        for (k in tunnelStart..tunnelEnd step 2) {
            val s = samples[k]
            val span = s.halfWidth + 2.4f
            val h = 7.4f
            val xf = Mat4.fromBasisAndTranslation(s.forward, s.up, s.position)
            for (side in floatArrayOf(-1f, 1f)) {
                mb.addBox(Vec3(side * span, h * 0.5f, 0f), Vec3(1.2f, h, 3.8f), concrete, 0.82f, transform = xf)
            }
            mb.addBox(Vec3(0f, h, 0f), Vec3(span * 2f + 1.6f, 1.3f, 4.2f), concrete, 0.82f, transform = xf)
            mb.addBox(Vec3(0f, h - 0.7f, 0f), Vec3(span * 1.4f, 0.16f, 2.2f), tunnelNeon, 0.18f, emissive = 1.6f, transform = xf)
        }
    }

    private fun buildMiamiScenery(mb: MeshBuilder, spec: TrackSpec, samples: List<TrackSplineSample>) {
        // Alpha 0.72 triggers shimmering coastal water normal waves in SCENERY_LIT
        val oceanWater = RgbaColor(0.04f, 0.44f, 0.66f, 0.72f)
        val beachSand = RgbaColor(0.84f, 0.76f, 0.60f, 1.0f)
        val trunkCol = RgbaColor(0.44f, 0.30f, 0.20f, 1.0f)
        val frondCol = RgbaColor(0.12f, 0.58f, 0.28f, 1.0f)
        val pastelPink = RgbaColor(0.95f, 0.52f, 0.74f, 0.82f) // 0.82 -> procedural glowing windows
        val pastelMint = RgbaColor(0.45f, 0.86f, 0.84f, 0.82f)
        val bridgeWhite = RgbaColor(0.88f, 0.90f, 0.95f, 1.0f)
        val neonPink = RgbaColor(1.0f, 0.18f, 0.68f, 1.0f)

        // Coastal ocean plane
        mb.addQuad(
            Vec3(-900f, -2.5f, 900f), Vec3(900f, -2.5f, 900f),
            Vec3(900f, -2.5f, -900f), Vec3(-900f, -2.5f, -900f),
            oceanWater, 0.12f
        )

        for (k in samples.indices step 5) {
            val s = samples[k]
            // Palm trees flanking boulevard
            for (side in floatArrayOf(-1f, 1f)) {
                val r1 = deterministicRand(k * 13 + (if (side > 0) 2 else 5))
                val palmPos = s.position + s.right * (side * (s.halfWidth + 5.5f + r1 * 4.5f))
                if (palmPos.y > 0.5f && isClearOfTrack(palmPos, samples, 3.2f)) {
                    val base = palmPos - Vec3(0f, 0.8f, 0f)
                    val lean = s.right * (side * 1.4f)
                    val mid = base + Vec3(lean.x * 0.4f, 5.0f, lean.z * 0.4f)
                    val crown = base + Vec3(lean.x, 9.8f, lean.z)
                    mb.addCylinder(base, mid, 0.34f, 0.25f, 6, trunkCol, 0.85f)
                    mb.addCylinder(mid, crown, 0.25f, 0.16f, 6, trunkCol, 0.85f)
                    // 6 radiating palm fronds
                    for (f in 0 until 6) {
                        val a = f * (MathUtil.TWO_PI_F / 6f) + r1 * 2f
                        val frondDir = Vec3(cos(a), -0.25f, sin(a)).normalized()
                        val tip = crown + frondDir * 3.4f
                        val perp = Vec3(-sin(a), 0f, cos(a)) * 0.42f
                        mb.addQuad(crown - perp, crown + perp, tip + perp * 0.2f, tip - perp * 0.2f, frondCol, 0.65f, doubleSided = true)
                    }
                }
            }

            // Art-Deco coastal towers
            if (k % 15 == 0) {
                val side = if ((k / 15) % 2 == 0) -1f else 1f
                val r2 = deterministicRand(k * 29)
                val distOut = s.halfWidth + 24f + r2 * 18f
                val bPos = s.position + s.right * (side * distOut)
                if (isClearOfTrack(bPos, samples, 16f)) {
                    val h = 36f + r2 * 56f
                    val col = if ((k / 15) % 4 == 0) pastelPink else pastelMint
                    val xf = Mat4.fromBasisAndTranslation(s.forward, Vec3.UP, Vec3(bPos.x, h * 0.5f - 6f, bPos.z))
                    mb.addBox(Vec3.ZERO, Vec3(16f, h, 16f), col, 0.35f, transform = xf)
                    mb.addBox(Vec3(0f, h * 0.5f + 0.6f, 0f), Vec3(14f, 1.2f, 14f), neonPink, 0.18f, emissive = 1.6f, transform = xf)
                }
            }

            // Suspension bridge pylons on elevated bay stretch
            if (k % 32 == 10 && s.position.y > 5.0f) {
                val span = s.halfWidth + 2.4f
                val pylonH = 26f
                val xf = Mat4.fromBasisAndTranslation(s.forward, s.up, s.position)
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBox(Vec3(side * span, pylonH * 0.5f - 4f, 0f), Vec3(1.6f, pylonH, 2.2f), bridgeWhite, 0.35f, transform = xf)
                    // Diagonal stay cables
                    mb.addCylinder(
                        xf.transformPoint(Vec3(side * span, pylonH - 4f, 0f)),
                        xf.transformPoint(Vec3(side * (span - 0.4f), 2f, -14f)),
                        0.08f, 0.08f, 6, neonPink, 0.2f, emissive = 1.2f
                    )
                    mb.addCylinder(
                        xf.transformPoint(Vec3(side * span, pylonH - 4f, 0f)),
                        xf.transformPoint(Vec3(side * (span - 0.4f), 2f, 14f)),
                        0.08f, 0.08f, 6, neonPink, 0.2f, emissive = 1.2f
                    )
                }
                mb.addBox(Vec3(0f, pylonH - 6f, 0f), Vec3(span * 2f + 1.8f, 1.4f, 1.8f), bridgeWhite, 0.35f, transform = xf)
            }
        }

        // Sandy shoreline strip
        mb.addBox(Vec3(0f, -2.6f, 0f), Vec3(240f, 1.2f, 240f), beachSand, 0.90f)
    }

    private fun buildIcelandScenery(mb: MeshBuilder, samples: List<TrackSplineSample>) {
        val basalt = RgbaColor(0.11f, 0.12f, 0.15f, 1.0f)
        val basaltLight = RgbaColor(0.19f, 0.20f, 0.24f, 1.0f)
        // Alpha 0.72 triggers flowing wave shimmer in SCENERY_LIT
        val lavaGlow = RgbaColor(1.0f, 0.32f, 0.04f, 0.72f)

        // Volcanic caldera obsidian floor + molten magma valley plane below bridges
        mb.addQuad(
            Vec3(-750f, -14f, 750f), Vec3(750f, -14f, 750f),
            Vec3(750f, -14f, -750f), Vec3(-750f, -14f, -750f),
            basalt, 0.92f
        )

        for (k in samples.indices step 5) {
            val s = samples[k]
            // Clustered hexagonal basalt columns
            for (side in floatArrayOf(-1f, 1f)) {
                val r1 = deterministicRand(k * 17 + (if (side > 0) 3 else 8))
                val r2 = deterministicRand(k * 31 + (if (side > 0) 4 else 1))
                val baseCenter = s.position + s.right * (side * (s.halfWidth + 9f + r1 * 18f))
                if (!isClearOfTrack(baseCenter, samples, 5.5f)) continue

                for (colIdx in 0 until 3) {
                    val offset = Vec3((colIdx - 1) * 3.1f, 0f, (r2 - 0.5f) * 4.5f)
                    val colPos = baseCenter + offset
                    val colH = 14f + r1 * 28f + colIdx * 5f
                    val colColor = if (colIdx == 1) basaltLight else basalt
                    mb.addCylinder(
                        Vec3(colPos.x, colPos.y - 18f, colPos.z),
                        Vec3(colPos.x, colPos.y - 18f + colH, colPos.z),
                        2.1f, 1.95f, 6, colColor, 0.78f
                    )
                }

                // Glowing molten lava river channels alongside road
                if (k % 10 == 0) {
                    val lavaPos = s.position + s.right * (side * (s.halfWidth + 16f))
                    if (isClearOfTrack(lavaPos, samples, 4.5f)) {
                        mb.addBox(
                            center = Vec3(lavaPos.x, lavaPos.y - 5.5f, lavaPos.z),
                            size = Vec3(9.5f, 0.6f, 24f),
                            color = lavaGlow, matRoughness = 0.20f, emissive = 2.1f
                        )
                    }
                }
            }
        }
    }

    private fun buildMonacoScenery(mb: MeshBuilder, spec: TrackSpec, samples: List<TrackSplineSample>) {
        // Alpha 0.72 -> shimmering Mediterranean harbor water
        val harborWater = RgbaColor(0.05f, 0.30f, 0.56f, 0.72f)
        val casinoCream = RgbaColor(0.92f, 0.85f, 0.72f, 0.82f)
        val casinoGold = RgbaColor(1.0f, 0.80f, 0.24f, 1.0f)
        val grandstandSeat = RgbaColor(0.75f, 0.16f, 0.20f, 1.0f)
        val roofWhite = RgbaColor(0.92f, 0.94f, 0.97f, 1.0f)
        val yachtHull = RgbaColor(0.96f, 0.97f, 0.99f, 1.0f)
        val tunnelWall = RgbaColor(0.24f, 0.26f, 0.30f, 1.0f)
        val tunnelLight = RgbaColor(1.0f, 0.84f, 0.45f, 1.0f)

        // Mediterranean harbor water plane
        mb.addQuad(
            Vec3(-800f, -3.5f, 800f), Vec3(800f, -3.5f, 800f),
            Vec3(800f, -3.5f, -800f), Vec3(-800f, -3.5f, -800f),
            harborWater, 0.10f
        )

        for (k in samples.indices step 8) {
            val s = samples[k]
            // Grandstands near start/finish straight
            if (k < 30 || k > samples.size - 24) {
                val pos = s.position - s.right * (s.halfWidth + 9.5f)
                if (isClearOfTrack(pos, samples, 5.5f)) {
                    val xf = Mat4.fromBasisAndTranslation(s.forward, Vec3.UP, pos)
                    mb.addBox(Vec3(0f, 3.0f, 0f), Vec3(8.5f, 6.0f, 14f), grandstandSeat, 0.75f, transform = xf)
                    mb.addBox(Vec3(1.2f, 8.2f, 0f), Vec3(10.5f, 0.6f, 14.5f), roofWhite, 0.45f, transform = xf)
                }
            }

            // Ornate Monte Carlo Casino buildings along outer boulevard
            if (k % 16 == 0) {
                val r = deterministicRand(k * 19)
                val side = if ((k / 16) % 2 == 0) 1f else -1f
                val bPos = s.position + s.right * (side * (s.halfWidth + 20f + r * 14f))
                if (isClearOfTrack(bPos, samples, 13f)) {
                    val h = 22f + r * 26f
                    val xf = Mat4.fromBasisAndTranslation(s.forward, Vec3.UP, Vec3(bPos.x, bPos.y + h * 0.5f - 5f, bPos.z))
                    mb.addBox(Vec3.ZERO, Vec3(18f, h, 20f), casinoCream, 0.55f, transform = xf)
                    mb.addBox(Vec3(0f, h * 0.5f + 0.8f, 0f), Vec3(16f, 1.4f, 18f), casinoGold, 0.20f, emissive = 0.85f, transform = xf)
                }
            }

            // Moored luxury superyachts in the harbor bay
            if (k % 24 == 12) {
                val yachtPos = s.position + s.right * (s.halfWidth + 38f)
                if (isClearOfTrack(yachtPos, samples, 20f)) {
                    val yBase = Vec3(yachtPos.x, -2.5f, yachtPos.z)
                    val xf = Mat4.fromBasisAndTranslation(s.forward, Vec3.UP, yBase)
                    mb.addBox(Vec3(0f, 1.4f, 0f), Vec3(7.5f, 2.8f, 26f), yachtHull, 0.22f, transform = xf)
                    mb.addBox(Vec3(0f, 4.0f, 2f), Vec3(5.4f, 2.6f, 14f), yachtHull, 0.20f, transform = xf)
                    mb.addBox(Vec3(0f, 5.5f, 4f), Vec3(4.0f, 0.4f, 8f), casinoGold, 0.25f, emissive = 0.5f, transform = xf)
                }
            }
        }

        // Iconic Monaco harbor tunnel section
        val tStart = (samples.size * 0.60f).toInt()
        val tEnd = (samples.size * 0.70f).toInt()
        for (k in tStart..tEnd step 2) {
            val s = samples[k]
            val span = s.halfWidth + 2.1f
            val h = 7.0f
            val xf = Mat4.fromBasisAndTranslation(s.forward, s.up, s.position)
            for (side in floatArrayOf(-1f, 1f)) {
                mb.addBox(Vec3(side * span, h * 0.5f, 0f), Vec3(1.1f, h, 4.2f), tunnelWall, 0.70f, transform = xf)
            }
            mb.addBox(Vec3(0f, h, 0f), Vec3(span * 2f + 1.4f, 1.2f, 4.4f), tunnelWall, 0.70f, transform = xf)
            mb.addBox(Vec3(0f, h - 0.65f, 0f), Vec3(2.2f, 0.14f, 2.4f), tunnelLight, 0.15f, emissive = 1.9f, transform = xf)
        }
    }
}
