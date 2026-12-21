package com.nitroapex.racing3d.engine

import com.nitroapex.racing3d.core.CameraMode
import com.nitroapex.racing3d.core.DiffuserStyle
import com.nitroapex.racing3d.core.GraphicsQuality
import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.ParticleBurstEvent
import com.nitroapex.racing3d.core.ParticleBurstType
import com.nitroapex.racing3d.core.RacePhase
import com.nitroapex.racing3d.core.RacerState
import com.nitroapex.racing3d.core.SupercarCatalog
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.TrackCatalog
import com.nitroapex.racing3d.core.TrackId
import com.nitroapex.racing3d.core.Vec3
import com.nitroapex.racing3d.core.WheelStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SupercarAndTrackMeshTest {

    @Test
    fun allEightSupercarsGenerateValidFiniteMeshesWithCorrectOrientation() {
        assertEquals(8, SupercarId.entries.size)

        for (carId in SupercarId.entries) {
            val spec = SupercarCatalog.get(carId)
            val meshSet = SupercarMeshBuilder.build(carId)

            val parts = listOf(
                "body" to meshSet.bodyMesh,
                "spoiler" to meshSet.spoilerMesh,
                "wheel" to meshSet.wheelMesh,
                "nitroCone" to meshSet.nitroConeMesh,
                "underglow" to meshSet.underglowMesh
            )

            for ((partName, mesh) in parts) {
                assertTrue("${carId.name} $partName vertexCount > 0", mesh.vertexCount > 0)
                assertTrue("${carId.name} $partName indexCount > 0", mesh.indexCount > 0)
                assertEquals("${carId.name} $partName 14-float stride", 0, mesh.vertices.size % MeshData.FLOATS_PER_VERTEX)
                assertTrue("${carId.name} $partName finite vertices", mesh.isFinite())
                assertTrue("${carId.name} $partName valid indices", mesh.hasValidIndices())
                assertAllNormalsUnit(mesh, "${carId.name} $partName")
            }

            // Verify nose at -Z, rear at +Z, roof at +Y, right/left symmetric on X
            val (minB, maxB) = meshSet.bodyMesh.computeBounds()
            assertTrue("${carId.name} nose extends into -Z", minB.z < -spec.visual.bodyLength * 0.45f)
            assertTrue("${carId.name} rear extends into +Z", maxB.z > spec.visual.bodyLength * 0.45f)
            assertTrue("${carId.name} roof at +Y", maxB.y >= spec.visual.bodyHeight * 0.94f)
            assertTrue("${carId.name} chassis above ground y=0", minB.y >= 0.05f)
            assertTrue("${carId.name} X symmetry", abs(minB.x + maxB.x) < 0.08f)

            // Spoiler sits behind car center toward +Z
            val (spMin, spMax) = meshSet.spoilerMesh.computeBounds()
            assertTrue("${carId.name} spoiler toward +Z rear", spMin.z > 0f && spMax.z > spMin.z)

            // Nitro plasma cone points along +Z from exhaust origin
            val (ncMin, ncMax) = meshSet.nitroConeMesh.computeBounds()
            assertTrue("${carId.name} nitro cone starts near 0", ncMin.z >= -0.02f)
            assertTrue("${carId.name} nitro cone extends +Z", ncMax.z > 0.6f)

            // Wheel bounds match wheelRadius
            val (wMin, wMax) = meshSet.wheelMesh.computeBounds()
            assertTrue("${carId.name} wheel height matches diameter", (wMax.y - wMin.y) > spec.visual.wheelRadius * 1.8f)
        }
    }

    @Test
    fun allSixTracksGenerateValidFiniteGeometryAndOrthonormalFrames() {
        assertEquals(6, TrackId.entries.size)

        for (trackId in TrackId.entries) {
            val spec = TrackCatalog.get(trackId)
            val build = TrackMeshBuilder.buildTrack(spec)

            val meshes = listOf(
                "track" to build.trackMesh,
                "scenery" to build.sceneryMesh,
                "bottleBlue" to build.bottleMeshBlue,
                "bottleGold" to build.bottleMeshGold,
                "countdownOrb" to build.countdownOrbMesh
            )
            for ((name, mesh) in meshes) {
                assertTrue("${trackId.name} $name vertexCount > 0", mesh.vertexCount > 0)
                assertTrue("${trackId.name} $name indexCount > 0", mesh.indexCount > 0)
                assertEquals("${trackId.name} $name stride 14", 0, mesh.vertices.size % MeshData.FLOATS_PER_VERTEX)
                assertTrue("${trackId.name} $name finite", mesh.isFinite())
                assertTrue("${trackId.name} $name valid indices", mesh.hasValidIndices())
            }

            assertEquals(spec.waypoints.size * TrackMeshBuilder.SUBDIVISIONS_PER_SEGMENT, build.splineSamples.size)
            assertEquals(spec.nitroBottles.size, build.bottlePositions.size)
            assertEquals(4, build.countdownOrbPositions.size)
            assertTrue("${trackId.name} totalLength > 800m", build.totalLength > 800f)

            // Verify every spline frame is right-handed orthonormal (det = +1)
            for ((idx, s) in build.splineSamples.withIndex()) {
                assertTrue("$trackId[$idx] forward unit", abs(s.forward.length() - 1f) < 1e-3f)
                assertTrue("$trackId[$idx] right unit", abs(s.right.length() - 1f) < 1e-3f)
                assertTrue("$trackId[$idx] up unit", abs(s.up.length() - 1f) < 1e-3f)
                assertTrue("$trackId[$idx] f.r ~ 0", abs(s.forward.dot(s.right)) < 1e-3f)
                assertTrue("$trackId[$idx] f.u ~ 0", abs(s.forward.dot(s.up)) < 1e-3f)
                assertTrue("$trackId[$idx] r.u ~ 0", abs(s.right.dot(s.up)) < 1e-3f)
                val det = s.forward.cross(s.up).dot(s.right)
                assertTrue("$trackId[$idx] right-handed det=+1", det > 0.99f)
            }
        }
    }

    @Test
    fun pureKotlinParticleSystemAndCameraControllerRunCleanlyWithoutAndroid() {
        val particles = ParticleSystem()
        val camera = CameraController()
        val player = RacerState(
            id = "p1",
            badge = "YOU",
            carId = SupercarId.KOENIGSEGG_JESKO,
            paintArgb = 0xFF00E5FF.toInt(),
            underglowArgb = 0xFF00F0FF.toInt(),
            isPlayer = true,
            position = Vec3(0f, 4f, -20f),
            velocity = Vec3(0f, 0f, -95f),
            forward = Vec3.FORWARD,
            up = Vec3.UP,
            speedKmh = 342f,
            isDrifting = true,
            driftAngleRad = 0.28f,
            nitroStage = NitroStage.SHOCKWAVE,
            nitroLevel = 0.9f
        )
        val events = listOf(
            ParticleBurstEvent(ParticleBurstType.SHOCKWAVE_BLAST, player.position, Vec3.UP, 0xFFE100FF.toInt(), 1f),
            ParticleBurstEvent(ParticleBurstType.SPARKS, player.position, Vec3.RIGHT, 0xFFFFAA00.toInt(), 1f)
        )

        var camOut = camera.updateRace(1f / 60f, player, RacePhase.RACING, 0, events, 16f / 9f)
        assertTrue(camOut.fovDeg in 58f..82f)
        assertTrue(camOut.eye.x.isFinite() && camOut.eye.y.isFinite() && camOut.eye.z.isFinite())

        for (step in 0 until 10) {
            camOut = camera.updateRace(1f / 60f, player, RacePhase.RACING, 0, emptyList(), 16f / 9f)
            particles.update(
                dt = 1f / 60f,
                racers = listOf(player),
                events = if (step == 0) events else emptyList(),
                weatherType = TrackCatalog.get(TrackId.TOKYO_NEON).biome.weather,
                cameraPos = camOut.eye,
                cameraForward = camOut.forward,
                quality = GraphicsQuality.ULTRA
            )
            particles.buildRenderGeometry(camOut.right, camOut.up)
        }

        assertTrue(particles.activeParticleCount > 0)
        assertTrue(particles.addVertexCount > 0)
        assertTrue(particles.addIndexCount > 0)

        assertEquals(CameraMode.CHASE_FAR, camera.cycleMode())
        assertEquals(CameraMode.BUMPER, camera.cycleMode())
        assertEquals(CameraMode.CHASE_CLOSE, camera.cycleMode())

        camera.onShowroomTouchDrag(120f, -25f)
        val showroomCam = camera.updateShowroom(1f / 60f, 16f / 9f, garageFocus = true)
        assertTrue(showroomCam.eye.length() > 1f)
    }

    @Test
    fun forwardWheelSpinRotatesTopOfBothLeftAndRightTiresTowardNose() {
        val spec = SupercarCatalog.get(SupercarId.FERRARI_SF90)
        val radius = spec.visual.wheelRadius
        val spinAngle = 0.25f
        val spinMat = com.nitroapex.racing3d.core.Mat4.rotationX(-spinAngle)
        val leftFlip = com.nitroapex.racing3d.core.Mat4.rotationY(kotlin.math.PI.toFloat())
        val topOfTire = Vec3(0f, radius, 0f)

        val rightTop = spinMat.transformPoint(topOfTire)
        val leftTop = (spinMat * leftFlip).transformPoint(topOfTire)

        // Car nose faces -Z; rolling forward moves the top of every wheel toward -Z
        assertTrue("Right wheel top should advance toward -Z, was ${rightTop.z}", rightTop.z < -0.05f)
        assertTrue("Left wheel top should advance toward -Z, was ${leftTop.z}", leftTop.z < -0.05f)
    }

    @Test
    fun allWheelAndDiffuserStylesGenerateValidMeshesAcrossSupercars() {
        for (carId in SupercarId.entries) {
            for (wheelStyle in WheelStyle.entries) {
                for (diffuserStyle in DiffuserStyle.entries) {
                    val meshSet = SupercarMeshBuilder.build(
                        carId = carId,
                        wheelStyle = wheelStyle,
                        diffuserStyle = diffuserStyle
                    )
                    val label = "${carId.name}/${wheelStyle.name}/${diffuserStyle.name}"
                    assertTrue("$label wheel vertexCount > 0", meshSet.wheelMesh.vertexCount > 0)
                    assertTrue("$label wheel indexCount > 0", meshSet.wheelMesh.indexCount > 0)
                    assertTrue("$label diffuser vertexCount > 0", meshSet.diffuserMesh.vertexCount > 0)
                    assertTrue("$label diffuser indexCount > 0", meshSet.diffuserMesh.indexCount > 0)
                    for (idx in meshSet.wheelMesh.indices) {
                        assertTrue("$label wheel index out of range", idx in 0 until meshSet.wheelMesh.vertexCount)
                    }
                    for (idx in meshSet.diffuserMesh.indices) {
                        assertTrue("$label diffuser index out of range", idx in 0 until meshSet.diffuserMesh.vertexCount)
                    }
                    assertAllNormalsUnit(meshSet.wheelMesh, "$label wheel")
                    assertAllNormalsUnit(meshSet.diffuserMesh, "$label diffuser")
                }
            }
        }
    }

    private fun assertAllNormalsUnit(mesh: MeshData, label: String) {
        val verts = mesh.vertices
        var i = 0
        while (i < verts.size) {
            val nx = verts[i + MeshData.OFFSET_NORMAL]
            val ny = verts[i + MeshData.OFFSET_NORMAL + 1]
            val nz = verts[i + MeshData.OFFSET_NORMAL + 2]
            val len = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz)
            assertTrue("$label normal non-zero & finite (len=$len)", len in 0.95f..1.05f)
            i += MeshData.FLOATS_PER_VERTEX
        }
    }
}
