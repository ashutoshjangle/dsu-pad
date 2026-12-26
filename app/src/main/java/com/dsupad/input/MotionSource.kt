package com.dsupad.input

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import com.dsupad.dsu.DsuDialect
import com.dsupad.dsu.DsuMotion
import kotlin.math.abs

/** Reads the phone's gyroscope and accelerometer. Every gyro reading makes one sample. */
class MotionSource(context: Context) : SensorEventListener {
    data class Sample(val motion: DsuMotion, val timestampUs: Long, val restarts: Int)

    private val manager = context.getSystemService(SensorManager::class.java)
    private val gyroscope = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    val available get() = gyroscope != null && accelerometer != null

    /** `Display.getRotation()`; the UI thread keeps it current. */
    @Volatile var rotation = 0
    @Volatile var dialect = DsuDialect.NATIVE

    private val samples = SampleQueue<Sample>(capacity = 10) // 50 ms at 200 Hz
    private var thread: HandlerThread? = null

    // Sensor thread only
    private var acceleration: FloatArray? = null
    private var clockOffsetNs: Long? = null
    private var average = MotionAverage()
    private var tilt = 0f
    private var restarts = 0

    @Volatile private var resetAsked = false

    /** Makes the way the phone is held now the neutral position, and starts motion over in the game. */
    fun reset() { resetAsked = true }

    fun start() {
        if (!available || thread != null) return
        acceleration = null
        clockOffsetNs = null
        average = MotionAverage()
        val t = HandlerThread("motion").also { it.start(); thread = it }
        val handler = Handler(t.looper)
        manager.registerListener(this, accelerometer, PERIOD_US, handler)
        manager.registerListener(this, gyroscope, PERIOD_US, handler)
    }

    fun stop() {
        manager.unregisterListener(this)
        thread?.quitSafely()
        thread = null
        samples.clear()
    }

    /** The next sample in order, waiting for one up to [timeoutMs]; null if none came. */
    fun await(timeoutMs: Long): Sample? = samples.take(timeoutMs)

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            acceleration = event.values.clone()
            return
        }
        val acc = acceleration ?: return
        // Sensor time should be elapsedRealtime, but some phones use another clock.
        val offset = clockOffsetNs ?: (SystemClock.elapsedRealtimeNanos() - event.timestamp)
            .let { if (abs(it) > 1_000_000_000) it else 0 }.also { clockOffsetNs = it }
        val mean = average.add((event.timestamp + offset) / 1000, acc, event.values.clone())
        val turns = rotation
        if (resetAsked) {
            resetAsked = false
            tilt = MotionMapper.tilt(mean.acc, turns)
            restarts++
        }
        samples.put(Sample(MotionMapper.map(mean.acc, mean.gyro, turns, dialect, tilt), mean.timeUs, restarts))
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    private companion object {
        const val PERIOD_US = 5_000 // 200 Hz, the fastest Android allows without an extra permission
    }
}
