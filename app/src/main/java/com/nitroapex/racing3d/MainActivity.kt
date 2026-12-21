package com.nitroapex.racing3d

import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.nitroapex.racing3d.core.AppScreen
import com.nitroapex.racing3d.core.CarCustomization
import com.nitroapex.racing3d.core.CarUpgradeState
import com.nitroapex.racing3d.core.SupercarCatalog
import com.nitroapex.racing3d.core.TrackCatalog
import com.nitroapex.racing3d.ui.AdPlaybackOverlay
import com.nitroapex.racing3d.ui.GarageOverlay
import com.nitroapex.racing3d.ui.HomeShowroomOverlay
import com.nitroapex.racing3d.ui.MultiplayerLobbyOverlay
import com.nitroapex.racing3d.ui.NitroTheme
import com.nitroapex.racing3d.ui.PauseAndSettingsOverlay
import com.nitroapex.racing3d.ui.RaceHudOverlay
import com.nitroapex.racing3d.ui.RaceResultOverlay
import com.nitroapex.racing3d.ui.TrackSelectOverlay

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: GameViewModel
    private var glSurfaceView: GLSurfaceView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureFullscreenImmersive()

        viewModel = GameViewModel(applicationContext)

        setContent {
            val screen by viewModel.screen.collectAsState()
            val profile by viewModel.profile.collectAsState()
            val browsingCarId by viewModel.browsingCarId.collectAsState()
            val showHomeSettings by viewModel.showHomeSettings.collectAsState()
            val hudState by viewModel.hudState.collectAsState()
            val currentRaceMode by viewModel.currentRaceMode.collectAsState()
            val raceResult by viewModel.raceResult.collectAsState()
            val lobbyState by viewModel.lobbyState.collectAsState()
            val isOnlineHealthy by viewModel.serverHealthOnline.collectAsState()
            val leaderboardEntries by viewModel.leaderboardEntries.collectAsState()
            val leaderboardLoading by viewModel.leaderboardLoading.collectAsState()
            val liveTilt by viewModel.liveTiltNormalized.collectAsState()
            val adSession by viewModel.adSession.collectAsState()
            val securityStatus by viewModel.securityStatus.collectAsState()
            val garagePreview by viewModel.garagePreviewCustomization.collectAsState()

            val carSpec = SupercarCatalog.get(browsingCarId)
            val upgrades = profile.upgrades[browsingCarId] ?: CarUpgradeState()
            val customization = profile.customizations[browsingCarId] ?: CarCustomization(
                paintArgb = carSpec.defaultPaintArgb,
                underglowArgb = carSpec.defaultUnderglowArgb
            )
            val isUnlocked = profile.unlockedCars.contains(browsingCarId)
            val isSelectedCar = profile.selectedCarId == browsingCarId
            val selectedTrackSpec = TrackCatalog.get(profile.selectedTrackId)

            BackHandler(
                enabled = adSession == null && (screen != AppScreen.HOME || showHomeSettings)
            ) {
                when {
                    showHomeSettings -> viewModel.setHomeSettingsVisible(false)
                    screen == AppScreen.GARAGE -> viewModel.returnHome()
                    screen == AppScreen.TRACK_SELECT -> viewModel.returnHome()
                    screen == AppScreen.MULTIPLAYER_LOBBY -> {
                        if (lobbyState.inRoom) {
                            viewModel.leaveMultiplayerRoom()
                        } else {
                            viewModel.returnHome()
                        }
                    }
                    screen == AppScreen.RACING -> viewModel.pauseRace()
                    screen == AppScreen.PAUSED -> viewModel.resumeRace()
                    screen == AppScreen.RESULTS -> viewModel.returnHome()
                }
            }

            NitroTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            GLSurfaceView(ctx).apply {
                                setEGLContextClientVersion(3)
                                setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                                preserveEGLContextOnPause = true
                                setRenderer(viewModel.renderer)
                                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                                glSurfaceView = this
                            }
                        }
                    )

                    when (screen) {
                        AppScreen.HOME -> {
                            HomeShowroomOverlay(
                                carSpec = carSpec,
                                upgrades = upgrades,
                                isUnlocked = isUnlocked,
                                credits = profile.credits,
                                selectedTrackId = profile.selectedTrackId,
                                selectedTrackCode = selectedTrackSpec.code,
                                connectionMode = profile.connectionMode,
                                isOnlineHealthy = isOnlineHealthy,
                                soundEnabled = profile.soundEnabled,
                                onShowroomDrag = viewModel::onShowroomDrag,
                                onPrevCar = viewModel::prevCar,
                                onNextCar = viewModel::nextCar,
                                onToggleConnectionMode = viewModel::toggleConnectionMode,
                                onToggleSound = viewModel::toggleSound,
                                onOpenSettings = { viewModel.setHomeSettingsVisible(true) },
                                onSoloPlay = { viewModel.launchSinglePlayerRace() },
                                onMultiplayer = viewModel::openMultiplayerLobby,
                                onOpenGarage = viewModel::openGarage,
                                onOpenTracks = viewModel::openTrackSelect,
                                totalStars = profile.trackStars.values.sum(),
                                completedMissions = profile.completedMissions
                            )

                            if (showHomeSettings) {
                                PauseAndSettingsOverlay(
                                    isInRace = false,
                                    controlMode = profile.controlMode,
                                    autoAccel = profile.autoAccel,
                                    tiltSensitivity = profile.tiltSensitivity,
                                    soundEnabled = profile.soundEnabled,
                                    graphicsQuality = profile.graphicsQuality,
                                    onSelectControlMode = viewModel::selectControlMode,
                                    onToggleAutoAccel = viewModel::toggleAutoAccel,
                                    onChangeTiltSensitivity = viewModel::changeTiltSensitivity,
                                    onToggleSound = viewModel::toggleSound,
                                    onToggleGraphicsQuality = viewModel::toggleGraphicsQuality,
                                    onResumeOrClose = { viewModel.setHomeSettingsVisible(false) },
                                    securityStatus = securityStatus
                                )
                            }
                        }

                        AppScreen.GARAGE -> {
                            GarageOverlay(
                                carSpec = carSpec,
                                upgrades = upgrades,
                                customization = garagePreview ?: customization,
                                isUnlocked = isUnlocked,
                                isSelected = isSelectedCar,
                                credits = profile.credits,
                                unlockedCosmetics = profile.unlockedCosmetics,
                                onShowroomDrag = viewModel::onShowroomDrag,
                                onPrevCar = viewModel::prevCar,
                                onNextCar = viewModel::nextCar,
                                onSelectPaint = viewModel::selectPaint,
                                onSelectUnderglow = viewModel::selectUnderglow,
                                onSelectWheel = viewModel::selectWheel,
                                onSelectDiffuser = viewModel::selectDiffuser,
                                onSelectLightKit = viewModel::selectLightKit,
                                onWatchAdForCosmetic = viewModel::watchAdForCosmetic,
                                onWatchAdForSupercar = viewModel::watchAdForSupercar,
                                onUpgradeSpeed = { viewModel.upgradeStat(GameViewModel.UpgradeStat.SPEED) },
                                onUpgradeAccel = { viewModel.upgradeStat(GameViewModel.UpgradeStat.ACCEL) },
                                onUpgradeHandling = { viewModel.upgradeStat(GameViewModel.UpgradeStat.HANDLING) },
                                onUpgradeNitro = { viewModel.upgradeStat(GameViewModel.UpgradeStat.NITRO) },
                                onUnlockOrSelect = viewModel::unlockOrSelectCar,
                                onBack = viewModel::returnHome
                            )
                        }

                        AppScreen.TRACK_SELECT -> {
                            TrackSelectOverlay(
                                selectedTrackId = profile.selectedTrackId,
                                selectedRaceMode = profile.selectedRaceMode,
                                selectedCarSpec = SupercarCatalog.get(profile.selectedCarId),
                                trackStars = profile.trackStars,
                                bestTimesMs = profile.bestTimesMs,
                                connectionMode = profile.connectionMode,
                                leaderboardEntries = leaderboardEntries,
                                leaderboardLoading = leaderboardLoading,
                                onSelectTrack = viewModel::selectTrack,
                                onSelectRaceMode = viewModel::selectRaceMode,
                                onOpenLeaderboard = viewModel::loadLeaderboard,
                                onLaunchRace = { viewModel.launchSinglePlayerRace() },
                                onBack = viewModel::returnHome,
                                completedMissions = profile.completedMissions
                            )
                        }

                        AppScreen.MULTIPLAYER_LOBBY -> {
                            MultiplayerLobbyOverlay(
                                lobbyState = lobbyState,
                                selectedCarSpec = SupercarCatalog.get(profile.selectedCarId),
                                serverUrl = profile.serverUrl,
                                isOnlineHealthy = isOnlineHealthy,
                                onBack = viewModel::returnHome,
                                onToggleConnectionMode = viewModel::toggleConnectionMode,
                                onUpdateServerUrl = viewModel::updateServerUrl,
                                onQuickMatch = viewModel::quickMatch,
                                onCreateRoom = viewModel::createMultiplayerRoom,
                                onJoinOnlineRoom = viewModel::joinOnlineRoom,
                                onHostLanRoom = viewModel::createMultiplayerRoom,
                                onRefreshLanDiscovery = viewModel::refreshLanDiscovery,
                                onJoinLanRoom = viewModel::joinLanRoom,
                                onSelectTrack = viewModel::updateRoomTrack,
                                onSelectRaceMode = viewModel::updateRoomMode,
                                onToggleFillAi = viewModel::toggleRoomFillAi,
                                onToggleReady = viewModel::toggleMultiplayerReady,
                                onStartRace = viewModel::startMultiplayerRace,
                                onLeaveRoom = viewModel::leaveMultiplayerRoom
                            )
                        }

                        AppScreen.RACING -> {
                            RaceHudOverlay(
                                hudState = hudState,
                                raceMode = currentRaceMode,
                                controlMode = profile.controlMode,
                                autoAccel = profile.autoAccel,
                                liveTiltNormalized = liveTilt,
                                onTouchSteerChange = viewModel::onTouchSteerChange,
                                onWheelSteerChange = viewModel::onWheelSteerChange,
                                onGasChange = viewModel::onGasChange,
                                onDriftBrakeChange = viewModel::onDriftBrakeChange,
                                onNitroTap = viewModel::onNitroTap,
                                onToggleCamera = viewModel::onToggleCamera,
                                onPause = viewModel::pauseRace
                            )
                        }

                        AppScreen.PAUSED -> {
                            RaceHudOverlay(
                                hudState = hudState,
                                raceMode = currentRaceMode,
                                controlMode = profile.controlMode,
                                autoAccel = profile.autoAccel,
                                liveTiltNormalized = liveTilt,
                                onTouchSteerChange = { _, _ -> },
                                onWheelSteerChange = {},
                                onGasChange = {},
                                onDriftBrakeChange = {},
                                onNitroTap = {},
                                onToggleCamera = {},
                                onPause = {}
                            )
                            PauseAndSettingsOverlay(
                                isInRace = true,
                                controlMode = profile.controlMode,
                                autoAccel = profile.autoAccel,
                                tiltSensitivity = profile.tiltSensitivity,
                                soundEnabled = profile.soundEnabled,
                                graphicsQuality = profile.graphicsQuality,
                                onSelectControlMode = viewModel::selectControlMode,
                                onToggleAutoAccel = viewModel::toggleAutoAccel,
                                onChangeTiltSensitivity = viewModel::changeTiltSensitivity,
                                onToggleSound = viewModel::toggleSound,
                                onToggleGraphicsQuality = viewModel::toggleGraphicsQuality,
                                onResumeOrClose = viewModel::resumeRace,
                                onRestart = viewModel::restartRace,
                                onHome = viewModel::returnHome,
                                securityStatus = securityStatus
                            )
                        }

                        AppScreen.RESULTS -> {
                            val result = raceResult
                            if (result != null) {
                                RaceResultOverlay(
                                    result = result,
                                    onReplay = viewModel::restartRace,
                                    onNext = viewModel::nextTrackRace,
                                    onHome = viewModel::returnHome
                                )
                            }
                        }
                    }

                    val activeAd = adSession
                    if (activeAd != null) {
                        AdPlaybackOverlay(
                            snapshot = activeAd,
                            onTick = viewModel::onAdTick,
                            onSkipPostMission = viewModel::onAdSkipPostMission,
                            onClaimOrContinue = viewModel::onAdClaimOrContinue,
                            onRequestAbandon = viewModel::onAdRequestAbandon,
                            onCancelAbandon = viewModel::onAdCancelAbandon,
                            onConfirmAbandon = viewModel::onAdConfirmAbandon
                        )
                    }
                }
            }
        }
    }

    private fun configureFullscreenImmersive() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            configureFullscreenImmersive()
        }
    }

    override fun onResume() {
        super.onResume()
        glSurfaceView?.onResume()
        viewModel.onResume()
    }

    override fun onPause() {
        viewModel.onPause()
        glSurfaceView?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        viewModel.onDestroy()
        super.onDestroy()
    }
}
