package com.nitroapex.racing3d.core

import kotlin.math.cos
import kotlin.math.sin

object TrackCatalog {

    private fun estimateLoopLength(waypoints: List<TrackWaypoint>): Float {
        val n = waypoints.size
        val sub = 16
        var total = 0f
        var prev = waypoints[0].pos
        for (i in 0 until n) {
            val p0 = waypoints[(i - 1 + n) % n].pos
            val p1 = waypoints[i].pos
            val p2 = waypoints[(i + 1) % n].pos
            val p3 = waypoints[(i + 2) % n].pos
            for (s in 1..sub) {
                val pt = MathUtil.catmullRom(p0, p1, p2, p3, s / sub.toFloat())
                total += prev.distanceTo(pt)
                prev = pt
            }
        }
        return total
    }

    private fun buildClosedLoopWaypoints(
        count: Int,
        radiusX: Float,
        radiusZ: Float,
        shapeFn: (theta: Float) -> QuadData
    ): List<TrackWaypoint> {
        val list = ArrayList<TrackWaypoint>(count)
        for (i in 0 until count) {
            val theta = (i.toFloat() / count.toFloat()) * MathUtil.TWO_PI_F
            val q = shapeFn(theta)
            val rx = radiusX * q.radialScale
            val rz = radiusZ * q.radialScale
            // Flatten start/finish straight around theta=0..0.35 so the 6-car grid is crisp & straight
            val x = rx * sin(theta)
            val z = -rz * cos(theta)
            list.add(TrackWaypoint(Vec3(x, q.y, z), bankRad = q.bankRad, halfWidth = q.halfWidth))
        }
        return list
    }

    private data class QuadData(
        val radialScale: Float,
        val y: Float,
        val bankRad: Float,
        val halfWidth: Float
    )

    private fun makeRamps(len: Float, specs: List<Triple<Float, Float, RampType>>): List<RampSpec> =
        specs.mapIndexed { idx, (frac, lat, type) ->
            RampSpec(
                distanceS = len * frac,
                lateralOffset = lat,
                halfWidth = if (type == RampType.BARREL_ROLL) 2.9f else 4.2f,
                length = if (type == RampType.BARREL_ROLL) 18f else 22f,
                height = if (type == RampType.BARREL_ROLL) 2.9f else 2.5f,
                type = type
            )
        }

    private fun makeBoosts(len: Float, specs: List<Pair<Float, Float>>): List<BoostPadSpec> =
        specs.map { (frac, lat) ->
            BoostPadSpec(distanceS = len * frac, lateralOffset = lat, width = 4.6f, length = 12f)
        }

    private fun makeBottles(len: Float, count: Int): List<NitroBottleSpec> =
        (0 until count).map { idx ->
            val frac = 0.055f + (idx.toFloat() / count.toFloat()) * 0.90f
            val lane = when (idx % 4) {
                0 -> -4.5f
                1 -> 4.5f
                2 -> 0f
                else -> -2.8f
            }
            NitroBottleSpec(
                id = idx + 1,
                distanceS = len * frac,
                lateralOffset = lane,
                isGold = idx % 3 == 2
            )
        }

    val allTracks: List<TrackSpec> by lazy {
        listOf(
            buildTokyoNeon(),
            buildNevadaCanyon(),
            buildAlpineSummit(),
            buildMiamiCoast(),
            buildIcelandVolcano(),
            buildMonacoHarbor()
        )
    }

    private val byId: Map<TrackId, TrackSpec> by lazy { allTracks.associateBy { it.id } }

    fun get(id: TrackId): TrackSpec = byId.getValue(id)

