package com.nitroapex.racing3d.engine

import com.nitroapex.racing3d.core.DiffuserStyle
import com.nitroapex.racing3d.core.Mat4
import com.nitroapex.racing3d.core.MathUtil
import com.nitroapex.racing3d.core.SpoilerStyle
import com.nitroapex.racing3d.core.SupercarCatalog
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.SupercarSpec
import com.nitroapex.racing3d.core.TaillightStyle
import com.nitroapex.racing3d.core.Vec3
import com.nitroapex.racing3d.core.WheelStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Multi-part 3D mesh bundle for one supercar model.
 * Coordinate convention:
 * - Right-handed OpenGL (+Y up).
 * - Local nose at -Z, rear/exhaust at +Z, roof at +Y, right at +X, wheel ground contact at y = 0.
 */
data class CarMeshSet(
    val bodyMesh: MeshData,
    val spoilerMesh: MeshData,
    val wheelMesh: MeshData,
    val diffuserMesh: MeshData,
    val nitroConeMesh: MeshData,
    val underglowMesh: MeshData,
    val spec: SupercarSpec,
    val frontAxleZ: Float,
    val rearAxleZ: Float,
    val halfTrackX: Float,
    val exhaustAnchors: List<Vec3>
)

/**
 * Pure-Kotlin procedural 3D supercar sculptor generating distinct multi-part meshes
 * for all 8 SupercarIds using SupercarVisualParams and custom wheels / diffusers.
 */
object SupercarMeshBuilder {

    fun buildAll(): Map<SupercarId, CarMeshSet> =
        SupercarCatalog.allCars.associate { it.id to build(it) }

    fun build(
        carId: SupercarId,
        wheelStyle: WheelStyle = WheelStyle.TWIN_5_SPOKE,
        diffuserStyle: DiffuserStyle = DiffuserStyle.STOCK_AERO
    ): CarMeshSet = build(SupercarCatalog.get(carId), wheelStyle, diffuserStyle)

    fun build(
        spec: SupercarSpec,
        wheelStyle: WheelStyle = WheelStyle.TWIN_5_SPOKE,
        diffuserStyle: DiffuserStyle = DiffuserStyle.STOCK_AERO
    ): CarMeshSet {
        val v = spec.visual
        val frontAxleZ = -v.wheelbase * 0.50f
        val rearAxleZ = v.wheelbase * 0.50f
        val halfTrackX = v.trackWidth * 0.50f
        val exhaustAnchors = computeExhaustAnchors(spec)

        val bodyMesh = buildBodyMesh(spec, frontAxleZ, rearAxleZ, halfTrackX, exhaustAnchors)
        val spoilerMesh = buildSpoilerMesh(spec)
        val wheelMesh = buildWheelMesh(spec, wheelStyle)
        val diffuserMesh = buildDiffuserMesh(spec, diffuserStyle)
        val nitroConeMesh = buildNitroConeMesh()
        val underglowMesh = buildUnderglowMesh(spec)

        return CarMeshSet(
            bodyMesh = bodyMesh,
            spoilerMesh = spoilerMesh,
            wheelMesh = wheelMesh,
            diffuserMesh = diffuserMesh,
            nitroConeMesh = nitroConeMesh,
            underglowMesh = underglowMesh,
            spec = spec,
            frontAxleZ = frontAxleZ,
            rearAxleZ = rearAxleZ,
            halfTrackX = halfTrackX,
            exhaustAnchors = exhaustAnchors
        )
    }

    private fun computeExhaustAnchors(spec: SupercarSpec): List<Vec3> {
        val v = spec.visual
        val rearZ = v.bodyLength * 0.50f + 0.03f
        val lowY = 0.28f
        return when {
            v.quadCenterExhaust -> listOf(
                Vec3(-0.22f, v.bodyHeight * 0.72f, rearZ * 0.52f),
                Vec3(-0.08f, v.bodyHeight * 0.74f, rearZ * 0.52f),
                Vec3(0.08f, v.bodyHeight * 0.74f, rearZ * 0.52f),
                Vec3(0.22f, v.bodyHeight * 0.72f, rearZ * 0.52f)
            )
            v.dualExhaustSplit -> listOf(
                Vec3(-v.bodyWidth * 0.28f, lowY, rearZ),
                Vec3(v.bodyWidth * 0.28f, lowY, rearZ)
            )
            else -> listOf(
                Vec3(-0.14f, lowY + 0.05f, rearZ),
                Vec3(0.14f, lowY + 0.05f, rearZ)
            )
        }
    }

