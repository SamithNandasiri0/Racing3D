using System;
using System.Collections.Generic;
using NitroApex.Core;
using NitroApex.Rendering;
using UnityEngine;

namespace NitroApex.Physics
{
    public class RaceManager : MonoBehaviour
    {
        public RacePhase phase = RacePhase.COUNTDOWN;
        public float countdownTimer = 3.0f;
        public int countdownNumber = 3;
        public float raceTimeSec;
        public TrackSpec currentTrack;
        public TrackSpline currentSpline;
        public RaceMode currentMode = RaceMode.CLASSIC;
        public ArcadeCarController playerCar;
        public List<ArcadeCarController> allCars = new List<ArcadeCarController>();
        public List<TrackBottleRef> bottles = new List<TrackBottleRef>();

        private GameObject _trackRoot;
        private GameObject _carsRoot;
        private ProceduralTrackBuilder _trackBuilder;
        private Action<RaceResult> _onRaceFinished;
        private bool _finishRaised;
        private int _lastCountdownSoundNum = -1;
        public Action<bool> onCountdownBeep;
        public Action onTakedown;
        public Action<float> onPlayerCollision;
        public Action onPlayerBoostPad;
        public Action onPlayerRampLaunch;
        public Action onPlayerLanding;
        public Action<bool> onPlayerBottle;
        private float[] _aiLaneTargets = new float[6];
        private float[] _aiSkillFactors = new float[6];

        public void StartRace(TrackSpec track, RaceMode mode, SupercarId playerCarId, CarUpgradeState playerUpgrades, CarCustomization playerCustom, string playerBadge, Action<RaceResult> onFinished)
        {
            Cleanup();
            currentTrack = track;
            currentMode = mode;
            currentSpline = new TrackSpline(track);
            _onRaceFinished = onFinished;
            _finishRaised = false;
            phase = RacePhase.COUNTDOWN;
            countdownTimer = 3.0f;
            countdownNumber = 3;
            _lastCountdownSoundNum = 3;
            onCountdownBeep?.Invoke(false);
            raceTimeSec = 0f;

            if (_trackBuilder == null) _trackBuilder = gameObject.AddComponent<ProceduralTrackBuilder>();
            _trackRoot = _trackBuilder.BuildTrack(track, currentSpline, out bottles);
            _carsRoot = new GameObject("RaceGrid");

            // Spawn 6-car grid (player + 5 competitive AI rivals)
            int gridSize = mode == RaceMode.TIME_ATTACK ? 1 : 6;
            string[] botBadges = { "RYU", "KAI", "NOVA", "VEX", "ZARA" };
            int[] botPaints =
            {
                unchecked((int)0xFFFF1E42), unchecked((int)0xFFFF9E00),
                unchecked((int)0xFF00E676), unchecked((int)0xFFE100FF), unchecked((int)0xFF2962FF)
            };

            for (int i = 0; i < gridSize; i++)
            {
                bool isP = (i == 0);
                var playerSpec = SupercarCatalog.Get(playerCarId);
                var classCars = SupercarCatalog.GetByClass(playerSpec.carClass);
                SupercarId carId = isP ? playerCarId : classCars[(i + classCars.FindIndex(c => c.id == playerCarId)) % classCars.Count].id;
                var spec = SupercarCatalog.Get(carId);
                var custom = isP ? playerCustom : new CarCustomization
                {
                    paintArgb = botPaints[(i - 1) % botPaints.Length],
                    underglowArgb = spec.defaultUnderglowArgb,
                    wheelStyle = (WheelStyle)(i % 4),
                    diffuserStyle = (DiffuserStyle)(i % 4),
                    lightKitStyle = (LightKitStyle)(i % 5)
                };
                var rig = RealCarAssembler.BuildSupercar(carId, custom, _carsRoot.transform, false);
                var ctrl = rig.gameObject.AddComponent<ArcadeCarController>();

                float startS = isP ? 12f : 12f + i * 5.2f;
                float startLane = (i % 2 == 0) ? -2.8f : 2.8f;
                ctrl.biomeGripMultiplier = BiomeGripForTrack(track.id);
                ctrl.Initialize(currentSpline, spec, isP ? playerUpgrades : new CarUpgradeState(), rig, startS, startLane,
                    isP ? "player" : "ai_" + i, isP ? playerBadge : botBadges[(i - 1) % botBadges.Length], isP, !isP);

                _aiLaneTargets[i] = startLane;
                _aiSkillFactors[i] = 0.88f + i * 0.025f;
                allCars.Add(ctrl);
                if (isP)
                {
                    playerCar = ctrl;
                    ctrl.onCollision = imp => onPlayerCollision?.Invoke(imp);
                    ctrl.onBoostPad = () => onPlayerBoostPad?.Invoke();
                    ctrl.onRampLaunch = () => onPlayerRampLaunch?.Invoke();
                    ctrl.onLanding = () => onPlayerLanding?.Invoke();
                    ctrl.onBottlePickup = gold => onPlayerBottle?.Invoke(gold);
                }
            }
        }