    private fun buildTokyoNeon(): TrackSpec {
        val wp = buildClosedLoopWaypoints(24, 340f, 240f) { t ->
            val chicane = 1f + 0.14f * cos(2f * t) + 0.09f * sin(3f * t)
            val elev = 4f + 12f * sin(t) + 5f * sin(3f * t)
            val bank = 0.09f * sin(2f * t)
            QuadData(chicane, elev, bank, 11.2f)
        }
        val len = estimateLoopLength(wp)
        return TrackSpec(
            id = TrackId.TOKYO_NEON,
            code = "TYO",
            displayName = "Tokyo Neon",
            defaultLaps = 2,
            difficulty = 2,
            waypoints = wp,
            ramps = makeRamps(
                len,
                listOf(
                    Triple(0.14f, -3.5f, RampType.BARREL_ROLL),
                    Triple(0.37f, 0f, RampType.FLAT_JUMP),
                    Triple(0.62f, 3.6f, RampType.BARREL_ROLL),
                    Triple(0.84f, 0f, RampType.FLAT_JUMP)
                )
            ),
            boostPads = makeBoosts(
                len,
                listOf(0.08f to 0f, 0.27f to -3f, 0.51f to 3f, 0.74f to 0f, 0.93f to -2f)
            ),
            nitroBottles = makeBottles(len, 14),
            biome = BiomeVisuals(
                skyZenithArgb = 0xFF040718.toInt(),
                skyHorizonArgb = 0xFF19123B.toInt(),
                sunDirection = Vec3(-0.4f, 0.45f, -0.78f).normalized(),
                sunColorArgb = 0xFF7AE7FF.toInt(),
                asphaltTintArgb = 0xFF181E2B.toInt(),
                asphaltWetness = 0.78f,
                fogColorArgb = 0xFF131336.toInt(),
                fogDensity = 0.0020f,
                accentNeonArgb = 0xFF00F0FF.toInt(),
                weather = WeatherType.NEON_RAIN,
                sceneryTheme = SceneryTheme.TOKYO_CYBER
            )
        )
    }

    private fun buildNevadaCanyon(): TrackSpec {
        val wp = buildClosedLoopWaypoints(22, 390f, 270f) { t ->
            val scale = 1f + 0.18f * sin(2f * t) - 0.10f * cos(4f * t)
            val elev = 10f + 16f * cos(t) + 7f * sin(2f * t)
            val bank = 0.11f * cos(3f * t)
            QuadData(scale, elev, bank, 11.8f)
        }
        val len = estimateLoopLength(wp)
        return TrackSpec(
            id = TrackId.NEVADA_CANYON,
            code = "NVD",
            displayName = "Nevada Canyon",
            defaultLaps = 2,
            difficulty = 2,
            waypoints = wp,
            ramps = makeRamps(
                len,
                listOf(
                    Triple(0.16f, 0f, RampType.FLAT_JUMP),
                    Triple(0.39f, -4.0f, RampType.BARREL_ROLL),
                    Triple(0.64f, 0f, RampType.FLAT_JUMP),
                    Triple(0.86f, 3.8f, RampType.BARREL_ROLL)
                )
            ),
            boostPads = makeBoosts(
                len,
                listOf(0.09f to 2.5f, 0.30f to 0f, 0.54f to -3f, 0.77f to 0f, 0.94f to 2f)
            ),
            nitroBottles = makeBottles(len, 14),
            biome = BiomeVisuals(
                skyZenithArgb = 0xFF28194D.toInt(),
                skyHorizonArgb = 0xFFFF8C42.toInt(),
                sunDirection = Vec3(0.65f, 0.25f, -0.71f).normalized(),
                sunColorArgb = 0xFFFFB26B.toInt(),
                asphaltTintArgb = 0xFF332926.toInt(),
                asphaltWetness = 0.14f,
                fogColorArgb = 0xFFD97248.toInt(),
                fogDensity = 0.0014f,
                accentNeonArgb = 0xFFFF9E00.toInt(),
                weather = WeatherType.DUST,
                sceneryTheme = SceneryTheme.NEVADA_MESA
            )
        )
    }

