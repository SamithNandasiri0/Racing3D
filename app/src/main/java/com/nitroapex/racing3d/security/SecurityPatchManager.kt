package com.nitroapex.racing3d.security

import org.json.JSONObject

data class SecurityPatchInfo(
    val serverPatchLevel: String,
    val minSupportedPatchLevel: String,
    val patchCadenceDays: Int = 60,
    val forceUpdate: Boolean = false
)

data class SecurityStatus(
    val localPatchLevel: String,
    val minSupportedPatchLevel: String,
    val serverPatchLevel: String = localPatchLevel,
    val updateRecommended: Boolean = false,
    val updateRequired: Boolean = false,
    val privacyShieldActive: Boolean = true
)

/**
 * Evaluates local app security patch level (`YYYY.MM.patch` on a 60-day bi-monthly cadence)
 * against server patch metadata without transmitting device identifiers.
 */
class SecurityPatchManager(
    private val localPatchLevel: String = DEFAULT_PATCH_LEVEL
) {
    fun initialStatus(): SecurityStatus = SecurityStatus(
        localPatchLevel = localPatchLevel,
        minSupportedPatchLevel = localPatchLevel,
        serverPatchLevel = localPatchLevel,
        updateRecommended = false,
        updateRequired = false,
        privacyShieldActive = true
    )

    fun evaluate(info: SecurityPatchInfo): SecurityStatus {
        val belowMin = comparePatchLevels(localPatchLevel, info.minSupportedPatchLevel) < 0
        val behindServer = comparePatchLevels(localPatchLevel, info.serverPatchLevel) < 0
        return SecurityStatus(
            localPatchLevel = localPatchLevel,
            minSupportedPatchLevel = info.minSupportedPatchLevel,
            serverPatchLevel = info.serverPatchLevel,
            updateRecommended = behindServer || belowMin,
            updateRequired = info.forceUpdate && belowMin,
            privacyShieldActive = true
        )
    }

    companion object {
        const val DEFAULT_PATCH_LEVEL = "2026.12.1"

        fun comparePatchLevels(a: String, b: String): Int {
            val pa = a.trim().split('.').map { it.toIntOrNull() ?: 0 }
            val pb = b.trim().split('.').map { it.toIntOrNull() ?: 0 }
            val maxLen = maxOf(pa.size, pb.size)
            for (i in 0 until maxLen) {
                val va = pa.getOrElse(i) { 0 }
                val vb = pb.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            return 0
        }

        fun decodePatchInfoJson(json: String): SecurityPatchInfo? {
            return try {
                val obj = JSONObject(json)
                val server = obj.optString("securityPatchLevel", "").trim()
                val minSup = obj.optString("minSupportedPatchLevel", server).trim()
                if (server.isEmpty()) return null
                SecurityPatchInfo(
                    serverPatchLevel = server,
                    minSupportedPatchLevel = minSup.ifEmpty { server },
                    patchCadenceDays = obj.optInt("patchCadenceDays", 60).coerceIn(1, 365),
                    forceUpdate = obj.optBoolean("forceUpdate", false)
                )
            } catch (_: Throwable) {
                null
            }
        }
    }
}
