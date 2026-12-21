package com.nitroapex.racing3d.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nitroapex.racing3d.core.ConnectionMode
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.RaceResult
import com.nitroapex.racing3d.core.SupercarCatalog
import com.nitroapex.racing3d.core.TrackCatalog
import kotlinx.coroutines.delay

@Composable
fun RaceResultOverlay(
    result: RaceResult,
    onReplay: () -> Unit,
    onNext: () -> Unit,
    onHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = TrackCatalog.get(result.trackId)
    val trackAccent = Color(track.biome.accentNeonArgb)
    val rankAccent = when (result.playerRank) {
        1 -> NitroColors.GoldStar
        2 -> NitroColors.NeonCyan
        3 -> NitroColors.NitroAmber
        else -> NitroColors.RaceRed
    }

    var revealedStars by remember(result) { mutableIntStateOf(0) }
    LaunchedEffect(result) {
        revealedStars = 0
        for (i in 1..result.starsEarned.coerceIn(0, 3)) {
            delay(210L)
            revealedStars = i
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(rankAccent.copy(alpha = 0.16f), NitroColors.DeepVoid.copy(alpha = 0.94f))
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Hero Row: Track Emblem + Animated 1-3 Stars + Rank # + New Record Spark
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .nitroGlassPanel(
                        shape = NitroCutShapeMedium,
                        glowColor = rankAccent,
                        highlightAccent = result.playerRank == 1,
                        fillAlpha = 0.88f
                    )
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: Rank + Track + Mode icon
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (result.playerRank == 1) {
                        TrophyIcon(modifier = Modifier.size(28.dp), tint = NitroColors.GoldStar)
                    }
                    Text(
                        text = "#${result.playerRank}/${result.totalRacers}",
                        style = NitroTypography.NumericLarge.copy(
                            fontSize = 24.sp,
                            color = rankAccent
                        )
                    )
                    TrackBiomeEmblem(
                        sceneryTheme = track.biome.sceneryTheme,
                        accentColor = trackAccent,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = track.code,
                        style = NitroTypography.NumericMedium.copy(color = trackAccent)
                    )
                    when (result.raceMode) {
                        RaceMode.CLASSIC -> FlagCheckeredIcon(Modifier.size(16.dp), NitroColors.NeonCyan)
                        RaceMode.TIME_ATTACK -> StopwatchIcon(Modifier.size(16.dp), NitroColors.NitroAmber)
                        RaceMode.ELIMINATION -> EliminationIcon(Modifier.size(16.dp), NitroColors.RaceRed)
                    }
                    if (result.isMultiplayer) {
                        if (result.connectionMode == ConnectionMode.ONLINE) {
                            OnlineGlobeIcon(modifier = Modifier.size(16.dp))
                        } else {
                            WifiSignalIcon(bars = 3, modifier = Modifier.size(16.dp), tint = NitroColors.NitroAmber)
                        }
                    }
                }

                // Center: Animated 1..3 Golden Stars
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (starIndex in 1..3) {
                        val lit = starIndex <= revealedStars
                        val starScale by animateFloatAsState(
                            targetValue = if (lit) 1.12f else 0.90f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "starPop$starIndex"
                        )
                        StarIcon(
                            filled = lit,
                            modifier = Modifier
                                .size(if (starIndex == 2) 34.dp else 28.dp)
                                .scale(starScale)
                        )
                    }
                }

                // Right: Total Time + Optional New Record Spark
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (result.isNewRecord) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(NitroColors.NitroAmber.copy(alpha = 0.24f))
                                .border(1.dp, NitroColors.NitroAmber, RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            SpeedBoltIcon(modifier = Modifier.size(12.dp), tint = NitroColors.NitroAmber)
                            Text(
                                text = "PB",
                                style = NitroTypography.MicroBadge.copy(color = NitroColors.NitroAmber)
                            )
                        }
                    }
                    Text(
                        text = formatRaceTime(result.totalTimeMs),
                        style = NitroTypography.NumericLarge.copy(color = NitroColors.PureWhite)
                    )
                }
            }

            // Middle Split: Compact Numeric Podium Rows (Left) & Stat Pills (Right)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Left: Compact Numeric Podium Rows
                LazyColumn(
                    modifier = Modifier
                        .weight(1.25f)
                        .fillMaxHeight()
                        .nitroGlassPanel(
                            shape = NitroCutShapeMedium,
                            glowColor = NitroColors.NeonCyan,
                            fillAlpha = 0.84f
                        )
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    items(result.standings) { row ->
                        val car = SupercarCatalog.get(row.carId)
                        val rowAccent = when {
                            row.isPlayer -> NitroColors.NeonCyan
                            row.rank == 1 -> NitroColors.GoldStar
                            else -> Color(0x33FFFFFF)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (row.isPlayer) NitroColors.NeonCyan.copy(alpha = 0.16f) else Color(0x1EFFFFFF)
                                )
                                .border(
                                    width = if (row.isPlayer) 1.4.dp else 0.8.dp,
                                    color = rowAccent,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "#${row.rank}",
                                    style = NitroTypography.NumericMedium.copy(
                                        color = if (row.rank == 1) NitroColors.GoldStar else if (row.isPlayer) NitroColors.NeonCyan else NitroColors.PureWhite
                                    ),
                                    modifier = Modifier.width(30.dp)
                                )
                                CarClassHexagon(carClass = car.carClass, size = 22.dp)
                                Text(
                                    text = car.shortCode,
                                    style = NitroTypography.CompactCode,
                                    modifier = Modifier.width(64.dp)
                                )
                                if (!row.isPlayer && !row.isRemoteHuman) {
                                    BotAiIcon(modifier = Modifier.size(14.dp), tint = NitroColors.MutedSilver)
                                } else {
                                    SinglePlayerIcon(
                                        modifier = Modifier.size(14.dp),
                                        tint = if (row.isPlayer) NitroColors.NeonCyan else NitroColors.NitroAmber
                                    )
                                }
                                Text(
                                    text = row.badge,
                                    style = NitroTypography.MicroBadge.copy(
                                        color = if (row.isPlayer) NitroColors.NeonCyan else NitroColors.MutedSilver
                                    )
                                )
                            }

                            if (row.eliminated) {
                                TakedownSkullIcon(modifier = Modifier.size(16.dp), tint = NitroColors.RaceRed)
                            } else {
                                Text(
                                    text = formatRaceTime(row.timeMs),
                                    style = NitroTypography.NumericMedium.copy(
                                        color = if (row.isPlayer) NitroColors.NeonCyan else NitroColors.PureWhite
                                    )
                                )
                            }
                        }
                    }
                }

                // Right: Numeric Stat Pills (Top Speed, Drift, Takedowns, Coins, Best Lap)
                Column(
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight()
                        .nitroGlassPanel(
                            shape = NitroCutShapeMedium,
                            glowColor = NitroColors.NitroAmber,
                            fillAlpha = 0.84f
                        )
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ResultStatPill(
                            value = result.topSpeedKmh.toString(),
                            accent = NitroColors.NeonCyan,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            SpeedBoltIcon(modifier = Modifier.size(22.dp), tint = NitroColors.NeonCyan)
                        }

                        ResultStatPill(
                            value = "${result.totalDriftMeters}m",
                            accent = NitroColors.NitroAmber,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            DriftTireIcon(modifier = Modifier.size(22.dp), tint = NitroColors.NitroAmber)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ResultStatPill(
                            value = result.takedowns.toString(),
                            accent = NitroColors.RaceRed,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            TakedownSkullIcon(modifier = Modifier.size(22.dp), tint = NitroColors.RaceRed)
                        }

                        ResultStatPill(
                            value = "+${formatIntegerGrouped(result.coinsEarned)}",
                            accent = NitroColors.GoldStar,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            CoinIcon(modifier = Modifier.size(22.dp), tint = NitroColors.GoldStar)
                        }
                    }

                    // Best Lap Pill
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .nitroGlassPanel(
                                shape = NitroCutShapeSmall,
                                glowColor = NitroColors.Emerald,
                                fillAlpha = 0.72f
                            )
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StopwatchIcon(modifier = Modifier.size(17.dp), tint = NitroColors.Emerald)
                        Text(
                            text = formatRaceTime(result.bestLapMs),
                            style = NitroTypography.NumericMedium.copy(color = NitroColors.Emerald)
                        )
                    }
                }
            }

            // Bottom Action Bar: Home, Replay, Next
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NitroIconButton(
                    onClick = onHome,
                    contentDescription = "Main menu",
                    glowColor = NitroColors.GlassStroke,
                    modifier = Modifier.size(width = 90.dp, height = 48.dp)
                ) {
                    HomeIcon(modifier = Modifier.size(24.dp))
                }

                NitroIconButton(
                    onClick = onReplay,
                    contentDescription = "Replay race",
                    glowColor = NitroColors.NitroAmber,
                    modifier = Modifier.size(width = 110.dp, height = 48.dp)
                ) {
                    RestartIcon(modifier = Modifier.size(24.dp), tint = NitroColors.NitroAmber)
                }

                NitroIconButton(
                    onClick = onNext,
                    contentDescription = "Next track",
                    glowColor = NitroColors.NeonCyan,
                    highlighted = true,
                    modifier = Modifier.size(width = 128.dp, height = 48.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PlayIcon(modifier = Modifier.size(22.dp), tint = NitroColors.NeonCyan)
                        ChevronRightIcon(modifier = Modifier.size(20.dp), tint = NitroColors.PureWhite)
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultStatPill(
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit
) {
    Row(
        modifier = modifier
            .nitroGlassPanel(
                shape = NitroCutShapeSmall,
                glowColor = accent,
                fillAlpha = 0.72f
            )
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Text(
            text = value,
            style = NitroTypography.NumericLarge.copy(
                fontSize = 18.sp,
                color = accent
            )
        )
    }
}