    private fun buildAlpineSummit(): TrackSpec {
        val wp = buildClosedLoopWaypoints(26, 360f, 290f) { t ->
            val scale = 1f + 0.16f * cos(3f * t) + 0.08f * sin(5f * t)
            val elev = 18f + 24f * sin(t - 0.4f) + 6f * cos(3f * t)
            val bank = 0.12f * sin(3f * t)
            QuadData(scale, elev, bank, 10.8f)
        }
        val len = estimateLoopLength(wp)
        return TrackSpec(
            id = TrackId.ALPINE_SUMMIT,
            code = "ALP",
            displayName = "Alpine Summit",
            defaultLaps = 2,
            difficulty = 3,
            waypoints = wp,
            ramps = makeRamps(
                len,
                listOf(
                    Triple(0.18f, 3.4f, RampType.BARREL_ROLL),
                    Triple(0.42f, 0f, RampType.FLAT_JUMP),
                    Triple(0.67f, -3.5f, RampType.BARREL_ROLL),
                    Triple(0.88f, 0f, RampType.FLAT_JUMP)
                )
            ),
            boostPads = makeBoosts(
                len,
                listOf(0.07f to 0f, 0.29f to 3.2f, 0.53f to 0f, 0.78f to -2.8f)
            ),
            nitroBottles = makeBottles(len, 15),
            biome = BiomeVisuals(
                skyZenithArgb = 0xFF1958B5.toInt(),
                skyHorizonArgb = 0xFFB8E2FF.toInt(),
                sunDirection = Vec3(-0.35f, 0.65f, 0.67f).normalized(),
                sunColorArgb = 0xFFFFFFFF.toInt(),
                asphaltTintArgb = 0xFF283142.toInt(),
                asphaltWetness = 0.52f,
                fogColorArgb = 0xFFB6D8F2.toInt(),
                fogDensity = 0.0013f,
                accentNeonArgb = 0xFF00F0FF.toInt(),
                weather = WeatherType.SNOW,
                sceneryTheme = SceneryTheme.ALPINE_PEAKS
            )
        )
    }

    private fun buildMiamiCoast(): TrackSpec {
        val wp = buildClosedLoopWaypoints(22, 410f, 235f) { t ->
            val scale = 1f + 0.13f * cos(2f * t) - 0.07f * sin(4f * t)
            val elev = 3.5f + 9f * maxOf(0f, sin(t)) + 2.5f * cos(2f * t)
            val bank = 0.08f * sin(2f * t)
            QuadData(scale, elev, bank, 12.2f)
        }
        val len = estimateLoopLength(wp)
        return TrackSpec(
            id = TrackId.MIAMI_COAST,
            code = "MIA",
            displayName = "Miami Coast",
            defaultLaps = 2,
            difficulty = 1,
            waypoints = wp,
            ramps = makeRamps(
                len,
                listOf(
                    Triple(0.15f, 0f, RampType.FLAT_JUMP),
                    Triple(0.38f, 4.0f, RampType.BARREL_ROLL),
                    Triple(0.61f, 0f, RampType.FLAT_JUMP),
                    Triple(0.83f, -3.8f, RampType.BARREL_ROLL)
                )
            ),
            boostPads = makeBoosts(
                len,
                listOf(0.08f to -2.5f, 0.28f to 0f, 0.49f to 3f, 0.72f to 0f, 0.92f to 2.5f)
            ),
            nitroBottles = makeBottles(len, 14),
            biome = BiomeVisuals(
                skyZenithArgb = 0xFF1F2B7B.toInt(),
                skyHorizonArgb = 0xFFFF6E91.toInt(),
                sunDirection = Vec3(0.55f, 0.28f, 0.79f).normalized(),
                sunColorArgb = 0xFFFFC57A.toInt(),
                asphaltTintArgb = 0xFF262A38.toInt(),
                asphaltWetness = 0.32f,
                fogColorArgb = 0xFFCC648B.toInt(),
                fogDensity = 0.0012f,
                accentNeonArgb = 0xFFFF2EAA.toInt(),
                weather = WeatherType.NONE,
                sceneryTheme = SceneryTheme.MIAMI_PALMS
            )
        )
    }

