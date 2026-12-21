using NitroApex.Core;
using UnityEngine;

namespace NitroApex.Ads
{
    public enum AdPlacementType
    {
        POST_MISSION_INTERSTITIAL,
        REWARDED_PURCHASE_30S,
        REWARDED_PURCHASE_60S
    }

    public enum AdSessionStatus
    {
        IDLE,
        PLAYING,
        PAUSED,
        SKIPPABLE,
        COMPLETED,
        SKIPPED,
        ABANDONED
    }

    public class AdRewardTarget
    {
        public bool isPostMissionContinue;
        public bool isSupercarUnlock;
        public bool isCarUpgrade;
        public int upgradeStatIndex;
        public SupercarId carId;
        public CosmeticCategory category;
        public string itemId;
        public int requiredSeconds;

        public static AdRewardTarget PostMission() => new AdRewardTarget { isPostMissionContinue = true, requiredSeconds = 30 };

        public static AdRewardTarget UnlockCosmetic(SupercarId carId, CosmeticCategory category, string itemId, int requiredSeconds) =>
            new AdRewardTarget { carId = carId, category = category, itemId = itemId, requiredSeconds = requiredSeconds };

        public static AdRewardTarget UnlockSupercar(SupercarId carId, int requiredSeconds = 60) =>
            new AdRewardTarget { isSupercarUnlock = true, carId = carId, requiredSeconds = requiredSeconds };

        public static AdRewardTarget UpgradeCarStat(SupercarId carId, int statIndex, int requiredSeconds) =>
            new AdRewardTarget { isCarUpgrade = true, carId = carId, upgradeStatIndex = statIndex, requiredSeconds = requiredSeconds };
    }

    public class AdCreativeMeta
    {
        public string code;
        public Color accent;
        public Color secondary;
        public int emblemIndex;
    }

    public class AdSessionSnapshot
    {
        public string sessionId;
        public AdPlacementType placement;
        public AdRewardTarget target;
        public AdCreativeMeta creative;
        public AdSessionStatus status;
        public long watchedMs;
        public long totalDurationMs;
        public long skipUnlockMs;
        public bool isSkippable;
        public int remainingTotalSec;
        public int remainingToSkipSec;
        public bool canSkip;
        public bool canClaimReward;
        public bool rewardClaimed;
        public bool showForfeitConfirm;
    }
}
