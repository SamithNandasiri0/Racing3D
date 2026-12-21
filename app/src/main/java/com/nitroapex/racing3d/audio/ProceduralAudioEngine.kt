package com.nitroapex.racing3d.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.nitroapex.racing3d.core.AudioTelemetry
import com.nitroapex.racing3d.core.EngineType
import com.nitroapex.racing3d.core.NitroStage
import com.nitroapex.racing3d.core.RacePhase
import com.nitroapex.racing3d.core.StuntSymbol
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Zero-asset real-time procedural audio synthesizer built on Android [AudioTrack]
 * (22,050 Hz mono 16-bit PCM, MODE_STREAM) running on a dedicated synthesis thread.
 * Falls back gracefully to silent operation on headless or audio-less environments.
 */
class ProceduralAudioEngine {

    companion object {
        const val SAMPLE_RATE = 22050
        private const val CHUNK_SAMPLES = 512
        private const val TWO_PI = 2.0 * PI
        private const val INV_SAMPLE_RATE = 1.0f / SAMPLE_RATE.toFloat()
        private const val TELEMETRY_STALE_NS = 450_000_000L
        private const val COLLISION_COOLDOWN_NS = 75_000_000L
        private const val MAX_VOICES = 20
    }

    private data class EngineProfile(
        val baseFreqHz: Float,
        val peakFreqHz: Float,
        val subOctave: Float,
        val harmonics: FloatArray,
        val drive: Float,
        val turboLevel: Float,
        val hybridWhine: Float
    )

    private enum class VoiceWave {
        SINE,
        BRIGHT_SYNTH,
        POWER_CHORD,
        BUZZ
    }

    private class SynthVoice {
        var active = false
        var delaySamples = 0
        var elapsedSamples = 0
        var durationSamples = 0
        var startFreqHz = 440f
        var endFreqHz = 440f
        var amplitude = 0.25f
        var phase = 0.0
        var phaseSub = 0.0
        var wave = VoiceWave.SINE
    }

    private sealed interface SoundCommand {
        data class CountdownBeep(val isGo: Boolean) : SoundCommand
        data class StuntChime(val symbol: StuntSymbol) : SoundCommand
        data object UiClick : SoundCommand
        data class Collision(val impulse: Float) : SoundCommand
        data object Takedown : SoundCommand
        data object ShockwaveBoom : SoundCommand
        data object GearPop : SoundCommand
        data object Blowoff : SoundCommand
    }

    private class BiquadBandPass {
        private var b0 = 0f
        private var b2 = 0f
        private var a1 = 0f
        private var a2 = 0f
        private var x1 = 0f
        private var x2 = 0f
        private var y1 = 0f
        private var y2 = 0f

        fun configure(centerFreqHz: Float, q: Float) {
            val fc = centerFreqHz.coerceIn(60f, SAMPLE_RATE * 0.42f)
            val safeQ = q.coerceIn(0.4f, 12f)
            val omega = (TWO_PI * fc / SAMPLE_RATE).toFloat()
            val alpha = sin(omega) / (2f * safeQ)
            val a0 = 1f + alpha
            b0 = alpha / a0
            b2 = -alpha / a0
            a1 = (-2f * cos(omega)) / a0
            a2 = (1f - alpha) / a0
        }

        fun process(x: Float): Float {
            val y = b0 * x + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            return y
        }

        fun reset() {
            x1 = 0f
            x2 = 0f
            y1 = 0f
            y2 = 0f
        }
    }

    private val telemetryLock = Any()
    private var currentTelemetry = AudioTelemetry()
    private var hasTelemetry = false
    private var lastTelemetryUpdateNs = 0L
    private var prevRpm = 0.2f
    private var prevThrottle = 0f
    private var prevNitroStage = NitroStage.NONE
    private var prevCollisionImpulse = 0f
    private var lastCollisionTriggerNs = 0L
    private var lastTakedownSeq = 0

    private val running = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    private val muted = AtomicBoolean(false)
    private val pauseLock = Object()
    private val commandQueue = ConcurrentLinkedQueue<SoundCommand>()

    private var synthThread: Thread? = null
    private var audioTrack: AudioTrack? = null

