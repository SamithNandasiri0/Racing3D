using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using UnityEngine;

namespace NitroApex.Ads
{
    /// <summary>
    /// Google Mobile Ads (AdMob) SDK 23.6.0 service via GoogleAdMobBridge JNI.
    /// Configured with official Google test IDs by default (replace before Play Store production release)
    /// and strict non-personalized (npa=1) privacy settings. Reports live ILRD eCPM values to DualAdMediationEngine.
    /// </summary>
    public class GoogleAdMobService : MonoBehaviour
    {
        // Official Google Mobile Ads Android test IDs — replace with your AdMob Dashboard IDs for release
        public const string AndroidAppId = "ca-app-pub-3940256099942544~3347511713";
        public const string Interstitial10sUnitId = "ca-app-pub-3940256099942544/1033173712";
        public const string Rewarded30sUpgradeUnitId = "ca-app-pub-3940256099942544/5224354917";
        public const string Rewarded60sBuyCarUnitId = "ca-app-pub-3940256099942544/5224354917";

        public const string SlotInterstitial10s = "interstitial_10s";
        public const string SlotRewarded30s = "rewarded_30s";
        public const string SlotRewarded60s = "rewarded_60s";

        public static bool IsTestMode { get; private set; } = true;
        public bool IsInitialized { get; private set; }
        public string LastStatus { get; private set; } = "UNINITIALIZED";

        private readonly Dictionary<string, bool> _slotLoaded = new Dictionary<string, bool>
        {
            { SlotInterstitial10s, false },
            { SlotRewarded30s, false },
            { SlotRewarded60s, false }
        };

        // Seeded baseline eCPM estimates (USD), dynamically updated by live OnPaidEvent ILRD callbacks
        private readonly Dictionary<string, double> _slotEcpmUsd = new Dictionary<string, double>
        {
            { SlotInterstitial10s, 4.80 },
            { SlotRewarded30s, 9.50 },
            { SlotRewarded60s, 13.50 }
        };

        private readonly Dictionary<string, int> _retryAttempts = new Dictionary<string, int>();
        private readonly Dictionary<string, float> _retryTimers = new Dictionary<string, float>();
        private readonly ConcurrentQueue<Action> _mainThreadQueue = new ConcurrentQueue<Action>();
        private readonly Dictionary<string, Action<bool>> _activeCallbacks = new Dictionary<string, Action<bool>>();
        private readonly List<string> _retryKeysBuffer = new List<string>(4);

        private bool _initRequested;
#if UNITY_ANDROID && !UNITY_EDITOR
        private AndroidJavaClass _bridgeClass;
        private AndroidJavaObject _activity;
        private GoogleAdCallbackProxy _callbackProxy;
#endif

        public void InitializeService(bool nonPersonalizedOnly = true)
        {
            if (_initRequested) return;
            _initRequested = true;
            IsTestMode = AndroidAppId.StartsWith("ca-app-pub-3940256099942544", StringComparison.Ordinal);

#if UNITY_ANDROID && !UNITY_EDITOR
            try
            {
                using (var unityPlayer = new AndroidJavaClass("com.unity3d.player.UnityPlayer"))
                {
                    _activity = unityPlayer.GetStatic<AndroidJavaObject>("currentActivity");
                }
                _bridgeClass = new AndroidJavaClass("com.nitroapex.racing3d.ads.GoogleAdMobBridge");
                _callbackProxy = new GoogleAdCallbackProxy(this);
                LastStatus = "INITIALIZING";
                _bridgeClass.CallStatic("initialize", _activity, nonPersonalizedOnly, _callbackProxy);
            }
            catch (Exception ex)
            {
                LastStatus = "INIT_FALLBACK:" + ex.Message;
                Debug.LogWarning("[GoogleAdMobService] Bridge init warning: " + ex.Message);
            }
#else
            IsInitialized = true;
            LastStatus = "EDITOR_TEST_READY";
            _slotLoaded[SlotInterstitial10s] = true;
            _slotLoaded[SlotRewarded30s] = true;
            _slotLoaded[SlotRewarded60s] = true;
#endif
        }

