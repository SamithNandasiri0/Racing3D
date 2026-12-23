using NUnit.Framework;
using NitroApex.Ads;
using NitroApex.Core;
using NitroApex.Security;

namespace NitroApex.Tests
{
    public class NitroApexCoreTests
    {
        [Test]
        public void PostMissionAd_Enforces10sMustWatch_ThenAllowsSkip()
        {
            long now = 1000;
            var sm = new AdSessionStateMachine(() => now);
            var s = sm.StartSession(
                AdPlacementType.POST_MISSION_INTERSTITIAL,
                AdRewardTarget.PostMission(),
                new AdCreativeMeta { code = "TEST", provider = AdEngineProvider.GOOGLE_ADMOB });

            Assert.AreEqual(AdEngineProvider.GOOGLE_ADMOB, s.provider);
            Assert.IsFalse(s.canSkip);
            Assert.IsFalse(sm.TrySkip());

            for (int i = 0; i < 9; i++)
            {
                now += 1000;
                var tick = sm.Tick();
                Assert.IsFalse(tick.canSkip);
                Assert.IsFalse(sm.TrySkip());
            }

            now += 1000;
            var skippable = sm.Tick();
            Assert.IsTrue(skippable.canSkip);
            Assert.IsTrue(sm.TrySkip());
        }

        [Test]
        public void UpgradeAd_Enforces30sMustWatch_ThenSkipAndClaimSingleUpgrade()
        {
            long now = 0;
            var sm = new AdSessionStateMachine(() => now);
            var s30 = sm.StartSession(
                AdPlacementType.REWARDED_PURCHASE_30S,
                AdRewardTarget.UpgradeCarStat(SupercarId.VEKTOR_88_GT, 0, 30),
                new AdCreativeMeta { code = "UPG", provider = AdEngineProvider.UNITY_ADS });

            Assert.AreEqual(AdEngineProvider.UNITY_ADS, s30.provider);
            for (int i = 0; i < 29; i++)
            {
                now += 1000;
                var st = sm.Tick();
                Assert.IsFalse(st.canSkip, $"Should block skip at {i + 1}s");
                Assert.IsFalse(st.canClaimReward, $"Should block claim at {i + 1}s");
                Assert.IsFalse(sm.TrySkip());
                Assert.IsNull(sm.ClaimReward(s30.sessionId));
            }

            now += 1000;
            var ready = sm.Tick();
            Assert.IsTrue(ready.canSkip, "Must allow skip after 30s");
            Assert.IsTrue(ready.canClaimReward, "Must allow claim after 30s");
            var claimed = sm.ClaimReward(s30.sessionId);
            Assert.IsNotNull(claimed);
            Assert.IsTrue(claimed.isCarUpgrade);
            Assert.AreEqual(0, claimed.upgradeStatIndex);
            Assert.IsNull(sm.ClaimReward(s30.sessionId), "Replay claim must be rejected");
        }

        [Test]
        public void BuyCarAd_Enforces60sMustWatch_ThenSkipAndClaim()
        {
            long now = 0;
            var sm = new AdSessionStateMachine(() => now);
            var s60 = sm.StartSession(
                AdPlacementType.REWARDED_PURCHASE_60S,
                AdRewardTarget.UnlockSupercar(SupercarId.APEX_LMH_01, 60),
                new AdCreativeMeta { code = "BUY", provider = AdEngineProvider.GOOGLE_ADMOB });

            for (int i = 0; i < 59; i++)
            {
                now += 1000;
                var st = sm.Tick();
                Assert.IsFalse(st.canSkip, $"Should block skip at {i + 1}s");
                Assert.IsFalse(st.canClaimReward, $"Should block claim at {i + 1}s");
                Assert.IsFalse(sm.TrySkip());
                Assert.IsNull(sm.ClaimReward(s60.sessionId));
            }

            now += 1000;
            var ready = sm.Tick();
            Assert.IsTrue(ready.canSkip, "Must allow skip after 60s");
            Assert.IsTrue(ready.canClaimReward, "Must allow claim after 60s");
            var claimed = sm.ClaimReward(s60.sessionId);
            Assert.IsNotNull(claimed);
            Assert.IsTrue(claimed.isSupercarUnlock);
            Assert.AreEqual(SupercarId.APEX_LMH_01, claimed.carId);
            Assert.IsNull(sm.ClaimReward(s60.sessionId));
        }

