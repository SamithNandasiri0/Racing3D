using System.Collections.Generic;
using UnityEngine;

namespace NitroApex.Core
{
    public struct SplineFrame
    {
        public Vector3 position;
        public Vector3 forward;
        public Vector3 right;
        public Vector3 up;
        public float halfWidth;
        public float bankRad;
        public float distanceS;
    }

    public class TrackSpline
    {
        public readonly float TotalLength;
        private readonly SplineFrame[] _samples;
        private readonly float[] _distances;

        public TrackSpline(TrackSpec spec, int samplesPerSegment = 14)
        {
            var wp = spec.waypoints;
            int n = wp.Count;
            int total = n * samplesPerSegment;
            _samples = new SplineFrame[total];
            _distances = new float[total];

            float running = 0f;
            Vector3 prev = wp[0].pos;
            for (int i = 0; i < n; i++)
            {
                Vector3 p0 = wp[(i - 1 + n) % n].pos;
                Vector3 p1 = wp[i].pos;
                Vector3 p2 = wp[(i + 1) % n].pos;
                Vector3 p3 = wp[(i + 2) % n].pos;

                float b1 = wp[i].bankRad;
                float b2 = wp[(i + 1) % n].bankRad;
                float w1 = wp[i].halfWidth;
                float w2 = wp[(i + 1) % n].halfWidth;

                for (int s = 0; s < samplesPerSegment; s++)
                {
                    float u = s / (float)samplesPerSegment;
                    int idx = i * samplesPerSegment + s;
                    Vector3 pt = CatmullRom(p0, p1, p2, p3, u);
                    if (idx > 0) running += Vector3.Distance(prev, pt);
                    prev = pt;
                    _distances[idx] = running;
                    _samples[idx] = new SplineFrame
                    {
                        position = pt,
                        bankRad = Mathf.Lerp(b1, b2, u),
                        halfWidth = Mathf.Lerp(w1, w2, u),
                        distanceS = running
                    };
                }
            }

            TotalLength = running + Vector3.Distance(prev, _samples[0].position);

            for (int i = 0; i < total; i++)
            {
                Vector3 nextPos = _samples[(i + 1) % total].position;
                Vector3 prevPos = _samples[(i - 1 + total) % total].position;
                Vector3 fwd = (nextPos - prevPos).normalized;
                Vector3 flatRight = Vector3.Cross(Vector3.up, fwd).normalized;
                if (flatRight.sqrMagnitude < 0.001f) flatRight = Vector3.right;
                float bank = _samples[i].bankRad;
                Quaternion bankRot = Quaternion.AngleAxis(bank * Mathf.Rad2Deg, fwd);
                Vector3 right = (bankRot * flatRight).normalized;
                Vector3 up = Vector3.Cross(fwd, right).normalized;

                _samples[i].forward = fwd;
                _samples[i].right = right;
                _samples[i].up = up;
            }
        }

        public int SampleCount => _samples.Length;
        public SplineFrame GetSample(int index) => _samples[(index % _samples.Length + _samples.Length) % _samples.Length];

        public float WrapDistance(float s)
        {
            float m = s % TotalLength;
            return m < 0f ? m + TotalLength : m;
        }

        public SplineFrame Evaluate(float distanceS)
        {
            float s = WrapDistance(distanceS);
            int n = _samples.Length;
            int lo = 0;
            int hi = n - 1;
            while (lo < hi)
            {
                int mid = (lo + hi + 1) >> 1;
                if (_distances[mid] <= s) lo = mid;
                else hi = mid - 1;
            }
            int i0 = lo;
            int i1 = (lo + 1) % n;
            float d0 = _distances[i0];
            float d1 = i1 == 0 ? TotalLength : _distances[i1];
            float segLen = Mathf.Max(0.001f, d1 - d0);
            float t = Mathf.Clamp01((s - d0) / segLen);

            SplineFrame a = _samples[i0];
            SplineFrame b = _samples[i1];
            Vector3 fwd = Vector3.Slerp(a.forward, b.forward, t).normalized;
            Vector3 up = Vector3.Slerp(a.up, b.up, t).normalized;
            Vector3 right = Vector3.Cross(up, fwd).normalized;
            up = Vector3.Cross(fwd, right).normalized;
            return new SplineFrame
            {
                position = Vector3.Lerp(a.position, b.position, t),
                forward = fwd,
                right = right,
                up = up,
                halfWidth = Mathf.Lerp(a.halfWidth, b.halfWidth, t),
                bankRad = Mathf.Lerp(a.bankRad, b.bankRad, t),
                distanceS = s
            };
        }

        public SplineFrame ProjectNearest(Vector3 worldPos, float hintDistanceS, out float signedLateral)
        {
            int n = _samples.Length;
            int bestIdx = 0;
            float bestDistSq = float.MaxValue;
            // Search full ring only if hint negative; else narrow fast window
            if (hintDistanceS < 0f)
            {
                for (int i = 0; i < n; i++)
                {
                    float d = (worldPos - _samples[i].position).sqrMagnitude;
                    if (d < bestDistSq) { bestDistSq = d; bestIdx = i; }
                }
            }
            else
            {
                float wrapped = WrapDistance(hintDistanceS);
                int approx = Mathf.FloorToInt((wrapped / TotalLength) * n) % n;
                const int window = 28;
                for (int off = -window; off <= window; off++)
                {
                    int i = (approx + off + n) % n;
                    float d = (worldPos - _samples[i].position).sqrMagnitude;
                    if (d < bestDistSq) { bestDistSq = d; bestIdx = i; }
                }
            }

            SplineFrame f = _samples[bestIdx];
            Vector3 delta = worldPos - f.position;
            float projForward = Vector3.Dot(delta, f.forward);
            float refinedS = WrapDistance(f.distanceS + projForward);
            SplineFrame refined = Evaluate(refinedS);
            signedLateral = Vector3.Dot(worldPos - refined.position, refined.right);
            return refined;
        }

        public float FindClosestDistanceS(Vector3 worldPos, float hintDistanceS = -1f)
        {
            return ProjectNearest(worldPos, hintDistanceS, out _).distanceS;
        }

        /// <summary>
        /// Signed horizontal turn curvature in rad/m (+ = right turn, - = left turn).
        /// </summary>
        public float EvaluateCurvature(float distanceS, float windowMeters = 12f)
        {
            float w = Mathf.Max(2f, windowMeters);
            SplineFrame back = Evaluate(distanceS - w);
            SplineFrame ahead = Evaluate(distanceS + w);
            Vector3 b = new Vector3(back.forward.x, 0f, back.forward.z);
            Vector3 a = new Vector3(ahead.forward.x, 0f, ahead.forward.z);
            if (b.sqrMagnitude < 1e-4f || a.sqrMagnitude < 1e-4f) return 0f;
            float angleRad = Vector3.SignedAngle(b.normalized, a.normalized, Vector3.up) * Mathf.Deg2Rad;
            return angleRad / (2f * w);
        }

        public static Vector3 CatmullRom(Vector3 p0, Vector3 p1, Vector3 p2, Vector3 p3, float t)
        {
            float t2 = t * t;
            float t3 = t2 * t;
            return 0.5f * (
                (2f * p1) +
                (-p0 + p2) * t +
                (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
                (-p0 + 3f * p1 - 3f * p2 + p3) * t3
            );
        }
    }
}
