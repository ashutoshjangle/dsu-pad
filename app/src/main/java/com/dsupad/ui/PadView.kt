package com.dsupad.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.view.MotionEvent
import android.view.View
import com.dsupad.R
import com.dsupad.dsu.Button
import com.dsupad.input.Haptics
import com.dsupad.input.PadState
import kotlin.math.hypot

/** Draws the controller and turns touches into [state]. */
class PadView(context: Context, private val state: PadState, private val haptics: Haptics) : View(context) {
    var onLayout: ((PadLayout) -> Unit)? = null

    private var layout: PadLayout? = null
    private val fingers = HashMap<Int, Finger>()
    private var pressed: Set<Button> = emptySet()
    private val deflection = mapOf(false to FloatArray(2), true to FloatArray(2))

    private class Finger(val stick: PadLayout.Stick?) {
        var buttons: Set<Button> = emptySet()
        var atEdge = false
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val path = Path()
    private val leftColor = context.getColor(R.color.left)
    private val rightColor = context.getColor(R.color.right)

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
        val pad = layout ?: return
        val u = pad.unit
        for (s in pad.shoulders) {
            fill.color = if (s.button in pressed) accent(s.button) else CONTROL
            canvas.drawRoundRect(
                s.x - s.halfWidth, s.y - s.halfHeight, s.x + s.halfWidth, s.y + s.halfHeight, 5 * u, 5 * u, fill,
            )
            text(canvas, s.button.name, s.x, s.y, 5 * u, s.button in pressed)
        }
        for (r in pad.rounds) {
            val down = r.button in pressed
            fill.color = if (down) accent(r.button) else CONTROL
            canvas.drawCircle(r.x, r.y, r.radius, fill)
            when (r.button) {
                Button.HOME -> home(canvas, r.x, r.y, r.radius * 0.5f, ink(down))
                Button.CAPTURE -> {
                    fill.color = ink(down)
                    val h = r.radius * 0.42f
                    canvas.drawRoundRect(r.x - h, r.y - h, r.x + h, r.y + h, h * 0.3f, h * 0.3f, fill)
                }
                Button.PLUS -> text(canvas, "+", r.x, r.y, 8 * u, down)
                Button.MINUS -> text(canvas, "−", r.x, r.y, 8 * u, down)
                Button.LS, Button.RS -> text(canvas, r.button.name, r.x, r.y, 4 * u, down)
                else -> text(canvas, r.button.name, r.x, r.y, 7 * u, down)
            }
        }
        drawDPad(canvas, pad.dpad)
        drawStick(canvas, pad.leftStick)
        drawStick(canvas, pad.rightStick)
    }

    private fun drawDPad(canvas: Canvas, d: PadLayout.DPad) {
        val arm = d.radius * 0.34f
        fill.color = CONTROL
        canvas.drawRoundRect(d.x - d.radius, d.y - arm, d.x + d.radius, d.y + arm, arm * 0.4f, arm * 0.4f, fill)
        canvas.drawRoundRect(d.x - arm, d.y - d.radius, d.x + arm, d.y + d.radius, arm * 0.4f, arm * 0.4f, fill)
        for ((button, angle) in listOf(Button.UP to 0f, Button.RIGHT to 90f, Button.DOWN to 180f, Button.LEFT to 270f)) {
            canvas.save()
            canvas.rotate(angle, d.x, d.y)
            fill.color = if (button in pressed) leftColor else MUTED
            val tip = d.y - d.radius * 0.84f
            path.rewind()
            path.moveTo(d.x, tip)
            path.lineTo(d.x + arm * 0.6f, tip + arm * 0.9f)
            path.lineTo(d.x - arm * 0.6f, tip + arm * 0.9f)
            path.close()
            canvas.drawPath(path, fill)
            canvas.restore()
        }
    }

    private fun drawStick(canvas: Canvas, s: PadLayout.Stick) {
        val axes = deflection.getValue(s.right)
        val held = fingers.values.any { it.stick?.right == s.right }
        fill.color = WELL
        canvas.drawCircle(s.x, s.y, s.radius, fill)
        fill.color = if (held) (if (s.right) rightColor else leftColor) else KNOB
        canvas.drawCircle(s.x + axes[0] * s.radius * 0.6f, s.y - axes[1] * s.radius * 0.6f, s.radius * 0.52f, fill)
    }

    private fun home(canvas: Canvas, x: Float, y: Float, r: Float, color: Int) {
        fill.color = color
        path.rewind()
        path.moveTo(x, y - r)
        path.lineTo(x + r, y)
        path.lineTo(x + r * 0.65f, y)
        path.lineTo(x + r * 0.65f, y + r * 0.8f)
        path.lineTo(x - r * 0.65f, y + r * 0.8f)
        path.lineTo(x - r * 0.65f, y)
        path.lineTo(x - r, y)
        path.close()
        canvas.drawPath(path, fill)
    }

    private fun text(canvas: Canvas, s: String, x: Float, y: Float, size: Float, down: Boolean) {
        label.textSize = size
        label.color = ink(down)
        canvas.drawText(s, x, y - (label.ascent() + label.descent()) / 2, label)
    }

    private fun ink(down: Boolean) = if (down) INK_ON_ACCENT else INK
    private fun accent(b: Button) = if (b in LEFT_HAND) leftColor else rightColor

    private companion object {
        val CONTROL = Color.parseColor("#2A2E37")
        val WELL = Color.parseColor("#1E2128")
        val KNOB = Color.parseColor("#3A3F4B")
        val MUTED = Color.parseColor("#8A91A0")
        val INK = Color.parseColor("#E6E8EC")
        val INK_ON_ACCENT = Color.parseColor("#15171C")
        val LEFT_HAND = setOf(Button.L, Button.ZL, Button.LS, Button.MINUS, Button.CAPTURE)
    }
}
