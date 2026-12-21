package com.nitroapex.racing3d.engine

import android.opengl.GLES30
import com.nitroapex.racing3d.core.Mat4
import com.nitroapex.racing3d.core.MathUtil
import com.nitroapex.racing3d.core.Vec3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin 3D mesh representation with 14-float interleaved vertices:
 * [pos(3), normal(3), uv(2), color(4), matParam(2)]
 * where matParam.x = metallic/roughness encoding (0..1) and matParam.y = emissive intensity.
 */
class MeshData(
    val vertices: FloatArray,
    val indices: IntArray
) {
    val vertexCount: Int get() = vertices.size / FLOATS_PER_VERTEX
    val indexCount: Int get() = indices.size
    val triangleCount: Int get() = indices.size / 3

    fun isFinite(): Boolean {
        for (v in vertices) {
            if (!v.isFinite()) return false
        }
        return true
    }

    fun hasValidIndices(): Boolean {
        val vc = vertexCount
        if (vc <= 0 || indices.isEmpty() || indices.size % 3 != 0) return false
        for (idx in indices) {
            if (idx < 0 || idx >= vc) return false
        }
        return true
    }

    fun computeBounds(): Pair<Vec3, Vec3> {
        if (vertexCount == 0) return Vec3.ZERO to Vec3.ZERO
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        var i = 0
        while (i < vertices.size) {
            val x = vertices[i]
            val y = vertices[i + 1]
            val z = vertices[i + 2]
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (z < minZ) minZ = z
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
            if (z > maxZ) maxZ = z
            i += FLOATS_PER_VERTEX
        }
        return Vec3(minX, minY, minZ) to Vec3(maxX, maxY, maxZ)
    }

    companion object {
        const val FLOATS_PER_VERTEX = 14
        const val BYTES_PER_VERTEX = FLOATS_PER_VERTEX * 4

        const val OFFSET_POS = 0
        const val OFFSET_NORMAL = 3
        const val OFFSET_UV = 6
        const val OFFSET_COLOR = 8
        const val OFFSET_MAT_PARAM = 12
    }
}

/**
 * RGBA float color helper for pure-Kotlin mesh building (no android.graphics dependency).
 */
data class RgbaColor(
    val r: Float,
    val g: Float,
    val b: Float,
    val a: Float = 1f
) {
    fun scaled(factor: Float, keepAlpha: Boolean = true): RgbaColor = RgbaColor(
        r = MathUtil.clamp01(r * factor),
        g = MathUtil.clamp01(g * factor),
        b = MathUtil.clamp01(b * factor),
        a = if (keepAlpha) a else MathUtil.clamp01(a * factor)
    )

    fun lerp(other: RgbaColor, t: Float): RgbaColor {
        val u = MathUtil.clamp01(t)
        return RgbaColor(
            r + (other.r - r) * u,
            g + (other.g - g) * u,
            b + (other.b - b) * u,
            a + (other.a - a) * u
        )
    }

    companion object {
        val WHITE = RgbaColor(1f, 1f, 1f, 1f)
        val PAINT_MASK = RgbaColor(1f, 1f, 1f, 0.50f)
        val CARBON = RgbaColor(0.11f, 0.12f, 0.15f, 1f)
        val DARK_TRIM = RgbaColor(0.06f, 0.07f, 0.09f, 1f)
        val CHROME = RgbaColor(0.84f, 0.87f, 0.92f, 1f)
        val GLASS = RgbaColor(0.05f, 0.09f, 0.15f, 0.96f)
        val TIRE_RUBBER = RgbaColor(0.08f, 0.085f, 0.095f, 1f)
        val HEADLIGHT = RgbaColor(0.96f, 0.98f, 1.0f, 1f)
        val TAILLIGHT_RED = RgbaColor(1.0f, 0.08f, 0.10f, 1f)
        val NEON_ACCENT = RgbaColor(0.02f, 0.98f, 0.98f, 1f)

        fun fromArgb(argb: Int, alphaOverride: Float? = null): RgbaColor {
            val f = MathUtil.argbToRgbaFloats(argb)
            return RgbaColor(f[0], f[1], f[2], alphaOverride ?: f[3])
        }
    }
}

