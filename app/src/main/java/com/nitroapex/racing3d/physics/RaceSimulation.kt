package com.nitroapex.racing3d.physics

import com.nitroapex.racing3d.core.AudioTelemetry
import com.nitroapex.racing3d.core.CarUpgradeState
import com.nitroapex.racing3d.core.ConnectionMode
import com.nitroapex.racing3d.core.DiffuserStyle
import com.nitroapex.racing3d.core.GhostFrame
import com.nitroapex.racing3d.core.InputState
import com.nitroapex.racing3d.core.LightKitStyle
import com.nitroapex.racing3d.core.LobbyPlayer
import com.nitroapex.racing3d.core.MathUtil
import com.nitroapex.racing3d.core.MinimapDot
import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.ParticleBurstEvent
import com.nitroapex.racing3d.core.ParticleBurstType
import com.nitroapex.racing3d.core.RaceHudState
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.RacePhase
import com.nitroapex.racing3d.core.RaceResult
import com.nitroapex.racing3d.core.RacerResultRow
import com.nitroapex.racing3d.core.RacerState
import com.nitroapex.racing3d.core.StuntPopup
import com.nitroapex.racing3d.core.StuntSymbol
import com.nitroapex.racing3d.core.SupercarCatalog
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.TrackSpec
import com.nitroapex.racing3d.core.Vec3
import com.nitroapex.racing3d.core.WheelStyle
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Full 6-slot race simulation orchestrating countdown, 120 Hz fixed-step physics,
 * OBB collisions & takedowns, AI drivers, ghost playback/recording, nitro bottles,
 * Classic / Time Attack / Elimination rules, HUD state, and audio telemetry.
 */