    private fun buildBodyMesh(
        spec: SupercarSpec,
        frontAxleZ: Float,
        rearAxleZ: Float,
        halfTrackX: Float,
        exhaustAnchors: List<Vec3>
    ): MeshData {
        val mb = MeshBuilder(1600, 3200)
        val v = spec.visual
        val halfL = v.bodyLength * 0.5f
        val halfW = v.bodyWidth * 0.5f
        val h = v.bodyHeight
        val wheelR = v.wheelRadius
        val wheelW = v.wheelWidth
        val paint = RgbaColor.PAINT_MASK
        val paintShaded = paint.scaled(0.90f, keepAlpha = true)
        val isValkyrie = spec.id == SupercarId.ASTON_MARTIN_VALKYRIE
        val isChiron = spec.id == SupercarId.BUGATTI_CHIRON_SS
        val isGtr = spec.id == SupercarId.NISSAN_GTR_NISMO
        val isPorsche = spec.id == SupercarId.PORSCHE_911_GT3_RS
        val isHuracan = spec.id == SupercarId.LAMBORGHINI_HURACAN
        val isP1 = spec.id == SupercarId.MCLAREN_P1_GTR
        val isSf90 = spec.id == SupercarId.FERRARI_SF90
        val isJesko = spec.id == SupercarId.KOENIGSEGG_JESKO

        // 1) Sculpted main fuselage lofted from nose (-Z) to tail (+Z)
        val stationCount = 24
        val rings = ArrayList<List<Vec3>>(stationCount)
        val ringColors = ArrayList<RgbaColor>(stationCount)
        val groundClearance = if (isValkyrie) 0.14f else 0.16f

        for (s in 0 until stationCount) {
            val t = s.toFloat() / (stationCount - 1).toFloat() // 0 = nose (-halfL), 1 = rear (+halfL)
            val z = -halfL + t * v.bodyLength

            // Wheel-well horizontal recess factor around front and rear axles
            val dFront = abs(z - frontAxleZ) / (wheelR * 1.18f)
            val dRear = abs(z - rearAxleZ) / (wheelR * 1.18f)
            val frontWell = if (dFront < 1f) cos(dFront * PI.toFloat() * 0.5f).pow(1.4f) else 0f
            val rearWell = if (dRear < 1f) cos(dRear * PI.toFloat() * 0.5f).pow(1.4f) else 0f
            val wellCut = max(frontWell, rearWell)

            // Longitudinal planform width tapering at nose & subtly pinched mid-waist
            val noseTaper = if (t < 0.22f) {
                val u = t / 0.22f
                0.70f + 0.30f * sin(u * PI.toFloat() * 0.5f)
            } else if (t > 0.86f) {
                val u = (t - 0.86f) / 0.14f
                1.0f - 0.08f * u * u
            } else {
                // Mid-body wasp-waist aero curve (stronger on P1, Jesko, Valkyrie)
                val waistDepth = when {
                    isValkyrie -> 0.13f
                    isP1 || isJesko -> 0.07f
                    isSf90 || isHuracan -> 0.05f
                    else -> 0.02f
                }
                1.0f - waistDepth * sin(MathUtil.clamp01((t - 0.30f) / 0.38f) * PI.toFloat())
            }

            // Fender flare over wheel arches
            val fenderFlare = 1.0f + 0.045f * wellCut
            val shoulderHalfW = halfW * noseTaper * fenderFlare

            // Lower rocker tucked inside wheel arch when wellCut > 0
            val archInnerX = max(0.32f, halfTrackX - wheelW * 0.68f)
            val lowerHalfW = MathUtil.lerp(
                shoulderHalfW * (if (isValkyrie) 0.72f else 0.94f),
                archInnerX,
                wellCut * 0.92f
            )

            // Longitudinal deck height profile using noseSlope & cabin position
            val baseDeckY = when {
                t < 0.06f -> groundClearance + 0.09f + t * 2.2f
                t < 0.32f -> {
                    val u = (t - 0.06f) / 0.26f
                    (groundClearance + 0.22f) + u * (h * 0.44f * (0.75f + v.noseSlope))
                }
                t < 0.74f -> {
                    val u = (t - 0.32f) / 0.42f
                    h * (0.64f + 0.07f * sin(u * PI.toFloat()))
                }
                else -> {
                    val u = (t - 0.74f) / 0.26f
                    h * (0.67f - 0.05f * u)
                }
            }

            // Porsche front fender pods rise slightly above hood center
            val fenderCrestBonus = if (isPorsche && t in 0.10f..0.28f) {
                0.06f * sin(((t - 0.10f) / 0.18f) * PI.toFloat())
            } else {
                0.02f * wellCut
            }

            val sillY = groundClearance + wellCut * (wheelR * 1.48f)
            val beltY = max(sillY + 0.08f, baseDeckY * 0.84f + fenderCrestBonus)
            val deckEdgeY = max(beltY + 0.04f, baseDeckY + fenderCrestBonus)
            val hoodCenterY = baseDeckY + (if (isGtr || isChiron) 0.03f else -0.02f)

            val ring = listOf(
                Vec3(0f, groundClearance, z),                           // 0: bottom center
                Vec3(lowerHalfW * 0.85f, groundClearance + 0.02f, z),   // 1: right floor edge
                Vec3(lowerHalfW, sillY, z),                             // 2: right sill / wheel arch inner
                Vec3(shoulderHalfW, beltY, z),                          // 3: right flared shoulder
                Vec3(shoulderHalfW * 0.82f, deckEdgeY, z),              // 4: right deck crest
                Vec3(shoulderHalfW * 0.35f, deckEdgeY + 0.015f, z),     // 5: right hood ridge
                Vec3(0f, hoodCenterY, z),                               // 6: center hood/deck
                Vec3(-shoulderHalfW * 0.35f, deckEdgeY + 0.015f, z),    // 7: left hood ridge
                Vec3(-shoulderHalfW * 0.82f, deckEdgeY, z),             // 8: left deck crest
                Vec3(-shoulderHalfW, beltY, z),                         // 9: left flared shoulder
                Vec3(-lowerHalfW, sillY, z),                            // 10: left sill / wheel arch inner
                Vec3(-lowerHalfW * 0.85f, groundClearance + 0.02f, z)   // 11: left floor edge
            )
            rings.add(ring)
            ringColors.add(if (t < 0.05f || t > 0.96f) paintShaded else paint)
        }

        mb.addSweptProfile(
            rings = rings,
            color = paint,
            matRoughness = 0.17f,
            emissive = 0f,
            closedAlongSweep = false,
            closedRing = true,
            capStart = true,
            capEnd = true,
            smoothNormals = true,
            ringColors = ringColors
        )

        // 2) Aerodynamic tinted-glass cockpit canopy
        val canopyStations = 11
        val canopyRings = ArrayList<List<Vec3>>(canopyStations)
        val canopyStartZ = -halfL * 0.42f + v.cabinApexOffsetZ * 0.55f
        val canopyEndZ = halfL * 0.70f + v.cabinApexOffsetZ * 0.25f
        val canopyHalfW = halfW * v.cabinWidthRatio
        val roofBaseY = h * 0.62f

        for (i in 0 until canopyStations) {
            val u = i.toFloat() / (canopyStations - 1).toFloat()
            val z = MathUtil.lerp(canopyStartZ, canopyEndZ, u)
            // Teardrop width taper toward rear engine cover
            val wFactor = sin(MathUtil.clamp01(u * 0.85f + 0.12f) * PI.toFloat()).pow(0.55f)
            val cw = max(0.24f, canopyHalfW * wFactor)
            // Peak at u ~ 0.38
            val dome = sin(MathUtil.clamp01(u).pow(0.75f) * PI.toFloat())
            val topY = MathUtil.lerp(roofBaseY, h, dome)
            val sideY = MathUtil.lerp(roofBaseY - 0.02f, h * 0.86f, dome * 0.65f)
            canopyRings.add(
                listOf(
                    Vec3(0f, roofBaseY - 0.06f, z),
                    Vec3(cw, roofBaseY - 0.04f, z),
                    Vec3(cw * 0.72f, sideY, z),
                    Vec3(0f, topY, z),
                    Vec3(-cw * 0.72f, sideY, z),
                    Vec3(-cw, roofBaseY - 0.04f, z)
                )
            )
        }
        mb.addSweptProfile(
            rings = canopyRings,
            color = RgbaColor.GLASS,
            matRoughness = 0.04f,
            emissive = 0f,
            capStart = true,
            capEnd = true,
            smoothNormals = true
        )

        // Painted roof spine / halo bar over canopy
        val roofBarZ = (canopyStartZ + canopyEndZ) * 0.44f
        mb.addBox(
            center = Vec3(0f, h - 0.02f, roofBarZ),
            size = Vec3(canopyHalfW * 0.92f, 0.055f, v.bodyLength * 0.19f),
            color = paint,
            matRoughness = 0.17f
        )

        // 3) Dark wheel-well inner tubs + glowing brake calipers
        val caliperColor = when (spec.id) {
            SupercarId.NISSAN_GTR_NISMO, SupercarId.FERRARI_SF90 -> RgbaColor(0.95f, 0.12f, 0.15f, 1f)
            SupercarId.LAMBORGHINI_HURACAN, SupercarId.PORSCHE_911_GT3_RS -> RgbaColor(1.0f, 0.68f, 0.05f, 1f)
            else -> RgbaColor(0.05f, 0.90f, 1.0f, 1f)
        }
        val axleZs = floatArrayOf(frontAxleZ, rearAxleZ)
        for (az in axleZs) {
            for (side in floatArrayOf(-1f, 1f)) {
                // Inner wheel-well backing wall strictly inboard of the tire & above ground clearance
                mb.addCylinder(
                    p0 = Vec3(side * (halfTrackX - wheelW * 0.78f), wheelR * 1.08f, az),
                    p1 = Vec3(side * (halfTrackX - wheelW * 0.56f), wheelR * 1.08f, az),
                    r0 = wheelR * 0.86f,
                    r1 = wheelR * 0.86f,
                    segments = 14,
                    color = RgbaColor.DARK_TRIM,
                    matRoughness = 0.85f,
                    cap0 = true,
                    cap1 = true
                )
                // Brake caliper tucked inside wheel well behind spoke radius
                mb.addBox(
                    center = Vec3(
                        side * (halfTrackX - wheelW * 0.12f),
                        wheelR + 0.03f,
                        az + (if (az < 0f) 0.13f else -0.13f)
                    ),
                    size = Vec3(0.09f, 0.16f, 0.12f),
                    color = caliperColor,
                    matRoughness = 0.22f,
                    emissive = 0.45f
                )
            }
        }

        // 4) Low-nose carbon front splitter + side skirts + rear diffuser strakes
        mb.addBox(
            center = Vec3(0f, groundClearance - 0.03f, -halfL + 0.18f),
            size = Vec3(v.bodyWidth * 0.96f, 0.045f, 0.44f),
            color = RgbaColor.CARBON,
            matRoughness = 0.36f
        )
        // Front splitter endplate canards
        for (side in floatArrayOf(-1f, 1f)) {
            mb.addBox(
                center = Vec3(side * halfW * 0.96f, groundClearance + 0.03f, -halfL + 0.24f),
                size = Vec3(0.04f, 0.14f, 0.34f),
                color = RgbaColor.CARBON,
                matRoughness = 0.36f
            )
            // Side aero skirt blade
            mb.addBox(
                center = Vec3(side * (halfW * 0.94f), groundClearance, 0.0f),
                size = Vec3(0.11f, 0.05f, v.wheelbase * 0.62f),
                color = RgbaColor.CARBON,
                matRoughness = 0.36f
            )
        }
        // Front intake dark grille recess
        mb.addBox(
            center = Vec3(0f, groundClearance + 0.12f, -halfL + 0.02f),
            size = Vec3(v.bodyWidth * 0.62f, 0.16f, 0.10f),
            color = RgbaColor.DARK_TRIM,
            matRoughness = 0.72f
        )

        // Rear carbon diffuser + 5 vertical aero strakes
        mb.addBox(
            center = Vec3(0f, groundClearance + 0.05f, halfL - 0.12f),
            size = Vec3(v.bodyWidth * 0.84f, 0.16f, 0.26f),
            color = RgbaColor.DARK_TRIM,
            matRoughness = 0.50f
        )
        for (f in -2..2) {
            mb.addBox(
                center = Vec3(f * (v.bodyWidth * 0.16f), groundClearance + 0.05f, halfL - 0.02f),
                size = Vec3(0.032f, 0.19f, 0.28f),
                color = RgbaColor.CARBON,
                matRoughness = 0.35f
            )
        }

        // 5) Car-specific signature sculpting details
        when {
            isChiron -> {
                // Iconic Bugatti C-line metallic sweep around doors + horseshoe grille arch
                for (side in floatArrayOf(-1f, 1f)) {
                    val cx = side * (halfW * 0.99f)
                    mb.addCylinder(
                        p0 = Vec3(cx, groundClearance + 0.16f, -0.35f),
                        p1 = Vec3(cx * 0.97f, h * 0.72f, 0.12f),
                        r0 = 0.032f, r1 = 0.032f, segments = 8,
                        color = RgbaColor.CHROME, matRoughness = 0.10f
                    )
                    mb.addCylinder(
                        p0 = Vec3(cx * 0.97f, h * 0.72f, 0.12f),
                        p1 = Vec3(cx * 0.95f, h * 0.68f, 0.86f),
                        r0 = 0.032f, r1 = 0.032f, segments = 8,
                        color = RgbaColor.CHROME, matRoughness = 0.10f
                    )
                }
                // Central dorsal spine fin
                mb.addBox(
                    center = Vec3(0f, h * 0.80f, halfL * 0.45f),
                    size = Vec3(0.05f, 0.12f, halfL * 0.55f),
                    color = RgbaColor.CARBON, matRoughness = 0.32f
                )
            }
            isValkyrie -> {
                // Deep Aston Martin Venturi sidepod air tunnels & open wheel-arch bridges
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBox(
                        center = Vec3(side * (halfW * 0.86f), h * 0.40f, 0.05f),
                        size = Vec3(0.24f, 0.22f, v.wheelbase * 0.52f),
                        color = RgbaColor.DARK_TRIM, matRoughness = 0.55f
                    )
                    // Front wheel-arch aero bridge winglet
                    mb.addBox(
                        center = Vec3(side * (halfW * 0.72f), h * 0.56f, frontAxleZ + 0.18f),
                        size = Vec3(0.42f, 0.05f, 0.34f),
                        color = paint, matRoughness = 0.17f
                    )
                }
                // Roof snorkel + shark fin
                mb.addBox(
                    center = Vec3(0f, h + 0.06f, 0.10f),
                    size = Vec3(0.22f, 0.12f, 0.45f),
                    color = RgbaColor.CARBON, matRoughness = 0.32f
                )
            }
            isP1 || isJesko -> {
                // Roof snorkel intake + sculpted door intake scoops
                mb.addBox(
                    center = Vec3(0f, h + 0.045f, v.cabinApexOffsetZ + 0.12f),
                    size = Vec3(0.26f, 0.09f, 0.46f),
                    color = RgbaColor.CARBON, matRoughness = 0.34f
                )
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBox(
                        center = Vec3(side * (halfW * 0.90f), h * 0.46f, 0.22f),
                        size = Vec3(0.14f, 0.22f, 0.78f),
                        color = RgbaColor.DARK_TRIM, matRoughness = 0.60f
                    )
                }
            }
            isSf90 || isHuracan -> {
                // Side hexagonal / twin intake scoops + louvered rear engine deck
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBox(
                        center = Vec3(side * (halfW * 0.93f), h * 0.46f, 0.30f),
                        size = Vec3(0.12f, 0.24f, 0.65f),
                        color = RgbaColor.DARK_TRIM, matRoughness = 0.58f
                    )
                }
                for (louver in 0 until 4) {
                    mb.addBox(
                        center = Vec3(0f, h * 0.66f, halfL * 0.34f + louver * 0.22f),
                        size = Vec3(v.bodyWidth * 0.48f, 0.03f, 0.10f),
                        color = RgbaColor.DARK_TRIM, matRoughness = 0.42f
                    )
                }
            }
            isGtr -> {
                // NISMO red chin accent + twin hood NACA vents
                mb.addBox(
                    center = Vec3(0f, groundClearance - 0.025f, -halfL + 0.04f),
                    size = Vec3(v.bodyWidth * 0.92f, 0.025f, 0.08f),
                    color = RgbaColor(0.95f, 0.08f, 0.14f, 1f), matRoughness = 0.25f
                )
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBox(
                        center = Vec3(side * 0.34f, h * 0.56f, -halfL * 0.46f),
                        size = Vec3(0.16f, 0.035f, 0.28f),
                        color = RgbaColor.DARK_TRIM, matRoughness = 0.55f
                    )
                }
            }
            isPorsche -> {
                // Front fender aero louvers + rear deck intakes
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBox(
                        center = Vec3(side * halfW * 0.78f, h * 0.58f, frontAxleZ),
                        size = Vec3(0.22f, 0.03f, 0.28f),
                        color = RgbaColor.DARK_TRIM, matRoughness = 0.55f
                    )
                }
            }
        }

        // 6) Signature Headlights & DRLs (-Z nose)
        val hlY = groundClearance + 0.30f
        val hlZ = -halfL + 0.22f
        val hlX = halfW * 0.68f
        for (side in floatArrayOf(-1f, 1f)) {
            val sx = side * hlX
            when {
                isHuracan || isJesko -> {
                    // Sharp swept Y / fang DRL blades
                    mb.addBox(
                        center = Vec3(sx, hlY, hlZ),
                        size = Vec3(0.32f, 0.06f, 0.18f),
                        color = RgbaColor.HEADLIGHT, matRoughness = 0.08f, emissive = 2.0f,
                        transform = Mat4.translation(sx, hlY, hlZ) *
                            Mat4.rotationY(side * -0.35f) *
                            Mat4.translation(-sx, -hlY, -hlZ)
                    )
                    mb.addBox(
                        center = Vec3(sx - side * 0.08f, hlY + 0.04f, hlZ + 0.06f),
                        size = Vec3(0.18f, 0.035f, 0.12f),
                        color = RgbaColor.HEADLIGHT, matRoughness = 0.08f, emissive = 1.9f
                    )
                }
                isP1 -> {
                    // Boomerang headlights
                    mb.addBox(
                        center = Vec3(sx, hlY, hlZ),
                        size = Vec3(0.30f, 0.05f, 0.18f),
                        color = RgbaColor.HEADLIGHT, matRoughness = 0.08f, emissive = 1.9f
                    )
                }
                isPorsche -> {
                    // Oval Porsche LED quad-dot clusters
                    mb.addSphere(
                        center = Vec3(sx, hlY + 0.05f, hlZ + 0.05f),
                        radius = 0.12f, stacks = 6, slices = 10,
                        color = RgbaColor.HEADLIGHT, matRoughness = 0.08f, emissive = 2.0f
                    )
                }
                else -> {
                    // Sleek razor LED matrix headlights
                    mb.addBox(
                        center = Vec3(sx, hlY, hlZ),
                        size = Vec3(0.34f, 0.065f, 0.16f),
                        color = RgbaColor.HEADLIGHT, matRoughness = 0.08f, emissive = 2.0f
                    )
                }
            }
        }

        // 7) Style-Specific Taillights (+Z rear fascia) - dynamically flared on brake in CAR_PBR!
        val tlY = h * 0.56f
        val tlZ = halfL - 0.02f
        when (v.taillightStyle) {
            TaillightStyle.QUAD_RINGS -> {
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addCylinder(
                        p0 = Vec3(side * halfW * 0.68f, tlY, tlZ - 0.04f),
                        p1 = Vec3(side * halfW * 0.68f, tlY, tlZ + 0.02f),
                        r0 = 0.095f, r1 = 0.095f, segments = 12,
                        color = RgbaColor.TAILLIGHT_RED, matRoughness = 0.12f, emissive = 1.1f
                    )
                    mb.addCylinder(
                        p0 = Vec3(side * halfW * 0.44f, tlY, tlZ - 0.04f),
                        p1 = Vec3(side * halfW * 0.44f, tlY, tlZ + 0.02f),
                        r0 = 0.082f, r1 = 0.082f, segments = 12,
                        color = RgbaColor.TAILLIGHT_RED, matRoughness = 0.12f, emissive = 1.1f
                    )
                }
            }
            TaillightStyle.LIGHT_BAR, TaillightStyle.FULL_BLADE -> {
                mb.addBox(
                    center = Vec3(0f, tlY, tlZ),
                    size = Vec3(v.bodyWidth * 0.84f, 0.048f, 0.06f),
                    color = RgbaColor.TAILLIGHT_RED, matRoughness = 0.10f, emissive = 1.15f
                )
            }
            TaillightStyle.Y_BLADE -> {
                for (side in floatArrayOf(-1f, 1f)) {
                    val bx = side * halfW * 0.64f
                    mb.addBox(
                        center = Vec3(bx, tlY, tlZ),
                        size = Vec3(0.30f, 0.045f, 0.06f),
                        color = RgbaColor.TAILLIGHT_RED, matRoughness = 0.10f, emissive = 1.15f
                    )
                    mb.addBox(
                        center = Vec3(bx - side * 0.12f, tlY + 0.055f, tlZ),
                        size = Vec3(0.16f, 0.038f, 0.06f),
                        color = RgbaColor.TAILLIGHT_RED, matRoughness = 0.10f, emissive = 1.15f
                    )
                }
            }
            TaillightStyle.BOOMERANG_LED -> {
                for (side in floatArrayOf(-1f, 1f)) {
                    val bx = side * halfW * 0.64f
                    mb.addBox(
                        center = Vec3(bx, tlY + 0.02f, tlZ),
                        size = Vec3(0.38f, 0.042f, 0.06f),
                        color = RgbaColor.TAILLIGHT_RED, matRoughness = 0.10f, emissive = 1.15f
                    )
                    mb.addBox(
                        center = Vec3(bx + side * 0.16f, tlY - 0.06f, tlZ),
                        size = Vec3(0.05f, 0.14f, 0.06f),
                        color = RgbaColor.TAILLIGHT_RED, matRoughness = 0.10f, emissive = 1.15f
                    )
                }
            }
            TaillightStyle.TWIN_SQUARES -> {
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBox(
                        center = Vec3(side * halfW * 0.68f, tlY, tlZ),
                        size = Vec3(0.16f, 0.085f, 0.06f),
                        color = RgbaColor.TAILLIGHT_RED, matRoughness = 0.10f, emissive = 1.15f
                    )
                    mb.addBox(
                        center = Vec3(side * halfW * 0.44f, tlY, tlZ),
                        size = Vec3(0.16f, 0.085f, 0.06f),
                        color = RgbaColor.TAILLIGHT_RED, matRoughness = 0.10f, emissive = 1.15f
                    )
                }
            }
        }

        // 8) Exhaust Pipes
        for (anchor in exhaustAnchors) {
            mb.addCylinder(
                p0 = anchor - Vec3(0f, 0f, 0.14f),
                p1 = anchor + Vec3(0f, 0f, 0.04f),
                r0 = 0.065f, r1 = 0.072f, segments = 10,
                color = RgbaColor.CHROME, matRoughness = 0.15f
            )
            mb.addCylinder(
                p0 = anchor,
                p1 = anchor + Vec3(0f, 0f, 0.042f),
                r0 = 0.048f, r1 = 0.048f, segments = 10,
                color = RgbaColor.DARK_TRIM, matRoughness = 0.70f
            )
        }

        return mb.build()
    }

    private fun buildSpoilerMesh(spec: SupercarSpec): MeshData {
        val mb = MeshBuilder(160, 320)
        val v = spec.visual
        val halfL = v.bodyLength * 0.5f
        val zDeck = halfL * 0.83f
        val yDeck = v.bodyHeight * 0.64f
        val paint = RgbaColor.PAINT_MASK
        val carbon = RgbaColor.CARBON

        when (v.spoilerStyle) {
            SpoilerStyle.LOW_GT -> {
                val wingY = yDeck + 0.15f
                mb.addBox(Vec3(-0.46f, yDeck + 0.07f, zDeck), Vec3(0.05f, 0.15f, 0.16f), carbon, 0.35f)
                mb.addBox(Vec3(0.46f, yDeck + 0.07f, zDeck), Vec3(0.05f, 0.15f, 0.16f), carbon, 0.35f)
                mb.addBox(Vec3(0f, wingY, zDeck + 0.04f), Vec3(v.bodyWidth * 0.84f, 0.045f, 0.24f), paint, 0.18f)
                for (s in floatArrayOf(-1f, 1f)) {
                    mb.addBox(Vec3(s * v.bodyWidth * 0.43f, wingY, zDeck + 0.04f), Vec3(0.03f, 0.16f, 0.30f), carbon, 0.35f)
                }
            }
            SpoilerStyle.SWAN_NECK -> {
                val wingY = yDeck + 0.32f
                for (s in floatArrayOf(-1f, 1f)) {
                    mb.addBox(Vec3(s * 0.38f, yDeck + 0.17f, zDeck - 0.04f), Vec3(0.045f, 0.34f, 0.14f), carbon, 0.34f)
                    mb.addBox(Vec3(s * 0.38f, wingY + 0.04f, zDeck + 0.05f), Vec3(0.045f, 0.06f, 0.18f), carbon, 0.34f)
                    mb.addBox(Vec3(s * v.bodyWidth * 0.48f, wingY, zDeck + 0.08f), Vec3(0.035f, 0.24f, 0.36f), carbon, 0.34f)
                }
                mb.addBox(Vec3(0f, wingY, zDeck + 0.08f), Vec3(v.bodyWidth * 0.94f, 0.05f, 0.30f), paint, 0.17f)
            }
            SpoilerStyle.FORGED_WING -> {
                val wingY = yDeck + 0.26f
                for (s in floatArrayOf(-1f, 1f)) {
                    mb.addBox(Vec3(s * 0.32f, yDeck + 0.13f, zDeck), Vec3(0.05f, 0.26f, 0.20f), carbon, 0.36f)
                    mb.addBox(Vec3(s * v.bodyWidth * 0.46f, wingY + 0.02f, zDeck + 0.04f), Vec3(0.04f, 0.20f, 0.34f), paint, 0.17f)
                }
                mb.addBox(Vec3(0f, wingY, zDeck + 0.04f), Vec3(v.bodyWidth * 0.90f, 0.048f, 0.28f), carbon, 0.34f)
            }
            SpoilerStyle.ACTIVE_PISTON -> {
                val wingY = yDeck + 0.09f
                for (s in floatArrayOf(-1f, 1f)) {
                    mb.addCylinder(
                        Vec3(s * 0.44f, yDeck - 0.06f, zDeck - 0.04f),
                        Vec3(s * 0.44f, wingY, zDeck - 0.02f),
                        0.028f, 0.028f, 8, RgbaColor.CHROME, 0.10f
                    )
                }
                mb.addBox(Vec3(0f, wingY, zDeck + 0.02f), Vec3(v.bodyWidth * 0.80f, 0.045f, 0.26f), paint, 0.17f)
            }
            SpoilerStyle.TWIN_FIN_HYPER -> {
                val wingY = yDeck + 0.36f
                for (s in floatArrayOf(-1f, 1f)) {
                    mb.addBox(Vec3(s * 0.36f, yDeck + 0.18f, zDeck - 0.06f), Vec3(0.045f, 0.38f, 0.24f), carbon, 0.33f)
                    mb.addBox(Vec3(s * v.bodyWidth * 0.49f, wingY - 0.02f, zDeck + 0.10f), Vec3(0.04f, 0.30f, 0.42f), paint, 0.17f)
                }
                mb.addBox(Vec3(0f, wingY, zDeck + 0.10f), Vec3(v.bodyWidth * 0.96f, 0.055f, 0.34f), carbon, 0.33f)
            }
            SpoilerStyle.VENTURI_BLADE -> {
                val wingY = yDeck + 0.30f
                mb.addBox(Vec3(0f, yDeck + 0.15f, zDeck - 0.10f), Vec3(0.045f, 0.32f, 0.48f), carbon, 0.32f)
                mb.addBox(Vec3(0f, wingY, zDeck + 0.08f), Vec3(v.bodyWidth * 0.96f, 0.05f, 0.32f), paint, 0.17f)
                for (s in floatArrayOf(-1f, 1f)) {
                    mb.addBox(Vec3(s * v.bodyWidth * 0.48f, wingY - 0.04f, zDeck + 0.08f), Vec3(0.035f, 0.28f, 0.38f), carbon, 0.34f)
                }
            }
        }
        return mb.build()
    }

    fun buildWheelMesh(
        spec: SupercarSpec,
        wheelStyle: WheelStyle = WheelStyle.TWIN_5_SPOKE
    ): MeshData {
        val mb = MeshBuilder(420, 840)
        val r = spec.visual.wheelRadius
        val w = spec.visual.wheelWidth
        val hw = w * 0.5f

        // 1) Profiled rubber tire ring revolved around X (+X is outward face)
        val tireProfile = listOf(
            r * 0.68f to -hw * 0.85f,
            r * 0.96f to -hw * 0.98f,
            r to -hw * 0.72f,
            r to hw * 0.72f,
            r * 0.96f to hw * 0.98f,
            r * 0.68f to hw * 0.85f
        )
        mb.addLathe(
            origin = Vec3.ZERO,
            axisDir = Vec3.RIGHT,
            profileRadiusAxial = tireProfile,
            segments = 22,
            color = RgbaColor.TIRE_RUBBER,
            matRoughness = 0.86f,
            smoothNormals = true
        )

        val barrelColor = when (wheelStyle) {
            WheelStyle.FORGED_GOLD_MESH -> RgbaColor(0.30f, 0.24f, 0.14f, 1f)
            WheelStyle.NEON_RING_CARBON -> RgbaColor(0.08f, 0.09f, 0.12f, 1f)
            else -> RgbaColor(0.22f, 0.24f, 0.28f, 1f)
        }

        // 2) Inner alloy/carbon rim barrel + cross-drilled brake rotor disc
        mb.addCylinder(
            p0 = Vec3(-hw * 0.78f, 0f, 0f),
            p1 = Vec3(hw * 0.78f, 0f, 0f),
            r0 = r * 0.69f,
            r1 = r * 0.69f,
            segments = 20,
            color = barrelColor,
            matRoughness = 0.22f,
            cap0 = true,
            cap1 = true
        )
        mb.addCylinder(
            p0 = Vec3(-hw * 0.22f, 0f, 0f),
            p1 = Vec3(hw * 0.14f, 0f, 0f),
            r0 = r * 0.54f,
            r1 = r * 0.54f,
            segments = 16,
            color = RgbaColor(0.62f, 0.65f, 0.70f, 1f),
            matRoughness = 0.26f
        )

        // 3) Style-specific alloy / carbon spokes on outward +X face
        when (wheelStyle) {
            WheelStyle.TWIN_5_SPOKE -> {
                val rimColor = RgbaColor(0.86f, 0.89f, 0.94f, 1f)
                for (i in 0 until 10) {
                    val baseAngle = (i / 2) * (2.0 * PI / 5.0) + (if (i % 2 == 0) -0.18 else 0.18)
                    val cosA = cos(baseAngle).toFloat()
                    val sinA = sin(baseAngle).toFloat()
                    mb.addCylinder(
                        p0 = Vec3(hw * 0.35f, cosA * r * 0.16f, sinA * r * 0.16f),
                        p1 = Vec3(hw * 0.76f, cosA * r * 0.66f, sinA * r * 0.66f),
                        r0 = r * 0.055f,
                        r1 = r * 0.042f,
                        segments = 6,
                        color = rimColor,
                        matRoughness = 0.16f
                    )
                }
            }

            WheelStyle.TURBINE_AERO -> {
                val aeroColor = RgbaColor(0.70f, 0.75f, 0.82f, 1f)
                for (i in 0 until 10) {
                    val aInner = i * (2.0 * PI / 10.0)
                    val aOuter = aInner + 0.36
                    mb.addCylinder(
                        p0 = Vec3(hw * 0.42f, cos(aInner).toFloat() * r * 0.18f, sin(aInner).toFloat() * r * 0.18f),
                        p1 = Vec3(hw * 0.77f, cos(aOuter).toFloat() * r * 0.67f, sin(aOuter).toFloat() * r * 0.67f),
                        r0 = r * 0.072f,
                        r1 = r * 0.050f,
                        segments = 6,
                        color = aeroColor,
                        matRoughness = 0.14f
                    )
                }
            }

            WheelStyle.FORGED_GOLD_MESH -> {
                val goldColor = RgbaColor(0.96f, 0.76f, 0.28f, 1f)
                for (i in 0 until 12) {
                    val baseAngle = (i / 2) * (2.0 * PI / 6.0) + (if (i % 2 == 0) -0.15 else 0.15)
                    val cosA = cos(baseAngle).toFloat()
                    val sinA = sin(baseAngle).toFloat()
                    mb.addCylinder(
                        p0 = Vec3(hw * 0.34f, cosA * r * 0.15f, sinA * r * 0.15f),
                        p1 = Vec3(hw * 0.76f, cosA * r * 0.66f, sinA * r * 0.66f),
                        r0 = r * 0.048f,
                        r1 = r * 0.036f,
                        segments = 6,
                        color = goldColor,
                        matRoughness = 0.12f
                    )
                }
            }

            WheelStyle.NEON_RING_CARBON -> {
                val carbonSpoke = RgbaColor(0.14f, 0.16f, 0.21f, 1f)
                for (i in 0 until 5) {
                    val ang = i * (2.0 * PI / 5.0)
                    val cosA = cos(ang).toFloat()
                    val sinA = sin(ang).toFloat()
                    mb.addCylinder(
                        p0 = Vec3(hw * 0.36f, cosA * r * 0.15f, sinA * r * 0.15f),
                        p1 = Vec3(hw * 0.78f, cosA * r * 0.66f, sinA * r * 0.66f),
                        r0 = r * 0.075f,
                        r1 = r * 0.062f,
                        segments = 6,
                        color = carbonSpoke,
                        matRoughness = 0.28f
                    )
                }
                // Illuminated outer neon rim halo strips (tinted by uUnderglowColor in CAR_PBR)
                val ringSegs = 18
                for (i in 0 until ringSegs) {
                    val a0 = i * (2.0 * PI / ringSegs)
                    val a1 = (i + 1) * (2.0 * PI / ringSegs)
                    mb.addCylinder(
                        p0 = Vec3(hw * 0.79f, cos(a0).toFloat() * r * 0.68f, sin(a0).toFloat() * r * 0.68f),
                        p1 = Vec3(hw * 0.79f, cos(a1).toFloat() * r * 0.68f, sin(a1).toFloat() * r * 0.68f),
                        r0 = r * 0.032f,
                        r1 = r * 0.032f,
                        segments = 6,
                        color = RgbaColor.NEON_ACCENT,
                        matRoughness = 0.12f,
                        emissive = 1.6f
                    )
                }
            }
        }

        // Center-lock anodized hub cap
        mb.addCylinder(
            p0 = Vec3(hw * 0.28f, 0f, 0f),
            p1 = Vec3(hw * 0.82f, 0f, 0f),
            r0 = r * 0.16f,
            r1 = r * 0.13f,
            segments = 10,
            color = if (wheelStyle == WheelStyle.FORGED_GOLD_MESH) {
                RgbaColor(0.95f, 0.72f, 0.20f, 1f)
            } else {
                RgbaColor(0.14f, 0.16f, 0.22f, 1f)
            },
            matRoughness = 0.14f
        )

        return mb.build()
    }

    fun buildDiffuserMesh(
        spec: SupercarSpec,
        diffuserStyle: DiffuserStyle = DiffuserStyle.STOCK_AERO
    ): MeshData {
        val mb = MeshBuilder(180, 360)
        val v = spec.visual
        val halfL = v.bodyLength * 0.5f
        val halfW = v.bodyWidth * 0.5f
        val clearance = if (spec.id == SupercarId.ASTON_MARTIN_VALKYRIE) 0.14f else 0.16f
        val zRear = halfL + 0.05f
        val carbon = RgbaColor.CARBON
        val paint = RgbaColor.PAINT_MASK
        val trim = RgbaColor.DARK_TRIM

        when (diffuserStyle) {
            DiffuserStyle.STOCK_AERO -> {
                mb.addBox(
                    center = Vec3(0f, clearance + 0.01f, zRear - 0.06f),
                    size = Vec3(v.bodyWidth * 0.76f, 0.036f, 0.14f),
                    color = carbon,
                    matRoughness = 0.34f
                )
            }

            DiffuserStyle.STREET_DIFFUSER -> {
                mb.addBox(
                    center = Vec3(0f, clearance + 0.01f, zRear),
                    size = Vec3(v.bodyWidth * 0.88f, 0.045f, 0.24f),
                    color = carbon,
                    matRoughness = 0.32f
                )
                for (i in -3..3) {
                    mb.addBox(
                        center = Vec3(i * (v.bodyWidth * 0.115f), clearance + 0.045f, zRear + 0.04f),
                        size = Vec3(0.034f, 0.16f, 0.30f),
                        color = trim,
                        matRoughness = 0.36f
                    )
                }
                for (s in floatArrayOf(-1f, 1f)) {
                    mb.addBox(
                        center = Vec3(s * halfW * 0.94f, clearance + 0.07f, zRear - 0.12f),
                        size = Vec3(0.06f, 0.14f, 0.34f),
                        color = paint,
                        matRoughness = 0.18f
                    )
                }
            }

            DiffuserStyle.GT3_CARBON_DIFFUSER -> {
                mb.addBox(
                    center = Vec3(0f, clearance + 0.015f, zRear + 0.04f),
                    size = Vec3(v.bodyWidth * 0.94f, 0.055f, 0.34f),
                    color = carbon,
                    matRoughness = 0.30f
                )
                for (i in -3..3) {
                    mb.addBox(
                        center = Vec3(i * (v.bodyWidth * 0.13f), clearance + 0.06f, zRear + 0.08f),
                        size = Vec3(0.042f, 0.22f, 0.38f),
                        color = carbon,
                        matRoughness = 0.32f
                    )
                }
                // F1 central rain-light braking module
                mb.addBox(
                    center = Vec3(0f, clearance + 0.10f, zRear + 0.20f),
                    size = Vec3(0.14f, 0.075f, 0.045f),
                    color = RgbaColor.TAILLIGHT_RED,
                    matRoughness = 0.10f,
                    emissive = 1.8f
                )
                for (s in floatArrayOf(-1f, 1f)) {
                    mb.addBox(
                        center = Vec3(s * halfW * 0.98f, clearance + 0.10f, zRear - 0.08f),
                        size = Vec3(0.05f, 0.20f, 0.44f),
                        color = carbon,
                        matRoughness = 0.32f
                    )
                }
            }

            DiffuserStyle.HYPER_PLASMA_DIFFUSER -> {
                mb.addBox(
                    center = Vec3(0f, clearance + 0.02f, zRear + 0.05f),
                    size = Vec3(v.bodyWidth * 0.98f, 0.06f, 0.38f),
                    color = carbon,
                    matRoughness = 0.28f
                )
                for (i in -4..4) {
                    mb.addBox(
                        center = Vec3(i * (v.bodyWidth * 0.105f), clearance + 0.07f, zRear + 0.10f),
                        size = Vec3(0.036f, 0.24f, 0.42f),
                        color = carbon,
                        matRoughness = 0.30f
                    )
                }
                // Illuminated plasma neon aero blade strip
                mb.addBox(
                    center = Vec3(0f, clearance + 0.03f, zRear + 0.25f),
                    size = Vec3(v.bodyWidth * 0.90f, 0.032f, 0.038f),
                    color = RgbaColor.NEON_ACCENT,
                    matRoughness = 0.12f,
                    emissive = 1.9f
                )
                for (s in floatArrayOf(-1f, 1f)) {
                    mb.addBox(
                        center = Vec3(s * halfW * 1.00f, clearance + 0.12f, zRear - 0.06f),
                        size = Vec3(0.055f, 0.24f, 0.48f),
                        color = paint,
                        matRoughness = 0.16f
                    )
                }
            }
        }
        return mb.build()
    }

    private fun buildNitroConeMesh(): MeshData {
        val mb = MeshBuilder(64, 128)
        // Outer translucent plasma jet pointing along +Z (matParam.x = 4.0 -> cone plasma fade)
        mb.addCone(
            baseCenter = Vec3(0f, 0f, 0f),
            tipPos = Vec3(0f, 0f, 1.0f),
            radius = 0.15f,
            segments = 12,
            color = RgbaColor(0.85f, 0.96f, 1.0f, 0.80f),
            matRoughness = 4.0f,
            emissive = 2.0f,
            capBase = false
        )
        // Inner hot core flame
        mb.addCone(
            baseCenter = Vec3(0f, 0f, 0.01f),
            tipPos = Vec3(0f, 0f, 0.70f),
            radius = 0.078f,
            segments = 10,
            color = RgbaColor(1.0f, 1.0f, 1.0f, 0.95f),
            matRoughness = 4.0f,
            emissive = 2.6f,
            capBase = false
        )
        return mb.build()
    }

    private fun buildUnderglowMesh(spec: SupercarSpec): MeshData {
        val mb = MeshBuilder(40, 60)
        val hw = spec.visual.bodyWidth * 0.72f
        val hl = spec.visual.bodyLength * 0.56f
        val y = 0.032f
        val glowCol = RgbaColor(1f, 1f, 1f, 0.85f)
        // Radial neon floor pool (mode = 0.0 in PARTICLE_ADDITIVE)
        mb.addQuad(
            p0 = Vec3(-hw, y, -hl),
            p1 = Vec3(hw, y, -hl),
            p2 = Vec3(hw, y, hl),
            p3 = Vec3(-hw, y, hl),
            color = glowCol,
            matRoughness = 0.0f,
            emissive = 1.6f,
            doubleSided = true
        )
        // Side sill neon strips (mode = 3.0 transverse falloff in PARTICLE_ADDITIVE)
        val sillLen = spec.visual.wheelbase * 0.56f
        for (s in floatArrayOf(-1f, 1f)) {
            val sx = s * spec.visual.bodyWidth * 0.45f
            mb.addQuad(
                p0 = Vec3(sx - 0.03f, 0.135f, -sillLen * 0.5f),
                p1 = Vec3(sx + 0.03f, 0.135f, -sillLen * 0.5f),
                p2 = Vec3(sx + 0.03f, 0.135f, sillLen * 0.5f),
                p3 = Vec3(sx - 0.03f, 0.135f, sillLen * 0.5f),
                color = RgbaColor(1f, 1f, 1f, 0.95f),
                matRoughness = 3.0f,
                emissive = 1.8f,
                doubleSided = true
            )
        }
        return mb.build()
    }
}
