package com.dsupad

import com.dsupad.skin.ButtonShape
import com.dsupad.skin.Pattern
import com.dsupad.skin.Skin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SkinTest {
    private val lines = listOf(
        "dsu-pad-skin = 1", "name = Test", "background = #102030", "button = #80112233", "text = #ffffff",
        "text-pressed = #000000", "arrows = #010203", "stick-base = #040506", "stick = #070809",
        "pressed-left = #0A0B0C", "pressed-right = #0D0E0F",
    )
    private fun file(vararg extra: String) = (lines + extra).joinToString("\n") // a later line wins
    private fun problem(content: String) = assertThrows(IllegalArgumentException::class.java) { Skin.parse(content) }.message!!

    @Test fun `a skin with only the needed lines gets plain defaults`() {
        val skin = Skin.parse(file())
        assertEquals("Test", skin.name)
        assertEquals(0xFF102030.toInt(), skin.top)
        assertEquals(skin.top, skin.bottom)
        assertEquals(0x80112233.toInt(), skin.button)
        assertEquals(listOf(Pattern.NONE, ButtonShape.CIRCLE, 0), listOf(skin.pattern, skin.shape, skin.edge))
        assertEquals(0xFF0D0E0F.toInt(), skin.pressedRight)
    }

    @Test fun `patterns, shapes and Windows files are read`() {
        val skin = Skin.parse("\uFEFF" + file("pattern = Waves", "shape = hexagon", "background-end = #000000").replace("\n", "\r\n"))
        assertEquals(Pattern.WAVES to ButtonShape.HEXAGON, skin.pattern to skin.shape)
        assertEquals(0xFF000000.toInt(), skin.bottom)
    }

    @Test fun `a wrong file is refused with the reason`() {
        for (key in lines.map { it.substringBefore(" =") }.drop(1)) {
            assertTrue(key, key in problem(lines.filterNot { it.startsWith("$key =") }.joinToString("\n")))
        }
        assertTrue("arrows" in problem(file("arrows = red")))
        assertTrue("arrows" in problem(file("arrows = #12345")))
        assertTrue("circle, square" in problem(file("shape = star")))
        assertTrue("name" in problem(file("name = " + "x".repeat(31))))
        for (other in listOf("", "hello", "\u0000\u0001\u0002PNG", "\\u12", file("dsu-pad-skin = 2"))) problem(other)
    }

    @Test fun `the skins that come with the app are fine`() {
        val files = File("src/main/assets/skins").listFiles()!!
        val names = "midnight daylight contrast aurora ember blueprint stardust graphite candy".split(" ")
        assertEquals(names.map { "$it.skin" }.toSet(), files.map { it.name }.toSet())
        assertEquals(names.size, files.map { Skin.parse(it.readText()).name }.toSet().size)
    }

    @Test fun `the example in the README works`() {
        val example = File("../README.md").readText().substringAfter("```properties\n").substringBefore("```")
        assertEquals("My skin", Skin.parse(example).name)
    }
}
