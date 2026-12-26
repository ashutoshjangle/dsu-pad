package com.dsupad.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import com.dsupad.dsu.Button
import com.dsupad.skin.ButtonShape
import com.dsupad.skin.Skin
import com.dsupad.skin.SkinBackground

/** Draws the controls in the colours and shapes of a skin. */
class PadPainter(private val skin: Skin) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = skin.edge }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val path = Path()

    /** [held] and [deflection] are by stick: false for the left one, true for the right one. */
    fun draw(canvas: Canvas, pad: PadLayout, pressed: Set<Button>, held: Set<Boolean>, deflection: Map<Boolean, FloatArray>) {
        val u = pad.unit
        edge.strokeWidth = 0.5f * u
        for (s in pad.shoulders) {
            val down = s.button in pressed
            shoulder(s, u)
            control(canvas, if (down) accent(s.button) else skin.button)
            text(canvas, s.button.name, s.x, s.y, 5 * u, down)
        }
        for (r in pad.rounds) {
            val down = r.button in pressed
            round(r)
            control(canvas, if (down) accent(r.button) else skin.button)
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
        dpad(canvas, pad.dpad, pressed)
        for (s in listOf(pad.leftStick, pad.rightStick)) stick(canvas, s, s.right in held, deflection.getValue(s.right))
    }

    private fun control(canvas: Canvas, color: Int) {
        fill.color = color
        canvas.drawPath(path, fill)
        if (skin.edge != 0) canvas.drawPath(path, edge)
    }

    private fun round(r: PadLayout.Round) = when (skin.shape) {
        ButtonShape.CIRCLE -> { path.rewind(); path.addCircle(r.x, r.y, r.radius, Path.Direction.CW) }
        ButtonShape.SQUARE -> {
            val h = r.radius * 0.77f // any wider and the corners of X, Y, A and B meet
            path.rewind()
            path.addRoundRect(r.x - h, r.y - h, r.x + h, r.y + h, h * 0.4f, h * 0.4f, Path.Direction.CW)
        }
        ButtonShape.HEXAGON -> SkinBackground.polygon(path, r.x, r.y, r.radius * 1.08f, 6, 30f)
        ButtonShape.OCTAGON -> SkinBackground.polygon(path, r.x, r.y, r.radius * 1.05f, 8, 22.5f)
    }

    private fun shoulder(s: PadLayout.Shoulder, u: Float) {
        val (l, t) = s.x - s.halfWidth to s.y - s.halfHeight
        val (r, b) = s.x + s.halfWidth to s.y + s.halfHeight
        path.rewind()
        if (skin.shape == ButtonShape.CIRCLE || skin.shape == ButtonShape.SQUARE) {
            val corner = if (skin.shape == ButtonShape.CIRCLE) 5 * u else 2.5f * u
            path.addRoundRect(l, t, r, b, corner, corner, Path.Direction.CW)
            return
        }
        val c = if (skin.shape == ButtonShape.HEXAGON) s.halfHeight * 0.6f else s.halfHeight * 0.4f
        path.moveTo(l + c, t); path.lineTo(r - c, t); path.lineTo(r, t + c); path.lineTo(r, b - c)
        path.lineTo(r - c, b); path.lineTo(l + c, b); path.lineTo(l, b - c); path.lineTo(l, t + c)
        path.close()
    }

    private fun dpad(canvas: Canvas, d: PadLayout.DPad, pressed: Set<Button>) {
        val arm = d.radius * 0.34f
        val corner = if (skin.shape == ButtonShape.CIRCLE) arm * 0.4f else arm * 0.2f
        path.rewind()
        path.addRoundRect(d.x - d.radius, d.y - arm, d.x + d.radius, d.y + arm, corner, corner, Path.Direction.CW)
        val upright = Path()
        upright.addRoundRect(d.x - arm, d.y - d.radius, d.x + arm, d.y + d.radius, corner, corner, Path.Direction.CW)
        path.op(upright, Path.Op.UNION) // one shape, so see-through colours and the outline come out even
        control(canvas, skin.button)
        for ((button, angle) in listOf(Button.UP to 0f, Button.RIGHT to 90f, Button.DOWN to 180f, Button.LEFT to 270f)) {
            canvas.save()
            canvas.rotate(angle, d.x, d.y)
            fill.color = if (button in pressed) skin.pressedLeft else skin.arrows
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

    private fun stick(canvas: Canvas, s: PadLayout.Stick, held: Boolean, axes: FloatArray) {
        path.rewind()
        path.addCircle(s.x, s.y, s.radius, Path.Direction.CW)
        control(canvas, skin.stickBase)
        path.rewind()
        path.addCircle(
            s.x + axes[0] * s.radius * 0.6f, s.y - axes[1] * s.radius * 0.6f, s.radius * 0.52f, Path.Direction.CW,
        )
        control(canvas, if (!held) skin.stick else if (s.right) skin.pressedRight else skin.pressedLeft)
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

    private fun ink(down: Boolean) = if (down) skin.textPressed else skin.text
    private fun accent(b: Button) = if (b in LEFT_HAND) skin.pressedLeft else skin.pressedRight

    private companion object {
        val LEFT_HAND = setOf(Button.L, Button.ZL, Button.LS, Button.MINUS, Button.CAPTURE)
    }
}
