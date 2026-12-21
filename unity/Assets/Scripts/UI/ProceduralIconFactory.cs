using System.Collections.Generic;
using NitroApex.Core;
using UnityEngine;

namespace NitroApex.UI
{
    public enum NitroIconId
    {
        Play,
        Multiplayer,
        Garage,
        Track,
        Online,
        Offline,
        Settings,
        SoundOn,
        SoundOff,
        Shield,
        AdPlay,
        Skip,
        Lock,
        Check,
        Coin,
        Star,
        Wheel,
        Diffuser,
        LightKit,
        Nitro,
        Pause,
        Camera,
        Left,
        Right
    }

    /// <summary>
    /// Generates crisp runtime procedural Sprites so the Unity UI has zero external texture dependencies
    /// and never shows default untextured Unity gray panels.
    /// </summary>
    public static class ProceduralIconFactory
    {
        private static readonly Dictionary<NitroIconId, Sprite> Cache = new Dictionary<NitroIconId, Sprite>();
        private static Sprite _roundedPanel;

        public static Sprite RoundedPanel()
        {
            if (_roundedPanel != null) return _roundedPanel;
            const int s = 64;
            const float r = 14f;
            var tex = new Texture2D(s, s, TextureFormat.RGBA32, false);
            var pixels = new Color32[s * s];
            for (int y = 0; y < s; y++)
            {
                for (int x = 0; x < s; x++)
                {
                    float dx = Mathf.Max(0f, Mathf.Abs(x - (s - 1) * 0.5f) - (s * 0.5f - r));
                    float dy = Mathf.Max(0f, Mathf.Abs(y - (s - 1) * 0.5f) - (s * 0.5f - r));
                    float dist = Mathf.Sqrt(dx * dx + dy * dy);
                    float a = Mathf.Clamp01(r - dist);
                    pixels[y * s + x] = new Color(1f, 1f, 1f, a);
                }
            }
            tex.SetPixels32(pixels);
            tex.Apply();
            _roundedPanel = Sprite.Create(tex, new Rect(0, 0, s, s), new Vector2(0.5f, 0.5f), 100f, 0, SpriteMeshType.FullRect, new Vector4(r, r, r, r));
            return _roundedPanel;
        }

        public static Sprite Get(NitroIconId id)
        {
            if (Cache.TryGetValue(id, out Sprite cached) && cached != null) return cached;
            const int size = 64;
            var tex = new Texture2D(size, size, TextureFormat.RGBA32, false);
            var pixels = new Color32[size * size];
            for (int y = 0; y < size; y++)
            {
                for (int x = 0; x < size; x++)
                {
                    float u = x / (float)(size - 1);
                    float v = y / (float)(size - 1);
                    float a = SampleIconAlpha(id, u, v);
                    byte ab = (byte)Mathf.Clamp(Mathf.RoundToInt(a * 255f), 0, 255);
                    pixels[y * size + x] = new Color32(255, 255, 255, ab);
                }
            }
            tex.SetPixels32(pixels);
            tex.Apply();
            var sp = Sprite.Create(tex, new Rect(0, 0, size, size), new Vector2(0.5f, 0.5f), 100f);
            Cache[id] = sp;
            return sp;
        }

