package com.dsupad.dsu

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketAddress
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.random.Random

/** Answers DSU clients on one UDP port and streams reports to those that asked for them in the last [timeoutMs]. */
class DsuServer(
    port: Int,
    private val pad: PadIdentity,
    private val dialect: DsuDialect,
    private val battery: () -> Battery = { Battery.UNKNOWN },
    private val timeoutMs: Long = 5_000,
) : AutoCloseable {
    private class Client(@Volatile var lastRequestNs: Long) {
        var counter = 0
        val clock = ClientClock()
    }

    private val serverId = Random.nextInt()
    private val clients = ConcurrentHashMap<SocketAddress, Client>()
    private val socket = DatagramSocket(null as SocketAddress?).apply {
        try {
            reuseAddress = true
            bind(InetSocketAddress(port))
        } catch (e: IOException) {
            close()
            throw e
        }
    }

    val port: Int get() = socket.localPort
    val clientCount: Int get() = clients.values.count { !expired(it) }

    private val receiver = thread(name = "dsu-receive", isDaemon = true) { receive() }

    /** Sends one report to every subscribed client. Call from one thread at a time. */
    fun send(report: PadReport) {
        for ((address, client) in clients) {
            if (expired(client)) clients.remove(address, client)
            else {
                val timed = if (dialect != DsuDialect.NATIVE) report
                else report.copy(timestampUs = client.clock.map(report.timestampUs, report.restarts, report.idle()))
                reply(DsuProtocol.data(serverId, pad, battery(), client.counter++, timed, dialect), address)
            }
        }
    }

    override fun close() {
        socket.close()
        receiver.join(500)
    }

    private fun receive() {
        val buffer = ByteArray(1024)
        while (!socket.isClosed) {
            val packet = DatagramPacket(buffer, buffer.size)
            try {
                socket.receive(packet)
            } catch (_: IOException) {
                continue // closed, or an ICMP error from a client that went away
            }
            when (val request = DsuProtocol.parse(buffer, packet.length)) {
                null -> Unit
                DsuRequest.Version -> reply(DsuProtocol.version(serverId), packet.socketAddress)
                is DsuRequest.Ports -> for (slot in request.slots) {
                    val info = DsuProtocol.portInfo(serverId, slot, pad.takeIf { it.slot == slot }, battery())
                    reply(info, packet.socketAddress)
                }
                is DsuRequest.Data -> if (request.wants(pad)) subscribe(packet.socketAddress)
            }
        }
    }

    private fun subscribe(address: SocketAddress) {
        val now = System.nanoTime()
        val known = clients[address]
        if (known != null) known.lastRequestNs = now
        else if (clients.size < MAX_CLIENTS) clients[address] = Client(now)
    }

    private fun expired(client: Client) = System.nanoTime() - client.lastRequestNs > timeoutMs * 1_000_000

    private fun reply(bytes: ByteArray, address: SocketAddress) {
        try {
            socket.send(DatagramPacket(bytes, bytes.size, address))
        } catch (_: IOException) {
            // The network went away or the socket closed. The client asks again when it is back.
        }
    }

    private fun PadReport.idle() =
        buttons == 0 && maxOf(abs(motion.pitch), abs(motion.yaw), abs(motion.roll)) < STILL_DEGREES

    private companion object {
        const val STILL_DEGREES = 10f // a second
        const val MAX_CLIENTS = 16
    }
}
