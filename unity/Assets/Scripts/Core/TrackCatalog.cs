using System;
using System.Collections.Generic;
using UnityEngine;

namespace NitroApex.Core
{
    public static class TrackCatalog
    {
        private static List<TrackSpec> _allTracks;
        private static Dictionary<TrackId, TrackSpec> _byId;

        public static List<TrackSpec> AllTracks
        {
            get
            {
                EnsureInitialized();
                return _allTracks;
            }
        }

        public static TrackSpec Get(TrackId id)
        {
            EnsureInitialized();
            return _byId[id];
        }

        private static void EnsureInitialized()
        {
            if (_allTracks != null) return;
            _allTracks = new List<TrackSpec>
            {
                BuildTokyoNeon(),
                BuildNevadaCanyon(),
                BuildAlpineSummit(),
                BuildMiamiCoast(),
                BuildIcelandVolcano(),
                BuildMonacoHarbor()
            };
            _byId = new Dictionary<TrackId, TrackSpec>();
            for (int i = 0; i < _allTracks.Count; i++) _byId[_allTracks[i].id] = _allTracks[i];
        }

        private static List<TrackWaypoint> BuildLoop(int count, float rx, float rz, Func<float, Vector4> shapeFn)
        {
            var list = new List<TrackWaypoint>(count);
            for (int i = 0; i < count; i++)
            {
                float t = (i / (float)count) * Mathf.PI * 2f;
                Vector4 q = shapeFn(t); // x=radialScale, y=elev, z=bank, w=halfWidth
                float x = rx * q.x * Mathf.Sin(t);
                float z = rz * q.x * Mathf.Cos(t); // Unity +Z forward
                list.Add(new TrackWaypoint { pos = new Vector3(x, q.y, z), bankRad = q.z, halfWidth = q.w });
            }
            return list;
        }

        private static float EstimateLength(List<TrackWaypoint> wp)
        {
            int n = wp.Count;
            const int sub = 12;
            float total = 0f;
            Vector3 prev = wp[0].pos;
            for (int i = 0; i < n; i++)
            {
                Vector3 p0 = wp[(i - 1 + n) % n].pos;
                Vector3 p1 = wp[i].pos;
                Vector3 p2 = wp[(i + 1) % n].pos;
                Vector3 p3 = wp[(i + 2) % n].pos;
                for (int s = 1; s <= sub; s++)
                {
                    Vector3 pt = TrackSpline.CatmullRom(p0, p1, p2, p3, s / (float)sub);
                    total += Vector3.Distance(prev, pt);
                    prev = pt;
                }
            }
            return total;
        }

        private static List<RampSpec> MakeRamps(float len, (float frac, float lat, RampType type)[] items)
        {
            var list = new List<RampSpec>(items.Length);
            for (int i = 0; i < items.Length; i++)
            {
                var it = items[i];
                list.Add(new RampSpec
                {
                    distanceS = len * it.frac,
                    lateralOffset = it.lat,
                    halfWidth = it.type == RampType.BARREL_ROLL ? 3.0f : 4.2f,
                    length = it.type == RampType.BARREL_ROLL ? 18f : 22f,
                    height = it.type == RampType.BARREL_ROLL ? 2.8f : 2.4f,
                    type = it.type
                });
            }
            return list;
        }

        private static List<BoostPadSpec> MakeBoosts(float len, (float frac, float lat)[] items)
        {
            var list = new List<BoostPadSpec>(items.Length);
            for (int i = 0; i < items.Length; i++)
            {
                list.Add(new BoostPadSpec
                {
                    distanceS = len * items[i].frac,
                    lateralOffset = items[i].lat,
                    width = 4.6f,
                    length = 12f
                });
            }
            return list;
        }

        private static List<NitroBottleSpec> MakeBottles(float len, int count)
        {
            var list = new List<NitroBottleSpec>(count);
            for (int i = 0; i < count; i++)
            {
                float frac = 0.055f + (i / (float)count) * 0.90f;
                float lane = (i % 4 == 0) ? -4.5f : (i % 4 == 1) ? 4.5f : (i % 4 == 2) ? 0f : -2.8f;
                list.Add(new NitroBottleSpec { id = i + 1, distanceS = len * frac, lateralOffset = lane, isGold = (i % 3 == 2) });
            }
            return list;
        }

