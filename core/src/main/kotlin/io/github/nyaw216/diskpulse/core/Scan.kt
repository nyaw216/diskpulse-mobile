package io.github.nyaw216.diskpulse.core

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ForkJoinPool
import java.util.concurrent.RecursiveAction
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

enum class Type { FILE, FOLDER, OTHER }

class Stat(val size: Long, val modified: Long, val type: Type)

/** Yang dibutuhkan untuk membaca dan menghapus. Tautan tidak pernah diikuti. */
interface Disk {
    /** Nama isi folder, atau null bila tidak bisa didaftar. */
    fun list(path: String): Array<String>?

    /** Null bila tidak ada. */
    fun stat(path: String): Stat?

    /** Menghapus satu file atau satu folder kosong. */
    fun delete(path: String): Boolean
}

/** File di Sampah Android. `name` nama aslinya, `expires` waktu Android menghapusnya sendiri. */
class Trashed(val folder: Folder, val file: String, val name: String, val size: Long, val modified: Long, val expires: Long) {
    val path: String get() = folder.path + "/" + file
    /** Alamatnya sebelum dibuang. */
    val home: String get() = folder.path.replaceFirst("/$TRASH_FOLDER", "") + "/" + name
}

/** Sejak Android 17, isi Sampah dipindah ke sini dengan susunan folder yang sama. Sebelumnya hanya berganti nama di tempat. */
internal const val TRASH_FOLDER = ".trash-storage"

class Scan(val root: Folder, val trash: List<Trashed>)

private val TRASHED = Regex("""\.trashed-(\d{1,12})-(.+)""", RegexOption.DOT_MATCHES_ALL)
private const val PENDING = ".pending-"
/** Penanda supaya isi foldernya tidak muncul di Galeri. Bukan milik pengguna, dan Android menolak membuangnya. */
private const val MARKER = ".nomedia"

/** Nama asli dan batas waktunya, atau null bila bukan nama file di Sampah. */
fun trashedName(file: String): Pair<String, Long>? = TRASHED.matchEntire(file)?.destructured?.let { (expires, name) -> name to expires.toLong() * 1000 }

/** Mencari kembali file yang sudah dipindah ke Sampah tanpa sempat dicatat alamatnya. */
class InTrash(private val disk: Disk, private val roots: List<String>) {
    private val places = HashMap<String, Map<String, List<Pair<String, Long>>>>()

    private fun at(place: String) = places.getOrPut(place) {
        disk.list(place).orEmpty().mapNotNull { file -> trashedName(file)?.let { (name, expires) -> name to ("$place/$file" to expires) } }.groupBy({ it.first }, { it.second })
    }

    /** Yang bernama sama tetapi ukurannya lain bukan file yang ini. Bila ada beberapa, yang paling baru dibuang. */
    fun find(path: String, size: Long, modified: Long): String? {
        val folder = path.substringBeforeLast('/')
        val moved = roots.firstOrNull { path.startsWith("$it/") }?.let { "$it/$TRASH_FOLDER" + folder.substring(it.length) }
        return listOfNotNull(folder, moved).flatMap { at(it)[path.substringAfterLast('/')].orEmpty() }
            .mapNotNull { (there, expires) -> disk.stat(there)?.takeIf { it.type == Type.FILE && it.size == size }?.let { Triple(there, it.modified == modified, expires) } }
            .maxWithOrNull(compareBy({ it.second }, { it.third }))?.first
    }
}

/** Tidak ada orang yang menyusun folder sedalam ini. Tanpa batas, susunan buatan bisa menghabiskan tumpukan panggilan. */
private const val DEEPEST = 100

/** Empat jalur: di HP uji, delapan tidak lebih cepat. */
fun scan(disk: Disk, root: String, cancelled: () -> Boolean = { false }, progress: (files: Int, bytes: Long) -> Unit = { _, _ -> }): Scan {
    val trash = ConcurrentLinkedQueue<Trashed>()
    val files = AtomicInteger()
    val bytes = AtomicLong()

    class Read(val folder: Folder, val inTrash: Boolean = false, val depth: Int = 0) : RecursiveAction() {
        override fun compute() {
            if (cancelled()) return
            val path = folder.path
            val relative = folder.relative
            val names = if (relative.equals("Android/data", true) || relative.equals("Android/obb", true) || depth > DEEPEST) null else disk.list(path)
            if (names == null) {
                folder.readable = false
                return
            }
            val inside = ArrayList<Read>()
            for (name in names) {
                val stat = if (name == MARKER) null else disk.stat("$path/$name")
                when (stat?.type) {
                    Type.FOLDER -> {
                        val trashed = inTrash || relative.isEmpty() && name == TRASH_FOLDER
                        val child = Folder(name, folder)
                        inside += Read(child, trashed, depth + 1)
                        if (!trashed) folder.folders += child
                    }
                    Type.FILE -> {
                        val trashed = if (name.startsWith(".trashed-")) trashedName(name) else null
                        if (trashed == null) {
                            folder.files += FileRec(folder, name, stat.size, stat.modified)
                            bytes.addAndGet(stat.size)
                            if (files.incrementAndGet() % 500 == 0) progress(files.get(), bytes.get())
                        } else {
                            folder.others++
                            trash += Trashed(folder, name, trashed.first, stat.size, stat.modified, trashed.second)
                        }
                    }
                    Type.OTHER, null -> folder.others++
                }
            }
            folder.files.trimToSize()
            invokeAll(inside)
        }
    }

    val top = Folder(root, null)
    val pool = ForkJoinPool(4)
    try {
        pool.invoke(Read(top))
    } finally {
        pool.shutdown()
    }
    total(top)
    progress(top.count, top.size)
    return Scan(top, trash.toList())
}

private fun total(folder: Folder) {
    folder.folders.forEach(::total)
    folder.size = folder.files.sumOf { it.size } + folder.folders.sumOf { it.size }
    folder.count = folder.files.size + folder.folders.sumOf { it.count }
}

val FileRec.downloading: Boolean get() = name.startsWith(PENDING)

/** Semua file di dalamnya, kecuali yang sedang ditulis aplikasi lain. */
fun Folder.everyFile(): List<FileRec> = ArrayList<FileRec>(count).also { found ->
    fun add(folder: Folder) {
        folder.files.filterTo(found) { !it.downloading }
        folder.folders.forEach(::add)
    }
    add(this)
}

/** Berhenti di file pertama yang cocok, jadi murah untuk folder berisi ribuan file. */
fun Folder.hasFile(test: (FileRec) -> Boolean): Boolean = files.any { !it.downloading && test(it) } || folders.any { it.hasFile(test) }

/** Yang terlihat di dalam sebuah folder: yang ada isinya, atau yang tidak bisa dibaca. */
val Folder.shown: List<Folder> get() = folders.filter { it.count > 0 || !it.readable }

/** Folder yang isinya cuma satu folder lagi dilewati, supaya tidak perlu ditekan berkali-kali. */
tailrec fun Folder.landing(): Folder {
    val only = if (files.isEmpty()) shown.singleOrNull() else null
    return if (only == null || !only.readable) this else only.landing()
}

/** Folder di alamat relatif itu, tanpa membedakan huruf besar dan kecil. */
fun Folder.find(relative: String): Folder? = relative.split('/').fold(this as Folder?) { at, name -> at?.folders?.firstOrNull { it.name.equals(name, ignoreCase = true) } }
