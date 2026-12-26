package com.dsupad.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import android.view.MotionEvent
import android.view.View
import com.dsupad.R
import com.dsupad.dsu.Button
import com.dsupad.input.Haptics
import com.dsupad.input.PadState
import com.dsupad.skin.Skin
import kotlin.math.hypot

/** Draws the controller and turns touches into [state]. */
class PadView(
    context: Context, private val state: PadState, private val haptics: Haptics, skin: Skin,
) : View(context) {
    var onLayout: ((PadLayout) -> Unit)? = null

    private var layout: PadLayout? = null
    private val fingers = HashMap<Int, Finger>()
    private var pressed: Set<Button> = emptySet()
    private val deflection = mapOf(false to FloatArray(2), true to FloatArray(2))

    private class Finger(val stick: PadLayout.Stick?) {
        var buttons: Set<Button> = emptySet()
        var atEdge = false
    }

    private var painter = PadPainter(skin)

    fun setSkin(skin: Skin) {
        painter = PadPainter(skin)
        invalidate()
    }

    init {
        contentDescription = context.getString(R.string.pad_description)
    }

    /** Lets go of everything, for when touches stop coming (a dialog, the app in the background). */
    fun release() {
        fingers.clear()
        update()
    }

    /** Lays the pad out inside the part of the screen that no camera cutout covers. */
    private fun arrange() {
        if (width == 0 || height == 0) return
        val safe = Rect(0, 0, width, height)
        if (Build.VERSION.SDK_INT >= 28) rootWindowInsets?.displayCutout?.let {
            safe.set(it.safeInsetLeft, it.safeInsetTop, width - it.safeInsetRight, height - it.safeInsetBottom)
        }
        val new = PadLayout(safe.left.toFloat(), safe.top.toFloat(), safe.right.toFloat(), safe.bottom.toFloat())
        layout = new
        release()
        if (Build.VERSION.SDK_INT >= 29) {
            val edge = (30 * new.unit).toInt()
            systemGestureExclusionRects = listOf(Rect(0, 0, edge, height), Rect(width - edge, 0, width, height))
        }
        onLayout?.invoke(new)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = arrange()

    override fun onApplyWindowInsets(insets: android.view.WindowInsets): android.view.WindowInsets {
        post { arrange() }
        return super.onApplyWindowInsets(insets)
    }

    @SuppressLint("ClickableViewAccessibility") // a gamepad has no single click to forward
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val pad = layout ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) requestUnbufferedDispatch(event)
                val i = event.actionIndex
                val x = event.getX(i)
                val y = event.getY(i)
                fingers[event.getPointerId(i)] = Finger(if (pad.buttonsAt(x, y).isEmpty()) pad.stickAt(x, y) else null)
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> fingers.remove(event.getPointerId(event.actionIndex))
            MotionEvent.ACTION_CANCEL -> fingers.clear()
        }
        for (i in 0 until event.pointerCount) {
            val finger = fingers[event.getPointerId(i)] ?: continue
            if (finger.stick != null) {
                val (x, y) = PadLayout.deflection(finger.stick, event.getX(i), event.getY(i))
                deflection.getValue(finger.stick.right).let { it[0] = x; it[1] = y }
                val length = hypot(x, y)
                if (!finger.atEdge && length > 0.99f) haptics.edge()
                finger.atEdge = length > if (finger.atEdge) 0.85f else 0.99f // one click per push
            } else {
                finger.buttons = pad.buttonsAt(event.getX(i), event.getY(i))
            }
        }
        update()
        return true
    }

    private fun update() {
        for ((right, axes) in deflection) {
            if (fingers.values.none { it.stick?.right == right }) axes.fill(0f)
            state.setStick(right, axes[0], axes[1])
        }
        val now = fingers.values.flatMapTo(mutableSetOf()) { it.buttons }
        state.setButtons(PadState.bits(now))
        if ((now - pressed).isNotEmpty()) haptics.press()
        pressed = now
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val held = fingers.values.mapNotNullTo(mutableSetOf()) { it.stick?.right }
        painter.draw(canvas, layout ?: return, pressed, held, deflection)
    }
}