        [Test]
        public void AdStateMachine_ClampsClockJumps_FreezesWhenPaused_AndConfirmsAbandon()
        {
            long now = 0;
            var sm = new AdSessionStateMachine(() => now);
            sm.StartSession(AdPlacementType.REWARDED_PURCHASE_60S, AdRewardTarget.UnlockSupercar(SupercarId.HYPERION_EV_X, 60), new AdCreativeMeta());
            now += 120000;
            Assert.AreEqual(1500, sm.Tick().watchedMs);
            var paused = sm.Pause();
            now += 40000;
            Assert.AreEqual(paused.watchedMs, sm.Tick().watchedMs);

            var forfeit = sm.RequestAbandon();
            Assert.IsTrue(forfeit.showForfeitConfirm);
            var abandoned = sm.ConfirmAbandon();
            Assert.AreEqual(AdSessionStatus.ABANDONED, abandoned.status);
            Assert.IsNull(sm.ClaimReward(abandoned.sessionId));
        }

        [Test]
        public void DualAdMediationEngine_SelectsHighestEcpm_FailsOver_AndRotates()
        {
            // Higher eCPM wins when both ready
            Assert.AreEqual(
                AdEngineProvider.GOOGLE_ADMOB,
                DualAdMediationEngine.ChooseOptimalEngine(true, 13.50, true, 11.80, AdEngineProvider.NONE, 0));
            Assert.AreEqual(
                AdEngineProvider.UNITY_ADS,
                DualAdMediationEngine.ChooseOptimalEngine(true, 9.00, true, 12.20, AdEngineProvider.NONE, 0));

            // Instant failover when primary not ready
            Assert.AreEqual(
                AdEngineProvider.UNITY_ADS,
                DualAdMediationEngine.ChooseOptimalEngine(false, 20.00, true, 8.00, AdEngineProvider.NONE, 0));
            Assert.AreEqual(
                AdEngineProvider.GOOGLE_ADMOB,
                DualAdMediationEngine.ChooseOptimalEngine(true, 4.00, false, 20.00, AdEngineProvider.NONE, 0));
            Assert.AreEqual(
                AdEngineProvider.NONE,
                DualAdMediationEngine.ChooseOptimalEngine(false, 10.00, false, 10.00, AdEngineProvider.NONE, 0));

            // +18% anti-fatigue boost switches to Unity after 2 consecutive Google impressions (11.80 * 1.18 = 13.92 > 13.50)
            Assert.AreEqual(
                AdEngineProvider.UNITY_ADS,
                DualAdMediationEngine.ChooseOptimalEngine(true, 13.50, true, 11.80, AdEngineProvider.GOOGLE_ADMOB, 2));
        }

        [Test]
        public void SecurityVault_EncryptsRejectsTamper_AndClampsAdProgress()
        {
            var vault = new SecurityVault("com.nitroapex.test");
            const string json = "{\"badge\":\"APEX\",\"credits\":1200}";
            string enc = vault.Encrypt(json);
            Assert.IsTrue(vault.IsEncryptedPayload(enc));
            Assert.AreEqual(json, vault.DecryptOrMigrate(enc));
            string tampered = enc.Substring(0, enc.Length - 1) + (enc[enc.Length - 1] == 'A' ? 'B' : 'A');
            Assert.IsNull(vault.DecryptOrMigrate(tampered));

            var def = SecurityVault.CreateDefaultProfile();
            Assert.AreEqual(500, def.credits);
            Assert.AreEqual(1, def.unlockedCars.Count);
            Assert.IsTrue(def.IsCarUnlocked(SupercarId.VEKTOR_88_GT));
            Assert.IsFalse(def.IsCarUnlocked(SupercarId.APEX_LMH_01));

            var dirty = new PlayerProfile { badge = "!!bad!!", credits = -100, completedMissions = -5, selectedCarId = SupercarId.APEX_LMH_01 };
            dirty.carAdProgress.Add(new CarAdProgressEntry { carId = SupercarId.APEX_LMH_01.ToString(), watchedCount = 999 });
            var clean = SecurityVault.SanitizeProfileInvariants(dirty);
            Assert.AreEqual(0, clean.credits);
            Assert.AreEqual(SupercarId.VEKTOR_88_GT, clean.selectedCarId);
            Assert.AreEqual(5, clean.GetCarAdsWatched(SupercarId.APEX_LMH_01));
        }

        [Test]
        public void NetworkAndPatchManager_EnforceTlsAnd60DayCadence()
        {
            Assert.AreEqual("NitroApex3D/1.0", NetworkSecurityValidator.PrivacyUserAgent);
            Assert.IsNull(NetworkSecurityValidator.SanitizeServerUrl("http://evil.example:8080", false));
            Assert.AreEqual("https://race.nitroapex.example", NetworkSecurityValidator.SanitizeServerUrl("https://race.nitroapex.example/", false));
            Assert.IsTrue(NetworkSecurityValidator.IsPrivateLanIpv4("192.168.1.44"));
            Assert.IsFalse(NetworkSecurityValidator.IsPrivateLanIpv4("8.8.8.8"));

            var mgr = new SecurityPatchManager("2026.12.1");
            var eval = mgr.Evaluate(new SecurityPatchInfo { securityPatchLevel = "2027.02.1", minSupportedPatchLevel = "2026.12.1", forceUpdate = true });
            Assert.IsTrue(eval.updateRecommended);
            Assert.IsFalse(eval.updateRequired);
        }

