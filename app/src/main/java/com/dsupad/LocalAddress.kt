package com.dsupad

import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException

/** This phone's IPv4 address on the local network (Wi-Fi, its own hotspot, Ethernet or USB tethering), or null. */
fun localAddress(): String? = try {
    NetworkInterface.getNetworkInterfaces().asSequence()
        .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
        .filter { i -> MOBILE_DATA.none { i.name.startsWith(it) } }
        .sortedBy { i -> PREFERRED.indexOfFirst { i.name.startsWith(it) }.let { if (it < 0) PREFERRED.size else it } }
        .flatMap { it.inetAddresses.asSequence() }
        .firstOrNull { it is Inet4Address && !it.isLinkLocalAddress }
        ?.hostAddress
} catch (_: SocketException) {
    null
}

private val PREFERRED = listOf("wlan", "swlan", "ap", "eth", "rndis", "usb")
private val MOBILE_DATA = listOf("rmnet", "ccmni", "pdp", "v4-")