/**
 * Pure-Kotlin incremental mesh builder supporting boxes, extrusions, swept profiles,
 * cylinders/lathes, quads, spheres, cones, and flat/smooth normal computation.
 */
class MeshBuilder(initialVertices: Int = 256, initialIndices: Int = 512) {

    private var vData = FloatArray(max(64, initialVertices) * MeshData.FLOATS_PER_VERTEX)
    private var vCount = 0

    private var iData = IntArray(max(64, initialIndices))
    private var iCount = 0

    val currentVertexCount: Int get() = vCount
    val currentIndexCount: Int get() = iCount

    private fun ensureVertexCapacity(additional: Int) {
        val needed = (vCount + additional) * MeshData.FLOATS_PER_VERTEX
        if (needed > vData.size) {
            var newSize = vData.size * 2
            while (newSize < needed) newSize *= 2
            vData = vData.copyOf(newSize)
        }
    }

    private fun ensureIndexCapacity(additional: Int) {
        val needed = iCount + additional
        if (needed > iData.size) {
            var newSize = iData.size * 2
            while (newSize < needed) newSize *= 2
            iData = iData.copyOf(newSize)
        }
    }

    fun addVertex(
        x: Float,
        y: Float,
        z: Float,
        nx: Float,
        ny: Float,
        nz: Float,
        u: Float,
        v: Float,
        color: RgbaColor,
        matRoughness: Float,
        emissive: Float = 0f
    ): Int {
        ensureVertexCapacity(1)
        val idx = vCount
        val base = idx * MeshData.FLOATS_PER_VERTEX
        vData[base] = x
        vData[base + 1] = y
        vData[base + 2] = z
        vData[base + 3] = nx
        vData[base + 4] = ny
        vData[base + 5] = nz
        vData[base + 6] = u
        vData[base + 7] = v
        vData[base + 8] = color.r
        vData[base + 9] = color.g
        vData[base + 10] = color.b
        vData[base + 11] = color.a
        vData[base + 12] = matRoughness
        vData[base + 13] = emissive
        vCount++
        return idx
    }

    fun addVertex(
        pos: Vec3,
        normal: Vec3,
        u: Float,
        v: Float,
        color: RgbaColor,
        matRoughness: Float,
        emissive: Float = 0f
    ): Int = addVertex(
        pos.x, pos.y, pos.z,
        normal.x, normal.y, normal.z,
        u, v, color, matRoughness, emissive
    )

    fun addTriangle(i0: Int, i1: Int, i2: Int) {
        ensureIndexCapacity(3)
        iData[iCount++] = i0
        iData[iCount++] = i1
        iData[iCount++] = i2
    }

    fun addQuadIndices(i0: Int, i1: Int, i2: Int, i3: Int) {
        ensureIndexCapacity(6)
        iData[iCount++] = i0
        iData[iCount++] = i1
        iData[iCount++] = i2
        iData[iCount++] = i0
        iData[iCount++] = i2
        iData[iCount++] = i3
    }

    /**
     * Adds a single oriented quad with CCW winding (p0 -> p1 -> p2 -> p3).
     */
    fun addQuad(
        p0: Vec3,
        p1: Vec3,
        p2: Vec3,
        p3: Vec3,
        color: RgbaColor,
        matRoughness: Float,
        emissive: Float = 0f,
        u0: Float = 0f,
        v0: Float = 0f,
        u1: Float = 1f,
        v1: Float = 1f,
        doubleSided: Boolean = false
    ) {
        val n = (p1 - p0).cross(p2 - p0).normalized(Vec3.UP)
        val a = addVertex(p0, n, u0, v0, color, matRoughness, emissive)
        val b = addVertex(p1, n, u1, v0, color, matRoughness, emissive)
        val c = addVertex(p2, n, u1, v1, color, matRoughness, emissive)
        val d = addVertex(p3, n, u0, v1, color, matRoughness, emissive)
        addQuadIndices(a, b, c, d)
        if (doubleSided) {
            val nb = -n
            val a2 = addVertex(p0, nb, u0, v0, color, matRoughness, emissive)
            val b2 = addVertex(p1, nb, u1, v0, color, matRoughness, emissive)
            val c2 = addVertex(p2, nb, u1, v1, color, matRoughness, emissive)
            val d2 = addVertex(p3, nb, u0, v1, color, matRoughness, emissive)
            addQuadIndices(a2, d2, c2, b2)
        }
    }

