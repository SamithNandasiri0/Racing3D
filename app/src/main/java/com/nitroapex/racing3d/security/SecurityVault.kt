package com.nitroapex.racing3d.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.nitroapex.racing3d.core.CarCustomization
import com.nitroapex.racing3d.core.CarUpgradeState
import com.nitroapex.racing3d.core.CosmeticCatalog
import com.nitroapex.racing3d.core.PlayerProfile
import com.nitroapex.racing3d.core.SupercarCatalog
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Local AEAD AES-256-GCM encryption & integrity vault for [com.nitroapex.racing3d.core.PlayerProfile].
 * Uses hardware/OS-backed AndroidKeyStore on devices (API 26+) with an app-scoped fallback
 * cipher for headless JVM tests. Never stores or collects device hardware identifiers.
 */
class SecurityVault(context: Context? = null) {

    private val appNamespace: String = try {
        context?.applicationContext?.packageName ?: context?.packageName ?: DEFAULT_NAMESPACE
    } catch (_: Throwable) {
        DEFAULT_NAMESPACE
    }

    private val secureRandom = SecureRandom()

    fun isEncryptedPayload(raw: String): Boolean = raw.startsWith(PREFIX_V2)

    fun encrypt(plainJson: String): String {
        val key = resolveOrCreateKey()
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(AAD_BYTES)
        val cipherBytes = cipher.doFinal(plainJson.toByteArray(StandardCharsets.UTF_8))

        val encoder = Base64.getEncoder()
        return "$PREFIX_V2${encoder.encodeToString(iv)}:${encoder.encodeToString(cipherBytes)}"
    }

    /**
     * Decrypts a v2 AEAD payload and returns plaintext JSON, or returns legacy v1 plaintext JSON
     * during seamless upgrade migration. Returns `null` if v2 ciphertext or tag was tampered with.
     */
    fun decryptOrMigrate(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("{")) {
            // Legacy v1 plaintext JSON before vault upgrade
            return trimmed
        }
        if (!trimmed.startsWith(PREFIX_V2)) return null

        val parts = trimmed.removePrefix(PREFIX_V2).split(":")
        if (parts.size != 2) return null

        return try {
            val decoder = Base64.getDecoder()
            val iv = decoder.decode(parts[0])
            val cipherBytes = decoder.decode(parts[1])
            if (iv.size != GCM_IV_BYTES || cipherBytes.size < 16) return null

            val key = resolveOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(AAD_BYTES)
            val plainBytes = cipher.doFinal(cipherBytes)
            String(plainBytes, StandardCharsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }

    private fun resolveOrCreateKey(): SecretKey {
        try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(false)
                .build()
            kg.init(spec)
            return kg.generateKey()
        } catch (_: Throwable) {
            // Headless JVM tests or locked keystore fallback: app-scoped 256-bit key
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$appNamespace|nitro_apex_vault_fallback_v2".toByteArray(StandardCharsets.UTF_8))
            return SecretKeySpec(digest, "AES")
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "nitro_apex_vault_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFIX_V2 = "v2:"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val DEFAULT_NAMESPACE = "com.nitroapex.racing3d"
        private val AAD_BYTES = "NitroApexVaultV2".toByteArray(StandardCharsets.UTF_8)

        fun sanitizeBadge(raw: String): String {
            val cleaned = raw.trim()
                .uppercase()
                .replace(Regex("[^A-Z0-9_\\- ]"), "")
                .take(12)
                .trim()
            return cleaned.ifEmpty { "APEX" }
        }

        fun sanitizeProfileInvariants(profile: PlayerProfile): PlayerProfile {
            val cleanBadge = sanitizeBadge(profile.badge)
            val cleanCredits = profile.credits.coerceIn(0, 999_999_999)
            val cleanTilt = if (profile.tiltSensitivity.isFinite()) {
                profile.tiltSensitivity.coerceIn(0.4f, 2.2f)
            } else {
                1.0f
            }
            val cleanUpgrades = profile.upgrades.mapValues { (_, u) ->
                CarUpgradeState(
                    speedLevel = u.speedLevel.coerceIn(0, 5),
                    accelLevel = u.accelLevel.coerceIn(0, 5),
                    handlingLevel = u.handlingLevel.coerceIn(0, 5),
                    nitroLevel = u.nitroLevel.coerceIn(0, 5)
                )
            }
            val cleanStars = profile.trackStars.mapValues { (_, stars) -> stars.coerceIn(0, 3) }
            val cleanTimes = profile.bestTimesMs.filterValues { it > 0L }
            val cleanCosmetics = (profile.unlockedCosmetics + CosmeticCatalog.defaultUnlockedIds)
                .filterTo(LinkedHashSet()) { it in CosmeticCatalog.allCosmeticIds || it.isNotBlank() }
            val cleanCustomizations = profile.customizations.mapValues { (carId, cust) ->
                val spec = SupercarCatalog.get(carId)
                val safePaint = cust.paintArgb
                CarCustomization(
                    paintArgb = safePaint,
                    underglowArgb = cust.underglowArgb,
                    wheelStyle = cust.wheelStyle,
                    diffuserStyle = cust.diffuserStyle,
                    lightKitStyle = cust.lightKitStyle
                ).also {
                    // Keep starter spec reference reachable without mutating equipped defaults
                    @Suppress("UNUSED_EXPRESSION")
                    spec
                }
            }
            return profile.copy(
                badge = cleanBadge,
                credits = cleanCredits,
                tiltSensitivity = cleanTilt,
                upgrades = cleanUpgrades,
                trackStars = cleanStars,
                bestTimesMs = cleanTimes,
                unlockedCosmetics = cleanCosmetics,
                customizations = cleanCustomizations,
                completedMissions = profile.completedMissions.coerceAtLeast(0),
                adsWatchedCount = profile.adsWatchedCount.coerceAtLeast(0)
            )
        }
    }
}
