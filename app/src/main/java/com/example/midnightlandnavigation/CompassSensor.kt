package com.example.midnightlandnavigation

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import kotlin.math.hypot

internal data class CompassReading(
    val degrees: Float? = null,
    val needsCalibration: Boolean = false,
    val needsLeveling: Boolean = false,
)

internal class CompassSensor(
    private val sensors: SensorManager,
    private val displayRotation: () -> Int,
    private val onReading: (CompassReading) -> Unit,
) : SensorEventListener {
    private val rotationVector = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelerometer = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magnetometer = sensors.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val rotation = FloatArray(9)
    private val screenRotation = FloatArray(9)
    private val orientation = FloatArray(3)
    private val gravity = FloatArray(3)
    private val magneticField = FloatArray(3)
    private var hasGravity = false
    private var hasMagneticField = false
    private var needsCalibration = false

    fun start(): Boolean {
        val delay = SensorManager.SENSOR_DELAY_UI
        if (rotationVector != null && sensors.registerListener(this, rotationVector, delay)) {
            return true
        }
        if (accelerometer != null && magnetometer != null &&
            sensors.registerListener(this, accelerometer, delay) &&
            sensors.registerListener(this, magnetometer, delay)
        ) {
            return true
        }
        stop()
        return false
    }

    fun stop() {
        sensors.unregisterListener(this)
        hasGravity = false
        hasMagneticField = false
        needsCalibration = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                needsCalibration = event.accuracy in 0..SensorManager.SENSOR_STATUS_ACCURACY_LOW
                SensorManager.getRotationMatrixFromVector(rotation, event.values)
            }
            Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_MAGNETIC_FIELD -> {
                if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                    event.values.copyInto(gravity, endIndex = 3)
                    hasGravity = true
                } else {
                    event.values.copyInto(magneticField, endIndex = 3)
                    hasMagneticField = true
                    needsCalibration = event.accuracy in 0..SensorManager.SENSOR_STATUS_ACCURACY_LOW
                }
                if (!hasGravity || !hasMagneticField) return
                if (!SensorManager.getRotationMatrix(rotation, null, gravity, magneticField)) {
                    onReading(CompassReading(needsCalibration = needsCalibration))
                    return
                }
            }
            else -> return
        }

        val (xAxis, yAxis) = when (displayRotation()) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        SensorManager.remapCoordinateSystem(rotation, xAxis, yAxis, screenRotation)

        // Heading is unstable when the top edge of the screen points almost straight up or down.
        if (hypot(screenRotation[1], screenRotation[4]) < 0.2f) {
            onReading(CompassReading(needsLeveling = true))
            return
        }

        SensorManager.getOrientation(screenRotation, orientation)
        val degrees = Math.toDegrees(orientation[0].toDouble()).toFloat()
        onReading(CompassReading(degrees, needsCalibration))
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}
