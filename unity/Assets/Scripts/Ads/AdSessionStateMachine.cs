using System;
using System.Diagnostics;

namespace NitroApex.Ads
{
    /// <summary>
    /// Thread-safe, tamper-resistant monotonic ad session state machine enforcing watch-then-skip:
    /// - POST_MISSION_INTERSTITIAL: 10s mandatory watch, then can skip (25s total tail).
    /// - REWARDED_PURCHASE_30S: 30s mandatory watch, then can skip &amp; claim (45s total tail) — 1 ad per car upgrade.
    /// - REWARDED_PURCHASE_60S: 60s mandatory watch, then can skip &amp; claim (75s total tail) — new car purchase ads.
    /// - Clamps single-tick jumps to 1500ms, freezes on pause/background, single-use reward claims.
    /// </summary>
    public class AdSessionStateMachine
    {
        public const long MaxSingleTickDeltaMs = 1500L;
        public const long PostRaceMustWatchMs = 10000L;
        public const long UpgradeMustWatchMs = 30000L;
        public const long BuyCarMustWatchMs = 60000L;
        public const long SkippableTailMs = 15000L;

        private readonly Func<long> _clockMs;
        private readonly object _lock = new object();

        private string _sessionId = "";
        private AdPlacementType _placement;
        private AdRewardTarget _target;
        private AdCreativeMeta _creative;
        private AdSessionStatus _status = AdSessionStatus.IDLE;
        private long _watchedMs;
        private long _lastTickMs;
        private bool _rewardClaimed;
        private bool _showForfeitConfirm;

        public AdSessionStateMachine(Func<long> monotonicClockMs = null)
        {
            if (monotonicClockMs != null)
            {
                _clockMs = monotonicClockMs;
            }
            else
            {
                var sw = Stopwatch.StartNew();
                _clockMs = () => sw.ElapsedMilliseconds;
            }
        }

        public static long SkipUnlockMs(AdPlacementType p)
        {
            switch (p)
            {
                case AdPlacementType.POST_MISSION_INTERSTITIAL: return PostRaceMustWatchMs;
                case AdPlacementType.REWARDED_PURCHASE_30S: return UpgradeMustWatchMs;
                case AdPlacementType.REWARDED_PURCHASE_60S: return BuyCarMustWatchMs;
                default: return PostRaceMustWatchMs;
            }
        }

        public static long TotalDurationMs(AdPlacementType p) => SkipUnlockMs(p) + SkippableTailMs;

        public static bool IsSkippable(AdPlacementType p) => true;

        public AdSessionSnapshot StartSession(AdPlacementType placement, AdRewardTarget target, AdCreativeMeta creative)
        {
            lock (_lock)
            {
                _sessionId = Guid.NewGuid().ToString("N");
                _placement = placement;
                _target = target;
                _creative = creative;
                _status = AdSessionStatus.PLAYING;
                _watchedMs = 0L;
                _lastTickMs = _clockMs();
                _rewardClaimed = false;
                _showForfeitConfirm = false;
                return SnapshotLocked();
            }
        }

        public AdSessionSnapshot Tick()
        {
            lock (_lock)
            {
                if (_status == AdSessionStatus.IDLE) return null;
                if (_status == AdSessionStatus.PLAYING || _status == AdSessionStatus.SKIPPABLE)
                {
                    long now = _clockMs();
                    long rawDelta = now - _lastTickMs;
                    if (rawDelta < 0L) rawDelta = 0L;
                    long bounded = Math.Min(rawDelta, MaxSingleTickDeltaMs);
                    _lastTickMs = now;
                    long total = TotalDurationMs(_placement);
                    _watchedMs = Math.Min(_watchedMs + bounded, total);

                    if (_watchedMs >= total)
                    {
                        _status = AdSessionStatus.COMPLETED;
                        _showForfeitConfirm = false;
                    }
                    else if (_watchedMs >= SkipUnlockMs(_placement))
                    {
                        _status = AdSessionStatus.SKIPPABLE;
                        _showForfeitConfirm = false;
                    }
                }
                return SnapshotLocked();
            }
        }

        public AdSessionSnapshot Pause()
        {
            lock (_lock)
            {
                if (_status == AdSessionStatus.IDLE) return null;
                if (_status == AdSessionStatus.PLAYING || _status == AdSessionStatus.SKIPPABLE)
                {
                    long now = _clockMs();
                    long bounded = Math.Max(0L, Math.Min(now - _lastTickMs, MaxSingleTickDeltaMs));
                    long total = TotalDurationMs(_placement);
                    _watchedMs = Math.Min(_watchedMs + bounded, total);
                    _lastTickMs = now;
                    if (_watchedMs >= total) _status = AdSessionStatus.COMPLETED;
                    else _status = AdSessionStatus.PAUSED;
                }
                return SnapshotLocked();
            }
        }

