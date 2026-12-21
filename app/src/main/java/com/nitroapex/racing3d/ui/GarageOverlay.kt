package com.nitroapex.racing3d.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nitroapex.racing3d.core.CarClass
import com.nitroapex.racing3d.core.CarCustomization
import com.nitroapex.racing3d.core.CarUpgradeState
import com.nitroapex.racing3d.core.CosmeticCatalog
import com.nitroapex.racing3d.core.CosmeticCategory
import com.nitroapex.racing3d.core.CosmeticTier
import com.nitroapex.racing3d.core.DiffuserStyle
import com.nitroapex.racing3d.core.LightKitStyle
import com.nitroapex.racing3d.core.PaintSpec
import com.nitroapex.racing3d.core.SupercarCatalog
import com.nitroapex.racing3d.core.SupercarSpec
import com.nitroapex.racing3d.core.WheelStyle

private enum class GarageTab {
    PAINT,
    WHEELS,
    DIFFUSER,
    LIGHTS
}

@Composable
fun GarageOverlay(
    carSpec: SupercarSpec,
    upgrades: CarUpgradeState,
    customization: CarCustomization,
    isUnlocked: Boolean,
    isSelected: Boolean,
    credits: Int,
    unlockedCosmetics: Set<String>,
    onShowroomDrag: (dx: Float, dy: Float) -> Unit,
    onPrevCar: () -> Unit,
    onNextCar: () -> Unit,
    onSelectPaint: (Int) -> Unit,
    onSelectUnderglow: (Int) -> Unit,
    onSelectWheel: (WheelStyle) -> Unit,
    onSelectDiffuser: (DiffuserStyle) -> Unit,
    onSelectLightKit: (LightKitStyle) -> Unit,
    onWatchAdForCosmetic: (CosmeticCategory, String) -> Unit,
    onWatchAdForSupercar: () -> Unit,
    onUpgradeSpeed: () -> Unit,
    onUpgradeAccel: () -> Unit,
    onUpgradeHandling: () -> Unit,
    onUpgradeNitro: () -> Unit,
    onUnlockOrSelect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    upgradeCostProvider: (CarClass, Int) -> Int = ::defaultUpgradeCost
) {
    val classColor = Color(carSpec.carClass.accentArgb)
    var activeTab by remember { mutableStateOf(GarageTab.PAINT) }

    val defaultCarPaintId = remember(carSpec.id) { CosmeticCatalog.paintIdForArgb(carSpec.defaultPaintArgb) }
    val activePaintId = CosmeticCatalog.paintIdForArgb(customization.paintArgb)
    val lockedPaintPair = if (
        activePaintId != null &&
        activePaintId != defaultCarPaintId &&
        activePaintId !in unlockedCosmetics
    ) {
        CosmeticCategory.PAINT to activePaintId
    } else {
        null
    }
    val activePaintLocked = lockedPaintPair != null
    val activeWheelId = CosmeticCatalog.wheelItemId(customization.wheelStyle)
    val activeWheelLocked = activeWheelId !in unlockedCosmetics
    val activeDiffuserId = CosmeticCatalog.diffuserItemId(customization.diffuserStyle)
    val activeDiffuserLocked = activeDiffuserId !in unlockedCosmetics
    val activeLightId = CosmeticCatalog.lightItemId(customization.lightKitStyle)
    val activeLightLocked = activeLightId !in unlockedCosmetics

    val lockedInTab: Pair<CosmeticCategory, String>? = when (activeTab) {
        GarageTab.PAINT -> lockedPaintPair
        GarageTab.WHEELS -> if (activeWheelLocked) CosmeticCategory.WHEELS to activeWheelId else null
        GarageTab.DIFFUSER -> if (activeDiffuserLocked) CosmeticCategory.DIFFUSER to activeDiffuserId else null
        GarageTab.LIGHTS -> if (activeLightLocked) CosmeticCategory.LIGHTS to activeLightId else null
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Upper/full transparent drag zone to rotate 3D car in Garage
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onShowroomDrag(dragAmount.x, dragAmount.y)
                    }
                }
        )

        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NitroIconButton(
                    onClick = onBack,
                    contentDescription = "Back",
                    glowColor = NitroColors.NeonCyan,
                    modifier = Modifier.size(40.dp)
                ) {
                    ChevronLeftIcon(modifier = Modifier.size(20.dp))
                }

                Row(
                    modifier = Modifier
                        .nitroGlassPanel(
                            shape = NitroCutShapeSmall,
                            glowColor = classColor,
                            fillAlpha = 0.84f
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CarClassHexagon(carClass = carSpec.carClass, size = 28.dp)
                    Text(
                        text = carSpec.shortCode,
                        style = NitroTypography.NumericMedium.copy(fontSize = 16.sp)
                    )
                    GaragePaletteIcon(modifier = Modifier.size(16.dp), tint = NitroColors.NitroAmber)
                }
            }

            CoinBadge(credits = credits)
        }

        // Mid-upper Carousel Arrows
        NitroIconButton(
            onClick = onPrevCar,
            contentDescription = "Previous car",
            glowColor = classColor,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 14.dp, bottom = 72.dp)
                .size(40.dp)
        ) {
            ChevronLeftIcon(modifier = Modifier.size(20.dp))
        }

        NitroIconButton(
            onClick = onNextCar,
            contentDescription = "Next car",
            glowColor = classColor,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp, bottom = 72.dp)
                .size(40.dp)
        ) {
            ChevronRightIcon(modifier = Modifier.size(20.dp))
        }

        // Bottom Glass Dock over live 3D car
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .nitroGlassPanel(
                    shape = NitroCutShapeLarge,
                    glowColor = Color(customization.underglowArgb),
                    fillAlpha = 0.88f
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            // Row 1: 4 Category Tabs (Paint / Wheels / Diffuser / Lights) + Item Picker + 30s/60s Ad Unlock CTA
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GarageTabButton(
                        selected = activeTab == GarageTab.PAINT,
                        hasLockedPreview = activePaintLocked,
                        accent = NitroColors.NeonCyan,
                        contentDescription = "Paint finishes",
                        onClick = { activeTab = GarageTab.PAINT }
                    ) {
                        GaragePaletteIcon(modifier = Modifier.size(16.dp), tint = NitroColors.PureWhite)
                    }
                    GarageTabButton(
                        selected = activeTab == GarageTab.WHEELS,
                        hasLockedPreview = activeWheelLocked,
                        accent = NitroColors.NitroAmber,
                        contentDescription = "Custom wheels",
                        onClick = { activeTab = GarageTab.WHEELS }
                    ) {
                        WheelRimIcon(modifier = Modifier.size(16.dp), tint = NitroColors.PureWhite)
                    }
                    GarageTabButton(
                        selected = activeTab == GarageTab.DIFFUSER,
                        hasLockedPreview = activeDiffuserLocked,
                        accent = NitroColors.ShockwaveViolet,
                        contentDescription = "Aero rear diffusers",
                        onClick = { activeTab = GarageTab.DIFFUSER }
                    ) {
                        AeroDiffuserIcon(modifier = Modifier.size(16.dp), tint = NitroColors.PureWhite)
                    }
                    GarageTabButton(
                        selected = activeTab == GarageTab.LIGHTS,
                        hasLockedPreview = activeLightLocked,
                        accent = NitroColors.Emerald,
                        contentDescription = "Headlight and underglow kits",
                        onClick = { activeTab = GarageTab.LIGHTS }
                    ) {
                        HeadlightBeamIcon(modifier = Modifier.size(16.dp), tint = NitroColors.PureWhite)
                    }
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(26.dp)
                        .background(NitroColors.GlassStrokeMuted)
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    when (activeTab) {
                        GarageTab.PAINT -> {
                            CosmeticCatalog.allPaints.forEach { paint ->
                                val itemUnlocked = paint.id in unlockedCosmetics || paint.id == defaultCarPaintId
                                PaintOrb(
                                    paint = paint,
                                    selected = customization.paintArgb == paint.argb,
                                    unlocked = itemUnlocked,
                                    onClick = { onSelectPaint(paint.argb) }
                                )
                            }
                        }
                        GarageTab.WHEELS -> {
                            CosmeticCatalog.allWheels.forEach { style ->
                                val itemId = CosmeticCatalog.wheelItemId(style)
                                CosmeticCodeTile(
                                    code = style.shortCode,
                                    selected = customization.wheelStyle == style,
                                    unlocked = itemId in unlockedCosmetics,
                                    requiredSec = style.tier.requiredAdSeconds,
                                    accent = NitroColors.NeonCyan,
                                    contentDescription = "Wheel style ${style.shortCode}",
                                    onClick = { onSelectWheel(style) }
                                )
                            }
                        }
                        GarageTab.DIFFUSER -> {
                            CosmeticCatalog.allDiffusers.forEach { style ->
                                val itemId = CosmeticCatalog.diffuserItemId(style)
                                CosmeticCodeTile(
                                    code = style.shortCode,
                                    selected = customization.diffuserStyle == style,
                                    unlocked = itemId in unlockedCosmetics,
                                    requiredSec = style.tier.requiredAdSeconds,
                                    accent = NitroColors.ShockwaveViolet,
                                    contentDescription = "Rear diffuser ${style.shortCode}",
                                    onClick = { onSelectDiffuser(style) }
                                )
                            }
                        }
                        GarageTab.LIGHTS -> {
                            CosmeticCatalog.allLightKits.forEach { kit ->
                                val itemId = CosmeticCatalog.lightItemId(kit)
                                CosmeticCodeTile(
                                    code = kit.shortCode,
                                    selected = customization.lightKitStyle == kit,
                                    unlocked = itemId in unlockedCosmetics,
                                    requiredSec = kit.tier.requiredAdSeconds,
                                    accent = Color(kit.headlightArgb),
                                    contentDescription = "Light kit ${kit.shortCode}",
                                    onClick = { onSelectLightKit(kit) }
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(22.dp)
                                    .background(NitroColors.GlassStrokeMuted)
                            )
                            SupercarCatalog.underglowPalette.forEach { argb ->
                                UnderglowOrb(
                                    color = Color(argb),
                                    selected = customization.underglowArgb == argb,
                                    onClick = { onSelectUnderglow(argb) }
                                )
                            }
                        }
                    }
                }

                // Right CTA for locked preview item: watch 30s or 60s ad to buy
                val lockedPair = lockedInTab
                if (lockedPair != null) {
                    val reqSec = CosmeticCatalog.requiredAdSecondsForItem(lockedPair.second)
                    val adColor = if (reqSec >= 60) NitroColors.ShockwaveViolet else NitroColors.NitroAmber
                    NitroIconButton(
                        onClick = { onWatchAdForCosmetic(lockedPair.first, lockedPair.second) },
                        contentDescription = "Watch ${reqSec}s ad to buy item",
                        glowColor = adColor,
                        highlighted = true,
                        shape = NitroCutShapeSmall,
                        modifier = Modifier.height(34.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AdPlayIcon(modifier = Modifier.size(15.dp), tint = adColor)
                            Text(
                                text = "${reqSec}s",
                                style = NitroTypography.CompactCode.copy(color = adColor)
                            )
                        }
                    }
                }
            }

            // Row 2: 4 Icon Upgrade Tiles + Unlock/Select Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UpgradeStatTile(
                    level = upgrades.speedLevel,
                    cost = upgradeCostProvider(carSpec.carClass, upgrades.speedLevel),
                    credits = credits,
                    carUnlocked = isUnlocked,
                    accent = NitroColors.NeonCyan,
                    onClick = onUpgradeSpeed,
                    contentDescription = "Upgrade top speed",
                    modifier = Modifier.weight(1f),
                    icon = { SpeedBoltIcon(Modifier.size(18.dp), tint = NitroColors.NeonCyan) }
                )
                UpgradeStatTile(
                    level = upgrades.accelLevel,
                    cost = upgradeCostProvider(carSpec.carClass, upgrades.accelLevel),
                    credits = credits,
                    carUnlocked = isUnlocked,
                    accent = NitroColors.Emerald,
                    onClick = onUpgradeAccel,
                    contentDescription = "Upgrade acceleration",
                    modifier = Modifier.weight(1f),
                    icon = { AccelRocketIcon(Modifier.size(18.dp), tint = NitroColors.Emerald) }
                )
                UpgradeStatTile(
                    level = upgrades.handlingLevel,
                    cost = upgradeCostProvider(carSpec.carClass, upgrades.handlingLevel),
                    credits = credits,
                    carUnlocked = isUnlocked,
                    accent = Color(0xFF7AE7FF),
                    onClick = onUpgradeHandling,
                    contentDescription = "Upgrade handling",
                    modifier = Modifier.weight(1f),
                    icon = { HandlingWheelIcon(Modifier.size(18.dp), tint = NitroColors.PureWhite) }
                )
                UpgradeStatTile(
                    level = upgrades.nitroLevel,
                    cost = upgradeCostProvider(carSpec.carClass, upgrades.nitroLevel),
                    credits = credits,
                    carUnlocked = isUnlocked,
                    accent = NitroColors.NitroAmber,
                    onClick = onUpgradeNitro,
                    contentDescription = "Upgrade nitro",
                    modifier = Modifier.weight(1f),
                    icon = { NitroFlameIcon(Modifier.size(18.dp), tint = NitroColors.NitroAmber) }
                )

                // Unlock / Select CTA (Credits or 60s Ad for locked supercar)
                val canUnlock = !isUnlocked && credits >= carSpec.unlockPrice
                val actionColor = when {
                    !isUnlocked -> if (canUnlock) NitroColors.NitroAmber else NitroColors.RaceRed
                    isSelected -> NitroColors.Emerald
                    else -> NitroColors.NeonCyan
                }
                val actionDesc = when {
                    !isUnlocked -> "Unlock car with credits"
                    isSelected -> "Car equipped"
                    else -> "Select car"
                }
                if (!isUnlocked) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NitroIconButton(
                            onClick = onUnlockOrSelect,
                            contentDescription = actionDesc,
                            enabled = canUnlock,
                            glowColor = actionColor,
                            highlighted = canUnlock,
                            shape = NitroCutShapeMedium,
                            modifier = Modifier
                                .width(84.dp)
                                .height(52.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                LockIcon(
                                    modifier = Modifier.size(16.dp),
                                    tint = actionColor
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    CoinIcon(modifier = Modifier.size(11.dp))
                                    Text(
                                        text = formatIntegerGrouped(carSpec.unlockPrice),
                                        style = NitroTypography.MicroBadge.copy(color = actionColor)
                                    )
                                }
                            }
                        }

                        NitroIconButton(
                            onClick = onWatchAdForSupercar,
                            contentDescription = "Watch 60s ad to unlock car",
                            glowColor = NitroColors.ShockwaveViolet,
                            highlighted = true,
                            shape = NitroCutShapeMedium,
                            modifier = Modifier
                                .width(64.dp)
                                .height(52.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                AdPlayIcon(
                                    modifier = Modifier.size(17.dp),
                                    tint = NitroColors.ShockwaveViolet
                                )
                                Text(
                                    text = "60s",
                                    style = NitroTypography.MicroBadge.copy(color = NitroColors.PureWhite)
                                )
                            }
                        }
                    }
                } else {
                    NitroIconButton(
                        onClick = onUnlockOrSelect,
                        contentDescription = actionDesc,
                        glowColor = actionColor,
                        highlighted = !isSelected,
                        shape = NitroCutShapeMedium,
                        modifier = Modifier
                            .width(108.dp)
                            .height(52.dp)
                    ) {
                        if (isSelected) {
                            CheckIcon(modifier = Modifier.size(26.dp), tint = NitroColors.Emerald)
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                CheckIcon(modifier = Modifier.size(20.dp), tint = NitroColors.NeonCyan)
                                PlayIcon(modifier = Modifier.size(16.dp), tint = NitroColors.PureWhite)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GarageTabButton(
    selected: Boolean,
    hasLockedPreview: Boolean,
    accent: Color,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit
) {
    NitroIconButton(
        onClick = onClick,
        contentDescription = contentDescription,
        glowColor = accent,
        highlighted = selected,
        shape = NitroCutShapeSmall,
        modifier = modifier.size(34.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            icon()
            if (hasLockedPreview) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(NitroColors.NitroAmber)
                )
            }
        }
    }
}

@Composable
private fun CosmeticCodeTile(
    code: String,
    selected: Boolean,
    unlocked: Boolean,
    requiredSec: Int,
    accent: Color,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tierColor = if (requiredSec >= 60) NitroColors.ShockwaveViolet else NitroColors.NitroAmber
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .semantics { this.contentDescription = contentDescription }
            .height(30.dp)
            .clip(NitroCutShapeSmall)
            .background(
                when {
                    selected -> accent.copy(alpha = 0.30f)
                    unlocked -> Color(0x44101B2E)
                    else -> Color(0x44221426)
                }
            )
            .border(
                width = if (selected) 1.8.dp else 1.dp,
                color = when {
                    selected -> accent
                    unlocked -> NitroColors.GlassStrokeMuted
                    else -> tierColor.copy(alpha = 0.65f)
                },
                shape = NitroCutShapeSmall
            )
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = code,
                style = NitroTypography.CompactCode.copy(
                    color = if (selected) NitroColors.PureWhite else NitroColors.MutedSilver
                )
            )
            if (!unlocked) {
                LockIcon(modifier = Modifier.size(10.dp), tint = tierColor)
                Text(
                    text = "${requiredSec}s",
                    style = NitroTypography.MicroBadge.copy(color = tierColor)
                )
            }
        }
    }
}