    /**
     * Adds an axis-aligned or transformed box centered at [center] with dimensions [size].
     */
    fun addBox(
        center: Vec3,
        size: Vec3,
        color: RgbaColor,
        matRoughness: Float,
        emissive: Float = 0f,
        transform: Mat4? = null,
        uvScale: Float = 1f
    ) {
        val hx = size.x * 0.5f
        val hy = size.y * 0.5f
        val hz = size.z * 0.5f

        val corners = arrayOf(
            Vec3(-hx, -hy, hz),  // 0: front-bottom-left (+Z is rear in car, +Z face)
            Vec3(hx, -hy, hz),   // 1
            Vec3(hx, hy, hz),    // 2
            Vec3(-hx, hy, hz),   // 3
            Vec3(-hx, -hy, -hz), // 4: -Z face
            Vec3(hx, -hy, -hz),  // 5
            Vec3(hx, hy, -hz),   // 6
            Vec3(-hx, hy, -hz)   // 7
        )

        val xf = Array(8) { i ->
            val p = corners[i] + center
            transform?.transformPoint(p) ?: p
        }

        fun face(a: Int, b: Int, c: Int, d: Int, w: Float, h: Float) {
            addQuad(
                xf[a], xf[b], xf[c], xf[d],
                color, matRoughness, emissive,
                0f, 0f, w * uvScale, h * uvScale
            )
        }

        // +Z, -Z, +X, -X, +Y, -Y (all CCW outward)
        face(0, 1, 2, 3, size.x, size.y)
        face(5, 4, 7, 6, size.x, size.y)
        face(1, 5, 6, 2, size.z, size.y)
        face(4, 0, 3, 7, size.z, size.y)
        face(3, 2, 6, 7, size.x, size.z)
        face(4, 5, 1, 0, size.x, size.z)
    }

    /**
     * Extrudes a closed 2D polygon [profileXY] (CCW in XY plane) along Z from [zStart] to [zEnd].
     */
    fun addExtrudedPrismZ(
        profileXY: List<Pair<Float, Float>>,
        zStart: Float,
        zEnd: Float,
        color: RgbaColor,
        matRoughness: Float,
        emissive: Float = 0f,
        transform: Mat4? = null,
        capEnds: Boolean = true
    ) {
        if (profileXY.size < 3) return
        val zMin = min(zStart, zEnd)
        val zMax = max(zStart, zEnd)
        val n = profileXY.size

        fun xform(v: Vec3): Vec3 = transform?.transformPoint(v) ?: v

        // Side walls
        for (i in 0 until n) {
            val (x0, y0) = profileXY[i]
            val (x1, y1) = profileXY[(i + 1) % n]
            val p0 = xform(Vec3(x0, y0, zMax))
            val p1 = xform(Vec3(x1, y1, zMax))
            val p2 = xform(Vec3(x1, y1, zMin))
            val p3 = xform(Vec3(x0, y0, zMin))
            addQuad(p0, p3, p2, p1, color, matRoughness, emissive)
        }

        if (capEnds) {
            // Compute centroid for fan capping (convex or star-shaped profiles)
            var cx = 0f
            var cy = 0f
            for ((px, py) in profileXY) {
                cx += px
                cy += py
            }
            cx /= n
            cy /= n

            // +Z cap
            val nFront = transform?.transformDirection(Vec3(0f, 0f, 1f))?.normalized() ?: Vec3(0f, 0f, 1f)
            val cFront = addVertex(xform(Vec3(cx, cy, zMax)), nFront, 0.5f, 0.5f, color, matRoughness, emissive)
            val ringFront = IntArray(n) { idx ->
                val (px, py) = profileXY[idx]
                addVertex(xform(Vec3(px, py, zMax)), nFront, px, py, color, matRoughness, emissive)
            }
            for (i in 0 until n) {
                addTriangle(cFront, ringFront[i], ringFront[(i + 1) % n])
            }

            // -Z cap
            val nBack = transform?.transformDirection(Vec3(0f, 0f, -1f))?.normalized() ?: Vec3(0f, 0f, -1f)
            val cBack = addVertex(xform(Vec3(cx, cy, zMin)), nBack, 0.5f, 0.5f, color, matRoughness, emissive)
            val ringBack = IntArray(n) { idx ->
                val (px, py) = profileXY[idx]
                addVertex(xform(Vec3(px, py, zMin)), nBack, px, py, color, matRoughness, emissive)
            }
            for (i in 0 until n) {
                addTriangle(cBack, ringBack[(i + 1) % n], ringBack[i])
            }
        }
    }

