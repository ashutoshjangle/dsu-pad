package com.dsupad

import com.dsupad.dsu.Battery
import com.dsupad.dsu.Button
import com.dsupad.dsu.DsuDialect
import com.dsupad.input.MotionAverage
import com.dsupad.input.MotionMapper
import com.dsupad.input.PadState
import com.dsupad.input.SampleQueue
import com.dsupad.ui.PadLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class InputTest {
    private val g = 9.80665f
    private val still = FloatArray(3)
    private val turn = (PI / 2).toFloat() // 90 degrees a second

    /** (accX, accY, accZ, pitch, yaw, roll), rounded. */
    private fun map(acc: FloatArray, gyro: FloatArray, rotation: Int, dialect: DsuDialect) =
        MotionMapper.map(acc, gyro, rotation, dialect).run { listOf(accX, accY, accZ, pitch, yaw, roll).map { Math.round(it) } }

    /** Phone-frame vectors for the way it is held. Rotation 1: right is -y, the top edge +x. Rotation 3: the opposite. */
    private fun held(rotation: Int, right: Float = 0f, forward: Float = 0f, up: Float = 0f) =
        if (rotation == 1) floatArrayOf(forward, -right, up) else floatArrayOf(-forward, right, up)

    /** What a native game port makes of a packet. */
    private fun gameSees(m: List<Int>) = m.take(3) to listOf(m[3], -m[5], m[4])

    @Test fun `native ports see right, forward, up`() {
        // Its fusion wants gravity's pull in g and right-handed turns, both as (right, forward, up).
        for (r in listOf(1, 3)) {
            fun see(acc: FloatArray, gyro: FloatArray) = gameSees(map(acc, gyro, r, DsuDialect.NATIVE))
            assertEquals(listOf(0, 0, -1), see(held(r, up = g), still).first) // face up
            assertEquals(listOf(0, -1, 0), see(held(r, forward = g), still).first) // upright, top edge up
            assertEquals(listOf(-1, 0, 0), see(held(r, right = g), still).first) // on its left side
            assertEquals(listOf(90, 0, 0), see(still, held(r, right = turn)).second)
            assertEquals(listOf(0, 90, 0), see(still, held(r, forward = turn)).second)
            assertEquals(listOf(0, 0, 90), see(still, held(r, up = turn)).second)
        }
    }

    @Test fun `emulators get the standard axes`() {
        // They read: +x left, -y up, +z forward for the push against gravity; pitch up, yaw right, roll right.
        for (r in listOf(1, 3)) {
            fun wire(acc: FloatArray, gyro: FloatArray) = map(acc, gyro, r, DsuDialect.STANDARD)
            assertEquals(listOf(0, -1, 0), wire(held(r, up = g), still).take(3))
            assertEquals(listOf(0, 0, 1), wire(held(r, forward = g), still).take(3))
            assertEquals(listOf(-1, 0, 0), wire(held(r, right = g), still).take(3))
            assertEquals(listOf(90, 0, 0), wire(still, held(r, right = turn)).drop(3)) // top edge up
            assertEquals(listOf(0, -90, 0), wire(still, held(r, up = turn)).drop(3)) // turning left
            assertEquals(listOf(0, 0, 90), wire(still, held(r, forward = turn)).drop(3)) // right side down
        }
    }

    @Test fun `after a reset an upright phone moves the game like a flat controller`() {
        for (r in listOf(1, 3)) for (degrees in listOf(0, 35, 60, 90, 120)) {
            val a = Math.toRadians(degrees.toDouble())
            val (sin, cos) = Math.sin(a).toFloat() to Math.cos(a).toFloat()
            val gravity = held(r, forward = g * sin, up = g * cos)
            val tilt = MotionMapper.tilt(gravity, r)
            fun see(gyro: FloatArray) = MotionMapper.map(gravity, gyro, r, DsuDialect.NATIVE, tilt)
                .run { gameSees(listOf(accX, accY, accZ, pitch, yaw, roll).map { Math.round(it) }) }
            assertEquals(listOf(0, 0, -1), see(still).first)
            // Turning left on the spot is about the vertical, whichever phone axis that is.
            assertEquals(listOf(0, 0, 90), see(held(r, forward = turn * sin, up = turn * cos)).second)
            assertEquals(listOf(90, 0, 0), see(held(r, right = turn)).second)
        }
    }

    @Test fun `an averaged reading makes the turn of the last 20 ms`() {
        val average = MotionAverage()
        val none = FloatArray(3)
        val rates = listOf(9f, 1f, 2f, 3f, 6f) // rad/s about x, 5 ms each; the first is out of the window
        val last = rates.mapIndexed { i, w -> average.add(i * 5_000L, floatArrayOf(w, 0f, g), floatArrayOf(w, 0f, 0f)) }.last()
        assertEquals(3f, last.gyro[0], 1e-5f)
        assertEquals(3f, last.acc[0], 1e-5f)
        assertEquals(g, last.acc[2], 1e-4f)
        // After a gap, old readings no longer count.
        assertEquals(5f, average.add(1_000_000, none, floatArrayOf(5f, 0f, 0f)).gyro[0], 0f)
    }

    @Test fun `averaging keeps the order of turns about two axes`() {
        val average = MotionAverage()
        val x = floatArrayOf(1f, 0f, 0f)
        val y = floatArrayOf(0f, 1f, 0f)
        average.add(0, x, x)
        average.add(10_000, x, x)
        val turn = average.add(20_000, x, y).gyro
        assertEquals(0.5f, turn[0], 1e-5f)
        assertEquals(0.5f, turn[1], 1e-5f)
        assertEquals(0.01f * 0.01f / 2 / 0.02f, turn[2], 1e-6f) // first x, then y: a little about +z
    }

    @Test fun `readings stay in order and the oldest go first when full`() {
        val queue = SampleQueue<Int>(3)
        (1..5).forEach(queue::put)
        assertEquals(listOf(3, 4, 5, null), List(4) { queue.take(1) })
    }

    @Test fun `no reading is lost while the reader keeps up`() {
        val queue = SampleQueue<Int>(10)
        val writer = kotlin.concurrent.thread { repeat(200) { queue.put(it); Thread.sleep(1) } }
        assertEquals((0 until 200).toList(), List(200) { queue.take(1000) })
        writer.join()
    }

    @Test fun `a quick tap is sent once`() {
        val state = PadState()
        state.setButtons(Button.A.bit)
        state.setButtons(0)
        assertEquals(Button.A.bit, state.take().buttons)
        assertEquals(0, state.take().buttons)
    }

    @Test fun `a finger on a control presses that control alone, on any screen shape`() {
        for ((w, h) in listOf(2400f to 1080f, 1920f to 1080f, 1280f to 720f, 1024f to 768f, 2200f to 1840f)) {
            val pad = PadLayout(0f, 0f, w, h)
            for (r in pad.rounds) assertEquals("$w x $h", setOf(r.button), pad.buttonsAt(r.x, r.y))
            for (s in pad.shoulders) assertEquals("$w x $h", setOf(s.button), pad.buttonsAt(s.x, s.y))
            for (s in listOf(pad.leftStick, pad.rightStick)) {
                assertEquals("$w x $h", emptySet<Button>(), pad.buttonsAt(s.x, s.y))
                assertEquals(s, pad.stickAt(s.x, s.y))
            }
            for (r in pad.rounds) assertTrue(r.x - r.radius >= 0 && r.x + r.radius <= w && r.y + r.radius <= h)
            assertTrue("$w x $h", pad.centerWidth > 0)
        }
    }

    @Test fun `d-pad has eight directions and two face buttons press together`() {
        val pad = PadLayout(0f, 0f, 2400f, 1080f)
        val d = pad.dpad
        val o = d.radius * 0.6f
        assertEquals(setOf(Button.UP), pad.buttonsAt(d.x, d.y - o))
        assertEquals(setOf(Button.DOWN), pad.buttonsAt(d.x, d.y + o))
        assertEquals(setOf(Button.LEFT), pad.buttonsAt(d.x - o, d.y))
        assertEquals(setOf(Button.RIGHT), pad.buttonsAt(d.x + o, d.y))
        assertEquals(setOf(Button.UP, Button.LEFT), pad.buttonsAt(d.x - o, d.y - o))
        val (b, y) = listOf(Button.B, Button.Y).map { n -> pad.rounds.first { it.button == n } }
        assertEquals(setOf(Button.B, Button.Y), pad.buttonsAt((b.x + y.x) / 2, (b.y + y.y) / 2))
    }

    @Test fun `stick is full at its edge and up is positive`() {
        val s = PadLayout(0f, 0f, 2400f, 1080f).leftStick
        assertEquals(0f to 1f, PadLayout.deflection(s, s.x, s.y - 3 * s.radius))
        assertEquals(0.5f, PadLayout.deflection(s, s.x + s.radius / 2, s.y).first, 0.001f)
    }

    @Test fun `battery levels`() {
        assertEquals(Battery.DYING, Battery.of(5, false))
        assertEquals(Battery.FULL, Battery.of(95, false))
        assertEquals(Battery.CHARGING, Battery.of(95, true))
        assertEquals(Battery.CHARGED, Battery.of(100, true))
        assertEquals(Battery.UNKNOWN, Battery.of(-100, false))
    }
}
