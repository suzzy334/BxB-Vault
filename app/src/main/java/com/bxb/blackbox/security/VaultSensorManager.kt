package com.bxb.blackbox.security

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.sqrt

data class TiltVector(
    val pitchNormalized: Float = 0f,
    val rollNormalized: Float = 0f
)

/**
 * BxB Umbra hardware sensor shield:
 * - Optional gyroscope tilt vector for optional matte specular sheen (off by default in STILL).
 * - Accelerometer Flip-to-Hide & Shake-to-Lock rapid privacy triggers.
 */
class VaultSensorManager(
    context: Context,
    private val onEmergencyShieldTriggered: () -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val _tilt = MutableStateFlow(TiltVector())
    val tilt: StateFlow<TiltVector> = _tilt.asStateFlow()

    var shieldEnabled: Boolean = true
    var rotationTrackingEnabled: Boolean = false
    private var lastShakeTimestamp = 0L
    private var faceDownStartMs = 0L

    fun start() {
        if (rotationTrackingEnabled) {
            rotationSensor?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
            }
        }
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        faceDownStartMs = 0L
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                if (!rotationTrackingEnabled) return
                val matrix = FloatArray(9)
                val orientation = FloatArray(3)
                SensorManager.getRotationMatrixFromVector(matrix, event.values)
                SensorManager.getOrientation(matrix, orientation)
                val pitch = (orientation[1] / 0.8f).coerceIn(-1f, 1f)
                val roll = (orientation[2] / 0.8f).coerceIn(-1f, 1f)
                _tilt.value = TiltVector(pitchNormalized = pitch, rollNormalized = roll)
            }

            Sensor.TYPE_ACCELEROMETER -> {
                if (!shieldEnabled) return
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val now = System.currentTimeMillis()

                if (z < -8.2f && abs(x) < 3.5f && abs(y) < 3.5f) {
                    if (faceDownStartMs == 0L) {
                        faceDownStartMs = now
                    } else if (now - faceDownStartMs > 320L) {
                        faceDownStartMs = 0L
                        onEmergencyShieldTriggered()
                        return
                    }
                } else {
                    faceDownStartMs = 0L
                }

                val gForce = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
                if (gForce > 2.45f && now - lastShakeTimestamp > 1200L) {
                    lastShakeTimestamp = now
                    onEmergencyShieldTriggered()
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
