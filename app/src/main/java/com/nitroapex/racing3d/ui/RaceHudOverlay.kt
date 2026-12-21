package com.nitroapex.racing3d.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nitroapex.racing3d.core.ControlMode
import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.RaceHudState
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.RacePhase
import com.nitroapex.racing3d.core.StuntPopup
import com.nitroapex.racing3d.core.StuntSymbol
import kotlinx.coroutines.delay
import kotlin.math.min

@Composable
fun RaceHudOverlay(
    hudState: RaceHudState,
    raceMode: RaceMode,
    controlMode: ControlMode,
    autoAccel: Boolean,
    onTouchSteerChange: (leftHeld: Boolean, rightHeld: Boolean) -> Unit,
    onWheelSteerChange: (steerNormalized: Float) -> Unit,
    onGasChange: (held: Boolean) -> Unit,
    onDriftBrakeChange: (held: Boolean) -> Unit,
    onNitroTap: () -> Unit,
    onToggleCamera: () -> Unit,
    onPause: () -> Unit,
    modifier: Modifier = Modifier,
    liveTiltNormalized: Float = 0f
) {
    var showGoFlash by remember { mutableStateOf(false) }
    var lastPhase by remember { mutableStateOf(hudState.phase) }

    LaunchedEffect(hudState.phase) {
        if (lastPhase == RacePhase.COUNTDOWN && hudState.phase == RacePhase.RACING) {
            showGoFlash = true
            delay(750L)
            showGoFlash = false
        }
        lastPhase = hudState.phase
    }

    // Ensure touch inputs clear cleanly if HUD leaves composition or control mode swaps
    DisposableEffect(controlMode) {
        onDispose {
            onTouchSteerChange(false, false)
            onWheelSteerChange(0f)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            onTouchSteerChange(false, false)
            onWheelSteerChange(0f)
            onDriftBrakeChange(false)
            onGasChange(false)
        }
    }

    val wrongWayPulse = rememberPulseAlpha(0.35f, 1f, 380)
    val urgentElimPulse = rememberPulseAlpha(0.4f, 1f, 350)

    Box(modifier = modifier.fillMaxSize()) {
        // -------------------------------------------------------------------
        // TOP HUD: Rank/Lap/Timer (Left) + Nitro Bar (Center) + Cam/Pause/Minimap (Right)
        // -------------------------------------------------------------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            // Top-Left: Rank + Lap + Timer + Ping + Stunt Counters
            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Rank Badge
                    Row(
                        modifier = Modifier
                            .nitroGlassPanel(
                                shape = NitroCutShapeSmall,
                                glowColor = if (hudState.rank == 1) NitroColors.GoldStar else NitroColors.NeonCyan,
                                highlightAccent = hudState.rank == 1
                            )
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = hudState.rank.toString(),
                            style = NitroTypography.NumericLarge.copy(
                                fontSize = 22.sp,
                                color = if (hudState.rank == 1) NitroColors.GoldStar else NitroColors.PureWhite
                            )
                        )
                        Text(
                            text = "/${hudState.totalRacers}",
                            style = NitroTypography.CompactCode.copy(color = NitroColors.MutedSilver)
                        )
                    }

                    // Lap Badge
                    Row(
                        modifier = Modifier
                            .nitroGlassPanel(
                                shape = NitroCutShapeSmall,
                                glowColor = NitroColors.GlassStroke
                            )
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FlagCheckeredIcon(modifier = Modifier.size(13.dp), tint = NitroColors.NeonCyan)
                        Text(
                            text = "${hudState.lap}/${hudState.totalLaps}",
                            style = NitroTypography.NumericMedium
                        )
                    }

                    // Race Timer
                    Row(
                        modifier = Modifier
                            .nitroGlassPanel(
                                shape = NitroCutShapeSmall,
                                glowColor = NitroColors.GlassStroke
                            )
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StopwatchIcon(modifier = Modifier.size(13.dp), tint = NitroColors.PureWhite)
                        Text(
                            text = formatRaceTime(hudState.raceTimeMs),
                            style = NitroTypography.NumericMedium
                        )
                    }
                }

                // Secondary compact pills: Elimination countdown / Takedowns / Drift / Ping
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (raceMode == RaceMode.ELIMINATION && hudState.eliminationCountdownSec > 0) {
                        val urgent = hudState.eliminationCountdownSec <= 5
                        val elimPulse = if (urgent) urgentElimPulse else 1f
                        Row(
                            modifier = Modifier
                                .nitroGlassPanel(
                                    shape = NitroCutShapeSmall,
                                    glowColor = NitroColors.RaceRed.copy(alpha = elimPulse),
                                    highlightAccent = urgent
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            EliminationIcon(modifier = Modifier.size(13.dp), tint = NitroColors.RaceRed)
                            Text(
                                text = "${hudState.eliminationCountdownSec}s",
                                style = NitroTypography.NumericMedium.copy(
                                    fontSize = 13.sp,
                                    color = if (urgent) NitroColors.RaceRed else NitroColors.NitroAmber
                                )
                            )
                        }
                    }

                    if (hudState.takedowns > 0) {
                        Row(
                            modifier = Modifier
                                .nitroGlassPanel(shape = NitroCutShapeSmall, glowColor = NitroColors.RaceRed)
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TakedownSkullIcon(modifier = Modifier.size(12.dp))
                            Text(
                                text = hudState.takedowns.toString(),
                                style = NitroTypography.CompactCode.copy(color = NitroColors.RaceRed)
                            )
                        }
                    }

                    if (hudState.isDrifting || hudState.driftMeters > 0) {
                        Row(
                            modifier = Modifier
                                .nitroGlassPanel(
                                    shape = NitroCutShapeSmall,
                                    glowColor = NitroColors.NitroAmber,
                                    highlightAccent = hudState.isDrifting
                                )
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            DriftTireIcon(modifier = Modifier.size(12.dp))
                            Text(
                                text = "${hudState.driftMeters}m",
                                style = NitroTypography.CompactCode.copy(color = NitroColors.NitroAmber)
                            )
                        }
                    }

                    if (hudState.pingMs >= 0) {
                        val pingColor = when {
                            hudState.pingMs < 70 -> NitroColors.Emerald
                            hudState.pingMs < 140 -> NitroColors.NitroAmber
                            else -> NitroColors.RaceRed
                        }
                        Row(
                            modifier = Modifier
                                .nitroGlassPanel(shape = NitroCutShapeSmall, glowColor = pingColor)
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            WifiSignalIcon(bars = if (hudState.pingMs < 110) 3 else 2, modifier = Modifier.size(12.dp), tint = pingColor)
                            Text(
                                text = "${hudState.pingMs}ms",
                                style = NitroTypography.MicroBadge.copy(color = pingColor)
                            )
                        }
                    }
                }
            }

            // Top-Center: Nitro Tri-Stage Bar
            NitroTriStageBar(
                nitroLevel = hudState.nitroLevel,
                nitroStage = hudState.nitroStage,
                inPerfectNitroZone = hudState.inPerfectNitroZone,
                modifier = Modifier
                    .width(210.dp)
                    .padding(top = 2.dp)
            )

            // Top-Right: Camera + Pause buttons & Live Track Minimap
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    NitroIconButton(
                        onClick = onPause,
                        contentDescription = "Pause race",
                        glowColor = NitroColors.NeonCyan,
                        modifier = Modifier.size(38.dp)
                    ) {
                        PauseIcon(modifier = Modifier.size(18.dp))
                    }
                    NitroIconButton(
                        onClick = onToggleCamera,
                        contentDescription = "Switch camera",
                        glowColor = NitroColors.GlassStroke,
                        modifier = Modifier.size(38.dp)
                    ) {
                        CameraIcon(modifier = Modifier.size(18.dp))
                    }
                }

                LiveTrackMinimap(
                    minimapPath = hudState.minimapPath,
                    minimapDots = hudState.minimapDots,
                    modifier = Modifier.size(width = 104.dp, height = 84.dp)
                )
            }
        }

        // -------------------------------------------------------------------
        // CENTER: Stunt Popups, Wrong-Way Alert, and 3-2-1-GO Countdown
        // -------------------------------------------------------------------
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 60.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(
                visible = hudState.isWrongWay,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut()
            ) {
                Row(
                    modifier = Modifier
                        .nitroGlassPanel(
                            shape = NitroCutShapeSmall,
                            glowColor = NitroColors.RaceRed.copy(alpha = wrongWayPulse),
                            highlightAccent = true,
                            strokeWidth = 2.dp
                        )
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WarningArrowIcon(modifier = Modifier.size(22.dp))
                    Text(
                        text = "↺",
                        style = NitroTypography.NumericLarge.copy(color = NitroColors.RaceRed)
                    )
                }
            }

            AnimatedContent(
                targetState = hudState.activePopup,
                transitionSpec = {
                    (fadeIn() + scaleIn(initialScale = 0.72f)) togetherWith (fadeOut() + scaleOut(targetScale = 1.15f))
                },
                label = "stuntPopupAnim"
            ) { popup ->
                if (popup != null) {
                    StuntPopupBadge(popup = popup)
                } else {
                    Spacer(modifier = Modifier.height(1.dp))
                }
            }
        }

        // Dramatic 3-2-1-GO Countdown Signal
        if (hudState.phase == RacePhase.COUNTDOWN || showGoFlash) {
            CountdownGantryOverlay(
                countdownNumber = if (showGoFlash) 0 else hudState.countdownNumber,
                isGo = showGoFlash || hudState.countdownNumber <= 0,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // -------------------------------------------------------------------
        // BOTTOM CONTROLS & RADIAL SPEEDOMETER (Multi-Pointer Independent Tracking)
        // -------------------------------------------------------------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            // Left Steering Control Zone
            Box(
                modifier = Modifier.width(214.dp),
                contentAlignment = Alignment.BottomStart
            ) {
                when (controlMode) {
                    ControlMode.TOUCH_STEER -> {
                        TouchSteerPadPair(
                            onTouchSteerChange = onTouchSteerChange
                        )
                    }
                    ControlMode.STEERING_WHEEL -> {
                        VirtualSteeringWheelPad(
                            onWheelSteerChange = onWheelSteerChange
                        )
                    }
                    ControlMode.TILT_GYRO -> {
                        TiltAngleIndicatorHud(
                            tiltNormalized = liveTiltNormalized
                        )
                    }
                }
            }

            // Bottom-Center: Radial Speedometer
            RadialSpeedometer(
                speedKmh = hudState.speedKmh,
                gear = hudState.gear,
                rpmNormalized = hudState.rpmNormalized,
                nitroStage = hudState.nitroStage,
                modifier = Modifier.size(width = 148.dp, height = 96.dp)
            )

            // Right Action Pedals Zone: Drift/Brake + Nitro/Shockwave + Optional Gas
            Row(
                modifier = Modifier.width(if (autoAccel) 214.dp else 258.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.Bottom
            ) {
                DriftBrakePedal(
                    onDriftBrakeChange = onDriftBrakeChange
                )

                NitroShockwaveTriggerButton(
                    nitroLevel = hudState.nitroLevel,
                    nitroStage = hudState.nitroStage,
                    inPerfectNitroZone = hudState.inPerfectNitroZone,
                    onNitroTap = onNitroTap
                )

                if (!autoAccel) {
                    GasPedalButton(
                        onGasChange = onGasChange
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Multi-Pointer Control Implementations
// ---------------------------------------------------------------------------

@Composable
private fun TouchSteerPadPair(
    onTouchSteerChange: (leftHeld: Boolean, rightHeld: Boolean) -> Unit
) {
    var leftHeld by remember { mutableStateOf(false) }
    var rightHeld by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(width = 204.dp, height = 86.dp)
            .pointerInput(Unit) {
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            var nextLeft = false
                            var nextRight = false
                            val splitX = (size.width.takeIf { it > 0 } ?: 200) * 0.5f
                            for (change in event.changes) {
                                if (change.pressed) {
                                    change.consume()
                                    if (change.position.x < splitX) {
                                        nextLeft = true
                                    } else {
                                        nextRight = true
                                    }
                                }
                            }
                            if (nextLeft != leftHeld || nextRight != rightHeld) {
                                leftHeld = nextLeft
                                rightHeld = nextRight
                                onTouchSteerChange(nextLeft, nextRight)
                            }
                        }
                    }
                } finally {
                    leftHeld = false
                    rightHeld = false
                    onTouchSteerChange(false, false)
                }
            }
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .nitroGlassPanel(
                        shape = NitroCutShapeMedium,
                        glowColor = if (leftHeld) NitroColors.NeonCyan else NitroColors.GlassStroke,
                        highlightAccent = leftHeld,
                        fillAlpha = if (leftHeld) 0.90f else 0.58f
                    ),
                contentAlignment = Alignment.Center
            ) {
                ChevronLeftIcon(
                    modifier = Modifier.size(34.dp),
                    tint = if (leftHeld) NitroColors.NeonCyan else NitroColors.PureWhite.copy(alpha = 0.85f)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .nitroGlassPanel(
                        shape = NitroCutShapeMedium,
                        glowColor = if (rightHeld) NitroColors.NeonCyan else NitroColors.GlassStroke,
                        highlightAccent = rightHeld,
                        fillAlpha = if (rightHeld) 0.90f else 0.58f
                    ),
                contentAlignment = Alignment.Center
            ) {
                ChevronRightIcon(
                    modifier = Modifier.size(34.dp),
                    tint = if (rightHeld) NitroColors.NeonCyan else NitroColors.PureWhite.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun VirtualSteeringWheelPad(
    onWheelSteerChange: (Float) -> Unit
) {
    var wheelSteer by remember { mutableFloatStateOf(0f) }
    var isHolding by remember { mutableStateOf(false) }
    val animatedSteer by animateFloatAsState(
        targetValue = wheelSteer,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "wheelAngle"
    )

    Box(
        modifier = Modifier
            .size(116.dp)
            .pointerInput(Unit) {
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val active = event.changes.firstOrNull { it.pressed }
                            if (active != null) {
                                active.consume()
                                val w = (size.width.takeIf { it > 0 } ?: 200).toFloat()
                                val cx = w * 0.5f
                                val normalized = ((active.position.x - cx) / (w * 0.42f)).coerceIn(-1f, 1f)
                                isHolding = true
                                wheelSteer = normalized
                                onWheelSteerChange(normalized)
                            } else {
                                if (isHolding || wheelSteer != 0f) {
                                    isHolding = false
                                    wheelSteer = 0f
                                    onWheelSteerChange(0f)
                                }
                            }
                        }
                    }
                } finally {
                    isHolding = false
                    wheelSteer = 0f
                    onWheelSteerChange(0f)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = min(size.width, size.height) * 0.44f
            val stroke = 9.dp.toPx()
            val accent = if (isHolding) NitroColors.NeonCyan else NitroColors.PureWhite.copy(alpha = 0.82f)
            drawCircle(
                color = NitroColors.CarbonGlassDeep.copy(alpha = 0.60f),
                radius = r,
                center = center
            )
            rotate(degrees = animatedSteer * 90f, pivot = center) {
                drawCircle(
                    color = accent,
                    radius = r,
                    center = center,
                    style = Stroke(width = stroke)
                )
                // Top red centering stripe
                drawLine(
                    color = NitroColors.RaceRed,
                    start = Offset(center.x, center.y - r - stroke * 0.35f),
                    end = Offset(center.x, center.y - r + stroke * 0.35f),
                    strokeWidth = 6.dp.toPx(),
                    cap = StrokeCap.Round
                )
                // 3 steering spokes
                drawLine(accent, Offset(center.x - r * 0.88f, center.y), Offset(center.x + r * 0.88f, center.y), strokeWidth = stroke * 0.72f)
                drawLine(accent, center, Offset(center.x, center.y + r * 0.88f), strokeWidth = stroke * 0.72f)
                drawCircle(NitroColors.NeonCyan, radius = 9.dp.toPx(), center = center)
            }
        }
    }
}

@Composable
private fun TiltAngleIndicatorHud(
    tiltNormalized: Float
) {
    val clamped = tiltNormalized.coerceIn(-1f, 1f)
    Box(
        modifier = Modifier
            .size(width = 140.dp, height = 66.dp)
            .nitroGlassPanel(
                shape = NitroCutShapeMedium,
                glowColor = NitroColors.NeonCyan,
                fillAlpha = 0.62f
            )
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cy = h * 0.65f
            // Horizon baseline
            drawLine(
                color = Color(0x45FFFFFF),
                start = Offset(w * 0.10f, cy),
                end = Offset(w * 0.90f, cy),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
            // Center notch
            drawLine(
                color = NitroColors.PureWhite.copy(alpha = 0.6f),
                start = Offset(w * 0.50f, cy - 6.dp.toPx()),
                end = Offset(w * 0.50f, cy + 6.dp.toPx()),
                strokeWidth = 2.dp.toPx()
            )
            // Tilting bar + live indicator dot
            rotate(degrees = clamped * 28f, pivot = Offset(w * 0.50f, cy)) {
                drawLine(
                    color = NitroColors.NeonCyan,
                    start = Offset(w * 0.22f, cy),
                    end = Offset(w * 0.78f, cy),
                    strokeWidth = 4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            val dotX = w * (0.50f + clamped * 0.36f)
            drawCircle(
                color = if (kotlin.math.abs(clamped) > 0.15f) NitroColors.NitroAmber else NitroColors.NeonCyan,
                radius = 5.dp.toPx(),
                center = Offset(dotX, h * 0.25f)
            )
        }
    }
}

@Composable
private fun DriftBrakePedal(
    onDriftBrakeChange: (Boolean) -> Unit
) {
    var held by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(width = 82.dp, height = 78.dp)
            .nitroGlassPanel(
                shape = NitroCutShapeMedium,
                glowColor = if (held) NitroColors.RaceRed else NitroColors.NitroAmber,
                highlightAccent = held,
                fillAlpha = if (held) 0.92f else 0.66f
            )
            .pointerInput(Unit) {
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            var nowHeld = false
                            for (change in event.changes) {
                                if (change.pressed) {
                                    change.consume()
                                    nowHeld = true
                                }
                            }
                            if (nowHeld != held) {
                                held = nowHeld
                                onDriftBrakeChange(nowHeld)
                            }
                        }
                    }
                } finally {
                    held = false
                    onDriftBrakeChange(false)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        DriftTireIcon(
            modifier = Modifier.size(36.dp),
            tint = if (held) NitroColors.RaceRed else NitroColors.NitroAmber
        )
    }
}

@Composable
private fun NitroShockwaveTriggerButton(
    nitroLevel: Float,
    nitroStage: NitroStage,
    inPerfectNitroZone: Boolean,
    onNitroTap: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val shockwaveReady = nitroLevel >= 0.95f || nitroStage == NitroStage.SHOCKWAVE
    val animPulseScale = rememberPulseScale(0.95f, 1.07f, 450)
    val animPulseAlpha = rememberPulseAlpha(0.55f, 1f, 380)
    val pulseScale = if (shockwaveReady) animPulseScale else 1f
    val pulseAlpha = if (shockwaveReady || inPerfectNitroZone) animPulseAlpha else 1f

    val glowColor = when {
        shockwaveReady -> NitroColors.ShockwaveViolet.copy(alpha = pulseAlpha)
        inPerfectNitroZone -> NitroColors.NeonCyan.copy(alpha = pulseAlpha)
        nitroStage != NitroStage.NONE -> NitroColors.NitroAmber
        nitroLevel >= 0.15f -> NitroColors.NeonCyan
        else -> NitroColors.MutedSilver
    }

    Box(
        modifier = Modifier
            .size(92.dp)
            .scale(if (pressed) 0.91f else pulseScale)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(
                        glowColor.copy(alpha = if (shockwaveReady || pressed) 0.48f else 0.24f),
                        NitroColors.CarbonGlassDeep.copy(alpha = 0.88f)
                    )
                )
            )
            .border(
                width = if (shockwaveReady || inPerfectNitroZone) 2.5.dp else 1.5.dp,
                color = glowColor,
                shape = CircleShape
            )
            .pointerInput(Unit) {
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            var anyDown = false
                            for (change in event.changes) {
                                if (change.changedToDownIgnoreConsumed()) {
                                    change.consume()
                                    onNitroTap()
                                }
                                if (change.pressed) {
                                    change.consume()
                                    anyDown = true
                                }
                            }
                            pressed = anyDown
                        }
                    }
                } finally {
                    pressed = false
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (shockwaveReady) {
            ShockwaveBurstIcon(
                modifier = Modifier.size(44.dp),
                tint = NitroColors.ShockwaveViolet
            )
        } else {
            NitroFlameIcon(
                modifier = Modifier.size(42.dp),
                tint = if (nitroStage == NitroStage.PERFECT || inPerfectNitroZone) {
                    NitroColors.NeonCyan
                } else if (nitroLevel >= 0.15f) {
                    NitroColors.NitroAmber
                } else {
                    NitroColors.MutedSilver
                }
            )
        }
    }
}

@Composable
private fun GasPedalButton(
    onGasChange: (Boolean) -> Unit
) {
    var held by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(width = 62.dp, height = 90.dp)
            .nitroGlassPanel(
                shape = NitroCutShapeMedium,
                glowColor = if (held) NitroColors.Emerald else NitroColors.GlassStroke,
                highlightAccent = held,
                fillAlpha = if (held) 0.90f else 0.62f
            )
            .pointerInput(Unit) {
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            var nowHeld = false
                            for (change in event.changes) {
                                if (change.pressed) {
                                    change.consume()
                                    nowHeld = true
                                }
                            }
                            if (nowHeld != held) {
                                held = nowHeld
                                onGasChange(nowHeld)
                            }
                        }
                    }
                } finally {
                    held = false
                    onGasChange(false)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AutoAccelIcon(
            modifier = Modifier.size(30.dp),
            tint = if (held) NitroColors.Emerald else NitroColors.PureWhite.copy(alpha = 0.8f)
        )
    }
}

