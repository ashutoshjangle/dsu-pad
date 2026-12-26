package com.dsupad.ui

import com.dsupad.dsu.Button
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Where every control sits, and what a finger at a point presses. Sizes are in units of 1/100 of the pad's height;
 * the left half hangs on the left edge and the right half mirrors it, so any screen width works.
 */
class PadLayout(left: Float, top: Float, right: Float, bottom: Float) {
    sealed interface Control { val x: Float; val y: Float }
    data class Round(val button: Button, override val x: Float, override val y: Float, val radius: Float) : Control
    data class Shoulder(
        val button: Button, override val x: Float, override val y: Float, val halfWidth: Float, val halfHeight: Float,
    ) : Control
    data class Stick(val right: Boolean, override val x: Float, override val y: Float, val radius: Float) : Control
    data class DPad(override val x: Float, override val y: Float, val radius: Float) : Control

    val unit = min((bottom - top) / 100, (right - left) / MIN_WIDTH)

    /** Free width in the middle, between the two halves. */
    val centerWidth = right - left - 2 * 69 * unit

    private val offsetY = (top + bottom) / 2 - 50 * unit
    private val leftX = { u: Float -> left + u * unit }
    private val rightX = { u: Float -> right - u * unit }

    val rounds = listOf(
        round(Button.MINUS, leftX, 62f, 28f, 5f), round(Button.PLUS, rightX, 62f, 28f, 5f),
        round(Button.CAPTURE, leftX, 70f, 88f, 5f), round(Button.HOME, rightX, 70f, 88f, 5f),
        round(Button.LS, leftX, 9f, 74f, 6f), round(Button.RS, rightX, 9f, 74f, 6f),
        round(Button.A, rightX, 24f - FACE, 44f, 7.5f), round(Button.Y, rightX, 24f + FACE, 44f, 7.5f),
        round(Button.X, rightX, 24f, 44f - FACE, 7.5f), round(Button.B, rightX, 24f, 44f + FACE, 7.5f),
    )
    val shoulders = listOf(
        shoulder(Button.ZL, leftX, 15f), shoulder(Button.L, leftX, 42f),
        shoulder(Button.ZR, rightX, 15f), shoulder(Button.R, rightX, 42f),
    )
    val leftStick = Stick(false, leftX(24f), y(44f), 17 * unit)
    val rightStick = Stick(true, rightX(44f), y(78f), 17 * unit)
    val dpad = DPad(leftX(44f), y(78f), 17 * unit)

    /** The buttons under a finger. Between two round buttons both are pressed; the D-pad has eight directions. */
    fun buttonsAt(px: Float, py: Float): Set<Button> {
        val hit = mutableSetOf<Button>()
        for (s in shoulders) {
            if (px in s.x - s.halfWidth..s.x + s.halfWidth && py in s.y - s.halfHeight..s.y + s.halfHeight) hit += s.button
        }
        for (r in rounds) if (hypot(px - r.x, py - r.y) <= r.radius * 1.3f) hit += r.button
        val dx = px - dpad.x
        val dy = py - dpad.y
        if (hypot(dx, dy) in dpad.radius * 0.2f..dpad.radius * 1.2f) {
            hit += DIRECTIONS[((atan2(dy, dx) / (PI / 4)).roundToInt() + 8) % 8]
        }
        return hit
    }

    /** The stick a finger put down here takes hold of. */
    fun stickAt(px: Float, py: Float): Stick? =
        listOf(leftStick, rightStick).firstOrNull { hypot(px - it.x, py - it.y) <= it.radius * 1.3f }

    private fun y(u: Float) = offsetY + u * unit
    private fun round(b: Button, side: (Float) -> Float, x: Float, y: Float, r: Float) = Round(b, side(x), y(y), r * unit)
    private fun shoulder(b: Button, side: (Float) -> Float, x: Float) = Shoulder(b, side(x), y(10f), 12.5f * unit, 7 * unit)

    companion object {
        private const val MIN_WIDTH = 160
        private const val FACE = 12f

        // Clockwise from the right, as atan2 counts with y pointing down
        private val DIRECTIONS = listOf(
            setOf(Button.RIGHT), setOf(Button.RIGHT, Button.DOWN), setOf(Button.DOWN), setOf(Button.DOWN, Button.LEFT),
            setOf(Button.LEFT), setOf(Button.LEFT, Button.UP), setOf(Button.UP), setOf(Button.UP, Button.RIGHT),
        )

        /** Stick deflection for a finger at ([px], [py]): x right, y up, never longer than 1. */
        fun deflection(stick: Stick, px: Float, py: Float): Pair<Float, Float> {
            val dx = (px - stick.x) / stick.radius
            val dy = (stick.y - py) / stick.radius
            val length = hypot(dx, dy).coerceAtLeast(1f)
            return dx / length to dy / length
        }
    }
}