        public void StepRace(float dt, CarInputState playerInput, bool isPaused)
        {
            if (isPaused || currentSpline == null || playerCar == null) return;

            if (phase == RacePhase.COUNTDOWN)
            {
                countdownTimer -= dt;
                countdownNumber = Mathf.Max(0, Mathf.CeilToInt(countdownTimer));
                if (countdownNumber > 0 && countdownNumber != _lastCountdownSoundNum)
                {
                    _lastCountdownSoundNum = countdownNumber;
                    onCountdownBeep?.Invoke(false);
                }
                for (int i = 0; i < allCars.Count; i++) allCars[i].StepSimulation(dt, default, false);
                if (countdownTimer <= 0f)
                {
                    phase = RacePhase.RACING;
                    countdownNumber = 0;
                    _lastCountdownSoundNum = 0;
                    onCountdownBeep?.Invoke(true);
                }
                return;
            }

            if (phase == RacePhase.RACING)
            {
                raceTimeSec += dt;
            }

            // Animate scrolling boost-pad holo chevrons & bobbing/spinning nitro canisters
            if (_trackBuilder != null && _trackBuilder.boostPadMaterial != null)
                _trackBuilder.boostPadMaterial.mainTextureOffset = new Vector2(0f, -Time.time * 2.4f);

            if (_trackBuilder != null && _trackBuilder.weatherParticles != null && playerCar != null)
            {
                _trackBuilder.weatherParticles.transform.position = playerCar.transform.position + Vector3.up * 11f;
                if (!_trackBuilder.weatherParticles.isPlaying) _trackBuilder.weatherParticles.Play();
            }

            for (int i = 0; i < bottles.Count; i++)
            {
                var b = bottles[i];
                if (b.active && b.obj != null)
                {
                    b.obj.transform.Rotate(0f, 125f * dt, 0f);
                    SplineFrame bf = currentSpline.Evaluate(b.distanceS);
                    float bob = Mathf.Sin(Time.time * 3.2f + b.id) * 0.16f;
                    b.obj.transform.position = bf.position + bf.right * b.lateralOffset + bf.up * (1.15f + bob);
                }
            }

            // Compute aerodynamic slipstream wake factor behind rivals ahead
            for (int i = 0; i < allCars.Count; i++)
            {
                var car = allCars[i];
                float bestWake = 0f;
                for (int j = 0; j < allCars.Count; j++)
                {
                    if (i == j || allCars[j].isEliminated) continue;
                    float ds = allCars[j].distanceS - car.distanceS;
                    if (ds < -currentSpline.TotalLength * 0.5f) ds += currentSpline.TotalLength;
                    if (ds > currentSpline.TotalLength * 0.5f) ds -= currentSpline.TotalLength;
                    float latDelta = allCars[j].lateralOffset - car.lateralOffset;
                    float wake = ArcadeCarController.ComputeSlipstreamFactor(ds, latDelta, car.speedKmh);
                    if (wake > bestWake) bestWake = wake;
                }
                car.slipstreamFactor = bestWake;
            }

            // Step player & AI
            for (int i = 0; i < allCars.Count; i++)
            {
                var car = allCars[i];
                CarInputState inp = car.isPlayer ? playerInput : ComputeAiInput(car, i, dt);
                car.StepSimulation(dt, inp, phase == RacePhase.RACING);

                // Check ramp triggers
                for (int r = 0; r < currentTrack.ramps.Count; r++)
                {
                    var ramp = currentTrack.ramps[r];
                    if (Mathf.Abs(car.distanceS - ramp.distanceS) < 4.0f && Mathf.Abs(car.lateralOffset - ramp.lateralOffset) < ramp.halfWidth)
                        car.LaunchRamp(ramp.type);
                }

                // Check boost pads
                for (int bp = 0; bp < currentTrack.boostPads.Count; bp++)
                {
                    var pad = currentTrack.boostPads[bp];
                    if (Mathf.Abs(car.distanceS - pad.distanceS) < 3.5f && Mathf.Abs(car.lateralOffset - pad.lateralOffset) < pad.width * 0.65f)
                        car.HitBoostPad();
                }

                // Check nitro bottles
                for (int bi = 0; bi < bottles.Count; bi++)
                {
                    var b = bottles[bi];
                    if (!b.active) continue;
                    if (Mathf.Abs(car.distanceS - b.distanceS) < 3.2f && Mathf.Abs(car.lateralOffset - b.lateralOffset) < 2.2f)
                    {
                        car.CollectNitroBottle(b.isGold);
                        if (car.isPlayer)
                        {
                            b.active = false;
                            if (b.obj != null) b.obj.SetActive(false);
                        }
                    }
                }
            }

            // Simple high-speed takedown collisions
            for (int i = 0; i < allCars.Count; i++)
            {
                for (int j = i + 1; j < allCars.Count; j++)
                {
                    var a = allCars[i];
                    var b = allCars[j];
                    if (a.isWrecked || b.isWrecked || a.isAirborne || b.isAirborne) continue;
                    float dist = Vector3.Distance(a.transform.position, b.transform.position);
                    if (dist < 2.35f)
                    {
                        Vector3 pushDir = (a.transform.position - b.transform.position).normalized;
                        if (pushDir.sqrMagnitude < 0.01f) pushDir = a.transform.right;
                        if (a.body != null) a.body.AddForce(pushDir * (a.body.mass * 3.8f), ForceMode.Impulse);
                        if (b.body != null) b.body.AddForce(-pushDir * (b.body.mass * 3.8f), ForceMode.Impulse);
                        if (a.nitroStage == NitroStage.SHOCKWAVE || a.speedMs > b.speedMs + 10f)
                        {
                            b.TriggerWreck();
                            a.takedowns++;
                            a.nitroLevel = Mathf.Clamp01(a.nitroLevel + 0.35f);
                            if (a.isPlayer) onTakedown?.Invoke();
                        }
                        else if (b.nitroStage == NitroStage.SHOCKWAVE || b.speedMs > a.speedMs + 10f)
                        {
                            a.TriggerWreck();
                            b.takedowns++;
                            b.nitroLevel = Mathf.Clamp01(b.nitroLevel + 0.35f);
                            if (b.isPlayer) onTakedown?.Invoke();
                        }
                    }
                }
            }

            // Update standings
            var sorted = new List<ArcadeCarController>(allCars);
            sorted.Sort((x, y) => y.totalProgressMeters.CompareTo(x.totalProgressMeters));
            for (int i = 0; i < sorted.Count; i++) sorted[i].rank = i + 1;

            // Elimination check every 25s
            if (currentMode == RaceMode.ELIMINATION && phase == RacePhase.RACING && raceTimeSec > 25f)
            {
                int alive = 0;
                ArcadeCarController lastAlive = null;
                for (int i = 0; i < sorted.Count; i++)
                {
                    if (!sorted[i].isEliminated) { alive++; lastAlive = sorted[i]; }
                }
                if (alive > 1 && Mathf.FloorToInt(raceTimeSec) % 25 == 0 && Mathf.Repeat(raceTimeSec, 1f) < dt * 1.5f && lastAlive != null)
                {
                    lastAlive.isEliminated = true;
                    if (lastAlive.isPlayer && !_finishRaised) FinishRace(sorted);
                }
            }

            // Player lap completion check
            if (!_finishRaised && playerCar.lap > currentTrack.defaultLaps)
            {
                FinishRace(sorted);
            }
        }

