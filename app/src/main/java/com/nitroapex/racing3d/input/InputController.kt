package com.nitroapex.racing3d.input

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.nitroapex.racing3d.core.ControlMode
import com.nitroapex.racing3d.core.InputState
import com.nitroapex.racing3d.core.MathUtil
import kotlin.math.abs
import kotlin.math.sign

/**
 * Thread-safe input state aggregator producing smoothed [InputState] snapshots
 * for the 120 Hz vehicle simulation.
 */
class InputController internal constructor(
    private val clockMs: () -> Long
) {
    constructor() : this({ System.nanoTime() / 1_000_000L })

    private val lock = Any()

    private var controlMode: ControlMode = ControlMode.TOUCH_STEER
    private var autoAccel: Boolean = true
    private var leftHeld: Boolean = false
    private var rightHeld: Boolean = false
    private var tiltSteer: Float = 0f
    private var wheelSteer: Float = 0f
    private var gasHeld: Boolean = false
    private var driftBrakeHeld: Boolean = false

    private var steerProgress: Float = 0f
    private var nitroTapSeq: Int = 0
    private var shockwaveTriggerSeq: Int = 0
    private var cameraToggleSeq: Int = 0
    private var lastNitroTapTimeMs: Long = 0L

    fun setTouchSteer(leftHeld: Boolean, rightHeld: Boolean) {
        synchronized(lock) {
            this.leftHeld = leftHeld
            this.rightHeld = rightHeld
        }
    }

    fun setTiltSteer(tiltNormalized: Float) {
        val safe = if (tiltNormalized.isFinite()) MathUtil.clamp(tiltNormalized, -1f, 1f) else 0f
        synchronized(lock) {
            this.tiltSteer = safe
        }
    }

    fun setWheelSteer(steerNormalized: Float) {
        val safe = if (steerNormalized.isFinite()) MathUtil.clamp(steerNormalized, -1f, 1f) else 0f
        synchronized(lock) {
            this.wheelSteer = safe
        }
    }

    fun setControlMode(mode: ControlMode) {
        synchronized(lock) {
            if (this.controlMode != mode) {
                this.controlMode = mode
                this.leftHeld = false
                this.rightHeld = false
                this.tiltSteer = 0f
                this.wheelSteer = 0f
            }
        }
    }

    fun setAutoAccel(enabled: Boolean) {
        synchronized(lock) {
            this.autoAccel = enabled
        }
    }

    fun setGasHeld(held: Boolean) {
        synchronized(lock) {
            this.gasHeld = held
        }
    }

    fun setDriftBrakeHeld(held: Boolean) {
        synchronized(lock) {
            this.driftBrakeHeld = held
        }
    }

    /**
     * Advances steering smoothing with a responsive non-linear curve and fast counter-steer snap,
     * returning the latest [InputState].
     */
    fun sampleInput(dt: Float): InputState {
        val dtClamped = if (dt.isFinite() && dt > 0f) dt.coerceIn(0.0001f, 0.05f) else 0f
        synchronized(lock) {
            val rawTarget = when (controlMode) {
                ControlMode.TOUCH_STEER -> when {
                    leftHeld && !rightHeld -> -1f
                    rightHeld && !leftHeld -> 1f
                    else -> 0f
                }
                ControlMode.TILT_GYRO -> tiltSteer
                ControlMode.STEERING_WHEEL -> wheelSteer
            }

            if (dtClamped > 0f) {
                val isCounterSteer = rawTarget * steerProgress < -0.02f
                val rate = when (controlMode) {
                    ControlMode.TOUCH_STEER -> when {
                        abs(rawTarget) < 0.01f -> 11.5f
                        isCounterSteer -> 18.0f
                        else -> 6.2f
                    }
                    ControlMode.TILT_GYRO,
                    ControlMode.STEERING_WHEEL -> if (isCounterSteer) 28.0f else 20.0f
                }
                steerProgress = MathUtil.moveTowards(steerProgress, rawTarget, rate * dtClamped)
            }

            val absSteer = abs(steerProgress)
            val shapedSteer = when (controlMode) {
                ControlMode.TOUCH_STEER ->
                    sign(steerProgress) * (0.45f * absSteer + 0.55f * absSteer * absSteer)
                ControlMode.TILT_GYRO,
                ControlMode.STEERING_WHEEL ->
                    sign(steerProgress) * (0.60f * absSteer + 0.40f * absSteer * absSteer)
            }

            val throttle = if (autoAccel || gasHeld) 1f else 0f
            return InputState(
                steer = MathUtil.clamp(shapedSteer, -1f, 1f),
                throttle = throttle,
                brakeOrDrift = driftBrakeHeld,
                nitroTapSeq = nitroTapSeq,
                shockwaveTriggerSeq = shockwaveTriggerSeq,
                cameraToggleSeq = cameraToggleSeq
            )
        }
    }

    /**
     * Records a nitro tap; a second tap within [DOUBLE_TAP_WINDOW_MS] (320 ms) also increments
     * [InputState.shockwaveTriggerSeq] so full nitro fires Shockwave.
     */
    fun triggerNitroTap() {
        val nowMs = clockMs()
        synchronized(lock) {
            nitroTapSeq++
            if (lastNitroTapTimeMs > 0L && (nowMs - lastNitroTapTimeMs) in 0L..DOUBLE_TAP_WINDOW_MS) {
                shockwaveTriggerSeq++
                lastNitroTapTimeMs = 0L
            } else {
                lastNitroTapTimeMs = nowMs
            }
        }
    }

    fun triggerCameraToggle() {
        synchronized(lock) {
            cameraToggleSeq++
        }
    }

    /**
     * Clears active held/analog inputs and pending double-tap timing (e.g., on pause or race reset).
     * Optionally resets event sequence counters when starting a fresh simulation.
     */
    fun resetControls(resetSequences: Boolean = false) {
        synchronized(lock) {
            leftHeld = false
            rightHeld = false
            tiltSteer = 0f
            wheelSteer = 0f
            gasHeld = false
            driftBrakeHeld = false
            steerProgress = 0f
            lastNitroTapTimeMs = 0L
            if (resetSequences) {
                nitroTapSeq = 0
                shockwaveTriggerSeq = 0
                cameraToggleSeq = 0
            }
        }
    }

    fun vibratePulse(context: Context?, durationMs: Long = 28L) {
        Companion.vibratePulse(context, durationMs)
    }

    companion object {
        const val DOUBLE_TAP_WINDOW_MS = 320L

        fun vibratePulse(context: Context?, durationMs: Long = 28L) {
            if (context == null) return
            val clampedMs = durationMs.coerceIn(1L, 1000L)
            try {
                val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                if (vibrator != null && vibrator.hasVibrator()) {
                    vibrator.vibrate(
                        VibrationEffect.createOneShot(clampedMs, VibrationEffect.DEFAULT_AMPLITUDE)
                    )
                }
            } catch (_: Throwable) {
                // Safe no-op on devices/tests without vibration support or permission
            }
        }
    }
}
