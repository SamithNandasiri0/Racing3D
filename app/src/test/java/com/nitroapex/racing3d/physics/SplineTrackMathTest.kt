package com.nitroapex.racing3d.physics

import com.nitroapex.racing3d.core.Mat4
import com.nitroapex.racing3d.core.TrackCatalog
import com.nitroapex.racing3d.core.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SplineTrackMathTest {

    @Test
    fun allSixTracksCloseSmoothlyWithOrthonormalPositiveDeterminantFrames() {
        for (track in TrackCatalog.allTracks) {
            val spline = TrackSpline(track)
            assertTrue("${track.code} totalLength should be > 500m", spline.totalLength > 500f)

            val sStart = spline.sampleAtDistance(0f)
            val sEnd = spline.sampleAtDistance(spline.totalLength - 0.001f)

            assertTrue(
                "${track.code} loop closure position gap too large: ${sStart.position.distanceTo(sEnd.position)}",
                sStart.position.distanceTo(sEnd.position) < 0.05f
            )
            assertTrue(
                "${track.code} loop closure forward dot=${sStart.forward.dot(sEnd.forward)}",
                sStart.forward.dot(sEnd.forward) > 0.999f
            )
            assertTrue(
                "${track.code} loop closure up dot=${sStart.up.dot(sEnd.up)}",
                sStart.up.dot(sEnd.up) > 0.998f
            )
            assertTrue(
                "${track.code} loop closure right dot=${sStart.right.dot(sEnd.right)}",
                sStart.right.dot(sEnd.right) > 0.998f
            )

            // Verify frame orthonormality and det = +1 along entire track
            val steps = 120
            for (i in 0 until steps) {
                val s = (i.toFloat() / steps) * spline.totalLength
                val sample = spline.sampleAtDistance(s)

                assertFiniteVec(sample.position)
                assertFiniteVec(sample.forward)
                assertFiniteVec(sample.right)
                assertFiniteVec(sample.up)
                assertTrue(sample.curvature.isFinite())
                assertTrue(sample.halfWidth > 5f)

                assertEquals(1f, sample.forward.length(), 1e-4f)
                assertEquals(1f, sample.right.length(), 1e-4f)
                assertEquals(1f, sample.up.length(), 1e-4f)

                assertEquals(0f, sample.forward.dot(sample.right), 1e-4f)
                assertEquals(0f, sample.forward.dot(sample.up), 1e-4f)
                assertEquals(0f, sample.right.dot(sample.up), 1e-4f)

                // OpenGL basis [right, up, -forward] from Mat4.fromBasisAndTranslation must have det = +1
                val detBasis = sample.right.dot(sample.up.cross(-sample.forward))
                assertEquals(1f, detBasis, 1e-3f)

                val mat = Mat4.fromBasisAndTranslation(sample.forward, sample.up, sample.position)
                val col0 = Vec3(mat.m[0], mat.m[1], mat.m[2])
                val col1 = Vec3(mat.m[4], mat.m[5], mat.m[6])
                val col2 = Vec3(mat.m[8], mat.m[9], mat.m[10])
                assertEquals(1f, col0.dot(col1.cross(col2)), 1e-3f)
            }
        }
    }

    @Test
    fun projectionRecoversDistanceAndLateralOffsetIncludingWraparound() {
        for (track in TrackCatalog.allTracks) {
            val spline = TrackSpline(track)
            val testDistances = listOf(
                0f,
                5f,
                spline.totalLength * 0.27f,
                spline.totalLength * 0.63f,
                spline.totalLength - 4.5f
            )
            val testLaterals = listOf(-6.5f, 0f, 5.2f)

            var hint = -1
            for (s in testDistances) {
                for (lat in testLaterals) {
                    val worldPt = spline.worldPosOnTrack(s, lat, heightOffset = 0.2f)
                    val projGlobal = spline.projectToSpline(worldPt, hintIndex = -1)
                    val projHinted = spline.projectToSpline(worldPt, hintIndex = hint)
                    hint = projHinted.hintIndex

                    val sDeltaGlobal = abs(com.nitroapex.racing3d.core.MathUtil.signedSplineDelta(s, projGlobal.distanceS, spline.totalLength))
                    val sDeltaHinted = abs(com.nitroapex.racing3d.core.MathUtil.signedSplineDelta(s, projHinted.distanceS, spline.totalLength))

                    assertTrue("${track.code} global s error=$sDeltaGlobal", sDeltaGlobal < 0.35f)
                    assertTrue("${track.code} hinted s error=$sDeltaHinted", sDeltaHinted < 0.35f)
                    assertEquals(lat, projGlobal.lateralOffset, 0.25f)
                    assertEquals(lat, projHinted.lateralOffset, 0.25f)
                }
            }
        }
    }

    @Test
    fun rampSurfaceQueryMatchesRampsAndBoundaries() {
        for (track in TrackCatalog.allTracks) {
            val spline = TrackSpline(track)
            assertTrue("${track.code} should have ramps", track.ramps.isNotEmpty())

            for (ramp in track.ramps) {
                val midQuery = spline.queryRampSurface(ramp.distanceS + ramp.length * 0.5f, ramp.lateralOffset)
                assertEquals(ramp.type, midQuery.rampType)
                assertNotNull(midQuery.rampSpec)
                assertTrue(midQuery.heightOffset > 0f)
                assertTrue(midQuery.rampPitchRad > 0f)
                assertFalse(midQuery.nearRampEnd)

                val endQuery = spline.queryRampSurface(ramp.distanceS + ramp.length * 0.92f, ramp.lateralOffset)
                assertEquals(ramp.type, endQuery.rampType)
                assertTrue(endQuery.nearRampEnd)
                assertTrue(endQuery.heightOffset > midQuery.heightOffset)

                val offSideQuery = spline.queryRampSurface(
                    ramp.distanceS + ramp.length * 0.5f,
                    ramp.lateralOffset + ramp.halfWidth + 2.5f
                )
                assertNull(offSideQuery.rampType)
                assertEquals(0f, offSideQuery.heightOffset, 1e-5f)
            }
        }
    }

    @Test
    fun minimapPathAndNormalizationStayWithinUnitBounds() {
        for (track in TrackCatalog.allTracks) {
            val spline = TrackSpline(track)
            assertTrue("${track.code} minimapPath should have >= 20 points", spline.minimapPath.size >= 20)

            for ((nx, ny) in spline.minimapPath) {
                assertTrue(nx.isFinite() && ny.isFinite())
                assertTrue("${track.code} nx=$nx out of [0,1]", nx in 0f..1f)
                assertTrue("${track.code} ny=$ny out of [0,1]", ny in 0f..1f)
            }

            val startSample = spline.sampleAtDistance(0f)
            val (mx, my) = spline.normalizeToMinimap(startSample.position)
            assertTrue(mx in 0f..1f)
            assertTrue(my in 0f..1f)
        }
    }

    private fun assertFiniteVec(v: Vec3) {
        assertTrue("Non-finite Vec3: $v", v.x.isFinite() && v.y.isFinite() && v.z.isFinite())
    }
}
