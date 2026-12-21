package com.nitroapex.racing3d.core

enum class SupercarId {
    NISSAN_GTR_NISMO,
    PORSCHE_911_GT3_RS,
    LAMBORGHINI_HURACAN,
    MCLAREN_P1_GTR,
    FERRARI_SF90,
    BUGATTI_CHIRON_SS,
    KOENIGSEGG_JESKO,
    ASTON_MARTIN_VALKYRIE
}

enum class CarClass(val badge: String, val accentArgb: Int) {
    D("D", 0xFF3FD0FF.toInt()),
    C("C", 0xFF2FE68D.toInt()),
    B("B", 0xFFFFB800.toInt()),
    A("A", 0xFFFF4D6D.toInt()),
    S("S", 0xFFE100FF.toInt())
}

enum class EngineType {
    V6_TT,
    FLAT_6,
    V8_HYBRID,
    V8_TT,
    V10,
    V12,
    W16
}

enum class TrackId {
    TOKYO_NEON,
    NEVADA_CANYON,
    ALPINE_SUMMIT,
    MIAMI_COAST,
    ICELAND_VOLCANO,
    MONACO_HARBOR
}

enum class RaceMode {
    CLASSIC,
    TIME_ATTACK,
    ELIMINATION
}

enum class ControlMode {
    TOUCH_STEER,
    TILT_GYRO,
    STEERING_WHEEL
}

enum class ConnectionMode {
    OFFLINE,
    ONLINE
}

enum class CameraMode {
    CHASE_CLOSE,
    CHASE_FAR,
    BUMPER
}

enum class GraphicsQuality {
    HIGH,
    ULTRA
}

enum class NitroStage {
    NONE,
    NORMAL,
    PERFECT,
    SHOCKWAVE
}

enum class WeatherType {
    NONE,
    NEON_RAIN,
    SNOW,
    DUST,
    EMBERS
}

enum class AppScreen {
    HOME,
    GARAGE,
    TRACK_SELECT,
    MULTIPLAYER_LOBBY,
    RACING,
    PAUSED,
    RESULTS
}

enum class RacePhase {
    COUNTDOWN,
    RACING,
    FINISHED
}

enum class StuntSymbol {
    PERFECT_NITRO,
    SHOCKWAVE,
    BARREL_ROLL,
    FLAT_SPIN,
    TAKEDOWN,
    NEAR_MISS,
    LAP_COMPLETE,
    FINAL_LAP,
    WRONG_WAY
}

data class StuntPopup(
    val symbol: StuntSymbol,
    val valueText: String = "",
    val id: Long = 0L
)

enum class SpoilerStyle {
    LOW_GT,
    SWAN_NECK,
    FORGED_WING,
    ACTIVE_PISTON,
    TWIN_FIN_HYPER,
    VENTURI_BLADE
}

enum class TaillightStyle {
    QUAD_RINGS,
    LIGHT_BAR,
    Y_BLADE,
    BOOMERANG_LED,
    TWIN_SQUARES,
    FULL_BLADE
}

enum class CosmeticTier(val requiredAdSeconds: Int) {
    FREE(0),
    STANDARD_30S(30),
    PREMIUM_60S(60)
}

enum class CosmeticCategory {
    PAINT,
    WHEELS,
    DIFFUSER,
    LIGHTS
}

enum class WheelStyle(val tier: CosmeticTier, val shortCode: String) {
    TWIN_5_SPOKE(CosmeticTier.FREE, "W1"),
    TURBINE_AERO(CosmeticTier.STANDARD_30S, "W2"),
    FORGED_GOLD_MESH(CosmeticTier.STANDARD_30S, "W3"),
    NEON_RING_CARBON(CosmeticTier.PREMIUM_60S, "W4")
}

enum class DiffuserStyle(val tier: CosmeticTier, val shortCode: String) {
    STOCK_AERO(CosmeticTier.FREE, "D1"),
    STREET_DIFFUSER(CosmeticTier.STANDARD_30S, "D2"),
    GT3_CARBON_DIFFUSER(CosmeticTier.STANDARD_30S, "D3"),
    HYPER_PLASMA_DIFFUSER(CosmeticTier.PREMIUM_60S, "D4")
}

