using UnityEngine;

namespace NitroApex.Core
{
    /// <summary>
    /// Single source of truth for Nitro Apex 3D's palette (Art Bible: Neon Apex Motorsport).
    /// Style: Sleek HDR metallic arcade racer — dark sapphire twilight roads lit by electric cyan,
    /// solar amber nitro, and shockwave violet accents with warm key light and cool shadow bounce.
    /// </summary>
    public static class NitroPalette
    {
        public static readonly Color DeepVoid = FromHex(0x050814);
        public static readonly Color DeepShadow = FromHex(0x090D1A);
        public static readonly Color Asphalt = FromHex(0x121726);
        public static readonly Color Curb = FromHex(0x232D4A);
        public static readonly Color GlassPanel = FromHex(0x0D1426, 0.86f);
        public static readonly Color GlassPanelLight = FromHex(0x182442, 0.78f);
        public static readonly Color GlassStroke = FromHex(0x3B5387, 0.75f);

        public static readonly Color PureWhite = FromHex(0xF5FAFF);
        public static readonly Color MutedSilver = FromHex(0x9BAAC7);
        public static readonly Color CarbonDark = FromHex(0x1A2233);
        public static readonly Color TireRubber = FromHex(0x10131C);
        public static readonly Color TintedGlass = FromHex(0x0B1528);

        public static readonly Color HeroCyan = FromHex(0x00E5FF);
        public static readonly Color NeonCyan = FromHex(0x00F0FF);
        public static readonly Color NitroAmber = FromHex(0xFF9E00);
        public static readonly Color NitroGold = FromHex(0xFFFFC933);
        public static readonly Color ShockwaveViolet = FromHex(0xE100FF);
        public static readonly Color Emerald = FromHex(0x00E676);
        public static readonly Color AcidGreen = FromHex(0x00FF87);
        public static readonly Color RaceRed = FromHex(0xFF1E42);
        public static readonly Color LaserMagenta = FromHex(0xFF006E);
        public static readonly Color SapphireBlue = FromHex(0x2962FF);
        public static readonly Color GoldStar = FromHex(0xFFD54F);

        // Scene lighting & atmospheric story
        public static readonly Color WarmKeyLight = FromHex(0xFFE4C4);
        public static readonly Color CoolSkyAmbient = FromHex(0x2C4980);
        public static readonly Color EquatorAmbient = FromHex(0x1B233D);
        public static readonly Color GroundDarkAmbient = FromHex(0x12101A);
        public static readonly Color FogTint = FromHex(0x121A33);
        public static readonly Color SkyZenith = FromHex(0x040718);
        public static readonly Color SkyHorizon = FromHex(0x19123B);

        // Transparent utility
        public static readonly Color Clear = new Color(0f, 0f, 0f, 0f);
        public static readonly Color DimBackdrop = FromHex(0x030610, 0.88f);

        public static Color FromHex(uint rgb, float alpha = 1f)
        {
            float r = ((rgb >> 16) & 0xFF) / 255f;
            float g = ((rgb >> 8) & 0xFF) / 255f;
            float b = (rgb & 0xFF) / 255f;
            return new Color(r, g, b, alpha);
        }

        public static Color FromArgb(int argb)
        {
            float a = ((argb >> 24) & 0xFF) / 255f;
            if (a <= 0f) a = 1f;
            float r = ((argb >> 16) & 0xFF) / 255f;
            float g = ((argb >> 8) & 0xFF) / 255f;
            float b = (argb & 0xFF) / 255f;
            return new Color(r, g, b, a);
        }

        public static int ToArgb(Color c)
        {
            int a = Mathf.Clamp(Mathf.RoundToInt(c.a * 255f), 0, 255);
            int r = Mathf.Clamp(Mathf.RoundToInt(c.r * 255f), 0, 255);
            int g = Mathf.Clamp(Mathf.RoundToInt(c.g * 255f), 0, 255);
            int b = Mathf.Clamp(Mathf.RoundToInt(c.b * 255f), 0, 255);
            return (a << 24) | (r << 16) | (g << 8) | b;
        }
    }
}
