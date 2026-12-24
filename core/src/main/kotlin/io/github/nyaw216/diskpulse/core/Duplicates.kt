package io.github.nyaw216.diskpulse.core

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors

interface Bytes {
    /** Boleh melempar IOException. */
    fun open(file: FileRec): InputStream
}

private const val EDGE = 64 * 1024L
private const val BUFFER = 256 * 1024
private const val MIN_DOCUMENT = 100_000L
private const val MIN_OTHER = 1_000_000L

/** Penanda salinan di ujung nama. Angkanya paling dua digit, supaya "(2023)" tidak ikut. */
internal val COPY = Regex("""(?: \(\d{1,2}\)| - (?:copy|salinan)(?: \(\d{1,2}\))?| copy)$""", RegexOption.IGNORE_CASE)

/** Nama folder dari penyimpanan ke file ini; [""] untuk file di folder teratas. */
internal val FileRec.dirs: List<String> get() = folder.relative.split('/')

private fun whatsAppMedia(dirs: List<String>): Boolean {
    val at = if (dirs[0].equals("Android", true) && dirs.getOrNull(1).equals("media", true)) 3 else 0
    return dirs.getOrNull(at)?.startsWith("WhatsApp", true) == true && dirs.getOrNull(at + 1).equals("Media", true)
}

internal fun FileRec.isHidden(): Boolean = name.startsWith('.') || dirs.any { it.startsWith('.') }

/** Tersembunyi atau milik aplikasi: tidak pernah dinilai. Media WhatsApp tetap milik pengguna. */
fun FileRec.isOffLimits(): Boolean = isHidden() || (dirs[0].equals("Android", true) && !whatsAppMedia(dirs))

/** Makin kecil makin layak disimpan. */
private fun place(file: FileRec): Int {
    val dirs = file.dirs
    val top = dirs[0].lowercase(Locale.ROOT)
    return when {
        whatsAppMedia(dirs) -> if (dirs.any { it.equals("Sent", true) }) 6 else 4
        top == "download" || top == "downloads" -> 5
        top == "dcim" -> if (dirs.getOrNull(1).equals("Camera", true)) 0 else 1
        top == "pictures" || top == "documents" || top == "movies" || top == "music" -> 2
        else -> 3
    }
}

private fun namedAsCopy(file: FileRec) = COPY.containsMatchIn(file.name.substringBeforeLast('.'))

private fun judge(file: FileRec, keeper: FileRec, claims: Claims): Entry = when {
    claims.protected(file.path) -> Entry(file, Reason.ExactCopyInUse)
    file.root !== keeper.root -> Entry(file, Reason.ExactCopyOtherStorage) // mungkin cadangan
    place(file) >= 4 || file.folder.parent == null ||
        // Kalau yang disimpan bernama sama persis, "(1)" itu bagian dari nama, bukan tanda salinan.
        (namedAsCopy(file) && !file.name.equals(keeper.name, true)) -> Entry(file, Reason.ExactCopy, suggested = true)
    else -> Entry(file, Reason.ExactCopyInUse)
}

/** Lewati `count` byte; kalau stream tidak bisa melompat, dibaca saja. False bila habis duluan. */
private fun InputStream.pass(count: Long, buffer: ByteArray): Boolean {
    var left = count
    while (left > 0) {
        val jumped = try { skip(left) } catch (e: IOException) { 0L }
        if (jumped > 0) {
            left -= jumped
        } else {
            val read = read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (read < 0) return false
            left -= read
        }
    }
    return true
}

/** SHA-256 seluruh isi, atau hanya awal dan akhirnya. Null bila tidak terbaca utuh. */
private fun digest(
    file: FileRec,
    bytes: Bytes,
    edges: Boolean,
    buffer: ByteArray,
    cancelled: () -> Boolean,
    onRead: (Int) -> Unit,
): ByteBuffer? = if (cancelled()) null else try {
    bytes.open(file).use { input ->
        val hash = MessageDigest.getInstance("SHA-256")
        fun take(count: Long): Boolean {
            var left = count
            while (left > 0) {
                if (cancelled()) return false
                val read = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                if (read < 0) return false
                hash.update(buffer, 0, read)
                left -= read
                onRead(read)
            }
            return true
        }
        val whole = if (edges && file.size > 2 * EDGE) {
            take(EDGE) && input.pass(file.size - 2 * EDGE, buffer) && take(EDGE)
        } else {
            take(file.size) && input.read() < 0
        }
        if (whole) ByteBuffer.wrap(hash.digest()) else null
    }
} catch (e: Exception) {
    null // hilang, ditolak, atau rusak: anggap bukan kembar
}

/** File kembar. `known`: sidik isi yang sudah pernah dihitung, supaya pemeriksaan berikutnya hanya membaca yang baru. `progress` bisa dipanggil dari thread lain, tetapi tidak pernah bersamaan. */
fun duplicates(
    lib: Library,
    claims: Claims,
    bytes: Bytes,
    known: MutableMap<String, ByteBuffer> = ConcurrentHashMap(),
    cancelled: () -> Boolean = { false },
    progress: (done: Long, total: Long) -> Unit = { _, _ -> },
): List<Group> {
    val candidates = lib.files
        .filter { it.kind != Kind.OTHER && it.size >= if (it.kind == Kind.DOCUMENT) MIN_DOCUMENT else MIN_OTHER }
        .filter { !it.isOffLimits() && it.path !in claims.gone }
        .groupBy { it.size }.values
        .map { same -> same.distinctBy { it.path } } // terdaftar dua kali bukan berarti ada dua
        .filter { it.size > 1 }
        .flatten()
    val total = candidates.sumOf { it.size }
    var done = 0L
    val lock = Any()
    fun advance(count: Long) = synchronized(lock) {
        done += count
        progress(done, total)
    }

    val pool = Executors.newFixedThreadPool(4)
    val buffers = ThreadLocal.withInitial { ByteArray(BUFFER) }
    fun matching(files: List<FileRec>, edges: Boolean): List<List<FileRec>> {
        val hashes = pool.invokeAll(files.map { file ->
            Callable {
                val key = "$edges|${file.size}|${file.modified}|${file.path}"
                known[key]?.also { if (!edges) advance(file.size) } ?: digest(file, bytes, edges, buffers.get()!!, cancelled) { if (!edges) advance(it.toLong()) }?.also { known[key] = it }
            }
        }).map { it.get() }
        return files.indices.filter { hashes[it] != null }
            .groupBy({ files[it].size to hashes[it] }, { files[it] }).values
            .filter { it.size > 1 }
    }

    val same = try {
        // Yang kecil sudah terbaca utuh di tahap pertama.
        val (small, large) = matching(candidates, edges = true).partition { it[0].size <= 2 * EDGE }
        val rest = large.flatten()
        advance(total - rest.sumOf { it.size })
        small + matching(rest, edges = false)
    } finally {
        pool.shutdownNow()
    }
    if (cancelled()) {
        progress(done, total)
        return emptyList()
    }
    progress(total, total)

    val order = compareBy<FileRec> { !claims.protected(it.path) }
        .thenBy { namedAsCopy(it) }
        .thenBy { lib.roots.indexOf(it.root) }
        .thenBy { place(it) }
        .thenBy { it.path.length }
        .thenBy { it.modified }
        .thenBy { it.path }
    return same.map { files ->
        val sorted = files.sortedWith(order)
        val keeper = sorted[0]
        listOf(Entry(keeper, Reason.KeptMain, keep = true)) + sorted.drop(1).map { judge(it, keeper, claims) }
    }.largestFirst().onEach(claims::record)
}