enum class LightKitStyle(
    val tier: CosmeticTier,
    val shortCode: String,
    val headlightArgb: Int,
    val underglowArgb: Int
) {
    XENON_WHITE(CosmeticTier.FREE, "L1", 0xFFF5FAFF.toInt(), 0xFF00F0FF.toInt()),
    CYBER_CYAN(CosmeticTier.STANDARD_30S, "L2", 0xFF00F0FF.toInt(), 0xFF00F0FF.toInt()),
    SOLAR_GOLD(CosmeticTier.STANDARD_30S, "L3", 0xFFFFD000.toInt(), 0xFFFFAA00.toInt()),
    DEMON_CRIMSON(CosmeticTier.PREMIUM_60S, "L4", 0xFFFF244C.toInt(), 0xFFFF006E.toInt()),
    HYPER_VIOLET(CosmeticTier.PREMIUM_60S, "L5", 0xFFE100FF.toInt(), 0xFFE100FF.toInt())
}

data class SupercarVisualParams(
    val bodyLength: Float,
    val bodyWidth: Float,
    val bodyHeight: Float,
    val wheelbase: Float,
    val trackWidth: Float,
    val wheelRadius: Float,
    val wheelWidth: Float,
    val noseSlope: Float,
    val cabinWidthRatio: Float,
    val cabinApexOffsetZ: Float,
    val spoilerStyle: SpoilerStyle,
    val taillightStyle: TaillightStyle,
    val dualExhaustSplit: Boolean = true,
    val quadCenterExhaust: Boolean = false
)

data class SupercarSpec(
    val id: SupercarId,
    val shortCode: String,
    val displayName: String,
    val carClass: CarClass,
    val topSpeedKmh: Float,
    val accelRating: Float,
    val handlingRating: Float,
    val nitroRating: Float,
    val massKg: Float,
    val downforceFactor: Float,
    val dragCoeff: Float,
    val gearRatios: FloatArray,
    val engineType: EngineType,
    val unlockPrice: Int,
    val defaultPaintArgb: Int,
    val defaultUnderglowArgb: Int,
    val visual: SupercarVisualParams
) {
    fun effectiveTopSpeedKmh(up: CarUpgradeState): Float =
        topSpeedKmh * (1f + up.speedLevel * 0.025f)

    fun effectiveAccel(up: CarUpgradeState): Float =
        accelRating * (1f + up.accelLevel * 0.04f)

    fun effectiveHandling(up: CarUpgradeState): Float =
        handlingRating * (1f + up.handlingLevel * 0.04f)

    fun effectiveNitro(up: CarUpgradeState): Float =
        nitroRating * (1f + up.nitroLevel * 0.05f)
}

data class CarUpgradeState(
    val speedLevel: Int = 0,
    val accelLevel: Int = 0,
    val handlingLevel: Int = 0,
    val nitroLevel: Int = 0
)

data class CarCustomization(
    val paintArgb: Int,
    val underglowArgb: Int,
    val wheelStyle: WheelStyle = WheelStyle.TWIN_5_SPOKE,
    val diffuserStyle: DiffuserStyle = DiffuserStyle.STOCK_AERO,
    val lightKitStyle: LightKitStyle = LightKitStyle.XENON_WHITE
)

data class TrackWaypoint(
    val pos: Vec3,
    val bankRad: Float = 0f,
    val halfWidth: Float = 10.5f
)

enum class RampType {
    BARREL_ROLL,
    FLAT_JUMP
}

data class RampSpec(
    val distanceS: Float,
    val lateralOffset: Float,
    val halfWidth: Float,
    val length: Float,
    val height: Float,
    val type: RampType
)

data class BoostPadSpec(
    val distanceS: Float,
    val lateralOffset: Float,
    val width: Float = 4.2f,
    val length: Float = 11f
)

data class NitroBottleSpec(
    val id: Int,
    val distanceS: Float,
    val lateralOffset: Float,
    val isGold: Boolean = false
)

enum class SceneryTheme {
    TOKYO_CYBER,
    NEVADA_MESA,
    ALPINE_PEAKS,
    MIAMI_PALMS,
    ICELAND_LAVA,
    MONACO_MARINA
}

