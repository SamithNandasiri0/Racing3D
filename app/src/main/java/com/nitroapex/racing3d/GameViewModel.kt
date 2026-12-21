package com.nitroapex.racing3d

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.nitroapex.racing3d.ads.AdNetworkAdapter
import com.nitroapex.racing3d.ads.AdPlacementType
import com.nitroapex.racing3d.ads.AdRewardTarget
import com.nitroapex.racing3d.ads.AdSessionSnapshot
import com.nitroapex.racing3d.ads.AdSessionStateMachine
import com.nitroapex.racing3d.ads.ContextualPrivacyAdAdapter
import com.nitroapex.racing3d.audio.ProceduralAudioEngine
import com.nitroapex.racing3d.core.AppScreen
import com.nitroapex.racing3d.core.AudioTelemetry
import com.nitroapex.racing3d.core.CarClass
import com.nitroapex.racing3d.core.CarCustomization
import com.nitroapex.racing3d.core.CarUpgradeState
import com.nitroapex.racing3d.core.ConnectionMode
import com.nitroapex.racing3d.core.ControlMode
import com.nitroapex.racing3d.core.CosmeticCatalog
import com.nitroapex.racing3d.core.CosmeticCategory
import com.nitroapex.racing3d.core.DiffuserStyle
import com.nitroapex.racing3d.core.DiscoveredLanRoom
import com.nitroapex.racing3d.core.GhostFrame
import com.nitroapex.racing3d.core.GraphicsQuality
import com.nitroapex.racing3d.core.InputState
import com.nitroapex.racing3d.core.LeaderboardEntry
import com.nitroapex.racing3d.core.LightKitStyle
import com.nitroapex.racing3d.core.LobbyPlayer
import com.nitroapex.racing3d.core.LobbyState
import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.PlayerProfile
import com.nitroapex.racing3d.core.RaceHudState
import com.nitroapex.racing3d.core.RaceMode
import com.nitroapex.racing3d.core.RacePhase
import com.nitroapex.racing3d.core.RaceResult
import com.nitroapex.racing3d.core.StuntSymbol
import com.nitroapex.racing3d.core.SupercarCatalog
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.TrackCatalog
import com.nitroapex.racing3d.core.TrackId
import com.nitroapex.racing3d.core.WheelStyle
import com.nitroapex.racing3d.data.ProfileRepository
import com.nitroapex.racing3d.engine.RacingGLRenderer
import com.nitroapex.racing3d.input.InputController
import com.nitroapex.racing3d.input.TiltSensorHandler
import com.nitroapex.racing3d.network.MultiplayerCoordinator
import com.nitroapex.racing3d.physics.RaceSimulation
import com.nitroapex.racing3d.security.SecurityPatchManager
import com.nitroapex.racing3d.security.SecurityStatus
import com.nitroapex.racing3d.ui.defaultUpgradeCost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.max

/**
 * Central coordinator bridging Android UI overlays, OpenGL ES 3.0 renderer,
 * 120 Hz vehicle simulation, procedural audio synth, multi-scheme controls,
 * local persistence, and Online/Offline LAN multiplayer.
 */
class GameViewModel(context: Context) {

    private val appContext: Context = context.applicationContext ?: context
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val profileRepository = ProfileRepository(appContext)
    private val inputController = InputController()
    private val audioEngine = ProceduralAudioEngine()
    private val multiplayerCoordinator = MultiplayerCoordinator(appContext)
    private val adStateMachine = AdSessionStateMachine()
    private val adAdapter: AdNetworkAdapter = ContextualPrivacyAdAdapter()
    private val securityPatchManager = SecurityPatchManager(BuildConfig.SECURITY_PATCH_LEVEL)
    val renderer = RacingGLRenderer()

    private val _liveTiltNormalized = MutableStateFlow(0f)
    val liveTiltNormalized: StateFlow<Float> = _liveTiltNormalized.asStateFlow()

    private val tiltSensorHandler = TiltSensorHandler(appContext) { tilt ->
        inputController.setTiltSteer(tilt)
        _liveTiltNormalized.value = tilt
    }

    private val _profile = MutableStateFlow(profileRepository.loadProfile())
    val profile: StateFlow<PlayerProfile> = _profile.asStateFlow()

    private val _screen = MutableStateFlow(AppScreen.HOME)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    private val _browsingCarId = MutableStateFlow(_profile.value.selectedCarId)
    val browsingCarId: StateFlow<SupercarId> = _browsingCarId.asStateFlow()

    private val _currentRaceMode = MutableStateFlow(_profile.value.selectedRaceMode)
    val currentRaceMode: StateFlow<RaceMode> = _currentRaceMode.asStateFlow()

    private val _showHomeSettings = MutableStateFlow(false)
    val showHomeSettings: StateFlow<Boolean> = _showHomeSettings.asStateFlow()

    private val _hudState = MutableStateFlow(RaceHudState())
    val hudState: StateFlow<RaceHudState> = _hudState.asStateFlow()

    private val _raceResult = MutableStateFlow<RaceResult?>(null)
    val raceResult: StateFlow<RaceResult?> = _raceResult.asStateFlow()

    private val _leaderboardEntries = MutableStateFlow<List<LeaderboardEntry>>(emptyList())
    val leaderboardEntries: StateFlow<List<LeaderboardEntry>> = _leaderboardEntries.asStateFlow()

    private val _leaderboardLoading = MutableStateFlow(false)
    val leaderboardLoading: StateFlow<Boolean> = _leaderboardLoading.asStateFlow()

    private val _adSession = MutableStateFlow<AdSessionSnapshot?>(null)
    val adSession: StateFlow<AdSessionSnapshot?> = _adSession.asStateFlow()

    private val _securityStatus = MutableStateFlow(securityPatchManager.initialStatus())
    val securityStatus: StateFlow<SecurityStatus> = _securityStatus.asStateFlow()

    private val _garagePreviewCustomization = MutableStateFlow<CarCustomization?>(null)
    val garagePreviewCustomization: StateFlow<CarCustomization?> = _garagePreviewCustomization.asStateFlow()

    val lobbyState: StateFlow<LobbyState> = multiplayerCoordinator.lobbyState
    val serverHealthOnline: StateFlow<Boolean> = multiplayerCoordinator.serverHealthOnline

