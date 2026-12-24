using UnityEngine;

namespace NitroApex.Rendering
{
    /// <summary>
    /// Generates and caches crisp mipmapped procedural PBR textures (albedo, tangent-space normal,
    /// metallic/smoothness, emissive, contact shadow) so cars, studio showroom, asphalt roads,
    /// FIA kerbs, guardrails, and skyscrapers read photorealistically without external assets.
    /// </summary>
    public static class ProceduralTextureLibrary
    {
        private static Texture2D _asphaltAlbedo;
        private static Texture2D _asphaltNormal;
        private static Texture2D _asphaltSmooth;
        private static Texture2D _kerbAlbedo;
        private static Texture2D _kerbNormal;
        private static Texture2D _guardrailAlbedo;
        private static Texture2D _guardrailNormal;
        private static Texture2D _carbonAlbedo;
        private static Texture2D _carbonNormal;
        private static Texture2D _showroomFloorAlbedo;
        private static Texture2D _showroomFloorNormal;
        private static Texture2D _showroomFloorSmooth;
        private static Texture2D _skyscraperAlbedo;
        private static Texture2D _skyscraperEmission;
        private static Texture2D _brakeRotorAlbedo;
        private static Texture2D _contactShadow;
        private static Texture2D _boostPadAlbedo;
        private static Texture2D _boostPadEmission;
        private static Texture2D _checkeredGrid;
        private static Texture2D _cornerChevron;
        private static Texture2D _softLightPool;

        private static float Hash(int x, int y, int seed)
        {
            unchecked
            {
                int n = x * 374761393 + y * 668265263 + seed * 1442695041;
                n = (n ^ (n >> 13)) * 1274126177;
                return ((n ^ (n >> 16)) & 0xFFFF) / 65535f;
            }
        }

        private static float ValueNoise(float x, float y, int period, int seed)
        {
            int x0 = Mathf.FloorToInt(x);
            int y0 = Mathf.FloorToInt(y);
            float tx = x - x0;
            float ty = y - y0;
            tx = tx * tx * (3f - 2f * tx);
            ty = ty * ty * (3f - 2f * ty);
            int ix0 = ((x0 % period) + period) % period;
            int iy0 = ((y0 % period) + period) % period;
            int ix1 = (ix0 + 1) % period;
            int iy1 = (iy0 + 1) % period;
            float a = Hash(ix0, iy0, seed);
            float b = Hash(ix1, iy0, seed);
            float c = Hash(ix0, iy1, seed);
            float d = Hash(ix1, iy1, seed);
            return Mathf.Lerp(Mathf.Lerp(a, b, tx), Mathf.Lerp(c, d, tx), ty);
        }

        private static float FbmTile(float u, float v, int baseFreq, int octaves, int seed)
        {
            float sum = 0f;
            float amp = 0.5f;
            float norm = 0f;
            int freq = baseFreq;
            for (int o = 0; o < octaves; o++)
            {
                sum += ValueNoise(u * freq, v * freq, freq, seed + o * 17) * amp;
                norm += amp;
                amp *= 0.5f;
                freq *= 2;
            }
            return norm > 0f ? sum / norm : 0f;
        }

        private static Texture2D FinalizeTex(Texture2D tex, bool repeat = true, bool mipmaps = true)
        {
            tex.wrapMode = repeat ? TextureWrapMode.Repeat : TextureWrapMode.Clamp;
            tex.filterMode = mipmaps ? FilterMode.Trilinear : FilterMode.Bilinear;
            tex.anisoLevel = mipmaps ? 8 : 1;
            tex.Apply(mipmaps, false);
            return tex;
        }

        private static Texture2D BuildNormalFromHeight(float[] h, int w, int height, float strength, bool repeat = true)
        {
            var tex = new Texture2D(w, height, TextureFormat.RGBA32, true, true);
            var px = new Color32[w * height];
            for (int y = 0; y < height; y++)
            {
                int ym = repeat ? (y - 1 + height) % height : Mathf.Max(0, y - 1);
                int yp = repeat ? (y + 1) % height : Mathf.Min(height - 1, y + 1);
                for (int x = 0; x < w; x++)
                {
                    int xm = repeat ? (x - 1 + w) % w : Mathf.Max(0, x - 1);
                    int xp = repeat ? (x + 1) % w : Mathf.Min(w - 1, x + 1);
                    float dx = (h[y * w + xp] - h[y * w + xm]) * strength;
                    float dy = (h[yp * w + x] - h[ym * w + x]) * strength;
                    Vector3 n = new Vector3(-dx, -dy, 1f).normalized;
                    px[y * w + x] = new Color32(
                        (byte)Mathf.Clamp(Mathf.RoundToInt((n.x * 0.5f + 0.5f) * 255f), 0, 255),
                        (byte)Mathf.Clamp(Mathf.RoundToInt((n.y * 0.5f + 0.5f) * 255f), 0, 255),
                        (byte)Mathf.Clamp(Mathf.RoundToInt((n.z * 0.5f + 0.5f) * 255f), 0, 255),
                        255);
                }
            }
            tex.SetPixels32(px);
            return FinalizeTex(tex, repeat, true);
        }