// ---------------------------------------------------------------------------
// Stunt Popups & Countdown Gantry
// ---------------------------------------------------------------------------

@Composable
private fun StuntPopupBadge(popup: StuntPopup) {
    val accent = when (popup.symbol) {
        StuntSymbol.SHOCKWAVE -> NitroColors.ShockwaveViolet
        StuntSymbol.PERFECT_NITRO -> NitroColors.NeonCyan
        StuntSymbol.BARREL_ROLL -> NitroColors.NeonCyan
        StuntSymbol.FLAT_SPIN -> NitroColors.NitroAmber
        StuntSymbol.TAKEDOWN -> NitroColors.RaceRed
        StuntSymbol.NEAR_MISS -> NitroColors.Emerald
        StuntSymbol.LAP_COMPLETE -> NitroColors.NeonCyan
        StuntSymbol.FINAL_LAP -> NitroColors.NitroAmber
        StuntSymbol.WRONG_WAY -> NitroColors.RaceRed
    }

    Row(
        modifier = Modifier
            .nitroGlassPanel(
                shape = NitroCutShapeSmall,
                glowColor = accent,
                highlightAccent = true,
                strokeWidth = 1.8.dp
            )
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (popup.symbol) {
            StuntSymbol.PERFECT_NITRO -> NitroFlameIcon(Modifier.size(22.dp), tint = accent)
            StuntSymbol.SHOCKWAVE -> ShockwaveBurstIcon(Modifier.size(24.dp), tint = accent)
            StuntSymbol.BARREL_ROLL, StuntSymbol.FLAT_SPIN -> Spin360Icon(Modifier.size(22.dp), tint = accent)
            StuntSymbol.TAKEDOWN -> TakedownSkullIcon(Modifier.size(22.dp), tint = accent)
            StuntSymbol.NEAR_MISS -> SpeedBoltIcon(Modifier.size(22.dp), tint = accent)
            StuntSymbol.LAP_COMPLETE, StuntSymbol.FINAL_LAP -> FlagCheckeredIcon(Modifier.size(22.dp), tint = accent)
            StuntSymbol.WRONG_WAY -> WarningArrowIcon(Modifier.size(22.dp), tint = accent)
        }
        val compactTag = when {
            popup.valueText.isNotEmpty() -> popup.valueText
            popup.symbol == StuntSymbol.BARREL_ROLL -> "360°"
            popup.symbol == StuntSymbol.FLAT_SPIN -> "360°"
            popup.symbol == StuntSymbol.TAKEDOWN -> "KO"
            popup.symbol == StuntSymbol.SHOCKWAVE -> "MAX"
            popup.symbol == StuntSymbol.PERFECT_NITRO -> "2X"
            else -> ""
        }
        if (compactTag.isNotEmpty()) {
            Text(
                text = compactTag,
                style = NitroTypography.NumericLarge.copy(color = accent)
            )
        }
    }
}