    /**
     * Lofts a sequence of closed cross-section rings into a connected surface, optionally smoothing normals
     * only across the generated loft vertices.
     */
    fun addSweptProfile(
        rings: List<List<Vec3>>,
        color: RgbaColor,
        matRoughness: Float,
        emissive: Float = 0f,
        closedAlongSweep: Boolean = false,
        closedRing: Boolean = true,
        capStart: Boolean = false,
        capEnd: Boolean = false,
        smoothNormals: Boolean = true,
        ringColors: List<RgbaColor>? = null,
        vCoords: List<Float>? = null
    ) {
        if (rings.size < 2) return
        val ptsPerRing = rings[0].size
        if (ptsPerRing < 2) return

        val startVert = vCount
        val startIdx = iCount
        val ringIndices = Array(rings.size) { IntArray(ptsPerRing) }

        for (r in rings.indices) {
            val ring = rings[r]
            val c = ringColors?.getOrNull(r) ?: color
            val vCoord = vCoords?.getOrNull(r) ?: (r.toFloat() / max(1, rings.size - 1).toFloat())
            for (p in 0 until ptsPerRing) {
                val uCoord = p.toFloat() / max(1, ptsPerRing - (if (closedRing) 0 else 1)).toFloat()
                ringIndices[r][p] = addVertex(ring[p], Vec3.UP, uCoord, vCoord, c, matRoughness, emissive)
            }
        }

        val ringSteps = if (closedAlongSweep) rings.size else rings.size - 1
        val segSteps = if (closedRing) ptsPerRing else ptsPerRing - 1

        for (r in 0 until ringSteps) {
            val rNext = (r + 1) % rings.size
            for (p in 0 until segSteps) {
                val pNext = (p + 1) % ptsPerRing
                val i0 = ringIndices[r][p]
                val i1 = ringIndices[rNext][p]
                val i2 = ringIndices[rNext][pNext]
                val i3 = ringIndices[r][pNext]
                addQuadIndices(i0, i3, i2, i1)
            }
        }

        if (!closedAlongSweep && closedRing && capStart) {
            var center = Vec3.ZERO
            for (pt in rings.first()) center += pt
            center /= ptsPerRing.toFloat()
            val cIdx = addVertex(center, Vec3(0f, 0f, -1f), 0.5f, 0.5f, ringColors?.firstOrNull() ?: color, matRoughness, emissive)
            for (p in 0 until ptsPerRing) {
                val pNext = (p + 1) % ptsPerRing
                addTriangle(cIdx, ringIndices[0][pNext], ringIndices[0][p])
            }
        }

        if (!closedAlongSweep && closedRing && capEnd) {
            var center = Vec3.ZERO
            for (pt in rings.last()) center += pt
            center /= ptsPerRing.toFloat()
            val lastIdx = rings.size - 1
            val cIdx = addVertex(center, Vec3(0f, 0f, 1f), 0.5f, 0.5f, ringColors?.lastOrNull() ?: color, matRoughness, emissive)
            for (p in 0 until ptsPerRing) {
                val pNext = (p + 1) % ptsPerRing
                addTriangle(cIdx, ringIndices[lastIdx][p], ringIndices[lastIdx][pNext])
            }
        }

        if (smoothNormals) {
            computeSmoothNormals(startVert, vCount, startIdx, iCount)
        } else {
            computeFlatNormalsForRange(startVert, vCount, startIdx, iCount)
        }
    }