        public static void EnsureAsphalt()
        {
            if (_asphaltAlbedo != null) return;
            const int s = 512;
            _asphaltAlbedo = new Texture2D(s, s, TextureFormat.RGBA32, true, false);
            _asphaltSmooth = new Texture2D(s, s, TextureFormat.RGBA32, true, true);
            var h = new float[s * s];
            var colPx = new Color32[s * s];
            var msPx = new Color32[s * s];

            for (int y = 0; y < s; y++)
            {
                float v = y / (float)s;
                for (int x = 0; x < s; x++)
                {
                    float u = x / (float)s;
                    float grain = FbmTile(u, v, 32, 3, 11);
                    float micro = Hash(x, y, 29);
                    float macro = FbmTile(u, v, 4, 3, 53);
                    float puddle = Mathf.SmoothStep(0.56f, 0.72f, FbmTile(u, v, 3, 3, 91));

                    // Subtle darker tire grooves along two dual-lane tracks
                    float t1 = Mathf.Exp(-Mathf.Pow((u - 0.27f) * 10f, 2f));
                    float t2 = Mathf.Exp(-Mathf.Pow((u - 0.73f) * 10f, 2f));
                    float trackWear = Mathf.Clamp01(t1 + t2) * 0.28f;

                    float lum = 0.085f + grain * 0.055f + micro * 0.032f + macro * 0.025f - trackWear * 0.025f;
                    lum *= Mathf.Lerp(1.0f, 0.62f, puddle); // Wet asphalt darkens

                    float r = lum * 0.96f;
                    float g = lum * 0.99f;
                    float b = lum * 1.07f;

                    // Crisp solid white shoulder edge stripes
                    float edgeLine = (Mathf.Abs(u - 0.055f) < 0.010f || Mathf.Abs(u - 0.945f) < 0.010f) ? 1f : 0f;
                    // Dashed white center lane divider
                    float centerLine = (Mathf.Abs(u - 0.50f) < 0.009f && (v < 0.42f || (v > 0.52f && v < 0.94f))) ? 1f : 0f;
                    // Faint secondary lane dividers
                    float subLine = ((Mathf.Abs(u - 0.25f) < 0.005f || Mathf.Abs(u - 0.75f) < 0.005f) && (Mathf.Repeat(v * 2f, 1f) < 0.36f)) ? 0.45f : 0f;
                    float paint = Mathf.Clamp01(Mathf.Max(edgeLine, Mathf.Max(centerLine, subLine)));
                    if (paint > 0f)
                    {
                        float paintWear = 0.82f + grain * 0.18f;
                        r = Mathf.Lerp(r, 0.88f * paintWear, paint);
                        g = Mathf.Lerp(g, 0.89f * paintWear, paint);
                        b = Mathf.Lerp(b, 0.92f * paintWear, paint);
                    }

                    // Height for asphalt normal
                    h[y * s + x] = (grain * 0.55f + micro * 0.45f) * Mathf.Lerp(1f, 0.22f, puddle);

                    // Metallic=0.04, Smoothness in Alpha (puddles & tire tracks reflect sky/lights!)
                    float smooth = Mathf.Clamp01(0.24f + trackWear * 0.45f + puddle * 0.62f + grain * 0.06f);
                    colPx[y * s + x] = new Color(r, g, b, 1f);
                    msPx[y * s + x] = new Color(0.05f, 0.05f, 0.05f, smooth);
                }
            }
            _asphaltAlbedo.SetPixels32(colPx);
            FinalizeTex(_asphaltAlbedo, true, true);
            _asphaltSmooth.SetPixels32(msPx);
            FinalizeTex(_asphaltSmooth, true, true);
            _asphaltNormal = BuildNormalFromHeight(h, s, s, 4.2f, true);
        }

