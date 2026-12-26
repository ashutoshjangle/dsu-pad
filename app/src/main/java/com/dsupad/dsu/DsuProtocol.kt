package com.dsupad.dsu

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

/** One controller state, as it goes into a DSU data packet. */
data class PadReport(
    /** Bits from [Button]. */
    val buttons: Int = 0,
    /** Stick axes, -1..1, right and up positive. */
    val leftX: Float = 0f,
    val leftY: Float = 0f,
    val rightX: Float = 0f,
    val rightY: Float = 0f,
    val motion: DsuMotion = DsuMotion.NONE,
    /** When [motion] was measured. It only changes with a new reading; 0 with [DsuMotion.NONE]. */
    val timestampUs: Long = 0,
    /** Motion starts over in the game when this changes. */
    val restarts: Int = 0,
)

/** Motion as it goes on the wire: acceleration in g, rotation in degrees per second. */
data class DsuMotion(
    val accX: Float, val accY: Float, val accZ: Float,
    val pitch: Float, val yaw: Float, val roll: Float,
) {
    companion object {
        /** No motion data. Clients that see it keep using their own motion source. */
        val NONE = DsuMotion(0f, 0f, 0f, 0f, 0f, 0f)
    }
}

/**
 * Buttons with their DSU wire bits: bits 0-7 are packet byte 36, bits 8-15 are byte 37, and bits 16-17 have bytes
 * of their own. The face buttons are where a [DsuDialect.STANDARD] program reads them: X top, A right, B bottom, Y left.
 */
enum class Button(val bit: Int) {
    MINUS(1 shl 0), LS(1 shl 1), RS(1 shl 2), PLUS(1 shl 3),
    UP(1 shl 4), RIGHT(1 shl 5), DOWN(1 shl 6), LEFT(1 shl 7),
    ZL(1 shl 8), ZR(1 shl 9), L(1 shl 10), R(1 shl 11),
    X(1 shl 12), A(1 shl 13), B(1 shl 14), Y(1 shl 15),
    HOME(1 shl 16), CAPTURE(1 shl 17),
}

enum class Battery(val code: Int) {
    UNKNOWN(0), DYING(1), LOW(2), MEDIUM(3), HIGH(4), FULL(5), CHARGING(0xEE), CHARGED(0xEF);

    companion object {
        fun of(percent: Int, plugged: Boolean): Battery = when {
            percent < 0 -> UNKNOWN
            plugged -> if (percent >= 100) CHARGED else CHARGING
            percent <= 10 -> DYING
            percent <= 30 -> LOW
            percent <= 60 -> MEDIUM
            percent <= 90 -> HIGH
            else -> FULL
        }
    }
}

/** What identifies this controller to a client. */
class PadIdentity(val slot: Int, val mac: ByteArray, val hasGyro: Boolean) {
    init {
        require(slot in 0 until DsuProtocol.SLOTS)
        require(mac.size == 6)
    }
}

sealed interface DsuRequest {
    data object Version : DsuRequest
    data class Ports(val slots: List<Int>) : DsuRequest
    /** Null [slot] and [mac] both mean "every controller". */
    data class Data(val slot: Int?, val mac: List<Byte>?) : DsuRequest {
        fun wants(pad: PadIdentity) =
            (slot == null && mac == null) || slot == pad.slot || mac == pad.mac.asList()
    }
}

/** The DSU protocol, version 1001. Little endian; the CRC covers the packet with its own field zeroed. */
object DsuProtocol {
    const val VERSION = 1001
    const val DEFAULT_PORT = 26760
    const val SLOTS = 4
    const val DATA_SIZE = 100

    private const val HEADER = 16
    private const val TYPE_VERSION = 0x100000
    private const val TYPE_PORTS = 0x100001
    private const val TYPE_DATA = 0x100002