@Composable
private fun PaintOrb(
    paint: PaintSpec,
    selected: Boolean,
    unlocked: Boolean,
    onClick: () -> Unit
) {
    val color = Color(paint.argb)
    val tierColor = if (paint.tier == CosmeticTier.PREMIUM_60S) NitroColors.ShockwaveViolet else NitroColors.NitroAmber
    val brush = when (paint.finishType) {
        1 -> Brush.linearGradient(listOf(Color.White, color, Color(0xFFFFD54F)))
        2 -> Brush.sweepGradient(listOf(Color(0xFF00FFC8), color, Color(0xFFE100FF), Color(0xFF00FFC8)))
        else -> Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f), color, color.copy(alpha = 0.78f)))
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .semantics { contentDescription = "Paint ${paint.shortCode}" }
            .size(if (selected) 30.dp else 26.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(brush)
                .border(
                    width = if (selected) 2.2.dp else 1.dp,
                    color = when {
                        selected -> NitroColors.NeonCyan
                        !unlocked -> tierColor.copy(alpha = 0.75f)
                        else -> Color(0x55FFFFFF)
                    },
                    shape = CircleShape
                )
                .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
        )
        if (!unlocked) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(NitroColors.DeepVoid)
                    .border(1.dp, tierColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                LockIcon(modifier = Modifier.size(7.dp), tint = tierColor)
            }
        }
    }
}