        public static Texture2D AsphaltAlbedo() { EnsureAsphalt(); return _asphaltAlbedo; }
        public static Texture2D AsphaltNormal() { EnsureAsphalt(); return _asphaltNormal; }
        public static Texture2D AsphaltMetallicSmoothness() { EnsureAsphalt(); return _asphaltSmooth; }

        public static void EnsureKerb()
        {
            if (_kerbAlbedo != null) return;
            const int s = 256;
            _kerbAlbedo = new Texture2D(s, s, TextureFormat.RGBA32, true, false);
            var h = new float[s * s];
            var px = new Color32[s * s];
            for (int y = 0; y < s; y++)
            {
                float v = y / (float)s;
                bool redBand = (Mathf.FloorToInt(v * 4f) % 2) == 0;
                float seam = Mathf.Abs(Mathf.Repeat(v * 4f, 1f) - 0.5f) > 0.47f ? 0.55f : 1f;
                for (int x = 0; x < s; x++)
                {
                    float u = x / (float)s;
                    float grit = FbmTile(u, v, 16, 3, 211);
                    float ridge = Mathf.Sin(v * Mathf.PI * 32f) * 0.15f + 0.5f;
                    h[y * s + x] = grit * 0.5f + ridge * 0.5f;
                    float tireScuff = Mathf.Clamp01(0.75f + grit * 0.30f - Mathf.Abs(u - 0.5f) * 0.2f) * seam;
                    Color baseC = redBand ? new Color(0.76f, 0.12f, 0.13f) : new Color(0.86f, 0.87f, 0.88f);
                    px[y * s + x] = new Color(baseC.r * tireScuff, baseC.g * tireScuff, baseC.b * tireScuff, 1f);
                }
            }
            _kerbAlbedo.SetPixels32(px);
            FinalizeTex(_kerbAlbedo, true, true);
            _kerbNormal = BuildNormalFromHeight(h, s, s, 3.8f, true);
        }

        public static Texture2D KerbAlbedo() { EnsureKerb(); return _kerbAlbedo; }
        public static Texture2D KerbNormal() { EnsureKerb(); return _kerbNormal; }

        public static void EnsureGuardrail()
        {
            if (_guardrailAlbedo != null) return;
            const int s = 256;
            _guardrailAlbedo = new Texture2D(s, s, TextureFormat.RGBA32, true, false);
            var h = new float[s * s];
            var px = new Color32[s * s];
            for (int y = 0; y < s; y++)
            {
                float v = y / (float)s;
                float wave = Mathf.Sin(v * Mathf.PI * 4f) * 0.5f + 0.5f;
                for (int x = 0; x < s; x++)
                {
                    float u = x / (float)s;
                    float brush = FbmTile(u * 0.25f, v * 2f, 16, 2, 307);
                    float grime = 0.78f + brush * 0.22f;
                    bool bolt = Mathf.Abs(Mathf.Repeat(u * 4f, 1f) - 0.5f) < 0.03f && Mathf.Abs(v - 0.5f) < 0.04f;
                    float lum = (0.48f + wave * 0.18f) * grime * (bolt ? 0.5f : 1f);
                    h[y * s + x] = wave * 0.85f + brush * 0.15f;
                    px[y * s + x] = new Color(lum * 0.96f, lum * 0.98f, lum * 1.02f, 1f);
                }
            }
            _guardrailAlbedo.SetPixels32(px);
            FinalizeTex(_guardrailAlbedo, true, true);
            _guardrailNormal = BuildNormalFromHeight(h, s, s, 5.2f, true);
        }

        public static Texture2D GuardrailAlbedo() { EnsureGuardrail(); return _guardrailAlbedo; }
        public static Texture2D GuardrailNormal() { EnsureGuardrail(); return _guardrailNormal; }

        public static void EnsureCarbon()
        {
            if (_carbonAlbedo != null) return;
            const int s = 128;
            _carbonAlbedo = new Texture2D(s, s, TextureFormat.RGBA32, true, false);
            var h = new float[s * s];
            var px = new Color32[s * s];
            for (int y = 0; y < s; y++)
            {
                for (int x = 0; x < s; x++)
                {
                    int cellX = (x / 4) % 4;
                    int cellY = (y / 4) % 4;
                    bool horiz = ((cellX + cellY) % 4) < 2;
                    float sub = horiz ? ((x % 4) / 3f) : ((y % 4) / 3f);
                    float sheen = 0.06f + Mathf.Sin(sub * Mathf.PI) * (horiz ? 0.09f : 0.045f);
                    h[y * s + x] = Mathf.Sin(sub * Mathf.PI) * (horiz ? 0.7f : 0.4f);
                    px[y * s + x] = new Color(sheen, sheen * 1.02f, sheen * 1.06f, 1f);
                }
            }
            _carbonAlbedo.SetPixels32(px);
            FinalizeTex(_carbonAlbedo, true, true);
            _carbonNormal = BuildNormalFromHeight(h, s, s, 2.2f, true);
        }