        private static float SampleIconAlpha(NitroIconId id, float u, float v)
        {
            float dx = u - 0.5f;
            float dy = v - 0.5f;
            float r = Mathf.Sqrt(dx * dx + dy * dy);
            switch (id)
            {
                case NitroIconId.Play:
                case NitroIconId.Right:
                    return (u >= 0.25f && u <= 0.82f && Mathf.Abs(v - 0.5f) <= (0.82f - u) * 0.58f) ? 1f : 0f;
                case NitroIconId.Left:
                    return (u <= 0.75f && u >= 0.18f && Mathf.Abs(v - 0.5f) <= (u - 0.18f) * 0.58f) ? 1f : 0f;
                case NitroIconId.Skip:
                    bool t1 = (u >= 0.12f && u <= 0.50f && Mathf.Abs(v - 0.5f) <= (0.50f - u) * 0.70f);
                    bool t2 = (u >= 0.42f && u <= 0.76f && Mathf.Abs(v - 0.5f) <= (0.76f - u) * 0.76f);
                    bool bar = (u >= 0.79f && u <= 0.90f && v >= 0.20f && v <= 0.80f);
                    return (t1 || t2 || bar) ? 1f : 0f;
                case NitroIconId.Pause:
                    return ((u >= 0.22f && u <= 0.40f) || (u >= 0.60f && u <= 0.78f)) && v >= 0.18f && v <= 0.82f ? 1f : 0f;
                case NitroIconId.Wheel:
                case NitroIconId.Settings:
                case NitroIconId.Online:
                    return (r >= 0.26f && r <= 0.42f) || r <= 0.11f || (r < 0.42f && (Mathf.Abs(dx) < 0.055f || Mathf.Abs(dy) < 0.055f)) ? 1f : 0f;
                case NitroIconId.Coin:
                    return (r >= 0.28f && r <= 0.44f) || (Mathf.Abs(dx) < 0.13f && Mathf.Abs(dy) < 0.18f) ? 1f : 0f;
                case NitroIconId.Star:
                    float ang = Mathf.Atan2(dy, dx);
                    float starR = 0.26f + 0.19f * Mathf.Cos(ang * 5f - Mathf.PI * 0.5f);
                    return r <= starR ? 1f : 0f;
                case NitroIconId.Shield:
                    bool top = v >= 0.52f && v <= 0.88f && Mathf.Abs(dx) <= 0.34f;
                    bool bot = v < 0.52f && v >= 0.12f && Mathf.Abs(dx) <= ((v - 0.12f) / 0.40f) * 0.34f;
                    return (top || bot) ? 1f : 0f;
                case NitroIconId.Lock:
                    bool body = u >= 0.22f && u <= 0.78f && v >= 0.14f && v <= 0.56f;
                    float sr = Mathf.Sqrt(dx * dx + (v - 0.60f) * (v - 0.60f));
                    bool shackle = v >= 0.56f && sr >= 0.14f && sr <= 0.24f;
                    return (body || shackle) ? 1f : 0f;
                case NitroIconId.Check:
                    float d1 = Mathf.Abs((v - 0.48f) - (0.38f - u) * 0.9f);
                    float d2 = Mathf.Abs((v - 0.30f) - (u - 0.38f) * 1.15f);
                    return ((u >= 0.18f && u <= 0.40f && d1 < 0.08f) || (u >= 0.38f && u <= 0.82f && d2 < 0.08f)) ? 1f : 0f;
                case NitroIconId.Nitro:
                    float flameW = (1f - v) * 0.42f * Mathf.Clamp01(v * 3.5f);
                    return (v >= 0.12f && v <= 0.88f && Mathf.Abs(dx) <= flameW) ? 1f : 0f;
                case NitroIconId.AdPlay:
                    bool frame = (u >= 0.10f && u <= 0.90f && v >= 0.20f && v <= 0.80f) &&
                                 (u < 0.18f || u > 0.82f || v < 0.28f || v > 0.72f);
                    bool tri = (u >= 0.38f && u <= 0.68f && Mathf.Abs(v - 0.5f) <= (0.68f - u) * 0.58f);
                    return (frame || tri) ? 1f : 0f;
                case NitroIconId.Diffuser:
                    bool tray = u >= 0.12f && u <= 0.88f && v >= 0.24f && v <= 0.36f;
                    bool fins = v >= 0.36f && v <= 0.74f && (Mathf.Abs(u - 0.24f) < 0.045f || Mathf.Abs(u - 0.41f) < 0.045f || Mathf.Abs(u - 0.59f) < 0.045f || Mathf.Abs(u - 0.76f) < 0.045f);
                    return (tray || fins) ? 1f : 0f;
                case NitroIconId.LightKit:
                    bool lamp = u >= 0.16f && u <= 0.46f && r < 0.28f;
                    bool rays = u >= 0.54f && u <= 0.90f && (Mathf.Abs(v - 0.30f) < 0.05f || Mathf.Abs(v - 0.50f) < 0.05f || Mathf.Abs(v - 0.70f) < 0.05f);
                    return (lamp || rays) ? 1f : 0f;
                case NitroIconId.Garage:
                    return (v >= 0.18f && v <= 0.78f && u >= 0.16f && u <= 0.84f && (v > 0.58f || u < 0.30f || u > 0.70f)) ? 1f : 0f;
                case NitroIconId.Track:
                    return (r >= 0.18f && r <= 0.36f) || (Mathf.Abs(v - 0.5f) < 0.08f && u > 0.12f && u < 0.88f) ? 1f : 0f;
                case NitroIconId.Camera:
                    return (u >= 0.14f && u <= 0.86f && v >= 0.24f && v <= 0.74f && r >= 0.16f) || (v > 0.70f && v < 0.82f && u > 0.36f && u < 0.64f) ? 1f : 0f;
                case NitroIconId.Multiplayer:
                    float rL = Mathf.Sqrt((u - 0.34f) * (u - 0.34f) + (v - 0.60f) * (v - 0.60f));
                    float rR = Mathf.Sqrt((u - 0.66f) * (u - 0.66f) + (v - 0.60f) * (v - 0.60f));
                    return (rL < 0.14f || rR < 0.14f || (v >= 0.22f && v <= 0.44f && u >= 0.14f && u <= 0.86f)) ? 1f : 0f;
                default:
                    return r <= 0.38f ? 1f : 0f;
            }
        }
    }
}