data class BiomeVisuals(
    val skyZenithArgb: Int,
    val skyHorizonArgb: Int,
    val sunDirection: Vec3,
    val sunColorArgb: Int,
    val asphaltTintArgb: Int,
    val asphaltWetness: Float,
    val fogColorArgb: Int,
    val fogDensity: Float,
    val accentNeonArgb: Int,
    val weather: WeatherType,
    val sceneryTheme: SceneryTheme
)

data class TrackSpec(
    val id: TrackId,
    val code: String,
    val displayName: String,
    val defaultLaps: Int,
    val difficulty: Int,
    val waypoints: List<TrackWaypoint>,
    val ramps: List<RampSpec>,
    val boostPads: List<BoostPadSpec>,
    val nitroBottles: List<NitroBottleSpec>,
    val biome: BiomeVisuals
)

data class InputState(
    val steer: Float = 0f,
    val throttle: Float = 1f,
    val brakeOrDrift: Boolean = false,
    val nitroTapSeq: Int = 0,
    val shockwaveTriggerSeq: Int = 0,
    val cameraToggleSeq: Int = 0
)

data class RacerState(
    val id: String,
    val badge: String,
    val carId: SupercarId,
    val paintArgb: Int,
    val underglowArgb: Int,
    val isPlayer: Boolean,
    val isRemoteHuman: Boolean = false,
    val isGhost: Boolean = false,
    val isAi: Boolean = false,
    val position: Vec3 = Vec3.ZERO,
    val velocity: Vec3 = Vec3.ZERO,
    val forward: Vec3 = Vec3.FORWARD,
    val up: Vec3 = Vec3.UP,
    val speedKmh: Float = 0f,
    val steerAngleRad: Float = 0f,
    val wheelSpinRad: Float = 0f,
    val chassisPitchRad: Float = 0f,
    val chassisRollRad: Float = 0f,
    val barrelRollRad: Float = 0f,
    val flatSpinRad: Float = 0f,
    val spoilerDeploy: Float = 0f,
    val brakeLightIntensity: Float = 0f,
    val nitroLevel: Float = 0.45f,
    val nitroStage: NitroStage = NitroStage.NONE,
    val inPerfectNitroZone: Boolean = false,
    val isDrifting: Boolean = false,
    val driftAngleRad: Float = 0f,
    val isAirborne: Boolean = false,
    val isWrecked: Boolean = false,
    val isEliminated: Boolean = false,
    val rank: Int = 1,
    val lap: Int = 1,
    val splineDistanceS: Float = 0f,
    val totalProgressMeters: Float = 0f,
    val finishTimeMs: Long = 0L,
    val gear: Int = 1,
    val rpmNormalized: Float = 0.2f,
    val takedowns: Int = 0,
    val wheelStyle: WheelStyle = WheelStyle.TWIN_5_SPOKE,
    val diffuserStyle: DiffuserStyle = DiffuserStyle.STOCK_AERO,
    val lightKitStyle: LightKitStyle = LightKitStyle.XENON_WHITE
)

data class MinimapDot(
    val x: Float,
    val y: Float,
    val isPlayer: Boolean,
    val isRemoteHuman: Boolean,
    val isEliminated: Boolean = false
)

data class RaceHudState(
    val phase: RacePhase = RacePhase.COUNTDOWN,
    val countdownNumber: Int = 3,
    val speedKmh: Int = 0,
    val gear: Int = 1,
    val rpmNormalized: Float = 0f,
    val nitroLevel: Float = 0.5f,
    val nitroStage: NitroStage = NitroStage.NONE,
    val inPerfectNitroZone: Boolean = false,
    val rank: Int = 1,
    val totalRacers: Int = 6,
    val lap: Int = 1,
    val totalLaps: Int = 2,
    val raceTimeMs: Long = 0L,
    val eliminationCountdownSec: Int = 0,
    val driftMeters: Int = 0,
    val takedowns: Int = 0,
    val isDrifting: Boolean = false,
    val isWrongWay: Boolean = false,
    val activePopup: StuntPopup? = null,
    val minimapPath: List<Pair<Float, Float>> = emptyList(),
    val minimapDots: List<MinimapDot> = emptyList(),
    val pingMs: Int = -1
)

data class RacerResultRow(
    val rank: Int,
    val id: String,
    val badge: String,
    val carId: SupercarId,
    val isPlayer: Boolean,
    val isRemoteHuman: Boolean,
    val timeMs: Long,
    val eliminated: Boolean = false
)

