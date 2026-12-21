package com.nitroapex.racing3d.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Immutable-style 3D vector value type for physics, splines, and OpenGL math.
 */
data class Vec3(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f
) {
    operator fun plus(o: Vec3): Vec3 = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3): Vec3 = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float): Vec3 = Vec3(x * s, y * s, z * s)
    operator fun div(s: Float): Vec3 = Vec3(x / s, y / s, z / s)
    operator fun unaryMinus(): Vec3 = Vec3(-x, -y, -z)

    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z

    fun cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x
    )

    fun lengthSq(): Float = x * x + y * y + z * z

    fun length(): Float = sqrt(lengthSq())

    fun normalized(fallback: Vec3 = FORWARD): Vec3 {
        val len = length()
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else fallback
    }

    fun lerp(target: Vec3, t: Float): Vec3 {
        val u = MathUtil.clamp01(t)
        return Vec3(
            x + (target.x - x) * u,
            y + (target.y - y) * u,
            z + (target.z - z) * u
        )
    }

    fun distanceTo(o: Vec3): Float = (this - o).length()

    fun distanceSqTo(o: Vec3): Float = (this - o).lengthSq()

    fun horizontalLength(): Float = sqrt(x * x + z * z)

    fun withY(newY: Float): Vec3 = Vec3(x, newY, z)

    companion object {
        val ZERO = Vec3(0f, 0f, 0f)
        val UP = Vec3(0f, 1f, 0f)
        val RIGHT = Vec3(1f, 0f, 0f)
        val FORWARD = Vec3(0f, 0f, -1f)
    }
}

/**
 * Column-major 4x4 matrix compatible with OpenGL ES 3.0 uniforms.
 * Coordinate convention:
 * - Right-handed OpenGL (+Y up).
 * - Local vehicle mesh has nose at -Z, rear at +Z, roof at +Y, right at +X.
 */
class Mat4(val m: FloatArray = FloatArray(16)) {

    operator fun times(o: Mat4): Mat4 {
        val out = FloatArray(16)
        val a = m
        val b = o.m
        for (col in 0 until 4) {
            val b0 = b[col * 4 + 0]
            val b1 = b[col * 4 + 1]
            val b2 = b[col * 4 + 2]
            val b3 = b[col * 4 + 3]
            out[col * 4 + 0] = a[0] * b0 + a[4] * b1 + a[8] * b2 + a[12] * b3
            out[col * 4 + 1] = a[1] * b0 + a[5] * b1 + a[9] * b2 + a[13] * b3
            out[col * 4 + 2] = a[2] * b0 + a[6] * b1 + a[10] * b2 + a[14] * b3
            out[col * 4 + 3] = a[3] * b0 + a[7] * b1 + a[11] * b2 + a[15] * b3
        }
        return Mat4(out)
    }

    fun transformPoint(v: Vec3): Vec3 = Vec3(
        m[0] * v.x + m[4] * v.y + m[8] * v.z + m[12],
        m[1] * v.x + m[5] * v.y + m[9] * v.z + m[13],
        m[2] * v.x + m[6] * v.y + m[10] * v.z + m[14]
    )

    fun transformDirection(v: Vec3): Vec3 = Vec3(
        m[0] * v.x + m[4] * v.y + m[8] * v.z,
        m[1] * v.x + m[5] * v.y + m[9] * v.z,
        m[2] * v.x + m[6] * v.y + m[10] * v.z
    )

    fun copyInto(dest: FloatArray, offset: Int = 0) {
        System.arraycopy(m, 0, dest, offset, 16)
    }