        public AdSessionSnapshot Resume()
        {
            lock (_lock)
            {
                if (_status == AdSessionStatus.IDLE) return null;
                if (_status == AdSessionStatus.PAUSED)
                {
                    _lastTickMs = _clockMs();
                    _status = _watchedMs >= TotalDurationMs(_placement)
                        ? AdSessionStatus.COMPLETED
                        : (_watchedMs >= SkipUnlockMs(_placement) ? AdSessionStatus.SKIPPABLE : AdSessionStatus.PLAYING);
                }
                return SnapshotLocked();
            }
        }

        public bool TrySkip()
        {
            lock (_lock)
            {
                if (!IsSkippable(_placement)) return false;
                if (_status != AdSessionStatus.PLAYING && _status != AdSessionStatus.SKIPPABLE && _status != AdSessionStatus.COMPLETED)
                    return false;
                if (_watchedMs < SkipUnlockMs(_placement)) return false;
                _status = AdSessionStatus.SKIPPED;
                return true;
            }
        }

        public AdSessionSnapshot RequestAbandon()
        {
            lock (_lock)
            {
                if (_status == AdSessionStatus.IDLE) return null;
                bool isRewarded = _target != null && !_target.isPostMissionContinue;
                if (isRewarded && _watchedMs < SkipUnlockMs(_placement) && (_status == AdSessionStatus.PLAYING || _status == AdSessionStatus.PAUSED))
                    _showForfeitConfirm = true;
                return SnapshotLocked();
            }
        }

        public AdSessionSnapshot CancelAbandon()
        {
            lock (_lock)
            {
                if (_status == AdSessionStatus.IDLE) return null;
                _showForfeitConfirm = false;
                return SnapshotLocked();
            }
        }

        public AdSessionSnapshot ConfirmAbandon()
        {
            lock (_lock)
            {
                if (_status == AdSessionStatus.IDLE) return null;
                if (_status != AdSessionStatus.COMPLETED) _status = AdSessionStatus.ABANDONED;
                _showForfeitConfirm = false;
                return SnapshotLocked();
            }
        }

        public AdRewardTarget ClaimReward(string expectedSessionId)
        {
            lock (_lock)
            {
                if (_status != AdSessionStatus.PLAYING && _status != AdSessionStatus.SKIPPABLE && _status != AdSessionStatus.COMPLETED)
                    return null;
                if (expectedSessionId != _sessionId) return null;
                if (_watchedMs < SkipUnlockMs(_placement)) return null;
                if (_rewardClaimed) return null;
                _rewardClaimed = true;
                _status = _watchedMs >= TotalDurationMs(_placement) ? AdSessionStatus.COMPLETED : AdSessionStatus.SKIPPED;
                return _target;
            }
        }

        public void Clear()
        {
            lock (_lock)
            {
                _sessionId = "";
                _status = AdSessionStatus.IDLE;
                _watchedMs = 0L;
                _lastTickMs = 0L;
                _rewardClaimed = false;
                _showForfeitConfirm = false;
            }
        }

        public AdSessionSnapshot CurrentSnapshot()
        {
            lock (_lock)
            {
                return _status == AdSessionStatus.IDLE ? null : SnapshotLocked();
            }
        }

        private AdSessionSnapshot SnapshotLocked()
        {
            long total = TotalDurationMs(_placement);
            long unlockMs = SkipUnlockMs(_placement);
            long remTotal = Math.Max(0L, total - _watchedMs);
            long remSkip = Math.Max(0L, unlockMs - _watchedMs);
            bool activeState = _status == AdSessionStatus.PLAYING || _status == AdSessionStatus.SKIPPABLE || _status == AdSessionStatus.COMPLETED;
            bool thresholdMet = _watchedMs >= unlockMs;
            bool isRewarded = _target != null && !_target.isPostMissionContinue;

            return new AdSessionSnapshot
            {
                sessionId = _sessionId,
                placement = _placement,
                provider = _creative != null ? _creative.provider : AdEngineProvider.LOCAL_FALLBACK,
                target = _target,
                creative = _creative,
                status = _status,
                watchedMs = _watchedMs,
                totalDurationMs = total,
                skipUnlockMs = unlockMs,
                isSkippable = true,
                remainingTotalSec = (int)Math.Ceiling(remTotal / 1000.0),
                remainingToSkipSec = (int)Math.Ceiling(remSkip / 1000.0),
                canSkip = activeState && thresholdMet,
                canClaimReward = isRewarded && activeState && thresholdMet && !_rewardClaimed,
                rewardClaimed = _rewardClaimed,
                showForfeitConfirm = _showForfeitConfirm
            };
        }
    }
}
