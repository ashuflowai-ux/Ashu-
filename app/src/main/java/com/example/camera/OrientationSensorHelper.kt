package com.example.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.atan2

class OrientationSensorHelper(
    context: Context,
    private val onRollUpdated: (rollDegrees: Float, isLevel: Boolean) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var smoothedRoll = 0f
    private var lastIsLevel = true
    private var lastEmitMs = 0L

    fun start() {
        accelSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val now = System.currentTimeMillis()
        if (now - lastEmitMs < 40L) return // ~25 Hz smooth UI updates
        lastEmitMs = now

        val ax = event.values[0]
        val ay = event.values[1]
        val rawDeg = Math.toDegrees(atan2(-ax.toDouble(), ay.toDouble())).toFloat()

        // Snap relative to nearest 90° increment so level works in portrait & landscape
        val nearestCardinal = when {
            rawDeg > 45f && rawDeg <= 135f -> 90f
            rawDeg < -45f && rawDeg >= -135f -> -90f
            abs(rawDeg) > 135f -> if (rawDeg > 0) 180f else -180f
            else -> 0f
        }
        val delta = (rawDeg - nearestCardinal).coerceIn(-45f, 45f)
        smoothedRoll = smoothedRoll * 0.78f + delta * 0.22f
        val isLevel = abs(smoothedRoll) < 1.1f
        if (isLevel != lastIsLevel || abs(smoothedRoll) >= 0.3f) {
            lastIsLevel = isLevel
            onRollUpdated(smoothedRoll, isLevel)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