        public static Texture2D CarbonAlbedo() { EnsureCarbon(); return _carbonAlbedo; }
        public static Texture2D CarbonNormal() { EnsureCarbon(); return _carbonNormal; }

        public static void EnsureShowroomFloor()
        {
            if (_showroomFloorAlbedo != null) return;
            const int s = 512;
            _showroomFloorAlbedo = new Texture2D(s, s, TextureFormat.RGBA32, true, false);
            _showroomFloorSmooth = new Texture2D(s, s, TextureFormat.RGBA32, true, true);
            var h = new float[s * s];
            var px = new Color32[s * s];
            var ms = new Color32[s * s];

            for (int y = 0; y < s; y++)
            {
                float v = y / (float)s;
                for (int x = 0; x < s; x++)
                {
                    float u = x / (float)s;
                    float cloud = FbmTile(u, v, 6, 4, 419);
                    float fine = FbmTile(u, v, 24, 2, 433);
                    float sx = Mathf.Abs(Mathf.Repeat(u * 2f, 1f) - 0.5f);
                    float sy = Mathf.Abs(Mathf.Repeat(v * 2f, 1f) - 0.5f);
                    float seam = (sx > 0.494f || sy > 0.494f) ? 1f : 0f;

                    float lum = (0.095f + cloud * 0.048f + fine * 0.015f) * Mathf.Lerp(1f, 0.38f, seam);
                    px[y * s + x] = new Color(lum * 0.96f, lum * 0.98f, lum * 1.03f, 1f);
                    float sm = Mathf.Lerp(0.56f + cloud * 0.24f, 0.12f, seam);
                    ms[y * s + x] = new Color(0.08f, 0.08f, 0.08f, Mathf.Clamp01(sm));
                    h[y * s + x] = (cloud * 0.35f + fine * 0.25f) - seam * 0.45f;
                }
            }
            _showroomFloorAlbedo.SetPixels32(px);
            FinalizeTex(_showroomFloorAlbedo, true, true);
            _showroomFloorSmooth.SetPixels32(ms);
            FinalizeTex(_showroomFloorSmooth, true, true);
            _showroomFloorNormal = BuildNormalFromHeight(h, s, s, 2.4f, true);
        }

        public static Texture2D ShowroomFloorAlbedo() { EnsureShowroomFloor(); return _showroomFloorAlbedo; }
        public static Texture2D ShowroomFloorNormal() { EnsureShowroomFloor(); return _showroomFloorNormal; }
        public static Texture2D ShowroomFloorMetallicSmoothness() { EnsureShowroomFloor(); return _showroomFloorSmooth; }

        public static void EnsureSkyscraper()
        {
            if (_skyscraperAlbedo != null) return;
            const int s = 512;
            _skyscraperAlbedo = new Texture2D(s, s, TextureFormat.RGBA32, true, false);
            _skyscraperEmission = new Texture2D(s, s, TextureFormat.RGBA32, true, false);
            var px = new Color32[s * s];
            var em = new Color32[s * s];

            const int cols = 8;
            const int rows = 16;
            for (int y = 0; y < s; y++)
            {
                float v = y / (float)s;
                int ry = Mathf.FloorToInt(v * rows);
                float fv = Mathf.Repeat(v * rows, 1f);
                for (int x = 0; x < s; x++)
                {
                    float u = x / (float)s;
                    int cx = Mathf.FloorToInt(u * cols);
                    float fu = Mathf.Repeat(u * cols, 1f);
                    bool frame = fu < 0.09f || fu > 0.91f || fv < 0.14f || fv > 0.86f;
                    if (frame)
                    {
                        px[y * s + x] = new Color(0.06f, 0.07f, 0.09f, 1f);
                        em[y * s + x] = new Color(0f, 0f, 0f, 1f);
                        continue;
                    }
                    float seed = Hash(cx, ry, 701);
                    float litChance = Hash(cx, ry, 709);
                    float rowBias = 0.25f + (ry % 4 == 0 ? 0.25f : 0f);
                    bool isLit = litChance > (0.58f - rowBias * 0.25f);
                    float tint = 0.09f + seed * 0.06f;
                    px[y * s + x] = new Color(tint * 0.85f, tint * 0.95f, tint * 1.18f, 1f);
                    if (isLit)
                    {
                        float grad = Mathf.Lerp(1.0f, 0.45f, fv);
                        bool warm = seed > 0.36f;
                        Color ec = warm
                            ? new Color(1.0f, 0.84f, 0.58f) * (0.55f + seed * 0.65f) * grad
                            : new Color(0.70f, 0.86f, 1.0f) * (0.48f + seed * 0.52f) * grad;
                        em[y * s + x] = new Color(Mathf.Clamp01(ec.r), Mathf.Clamp01(ec.g), Mathf.Clamp01(ec.b), 1f);
                    }
                    else
                    {
                        em[y * s + x] = new Color(0f, 0f, 0f, 1f);
                    }
                }
            }
            _skyscraperAlbedo.SetPixels32(px);
            FinalizeTex(_skyscraperAlbedo, true, true);
            _skyscraperEmission.SetPixels32(em);
            FinalizeTex(_skyscraperEmission, true, true);
        }