    private val simLock = Any()
    @Volatile private var activeSimulation: RaceSimulation? = null
    @Volatile private var activeIsMultiplayer: Boolean = false
    @Volatile private var activeTrackId: TrackId = _profile.value.selectedTrackId
    @Volatile private var activeRaceMode: RaceMode = _profile.value.selectedRaceMode
    @Volatile private var mpLaunchTriggered: Boolean = false

    private var lastCameraToggleSeq: Int = 0
    private var lastCountdownPhase: RacePhase = RacePhase.COUNTDOWN
    private var lastCountdownNumber: Int = -1
    private var lastPopupId: Long = 0L
    private var lastHudPublishNs: Long = 0L
    private var raceFinishHandled: Boolean = false
    private var launchRaceJob: Job? = null
    private var leaderboardJob: Job? = null

    enum class UpgradeStat {
        SPEED,
        ACCEL,
        HANDLING,
        NITRO
    }

    init {
        val initial = _profile.value
        applyProfileToSubsystems(initial)
        syncShowroomCar()
        configureRendererCallback()
        if (initial.connectionMode == ConnectionMode.ONLINE) {
            refreshSecurityPatchStatus()
        }

        scope.launch {
            multiplayerCoordinator.lobbyState.collect { lobby ->
                if (_screen.value == AppScreen.MULTIPLAYER_LOBBY &&
                    lobby.inRoom &&
                    lobby.raceStarted &&
                    !mpLaunchTriggered
                ) {
                    mpLaunchTriggered = true
                    multiplayerCoordinator.stopLanDiscovery()
                    startRaceInternal(
                        trackId = lobby.trackId,
                        raceMode = lobby.raceMode,
                        isMultiplayer = true,
                        lobbyPlayers = lobby.players,
                        ghostFrames = emptyList()
                    )
                }
            }
        }
    }

    private fun refreshSecurityPatchStatus() {
        scope.launch(Dispatchers.IO) {
            val info = multiplayerCoordinator.fetchSecurityPatchInfo() ?: return@launch
            _securityStatus.value = securityPatchManager.evaluate(info)
        }
    }

    private fun applyProfileToSubsystems(p: PlayerProfile) {
        inputController.setControlMode(p.controlMode)
        inputController.setAutoAccel(p.autoAccel)
        tiltSensorHandler.setSensitivity(p.tiltSensitivity)
        audioEngine.setMuted(!p.soundEnabled)
        renderer.setGraphicsQuality(p.graphicsQuality)
        multiplayerCoordinator.setConnectionMode(p.connectionMode, p.serverUrl)
        syncMultiplayerPlayerConfig(p)
    }

    private fun currentCarSavedCustomization(p: PlayerProfile, carId: SupercarId): CarCustomization {
        val carSpec = SupercarCatalog.get(carId)
        return p.customizations[carId] ?: CarCustomization(
            paintArgb = carSpec.defaultPaintArgb,
            underglowArgb = carSpec.defaultUnderglowArgb
        )
    }

    private fun syncMultiplayerPlayerConfig(p: PlayerProfile) {
        val custom = currentCarSavedCustomization(p, p.selectedCarId)
        multiplayerCoordinator.configureLocalPlayer(
            playerId = p.playerId,
            badge = p.badge,
            carId = p.selectedCarId,
            paintArgb = custom.paintArgb,
            underglowArgb = custom.underglowArgb
        )
    }

    private fun configureRendererCallback() {
        renderer.setStepCallback { dt ->
            val currentScreen = _screen.value
            val sim = activeSimulation ?: return@setStepCallback
            if (_adSession.value != null) return@setStepCallback
            if (currentScreen != AppScreen.RACING && currentScreen != AppScreen.RESULTS) {
                return@setStepCallback
            }

            synchronized(simLock) {
                val rawInput = if (currentScreen == AppScreen.RACING) {
                    inputController.sampleInput(dt)
                } else {
                    InputState(steer = 0f, throttle = 0.25f, brakeOrDrift = false)
                }

                if (rawInput.cameraToggleSeq != lastCameraToggleSeq) {
                    lastCameraToggleSeq = rawInput.cameraToggleSeq
                    renderer.cycleCameraMode()
                    audioEngine.playUiClick()
                    inputController.vibratePulse(appContext, 18L)
                }

                if (activeIsMultiplayer) {
                    val remotes = multiplayerCoordinator.remoteRacerStates.value
                    if (remotes.isNotEmpty()) {
                        sim.applyRemoteRacerStates(remotes)
                    }
                    val incomingTakedowns = multiplayerCoordinator.drainTakedownEvents()
                    for ((attackerId, victimId) in incomingTakedowns) {
                        sim.applyRemoteTakedown(attackerId, victimId)
                    }
                }

                sim.step(dt, rawInput)

                val ping = if (activeIsMultiplayer) lobbyState.value.pingMs else -1
                val hud = sim.getHudState(pingMs = ping)

                // Countdown audio beeps
                if (sim.phase == RacePhase.COUNTDOWN && sim.phase == lastCountdownPhase) {
                    if (hud.countdownNumber in 1..3 && hud.countdownNumber != lastCountdownNumber) {
                        lastCountdownNumber = hud.countdownNumber
                        audioEngine.playCountdownBeep(isGo = false)
                    }
                } else if (lastCountdownPhase == RacePhase.COUNTDOWN && sim.phase == RacePhase.RACING) {
                    lastCountdownPhase = RacePhase.RACING
                    lastCountdownNumber = 0
                    audioEngine.playCountdownBeep(isGo = true)
                    inputController.vibratePulse(appContext, 45L)
                }

                // Stunt popup chimes & tactile feedback
                val popup = hud.activePopup
                if (popup != null && popup.id != lastPopupId) {
                    lastPopupId = popup.id
                    audioEngine.playStuntChime(popup.symbol)
                    val vibMs = when (popup.symbol) {
                        StuntSymbol.SHOCKWAVE -> 55L
                        StuntSymbol.TAKEDOWN -> 65L
                        StuntSymbol.BARREL_ROLL, StuntSymbol.FLAT_SPIN -> 35L
                        StuntSymbol.PERFECT_NITRO -> 28L
                        else -> 0L
                    }
                    if (vibMs > 0L) {
                        inputController.vibratePulse(appContext, vibMs)
                    }
                }

                if (activeIsMultiplayer && currentScreen == AppScreen.RACING) {
                    val playerSnapshot = sim.getPlayerRacer()
                    multiplayerCoordinator.sendLocalRacerState(playerSnapshot)
                    if (lobbyState.value.isHost) {
                        val aiStates = sim.getAiRacersSnapshot()
                        if (aiStates.isNotEmpty()) {
                            multiplayerCoordinator.sendHostAiRacerStates(aiStates)
                        }
                    }
                    val localId = playerSnapshot.id
                    for ((attackerId, victimId) in sim.drainOutgoingTakedowns()) {
                        if (attackerId == localId) {
                            multiplayerCoordinator.sendTakedown(victimId)
                        }
                    }
                }

                if (currentScreen == AppScreen.RACING) {
                    audioEngine.updateTelemetry(sim.getAudioTelemetry())
                }

                renderer.updateRaceFrame(
                    racers = sim.getRacersSnapshot(),
                    events = sim.drainParticleEvents(),
                    activeBottleIds = sim.getActiveBottleIds(),
                    phase = sim.phase,
                    countdownNumber = hud.countdownNumber,
                    timeMs = hud.raceTimeMs
                )

                val nowNs = System.nanoTime()
                if (nowNs - lastHudPublishNs >= 32_000_000L || sim.isFinished()) {
                    lastHudPublishNs = nowNs
                    _hudState.value = hud
                }

                if (sim.isFinished() && !raceFinishHandled) {
                    raceFinishHandled = true
                    handleRaceFinished(sim)
                }
            }
        }
    }

