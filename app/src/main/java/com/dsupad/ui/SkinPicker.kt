package com.dsupad.ui

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.dsupad.R
import com.dsupad.skin.Skin
import com.dsupad.skin.SkinBackground
import com.dsupad.skin.SkinStore
import com.dsupad.dsu.Button as PadButton

/** Shows a small picture of every skin to choose from. */
object SkinPicker {
    private const val COLUMNS = 3

    fun show(
        context: Context, skins: List<SkinStore.Entry>, current: String,
        choose: (SkinStore.Entry) -> Unit, remove: (SkinStore.Entry) -> Unit, addFile: () -> Unit,
    ) {
        val dp = context.resources.displayMetrics.density
        lateinit var dialog: AlertDialog
        // Three across. The dialog takes 65% of the screen's width, with 16 dp of margin and 16 dp of padding each side.
        val width = ((context.resources.configuration.screenWidthDp * 0.65f - 64) / COLUMNS - 16).coerceAtLeast(90f)
        val grid = GridLayout(context).apply {
            columnCount = COLUMNS
            setPadding((16 * dp).toInt(), (8 * dp).toInt(), (16 * dp).toInt(), 0)
        }
        var chosenTile: View? = null
        for (entry in skins) {
            val chosen = entry.id == current
            val tile = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding((8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt(), 0)
            }
            tile.addView(Preview(context, entry.skin).apply {
                contentDescription = context.getString(if (chosen) R.string.skin_chosen else R.string.skin_choose, entry.skin.name)
                setOnClickListener { dialog.dismiss(); choose(entry) }
            }, (width * dp).toInt(), (width * 0.45f * dp).toInt())
            tile.addView(TextView(context).apply {
                text = if (chosen) context.getString(R.string.skin_name_chosen, entry.skin.name) else entry.skin.name
                gravity = Gravity.CENTER
                setPadding(0, (6 * dp).toInt(), 0, (6 * dp).toInt())
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            if (entry.added) tile.addView(Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                setText(R.string.skin_remove)
                isAllCaps = false
                contentDescription = context.getString(R.string.skin_remove_named, entry.skin.name)
                setOnClickListener { dialog.dismiss(); remove(entry) }
            }, WRAP_CONTENT, WRAP_CONTENT)
            grid.addView(tile)
            if (chosen) chosenTile = tile
        }
        val scroller = ScrollView(context).apply { addView(grid) }
        dialog = AlertDialog.Builder(context, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.skins)
            .setView(scroller)
            .setNeutralButton(R.string.skin_add) { _, _ -> addFile() }
            .setNegativeButton(R.string.close, null)
            .show()
        chosenTile?.let { tile -> scroller.post { scroller.scrollTo(0, tile.top - grid.paddingTop) } }
    }

    /** The pad in small, with a few controls held to show the pressed colours. */
    @SuppressLint("ViewConstructor")
    private class Preview(context: Context, skin: Skin) : View(context) {
        private val painter = PadPainter(skin)
        private var layout: PadLayout? = null

        init {
            background = SkinBackground(skin)
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            layout = PadLayout(0f, 0f, w.toFloat(), h.toFloat())
        }

        override fun onDraw(canvas: Canvas) {
            painter.draw(canvas, layout ?: return, PRESSED, setOf(false), STICKS)
        }

        private companion object {
            val PRESSED = setOf(PadButton.A, PadButton.ZR)
            val STICKS = mapOf(false to floatArrayOf(0.5f, 0.6f), true to floatArrayOf(0f, 0f))
        }
    }
}
