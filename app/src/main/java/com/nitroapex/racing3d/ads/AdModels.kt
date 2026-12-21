package com.nitroapex.racing3d.ads

import com.nitroapex.racing3d.core.CosmeticCategory
import com.nitroapex.racing3d.core.SupercarId

/**
 * Defines ad placement rules:
 * - [POST_MISSION_INTERSTITIAL]: plays after completing every mission/level; skippable after 10s.
 * - [REWARDED_PURCHASE_30S]: non-skippable 30s ad required to buy standard items.
 * - [REWARDED_PURCHASE_60S]: non-skippable 60s ad required to buy high-value items / supercars.
 */
enum class AdPlacementType(
    val totalDurationMs: Long,
    val skipUnlockMs: Long?,
    val isSkippable: Boolean
) {
    POST_MISSION_INTERSTITIAL(
        totalDurationMs = 30_000L,
        skipUnlockMs = 10_000L,
        isSkippable = true
    ),
    REWARDED_PURCHASE_30S(
        totalDurationMs = 30_000L,
        skipUnlockMs = null,
        isSkippable = false
    ),
    REWARDED_PURCHASE_60S(
        totalDurationMs = 60_000L,
        skipUnlockMs = null,
        isSkippable = false
    )
}

enum class AdSessionStatus {
    IDLE,
    PLAYING,
    PAUSED,
    SKIPPABLE,
    COMPLETED,
    SKIPPED,
    ABANDONED
}

sealed class AdRewardTarget {
    data object PostMissionContinue : AdRewardTarget()

    data class UnlockCosmetic(
        val carId: SupercarId,
        val category: CosmeticCategory,
        val itemId: String,
        val requiredSeconds: Int
    ) : AdRewardTarget()

    data class UnlockSupercar(
        val carId: SupercarId,
        val requiredSeconds: Int = 60
    ) : AdRewardTarget()
}

data class AdCreativeMeta(
    val code: String,
    val accentArgb: Int,
    val secondaryArgb: Int,
    val emblemIndex: Int
)

data class AdSessionSnapshot(
    val sessionId: String,
    val placement: AdPlacementType,
    val target: AdRewardTarget,
    val creative: AdCreativeMeta,
    val status: AdSessionStatus,
    val watchedMs: Long,
    val totalDurationMs: Long,
    val skipUnlockMs: Long?,
    val remainingTotalSec: Int,
    val remainingToSkipSec: Int,
    val canSkip: Boolean,
    val canClaimReward: Boolean,
    val rewardClaimed: Boolean,
    val showForfeitConfirm: Boolean
)
