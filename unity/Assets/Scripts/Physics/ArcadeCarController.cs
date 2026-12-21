using NitroApex.Core;
using NitroApex.Rendering;
using UnityEngine;

namespace NitroApex.Physics
{
    public struct CarInputState
    {
        public float steer;
        public float throttle;
        public bool brakeOrDrift;
        public int nitroTapSeq;
    }

    public class ArcadeCarController : MonoBehaviour
    {
        public string racerId;
        public string badge;
        public bool isPlayer;
        public bool isAi;
        public SupercarSpec spec;
        public CarUpgradeState upgrades;
        public SupercarRigRefs rig;

        // Live telemetry
        public float distanceS;
        public float lateralOffset;
        public float totalProgressMeters;
        public int lap = 1;
        public int rank = 1;
        public float speedMs;
        public float speedKmh => speedMs * 3.6f;
        public float headingYawOffsetRad;
        public float driftAngleRad;
        public bool isDrifting;
        public float nitroLevel = 0.50f;
        public NitroStage nitroStage = NitroStage.NONE;
        public bool inPerfectZone;
        public bool isAirborne;
        public float airY;
        public float airVelY;
        public float barrelRollAngle;
        public float flatSpinAngle;
        public bool barrelRollActive;
        public bool flatSpinActive;
        public bool isWrecked;
        public bool isEliminated;
        public float wreckTimer;
        public long finishTimeMs;
        public int takedowns;
        public int stunts;
        public int lastNitroSeq;
        public float steerSmooth;
        public float wheelSpinDeg;
        public float spoilerDeploy;
        public float brakeIntensity;
        public float shockwaveShake;

        private TrackSpline _spline;
        private float _perfectWindowTimer;
        private float _prevWrappedS;
        private bool _wasAirborne;

        public void Initialize(TrackSpline spline, SupercarSpec carSpec, CarUpgradeState up, SupercarRigRefs rigRefs, float startS, float startLane, string id, string displayBadge, bool playerFlag, bool aiFlag)
        {
            _spline = spline;
            spec = carSpec;
            upgrades = up ?? new CarUpgradeState();
            rig = rigRefs;
            racerId = id;
            badge = displayBadge;
            isPlayer = playerFlag;
            isAi = aiFlag;
            distanceS = spline.WrapDistance(startS);
            _prevWrappedS = distanceS;
            lateralOffset = startLane;
            totalProgressMeters = startS;
            lap = 1;
            speedMs = 0f;
            nitroLevel = 0.55f;
            nitroStage = NitroStage.NONE;
            isAirborne = false;
            airY = 0f;
            airVelY = 0f;
            isWrecked = false;
            isEliminated = false;
            finishTimeMs = 0L;
            takedowns = 0;
            stunts = 0;
            SyncTransform(0.016f);
        }

        public void TriggerNitroTap()
        {
            if (isWrecked || isEliminated) return;
            if (nitroStage == NitroStage.NONE)
            {
                if (nitroLevel >= 0.99f)
                {
                    nitroStage = NitroStage.SHOCKWAVE;
                    shockwaveShake = 0.85f;
                }
                else if (nitroLevel >= 0.14f)
                {
                    nitroStage = NitroStage.NORMAL;
                    _perfectWindowTimer = 0.95f;
                }
            }
            else if (nitroStage == NitroStage.NORMAL)
            {
                if (inPerfectZone && nitroLevel >= 0.12f)
                {
                    nitroStage = NitroStage.PERFECT;
                    shockwaveShake = 0.35f;
                }
                else
                {
                    nitroStage = NitroStage.NONE;
                }
            }
            else
            {
                nitroStage = NitroStage.NONE;
            }
        }

        public void TriggerWreck()
        {
            if (isWrecked || isEliminated) return;
            isWrecked = true;
            wreckTimer = 1.6f;
            speedMs *= 0.28f;
            nitroStage = NitroStage.NONE;
            shockwaveShake = 1.0f;
        }