    companion object {
        fun identity(): Mat4 = Mat4(
            floatArrayOf(
                1f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f,
                0f, 0f, 1f, 0f,
                0f, 0f, 0f, 1f
            )
        )

        fun translation(x: Float, y: Float, z: Float): Mat4 = Mat4(
            floatArrayOf(
                1f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f,
                0f, 0f, 1f, 0f,
                x, y, z, 1f
            )
        )

        fun translation(v: Vec3): Mat4 = translation(v.x, v.y, v.z)

        fun scale(sx: Float, sy: Float, sz: Float): Mat4 = Mat4(
            floatArrayOf(
                sx, 0f, 0f, 0f,
                0f, sy, 0f, 0f,
                0f, 0f, sz, 0f,
                0f, 0f, 0f, 1f
            )
        )

        fun rotationX(rad: Float): Mat4 {
            val c = cos(rad)
            val s = sin(rad)
            return Mat4(
                floatArrayOf(
                    1f, 0f, 0f, 0f,
                    0f, c, s, 0f,
                    0f, -s, c, 0f,
                    0f, 0f, 0f, 1f
                )
            )
        }

        fun rotationY(rad: Float): Mat4 {
            val c = cos(rad)
            val s = sin(rad)
            return Mat4(
                floatArrayOf(
                    c, 0f, -s, 0f,
                    0f, 1f, 0f, 0f,
                    s, 0f, c, 0f,
                    0f, 0f, 0f, 1f
                )
            )
        }

        fun rotationZ(rad: Float): Mat4 {
            val c = cos(rad)
            val s = sin(rad)
            return Mat4(
                floatArrayOf(
                    c, s, 0f, 0f,
                    -s, c, 0f, 0f,
                    0f, 0f, 1f, 0f,
                    0f, 0f, 0f, 1f
                )
            )
        }

        /**
         * Builds an orthonormal right-handed model matrix (det = +1) where local -Z points along [forward],
         * local +Y points along [up], and local +X points along right = forward x up.
         */
        fun fromBasisAndTranslation(
            forward: Vec3,
            up: Vec3,
            position: Vec3
        ): Mat4 {
            val fwd = forward.normalized(Vec3.FORWARD)
            var right = fwd.cross(up.normalized(Vec3.UP))
            if (right.lengthSq() < 1e-6f) {
                right = fwd.cross(Vec3.RIGHT)
            }
            right = right.normalized(Vec3.RIGHT)
            val orthoUp = right.cross(fwd).normalized(Vec3.UP)
            val back = -fwd
            return Mat4(
                floatArrayOf(
                    right.x, right.y, right.z, 0f,
                    orthoUp.x, orthoUp.y, orthoUp.z, 0f,
                    back.x, back.y, back.z, 0f,
                    position.x, position.y, position.z, 1f
                )
            )
        }

        fun perspective(fovDeg: Float, aspect: Float, near: Float, far: Float): Mat4 {
            val safeAspect = max(0.1f, aspect)
            val f = 1f / tan((fovDeg * Math.PI / 360.0).toFloat())
            val nf = 1f / (near - far)
            return Mat4(
                floatArrayOf(
                    f / safeAspect, 0f, 0f, 0f,
                    0f, f, 0f, 0f,
                    0f, 0f, (far + near) * nf, -1f,
                    0f, 0f, 2f * far * near * nf, 0f
                )
            )
        }

        fun lookAt(eye: Vec3, target: Vec3, worldUp: Vec3 = Vec3.UP): Mat4 {
            val fwd = (target - eye).normalized(Vec3.FORWARD)
            var right = fwd.cross(worldUp.normalized(Vec3.UP))
            if (right.lengthSq() < 1e-6f) {
                right = fwd.cross(Vec3.RIGHT)
            }
            right = right.normalized(Vec3.RIGHT)
            val up = right.cross(fwd).normalized(Vec3.UP)
            return Mat4(
                floatArrayOf(
                    right.x, up.x, -fwd.x, 0f,
                    right.y, up.y, -fwd.y, 0f,
                    right.z, up.z, -fwd.z, 0f,
                    -right.dot(eye), -up.dot(eye), fwd.dot(eye), 1f
                )
            )
        }
    }
}

object MathUtil {
    const val PI_F = 3.1415927f
    const val TWO_PI_F = 6.2831855f

    fun clamp(value: Float, minVal: Float, maxVal: Float): Float =
        max(minVal, min(maxVal, value))

    fun clamp01(value: Float): Float = clamp(value, 0f, 1f)

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * clamp01(t)

    fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        if (abs(edge1 - edge0) < 1e-6f) return 0f
        val t = clamp01((x - edge0) / (edge1 - edge0))
        return t * t * (3f - 2f * t)
    }

    fun moveTowards(current: Float, target: Float, maxDelta: Float): Float {
        val diff = target - current
        return if (abs(diff) <= maxDelta) target else current + if (diff > 0f) maxDelta else -maxDelta
    }

    fun normalizeAngleRad(rad: Float): Float {
        var a = rad % TWO_PI_F
        if (a > PI_F) a -= TWO_PI_F
        if (a < -PI_F) a += TWO_PI_F
        return a
    }

    fun lerpAngleRad(a: Float, b: Float, t: Float): Float {
        val diff = normalizeAngleRad(b - a)
        return a + diff * clamp01(t)
    }

    fun wrapDistance(d: Float, totalLength: Float): Float {
        if (totalLength <= 0f) return 0f
        var r = d % totalLength
        if (r < 0f) r += totalLength
        return r
    }

    fun signedSplineDelta(fromS: Float, toS: Float, totalLength: Float): Float {
        if (totalLength <= 0f) return 0f
        var diff = (toS - fromS) % totalLength
        if (diff > totalLength * 0.5f) diff -= totalLength
        if (diff < -totalLength * 0.5f) diff += totalLength
        return diff
    }

    fun catmullRom(p0: Vec3, p1: Vec3, p2: Vec3, p3: Vec3, t: Float): Vec3 {
        val t2 = t * t
        val t3 = t2 * t
        val x = 0.5f * (
            (2f * p1.x) +
                (-p0.x + p2.x) * t +
                (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * t2 +
                (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * t3
            )
        val y = 0.5f * (
            (2f * p1.y) +
                (-p0.y + p2.y) * t +
                (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t2 +
                (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t3
            )
        val z = 0.5f * (
            (2f * p1.z) +
                (-p0.z + p2.z) * t +
                (2f * p0.z - 5f * p1.z + 4f * p2.z - p3.z) * t2 +
                (-p0.z + 3f * p1.z - 3f * p2.z + p3.z) * t3
            )
        return Vec3(x, y, z)
    }

    fun argbToRgbaFloats(argb: Int): FloatArray {
        val a = ((argb ushr 24) and 0xFF) / 255f
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return floatArrayOf(r, g, b, a)
    }
}