        private void Update()
        {
            while (_mainThreadQueue.TryDequeue(out var act))
            {
                try { act?.Invoke(); } catch (Exception ex) { Debug.LogWarning("[GoogleAdMobService] Callback error: " + ex.Message); }
            }

            if (!IsInitialized || _retryTimers.Count == 0) return;
            float dt = Time.unscaledDeltaTime;
            _retryKeysBuffer.Clear();
            foreach (var kv in _retryTimers) _retryKeysBuffer.Add(kv.Key);
            for (int i = 0; i < _retryKeysBuffer.Count; i++)
            {
                string key = _retryKeysBuffer[i];
                float remaining = _retryTimers[key] - dt;
                if (remaining <= 0f)
                {
                    _retryTimers.Remove(key);
                    LoadSlot(key);
                }
                else
                {
                    _retryTimers[key] = remaining;
                }
            }
        }

        public static string SlotKeyFor(AdPlacementType placement)
        {
            switch (placement)
            {
                case AdPlacementType.REWARDED_PURCHASE_30S: return SlotRewarded30s;
                case AdPlacementType.REWARDED_PURCHASE_60S: return SlotRewarded60s;
                default: return SlotInterstitial10s;
            }
        }

        public static string UnitIdFor(string slotKey)
        {
            switch (slotKey)
            {
                case SlotRewarded30s: return Rewarded30sUpgradeUnitId;
                case SlotRewarded60s: return Rewarded60sBuyCarUnitId;
                default: return Interstitial10sUnitId;
            }
        }

        public bool IsSlotReady(AdPlacementType placement)
        {
            string key = SlotKeyFor(placement);
            return _slotLoaded.TryGetValue(key, out bool ready) && ready;
        }

        public double ObservedEcpmUsd(AdPlacementType placement)
        {
            string key = SlotKeyFor(placement);
            return _slotEcpmUsd.TryGetValue(key, out double ecpm) ? ecpm : 4.50;
        }

        public void PreloadAll()
        {
            if (!IsInitialized) return;
            LoadSlot(SlotInterstitial10s);
            LoadSlot(SlotRewarded30s);
            LoadSlot(SlotRewarded60s);
        }

        public void LoadSlot(string slotKey)
        {
            if (!IsInitialized) return;
#if UNITY_ANDROID && !UNITY_EDITOR
            if (_bridgeClass == null || _activity == null) return;
            try
            {
                string unitId = UnitIdFor(slotKey);
                if (slotKey == SlotInterstitial10s)
                    _bridgeClass.CallStatic("loadInterstitial", _activity, slotKey, unitId);
                else
                    _bridgeClass.CallStatic("loadRewarded", _activity, slotKey, unitId);
            }
            catch (Exception ex)
            {
                ScheduleRetry(slotKey);
                Debug.LogWarning("[GoogleAdMobService] Load error: " + ex.Message);
            }
#else
            _slotLoaded[slotKey] = true;
#endif
        }

        public bool TryShowPlacement(AdPlacementType placement, Action<bool> onDone)
        {
            if (!IsInitialized || Application.isBatchMode) return false;
            string slotKey = SlotKeyFor(placement);
            if (!IsSlotReady(placement)) return false;

#if UNITY_ANDROID && !UNITY_EDITOR
            if (_bridgeClass == null || _activity == null) return false;
            _activeCallbacks[slotKey] = onDone;
            _slotLoaded[slotKey] = false;
            try
            {
                bool started = slotKey == SlotInterstitial10s
                    ? _bridgeClass.CallStatic<bool>("showInterstitial", _activity, slotKey)
                    : _bridgeClass.CallStatic<bool>("showRewarded", _activity, slotKey);
                if (!started)
                {
                    _activeCallbacks.Remove(slotKey);
                    ScheduleRetry(slotKey);
                }
                return started;
            }
            catch (Exception ex)
            {
                _activeCallbacks.Remove(slotKey);
                ScheduleRetry(slotKey);
                Debug.LogWarning("[GoogleAdMobService] Show error: " + ex.Message);
                return false;
            }
#else
            // Editor uses DualAdMediationEngine's deterministic AdSessionStateMachine overlay
            return false;
#endif
        }