    private fun handleRaceFinished(sim: RaceSimulation) {
        val currentProfile = _profile.value
        val trackId = sim.trackSpec.id
        val prevBest = currentProfile.bestTimesMs[trackId]
        val result = sim.buildRaceResult(currentProfile.connectionMode, prevBest)
        val ghostFrames = sim.getRecordedGhostFrames()
        val playerEliminated = result.standings.firstOrNull { it.isPlayer }?.eliminated == true

        if (activeIsMultiplayer) {
            multiplayerCoordinator.sendRaceFinish(result.totalTimeMs)
        }

        mainHandler.post {
            tiltSensorHandler.stop()
            inputController.resetControls(resetSequences = false)

            val p = _profile.value
            val updatedBestTimes = p.bestTimesMs.toMutableMap()
            val updatedStars = p.trackStars.toMutableMap()

            val prevStars = updatedStars[trackId] ?: 0
            if (result.starsEarned > prevStars) {
                updatedStars[trackId] = result.starsEarned
            }
            val shouldSaveTime = !playerEliminated && result.totalTimeMs > 0L &&
                (prevBest == null || result.totalTimeMs < prevBest)
            if (shouldSaveTime) {
                updatedBestTimes[trackId] = result.totalTimeMs
                if (ghostFrames.isNotEmpty()) {
                    scope.launch(Dispatchers.IO) {
                        profileRepository.saveGhost(trackId, ghostFrames)
                    }
                }
            } else if (!playerEliminated && ghostFrames.isNotEmpty() && p.bestTimesMs[trackId] == null) {
                scope.launch(Dispatchers.IO) {
                    profileRepository.saveGhost(trackId, ghostFrames)
                }
            }

            val updatedProfile = p.copy(
                credits = p.credits + result.coinsEarned,
                bestTimesMs = updatedBestTimes,
                trackStars = updatedStars,
                completedMissions = p.completedMissions + 1
            )
            _profile.value = updatedProfile
            profileRepository.saveProfile(updatedProfile)

            if (p.connectionMode == ConnectionMode.ONLINE && !playerEliminated && result.totalTimeMs > 0L) {
                scope.launch(Dispatchers.IO) {
                    multiplayerCoordinator.submitOnlineScore(
                        trackId = trackId,
                        badge = p.badge,
                        carId = sim.playerCarId,
                        timeMs = result.totalTimeMs,
                        ghostFrames = if (shouldSaveTime || prevBest == null) ghostFrames else emptyList()
                    )
                }
            }

            _raceResult.value = result
            _screen.value = AppScreen.RESULTS
            audioEngine.pause()
            startAdSession(
                placement = AdPlacementType.POST_MISSION_INTERSTITIAL,
                target = AdRewardTarget.PostMissionContinue
            )
        }
    }

    // -------------------------------------------------------------------------
    // Showroom & Navigation
    // -------------------------------------------------------------------------

    private fun syncShowroomCar() {
        val p = _profile.value
        val carId = _browsingCarId.value
        val savedCustom = currentCarSavedCustomization(p, carId)
        val activeCustom = if (_screen.value == AppScreen.GARAGE) {
            _garagePreviewCustomization.value ?: savedCustom
        } else {
            savedCustom
        }
        renderer.setShowroomMode(
            carId = carId,
            paintArgb = activeCustom.paintArgb,
            underglowArgb = activeCustom.underglowArgb,
            garageFocus = _screen.value == AppScreen.GARAGE,
            wheelStyle = activeCustom.wheelStyle,
            diffuserStyle = activeCustom.diffuserStyle,
            lightKitStyle = activeCustom.lightKitStyle
        )
    }

    fun onShowroomDrag(dx: Float, dy: Float) {
        renderer.onShowroomTouchDrag(dx, dy)
    }

    fun prevCar() {
        audioEngine.playUiClick()
        _garagePreviewCustomization.value = null
        _browsingCarId.value = SupercarCatalog.previous(_browsingCarId.value).id
        if (_screen.value == AppScreen.HOME && _profile.value.unlockedCars.contains(_browsingCarId.value)) {
            equipCar(_browsingCarId.value)
        }
        syncShowroomCar()
    }

    fun nextCar() {
        audioEngine.playUiClick()
        _garagePreviewCustomization.value = null
        _browsingCarId.value = SupercarCatalog.next(_browsingCarId.value).id
        if (_screen.value == AppScreen.HOME && _profile.value.unlockedCars.contains(_browsingCarId.value)) {
            equipCar(_browsingCarId.value)
        }
        syncShowroomCar()
    }

