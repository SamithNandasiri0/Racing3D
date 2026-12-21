using System.Collections.Generic;

namespace NitroApex.Core
{
    public static class SupercarCatalog
    {
        public static readonly SupercarId[] StarterUnlocked =
        {
            SupercarId.NISSAN_GTR_NISMO,
            SupercarId.PORSCHE_911_GT3_RS,
            SupercarId.LAMBORGHINI_HURACAN
        };

        public static readonly SupercarSpec[] AllCars =
        {
            new SupercarSpec
            {
                id = SupercarId.NISSAN_GTR_NISMO, shortCode = "GT-R", displayName = "Nissan GT-R NISMO",
                carClass = CarClass.D, topSpeedKmh = 315f, accelRating = 78f, handlingRating = 76f, nitroRating = 74f,
                massKg = 1720f, downforceFactor = 0.85f, dragCoeff = 0.29f, engineType = EngineType.V6_TT,
                unlockPrice = 0, defaultPaintArgb = unchecked((int)0xFFE8EEF5), defaultUnderglowArgb = unchecked((int)0xFFFF006E),
                visual = new SupercarVisualParams {
                    bodyLength = 4.68f, bodyWidth = 1.92f, bodyHeight = 1.30f, wheelbase = 2.78f, trackWidth = 1.66f,
                    wheelRadius = 0.36f, wheelWidth = 0.29f, noseSlope = 0.32f, cabinWidthRatio = 0.78f, cabinApexOffsetZ = -0.12f,
                    spoilerStyle = SpoilerStyle.LOW_GT, taillightStyle = TaillightStyle.QUAD_RINGS, dualExhaustSplit = true
                }
            },
            new SupercarSpec
            {
                id = SupercarId.PORSCHE_911_GT3_RS, shortCode = "GT3 RS", displayName = "Porsche 911 GT3 RS",
                carClass = CarClass.C, topSpeedKmh = 330f, accelRating = 82f, handlingRating = 90f, nitroRating = 78f,
                massKg = 1450f, downforceFactor = 1.25f, dragCoeff = 0.32f, engineType = EngineType.FLAT_6,
                unlockPrice = 0, defaultPaintArgb = unchecked((int)0xFF00E676), defaultUnderglowArgb = unchecked((int)0xFF00FF87),
                visual = new SupercarVisualParams {
                    bodyLength = 4.57f, bodyWidth = 1.90f, bodyHeight = 1.24f, wheelbase = 2.46f, trackWidth = 1.64f,
                    wheelRadius = 0.36f, wheelWidth = 0.30f, noseSlope = 0.28f, cabinWidthRatio = 0.74f, cabinApexOffsetZ = 0.05f,
                    spoilerStyle = SpoilerStyle.SWAN_NECK, taillightStyle = TaillightStyle.LIGHT_BAR, dualExhaustSplit = false
                }
            },
            new SupercarSpec
            {
                id = SupercarId.LAMBORGHINI_HURACAN, shortCode = "EVO", displayName = "Lamborghini Huracan",
                carClass = CarClass.B, topSpeedKmh = 345f, accelRating = 86f, handlingRating = 85f, nitroRating = 83f,
                massKg = 1422f, downforceFactor = 1.15f, dragCoeff = 0.30f, engineType = EngineType.V10,
                unlockPrice = 0, defaultPaintArgb = unchecked((int)0xFFFF9E00), defaultUnderglowArgb = unchecked((int)0xFFFFAA00),
                visual = new SupercarVisualParams {
                    bodyLength = 4.52f, bodyWidth = 1.98f, bodyHeight = 1.14f, wheelbase = 2.62f, trackWidth = 1.72f,
                    wheelRadius = 0.35f, wheelWidth = 0.31f, noseSlope = 0.22f, cabinWidthRatio = 0.76f, cabinApexOffsetZ = 0.18f,
                    spoilerStyle = SpoilerStyle.FORGED_WING, taillightStyle = TaillightStyle.Y_BLADE, dualExhaustSplit = true
                }
            },
            new SupercarSpec
            {
                id = SupercarId.MCLAREN_P1_GTR, shortCode = "P1 GTR", displayName = "McLaren P1 GTR",
                carClass = CarClass.A, topSpeedKmh = 368f, accelRating = 91f, handlingRating = 92f, nitroRating = 87f,
                massKg = 1340f, downforceFactor = 1.42f, dragCoeff = 0.29f, engineType = EngineType.V8_HYBRID,
                unlockPrice = 18000, defaultPaintArgb = unchecked((int)0xFF00E5FF), defaultUnderglowArgb = unchecked((int)0xFF00F0FF),
                visual = new SupercarVisualParams {
                    bodyLength = 4.62f, bodyWidth = 1.98f, bodyHeight = 1.16f, wheelbase = 2.67f, trackWidth = 1.72f,
                    wheelRadius = 0.35f, wheelWidth = 0.31f, noseSlope = 0.24f, cabinWidthRatio = 0.70f, cabinApexOffsetZ = 0.14f,
                    spoilerStyle = SpoilerStyle.SWAN_NECK, taillightStyle = TaillightStyle.BOOMERANG_LED, dualExhaustSplit = false
                }
            },
            new SupercarSpec
            {
                id = SupercarId.FERRARI_SF90, shortCode = "SF90", displayName = "Ferrari SF90 XX",
                carClass = CarClass.A, topSpeedKmh = 372f, accelRating = 93f, handlingRating = 89f, nitroRating = 89f,
                massKg = 1490f, downforceFactor = 1.32f, dragCoeff = 0.28f, engineType = EngineType.V8_HYBRID,
                unlockPrice = 24000, defaultPaintArgb = unchecked((int)0xFFFF1E42), defaultUnderglowArgb = unchecked((int)0xFFFF006E),
                visual = new SupercarVisualParams {
                    bodyLength = 4.71f, bodyWidth = 2.00f, bodyHeight = 1.16f, wheelbase = 2.65f, trackWidth = 1.73f,
                    wheelRadius = 0.35f, wheelWidth = 0.31f, noseSlope = 0.25f, cabinWidthRatio = 0.72f, cabinApexOffsetZ = 0.10f,
                    spoilerStyle = SpoilerStyle.ACTIVE_PISTON, taillightStyle = TaillightStyle.TWIN_SQUARES, dualExhaustSplit = false
                }
            },
            new SupercarSpec
            {
                id = SupercarId.BUGATTI_CHIRON_SS, shortCode = "CHIRON", displayName = "Bugatti Chiron SS",
                carClass = CarClass.S, topSpeedKmh = 440f, accelRating = 96f, handlingRating = 84f, nitroRating = 93f,
                massKg = 1970f, downforceFactor = 1.35f, dragCoeff = 0.25f, engineType = EngineType.W16,
                unlockPrice = 38000, defaultPaintArgb = unchecked((int)0xFF2962FF), defaultUnderglowArgb = unchecked((int)0xFF00F0FF),
                visual = new SupercarVisualParams {
                    bodyLength = 4.82f, bodyWidth = 2.04f, bodyHeight = 1.19f, wheelbase = 2.71f, trackWidth = 1.76f,
                    wheelRadius = 0.37f, wheelWidth = 0.34f, noseSlope = 0.28f, cabinWidthRatio = 0.75f, cabinApexOffsetZ = -0.04f,
                    spoilerStyle = SpoilerStyle.ACTIVE_PISTON, taillightStyle = TaillightStyle.FULL_BLADE, dualExhaustSplit = true
                }
            },
            new SupercarSpec
            {
                id = SupercarId.KOENIGSEGG_JESKO, shortCode = "JESKO", displayName = "Koenigsegg Jesko",
                carClass = CarClass.S, topSpeedKmh = 455f, accelRating = 97f, handlingRating = 91f, nitroRating = 96f,
                massKg = 1390f, downforceFactor = 1.55f, dragCoeff = 0.24f, engineType = EngineType.V8_TT,
                unlockPrice = 48000, defaultPaintArgb = unchecked((int)0xFFE8EEF5), defaultUnderglowArgb = unchecked((int)0xFF00F0FF),
                visual = new SupercarVisualParams {
                    bodyLength = 4.86f, bodyWidth = 2.03f, bodyHeight = 1.15f, wheelbase = 2.70f, trackWidth = 1.75f,
                    wheelRadius = 0.36f, wheelWidth = 0.33f, noseSlope = 0.21f, cabinWidthRatio = 0.68f, cabinApexOffsetZ = 0.22f,
                    spoilerStyle = SpoilerStyle.TWIN_FIN_HYPER, taillightStyle = TaillightStyle.BOOMERANG_LED, dualExhaustSplit = false
                }
            },
            new SupercarSpec
            {
                id = SupercarId.ASTON_MARTIN_VALKYRIE, shortCode = "VALKYRIE", displayName = "Aston Valkyrie AMR",
                carClass = CarClass.S, topSpeedKmh = 435f, accelRating = 98f, handlingRating = 97f, nitroRating = 95f,
                massKg = 1150f, downforceFactor = 1.75f, dragCoeff = 0.27f, engineType = EngineType.V12,
                unlockPrice = 55000, defaultPaintArgb = unchecked((int)0xFF1A2233), defaultUnderglowArgb = unchecked((int)0xFF00FF87),
                visual = new SupercarVisualParams {
                    bodyLength = 4.68f, bodyWidth = 1.99f, bodyHeight = 1.07f, wheelbase = 2.75f, trackWidth = 1.76f,
                    wheelRadius = 0.35f, wheelWidth = 0.33f, noseSlope = 0.19f, cabinWidthRatio = 0.56f, cabinApexOffsetZ = 0.20f,
                    spoilerStyle = SpoilerStyle.VENTURI_BLADE, taillightStyle = TaillightStyle.FULL_BLADE, quadCenterExhaust = true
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
