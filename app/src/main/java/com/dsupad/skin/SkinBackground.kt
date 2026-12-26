package com.dsupad.skin

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** The colours and pattern behind the pad. A view's background, so it is not drawn again with every touch. */
class SkinBackground(private val skin: Skin) : Drawable() {
    private val base = Paint().apply { isDither = true }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = skin.patternColor }
    private val path = Path()

    override fun onBoundsChange(bounds: Rect) {
        base.shader = LinearGradient(
            bounds.left.toFloat(), bounds.top.toFloat(), bounds.right * 0.35f, bounds.bottom.toFloat(),
            skin.top, skin.bottom, Shader.TileMode.CLAMP,
        )
    }

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        val u = h / 100
        canvas.save()
        canvas.clipRect(bounds)
        canvas.drawRect(bounds, base)
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        line.style = if (skin.pattern == Pattern.DOTS || skin.pattern == Pattern.STARS) Paint.Style.FILL else Paint.Style.STROKE
        line.strokeWidth = 0.35f * u
        when (skin.pattern) {
            Pattern.NONE -> Unit
            Pattern.DOTS -> each(w, h, 6 * u) { x, y -> canvas.drawCircle(x, y, 0.7f * u, line) }
            Pattern.GRID -> {
                steps(w, 7 * u) { canvas.drawLine(it, 0f, it, h, line) }
                steps(h, 7 * u) { canvas.drawLine(0f, it, w, it, line) }
            }
            Pattern.STRIPES -> {
                line.strokeWidth = 2 * u
                steps(w + h, 8 * u) { canvas.drawLine(it, 0f, it - h, h, line) }
            }
            Pattern.WAVES -> steps(h + 8 * u, 8 * u) { y ->
                path.rewind()
                path.moveTo(0f, y)
                steps(w + 2 * u, 2 * u) { x -> path.lineTo(x, y + 2.2f * u * sin(x / (24 * u) * 2 * PI.toFloat() + y)) }
                canvas.drawPath(path, line)
            }
            Pattern.STARS -> {
                val random = Random(7) // the same sky every time
                repeat((w * h / (70 * u * u)).toInt()) {
                    canvas.drawCircle(random.nextFloat() * w, random.nextFloat() * h, (0.12f + 0.4f * random.nextFloat()) * u, line)
                }
            }
            Pattern.HEXAGONS -> {
                val r = 6 * u
                var row = 0
                steps(h + 2 * r, r * 1.5f) { y ->
                    val shift = if (row++ % 2 == 0) 0f else r * SQRT3 / 2
                    steps(w + 2 * r, r * SQRT3) { x -> polygon(path, x + shift, y, r, 6, 30f); canvas.drawPath(path, line) }
                }
            }
        }
        canvas.restore()
    }

    private inline fun steps(end: Float, step: Float, at: (Float) -> Unit) {
        var v = 0f
        while (v <= end) { at(v); v += step }
    }

    private inline fun each(w: Float, h: Float, step: Float, at: (Float, Float) -> Unit) =
        steps(h, step) { y -> steps(w, step) { x -> at(x + step / 2, y + step / 2) } }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        private const val SQRT3 = 1.7320508f

        /** Fills [path] with a regular polygon whose first corner is [degrees] clockwise from the right. */
        fun polygon(path: Path, x: Float, y: Float, radius: Float, corners: Int, degrees: Float) {
            path.rewind()
            for (i in 0 until corners) {
                val a = (degrees / 180 + 2f * i / corners) * PI.toFloat()
                if (i == 0) path.moveTo(x + radius * cos(a), y + radius * sin(a))
                else path.lineTo(x + radius * cos(a), y + radius * sin(a))
            }
            path.close()
        }
    }
}