        private static TrackSpec BuildTokyoNeon()
        {
            var wp = BuildLoop(24, 240f, 185f, t =>
                new Vector4(1f + 0.14f * Mathf.Cos(2f * t) + 0.08f * Mathf.Sin(3f * t), 2f + 7f * Mathf.Sin(t), 0.09f * Mathf.Sin(2f * t), 12f));
            float len = EstimateLength(wp);
            return new TrackSpec
            {
                id = TrackId.TOKYO_NEON, code = "TYO", displayName = "Tokyo Neon", defaultLaps = 2, difficulty = 2,
                waypoints = wp,
                ramps = MakeRamps(len, new[] { (0.14f, -3.5f, RampType.BARREL_ROLL), (0.37f, 0f, RampType.FLAT_JUMP), (0.62f, 3.6f, RampType.BARREL_ROLL), (0.84f, 0f, RampType.FLAT_JUMP) }),
                boostPads = MakeBoosts(len, new[] { (0.08f, 0f), (0.27f, -3f), (0.51f, 3f), (0.74f, 0f), (0.93f, -2f) }),
                nitroBottles = MakeBottles(len, 14),
                biome = new BiomeVisuals
                {
                    skyZenith = NitroPalette.FromHex(0x0B1528), skyHorizon = NitroPalette.FromHex(0x3D2E3F),
                    sunColor = NitroPalette.FromHex(0xFFC58A), sunDirection = new Vector3(-0.42f, 0.24f, 0.87f).normalized,
                    asphaltTint = NitroPalette.FromHex(0x282C34), asphaltWetness = 0.88f,
                    fogColor = NitroPalette.FromHex(0x1E2232), fogDensity = 0.0014f,
                    accentNeon = NitroPalette.FromHex(0x38BDF8), sceneryTheme = SceneryTheme.TOKYO_CYBER
                }
            };
        }

        private static TrackSpec BuildNevadaCanyon()
        {
            var wp = BuildLoop(22, 265f, 200f, t =>
                new Vector4(1f + 0.16f * Mathf.Sin(2f * t) - 0.09f * Mathf.Cos(4f * t), 4f + 11f * Mathf.Cos(t), 0.10f * Mathf.Cos(3f * t), 12.5f));
            float len = EstimateLength(wp);
            return new TrackSpec
            {
                id = TrackId.NEVADA_CANYON, code = "NVD", displayName = "Nevada Canyon", defaultLaps = 2, difficulty = 2,
                waypoints = wp,
                ramps = MakeRamps(len, new[] { (0.18f, 3.2f, RampType.FLAT_JUMP), (0.44f, -3.5f, RampType.BARREL_ROLL), (0.71f, 0f, RampType.FLAT_JUMP) }),
                boostPads = MakeBoosts(len, new[] { (0.09f, 0f), (0.31f, 3.5f), (0.58f, -3f), (0.85f, 0f) }),
                nitroBottles = MakeBottles(len, 14),
                biome = new BiomeVisuals
                {
                    skyZenith = NitroPalette.FromHex(0x1B1D3B), skyHorizon = NitroPalette.FromHex(0xD96C3E),
                    sunColor = NitroPalette.FromHex(0xFFD2A1), sunDirection = new Vector3(0.55f, 0.30f, 0.78f).normalized,
                    asphaltTint = NitroPalette.FromHex(0x282120), asphaltWetness = 0.25f,
                    fogColor = NitroPalette.FromHex(0x52312B), fogDensity = 0.0018f,
                    accentNeon = NitroPalette.NitroAmber, sceneryTheme = SceneryTheme.NEVADA_MESA
                }
            };
        }

        private static TrackSpec BuildAlpineSummit()
        {
            var wp = BuildLoop(24, 250f, 195f, t =>
                new Vector4(1f + 0.13f * Mathf.Cos(3f * t), 6f + 14f * Mathf.Sin(t), 0.11f * Mathf.Sin(2f * t), 11.8f));
            float len = EstimateLength(wp);
            return new TrackSpec
            {
                id = TrackId.ALPINE_SUMMIT, code = "ALP", displayName = "Alpine Summit", defaultLaps = 2, difficulty = 3,
                waypoints = wp,
                ramps = MakeRamps(len, new[] { (0.16f, 0f, RampType.BARREL_ROLL), (0.48f, -3.2f, RampType.FLAT_JUMP), (0.77f, 3.2f, RampType.BARREL_ROLL) }),
                boostPads = MakeBoosts(len, new[] { (0.07f, 0f), (0.29f, -3f), (0.62f, 3f), (0.89f, 0f) }),
                nitroBottles = MakeBottles(len, 14),
                biome = new BiomeVisuals
                {
                    skyZenith = NitroPalette.FromHex(0x0D1F3E), skyHorizon = NitroPalette.FromHex(0x7DA9D6),
                    sunColor = NitroPalette.FromHex(0xEAF4FF), sunDirection = new Vector3(-0.35f, 0.45f, 0.82f).normalized,
                    asphaltTint = NitroPalette.FromHex(0x1E2633), asphaltWetness = 0.65f,
                    fogColor = NitroPalette.FromHex(0x3B5373), fogDensity = 0.0022f,
                    accentNeon = NitroPalette.HeroCyan, sceneryTheme = SceneryTheme.ALPINE_PEAKS
                }
            };
        }