@Composable
private fun UnderglowOrb(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .semantics { contentDescription = "Underglow color" }
            .size(if (selected) 28.dp else 24.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = if (selected) 0.42f else 0.22f))
            .border(
                width = if (selected) 2.2.dp else 1.2.dp,
                color = if (selected) NitroColors.PureWhite else color,
                shape = CircleShape
            )
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(11.dp)
                .clip(CircleShape)
                .background(color)
        )
    }
}

@Composable
private fun UpgradeStatTile(
    level: Int,
    cost: Int,
    credits: Int,
    carUnlocked: Boolean,
    accent: Color,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit
) {
    val maxed = level >= 5
    val canBuy = carUnlocked && !maxed && credits >= cost
    NitroIconButton(
        onClick = onClick,
        contentDescription = contentDescription,
        enabled = canBuy,
        glowColor = if (maxed) NitroColors.Emerald else accent,
        highlighted = maxed,
        shape = NitroCutShapeSmall,
        modifier = modifier.height(52.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                icon()
                if (maxed) {
                    CheckIcon(modifier = Modifier.size(13.dp), tint = NitroColors.Emerald)
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        CoinIcon(
                            modifier = Modifier.size(11.dp),
                            tint = if (canBuy) NitroColors.NitroAmber else NitroColors.MutedSilver
                        )
                        Text(
                            text = formatIntegerGrouped(cost),
                            style = NitroTypography.MicroBadge.copy(
                                color = if (canBuy) NitroColors.NitroAmber else NitroColors.MutedSilver
                            )
                        )
                    }
                }
            }
            UpgradePips(level = level, maxLevel = 5, accent = accent)
        }
    }
}
