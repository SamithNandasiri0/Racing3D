package com.nitroapex.racing3d.ads;

import android.app.Activity;
import android.os.Bundle;

import com.google.ads.mediation.admob.AdMobAdapter;
import com.google.android.gms.ads.AdError;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdValue;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.OnPaidEventListener;
import com.google.android.gms.ads.OnUserEarnedRewardListener;
import com.google.android.gms.ads.RequestConfiguration;
import com.google.android.gms.ads.initialization.InitializationStatus;
import com.google.android.gms.ads.initialization.OnInitializationCompleteListener;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;
import com.google.android.gms.ads.rewarded.RewardItem;
import com.google.android.gms.ads.rewarded.RewardedAd;
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback;

import java.util.HashMap;
import java.util.Map;

/**
 * Lightweight JNI bridge for Google Mobile Ads (AdMob) SDK 23.6.0.
 * Manages interstitial_10s (post-race), rewarded_30s (car upgrade), and rewarded_60s (buy new car),
 * forwarding ILRD paid events back to DualAdMediationEngine for live eCPM optimization.
 */
public final class GoogleAdMobBridge {

    public interface IGoogleAdCallback {
        void onInitialized(String status);
        void onAdLoaded(String slotKey);
        void onAdFailedToLoad(String slotKey, int code, String message);
        void onUserEarnedReward(String slotKey, int amount);
        void onAdDismissed(String slotKey, boolean earnedReward);
        void onAdFailedToShow(String slotKey, String message);
        void onPaidEvent(String slotKey, long valueMicros, String currencyCode);
    }

    private static final String SLOT_INTERSTITIAL_10S = "interstitial_10s";

    private static boolean sInitialized = false;
    private static boolean sNonPersonalized = true;
    private static IGoogleAdCallback sCallback;
    private static InterstitialAd sInterstitial;
    private static final Map<String, RewardedAd> sRewardedAds = new HashMap<String, RewardedAd>();

    private GoogleAdMobBridge() {}