    private fun equipCar(carId: SupercarId) {
        val p = _profile.value
        if (p.selectedCarId == carId || !p.unlockedCars.contains(carId)) return
        val updated = p.copy(selectedCarId = carId)
        _profile.value = updated
        profileRepository.saveProfile(updated)
        syncMultiplayerPlayerConfig(updated)
    }

    fun openGarage() {
        audioEngine.playUiClick()
        _showHomeSettings.value = false
        _garagePreviewCustomization.value = null
        _screen.value = AppScreen.GARAGE
        syncShowroomCar()
    }

    fun openTrackSelect() {
        audioEngine.playUiClick()
        _showHomeSettings.value = false
        _screen.value = AppScreen.TRACK_SELECT
        if (_profile.value.connectionMode == ConnectionMode.ONLINE) {
            loadLeaderboard(_profile.value.selectedTrackId)
        }
    }

    fun openMultiplayerLobby() {
        audioEngine.playUiClick()
        _showHomeSettings.value = false
        mpLaunchTriggered = false
        _screen.value = AppScreen.MULTIPLAYER_LOBBY
        syncMultiplayerPlayerConfig(_profile.value)
        if (_profile.value.connectionMode == ConnectionMode.OFFLINE) {
            multiplayerCoordinator.startLanDiscovery()
        } else {
            scope.launch {
                multiplayerCoordinator.checkOnlineHealth()
            }
        }
    }

    fun returnHome() {
        audioEngine.playUiClick()
        launchRaceJob?.cancel()
        tiltSensorHandler.stop()
        inputController.resetControls(resetSequences = true)
        if (activeIsMultiplayer || _screen.value == AppScreen.MULTIPLAYER_LOBBY) {
            multiplayerCoordinator.stopLanDiscovery()
            multiplayerCoordinator.leaveRoom()
        }
        mpLaunchTriggered = false
        synchronized(simLock) {
            activeSimulation = null
            activeIsMultiplayer = false
        }
        audioEngine.updateTelemetry(AudioTelemetry(phase = RacePhase.COUNTDOWN, throttle = 0f))
        audioEngine.resume()
        _raceResult.value = null
        _showHomeSettings.value = false
        _garagePreviewCustomization.value = null
        _browsingCarId.value = _profile.value.selectedCarId
        _screen.value = AppScreen.HOME
        syncShowroomCar()
    }

    // -------------------------------------------------------------------------
    // Garage Customization, Upgrades & Rewarded Ads
    // -------------------------------------------------------------------------

    private fun isPaintUnlocked(p: PlayerProfile, carId: SupercarId, paintArgb: Int): Boolean {
        val paintId = CosmeticCatalog.paintIdForArgb(paintArgb) ?: return true
        val defaultCarPaintId = CosmeticCatalog.paintIdForArgb(SupercarCatalog.get(carId).defaultPaintArgb)
        return paintId in p.unlockedCosmetics || paintId == defaultCarPaintId
    }

    fun selectPaint(paintArgb: Int) {
        audioEngine.playUiClick()
        val carId = _browsingCarId.value
        val p = _profile.value
        val savedCustom = currentCarSavedCustomization(p, carId)
        if (isPaintUnlocked(p, carId, paintArgb)) {
            val nextSaved = savedCustom.copy(paintArgb = paintArgb)
            val map = p.customizations.toMutableMap()
            map[carId] = nextSaved
            val updated = p.copy(customizations = map)
            _profile.value = updated
            profileRepository.saveProfile(updated)
            val prevPreview = _garagePreviewCustomization.value
            _garagePreviewCustomization.value = if (prevPreview == null) {
                null
            } else {
                val merged = prevPreview.copy(paintArgb = paintArgb)
                if (merged == nextSaved) null else merged
            }
            syncMultiplayerPlayerConfig(updated)
        } else {
            val base = _garagePreviewCustomization.value ?: savedCustom
            _garagePreviewCustomization.value = base.copy(paintArgb = paintArgb)
        }
        syncShowroomCar()
    }

    fun selectUnderglow(underglowArgb: Int) {
        audioEngine.playUiClick()
        val carId = _browsingCarId.value
        val p = _profile.value
        val savedCustom = currentCarSavedCustomization(p, carId)
        val nextSaved = savedCustom.copy(underglowArgb = underglowArgb)
        val map = p.customizations.toMutableMap()
        map[carId] = nextSaved
        val updated = p.copy(customizations = map)
        _profile.value = updated
        profileRepository.saveProfile(updated)
        val prevPreview = _garagePreviewCustomization.value
        if (prevPreview != null) {
            val merged = prevPreview.copy(underglowArgb = underglowArgb)
            _garagePreviewCustomization.value = if (merged == nextSaved) null else merged
        }
        syncMultiplayerPlayerConfig(updated)
        syncShowroomCar()
    }

    fun selectWheel(style: WheelStyle) {
        audioEngine.playUiClick()
        val carId = _browsingCarId.value
        val p = _profile.value
        val savedCustom = currentCarSavedCustomization(p, carId)
        val itemId = CosmeticCatalog.wheelItemId(style)
        if (itemId in p.unlockedCosmetics) {
            val nextSaved = savedCustom.copy(wheelStyle = style)
            val map = p.customizations.toMutableMap()
            map[carId] = nextSaved
            val updated = p.copy(customizations = map)
            _profile.value = updated
            profileRepository.saveProfile(updated)
            val prevPreview = _garagePreviewCustomization.value
            _garagePreviewCustomization.value = if (prevPreview == null) {
                null
            } else {
                val merged = prevPreview.copy(wheelStyle = style)
                if (merged == nextSaved) null else merged
            }
            syncMultiplayerPlayerConfig(updated)
        } else {
            val base = _garagePreviewCustomization.value ?: savedCustom
            _garagePreviewCustomization.value = base.copy(wheelStyle = style)
        }
        syncShowroomCar()
    }