        private void ScheduleRetry(string slotKey)
        {
            int tries = _retryAttempts.TryGetValue(slotKey, out int c) ? c + 1 : 1;
            _retryAttempts[slotKey] = Mathf.Min(tries, 6);
            float delaySec = Mathf.Min(60f, Mathf.Pow(2f, _retryAttempts[slotKey]));
            _retryTimers[slotKey] = delaySec;
        }

        private void EnqueueInitialized(string status)
        {
            _mainThreadQueue.Enqueue(() =>
            {
                LastStatus = status;
                if (status == "READY")
                {
                    IsInitialized = true;
                    Debug.Log("[GoogleAdMobService] Google AdMob initialized (testMode=" + IsTestMode + ", npa=true).");
                    PreloadAll();
                }
                else
                {
                    Debug.LogWarning("[GoogleAdMobService] Init status: " + status);
                }
            });
        }

        private void EnqueueLoaded(string slotKey)
        {
            _mainThreadQueue.Enqueue(() =>
            {
                _slotLoaded[slotKey] = true;
                _retryAttempts[slotKey] = 0;
                _retryTimers.Remove(slotKey);
                LastStatus = "LOADED:" + slotKey;
            });
        }

        private void EnqueueFailedToLoad(string slotKey, int code, string message)
        {
            _mainThreadQueue.Enqueue(() =>
            {
                _slotLoaded[slotKey] = false;
                LastStatus = "LOAD_FAIL:" + slotKey + ":" + code;
                ScheduleRetry(slotKey);
            });
        }

        private void EnqueueDismissed(string slotKey, bool earnedReward)
        {
            _mainThreadQueue.Enqueue(() =>
            {
                if (_activeCallbacks.TryGetValue(slotKey, out var cb))
                {
                    _activeCallbacks.Remove(slotKey);
                    cb?.Invoke(earnedReward);
                }
                LoadSlot(slotKey);
            });
        }

        private void EnqueueFailedToShow(string slotKey, string message)
        {
            _mainThreadQueue.Enqueue(() =>
            {
                if (_activeCallbacks.TryGetValue(slotKey, out var cb))
                {
                    _activeCallbacks.Remove(slotKey);
                    cb?.Invoke(false);
                }
                ScheduleRetry(slotKey);
            });
        }

        private void EnqueuePaidEvent(string slotKey, long valueMicros, string currencyCode)
        {
            _mainThreadQueue.Enqueue(() =>
            {
                if (valueMicros > 0L)
                {
                    // valueMicros is per 1 impression in micro-units -> eCPM USD = valueMicros / 1000.0
                    double ecpm = valueMicros / 1000.0;
                    _slotEcpmUsd[slotKey] = ecpm;
                    LastStatus = $"ILRD:{slotKey}:{ecpm:F2}{currencyCode}";
                }
            });
        }

        private void OnDestroy()
        {
#if UNITY_ANDROID && !UNITY_EDITOR
            try { _bridgeClass?.CallStatic("clearCallbacks"); } catch { }
            _activity?.Dispose();
            _bridgeClass?.Dispose();
#endif
        }

#if UNITY_ANDROID && !UNITY_EDITOR
        private class GoogleAdCallbackProxy : AndroidJavaProxy
        {
            private readonly GoogleAdMobService _owner;
            public GoogleAdCallbackProxy(GoogleAdMobService owner) : base("com.nitroapex.racing3d.ads.GoogleAdMobBridge$IGoogleAdCallback")
            {
                _owner = owner;
            }
            public void onInitialized(string status) => _owner.EnqueueInitialized(status);
            public void onAdLoaded(string slotKey) => _owner.EnqueueLoaded(slotKey);
            public void onAdFailedToLoad(string slotKey, int code, string message) => _owner.EnqueueFailedToLoad(slotKey, code, message);
            public void onUserEarnedReward(string slotKey, int amount) { }
            public void onAdDismissed(string slotKey, bool earnedReward) => _owner.EnqueueDismissed(slotKey, earnedReward);
            public void onAdFailedToShow(string slotKey, string message) => _owner.EnqueueFailedToShow(slotKey, message);
            public void onPaidEvent(string slotKey, long valueMicros, string currencyCode) => _owner.EnqueuePaidEvent(slotKey, valueMicros, currencyCode);
        }
#endif
    }
}
