using System.Collections.Generic;

namespace NitroApex.Core
{
    public static class SupercarCatalog
    {
        public static readonly CarClass[] AllClasses = { CarClass.D, CarClass.C, CarClass.B, CarClass.A };

        /// <summary>
        /// Strictly 1 car unlocked at the beginning. Players must collect Points (PTS)
        /// or watch 60s watch-then-skip ads (1–2 ads for regular cars, 5 ads for Apex LMH-01).
        /// </summary>
        public static readonly SupercarId[] StarterUnlocked =
        {
            SupercarId.VEKTOR_88_GT
        };

        public static readonly SupercarSpec[] AllCars =
        {
            // ===================== CLASS D (Starter & Street Performance — 60s Watch-Then-Skip Ads, 1 Ad) =====================
            new SupercarSpec
            {
                id = SupercarId.VEKTOR_88_GT, shortCode = "V88", displayName = "Vektor 88 GT", glbSlug = "v88",
                carClass = CarClass.D, topSpeedKmh = 278f, accelRating = 68f, handlingRating = 72f, nitroRating = 66f,
                massKg = 1480f, downforceFactor = 0.65f, dragCoeff = 0.31f, engineType = EngineType.V6_TT,
                unlockPrice = 0, unlockAdCount = 0, unlockAdDurationSec = 0,
                defaultPaintArgb = unchecked((int)0xFFC42034), defaultUnderglowArgb = unchecked((int)0xFF38BDF8),
                visual = new SupercarVisualParams {
                    bodyLength = 4.33f, bodyWidth = 1.87f, bodyHeight = 1.31f, wheelbase = 2.55f, trackWidth = 1.62f,
                    wheelRadius = 0.35f, wheelWidth = 0.27f, noseSlope = 0.30f, cabinWidthRatio = 0.78f, cabinApexOffsetZ = -0.14f,
                    spoilerStyle = SpoilerStyle.LOW_GT, taillightStyle = TaillightStyle.BOOMERANG_LED, dualExhaustSplit = true,
                    archetype = BodyArchetype.SPORT_COUPE
                }
            },
            new SupercarSpec
            {
                id = SupercarId.KURO_RS_6, shortCode = "KURO", displayName = "Kuro RS-6", glbSlug = "kuro",
                carClass = CarClass.D, topSpeedKmh = 290f, accelRating = 72f, handlingRating = 75f, nitroRating = 70f,
                massKg = 1520f, downforceFactor = 0.72f, dragCoeff = 0.30f, engineType = EngineType.V6_TT,
                unlockPrice = 3500, unlockAdCount = 1, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFFB91C1C), defaultUnderglowArgb = unchecked((int)0xFFEF4444),
                visual = new SupercarVisualParams {
                    bodyLength = 4.38f, bodyWidth = 1.88f, bodyHeight = 1.29f, wheelbase = 2.47f, trackWidth = 1.63f,
                    wheelRadius = 0.35f, wheelWidth = 0.28f, noseSlope = 0.32f, cabinWidthRatio = 0.76f, cabinApexOffsetZ = -0.22f,
                    spoilerStyle = SpoilerStyle.LOW_GT, taillightStyle = TaillightStyle.LIGHT_BAR, dualExhaustSplit = true,
                    archetype = BodyArchetype.SPORT_COUPE
                }
            },
            new SupercarSpec
            {
                id = SupercarId.TITAN_V8_GT, shortCode = "TITAN", displayName = "Titan V8 GT", glbSlug = "titan",
                carClass = CarClass.D, topSpeedKmh = 304f, accelRating = 75f, handlingRating = 80f, nitroRating = 73f,
                massKg = 1420f, downforceFactor = 0.90f, dragCoeff = 0.30f, engineType = EngineType.FLAT_6,
                unlockPrice = 5500, unlockAdCount = 1, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFF1D4ED8), defaultUnderglowArgb = unchecked((int)0xFF38BDF8),
                visual = new SupercarVisualParams {
                    bodyLength = 4.46f, bodyWidth = 1.88f, bodyHeight = 1.26f, wheelbase = 2.48f, trackWidth = 1.63f,
                    wheelRadius = 0.35f, wheelWidth = 0.28f, noseSlope = 0.27f, cabinWidthRatio = 0.75f, cabinApexOffsetZ = 0.04f,
                    spoilerStyle = SpoilerStyle.FORGED_WING, taillightStyle = TaillightStyle.LIGHT_BAR, dualExhaustSplit = true,
                    archetype = BodyArchetype.TRACK_GT
                }
            },
            new SupercarSpec
            {
                id = SupercarId.APEX_RAID_X, shortCode = "RAID X", displayName = "Apex Raid X", glbSlug = "raid",
                carClass = CarClass.D, topSpeedKmh = 315f, accelRating = 78f, handlingRating = 76f, nitroRating = 74f,
                massKg = 1720f, downforceFactor = 0.85f, dragCoeff = 0.29f, engineType = EngineType.V6_TT,
                unlockPrice = 8000, unlockAdCount = 1, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFFD97706), defaultUnderglowArgb = unchecked((int)0xFFEF4444),
                visual = new SupercarVisualParams {
                    bodyLength = 4.68f, bodyWidth = 1.92f, bodyHeight = 1.30f, wheelbase = 2.78f, trackWidth = 1.66f,
                    wheelRadius = 0.36f, wheelWidth = 0.29f, noseSlope = 0.32f, cabinWidthRatio = 0.78f, cabinApexOffsetZ = -0.10f,
                    spoilerStyle = SpoilerStyle.LOW_GT, taillightStyle = TaillightStyle.QUAD_RINGS, dualExhaustSplit = true,
                    archetype = BodyArchetype.SPORT_COUPE
                }
            },

            // ===================== CLASS C (Sport Exotics — 60s Watch-Then-Skip Ads, 1–2 Ads) =====================
            new SupercarSpec
            {
                id = SupercarId.SHADOW_GT_BLACK, shortCode = "SHADOW", displayName = "Shadow GT Black", glbSlug = "shadow",
                carClass = CarClass.C, topSpeedKmh = 331f, accelRating = 81f, handlingRating = 83f, nitroRating = 77f,
                massKg = 1595f, downforceFactor = 0.96f, dragCoeff = 0.31f, engineType = EngineType.V10,
                unlockPrice = 14000, unlockAdCount = 1, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFF334155), defaultUnderglowArgb = unchecked((int)0xFF10B981),
                visual = new SupercarVisualParams {
                    bodyLength = 4.43f, bodyWidth = 1.94f, bodyHeight = 1.24f, wheelbase = 2.65f, trackWidth = 1.68f,
                    wheelRadius = 0.36f, wheelWidth = 0.30f, noseSlope = 0.24f, cabinWidthRatio = 0.76f, cabinApexOffsetZ = 0.14f,
                    spoilerStyle = SpoilerStyle.LOW_GT, taillightStyle = TaillightStyle.TWIN_SQUARES, dualExhaustSplit = true,
                    archetype = BodyArchetype.MID_EXOTIC
                }
            },
            new SupercarSpec
            {
                id = SupercarId.SCORCH_DRIFT_R, shortCode = "SCORCH", displayName = "Scorch Drift-R", glbSlug = "scorch",
                carClass = CarClass.C, topSpeedKmh = 336f, accelRating = 83f, handlingRating = 86f, nitroRating = 79f,
                massKg = 1540f, downforceFactor = 1.28f, dragCoeff = 0.31f, engineType = EngineType.V8_TT,
                unlockPrice = 18000, unlockAdCount = 1, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFFD97706), defaultUnderglowArgb = unchecked((int)0xFFF59E0B),
                visual = new SupercarVisualParams {
                    bodyLength = 4.55f, bodyWidth = 1.96f, bodyHeight = 1.26f, wheelbase = 2.63f, trackWidth = 1.70f,
                    wheelRadius = 0.36f, wheelWidth = 0.31f, noseSlope = 0.34f, cabinWidthRatio = 0.73f, cabinApexOffsetZ = -0.26f,
                    spoilerStyle = SpoilerStyle.SWAN_NECK, taillightStyle = TaillightStyle.LIGHT_BAR, dualExhaustSplit = true,
                    archetype = BodyArchetype.TRACK_GT
                }
            },
            new SupercarSpec
            {
                id = SupercarId.CRIMSON_VELOCE, shortCode = "VELOCE", displayName = "Crimson Veloce", glbSlug = "veloce",
                carClass = CarClass.C, topSpeedKmh = 342f, accelRating = 84f, handlingRating = 91f, nitroRating = 81f,
                massKg = 1450f, downforceFactor = 1.32f, dragCoeff = 0.32f, engineType = EngineType.FLAT_6,
                unlockPrice = 23000, unlockAdCount = 2, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFF059669), defaultUnderglowArgb = unchecked((int)0xFF10B981),
                visual = new SupercarVisualParams {
                    bodyLength = 4.57f, bodyWidth = 1.92f, bodyHeight = 1.24f, wheelbase = 2.46f, trackWidth = 1.66f,
                    wheelRadius = 0.36f, wheelWidth = 0.30f, noseSlope = 0.28f, cabinWidthRatio = 0.74f, cabinApexOffsetZ = 0.05f,
                    spoilerStyle = SpoilerStyle.SWAN_NECK, taillightStyle = TaillightStyle.LIGHT_BAR, dualExhaustSplit = false,
                    archetype = BodyArchetype.TRACK_GT
                }
            },
            new SupercarSpec
            {
                id = SupercarId.QUICKSILVER_GT, shortCode = "SILVER", displayName = "Quicksilver GT", glbSlug = "silver",
                carClass = CarClass.C, topSpeedKmh = 348f, accelRating = 86f, handlingRating = 85f, nitroRating = 83f,
                massKg = 1422f, downforceFactor = 1.15f, dragCoeff = 0.30f, engineType = EngineType.V10,
                unlockPrice = 29000, unlockAdCount = 2, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFFEAB308), defaultUnderglowArgb = unchecked((int)0xFFF59E0B),
                visual = new SupercarVisualParams {
                    bodyLength = 4.52f, bodyWidth = 1.98f, bodyHeight = 1.14f, wheelbase = 2.62f, trackWidth = 1.72f,
                    wheelRadius = 0.35f, wheelWidth = 0.31f, noseSlope = 0.22f, cabinWidthRatio = 0.76f, cabinApexOffsetZ = 0.18f,
                    spoilerStyle = SpoilerStyle.FORGED_WING, taillightStyle = TaillightStyle.Y_BLADE, dualExhaustSplit = true,
                    archetype = BodyArchetype.MID_EXOTIC
                }
            },

            // ===================== CLASS B (Supercars — 60s Watch-Then-Skip Ads, 2 Ads) =====================
            new SupercarSpec
            {
                id = SupercarId.NOCTURNE_S7, shortCode = "S7", displayName = "Nocturne S7", glbSlug = "s7",
                carClass = CarClass.B, topSpeedKmh = 356f, accelRating = 89f, handlingRating = 88f, nitroRating = 85f,
                massKg = 1470f, downforceFactor = 1.24f, dragCoeff = 0.29f, engineType = EngineType.V6_TT,
                unlockPrice = 40000, unlockAdCount = 2, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFFDC2626), defaultUnderglowArgb = unchecked((int)0xFFEF4444),
                visual = new SupercarVisualParams {
                    bodyLength = 4.57f, bodyWidth = 1.96f, bodyHeight = 1.18f, wheelbase = 2.60f, trackWidth = 1.70f,
                    wheelRadius = 0.35f, wheelWidth = 0.31f, noseSlope = 0.24f, cabinWidthRatio = 0.72f, cabinApexOffsetZ = 0.12f,
                    spoilerStyle = SpoilerStyle.ACTIVE_PISTON, taillightStyle = TaillightStyle.TWIN_SQUARES, dualExhaustSplit = false,
                    archetype = BodyArchetype.MID_EXOTIC
                }
            },
            new SupercarSpec
            {
                id = SupercarId.VENOM_V12_RS, shortCode = "VENOM", displayName = "Venom V12 RS", glbSlug = "venom",
                carClass = CarClass.B, topSpeedKmh = 364f, accelRating = 91f, handlingRating = 91f, nitroRating = 87f,
                massKg = 1339f, downforceFactor = 1.38f, dragCoeff = 0.28f, engineType = EngineType.V8_TT,
                unlockPrice = 50000, unlockAdCount = 2, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFF0284C7), defaultUnderglowArgb = unchecked((int)0xFF38BDF8),
                visual = new SupercarVisualParams {
                    bodyLength = 4.60f, bodyWidth = 1.97f, bodyHeight = 1.16f, wheelbase = 2.67f, trackWidth = 1.72f,
                    wheelRadius = 0.35f, wheelWidth = 0.31f, noseSlope = 0.22f, cabinWidthRatio = 0.70f, cabinApexOffsetZ = 0.16f,
                    spoilerStyle = SpoilerStyle.FORGED_WING, taillightStyle = TaillightStyle.LIGHT_BAR, quadCenterExhaust = true,
                    archetype = BodyArchetype.MID_EXOTIC
                }
            },
            new SupercarSpec
            {
                id = SupercarId.SOLARIS_APEX, shortCode = "SOLARIS", displayName = "Solaris Apex", glbSlug = "solaris",
                carClass = CarClass.B, topSpeedKmh = 374f, accelRating = 92f, handlingRating = 89f, nitroRating = 89f,
                massKg = 1772f, downforceFactor = 1.30f, dragCoeff = 0.28f, engineType = EngineType.V12,
                unlockPrice = 62000, unlockAdCount = 2, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFFEA580C), defaultUnderglowArgb = unchecked((int)0xFFF59E0B),
                visual = new SupercarVisualParams {
                    bodyLength = 4.94f, bodyWidth = 2.03f, bodyHeight = 1.16f, wheelbase = 2.78f, trackWidth = 1.76f,
                    wheelRadius = 0.36f, wheelWidth = 0.33f, noseSlope = 0.20f, cabinWidthRatio = 0.72f, cabinApexOffsetZ = 0.18f,
                    spoilerStyle = SpoilerStyle.ACTIVE_PISTON, taillightStyle = TaillightStyle.Y_BLADE, dualExhaustSplit = false,
                    archetype = BodyArchetype.MID_EXOTIC
                }
            },
            new SupercarSpec
            {
                id = SupercarId.PHANTOM_GT_PRO, shortCode = "PHANTOM", displayName = "Phantom GT Pro", glbSlug = "phantom",
                carClass = CarClass.B, topSpeedKmh = 382f, accelRating = 94f, handlingRating = 90f, nitroRating = 90f,
                massKg = 1490f, downforceFactor = 1.40f, dragCoeff = 0.27f, engineType = EngineType.V8_HYBRID,
                unlockPrice = 75000, unlockAdCount = 2, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFF991B1B), defaultUnderglowArgb = unchecked((int)0xFFEF4444),
                visual = new SupercarVisualParams {
                    bodyLength = 4.71f, bodyWidth = 2.00f, bodyHeight = 1.16f, wheelbase = 2.65f, trackWidth = 1.73f,
                    wheelRadius = 0.35f, wheelWidth = 0.31f, noseSlope = 0.25f, cabinWidthRatio = 0.72f, cabinApexOffsetZ = 0.10f,
                    spoilerStyle = SpoilerStyle.SWAN_NECK, taillightStyle = TaillightStyle.TWIN_SQUARES, dualExhaustSplit = false,
                    archetype = BodyArchetype.TRACK_GT
                }
            },

            // ===================== CLASS A (Apex Hypercars — 60s Ads, 2 Ads; 5 Ads for Apex LMH-01) =====================
            new SupercarSpec
            {
                id = SupercarId.STRATOS_V12, shortCode = "STRATOS", displayName = "Stratos V12", glbSlug = "stratos",
                carClass = CarClass.A, topSpeedKmh = 398f, accelRating = 94f, handlingRating = 94f, nitroRating = 92f,
                massKg = 1340f, downforceFactor = 1.52f, dragCoeff = 0.27f, engineType = EngineType.V8_HYBRID,
                unlockPrice = 105000, unlockAdCount = 2, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFF0F172A), defaultUnderglowArgb = unchecked((int)0xFFF59E0B),
                visual = new SupercarVisualParams {
                    bodyLength = 4.62f, bodyWidth = 1.98f, bodyHeight = 1.16f, wheelbase = 2.67f, trackWidth = 1.72f,
                    wheelRadius = 0.35f, wheelWidth = 0.31f, noseSlope = 0.23f, cabinWidthRatio = 0.68f, cabinApexOffsetZ = 0.14f,
                    spoilerStyle = SpoilerStyle.SWAN_NECK, taillightStyle = TaillightStyle.BOOMERANG_LED, dualExhaustSplit = false,
                    archetype = BodyArchetype.HYPER_AERO
                }
            },
            new SupercarSpec
            {
                id = SupercarId.VALKOR_TRACK_R, shortCode = "VALKOR", displayName = "Valkor Track-R", glbSlug = "valkor",
                carClass = CarClass.A, topSpeedKmh = 422f, accelRating = 97f, handlingRating = 97f, nitroRating = 95f,
                massKg = 1150f, downforceFactor = 1.78f, dragCoeff = 0.26f, engineType = EngineType.V12,
                unlockPrice = 135000, unlockAdCount = 2, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFF064E3B), defaultUnderglowArgb = unchecked((int)0xFF10B981),
                visual = new SupercarVisualParams {
                    bodyLength = 4.68f, bodyWidth = 1.99f, bodyHeight = 1.07f, wheelbase = 2.75f, trackWidth = 1.76f,
                    wheelRadius = 0.35f, wheelWidth = 0.33f, noseSlope = 0.18f, cabinWidthRatio = 0.56f, cabinApexOffsetZ = 0.20f,
                    spoilerStyle = SpoilerStyle.VENTURI_BLADE, taillightStyle = TaillightStyle.FULL_BLADE, quadCenterExhaust = true,
                    archetype = BodyArchetype.HYPER_AERO
                }
            },
            new SupercarSpec
            {
                id = SupercarId.HYPERION_EV_X, shortCode = "HYPERION", displayName = "Hyperion EV-X", glbSlug = "evx",
                carClass = CarClass.A, topSpeedKmh = 445f, accelRating = 97f, handlingRating = 88f, nitroRating = 96f,
                massKg = 1970f, downforceFactor = 1.40f, dragCoeff = 0.24f, engineType = EngineType.W16,
                unlockPrice = 170000, unlockAdCount = 2, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFF1D4ED8), defaultUnderglowArgb = unchecked((int)0xFF38BDF8),
                visual = new SupercarVisualParams {
                    bodyLength = 4.82f, bodyWidth = 2.04f, bodyHeight = 1.19f, wheelbase = 2.71f, trackWidth = 1.76f,
                    wheelRadius = 0.37f, wheelWidth = 0.34f, noseSlope = 0.26f, cabinWidthRatio = 0.74f, cabinApexOffsetZ = -0.04f,
                    spoilerStyle = SpoilerStyle.ACTIVE_PISTON, taillightStyle = TaillightStyle.FULL_BLADE, dualExhaustSplit = true,
                    archetype = BodyArchetype.HYPER_AERO
                }
            },
            new SupercarSpec
            {
                id = SupercarId.APEX_LMH_01, shortCode = "LMH-01", displayName = "Apex LMH-01", glbSlug = "lmh",
                carClass = CarClass.A, topSpeedKmh = 468f, accelRating = 99f, handlingRating = 95f, nitroRating = 98f,
                massKg = 1390f, downforceFactor = 1.65f, dragCoeff = 0.23f, engineType = EngineType.V8_TT,
                unlockPrice = 220000, unlockAdCount = 5, unlockAdDurationSec = 60,
                defaultPaintArgb = unchecked((int)0xFFCBD5E1), defaultUnderglowArgb = unchecked((int)0xFF38BDF8),
                visual = new SupercarVisualParams {
                    bodyLength = 4.86f, bodyWidth = 2.03f, bodyHeight = 1.15f, wheelbase = 2.70f, trackWidth = 1.75f,
                    wheelRadius = 0.36f, wheelWidth = 0.33f, noseSlope = 0.20f, cabinWidthRatio = 0.66f, cabinApexOffsetZ = 0.22f,
                    spoilerStyle = SpoilerStyle.TWIN_FIN_HYPER, taillightStyle = TaillightStyle.BOOMERANG_LED, dualExhaustSplit = false,
                    archetype = BodyArchetype.HYPER_AERO
                }
            }
        };

        private static readonly Dictionary<SupercarId, SupercarSpec> ById = BuildMap();

        private static Dictionary<SupercarId, SupercarSpec> BuildMap()
        {
            var m = new Dictionary<SupercarId, SupercarSpec>();
            for (int i = 0; i < AllCars.Length; i++) m[AllCars[i].id] = AllCars[i];
            return m;
        }

        public static SupercarSpec Get(SupercarId id) => ById[id];

        public static SupercarSpec GetBestAndMostExpensiveCar()
        {
            var best = AllCars[0];
            for (int i = 1; i < AllCars.Length; i++)
            {
                if (AllCars[i].unlockPrice > best.unlockPrice)
                    best = AllCars[i];
            }
            return best;
        }

        public static List<SupercarSpec> GetByClass(CarClass cls)
        {
            var list = new List<SupercarSpec>();
            for (int i = 0; i < AllCars.Length; i++)
                if (AllCars[i].carClass == cls) list.Add(AllCars[i]);
            return list;
        }

        public static SupercarId FirstInClass(CarClass cls)
        {
            for (int i = 0; i < AllCars.Length; i++)
                if (AllCars[i].carClass == cls) return AllCars[i].id;
            return AllCars[0].id;
        }

        public static SupercarId NextInClass(SupercarId id)
        {
            var spec = Get(id);
            var list = GetByClass(spec.carClass);
            int idx = list.FindIndex(c => c.id == id);
            return list[(idx + 1) % list.Count].id;
        }

        public static SupercarId PreviousInClass(SupercarId id)
        {
            var spec = Get(id);
            var list = GetByClass(spec.carClass);
            int idx = list.FindIndex(c => c.id == id);
            return list[(idx - 1 + list.Count) % list.Count].id;
        }

        public static SupercarId Next(SupercarId id)
        {
            int idx = System.Array.FindIndex(AllCars, c => c.id == id);
            return AllCars[(idx + 1) % AllCars.Length].id;
        }

        public static SupercarId Previous(SupercarId id)
        {
            int idx = System.Array.FindIndex(AllCars, c => c.id == id);
            return AllCars[(idx - 1 + AllCars.Length) % AllCars.Length].id;
        }
    }
}