        public void StepSimulation(float dt, CarInputState input, bool canMove)
        {
            if (_spline == null || isEliminated) return;

            if (shockwaveShake > 0f) shockwaveShake = Mathf.Max(0f, shockwaveShake - dt * 2.8f);

            if (!canMove)
            {
                SyncTransform(dt);
                return;
            }

            if (input.nitroTapSeq != lastNitroSeq)
            {
                lastNitroSeq = input.nitroTapSeq;
                TriggerNitroTap();
            }

            if (isWrecked)
            {
                wreckTimer -= dt;
                speedMs = Mathf.MoveTowards(speedMs, 0f, 18f * dt);
                if (wreckTimer <= 0f)
                {
                    isWrecked = false;
                    lateralOffset = Mathf.Clamp(lateralOffset * 0.5f, -4f, 4f);
                    headingYawOffsetRad = 0f;
                    driftAngleRad = 0f;
                }
                SyncTransform(dt);
                return;
            }

            float maxSpeedMs = (spec.EffectiveTopSpeedKmh(upgrades) / 3.6f);
            float nitroMult = nitroStage == NitroStage.SHOCKWAVE ? 1.32f
                : nitroStage == NitroStage.PERFECT ? 1.21f
                : nitroStage == NitroStage.NORMAL ? 1.13f
                : 1.0f;
            float targetTop = maxSpeedMs * nitroMult;
            float accel = (spec.EffectiveAccel(upgrades) * 0.34f) * (nitroStage == NitroStage.SHOCKWAVE ? 2.1f : nitroStage != NitroStage.NONE ? 1.48f : 1.0f);

            steerSmooth = Mathf.Lerp(steerSmooth, Mathf.Clamp(input.steer, -1f, 1f), dt * 9.5f);
            bool wantDrift = input.brakeOrDrift && speedMs > 18f && !isAirborne;
            isDrifting = wantDrift && (Mathf.Abs(steerSmooth) > 0.14f || isDrifting);
            brakeIntensity = input.brakeOrDrift ? 1f : 0f;

            // Speed integration
            if (nitroStage != NitroStage.NONE || input.throttle > 0.05f)
            {
                float thrust = Mathf.Max(input.throttle, nitroStage != NitroStage.NONE ? 1f : 0f);
                speedMs = Mathf.MoveTowards(speedMs, targetTop * thrust, accel * dt);
            }
            else
            {
                speedMs = Mathf.MoveTowards(speedMs, 0f, 16f * dt);
            }

            if (isDrifting)
            {
                speedMs = Mathf.MoveTowards(speedMs, targetTop * 0.80f, 8.5f * dt);
                nitroLevel = Mathf.Clamp01(nitroLevel + dt * 0.24f);
                driftAngleRad = Mathf.Lerp(driftAngleRad, steerSmooth * 0.42f, dt * 7f);
            }
            else
            {
                if (input.brakeOrDrift && !isAirborne) speedMs = Mathf.MoveTowards(speedMs, 0f, 26f * dt);
                driftAngleRad = Mathf.Lerp(driftAngleRad, 0f, dt * 9f);
            }

            // Nitro consumption & green zone
            if (nitroStage != NitroStage.NONE)
            {
                float drain = nitroStage == NitroStage.SHOCKWAVE ? 0.34f
                    : nitroStage == NitroStage.PERFECT ? 0.16f
                    : 0.20f;
                nitroLevel -= drain * dt;
                if (nitroStage == NitroStage.NORMAL)
                {
                    _perfectWindowTimer -= dt;
                    inPerfectZone = _perfectWindowTimer > 0f && nitroLevel > 0.28f && nitroLevel < 0.78f;
                }
                else
                {
                    inPerfectZone = false;
                }
                if (nitroLevel <= 0.005f)
                {
                    nitroLevel = 0f;
                    nitroStage = NitroStage.NONE;
                    inPerfectZone = false;
                }
            }
            else
            {
                inPerfectZone = false;
                // Gentle passive regen on high speed
                if (speedMs > 28f) nitroLevel = Mathf.Clamp01(nitroLevel + dt * 0.025f);
            }

            // Lateral steering response
            SplineFrame frame = _spline.Evaluate(distanceS);
            float handling = spec.EffectiveHandling(upgrades) * 0.175f * (isDrifting ? 1.38f : 1.0f);
            float latSpeed = steerSmooth * handling * Mathf.Clamp01(speedMs / 18f);
            lateralOffset += latSpeed * dt;
            float maxLat = frame.halfWidth - 1.35f;
            if (Mathf.Abs(lateralOffset) > maxLat)
            {
                lateralOffset = Mathf.Sign(lateralOffset) * maxLat;
                speedMs *= 1f - 0.18f * dt;
            }
            headingYawOffsetRad = Mathf.Lerp(headingYawOffsetRad, steerSmooth * (isDrifting ? 0.24f : 0.09f), dt * 8f);

            // Advance along spline
            float ds = speedMs * dt;
            distanceS = _spline.WrapDistance(distanceS + ds);
            totalProgressMeters += ds;

            // Lap crossing detection
            if (_prevWrappedS > _spline.TotalLength * 0.75f && distanceS < _spline.TotalLength * 0.25f)
            {
                lap++;
            }
            _prevWrappedS = distanceS;

            // Ramp / airborne stunt update
            _wasAirborne = isAirborne;
            if (isAirborne)
            {
                airVelY -= 19.6f * dt;
                airY += airVelY * dt;
                if (barrelRollActive) barrelRollAngle += 465f * dt;
                if (flatSpinActive) flatSpinAngle += 380f * dt;
                if (airY <= 0f)
                {
                    airY = 0f;
                    airVelY = 0f;
                    isAirborne = false;
                    barrelRollActive = false;
                    flatSpinActive = false;
                    barrelRollAngle = 0f;
                    flatSpinAngle = 0f;
                    nitroLevel = Mathf.Clamp01(nitroLevel + 0.22f);
                    stunts++;
                    shockwaveShake = Mathf.Max(shockwaveShake, 0.30f);
                }
            }

            // Active aero spoiler deploy above 140 km/h
            float desiredSpoiler = speedKmh > 140f ? Mathf.Clamp01((speedKmh - 140f) / 140f) : 0f;
            spoilerDeploy = Mathf.Lerp(spoilerDeploy, desiredSpoiler, dt * 6f);
            wheelSpinDeg += (speedMs / Mathf.Max(0.2f, rig != null ? rig.wheelRadius : 0.36f)) * Mathf.Rad2Deg * dt;

            SyncTransform(dt);
        }

