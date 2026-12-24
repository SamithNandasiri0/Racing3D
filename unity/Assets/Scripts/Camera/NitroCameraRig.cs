using NitroApex.Core;
using NitroApex.Physics;
using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.Rendering.Universal;

namespace NitroApex.CameraSystem
{
    public class NitroCameraRig : MonoBehaviour
    {
        public Camera targetCamera;
        public CameraMode mode = CameraMode.CHASE_CLOSE;

        private float _showroomYaw = 148f;
        private float _showroomPitch = 13f;
        private float _showroomTargetYaw = 148f;
        private float _showroomTargetPitch = 13f;
        private Vector3 _velocity;
        private float _currentFov = 62f;
        private float _currentRoll;
        private float _trauma;
        private float _shiftKick;
        private Vector3 _blendedFwd = Vector3.forward;

        // Runtime URP Volume overrides modulated dynamically with speed & Nitro
        private bool _volumeBound;
        private ChromaticAberration _chromAb;
        private LensDistortion _lensDist;
        private Vignette _vignette;
        private Bloom _bloom;

        public void AddTrauma(float amount) => _trauma = Mathf.Clamp01(_trauma + amount);

        private void EnsureVolumeRefs()
        {
            if (_volumeBound) return;
            _volumeBound = true;
            var vol = FindFirstObjectByType<Volume>();
            if (vol == null || vol.profile == null) return;
            vol.profile.TryGet(out _chromAb);
            vol.profile.TryGet(out _lensDist);
            vol.profile.TryGet(out _vignette);
            vol.profile.TryGet(out _bloom);
        }

        private void ApplyPostFx(float speedRatio, float nitroIntensity, float dt)
        {
            EnsureVolumeRefs();
            float fx = Mathf.Clamp01(speedRatio * 0.55f + nitroIntensity * 0.72f);
            if (_chromAb != null)
                _chromAb.intensity.value = Mathf.Lerp(_chromAb.intensity.value, fx * 0.28f, dt * 8f);
            if (_lensDist != null)
                _lensDist.intensity.value = Mathf.Lerp(_lensDist.intensity.value, -fx * 0.15f, dt * 7f);
            if (_vignette != null)
                _vignette.intensity.value = Mathf.Lerp(_vignette.intensity.value, 0.16f + fx * 0.12f, dt * 6f);
            if (_bloom != null)
                _bloom.intensity.value = Mathf.Lerp(_bloom.intensity.value, 0.28f + nitroIntensity * 0.16f, dt * 7f);
        }

        public void SetShowroomDrag(float dx, float dy)
        {
            _showroomTargetYaw += dx * 0.35f;
            _showroomTargetPitch = Mathf.Clamp(_showroomTargetPitch - dy * 0.18f, 6f, 34f);
        }

        public void SnapShowroomAngle(float yawDeg, float pitchDeg)
        {
            _showroomYaw = yawDeg;
            _showroomTargetYaw = yawDeg;
            _showroomPitch = pitchDeg;
            _showroomTargetPitch = pitchDeg;
        }

        public void CycleMode()
        {
            mode = (CameraMode)(((int)mode + 1) % 3);
        }

        public void UpdateLanding(Transform carTarget, float dt)
        {
            if (targetCamera == null || carTarget == null) return;
            _showroomTargetYaw += dt * 11f;
            _showroomYaw = Mathf.Lerp(_showroomYaw, _showroomTargetYaw, dt * 4f);
            _showroomPitch = Mathf.Lerp(_showroomPitch, 8.5f, dt * 4f);

            Quaternion rot = Quaternion.Euler(_showroomPitch, _showroomYaw, 0f);
            Vector3 pivot = carTarget.position + Vector3.up * 0.42f;
            Vector3 desiredPos = pivot + rot * (Vector3.back * 6.2f);

            targetCamera.transform.position = Vector3.Lerp(targetCamera.transform.position, desiredPos, dt * 6f);
            targetCamera.transform.LookAt(pivot + Vector3.up * -0.04f);
            _currentFov = Mathf.Lerp(_currentFov, 42f, dt * 5f);
            targetCamera.fieldOfView = _currentFov;
            ApplyPostFx(0f, 0f, dt);
        }

        public void UpdateShowroom(Transform carTarget, bool garageFocus, float dt)
        {
            if (targetCamera == null || carTarget == null) return;
            _showroomTargetYaw += dt * (garageFocus ? 5f : 10f);
            _showroomYaw = Mathf.Lerp(_showroomYaw, _showroomTargetYaw, dt * 6f);
            _showroomPitch = Mathf.Lerp(_showroomPitch, _showroomTargetPitch, dt * 6f);

            float dist = garageFocus ? 5.2f : 5.75f;
            Quaternion rot = Quaternion.Euler(_showroomPitch, _showroomYaw, 0f);
            Vector3 pivot = carTarget.position + Vector3.up * (garageFocus ? 0.56f : 0.72f);
            Vector3 desiredPos = pivot + rot * (Vector3.back * dist);

            targetCamera.transform.position = Vector3.Lerp(targetCamera.transform.position, desiredPos, dt * 8f);
            targetCamera.transform.LookAt(pivot + Vector3.up * (garageFocus ? -0.14f : 0.04f));
            _currentFov = Mathf.Lerp(_currentFov, garageFocus ? 41f : 43f, dt * 6f);
            targetCamera.fieldOfView = _currentFov;
            ApplyPostFx(0f, 0f, dt);
        }

