package com.dsupad.skin

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** The skins that come with the app, and those the player added from files. */
class SkinStore(private val context: Context) {
    /** [id] is what Settings keeps. */
    class Entry(val id: String, val skin: Skin, val added: Boolean)

    private val folder = File(context.filesDir, "skins")

    private val included = BUILT_IN.map { file ->
        Entry(file, Skin.parse(context.assets.open("skins/$file").reader().use { it.readText() }), added = false)
    }

    fun all(): List<Entry> = included + folder.listFiles().orEmpty()
        .mapNotNull { file -> read(file)?.let { Entry(file.name, it, added = true) } }
        .sortedBy { it.skin.name.lowercase() }

    /** The skin with this [id], or the default one if it is gone. */
    fun get(id: String?): Entry = all().find { it.id == id } ?: included.first()

    /** Adds the skin in a file the player picked. One with the same name takes the old one's place. */
    @Throws(IOException::class, IllegalArgumentException::class)
    fun add(uri: Uri): Entry {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(Skin.MAX_FILE_BYTES + 1)
            var size = 0
            while (size < buffer.size) {
                val n = input.read(buffer, size, buffer.size - size)
                if (n < 0) break
                size += n
            }
            buffer.copyOf(size)
        } ?: throw IOException("the file can’t be opened")
        require(bytes.size <= Skin.MAX_FILE_BYTES) { "it is too large for a skin" }
        val skin = Skin.parse(String(bytes, Charsets.UTF_8))
        // Named after a hash, so nothing in the file can choose where it goes.
        val hash = MessageDigest.getInstance("SHA-256").digest(skin.name.lowercase().toByteArray())
        val id = hash.take(8).joinToString("") { "%02x".format(it) } + ".skin"
        folder.mkdirs()
        File(folder, id).writeBytes(bytes)
        return Entry(id, skin, added = true)
    }

    fun remove(entry: Entry) {
        if (entry.added) File(folder, entry.id).delete()
    }

    private fun read(file: File): Skin? = try {
        Skin.parse(file.readText())
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        /** The first is the default. */
        val BUILT_IN = listOf(
            "midnight", "daylight", "contrast", "aurora", "ember", "blueprint", "stardust", "graphite", "candy",
        ).map { "$it.skin" }
    }
}