    public static void initialize(final Activity activity, final boolean nonPersonalized, final IGoogleAdCallback callback) {
        if (activity == null) return;
        sCallback = callback;
        sNonPersonalized = nonPersonalized;
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    RequestConfiguration cfg = new RequestConfiguration.Builder()
                            .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_T)
                            .build();
                    MobileAds.setRequestConfiguration(cfg);
                    MobileAds.initialize(activity, new OnInitializationCompleteListener() {
                        @Override
                        public void onInitializationComplete(InitializationStatus status) {
                            sInitialized = true;
                            if (sCallback != null) {
                                sCallback.onInitialized("READY");
                            }
                        }
                    });
                } catch (Throwable t) {
                    if (sCallback != null) {
                        sCallback.onInitialized("ERROR:" + t.getMessage());
                    }
                }
            }
        });
    }

    private static AdRequest buildAdRequest() {
        AdRequest.Builder builder = new AdRequest.Builder();
        if (sNonPersonalized) {
            Bundle extras = new Bundle();
            extras.putString("npa", "1");
            builder.addNetworkExtrasBundle(AdMobAdapter.class, extras);
        }
        return builder.build();
    }

    public static void loadInterstitial(final Activity activity, final String slotKey, final String adUnitId) {
        if (activity == null || !sInitialized) return;
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    InterstitialAd.load(activity, adUnitId, buildAdRequest(), new InterstitialAdLoadCallback() {
                        @Override
                        public void onAdLoaded(InterstitialAd ad) {
                            sInterstitial = ad;
                            ad.setOnPaidEventListener(new OnPaidEventListener() {
                                @Override
                                public void onPaidEvent(AdValue adValue) {
                                    if (sCallback != null && adValue != null) {
                                        sCallback.onPaidEvent(slotKey, adValue.getValueMicros(), adValue.getCurrencyCode());
                                    }
                                }
                            });
                            if (sCallback != null) sCallback.onAdLoaded(slotKey);
                        }

                        @Override
                        public void onAdFailedToLoad(LoadAdError error) {
                            sInterstitial = null;
                            if (sCallback != null) {
                                sCallback.onAdFailedToLoad(slotKey, error.getCode(), error.getMessage());
                            }
                        }
                    });
                } catch (Throwable t) {
                    if (sCallback != null) sCallback.onAdFailedToLoad(slotKey, -1, t.getMessage());
                }
            }
        });
    }

    public static void loadRewarded(final Activity activity, final String slotKey, final String adUnitId) {
        if (activity == null || !sInitialized) return;
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    RewardedAd.load(activity, adUnitId, buildAdRequest(), new RewardedAdLoadCallback() {
                        @Override
                        public void onAdLoaded(RewardedAd ad) {
                            sRewardedAds.put(slotKey, ad);
                            ad.setOnPaidEventListener(new OnPaidEventListener() {
                                @Override
                                public void onPaidEvent(AdValue adValue) {
                                    if (sCallback != null && adValue != null) {
                                        sCallback.onPaidEvent(slotKey, adValue.getValueMicros(), adValue.getCurrencyCode());
                                    }
                                }
                            });
                            if (sCallback != null) sCallback.onAdLoaded(slotKey);
                        }

                        @Override
                        public void onAdFailedToLoad(LoadAdError error) {
                            sRewardedAds.remove(slotKey);
                            if (sCallback != null) {
                                sCallback.onAdFailedToLoad(slotKey, error.getCode(), error.getMessage());
                            }
                        }
                    });
                } catch (Throwable t) {
                    if (sCallback != null) sCallback.onAdFailedToLoad(slotKey, -1, t.getMessage());
                }
            }
        });
    }

    public static boolean showInterstitial(final Activity activity, final String slotKey) {
        if (activity == null || sInterstitial == null) return false;
        final InterstitialAd ad = sInterstitial;
        sInterstitial = null;
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    ad.setFullScreenContentCallback(new FullScreenContentCallback() {
                        @Override
                        public void onAdDismissedFullScreenContent() {
                            if (sCallback != null) sCallback.onAdDismissed(slotKey, true);
                        }

                        @Override
                        public void onAdFailedToShowFullScreenContent(AdError adError) {
                            if (sCallback != null) {
                                sCallback.onAdFailedToShow(slotKey, adError != null ? adError.getMessage() : "show_error");
                            }
                        }
                    });
                    ad.show(activity);
                } catch (Throwable t) {
                    if (sCallback != null) sCallback.onAdFailedToShow(slotKey, t.getMessage());
                }
            }
        });
        return true;
    }

    public static boolean showRewarded(final Activity activity, final String slotKey) {
        if (activity == null) return false;
        final RewardedAd ad = sRewardedAds.remove(slotKey);
        if (ad == null) return false;
        final boolean[] earned = new boolean[]{false};
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    ad.setFullScreenContentCallback(new FullScreenContentCallback() {
                        @Override
                        public void onAdDismissedFullScreenContent() {
                            if (sCallback != null) sCallback.onAdDismissed(slotKey, earned[0]);
                        }

                        @Override
                        public void onAdFailedToShowFullScreenContent(AdError adError) {
                            if (sCallback != null) {
                                sCallback.onAdFailedToShow(slotKey, adError != null ? adError.getMessage() : "show_error");
                            }
                        }
                    });
                    ad.show(activity, new OnUserEarnedRewardListener() {
                        @Override
                        public void onUserEarnedReward(RewardItem rewardItem) {
                            earned[0] = true;
                            if (sCallback != null) {
                                sCallback.onUserEarnedReward(slotKey, rewardItem != null ? rewardItem.getAmount() : 1);
                            }
                        }
                    });
                } catch (Throwable t) {
                    if (sCallback != null) sCallback.onAdFailedToShow(slotKey, t.getMessage());
                }
            }
        });
        return true;
    }

    public static boolean isSlotReady(String slotKey) {
        if (SLOT_INTERSTITIAL_10S.equals(slotKey)) return sInterstitial != null;
        return sRewardedAds.containsKey(slotKey) && sRewardedAds.get(slotKey) != null;
    }

    public static void clearCallbacks() {
        sCallback = null;
    }
}