    private val profiles: Map<EngineType, EngineProfile> = mapOf(
        EngineType.V6_TT to EngineProfile(
            baseFreqHz = 48f,
            peakFreqHz = 265f,
            subOctave = 0.24f,
            harmonics = floatArrayOf(0.85f, 0.70f, 0.55f, 0.35f, 0.22f, 0.14f),
            drive = 1.60f,
            turboLevel = 0.85f,
            hybridWhine = 0f
        ),
        EngineType.FLAT_6 to EngineProfile(
            baseFreqHz = 54f,
            peakFreqHz = 315f,
            subOctave = 0.14f,
            harmonics = floatArrayOf(0.78f, 0.82f, 0.65f, 0.48f, 0.32f, 0.20f),
            drive = 1.45f,
            turboLevel = 0f,
            hybridWhine = 0f
        ),
        EngineType.V8_HYBRID to EngineProfile(
            baseFreqHz = 50f,
            peakFreqHz = 285f,
            subOctave = 0.32f,
            harmonics = floatArrayOf(0.90f, 0.68f, 0.46f, 0.44f, 0.24f, 0.15f),
            drive = 1.65f,
            turboLevel = 0.45f,
            hybridWhine = 0.75f
        ),
        EngineType.V8_TT to EngineProfile(
            baseFreqHz = 56f,
            peakFreqHz = 325f,
            subOctave = 0.25f,
            harmonics = floatArrayOf(0.82f, 0.62f, 0.72f, 0.38f, 0.34f, 0.18f),
            drive = 1.80f,
            turboLevel = 0.90f,
            hybridWhine = 0f
        ),
        EngineType.V10 to EngineProfile(
            baseFreqHz = 64f,
            peakFreqHz = 380f,
            subOctave = 0.16f,
            harmonics = floatArrayOf(0.75f, 0.88f, 0.68f, 0.40f, 0.52f, 0.25f),
            drive = 1.55f,
            turboLevel = 0f,
            hybridWhine = 0f
        ),
        EngineType.V12 to EngineProfile(
            baseFreqHz = 72f,
            peakFreqHz = 430f,
            subOctave = 0.14f,
            harmonics = floatArrayOf(0.82f, 0.78f, 0.70f, 0.50f, 0.36f, 0.38f),
            drive = 1.50f,
            turboLevel = 0f,
            hybridWhine = 0f
        ),
        EngineType.W16 to EngineProfile(
            baseFreqHz = 44f,
            peakFreqHz = 245f,
            subOctave = 0.45f,
            harmonics = floatArrayOf(0.95f, 0.78f, 0.52f, 0.42f, 0.22f, 0.14f),
            drive = 1.85f,
            turboLevel = 1.0f,
            hybridWhine = 0f
        )
    )

    fun start() {
        synchronized(this) {
            if (running.get()) return
            paused.set(false)
            val track = createAudioTrack()
            audioTrack = track
            if (track == null) {
                // Graceful silent fallback on headless environments.
                running.set(false)
                commandQueue.clear()
                return
            }
            try {
                track.play()
            } catch (_: Throwable) {
                safeReleaseTrack(track)
                audioTrack = null
                running.set(false)
                return
            }
            running.set(true)
            synthThread = Thread(::synthesisLoop, "NitroApexAudioSynth").apply {
                priority = Thread.MAX_PRIORITY
                isDaemon = true
                start()
            }
        }
    }

    fun pause() {
        paused.set(true)
        try {
            audioTrack?.pause()
            audioTrack?.flush()
        } catch (_: Throwable) {
        }
    }

    fun resume() {
        paused.set(false)
        try {
            if (running.get()) {
                audioTrack?.play()
            }
        } catch (_: Throwable) {
        }
        synchronized(pauseLock) {
            pauseLock.notifyAll()
        }
    }