        private static float BiomeGripForTrack(TrackId id)
        {
            switch (id)
            {
                case TrackId.TOKYO_NEON: return 0.93f;       // Damp neon tarmac
                case TrackId.ALPINE_SUMMIT: return 0.91f;    // Cold frosty mountain pass
                case TrackId.ICELAND_VOLCANO: return 0.95f;  // Volcanic ash asphalt
                case TrackId.MONACO_HARBOR: return 1.03f;    // Sun-baked high-grip street circuit
                default: return 1.00f;
            }
        }

        private CarInputState ComputeAiInput(ArcadeCarController ai, int idx, float dt)
        {
            // Curvature-aware apex-seeking racing line
            float lookDist = 18f + ai.speedMs * 0.45f;
            float lookAheadS = currentSpline.WrapDistance(ai.distanceS + lookDist);
            float curveNear = currentSpline.EvaluateCurvature(lookAheadS, 14f);
            float curveFar = currentSpline.EvaluateCurvature(ai.distanceS + lookDist + 24f, 16f);

            if (Mathf.Abs(curveNear) > 0.005f)
            {
                // Dive smoothly toward inside apex of upcoming corner
                SplineFrame apexF = currentSpline.Evaluate(lookAheadS);
                float apexLat = Mathf.Sign(curveNear) * (apexF.halfWidth * 0.62f);
                _aiLaneTargets[idx] = Mathf.Lerp(_aiLaneTargets[idx], apexLat, dt * 2.4f);
            }
            else if (UnityEngine.Random.value < dt * 0.25f)
            {
                _aiLaneTargets[idx] = UnityEngine.Random.Range(-4.8f, 4.8f);
            }

            SplineFrame targetFrame = currentSpline.Evaluate(lookAheadS);
            Vector3 targetPt = targetFrame.position + targetFrame.right * _aiLaneTargets[idx];
            Vector3 localTarget = ai.transform.InverseTransformPoint(targetPt);
            float steer = Mathf.Clamp(localTarget.x / Mathf.Max(6f, Mathf.Abs(localTarget.z)), -0.95f, 0.95f);

            float cornerPenalty = Mathf.Clamp01(Mathf.Abs(curveFar) * 28f);
            bool brake = cornerPenalty > 0.68f && ai.speedKmh > 195f;
            float gap = playerCar.totalProgressMeters - ai.totalProgressMeters;
            float throttle = Mathf.Clamp(_aiSkillFactors[idx] + gap * 0.002f - cornerPenalty * 0.22f, 0.68f, 1.0f);
            int nitroSeq = ai.lastNitroSeq;
            if (ai.nitroStage == NitroStage.NONE && ai.nitroLevel > 0.78f && Mathf.Abs(steer) < 0.20f && cornerPenalty < 0.22f && UnityEngine.Random.value < dt * 0.5f)
                nitroSeq++;
            return new CarInputState { steer = steer, throttle = throttle, brakeOrDrift = brake, nitroTapSeq = nitroSeq };
        }

