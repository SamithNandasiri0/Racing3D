using System;
using UnityEngine;
using UnityEngine.Advertisements;

namespace NitroApex.Ads
{
    /// <summary>
    /// Official Unity Ads SDK (com.unity.ads 4.22.0) integration configured strictly in
    /// development test mode (testMode = true) with non-personalized privacy metadata set
    /// BEFORE Advertisement.Initialize. Never sends device identifiers or behavioral tracking.
    /// </summary>
    public class UnityAdsService : MonoBehaviour, IUnityAdsInitializationListener, IUnityAdsLoadListener, IUnityAdsShowListener
    {
        public const string AndroidGameId = "5724981";
        public const string IosGameId = "5724980";
        public const string InterstitialPlacementId = "Interstitial_Android";
        public const string RewardedPlacementId = "Rewarded_Android";

        public static UnityAdsService Instance { get; private set; }
        public static bool IsTestMode { get; private set; } = true;
        public static bool IsInitialized => Advertisement.isInitialized;

        public bool InterstitialLoaded { get; private set; }
        public bool RewardedLoaded { get; private set; }
        public string LastStatus { get; private set; } = "UNINITIALIZED";

        private Action<bool> _activeShowCallback;
        private bool _initRequested;

        public void InitializeTestMode()
        {
            if (_initRequested) return;
            _initRequested = true;
            Instance = this;
            IsTestMode = true;

            // Enforce strict non-personalized / zero-tracking privacy metadata BEFORE Initialize
            var gdpr = new MetaData("gdpr");
            gdpr.Set("consent", "false");
            Advertisement.SetMetaData(gdpr);

            var privacy = new MetaData("privacy");
            privacy.Set("consent", "false");
            Advertisement.SetMetaData(privacy);

            var nonBehavioral = new MetaData("privacy");
            nonBehavioral.Set("mode", "mixed");
            Advertisement.SetMetaData(nonBehavioral);

            var userMeta = new MetaData("user");
            userMeta.Set("nonbehavioral", "true");
            Advertisement.SetMetaData(userMeta);

#if UNITY_IOS
            string gameId = IosGameId;
#else
            string gameId = AndroidGameId;
#endif
            LastStatus = "INITIALIZING";
            try
            {
                Advertisement.Initialize(gameId, true, this);
            }
            catch (Exception ex)
            {
                LastStatus = "INIT_FALLBACK: " + ex.Message;
                Debug.LogWarning("[UnityAdsService] Init warning (falling back to local test overlay): " + ex.Message);
            }
        }

        public void PreloadAll()
        {
            if (!Advertisement.isInitialized) return;
            try
            {
                Advertisement.Load(InterstitialPlacementId, this);
                Advertisement.Load(RewardedPlacementId, this);
            }
            catch (Exception ex)
            {
                Debug.LogWarning("[UnityAdsService] Preload warning: " + ex.Message);
            }
        }

        public bool TryShowPlacement(AdPlacementType placement, Action<bool> onDone)
        {
            string pid = placement == AdPlacementType.POST_MISSION_INTERSTITIAL
                ? InterstitialPlacementId
                : RewardedPlacementId;
            bool loaded = placement == AdPlacementType.POST_MISSION_INTERSTITIAL
                ? InterstitialLoaded
                : RewardedLoaded;

            // In headless Editor/automated tests without native ad fill, caller falls back to AdSessionStateMachine overlay
            if (!Advertisement.isInitialized || !loaded || Application.isBatchMode)
                return false;

            _activeShowCallback = onDone;
            try
            {
                Advertisement.Show(pid, this);
                if (placement == AdPlacementType.POST_MISSION_INTERSTITIAL) InterstitialLoaded = false;
                else RewardedLoaded = false;
                return true;
            }
            catch (Exception ex)
            {
                Debug.LogWarning("[UnityAdsService] Show fallback: " + ex.Message);
                _activeShowCallback = null;
                return false;
            }
        }

        public void OnInitializationComplete()
        {
            LastStatus = "INITIALIZED_TEST_MODE";
            Debug.Log("[UnityAdsService] Unity Ads initialized (testMode=true, non-personalized=true).");
            PreloadAll();
        }

        public void OnInitializationFailed(UnityAdsInitializationError error, string message)
        {
            LastStatus = $"INIT_FAILED:{error}";
            Debug.LogWarning($"[UnityAdsService] Init failed ({error}): {message}");
        }

        public void OnUnityAdsAdLoaded(string placementId)
        {
            if (placementId == InterstitialPlacementId) InterstitialLoaded = true;
            if (placementId == RewardedPlacementId) RewardedLoaded = true;
            LastStatus = "LOADED:" + placementId;
        }

        public void OnUnityAdsFailedToLoad(string placementId, UnityAdsLoadError error, string message)
        {
            if (placementId == InterstitialPlacementId) InterstitialLoaded = false;
            if (placementId == RewardedPlacementId) RewardedLoaded = false;
            LastStatus = $"LOAD_FAILED:{placementId}";
        }

        public void OnUnityAdsShowFailure(string placementId, UnityAdsShowError error, string message)
        {
            var cb = _activeShowCallback;
            _activeShowCallback = null;
            cb?.Invoke(false);
            PreloadAll();
        }

        public void OnUnityAdsShowStart(string placementId)
        {
            LastStatus = "SHOWING:" + placementId;
        }

        public void OnUnityAdsShowClick(string placementId)
        {
        }

        public void OnUnityAdsShowComplete(string placementId, UnityAdsShowCompletionState showCompletionState)
        {
            bool completed = showCompletionState == UnityAdsShowCompletionState.COMPLETED
                || (placementId == InterstitialPlacementId && showCompletionState == UnityAdsShowCompletionState.SKIPPED);
            var cb = _activeShowCallback;
            _activeShowCallback = null;
            cb?.Invoke(completed);
            PreloadAll();
        }
    }
}