    private fun buildIcelandVolcano(): TrackSpec {
        val wp = buildClosedLoopWaypoints(24, 375f, 295f) { t ->
            val scale = 1f + 0.17f * sin(3f * t) + 0.09f * cos(2f * t)
            val elev = 12f + 15f * cos(2f * t) + 7f * sin(3f * t)
            val bank = 0.13f * cos(3f * t)
            QuadData(scale, elev, bank, 11.0f)
        }
        val len = estimateLoopLength(wp)
        return TrackSpec(
            id = TrackId.ICELAND_VOLCANO,
            code = "ISL",
            displayName = "Iceland Caldera",
            defaultLaps = 2,
            difficulty = 4,
            waypoints = wp,
            ramps = makeRamps(
                len,
                listOf(
                    Triple(0.13f, -3.5f, RampType.BARREL_ROLL),
                    Triple(0.35f, 0f, RampType.FLAT_JUMP),
                    Triple(0.58f, 3.5f, RampType.BARREL_ROLL),
                    Triple(0.80f, 0f, RampType.FLAT_JUMP)
                )
            ),
            boostPads = makeBoosts(
                len,
                listOf(0.06f to 0f, 0.26f to 3f, 0.48f to -3f, 0.70f to 0f, 0.91f to 0f)
            ),
            nitroBottles = makeBottles(len, 16),
            biome = BiomeVisuals(
                skyZenithArgb = 0xFF140C1C.toInt(),
                skyHorizonArgb = 0xFF702418.toInt(),
                sunDirection = Vec3(-0.6f, 0.35f, -0.71f).normalized(),
                sunColorArgb = 0xFFFF6D3B.toInt(),
                asphaltTintArgb = 0xFF1D1A20.toInt(),
                asphaltWetness = 0.45f,
                fogColorArgb = 0xFF4B1F1B.toInt(),
                fogDensity = 0.0019f,
                accentNeonArgb = 0xFFFF5500.toInt(),
                weather = WeatherType.EMBERS,
                sceneryTheme = SceneryTheme.ICELAND_LAVA
            )
        )
    }

    private fun buildMonacoHarbor(): TrackSpec {
        val wp = buildClosedLoopWaypoints(26, 330f, 255f) { t ->
            val scale = 1f + 0.15f * cos(4f * t) + 0.10f * sin(2f * t)
            val elev = 5f + 13f * sin(t) + 4f * cos(3f * t)
            val bank = 0.10f * sin(4f * t)
            QuadData(scale, elev, bank, 10.4f)
        }
        val len = estimateLoopLength(wp)
        return TrackSpec(
            id = TrackId.MONACO_HARBOR,
            code = "MCO",
            displayName = "Monaco Riviera",
            defaultLaps = 3,
            difficulty = 3,
            waypoints = wp,
            ramps = makeRamps(
                len,
                listOf(
                    Triple(0.19f, 0f, RampType.FLAT_JUMP),
                    Triple(0.45f, -3.2f, RampType.BARREL_ROLL),
                    Triple(0.72f, 3.2f, RampType.BARREL_ROLL)
                )
            ),
            boostPads = makeBoosts(
                len,
                listOf(0.08f to 0f, 0.31f to -2.5f, 0.58f to 2.5f, 0.85f to 0f)
            ),
            nitroBottles = makeBottles(len, 14),
            biome = BiomeVisuals(
                skyZenithArgb = 0xFF172755.toInt(),
                skyHorizonArgb = 0xFFEC9B7A.toInt(),
                sunDirection = Vec3(0.4f, 0.42f, -0.81f).normalized(),
                sunColorArgb = 0xFFFFD8A8.toInt(),
                asphaltTintArgb = 0xFF232732.toInt(),
                asphaltWetness = 0.40f,
                fogColorArgb = 0xFF6B5B7B.toInt(),
                fogDensity = 0.0014f,
                accentNeonArgb = 0xFFFFD000.toInt(),
                weather = WeatherType.NONE,
                sceneryTheme = SceneryTheme.MONACO_MARINA
            )
        )
    }
}