        private void FinishRace(List<ArcadeCarController> sorted)
        {
            _finishRaised = true;
            phase = RacePhase.FINISHED;
            long totalMs = (long)(raceTimeSec * 1000f);
            playerCar.finishTimeMs = totalMs;

            int pRank = playerCar.rank;
            int stars = playerCar.isEliminated ? 0 : (pRank == 1 ? 3 : pRank == 2 ? 2 : 1);
            float clsMult = EconomyMath.RaceRewardMultiplier(playerCar.spec.carClass);
            int baseCoins = playerCar.isEliminated ? 300 : (pRank == 1 ? 2500 : pRank == 2 ? 1500 : pRank == 3 ? 900 : 500) + playerCar.takedowns * 300 + playerCar.stunts * 150;
            int coins = Mathf.RoundToInt(baseCoins * clsMult);

            var res = new RaceResult
            {
                trackId = currentTrack.id,
                raceMode = currentMode,
                playerRank = pRank,
                totalTimeMs = totalMs,
                starsEarned = stars,
                coinsEarned = coins,
                takedowns = playerCar.takedowns,
                stunts = playerCar.stunts
            };
            for (int i = 0; i < sorted.Count; i++)
            {
                var c = sorted[i];
                res.standings.Add(new RacerResultRow
                {
                    rank = i + 1, badge = c.badge, carId = c.spec.id,
                    finishTimeMs = c.isPlayer ? totalMs : totalMs + i * 1150L,
                    isPlayer = c.isPlayer, eliminated = c.isEliminated
                });
            }
            _onRaceFinished?.Invoke(res);
        }

        public void Cleanup()
        {
            allCars.Clear();
            bottles.Clear();
            playerCar = null;
            if (_trackRoot != null) { Destroy(_trackRoot); _trackRoot = null; }
            if (_carsRoot != null) { Destroy(_carsRoot); _carsRoot = null; }
        }
    }
}