        [Test]
        public void Roster_Has16Cars_1Starter_1Or2AdsRegular_5AdsBestCar_30sUpgrades()
        {
            Assert.AreEqual(16, SupercarCatalog.AllCars.Length);
            Assert.AreEqual(4, SupercarCatalog.AllClasses.Length);
            Assert.AreEqual(1, SupercarCatalog.StarterUnlocked.Length);

            var best = SupercarCatalog.GetBestAndMostExpensiveCar();
            Assert.AreEqual(SupercarId.APEX_LMH_01, best.id);
            Assert.AreEqual(5, best.unlockAdCount);
            Assert.AreEqual(60, best.unlockAdDurationSec);

            int bestRank = best.PerformanceRank(new CarUpgradeState());
            int prevPrice = -1;
            foreach (CarClass cls in SupercarCatalog.AllClasses)
            {
                var list = SupercarCatalog.GetByClass(cls);
                Assert.AreEqual(4, list.Count);
                foreach (var c in list)
                {
                    Assert.Greater(c.unlockPrice, prevPrice);
                    prevPrice = c.unlockPrice;
                    Assert.IsFalse(string.IsNullOrEmpty(c.glbSlug), $"Missing glbSlug for {c.id}");

                    if (c.id == SupercarId.VEKTOR_88_GT)
                    {
                        Assert.AreEqual(0, c.unlockAdCount);
                        Assert.AreEqual(0, c.unlockAdDurationSec);
                    }
                    else if (c.id == best.id)
                    {
                        Assert.AreEqual(5, c.unlockAdCount);
                        Assert.AreEqual(60, c.unlockAdDurationSec);
                    }
                    else
                    {
                        Assert.IsTrue(c.unlockAdCount == 1 || c.unlockAdCount == 2,
                            $"Car {c.id} must require 1 or 2 ads, got {c.unlockAdCount}");
                        Assert.AreEqual(60, c.unlockAdDurationSec,
                            $"Car {c.id} must use 60s ad duration");
                        Assert.LessOrEqual(c.PerformanceRank(new CarUpgradeState()), bestRank);
                    }
                }

                // Every upgrade level (0..4) in every class strictly uses 30s single ad
                for (int lv = 0; lv < 5; lv++)
                    Assert.AreEqual(30, EconomyMath.UpgradeAdDurationSec(cls, lv));
            }

            Assert.IsTrue(GoogleAdMobService.IsTestMode);
            Assert.IsTrue(UnityAdsService.IsTestMode);
        }

        [Test]
        public void ZeroThirdPartyTrademarks_InCarCatalog()
        {
            string[] forbidden =
            {
                "nissan", "toyota", "supra", "porsche", "audi", "amg", "lamborghini", "huracan",
                "revuelto", "ferrari", "mclaren", "aston", "valkyrie", "bugatti", "chiron",
                "koenigsegg", "jesko", "asphalt", "370z", "gt-r", "gt3", "718", "296", "765lt", "sf90"
            };
            foreach (var c in SupercarCatalog.AllCars)
            {
                string combined = $"{c.id} {c.shortCode} {c.displayName}".ToLowerInvariant();
                foreach (var bad in forbidden)
                    Assert.IsFalse(combined.Contains(bad), $"Trademark token '{bad}' found in car '{c.id}' ({c.displayName})");
            }
        }

        [Test]
        public void CatalogsAndTrackSplines_AreValid()
        {
            Assert.AreEqual(6, TrackCatalog.AllTracks.Count);
            Assert.AreEqual(30, CosmeticCatalog.RequiredAdSecondsForItem(CosmeticCatalog.WheelItemId(WheelStyle.TURBINE_AERO)));
            Assert.AreEqual(60, CosmeticCatalog.RequiredAdSecondsForItem(CosmeticCatalog.DiffuserItemId(DiffuserStyle.HYPER_PLASMA_DIFFUSER)));

            var spline = new TrackSpline(TrackCatalog.Get(TrackId.TOKYO_NEON));
            Assert.Greater(spline.TotalLength, 500f);
            var frame = spline.Evaluate(spline.TotalLength * 0.5f);
            Assert.Greater(frame.up.y, 0.5f);
        }
    }
}
