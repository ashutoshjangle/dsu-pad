package com.dsupad

import android.content.Context
import android.util.Base64
import com.dsupad.dsu.DsuDialect
import com.dsupad.dsu.DsuProtocol
import com.dsupad.input.HapticStrength
import kotlin.random.Random

/** The player's choices, kept between runs. */
data class Settings(
    val port: Int, val slot: Int, val motion: Boolean, val dialect: DsuDialect,
    val haptics: HapticStrength,
    /** From [com.dsupad.skin.SkinStore]; null for the default skin. */
    val skin: String?,
) {
    fun save(context: Context) = prefs(context).edit()
        .putInt("port", port).putInt("slot", slot).putBoolean("motion", motion)
        .putString(DIALECT, dialect.name).putString("haptics", haptics.name)
        .putString("skin", skin)
        .apply()

    companion object {
        val PORTS = 1024..65535
        private const val DIALECT = "axes" // its name when it only chose the motion axes

        fun load(context: Context) = prefs(context).run {
            Settings(
                port = getInt("port", DsuProtocol.DEFAULT_PORT),
                slot = getInt("slot", 0),
                motion = getBoolean("motion", true),
                dialect = DsuDialect.entries.find { it.name == getString(DIALECT, null) } ?: DsuDialect.NATIVE,
                haptics = HapticStrength.entries.find { it.name == getString("haptics", null) } ?: HapticStrength.MEDIUM,
                skin = getString("skin", null),
            )
        }

        /** A made-up, locally administered address that stays the same, so clients recognise this pad. */
        fun mac(context: Context): ByteArray {
            prefs(context).getString("mac", null)?.let { return Base64.decode(it, Base64.NO_WRAP) }
            val mac = Random.nextBytes(6).also { it[0] = 0x02 }
            prefs(context).edit().putString("mac", Base64.encodeToString(mac, Base64.NO_WRAP)).apply()
            return mac
        }

        private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    }
}