    fun release() {
        val threadToJoin: Thread?
        val trackToRelease: AudioTrack?
        synchronized(this) {
            running.set(false)
            paused.set(false)
            threadToJoin = synthThread
            trackToRelease = audioTrack
            synthThread = null
            audioTrack = null
        }
        synchronized(pauseLock) {
            pauseLock.notifyAll()
        }
        try {
            threadToJoin?.join(400L)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        safeReleaseTrack(trackToRelease)
        commandQueue.clear()
    }

    fun setMuted(muted: Boolean) {
        this.muted.set(muted)
    }

    fun updateTelemetry(telemetry: AudioTelemetry) {
        val nowNs = System.nanoTime()
        synchronized(telemetryLock) {
            val safeRpm = telemetry.rpmNormalized.takeIf { it.isFinite() }?.coerceIn(0f, 1.1f) ?: 0.2f
            val safeThrottle = telemetry.throttle.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
            val safeSpeed = telemetry.speedKmh.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
            val safeImpulse = telemetry.collisionImpulse.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f

            if (hasTelemetry && telemetry.phase == RacePhase.RACING) {
                // Detect gear upshift from sharp RPM drop under throttle.
                if (safeThrottle > 0.3f && safeSpeed > 45f && (prevRpm - safeRpm) > 0.14f) {
                    enqueueIfRunning(SoundCommand.GearPop)
                }
                // Detect turbo blow-off flutter on rapid throttle lift at high RPM.
                if (prevThrottle > 0.65f && safeThrottle < 0.20f && prevRpm > 0.58f) {
                    val prof = profiles[telemetry.engineType]
                    if (prof != null && prof.turboLevel > 0.2f) {
                        enqueueIfRunning(SoundCommand.Blowoff)
                    }
                }
            }

            if (telemetry.nitroStage == NitroStage.SHOCKWAVE && prevNitroStage != NitroStage.SHOCKWAVE) {
                enqueueIfRunning(SoundCommand.ShockwaveBoom)
            }

            if (safeImpulse > 0.05f &&
                (prevCollisionImpulse <= 0.05f ||
                    (safeImpulse > prevCollisionImpulse * 1.35f &&
                        nowNs - lastCollisionTriggerNs > COLLISION_COOLDOWN_NS))
            ) {
                lastCollisionTriggerNs = nowNs
                enqueueIfRunning(SoundCommand.Collision(safeImpulse.coerceIn(0.12f, 1.5f)))
            }

            if (telemetry.takedownEventSeq > lastTakedownSeq && telemetry.takedownEventSeq > 0) {
                enqueueIfRunning(SoundCommand.Takedown)
            }
            lastTakedownSeq = telemetry.takedownEventSeq

            prevRpm = safeRpm
            prevThrottle = safeThrottle
            prevNitroStage = telemetry.nitroStage
            prevCollisionImpulse = safeImpulse
            currentTelemetry = telemetry.copy(
                rpmNormalized = safeRpm,
                throttle = safeThrottle,
                speedKmh = safeSpeed,
                collisionImpulse = safeImpulse
            )
            hasTelemetry = true
            lastTelemetryUpdateNs = nowNs
        }
    }

    fun playCountdownBeep(isGo: Boolean) {
        enqueueIfRunning(SoundCommand.CountdownBeep(isGo))
    }

    fun playStuntChime(symbol: StuntSymbol) {
        enqueueIfRunning(SoundCommand.StuntChime(symbol))
    }

    fun playUiClick() {
        enqueueIfRunning(SoundCommand.UiClick)
    }

    private fun enqueueIfRunning(cmd: SoundCommand) {
        if (!running.get() || muted.get()) return
        if (commandQueue.size < 48) {
            commandQueue.offer(cmd)
        }
    }

    private fun createAudioTrack(): AudioTrack? {
        return try {
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return null
            val bufferBytes = max(minBuf, CHUNK_SAMPLES * 4)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                safeReleaseTrack(track)
                null
            } else {
                track
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun safeReleaseTrack(track: AudioTrack?) {
        if (track == null) return
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.stop()
            }
        } catch (_: Throwable) {
        }
        try {
            track.release()
        } catch (_: Throwable) {
        }
    }

    private fun synthesisLoop() {
        val pcmBuffer = ShortArray(CHUNK_SAMPLES)
        val voices = Array(MAX_VOICES) { SynthVoice() }

        var rngState = 0x5A17C0DE
        var enginePhase = 0.0
        var turboPhase = 0.0
        var hybridPhase = 0.0
        var nitroTurbinePhase = 0.0
        var screechLfoPhase = 0.0

        var smoothRpm = 0.2f
        var smoothThrottle = 0f
        var smoothSpeed = 0f
        var smoothEngineGate = 0f
        var smoothDriftEnv = 0f
        var smoothNitroEnv = 0f
        var smoothMasterMute = 1f

        var gearPopEnv = 0f
        var gearPopPhase = 0.0
        var blowoffEnv = 0f
        var blowoffPhase = 0.0
        var shockwaveEnv = 0f
        var shockwavePhase = 0.0
        var collisionEnv = 0f
        var collisionIntensity = 0f
        var collisionPhaseA = 0.0
        var collisionPhaseB = 0.0
        var takedownBoomEnv = 0f
        var takedownBoomPhase = 0.0

        var nitroLowPassState = 0f
        val screechBp1 = BiquadBandPass().apply { configure(1220f, 4.2f) }
        val screechBp2 = BiquadBandPass().apply { configure(2380f, 4.8f) }
        val collisionBp = BiquadBandPass().apply { configure(1350f, 1.8f) }

        var finishedCooldownSamples = 0

        while (running.get()) {
            if (paused.get()) {
                synchronized(pauseLock) {
                    while (paused.get() && running.get()) {
                        try {
                            pauseLock.wait(250L)
                        } catch (_: InterruptedException) {
                            break
                        }
                    }
                }
                continue
            }

            // Snapshot telemetry
            val tel: AudioTelemetry
            val telemetryActive: Boolean
            val nowNs = System.nanoTime()
            synchronized(telemetryLock) {
                tel = currentTelemetry
                val stale = !hasTelemetry || (nowNs - lastTelemetryUpdateNs > TELEMETRY_STALE_NS)
                telemetryActive = !stale
            }

            // Drain one-shot commands into pre-allocated voices / envelopes
            while (true) {
                val cmd = commandQueue.poll() ?: break
                when (cmd) {
                    is SoundCommand.CountdownBeep -> {
                        if (cmd.isGo) {
                            spawnVoice(voices, 1046.5f, 1046.5f, 0.34f, 0.26f, 0f, VoiceWave.BRIGHT_SYNTH)
                            spawnVoice(voices, 1567.98f, 1567.98f, 0.36f, 0.22f, 0.03f, VoiceWave.BRIGHT_SYNTH)
                        } else {
                            spawnVoice(voices, 523.25f, 523.25f, 0.16f, 0.24f, 0f, VoiceWave.BRIGHT_SYNTH)
                        }
                    }
                    is SoundCommand.StuntChime -> enqueueStuntVoices(voices, cmd.symbol)
                    SoundCommand.UiClick -> {
                        spawnVoice(voices, 1380f, 820f, 0.028f, 0.20f, 0f, VoiceWave.SINE)
                    }
                    is SoundCommand.Collision -> {
                        collisionEnv = 1f
                        collisionIntensity = cmd.impulse.coerceIn(0.2f, 1.4f)
                        collisionPhaseA = 0.0
                        collisionPhaseB = 0.0
                        collisionBp.reset()
                    }
                    SoundCommand.Takedown -> {
                        takedownBoomEnv = 1f
                        takedownBoomPhase = 0.0
                        spawnVoice(voices, 329.63f, 329.63f, 0.24f, 0.26f, 0f, VoiceWave.POWER_CHORD)
                        spawnVoice(voices, 493.88f, 659.25f, 0.38f, 0.28f, 0.06f, VoiceWave.POWER_CHORD)
                    }
                    SoundCommand.ShockwaveBoom -> {
                        shockwaveEnv = 1f
                        shockwavePhase = 0.0
                    }
                    SoundCommand.GearPop -> {
                        gearPopEnv = 1f
                        gearPopPhase = 0.0
                    }
                    SoundCommand.Blowoff -> {
                        blowoffEnv = 1f
                        blowoffPhase = 0.0
                    }
                }
            }

            if (tel.phase == RacePhase.FINISHED && tel.throttle <= 0.02f) {
                finishedCooldownSamples += CHUNK_SAMPLES
            } else {
                finishedCooldownSamples = 0
            }
            val engineDesiredGate = if (telemetryActive && finishedCooldownSamples < SAMPLE_RATE) 1f else 0f

            val profile = profiles[tel.engineType] ?: profiles.getValue(EngineType.V10)
            val isMutedNow = muted.get()
            val targetMuteGain = if (isMutedNow) 0f else 1f

            // Update tire screech filter frequencies smoothly per chunk
            val screechWobble = 1f + 0.08f * sin(screechLfoPhase).toFloat()
            screechLfoPhase = (screechLfoPhase + TWO_PI * 9.5 * CHUNK_SAMPLES * INV_SAMPLE_RATE) % TWO_PI
            val speedRatio = (smoothSpeed / 320f).coerceIn(0f, 1.2f)
            screechBp1.configure((1080f + speedRatio * 340f) * screechWobble, 4.0f)
            screechBp2.configure((2100f + speedRatio * 550f) * screechWobble, 4.5f)

            val driftTarget = if (engineDesiredGate > 0.5f && tel.isDrifting && !tel.isAirborne && tel.speedKmh > 25f) {
                (0.45f + 0.55f * (tel.speedKmh / 240f).coerceIn(0f, 1f))
            } else {
                0f
            }

            val nitroTarget = if (engineDesiredGate > 0.5f) {
                when (tel.nitroStage) {
                    NitroStage.NONE -> 0f
                    NitroStage.NORMAL -> 0.55f
                    NitroStage.PERFECT -> 0.78f
                    NitroStage.SHOCKWAVE -> 1.0f
                }
            } else {
                0f
            }

            for (i in 0 until CHUNK_SAMPLES) {
                // Fast xorshift32 PRNG in [-1, 1]
                rngState = rngState xor (rngState shl 13)
                rngState = rngState xor (rngState ushr 17)
                rngState = rngState xor (rngState shl 5)
                val whiteNoise = (rngState ushr 8) * (1f / 8388608f) - 1f

                // Smooth telemetry controls
                smoothRpm += (tel.rpmNormalized - smoothRpm) * 0.0045f
                smoothThrottle += (tel.throttle - smoothThrottle) * 0.006f
                smoothSpeed += (tel.speedKmh - smoothSpeed) * 0.002f
                smoothEngineGate += (engineDesiredGate - smoothEngineGate) * 0.0018f
                smoothDriftEnv += (driftTarget - smoothDriftEnv) * (if (driftTarget > smoothDriftEnv) 0.006f else 0.0015f)
                smoothNitroEnv += (nitroTarget - smoothNitroEnv) * (if (nitroTarget > smoothNitroEnv) 0.008f else 0.002f)
                smoothMasterMute += (targetMuteGain - smoothMasterMute) * 0.005f

                var mix = 0f

                // 1. Engine harmonic synthesis + turbo + hybrid electric whine
                if (smoothEngineGate > 0.001f) {
                    val f0 = profile.baseFreqHz + (profile.peakFreqHz - profile.baseFreqHz) * smoothRpm.coerceIn(0f, 1.05f)
                    enginePhase += (f0 * INV_SAMPLE_RATE).toDouble()
                    if (enginePhase >= 2.0) enginePhase -= 2.0 // mod 2 supports 0.5x sub-octave cleanly

                    val radBase = TWO_PI * enginePhase
                    var engineWave = profile.subOctave * sin(radBase * 0.5).toFloat()
                    val h = profile.harmonics
                    for (k in h.indices) {
                        val harmonicNum = k + 1
                        if (f0 * harmonicNum < SAMPLE_RATE * 0.44f) {
                            engineWave += h[k] * sin(radBase * harmonicNum).toFloat()
                        }
                    }
                    // Soft combustion saturation driven by throttle
                    val drive = profile.drive * (0.72f + 0.48f * smoothThrottle)
                    val saturatedEngine = tanh((engineWave * drive * 0.42f).toDouble()).toFloat()
                    val engineGain = (0.14f + 0.24f * smoothThrottle + 0.08f * smoothRpm) * smoothEngineGate
                    mix += saturatedEngine * engineGain

                    // Turbo spool whistle
                    if (profile.turboLevel > 0.01f) {
                        val turboFreq = 1250f + smoothRpm * 3200f
                        turboPhase = (turboPhase + turboFreq * INV_SAMPLE_RATE) % 1.0
                        val turboGain = profile.turboLevel * (0.012f + 0.055f * smoothThrottle * smoothRpm * smoothRpm) * smoothEngineGate
                        mix += sin(TWO_PI * turboPhase).toFloat() * turboGain
                    }

                    // Hybrid electric inverter whine (e.g. P1 GTR / SF90 XX)
                    if (profile.hybridWhine > 0.01f) {
                        val hybridFreq = 580f + (smoothSpeed / 400f).coerceIn(0f, 1f) * 2100f
                        hybridPhase = (hybridPhase + hybridFreq * INV_SAMPLE_RATE) % 1.0
                        val hybridGain = profile.hybridWhine * (0.018f + 0.032f * smoothThrottle) * smoothEngineGate
                        mix += sin(TWO_PI * hybridPhase).toFloat() * hybridGain
                    }
                }

                // 2. Upshift exhaust pop & turbo blow-off flutter
                if (gearPopEnv > 0.001f) {
                    val popFreq = 55f + 135f * gearPopEnv
                    gearPopPhase += (popFreq * INV_SAMPLE_RATE).toDouble()
                    val popTone = sin(TWO_PI * gearPopPhase).toFloat() * 0.55f + whiteNoise * 0.45f
                    mix += popTone * gearPopEnv * 0.26f
                    gearPopEnv *= 0.9968f
                }
                if (blowoffEnv > 0.001f) {
                    val flutter = 0.5f + 0.5f * sin(TWO_PI * (1f - blowoffEnv) * 6.5).toFloat()
                    val chirpFreq = 1850f + 1100f * blowoffEnv
                    blowoffPhase += (chirpFreq * INV_SAMPLE_RATE).toDouble()
                    val chirp = (sin(TWO_PI * blowoffPhase).toFloat() * 0.6f + whiteNoise * 0.4f) * flutter
                    mix += chirp * blowoffEnv * 0.10f
                    blowoffEnv *= 0.9985f
                }

                // 3. Band-pass tire drift screech
                if (smoothDriftEnv > 0.002f) {
                    val screech = screechBp1.process(whiteNoise) * 0.65f + screechBp2.process(whiteNoise) * 0.55f
                    mix += screech * smoothDriftEnv * 0.24f
                }

                // 4. Nitro jet plasma roar + Perfect shimmer + Shockwave sub-bass boom
                if (smoothNitroEnv > 0.002f) {
                    // Filtered noise roar (~320..950 Hz)
                    val lpAlpha = if (tel.nitroStage == NitroStage.PERFECT || tel.nitroStage == NitroStage.SHOCKWAVE) 0.22f else 0.13f
                    nitroLowPassState += (whiteNoise - nitroLowPassState) * lpAlpha
                    val turbFreq = when (tel.nitroStage) {
                        NitroStage.SHOCKWAVE -> 110f + 190f * smoothRpm
                        NitroStage.PERFECT -> 390f + 220f * smoothRpm
                        else -> 270f + 160f * smoothRpm
                    }
                    nitroTurbinePhase = (nitroTurbinePhase + turbFreq * INV_SAMPLE_RATE) % 1.0
                    val plasmaTone = sin(TWO_PI * nitroTurbinePhase).toFloat() * 0.4f +
                        sin(TWO_PI * nitroTurbinePhase * 2.0).toFloat() * 0.2f
                    val nitroSig = nitroLowPassState * 0.85f + plasmaTone * 0.35f
                    mix += nitroSig * smoothNitroEnv * 0.26f
                }
                if (shockwaveEnv > 0.001f) {
                    val boomFreq = 36f + 118f * shockwaveEnv * shockwaveEnv
                    shockwavePhase += (boomFreq * INV_SAMPLE_RATE).toDouble()
                    val boom = sin(TWO_PI * shockwavePhase).toFloat() +
                        0.35f * sin(TWO_PI * shockwavePhase * 0.5).toFloat()
                    mix += boom * shockwaveEnv * 0.48f
                    shockwaveEnv *= 0.9991f
                }

                // 5. Metallic collision crunch
                if (collisionEnv > 0.001f) {
                    val thudFreq = 44f + 85f * collisionEnv
                    collisionPhaseA += (thudFreq * INV_SAMPLE_RATE).toDouble()
                    collisionPhaseB += (465f * INV_SAMPLE_RATE).toDouble()
                    val mod = sin(TWO_PI * collisionPhaseB * 1.63).toFloat() * 2.5
                    val clang = sin(TWO_PI * collisionPhaseB + mod).toFloat()
                    val crunch = collisionBp.process(whiteNoise) * 1.4f
                    val thud = sin(TWO_PI * collisionPhaseA).toFloat()
                    val impactMix = thud * 0.45f + clang * 0.28f + crunch * 0.55f
                    mix += impactMix * collisionEnv * 0.34f * collisionIntensity
                    collisionEnv *= 0.9986f
                }

                // 6. Takedown sub-explosion boom
                if (takedownBoomEnv > 0.001f) {
                    val tdFreq = 34f + 110f * takedownBoomEnv
                    takedownBoomPhase += (tdFreq * INV_SAMPLE_RATE).toDouble()
                    val tdMix = sin(TWO_PI * takedownBoomPhase).toFloat() * 0.7f + whiteNoise * 0.3f * takedownBoomEnv
                    mix += tdMix * takedownBoomEnv * 0.42f
                    takedownBoomEnv *= 0.9990f
                }

                // 7. Discrete one-shot synth voices (countdown, stunts, UI clicks, takedown chord)
                var voiceSum = 0f
                for (vIdx in 0 until MAX_VOICES) {
                    val v = voices[vIdx]
                    if (!v.active) continue
                    if (v.delaySamples > 0) {
                        v.delaySamples--
                        continue
                    }
                    val progress = v.elapsedSamples.toFloat() / max(1, v.durationSamples).toFloat()
                    if (progress >= 1f) {
                        v.active = false
                        continue
                    }
                    val freq = v.startFreqHz + (v.endFreqHz - v.startFreqHz) * progress
                    v.phase = (v.phase + freq * INV_SAMPLE_RATE) % 1.0
                    val sample = when (v.wave) {
                        VoiceWave.SINE -> sin(TWO_PI * v.phase).toFloat()
                        VoiceWave.BRIGHT_SYNTH -> {
                            sin(TWO_PI * v.phase).toFloat() * 0.75f +
                                sin(TWO_PI * v.phase * 2.0).toFloat() * 0.25f
                        }
                        VoiceWave.POWER_CHORD -> {
                            v.phaseSub = (v.phaseSub + freq * 1.5 * INV_SAMPLE_RATE) % 1.0
                            sin(TWO_PI * v.phase).toFloat() * 0.6f +
                                sin(TWO_PI * v.phaseSub).toFloat() * 0.35f +
                                sin(TWO_PI * v.phase * 2.0).toFloat() * 0.2f
                        }
                        VoiceWave.BUZZ -> {
                            val s = sin(TWO_PI * v.phase).toFloat()
                            tanh((s * 2.4).toDouble()).toFloat()
                        }
                    }
                    // Smooth clickless attack/decay envelope
                    val attack = min(1f, v.elapsedSamples / (SAMPLE_RATE * 0.005f))
                    val decay = exp((-3.6f * progress).toDouble()).toFloat() * (1f - progress * progress)
                    voiceSum += sample * v.amplitude * attack * decay
                    v.elapsedSamples++
                }
                mix += voiceSum

                // Soft master limiter + mute gate
                val limited = tanh((mix * 1.15f).toDouble()).toFloat() * smoothMasterMute
                val pcm = (limited.coerceIn(-0.98f, 0.98f) * 32767f).toInt().toShort()
                pcmBuffer[i] = pcm
            }

            val track = audioTrack
            if (track == null || !running.get()) break
            try {
                track.write(pcmBuffer, 0, CHUNK_SAMPLES)
            } catch (_: Throwable) {
                break
            }
        }
    }

    private fun spawnVoice(
        voices: Array<SynthVoice>,
        startFreqHz: Float,
        endFreqHz: Float,
        durationSec: Float,
        amplitude: Float,
        delaySec: Float,
        wave: VoiceWave
    ) {
        var slot: SynthVoice? = null
        var oldestElapsed = -1
        var oldestSlot: SynthVoice = voices[0]
        for (v in voices) {
            if (!v.active) {
                slot = v
                break
            }
            if (v.elapsedSamples > oldestElapsed) {
                oldestElapsed = v.elapsedSamples
                oldestSlot = v
            }
        }
        val target = slot ?: oldestSlot
        target.active = true
        target.delaySamples = max(0, (delaySec * SAMPLE_RATE).toInt())
        target.elapsedSamples = 0
        target.durationSamples = max(1, (durationSec * SAMPLE_RATE).toInt())
        target.startFreqHz = startFreqHz
        target.endFreqHz = endFreqHz
        target.amplitude = amplitude
        target.phase = 0.0
        target.phaseSub = 0.0
        target.wave = wave
    }

    private fun enqueueStuntVoices(voices: Array<SynthVoice>, symbol: StuntSymbol) {
        when (symbol) {
            StuntSymbol.PERFECT_NITRO -> {
                spawnVoice(voices, 659.25f, 659.25f, 0.14f, 0.22f, 0f, VoiceWave.BRIGHT_SYNTH)
                spawnVoice(voices, 987.77f, 1046.5f, 0.24f, 0.24f, 0.06f, VoiceWave.BRIGHT_SYNTH)
            }
            StuntSymbol.SHOCKWAVE -> {
                spawnVoice(voices, 220f, 880f, 0.34f, 0.26f, 0f, VoiceWave.POWER_CHORD)
            }
            StuntSymbol.BARREL_ROLL -> {
                spawnVoice(voices, 523.25f, 523.25f, 0.12f, 0.20f, 0f, VoiceWave.BRIGHT_SYNTH)
                spawnVoice(voices, 659.25f, 659.25f, 0.12f, 0.20f, 0.06f, VoiceWave.BRIGHT_SYNTH)
                spawnVoice(voices, 783.99f, 783.99f, 0.14f, 0.22f, 0.12f, VoiceWave.BRIGHT_SYNTH)
                spawnVoice(voices, 1046.5f, 1046.5f, 0.26f, 0.24f, 0.18f, VoiceWave.BRIGHT_SYNTH)
            }
            StuntSymbol.FLAT_SPIN -> {
                spawnVoice(voices, 587.33f, 587.33f, 0.12f, 0.20f, 0f, VoiceWave.BRIGHT_SYNTH)
                spawnVoice(voices, 739.99f, 739.99f, 0.12f, 0.20f, 0.06f, VoiceWave.BRIGHT_SYNTH)
                spawnVoice(voices, 880.0f, 880.0f, 0.24f, 0.22f, 0.12f, VoiceWave.BRIGHT_SYNTH)
            }
            StuntSymbol.TAKEDOWN -> {
                spawnVoice(voices, 329.63f, 659.25f, 0.28f, 0.24f, 0f, VoiceWave.POWER_CHORD)
            }
            StuntSymbol.NEAR_MISS -> {
                spawnVoice(voices, 1174.66f, 1479.98f, 0.13f, 0.16f, 0f, VoiceWave.SINE)
            }
            StuntSymbol.LAP_COMPLETE -> {
                spawnVoice(voices, 783.99f, 783.99f, 0.16f, 0.22f, 0f, VoiceWave.BRIGHT_SYNTH)
                spawnVoice(voices, 1046.5f, 1046.5f, 0.28f, 0.24f, 0.09f, VoiceWave.BRIGHT_SYNTH)
            }
            StuntSymbol.FINAL_LAP -> {
                spawnVoice(voices, 783.99f, 783.99f, 0.14f, 0.22f, 0f, VoiceWave.POWER_CHORD)
                spawnVoice(voices, 987.77f, 987.77f, 0.14f, 0.22f, 0.09f, VoiceWave.POWER_CHORD)
                spawnVoice(voices, 1318.51f, 1318.51f, 0.34f, 0.26f, 0.18f, VoiceWave.POWER_CHORD)
            }
            StuntSymbol.WRONG_WAY -> {
                spawnVoice(voices, 210f, 195f, 0.13f, 0.22f, 0f, VoiceWave.BUZZ)
                spawnVoice(voices, 210f, 195f, 0.13f, 0.22f, 0.16f, VoiceWave.BUZZ)
            }
        }
    }
}