@Composable
private fun CountdownGantryOverlay(
    countdownNumber: Int,
    isGo: Boolean,
    modifier: Modifier = Modifier
) {
    val activeColor = when {
        isGo -> NitroColors.Emerald
        countdownNumber == 3 -> NitroColors.RaceRed
        countdownNumber == 2 -> NitroColors.NitroAmber
        else -> NitroColors.NeonCyan
    }

    AnimatedContent(
        targetState = if (isGo) 0 else countdownNumber,
        transitionSpec = {
            (scaleIn(initialScale = 1.65f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.6f) + fadeOut())
        },
        modifier = modifier,
        label = "countdownAnim"
    ) { count ->
        Column(
            modifier = Modifier
                .nitroGlassPanel(
                    shape = NitroCutShapeLarge,
                    glowColor = activeColor,
                    highlightAccent = true,
                    strokeWidth = 2.dp,
                    fillAlpha = 0.86f
                )
                .padding(horizontal = 28.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 4 Gantry Light Orbs
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val litCount = when {
                    count <= 0 -> 4
                    count == 1 -> 3
                    count == 2 -> 2
                    else -> 1
                }
                for (i in 1..4) {
                    val orbColor = when {
                        count <= 0 -> NitroColors.Emerald
                        i == 1 -> NitroColors.RaceRed
                        i <= 3 -> NitroColors.NitroAmber
                        else -> NitroColors.Emerald
                    }
                    val lit = i <= litCount
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (lit) orbColor else Color(0x28FFFFFF))
                            .border(1.dp, if (lit) NitroColors.PureWhite else Color(0x40FFFFFF), CircleShape)
                    )
                }
            }

            if (count <= 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SpeedBoltIcon(modifier = Modifier.size(34.dp), tint = NitroColors.Emerald)
                    Text(
                        text = "GO",
                        style = NitroTypography.SpeedHero.copy(
                            fontSize = 46.sp,
                            color = NitroColors.Emerald
                        )
                    )
                }
            } else {
                Text(
                    text = count.toString(),
                    style = NitroTypography.SpeedHero.copy(
                        fontSize = 54.sp,
                        color = activeColor
                    )
                )
            }
        }
    }
}