        public void LaunchRamp(RampType type)
        {
            if (isAirborne || speedMs < 18f) return;
            isAirborne = true;
            airVelY = type == RampType.BARREL_ROLL ? 7.6f : 6.8f;
            barrelRollActive = type == RampType.BARREL_ROLL;
            flatSpinActive = type == RampType.FLAT_JUMP && isDrifting;
            nitroLevel = Mathf.Clamp01(nitroLevel + 0.12f);
        }

        public void HitBoostPad()
        {
            speedMs = Mathf.Max(speedMs, (spec.EffectiveTopSpeedKmh(upgrades) / 3.6f) * 1.18f);
            nitroLevel = Mathf.Clamp01(nitroLevel + 0.18f);
            shockwaveShake = Mathf.Max(shockwaveShake, 0.35f);
        }

        public void CollectNitroBottle(bool isGold)
        {
            nitroLevel = Mathf.Clamp01(nitroLevel + (isGold ? 0.50f : 0.25f));
        }

        public void SyncTransform(float dt)
        {
            if (_spline == null) return;
            SplineFrame f = _spline.Evaluate(distanceS);
            Vector3 worldPos = f.position + f.right * lateralOffset + f.up * airY;
            transform.position = worldPos;

            Quaternion baseRot = Quaternion.LookRotation(f.forward, f.up);
            float yawDeg = (headingYawOffsetRad + driftAngleRad) * Mathf.Rad2Deg;
            float rollDeg = barrelRollActive ? barrelRollAngle : (-steerSmooth * 3.8f);
            float pitchDeg = isAirborne ? -Mathf.Clamp(airVelY * 1.4f, -14f, 16f) : (nitroStage != NitroStage.NONE ? -2.2f : 0f);
            float spinDeg = flatSpinActive ? flatSpinAngle : 0f;
            transform.rotation = baseRot * Quaternion.Euler(pitchDeg, yawDeg + spinDeg, rollDeg);

            if (rig != null)
            {
                for (int i = 0; i < 2; i++)
                    if (rig.frontSteerPivots[i] != null)
                        rig.frontSteerPivots[i].localRotation = Quaternion.Euler(0f, steerSmooth * 24f, 0f);

                for (int i = 0; i < 4; i++)
                    if (rig.wheelMeshes[i] != null)
                        rig.wheelMeshes[i].localRotation = Quaternion.Euler(wheelSpinDeg, 0f, 0f);

                if (rig.spoilerPivot != null)
                    rig.spoilerPivot.localRotation = Quaternion.Euler(spoilerDeploy * 18f, 0f, 0f);

                if (rig.taillightMaterial != null)
                {
                    float e = 1.4f + brakeIntensity * 2.8f;
                    rig.taillightMaterial.SetColor("_EmissionColor", NitroPalette.RaceRed * e);
                }

                bool showNitro = nitroStage != NitroStage.NONE && !isWrecked;
                Color coneCol = nitroStage == NitroStage.SHOCKWAVE ? NitroPalette.ShockwaveViolet
                    : nitroStage == NitroStage.PERFECT ? NitroPalette.NitroAmber
                    : NitroPalette.NeonCyan;
                if (rig.nitroConeMaterial != null)
                    rig.nitroConeMaterial.SetColor("_BaseColor", new Color(coneCol.r, coneCol.g, coneCol.b, 0.58f));

                float flicker = showNitro ? (0.85f + Mathf.Sin(Time.time * 42f) * 0.22f) : 0f;
                for (int i = 0; i < 2; i++)
                {
                    if (rig.nitroCones[i] != null)
                    {
                        rig.nitroCones[i].SetActive(showNitro);
                        if (showNitro)
                            rig.nitroCones[i].transform.localScale = new Vector3(
                                nitroStage == NitroStage.SHOCKWAVE ? 0.24f : 0.16f,
                                (nitroStage == NitroStage.SHOCKWAVE ? 1.22f : 0.78f) * flicker,
                                nitroStage == NitroStage.SHOCKWAVE ? 0.24f : 0.16f);
                    }
                }

                if (rig.driftSmokeLeft != null)
                {
                    var em = rig.driftSmokeLeft.emission;
                    em.rateOverTime = isDrifting && !isAirborne ? 28f : 0f;
                }
                if (rig.driftSmokeRight != null)
                {
                    var em = rig.driftSmokeRight.emission;
                    em.rateOverTime = isDrifting && !isAirborne ? 28f : 0f;
                }
                if (rig.nitroSparks != null)
                {
                    var em = rig.nitroSparks.emission;
                    em.rateOverTime = showNitro ? 42f : 0f;
                }
            }
        }
    }
}
