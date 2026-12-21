package com.nitroapex.racing3d.ads

/**
 * Privacy-first ad network abstraction strictly enforcing Non-Personalized Ads (zero AD_ID,
 * zero user profiling, zero hardware fingerprinting) for Play Store Family/Privacy compliance.
 *
 * Production Play Store Integration Note:
 * Bind Google Mobile Ads SDK (`com.google.android.gms:play-services-ads`) via an implementation
 * passing `Bundle().apply { putString("npa", "1") }` on `AdRequest.Builder.addNetworkExtrasBundle(...)`
 * while driving [AdSessionStateMachine] for strict 10s-skip and 30s/60s non-skippable timing.
 */
interface AdNetworkAdapter {
    val privacyNonPersonalizedOnly: Boolean
    fun nextCreative(placement: AdPlacementType): AdCreativeMeta
    fun onAdCompleted(sessionId: String, placement: AdPlacementType)
}

/**
 * Built-in offline-capable & Play-Store-safe contextual showcase adapter.
 * Zero device telemetry, zero cookies, zero external ad-tracking SDK requests.
 */
class ContextualPrivacyAdAdapter : AdNetworkAdapter {

    override val privacyNonPersonalizedOnly: Boolean = true

    private var rotationIndex = 0

    private val creatives = listOf(
        AdCreativeMeta("APEX-GT", 0xFF00F0FF.toInt(), 0xFF2962FF.toInt(), 0),
        AdCreativeMeta("HYPER-OIL", 0xFFFFA800.toInt(), 0xFFFF244C.toInt(), 1),
        AdCreativeMeta("CARBON-X", 0xFFE100FF.toInt(), 0xFF00F0FF.toInt(), 2),
        AdCreativeMeta("VOLT-AERO", 0xFF00E676.toInt(), 0xFFFFD000.toInt(), 3)
    )

    override fun nextCreative(placement: AdPlacementType): AdCreativeMeta {
        val creative = creatives[rotationIndex % creatives.size]
        rotationIndex++
        return creative
    }

    override fun onAdCompleted(sessionId: String, placement: AdPlacementType) {
        // Privacy-safe no-op (no behavioral tracking or device log emission)
    }
}