class RaceSimulation(
    val trackSpec: TrackSpec,
    val raceMode: RaceMode,
    val playerCarId: SupercarId,
    val playerUpgrades: CarUpgradeState,
    val playerPaintArgb: Int,
    val playerUnderglowArgb: Int,
    val playerBadge: String = "YOU",
    val isMultiplayer: Boolean = false,
    val lobbyPlayers: List<LobbyPlayer> = emptyList(),
    val ghostFrames: List<GhostFrame> = emptyList(),
    val playerWheelStyle: WheelStyle = WheelStyle.TWIN_5_SPOKE,
    val playerDiffuserStyle: DiffuserStyle = DiffuserStyle.STOCK_AERO,
    val playerLightKitStyle: LightKitStyle = LightKitStyle.XENON_WHITE
) {
    val spline = TrackSpline(trackSpec)
    val totalLaps: Int = trackSpec.defaultLaps

    var phase: RacePhase = RacePhase.COUNTDOWN
        private set

    private var countdownTimer: Float = COUNTDOWN_DURATION_SEC
    private var countdownNumber: Int = 3
    private var goFlashTimer: Float = 0f

    private var raceTimeSec: Double = 0.0
    private val raceTimeMs: Long get() = (raceTimeSec * 1000.0).toLong()

    private var eliminationTimer: Float = ELIMINATION_INTERVAL_SEC
    private var accumulator: Float = 0f

    private val racers: MutableList<VehicleBody> = ArrayList(7)
    private val aiDrivers: MutableMap<String, AiDriver> = HashMap()
    private val activeRemoteIdsUpdated: MutableSet<String> = HashSet()
    private var ghostBody: VehicleBody? = null

    private val bottleRespawnTimers: MutableMap<Int, Float> = HashMap()
    private val particleQueue: ArrayList<ParticleBurstEvent> = ArrayList()
    private val recordedGhostFrames: ArrayList<GhostFrame> = ArrayList()
    private val outgoingTakedowns: ArrayList<Pair<String, String>> = ArrayList()
    private val nearMissCooldowns: MutableMap<String, Float> = HashMap()

    private var lastGhostRecordMs: Long = -100L
    private var activePopup: StuntPopup? = null
    private var popupTimer: Float = 0f
    private var nextPopupId: Long = 1L

    private var lastPlayerThrottle: Float = 0f
    private var takedownAudioSeq: Int = 0
    private var pendingAudioImpulse: Float = 0f

    private val playerBody: VehicleBody

    init {
        for (bottle in trackSpec.nitroBottles) {
            bottleRespawnTimers[bottle.id] = 0f
        }

        if (raceMode == RaceMode.TIME_ATTACK && !isMultiplayer) {
            val playerSpec = SupercarCatalog.get(playerCarId)
            val player = VehicleBody(
                id = "player",
                badge = playerBadge,
                spec = playerSpec,
                upgrades = playerUpgrades,
                paintArgb = playerPaintArgb,
                underglowArgb = playerUnderglowArgb,
                isPlayer = true,
                wheelStyle = playerWheelStyle,
                diffuserStyle = playerDiffuserStyle,
                lightKitStyle = playerLightKitStyle
            )
            placeOnGridSlot(player, slotIndex = 0, singleRowCenter = true)
            racers.add(player)
            playerBody = player
        } else if (isMultiplayer && lobbyPlayers.isNotEmpty()) {
            val ordered = lobbyPlayers.sortedBy { it.slotIndex }.take(MAX_GRID_SLOTS)
            val localLp = ordered.firstOrNull { it.isLocal }
                ?: ordered.firstOrNull { it.badge == playerBadge }
                ?: ordered.first()

            var foundPlayer: VehicleBody? = null
            ordered.forEachIndexed { idx, lp ->
                val isLocal = lp === localLp
                val spec = SupercarCatalog.get(if (isLocal) playerCarId else lp.carId)
                val body = VehicleBody(
                    id = lp.id,
                    badge = if (isLocal) playerBadge else lp.badge,
                    spec = spec,
                    upgrades = if (isLocal) playerUpgrades else CarUpgradeState(),
                    paintArgb = if (isLocal) playerPaintArgb else lp.paintArgb,
                    underglowArgb = if (isLocal) playerUnderglowArgb else lp.underglowArgb,
                    isPlayer = isLocal,
                    isRemoteHuman = !isLocal && !lp.isAi,
                    isAi = lp.isAi,
                    wheelStyle = if (isLocal) playerWheelStyle else WheelStyle.TWIN_5_SPOKE,
                    diffuserStyle = if (isLocal) playerDiffuserStyle else DiffuserStyle.STOCK_AERO,
                    lightKitStyle = if (isLocal) playerLightKitStyle else LightKitStyle.XENON_WHITE
                )
                val gridSlot = lp.slotIndex.coerceIn(0, MAX_GRID_SLOTS - 1)
                placeOnGridSlot(body, gridSlot, singleRowCenter = false)
                if (lp.isAi) {
                    val driver = AiDriver(idx)
                    body.aiSkillMultiplier = driver.baseSkillMultiplier
                    aiDrivers[body.id] = driver
                }
                racers.add(body)
                if (isLocal) foundPlayer = body
            }
            playerBody = foundPlayer ?: racers.first()
        } else {
            // Single-player 6-car grid: 5 competitive AI rivals ahead + player in P6.
            val playerSpec = SupercarCatalog.get(playerCarId)
            val playerEffTop = playerSpec.effectiveTopSpeedKmh(playerUpgrades)
            val aiRoster = buildAiRoster(playerCarId, playerUpgrades)
            aiRoster.forEachIndexed { slot, ai ->
                racers.add(ai)
                placeOnGridSlot(ai, slotIndex = slot, singleRowCenter = false)
                val driver = AiDriver(slot)
                val aiEffTop = ai.spec.effectiveTopSpeedKmh(ai.upgrades)
                val classParity = (playerEffTop / max(100f, aiEffTop)).coerceIn(0.84f, 1.15f)
                ai.aiSkillMultiplier = driver.baseSkillMultiplier * classParity
                aiDrivers[ai.id] = driver
            }

            val player = VehicleBody(
                id = "player",
                badge = playerBadge,
                spec = playerSpec,
                upgrades = playerUpgrades,
                paintArgb = playerPaintArgb,
                underglowArgb = playerUnderglowArgb,
                isPlayer = true,
                wheelStyle = playerWheelStyle,
                diffuserStyle = playerDiffuserStyle,
                lightKitStyle = playerLightKitStyle
            )
            placeOnGridSlot(player, slotIndex = MAX_GRID_SLOTS - 1, singleRowCenter = false)
            racers.add(player)
            playerBody = player
        }

        // Optional non-colliding Ghost car when ghost frames exist
        if (ghostFrames.isNotEmpty() && !isMultiplayer) {
            val first = ghostFrames.first()
            val ghost = VehicleBody(
                id = "ghost",
                badge = "GHOST",
                spec = SupercarCatalog.get(playerCarId),
                paintArgb = 0x8800F0FF.toInt(),
                underglowArgb = 0xFF00F0FF.toInt(),
                isGhost = true
            )
            ghost.position = Vec3(first.x, first.y, first.z)
            ghost.forward = Vec3(first.fx, first.fy, first.fz).normalized(Vec3.FORWARD)
            ghost.up = Vec3(first.ux, first.uy, first.uz).normalized(Vec3.UP)
            ghost.syncBasis()
            ghostBody = ghost
        }

        updateRankings()
    }

    fun getActiveBottleIds(): Set<Int> {
        val active = HashSet<Int>(bottleRespawnTimers.size)
        for ((id, timer) in bottleRespawnTimers) {
            if (timer <= 0f) active.add(id)
        }
        return active
    }

    fun step(dt: Float, playerInput: InputState) {
        val clampedDt = dt.coerceIn(0f, 1.0f)
        if (clampedDt <= 0f) return

        lastPlayerThrottle = if (phase == RacePhase.COUNTDOWN || phase == RacePhase.RACING) {
            MathUtil.clamp01(playerInput.throttle)
        } else {
            0f
        }

        if (popupTimer > 0f) {
            popupTimer -= clampedDt
            if (popupTimer <= 0f) {
                activePopup = null
            }
        }

        var remainingDt = clampedDt
        if (phase == RacePhase.COUNTDOWN) {
            val consumed = min(remainingDt, countdownTimer)
            countdownTimer -= consumed
            remainingDt -= consumed
            countdownNumber = ceil(countdownTimer).toInt().coerceIn(1, 3)

            // Allow engine revving on the starting grid
            val targetGridRpm = 0.20f + lastPlayerThrottle * 0.45f
            playerBody.rpmNormalized = MathUtil.lerp(playerBody.rpmNormalized, targetGridRpm, min(1f, consumed * 10f))
            playerBody.brakeLightIntensity = if (playerInput.brakeOrDrift) 1f else 0f

            if (countdownTimer <= 0f) {
                phase = RacePhase.RACING
                countdownNumber = 0
                goFlashTimer = 0.85f
                playerBody.lapStartTimeMs = 0L
                for (car in racers) {
                    car.lapStartTimeMs = 0L
                }
            }
            if (remainingDt <= 0f) return
        }

        if (phase == RacePhase.RACING && goFlashTimer > 0f) {
            goFlashTimer = max(0f, goFlashTimer - remainingDt)
        }

        accumulator += remainingDt
        val activeBottlesSnapshot = getActiveBottleIds()

        while (accumulator >= VehiclePhysics.FIXED_DT) {
            val stepDt = VehiclePhysics.FIXED_DT
            accumulator -= stepDt

            if (phase == RacePhase.RACING) {
                raceTimeSec += stepDt.toDouble()
                stepBottleRespawns(stepDt)
                stepNearMissCooldowns(stepDt)
            }

            // Compute slipstream drafting behind rivals
            if (phase == RacePhase.RACING) {
                updateSlipstreams(stepDt)
            }

            // Step each non-ghost racer
            val playerProgress = if (playerBody.isEliminated) null else playerBody.totalProgressMeters
            for (car in racers) {
                if (car.isEliminated) continue

                when {
                    car.isPlayer -> {
                        val effectiveInput = if (phase == RacePhase.FINISHED) {
                            // Coast smoothly on victory lap
                            InputState(steer = 0f, throttle = 0.35f, brakeOrDrift = false)
                        } else {
                            playerInput
                        }
                        VehiclePhysics.stepSubstep(
                            car = car,
                            dt = stepDt,
                            rawInput = effectiveInput,
                            spline = spline,
                            onStuntPopup = { symbol, text -> emitPopup(symbol, text) },
                            onParticleBurst = { burst -> particleQueue.add(burst) }
                        )
                    }

                    car.isAi && !activeRemoteIdsUpdated.contains(car.id) -> {
                        val driver = aiDrivers[car.id]
                        val aiInput = driver?.computeInput(
                            car = car,
                            allCars = racers,
                            spline = spline,
                            activeBottleIds = activeBottlesSnapshot,
                            playerProgressMeters = if (isMultiplayer) null else playerProgress,
                            dt = stepDt
                        ) ?: InputState()
                        VehiclePhysics.stepSubstep(
                            car = car,
                            dt = stepDt,
                            rawInput = aiInput,
                            spline = spline,
                            onStuntPopup = null,
                            onParticleBurst = { burst -> particleQueue.add(burst) }
                        )
                    }

                    car.isRemoteHuman || (car.isAi && activeRemoteIdsUpdated.contains(car.id)) -> {
                        // Light dead-reckoning interpolation between remote state packets
                        if (!car.isWrecked && car.speedMps > 0.5f) {
                            car.position += car.velocity * stepDt
                            val proj = spline.projectToSpline(car.position, car.splineHintIndex)
                            val ds = MathUtil.signedSplineDelta(car.splineDistanceS, proj.distanceS, spline.totalLength)
                            car.splineDistanceS = proj.distanceS
                            car.lateralOffset = proj.lateralOffset
                            car.splineHintIndex = proj.hintIndex
                            car.unwrappedS += ds
                            car.totalProgressMeters = max(0f, car.unwrappedS + GRID_PROGRESS_OFFSET)
                        }
                    }
                }
            }

            // Collisions & takedowns
            if (phase == RacePhase.RACING) {
                CollisionSystem.resolveAll(
                    cars = racers,
                    spline = spline,
                    onTakedown = { attacker, victim ->
                        outgoingTakedowns.add(attacker.id to victim.id)
                        if (attacker.isPlayer || victim.isPlayer) {
                            takedownAudioSeq++
                            pendingAudioImpulse = max(pendingAudioImpulse, 1.35f)
                        }
                    },
                    onStuntPopup = { symbol, text -> emitPopup(symbol, text) },
                    onParticleBurst = { burst -> particleQueue.add(burst) }
                )

                if (playerBody.lastCollisionImpulse > 0f) {
                    pendingAudioImpulse = max(pendingAudioImpulse, playerBody.lastCollisionImpulse)
                    playerBody.lastCollisionImpulse = 0f
                }

                // Update lap & checkpoint progression, pickups, and near-misses
                for (car in racers) {
                    if (!car.isEliminated && !car.isRemoteHuman && !activeRemoteIdsUpdated.contains(car.id)) {
                        updateCarProgressAndLaps(car)
                    }
                }
                checkNitroBottlePickups()
                checkNearMisses()
                updatePlayerWrongWay(stepDt)
                updateRankings()

                // Elimination mode countdown
                if (raceMode == RaceMode.ELIMINATION) {
                    stepEliminationMode(stepDt)
                }
            }
        }

        if (phase == RacePhase.RACING) {
            recordGhostFrameIfDue()
            updateGhostPlayback()
        }
    }

    fun applyRemoteRacerStates(remoteStates: Map<String, RacerState>) {
        for ((id, remote) in remoteStates) {
            val car = racers.firstOrNull { it.id == id } ?: continue
            if (car.isPlayer) continue
            activeRemoteIdsUpdated.add(id)

            car.position = remote.position
            car.velocity = remote.velocity
            car.forward = remote.forward.normalized(car.forward)
            car.up = remote.up.normalized(car.up)
            car.syncBasis()
            car.speedMps = remote.speedKmh / 3.6f
            car.steerAngleRad = remote.steerAngleRad
            car.wheelSpinRad = remote.wheelSpinRad
            car.chassisPitchRad = remote.chassisPitchRad
            car.chassisRollRad = remote.chassisRollRad
            car.barrelRollRad = remote.barrelRollRad
            car.flatSpinRad = remote.flatSpinRad
            car.spoilerDeploy = remote.spoilerDeploy
            car.brakeLightIntensity = remote.brakeLightIntensity
            car.nitroLevel = remote.nitroLevel
            car.nitroStage = remote.nitroStage
            car.inPerfectNitroZone = remote.inPerfectNitroZone
            car.isDrifting = remote.isDrifting
            car.driftAngleRad = remote.driftAngleRad
            car.isAirborne = remote.isAirborne
            car.isWrecked = remote.isWrecked
            if (remote.isEliminated && !car.isEliminated) {
                car.isEliminated = true
                car.eliminatedTimeMs = raceTimeMs
            }
            car.lap = remote.lap
            car.totalProgressMeters = remote.totalProgressMeters
            car.unwrappedS = remote.totalProgressMeters - GRID_PROGRESS_OFFSET
            car.finishTimeMs = remote.finishTimeMs
            car.finished = remote.finishTimeMs > 0L
            car.gear = remote.gear
            car.rpmNormalized = remote.rpmNormalized
            car.takedowns = remote.takedowns
            car.wheelStyle = remote.wheelStyle
            car.diffuserStyle = remote.diffuserStyle
            car.lightKitStyle = remote.lightKitStyle
            val proj = spline.projectToSpline(car.position, car.splineHintIndex)
            car.splineDistanceS = proj.distanceS
            car.splineHintIndex = proj.hintIndex
            car.lateralOffset = proj.lateralOffset
        }
        updateRankings()
    }

    fun applyRemoteTakedown(attackerId: String, victimId: String) {
        val victim = racers.firstOrNull { it.id == victimId } ?: return
        val attacker = racers.firstOrNull { it.id == attackerId }
        if (!victim.isWrecked && !victim.isEliminated) {
            victim.triggerWreck(CollisionSystem.WRECK_DURATION_SEC)
            particleQueue.add(
                ParticleBurstEvent(
                    type = ParticleBurstType.TAKEDOWN_EXPLOSION,
                    position = victim.position + victim.up * 0.7f,
                    direction = Vec3.UP,
                    colorArgb = attacker?.underglowArgb ?: 0xFFFF1E42.toInt(),
                    intensity = 1.5f
                )
            )
            if (victim.isPlayer) {
                pendingAudioImpulse = max(pendingAudioImpulse, 1.4f)
            }
        }
        if (attacker != null) {
            attacker.addNitro(CollisionSystem.TAKEDOWN_NITRO_REWARD)
            attacker.takedowns += 1
            if (attacker.isPlayer) {
                takedownAudioSeq++
                emitPopup(StuntSymbol.TAKEDOWN, victim.badge)
            }
        }
    }

    fun getRacersSnapshot(): List<RacerState> {
        val list = ArrayList<RacerState>(racers.size + if (ghostBody != null) 1 else 0)
        for (car in racers) {
            list.add(car.toRacerState())
        }
        ghostBody?.let { list.add(it.toRacerState()) }
        return list
    }

    fun getPlayerRacer(): RacerState = playerBody.toRacerState()

    fun getAiRacersSnapshot(): List<RacerState> {
        val list = ArrayList<RacerState>(racers.size)
        for (car in racers) {
            if (car.isAi && !car.isEliminated) {
                list.add(car.toRacerState())
            }
        }
        return list
    }

    fun getHudState(pingMs: Int = -1): RaceHudState {
        val dots = ArrayList<MinimapDot>(racers.size)
        for (car in racers) {
            val (mx, my) = spline.normalizeToMinimap(car.position)
            dots.add(
                MinimapDot(
                    x = mx,
                    y = my,
                    isPlayer = car.isPlayer,
                    isRemoteHuman = car.isRemoteHuman,
                    isEliminated = car.isEliminated
                )
            )
        }
        val elimSec = if (raceMode == RaceMode.ELIMINATION && phase == RacePhase.RACING) {
            ceil(eliminationTimer).toInt().coerceAtLeast(0)
        } else {
            0
        }
        val hudCountdown = when {
            phase == RacePhase.COUNTDOWN -> countdownNumber
            goFlashTimer > 0f -> 0
            else -> -1
        }
        return RaceHudState(
            phase = phase,
            countdownNumber = hudCountdown,
            speedKmh = playerBody.speedKmh.toInt(),
            gear = playerBody.gear,
            rpmNormalized = playerBody.rpmNormalized,
            nitroLevel = playerBody.nitroLevel,
            nitroStage = playerBody.nitroStage,
            inPerfectNitroZone = playerBody.inPerfectNitroZone,
            rank = playerBody.rank,
            totalRacers = racers.size,
            lap = playerBody.lap.coerceIn(1, totalLaps),
            totalLaps = totalLaps,
            raceTimeMs = raceTimeMs,
            eliminationCountdownSec = elimSec,
            driftMeters = playerBody.totalDriftMeters.toInt(),
            takedowns = playerBody.takedowns,
            isDrifting = playerBody.isDrifting,
            isWrongWay = playerBody.isWrongWay,
            activePopup = activePopup,
            minimapPath = spline.minimapPath,
            minimapDots = dots,
            pingMs = pingMs
        )
    }

    fun getAudioTelemetry(): AudioTelemetry {
        val impulse = pendingAudioImpulse
        pendingAudioImpulse = 0f
        return AudioTelemetry(
            engineType = playerBody.spec.engineType,
            rpmNormalized = playerBody.rpmNormalized,
            throttle = lastPlayerThrottle,
            speedKmh = playerBody.speedKmh,
            isDrifting = playerBody.isDrifting,
            nitroStage = playerBody.nitroStage,
            isAirborne = playerBody.isAirborne,
            phase = phase,
            countdownNumber = countdownNumber,
            collisionImpulse = impulse,
            takedownEventSeq = takedownAudioSeq
        )
    }

    fun drainParticleEvents(): List<ParticleBurstEvent> {
        if (particleQueue.isEmpty()) return emptyList()
        val copy = ArrayList<ParticleBurstEvent>(particleQueue)
        particleQueue.clear()
        return copy
    }

    fun drainOutgoingTakedowns(): List<Pair<String, String>> {
        if (outgoingTakedowns.isEmpty()) return emptyList()
        val copy = ArrayList<Pair<String, String>>(outgoingTakedowns)
        outgoingTakedowns.clear()
        return copy
    }

    fun getRecordedGhostFrames(): List<GhostFrame> = recordedGhostFrames.toList()

    fun isFinished(): Boolean = phase == RacePhase.FINISHED

    fun buildRaceResult(connectionMode: ConnectionMode, previousBestTimeMs: Long?): RaceResult {
        updateRankings()
        val sortedRacers = getSortedStandings()
        val standings = sortedRacers.mapIndexed { idx, car ->
            val timeMs = when {
                car.finishTimeMs > 0L -> car.finishTimeMs
                car.isEliminated -> car.eliminatedTimeMs
                else -> estimateFinishTimeMs(car)
            }
            RacerResultRow(
                rank = idx + 1,
                id = car.id,
                badge = car.badge,
                carId = car.spec.id,
                isPlayer = car.isPlayer,
                isRemoteHuman = car.isRemoteHuman,
                timeMs = timeMs,
                eliminated = car.isEliminated
            )
        }

        val playerRank = standings.firstOrNull { it.isPlayer }?.rank ?: playerBody.rank
        val playerTotalTimeMs = when {
            playerBody.finishTimeMs > 0L -> playerBody.finishTimeMs
            playerBody.isEliminated -> playerBody.eliminatedTimeMs
            else -> raceTimeMs
        }
        val bestLapMs = if (playerBody.bestLapMs > 0L) {
            playerBody.bestLapMs
        } else {
            max(1L, playerTotalTimeMs / max(1, totalLaps))
        }

        val starsEarned = when (raceMode) {
            RaceMode.TIME_ATTACK -> {
                val targetDist = totalLaps * spline.totalLength
                val threeStarMs = (targetDist / 72f * 1000f).toLong()
                val twoStarMs = (targetDist / 58f * 1000f).toLong()
                when {
                    playerBody.isEliminated || playerTotalTimeMs <= 0L -> 0
                    playerTotalTimeMs <= threeStarMs -> 3
                    playerTotalTimeMs <= twoStarMs -> 2
                    else -> 1
                }
            }

            RaceMode.CLASSIC, RaceMode.ELIMINATION -> {
                when {
                    playerBody.isEliminated && playerRank >= racers.size -> 0
                    playerRank == 1 -> 3
                    playerRank <= 3 -> 2
                    else -> 1
                }
            }
        }

        val isNewRecord = !playerBody.isEliminated &&
            playerTotalTimeMs > 0L &&
            (previousBestTimeMs == null || previousBestTimeMs <= 0L || playerTotalTimeMs < previousBestTimeMs)

        val rankBaseCoins = when (raceMode) {
            RaceMode.TIME_ATTACK -> starsEarned * 800
            else -> when (playerRank) {
                1 -> 2500
                2 -> 1600
                3 -> 1100
                4 -> 700
                5 -> 450
                else -> 250
            }
        }
        val coinsEarned = rankBaseCoins +
            playerBody.takedowns * 150 +
            (playerBody.totalDriftMeters.toInt() / 10) * 5 +
            trackSpec.difficulty * 150 +
            (if (isMultiplayer) 400 else 0)

        return RaceResult(
            trackId = trackSpec.id,
            raceMode = raceMode,
            isMultiplayer = isMultiplayer,
            connectionMode = connectionMode,
            playerRank = playerRank,
            totalRacers = racers.size,
            starsEarned = starsEarned,
            totalTimeMs = playerTotalTimeMs,
            bestLapMs = bestLapMs,
            topSpeedKmh = max(playerBody.topSpeedKmhRecorded, playerBody.speedKmh.toInt()),
            totalDriftMeters = playerBody.totalDriftMeters.toInt(),
            takedowns = playerBody.takedowns,
            coinsEarned = coinsEarned,
            isNewRecord = isNewRecord,
            standings = standings
        )
    }

    private fun placeOnGridSlot(car: VehicleBody, slotIndex: Int, singleRowCenter: Boolean) {
        val s = if (singleRowCenter) {
            spline.totalLength - 12f
        } else {
            spline.totalLength - 18f - slotIndex * 8.5f
        }
        val lat = if (singleRowCenter) {
            0f
        } else if (slotIndex % 2 == 0) {
            -3.4f
        } else {
            3.4f
        }
        car.placeOnTrack(spline, s, lat, initialSpeedMps = 0f)
        val startUnwrapped = s - spline.totalLength
        car.unwrappedS = startUnwrapped
        car.totalProgressMeters = max(0f, startUnwrapped + GRID_PROGRESS_OFFSET)
        car.lap = 1
        car.checkpointMask = 0
    }

    private fun buildAiRoster(playerCarId: SupercarId, playerUpgrades: CarUpgradeState): List<VehicleBody> {
        val playerSpec = SupercarCatalog.get(playerCarId)
        val candidates = SupercarCatalog.allCars
            .filter { it.id != playerCarId }
            .sortedBy { abs(it.topSpeedKmh - playerSpec.topSpeedKmh) }
            .take(5)
        val badges = listOf("VIPER", "NOVA", "APEX", "BLITZ", "KAI")
        val paints = SupercarCatalog.paintPalette
        val glows = SupercarCatalog.underglowPalette
        val result = ArrayList<VehicleBody>(5)

        val avgUpgrade = (playerUpgrades.speedLevel + playerUpgrades.accelLevel +
            playerUpgrades.handlingLevel + playerUpgrades.nitroLevel) / 4
        val aiUpgrades = CarUpgradeState(
            speedLevel = max(0, avgUpgrade - 1),
            accelLevel = max(0, avgUpgrade - 1),
            handlingLevel = avgUpgrade,
            nitroLevel = max(0, avgUpgrade - 1)
        )

        candidates.forEachIndexed { count, candidate ->
            val paint = paints[(count * 2 + 1) % paints.size]
            val glow = glows[count % glows.size]
            result.add(
                VehicleBody(
                    id = "ai_${count + 1}",
                    badge = badges[count],
                    spec = candidate,
                    upgrades = aiUpgrades,
                    paintArgb = paint,
                    underglowArgb = glow,
                    isAi = true
                )
            )
        }
        return result
    }

    private fun updateSlipstreams(dt: Float) {
        val len = spline.totalLength
        for (car in racers) {
            if (car.isEliminated || car.isWrecked) {
                car.slipstreamFactor = 0f
                continue
            }
            var bestDraft = 0f
            for (other in racers) {
                if (other === car || other.isEliminated || other.isWrecked) continue
                val ahead = MathUtil.signedSplineDelta(car.splineDistanceS, other.splineDistanceS, len)
                if (ahead in 6f..48f && abs(other.lateralOffset - car.lateralOffset) <= 3.4f) {
                    val strength = 1f - ((ahead - 6f) / 42f).coerceIn(0f, 1f)
                    if (strength > bestDraft) bestDraft = strength
                }
            }
            car.slipstreamFactor = MathUtil.lerp(car.slipstreamFactor, bestDraft, min(1f, dt * 6f))
        }
    }

    private fun updateCarProgressAndLaps(car: VehicleBody) {
        val prevSampleS = MathUtil.wrapDistance(car.unwrappedS, spline.totalLength)
        val ds = MathUtil.signedSplineDelta(prevSampleS, car.splineDistanceS, spline.totalLength)
        car.unwrappedS += ds
        car.totalProgressMeters = max(0f, car.unwrappedS + GRID_PROGRESS_OFFSET)

        if (car.finished) return

        val len = spline.totalLength
        val lapBase = (car.lap - 1) * len
        val inLap = car.unwrappedS - lapBase

        if (inLap in (len * 0.22f)..(len * 0.45f)) {
            car.checkpointMask = car.checkpointMask or 1
        }
        if ((car.checkpointMask and 1) != 0 && inLap in (len * 0.48f)..(len * 0.72f)) {
            car.checkpointMask = car.checkpointMask or 2
        }
        if ((car.checkpointMask and 2) != 0 && inLap in (len * 0.74f)..(len * 0.99f)) {
            car.checkpointMask = car.checkpointMask or 4
        }

        if (car.unwrappedS >= car.lap * len && (car.checkpointMask and 0b111) == 0b111) {
            val lapMs = raceTimeMs - car.lapStartTimeMs
            if (lapMs > 0L && (car.bestLapMs == 0L || lapMs < car.bestLapMs)) {
                car.bestLapMs = lapMs
            }
            car.lapStartTimeMs = raceTimeMs
            car.checkpointMask = 0

            if (raceMode != RaceMode.ELIMINATION && car.lap >= totalLaps) {
                car.finished = true
                car.finishTimeMs = raceTimeMs
                if (car.isPlayer) {
                    phase = RacePhase.FINISHED
                }
            } else {
                car.lap += 1
                if (car.isPlayer && raceMode != RaceMode.ELIMINATION) {
                    val symbol = if (car.lap == totalLaps) StuntSymbol.FINAL_LAP else StuntSymbol.LAP_COMPLETE
                    emitPopup(symbol, "${car.lap}/$totalLaps")
                }
            }
        }
    }

    private fun stepBottleRespawns(dt: Float) {
        val iter = bottleRespawnTimers.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (entry.value > 0f) {
                entry.setValue(max(0f, entry.value - dt))
            }
        }
    }

    private fun checkNitroBottlePickups() {
        val len = spline.totalLength
        for (bottle in trackSpec.nitroBottles) {
            val timer = bottleRespawnTimers[bottle.id] ?: 0f
            if (timer > 0f) continue

            for (car in racers) {
                if (car.isEliminated || car.isWrecked) continue
                val ds = abs(MathUtil.signedSplineDelta(car.splineDistanceS, bottle.distanceS, len))
                val dLat = abs(car.lateralOffset - bottle.lateralOffset)
                if (ds <= 2.8f && dLat <= 2.3f) {
                    bottleRespawnTimers[bottle.id] = BOTTLE_RESPAWN_SEC
                    val refill = if (bottle.isGold) 0.45f else 0.25f
                    car.addNitro(refill)
                    val bottlePos = spline.worldPosOnTrack(bottle.distanceS, bottle.lateralOffset, 0.8f)
                    particleQueue.add(
                        ParticleBurstEvent(
                            type = ParticleBurstType.NITRO_IGNITE,
                            position = bottlePos,
                            direction = Vec3.UP,
                            colorArgb = if (bottle.isGold) 0xFFFFB800.toInt() else 0xFF00F0FF.toInt(),
                            intensity = 1.1f
                        )
                    )
                    break
                }
            }
        }
    }

    private fun stepNearMissCooldowns(dt: Float) {
        val iter = nearMissCooldowns.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            val next = entry.value - dt
            if (next <= 0f) iter.remove() else entry.setValue(next)
        }
    }

    private fun checkNearMisses() {
        if (playerBody.isWrecked || playerBody.isEliminated || playerBody.speedKmh < 110f) return
        for (other in racers) {
            if (other === playerBody || other.isEliminated || nearMissCooldowns.containsKey(other.id)) continue
            val distSq = playerBody.position.distanceSqTo(other.position)
            if (distSq in 6.2f..12.8f) {
                val relSpeedKmh = (playerBody.velocity - other.velocity).length() * 3.6f
                if (relSpeedKmh > 25f) {
                    nearMissCooldowns[other.id] = 3.0f
                    playerBody.addNitro(0.08f)
                    emitPopup(StuntSymbol.NEAR_MISS, "")
                }
            }
        }
    }

    private fun updatePlayerWrongWay(dt: Float) {
        if (playerBody.isWrecked || playerBody.isEliminated) {
            playerBody.wrongWayTimer = 0f
            playerBody.isWrongWay = false
            return
        }
        val sample = spline.sampleAtDistance(playerBody.splineDistanceS)
        val facingBack = playerBody.forward.dot(sample.forward) < -0.35f && playerBody.speedKmh > 20f
        val movingBack = playerBody.velocity.dot(sample.forward) < -8f
        if (facingBack || movingBack) {
            playerBody.wrongWayTimer += dt
            if (playerBody.wrongWayTimer > 0.45f) {
                if (!playerBody.isWrongWay) {
                    emitPopup(StuntSymbol.WRONG_WAY, "")
                }
                playerBody.isWrongWay = true
            }
            if (playerBody.wrongWayTimer > 3.5f) {
                playerBody.placeOnTrack(spline, playerBody.splineDistanceS, 0f, 32f)
                playerBody.wrongWayTimer = 0f
                playerBody.isWrongWay = false
            }
        } else {
            playerBody.wrongWayTimer = 0f
            playerBody.isWrongWay = false
        }
    }

    private fun stepEliminationMode(dt: Float) {
        eliminationTimer -= dt
        if (eliminationTimer > 0f) return

        val active = racers.filter { !it.isEliminated }
        if (active.size <= 1) {
            active.firstOrNull()?.let { winner ->
                winner.finished = true
                if (winner.finishTimeMs <= 0L) winner.finishTimeMs = raceTimeMs
            }
            phase = RacePhase.FINISHED
            eliminationTimer = 0f
            return
        }

        // Eliminate last-place active racer
        val victim = active.maxByOrNull { it.rank } ?: return
        victim.isEliminated = true
        victim.eliminatedTimeMs = raceTimeMs
        victim.nitroStage = NitroStage.NONE
        particleQueue.add(
            ParticleBurstEvent(
                type = ParticleBurstType.TAKEDOWN_EXPLOSION,
                position = victim.position + victim.up * 0.7f,
                direction = Vec3.UP,
                colorArgb = 0xFFFF1E42.toInt(),
                intensity = 1.6f
            )
        )
        updateRankings()

        val remaining = racers.filter { !it.isEliminated }
        if (victim.isPlayer || remaining.size <= 1) {
            if (remaining.size == 1) {
                val survivor = remaining.first()
                survivor.finished = true
                if (survivor.finishTimeMs <= 0L) survivor.finishTimeMs = raceTimeMs
            }
            phase = RacePhase.FINISHED
            eliminationTimer = 0f
        } else {
            eliminationTimer = ELIMINATION_INTERVAL_SEC
        }
    }

    private fun updateRankings() {
        val sorted = getSortedStandings()
        sorted.forEachIndexed { idx, car ->
            car.rank = idx + 1
        }
    }

    private fun getSortedStandings(): List<VehicleBody> {
        return racers.sortedWith { a, b ->
            when {
                // 1. Eliminated cars always sit behind non-eliminated cars; later elimination ranks higher.
                a.isEliminated != b.isEliminated -> if (a.isEliminated) 1 else -1
                a.isEliminated && b.isEliminated -> b.eliminatedTimeMs.compareTo(a.eliminatedTimeMs)
                // 2. Finished cars rank ahead of still-racing cars by lowest finish time.
                a.finished != b.finished -> if (a.finished) -1 else 1
                a.finished && b.finished -> a.finishTimeMs.compareTo(b.finishTimeMs)
                // 3. Active cars sort by total progress descending.
                else -> b.totalProgressMeters.compareTo(a.totalProgressMeters)
            }
        }
    }

    private fun estimateFinishTimeMs(car: VehicleBody): Long {
        val totalTargetMeters = GRID_PROGRESS_OFFSET + totalLaps * spline.totalLength
        val remainingMeters = max(10f, totalTargetMeters - car.totalProgressMeters)
        val avgSpeedMps = max(35f, max(car.speedMps, car.spec.topSpeedKmh / 3.6f * 0.72f))
        return raceTimeMs + (remainingMeters / avgSpeedMps * 1000f).toLong()
    }

    private fun emitPopup(symbol: StuntSymbol, valueText: String) {
        activePopup = StuntPopup(
            symbol = symbol,
            valueText = valueText,
            id = nextPopupId++
        )
        popupTimer = 1.75f
    }

    private fun recordGhostFrameIfDue() {
        if (raceTimeMs - lastGhostRecordMs < 50L) return
        lastGhostRecordMs = raceTimeMs
        recordedGhostFrames.add(
            GhostFrame(
                timeMs = raceTimeMs,
                x = playerBody.position.x,
                y = playerBody.position.y,
                z = playerBody.position.z,
                fx = playerBody.forward.x,
                fy = playerBody.forward.y,
                fz = playerBody.forward.z,
                ux = playerBody.up.x,
                uy = playerBody.up.y,
                uz = playerBody.up.z
            )
        )
    }

    private fun updateGhostPlayback() {
        val ghost = ghostBody ?: return
        if (ghostFrames.isEmpty()) return

        val t = raceTimeMs
        if (t <= ghostFrames.first().timeMs) {
            applyGhostFrame(ghost, ghostFrames.first())
            return
        }
        if (t >= ghostFrames.last().timeMs) {
            applyGhostFrame(ghost, ghostFrames.last())
            return
        }

        // Binary search surrounding ghost frames
        var lo = 0
        var hi = ghostFrames.size - 1
        while (lo + 1 < hi) {
            val mid = (lo + hi) ushr 1
            if (ghostFrames[mid].timeMs <= t) lo = mid else hi = mid
        }
        val f0 = ghostFrames[lo]
        val f1 = ghostFrames[hi]
        val span = max(1L, f1.timeMs - f0.timeMs).toFloat()
        val u = ((t - f0.timeMs).toFloat() / span).coerceIn(0f, 1f)

        val p0 = Vec3(f0.x, f0.y, f0.z)
        val p1 = Vec3(f1.x, f1.y, f1.z)
        val fwd0 = Vec3(f0.fx, f0.fy, f0.fz)
        val fwd1 = Vec3(f1.fx, f1.fy, f1.fz)
        val up0 = Vec3(f0.ux, f0.uy, f0.uz)
        val up1 = Vec3(f1.ux, f1.uy, f1.uz)

        ghost.position = p0.lerp(p1, u)
        ghost.forward = fwd0.lerp(fwd1, u).normalized(Vec3.FORWARD)
        ghost.up = up0.lerp(up1, u).normalized(Vec3.UP)
        ghost.syncBasis()
        ghost.velocity = (p1 - p0) * (1000f / span)
        ghost.speedMps = ghost.velocity.length()
    }

    private fun applyGhostFrame(ghost: VehicleBody, f: GhostFrame) {
        ghost.position = Vec3(f.x, f.y, f.z)
        ghost.forward = Vec3(f.fx, f.fy, f.fz).normalized(Vec3.FORWARD)
        ghost.up = Vec3(f.ux, f.uy, f.uz).normalized(Vec3.UP)
        ghost.syncBasis()
    }

    companion object {
        const val MAX_GRID_SLOTS = 6
        const val COUNTDOWN_DURATION_SEC = 3.0f
        const val ELIMINATION_INTERVAL_SEC = 20.0f
        const val BOTTLE_RESPAWN_SEC = 12.0f
        const val GRID_PROGRESS_OFFSET = 70.0f
    }
}
