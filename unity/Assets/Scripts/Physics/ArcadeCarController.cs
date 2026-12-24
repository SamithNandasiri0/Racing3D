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

    /// <summary>
    /// Genuine 3D PhysX vehicle dynamics controller driven by a Rigidbody, chassis BoxCollider,
    /// and 4 WheelColliders with suspension springs/dampers, Pacejka tire friction curves,
    /// front/rear anti-roll bars, 7-speed sequential gearbox + engine torque curve,
    /// aerodynamic downforce & drag, speed-sensitive Ackermann steering, yaw stability assist,
    /// 3-stage physical nitro thrust, spline progress tracking, and automatic flip/fall recovery.
    /// </summary>
    public class ArcadeCarController : MonoBehaviour
    {
        public string racerId;
        public string badge;
        public bool isPlayer;
        public bool isAi;
        public SupercarSpec spec;
        public CarUpgradeState upgrades;
        public SupercarRigRefs rig;

        // Genuine PhysX components
        public Rigidbody body;
        public BoxCollider chassisCollider;
        public WheelCollider[] wheelColliders = new WheelCollider[4]; // FL, FR, RL, RR
        public int groundedWheelCount;
        public bool allWheelsGrounded => groundedWheelCount >= 4;

        // Live telemetry
        public float distanceS;
        public float lateralOffset;
        public float totalProgressMeters;
        public int lap = 1;
        public int rank = 1;
        public float speedMs;
        public float speedKmh => speedMs * 3.6f;
        public int currentGear = 1;
        public float rpmNormalized = 0.22f;
        public float driftAngleRad;
        public bool isDrifting;
        public float nitroLevel = 0.55f;
        public NitroStage nitroStage = NitroStage.NONE;
        public bool inPerfectZone;
        public bool isAirborne;
        public float airY;
        public bool isWrecked;
        public bool isEliminated;
        public float wreckTimer;
        public long finishTimeMs;
        public int takedowns;
        public int stunts;
        public int lastNitroSeq;
        public float steerSmooth;
        public float brakeIntensity;
        public float shockwaveShake;
        public float throttleCurrent;

        // Advanced Newtonian telemetry
        public float slipstreamFactor;
        public float downforceN;
        public float brakeTemp;
        public float lateralG;
        public float longitudinalG;
        public float biomeGripMultiplier = 1.0f;
        public bool justShiftedUp;
        public bool onKerb;
        public bool activeStunt360;

        // Player SFX callbacks wired by RaceManager -> ProceduralAudioSynth
        public System.Action<float> onCollision;
        public System.Action onBoostPad;
        public System.Action onRampLaunch;
        public System.Action onLanding;
        public System.Action<bool> onBottlePickup;

        private TrackSpline _spline;
        private float _perfectWindowTimer;
        private float _prevWrappedS;
        private float _airTime;
        private float _upsideDownTimer;
        private float _gearShiftTimer;
        private float _shiftCutTimer;
        private float _rampCooldown;
        private float _rearSideStiff = 1.65f;
        private float _baseForwardStiff = 1.55f;
        private float _baseFrontSideStiff = 1.72f;
        private float _baseRearSideStiff = 1.65f;
        private float _arbFrontStiff = 7500f;
        private float _arbRearStiff = 6800f;
        private Vector3 _prevVelocity;
        private float _chassisPitch;
        private float _chassisRoll;
        private float _chassisHeave;
        private float _chassisHeaveVel;
        private float _stuntSpinProgress;
        private float _stuntSpinDuration;
        private bool _stuntIsBarrelRoll;
        private bool _shiftBackfirePending;
        private bool _canMove;
        private CarInputState _pendingInput;

        private static readonly float[] GearRatios = { 3.42f, 2.38f, 1.76f, 1.38f, 1.12f, 0.92f, 0.76f };

        /// <summary>
        /// Authentic bell-shaped engine torque multiplier (0.70..1.10) keyed by EngineType and normalized RPM.
        /// </summary>
        public static float EvaluateEngineTorque(EngineType engineType, float rpm01)
        {
            float r = Mathf.Clamp01(rpm01);
            switch (engineType)
            {
                case EngineType.V6_TT:
                    return 0.78f + 0.30f * Mathf.Exp(-Mathf.Pow((r - 0.56f) / 0.36f, 2f));
                case EngineType.FLAT_6:
                    return 0.72f + 0.36f * Mathf.Exp(-Mathf.Pow((r - 0.74f) / 0.32f, 2f));
                case EngineType.V8_HYBRID:
                    // Instant e-motor torque fill low down + twin-turbo peak
                    return Mathf.Lerp(1.06f, 0.88f, r * 0.65f) + 0.14f * Mathf.Exp(-Mathf.Pow((r - 0.68f) / 0.28f, 2f));
                case EngineType.V8_TT:
                    return 0.80f + 0.30f * Mathf.Exp(-Mathf.Pow((r - 0.58f) / 0.35f, 2f));
                case EngineType.V10:
                    return 0.70f + 0.39f * Mathf.Exp(-Mathf.Pow((r - 0.78f) / 0.30f, 2f));
                case EngineType.V12:
                    return 0.68f + 0.42f * Mathf.Exp(-Mathf.Pow((r - 0.84f) / 0.28f, 2f));
                case EngineType.W16:
                    return 0.88f + 0.22f * Mathf.Exp(-Mathf.Pow((r - 0.60f) / 0.42f, 2f));
                default:
                    return 0.80f + 0.25f * Mathf.Exp(-Mathf.Pow((r - 0.65f) / 0.35f, 2f));
            }
        }

        /// <summary>
        /// Aerodynamic slipstream wake strength (0..1) behind a rival within [2.2m, 32m] longitudinally and +-3.8m laterally.
        /// </summary>
        public static float ComputeSlipstreamFactor(float deltaForwardM, float lateralDeltaM, float speedKmh)
        {
            if (speedKmh < 100f || deltaForwardM < 2.2f || deltaForwardM > 32f) return 0f;
            float absLat = Mathf.Abs(lateralDeltaM);
            if (absLat > 3.8f) return 0f;
            float distFactor = 1f - Mathf.Clamp01((deltaForwardM - 4.0f) / 28.0f);
            float coneFactor = 1f - Mathf.Clamp01(absLat / 3.8f);
            float speedFactor = Mathf.Clamp01((speedKmh - 100f) / 140f);
            return Mathf.Clamp01(distFactor * coneFactor * speedFactor * 1.15f);
        }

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
            currentGear = 1;
            rpmNormalized = 0.20f;
            nitroLevel = 0.60f;
            nitroStage = NitroStage.NONE;
            isAirborne = false;
            airY = 0f;
            isWrecked = false;
            isEliminated = false;
            finishTimeMs = 0L;
            takedowns = 0;
            stunts = 0;

            SetupPhysxVehicle();
            PlaceOnSpline(distanceS, lateralOffset, 0.16f);
        }

        private void SetupPhysxVehicle()
        {
            // Configure low-CG Rigidbody for realistic weight transfer without easy flipping
            body = GetComponent<Rigidbody>();
            if (body == null) body = gameObject.AddComponent<Rigidbody>();
            body.mass = Mathf.Clamp(spec.massKg, 1100f, 2200f);
            body.linearDamping = 0.025f;
            body.angularDamping = 1.15f;
            body.centerOfMass = new Vector3(0f, 0.28f, 0.04f);
            body.interpolation = RigidbodyInterpolation.Interpolate;
            body.collisionDetectionMode = CollisionDetectionMode.ContinuousDynamic;
            body.maxAngularVelocity = 5.5f;

            // Chassis BoxCollider (elevated above wheel contact height to never scrape asphalt)
            chassisCollider = GetComponent<BoxCollider>();
            if (chassisCollider == null) chassisCollider = gameObject.AddComponent<BoxCollider>();
            float cw = rig != null ? Mathf.Clamp(rig.bodyWidth * 0.90f, 1.55f, 2.15f) : spec.visual.bodyWidth * 0.90f;
            float ch = rig != null ? Mathf.Clamp(rig.bodyHeight * 0.56f, 0.58f, 0.88f) : 0.68f;
            float cl = rig != null ? Mathf.Clamp(rig.bodyLength * 0.90f, 3.7f, 4.9f) : spec.visual.bodyLength * 0.90f;
            chassisCollider.center = new Vector3(0f, 0.62f + ch * 0.35f, 0f);
            chassisCollider.size = new Vector3(cw, ch, cl);

            // Create 4 WheelColliders with tuned suspension & Pacejka grip
            var wcRoot = transform.Find("WheelColliders");
            if (wcRoot != null) DestroyImmediate(wcRoot.gameObject);
            var wcGo = new GameObject("WheelColliders");
            wcGo.transform.SetParent(transform, false);

            float halfTrack = Mathf.Clamp((rig != null ? rig.bodyWidth : spec.visual.bodyWidth) * 0.42f, 0.72f, 0.92f);
            float halfBase = Mathf.Clamp((rig != null ? rig.bodyLength : spec.visual.bodyLength) * 0.295f, 1.18f, 1.55f);
            float wheelR = rig != null && rig.hasSeparatedWheels
                ? Mathf.Clamp(rig.wheelRadius, 0.30f, 0.54f)
                : Mathf.Clamp(spec.visual.wheelRadius, 0.32f, 0.40f);
            float suspDist = 0.17f;
            float mountY = wheelR + suspDist * 0.65f;

            Vector3[] positions =
            {
                new Vector3(-halfTrack, mountY,  halfBase), // FL
                new Vector3( halfTrack, mountY,  halfBase), // FR
                new Vector3(-halfTrack, mountY, -halfBase), // RL
                new Vector3( halfTrack, mountY, -halfBase), // RR
            };
            if (rig != null && rig.hasSeparatedWheels)
            {
                for (int i = 0; i < 4; i++)
                {
                    if (rig.wheelMeshes[i] != null)
                    {
                        Vector3 lp = transform.InverseTransformPoint(rig.wheelMeshes[i].position);
                        positions[i] = new Vector3(lp.x, lp.y + suspDist * 0.45f, lp.z);
                    }
                }
            }
            string[] names = { "WC_FL", "WC_FR", "WC_RL", "WC_RR" };

            // Motorsport natural-frequency suspension (fn = 2.25..2.90 Hz, zeta = 0.72)
            float cornerMass = body.mass * 0.25f;
            float fn = 2.25f + (int)spec.carClass * 0.21f;
            float omega = 2f * Mathf.PI * fn;
            float springK = cornerMass * omega * omega;
            float damperC = 2f * 0.72f * Mathf.Sqrt(springK * cornerMass);
            float hndScale = Mathf.Clamp(spec.EffectiveHandling(upgrades) / 80f, 0.75f, 1.35f);
            _arbFrontStiff = springK * 0.42f * hndScale;
            _arbRearStiff = springK * 0.38f * hndScale;
            _baseForwardStiff = 1.55f;
            _baseFrontSideStiff = 1.76f;
            _baseRearSideStiff = 1.66f;
            _rearSideStiff = _baseRearSideStiff;

            for (int i = 0; i < 4; i++)
            {
                var w = new GameObject(names[i]);
                w.transform.SetParent(wcGo.transform, false);
                w.transform.localPosition = positions[i];
                var wc = w.AddComponent<WheelCollider>();
                wc.mass = 24f;
                wc.radius = wheelR;
                wc.suspensionDistance = suspDist;
                wc.forceAppPointDistance = 0.08f;
                wc.suspensionSpring = new JointSpring
                {
                    spring = springK,
                    damper = damperC,
                    targetPosition = 0.48f
                };

                // High-grip motorsport slick Pacejka curves
                wc.forwardFriction = new WheelFrictionCurve
                {
                    extremumSlip = 0.32f,
                    extremumValue = 1.68f,
                    asymptoteSlip = 0.85f,
                    asymptoteValue = 1.38f,
                    stiffness = _baseForwardStiff
                };
                bool isRear = i >= 2;
                wc.sidewaysFriction = new WheelFrictionCurve
                {
                    extremumSlip = isRear ? 0.24f : 0.20f,
                    extremumValue = isRear ? 1.56f : 1.68f,
                    asymptoteSlip = 0.62f,
                    asymptoteValue = isRear ? 1.20f : 1.28f,
                    stiffness = isRear ? _baseRearSideStiff : _baseFrontSideStiff
                };
                wheelColliders[i] = wc;
            }

            // Ensure visual model sits cleanly inside WheelCollider travel
            if (rig != null && rig.chassisPivot != null)
                rig.chassisPivot.localPosition = Vector3.zero;
        }

        private void PlaceOnSpline(float s, float lat, float extraHeight)
        {
            if (_spline == null) return;
            SplineFrame f = _spline.Evaluate(s);
            Vector3 pos = f.position + f.right * lat + f.up * extraHeight;
            Quaternion rot = Quaternion.LookRotation(f.forward, f.up);
            transform.SetPositionAndRotation(pos, rot);
            if (body != null)
            {
                body.position = pos;
                body.rotation = rot;
                body.linearVelocity = Vector3.zero;
                body.angularVelocity = Vector3.zero;
            }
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
            wreckTimer = 1.4f;
            nitroStage = NitroStage.NONE;
            shockwaveShake = 1.0f;
            if (body != null)
            {
                body.linearVelocity *= 0.32f;
                body.angularVelocity += Vector3.up * 2.2f;
            }
        }

        public void StepSimulation(float dt, CarInputState input, bool canMove)
        {
            _pendingInput = input;
            _canMove = canMove;

            if (shockwaveShake > 0f) shockwaveShake = Mathf.Max(0f, shockwaveShake - dt * 2.8f);
            if (input.nitroTapSeq != lastNitroSeq)
            {
                lastNitroSeq = input.nitroTapSeq;
                if (canMove) TriggerNitroTap();
            }

            UpdateVisualFx(dt);
        }

        private void FixedUpdate()
        {
            if (_spline == null || body == null || wheelColliders == null || wheelColliders[0] == null || isEliminated)
                return;

            float dt = Time.fixedDeltaTime;
            if (_rampCooldown > 0f) _rampCooldown -= dt;
            if (_shiftCutTimer > 0f) _shiftCutTimer -= dt;
            justShiftedUp = false;

            if (!_canMove)
            {
                for (int i = 0; i < 4; i++)
                {
                    wheelColliders[i].motorTorque = 0f;
                    wheelColliders[i].brakeTorque = 4500f;
                }
                CountGroundedWheels();
                _prevVelocity = body.linearVelocity;
                return;
            }

            if (isWrecked)
            {
                wreckTimer -= dt;
                for (int i = 0; i < 4; i++)
                {
                    wheelColliders[i].motorTorque = 0f;
                    wheelColliders[i].brakeTorque = 2400f;
                }
                if (wreckTimer <= 0f)
                {
                    isWrecked = false;
                    PlaceOnSpline(distanceS, Mathf.Clamp(lateralOffset * 0.4f, -3f, 3f), 0.35f);
                }
                _prevVelocity = body.linearVelocity;
                return;
            }

            CountGroundedWheels();
            isAirborne = groundedWheelCount == 0;
            if (isAirborne) _airTime += dt;
            else
            {
                if (_airTime > 0.55f)
                {
                    stunts++;
                    nitroLevel = Mathf.Clamp01(nitroLevel + 0.24f);
                    shockwaveShake = Mathf.Max(shockwaveShake, 0.32f);
                    _chassisHeaveVel -= Mathf.Clamp(_airTime * 0.65f, 0.35f, 1.35f);
                    activeStunt360 = false;
                    _stuntSpinProgress = 0f;
                    if (isPlayer) onLanding?.Invoke();
                }
                _airTime = 0f;
            }

            // Read forward velocity & compute real longitudinal / lateral G-forces
            Vector3 vel = body.linearVelocity;
            Vector3 worldAccel = (vel - _prevVelocity) / Mathf.Max(0.001f, dt);
            _prevVelocity = vel;
            longitudinalG = Mathf.Lerp(longitudinalG, Mathf.Clamp(Vector3.Dot(worldAccel, transform.forward) / 9.81f, -2.5f, 2.5f), dt * 10f);
            lateralG = Mathf.Lerp(lateralG, Mathf.Clamp(Vector3.Dot(worldAccel, transform.right) / 9.81f, -2.8f, 2.8f), dt * 10f);

            float fwdSpeed = Vector3.Dot(vel, transform.forward);
            speedMs = Mathf.Abs(fwdSpeed);

            float maxSpeedMs = spec.EffectiveTopSpeedKmh(upgrades) / 3.6f;
            float slipBoost = 1f + 0.065f * slipstreamFactor;
            float nitroMult = nitroStage == NitroStage.SHOCKWAVE ? 1.30f
                : nitroStage == NitroStage.PERFECT ? 1.20f
                : nitroStage == NitroStage.NORMAL ? 1.12f
                : 1.0f;
            float targetTopMs = maxSpeedMs * nitroMult * slipBoost;

            // Speed-sensitive Ackermann steering
            steerSmooth = Mathf.Lerp(steerSmooth, Mathf.Clamp(_pendingInput.steer, -1f, 1f), dt * 9.5f);
            float maxSteerDeg = Mathf.Lerp(28f, 10.5f, Mathf.Clamp01(speedMs / 75f));

            // Separate straight-line ABS braking (|steer| < 0.22) from cornering drift initiation
            bool absStraightBrake = _pendingInput.brakeOrDrift && !isAirborne && Mathf.Abs(_pendingInput.steer) < 0.22f && !isDrifting;
            bool wantDrift = _pendingInput.brakeOrDrift && speedMs > 14f && !isAirborne && !absStraightBrake;
            isDrifting = wantDrift && (Mathf.Abs(steerSmooth) > 0.14f || (isDrifting && speedMs > 11f));
            brakeIntensity = absStraightBrake ? 1f : (isDrifting ? 0.35f : 0f);

            // Thermal brake rotor heating & airflow cooling
            if (absStraightBrake && speedMs > 4f)
                brakeTemp = Mathf.MoveTowards(brakeTemp, 1f, 2.2f * dt);
            else
                brakeTemp = Mathf.MoveTowards(brakeTemp, 0f, (0.35f + speedMs * 0.015f) * dt);

            if (isDrifting)
            {
                maxSteerDeg *= 1.24f;
                float slipGain = Mathf.Clamp01(Mathf.Abs(driftAngleRad) / 0.45f);
                nitroLevel = Mathf.Clamp01(nitroLevel + dt * (0.14f + 0.14f * slipGain));
            }
            if (slipstreamFactor > 0.05f)
                nitroLevel = Mathf.Clamp01(nitroLevel + dt * 0.024f * slipstreamFactor);

            // Apply Ackermann inner/outer angle difference on front wheels
            float baseSteer = steerSmooth * maxSteerDeg;
            float leftSteer = baseSteer * (baseSteer < 0f ? 1.08f : 0.92f);
            float rightSteer = baseSteer * (baseSteer > 0f ? 1.08f : 0.92f);
            wheelColliders[0].steerAngle = leftSteer;
            wheelColliders[1].steerAngle = rightSteer;

            // 7-speed hysteresis dual-clutch gearbox + engine-specific torque curve
            UpdateGearbox(dt, fwdSpeed, maxSpeedMs);

            float throttle = Mathf.Clamp01(Mathf.Max(_pendingInput.throttle, nitroStage != NitroStage.NONE ? 1f : 0f));
            throttleCurrent = throttle;
            float shiftCut = _shiftCutTimer > 0f ? 0.25f : 1f;
            float accelScale = spec.EffectiveAccel(upgrades) / 70f;
            float torqueCurve = EvaluateEngineTorque(spec.engineType, rpmNormalized);
            float baseForce = body.mass * (9.5f * accelScale * torqueCurve + (nitroStage != NitroStage.NONE ? 6.8f : 0f));
            float gearFactor = GearRatios[Mathf.Clamp(currentGear - 1, 0, GearRatios.Length - 1)] / GearRatios[0];
            float wheelTorque = (baseForce * spec.visual.wheelRadius * (0.58f + gearFactor * 0.62f)) * throttle * shiftCut;

            if (speedMs > targetTopMs) wheelTorque = 0f;

            // Front-biased ABS braking torque (65% front / 35% rear)
            float frontBrake = absStraightBrake ? body.mass * 3.1f : 0f;
            float rearBrake = absStraightBrake ? body.mass * 1.65f : 0f;

            // Aerodynamic downforce scales real tire grip with v^2
            float vSq = vel.sqrMagnitude;
            downforceN = spec.downforceFactor * vSq * 0.45f;
            body.AddForce(-transform.up * downforceN, ForceMode.Force);
            float aeroGripBoost = Mathf.Clamp(downforceN / (body.mass * 9.81f * 2.4f), 0f, 0.34f);

            // Smooth progressive rear lateral stiffness transition (zero 1-frame snap high-side)
            float targetRearStiff = isDrifting ? 0.84f : _baseRearSideStiff;
            float stiffRate = isDrifting ? 5.2f : 3.5f;
            _rearSideStiff = Mathf.MoveTowards(_rearSideStiff, targetRearStiff, stiffRate * dt);
            float gripEnv = biomeGripMultiplier * (1f + aeroGripBoost);

            // AWD torque split (40% front / 60% rear)
            for (int i = 0; i < 4; i++)
            {
                bool isRear = i >= 2;
                float split = isRear ? 0.30f : 0.20f;
                wheelColliders[i].motorTorque = wheelTorque * split * 2.2f;
                wheelColliders[i].brakeTorque = isRear ? rearBrake : frontBrake;

                var ff = wheelColliders[i].forwardFriction;
                ff.stiffness = _baseForwardStiff * gripEnv;
                wheelColliders[i].forwardFriction = ff;

                var sf = wheelColliders[i].sidewaysFriction;
                sf.stiffness = (isRear ? _rearSideStiff : _baseFrontSideStiff) * gripEnv;
                wheelColliders[i].sidewaysFriction = sf;
            }

            // Physical forward drive assist + 3-stage nitro rocket thrust
            if (groundedWheelCount >= 2 && throttle > 0.05f && fwdSpeed < targetTopMs)
            {
                float nitroThrust = nitroStage == NitroStage.SHOCKWAVE ? 19.0f
                    : nitroStage == NitroStage.PERFECT ? 13.4f
                    : nitroStage == NitroStage.NORMAL ? 9.0f
                    : 0f;
                float driveAccel = (5.6f * accelScale * torqueCurve * shiftCut) + nitroThrust;
                body.AddForce(transform.forward * (body.mass * driveAccel * throttle), ForceMode.Force);
            }

            // Quadratic aerodynamic drag with slipstream drafting reduction (up to -32%)
            float dragMult = 1f - 0.32f * slipstreamFactor;
            float drag = spec.dragCoeff * vSq * 0.22f * dragMult;
            if (vSq > 1f) body.AddForce(-vel.normalized * drag, ForceMode.Force);

            // Handling-scaled Front & Rear Anti-Roll Bars
            ApplyAntiRollBar(wheelColliders[0], wheelColliders[1], _arbFrontStiff);
            ApplyAntiRollBar(wheelColliders[2], wheelColliders[3], _arbRearStiff);

            // Newtonian yaw stability torque & self-aligning drift counter-steer (zero velocity lerp overwrite!)
            if (!isAirborne && speedMs > 4f)
            {
                Vector3 localVel = transform.InverseTransformDirection(vel);
                driftAngleRad = Mathf.Atan2(localVel.x, Mathf.Max(Mathf.Abs(localVel.z), 1f));
                float hndScale = Mathf.Clamp(spec.EffectiveHandling(upgrades) / 80f, 0.75f, 1.35f);
                if (!isDrifting)
                {
                    // Physical ESP yaw damping + lateral tire cornering stabilization force
                    float dampYaw = -body.angularVelocity.y * body.mass * 0.85f * hndScale;
                    body.AddTorque(transform.up * dampYaw, ForceMode.Force);
                    float latStabilize = -localVel.x * body.mass * (1.85f * hndScale);
                    body.AddForce(transform.right * latStabilize, ForceMode.Force);
                }
                else
                {
                    // Progressive counter-steer self-aligning torque so drifts feel heroic & controllable
                    float selfAlign = -driftAngleRad * body.mass * 1.45f;
                    float yawDamp = -body.angularVelocity.y * body.mass * 0.45f;
                    body.AddTorque(transform.up * (selfAlign + yawDamp), ForceMode.Force);
                }
            }

            // Update nitro fuel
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
                else inPerfectZone = false;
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
                if (speedMs > 28f) nitroLevel = Mathf.Clamp01(nitroLevel + dt * 0.025f);
            }

            // Project position back onto spline for rank/lap/AI/HUD telemetry
            SplineFrame frame = _spline.ProjectNearest(transform.position, distanceS, out float signedLat);
            float prevS = _prevWrappedS;
            float newS = frame.distanceS;
            float ds = newS - prevS;
            if (ds < -_spline.TotalLength * 0.5f) ds += _spline.TotalLength;
            if (ds > _spline.TotalLength * 0.5f) ds -= _spline.TotalLength;
            totalProgressMeters += ds;
            distanceS = newS;
            lateralOffset = signedLat;
            airY = Mathf.Max(0f, transform.position.y - frame.position.y);

            if (prevS > _spline.TotalLength * 0.75f && newS < _spline.TotalLength * 0.25f)
                lap++;
            _prevWrappedS = newS;

            // Smooth guardrail scrape deflection prevents climbing vertical barrier MeshColliders
            float safeEdge = frame.halfWidth - 1.25f;
            if (Mathf.Abs(lateralOffset) > safeEdge)
            {
                float sideSign = Mathf.Sign(lateralOffset);
                Vector3 outward = frame.right * sideSign;
                float outSpeed = Vector3.Dot(body.linearVelocity, outward);
                if (outSpeed > 0f)
                {
                    body.linearVelocity -= outward * (outSpeed * 1.15f);
                    if (isPlayer && outSpeed > 4.5f) onCollision?.Invoke(Mathf.Clamp01(outSpeed / 24f));
                }
                body.AddForce(-outward * (body.mass * 24f), ForceMode.Force);
                Vector3 flatFwd = Vector3.ProjectOnPlane(transform.forward, frame.up).normalized;
                Vector3 alignAxis = Vector3.Cross(flatFwd, frame.forward);
                body.AddTorque(alignAxis * (body.mass * 14f), ForceMode.Force);
            }

            // Upright roll stabilization on ground + gentle attitude leveling in mid-air
            float upDot = Vector3.Dot(transform.up, frame.up);
            onKerb = !isAirborne && Mathf.Abs(lateralOffset) > frame.halfWidth - 0.65f && speedMs > 8f;
            if (!isAirborne && upDot < 0.94f)
            {
                Vector3 uprightTorque = Vector3.Cross(transform.up, frame.up);
                body.AddTorque(uprightTorque * (body.mass * 36f) - body.angularVelocity * (body.mass * 1.8f), ForceMode.Force);
            }
            else if (isAirborne)
            {
                Vector3 airAlign = Vector3.Cross(transform.up, Vector3.up);
                body.AddTorque(airAlign * (body.mass * 10.5f) - body.angularVelocity * (body.mass * 2.2f), ForceMode.Force);
            }

            // Keep cars inside playable corridor if a fast impact pushes them over a guardrail
            float hardWall = frame.halfWidth + 2.4f;
            if (Mathf.Abs(lateralOffset) > hardWall || transform.position.y < frame.position.y - 14f)
            {
                PlaceOnSpline(distanceS, Mathf.Clamp(lateralOffset, -frame.halfWidth + 2f, frame.halfWidth - 2f), 0.35f);
                body.linearVelocity = frame.forward * Mathf.Max(speedMs * 0.55f, 10f);
            }

            // Automatic flip recovery
            if (transform.up.y < 0.35f && speedMs < 6f)
            {
                _upsideDownTimer += dt;
                if (_upsideDownTimer > 1.25f)
                {
                    _upsideDownTimer = 0f;
                    PlaceOnSpline(distanceS, Mathf.Clamp(lateralOffset, -frame.halfWidth + 2f, frame.halfWidth - 2f), 0.45f);
                }
            }
            else _upsideDownTimer = 0f;
        }

        private void ApplyAntiRollBar(WheelCollider left, WheelCollider right, float stiffness)
        {
            float travelL = 1.0f;
            float travelR = 1.0f;
            bool groundedL = left.GetGroundHit(out WheelHit hitL);
            if (groundedL)
                travelL = (-left.transform.InverseTransformPoint(hitL.point).y - left.radius) / Mathf.Max(0.01f, left.suspensionDistance);
            bool groundedR = right.GetGroundHit(out WheelHit hitR);
            if (groundedR)
                travelR = (-right.transform.InverseTransformPoint(hitR.point).y - right.radius) / Mathf.Max(0.01f, right.suspensionDistance);

            float antiRollForce = (travelL - travelR) * stiffness;
            if (groundedL) body.AddForceAtPosition(left.transform.up * -antiRollForce, left.transform.position);
            if (groundedR) body.AddForceAtPosition(right.transform.up * antiRollForce, right.transform.position);
        }

        private void CountGroundedWheels()
        {
            int count = 0;
            for (int i = 0; i < 4; i++)
                if (wheelColliders[i] != null && wheelColliders[i].isGrounded) count++;
            groundedWheelCount = count;
        }

        private void UpdateGearbox(float dt, float fwdSpeed, float maxSpeedMs)
        {
            if (_gearShiftTimer > 0f) _gearShiftTimer -= dt;
            float norm = Mathf.Clamp01(Mathf.Abs(fwdSpeed) / Mathf.Max(10f, maxSpeedMs));
            float bandSpan = 1f / 7f;
            float rawBand = (norm - (currentGear - 1) * bandSpan) / bandSpan;

            if (_gearShiftTimer <= 0f)
            {
                if (rawBand > 0.91f && currentGear < 7)
                {
                    currentGear++;
                    _gearShiftTimer = 0.22f;
                    _shiftCutTimer = spec.engineType == EngineType.V8_HYBRID ? 0.032f : 0.065f;
                    justShiftedUp = true;
                    _shiftBackfirePending = true;
                }
                else if (rawBand < 0.44f && currentGear > 1 && norm < 0.90f)
                {
                    currentGear--;
                    _gearShiftTimer = 0.18f;
                }
            }

            float bandMin = (currentGear - 1) * bandSpan;
            float targetRpm = Mathf.Clamp01((norm - bandMin) / bandSpan) * 0.72f + 0.24f;
            rpmNormalized = Mathf.Lerp(rpmNormalized, targetRpm, dt * 11f);
        }

        public void LaunchRamp(RampType type)
        {
            if (body == null || isAirborne || speedMs < 18f || _rampCooldown > 0f) return;
            _rampCooldown = 0.65f;
            body.AddForce(Vector3.up * (body.mass * (type == RampType.BARREL_ROLL ? 7.2f : 5.8f)), ForceMode.Impulse);
            nitroLevel = Mathf.Clamp01(nitroLevel + 0.14f);
            if (type == RampType.BARREL_ROLL || isDrifting)
            {
                activeStunt360 = true;
                _stuntIsBarrelRoll = (type == RampType.BARREL_ROLL);
                _stuntSpinProgress = 0f;
                _stuntSpinDuration = _stuntIsBarrelRoll ? 1.05f : 0.85f;
            }
            if (isPlayer) onRampLaunch?.Invoke();
        }

        private void OnCollisionEnter(Collision collision)
        {
            if (collision == null || rig == null || isEliminated) return;
            float relSpeed = collision.relativeVelocity.magnitude;
            if (relSpeed < 5.5f) return;

            if (rig.impactSparks != null && collision.contactCount > 0)
            {
                rig.impactSparks.transform.position = collision.GetContact(0).point;
                rig.impactSparks.Emit(Mathf.Clamp(Mathf.RoundToInt(relSpeed * 1.4f), 8, 28));
            }
            float intensity = Mathf.Clamp01(relSpeed / 24f);
            shockwaveShake = Mathf.Max(shockwaveShake, intensity * 0.55f);
            if (isPlayer) onCollision?.Invoke(intensity);
        }

        public void HitBoostPad()
        {
            if (body == null) return;
            float target = (spec.EffectiveTopSpeedKmh(upgrades) / 3.6f) * 1.15f;
            if (body.linearVelocity.magnitude < target)
                body.AddForce(transform.forward * (body.mass * 12f), ForceMode.Impulse);
            nitroLevel = Mathf.Clamp01(nitroLevel + 0.18f);
            shockwaveShake = Mathf.Max(shockwaveShake, 0.35f);
            if (isPlayer) onBoostPad?.Invoke();
        }

        public void CollectNitroBottle(bool isGold)
        {
            nitroLevel = Mathf.Clamp01(nitroLevel + (isGold ? 0.50f : 0.25f));
            if (isPlayer) onBottlePickup?.Invoke(isGold);
        }

        private void UpdateVisualFx(float dt)
        {
            if (rig == null) return;

            if (rig.taillightMaterial != null)
            {
                float e = 1.6f + brakeIntensity * 3.0f;
                rig.taillightMaterial.SetColor("_EmissionColor", NitroPalette.RaceRed * e);
            }

            bool showNitro = nitroStage != NitroStage.NONE && !isWrecked;
            Color coneCol = nitroStage == NitroStage.SHOCKWAVE ? NitroPalette.ShockwaveViolet
                : nitroStage == NitroStage.PERFECT ? NitroPalette.NitroAmber
                : NitroPalette.NeonCyan;
            if (rig.nitroConeMaterial != null)
            {
                rig.nitroConeMaterial.SetColor("_BaseColor", new Color(coneCol.r, coneCol.g, coneCol.b, 0.55f));
            }

            float flicker = showNitro ? (0.85f + Mathf.Sin(Time.time * 42f) * 0.20f) : 0f;
            for (int i = 0; i < 2; i++)
            {
                if (rig.nitroCones[i] != null)
                {
                    rig.nitroCones[i].SetActive(showNitro);
                    if (showNitro)
                        rig.nitroCones[i].transform.localScale = new Vector3(
                            nitroStage == NitroStage.SHOCKWAVE ? 0.11f : 0.075f,
                            (nitroStage == NitroStage.SHOCKWAVE ? 0.44f : 0.28f) * flicker,
                            nitroStage == NitroStage.SHOCKWAVE ? 0.11f : 0.075f);
                }
            }

            if (rig.driftSmokeLeft != null)
            {
                var em = rig.driftSmokeLeft.emission;
                em.rateOverTime = isDrifting && !isAirborne ? 32f : 0f;
            }
            if (rig.driftSmokeRight != null)
            {
                var em = rig.driftSmokeRight.emission;
                em.rateOverTime = isDrifting && !isAirborne ? 32f : 0f;
            }
            if (rig.nitroSparks != null)
            {
                var em = rig.nitroSparks.emission;
                em.rateOverTime = showNitro ? 46f : 0f;
            }

            bool emitSkid = isDrifting && groundedWheelCount >= 2;
            if (rig.skidLeft != null) rig.skidLeft.emitting = emitSkid;
            if (rig.skidRight != null) rig.skidRight.emitting = emitSkid;

            // Spring-damped secondary chassis motion (squat, dive, cornering roll, landing heave, 360° air stunts)
            if (rig.chassisPivot != null)
            {
                float targetPitch = Mathf.Clamp(-longitudinalG * 1.65f, -2.4f, 2.8f);
                if (nitroStage != NitroStage.NONE) targetPitch -= 0.75f;
                float targetRoll = Mathf.Clamp(-lateralG * 1.95f, -3.8f, 3.8f);
                _chassisPitch = Mathf.Lerp(_chassisPitch, targetPitch, dt * 8.5f);
                _chassisRoll = Mathf.Lerp(_chassisRoll, targetRoll, dt * 8.5f);

                // Spring-damper landing compression / rebound heave
                float springForce = -_chassisHeave * 95f - _chassisHeaveVel * 12f;
                _chassisHeaveVel += springForce * dt;
                _chassisHeave = Mathf.Clamp(_chassisHeave + _chassisHeaveVel * dt, -0.14f, 0.08f);

                // Subtle high-RPM engine micro-vibration
                float vib = (rpmNormalized > 0.78f && !isAirborne) ? Mathf.Sin(Time.time * 78f) * 0.004f * (rpmNormalized - 0.75f) : 0f;
                rig.chassisPivot.localPosition = new Vector3(0f, _chassisHeave + vib, 0f);

                float stuntRoll = 0f;
                float stuntYaw = 0f;
                if (activeStunt360)
                {
                    _stuntSpinProgress = Mathf.Clamp01(_stuntSpinProgress + dt / Mathf.Max(0.4f, _stuntSpinDuration));
                    float ease = _stuntSpinProgress * _stuntSpinProgress * (3f - 2f * _stuntSpinProgress);
                    if (_stuntIsBarrelRoll) stuntRoll = ease * 360f;
                    else stuntYaw = ease * 360f;
                    if (_stuntSpinProgress >= 1f) activeStunt360 = false;
                }
                rig.chassisPivot.localRotation = Quaternion.Euler(_chassisPitch, stuntYaw, _chassisRoll + stuntRoll);
            }

            // Thermal brake rotor glow, F1 rain strobe & gearshift exhaust backfire flash
            RealCarAssembler.UpdateDynamicVisuals(rig, speedKmh, brakeIntensity > 0.1f, nitroStage, brakeTemp, _shiftBackfirePending);
            _shiftBackfirePending = false;

            // Drive separated multi-part 3D wheel meshes from real PhysX WheelCollider world poses
            if (rig.hasSeparatedWheels && wheelColliders != null && rig.wheelMeshes != null)
            {
                for (int i = 0; i < 4; i++)
                {
                    if (wheelColliders[i] != null && rig.wheelMeshes[i] != null)
                    {
                        wheelColliders[i].GetWorldPose(out Vector3 wPos, out Quaternion wRot);
                        rig.wheelMeshes[i].SetPositionAndRotation(wPos, wRot);
                    }
                }
            }
        }
    }
}