    /**
     * Adds a cylinder/frustum between [p0] and [p1] with radii [r0] and [r1].
     */
    fun addCylinder(
        p0: Vec3,
        p1: Vec3,
        r0: Float,
        r1: Float,
        segments: Int,
        color: RgbaColor,
        matRoughness: Float,
        emissive: Float = 0f,
        cap0: Boolean = true,
        cap1: Boolean = true
    ) {
        val axis = p1 - p0
        val len = axis.length()
        if (len < 1e-5f || segments < 3) return
        val dir = axis / len
        val ref = if (kotlin.math.abs(dir.y) < 0.9f) Vec3.UP else Vec3.RIGHT
        val uAxis = dir.cross(ref).normalized()
        val vAxis = dir.cross(uAxis).normalized()

        val startVert = vCount
        val startIdx = iCount

        val ring0 = IntArray(segments)
        val ring1 = IntArray(segments)
        val step = (2.0 * PI / segments).toFloat()
        for (i in 0 until segments) {
            val a = i * step
            val ca = cos(a)
            val sa = sin(a)
            val radial = uAxis * ca + vAxis * sa
            val u = i.toFloat() / segments.toFloat()
            ring0[i] = addVertex(p0 + radial * r0, radial, u, 0f, color, matRoughness, emissive)
            ring1[i] = addVertex(p1 + radial * r1, radial, u, 1f, color, matRoughness, emissive)
        }

        for (i in 0 until segments) {
            val next = (i + 1) % segments
            addQuadIndices(ring0[i], ring0[next], ring1[next], ring1[i])
        }

        if (cap0 && r0 > 1e-5f) {
            val n0 = -dir
            val c0 = addVertex(p0, n0, 0.5f, 0.5f, color, matRoughness, emissive)
            val capRing = IntArray(segments) { i ->
                val a = i * step
                val radial = uAxis * cos(a) + vAxis * sin(a)
                addVertex(p0 + radial * r0, n0, 0.5f + 0.5f * cos(a), 0.5f + 0.5f * sin(a), color, matRoughness, emissive)
            }
            for (i in 0 until segments) {
                addTriangle(c0, capRing[(i + 1) % segments], capRing[i])
            }
        }

        if (cap1 && r1 > 1e-5f) {
            val n1 = dir
            val c1 = addVertex(p1, n1, 0.5f, 0.5f, color, matRoughness, emissive)
            val capRing = IntArray(segments) { i ->
                val a = i * step
                val radial = uAxis * cos(a) + vAxis * sin(a)
                addVertex(p1 + radial * r1, n1, 0.5f + 0.5f * cos(a), 0.5f + 0.5f * sin(a), color, matRoughness, emissive)
            }
            for (i in 0 until segments) {
                addTriangle(c1, capRing[i], capRing[(i + 1) % segments])
            }
        }

        // Only recompute smooth normals on side vertices if frustum is tapered
        if (kotlin.math.abs(r0 - r1) > 1e-4f) {
            computeSmoothNormals(startVert, startVert + segments * 2, startIdx, startIdx + segments * 6)
        }
    }

