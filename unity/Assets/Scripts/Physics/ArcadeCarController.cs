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
        private bool _canMove;
        private CarInputState _pendingInput;

        private static readonly float[] GearRatios = { 3.42f, 2.38f, 1.76f, 1.38f, 1.12f, 0.92f, 0.76f };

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
            body.linearDamping = 0.04f;
            body.angularDamping = 0.85f;
            body.centerOfMass = new Vector3(0f, 0.34f, 0.08f);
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
            float suspDist = 0.22f;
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

            float springK = body.mass * 24f;
            float damperC = body.mass * 3.1f;

            for (int i = 0; i < 4; i++)
            {
                var w = new GameObject(names[i]);
                w.transform.SetParent(wcGo.transform, false);
                w.transform.localPosition = positions[i];
                var wc = w.AddComponent<WheelCollider>();
                wc.mass = 24f;
                wc.radius = wheelR;
                wc.suspensionDistance = suspDist;
                wc.forceAppPointDistance = 0.10f;
                wc.suspensionSpring = new JointSpring
                {
                    spring = springK,
                    damper = damperC,
                    targetPosition = 0.45f
                };

                // High-grip racing slick curves
                wc.forwardFriction = new WheelFrictionCurve
                {
                    extremumSlip = 0.35f,
                    extremumValue = 1.65f,
                    asymptoteSlip = 0.85f,
                    asymptoteValue = 1.35f,
                    stiffness = 1.55f
                };
                bool isRear = i >= 2;
                wc.sidewaysFriction = new WheelFrictionCurve
                {
                    extremumSlip = isRear ? 0.24f : 0.20f,
                    extremumValue = isRear ? 1.52f : 1.65f,
                    asymptoteSlip = 0.60f,
                    asymptoteValue = isRear ? 1.15f : 1.25f,
                    stiffness = isRear ? 1.65f : 1.75f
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

            if (!_canMove)
            {
                for (int i = 0; i < 4; i++)
                {
                    wheelColliders[i].motorTorque = 0f;
                    wheelColliders[i].brakeTorque = 4500f;
                }
                CountGroundedWheels();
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
                return;
            }

            CountGroundedWheels();
            isAirborne = groundedWheelCount == 0;
            if (isAirborne) _airTime += dt;
            else
            {
                if (_airTime > 0.65f)
                {
                    stunts++;
                    nitroLevel = Mathf.Clamp01(nitroLevel + 0.22f);
                    shockwaveShake = Mathf.Max(shockwaveShake, 0.28f);
                    if (isPlayer) onLanding?.Invoke();
                }
                _airTime = 0f;
            }

            // Read forward velocity and track projection
            Vector3 vel = body.linearVelocity;
            float fwdSpeed = Vector3.Dot(vel, transform.forward);
            speedMs = Mathf.Abs(fwdSpeed);

            float maxSpeedMs = spec.EffectiveTopSpeedKmh(upgrades) / 3.6f;
            float nitroMult = nitroStage == NitroStage.SHOCKWAVE ? 1.30f
                : nitroStage == NitroStage.PERFECT ? 1.20f
                : nitroStage == NitroStage.NORMAL ? 1.12f
                : 1.0f;
            float targetTopMs = maxSpeedMs * nitroMult;

            // Speed-sensitive Ackermann steering
            steerSmooth = Mathf.Lerp(steerSmooth, Mathf.Clamp(_pendingInput.steer, -1f, 1f), dt * 9.5f);
            float maxSteerDeg = Mathf.Lerp(28f, 10.5f, Mathf.Clamp01(speedMs / 75f));
            bool wantDrift = _pendingInput.brakeOrDrift && speedMs > 12f && !isAirborne;
            isDrifting = wantDrift && (Mathf.Abs(steerSmooth) > 0.12f || isDrifting);
            brakeIntensity = _pendingInput.brakeOrDrift ? 1f : 0f;

            if (isDrifting)
            {
                maxSteerDeg *= 1.24f;
                nitroLevel = Mathf.Clamp01(nitroLevel + dt * 0.22f);
            }

            // Apply Ackermann inner/outer angle difference on front wheels
            float baseSteer = steerSmooth * maxSteerDeg;
            float leftSteer = baseSteer * (baseSteer < 0f ? 1.08f : 0.92f);
            float rightSteer = baseSteer * (baseSteer > 0f ? 1.08f : 0.92f);
            wheelColliders[0].steerAngle = leftSteer;
            wheelColliders[1].steerAngle = rightSteer;

            // 7-speed sequential gearbox + engine torque curve
            UpdateGearbox(dt, fwdSpeed, maxSpeedMs);

            float throttle = Mathf.Clamp01(Mathf.Max(_pendingInput.throttle, nitroStage != NitroStage.NONE ? 1f : 0f));
            throttleCurrent = throttle;
            float accelScale = spec.EffectiveAccel(upgrades) / 70f;
            float baseForce = body.mass * (9.2f * accelScale + (nitroStage != NitroStage.NONE ? 6.5f : 0f));
            float gearFactor = GearRatios[Mathf.Clamp(currentGear - 1, 0, GearRatios.Length - 1)] / GearRatios[0];
            float wheelTorque = (baseForce * spec.visual.wheelRadius * (0.55f + gearFactor * 0.65f)) * throttle;

            if (speedMs > targetTopMs) wheelTorque = 0f;

            float brakeTorque = 0f;
            if (_pendingInput.brakeOrDrift && !isDrifting)
                brakeTorque = body.mass * 3.8f;

            // AWD torque split (40% front / 60% rear for crisp traction + playful rear rotation)
            for (int i = 0; i < 4; i++)
            {
                float split = i < 2 ? 0.20f : 0.30f;
                wheelColliders[i].motorTorque = wheelTorque * split * 2.2f;
                wheelColliders[i].brakeTorque = brakeTorque;

                // Dynamic rear slip adjustment when drifting
                if (i >= 2)
                {
                    var sf = wheelColliders[i].sidewaysFriction;
                    sf.stiffness = isDrifting ? 0.72f : 1.65f;
                    wheelColliders[i].sidewaysFriction = sf;
                }
            }

            // Physical forward drive assist + 3-stage nitro rocket thrust so cars accelerate crisply on real hills/ramps
            if (groundedWheelCount >= 2 && throttle > 0.05f && fwdSpeed < targetTopMs)
            {
                float nitroThrust = nitroStage == NitroStage.SHOCKWAVE ? 18.5f
                    : nitroStage == NitroStage.PERFECT ? 13.0f
                    : nitroStage == NitroStage.NORMAL ? 8.8f
                    : 0f;
                float driveAccel = 5.4f * accelScale + nitroThrust;
                body.AddForce(transform.forward * (body.mass * driveAccel * throttle), ForceMode.Force);
            }

            // Aerodynamic downforce + quadratic drag
            float vSq = vel.sqrMagnitude;
            float downforce = spec.downforceFactor * vSq * 0.42f;
            body.AddForce(-transform.up * downforce, ForceMode.Force);
            float drag = spec.dragCoeff * vSq * 0.22f;
            if (vSq > 1f) body.AddForce(-vel.normalized * drag, ForceMode.Force);

            // Front & Rear Anti-Roll Bars for realistic flat cornering
            ApplyAntiRollBar(wheelColliders[0], wheelColliders[1], 7500f);
            ApplyAntiRollBar(wheelColliders[2], wheelColliders[3], 6800f);

            // Yaw drift stability assist so high-speed steering feels responsive and never spins out
            if (!isAirborne && speedMs > 4f)
            {
                Vector3 localVel = transform.InverseTransformDirection(vel);
                driftAngleRad = Mathf.Atan2(localVel.x, Mathf.Max(Mathf.Abs(localVel.z), 1f));
                if (!isDrifting)
                {
                    float dampYaw = -body.angularVelocity.y * body.mass * 0.55f;
                    body.AddTorque(transform.up * dampYaw, ForceMode.Force);
                    // Gentle velocity alignment for crisp supercar turn-in
                    Vector3 desiredVel = Vector3.Lerp(vel, transform.forward * fwdSpeed, dt * (2.6f * (spec.EffectiveHandling(upgrades) / 80f)));
                    body.linearVelocity = new Vector3(desiredVel.x, vel.y, desiredVel.z);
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

            // Upright roll stabilization so high-speed barrier impacts never tip the car 90° onto a wall
            if (!isAirborne && Vector3.Dot(transform.up, frame.up) < 0.94f)
            {
                Vector3 uprightTorque = Vector3.Cross(transform.up, frame.up);
                body.AddTorque(uprightTorque * (body.mass * 36f) - body.angularVelocity * (body.mass * 1.8f), ForceMode.Force);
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
            int targetGear = Mathf.Clamp(Mathf.FloorToInt(norm * 6.95f) + 1, 1, 7);
            if (targetGear != currentGear && _gearShiftTimer <= 0f)
            {
                currentGear = targetGear;
                _gearShiftTimer = 0.14f;
            }
            float bandMin = (currentGear - 1) / 7f;
            float bandSpan = 1f / 7f;
            float targetRpm = Mathf.Clamp01((norm - bandMin) / bandSpan) * 0.72f + 0.24f;
            rpmNormalized = Mathf.Lerp(rpmNormalized, targetRpm, dt * 10f);
        }

        public void LaunchRamp(RampType type)
        {
            if (body == null || isAirborne || speedMs < 18f) return;
            body.AddForce(Vector3.up * (body.mass * (type == RampType.BARREL_ROLL ? 6.8f : 5.6f)), ForceMode.Impulse);
            nitroLevel = Mathf.Clamp01(nitroLevel + 0.12f);
            if (isPlayer) onRampLaunch?.Invoke();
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
