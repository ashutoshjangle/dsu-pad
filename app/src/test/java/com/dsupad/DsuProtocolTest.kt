package com.dsupad

import com.dsupad.dsu.Battery
import com.dsupad.dsu.Button
import com.dsupad.dsu.DsuDialect
import com.dsupad.dsu.DsuMotion
import com.dsupad.dsu.DsuProtocol
import com.dsupad.dsu.DsuRequest
import com.dsupad.dsu.PadIdentity
import com.dsupad.dsu.PadReport
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DsuProtocolTest {
    private val mac = byteArrayOf(2, 1, 2, 3, 4, 5)
    private val pad = PadIdentity(1, mac, hasGyro = true)

    private fun data(r: PadReport, dialect: DsuDialect = DsuDialect.STANDARD) =
        DsuProtocol.data(7, pad, Battery.HIGH, 9, r, dialect)
    private fun ByteArray.le() = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)
    private fun ByteArray.u8(i: Int) = this[i].toInt() and 0xFF

    @Test fun `crc covers the packet with its own field as zero`() {
        // CRC-32 of "123456789" is CBF43926; here the four bytes in the middle are the zeroed field.
        val bytes = "DSUC\u0001\u0002\u0003\u0004????tail".toByteArray(Charsets.ISO_8859_1)
        val zeroed = bytes.clone().also { it.fill(0, 8, 12) }
        val expected = java.util.zip.CRC32().apply { update(zeroed) }.value.toInt()
        assertEquals(expected, DsuProtocol.crc(bytes, bytes.size))
    }

    @Test fun `data packet has every field at its offset`() {
        val r = PadReport(
            leftX = 1f, leftY = -1f, rightX = 0f, rightY = 0.5f,
            motion = DsuMotion(1f, 2f, 3f, 4f, 5f, 6f), timestampUs = 0x1_0000_0002,
        )
        val p = data(r)
        val b = p.le()
        assertEquals(100, p.size)
        assertEquals("DSUS", String(p, 0, 4))
        assertEquals(1001, b.getShort(4).toInt())
        assertEquals(84, b.getShort(6).toInt())
        assertEquals(DsuProtocol.crc(p, 100), b.getInt(8))
        assertEquals(7, b.getInt(12))
        assertEquals(0x100002, b.getInt(16))
        assertArrayEquals(byteArrayOf(1, 2, 2, 2) + mac + byteArrayOf(4, 1), p.copyOfRange(20, 32))
        assertEquals(9, b.getInt(32))
        assertEquals(listOf(255, 1, 128, 192), (40..43).map { p.u8(it) })
        assertEquals(0x1_0000_0002, b.getLong(68))
        assertEquals(listOf(1f, 2f, 3f, 4f, 5f, 6f), (76..96 step 4).map { b.getFloat(it) })
    }

    @Test fun `each button sets its own bit and analog byte`() {
        // Button to (byte, bit), from the protocol's list; analog bytes are 44..55 in the same document.
        val digital = mapOf(
            Button.LEFT to (36 to 7), Button.DOWN to (36 to 6), Button.RIGHT to (36 to 5), Button.UP to (36 to 4),
            Button.PLUS to (36 to 3), Button.RS to (36 to 2), Button.LS to (36 to 1), Button.MINUS to (36 to 0),
            Button.Y to (37 to 7), Button.B to (37 to 6), Button.A to (37 to 5), Button.X to (37 to 4),
            Button.R to (37 to 3), Button.L to (37 to 2), Button.ZR to (37 to 1), Button.ZL to (37 to 0),
            Button.HOME to (38 to 0), Button.CAPTURE to (39 to 0),
        )
        val analog = mapOf(
            Button.LEFT to 44, Button.DOWN to 45, Button.RIGHT to 46, Button.UP to 47,
            Button.Y to 48, Button.B to 49, Button.A to 50, Button.X to 51,
            Button.R to 52, Button.L to 53, Button.ZR to 54, Button.ZL to 55,
        )
        assertEquals(Button.entries.toSet(), digital.keys)
        for (button in Button.entries) {
            val p = data(PadReport(buttons = button.bit))
            for (i in 36..39) {
                val (byte, bit) = digital.getValue(button)
                assertEquals("$button byte $i", if (i == byte) 1 shl bit else 0, p.u8(i))
            }
            for (i in 44..55) assertEquals("$button analog $i", if (analog[button] == i) 255 else 0, p.u8(i))
        }
    }

    @Test fun `a native port gets each face button at the place it reads`() {
        // It takes byte 37 from bit 7 down as top, right, bottom, left, which are X, A, B and Y.
        val bits = mapOf(Button.X to 7, Button.A to 6, Button.B to 5, Button.Y to 4)
        for (button in Button.entries) {
            val p = data(PadReport(buttons = button.bit), DsuDialect.NATIVE)
            val standard = data(PadReport(buttons = button.bit))
            val bit = bits[button]
            if (bit == null) assertArrayEquals("$button", standard, p)
            else {
                assertEquals("$button", 1 shl bit, p.u8(37))
                for (i in 44..55) assertEquals("$button analog $i", if (i == 48 + 7 - bit) 255 else 0, p.u8(i))
            }
        }
        val both = data(PadReport(buttons = Button.A.bit or Button.B.bit or Button.X.bit), DsuDialect.NATIVE)
        assertEquals(0b1110_0000, both.u8(37))
    }

    @Test fun `empty slot reports not connected`() {
        val p = DsuProtocol.portInfo(7, 3, null, Battery.FULL)
        assertEquals(32, p.size)
        assertArrayEquals(byteArrayOf(3) + ByteArray(11), p.copyOfRange(20, 32))
    }

    @Test fun `requests are read`() {
        assertEquals(DsuRequest.Version, parse(request(0x100000)))
        assertEquals(DsuRequest.Ports(listOf(0, 1, 2, 3)), parse(request(0x100001, 4, 0, 0, 0, 0, 1, 2, 3)))
        val all = parse(request(0x100002, 0, 0, 0, 0, 0, 0, 0, 0)) as DsuRequest.Data
        val slot1 = parse(request(0x100002, 1, 1, 0, 0, 0, 0, 0, 0)) as DsuRequest.Data
        val slot2 = parse(request(0x100002, 1, 2, 0, 0, 0, 0, 0, 0)) as DsuRequest.Data
        val byMac = parse(request(0x100002, 2, 0, 2, 1, 2, 3, 4, 5)) as DsuRequest.Data
        assertTrue(all.wants(pad)); assertTrue(slot1.wants(pad)); assertFalse(slot2.wants(pad)); assertTrue(byMac.wants(pad))
    }

    @Test fun `damaged requests are ignored`() {
        val good = request(0x100001, 1, 0, 0, 0, 0)
        assertEquals(DsuRequest.Ports(listOf(0)), parse(good))
        for (i in good.indices) assertNull("byte $i", parse(good.clone().also { it[i] = (it[i].toInt() xor 0x55).toByte() }))
        for (length in 0 until good.size) assertNull("length $length", DsuProtocol.parse(good, length))
        assertNull("too many slots", parse(request(0x100001, 5, 0, 0, 0, 0, 1, 2, 3, 0)))
        assertNull("count past the end", parse(request(0x100001, 4, 0, 0, 0, 0)))
        assertNull("unknown type", parse(request(0x100009)))
    }

    private fun parse(b: ByteArray) = DsuProtocol.parse(b, b.size)
}

/** A client request, built apart from the app's own packet code. */
fun request(type: Int, vararg payload: Int): ByteArray {
    val b = ByteBuffer.allocate(20 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
    b.put("DSUC".toByteArray()).putShort(1001).putShort((4 + payload.size).toShort()).putInt(0).putInt(42).putInt(type)
    payload.forEach { b.put(it.toByte()) }
    b.putInt(8, java.util.zip.CRC32().apply { update(b.array()) }.value.toInt())
    return b.array()
}
