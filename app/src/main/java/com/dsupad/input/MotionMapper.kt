package com.dsupad.input

import com.dsupad.dsu.DsuDialect
import com.dsupad.dsu.DsuMotion
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Turns Android sensor values into DSU motion for a phone held in landscape.
 *
 * Android's axes are fixed to the phone: x right and y up in portrait, z out of the screen. They are first turned to
 * the way the screen is held, giving right, forward (the top edge) and up (out of the screen). Then the phone's tilt
 * is taken off, so that a phone held upright moves the game like a controller held flat. Last, they are put in the
 * order and signs the client expects.
 */
object MotionMapper {
    private const val GRAVITY = 9.80665f
    private const val DEGREES = (180 / Math.PI).toFloat()

    /** How far the top edge is raised, in radians: 0 lying face up, a quarter turn when upright. */
    fun tilt(acc: FloatArray, quarterTurns: Int): Float = atan2(forward(acc, quarterTurns), acc[2])

    /** [acc] in m/s², [gyro] in rad/s, [quarterTurns] is `Display.getRotation()` (0..3), [tilt] from [tilt]. */
    fun map(acc: FloatArray, gyro: FloatArray, quarterTurns: Int, dialect: DsuDialect, tilt: Float = 0f): DsuMotion {
        val (accForward, accUp) = level(forward(acc, quarterTurns), acc[2], tilt)
        val (gyroForward, gyroUp) = level(forward(gyro, quarterTurns), gyro[2], tilt)
        // Both kinds of client want the pull of gravity; Android measures the push against it.
        val pullRight = -right(acc, quarterTurns) / GRAVITY
        val pullForward = -accForward / GRAVITY
        val pullUp = -accUp / GRAVITY
        val pitch = right(gyro, quarterTurns) * DEGREES
        val rollRight = gyroForward * DEGREES
        val yawLeft = gyroUp * DEGREES
        return when (dialect) {
            DsuDialect.NATIVE -> DsuMotion(pullRight, pullForward, pullUp, pitch, yaw = yawLeft, roll = -rollRight)
            DsuDialect.STANDARD -> DsuMotion(pullRight, pullUp, -pullForward, pitch, yaw = -yawLeft, roll = rollRight)
        }
    }

    /** The forward and up parts of a vector as a controller lying flat would have them. */
    private fun level(forward: Float, up: Float, tilt: Float) =
        Pair(forward * cos(tilt) - up * sin(tilt), forward * sin(tilt) + up * cos(tilt))

    private fun right(v: FloatArray, quarterTurns: Int) = when (quarterTurns) {
        1 -> -v[1]
        2 -> -v[0]
        3 -> v[1]
        else -> v[0]
    }

    private fun forward(v: FloatArray, quarterTurns: Int) = when (quarterTurns) {
        1 -> v[0]
        2 -> -v[1]
        3 -> -v[0]
        else -> v[1]
    }
}