    fun selectDiffuser(style: DiffuserStyle) {
        audioEngine.playUiClick()
        val carId = _browsingCarId.value
        val p = _profile.value
        val savedCustom = currentCarSavedCustomization(p, carId)
        val itemId = CosmeticCatalog.diffuserItemId(style)
        if (itemId in p.unlockedCosmetics) {
            val nextSaved = savedCustom.copy(diffuserStyle = style)
            val map = p.customizations.toMutableMap()
            map[carId] = nextSaved
            val updated = p.copy(customizations = map)
            _profile.value = updated
            profileRepository.saveProfile(updated)
            val prevPreview = _garagePreviewCustomization.value
            _garagePreviewCustomization.value = if (prevPreview == null) {
                null
            } else {
                val merged = prevPreview.copy(diffuserStyle = style)
                if (merged == nextSaved) null else merged
            }
            syncMultiplayerPlayerConfig(updated)
        } else {
            val base = _garagePreviewCustomization.value ?: savedCustom
            _garagePreviewCustomization.value = base.copy(diffuserStyle = style)
        }
        syncShowroomCar()
    }

    fun selectLightKit(style: LightKitStyle) {
        audioEngine.playUiClick()
        val carId = _browsingCarId.value
        val p = _profile.value
        val savedCustom = currentCarSavedCustomization(p, carId)
        val itemId = CosmeticCatalog.lightItemId(style)
        if (itemId in p.unlockedCosmetics) {
            val nextSaved = savedCustom.copy(
                lightKitStyle = style,
                underglowArgb = style.underglowArgb
            )
            val map = p.customizations.toMutableMap()
            map[carId] = nextSaved
            val updated = p.copy(customizations = map)
            _profile.value = updated
            profileRepository.saveProfile(updated)
            val prevPreview = _garagePreviewCustomization.value
            _garagePreviewCustomization.value = if (prevPreview == null) {
                null
            } else {
                val merged = prevPreview.copy(
                    lightKitStyle = style,
                    underglowArgb = style.underglowArgb
                )
                if (merged == nextSaved) null else merged
            }
            syncMultiplayerPlayerConfig(updated)
        } else {
            val base = _garagePreviewCustomization.value ?: savedCustom
            _garagePreviewCustomization.value = base.copy(
                lightKitStyle = style,
                underglowArgb = style.underglowArgb
            )
        }
        syncShowroomCar()
    }

    fun watchAdForCosmetic(category: CosmeticCategory, itemId: String) {
        if (_adSession.value != null) return
        val reqSec = CosmeticCatalog.requiredAdSecondsForItem(itemId)
        if (reqSec <= 0) return
        audioEngine.playUiClick()
        audioEngine.pause()
        val placement = if (reqSec >= 60) {
            AdPlacementType.REWARDED_PURCHASE_60S
        } else {
            AdPlacementType.REWARDED_PURCHASE_30S
        }
        startAdSession(
            placement = placement,
            target = AdRewardTarget.UnlockCosmetic(
                carId = _browsingCarId.value,
                category = category,
                itemId = itemId,
                requiredSeconds = reqSec
            )
        )
    }

    fun watchAdForSupercar() {
        if (_adSession.value != null) return
        val carId = _browsingCarId.value
        if (carId in _profile.value.unlockedCars) return
        audioEngine.playUiClick()
        audioEngine.pause()
        startAdSession(
            placement = AdPlacementType.REWARDED_PURCHASE_60S,
            target = AdRewardTarget.UnlockSupercar(carId = carId, requiredSeconds = 60)
        )
    }

    // -------------------------------------------------------------------------
    // Ad Playback State Machine Handlers
    // -------------------------------------------------------------------------

    private fun startAdSession(placement: AdPlacementType, target: AdRewardTarget) {
        val creative = adAdapter.nextCreative(placement)
        _adSession.value = adStateMachine.startSession(placement, target, creative)
    }

    fun onAdTick() {
        _adSession.value = adStateMachine.tick()
    }

    fun onAdSkipPostMission() {
        if (adStateMachine.trySkip()) {
            val p = _profile.value
            val updated = p.copy(adsWatchedCount = p.adsWatchedCount + 1)
            _profile.value = updated
            profileRepository.saveProfile(updated)
            adStateMachine.clear()
            _adSession.value = null
            audioEngine.playUiClick()
            audioEngine.resume()
        }
    }

    fun onAdClaimOrContinue() {
        val snap = adStateMachine.currentSnapshot() ?: return
        val reward = adStateMachine.claimReward(snap.sessionId) ?: return
        adAdapter.onAdCompleted(snap.sessionId, snap.placement)

        val p = _profile.value
        when (reward) {
            is AdRewardTarget.PostMissionContinue -> {
                val updated = p.copy(adsWatchedCount = p.adsWatchedCount + 1)
                _profile.value = updated
                profileRepository.saveProfile(updated)
            }
            is AdRewardTarget.UnlockCosmetic -> {
                val nextUnlocked = p.unlockedCosmetics.toMutableSet().apply { add(reward.itemId) }
                val savedCustom = currentCarSavedCustomization(p, reward.carId)
                val equippedCustom = when (reward.category) {
                    CosmeticCategory.PAINT -> {
                        val paintArgb = CosmeticCatalog.paintById(reward.itemId)?.argb ?: savedCustom.paintArgb
                        savedCustom.copy(paintArgb = paintArgb)
                    }
                    CosmeticCategory.WHEELS -> {
                        val wheel = CosmeticCatalog.wheelStyleFromId(reward.itemId) ?: savedCustom.wheelStyle
                        savedCustom.copy(wheelStyle = wheel)
                    }
                    CosmeticCategory.DIFFUSER -> {
                        val diffuser = CosmeticCatalog.diffuserStyleFromId(reward.itemId) ?: savedCustom.diffuserStyle
                        savedCustom.copy(diffuserStyle = diffuser)
                    }
                    CosmeticCategory.LIGHTS -> {
                        val kit = CosmeticCatalog.lightKitFromId(reward.itemId) ?: savedCustom.lightKitStyle
                        savedCustom.copy(lightKitStyle = kit, underglowArgb = kit.underglowArgb)
                    }
                }
                val nextCustoms = p.customizations.toMutableMap().apply { put(reward.carId, equippedCustom) }
                val updated = p.copy(
                    unlockedCosmetics = nextUnlocked,
                    customizations = nextCustoms,
                    adsWatchedCount = p.adsWatchedCount + 1
                )
                _profile.value = updated
                profileRepository.saveProfile(updated)
                _garagePreviewCustomization.value = null
                syncMultiplayerPlayerConfig(updated)
                syncShowroomCar()
                inputController.vibratePulse(appContext, 40L)
            }
            is AdRewardTarget.UnlockSupercar -> {
                val nextUnlockedCars = p.unlockedCars.toMutableSet().apply { add(reward.carId) }
                val updated = p.copy(
                    unlockedCars = nextUnlockedCars,
                    selectedCarId = reward.carId,
                    adsWatchedCount = p.adsWatchedCount + 1
                )
                _profile.value = updated
                profileRepository.saveProfile(updated)
                _garagePreviewCustomization.value = null
                syncMultiplayerPlayerConfig(updated)
                syncShowroomCar()
                inputController.vibratePulse(appContext, 45L)
            }
        }

        adStateMachine.clear()
        _adSession.value = null
        audioEngine.playUiClick()
        audioEngine.resume()
    }

