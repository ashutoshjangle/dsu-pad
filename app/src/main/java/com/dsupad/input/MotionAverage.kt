package com.dsupad.input

/**
 * Makes each reading the average over about one game frame.
 *
 * A [com.dsupad.dsu.DsuDialect.NATIVE] game turns the aim once a frame, by the newest reading alone, so at 60 frames a second it would skip two
 * of every three. With the average, the turn between two frames is close to the one the phone made. 20 ms because the
 * game counts time in steps of 5 ms.
 */
class MotionAverage(private val windowUs: Long = 20_000) {
    class Reading(val timeUs: Long, val acc: FloatArray, val gyro: FloatArray)

    private val readings = ArrayDeque<Reading>()

    /** [timeUs] in microseconds; [acc] and [gyro] (rad/s) along the phone's own axes. */
    fun add(timeUs: Long, acc: FloatArray, gyro: FloatArray): Reading {
        val newest = Reading(timeUs, acc, gyro)
        val last = readings.lastOrNull()
        if (last != null && timeUs - last.timeUs !in 1..MAX_GAP_US) readings.clear()
        readings.addLast(newest)
        while (readings.size > 2 && readings[1].timeUs <= timeUs - windowUs) readings.removeFirst()
        if (readings.size < 2) return newest

        val pull = FloatArray(3)
        val turn = FloatArray(3)
        var covered = 0f
        for (i in 1 until readings.size) {
            // Each reading stands for the time since the one before it.
            val seconds = (readings[i].timeUs - maxOf(readings[i - 1].timeUs, timeUs - windowUs)) / 1e6f
            covered += seconds
            val step = FloatArray(3) { readings[i].gyro[it] * seconds }
            // Turns about different axes do not simply add up; half their cross product makes up for the order.
            val order = cross(turn, step)
            for (k in 0..2) {
                pull[k] += readings[i].acc[k] * seconds
                turn[k] += step[k] + order[k] / 2
            }
        }
        for (k in 0..2) { pull[k] /= covered; turn[k] /= covered }
        return Reading(timeUs, pull, turn)
    }

    private fun cross(a: FloatArray, b: FloatArray) =
        floatArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])

    private companion object {
        const val MAX_GAP_US = 100_000L
    }
}
