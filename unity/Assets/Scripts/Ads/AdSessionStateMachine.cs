using System;
using System.Diagnostics;

namespace NitroApex.Ads
{
    /// <summary>
    /// Thread-safe, tamper-resistant monotonic ad session state machine:
    /// - POST_MISSION_INTERSTITIAL: 30s total, skip strictly locked until >= 10s elapsed.
    /// - REWARDED_PURCHASE_30S: strictly non-skippable 30s required to unlock standard items.
    /// - REWARDED_PURCHASE_60S: strictly non-skippable 60s required to unlock exotic items/supercars.
    /// - Clamps single-tick jumps to 1500ms, freezes on pause/background, single-use reward claims.
    /// </summary>
    public class AdSessionStateMachine
    {
        public const long MaxSingleTickDeltaMs = 1500L;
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

        public static long TotalDurationMs(AdPlacementType p) =>
            p == AdPlacementType.REWARDED_PURCHASE_60S ? 60000L : 30000L;

        public static bool IsSkippable(AdPlacementType p) =>
            p == AdPlacementType.POST_MISSION_INTERSTITIAL;

        public static long SkipUnlockMs(AdPlacementType p) =>
            p == AdPlacementType.POST_MISSION_INTERSTITIAL ? 10000L : 0L;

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
                    else if (IsSkippable(_placement) && _watchedMs >= SkipUnlockMs(_placement))
                    {
                        _status = AdSessionStatus.SKIPPABLE;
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
                    _status = _watchedMs >= total ? AdSessionStatus.COMPLETED : AdSessionStatus.PAUSED;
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
                    _status = (IsSkippable(_placement) && _watchedMs >= SkipUnlockMs(_placement))
                        ? AdSessionStatus.SKIPPABLE
                        : AdSessionStatus.PLAYING;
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
                if (!IsSkippable(_placement) && (_status == AdSessionStatus.PLAYING || _status == AdSessionStatus.PAUSED))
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
                if (_status != AdSessionStatus.COMPLETED) return null;
                if (expectedSessionId != _sessionId) return null;
                if (_watchedMs < TotalDurationMs(_placement)) return null;
                if (_rewardClaimed) return null;
                _rewardClaimed = true;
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
            long remTotal = Math.Max(0L, total - _watchedMs);
            bool skippable = IsSkippable(_placement);
            long unlockMs = SkipUnlockMs(_placement);
            long remSkip = skippable ? Math.Max(0L, unlockMs - _watchedMs) : remTotal;

            return new AdSessionSnapshot
            {
                sessionId = _sessionId,
                placement = _placement,
                target = _target,
                creative = _creative,
                status = _status,
                watchedMs = _watchedMs,
                totalDurationMs = total,
                skipUnlockMs = unlockMs,
                isSkippable = skippable,
                remainingTotalSec = (int)Math.Ceiling(remTotal / 1000.0),
                remainingToSkipSec = (int)Math.Ceiling(remSkip / 1000.0),
                canSkip = skippable && _watchedMs >= unlockMs && (_status == AdSessionStatus.SKIPPABLE || _status == AdSessionStatus.PLAYING || _status == AdSessionStatus.COMPLETED),
                canClaimReward = _status == AdSessionStatus.COMPLETED && _watchedMs >= total && !_rewardClaimed,
                rewardClaimed = _rewardClaimed,
                showForfeitConfirm = _showForfeitConfirm
            };
        }
    }
}
