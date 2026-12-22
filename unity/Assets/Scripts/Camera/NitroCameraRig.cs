using NitroApex.Core;
using NitroApex.Physics;
using UnityEngine;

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
            float nitroBoostFov = player.nitroStage == NitroStage.SHOCKWAVE ? 19f
                : player.nitroStage == NitroStage.PERFECT ? 13f
                : player.nitroStage == NitroStage.NORMAL ? 8f
                : 0f;
            targetFov += speedRatio * 11f + nitroBoostFov;

            // Follow track heading (never barrel-roll / flat-spin the camera beneath the road!)
            Vector3 flatFwd = Vector3.ProjectOnPlane(t.forward, Vector3.up);
            if (flatFwd.sqrMagnitude < 0.01f) flatFwd = Vector3.forward;
            flatFwd.Normalize();
            Quaternion uprightRot = Quaternion.LookRotation(flatFwd, Vector3.up);
            Vector3 carBasePos = new Vector3(t.position.x, Mathf.Max(t.position.y, t.position.y - player.airY * 0.55f), t.position.z);
            Vector3 desiredPos = carBasePos + uprightRot * localOffset;
            Vector3 shakeOffset = Vector3.zero;
            if (player.shockwaveShake > 0.01f)
            {
                float amp = player.shockwaveShake * 0.28f;
                shakeOffset = new Vector3(
                    Mathf.Sin(Time.time * 58f) * amp,
                    Mathf.Cos(Time.time * 73f) * amp,
                    0f);
            }

            targetCamera.transform.position = Vector3.SmoothDamp(
                targetCamera.transform.position,
                desiredPos + shakeOffset,
                ref _velocity,
                mode == CameraMode.BUMPER ? 0.015f : 0.075f,
                Mathf.Infinity,
                Mathf.Max(0.001f, dt));

            Vector3 lookTarget = t.position + flatFwd * (mode == CameraMode.BUMPER ? 28f : 12f) + Vector3.up * 0.9f;
            targetCamera.transform.LookAt(lookTarget, Vector3.up);

            float targetRoll = -player.steerSmooth * (player.isDrifting ? 3.8f : 1.8f);
            _currentRoll = Mathf.Lerp(_currentRoll, targetRoll, dt * 6f);
            targetCamera.transform.Rotate(0f, 0f, _currentRoll, Space.Self);

            _currentFov = Mathf.Lerp(_currentFov, targetFov, dt * 6f);
            targetCamera.fieldOfView = _currentFov;
        }
    }
}
