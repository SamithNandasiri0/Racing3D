using System;
using System.Diagnostics;
using UnityEngine;

namespace NitroApex.Ads
{
    /// <summary>
    /// Dual Ad Mediation Engine combining Google Mobile Ads (AdMob) + Unity Ads for higher fill rate and eCPM.
    /// Features:
    /// - Parallel warm-up and auto-reload of both SDKs.
    /// - Live ILRD eCPM auction with anti-fatigue rotation boost (+18% after 2 consecutive same-network impressions).
    /// - Instant failover to the alternate ready engine on no-fill or show error.
    /// - Dual-network Rewarded Pod chaining for 60s high-value car purchase ads when a single native video finishes &lt; 45s.
    /// </summary>
    public class DualAdMediationEngine : MonoBehaviour
    {
        public GoogleAdMobService googleAds;
        public UnityAdsService unityAds;

        public AdEngineProvider LastServedProvider { get; private set; } = AdEngineProvider.NONE;
        public int ConsecutiveSameProvider { get; private set; }
        public int GoogleImpressions { get; private set; }
        public int UnityImpressions { get; private set; }
        public bool IsDualTestMode => GoogleAdMobService.IsTestMode && UnityAdsService.IsTestMode;

        public void InitializeEngines(GoogleAdMobService google, UnityAdsService unity)
        {
            googleAds = google;
            unityAds = unity;
            googleAds?.InitializeService(true);
            unityAds?.InitializeTestMode();
        }

        /// <summary>
        /// Pure deterministic yield auction selecting the best ready ad engine between Google AdMob and Unity Ads.
        /// Applies a +18% diversity boost to the alternate network after 2 consecutive same-network impressions
        /// to prevent buyer fatigue and maximize competing first-look eCPMs.
        /// </summary>
        public static AdEngineProvider ChooseOptimalEngine(
            bool googleReady,
            double googleEcpmUsd,
            bool unityReady,
            double unityEcpmUsd,
            AdEngineProvider lastProvider,
            int consecutiveCount)
        {
            if (!googleReady && !unityReady) return AdEngineProvider.NONE;
            if (googleReady && !unityReady) return AdEngineProvider.GOOGLE_ADMOB;
            if (!googleReady && unityReady) return AdEngineProvider.UNITY_ADS;

            double gScore = googleEcpmUsd;
            double uScore = unityEcpmUsd;

            if (consecutiveCount >= 2)
            {
                if (lastProvider == AdEngineProvider.GOOGLE_ADMOB) uScore *= 1.18;
                else if (lastProvider == AdEngineProvider.UNITY_ADS) gScore *= 1.18;
            }

            return gScore >= uScore ? AdEngineProvider.GOOGLE_ADMOB : AdEngineProvider.UNITY_ADS;
        }

        public AdEngineProvider SelectWinnerFor(AdPlacementType placement)
        {
            bool gReady = googleAds != null && googleAds.IsSlotReady(placement);
            bool uReady = unityAds != null && unityAds.IsSlotReady(placement);
            double gEcpm = googleAds != null ? googleAds.ObservedEcpmUsd(placement) : 0.0;
            double uEcpm = unityAds != null ? unityAds.ObservedEcpmUsd(placement) : 0.0;

            var winner = ChooseOptimalEngine(gReady, gEcpm, uReady, uEcpm, LastServedProvider, ConsecutiveSameProvider);
            if (winner == AdEngineProvider.NONE)
            {
                // Alternate deterministic provider label when using Editor / Dev test overlay
                winner = LastServedProvider == AdEngineProvider.GOOGLE_ADMOB
                    ? AdEngineProvider.UNITY_ADS
                    : AdEngineProvider.GOOGLE_ADMOB;
            }
            return winner;
        }

