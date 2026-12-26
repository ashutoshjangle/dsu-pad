package com.dsupad

import com.dsupad.dsu.ClientClock
import com.dsupad.dsu.DsuDialect
import com.dsupad.dsu.DsuServer
import com.dsupad.dsu.PadIdentity
import com.dsupad.dsu.PadReport
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DsuServerTest {
    private val server = DsuServer(0, PadIdentity(0, ByteArray(6), true), DsuDialect.STANDARD, timeoutMs = 400)
    private val client = DatagramSocket().apply { soTimeout = 1000 }

    @After fun close() { client.close(); server.close() }

    private fun ask(vararg payload: Int, type: Int) = request(type, *payload).let {
        client.send(DatagramPacket(it, it.size, InetAddress.getLoopbackAddress(), server.port))
    }
    private fun receive() = ByteBuffer.wrap(ByteArray(200)).order(ByteOrder.LITTLE_ENDIAN).also {
        val p = DatagramPacket(it.array(), 200)
        client.receive(p)
        it.limit(p.length)
    }
    private fun subscribe(slot: Int = 0) = ask(1, slot, 0, 0, 0, 0, 0, 0, type = 0x100002)
    private fun waitForClients(n: Int) {
        val end = System.nanoTime() + 2_000_000_000
        while (server.clientCount != n && System.nanoTime() < end) Thread.sleep(5)
        assertEquals(n, server.clientCount)
    }

    @Test fun `answers version and port requests`() {
        ask(type = 0x100000)
        assertEquals(1001, receive().getShort(20).toInt())
        ask(2, 0, 0, 0, 0, 1, type = 0x100001)
        assertEquals(listOf(2, 0), List(2) { receive() }.sortedBy { it.get(20) }.map { it.get(21).toInt() })
    }

    @Test fun `streams with a counter until the client stops asking`() {
        server.send(PadReport()) // nobody asked yet
        subscribe()
        waitForClients(1)
        repeat(3) { server.send(PadReport(timestampUs = it.toLong())) }
        assertEquals(listOf(0, 1, 2), List(3) { receive().getInt(32) })
        waitForClients(0)
        server.send(PadReport())
        client.soTimeout = 100
        assertThrows(SocketTimeoutException::class.java) { receive() }
    }

    @Test fun `asking again keeps the stream alive`() {
        repeat(5) { subscribe(); Thread.sleep(150) }
        assertEquals(1, server.clientCount)
    }

    @Test fun `another slot gets nothing`() {
        subscribe(slot = 2)
        ask(type = 0x100000) // answered in order, so the first request is done once this comes back
        receive()
        assertEquals(0, server.clientCount)
    }

    @Test fun `a used port is an error`() {
        DatagramSocket(0).use { taken ->
            assertThrows(IOException::class.java) { DsuServer(taken.localPort, PadIdentity(0, ByteArray(6), true), DsuDialect.STANDARD) }
        }
    }

    @Test fun `timestamps settle, then stay 20 ms behind for hours`() {
        val clock = ClientClock()
        assertEquals(0, clock.map(0, 0, true))
        val start = 7_000_000L
        assertEquals(start, clock.map(start, 0, false))
        assertEquals(start + 500_000, clock.map(start + 500_000, 0, false))
        var last = start + 500_000
        for (us in start + 505_000..start + 3 * 3_600_000_000 step 5_000) { // three hours at 200 Hz
            val out = clock.map(us, 0, idle = false)
            assertTrue(out > last)
            last = out
        }
        assertEquals(start + 3 * 3_600_000_000 - 20_000, last)
        assertEquals("repeated", last, clock.map(start + 3 * 3_600_000_000, 0, idle = true))
    }

    @Test fun `timestamps step back when motion starts over`() {
        val clock = ClientClock()
        val minute = 60_000_000L
        val before = clock.map(minute, 0, idle = true)
        assertTrue("asked", clock.map(minute + 5_000, 1, idle = false) < before)
        val on = clock.map(2 * minute, 1, idle = true)
        assertTrue("too early", clock.map(5 * minute, 1, idle = true) > on)
        val busy = clock.map(7 * minute, 1, idle = false)
        assertTrue("playing", busy > on)
        assertTrue("due and idle", clock.map(7 * minute + 5_000, 1, idle = true) < busy)
    }
}
