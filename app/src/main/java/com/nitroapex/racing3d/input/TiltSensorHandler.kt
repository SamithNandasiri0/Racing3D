package com.nitroapex.racing3d.input

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import com.nitroapex.racing3d.core.MathUtil
import kotlin.math.abs

/**
 * Reads landscape gravity/accelerometer tilt events and translates them into
 * display-rotation-compensated, low-pass-smoothed normalized steering in [-1f, 1f].
 */
class TiltSensorHandler(
    context: Context,
    private val onTiltChanged: (Float) -> Unit
) : SensorEventListener {

    constructor(context: Context, inputController: InputController) : this(
        context = context,
        onTiltChanged = { tilt -> inputController.setTiltSteer(tilt) }
    )

    private val appContext: Context = context.applicationContext ?: context
    private val displayContext: Context = context
    private val sensorManager: SensorManager? =
        appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    @Volatile
    private var sensitivity: Float = 1.0f

    @Volatile
    private var deadzone: Float = DEFAULT_DEADZONE

    @Volatile
    private var isStarted: Boolean = false

    @Volatile
    var currentTilt: Float = 0f
        private set

    private var smoothedTilt: Float = 0f

    fun setSensitivity(sensitivity: Float) {
        if (sensitivity.isFinite()) {
            this.sensitivity = MathUtil.clamp(sensitivity, 0.3f, 2.5f)
        }
    }

    fun setDeadzone(deadzone: Float) {
        if (deadzone.isFinite()) {
            this.deadzone = MathUtil.clamp(deadzone, 0f, 0.35f)
        }
    }

    fun start() {
        if (isStarted) return
        val mgr = sensorManager ?: return
        val sensor = mgr.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: mgr.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return
        smoothedTilt = 0f
        currentTilt = 0f
        val registered = try {
            mgr.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        } catch (_: Throwable) {
            false
        }
        isStarted = registered
    }

    fun stop() {
        if (isStarted) {
            try {
                sensorManager?.unregisterListener(this)
            } catch (_: Throwable) {
            }
            isStarted = false
        }
        smoothedTilt = 0f
        currentTilt = 0f
        onTiltChanged(0f)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.values.size < 2 || !isStarted) return

        val rotation = readDisplayRotation()
        val gx = event.values[0]
        val gy = event.values[1]
        if (!gx.isFinite() || !gy.isFinite()) return

        // Map physical phone tilt to screen left (-1) / right (+1) across landscape orientations.
        val rawLateralG = when (rotation) {
            Surface.ROTATION_90 -> gy / SensorManager.GRAVITY_EARTH
            Surface.ROTATION_270 -> -gy / SensorManager.GRAVITY_EARTH
            Surface.ROTATION_180 -> gx / SensorManager.GRAVITY_EARTH
            else -> -gx / SensorManager.GRAVITY_EARTH
        }

        val scaled = MathUtil.clamp((rawLateralG / MAX_TILT_SIN) * sensitivity, -1f, 1f)
        val dz = deadzone
        val deadzoned = if (abs(scaled) <= dz) {
            0f
        } else {
            val sign = if (scaled >= 0f) 1f else -1f
            val normalized = ((abs(scaled) - dz) / (1f - dz)).coerceIn(0f, 1f)
            sign * normalized
        }

        smoothedTilt += (deadzoned - smoothedTilt) * LOW_PASS_ALPHA
        if (abs(smoothedTilt) < 0.002f && deadzoned == 0f) {
            smoothedTilt = 0f
        }
        val clamped = MathUtil.clamp(smoothedTilt, -1f, 1f)
        currentTilt = clamped
        onTiltChanged(clamped)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // No-op
    }

    private fun readDisplayRotation(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                displayContext.display?.let { return it.rotation }
            } catch (_: UnsupportedOperationException) {
                // Non-visual context; fall back to DisplayManager.
            } catch (_: Throwable) {
            }
        }
        try {
            val dm = appContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            dm?.getDisplay(Display.DEFAULT_DISPLAY)?.let { return it.rotation }
        } catch (_: Throwable) {
        }
        try {
            @Suppress("DEPRECATION")
            val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            @Suppress("DEPRECATION")
            wm?.defaultDisplay?.let { return it.rotation }
        } catch (_: Throwable) {
        }
        return Surface.ROTATION_90
    }

    companion object {
        const val DEFAULT_DEADZONE = 0.05f
        private const val MAX_TILT_SIN = 0.52f // ~31 degrees tilt = full steering lock at sensitivity 1.0
        private const val LOW_PASS_ALPHA = 0.30f
    }
}
