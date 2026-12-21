using NUnit.Framework;
using NitroApex.Ads;
using NitroApex.Core;
using NitroApex.Security;

namespace NitroApex.Tests
{
    public class NitroApexCoreTests
    {
        [Test]
        public void PostMissionAd_Enforces10sSkipLock_AndClaimsOnce()
        {
            long now = 1000;
            var sm = new AdSessionStateMachine(() => now);
            var s = sm.StartSession(AdPlacementType.POST_MISSION_INTERSTITIAL, AdRewardTarget.PostMission(), new AdCreativeMeta());
            Assert.IsFalse(s.canSkip);
            Assert.IsFalse(sm.TrySkip());

            for (int i = 0; i < 9; i++)
            {
                now += 1000;
                Assert.IsFalse(sm.Tick().canSkip);
            }
            now += 1000;
            var skippable = sm.Tick();
            Assert.IsTrue(skippable.canSkip);
            Assert.IsTrue(sm.TrySkip());
        }

        [Test]
        public void RewardedAds_BlockSkip_AndRequireFull30sOr60s()
        {
            long now = 0;
            var sm = new AdSessionStateMachine(() => now);
            var s30 = sm.StartSession(AdPlacementType.REWARDED_PURCHASE_30S, AdRewardTarget.UpgradeCarStat(SupercarId.NISSAN_370Z_NISMO, 0, 30), new AdCreativeMeta());
            for (int i = 0; i < 29; i++)
            {
                now += 1000;
                var st = sm.Tick();
                Assert.IsFalse(st.canSkip);
                Assert.IsFalse(sm.TrySkip());
                Assert.IsNull(sm.ClaimReward(s30.sessionId));
            }
            now += 1000;
            Assert.IsTrue(sm.Tick().canClaimReward);
            var claimed30 = sm.ClaimReward(s30.sessionId);
            Assert.IsNotNull(claimed30);
            Assert.IsTrue(claimed30.isCarUpgrade);
            Assert.IsNull(sm.ClaimReward(s30.sessionId)); // replay rejected

            var s60 = sm.StartSession(AdPlacementType.REWARDED_PURCHASE_60S, AdRewardTarget.UnlockSupercar(SupercarId.KOENIGSEGG_JESKO, 60), new AdCreativeMeta());
            for (int i = 0; i < 59; i++)
            {
                now += 1000;
                Assert.IsFalse(sm.Tick().canSkip);
                Assert.IsNull(sm.ClaimReward(s60.sessionId));
            }
            now += 1000;
            Assert.IsTrue(sm.Tick().canClaimReward);
            Assert.IsNotNull(sm.ClaimReward(s60.sessionId));
        }

        [Test]
        public void AdStateMachine_ClampsClockJumps_AndFreezesWhenPaused()
        {
            long now = 0;
            var sm = new AdSessionStateMachine(() => now);
            sm.StartSession(AdPlacementType.REWARDED_PURCHASE_60S, AdRewardTarget.UnlockSupercar(SupercarId.BUGATTI_CHIRON_SS, 60), new AdCreativeMeta());
            now += 120000;
            Assert.AreEqual(1500, sm.Tick().watchedMs);
            var paused = sm.Pause();
            now += 40000;
            Assert.AreEqual(paused.watchedMs, sm.Tick().watchedMs);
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
            Assert.IsTrue(def.IsCarUnlocked(SupercarId.NISSAN_370Z_NISMO));
            Assert.IsFalse(def.IsCarUnlocked(SupercarId.KOENIGSEGG_JESKO));

            var dirty = new PlayerProfile { badge = "!!bad!!", credits = -100, completedMissions = -5, selectedCarId = SupercarId.KOENIGSEGG_JESKO };
            dirty.carAdProgress.Add(new CarAdProgressEntry { carId = SupercarId.TOYOTA_GR_SUPRA.ToString(), watchedCount = 999 });
            var clean = SecurityVault.SanitizeProfileInvariants(dirty);
            Assert.AreEqual(0, clean.credits);
            Assert.AreEqual(SupercarId.NISSAN_370Z_NISMO, clean.selectedCarId);
            Assert.AreEqual(SupercarCatalog.Get(SupercarId.TOYOTA_GR_SUPRA).unlockAdCount, clean.GetCarAdsWatched(SupercarId.TOYOTA_GR_SUPRA));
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
        public void Roster_Has16CarsIn4Classes_With1StarterAndScaledAds()
        {
            Assert.AreEqual(16, SupercarCatalog.AllCars.Length);
            Assert.AreEqual(4, SupercarCatalog.AllClasses.Length);
            Assert.AreEqual(1, SupercarCatalog.StarterUnlocked.Length);

            int prevPrice = -1;
            int prevTotalAdSec = -1;
            foreach (CarClass cls in SupercarCatalog.AllClasses)
            {
                var list = SupercarCatalog.GetByClass(cls);
                Assert.AreEqual(4, list.Count);
                foreach (var c in list)
                {
                    Assert.Greater(c.unlockPrice, prevPrice);
                    prevPrice = c.unlockPrice;
                    int totalAdSec = c.unlockAdCount * c.unlockAdDurationSec;
                    Assert.Greater(totalAdSec, prevTotalAdSec);
                    prevTotalAdSec = totalAdSec;
                    if (c.unlockPrice > 0)
                        Assert.IsTrue(c.unlockAdDurationSec == 30 || c.unlockAdDurationSec == 60);
                }
            }

            Assert.AreEqual(30, EconomyMath.UpgradeAdDurationSec(CarClass.D, 0));
            Assert.AreEqual(60, EconomyMath.UpgradeAdDurationSec(CarClass.D, 4));
            Assert.AreEqual(30, EconomyMath.UpgradeAdDurationSec(CarClass.A, 1));
            Assert.AreEqual(60, EconomyMath.UpgradeAdDurationSec(CarClass.A, 2));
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
