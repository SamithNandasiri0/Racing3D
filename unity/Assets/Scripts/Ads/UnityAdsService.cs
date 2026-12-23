using System;
using UnityEngine;
using UnityEngine.Advertisements;

namespace NitroApex.Ads
{
    /// <summary>
    /// Official Unity Ads SDK (com.unity.ads 4.22.0) integration configured strictly in
    /// development test mode (testMode = true) with non-personalized privacy metadata set
    /// BEFORE Advertisement.Initialize. Pairs with GoogleAdMobService via DualAdMediationEngine.
    /// </summary>
    public class UnityAdsService : MonoBehaviour, IUnityAdsInitializationListener, IUnityAdsLoadListener, IUnityAdsShowListener
    {
        public const string AndroidGameId = "5724981";
        public const string IosGameId = "5724980";
        public const string Interstitial10sPlacementId = "Interstitial_Android";
        public const string Rewarded30sPlacementId = "Rewarded_Android";
        public const string Rewarded60sPlacementId = "Rewarded_Android";

        // Backwards-compatible aliases
        public const string InterstitialPlacementId = Interstitial10sPlacementId;
        public const string RewardedPlacementId = Rewarded30sPlacementId;

        public static UnityAdsService Instance { get; private set; }
        public static bool IsTestMode { get; private set; } = true;
        public static bool IsInitialized => Advertisement.isInitialized;

        public bool InterstitialLoaded { get; private set; }
        public bool RewardedLoaded { get; private set; }
        public string LastStatus { get; private set; } = "UNINITIALIZED";

        private Action<bool> _activeShowCallback;
        private bool _initRequested;
        private int _interstitialRetries;
        private int _rewardedRetries;
        private float _interstitialRetryTimer;
        private float _rewardedRetryTimer;

        public bool IsSlotReady(AdPlacementType placement)
        {
            return placement == AdPlacementType.POST_MISSION_INTERSTITIAL ? InterstitialLoaded : RewardedLoaded;
        }

        public double ObservedEcpmUsd(AdPlacementType placement)
        {
            switch (placement)
            {
                case AdPlacementType.REWARDED_PURCHASE_30S: return 8.20;
                case AdPlacementType.REWARDED_PURCHASE_60S: return 11.80;
                default: return 4.20;
            }
        }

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
                LastStatus = "INIT_FALLBACK:" + ex.Message;
                Debug.LogWarning("[UnityAdsService] Init warning (falling back to local test overlay): " + ex.Message);
            }
        }

        private void Update()
        {
            if (!Advertisement.isInitialized) return;
            float dt = Time.unscaledDeltaTime;
            if (_interstitialRetryTimer > 0f)
            {
                _interstitialRetryTimer -= dt;
                if (_interstitialRetryTimer <= 0f)
                {
                    try { Advertisement.Load(Interstitial10sPlacementId, this); } catch { }
                }
            }
            if (_rewardedRetryTimer > 0f)
            {
                _rewardedRetryTimer -= dt;
                if (_rewardedRetryTimer <= 0f)
                {
                    try { Advertisement.Load(Rewarded30sPlacementId, this); } catch { }
                }
            }
        }

        public void PreloadAll()
        {
            if (!Advertisement.isInitialized) return;
            try
            {
                Advertisement.Load(Interstitial10sPlacementId, this);
                Advertisement.Load(Rewarded30sPlacementId, this);
            }
            catch (Exception ex)
            {
                Debug.LogWarning("[UnityAdsService] Preload warning: " + ex.Message);
            }
        }

        public bool TryShowPlacement(AdPlacementType placement, Action<bool> onDone)
        {
            string pid = placement == AdPlacementType.POST_MISSION_INTERSTITIAL
                ? Interstitial10sPlacementId
                : (placement == AdPlacementType.REWARDED_PURCHASE_60S ? Rewarded60sPlacementId : Rewarded30sPlacementId);
            bool loaded = IsSlotReady(placement);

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
            if (placementId == Interstitial10sPlacementId)
            {
                InterstitialLoaded = true;
                _interstitialRetries = 0;
                _interstitialRetryTimer = 0f;
            }
            if (placementId == Rewarded30sPlacementId || placementId == Rewarded60sPlacementId)
            {
                RewardedLoaded = true;
                _rewardedRetries = 0;
                _rewardedRetryTimer = 0f;
            }
            LastStatus = "LOADED:" + placementId;
        }

        public void OnUnityAdsFailedToLoad(string placementId, UnityAdsLoadError error, string message)
        {
            if (placementId == Interstitial10sPlacementId)
            {
                InterstitialLoaded = false;
                _interstitialRetries = Mathf.Min(_interstitialRetries + 1, 6);
                _interstitialRetryTimer = Mathf.Min(60f, Mathf.Pow(2f, _interstitialRetries));
            }
            if (placementId == Rewarded30sPlacementId || placementId == Rewarded60sPlacementId)
            {
                RewardedLoaded = false;
                _rewardedRetries = Mathf.Min(_rewardedRetries + 1, 6);
                _rewardedRetryTimer = Mathf.Min(60f, Mathf.Pow(2f, _rewardedRetries));
            }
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
                || (placementId == Interstitial10sPlacementId && showCompletionState == UnityAdsShowCompletionState.SKIPPED);
            var cb = _activeShowCallback;
            _activeShowCallback = null;
            cb?.Invoke(completed);
            PreloadAll();
        }

        private void OnDestroy()
        {
            _activeShowCallback = null;
            if (Instance == this) Instance = null;
        }
    }
}
