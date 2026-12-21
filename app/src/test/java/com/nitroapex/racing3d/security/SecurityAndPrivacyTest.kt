package com.nitroapex.racing3d.security

import com.nitroapex.racing3d.core.CarCustomization
import com.nitroapex.racing3d.core.CarUpgradeState
import com.nitroapex.racing3d.core.ConnectionMode
import com.nitroapex.racing3d.core.ControlMode
import com.nitroapex.racing3d.core.CosmeticCatalog
import com.nitroapex.racing3d.core.DiffuserStyle
import com.nitroapex.racing3d.core.GraphicsQuality
import com.nitroapex.racing3d.core.LightKitStyle
import com.nitroapex.racing3d.core.PlayerProfile
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.TrackId
import com.nitroapex.racing3d.core.WheelStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityAndPrivacyTest {

    @Test
    fun vaultEncryptsWithAeadAndRejectsTamperedCiphertext() {
        val vault = SecurityVault(null)
        val payload = """{"playerId":"p1","credits":1500,"unlockedCosmetics":["paint_cyan"]}"""
        val encrypted = vault.encrypt(payload)
        assertTrue(vault.isEncryptedPayload(encrypted))
        assertTrue(encrypted.startsWith("v2:"))
        assertEquals(payload, vault.decryptOrMigrate(encrypted))

        // Corrupt ciphertext character
        val last = encrypted.last()
        val flipped = if (last == 'A') 'B' else 'A'
        val tampered = encrypted.dropLast(1) + flipped
        assertNull(vault.decryptOrMigrate(tampered))

        // Legacy plaintext JSON migrates cleanly
        assertEquals(payload, vault.decryptOrMigrate(payload))
    }

    @Test
    fun vaultSanitizesBadgeAndClampsProfileInvariants() {
        assertEquals("APEX", SecurityVault.sanitizeBadge("   "))
        assertEquals("PRO_99", SecurityVault.sanitizeBadge("pro_99<>!!"))
        assertEquals("PRO_99SCRIPT", SecurityVault.sanitizeBadge("pro_99<script>!!"))
        assertEquals("TWELVECHARSS", SecurityVault.sanitizeBadge("TWELVECHARSS_EXTRA"))

        val dirty = PlayerProfile(
            playerId = "p1",
            badge = "!!bad!!",
            credits = -500,
            selectedCarId = SupercarId.KOENIGSEGG_JESKO, // not in unlockedCars
            selectedTrackId = TrackId.TOKYO_NEON,
            selectedRaceMode = RaceMode.CLASSIC,
            unlockedCars = setOf(SupercarId.PORSCHE_911_GT3_RS),
            upgrades = mapOf(
                SupercarId.PORSCHE_911_GT3_RS to CarUpgradeState(99, -2, 6, 3)
            ),
            customizations = mapOf(
                SupercarId.PORSCHE_911_GT3_RS to CarCustomization(
                    paintArgb = 0xFF00E5FF.toInt(),
                    underglowArgb = 0xFF00F0FF.toInt(),
                    wheelStyle = WheelStyle.FORGED_GOLD_MESH,
                    diffuserStyle = DiffuserStyle.GT3_CARBON_DIFFUSER,
                    lightKitStyle = LightKitStyle.SOLAR_GOLD
                )
            ),
            bestTimesMs = mapOf(TrackId.TOKYO_NEON to 60_000L, TrackId.NEVADA_CANYON to -10L),
            trackStars = mapOf(TrackId.TOKYO_NEON to 7, TrackId.ALPINE_SUMMIT to -1),
            controlMode = ControlMode.TOUCH_STEER,
            autoAccel = true,
            tiltSensitivity = Float.NaN,
            soundEnabled = true,
            graphicsQuality = GraphicsQuality.HIGH,
            connectionMode = ConnectionMode.OFFLINE,
            serverUrl = "http://10.0.2.2:8080",
            unlockedCosmetics = emptySet(),
            completedMissions = -4,
            adsWatchedCount = -9
        )

        val clean = SecurityVault.sanitizeProfileInvariants(dirty)
        assertEquals("BAD", clean.badge)
        assertEquals(0, clean.credits)
        assertEquals(1, clean.unlockedCars.size)
        val up = clean.upgrades[SupercarId.PORSCHE_911_GT3_RS]!!
        assertEquals(5, up.speedLevel)
        assertEquals(0, up.accelLevel)
        assertEquals(5, up.handlingLevel)
        assertEquals(1.0f, clean.tiltSensitivity, 1e-4f)
        assertFalse(clean.bestTimesMs.containsKey(TrackId.NEVADA_CANYON))
        assertEquals(3, clean.trackStars[TrackId.TOKYO_NEON])
        assertEquals(0, clean.trackStars[TrackId.ALPINE_SUMMIT])
        assertTrue(clean.unlockedCosmetics.containsAll(CosmeticCatalog.defaultUnlockedIds))
        assertEquals(0, clean.completedMissions)
        assertEquals(0, clean.adsWatchedCount)
    }

    @Test
    fun networkSecurityValidatorRejectsUnsafeUrlsAndLeaksZeroDeviceDetails() {
        assertEquals("NitroApex3D/1.0", NetworkSecurityValidator.PRIVACY_USER_AGENT)
        assertFalse(NetworkSecurityValidator.PRIVACY_USER_AGENT.contains("Android", ignoreCase = true))
        assertFalse(NetworkSecurityValidator.PRIVACY_USER_AGENT.contains("Build", ignoreCase = true))

        assertEquals(
            "https://race.nitroapex.example:8443",
            NetworkSecurityValidator.sanitizeServerUrl("https://race.nitroapex.example:8443/", allowCleartextNonLoopback = false)
        )
        assertEquals(
            "http://10.0.2.2:8080",
            NetworkSecurityValidator.sanitizeServerUrl("http://10.0.2.2:8080", allowCleartextNonLoopback = false)
        )
        // Release mode blocks non-loopback HTTP
        assertNull(NetworkSecurityValidator.sanitizeServerUrl("http://evil.example:8080", allowCleartextNonLoopback = false))
        assertNull(NetworkSecurityValidator.sanitizeServerUrl("http://192.168.1.50:8080", allowCleartextNonLoopback = false))
        // Debug/local allows private LAN HTTP
        assertEquals(
            "http://192.168.1.50:8080",
            NetworkSecurityValidator.sanitizeServerUrl("http://192.168.1.50:8080", allowCleartextNonLoopback = true)
        )
        // Reject dangerous schemes and credential-stuffed URLs
        assertNull(NetworkSecurityValidator.sanitizeServerUrl("file:///etc/passwd", allowCleartextNonLoopback = true))
        assertNull(NetworkSecurityValidator.sanitizeServerUrl("javascript:alert(1)", allowCleartextNonLoopback = true))
        assertNull(NetworkSecurityValidator.sanitizeServerUrl("https://user:pass@example.com", allowCleartextNonLoopback = true))

        // RFC 1918 checks
        assertTrue(NetworkSecurityValidator.isPrivateLanIpv4("10.12.0.5"))
        assertTrue(NetworkSecurityValidator.isPrivateLanIpv4("172.16.4.2"))
        assertTrue(NetworkSecurityValidator.isPrivateLanIpv4("172.31.255.1"))
        assertTrue(NetworkSecurityValidator.isPrivateLanIpv4("192.168.0.10"))
        assertFalse(NetworkSecurityValidator.isPrivateLanIpv4("172.32.0.1"))
        assertFalse(NetworkSecurityValidator.isPrivateLanIpv4("8.8.8.8"))
    }

    @Test
    fun securityPatchManagerEvaluatesBiMonthlyCadenceCorrectly() {
        val manager = SecurityPatchManager("2026.12.1")
        assertTrue(SecurityPatchManager.comparePatchLevels("2027.02.1", "2026.12.1") > 0)
        assertEquals(0, SecurityPatchManager.comparePatchLevels("2026.12.1", "2026.12.1"))
        assertTrue(SecurityPatchManager.comparePatchLevels("2026.10.2", "2026.12.1") < 0)

        val upToDate = manager.evaluate(
            SecurityPatchInfo(serverPatchLevel = "2026.12.1", minSupportedPatchLevel = "2026.10.1", patchCadenceDays = 60, forceUpdate = false)
        )
        assertFalse(upToDate.updateRecommended)
        assertFalse(upToDate.updateRequired)
        assertTrue(upToDate.privacyShieldActive)

        val recUpdate = manager.evaluate(
            SecurityPatchInfo(serverPatchLevel = "2027.02.1", minSupportedPatchLevel = "2026.12.1", patchCadenceDays = 60, forceUpdate = true)
        )
        assertTrue(recUpdate.updateRecommended)
        assertFalse(recUpdate.updateRequired)

        val forced = manager.evaluate(
            SecurityPatchInfo(serverPatchLevel = "2027.04.1", minSupportedPatchLevel = "2027.02.1", patchCadenceDays = 60, forceUpdate = true)
        )
        assertTrue(forced.updateRecommended)
        assertTrue(forced.updateRequired)

        val parsed = SecurityPatchManager.decodePatchInfoJson(
            """{"securityPatchLevel":"2027.02.1","minSupportedPatchLevel":"2026.12.1","patchCadenceDays":60,"forceUpdate":true}"""
        )
        assertNotNull(parsed)
        assertEquals("2027.02.1", parsed!!.serverPatchLevel)
        assertEquals(60, parsed.patchCadenceDays)
        assertTrue(parsed.forceUpdate)
        assertNull(SecurityPatchManager.decodePatchInfoJson("not-json"))
    }
}
