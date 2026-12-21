package com.nitroapex.racing3d.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nitroapex.racing3d.core.ControlMode
import com.nitroapex.racing3d.core.GraphicsQuality
import com.nitroapex.racing3d.security.SecurityPatchManager
import com.nitroapex.racing3d.security.SecurityStatus
import kotlin.math.roundToInt

@Composable
fun PauseAndSettingsOverlay(
    isInRace: Boolean,
    controlMode: ControlMode,
    autoAccel: Boolean,
    tiltSensitivity: Float,
    soundEnabled: Boolean,
    graphicsQuality: GraphicsQuality,
    onSelectControlMode: (ControlMode) -> Unit,
    onToggleAutoAccel: () -> Unit,
    onChangeTiltSensitivity: (Float) -> Unit,
    onToggleSound: () -> Unit,
    onToggleGraphicsQuality: () -> Unit,
    onResumeOrClose: () -> Unit,
    modifier: Modifier = Modifier,
    onRestart: () -> Unit = {},
    onHome: () -> Unit = {},
    securityStatus: SecurityStatus = SecurityPatchManager().initialStatus()
) {
    val backdropInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xC2030610))
            .clickable(interactionSource = backdropInteraction, indication = null) {
                if (!isInRace) onResumeOrClose()
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(460.dp)
                .nitroGlassPanel(
                    shape = NitroCutShapeLarge,
                    glowColor = NitroColors.NeonCyan,
                    fillAlpha = 0.94f
                )
                .clickable(interactionSource = cardInteraction, indication = null, onClick = {})
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header Icon Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isInRace) {
                        PauseIcon(modifier = Modifier.size(20.dp), tint = NitroColors.NitroAmber)
                    }
                    SettingsGearIcon(modifier = Modifier.size(20.dp), tint = NitroColors.NeonCyan)
                    val shieldColor = when {
                        securityStatus.updateRequired -> NitroColors.RaceRed
                        securityStatus.updateRecommended -> NitroColors.NitroAmber
                        else -> NitroColors.Emerald
                    }
                    Row(
                        modifier = Modifier
                            .nitroGlassPanel(
                                shape = NitroCutShapeSmall,
                                glowColor = shieldColor,
                                fillAlpha = 0.72f
                            )
                            .padding(horizontal = 7.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        SecurityShieldIcon(modifier = Modifier.size(15.dp), tint = shieldColor)
                        Text(
                            text = securityStatus.localPatchLevel,
                            style = NitroTypography.MicroBadge.copy(color = shieldColor)
                        )
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(shieldColor, CircleShape)
                        )
                    }
                }

                if (!isInRace) {
                    NitroIconButton(
                        onClick = onResumeOrClose,
                        contentDescription = "Close settings",
                        glowColor = NitroColors.Emerald,
                        highlighted = true,
                        modifier = Modifier.size(38.dp)
                    ) {
                        CheckIcon(modifier = Modifier.size(20.dp), tint = NitroColors.Emerald)
                    }
                }
            }

            // 3 Control Mode Icons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ControlModeTile(
                    selected = controlMode == ControlMode.TOUCH_STEER,
                    onClick = { onSelectControlMode(ControlMode.TOUCH_STEER) },
                    contentDescription = "Touch steering",
                    modifier = Modifier.weight(1f)
                ) {
                    TouchSteerIcon(
                        modifier = Modifier.size(28.dp),
                        tint = if (controlMode == ControlMode.TOUCH_STEER) NitroColors.NeonCyan else NitroColors.MutedSilver
                    )
                }

                ControlModeTile(
                    selected = controlMode == ControlMode.TILT_GYRO,
                    onClick = { onSelectControlMode(ControlMode.TILT_GYRO) },
                    contentDescription = "Tilt steering",
                    modifier = Modifier.weight(1f)
                ) {
                    TiltGyroIcon(
                        modifier = Modifier.size(28.dp),
                        tint = if (controlMode == ControlMode.TILT_GYRO) NitroColors.NeonCyan else NitroColors.MutedSilver
                    )
                }

                ControlModeTile(
                    selected = controlMode == ControlMode.STEERING_WHEEL,
                    onClick = { onSelectControlMode(ControlMode.STEERING_WHEEL) },
                    contentDescription = "Virtual steering wheel",
                    modifier = Modifier.weight(1f)
                ) {
                    VirtualWheelIcon(
                        modifier = Modifier.size(28.dp),
                        tint = if (controlMode == ControlMode.STEERING_WHEEL) NitroColors.NeonCyan else NitroColors.MutedSilver
                    )
                }
            }

            // Auto-Accel + Sound + High/Ultra Graphics Toggles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Auto-Accel Toggle
                NitroIconButton(
                    onClick = onToggleAutoAccel,
                    contentDescription = "Toggle auto accelerate",
                    glowColor = if (autoAccel) NitroColors.Emerald else NitroColors.MutedSilver,
                    highlighted = autoAccel,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AutoAccelIcon(
                            modifier = Modifier.size(24.dp),
                            tint = if (autoAccel) NitroColors.Emerald else NitroColors.MutedSilver
                        )
                        StatusLedDot(
                            color = if (autoAccel) NitroColors.Emerald else NitroColors.MutedSilver,
                            size = 8.dp
                        )
                    }
                }

                // Sound Toggle
                NitroIconButton(
                    onClick = onToggleSound,
                    contentDescription = "Toggle sound",
                    glowColor = if (soundEnabled) NitroColors.NeonCyan else NitroColors.RaceRed,
                    highlighted = soundEnabled,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    SoundIcon(
                        enabled = soundEnabled,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // High / Ultra Graphics Toggle
                val isUltra = graphicsQuality == GraphicsQuality.ULTRA
                NitroIconButton(
                    onClick = onToggleGraphicsQuality,
                    contentDescription = "Toggle graphics quality",
                    glowColor = if (isUltra) NitroColors.ShockwaveViolet else NitroColors.NeonCyan,
                    highlighted = isUltra,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        GraphicsChipIcon(isUltra = isUltra, modifier = Modifier.size(22.dp))
                        Text(
                            text = if (isUltra) "ULTRA" else "HIGH",
                            style = NitroTypography.MicroBadge.copy(
                                color = if (isUltra) NitroColors.ShockwaveViolet else NitroColors.NeonCyan
                            )
                        )
                    }
                }
            }

            // Tilt Sensitivity Slider
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .nitroGlassPanel(
                        shape = NitroCutShapeSmall,
                        glowColor = NitroColors.GlassStroke,
                        fillAlpha = 0.65f
                    )
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TiltGyroIcon(modifier = Modifier.size(22.dp), tint = NitroColors.NitroAmber)
                Slider(
                    value = tiltSensitivity.coerceIn(0.5f, 2.0f),
                    onValueChange = onChangeTiltSensitivity,
                    valueRange = 0.5f..2.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = NitroColors.NeonCyan,
                        activeTrackColor = NitroColors.NeonCyan,
                        inactiveTrackColor = Color(0x38FFFFFF)
                    ),
                    modifier = Modifier.weight(1f)
                )
                val tenths = (tiltSensitivity.coerceIn(0.5f, 2.0f) * 10f).roundToInt()
                Text(
                    text = "${tenths / 10}.${tenths % 10}x",
                    style = NitroTypography.NumericMedium.copy(color = NitroColors.NitroAmber)
                )
            }

            // Race Pause Actions: Resume / Restart / Home
            if (isInRace) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NitroIconButton(
                        onClick = onHome,
                        contentDescription = "Main menu",
                        glowColor = NitroColors.RaceRed,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                    ) {
                        HomeIcon(modifier = Modifier.size(24.dp), tint = NitroColors.RaceRed)
                    }

                    NitroIconButton(
                        onClick = onRestart,
                        contentDescription = "Restart race",
                        glowColor = NitroColors.NitroAmber,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                    ) {
                        RestartIcon(modifier = Modifier.size(24.dp), tint = NitroColors.NitroAmber)
                    }

                    NitroIconButton(
                        onClick = onResumeOrClose,
                        contentDescription = "Resume race",
                        glowColor = NitroColors.Emerald,
                        highlighted = true,
                        modifier = Modifier
                            .weight(1.4f)
                            .height(52.dp)
                    ) {
                        PlayIcon(modifier = Modifier.size(26.dp), tint = NitroColors.Emerald)
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlModeTile(
    selected: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    NitroIconButton(
        onClick = onClick,
        contentDescription = contentDescription,
        glowColor = if (selected) NitroColors.NeonCyan else NitroColors.GlassStrokeMuted,
        highlighted = selected,
        shape = NitroCutShapeSmall,
        modifier = modifier.height(54.dp)
    ) {
        content()
    }
}