    /**
     * Revolves a 2D lathe profile (list of (radius, axialOffset)) around [axisDir] starting at [origin].
     */
    fun addLathe(
        origin: Vec3,
        axisDir: Vec3,
        profileRadiusAxial: List<Pair<Float, Float>>,
        segments: Int,
        color: RgbaColor,
        matRoughness: Float,
        emissive: Float = 0f,
        smoothNormals: Boolean = true
    ) {
        if (profileRadiusAxial.size < 2 || segments < 3) return
        val dir = axisDir.normalized(Vec3.RIGHT)
        val ref = if (kotlin.math.abs(dir.y) < 0.9f) Vec3.UP else Vec3.FORWARD
        val uAxis = dir.cross(ref).normalized()
        val vAxis = dir.cross(uAxis).normalized()

        val startVert = vCount
        val startIdx = iCount
        val ringCount = profileRadiusAxial.size
        val grid = Array(ringCount) { IntArray(segments) }
        val step = (2.0 * PI / segments).toFloat()

        for (r in 0 until ringCount) {
            val (radius, axial) = profileRadiusAxial[r]
            val v = r.toFloat() / (ringCount - 1).toFloat()
            val center = origin + dir * axial
            for (s in 0 until segments) {
                val a = s * step
                val radial = uAxis * cos(a) + vAxis * sin(a)
                val pos = center + radial * radius
                val u = s.toFloat() / segments.toFloat()
                grid[r][s] = addVertex(pos, radial, u, v, color, matRoughness, emissive)
            }
        }

        for (r in 0 until ringCount - 1) {
            for (s in 0 until segments) {
                val sNext = (s + 1) % segments
                addQuadIndices(grid[r][s], grid[r][sNext], grid[r + 1][sNext], grid[r + 1][s])
            }
        }

        if (smoothNormals) {
            computeSmoothNormals(startVert, vCount, startIdx, iCount)
        }
    }

    fun addCone(
        baseCenter: Vec3,
        tipPos: Vec3,
        radius: Float,
        segments: Int,
        color: RgbaColor,
        matRoughness: Float,
        emissive: Float = 0f,
        capBase: Boolean = true
    ) {
        addCylinder(
            p0 = baseCenter,
            p1 = tipPos,
            r0 = radius,
            r1 = 0.0005f,
            segments = segments,
            color = color,
            matRoughness = matRoughness,
            emissive = emissive,
            cap0 = capBase,
            cap1 = false
        )
    }

    fun addSphere(
        center: Vec3,
        radius: Float,
        stacks: Int,
        slices: Int,
        color: RgbaColor,
        matRoughness: Float,
        emissive: Float = 0f
    ) {
        if (stacks < 2 || slices < 3) return
        val grid = Array(stacks + 1) { IntArray(slices + 1) }
        for (st in 0..stacks) {
            val phi = (PI * st / stacks).toFloat()
            val sinPhi = sin(phi)
            val cosPhi = cos(phi)
            val v = st.toFloat() / stacks.toFloat()
            for (sl in 0..slices) {
                val theta = (2.0 * PI * sl / slices).toFloat()
                val nx = sinPhi * cos(theta)
                val ny = cosPhi
                val nz = sinPhi * sin(theta)
                val u = sl.toFloat() / slices.toFloat()
                grid[st][sl] = addVertex(
                    center.x + radius * nx,
                    center.y + radius * ny,
                    center.z + radius * nz,
                    nx, ny, nz,
                    u, v,
                    color, matRoughness, emissive
                )
            }
        }
        for (st in 0 until stacks) {
            for (sl in 0 until slices) {
                val i0 = grid[st][sl]
                val i1 = grid[st + 1][sl]
                val i2 = grid[st + 1][sl + 1]
                val i3 = grid[st][sl + 1]
                if (st != 0) {
                    addTriangle(i0, i3, i1)
                }
                if (st != stacks - 1) {
                    addTriangle(i1, i3, i2)
                }
            }
        }
    }

