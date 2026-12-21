package com.nitroapex.racing3d.core

object SupercarCatalog {

    val paintPalette: List<Int> = listOf(
        0xFF00E5FF.toInt(), // Neon Cyan
        0xFFFF1E42.toInt(), // Rosso Corsa Red
        0xFFFF9E00.toInt(), // Solar Amber
        0xFF00E676.toInt(), // Emerald Track
        0xFFE100FF.toInt(), // Shockwave Violet
        0xFFE8EEF5.toInt(), // Pearl White
        0xFF1A2233.toInt(), // Stealth Carbon
        0xFF2962FF.toInt()  // Sapphire Blue
    )

    val underglowPalette: List<Int> = listOf(
        0xFF00F0FF.toInt(), // Electric Cyan
        0xFFFF006E.toInt(), // Laser Magenta
        0xFFFFAA00.toInt(), // Nitro Gold
        0xFF00FF87.toInt()  // Acid Green
    )

    val starterUnlocked: Set<SupercarId> = setOf(
        SupercarId.NISSAN_GTR_NISMO,
        SupercarId.PORSCHE_911_GT3_RS,
        SupercarId.LAMBORGHINI_HURACAN
    )

    val allCars: List<SupercarSpec> = listOf(
        SupercarSpec(
            id = SupercarId.NISSAN_GTR_NISMO,
            shortCode = "GT-R",
            displayName = "Nissan GT-R NISMO",
            carClass = CarClass.D,
            topSpeedKmh = 315f,
            accelRating = 78f,
            handlingRating = 76f,
            nitroRating = 74f,
            massKg = 1720f,
            downforceFactor = 0.85f,
            dragCoeff = 0.29f,
            gearRatios = floatArrayOf(3.60f, 2.38f, 1.72f, 1.31f, 1.04f, 0.84f),
            engineType = EngineType.V6_TT,
            unlockPrice = 0,
            defaultPaintArgb = 0xFFE8EEF5.toInt(),
            defaultUnderglowArgb = 0xFFFF006E.toInt(),
            visual = SupercarVisualParams(
                bodyLength = 4.68f,
                bodyWidth = 1.92f,
                bodyHeight = 1.30f,
                wheelbase = 2.78f,
                trackWidth = 1.66f,
                wheelRadius = 0.36f,
                wheelWidth = 0.29f,
                noseSlope = 0.32f,
                cabinWidthRatio = 0.78f,
                cabinApexOffsetZ = 0.12f,
                spoilerStyle = SpoilerStyle.LOW_GT,
                taillightStyle = TaillightStyle.QUAD_RINGS,
                dualExhaustSplit = true
            )
        ),
        SupercarSpec(
            id = SupercarId.PORSCHE_911_GT3_RS,
            shortCode = "GT3 RS",
            displayName = "Porsche 911 GT3 RS",
            carClass = CarClass.C,
            topSpeedKmh = 330f,
            accelRating = 82f,
            handlingRating = 90f,
            nitroRating = 78f,
            massKg = 1450f,
            downforceFactor = 1.25f,
            dragCoeff = 0.32f,
            gearRatios = floatArrayOf(3.75f, 2.52f, 1.85f, 1.43f, 1.16f, 0.96f, 0.81f),
            engineType = EngineType.FLAT_6,
            unlockPrice = 0,
            defaultPaintArgb = 0xFF00E676.toInt(),
            defaultUnderglowArgb = 0xFF00FF87.toInt(),
            visual = SupercarVisualParams(
                bodyLength = 4.57f,
                bodyWidth = 1.90f,
                bodyHeight = 1.24f,
                wheelbase = 2.46f,
                trackWidth = 1.64f,
                wheelRadius = 0.36f,
                wheelWidth = 0.30f,
                noseSlope = 0.28f,
                cabinWidthRatio = 0.74f,
                cabinApexOffsetZ = -0.05f,
                spoilerStyle = SpoilerStyle.SWAN_NECK,
                taillightStyle = TaillightStyle.LIGHT_BAR,
                dualExhaustSplit = false
            )
        ),
        SupercarSpec(
            id = SupercarId.LAMBORGHINI_HURACAN,
            shortCode = "EVO",
            displayName = "Lamborghini Huracan",
            carClass = CarClass.B,
            topSpeedKmh = 345f,
            accelRating = 86f,
            handlingRating = 85f,
            nitroRating = 83f,
            massKg = 1422f,
            downforceFactor = 1.15f,
            dragCoeff = 0.30f,
            gearRatios = floatArrayOf(3.82f, 2.56f, 1.88f, 1.44f, 1.15f, 0.94f, 0.78f),
            engineType = EngineType.V10,
            unlockPrice = 0,
            defaultPaintArgb = 0xFFFF9E00.toInt(),
            defaultUnderglowArgb = 0xFFFFAA00.toInt(),
            visual = SupercarVisualParams(
                bodyLength = 4.52f,
                bodyWidth = 1.98f,
                bodyHeight = 1.14f,
                wheelbase = 2.62f,
                trackWidth = 1.72f,
                wheelRadius = 0.35f,
                wheelWidth = 0.31f,
                noseSlope = 0.22f,
                cabinWidthRatio = 0.76f,
                cabinApexOffsetZ = -0.18f,
                spoilerStyle = SpoilerStyle.FORGED_WING,
                taillightStyle = TaillightStyle.Y_BLADE,
                dualExhaustSplit = true
            )
        ),
        SupercarSpec(
            id = SupercarId.MCLAREN_P1_GTR,
            shortCode = "P1 GTR",
            displayName = "McLaren P1 GTR",
            carClass = CarClass.A,
            topSpeedKmh = 368f,
            accelRating = 91f,
            handlingRating = 92f,
            nitroRating = 87f,
            massKg = 1340f,
            downforceFactor = 1.42f,
            dragCoeff = 0.29f,
            gearRatios = floatArrayOf(3.85f, 2.58f, 1.90f, 1.45f, 1.14f, 0.91f, 0.75f),
            engineType = EngineType.V8_HYBRID,
            unlockPrice = 18000,
            defaultPaintArgb = 0xFF00E5FF.toInt(),
            defaultUnderglowArgb = 0xFF00F0FF.toInt(),
            visual = SupercarVisualParams(
                bodyLength = 4.62f,
                bodyWidth = 1.98f,
                bodyHeight = 1.16f,
                wheelbase = 2.67f,
                trackWidth = 1.72f,
                wheelRadius = 0.35f,
                wheelWidth = 0.31f,
                noseSlope = 0.24f,
                cabinWidthRatio = 0.70f,
                cabinApexOffsetZ = -0.14f,
                spoilerStyle = SpoilerStyle.SWAN_NECK,
                taillightStyle = TaillightStyle.BOOMERANG_LED,
                dualExhaustSplit = false
            )
        ),
        SupercarSpec(
            id = SupercarId.FERRARI_SF90,
            shortCode = "SF90",
            displayName = "Ferrari SF90 XX",
            carClass = CarClass.A,
            topSpeedKmh = 372f,
            accelRating = 93f,
            handlingRating = 89f,
            nitroRating = 89f,
            massKg = 1490f,
            downforceFactor = 1.32f,
            dragCoeff = 0.28f,
            gearRatios = floatArrayOf(3.90f, 2.65f, 1.95f, 1.50f, 1.19f, 0.96f, 0.79f, 0.67f),
            engineType = EngineType.V8_HYBRID,
            unlockPrice = 24000,
            defaultPaintArgb = 0xFFFF1E42.toInt(),
            defaultUnderglowArgb = 0xFFFF006E.toInt(),
            visual = SupercarVisualParams(
                bodyLength = 4.71f,
                bodyWidth = 2.00f,
                bodyHeight = 1.16f,
                wheelbase = 2.65f,
                trackWidth = 1.73f,
                wheelRadius = 0.35f,
                wheelWidth = 0.31f,
                noseSlope = 0.25f,
                cabinWidthRatio = 0.72f,
                cabinApexOffsetZ = -0.10f,
                spoilerStyle = SpoilerStyle.ACTIVE_PISTON,
                taillightStyle = TaillightStyle.TWIN_SQUARES,
                dualExhaustSplit = false
            )
        ),
        SupercarSpec(
            id = SupercarId.BUGATTI_CHIRON_SS,
            shortCode = "CHIRON",
            displayName = "Bugatti Chiron SS",
            carClass = CarClass.S,
            topSpeedKmh = 440f,
            accelRating = 96f,
            handlingRating = 84f,
            nitroRating = 93f,
            massKg = 1970f,
            downforceFactor = 1.35f,
            dragCoeff = 0.25f,
            gearRatios = floatArrayOf(3.95f, 2.68f, 1.96f, 1.48f, 1.13f, 0.87f, 0.68f),
            engineType = EngineType.W16,
            unlockPrice = 38000,
            defaultPaintArgb = 0xFF2962FF.toInt(),
            defaultUnderglowArgb = 0xFF00F0FF.toInt(),
            visual = SupercarVisualParams(
                bodyLength = 4.82f,
                bodyWidth = 2.04f,
                bodyHeight = 1.19f,
                wheelbase = 2.71f,
                trackWidth = 1.76f,
                wheelRadius = 0.37f,
                wheelWidth = 0.34f,
                noseSlope = 0.28f,
                cabinWidthRatio = 0.75f,
                cabinApexOffsetZ = 0.04f,
                spoilerStyle = SpoilerStyle.ACTIVE_PISTON,
                taillightStyle = TaillightStyle.FULL_BLADE,
                dualExhaustSplit = true
            )
        ),
        SupercarSpec(
            id = SupercarId.KOENIGSEGG_JESKO,
            shortCode = "JESKO",
            displayName = "Koenigsegg Jesko",
            carClass = CarClass.S,
            topSpeedKmh = 455f,
            accelRating = 97f,
            handlingRating = 91f,
            nitroRating = 96f,
            massKg = 1390f,
            downforceFactor = 1.55f,
            dragCoeff = 0.24f,
            gearRatios = floatArrayOf(4.10f, 2.86f, 2.14f, 1.66f, 1.32f, 1.07f, 0.88f, 0.73f),
            engineType = EngineType.V8_TT,
            unlockPrice = 48000,
            defaultPaintArgb = 0xFFE8EEF5.toInt(),
            defaultUnderglowArgb = 0xFF00F0FF.toInt(),
            visual = SupercarVisualParams(
                bodyLength = 4.86f,
                bodyWidth = 2.03f,
                bodyHeight = 1.15f,
                wheelbase = 2.70f,
                trackWidth = 1.75f,
                wheelRadius = 0.36f,
                wheelWidth = 0.33f,
                noseSlope = 0.21f,
                cabinWidthRatio = 0.68f,
                cabinApexOffsetZ = -0.22f,
                spoilerStyle = SpoilerStyle.TWIN_FIN_HYPER,
                taillightStyle = TaillightStyle.BOOMERANG_LED,
                dualExhaustSplit = false
            )
        ),
        SupercarSpec(
            id = SupercarId.ASTON_MARTIN_VALKYRIE,
            shortCode = "VALKYRIE",
            displayName = "Aston Valkyrie AMR",
            carClass = CarClass.S,
            topSpeedKmh = 435f,
            accelRating = 98f,
            handlingRating = 97f,
            nitroRating = 95f,
            massKg = 1150f,
            downforceFactor = 1.75f,
            dragCoeff = 0.27f,
            gearRatios = floatArrayOf(4.02f, 2.74f, 2.02f, 1.53f, 1.20f, 0.96f, 0.78f),
            engineType = EngineType.V12,
            unlockPrice = 55000,
            defaultPaintArgb = 0xFF1A2233.toInt(),
            defaultUnderglowArgb = 0xFF00FF87.toInt(),
            visual = SupercarVisualParams(
                bodyLength = 4.68f,
                bodyWidth = 1.99f,
                bodyHeight = 1.07f,
                wheelbase = 2.75f,
                trackWidth = 1.76f,
                wheelRadius = 0.35f,
                wheelWidth = 0.33f,
                noseSlope = 0.19f,
                cabinWidthRatio = 0.56f,
                cabinApexOffsetZ = -0.20f,
                spoilerStyle = SpoilerStyle.VENTURI_BLADE,
                taillightStyle = TaillightStyle.FULL_BLADE,
                quadCenterExhaust = true
            )
        )
    )

    private val byId: Map<SupercarId, SupercarSpec> = allCars.associateBy { it.id }

    fun get(id: SupercarId): SupercarSpec = byId.getValue(id)

    fun next(id: SupercarId): SupercarSpec {
        val idx = allCars.indexOfFirst { it.id == id }
        return allCars[(idx + 1) % allCars.size]
    }

    fun previous(id: SupercarId): SupercarSpec {
        val idx = allCars.indexOfFirst { it.id == id }
        return allCars[(idx - 1 + allCars.size) % allCars.size]
    }
}
