package com.nitroapex.racing3d.engine

import android.opengl.EGL14
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import com.nitroapex.racing3d.core.BiomeVisuals
import com.nitroapex.racing3d.core.CameraMode
import com.nitroapex.racing3d.core.CosmeticCatalog
import com.nitroapex.racing3d.core.DiffuserStyle
import com.nitroapex.racing3d.core.GraphicsQuality
import com.nitroapex.racing3d.core.LightKitStyle
import com.nitroapex.racing3d.core.Mat4
import com.nitroapex.racing3d.core.MathUtil
import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.ParticleBurstEvent
import com.nitroapex.racing3d.core.RacePhase
import com.nitroapex.racing3d.core.RacerState
import com.nitroapex.racing3d.core.SceneryTheme
import com.nitroapex.racing3d.core.SupercarCatalog
import com.nitroapex.racing3d.core.SupercarId
import com.nitroapex.racing3d.core.TrackSpec
import com.nitroapex.racing3d.core.Vec3
import com.nitroapex.racing3d.core.WheelStyle
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Full OpenGL ES 3.0 (#version 300 es) renderer supporting both interactive 360-deg Showroom
 * (reflective studio floor + 3-point sweeping lights + live paint/underglow preview) and
 * full 3D Race rendering with FBO PostFX (ACES Filmic, radial speed blur, chromatic aberration,
 * bloom halo, vignette) and graceful direct-to-screen fallback if FBO allocation fails.
 */
class RacingGLRenderer : GLSurfaceView.Renderer {

    private val stateLock = Any()

    // Shared thread-safe control state
    private var inShowroomMode = true
    private var showroomCarId = SupercarId.NISSAN_GTR_NISMO
    private var showroomPaintArgb = SupercarCatalog.get(SupercarId.NISSAN_GTR_NISMO).defaultPaintArgb
    private var showroomUnderglowArgb = SupercarCatalog.get(SupercarId.NISSAN_GTR_NISMO).defaultUnderglowArgb
    private var showroomWheelStyle = WheelStyle.TWIN_5_SPOKE
    private var showroomDiffuserStyle = DiffuserStyle.STOCK_AERO
    private var showroomLightKitStyle = LightKitStyle.XENON_WHITE
    private var showroomGarageFocus = false

    private var graphicsQuality = GraphicsQuality.ULTRA
    private var fboScaleDirty = false
    private var adaptiveUltraScale = 1.0f
    private var smoothedFrameMs = 16.6f
    private var slowFrameStreak = 0
    private var stepCallback: ((dt: Float) -> Unit)? = null

    // Pending race state snapshot
    private var currentTrackSpec: TrackSpec? = null
    private var pendingTrackBuild: TrackBuildResult? = null
    private var trackBuildDirty = false
    private var particleClearPending = false
    private var latestRacers: List<RacerState> = emptyList()
    private val pendingEvents = ArrayList<ParticleBurstEvent>(32)
    private var latestActiveBottleIds: Set<Int> = emptySet()
    private var latestPhase: RacePhase = RacePhase.COUNTDOWN
    private var latestCountdownNumber: Int = 3
    private var latestRaceTimeMs: Long = 0L

    private var released = false

    // Pure-Kotlin engine subsystems (used on GLThread or guarded by stateLock)
    private val cameraController = CameraController()
    private val particleSystem = ParticleSystem()
    private val trackDataCache = HashMap<com.nitroapex.racing3d.core.TrackId, TrackBuildResult>()

    // Timing on GLThread
    private var lastFrameNs = 0L
    private var elapsedSec = 0f

    // Viewport & PostFX FBO
    private var viewportW = 1280
    private var viewportH = 720
    private var fboWidth = 1280
    private var fboHeight = 720
    private var fboId = 0
    private var fboColorTex = 0
    private var fboDepthRb = 0
    private var fboAvailable = false

    // Shader programs & cached uniform handles
    private var carProgram: CarProgram? = null
    private var trackProgram: TrackProgram? = null
    private var skyboxProgram: SkyboxProgram? = null
    private var sceneryProgram: SceneryProgram? = null
    private var particleProgram: ParticleProgram? = null
    private var postFxProgram: PostFxProgram? = null

    // Shared static GPU meshes
    private var skyDomeGl: GlMesh? = null
    private var showroomFloorGl: GlMesh? = null
    private var fullscreenQuadGl: GlMesh? = null
    private var particleAlphaGl: DynamicGlMesh? = null
    private var particleAddGl: DynamicGlMesh? = null

    // Cached supercar GPU meshes
    private class CarGlBundle(
        val meshSet: CarMeshSet,
        val bodyGl: GlMesh,
        val spoilerGl: GlMesh,
        val nitroConeGl: GlMesh,
        val underglowGl: GlMesh
    ) {
        fun release() {
            bodyGl.release()
            spoilerGl.release()
            nitroConeGl.release()
            underglowGl.release()
        }
    }

    private val carGlCache = HashMap<SupercarId, CarGlBundle>()
    private val wheelGlCache = HashMap<Pair<SupercarId, WheelStyle>, GlMesh>()
    private val diffuserGlCache = HashMap<Pair<SupercarId, DiffuserStyle>, GlMesh>()

    // Active track GPU meshes
    private var activeTrackData: TrackBuildResult? = null
    private var trackGl: GlMesh? = null
    private var sceneryGl: GlMesh? = null
    private var bottleBlueGl: GlMesh? = null
    private var bottleGoldGl: GlMesh? = null
    private var countdownOrbGl: GlMesh? = null

    // Scratch arrays for zero-GC matrix & uniform uploads
    private val tmpMat = FloatArray(16)
    private val shadowPosArr = FloatArray(6 * 3)
    private val shadowHeightArr = FloatArray(6)

    // --- Public Thread-Safe API ---

    fun setShowroomMode(
        carId: SupercarId,
        paintArgb: Int,
        underglowArgb: Int,
        garageFocus: Boolean = false,
        wheelStyle: WheelStyle = WheelStyle.TWIN_5_SPOKE,
        diffuserStyle: DiffuserStyle = DiffuserStyle.STOCK_AERO,
        lightKitStyle: LightKitStyle = LightKitStyle.XENON_WHITE
    ) {
        synchronized(stateLock) {
            val carChanged = !inShowroomMode || showroomCarId != carId
            inShowroomMode = true
            showroomCarId = carId
            showroomPaintArgb = paintArgb
            showroomUnderglowArgb = underglowArgb
            showroomWheelStyle = wheelStyle
            showroomDiffuserStyle = diffuserStyle
            showroomLightKitStyle = lightKitStyle
            showroomGarageFocus = garageFocus
            if (carChanged) {
                cameraController.triggerShowroomCarSwoop()
            }
        }
    }

    fun onShowroomTouchDrag(deltaX: Float, deltaY: Float) {
        synchronized(stateLock) {
            cameraController.onShowroomTouchDrag(deltaX, deltaY)
        }
    }

    fun startRaceTrack(trackSpec: TrackSpec) {
        val built = synchronized(trackDataCache) {
            trackDataCache.getOrPut(trackSpec.id) {
                TrackMeshBuilder.buildTrack(trackSpec)
            }
        }
        synchronized(stateLock) {
            inShowroomMode = false
            currentTrackSpec = trackSpec
            pendingTrackBuild = built
            trackBuildDirty = true
            latestRacers = emptyList()
            pendingEvents.clear()
            latestActiveBottleIds = trackSpec.nitroBottles.map { it.id }.toSet()
            latestPhase = RacePhase.COUNTDOWN
            latestCountdownNumber = 3
            latestRaceTimeMs = 0L
            particleClearPending = true
            cameraController.resetRaceCamera(null)
        }
    }

    fun setCameraMode(mode: CameraMode) {
        synchronized(stateLock) {
            cameraController.mode = mode
        }
    }

    fun cycleCameraMode(): CameraMode {
        synchronized(stateLock) {
            return cameraController.cycleMode()
        }
    }

    fun setGraphicsQuality(quality: GraphicsQuality) {
        synchronized(stateLock) {
            if (graphicsQuality != quality) {
                graphicsQuality = quality
                adaptiveUltraScale = 1.0f
                slowFrameStreak = 0
                fboScaleDirty = true
            }
        }
    }

    fun setStepCallback(callback: (dt: Float) -> Unit) {
        synchronized(stateLock) {
            stepCallback = callback
        }
    }

    fun updateRaceFrame(
        racers: List<RacerState>,
        events: List<ParticleBurstEvent>,
        activeBottleIds: Set<Int>,
        phase: RacePhase,
        countdownNumber: Int,
        timeMs: Long
    ) {
        synchronized(stateLock) {
            latestRacers = racers
            if (events.isNotEmpty()) {
                pendingEvents.addAll(events)
            }
            latestActiveBottleIds = activeBottleIds
            latestPhase = phase
            latestCountdownNumber = countdownNumber
            latestRaceTimeMs = timeMs
        }
    }

    fun release() {
        synchronized(stateLock) {
            released = true
            stepCallback = null
            pendingEvents.clear()
        }
        synchronized(trackDataCache) {
            trackDataCache.clear()
        }
        val hasGlContext = try {
            EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT
        } catch (_: Throwable) {
            false
        }
        if (hasGlContext) {
            releaseGlResources()
        }
    }

    // --- GLSurfaceView.Renderer ---

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // Clear any stale GL handles from a previously destroyed EGL context without calling glDelete*
        fboId = 0
        fboColorTex = 0
        fboDepthRb = 0
        fboAvailable = false
        carGlCache.clear()
        wheelGlCache.clear()
        diffuserGlCache.clear()
        trackGl = null
        sceneryGl = null
        bottleBlueGl = null
        bottleGoldGl = null
        countdownOrbGl = null

        synchronized(stateLock) {
            released = false
            if (!inShowroomMode && (activeTrackData != null || currentTrackSpec != null)) {
                pendingTrackBuild = activeTrackData ?: currentTrackSpec?.let { TrackMeshBuilder.buildTrack(it) }
                trackBuildDirty = pendingTrackBuild != null
            }
        }
        lastFrameNs = System.nanoTime()

        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LESS)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glFrontFace(GLES30.GL_CCW)

        compileAllPrograms()
        buildStaticMeshes()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = max(1, width)
        viewportH = max(1, height)
        GLES30.glViewport(0, 0, viewportW, viewportH)
        rebuildPostFbo()
    }

    override fun onDrawFrame(gl: GL10?) {
        val nowNs = System.nanoTime()
        val rawDt = if (lastFrameNs == 0L) 1f / 60f else (nowNs - lastFrameNs) / 1_000_000_000f
        lastFrameNs = nowNs
        val dt = MathUtil.clamp(rawDt, 0.001f, 0.05f)
        elapsedSec += dt

        // Adaptive GPU thermal guard: protect frame pacing on mid-tier GPUs under prolonged load
        val frameMs = (rawDt * 1000f).coerceIn(1f, 200f)
        smoothedFrameMs = smoothedFrameMs * 0.94f + frameMs * 0.06f

        val callback: ((Float) -> Unit)?
        val isReleased: Boolean
        synchronized(stateLock) {
            isReleased = released
            callback = stepCallback
            if (graphicsQuality == GraphicsQuality.ULTRA && adaptiveUltraScale > 0.86f) {
                if (smoothedFrameMs > 26f) {
                    slowFrameStreak++
                    if (slowFrameStreak >= 180) {
                        adaptiveUltraScale = 0.85f
                        fboScaleDirty = true
                    }
                } else {
                    slowFrameStreak = 0
                }
            }
        }
        if (isReleased) return

        // Advance simulation callback if racing
        callback?.invoke(dt)

        // Snapshot render state cleanly under lock
        val showroomMode: Boolean
        val sCarId: SupercarId
        val sPaint: Int
        val sUnderglow: Int
        val sWheelStyle: WheelStyle
        val sDiffuserStyle: DiffuserStyle
        val sLightKitStyle: LightKitStyle
        val sGarageFocus: Boolean
        val quality: GraphicsQuality
        val needFboRebuild: Boolean
        val needParticleClear: Boolean
        val trackSpec: TrackSpec?
        val newTrackBuild: TrackBuildResult?
        val racers: List<RacerState>
        val events: List<ParticleBurstEvent>
        val activeBottles: Set<Int>
        val phase: RacePhase
        val countdownNum: Int

        synchronized(stateLock) {
            showroomMode = inShowroomMode
            sCarId = showroomCarId
            sPaint = showroomPaintArgb
            sUnderglow = showroomUnderglowArgb
            sWheelStyle = showroomWheelStyle
            sDiffuserStyle = showroomDiffuserStyle
            sLightKitStyle = showroomLightKitStyle
            sGarageFocus = showroomGarageFocus
            quality = graphicsQuality
            needFboRebuild = fboScaleDirty
            fboScaleDirty = false
            needParticleClear = particleClearPending
            particleClearPending = false
            trackSpec = currentTrackSpec
            newTrackBuild = if (trackBuildDirty) {
                trackBuildDirty = false
                pendingTrackBuild
            } else {
                null
            }
            racers = latestRacers
            events = if (pendingEvents.isEmpty()) emptyList() else ArrayList(pendingEvents).also { pendingEvents.clear() }
            activeBottles = latestActiveBottleIds
            phase = latestPhase
            countdownNum = latestCountdownNumber
        }

        if (needFboRebuild) {
            rebuildPostFbo()
        }
        if (needParticleClear) {
            particleSystem.clear()
        }
        if (newTrackBuild != null) {
            uploadTrackBuild(newTrackBuild)
        }

        val aspect = viewportW.toFloat() / max(1, viewportH).toFloat()
        val camOut: CameraOutput = if (showroomMode || racers.isEmpty() || trackSpec == null) {
            synchronized(stateLock) {
                cameraController.updateShowroom(dt, aspect, sGarageFocus)
            }
        } else {
            val player = racers.firstOrNull { it.isPlayer } ?: racers.first()
            synchronized(stateLock) {
                cameraController.updateRace(dt, player, phase, countdownNum, events, aspect)
            }
        }

        val usePostFx = fboAvailable && postFxProgram != null && fullscreenQuadGl != null
        if (usePostFx) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
            GLES30.glViewport(0, 0, fboWidth, fboHeight)
        } else {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, viewportW, viewportH)
        }

        GLES30.glClearColor(0.02f, 0.03f, 0.06f, 1.0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        if (showroomMode || racers.isEmpty() || trackSpec == null) {
            renderShowroom(camOut, sCarId, sPaint, sUnderglow, sWheelStyle, sDiffuserStyle, sLightKitStyle)
        } else {
            renderRace(dt, camOut, trackSpec, racers, events, activeBottles, phase, countdownNum, quality)
        }

        if (usePostFx) {
            blitPostFx(camOut, quality)
        }
    }

    // --- Showroom Scene ---

    private fun renderShowroom(
        cam: CameraOutput,
        carId: SupercarId,
        paintArgb: Int,
        underglowArgb: Int,
        wheelStyle: WheelStyle,
        diffuserStyle: DiffuserStyle,
        lightKitStyle: LightKitStyle
    ) {
        val vp = cam.projMatrix * cam.viewMatrix
        val zenith = floatArrayOf(0.03f, 0.04f, 0.10f)
        val horizon = floatArrayOf(0.09f, 0.13f, 0.24f)
        val sunDir = floatArrayOf(0.55f, 0.72f, 0.42f)
        val sunCol = floatArrayOf(1.0f, 0.98f, 0.96f)
        val accentRgba = MathUtil.argbToRgbaFloats(underglowArgb)
        val paintRgba = MathUtil.argbToRgbaFloats(paintArgb)
        val headlightRgba = MathUtil.argbToRgbaFloats(lightKitStyle.headlightArgb)
        val paintFinish = CosmeticCatalog.finishTypeForArgb(paintArgb)

        // 1) Studio skybox dome
        drawSkybox(
            cam = cam,
            zenith = zenith,
            horizon = horizon,
            sunDir = sunDir,
            sunCol = sunCol,
            accent = accentRgba,
            isShowroom = true
        )

        // 2) Planar mirror reflection beneath floor (y < 0)
        val bundle = getOrBuildCarGl(carId)
        val carMat = Mat4.identity()
        val mirrorMat = Mat4.scale(1f, -1f, 1f) * carMat

        GLES30.glFrontFace(GLES30.GL_CW)
        drawCarBundle(
            bundle = bundle,
            carId = carId,
            wheelStyle = wheelStyle,
            diffuserStyle = diffuserStyle,
            carWorldMat = mirrorMat,
            vp = vp,
            camPos = cam.eye,
            paintRgba = paintRgba,
            underglowRgba = accentRgba,
            headlightRgba = headlightRgba,
            paintFinish = paintFinish,
            zenith = zenith,
            horizon = horizon,
            sunDir = sunDir,
            sunCol = sunCol,
            accent = accentRgba,
            fogColor = horizon,
            fogDensity = 0f,
            steerRad = 0.24f,
            wheelSpinRad = 0f,
            spoilerDeploy = 0.35f,
            brakeIntensity = 0.45f,
            nitroStage = NitroStage.NONE,
            ghostAlpha = 1.0f,
            isShowroom = true,
            isMirrored = true
        )
        GLES30.glFrontFace(GLES30.GL_CCW)

        // Clear depth before glossy studio floor & real car above y = 0
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)

        // 3) Glossy translucent studio turntable floor
        val tp = trackProgram
        val floor = showroomFloorGl
        if (tp != null && floor != null) {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glUseProgram(tp.id)
            val floorMvp = vp
            floorMvp.copyInto(tmpMat)
            GLES30.glUniformMatrix4fv(tp.uMvp, 1, false, tmpMat, 0)
            Mat4.identity().copyInto(tmpMat)
            GLES30.glUniformMatrix4fv(tp.uModel, 1, false, tmpMat, 0)
            GLES30.glUniform3f(tp.uViewPos, cam.eye.x, cam.eye.y, cam.eye.z)
            GLES30.glUniform3f(tp.uSunDir, sunDir[0], sunDir[1], sunDir[2])
            GLES30.glUniform3f(tp.uSunColor, sunCol[0], sunCol[1], sunCol[2])
            GLES30.glUniform3f(tp.uSkyZenith, zenith[0], zenith[1], zenith[2])
            GLES30.glUniform3f(tp.uSkyHorizon, horizon[0], horizon[1], horizon[2])
            GLES30.glUniform3f(tp.uAccentNeon, accentRgba[0], accentRgba[1], accentRgba[2])
            GLES30.glUniform3f(tp.uFogColor, horizon[0], horizon[1], horizon[2])
            GLES30.glUniform1f(tp.uFogDensity, 0f)
            GLES30.glUniform1f(tp.uWetness, 0.8f)
            GLES30.glUniform1f(tp.uTime, elapsedSec)
            GLES30.glUniform3f(tp.uPlayerPos, 0f, 0f, 0f)
            GLES30.glUniform3f(tp.uPlayerForward, 0f, 0f, -1f)
            GLES30.glUniform1f(tp.uHeadlightStrength, 0f)
            GLES30.glUniform1f(tp.uIsShowroomFloor, 1f)
            GLES30.glUniform3f(tp.uUnderglowColor, accentRgba[0], accentRgba[1], accentRgba[2])
            if (tp.uHeadlightColor >= 0) {
                GLES30.glUniform3f(tp.uHeadlightColor, headlightRgba[0], headlightRgba[1], headlightRgba[2])
            }
            floor.draw()
            GLES30.glDisable(GLES30.GL_BLEND)
        }

        // 4) Real hero supercar
        drawCarBundle(
            bundle = bundle,
            carId = carId,
            wheelStyle = wheelStyle,
            diffuserStyle = diffuserStyle,
            carWorldMat = carMat,
            vp = vp,
            camPos = cam.eye,
            paintRgba = paintRgba,
            underglowRgba = accentRgba,
            headlightRgba = headlightRgba,
            paintFinish = paintFinish,
            zenith = zenith,
            horizon = horizon,
            sunDir = sunDir,
            sunCol = sunCol,
            accent = accentRgba,
            fogColor = horizon,
            fogDensity = 0f,
            steerRad = 0.24f,
            wheelSpinRad = 0f,
            spoilerDeploy = 0.35f,
            brakeIntensity = 0.55f,
            nitroStage = NitroStage.NONE,
            ghostAlpha = 1.0f,
            isShowroom = true,
            isMirrored = false
        )

        // 5) Underglow neon floor pool + sill glow
        drawCarUnderglow(bundle, carMat, vp, accentRgba)
    }

    // --- Race Scene ---

    private fun renderRace(
        dt: Float,
        cam: CameraOutput,
        trackSpec: TrackSpec,
        racers: List<RacerState>,
        events: List<ParticleBurstEvent>,
        activeBottleIds: Set<Int>,
        phase: RacePhase,
        countdownNumber: Int,
        quality: GraphicsQuality
    ) {
        val biome: BiomeVisuals = trackSpec.biome
        val zenith = MathUtil.argbToRgbaFloats(biome.skyZenithArgb)
        val horizon = MathUtil.argbToRgbaFloats(biome.skyHorizonArgb)
        val sunCol = MathUtil.argbToRgbaFloats(biome.sunColorArgb)
        val fogCol = MathUtil.argbToRgbaFloats(biome.fogColorArgb)
        val accentCol = MathUtil.argbToRgbaFloats(biome.accentNeonArgb)
        val sunDirVec = biome.sunDirection.normalized()
        val sunDir = floatArrayOf(sunDirVec.x, sunDirVec.y, sunDirVec.z)
        val vp = cam.projMatrix * cam.viewMatrix

        // 1) Skybox
        drawSkybox(
            cam = cam,
            zenith = zenith,
            horizon = horizon,
            sunDir = sunDir,
            sunCol = sunCol,
            accent = accentCol,
            isShowroom = false
        )

        // 2) Track road, curbs, guardrails, ramps, boost pads, chevrons
        val player = racers.firstOrNull { it.isPlayer } ?: racers.first()
        val tp = trackProgram
        val tGl = trackGl
        if (tp != null && tGl != null) {
            GLES30.glUseProgram(tp.id)
            vp.copyInto(tmpMat)
            GLES30.glUniformMatrix4fv(tp.uMvp, 1, false, tmpMat, 0)
            Mat4.identity().copyInto(tmpMat)
            GLES30.glUniformMatrix4fv(tp.uModel, 1, false, tmpMat, 0)
            GLES30.glUniform3f(tp.uViewPos, cam.eye.x, cam.eye.y, cam.eye.z)
            GLES30.glUniform3f(tp.uSunDir, sunDir[0], sunDir[1], sunDir[2])
            GLES30.glUniform3f(tp.uSunColor, sunCol[0], sunCol[1], sunCol[2])
            GLES30.glUniform3f(tp.uSkyZenith, zenith[0], zenith[1], zenith[2])
            GLES30.glUniform3f(tp.uSkyHorizon, horizon[0], horizon[1], horizon[2])
            GLES30.glUniform3f(tp.uAccentNeon, accentCol[0], accentCol[1], accentCol[2])
            GLES30.glUniform3f(tp.uFogColor, fogCol[0], fogCol[1], fogCol[2])
            GLES30.glUniform1f(tp.uFogDensity, biome.fogDensity)
            GLES30.glUniform1f(tp.uWetness, biome.asphaltWetness)
            GLES30.glUniform1f(tp.uTime, elapsedSec)
            GLES30.glUniform3f(tp.uPlayerPos, player.position.x, player.position.y, player.position.z)
            GLES30.glUniform3f(tp.uPlayerForward, player.forward.x, player.forward.y, player.forward.z)

            val nightStrength = when (biome.sceneryTheme) {
                SceneryTheme.TOKYO_CYBER, SceneryTheme.ICELAND_LAVA -> 1.15f
                SceneryTheme.MONACO_MARINA, SceneryTheme.MIAMI_PALMS -> 0.55f
                else -> 0.30f
            }
            GLES30.glUniform1f(tp.uHeadlightStrength, if (player.isWrecked) 0f else nightStrength)
            GLES30.glUniform1f(tp.uIsShowroomFloor, 0f)
            GLES30.glUniform3f(tp.uUnderglowColor, 0f, 0f, 0f)
            val playerHeadlightRgba = MathUtil.argbToRgbaFloats(player.lightKitStyle.headlightArgb)
            if (tp.uHeadlightColor >= 0) {
                GLES30.glUniform3f(
                    tp.uHeadlightColor,
                    playerHeadlightRgba[0],
                    playerHeadlightRgba[1],
                    playerHeadlightRgba[2]
                )
            }

            // Contact AO shadows for up to 6 active cars
            var shadowIdx = 0
            for (r in racers) {
                if (shadowIdx >= 6) break
                if (r.isEliminated || r.isGhost) continue
                shadowPosArr[shadowIdx * 3] = r.position.x
                shadowPosArr[shadowIdx * 3 + 1] = r.position.y
                shadowPosArr[shadowIdx * 3 + 2] = r.position.z
                shadowHeightArr[shadowIdx] = if (r.isAirborne) 1.6f else 0.0f
                shadowIdx++
            }
            while (shadowIdx < 6) {
                shadowHeightArr[shadowIdx] = -1f
                shadowIdx++
            }
            GLES30.glUniform3fv(tp.uCarShadowPos, 6, shadowPosArr, 0)
            GLES30.glUniform1fv(tp.uCarShadowHeight, 6, shadowHeightArr, 0)

            tGl.draw()
        }

        // 3) Biome Scenery
        val sp = sceneryProgram
        val sGl = sceneryGl
        if (sp != null && sGl != null) {
            GLES30.glUseProgram(sp.id)
            vp.copyInto(tmpMat)
            GLES30.glUniformMatrix4fv(sp.uMvp, 1, false, tmpMat, 0)
            Mat4.identity().copyInto(tmpMat)
            GLES30.glUniformMatrix4fv(sp.uModel, 1, false, tmpMat, 0)
            GLES30.glUniform3f(sp.uViewPos, cam.eye.x, cam.eye.y, cam.eye.z)
            GLES30.glUniform3f(sp.uSunDir, sunDir[0], sunDir[1], sunDir[2])
            GLES30.glUniform3f(sp.uSunColor, sunCol[0], sunCol[1], sunCol[2])
            GLES30.glUniform3f(sp.uSkyZenith, zenith[0], zenith[1], zenith[2])
            GLES30.glUniform3f(sp.uSkyHorizon, horizon[0], horizon[1], horizon[2])
            GLES30.glUniform3f(sp.uAccentNeon, accentCol[0], accentCol[1], accentCol[2])
            GLES30.glUniform3f(sp.uFogColor, fogCol[0], fogCol[1], fogCol[2])
            GLES30.glUniform1f(sp.uFogDensity, biome.fogDensity)
            GLES30.glUniform1f(sp.uTime, elapsedSec)
            sGl.draw()
        }

        // 4) 4 Gantry Countdown Signal Orbs
        val trackBuild = activeTrackData
        val orbGl = countdownOrbGl
        if (trackBuild != null && orbGl != null && trackBuild.countdownOrbPositions.size == 4) {
            for (idx in 0 until 4) {
                val orbPos = trackBuild.countdownOrbPositions[idx]
                val litCol = when {
                    phase != RacePhase.COUNTDOWN || countdownNumber <= 0 -> floatArrayOf(0.05f, 1.0f, 0.45f)
                    countdownNumber == 3 && idx == 0 -> floatArrayOf(1.0f, 0.10f, 0.14f)
                    countdownNumber == 2 && idx <= 1 -> floatArrayOf(1.0f, 0.14f, 0.12f)
                    countdownNumber == 1 && idx <= 2 -> floatArrayOf(1.0f, 0.62f, 0.05f)
                    else -> floatArrayOf(0.12f, 0.04f, 0.04f)
                }
                val model = Mat4.translation(orbPos)
                drawSinglePbrMesh(
                    glMesh = orbGl,
                    modelMat = model,
                    vp = vp,
                    camPos = cam.eye,
                    paintRgba = floatArrayOf(litCol[0], litCol[1], litCol[2], 1f),
                    underglowRgba = litCol,
                    zenith = zenith,
                    horizon = horizon,
                    sunDir = sunDir,
                    sunCol = litCol,
                    accent = litCol,
                    fogColor = fogCol,
                    fogDensity = biome.fogDensity,
                    brakeIntensity = 0f,
                    nitroGlow = 0f,
                    ghostAlpha = 1f,
                    isShowroom = false
                )
            }
        }

        // 5) Floating Faceted Nitro Bottles
        if (trackBuild != null && activeBottleIds.isNotEmpty()) {
            for (anchor in trackBuild.bottleAnchors) {
                if (!activeBottleIds.contains(anchor.id)) continue
                val mesh = if (anchor.isGold) bottleGoldGl else bottleBlueGl
                if (mesh == null) continue
                val bob = sin(elapsedSec * 3.1f + anchor.id) * 0.20f
                val spin = elapsedSec * 2.3f + anchor.id * 0.7f
                val model = Mat4.translation(anchor.centerPos + anchor.up * bob) * Mat4.rotationY(spin)
                drawSinglePbrMesh(
                    glMesh = mesh,
                    modelMat = model,
                    vp = vp,
                    camPos = cam.eye,
                    paintRgba = floatArrayOf(1f, 1f, 1f, 1f),
                    underglowRgba = accentCol,
                    zenith = zenith,
                    horizon = horizon,
                    sunDir = sunDir,
                    sunCol = sunCol,
                    accent = accentCol,
                    fogColor = fogCol,
                    fogDensity = biome.fogDensity,
                    brakeIntensity = 0f,
                    nitroGlow = 0f,
                    ghostAlpha = 1f,
                    isShowroom = false
                )
            }
        }

        // 6) Racers (opaque first, translucent ghost last)
        for (r in racers) {
            if (r.isEliminated || r.isGhost) continue
            drawRacer(r, vp, cam.eye, zenith, horizon, sunDir, sunCol, accentCol, fogCol, biome.fogDensity)
        }
        for (r in racers) {
            if (r.isEliminated || !r.isGhost) continue
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            drawRacer(r, vp, cam.eye, zenith, horizon, sunDir, sunCol, accentCol, fogCol, biome.fogDensity)
            GLES30.glDisable(GLES30.GL_BLEND)
        }

        // 7) Underglow halos & Nitro exhaust plasma cones (additive)
        for (r in racers) {
            if (r.isEliminated || r.isGhost || r.isWrecked) continue
            val bundle = getOrBuildCarGl(r.carId)
            val carMat = buildRacerMatrix(r)
            val ug = MathUtil.argbToRgbaFloats(r.underglowArgb)
            drawCarUnderglow(bundle, carMat, vp, ug)
            if (r.nitroStage != NitroStage.NONE) {
                drawCarNitroCones(bundle, carMat, vp, r.nitroStage)
            }
        }

        // 8) Zero-GC Particle System (alpha smoke/skidmarks, then additive nitro/sparks/weather/trails)
        particleSystem.update(
            dt = dt,
            racers = racers,
            events = events,
            weatherType = biome.weather,
            cameraPos = cam.eye,
            cameraForward = cam.forward,
            quality = quality
        )
        particleSystem.buildRenderGeometry(cam.right, cam.up)

        val pp = particleProgram
        if (pp != null) {
            GLES30.glUseProgram(pp.id)
            vp.copyInto(tmpMat)
            GLES30.glUniformMatrix4fv(pp.uVp, 1, false, tmpMat, 0)
            Mat4.identity().copyInto(tmpMat)
            GLES30.glUniformMatrix4fv(pp.uModel, 1, false, tmpMat, 0)
            GLES30.glUniform4f(pp.uColorTint, 1f, 1f, 1f, 1f)

            GLES30.glDepthMask(false)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            GLES30.glEnable(GLES30.GL_BLEND)

            if (particleSystem.alphaIndexCount > 0) {
                GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                particleAlphaGl?.updateAndDraw(
                    particleSystem.alphaVertices,
                    particleSystem.alphaVertexCount,
                    particleSystem.alphaIndices,
                    particleSystem.alphaIndexCount
                )
            }

            if (particleSystem.addIndexCount > 0) {
                GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
                particleAddGl?.updateAndDraw(
                    particleSystem.addVertices,
                    particleSystem.addVertexCount,
                    particleSystem.addIndices,
                    particleSystem.addIndexCount
                )
            }

            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glEnable(GLES30.GL_CULL_FACE)
            GLES30.glDepthMask(true)
        }
    }

    // --- Helper Draw Passes ---

    private fun drawSkybox(
        cam: CameraOutput,
        zenith: FloatArray,
        horizon: FloatArray,
        sunDir: FloatArray,
        sunCol: FloatArray,
        accent: FloatArray,
        isShowroom: Boolean
    ) {
        val sp = skyboxProgram ?: return
        val dome = skyDomeGl ?: return
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(false)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)

        // Remove translation from view matrix so skybox stays centered at camera
        val rotView = Mat4(cam.viewMatrix.m.copyOf())
        rotView.m[12] = 0f
        rotView.m[13] = 0f
        rotView.m[14] = 0f
        val skyMvp = cam.projMatrix * rotView

        GLES30.glUseProgram(sp.id)
        skyMvp.copyInto(tmpMat)
        GLES30.glUniformMatrix4fv(sp.uMvp, 1, false, tmpMat, 0)
        GLES30.glUniform3f(sp.uSkyZenith, zenith[0], zenith[1], zenith[2])
        GLES30.glUniform3f(sp.uSkyHorizon, horizon[0], horizon[1], horizon[2])
        GLES30.glUniform3f(sp.uSunDir, sunDir[0], sunDir[1], sunDir[2])
        GLES30.glUniform3f(sp.uSunColor, sunCol[0], sunCol[1], sunCol[2])
        GLES30.glUniform3f(sp.uAccentNeon, accent[0], accent[1], accent[2])
        GLES30.glUniform1f(sp.uTime, elapsedSec)
        GLES30.glUniform1f(sp.uIsShowroom, if (isShowroom) 1f else 0f)

        dome.draw()

        GLES30.glDepthFunc(GLES30.GL_LESS)
        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
    }

    private fun drawRacer(
        r: RacerState,
        vp: Mat4,
        camPos: Vec3,
        zenith: FloatArray,
        horizon: FloatArray,
        sunDir: FloatArray,
        sunCol: FloatArray,
        accent: FloatArray,
        fogColor: FloatArray,
        fogDensity: Float
    ) {
        val bundle = getOrBuildCarGl(r.carId)
        val carMat = buildRacerMatrix(r)
        val basePaint = MathUtil.argbToRgbaFloats(r.paintArgb)
        val paintRgba = if (r.isWrecked) {
            floatArrayOf(basePaint[0] * 0.28f, basePaint[1] * 0.28f, basePaint[2] * 0.28f, basePaint[3])
        } else {
            basePaint
        }
        val ug = MathUtil.argbToRgbaFloats(r.underglowArgb)
        val headlightRgba = MathUtil.argbToRgbaFloats(r.lightKitStyle.headlightArgb)
        val paintFinish = CosmeticCatalog.finishTypeForArgb(r.paintArgb)
        drawCarBundle(
            bundle = bundle,
            carId = r.carId,
            wheelStyle = r.wheelStyle,
            diffuserStyle = r.diffuserStyle,
            carWorldMat = carMat,
            vp = vp,
            camPos = camPos,
            paintRgba = paintRgba,
            underglowRgba = ug,
            headlightRgba = headlightRgba,
            paintFinish = paintFinish,
            zenith = zenith,
            horizon = horizon,
            sunDir = sunDir,
            sunCol = sunCol,
            accent = accent,
            fogColor = fogColor,
            fogDensity = fogDensity,
            steerRad = r.steerAngleRad,
            wheelSpinRad = r.wheelSpinRad,
            spoilerDeploy = r.spoilerDeploy,
            brakeIntensity = r.brakeLightIntensity,
            nitroStage = if (r.isWrecked) NitroStage.NONE else r.nitroStage,
            ghostAlpha = if (r.isGhost) 0.45f else 1.0f,
            isShowroom = false,
            isMirrored = false
        )
    }

    private fun drawCarBundle(
        bundle: CarGlBundle,
        carId: SupercarId,
        wheelStyle: WheelStyle,
        diffuserStyle: DiffuserStyle,
        carWorldMat: Mat4,
        vp: Mat4,
        camPos: Vec3,
        paintRgba: FloatArray,
        underglowRgba: FloatArray,
        headlightRgba: FloatArray,
        paintFinish: Float,
        zenith: FloatArray,
        horizon: FloatArray,
        sunDir: FloatArray,
        sunCol: FloatArray,
        accent: FloatArray,
        fogColor: FloatArray,
        fogDensity: Float,
        steerRad: Float,
        wheelSpinRad: Float,
        spoilerDeploy: Float,
        brakeIntensity: Float,
        nitroStage: NitroStage,
        ghostAlpha: Float,
        isShowroom: Boolean,
        isMirrored: Boolean
    ) {
        val cp = carProgram ?: return
        GLES30.glUseProgram(cp.id)

        GLES30.glUniform3f(cp.uViewPos, camPos.x, camPos.y, camPos.z)
        GLES30.glUniform3f(cp.uSunDir, sunDir[0], sunDir[1], sunDir[2])
        GLES30.glUniform3f(cp.uSunColor, sunCol[0], sunCol[1], sunCol[2])
        GLES30.glUniform3f(cp.uSkyZenith, zenith[0], zenith[1], zenith[2])
        GLES30.glUniform3f(cp.uSkyHorizon, horizon[0], horizon[1], horizon[2])
        GLES30.glUniform3f(cp.uAccentNeon, accent[0], accent[1], accent[2])
        GLES30.glUniform3f(cp.uFogColor, fogColor[0], fogColor[1], fogColor[2])
        GLES30.glUniform1f(cp.uFogDensity, fogDensity)
        GLES30.glUniform3f(cp.uPaintColor, paintRgba[0], paintRgba[1], paintRgba[2])
        GLES30.glUniform3f(cp.uUnderglowColor, underglowRgba[0], underglowRgba[1], underglowRgba[2])
        if (cp.uHeadlightColor >= 0) {
            GLES30.glUniform3f(cp.uHeadlightColor, headlightRgba[0], headlightRgba[1], headlightRgba[2])
        }
        if (cp.uPaintFinish >= 0) {
            GLES30.glUniform1f(cp.uPaintFinish, paintFinish)
        }
        GLES30.glUniform1f(cp.uBrakeIntensity, brakeIntensity)
        val nitroGlow = when (nitroStage) {
            NitroStage.NONE -> 0f
            NitroStage.NORMAL -> 0.8f
            NitroStage.PERFECT -> 1.25f
            NitroStage.SHOCKWAVE -> 1.9f
        }
        GLES30.glUniform1f(cp.uNitroGlow, nitroGlow)
        GLES30.glUniform1f(cp.uGhostAlpha, ghostAlpha)
        GLES30.glUniform1f(cp.uIsShowroom, if (isShowroom) 1f else 0f)
        GLES30.glUniform1f(cp.uSweepTime, elapsedSec)
        GLES30.glUniform1f(cp.uIsMirrored, if (isMirrored) 1f else 0f)

        // 1) Body
        uploadMvpAndModel(cp, vp, carWorldMat)
        bundle.bodyGl.draw()

        // 2) Active Spoiler
        val spoilerLocal = Mat4.translation(0f, spoilerDeploy * 0.14f, spoilerDeploy * 0.04f) *
            Mat4.rotationX(spoilerDeploy * 0.22f)
        uploadMvpAndModel(cp, vp, carWorldMat * spoilerLocal)
        bundle.spoilerGl.draw()

        // 3) Rear Diffuser / Aero Suffixer
        val diffuserGl = getOrBuildDiffuserGl(carId, diffuserStyle)
        uploadMvpAndModel(cp, vp, carWorldMat)
        diffuserGl.draw()

        // 4) 4 Custom Style Wheels (negate wheelSpinRad so +Z rear/+Y top rolls toward -Z forward; left flipped via rotationY(PI))
        val ms = bundle.meshSet
        val wheelGl = getOrBuildWheelGl(carId, wheelStyle)
        val r = ms.spec.visual.wheelRadius
        val spinMat = Mat4.rotationX(-wheelSpinRad)
        val frontSteerMat = Mat4.rotationY(steerRad)
        val leftFlipMat = Mat4.rotationY(PI.toFloat())

        // Front Right
        uploadMvpAndModel(
            cp, vp,
            carWorldMat * Mat4.translation(ms.halfTrackX, r, ms.frontAxleZ) * frontSteerMat * spinMat
        )
        wheelGl.draw()

        // Front Left
        uploadMvpAndModel(
            cp, vp,
            carWorldMat * Mat4.translation(-ms.halfTrackX, r, ms.frontAxleZ) * frontSteerMat * spinMat * leftFlipMat
        )
        wheelGl.draw()

        // Rear Right
        uploadMvpAndModel(
            cp, vp,
            carWorldMat * Mat4.translation(ms.halfTrackX, r, ms.rearAxleZ) * spinMat
        )
        wheelGl.draw()

        // Rear Left
        uploadMvpAndModel(
            cp, vp,
            carWorldMat * Mat4.translation(-ms.halfTrackX, r, ms.rearAxleZ) * spinMat * leftFlipMat
        )
        wheelGl.draw()
    }

    private fun drawSinglePbrMesh(
        glMesh: GlMesh,
        modelMat: Mat4,
        vp: Mat4,
        camPos: Vec3,
        paintRgba: FloatArray,
        underglowRgba: FloatArray,
        zenith: FloatArray,
        horizon: FloatArray,
        sunDir: FloatArray,
        sunCol: FloatArray,
        accent: FloatArray,
        fogColor: FloatArray,
        fogDensity: Float,
        brakeIntensity: Float,
        nitroGlow: Float,
        ghostAlpha: Float,
        isShowroom: Boolean
    ) {
        val cp = carProgram ?: return
        GLES30.glUseProgram(cp.id)
        uploadMvpAndModel(cp, vp, modelMat)
        GLES30.glUniform3f(cp.uViewPos, camPos.x, camPos.y, camPos.z)
        GLES30.glUniform3f(cp.uSunDir, sunDir[0], sunDir[1], sunDir[2])
        GLES30.glUniform3f(cp.uSunColor, sunCol[0], sunCol[1], sunCol[2])
        GLES30.glUniform3f(cp.uSkyZenith, zenith[0], zenith[1], zenith[2])
        GLES30.glUniform3f(cp.uSkyHorizon, horizon[0], horizon[1], horizon[2])
        GLES30.glUniform3f(cp.uAccentNeon, accent[0], accent[1], accent[2])
        GLES30.glUniform3f(cp.uFogColor, fogColor[0], fogColor[1], fogColor[2])
        GLES30.glUniform1f(cp.uFogDensity, fogDensity)
        GLES30.glUniform3f(cp.uPaintColor, paintRgba[0], paintRgba[1], paintRgba[2])
        GLES30.glUniform3f(cp.uUnderglowColor, underglowRgba[0], underglowRgba[1], underglowRgba[2])
        if (cp.uHeadlightColor >= 0) {
            GLES30.glUniform3f(cp.uHeadlightColor, 0.96f, 0.98f, 1.0f)
        }
        if (cp.uPaintFinish >= 0) {
            GLES30.glUniform1f(cp.uPaintFinish, 0f)
        }
        GLES30.glUniform1f(cp.uBrakeIntensity, brakeIntensity)
        GLES30.glUniform1f(cp.uNitroGlow, nitroGlow)
        GLES30.glUniform1f(cp.uGhostAlpha, ghostAlpha)
        GLES30.glUniform1f(cp.uIsShowroom, if (isShowroom) 1f else 0f)
        GLES30.glUniform1f(cp.uSweepTime, elapsedSec)
        GLES30.glUniform1f(cp.uIsMirrored, 0f)
        glMesh.draw()
    }

    private fun drawCarUnderglow(
        bundle: CarGlBundle,
        carMat: Mat4,
        vp: Mat4,
        underglowRgba: FloatArray
    ) {
        val pp = particleProgram ?: return
        GLES30.glUseProgram(pp.id)
        vp.copyInto(tmpMat)
        GLES30.glUniformMatrix4fv(pp.uVp, 1, false, tmpMat, 0)
        carMat.copyInto(tmpMat)
        GLES30.glUniformMatrix4fv(pp.uModel, 1, false, tmpMat, 0)
        GLES30.glUniform4f(pp.uColorTint, underglowRgba[0], underglowRgba[1], underglowRgba[2], 0.80f)

        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        bundle.underglowGl.draw()
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(true)
    }

    private fun drawCarNitroCones(
        bundle: CarGlBundle,
        carMat: Mat4,
        vp: Mat4,
        stage: NitroStage
    ) {
        val pp = particleProgram ?: return
        val flicker = 0.88f + 0.24f * sin(elapsedSec * 52.0f)
        val (lenScale, radScale, tint) = when (stage) {
            NitroStage.NORMAL -> Triple(1.05f * flicker, 0.95f, floatArrayOf(0.05f, 0.88f, 1.0f, 0.85f))
            NitroStage.PERFECT -> Triple(1.55f * flicker, 1.15f, floatArrayOf(0.45f, 1.0f, 0.96f, 0.95f))
            NitroStage.SHOCKWAVE -> Triple(2.25f * flicker, 1.48f, floatArrayOf(0.92f, 0.14f, 1.0f, 1.0f))
            NitroStage.NONE -> return
        }

        GLES30.glUseProgram(pp.id)
        vp.copyInto(tmpMat)
        GLES30.glUniformMatrix4fv(pp.uVp, 1, false, tmpMat, 0)
        GLES30.glUniform4f(pp.uColorTint, tint[0], tint[1], tint[2], tint[3])

        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)

        for (anchor in bundle.meshSet.exhaustAnchors) {
            val coneMat = carMat * Mat4.translation(anchor) * Mat4.scale(radScale, radScale, lenScale)
            coneMat.copyInto(tmpMat)
            GLES30.glUniformMatrix4fv(pp.uModel, 1, false, tmpMat, 0)
            bundle.nitroConeGl.draw()
        }

        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(true)
    }

    private fun uploadMvpAndModel(cp: CarProgram, vp: Mat4, model: Mat4) {
        val mvp = vp * model
        mvp.copyInto(tmpMat)
        GLES30.glUniformMatrix4fv(cp.uMvp, 1, false, tmpMat, 0)
        model.copyInto(tmpMat)
        GLES30.glUniformMatrix4fv(cp.uModel, 1, false, tmpMat, 0)
    }

    private fun blitPostFx(cam: CameraOutput, quality: GraphicsQuality) {
        val pfx = postFxProgram ?: return
        val quad = fullscreenQuadGl ?: return

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, viewportW, viewportH)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        GLES30.glUseProgram(pfx.id)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboColorTex)
        GLES30.glUniform1i(pfx.uSceneTex, 0)
        GLES30.glUniform2f(pfx.uTexelSize, 1f / fboWidth.toFloat(), 1f / fboHeight.toFloat())
        GLES30.glUniform1f(pfx.uSpeedBlur, cam.speedBlur)
        GLES30.glUniform1f(pfx.uShockwavePulse, cam.shockwavePulse)
        GLES30.glUniform1f(pfx.uTime, elapsedSec)
        GLES30.glUniform1f(pfx.uQualityLevel, if (quality == GraphicsQuality.ULTRA) 2f else 1f)

        quad.draw()

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    // --- Resource Setup & Teardown ---

    private fun compileAllPrograms() {
        carProgram = CarProgram(Shaders.compileProgram(Shaders.CAR_PBR))
        trackProgram = TrackProgram(Shaders.compileProgram(Shaders.TRACK_PBR))
        skyboxProgram = SkyboxProgram(Shaders.compileProgram(Shaders.SKYBOX))
        sceneryProgram = SceneryProgram(Shaders.compileProgram(Shaders.SCENERY_LIT))
        particleProgram = ParticleProgram(Shaders.compileProgram(Shaders.PARTICLE_ADDITIVE))
        val pfxId = Shaders.compileProgram(Shaders.POST_FX)
        postFxProgram = if (pfxId != 0) PostFxProgram(pfxId) else null
    }

    private fun buildStaticMeshes() {
        // Sky dome sphere
        val skyMb = MeshBuilder(420, 840)
        skyMb.addSphere(Vec3.ZERO, 1.0f, 16, 24, RgbaColor.WHITE, 0.5f)
        skyDomeGl = GlMesh(skyMb.build()).apply { upload() }

        // Showroom reflective floor
        val floorMb = MeshBuilder(16, 12)
        floorMb.addQuad(
            p0 = Vec3(-34f, 0f, 34f),
            p1 = Vec3(34f, 0f, 34f),
            p2 = Vec3(34f, 0f, -34f),
            p3 = Vec3(-34f, 0f, -34f),
            color = RgbaColor(0.05f, 0.06f, 0.09f, 1f),
            matRoughness = 0.08f
        )
        showroomFloorGl = GlMesh(floorMb.build()).apply { upload() }

        // Fullscreen PostFX quad (clip space [-1, 1])
        val qMb = MeshBuilder(4, 6)
        qMb.addVertex(-1f, -1f, 0f, 0f, 0f, 1f, 0f, 0f, RgbaColor.WHITE, 0f)
        qMb.addVertex(1f, -1f, 0f, 0f, 0f, 1f, 1f, 0f, RgbaColor.WHITE, 0f)
        qMb.addVertex(1f, 1f, 0f, 0f, 0f, 1f, 1f, 1f, RgbaColor.WHITE, 0f)
        qMb.addVertex(-1f, 1f, 0f, 0f, 0f, 1f, 0f, 1f, RgbaColor.WHITE, 0f)
        qMb.addQuadIndices(0, 1, 2, 3)
        fullscreenQuadGl = GlMesh(qMb.build()).apply { upload() }

        particleAlphaGl = DynamicGlMesh(ParticleSystem.MAX_ALPHA_VERTS, ParticleSystem.MAX_ALPHA_INDICES).apply { initGl() }
        particleAddGl = DynamicGlMesh(ParticleSystem.MAX_ADD_VERTS, ParticleSystem.MAX_ADD_INDICES).apply { initGl() }
    }

    private fun getOrBuildCarGl(carId: SupercarId): CarGlBundle {
        carGlCache[carId]?.let { return it }
        val meshSet = SupercarMeshBuilder.build(carId)
        val bundle = CarGlBundle(
            meshSet = meshSet,
            bodyGl = GlMesh(meshSet.bodyMesh).apply { upload() },
            spoilerGl = GlMesh(meshSet.spoilerMesh).apply { upload() },
            nitroConeGl = GlMesh(meshSet.nitroConeMesh).apply { upload() },
            underglowGl = GlMesh(meshSet.underglowMesh).apply { upload() }
        )
        carGlCache[carId] = bundle
        return bundle
    }

    private fun getOrBuildWheelGl(carId: SupercarId, style: WheelStyle): GlMesh {
        val key = carId to style
        wheelGlCache[key]?.let { return it }
        val mesh = GlMesh(SupercarMeshBuilder.buildWheelMesh(SupercarCatalog.get(carId), style)).apply { upload() }
        wheelGlCache[key] = mesh
        return mesh
    }

    private fun getOrBuildDiffuserGl(carId: SupercarId, style: DiffuserStyle): GlMesh {
        val key = carId to style
        diffuserGlCache[key]?.let { return it }
        val mesh = GlMesh(SupercarMeshBuilder.buildDiffuserMesh(SupercarCatalog.get(carId), style)).apply { upload() }
        diffuserGlCache[key] = mesh
        return mesh
    }

    private fun uploadTrackBuild(build: TrackBuildResult) {
        trackGl?.release()
        sceneryGl?.release()
        bottleBlueGl?.release()
        bottleGoldGl?.release()
        countdownOrbGl?.release()

        activeTrackData = build
        trackGl = GlMesh(build.trackMesh).apply { upload() }
        sceneryGl = GlMesh(build.sceneryMesh).apply { upload() }
        bottleBlueGl = GlMesh(build.bottleMeshBlue).apply { upload() }
        bottleGoldGl = GlMesh(build.bottleMeshGold).apply { upload() }
        countdownOrbGl = GlMesh(build.countdownOrbMesh).apply { upload() }
    }

    private fun rebuildPostFbo() {
        deletePostFbo()
        val (quality, ultraScale) = synchronized(stateLock) { graphicsQuality to adaptiveUltraScale }
        val scale = if (quality == GraphicsQuality.ULTRA) ultraScale else 0.85f
        fboWidth = max(64, (viewportW * scale).toInt())
        fboHeight = max(64, (viewportH * scale).toInt())

        if (!tryAllocateFbo(GLES30.GL_DEPTH_COMPONENT24)) {
            deletePostFbo()
            if (!tryAllocateFbo(GLES30.GL_DEPTH_COMPONENT16)) {
                deletePostFbo()
                fboAvailable = false
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                return
            }
        }
        fboAvailable = true
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun tryAllocateFbo(depthFormat: Int): Boolean {
        val fbos = IntArray(1)
        val texs = IntArray(1)
        val rbs = IntArray(1)
        GLES30.glGenFramebuffers(1, fbos, 0)
        GLES30.glGenTextures(1, texs, 0)
        GLES30.glGenRenderbuffers(1, rbs, 0)
        fboId = fbos[0]
        fboColorTex = texs[0]
        fboDepthRb = rbs[0]
        if (fboId == 0 || fboColorTex == 0 || fboDepthRb == 0) return false

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboColorTex)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8,
            fboWidth, fboHeight, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)

        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, fboDepthRb)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, depthFormat, fboWidth, fboHeight)
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, 0)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, fboColorTex, 0
        )
        GLES30.glFramebufferRenderbuffer(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
            GLES30.GL_RENDERBUFFER, fboDepthRb
        )
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        return status == GLES30.GL_FRAMEBUFFER_COMPLETE
    }

    private fun deletePostFbo() {
        if (fboId != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
            fboId = 0
        }
        if (fboColorTex != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(fboColorTex), 0)
            fboColorTex = 0
        }
        if (fboDepthRb != 0) {
            GLES30.glDeleteRenderbuffers(1, intArrayOf(fboDepthRb), 0)
            fboDepthRb = 0
        }
        fboAvailable = false
    }

    private fun releaseGlResources() {
        deletePostFbo()
        skyDomeGl?.release(); skyDomeGl = null
        showroomFloorGl?.release(); showroomFloorGl = null
        fullscreenQuadGl?.release(); fullscreenQuadGl = null
        particleAlphaGl?.release(); particleAlphaGl = null
        particleAddGl?.release(); particleAddGl = null

        trackGl?.release(); trackGl = null
        sceneryGl?.release(); sceneryGl = null
        bottleBlueGl?.release(); bottleBlueGl = null
        bottleGoldGl?.release(); bottleGoldGl = null
        countdownOrbGl?.release(); countdownOrbGl = null

        for (b in carGlCache.values) b.release()
        carGlCache.clear()
        for (w in wheelGlCache.values) w.release()
        wheelGlCache.clear()
        for (d in diffuserGlCache.values) d.release()
        diffuserGlCache.clear()

        carProgram?.let { if (it.id != 0) GLES30.glDeleteProgram(it.id) }; carProgram = null
        trackProgram?.let { if (it.id != 0) GLES30.glDeleteProgram(it.id) }; trackProgram = null
        skyboxProgram?.let { if (it.id != 0) GLES30.glDeleteProgram(it.id) }; skyboxProgram = null
        sceneryProgram?.let { if (it.id != 0) GLES30.glDeleteProgram(it.id) }; sceneryProgram = null
        particleProgram?.let { if (it.id != 0) GLES30.glDeleteProgram(it.id) }; particleProgram = null
        postFxProgram?.let { if (it.id != 0) GLES30.glDeleteProgram(it.id) }; postFxProgram = null
    }

    private fun buildRacerMatrix(r: RacerState): Mat4 {
        val base = Mat4.fromBasisAndTranslation(r.forward, r.up, r.position)
        val attitude = Mat4.rotationY(r.flatSpinRad) *
            Mat4.rotationZ(r.barrelRollRad + r.chassisRollRad) *
            Mat4.rotationX(-r.chassisPitchRad)
        return base * attitude
    }

    // --- Uniform Location Holders ---

    private class CarProgram(val id: Int) {
        val uMvp = GLES30.glGetUniformLocation(id, "uMvp")
        val uModel = GLES30.glGetUniformLocation(id, "uModel")
        val uViewPos = GLES30.glGetUniformLocation(id, "uViewPos")
        val uSunDir = GLES30.glGetUniformLocation(id, "uSunDir")
        val uSunColor = GLES30.glGetUniformLocation(id, "uSunColor")
        val uSkyZenith = GLES30.glGetUniformLocation(id, "uSkyZenith")
        val uSkyHorizon = GLES30.glGetUniformLocation(id, "uSkyHorizon")
        val uAccentNeon = GLES30.glGetUniformLocation(id, "uAccentNeon")
        val uFogColor = GLES30.glGetUniformLocation(id, "uFogColor")
        val uFogDensity = GLES30.glGetUniformLocation(id, "uFogDensity")
        val uPaintColor = GLES30.glGetUniformLocation(id, "uPaintColor")
        val uUnderglowColor = GLES30.glGetUniformLocation(id, "uUnderglowColor")
        val uHeadlightColor = GLES30.glGetUniformLocation(id, "uHeadlightColor")
        val uPaintFinish = GLES30.glGetUniformLocation(id, "uPaintFinish")
        val uBrakeIntensity = GLES30.glGetUniformLocation(id, "uBrakeIntensity")
        val uNitroGlow = GLES30.glGetUniformLocation(id, "uNitroGlow")
        val uGhostAlpha = GLES30.glGetUniformLocation(id, "uGhostAlpha")
        val uIsShowroom = GLES30.glGetUniformLocation(id, "uIsShowroom")
        val uSweepTime = GLES30.glGetUniformLocation(id, "uSweepTime")
        val uIsMirrored = GLES30.glGetUniformLocation(id, "uIsMirrored")
    }

    private class TrackProgram(val id: Int) {
        val uMvp = GLES30.glGetUniformLocation(id, "uMvp")
        val uModel = GLES30.glGetUniformLocation(id, "uModel")
        val uViewPos = GLES30.glGetUniformLocation(id, "uViewPos")
        val uSunDir = GLES30.glGetUniformLocation(id, "uSunDir")
        val uSunColor = GLES30.glGetUniformLocation(id, "uSunColor")
        val uSkyZenith = GLES30.glGetUniformLocation(id, "uSkyZenith")
        val uSkyHorizon = GLES30.glGetUniformLocation(id, "uSkyHorizon")
        val uAccentNeon = GLES30.glGetUniformLocation(id, "uAccentNeon")
        val uFogColor = GLES30.glGetUniformLocation(id, "uFogColor")
        val uFogDensity = GLES30.glGetUniformLocation(id, "uFogDensity")
        val uWetness = GLES30.glGetUniformLocation(id, "uWetness")
        val uTime = GLES30.glGetUniformLocation(id, "uTime")
        val uPlayerPos = GLES30.glGetUniformLocation(id, "uPlayerPos")
        val uPlayerForward = GLES30.glGetUniformLocation(id, "uPlayerForward")
        val uHeadlightStrength = GLES30.glGetUniformLocation(id, "uHeadlightStrength")
        val uCarShadowPos = GLES30.glGetUniformLocation(id, "uCarShadowPos")
        val uCarShadowHeight = GLES30.glGetUniformLocation(id, "uCarShadowHeight")
        val uIsShowroomFloor = GLES30.glGetUniformLocation(id, "uIsShowroomFloor")
        val uUnderglowColor = GLES30.glGetUniformLocation(id, "uUnderglowColor")
        val uHeadlightColor = GLES30.glGetUniformLocation(id, "uHeadlightColor")
    }

    private class SkyboxProgram(val id: Int) {
        val uMvp = GLES30.glGetUniformLocation(id, "uMvp")
        val uSkyZenith = GLES30.glGetUniformLocation(id, "uSkyZenith")
        val uSkyHorizon = GLES30.glGetUniformLocation(id, "uSkyHorizon")
        val uSunDir = GLES30.glGetUniformLocation(id, "uSunDir")
        val uSunColor = GLES30.glGetUniformLocation(id, "uSunColor")
        val uAccentNeon = GLES30.glGetUniformLocation(id, "uAccentNeon")
        val uTime = GLES30.glGetUniformLocation(id, "uTime")
        val uIsShowroom = GLES30.glGetUniformLocation(id, "uIsShowroom")
    }

    private class SceneryProgram(val id: Int) {
        val uMvp = GLES30.glGetUniformLocation(id, "uMvp")
        val uModel = GLES30.glGetUniformLocation(id, "uModel")
        val uViewPos = GLES30.glGetUniformLocation(id, "uViewPos")
        val uSunDir = GLES30.glGetUniformLocation(id, "uSunDir")
        val uSunColor = GLES30.glGetUniformLocation(id, "uSunColor")
        val uSkyZenith = GLES30.glGetUniformLocation(id, "uSkyZenith")
        val uSkyHorizon = GLES30.glGetUniformLocation(id, "uSkyHorizon")
        val uAccentNeon = GLES30.glGetUniformLocation(id, "uAccentNeon")
        val uFogColor = GLES30.glGetUniformLocation(id, "uFogColor")
        val uFogDensity = GLES30.glGetUniformLocation(id, "uFogDensity")
        val uTime = GLES30.glGetUniformLocation(id, "uTime")
    }

    private class ParticleProgram(val id: Int) {
        val uVp = GLES30.glGetUniformLocation(id, "uVp")
        val uModel = GLES30.glGetUniformLocation(id, "uModel")
        val uColorTint = GLES30.glGetUniformLocation(id, "uColorTint")
    }

    private class PostFxProgram(val id: Int) {
        val uSceneTex = GLES30.glGetUniformLocation(id, "uSceneTex")
        val uTexelSize = GLES30.glGetUniformLocation(id, "uTexelSize")
        val uSpeedBlur = GLES30.glGetUniformLocation(id, "uSpeedBlur")
        val uShockwavePulse = GLES30.glGetUniformLocation(id, "uShockwavePulse")
        val uTime = GLES30.glGetUniformLocation(id, "uTime")
        val uQualityLevel = GLES30.glGetUniformLocation(id, "uQualityLevel")
    }
}