        public static Texture2D SkyscraperAlbedo() { EnsureSkyscraper(); return _skyscraperAlbedo; }
        public static Texture2D SkyscraperEmission() { EnsureSkyscraper(); return _skyscraperEmission; }

        public static Texture2D BrakeRotorAlbedo()
        {
            if (_brakeRotorAlbedo != null) return _brakeRotorAlbedo;
            const int s = 128;
            _brakeRotorAlbedo = new Texture2D(s, s, TextureFormat.RGBA32, true, false);
            var px = new Color32[s * s];
            for (int y = 0; y < s; y++)
            {
                for (int x = 0; x < s; x++)
                {
                    float u = (x / (float)(s - 1)) * 2f - 1f;
                    float v = (y / (float)(s - 1)) * 2f - 1f;
                    float r = Mathf.Sqrt(u * u + v * v);
                    float ang = Mathf.Atan2(v, u);
                    float brushed = 0.58f + Mathf.Sin(r * 95f) * 0.08f;
                    bool hole = r > 0.42f && r < 0.88f && Mathf.Abs(Mathf.Repeat((ang + Mathf.PI) / (Mathf.PI / 6f), 1f) - 0.5f) < 0.14f
                                && Mathf.Abs(Mathf.Repeat(r * 6f, 1f) - 0.5f) < 0.14f;
                    float lum = r < 0.34f ? 0.18f : (hole ? 0.10f : brushed);
                    px[y * s + x] = new Color(lum, lum, lum * 1.02f, r <= 0.98f ? 1f : 0f);
                }
            }
            _brakeRotorAlbedo.SetPixels32(px);
            return FinalizeTex(_brakeRotorAlbedo, false, true);
        }

        public static Texture2D SoftContactShadow()
        {
            if (_contactShadow != null) return _contactShadow;
            const int s = 128;
            _contactShadow = new Texture2D(s, s, TextureFormat.RGBA32, false, false);
            var px = new Color32[s * s];
            for (int y = 0; y < s; y++)
            {
                for (int x = 0; x < s; x++)
                {
                    float u = (x / (float)(s - 1)) * 2f - 1f;
                    float v = (y / (float)(s - 1)) * 2f - 1f;
                    float d = Mathf.Sqrt(u * u * 1.25f + v * v * 0.92f);
                    float core = Mathf.SmoothStep(1.0f, 0.30f, d);
                    float a = Mathf.Clamp01(core * 0.86f);
                    px[y * s + x] = new Color(0f, 0f, 0f, a);
                }
            }
            _contactShadow.SetPixels32(px);
            return FinalizeTex(_contactShadow, false, false);
        }