    fun computeSmoothNormals(
        startVertex: Int = 0,
        endVertex: Int = vCount,
        startIndex: Int = 0,
        endIndex: Int = iCount
    ) {
        for (v in startVertex until endVertex) {
            val base = v * MeshData.FLOATS_PER_VERTEX
            vData[base + 3] = 0f
            vData[base + 4] = 0f
            vData[base + 5] = 0f
        }

        var idx = startIndex
        while (idx + 2 < endIndex) {
            val i0 = iData[idx]
            val i1 = iData[idx + 1]
            val i2 = iData[idx + 2]
            idx += 3

            val b0 = i0 * MeshData.FLOATS_PER_VERTEX
            val b1 = i1 * MeshData.FLOATS_PER_VERTEX
            val b2 = i2 * MeshData.FLOATS_PER_VERTEX

            val e1x = vData[b1] - vData[b0]
            val e1y = vData[b1 + 1] - vData[b0 + 1]
            val e1z = vData[b1 + 2] - vData[b0 + 2]

            val e2x = vData[b2] - vData[b0]
            val e2y = vData[b2 + 1] - vData[b0 + 1]
            val e2z = vData[b2 + 2] - vData[b0 + 2]

            val nx = e1y * e2z - e1z * e2y
            val ny = e1z * e2x - e1x * e2z
            val nz = e1x * e2y - e1y * e2x

            if (i0 in startVertex until endVertex) {
                vData[b0 + 3] += nx
                vData[b0 + 4] += ny
                vData[b0 + 5] += nz
            }
            if (i1 in startVertex until endVertex) {
                vData[b1 + 3] += nx
                vData[b1 + 4] += ny
                vData[b1 + 5] += nz
            }
            if (i2 in startVertex until endVertex) {
                vData[b2 + 3] += nx
                vData[b2 + 4] += ny
                vData[b2 + 5] += nz
            }
        }

        for (v in startVertex until endVertex) {
            val base = v * MeshData.FLOATS_PER_VERTEX
            val nx = vData[base + 3]
            val ny = vData[base + 4]
            val nz = vData[base + 5]
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-6f) {
                vData[base + 3] = nx / len
                vData[base + 4] = ny / len
                vData[base + 5] = nz / len
            } else {
                vData[base + 3] = 0f
                vData[base + 4] = 1f
                vData[base + 5] = 0f
            }
        }
    }

    private fun computeFlatNormalsForRange(
        startVertex: Int,
        endVertex: Int,
        startIndex: Int,
        endIndex: Int
    ) {
        computeSmoothNormals(startVertex, endVertex, startIndex, endIndex)
    }

    fun build(): MeshData = MeshData(
        vertices = vData.copyOf(vCount * MeshData.FLOATS_PER_VERTEX),
        indices = iData.copyOf(iCount)
    )
}

/**
 * OpenGL ES 3.0 VAO + VBO + EBO wrapper. GLES30 calls live strictly inside upload/draw/release
 * so MeshData and MeshBuilder remain 100% pure-Kotlin for JVM tests.
 */
class GlMesh(private val meshData: MeshData) {
    private var vaoId = 0
    private var vboId = 0
    private var eboId = 0
    private var uploaded = false

    val indexCount: Int get() = meshData.indexCount

    fun upload() {
        if (uploaded || meshData.indexCount == 0 || meshData.vertexCount == 0) return

        val vaos = IntArray(1)
        val bufs = IntArray(2)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(2, bufs, 0)
        vaoId = vaos[0]
        vboId = bufs[0]
        eboId = bufs[1]

        val vBuf: FloatBuffer = ByteBuffer
            .allocateDirect(meshData.vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(meshData.vertices)
        vBuf.position(0)

        val iBuf: IntBuffer = ByteBuffer
            .allocateDirect(meshData.indices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asIntBuffer()
            .put(meshData.indices)
        iBuf.position(0)

        GLES30.glBindVertexArray(vaoId)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            meshData.vertices.size * 4,
            vBuf,
            GLES30.GL_STATIC_DRAW
        )

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, eboId)
        GLES30.glBufferData(
            GLES30.GL_ELEMENT_ARRAY_BUFFER,
            meshData.indices.size * 4,
            iBuf,
            GLES30.GL_STATIC_DRAW
        )

        val stride = MeshData.BYTES_PER_VERTEX
        // 0: pos(3)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, MeshData.OFFSET_POS * 4)
        // 1: normal(3)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, MeshData.OFFSET_NORMAL * 4)
        // 2: uv(2)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, MeshData.OFFSET_UV * 4)
        // 3: color(4)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, stride, MeshData.OFFSET_COLOR * 4)
        // 4: matParam(2)
        GLES30.glEnableVertexAttribArray(4)
        GLES30.glVertexAttribPointer(4, 2, GLES30.GL_FLOAT, false, stride, MeshData.OFFSET_MAT_PARAM * 4)

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        uploaded = true
    }