        private static TrackSpec BuildMiamiCoast()
        {
            var wp = BuildLoop(22, 245f, 178f, t =>
                new Vector4(1f + 0.12f * Mathf.Sin(2f * t), 1.5f + 4f * Mathf.Cos(2f * t), 0.07f * Mathf.Sin(2f * t), 12.6f));
            float len = EstimateLength(wp);
            return new TrackSpec
            {
                id = TrackId.MIAMI_COAST, code = "MIA", displayName = "Miami Coast", defaultLaps = 2, difficulty = 1,
                waypoints = wp,
                ramps = MakeRamps(len, new[] { (0.22f, 0f, RampType.FLAT_JUMP), (0.56f, 3.4f, RampType.BARREL_ROLL), (0.83f, -3.2f, RampType.FLAT_JUMP) }),
                boostPads = MakeBoosts(len, new[] { (0.08f, 0f), (0.34f, 3f), (0.67f, -3f), (0.91f, 0f) }),
                nitroBottles = MakeBottles(len, 14),
                biome = new BiomeVisuals
                {
                    skyZenith = NitroPalette.FromHex(0x13163D), skyHorizon = NitroPalette.FromHex(0xD9488E),
                    sunColor = NitroPalette.FromHex(0xFFC7A8), sunDirection = new Vector3(0.42f, 0.25f, 0.87f).normalized,
                    asphaltTint = NitroPalette.FromHex(0x1D1E2E), asphaltWetness = 0.60f,
                    fogColor = NitroPalette.FromHex(0x3B1D47), fogDensity = 0.0017f,
                    accentNeon = NitroPalette.LaserMagenta, sceneryTheme = SceneryTheme.MIAMI_PALMS
                }
            };
        }

        private static TrackSpec BuildIcelandVolcano()
        {
            var wp = BuildLoop(24, 260f, 198f, t =>
                new Vector4(1f + 0.17f * Mathf.Cos(2f * t) + 0.07f * Mathf.Sin(4f * t), 4f + 12f * Mathf.Sin(2f * t), 0.11f * Mathf.Cos(2f * t), 11.6f));
            float len = EstimateLength(wp);
            return new TrackSpec
            {
                id = TrackId.ICELAND_VOLCANO, code = "ISL", displayName = "Iceland Volcano", defaultLaps = 2, difficulty = 3,
                waypoints = wp,
                ramps = MakeRamps(len, new[] { (0.15f, -3.2f, RampType.BARREL_ROLL), (0.42f, 0f, RampType.FLAT_JUMP), (0.68f, 3.2f, RampType.BARREL_ROLL) }),
                boostPads = MakeBoosts(len, new[] { (0.09f, 0f), (0.28f, 3f), (0.55f, -3f), (0.82f, 0f) }),
                nitroBottles = MakeBottles(len, 14),
                biome = new BiomeVisuals
                {
                    skyZenith = NitroPalette.FromHex(0x120A14), skyHorizon = NitroPalette.FromHex(0x7A241E),
                    sunColor = NitroPalette.FromHex(0xFF9A66), sunDirection = new Vector3(-0.5f, 0.25f, 0.83f).normalized,
                    asphaltTint = NitroPalette.FromHex(0x1B1418), asphaltWetness = 0.50f,
                    fogColor = NitroPalette.FromHex(0x2E1418), fogDensity = 0.0023f,
                    accentNeon = NitroPalette.RaceRed, sceneryTheme = SceneryTheme.ICELAND_LAVA
                }
            };
        }

        private static TrackSpec BuildMonacoHarbor()
        {
            var wp = BuildLoop(24, 232f, 174f, t =>
                new Vector4(1f + 0.13f * Mathf.Sin(3f * t), 2f + 6f * Mathf.Cos(t), 0.08f * Mathf.Sin(2f * t), 11.5f));
            float len = EstimateLength(wp);
            return new TrackSpec
            {
                id = TrackId.MONACO_HARBOR, code = "MCO", displayName = "Monaco Harbor", defaultLaps = 2, difficulty = 3,
                waypoints = wp,
                ramps = MakeRamps(len, new[] { (0.19f, 3.2f, RampType.BARREL_ROLL), (0.50f, 0f, RampType.FLAT_JUMP), (0.79f, -3.2f, RampType.BARREL_ROLL) }),
                boostPads = MakeBoosts(len, new[] { (0.08f, 0f), (0.33f, -2.5f), (0.64f, 2.5f), (0.90f, 0f) }),
                nitroBottles = MakeBottles(len, 14),
                biome = new BiomeVisuals
                {
                    skyZenith = NitroPalette.FromHex(0x1E406B), skyHorizon = NitroPalette.FromHex(0xDFAA7E),
                    sunColor = NitroPalette.FromHex(0xFFE4B5), sunDirection = new Vector3(0.45f, 0.32f, 0.83f).normalized,
                    asphaltTint = NitroPalette.FromHex(0x2A2D33), asphaltWetness = 0.55f,
                    fogColor = NitroPalette.FromHex(0x6E6B73), fogDensity = 0.0011f,
                    accentNeon = NitroPalette.GoldStar, sceneryTheme = SceneryTheme.MONACO_MARINA
                }
            };
        }
    }
}
