package com.dsupad.input

import com.dsupad.dsu.Button

/** Buttons and sticks as the touch screen has them now. Written by the UI thread, read by the sender. */
class PadState {
    data class Snapshot(val buttons: Int, val leftX: Float, val leftY: Float, val rightX: Float, val rightY: Float)

    private var buttons = 0
    private var tapped = 0
    private val axes = FloatArray(4)

    @Synchronized
    fun setButtons(bits: Int) {
        tapped = tapped or bits
        buttons = bits
    }

    @Synchronized
    fun setStick(right: Boolean, x: Float, y: Float) {
        val i = if (right) 2 else 0
        axes[i] = x
        axes[i + 1] = y
    }

    /** The state to send. A button pressed and released since the last call is still reported once. */
    @Synchronized
    fun take(): Snapshot {
        val bits = buttons or tapped
        tapped = 0
        return Snapshot(bits, axes[0], axes[1], axes[2], axes[3])
    }

    companion object {
        fun bits(buttons: Iterable<Button>): Int = buttons.fold(0) { bits, b -> bits or b.bit }
    }
}
