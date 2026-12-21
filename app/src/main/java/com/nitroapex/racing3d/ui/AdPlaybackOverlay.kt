package com.nitroapex.racing3d.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nitroapex.racing3d.ads.AdPlacementType
import com.nitroapex.racing3d.ads.AdRewardTarget
import com.nitroapex.racing3d.ads.AdSessionSnapshot
import com.nitroapex.racing3d.ads.AdSessionStatus
import com.nitroapex.racing3d.core.CosmeticCategory
import com.nitroapex.racing3d.core.SupercarCatalog
import kotlinx.coroutines.delay

@Composable
fun AdPlaybackOverlay(
    snapshot: AdSessionSnapshot,
    onTick: () -> Unit,
    onSkipPostMission: () -> Unit,
    onClaimOrContinue: () -> Unit,
    onRequestAbandon: () -> Unit,
    onCancelAbandon: () -> Unit,
    onConfirmAbandon: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = Color(snapshot.creative.accentArgb)
    val secondary = Color(snapshot.creative.secondaryArgb)
    val blockerInteraction = remember { MutableInteractionSource() }

    val transition = rememberInfiniteTransition(label = "adMotion")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "adSweep"
    )

    BackHandler(enabled = true) {
        when {
            snapshot.status == AdSessionStatus.COMPLETED -> onClaimOrContinue()
            snapshot.canSkip -> onSkipPostMission()
            !snapshot.placement.isSkippable -> onRequestAbandon()
            else -> Unit // Locked during first 10s of post-mission ad
        }
    }

    LaunchedEffect(snapshot.sessionId, snapshot.status) {
        while (snapshot.status == AdSessionStatus.PLAYING || snapshot.status == AdSessionStatus.SKIPPABLE) {
            delay(100L)
            onTick()
        }
    }

    LaunchedEffect(snapshot.sessionId, snapshot.status) {
        if (snapshot.status == AdSessionStatus.COMPLETED) {
            delay(550L)
            onClaimOrContinue()
        }
    }

    val progress = (snapshot.watchedMs.toFloat() / snapshot.totalDurationMs.toFloat().coerceAtLeast(1f))
        .coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NitroColors.DeepVoid)
            .clickable(interactionSource = blockerInteraction, indication = null, onClick = {})
    ) {
        // Animated Neon Showcase Canvas Background
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.22f), secondary.copy(alpha = 0.12f), NitroColors.DeepVoid),
                    center = Offset(w * 0.5f, h * 0.48f),
                    radius = w * 0.72f
                )
            )
            // Dynamic racing speed-lines
            for (i in 0 until 8) {
                val y = h * (0.18f + i * 0.09f)
                val shift = ((sweep + i * 0.17f) % 1.0f) * w * 1.3f - w * 0.15f
                drawLine(
                    color = (if (i % 2 == 0) accent else secondary).copy(alpha = 0.26f),
                    start = Offset(shift, y),
                    end = Offset(shift + w * 0.22f, y),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            // Horizon chevrons
            val p = Path().apply {
                moveTo(0f, h * 0.78f)
                lineTo(w * 0.5f, h * 0.64f)
                lineTo(w, h * 0.78f)
            }
            drawPath(p, color = accent.copy(alpha = 0.20f), style = Stroke(2.dp.toPx()))
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Bar: Privacy-Safe AD badge (Left) & Countdown / Skip Control (Right)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .nitroGlassPanel(
                                shape = NitroCutShapeSmall,
                                glowColor = accent,
                                fillAlpha = 0.88f
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AdPlayIcon(modifier = Modifier.size(16.dp), tint = accent)
                        Text(
                            text = "AD",
                            style = NitroTypography.CompactCode.copy(color = accent)
                        )
                        Text(
                            text = when (snapshot.placement) {
                                AdPlacementType.POST_MISSION_INTERSTITIAL -> "10s+"
                                AdPlacementType.REWARDED_PURCHASE_30S -> "30s"
                                AdPlacementType.REWARDED_PURCHASE_60S -> "60s"
                            },
                            style = NitroTypography.MicroBadge.copy(color = NitroColors.PureWhite)
                        )
                    }

                    // Privacy Shield Indicator (Zero Device Tracking / Non-Personalized)
                    Row(
                        modifier = Modifier
                            .nitroGlassPanel(
                                shape = NitroCutShapeSmall,
                                glowColor = NitroColors.Emerald,
                                fillAlpha = 0.75f
                            )
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SecurityShieldIcon(modifier = Modifier.size(15.dp), tint = NitroColors.Emerald)
                        StatusLedDot(color = NitroColors.Emerald, pulse = true, size = 6.dp)
                    }
                }

                // Right: Timer Ring / Skip Button / Abandon Button
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (snapshot.status == AdSessionStatus.COMPLETED) {
                        NitroIconButton(
                            onClick = onClaimOrContinue,
                            contentDescription = "Complete ad and continue",
                            glowColor = NitroColors.Emerald,
                            highlighted = true,
                            modifier = Modifier.height(42.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CheckIcon(modifier = Modifier.size(20.dp), tint = NitroColors.Emerald)
                                SkipForwardIcon(modifier = Modifier.size(18.dp), tint = NitroColors.PureWhite)
                            }
                        }
                    } else if (snapshot.placement.isSkippable) {
                        if (snapshot.canSkip) {
                            NitroIconButton(
                                onClick = onSkipPostMission,
                                contentDescription = "Skip ad",
                                glowColor = NitroColors.Emerald,
                                highlighted = true,
                                modifier = Modifier.height(42.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    SkipForwardIcon(modifier = Modifier.size(20.dp), tint = NitroColors.Emerald)
                                    Text(
                                        text = "${snapshot.remainingTotalSec}s",
                                        style = NitroTypography.CompactCode.copy(color = NitroColors.MutedSilver)
                                    )
                                }
                            }
                        } else {
                            // Locked until 10s threshold completes
                            LockedCountdownPill(
                                remainingSec = snapshot.remainingToSkipSec,
                                accent = NitroColors.NitroAmber
                            )
                        }
                    } else {
                        // Strictly non-skippable 30s / 60s purchase ad
                        LockedCountdownPill(
                            remainingSec = snapshot.remainingTotalSec,
                            accent = if (snapshot.placement == AdPlacementType.REWARDED_PURCHASE_60S) {
                                NitroColors.ShockwaveViolet
                            } else {
                                NitroColors.NitroAmber
                            }
                        )
                        NitroIconButton(
                            onClick = onRequestAbandon,
                            contentDescription = "Cancel ad without reward",
                            glowColor = NitroColors.GlassStrokeMuted,
                            modifier = Modifier.size(38.dp)
                        ) {
                            CloseIcon(modifier = Modifier.size(15.dp), tint = NitroColors.MutedSilver)
                        }
                    }
                }
            }

            // Center Showcase Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .height(176.dp)
                        .nitroGlassPanel(
                            shape = NitroCutShapeLarge,
                            glowColor = accent,
                            highlightAccent = true,
                            fillAlpha = 0.88f
                        )
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SpeedBoltIcon(modifier = Modifier.size(30.dp), tint = accent)
                            Text(
                                text = snapshot.creative.code,
                                style = NitroTypography.SpeedHero.copy(fontSize = 26.sp, color = accent)
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (barIdx in 0 until 4) {
                                val lit = progress >= (barIdx + 1) * 0.25f
                                Box(
                                    modifier = Modifier
                                        .width(34.dp)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(if (lit) secondary else Color(0x2EFFFFFF))
                                )
                            }
                        }
                    }

                    // Target Reward Badge (Item/Car being unlocked OR Mission Flag)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(74.dp)
                                .nitroGlassPanel(
                                    shape = CircleShape,
                                    glowColor = secondary,
                                    highlightAccent = true
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            when (val t = snapshot.target) {
                                is AdRewardTarget.PostMissionContinue -> {
                                    FlagCheckeredIcon(modifier = Modifier.size(34.dp), tint = NitroColors.Emerald)
                                }
                                is AdRewardTarget.UnlockCosmetic -> {
                                    when (t.category) {
                                        CosmeticCategory.PAINT -> GaragePaletteIcon(modifier = Modifier.size(34.dp), tint = secondary)
                                        CosmeticCategory.WHEELS -> WheelRimIcon(modifier = Modifier.size(36.dp), tint = secondary)
                                        CosmeticCategory.DIFFUSER -> AeroDiffuserIcon(modifier = Modifier.size(34.dp), tint = secondary)
                                        CosmeticCategory.LIGHTS -> HeadlightBeamIcon(modifier = Modifier.size(34.dp), tint = secondary)
                                    }
                                }
                                is AdRewardTarget.UnlockSupercar -> {
                                    CarClassHexagon(
                                        carClass = SupercarCatalog.get(t.carId).carClass,
                                        size = 44.dp
                                    )
                                }
                            }
                        }

                        if (snapshot.target is AdRewardTarget.UnlockSupercar) {
                            Text(
                                text = SupercarCatalog.get(snapshot.target.carId).shortCode,
                                style = NitroTypography.CompactCode.copy(color = secondary)
                            )
                        }
                    }
                }
            }

            // Bottom Progress Meter
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0x36FFFFFF))
                    .border(1.dp, NitroColors.GlassStrokeMuted, RoundedCornerShape(5.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(Brush.horizontalGradient(listOf(accent, secondary)))
                )
            }
        }

        // Forfeit confirmation modal for 30s/60s rewarded purchase ads
        if (snapshot.showForfeitConfirm) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC03060E))
                    .clickable(interactionSource = blockerInteraction, indication = null, onClick = onCancelAbandon),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .width(280.dp)
                        .nitroGlassPanel(
                            shape = NitroCutShapeMedium,
                            glowColor = NitroColors.RaceRed,
                            highlightAccent = true,
                            fillAlpha = 0.96f
                        )
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LockIcon(modifier = Modifier.size(26.dp), tint = NitroColors.RaceRed)
                        Text(
                            text = "${snapshot.remainingTotalSec}s",
                            style = NitroTypography.NumericLarge.copy(color = NitroColors.NitroAmber)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        NitroIconButton(
                            onClick = onConfirmAbandon,
                            contentDescription = "Exit without reward",
                            glowColor = NitroColors.RaceRed,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            CloseIcon(modifier = Modifier.size(20.dp), tint = NitroColors.RaceRed)
                        }

                        NitroIconButton(
                            onClick = onCancelAbandon,
                            contentDescription = "Continue watching ad",
                            glowColor = NitroColors.Emerald,
                            highlighted = true,
                            modifier = Modifier
                                .weight(1.3f)
                                .height(48.dp)
                        ) {
                            PlayIcon(modifier = Modifier.size(22.dp), tint = NitroColors.Emerald)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LockedCountdownPill(
    remainingSec: Int,
    accent: Color
) {
    Row(
        modifier = Modifier
            .nitroGlassPanel(
                shape = NitroCutShapeSmall,
                glowColor = accent,
                highlightAccent = true,
                fillAlpha = 0.88f
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        LockIcon(modifier = Modifier.size(16.dp), tint = accent)
        Text(
            text = "${remainingSec}s",
            style = NitroTypography.NumericMedium.copy(color = NitroColors.PureWhite)
        )
    }
}