        private static void EnsureBoostPad()
        {
            if (_boostPadAlbedo != null) return;
            const int w = 128;
            const int h = 256;
            _boostPadAlbedo = new Texture2D(w, h, TextureFormat.RGBA32, true, false);
            _boostPadEmission = new Texture2D(w, h, TextureFormat.RGBA32, true, false);
            var alb = new Color32[w * h];
            var em = new Color32[w * h];
            for (int y = 0; y < h; y++)
            {
                float v = y / (float)h;
                float repV = Mathf.Repeat(v * 3f, 1f);
                for (int x = 0; x < w; x++)
                {
                    float u = x / (float)(w - 1);
                    float dx = Mathf.Abs(u - 0.5f) * 2f; // 0 center .. 1 edge
                    float border = dx > 0.88f ? 1f : 0f;
                    // Forward-pointing chevron arrow band
                    float chevPos = repV - (1f - dx) * 0.52f;
                    float band = Mathf.Exp(-Mathf.Pow((chevPos - 0.28f) * 8.5f, 2f)) * (1f - Mathf.SmoothStep(0.76f, 0.90f, dx));
                    float glow = Mathf.Clamp01(band * 1.15f + border * 0.85f);
                    Color baseCol = Color.Lerp(new Color(0.03f, 0.12f, 0.24f), new Color(0.18f, 0.86f, 1.0f), glow);
                    Color emCol = Color.Lerp(Color.black, new Color(0.22f, 0.90f, 1.0f), Mathf.Clamp01(band * 1.25f + border * 0.65f));
                    alb[y * w + x] = baseCol;
                    em[y * w + x] = emCol;
                }
            }
            _boostPadAlbedo.SetPixels32(alb);
            FinalizeTex(_boostPadAlbedo, true, true);
            _boostPadEmission.SetPixels32(em);
            FinalizeTex(_boostPadEmission, true, true);
        }

        public static Texture2D BoostPadAlbedo() { EnsureBoostPad(); return _boostPadAlbedo; }
        public static Texture2D BoostPadEmission() { EnsureBoostPad(); return _boostPadEmission; }

        public static Texture2D CheckeredGridTexture()
        {
            if (_checkeredGrid != null) return _checkeredGrid;
            const int w = 256;
            const int h = 64;
            _checkeredGrid = new Texture2D(w, h, TextureFormat.RGBA32, true, false);
            var px = new Color32[w * h];
            for (int y = 0; y < h; y++)
            {
                int cy = (y * 4) / h;
                for (int x = 0; x < w; x++)
                {
                    int cx = (x * 16) / w;
                    bool white = ((cx + cy) & 1) == 0;
                    float edge = (y < 4 || y >= h - 4) ? 1f : 0f;
                    float lum = edge > 0.5f ? 0.95f : (white ? 0.92f : 0.06f);
                    px[y * w + x] = new Color(lum, lum, lum, 1f);
                }
            }
            _checkeredGrid.SetPixels32(px);
            return FinalizeTex(_checkeredGrid, false, true);
        }

        public static Texture2D CornerChevronSignTexture()
        {
            if (_cornerChevron != null) return _cornerChevron;
            const int w = 128;
            const int h = 64;
            _cornerChevron = new Texture2D(w, h, TextureFormat.RGBA32, true, false);
            var px = new Color32[w * h];
            for (int y = 0; y < h; y++)
            {
                float v = (y / (float)(h - 1)) * 2f - 1f; // -1..1
                float av = Mathf.Abs(v);
                for (int x = 0; x < w; x++)
                {
                    float u = x / (float)(w - 1);
                    float d1 = Mathf.Abs((u - 0.32f) + av * 0.24f);
                    float d2 = Mathf.Abs((u - 0.68f) + av * 0.24f);
                    bool arrow = (d1 < 0.095f || d2 < 0.095f) && av < 0.84f;
                    bool frame = u < 0.04f || u > 0.96f || av > 0.90f;
                    px[y * w + x] = arrow
                        ? new Color(1.0f, 0.78f, 0.08f, 1f)
                        : (frame ? new Color(0.24f, 0.26f, 0.30f, 1f) : new Color(0.05f, 0.06f, 0.08f, 1f));
                }
            }
            _cornerChevron.SetPixels32(px);
            return FinalizeTex(_cornerChevron, false, true);
        }

        public static Texture2D SoftLightPoolTexture()
        {
            if (_softLightPool != null) return _softLightPool;
            const int s = 128;
            _softLightPool = new Texture2D(s, s, TextureFormat.RGBA32, false, false);
            var px = new Color32[s * s];
            for (int y = 0; y < s; y++)
            {
                float v = (y / (float)(s - 1)) * 2f - 1f;
                for (int x = 0; x < s; x++)
                {
                    float u = (x / (float)(s - 1)) * 2f - 1f;
                    float r2 = u * u + v * v;
                    float g = Mathf.Clamp01(Mathf.Exp(-r2 * 4.8f) * Mathf.SmoothStep(1.0f, 0.65f, Mathf.Sqrt(r2)));
                    px[y * s + x] = new Color(1f, 1f, 1f, g);
                }
            }
            _softLightPool.SetPixels32(px);
            return FinalizeTex(_softLightPool, false, false);
        }
    }
}
