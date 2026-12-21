package com.nitroapex.racing3d.ads

import java.util.UUID
import kotlin.math.ceil

/**
 * Thread-safe, tamper-resistant state machine driving all ad sessions:
 * - Uses monotonic elapsed time (`System.nanoTime()` by default) with per-tick delta clamping
 *   to block system-clock rollback/jump exploits.
 * - Freezes accumulation immediately when paused/backgrounded.
 * - Enforces `>= 10s` lock before skipping post-mission interstitials and strictly blocks
 *   skipping 30s / 60s rewarded purchase ads until full completion.
 */
class AdSessionStateMachine(
    private val monotonicClockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    companion object {
        private const val MAX_SINGLE_TICK_DELTA_MS = 1_500L
    }

    private val lock = Any()

    private var sessionId: String = ""
    private var placement: AdPlacementType = AdPlacementType.POST_MISSION_INTERSTITIAL
    private var target: AdRewardTarget = AdRewardTarget.PostMissionContinue
    private var creative: AdCreativeMeta = AdCreativeMeta("NITRO-X", 0xFF00F0FF.toInt(), 0xFFFFA800.toInt(), 0)
    private var status: AdSessionStatus = AdSessionStatus.IDLE
    private var accumulatedWatchedMs: Long = 0L
    private var lastTickMonoMs: Long = 0L
    private var rewardClaimed: Boolean = false
    private var showForfeitConfirm: Boolean = false

    fun startSession(
        placement: AdPlacementType,
        target: AdRewardTarget,
        creative: AdCreativeMeta = AdCreativeMeta("NITRO-X", 0xFF00F0FF.toInt(), 0xFFFFA800.toInt(), 0)
    ): AdSessionSnapshot {
        synchronized(lock) {
            this.sessionId = UUID.randomUUID().toString()
            this.placement = placement
            this.target = target
            this.creative = creative
            this.status = AdSessionStatus.PLAYING
            this.accumulatedWatchedMs = 0L
            this.lastTickMonoMs = monotonicClockMs()
            this.rewardClaimed = false
            this.showForfeitConfirm = false
            return snapshotLocked()
        }
    }

    fun tick(): AdSessionSnapshot? {
        synchronized(lock) {
            if (status == AdSessionStatus.IDLE) return null
            if (status == AdSessionStatus.PLAYING || status == AdSessionStatus.SKIPPABLE) {
                val now = monotonicClockMs()
                val rawDelta = (now - lastTickMonoMs).coerceAtLeast(0L)
                val boundedDelta = rawDelta.coerceAtMost(MAX_SINGLE_TICK_DELTA_MS)
                lastTickMonoMs = now
                accumulatedWatchedMs = (accumulatedWatchedMs + boundedDelta).coerceAtMost(placement.totalDurationMs)

                val unlockMs = placement.skipUnlockMs
                if (accumulatedWatchedMs >= placement.totalDurationMs) {
                    status = AdSessionStatus.COMPLETED
                    showForfeitConfirm = false
                } else if (placement.isSkippable &&
                    unlockMs != null &&
                    accumulatedWatchedMs >= unlockMs
                ) {
                    status = AdSessionStatus.SKIPPABLE
                }
            }
            return snapshotLocked()
        }
    }

    fun pause(): AdSessionSnapshot? {
        synchronized(lock) {
            if (status == AdSessionStatus.IDLE) return null
            if (status == AdSessionStatus.PLAYING || status == AdSessionStatus.SKIPPABLE) {
                // Capture bounded progress up to the moment of backgrounding, then freeze.
                val now = monotonicClockMs()
                val boundedDelta = (now - lastTickMonoMs).coerceIn(0L, MAX_SINGLE_TICK_DELTA_MS)
                accumulatedWatchedMs = (accumulatedWatchedMs + boundedDelta).coerceAtMost(placement.totalDurationMs)
                lastTickMonoMs = now
                if (accumulatedWatchedMs >= placement.totalDurationMs) {
                    status = AdSessionStatus.COMPLETED
                } else {
                    status = AdSessionStatus.PAUSED
                }
            }
            return snapshotLocked()
        }
    }

    fun resume(): AdSessionSnapshot? {
        synchronized(lock) {
            if (status == AdSessionStatus.IDLE) return null
            if (status == AdSessionStatus.PAUSED) {
                lastTickMonoMs = monotonicClockMs()
                val unlockMs = placement.skipUnlockMs
                status = if (placement.isSkippable &&
                    unlockMs != null &&
                    accumulatedWatchedMs >= unlockMs
                ) {
                    AdSessionStatus.SKIPPABLE
                } else {
                    AdSessionStatus.PLAYING
                }
            }
            return snapshotLocked()
        }
    }

    fun trySkip(): Boolean {
        synchronized(lock) {
            if (!placement.isSkippable) return false
            val unlockMs = placement.skipUnlockMs ?: return false
            if (status != AdSessionStatus.PLAYING && status != AdSessionStatus.SKIPPABLE && status != AdSessionStatus.COMPLETED) {
                return false
            }
            if (accumulatedWatchedMs < unlockMs) return false
            status = AdSessionStatus.SKIPPED
            return true
        }
    }

    fun requestAbandon(): AdSessionSnapshot? {
        synchronized(lock) {
            if (status == AdSessionStatus.IDLE) return null
            if (status == AdSessionStatus.PLAYING || status == AdSessionStatus.SKIPPABLE || status == AdSessionStatus.PAUSED) {
                if (!placement.isSkippable) {
                    showForfeitConfirm = true
                }
            }
            return snapshotLocked()
        }
    }

    fun cancelAbandon(): AdSessionSnapshot? {
        synchronized(lock) {
            if (status == AdSessionStatus.IDLE) return null
            showForfeitConfirm = false
            return snapshotLocked()
        }
    }

    fun confirmAbandon(): AdSessionSnapshot? {
        synchronized(lock) {
            if (status == AdSessionStatus.IDLE) return null
            if (status != AdSessionStatus.COMPLETED) {
                status = AdSessionStatus.ABANDONED
            }
            showForfeitConfirm = false
            return snapshotLocked()
        }
    }

    fun claimReward(expectedSessionId: String = sessionId): AdRewardTarget? {
        synchronized(lock) {
            if (status != AdSessionStatus.COMPLETED) return null
            if (expectedSessionId != sessionId) return null
            if (accumulatedWatchedMs < placement.totalDurationMs) return null
            if (rewardClaimed) return null
            rewardClaimed = true
            return target
        }
    }

    fun clear() {
        synchronized(lock) {
            sessionId = ""
            status = AdSessionStatus.IDLE
            accumulatedWatchedMs = 0L
            lastTickMonoMs = 0L
            rewardClaimed = false
            showForfeitConfirm = false
        }
    }

    fun currentSnapshot(): AdSessionSnapshot? {
        synchronized(lock) {
            return if (status == AdSessionStatus.IDLE) null else snapshotLocked()
        }
    }

    private fun snapshotLocked(): AdSessionSnapshot {
        val totalMs = placement.totalDurationMs
        val remTotalMs = (totalMs - accumulatedWatchedMs).coerceAtLeast(0L)
        val remainingTotalSec = ceil(remTotalMs / 1000.0).toInt().coerceAtLeast(0)

        val unlockMs = placement.skipUnlockMs
        val remSkipMs = if (placement.isSkippable && unlockMs != null) {
            (unlockMs - accumulatedWatchedMs).coerceAtLeast(0L)
        } else {
            remTotalMs
        }
        val remainingToSkipSec = ceil(remSkipMs / 1000.0).toInt().coerceAtLeast(0)
        val canSkip = placement.isSkippable &&
            unlockMs != null &&
            accumulatedWatchedMs >= unlockMs &&
            (status == AdSessionStatus.SKIPPABLE || status == AdSessionStatus.PLAYING || status == AdSessionStatus.COMPLETED)
        val canClaim = status == AdSessionStatus.COMPLETED &&
            accumulatedWatchedMs >= totalMs &&
            !rewardClaimed

        return AdSessionSnapshot(
            sessionId = sessionId,
            placement = placement,
            target = target,
            creative = creative,
            status = status,
            watchedMs = accumulatedWatchedMs,
            totalDurationMs = totalMs,
            skipUnlockMs = unlockMs,
            remainingTotalSec = remainingTotalSec,
            remainingToSkipSec = remainingToSkipSec,
            canSkip = canSkip,
            canClaimReward = canClaim,
            rewardClaimed = rewardClaimed,
            showForfeitConfirm = showForfeitConfirm
        )
    }
}