data class RaceResult(
    val trackId: TrackId,
    val raceMode: RaceMode,
    val isMultiplayer: Boolean,
    val connectionMode: ConnectionMode,
    val playerRank: Int,
    val totalRacers: Int,
    val starsEarned: Int,
    val totalTimeMs: Long,
    val bestLapMs: Long,
    val topSpeedKmh: Int,
    val totalDriftMeters: Int,
    val takedowns: Int,
    val coinsEarned: Int,
    val isNewRecord: Boolean,
    val standings: List<RacerResultRow>
)

data class LobbyPlayer(
    val id: String,
    val badge: String,
    val carId: SupercarId,
    val paintArgb: Int,
    val underglowArgb: Int,
    val slotIndex: Int,
    val isHost: Boolean = false,
    val isReady: Boolean = false,
    val isLocal: Boolean = false,
    val isAi: Boolean = false
)

data class DiscoveredLanRoom(
    val roomId: String,
    val hostIp: String,
    val tcpPort: Int,
    val udpPort: Int,
    val trackId: TrackId,
    val raceMode: RaceMode,
    val playerCount: Int,
    val maxPlayers: Int = 6
)

data class LobbyState(
    val connectionMode: ConnectionMode = ConnectionMode.OFFLINE,
    val isConnected: Boolean = false,
    val isSearching: Boolean = false,
    val inRoom: Boolean = false,
    val roomCode: String = "",
    val isHost: Boolean = false,
    val trackId: TrackId = TrackId.TOKYO_NEON,
    val raceMode: RaceMode = RaceMode.CLASSIC,
    val fillWithAi: Boolean = true,
    val raceStartingCountdown: Int = -1,
    val raceStarted: Boolean = false,
    val players: List<LobbyPlayer> = emptyList(),
    val discoveredLanRooms: List<DiscoveredLanRoom> = emptyList(),
    val pingMs: Int = -1,
    val statusSymbolCode: String = "IDLE"
)

data class LeaderboardEntry(
    val rank: Int,
    val badge: String,
    val carId: SupercarId,
    val timeMs: Long
)

data class GhostFrame(
    val timeMs: Long,
    val x: Float,
    val y: Float,
    val z: Float,
    val fx: Float,
    val fy: Float,
    val fz: Float,
    val ux: Float,
    val uy: Float,
    val uz: Float
)

data class PlayerProfile(
    val playerId: String,
    val badge: String,
    val credits: Int,
    val selectedCarId: SupercarId,
    val selectedTrackId: TrackId,
    val selectedRaceMode: RaceMode,
    val unlockedCars: Set<SupercarId>,
    val upgrades: Map<SupercarId, CarUpgradeState>,
    val customizations: Map<SupercarId, CarCustomization>,
    val bestTimesMs: Map<TrackId, Long>,
    val trackStars: Map<TrackId, Int>,
    val controlMode: ControlMode,
    val autoAccel: Boolean,
    val tiltSensitivity: Float,
    val soundEnabled: Boolean,
    val graphicsQuality: GraphicsQuality,
    val connectionMode: ConnectionMode,
    val serverUrl: String,
    val unlockedCosmetics: Set<String> = CosmeticCatalog.defaultUnlockedIds,
    val completedMissions: Int = 0,
    val adsWatchedCount: Int = 0
)

data class AudioTelemetry(
    val engineType: EngineType = EngineType.V10,
    val rpmNormalized: Float = 0.2f,
    val throttle: Float = 0f,
    val speedKmh: Float = 0f,
    val isDrifting: Boolean = false,
    val nitroStage: NitroStage = NitroStage.NONE,
    val isAirborne: Boolean = false,
    val phase: RacePhase = RacePhase.COUNTDOWN,
    val countdownNumber: Int = 3,
    val collisionImpulse: Float = 0f,
    val takedownEventSeq: Int = 0
)

enum class ParticleBurstType {
    NITRO_IGNITE,
    SHOCKWAVE_BLAST,
    SPARKS,
    LANDING_DUST,
    TAKEDOWN_EXPLOSION
}

data class ParticleBurstEvent(
    val type: ParticleBurstType,
    val position: Vec3,
    val direction: Vec3 = Vec3.UP,
    val colorArgb: Int = 0xFF00F0FF.toInt(),
    val intensity: Float = 1f
)