    /** Returns null for anything that is not a complete, valid client request. */
    fun parse(bytes: ByteArray, length: Int): DsuRequest? {
        if (length < HEADER + 4 || length > bytes.size) return null
        val b = ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.LITTLE_ENDIAN)
        if (String(bytes, 0, 4, Charsets.ISO_8859_1) != "DSUC" || b.getShort(4).toInt() != VERSION) return null
        val size = HEADER + (b.getShort(6).toInt() and 0xFFFF)
        if (size < HEADER + 4 || size > length || b.getInt(8) != crc(bytes, size)) return null
        return when (b.getInt(16)) {
            TYPE_VERSION -> DsuRequest.Version
            TYPE_PORTS -> {
                if (size < 24) return null
                val count = b.getInt(20)
                if (count !in 0..SLOTS || size < 24 + count) return null
                DsuRequest.Ports((0 until count).map { bytes[24 + it].toInt() }.filter { it in 0 until SLOTS })
            }
            TYPE_DATA -> {
                if (size < 28) return null
                val flags = bytes[20].toInt()
                DsuRequest.Data(
                    slot = if (flags and 1 != 0) bytes[21].toInt() else null,
                    mac = if (flags and 2 != 0) bytes.copyOfRange(22, 28).asList() else null,
                )
            }
            else -> null
        }
    }

    // Two bytes of padding after the version: some clients check the CRC over all 24 bytes.
    fun version(serverId: Int): ByteArray = packet(24, serverId, TYPE_VERSION) { putShort(VERSION.toShort()) }

    /** [pad] is null for a slot with no controller. */
    fun portInfo(serverId: Int, slot: Int, pad: PadIdentity?, battery: Battery): ByteArray =
        packet(32, serverId, TYPE_PORTS) { if (pad == null) put(slot.toByte()) else putPad(pad, battery) }

    fun data(serverId: Int, pad: PadIdentity, battery: Battery, counter: Int, r: PadReport, dialect: DsuDialect): ByteArray =
        data(serverId, pad, battery, counter, r.copy(buttons = dialect.wire(r.buttons)))

    private fun data(serverId: Int, pad: PadIdentity, battery: Battery, counter: Int, r: PadReport): ByteArray =
        packet(DATA_SIZE, serverId, TYPE_DATA) {
            putPad(pad, battery)
            put(1) // connected
            putInt(counter)
            put(r.buttons.toByte())
            put((r.buttons shr 8).toByte())
            put(r.pressed(Button.HOME, 1))
            put(r.pressed(Button.CAPTURE, 1))
            put(axis(r.leftX)); put(axis(r.leftY)); put(axis(r.rightX)); put(axis(r.rightY))
            for (button in ANALOG_ORDER) put(r.pressed(button, 255))
            position(position() + 12) // two touches, none active
            putLong(r.timestampUs)
            with(r.motion) {
                putFloat(accX); putFloat(accY); putFloat(accZ)
                putFloat(pitch); putFloat(yaw); putFloat(roll)
            }
        }

    private val ANALOG_ORDER = listOf(
        Button.LEFT, Button.DOWN, Button.RIGHT, Button.UP,
        Button.Y, Button.B, Button.A, Button.X,
        Button.R, Button.L, Button.ZR, Button.ZL,
    )

    private fun PadReport.pressed(button: Button, value: Int): Byte =
        if (buttons and button.bit != 0) value.toByte() else 0

    private fun axis(v: Float): Byte = (128 + Math.round(v.coerceIn(-1f, 1f) * 127)).toByte()

    private fun ByteBuffer.putPad(pad: PadIdentity, battery: Battery) {
        put(pad.slot.toByte())
        put(2) // connected
        put(if (pad.hasGyro) 2 else 1) // full gyro, or none
        put(2) // Bluetooth: clients expect a wireless pad to have a battery
        put(pad.mac)
        put(battery.code.toByte())
    }

    private inline fun packet(size: Int, serverId: Int, type: Int, body: ByteBuffer.() -> Unit): ByteArray {
        val bytes = ByteArray(size)
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        b.put("DSUS".toByteArray(Charsets.ISO_8859_1))
        b.putShort(VERSION.toShort()).putShort((size - HEADER).toShort()).putInt(0).putInt(serverId).putInt(type)
        b.body()
        b.putInt(8, crc(bytes, size))
        return bytes
    }

    internal fun crc(bytes: ByteArray, size: Int): Int = CRC32().run {
        update(bytes, 0, 8)
        repeat(4) { update(0) }
        update(bytes, 12, size - 12)
        value.toInt()
    }
}
