package com.nitroapex.racing3d.ads

import com.nitroapex.racing3d.core.CosmeticCatalog
import com.nitroapex.racing3d.core.CosmeticCategory
import com.nitroapex.racing3d.core.CosmeticTier
import com.nitroapex.racing3d.core.DiffuserStyle
import com.nitroapex.racing3d.core.LightKitStyle
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.WheelStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdSessionStateMachineTest {

    @Test
    fun postMissionAdEnforces10SecondSkipLockAndAllowsFullClaimOnce() {
        var nowMs = 1_000L
        val sm = AdSessionStateMachine { nowMs }

        val started = sm.startSession(
            placement = AdPlacementType.POST_MISSION_INTERSTITIAL,
            target = AdRewardTarget.PostMissionContinue
        )
        assertEquals(AdSessionStatus.PLAYING, started.status)
        assertFalse(started.canSkip)
        assertFalse(sm.trySkip())

        // Advance 9s (9 * 1000ms ticks): still locked before 10s
        repeat(9) {
            nowMs += 1_000L
            val snap = sm.tick()!!
            assertFalse(snap.canSkip)
            assertFalse(sm.trySkip())
        }

        // 10th second unlocks skip
        nowMs += 1_000L
        val skippable = sm.tick()!!
        assertEquals(AdSessionStatus.SKIPPABLE, skippable.status)
        assertTrue(skippable.canSkip)
        assertTrue(sm.trySkip())
        assertEquals(AdSessionStatus.SKIPPED, sm.currentSnapshot()!!.status)

        // Fresh session watched through full 30s completes and claims once
        val fullSession = sm.startSession(
            placement = AdPlacementType.POST_MISSION_INTERSTITIAL,
            target = AdRewardTarget.PostMissionContinue
        )
        repeat(30) {
            nowMs += 1_000L
            sm.tick()
        }
        val completed = sm.currentSnapshot()!!
        assertEquals(AdSessionStatus.COMPLETED, completed.status)
        assertTrue(completed.canClaimReward)
        assertEquals(AdRewardTarget.PostMissionContinue, sm.claimReward(fullSession.sessionId))
        // Replay protection
        assertNull(sm.claimReward(fullSession.sessionId))
    }

    @Test
    fun rewarded30sItemPurchaseStrictlyBlocksSkippingAndAwardsOnceAt30s() {
        var nowMs = 5_000L
        val sm = AdSessionStateMachine { nowMs }
        val target = AdRewardTarget.UnlockCosmetic(
            carId = SupercarId.PORSCHE_911_GT3_RS,
            category = CosmeticCategory.WHEELS,
            itemId = CosmeticCatalog.wheelItemId(WheelStyle.TURBINE_AERO),
            requiredSeconds = 30
        )

        val snap = sm.startSession(AdPlacementType.REWARDED_PURCHASE_30S, target)
        repeat(29) {
            nowMs += 1_000L
            val s = sm.tick()!!
            assertFalse(s.canSkip)
            assertFalse(sm.trySkip())
            assertNull(sm.claimReward(snap.sessionId))
        }

        nowMs += 1_000L
        val done = sm.tick()!!
        assertEquals(AdSessionStatus.COMPLETED, done.status)
        assertTrue(done.canClaimReward)
        assertFalse(sm.trySkip())
        assertEquals(target, sm.claimReward(snap.sessionId))
        assertNull(sm.claimReward(snap.sessionId))
    }

    @Test
    fun rewarded60sPremiumPurchaseRequiresFull60Seconds() {
        var nowMs = 10_000L
        val sm = AdSessionStateMachine { nowMs }
        val target = AdRewardTarget.UnlockSupercar(carId = SupercarId.BUGATTI_CHIRON_SS, requiredSeconds = 60)

        val snap = sm.startSession(AdPlacementType.REWARDED_PURCHASE_60S, target)
        repeat(59) {
            nowMs += 1_000L
            val s = sm.tick()!!
            assertFalse(s.canSkip)
            assertFalse(sm.trySkip())
            assertNull(sm.claimReward(snap.sessionId))
        }

        nowMs += 1_000L
        val done = sm.tick()!!
        assertEquals(AdSessionStatus.COMPLETED, done.status)
        assertEquals(target, sm.claimReward(snap.sessionId))
    }

    @Test
    fun monotonicTickClampsClockJumpsAndFreezesWhilePaused() {
        var nowMs = 2_000L
        val sm = AdSessionStateMachine { nowMs }
        val target = AdRewardTarget.UnlockCosmetic(
            carId = SupercarId.KOENIGSEGG_JESKO,
            category = CosmeticCategory.DIFFUSER,
            itemId = CosmeticCatalog.diffuserItemId(DiffuserStyle.HYPER_PLASMA_DIFFUSER),
            requiredSeconds = 60
        )
        val snap = sm.startSession(AdPlacementType.REWARDED_PURCHASE_60S, target)

        // Single huge 120s jump is clamped to <= 1500ms per tick
        nowMs += 120_000L
        val afterJump = sm.tick()!!
        assertEquals(1_500L, afterJump.watchedMs)
        assertNull(sm.claimReward(snap.sessionId))

        // Pause freezes progress regardless of wall-clock/mono time spent paused
        val paused = sm.pause()!!
        assertEquals(AdSessionStatus.PAUSED, paused.status)
        val watchedBeforePause = paused.watchedMs

        nowMs += 45_000L
        val stillPaused = sm.tick()!!
        assertEquals(AdSessionStatus.PAUSED, stillPaused.status)
        assertEquals(watchedBeforePause, stillPaused.watchedMs)

        val resumed = sm.resume()!!
        assertEquals(AdSessionStatus.PLAYING, resumed.status)
        assertEquals(watchedBeforePause, resumed.watchedMs)
    }

    @Test
    fun abandonConfirmationForfeitsRewardCleanly() {
        var nowMs = 1_000L
        val sm = AdSessionStateMachine { nowMs }
        val target = AdRewardTarget.UnlockCosmetic(
            carId = SupercarId.LAMBORGHINI_HURACAN,
            category = CosmeticCategory.LIGHTS,
            itemId = CosmeticCatalog.lightItemId(LightKitStyle.HYPER_VIOLET),
            requiredSeconds = 60
        )
        val snap = sm.startSession(AdPlacementType.REWARDED_PURCHASE_60S, target)
        nowMs += 1_000L
        sm.tick()

        val confirmShown = sm.requestAbandon()!!
        assertTrue(confirmShown.showForfeitConfirm)

        val cancelled = sm.cancelAbandon()!!
        assertFalse(cancelled.showForfeitConfirm)

        sm.requestAbandon()
        val abandoned = sm.confirmAbandon()!!
        assertEquals(AdSessionStatus.ABANDONED, abandoned.status)
        assertFalse(abandoned.showForfeitConfirm)
        assertNull(sm.claimReward(snap.sessionId))
    }

    @Test
    fun contextualAdapterEnforcesPrivacyNonPersonalizedAndCatalogTiers() {
        val adapter = ContextualPrivacyAdAdapter()
        assertTrue(adapter.privacyNonPersonalizedOnly)
        assertNotNull(adapter.nextCreative(AdPlacementType.POST_MISSION_INTERSTITIAL))

        assertEquals(CosmeticTier.FREE, CosmeticCatalog.tierForItem("paint_cyan"))
        assertEquals(CosmeticTier.STANDARD_30S, CosmeticCatalog.tierForItem("paint_sapphire"))
        assertEquals(CosmeticTier.PREMIUM_60S, CosmeticCatalog.tierForItem("paint_gold_24k"))
        assertEquals(30, CosmeticCatalog.requiredAdSecondsForItem(CosmeticCatalog.wheelItemId(WheelStyle.FORGED_GOLD_MESH)))
        assertEquals(60, CosmeticCatalog.requiredAdSecondsForItem(CosmeticCatalog.wheelItemId(WheelStyle.NEON_RING_CARBON)))
        assertEquals(30, CosmeticCatalog.requiredAdSecondsForItem(CosmeticCatalog.diffuserItemId(DiffuserStyle.STREET_DIFFUSER)))
        assertEquals(60, CosmeticCatalog.requiredAdSecondsForItem(CosmeticCatalog.diffuserItemId(DiffuserStyle.HYPER_PLASMA_DIFFUSER)))
        assertEquals(60, CosmeticCatalog.carAdUnlockTier(SupercarId.KOENIGSEGG_JESKO).requiredAdSeconds)
    }
}