    fun draw(mode: Int = GLES30.GL_TRIANGLES) {
        if (!uploaded) upload()
        if (!uploaded || indexCount == 0) return
        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawElements(mode, indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        if (!uploaded) return
        val vaos = intArrayOf(vaoId)
        val bufs = intArrayOf(vboId, eboId)
        GLES30.glDeleteVertexArrays(1, vaos, 0)
        GLES30.glDeleteBuffers(2, bufs, 0)
        vaoId = 0
        vboId = 0
        eboId = 0
        uploaded = false
    }
}

/**
 * Dynamic GPU mesh buffer for zero-GC per-frame particle & ribbon updates.
 */
class DynamicGlMesh(
    private val maxVertices: Int,
    private val maxIndices: Int
) {
    private var vaoId = 0
    private var vboId = 0
    private var eboId = 0
    private var initialized = false

    private val vByteBuffer: ByteBuffer = ByteBuffer
        .allocateDirect(maxVertices * MeshData.BYTES_PER_VERTEX)
        .order(ByteOrder.nativeOrder())
    private val vFloatBuffer: FloatBuffer = vByteBuffer.asFloatBuffer()

    private val iByteBuffer: ByteBuffer = ByteBuffer
        .allocateDirect(maxIndices * 4)
        .order(ByteOrder.nativeOrder())
    private val iIntBuffer: IntBuffer = iByteBuffer.asIntBuffer()

    fun initGl() {
        if (initialized) return
        val vaos = IntArray(1)
        val bufs = IntArray(2)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(2, bufs, 0)
        vaoId = vaos[0]
        vboId = bufs[0]
        eboId = bufs[1]

        GLES30.glBindVertexArray(vaoId)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            maxVertices * MeshData.BYTES_PER_VERTEX,
            null,
            GLES30.GL_DYNAMIC_DRAW
        )

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, eboId)
        GLES30.glBufferData(
            GLES30.GL_ELEMENT_ARRAY_BUFFER,
            maxIndices * 4,
            null,
            GLES30.GL_DYNAMIC_DRAW
        )

        val stride = MeshData.BYTES_PER_VERTEX
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, MeshData.OFFSET_POS * 4)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, MeshData.OFFSET_NORMAL * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, MeshData.OFFSET_UV * 4)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, stride, MeshData.OFFSET_COLOR * 4)
        GLES30.glEnableVertexAttribArray(4)
        GLES30.glVertexAttribPointer(4, 2, GLES30.GL_FLOAT, false, stride, MeshData.OFFSET_MAT_PARAM * 4)

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        initialized = true
    }

    fun updateAndDraw(vertices: FloatArray, vertexCount: Int, indices: IntArray, indexCount: Int) {
        if (vertexCount <= 0 || indexCount <= 0) return
        if (!initialized) initGl()

        val clampedVerts = min(vertexCount, maxVertices)
        val clampedIdx = min(indexCount, maxIndices)
        val floatCount = clampedVerts * MeshData.FLOATS_PER_VERTEX

        vFloatBuffer.clear()
        vFloatBuffer.put(vertices, 0, floatCount)
        vFloatBuffer.flip()

        iIntBuffer.clear()
        iIntBuffer.put(indices, 0, clampedIdx)
        iIntBuffer.flip()

        GLES30.glBindVertexArray(vaoId)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, floatCount * 4, vFloatBuffer)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, eboId)
        GLES30.glBufferSubData(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0, clampedIdx * 4, iIntBuffer)

        GLES30.glDrawElements(GLES30.GL_TRIANGLES, clampedIdx, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        if (!initialized) return
        val vaos = intArrayOf(vaoId)
        val bufs = intArrayOf(vboId, eboId)
        GLES30.glDeleteVertexArrays(1, vaos, 0)
        GLES30.glDeleteBuffers(2, bufs, 0)
        vaoId = 0
        vboId = 0
        eboId = 0
        initialized = false
    }
}
