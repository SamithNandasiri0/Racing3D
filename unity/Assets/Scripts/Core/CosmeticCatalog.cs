using System;
using System.Collections.Generic;
using UnityEngine;

namespace NitroApex.Core
{
    public class PaintSpec
    {
        public string id;
        public int argb;
        public int finishType; // 0 = Metallic, 1 = Liquid Chrome/Gold, 2 = Chameleon Iridescent
        public CosmeticTier tier;
        public string shortCode;
    }

    public static class CosmeticCatalog
    {
        public static readonly PaintSpec[] AllPaints =
        {
            // FREE starter finishes (0s)
            new PaintSpec { id = "paint_cyan", argb = unchecked((int)0xFF00E5FF), finishType = 0, tier = CosmeticTier.FREE, shortCode = "CYN" },
            new PaintSpec { id = "paint_red", argb = unchecked((int)0xFFFF1E42), finishType = 0, tier = CosmeticTier.FREE, shortCode = "RED" },
            new PaintSpec { id = "paint_white", argb = unchecked((int)0xFFE8EEF5), finishType = 0, tier = CosmeticTier.FREE, shortCode = "WHT" },
            new PaintSpec { id = "paint_carbon", argb = unchecked((int)0xFF1A2233), finishType = 0, tier = CosmeticTier.FREE, shortCode = "CRB" },

            // STANDARD 30s ad finishes
            new PaintSpec { id = "paint_amber", argb = unchecked((int)0xFFFF9E00), finishType = 0, tier = CosmeticTier.STANDARD_30S, shortCode = "AMB" },
            new PaintSpec { id = "paint_emerald", argb = unchecked((int)0xFF00E676), finishType = 0, tier = CosmeticTier.STANDARD_30S, shortCode = "EMR" },
            new PaintSpec { id = "paint_violet", argb = unchecked((int)0xFFE100FF), finishType = 0, tier = CosmeticTier.STANDARD_30S, shortCode = "VLT" },
            new PaintSpec { id = "paint_sapphire", argb = unchecked((int)0xFF2962FF), finishType = 0, tier = CosmeticTier.STANDARD_30S, shortCode = "SAP" },

            // PREMIUM 60s ad exotic finishes
            new PaintSpec { id = "paint_gold_24k", argb = unchecked((int)0xFFFFC933), finishType = 1, tier = CosmeticTier.PREMIUM_60S, shortCode = "24K" },
            new PaintSpec { id = "paint_crimson_chrome", argb = unchecked((int)0xFFFF003C), finishType = 1, tier = CosmeticTier.PREMIUM_60S, shortCode = "CHR" },
            new PaintSpec { id = "paint_quantum_shift", argb = unchecked((int)0xFF00FFC8), finishType = 2, tier = CosmeticTier.PREMIUM_60S, shortCode = "QTM" },
            new PaintSpec { id = "paint_obsidian_prism", argb = unchecked((int)0xFF8B00FF), finishType = 2, tier = CosmeticTier.PREMIUM_60S, shortCode = "PRS" }
        };

        public static readonly WheelStyle[] AllWheels = (WheelStyle[])Enum.GetValues(typeof(WheelStyle));
        public static readonly DiffuserStyle[] AllDiffusers = (DiffuserStyle[])Enum.GetValues(typeof(DiffuserStyle));
        public static readonly LightKitStyle[] AllLightKits = (LightKitStyle[])Enum.GetValues(typeof(LightKitStyle));

        public static string WheelItemId(WheelStyle style) => "wheel_" + style.ToString().ToLowerInvariant();
        public static string DiffuserItemId(DiffuserStyle style) => "diffuser_" + style.ToString().ToLowerInvariant();
        public static string LightItemId(LightKitStyle style) => "light_" + style.ToString().ToLowerInvariant();

        public static string ShortCode(WheelStyle s)
        {
            switch (s)
            {
                case WheelStyle.TWIN_5_SPOKE: return "W1";
                case WheelStyle.TURBINE_AERO: return "W2";
                case WheelStyle.FORGED_GOLD_MESH: return "W3";
                default: return "W4";
            }
        }

        public static string ShortCode(DiffuserStyle s)
        {
            switch (s)
            {
                case DiffuserStyle.STOCK_AERO: return "D1";
                case DiffuserStyle.STREET_DIFFUSER: return "D2";
                case DiffuserStyle.GT3_CARBON_DIFFUSER: return "D3";
                default: return "D4";
            }
        }

        public static string ShortCode(LightKitStyle s)
        {
            switch (s)
            {
                case LightKitStyle.XENON_WHITE: return "L1";
                case LightKitStyle.CYBER_CYAN: return "L2";
                case LightKitStyle.SOLAR_GOLD: return "L3";
                case LightKitStyle.DEMON_CRIMSON: return "L4";
                default: return "L5";
            }
        }

