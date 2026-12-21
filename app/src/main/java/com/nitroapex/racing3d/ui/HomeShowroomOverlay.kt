package com.nitroapex.racing3d.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nitroapex.racing3d.core.CarUpgradeState
import com.nitroapex.racing3d.core.ConnectionMode
import com.nitroapex.racing3d.core.SupercarSpec
import com.nitroapex.racing3d.core.TrackId

@Composable
fun HomeShowroomOverlay(
    carSpec: SupercarSpec,
    upgrades: CarUpgradeState,
    isUnlocked: Boolean,
    credits: Int,
    selectedTrackId: TrackId,
    selectedTrackCode: String,
    connectionMode: ConnectionMode,
    isOnlineHealthy: Boolean,
    soundEnabled: Boolean,
    onShowroomDrag: (dx: Float, dy: Float) -> Unit,
    onPrevCar: () -> Unit,
    onNextCar: () -> Unit,
    onToggleConnectionMode: () -> Unit,
    onToggleSound: () -> Unit,
    onOpenSettings: () -> Unit,
    onSoloPlay: () -> Unit,
    onMultiplayer: () -> Unit,
    onOpenGarage: () -> Unit,
    onOpenTracks: () -> Unit,
    modifier: Modifier = Modifier,
    totalStars: Int = 0,
    completedMissions: Int = 0
) {
    val classColor = Color(carSpec.carClass.accentArgb)
    val playPulse = rememberPulseAlpha(0.65f, 1f, 950)

    Box(modifier = modifier.fillMaxSize()) {
        // Transparent center drag layer straight to 3D showroom turntable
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

        // Subtle edge gradient scrims keeping the 3D showroom center completely clear
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(NitroColors.DeepVoid.copy(alpha = 0.72f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, NitroColors.DeepVoid.copy(alpha = 0.80f))
                    )
                )
        )

        // Top HUD Bar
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CoinBadge(credits = credits)
                Row(
                    modifier = Modifier
                        .nitroGlassPanel(
                            shape = NitroCutShapeSmall,
                            glowColor = NitroColors.GoldStar,
                            fillAlpha = 0.80f
                        )
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    StarIcon(filled = true, modifier = Modifier.size(13.dp))
                    Text(
                        text = "$totalStars/18",
                        style = NitroTypography.CompactCode.copy(color = NitroColors.GoldStar)
                    )
                    FlagCheckeredIcon(modifier = Modifier.size(13.dp), tint = NitroColors.NeonCyan)
                    Text(
                        text = "$completedMissions",
                        style = NitroTypography.CompactCode.copy(color = NitroColors.NeonCyan)
                    )
                }
                if (!isUnlocked) {
                    Row(
                        modifier = Modifier
                            .nitroGlassPanel(
                                shape = NitroCutShapeSmall,
                                glowColor = NitroColors.NitroAmber,
                                fillAlpha = 0.80f
                            )
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        LockIcon(modifier = Modifier.size(14.dp), tint = NitroColors.NitroAmber)
                        Text(
                            text = formatIntegerGrouped(carSpec.unlockPrice),
                            style = NitroTypography.CompactCode.copy(color = NitroColors.NitroAmber)
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val isOnline = connectionMode == ConnectionMode.ONLINE
                val ledColor = when {
                    !isOnline -> NitroColors.NitroAmber
                    isOnlineHealthy -> NitroColors.Emerald
                    else -> NitroColors.RaceRed
                }
                NitroIconButton(
                    onClick = onToggleConnectionMode,
                    contentDescription = if (isOnline) "Online mode" else "Offline mode",
                    glowColor = if (isOnline) NitroColors.NeonCyan else NitroColors.NitroAmber,
                    highlighted = isOnline,
                    modifier = Modifier.height(38.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (isOnline) {
                            OnlineGlobeIcon(modifier = Modifier.size(20.dp), tint = NitroColors.NeonCyan)
                        } else {
                            OfflinePlaneIcon(modifier = Modifier.size(20.dp), tint = NitroColors.NitroAmber)
                        }
                        StatusLedDot(color = ledColor, pulse = isOnline && isOnlineHealthy, size = 7.dp)
                    }
                }

                NitroIconButton(
                    onClick = onToggleSound,
                    contentDescription = if (soundEnabled) "Mute sound" else "Enable sound",
                    glowColor = if (soundEnabled) NitroColors.NeonCyan else NitroColors.RaceRed,
                    modifier = Modifier.size(38.dp)
                ) {
                    SoundIcon(
                        enabled = soundEnabled,
                        modifier = Modifier.size(20.dp)
                    )
                }

                NitroIconButton(
                    onClick = onOpenSettings,
                    contentDescription = "Settings",
                    glowColor = NitroColors.NeonCyan,
                    modifier = Modifier.size(38.dp)
                ) {
                    SettingsGearIcon(modifier = Modifier.size(20.dp))
                }
            }
        }

        // Left / Right Car Carousel Arrows
        NitroIconButton(
            onClick = onPrevCar,
            contentDescription = "Previous car",
            glowColor = classColor,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 14.dp)
                .size(44.dp)
        ) {
            ChevronLeftIcon(modifier = Modifier.size(22.dp))
        }

        NitroIconButton(
            onClick = onNextCar,
            contentDescription = "Next car",
            glowColor = classColor,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp)
                .size(44.dp)
        ) {
            ChevronRightIcon(modifier = Modifier.size(22.dp))
        }

        // Bottom Bar: Car Class + Stats (Left) & 4 Symbol Action Buttons (Right)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            // Bottom-Left: Car Class Hexagon + shortCode + 4 icon-only stat bars
            Column(
                modifier = Modifier
                    .width(228.dp)
                    .nitroGlassPanel(
                        shape = NitroCutShapeMedium,
                        glowColor = classColor,
                        fillAlpha = 0.82f
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CarClassHexagon(carClass = carSpec.carClass, size = 30.dp)
                        Text(
                            text = carSpec.shortCode,
                            style = NitroTypography.NumericLarge.copy(
                                fontSize = 18.sp,
                                letterSpacing = 0.8.sp
                            )
                        )
                    }
                    Text(
                        text = carSpec.effectiveTopSpeedKmh(upgrades).toInt().toString(),
                        style = NitroTypography.NumericMedium.copy(color = classColor)
                    )
                }

                StatIconBarRow(
                    icon = { SpeedBoltIcon(Modifier.size(14.dp), tint = NitroColors.NeonCyan) },
                    normalized = (carSpec.effectiveTopSpeedKmh(upgrades) / 480f).coerceIn(0f, 1f),
                    accent = NitroColors.NeonCyan
                )
                StatIconBarRow(
                    icon = { AccelRocketIcon(Modifier.size(14.dp), tint = NitroColors.Emerald) },
                    normalized = (carSpec.effectiveAccel(upgrades) / 110f).coerceIn(0f, 1f),
                    accent = NitroColors.Emerald
                )
                StatIconBarRow(
                    icon = { HandlingWheelIcon(Modifier.size(14.dp), tint = NitroColors.PureWhite) },
                    normalized = (carSpec.effectiveHandling(upgrades) / 110f).coerceIn(0f, 1f),
                    accent = Color(0xFF7AE7FF)
                )
                StatIconBarRow(
                    icon = { NitroFlameIcon(Modifier.size(14.dp), tint = NitroColors.NitroAmber) },
                    normalized = (carSpec.effectiveNitro(upgrades) / 110f).coerceIn(0f, 1f),
                    accent = NitroColors.NitroAmber
                )
            }

            // Bottom-Right: 4 Prominent Glowing Symbol Action Buttons
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                // Tracks button with mini biome badge + track code
                NitroIconButton(
                    onClick = onOpenTracks,
                    contentDescription = "Select track",
                    glowColor = NitroColors.ShockwaveViolet,
                    modifier = Modifier.size(width = 66.dp, height = 62.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TrackMapIcon(modifier = Modifier.size(22.dp), tint = NitroColors.ShockwaveViolet)
                            TrackBiomeEmblem(
                                trackId = selectedTrackId,
                                accentColor = NitroColors.NeonCyan,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text(
                            text = selectedTrackCode,
                            style = NitroTypography.MicroBadge.copy(color = NitroColors.NeonCyan)
                        )
                    }
                }

                // Garage button
                NitroIconButton(
                    onClick = onOpenGarage,
                    contentDescription = "Garage",
                    glowColor = NitroColors.NitroAmber,
                    highlighted = !isUnlocked,
                    modifier = Modifier.size(width = 62.dp, height = 62.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        GaragePaletteIcon(modifier = Modifier.size(28.dp), tint = NitroColors.NitroAmber)
                        if (!isUnlocked) {
                            LockIcon(
                                modifier = Modifier
                                    .size(13.dp)
                                    .align(Alignment.TopEnd),
                                tint = NitroColors.NitroAmber
                            )
                        }
                    }
                }

                // Multiplayer button
                NitroIconButton(
                    onClick = onMultiplayer,
                    contentDescription = "Multiplayer",
                    glowColor = NitroColors.ElectricBlue,
                    modifier = Modifier.size(width = 64.dp, height = 62.dp)
                ) {
                    MultiplayerIcon(modifier = Modifier.size(30.dp), tint = NitroColors.PureWhite)
                }

                // Solo Play Hero Button
                NitroIconButton(
                    onClick = onSoloPlay,
                    contentDescription = "Play solo race",
                    glowColor = NitroColors.NeonCyan.copy(alpha = playPulse),
                    highlighted = true,
                    shape = NitroCutShapeMedium,
                    modifier = Modifier.size(width = 96.dp, height = 68.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SinglePlayerIcon(modifier = Modifier.size(28.dp), tint = NitroColors.PureWhite)
                        PlayIcon(modifier = Modifier.size(22.dp), tint = NitroColors.NeonCyan)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatIconBarRow(
    icon: @Composable () -> Unit,
    normalized: Float,
    accent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        icon()
        StatPipBar(
            normalizedValue = normalized,
            accent = accent,
            modifier = Modifier.weight(1f),
            segments = 10
        )
    }
}
