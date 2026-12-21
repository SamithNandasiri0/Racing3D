package com.nitroapex.racing3d.data

import com.nitroapex.racing3d.core.CarCustomization
import com.nitroapex.racing3d.core.CarUpgradeState
import com.nitroapex.racing3d.core.ConnectionMode
import com.nitroapex.racing3d.core.ControlMode
import com.nitroapex.racing3d.core.GhostFrame
import com.nitroapex.racing3d.core.GraphicsQuality
import com.nitroapex.racing3d.core.PlayerProfile
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.SupercarCatalog
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.TrackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileRepositoryTest {

    @Test
    fun defaultProfile_hasExpectedStarterValues() {
        val profile = ProfileRepository.defaultProfile(playerId = "test-player-001")

        assertEquals("test-player-001", profile.playerId)
        assertEquals("APEX", profile.badge)
        assertEquals(60_000, profile.credits)
        assertEquals(SupercarCatalog.starterUnlocked, profile.unlockedCars)
        assertEquals("http://10.0.2.2:8080", profile.serverUrl)
        assertEquals(SupercarCatalog.allCars.size, profile.upgrades.size)
        assertEquals(SupercarCatalog.allCars.size, profile.customizations.size)
        assertEquals(profile, profileFromJson(profileToJson(profile)))
    }

    @Test
    fun profileRoundTrip_preservesAllFields() {
        val original = PlayerProfile(
            playerId = "apex-9f31-42c0",
            badge = "NITRO",
            credits = 148_500,
            selectedCarId = SupercarId.KOENIGSEGG_JESKO,
            selectedTrackId = TrackId.ICELAND_VOLCANO,
            selectedRaceMode = RaceMode.ELIMINATION,
            unlockedCars = setOf(
                SupercarId.NISSAN_GTR_NISMO,
                SupercarId.PORSCHE_911_GT3_RS,
                SupercarId.LAMBORGHINI_HURACAN,
                SupercarId.FERRARI_SF90,
                SupercarId.KOENIGSEGG_JESKO
            ),
            upgrades = mapOf(
                SupercarId.NISSAN_GTR_NISMO to CarUpgradeState(3, 2, 4, 1),
                SupercarId.KOENIGSEGG_JESKO to CarUpgradeState(5, 5, 4, 5)
            ),
            customizations = mapOf(
                SupercarId.NISSAN_GTR_NISMO to CarCustomization(
                    paintArgb = 0xFFFF1E42.toInt(),
                    underglowArgb = 0xFF00F0FF.toInt()
                ),
                SupercarId.KOENIGSEGG_JESKO to CarCustomization(
                    paintArgb = 0xFFE100FF.toInt(),
                    underglowArgb = 0xFF00FF87.toInt()
                )
            ),
            bestTimesMs = mapOf(
                TrackId.TOKYO_NEON to 82_451L,
                TrackId.ICELAND_VOLCANO to 94_120L,
                TrackId.MONACO_HARBOR to 118_005L
            ),
            trackStars = mapOf(
                TrackId.TOKYO_NEON to 3,
                TrackId.ICELAND_VOLCANO to 2,
                TrackId.MONACO_HARBOR to 3
            ),
            controlMode = ControlMode.TILT_GYRO,
            autoAccel = false,
            tiltSensitivity = 1.45f,
            soundEnabled = false,
            graphicsQuality = GraphicsQuality.ULTRA,
            connectionMode = ConnectionMode.ONLINE,
            serverUrl = "http://192.168.1.42:8080"
        )

        val json = profileToJson(original)
        val restoredTopLevel = profileFromJson(json)
        val restoredCompanion = ProfileRepository.profileFromJson(ProfileRepository.profileToJson(original))

        assertEquals(original, restoredTopLevel)
        assertEquals(original, restoredCompanion)
    }

    @Test
    fun profileRoundTrip_preservesEmptyCollections() {
        val sparse = PlayerProfile(
            playerId = "sparse-id",
            badge = "SOLO",
            credits = 0,
            selectedCarId = SupercarId.ASTON_MARTIN_VALKYRIE,
            selectedTrackId = TrackId.ALPINE_SUMMIT,
            selectedRaceMode = RaceMode.TIME_ATTACK,
            unlockedCars = emptySet(),
            upgrades = emptyMap(),
            customizations = emptyMap(),
            bestTimesMs = emptyMap(),
            trackStars = emptyMap(),
            controlMode = ControlMode.STEERING_WHEEL,
            autoAccel = true,
            tiltSensitivity = 0.75f,
            soundEnabled = true,
            graphicsQuality = GraphicsQuality.HIGH,
            connectionMode = ConnectionMode.OFFLINE,
            serverUrl = "http://10.0.2.2:8080"
        )

        val restored = profileFromJson(profileToJson(sparse))
        assertEquals(sparse, restored)
    }

    @Test
    fun profileFromJson_handlesPartialAndUnknownEnumsGracefully() {
        val partialJson = """
            {
              "badge": "DRIFT",
              "selectedCarId": "FUTURE_CONCEPT_X",
              "selectedTrackId": "UNKNOWN_TRACK",
              "controlMode": "GAMEPAD_UNKNOWN",
              "unlockedCars": ["NISSAN_GTR_NISMO", "NOT_A_CAR"],
              "upgrades": {
                "NISSAN_GTR_NISMO": {"speedLevel": 4, "accelLevel": 3, "handlingLevel": 2, "nitroLevel": 1},
                "REMOVED_CAR": {"speedLevel": 5}
              }
            }
        """.trimIndent()

        val parsed = profileFromJson(partialJson)

        assertTrue(parsed.playerId.isNotBlank())
        assertEquals("DRIFT", parsed.badge)
        assertEquals(60_000, parsed.credits)
        assertEquals(SupercarId.NISSAN_GTR_NISMO, parsed.selectedCarId)
        assertEquals(TrackId.TOKYO_NEON, parsed.selectedTrackId)
        assertEquals(ControlMode.TOUCH_STEER, parsed.controlMode)
        assertEquals(setOf(SupercarId.NISSAN_GTR_NISMO), parsed.unlockedCars)
        assertEquals(CarUpgradeState(4, 3, 2, 1), parsed.upgrades[SupercarId.NISSAN_GTR_NISMO])
        assertFalse(parsed.upgrades.size > 1)
        assertEquals(SupercarCatalog.allCars.size, parsed.customizations.size)
        assertEquals("http://10.0.2.2:8080", parsed.serverUrl)
    }

    @Test
    fun ghostRoundTrip_preservesFramesAndEmptyList() {
        assertEquals(emptyList<GhostFrame>(), ghostFromJson(ghostToJson(emptyList())))

        val frames = listOf(
            GhostFrame(
                timeMs = 0L,
                x = 0f, y = 4.25f, z = -12.5f,
                fx = 0.125f, fy = 0.05f, fz = -0.99f,
                ux = 0f, uy = 1f, uz = 0f
            ),
            GhostFrame(
                timeMs = 50L,
                x = -3.75f, y = 4.375f, z = -28.125f,
                fx = -0.25f, fy = 0.0f, fz = -0.9682458f,
                ux = 0.04f, uy = 0.998f, uz = -0.02f
            ),
            GhostFrame(
                timeMs = 85_432L,
                x = 142.5f, y = 18.625f, z = 210.75f,
                fx = 0.70710677f, fy = -0.1f, fz = 0.70007f,
                ux = -0.08f, uy = 0.99f, uz = 0.11f
            )
        )

        val json = ghostToJson(frames)
        val restored = ghostFromJson(json)
        assertEquals(frames, restored)
    }

    @Test
    fun ghostFromJson_supportsTopLevelArrayAndObjectFrames() {
        val objectJson = """
            {
              "frames": [
                {"timeMs": 120, "x": 1.5, "y": 2.5, "z": -3.5, "fx": 0.0, "fy": 0.0, "fz": -1.0, "ux": 0.0, "uy": 1.0, "uz": 0.0}
              ]
            }
        """.trimIndent()
        val arrayJson = """
            [
              [120, 1.5, 2.5, -3.5, 0.0, 0.0, -1.0, 0.0, 1.0, 0.0]
            ]
        """.trimIndent()

        val expected = listOf(
            GhostFrame(120L, 1.5f, 2.5f, -3.5f, 0f, 0f, -1f, 0f, 1f, 0f)
        )

        assertEquals(expected, ghostFromJson(objectJson))
        assertEquals(expected, ghostFromJson(arrayJson))
        assertEquals(emptyList<GhostFrame>(), ghostFromJson(""))
    }
}