    fun onAdRequestAbandon() {
        _adSession.value = adStateMachine.requestAbandon()
    }

    fun onAdCancelAbandon() {
        _adSession.value = adStateMachine.cancelAbandon()
    }

    fun onAdConfirmAbandon() {
        adStateMachine.confirmAbandon()
        adStateMachine.clear()
        _adSession.value = null
        audioEngine.playUiClick()
        audioEngine.resume()
    }

    fun upgradeStat(stat: UpgradeStat) {
        val carId = _browsingCarId.value
        val p = _profile.value
        if (!p.unlockedCars.contains(carId)) return
        val spec = SupercarCatalog.get(carId)
        val cur = p.upgrades[carId] ?: CarUpgradeState()
        val level = when (stat) {
            UpgradeStat.SPEED -> cur.speedLevel
            UpgradeStat.ACCEL -> cur.accelLevel
            UpgradeStat.HANDLING -> cur.handlingLevel
            UpgradeStat.NITRO -> cur.nitroLevel
        }
        if (level >= 5) return
        val cost = defaultUpgradeCost(spec.carClass, level)
        if (p.credits < cost) return

        val nextState = when (stat) {
            UpgradeStat.SPEED -> cur.copy(speedLevel = level + 1)
            UpgradeStat.ACCEL -> cur.copy(accelLevel = level + 1)
            UpgradeStat.HANDLING -> cur.copy(handlingLevel = level + 1)
            UpgradeStat.NITRO -> cur.copy(nitroLevel = level + 1)
        }
        val map = p.upgrades.toMutableMap()
        map[carId] = nextState
        val updated = p.copy(credits = p.credits - cost, upgrades = map)
        _profile.value = updated
        profileRepository.saveProfile(updated)
        audioEngine.playUiClick()
        inputController.vibratePulse(appContext, 25L)
    }

    fun unlockOrSelectCar() {
        val carId = _browsingCarId.value
        val p = _profile.value
        val spec = SupercarCatalog.get(carId)
        if (p.unlockedCars.contains(carId)) {
            audioEngine.playUiClick()
            val updated = p.copy(selectedCarId = carId)
            _profile.value = updated
            profileRepository.saveProfile(updated)
            syncMultiplayerPlayerConfig(updated)
            syncShowroomCar()
        } else if (p.credits >= spec.unlockPrice) {
            val nextUnlocked = p.unlockedCars.toMutableSet().apply { add(carId) }
            val updated = p.copy(
                credits = p.credits - spec.unlockPrice,
                unlockedCars = nextUnlocked,
                selectedCarId = carId
            )
            _profile.value = updated
            profileRepository.saveProfile(updated)
            syncMultiplayerPlayerConfig(updated)
            audioEngine.playStuntChime(StuntSymbol.PERFECT_NITRO)
            inputController.vibratePulse(appContext, 45L)
            syncShowroomCar()
        }
    }

    // -------------------------------------------------------------------------
    // Tracks & Leaderboards
    // -------------------------------------------------------------------------

    fun selectTrack(trackId: TrackId) {
        audioEngine.playUiClick()
        val updated = _profile.value.copy(selectedTrackId = trackId)
        _profile.value = updated
        profileRepository.saveProfile(updated)
        if (updated.connectionMode == ConnectionMode.ONLINE) {
            loadLeaderboard(trackId)
        }
    }

    fun selectRaceMode(raceMode: RaceMode) {
        audioEngine.playUiClick()
        val updated = _profile.value.copy(selectedRaceMode = raceMode)
        _profile.value = updated
        _currentRaceMode.value = raceMode
        profileRepository.saveProfile(updated)
    }

    fun loadLeaderboard(trackId: TrackId) {
        leaderboardJob?.cancel()
        if (_profile.value.connectionMode != ConnectionMode.ONLINE) {
            _leaderboardEntries.value = emptyList()
            _leaderboardLoading.value = false
            return
        }
        _leaderboardLoading.value = true
        leaderboardJob = scope.launch {
            val entries = withTimeoutOrNull(3500L) {
                multiplayerCoordinator.fetchLeaderboard(trackId)
            } ?: emptyList()
            _leaderboardEntries.value = entries
            _leaderboardLoading.value = false
        }
    }

    // -------------------------------------------------------------------------
    // Launching & Controlling Races
    // -------------------------------------------------------------------------

    fun launchSinglePlayerRace(
        trackId: TrackId = _profile.value.selectedTrackId,
        raceMode: RaceMode = _profile.value.selectedRaceMode
    ) {
        audioEngine.playUiClick()
        val p = _profile.value
        val activeCar = if (p.unlockedCars.contains(_browsingCarId.value)) {
            _browsingCarId.value
        } else {
            p.selectedCarId
        }
        if (activeCar != p.selectedCarId) {
            equipCar(activeCar)
        }

        launchRaceJob?.cancel()
        launchRaceJob = scope.launch {
            val ghost = if (p.connectionMode == ConnectionMode.ONLINE) {
                val remoteGhost = withTimeoutOrNull(850L) {
                    multiplayerCoordinator.fetchOnlineGhost(trackId)
                }.orEmpty()
                remoteGhost.ifEmpty { profileRepository.loadGhost(trackId) }
            } else {
                profileRepository.loadGhost(trackId)
            }
            startRaceInternal(
                trackId = trackId,
                raceMode = raceMode,
                isMultiplayer = false,
                lobbyPlayers = emptyList(),
                ghostFrames = ghost
            )
        }
    }

