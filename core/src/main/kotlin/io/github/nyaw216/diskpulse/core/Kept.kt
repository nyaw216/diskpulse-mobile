package io.github.nyaw216.diskpulse.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** File yang ditandai pengguna: yang disimpan di mode geser, supaya tidak ditanyakan lagi, dan isi keranjang. Yang dicatat hanya sidiknya, bukan nama filenya. */
class Kept(private val store: File, private val limit: Int = 200_000) {
    private val marks = LinkedHashSet<Long>()
    private var changed = false

    init {
        try {
            if (store.exists()) DataInputStream(store.inputStream().buffered()).use { input -> repeat((store.length() / 8).toInt().coerceAtMost(limit)) { marks += input.readLong() } }
        } catch (_: IOException) {
            // Paling buruk, beberapa foto ditanyakan sekali lagi.
        }
    }

    @Synchronized operator fun contains(file: FileRec): Boolean = marks.isNotEmpty() && mark(file) in marks

    @Synchronized fun add(file: FileRec) {
        if (marks.add(mark(file))) changed = true
        if (marks.size > limit) marks.iterator().run { next(); remove() }
    }

    @Synchronized fun remove(files: Collection<FileRec>) {
        for (file in files) if (marks.remove(mark(file))) changed = true
    }

    @Synchronized fun set(files: Collection<FileRec>) {
        val next = files.mapTo(HashSet()) { mark(it) }
        if (next == marks) return
        marks.clear()
        marks += next
        changed = true
    }

    @Synchronized fun save() {
        if (!changed) return
        val fresh = File(store.path + ".new")
        try {
            DataOutputStream(fresh.outputStream().buffered()).use { out -> marks.forEach(out::writeLong) }
            Files.move(fresh.toPath(), store.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            changed = false
        } catch (_: IOException) {
            fresh.delete()
        }
    }

    /** FNV-1a 64 bit. File yang diganti isinya mendapat sidik baru. */
    private fun mark(file: FileRec): Long {
        var hash = -0x340d631b7bdddcdbL
        for (c in "${file.path}|${file.size}|${file.modified}") hash = (hash xor c.code.toLong()) * 0x100000001b3L
        return hash
    }
}
