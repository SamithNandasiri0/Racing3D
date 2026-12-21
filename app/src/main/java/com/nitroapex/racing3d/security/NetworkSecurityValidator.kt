package com.nitroapex.racing3d.security

import java.net.URI

/**
 * Pure-Kotlin network & transport security validator.
 * Rejects insecure schemes, credential-stuffed URLs, non-TLS release endpoints,
 * and spoofed non-private LAN host IPs without inspecting device details.
 */
object NetworkSecurityValidator {

    const val PRIVACY_USER_AGENT = "NitroApex3D/1.0"
    private const val MAX_URL_LENGTH = 256

    private val LOOPBACK_HOSTS = setOf("10.0.2.2", "127.0.0.1", "localhost")

    fun sanitizeServerUrl(raw: String, allowCleartextNonLoopback: Boolean): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty() || trimmed.length > MAX_URL_LENGTH) return null
        if (trimmed.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) return null
        if (trimmed.contains("@")) return null

        val withScheme = when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("ws://", ignoreCase = true) -> "http://${trimmed.substring(5)}"
            trimmed.startsWith("wss://", ignoreCase = true) -> "https://${trimmed.substring(6)}"
            trimmed.contains("://") -> return null
            else -> {
                val hostPart = trimmed.substringBefore('/').substringBefore(':').lowercase()
                val useHttp = hostPart in LOOPBACK_HOSTS ||
                    (allowCleartextNonLoopback && isPrivateLanIpv4(hostPart))
                if (useHttp) "http://$trimmed" else "https://$trimmed"
            }
        }

        val uri = try {
            URI(withScheme)
        } catch (_: Throwable) {
            return null
        }

        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase() ?: return null
        if (host.isEmpty()) return null
        if (!uri.userInfo.isNullOrEmpty()) return null

        val isLoopback = host in LOOPBACK_HOSTS
        if (scheme == "http" && !isLoopback && !allowCleartextNonLoopback) {
            return null
        }

        val portSuffix = if (uri.port > 0) ":${uri.port}" else ""
        val path = uri.rawPath?.trimEnd('/') ?: ""
        return "$scheme://$host$portSuffix$path"
    }

    /**
     * Confirms [ip] is a strict dotted-quad IPv4 address within RFC 1918 private LAN
     * ranges (`10/8`, `172.16/12`, `192.168/16`) or `127.0.0.1` loopback.
     */
    fun isPrivateLanIpv4(ip: String): Boolean {
        val parts = ip.trim().split('.')
        if (parts.size != 4) return false
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val s = parts[i]
            if (s.isEmpty() || s.length > 3 || s.any { !it.isDigit() }) return false
            val v = s.toIntOrNull() ?: return false
            if (v !in 0..255) return false
            octets[i] = v
        }
        val a = octets[0]
        val b = octets[1]
        return when {
            a == 10 -> true
            a == 172 && b in 16..31 -> true
            a == 192 && b == 168 -> true
            a == 127 && b == 0 && octets[2] == 0 && octets[3] == 1 -> true
            else -> false
        }
    }
}