    private fun startRaceInternal(
        trackId: TrackId,
        raceMode: RaceMode,
        isMultiplayer: Boolean,
        lobbyPlayers: List<LobbyPlayer>,
        ghostFrames: List<GhostFrame>
    ) {
        val p = _profile.value
        val carId = p.selectedCarId
        val upgrades = p.upgrades[carId] ?: CarUpgradeState()
        val custom = currentCarSavedCustomization(p, carId)
        val trackSpec = TrackCatalog.get(trackId)

        val sim = RaceSimulation(
            trackSpec = trackSpec,
            raceMode = raceMode,
            playerCarId = carId,
            playerUpgrades = upgrades,
            playerPaintArgb = custom.paintArgb,
            playerUnderglowArgb = custom.underglowArgb,
            playerBadge = p.badge,
            isMultiplayer = isMultiplayer,
            lobbyPlayers = lobbyPlayers,
            ghostFrames = ghostFrames,
            playerWheelStyle = custom.wheelStyle,
            playerDiffuserStyle = custom.diffuserStyle,
            playerLightKitStyle = custom.lightKitStyle
        )

        inputController.resetControls(resetSequences = true)
        synchronized(simLock) {
            activeSimulation = sim
            activeIsMultiplayer = isMultiplayer
            activeTrackId = trackId
            activeRaceMode = raceMode
            lastCameraToggleSeq = 0
            lastCountdownPhase = RacePhase.COUNTDOWN
            lastCountdownNumber = -1
            lastPopupId = 0L
            lastHudPublishNs = 0L
            raceFinishHandled = false
        }

        _raceResult.value = null
        _currentRaceMode.value = raceMode
        _hudState.value = sim.getHudState(if (isMultiplayer) lobbyState.value.pingMs else -1)
        renderer.startRaceTrack(trackSpec)
        renderer.updateRaceFrame(
            racers = sim.getRacersSnapshot(),
            events = emptyList(),
            activeBottleIds = sim.getActiveBottleIds(),
            phase = sim.phase,
            countdownNumber = 3,
            timeMs = 0L
        )
        _screen.value = AppScreen.RACING
        audioEngine.start()
        audioEngine.resume()
        audioEngine.playCountdownBeep(isGo = false)
        lastCountdownNumber = 3
        if (p.controlMode == ControlMode.TILT_GYRO) {
            tiltSensorHandler.start()
        } else {
            tiltSensorHandler.stop()
        }
    }

    fun pauseRace() {
        if (_screen.value != AppScreen.RACING) return
        audioEngine.playUiClick()
        inputController.resetControls(resetSequences = false)
        tiltSensorHandler.stop()
        audioEngine.pause()
        _screen.value = AppScreen.PAUSED
    }

    fun resumeRace() {
        if (_screen.value != AppScreen.PAUSED) return
        audioEngine.playUiClick()
        audioEngine.resume()
        if (_profile.value.controlMode == ControlMode.TILT_GYRO) {
            tiltSensorHandler.start()
        }
        _screen.value = AppScreen.RACING
    }

    fun restartRace() {
        audioEngine.playUiClick()
        if (activeIsMultiplayer) {
            multiplayerCoordinator.leaveRoom()
            mpLaunchTriggered = false
            openMultiplayerLobby()
            return
        }
        launchSinglePlayerRace(activeTrackId, activeRaceMode)
    }

    fun nextTrackRace() {
        audioEngine.playUiClick()
        val all = TrackCatalog.allTracks
        val idx = all.indexOfFirst { it.id == activeTrackId }
        val nextTrack = all[(idx + 1) % all.size].id
        selectTrack(nextTrack)
        if (activeIsMultiplayer) {
            multiplayerCoordinator.leaveRoom()
            mpLaunchTriggered = false
            openMultiplayerLobby()
        } else {
            launchSinglePlayerRace(nextTrack, activeRaceMode)
        }
    }

    // -------------------------------------------------------------------------
    // Live Race Input Forwarding
    // -------------------------------------------------------------------------

    fun onTouchSteerChange(leftHeld: Boolean, rightHeld: Boolean) {
        inputController.setTouchSteer(leftHeld, rightHeld)
    }

    fun onWheelSteerChange(steerNormalized: Float) {
        inputController.setWheelSteer(steerNormalized)
    }

    fun onGasChange(held: Boolean) {
        inputController.setGasHeld(held)
    }

    fun onDriftBrakeChange(held: Boolean) {
        inputController.setDriftBrakeHeld(held)
    }

    fun onNitroTap() {
        inputController.triggerNitroTap()
        inputController.vibratePulse(appContext, 20L)
    }

    fun onToggleCamera() {
        inputController.triggerCameraToggle()
    }

    // -------------------------------------------------------------------------
    // Settings & Connectivity
    // -------------------------------------------------------------------------

    fun setHomeSettingsVisible(visible: Boolean) {
        audioEngine.playUiClick()
        _showHomeSettings.value = visible
    }

    fun toggleConnectionMode() {
        audioEngine.playUiClick()
        val p = _profile.value
        val nextMode = if (p.connectionMode == ConnectionMode.ONLINE) {
            ConnectionMode.OFFLINE
        } else {
            ConnectionMode.ONLINE
        }
        val updated = p.copy(connectionMode = nextMode)
        _profile.value = updated
        profileRepository.saveProfile(updated)
        multiplayerCoordinator.setConnectionMode(nextMode, updated.serverUrl)
        if (nextMode == ConnectionMode.ONLINE) {
            refreshSecurityPatchStatus()
        }
        if (_screen.value == AppScreen.MULTIPLAYER_LOBBY) {
            if (nextMode == ConnectionMode.OFFLINE) {
                multiplayerCoordinator.startLanDiscovery()
            } else {
                multiplayerCoordinator.stopLanDiscovery()
                scope.launch { multiplayerCoordinator.checkOnlineHealth() }
            }
        }
    }