        public static CosmeticTier TierOf(WheelStyle s)
        {
            switch (s)
            {
                case WheelStyle.TWIN_5_SPOKE: return CosmeticTier.FREE;
                case WheelStyle.TURBINE_AERO:
                case WheelStyle.FORGED_GOLD_MESH: return CosmeticTier.STANDARD_30S;
                default: return CosmeticTier.PREMIUM_60S;
            }
        }

        public static CosmeticTier TierOf(DiffuserStyle s)
        {
            switch (s)
            {
                case DiffuserStyle.STOCK_AERO: return CosmeticTier.FREE;
                case DiffuserStyle.STREET_DIFFUSER:
                case DiffuserStyle.GT3_CARBON_DIFFUSER: return CosmeticTier.STANDARD_30S;
                default: return CosmeticTier.PREMIUM_60S;
            }
        }

        public static CosmeticTier TierOf(LightKitStyle s)
        {
            switch (s)
            {
                case LightKitStyle.XENON_WHITE: return CosmeticTier.FREE;
                case LightKitStyle.CYBER_CYAN:
                case LightKitStyle.SOLAR_GOLD: return CosmeticTier.STANDARD_30S;
                default: return CosmeticTier.PREMIUM_60S;
            }
        }

        public static Color HeadlightColor(LightKitStyle s)
        {
            switch (s)
            {
                case LightKitStyle.XENON_WHITE: return NitroPalette.PureWhite;
                case LightKitStyle.CYBER_CYAN: return NitroPalette.NeonCyan;
                case LightKitStyle.SOLAR_GOLD: return NitroPalette.GoldStar;
                case LightKitStyle.DEMON_CRIMSON: return NitroPalette.RaceRed;
                default: return NitroPalette.ShockwaveViolet;
            }
        }

        public static int UnderglowArgb(LightKitStyle s)
        {
            switch (s)
            {
                case LightKitStyle.XENON_WHITE: return unchecked((int)0xFF00F0FF);
                case LightKitStyle.CYBER_CYAN: return unchecked((int)0xFF00F0FF);
                case LightKitStyle.SOLAR_GOLD: return unchecked((int)0xFFFFAA00);
                case LightKitStyle.DEMON_CRIMSON: return unchecked((int)0xFFFF006E);
                default: return unchecked((int)0xFFE100FF);
            }
        }

        public static PaintSpec PaintByArgb(int argb)
        {
            for (int i = 0; i < AllPaints.Length; i++)
                if (AllPaints[i].argb == argb) return AllPaints[i];
            return null;
        }

        public static PaintSpec PaintById(string itemId)
        {
            for (int i = 0; i < AllPaints.Length; i++)
                if (AllPaints[i].id == itemId) return AllPaints[i];
            return null;
        }

        public static int FinishTypeForArgb(int argb)
        {
            var p = PaintByArgb(argb);
            return p != null ? p.finishType : 0;
        }

        public static string PaintIdForArgb(int argb) => PaintByArgb(argb)?.id;

        public static CosmeticTier TierForItem(string itemId)
        {
            var paint = PaintById(itemId);
            if (paint != null) return paint.tier;
            for (int i = 0; i < AllWheels.Length; i++)
                if (WheelItemId(AllWheels[i]) == itemId) return TierOf(AllWheels[i]);
            for (int i = 0; i < AllDiffusers.Length; i++)
                if (DiffuserItemId(AllDiffusers[i]) == itemId) return TierOf(AllDiffusers[i]);
            for (int i = 0; i < AllLightKits.Length; i++)
                if (LightItemId(AllLightKits[i]) == itemId) return TierOf(AllLightKits[i]);
            return CosmeticTier.PREMIUM_60S;
        }

        public static int RequiredAdSecondsForItem(string itemId) => (int)TierForItem(itemId);

        public static List<string> DefaultUnlockedIds()
        {
            var list = new List<string>();
            for (int i = 0; i < AllPaints.Length; i++)
                if (AllPaints[i].tier == CosmeticTier.FREE) list.Add(AllPaints[i].id);
            list.Add("paint_amber");
            list.Add("paint_emerald");
            list.Add(WheelItemId(WheelStyle.TWIN_5_SPOKE));
            list.Add(DiffuserItemId(DiffuserStyle.STOCK_AERO));
            list.Add(LightItemId(LightKitStyle.XENON_WHITE));
            return list;
        }

        public static WheelStyle? WheelFromId(string itemId)
        {
            for (int i = 0; i < AllWheels.Length; i++)
                if (WheelItemId(AllWheels[i]) == itemId) return AllWheels[i];
            return null;
        }

        public static DiffuserStyle? DiffuserFromId(string itemId)
        {
            for (int i = 0; i < AllDiffusers.Length; i++)
                if (DiffuserItemId(AllDiffusers[i]) == itemId) return AllDiffusers[i];
            return null;
        }

        public static LightKitStyle? LightKitFromId(string itemId)
        {
            for (int i = 0; i < AllLightKits.Length; i++)
                if (LightItemId(AllLightKits[i]) == itemId) return AllLightKits[i];
            return null;
        }
    }
}
