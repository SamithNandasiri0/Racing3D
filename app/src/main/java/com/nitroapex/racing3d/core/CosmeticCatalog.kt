package com.nitroapex.racing3d.core

data class PaintSpec(
    val id: String,
    val argb: Int,
    val finishType: Int, // 0 = Metallic, 1 = Liquid Chrome/Gold, 2 = Iridescent Chameleon
    val tier: CosmeticTier,
    val shortCode: String
)

/**
 * Complete cosmetic catalog for paints/wraps, custom wheels, rear diffusers ("suffixers"),
 * headlight+underglow light kits, and 60s ad-unlockable Class A/S supercars.
 */
object CosmeticCatalog {

    val allPaints: List<PaintSpec> = listOf(
        // FREE starter finishes (0s)
        PaintSpec("paint_cyan", 0xFF00E5FF.toInt(), 0, CosmeticTier.FREE, "CYN"),
        PaintSpec("paint_red", 0xFFFF1E42.toInt(), 0, CosmeticTier.FREE, "RED"),
        PaintSpec("paint_white", 0xFFE8EEF5.toInt(), 0, CosmeticTier.FREE, "WHT"),
        PaintSpec("paint_carbon", 0xFF1A2233.toInt(), 0, CosmeticTier.FREE, "CRB"),

        // STANDARD 30s ad finishes
        PaintSpec("paint_amber", 0xFFFF9E00.toInt(), 0, CosmeticTier.STANDARD_30S, "AMB"),
        PaintSpec("paint_emerald", 0xFF00E676.toInt(), 0, CosmeticTier.STANDARD_30S, "EMR"),
        PaintSpec("paint_violet", 0xFFE100FF.toInt(), 0, CosmeticTier.STANDARD_30S, "VLT"),
        PaintSpec("paint_sapphire", 0xFF2962FF.toInt(), 0, CosmeticTier.STANDARD_30S, "SAP"),

        // PREMIUM 60s ad exotic finishes (Liquid Gold/Chrome & Chameleon Iridescent)
        PaintSpec("paint_gold_24k", 0xFFFFC933.toInt(), 1, CosmeticTier.PREMIUM_60S, "24K"),
        PaintSpec("paint_crimson_chrome", 0xFFFF003C.toInt(), 1, CosmeticTier.PREMIUM_60S, "CHR"),
        PaintSpec("paint_quantum_shift", 0xFF00FFC8.toInt(), 2, CosmeticTier.PREMIUM_60S, "QTM"),
        PaintSpec("paint_obsidian_prism", 0xFF8B00FF.toInt(), 2, CosmeticTier.PREMIUM_60S, "PRS")
    )

    val allWheels: List<WheelStyle> = WheelStyle.entries
    val allDiffusers: List<DiffuserStyle> = DiffuserStyle.entries
    val allLightKits: List<LightKitStyle> = LightKitStyle.entries

    fun wheelItemId(style: WheelStyle): String = "wheel_${style.name.lowercase()}"
    fun diffuserItemId(style: DiffuserStyle): String = "diffuser_${style.name.lowercase()}"
    fun lightItemId(style: LightKitStyle): String = "light_${style.name.lowercase()}"

    fun paintByArgb(argb: Int): PaintSpec? = allPaints.firstOrNull { it.argb == argb }
    fun paintById(itemId: String): PaintSpec? = allPaints.firstOrNull { it.id == itemId }

    fun paintIdForArgb(argb: Int): String? = paintByArgb(argb)?.id
    fun finishTypeForArgb(argb: Int): Float = (paintByArgb(argb)?.finishType ?: 0).toFloat()

    fun carAdUnlockTier(carId: SupercarId): CosmeticTier = CosmeticTier.PREMIUM_60S

    val defaultUnlockedIds: Set<String> = buildSet {
        allPaints.filter { it.tier == CosmeticTier.FREE }.forEach { add(it.id) }
        // Keep starter car default factory paints usable out of the box (P2/P3 use amber/emerald)
        add("paint_amber")
        add("paint_emerald")
        add(wheelItemId(WheelStyle.TWIN_5_SPOKE))
        add(diffuserItemId(DiffuserStyle.STOCK_AERO))
        add(lightItemId(LightKitStyle.XENON_WHITE))
    }

    val allCosmeticIds: Set<String> = buildSet {
        allPaints.forEach { add(it.id) }
        allWheels.forEach { add(wheelItemId(it)) }
        allDiffusers.forEach { add(diffuserItemId(it)) }
        allLightKits.forEach { add(lightItemId(it)) }
    }

    fun tierForItem(itemId: String): CosmeticTier {
        paintById(itemId)?.let { return it.tier }
        allWheels.firstOrNull { wheelItemId(it) == itemId }?.let { return it.tier }
        allDiffusers.firstOrNull { diffuserItemId(it) == itemId }?.let { return it.tier }
        allLightKits.firstOrNull { lightItemId(it) == itemId }?.let { return it.tier }
        return CosmeticTier.PREMIUM_60S
    }

    fun requiredAdSecondsForItem(itemId: String): Int = tierForItem(itemId).requiredAdSeconds

    fun wheelStyleFromId(itemId: String): WheelStyle? =
        allWheels.firstOrNull { wheelItemId(it) == itemId }

    fun diffuserStyleFromId(itemId: String): DiffuserStyle? =
        allDiffusers.firstOrNull { diffuserItemId(it) == itemId }

    fun lightKitFromId(itemId: String): LightKitStyle? =
        allLightKits.firstOrNull { lightItemId(it) == itemId }
}
