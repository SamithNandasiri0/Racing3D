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
            var s30 = sm.StartSession(AdPlacementType.REWARDED_PURCHASE_30S, AdRewardTarget.UnlockCosmetic(SupercarId.NISSAN_GTR_NISMO, CosmeticCategory.WHEELS, "wheel_turbine_aero", 30), new AdCreativeMeta());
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
            Assert.IsNotNull(sm.ClaimReward(s30.sessionId));
            Assert.IsNull(sm.ClaimReward(s30.sessionId)); // replay rejected

            var s60 = sm.StartSession(AdPlacementType.REWARDED_PURCHASE_60S, AdRewardTarget.UnlockSupercar(SupercarId.KOENIGSEGG_JESKO), new AdCreativeMeta());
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
            sm.StartSession(AdPlacementType.REWARDED_PURCHASE_60S, AdRewardTarget.UnlockSupercar(SupercarId.BUGATTI_CHIRON_SS), new AdCreativeMeta());
            now += 120000;
            Assert.AreEqual(1500, sm.Tick().watchedMs);
            var paused = sm.Pause();
            now += 40000;
            Assert.AreEqual(paused.watchedMs, sm.Tick().watchedMs);
        }

        [Test]
        public void SecurityVault_EncryptsRejectsTamper_AndSanitizes()
        {
            var vault = new SecurityVault("com.nitroapex.test");
            const string json = "{\"badge\":\"APEX\",\"credits\":1200}";
            string enc = vault.Encrypt(json);
            Assert.IsTrue(vault.IsEncryptedPayload(enc));
            Assert.AreEqual(json, vault.DecryptOrMigrate(enc));
            string tampered = enc.Substring(0, enc.Length - 1) + (enc[enc.Length - 1] == 'A' ? 'B' : 'A');
            Assert.IsNull(vault.DecryptOrMigrate(tampered));

            Assert.AreEqual("APEX", SecurityVault.SanitizeBadge("   "));
            Assert.AreEqual("PRO_99", SecurityVault.SanitizeBadge("pro_99<>!!"));

            var dirty = new PlayerProfile { badge = "!!bad!!", credits = -100, completedMissions = -5 };
            var clean = SecurityVault.SanitizeProfileInvariants(dirty);
            Assert.AreEqual(0, clean.credits);
            Assert.AreEqual(0, clean.completedMissions);
            Assert.IsTrue(clean.IsCarUnlocked(SupercarId.NISSAN_GTR_NISMO));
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
        public void CatalogsAndTrackSplines_AreValid()
        {
            Assert.AreEqual(8, SupercarCatalog.AllCars.Length);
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