    fun updateServerUrl(url: String) {
        val cleaned = url.trim().ifEmpty { "http://10.0.2.2:8080" }
        val p = _profile.value
        val updated = p.copy(serverUrl = cleaned)
        _profile.value = updated
        profileRepository.saveProfile(updated)
        multiplayerCoordinator.setConnectionMode(updated.connectionMode, cleaned)
        if (updated.connectionMode == ConnectionMode.ONLINE) {
            scope.launch { multiplayerCoordinator.checkOnlineHealth() }
            refreshSecurityPatchStatus()
        }
    }

    fun selectControlMode(mode: ControlMode) {
        audioEngine.playUiClick()
        val updated = _profile.value.copy(controlMode = mode)
        _profile.value = updated
        profileRepository.saveProfile(updated)
        inputController.setControlMode(mode)
        if (_screen.value == AppScreen.RACING) {
            if (mode == ControlMode.TILT_GYRO) tiltSensorHandler.start() else tiltSensorHandler.stop()
        }
    }

    fun toggleAutoAccel() {
        audioEngine.playUiClick()
        val next = !_profile.value.autoAccel
        val updated = _profile.value.copy(autoAccel = next)
        _profile.value = updated
        profileRepository.saveProfile(updated)
        inputController.setAutoAccel(next)
    }

    fun changeTiltSensitivity(value: Float) {
        val clamped = value.coerceIn(0.4f, 2.2f)
        val updated = _profile.value.copy(tiltSensitivity = clamped)
        _profile.value = updated
        profileRepository.saveProfile(updated)
        tiltSensorHandler.setSensitivity(clamped)
    }

    fun toggleSound() {
        val next = !_profile.value.soundEnabled
        val updated = _profile.value.copy(soundEnabled = next)
        _profile.value = updated
        profileRepository.saveProfile(updated)
        audioEngine.setMuted(!next)
        if (next) audioEngine.playUiClick()
    }

    fun toggleGraphicsQuality() {
        audioEngine.playUiClick()
        val next = if (_profile.value.graphicsQuality == GraphicsQuality.ULTRA) {
            GraphicsQuality.HIGH
        } else {
            GraphicsQuality.ULTRA
        }
        val updated = _profile.value.copy(graphicsQuality = next)
        _profile.value = updated
        profileRepository.saveProfile(updated)
        renderer.setGraphicsQuality(next)
    }

    // -------------------------------------------------------------------------
    // Multiplayer Actions
    // -------------------------------------------------------------------------

    fun quickMatch() {
        audioEngine.playUiClick()
        mpLaunchTriggered = false
        syncMultiplayerPlayerConfig(_profile.value)
        val p = _profile.value
        multiplayerCoordinator.quickMatch(p.selectedTrackId, p.selectedRaceMode)
    }

    fun createMultiplayerRoom() {
        audioEngine.playUiClick()
        mpLaunchTriggered = false
        syncMultiplayerPlayerConfig(_profile.value)
        val p = _profile.value
        multiplayerCoordinator.createRoom(p.selectedTrackId, p.selectedRaceMode, fillAi = true)
    }

    fun joinOnlineRoom(code: String) {
        audioEngine.playUiClick()
        mpLaunchTriggered = false
        syncMultiplayerPlayerConfig(_profile.value)
        multiplayerCoordinator.joinOnlineRoom(code)
    }

    fun refreshLanDiscovery() {
        audioEngine.playUiClick()
        multiplayerCoordinator.startLanDiscovery()
    }

    fun joinLanRoom(room: DiscoveredLanRoom) {
        audioEngine.playUiClick()
        mpLaunchTriggered = false
        syncMultiplayerPlayerConfig(_profile.value)
        multiplayerCoordinator.joinLanRoom(room)
    }

    fun updateRoomTrack(trackId: TrackId) {
        audioEngine.playUiClick()
        val lobby = lobbyState.value
        multiplayerCoordinator.updateRoomSettings(trackId, lobby.raceMode, lobby.fillWithAi)
    }

    fun updateRoomMode(raceMode: RaceMode) {
        audioEngine.playUiClick()
        val lobby = lobbyState.value
        multiplayerCoordinator.updateRoomSettings(lobby.trackId, raceMode, lobby.fillWithAi)
    }

    fun toggleRoomFillAi() {
        audioEngine.playUiClick()
        val lobby = lobbyState.value
        multiplayerCoordinator.updateRoomSettings(lobby.trackId, lobby.raceMode, !lobby.fillWithAi)
    }

    fun toggleMultiplayerReady() {
        audioEngine.playUiClick()
        multiplayerCoordinator.toggleReady()
    }

    fun startMultiplayerRace() {
        audioEngine.playUiClick()
        multiplayerCoordinator.requestStartRace()
    }

    fun leaveMultiplayerRoom() {
        audioEngine.playUiClick()
        mpLaunchTriggered = false
        multiplayerCoordinator.leaveRoom()
        if (_profile.value.connectionMode == ConnectionMode.OFFLINE) {
            multiplayerCoordinator.startLanDiscovery()
        }
    }

    // -------------------------------------------------------------------------
    // Activity Lifecycle
    // -------------------------------------------------------------------------

    fun onResume() {
        audioEngine.start()
        if (_adSession.value != null) {
            _adSession.value = adStateMachine.resume()
            audioEngine.pause()
        } else {
            audioEngine.resume()
        }
        audioEngine.setMuted(!_profile.value.soundEnabled)
        if (_adSession.value == null &&
            _screen.value == AppScreen.RACING &&
            _profile.value.controlMode == ControlMode.TILT_GYRO
        ) {
            tiltSensorHandler.start()
        }
    }

    fun onPause() {
        inputController.resetControls(resetSequences = false)
        tiltSensorHandler.stop()
        if (_adSession.value != null) {
            _adSession.value = adStateMachine.pause()
        }
        if (_screen.value == AppScreen.RACING && _adSession.value == null) {
            _screen.value = AppScreen.PAUSED
        }
        audioEngine.pause()
    }

    fun onDestroy() {
        launchRaceJob?.cancel()
        leaderboardJob?.cancel()
        tiltSensorHandler.stop()
        audioEngine.release()
        multiplayerCoordinator.release()
        renderer.release()
        scope.cancel()
    }
}