        public void UpdateRacing(ArcadeCarController player, float dt)
        {
            if (targetCamera == null || player == null) return;
            Transform t = player.transform;

            Vector3 localOffset;
            float targetFov;
            if (mode == CameraMode.BUMPER)
            {
                localOffset = new Vector3(0f, 1.05f, 1.95f);
                targetFov = 70f;
            }
            else if (mode == CameraMode.CHASE_FAR)
            {
                localOffset = new Vector3(0f, 3.65f, -9.2f);
                targetFov = 64f;
            }
            else
            {
                localOffset = new Vector3(0f, 2.65f, -6.9f);
                targetFov = 62f;
            }

            float speedRatio = Mathf.Clamp01(player.speedKmh / 420f);
            float nitroIntensity = player.nitroStage == NitroStage.SHOCKWAVE ? 1.0f
                : player.nitroStage == NitroStage.PERFECT ? 0.70f
                : player.nitroStage == NitroStage.NORMAL ? 0.42f
                : 0f;
            float nitroBoostFov = player.nitroStage == NitroStage.SHOCKWAVE ? 19f
                : player.nitroStage == NitroStage.PERFECT ? 13f
                : player.nitroStage == NitroStage.NORMAL ? 8f
                : 0f;
            targetFov += speedRatio * 12f + nitroBoostFov + player.slipstreamFactor * 3.5f;

            // Longitudinal G-force pullback & upshift punch
            if (player.justShiftedUp) _shiftKick = 0.42f;
            _shiftKick = Mathf.Lerp(_shiftKick, 0f, dt * 9f);
            localOffset.z -= Mathf.Clamp(player.longitudinalG * 0.24f, -0.35f, 0.55f) + _shiftKick * 0.45f;

            // Velocity-blended drift chase framing (never barrel-rolls / flat-spins the camera!)
            Vector3 flatFwd = Vector3.ProjectOnPlane(t.forward, Vector3.up);
            if (flatFwd.sqrMagnitude < 0.01f) flatFwd = Vector3.forward;
            flatFwd.Normalize();

            Vector3 targetHeading = flatFwd;
            if (player.body != null && player.speedMs > 10f && mode != CameraMode.BUMPER)
            {
                Vector3 velXZ = Vector3.ProjectOnPlane(player.body.linearVelocity, Vector3.up);
                if (velXZ.sqrMagnitude > 4f)
                {
                    float driftBlend = player.isDrifting ? 0.52f : 0.20f;
                    targetHeading = Vector3.Slerp(flatFwd, velXZ.normalized, driftBlend).normalized;
                }
            }
            if (_blendedFwd.sqrMagnitude < 0.01f) _blendedFwd = targetHeading;
            _blendedFwd = Vector3.Slerp(_blendedFwd, targetHeading, dt * (player.isDrifting ? 5.5f : 8.5f)).normalized;

            Quaternion uprightRot = Quaternion.LookRotation(_blendedFwd, Vector3.up);
            Vector3 carBasePos = new Vector3(t.position.x, Mathf.Max(t.position.y, t.position.y - player.airY * 0.55f), t.position.z);
            Vector3 desiredPos = carBasePos + uprightRot * localOffset;

            // Decay impact trauma + kerb rumble + shockwave shake
            _trauma = Mathf.Max(0f, _trauma - dt * 2.2f);
            float shakeAmp = player.shockwaveShake * 0.26f + (_trauma * _trauma) * 0.34f + (player.onKerb ? 0.06f : 0f);
            Vector3 shakeOffset = Vector3.zero;
            if (shakeAmp > 0.008f)
            {
                shakeOffset = new Vector3(
                    Mathf.Sin(Time.time * 61f) * shakeAmp,
                    Mathf.Cos(Time.time * 79f) * shakeAmp,
                    0f);
            }

            targetCamera.transform.position = Vector3.SmoothDamp(
                targetCamera.transform.position,
                desiredPos + shakeOffset,
                ref _velocity,
                mode == CameraMode.BUMPER ? 0.015f : 0.072f,
                Mathf.Infinity,
                Mathf.Max(0.001f, dt));

            Vector3 lookTarget = t.position + flatFwd * (mode == CameraMode.BUMPER ? 28f : 12.5f) + Vector3.up * 0.92f;
            targetCamera.transform.LookAt(lookTarget, Vector3.up);

            float targetRoll = -player.steerSmooth * (player.isDrifting ? 4.2f : 1.9f);
            _currentRoll = Mathf.Lerp(_currentRoll, targetRoll, dt * 6f);
            targetCamera.transform.Rotate(0f, 0f, _currentRoll, Space.Self);

            _currentFov = Mathf.Lerp(_currentFov, targetFov, dt * 6f);
            targetCamera.fieldOfView = _currentFov;

            ApplyPostFx(speedRatio, nitroIntensity, dt);
        }
    }
}
