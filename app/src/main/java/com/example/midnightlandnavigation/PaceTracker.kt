package com.example.midnightlandnavigation

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal const val PACE_FRESH_FIX_SECONDS = 5L
private const val STEP_DELIVERY_GRACE_MS = 2_000L

internal data class PaceProgress(val meters: Float = 0f, val steps: Int = 0) {
    val reached: Boolean get() = meters >= 100f
    val nearFinish: Boolean get() = meters >= 95f && !reached
}

/** Uses sensor timestamps so a delayed step is counted only if it belongs to this walk. */
internal class PaceWalk(private val startedAt: Long) {
    private val stepTimes = mutableListOf<Long>()
    private var meters = 0f
    private var finishedAt: Long? = null

    val progress: PaceProgress
        get() = PaceProgress(meters, stepTimes.size)

    fun step(at: Long) {
        if (at >= startedAt && at <= (finishedAt ?: Long.MAX_VALUE)) stepTimes.add(at)
    }

    fun distance(meters: Float, at: Long) {
        if (at < startedAt || finishedAt != null) return
        this.meters = meters
        if (progress.reached) {
            finishedAt = at
            stepTimes.removeAll { it > at }
        }
    }
}

/** Listens for steps during a foreground trial and pairs them with fixes from the existing GPS listener. */
internal class PaceTracker(
    private val sensors: SensorManager,
    private val saveResult: (Int) -> Unit,
) : SensorEventListener {
    private val detector = sensors.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
    private val handler = Handler(Looper.getMainLooper())
    private var origin: Location? = null
    private var walk: PaceWalk? = null
    private val finish = Runnable { stop() }

    val available: Boolean get() = detector != null
    var active by mutableStateOf(false)
        private set
    var progress by mutableStateOf<PaceProgress?>(null)
        private set

    fun start(location: Location): Boolean {
        if (active || detector == null) return false
        val startedAt = SystemClock.elapsedRealtimeNanos()
        if (!sensors.registerListener(this, detector, SensorManager.SENSOR_DELAY_NORMAL, handler)) return false
        origin = Location(location)
        walk = PaceWalk(startedAt)
        progress = PaceProgress()
        active = true
        return true
    }

    fun onFix(location: Location) {
        val currentWalk = walk ?: return
        val start = origin ?: return
        val age = SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
        if (currentWalk.progress.reached || age >= PACE_FRESH_FIX_SECONDS * 1_000_000_000L) return

        // Straight-line distance from the start avoids accumulating GPS drift from every fix.
        currentWalk.distance(start.distanceTo(location), location.elapsedRealtimeNanos)
        val updated = currentWalk.progress
        progress = updated
        if (updated.reached) {
            saveResult(updated.steps)
            // Stop the distance at the first finish fix but allow steps already taken to arrive.
            handler.postDelayed(finish, STEP_DELIVERY_GRACE_MS)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val currentWalk = walk ?: return
        currentWalk.step(event.timestamp)
        val updated = currentWalk.progress
        if (updated == progress) return
        progress = updated
        if (updated.reached) saveResult(updated.steps)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    fun stop() {
        if (!active) return
        handler.removeCallbacks(finish)
        sensors.unregisterListener(this)
        if (progress?.reached != true) progress = null
        walk = null
        origin = null
        active = false
    }
}
