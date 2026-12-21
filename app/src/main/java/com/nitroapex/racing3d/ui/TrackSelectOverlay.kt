package com.nitroapex.racing3d.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nitroapex.racing3d.core.ConnectionMode
import com.nitroapex.racing3d.core.LeaderboardEntry
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.SupercarCatalog
import com.nitroapex.racing3d.core.SupercarSpec
import com.nitroapex.racing3d.core.TrackCatalog
import com.nitroapex.racing3d.core.TrackId
import com.nitroapex.racing3d.core.TrackSpec

@Composable
fun TrackSelectOverlay(
    selectedTrackId: TrackId,
    selectedRaceMode: RaceMode,
    selectedCarSpec: SupercarSpec,
    trackStars: Map<TrackId, Int>,
    bestTimesMs: Map<TrackId, Long>,
    connectionMode: ConnectionMode,
    leaderboardEntries: List<LeaderboardEntry>,
    leaderboardLoading: Boolean,
    onSelectTrack: (TrackId) -> Unit,
    onSelectRaceMode: (RaceMode) -> Unit,
    onOpenLeaderboard: (TrackId) -> Unit,
    onLaunchRace: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    completedMissions: Int = 0
) {
    var showLeaderboardModal by remember { mutableStateOf(false) }
    val tracks = TrackCatalog.allTracks
    val selectedTrack = TrackCatalog.get(selectedTrackId)
    val selectedAccent = Color(selectedTrack.biome.accentNeonArgb)
    val launchPulse = rememberPulseAlpha(0.65f, 1f, 850)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(
                        selectedAccent.copy(alpha = 0.14f),
                        NitroColors.DeepVoid.copy(alpha = 0.94f)
                    )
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
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                                glowColor = selectedAccent,
                                fillAlpha = 0.85f
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TrackMapIcon(modifier = Modifier.size(18.dp), tint = selectedAccent)
                        Text(
                            text = selectedTrack.code,
                            style = NitroTypography.NumericMedium.copy(color = selectedAccent)
                        )
                        val best = bestTimesMs[selectedTrackId] ?: 0L
                        if (best > 0L) {
                            StopwatchIcon(modifier = Modifier.size(14.dp), tint = NitroColors.NitroAmber)
                            Text(
                                text = formatRaceTime(best),
                                style = NitroTypography.CompactCode.copy(color = NitroColors.NitroAmber)
                            )
                        }
                    }
                }

                // Active Car + Career Stars/Missions Chip
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .nitroGlassPanel(
                                shape = NitroCutShapeSmall,
                                glowColor = NitroColors.GoldStar,
                                fillAlpha = 0.85f
                            )
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        StarIcon(filled = true, modifier = Modifier.size(14.dp))
                        Text(
                            text = "${trackStars.values.sum()}/18",
                            style = NitroTypography.CompactCode.copy(color = NitroColors.GoldStar)
                        )
                        FlagCheckeredIcon(modifier = Modifier.size(14.dp), tint = NitroColors.NeonCyan)
                        Text(
                            text = "$completedMissions",
                            style = NitroTypography.CompactCode.copy(color = NitroColors.NeonCyan)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .nitroGlassPanel(
                                shape = NitroCutShapeSmall,
                                glowColor = Color(selectedCarSpec.carClass.accentArgb),
                                fillAlpha = 0.85f
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CarClassHexagon(carClass = selectedCarSpec.carClass, size = 24.dp)
                        Text(
                            text = selectedCarSpec.shortCode,
                            style = NitroTypography.CompactCode
                        )
                    }
                }
            }

            // 6 Track Cards in responsive 2x3 grid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val topRow = tracks.take(3)
                val bottomRow = tracks.drop(3).take(3)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    topRow.forEach { track ->
                        TrackCard(
                            track = track,
                            selected = track.id == selectedTrackId,
                            stars = trackStars[track.id] ?: 0,
                            bestTimeMs = bestTimesMs[track.id] ?: 0L,
                            onClick = { onSelectTrack(track.id) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    bottomRow.forEach { track ->
                        TrackCard(
                            track = track,
                            selected = track.id == selectedTrackId,
                            stars = trackStars[track.id] ?: 0,
                            bestTimeMs = bestTimesMs[track.id] ?: 0L,
                            onClick = { onSelectTrack(track.id) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }

            // Bottom Control Bar: 3-Symbol RaceMode Switcher + Trophy + Big Launch Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Race Mode 3-Symbol Switcher
                Row(
                    modifier = Modifier
                        .nitroGlassPanel(
                            shape = NitroCutShapeMedium,
                            glowColor = NitroColors.NeonCyan,
                            fillAlpha = 0.84f
                        )
                        .padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RaceModePill(
                        selected = selectedRaceMode == RaceMode.CLASSIC,
                        accent = NitroColors.NeonCyan,
                        contentDescription = "Classic mode",
                        onClick = { onSelectRaceMode(RaceMode.CLASSIC) }
                    ) {
                        FlagCheckeredIcon(
                            modifier = Modifier.size(22.dp),
                            tint = if (selectedRaceMode == RaceMode.CLASSIC) NitroColors.NeonCyan else NitroColors.MutedSilver
                        )
                    }
                    RaceModePill(
                        selected = selectedRaceMode == RaceMode.TIME_ATTACK,
                        accent = NitroColors.NitroAmber,
                        contentDescription = "Time Attack mode",
                        onClick = { onSelectRaceMode(RaceMode.TIME_ATTACK) }
                    ) {
                        StopwatchIcon(
                            modifier = Modifier.size(22.dp),
                            tint = if (selectedRaceMode == RaceMode.TIME_ATTACK) NitroColors.NitroAmber else NitroColors.MutedSilver
                        )
                    }
                    RaceModePill(
                        selected = selectedRaceMode == RaceMode.ELIMINATION,
                        accent = NitroColors.RaceRed,
                        contentDescription = "Elimination mode",
                        onClick = { onSelectRaceMode(RaceMode.ELIMINATION) }
                    ) {
                        EliminationIcon(
                            modifier = Modifier.size(22.dp),
                            tint = if (selectedRaceMode == RaceMode.ELIMINATION) NitroColors.RaceRed else NitroColors.MutedSilver
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Online Leaderboard Trophy Button
                    if (connectionMode == ConnectionMode.ONLINE) {
                        NitroIconButton(
                            onClick = {
                                onOpenLeaderboard(selectedTrackId)
                                showLeaderboardModal = true
                            },
                            contentDescription = "Leaderboard",
                            glowColor = NitroColors.GoldStar,
                            highlighted = true,
                            modifier = Modifier.size(54.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                TrophyIcon(modifier = Modifier.size(24.dp), tint = NitroColors.GoldStar)
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(NitroColors.Emerald)
                                )
                            }
                        }
                    }

                    // Big Glowing Launch Button
                    NitroIconButton(
                        onClick = onLaunchRace,
                        contentDescription = "Start race",
                        glowColor = selectedAccent.copy(alpha = launchPulse),
                        highlighted = true,
                        shape = NitroCutShapeMedium,
                        modifier = Modifier
                            .width(126.dp)
                            .height(54.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PlayIcon(modifier = Modifier.size(26.dp), tint = selectedAccent)
                            FlagCheckeredIcon(modifier = Modifier.size(20.dp), tint = NitroColors.PureWhite)
                        }
                    }
                }
            }
        }

        // Compact Online Leaderboard Modal
        if (showLeaderboardModal) {
            LeaderboardModal(
                track = selectedTrack,
                entries = leaderboardEntries,
                loading = leaderboardLoading,
                onClose = { showLeaderboardModal = false }
            )
        }
    }
}

@Composable
private fun TrackCard(
    track: TrackSpec,
    selected: Boolean,
    stars: Int,
    bestTimeMs: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = Color(track.biome.accentNeonArgb)
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .semantics { contentDescription = "Track ${track.code}" }
            .nitroGlassPanel(
                shape = NitroCutShapeMedium,
                glowColor = if (selected) accent else NitroColors.GlassStrokeMuted,
                highlightAccent = selected,
                strokeWidth = if (selected) 2.dp else 1.dp,
                fillAlpha = if (selected) 0.90f else 0.72f
            )
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Header: Track Code + Difficulty Chevrons + Stars
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    TrackBiomeEmblem(
                        sceneryTheme = track.biome.sceneryTheme,
                        accentColor = accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = track.code,
                        style = NitroTypography.NumericMedium.copy(
                            color = if (selected) accent else NitroColors.PureWhite
                        )
                    )
                }

                // 1..3 Stars
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (s in 1..3) {
                        StarIcon(
                            filled = s <= stars,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            // Center: Mini-Spline Silhouette
            TrackSplineMiniPreview(
                waypoints = track.waypoints,
                accentColor = if (selected) accent else accent.copy(alpha = 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )

            // Footer: Difficulty Chevrons + Laps + Optional Best Time
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DifficultyChevrons(level = track.difficulty)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (bestTimeMs > 0L) {
                        Text(
                            text = formatRaceTime(bestTimeMs),
                            style = NitroTypography.MicroBadge.copy(color = NitroColors.NeonCyan)
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        FlagCheckeredIcon(modifier = Modifier.size(10.dp), tint = NitroColors.MutedSilver)
                        Text(
                            text = track.defaultLaps.toString(),
                            style = NitroTypography.MicroBadge.copy(color = NitroColors.MutedSilver)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DifficultyChevrons(level: Int) {
    val clamped = level.coerceIn(1, 4)
    val activeColor = when (clamped) {
        1 -> NitroColors.Emerald
        2 -> NitroColors.NeonCyan
        3 -> NitroColors.NitroAmber
        else -> NitroColors.RaceRed
    }
    Canvas(modifier = Modifier.size(width = 34.dp, height = 10.dp)) {
        val step = size.width / 4f
        val h = size.height
        for (i in 0 until 4) {
            val x = i * step + 1.dp.toPx()
            val p = Path().apply {
                moveTo(x, h * 0.15f)
                lineTo(x + step * 0.55f, h * 0.5f)
                lineTo(x, h * 0.85f)
            }
            drawPath(
                p,
                color = if (i < clamped) activeColor else Color(0x30FFFFFF),
                style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

@Composable
private fun RaceModePill(
    selected: Boolean,
    accent: Color,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .semantics { this.contentDescription = contentDescription }
            .size(width = 52.dp, height = 42.dp)
            .clip(NitroCutShapeSmall)
            .background(if (selected) accent.copy(alpha = 0.22f) else Color.Transparent)
            .border(
                width = if (selected) 1.5.dp else 0.8.dp,
                color = if (selected) accent else Color.Transparent,
                shape = NitroCutShapeSmall
            )
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun LeaderboardModal(
    track: TrackSpec,
    entries: List<LeaderboardEntry>,
    loading: Boolean,
    onClose: () -> Unit
) {
    val accent = Color(track.biome.accentNeonArgb)
    val backdropInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB803050C))
            .clickable(interactionSource = backdropInteraction, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        val cardInteraction = remember { MutableInteractionSource() }
        Column(
            modifier = Modifier
                .fillMaxWidth(0.68f)
                .fillMaxHeight(0.84f)
                .nitroGlassPanel(
                    shape = NitroCutShapeLarge,
                    glowColor = NitroColors.GoldStar,
                    fillAlpha = 0.94f
                )
                .clickable(interactionSource = cardInteraction, indication = null, onClick = {})
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TrophyIcon(modifier = Modifier.size(22.dp), tint = NitroColors.GoldStar)
                    TrackBiomeEmblem(
                        sceneryTheme = track.biome.sceneryTheme,
                        accentColor = accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = track.code,
                        style = NitroTypography.NumericLarge.copy(color = accent)
                    )
                    OnlineGlobeIcon(modifier = Modifier.size(16.dp))
                }

                NitroIconButton(
                    onClick = onClose,
                    contentDescription = "Close leaderboard",
                    glowColor = NitroColors.RaceRed,
                    modifier = Modifier.size(34.dp)
                ) {
                    CloseIcon(modifier = Modifier.size(16.dp), tint = NitroColors.RaceRed)
                }
            }

            if (loading) {
                val pulse = rememberPulseAlpha(0.3f, 1f, 600)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatusLedDot(NitroColors.NeonCyan, pulse = true, size = 12.dp)
                        StatusLedDot(NitroColors.GoldStar.copy(alpha = pulse), size = 12.dp)
                        StatusLedDot(NitroColors.NeonCyan, pulse = true, size = 12.dp)
                    }
                }
            } else if (entries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "--:--.-",
                        style = NitroTypography.NumericLarge.copy(color = NitroColors.MutedSilver)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    items(entries) { entry ->
                        val car = SupercarCatalog.get(entry.carId)
                        val rankColor = when (entry.rank) {
                            1 -> NitroColors.GoldStar
                            2 -> Color(0xFFD6E4FF)
                            3 -> NitroColors.NitroAmber
                            else -> NitroColors.MutedSilver
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (entry.rank <= 3) rankColor.copy(alpha = 0.12f) else Color(0x20FFFFFF)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (entry.rank <= 3) rankColor.copy(alpha = 0.4f) else Color(0x18FFFFFF),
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
                                    text = "#${entry.rank}",
                                    style = NitroTypography.NumericMedium.copy(color = rankColor),
                                    modifier = Modifier.width(34.dp)
                                )
                                CarClassHexagon(carClass = car.carClass, size = 22.dp)
                                Text(
                                    text = car.shortCode,
                                    style = NitroTypography.CompactCode.copy(color = NitroColors.PureWhite),
                                    modifier = Modifier.width(68.dp)
                                )
                                Text(
                                    text = entry.badge,
                                    style = NitroTypography.CompactCode.copy(color = NitroColors.NeonCyan)
                                )
                            }

                            Text(
                                text = formatRaceTime(entry.timeMs),
                                style = NitroTypography.NumericMedium.copy(color = rankColor)
                            )
                        }
                    }
                }
            }
        }
    }
}
