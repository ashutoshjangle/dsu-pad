package com.dsupad.skin

import java.io.StringReader
import java.util.Properties

enum class ButtonShape { CIRCLE, SQUARE, HEXAGON, OCTAGON }

enum class Pattern { NONE, DOTS, GRID, STRIPES, WAVES, STARS, HEXAGONS }

/** How the pad looks. Colours are ARGB. A skin never moves a control or changes what a touch presses. */
data class Skin(
    val name: String,
    /** The background runs from [top] to [bottom]. */
    val top: Int, val bottom: Int,
    val pattern: Pattern, val patternColor: Int,
    val shape: ButtonShape,
    val button: Int,
    /** The outline of every control; 0 for none. */
    val edge: Int,
    val text: Int, val textPressed: Int,
    val arrows: Int,
    val stickBase: Int, val stick: Int,
    /** Controls held by the left and the right hand. */
    val pressedLeft: Int, val pressedRight: Int,
) {
    companion object {
        const val MAX_FILE_BYTES = 16 * 1024
        private const val FORMAT = "1"
        private const val MAX_NAME = 30
        private val COLOR = Regex("#([0-9a-fA-F]{8}|[0-9a-fA-F]{6})")

        /** Reads a skin file: lines of `key = value`. Throws [IllegalArgumentException] saying what is wrong. */
        fun parse(content: String): Skin {
            val values = Properties().apply { load(StringReader(content.removePrefix("\uFEFF"))) }
            fun text(key: String) = values.getProperty(key)?.trim()?.ifEmpty { null }
            fun color(key: String, default: Int? = null): Int {
                val value = text(key) ?: return requireNotNull(default) { "“$key” is missing" }
                require(COLOR.matches(value)) { "“$key” must be a colour such as #2A2E37" }
                val argb = value.drop(1).toLong(16)
                return (if (value.length == 7) argb or 0xFF000000 else argb).toInt()
            }
            fun <T : Enum<T>> choice(key: String, options: List<T>): T {
                val value = text(key) ?: return options.first()
                return requireNotNull(options.find { it.name.equals(value, ignoreCase = true) }) {
                    "“$key” must be one of ${options.joinToString { it.name.lowercase() }}"
                }
            }
            require(text("dsu-pad-skin") == FORMAT) { "it is not a skin this version can read" }
            val name = requireNotNull(text("name")) { "“name” is missing" }
            require(name.length <= MAX_NAME && name.none { it.isISOControl() }) { "“name” is longer than $MAX_NAME characters" }
            val top = color("background")
            return Skin(
                name, top, color("background-end", top),
                choice("pattern", Pattern.entries), color("pattern-color", 0),
                choice("shape", ButtonShape.entries),
                color("button"), color("edge", 0),
                color("text"), color("text-pressed"),
                color("arrows"),
                color("stick-base"), color("stick"),
                color("pressed-left"), color("pressed-right"),
            )
        }
    }
}
