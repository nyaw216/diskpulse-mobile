package io.github.nyaw216.diskpulse.core

/** Penyimpanan di memori: folder, file, tautan, dan folder yang isinya tidak bisa didaftar. */
class FakeDisk(vararg roots: String) : Disk {
    val entries = java.util.TreeMap<String, Stat>()
    val unreadable = HashSet<String>()
    val stuck = HashSet<String>()

    init { roots.forEach { entries[it] = Stat(0, 0, Type.FOLDER) } }

    fun file(path: String, size: Long = 1000, modified: Long = 0): FakeDisk {
        folder(path.substringBeforeLast('/'))
        entries[path] = Stat(size, modified, Type.FILE)
        return this
    }

    fun folder(path: String): FakeDisk {
        if (path.isEmpty() || path in entries) return this
        folder(path.substringBeforeLast('/', ""))
        entries[path] = Stat(0, 0, Type.FOLDER)
        return this
    }

    @Synchronized
    override fun list(path: String): Array<String>? {
        if (path in unreadable || entries[path]?.type != Type.FOLDER) return null
        return entries.keys.filter { it.startsWith("$path/") && '/' !in it.substring(path.length + 1) }.map { it.substringAfterLast('/') }.toTypedArray()
    }

    @Synchronized
    override fun stat(path: String): Stat? = entries[path]

    @Synchronized
    override fun delete(path: String): Boolean {
        if (path in stuck || path !in entries || entries.keys.any { it.startsWith("$path/") }) return false
        entries.remove(path)
        return true
    }
}

/** Sampah seperti Android: file tetap di foldernya, namanya berubah. */
class FakeTrash(private val disk: FakeDisk) : Trash {
    val refuses = HashSet<String>()
    /** Filenya berpindah, tetapi Android menjawab seolah gagal. */
    val mumbles = HashSet<String>()

    override fun put(path: String): String? = synchronized(disk) {
        if (path in refuses) return null
        val there = path.substringBeforeLast('/') + "/.trashed-1800000000-" + path.substringAfterLast('/')
        disk.entries[there] = disk.entries.remove(path) ?: return null
        there.takeIf { path !in mumbles }
    }

    override fun back(trashed: String, path: String): String? = synchronized(disk) {
        disk.entries[path] = disk.entries.remove(trashed) ?: return null
        path
    }
}

const val ROOT = "/storage/emulated/0"