        public bool TryShowMediated(AdPlacementType placement, Action<bool, AdEngineProvider> onFinished, out AdEngineProvider chosenProvider)
        {
            bool gReady = googleAds != null && googleAds.IsSlotReady(placement);
            bool uReady = unityAds != null && unityAds.IsSlotReady(placement);
            double gEcpm = googleAds != null ? googleAds.ObservedEcpmUsd(placement) : 0.0;
            double uEcpm = unityAds != null ? unityAds.ObservedEcpmUsd(placement) : 0.0;

            AdEngineProvider primary = ChooseOptimalEngine(gReady, gEcpm, uReady, uEcpm, LastServedProvider, ConsecutiveSameProvider);
            if (primary == AdEngineProvider.NONE)
            {
                chosenProvider = LastServedProvider == AdEngineProvider.GOOGLE_ADMOB
                    ? AdEngineProvider.UNITY_ADS
                    : AdEngineProvider.GOOGLE_ADMOB;
                return false;
            }

            chosenProvider = primary;
            AdEngineProvider secondary = primary == AdEngineProvider.GOOGLE_ADMOB
                ? AdEngineProvider.UNITY_ADS
                : AdEngineProvider.GOOGLE_ADMOB;

            Stopwatch podClock = Stopwatch.StartNew();

            if (TryShowOnProvider(primary, placement, ok =>
            {
                if (ok)
                {
                    RecordImpression(primary);
                    // For 60s high-value car purchase ads on live device, chain the secondary engine
                    // if the first video finished under 45s to fulfill the 60s pod & double ad revenue.
                    if (placement == AdPlacementType.REWARDED_PURCHASE_60S
                        && podClock.Elapsed.TotalSeconds < 45.0
                        && IsProviderReady(secondary, placement))
                    {
                        if (TryShowOnProvider(secondary, placement, ok2 =>
                        {
                            if (ok2) RecordImpression(secondary);
                            onFinished?.Invoke(true, primary);
                        }))
                        {
                            return;
                        }
                    }
                    onFinished?.Invoke(true, primary);
                }
                else
                {
                    // Instant failover to secondary network if primary failed to show
                    if (TryShowOnProvider(secondary, placement, ok2 =>
                    {
                        if (ok2) RecordImpression(secondary);
                        onFinished?.Invoke(ok2, secondary);
                    }))
                    {
                        return;
                    }
                    onFinished?.Invoke(false, primary);
                }
            }))
            {
                return true;
            }

            // Primary wasn't actually showable (e.g., Editor); try secondary
            if (TryShowOnProvider(secondary, placement, ok2 =>
            {
                if (ok2) RecordImpression(secondary);
                onFinished?.Invoke(ok2, secondary);
            }))
            {
                chosenProvider = secondary;
                return true;
            }

            return false;
        }

        public void RecordImpression(AdEngineProvider provider)
        {
            if (provider != AdEngineProvider.GOOGLE_ADMOB && provider != AdEngineProvider.UNITY_ADS) return;
            if (provider == LastServedProvider) ConsecutiveSameProvider++;
            else
            {
                LastServedProvider = provider;
                ConsecutiveSameProvider = 1;
            }
            if (provider == AdEngineProvider.GOOGLE_ADMOB) GoogleImpressions++;
            else UnityImpressions++;
        }

        private bool IsProviderReady(AdEngineProvider provider, AdPlacementType placement)
        {
            if (provider == AdEngineProvider.GOOGLE_ADMOB) return googleAds != null && googleAds.IsSlotReady(placement);
            if (provider == AdEngineProvider.UNITY_ADS) return unityAds != null && unityAds.IsSlotReady(placement);
            return false;
        }

        private bool TryShowOnProvider(AdEngineProvider provider, AdPlacementType placement, Action<bool> onDone)
        {
            if (provider == AdEngineProvider.GOOGLE_ADMOB)
                return googleAds != null && googleAds.TryShowPlacement(placement, onDone);
            if (provider == AdEngineProvider.UNITY_ADS)
                return unityAds != null && unityAds.TryShowPlacement(placement, onDone);
            return false;
        }

        public static string DisplayLabel(AdEngineProvider provider)
        {
            switch (provider)
            {
                case AdEngineProvider.GOOGLE_ADMOB: return "GOOGLE ADMOB";
                case AdEngineProvider.UNITY_ADS: return "UNITY ADS";
                default: return "SPONSOR";
            }
        }
    }
}
