package io.github.nyaw216.diskpulse.core

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/** Sampah milik Android. */
interface Trash {
    /** Alamatnya di Sampah, atau null bila ditolak. */
    fun put(path: String): String?

    /** Alamat setelah kembali, atau null bila gagal. */
    fun back(trashed: String, path: String): String?
}

/**
 * Yang diminta dihapus, persis seperti yang tertulis di konfirmasi. `automatic`: ditawarkan sebagai aman oleh Bersihkan.
 * `twins`: alamat dan waktu ubah semua salinan yang sama persis; selain file ini sendiri, salah satunya harus masih ada dan belum berubah.
 */
class Target(
    val path: String,
    val size: Long,
    val modified: Long,
    val folder: Boolean = false,
    val automatic: Boolean = false,
    val twins: Map<String, Long> = emptyMap(),
    val group: String = "",
)

sealed interface Restored {
    data class Back(val path: String) : Restored
    /** Sudah ada file lain dengan nama yang sama di tempat semula. */
    data object Occupied : Restored
    /** Sudah tidak ada di Sampah. */
    data object Gone : Restored
    data object Failed : Restored
}

/** `lanes`: berapa file dipindahkan sekaligus. Sampah Android lambat bila dikerjakan satu per satu. */
class Remover(
    private val disk: Disk,
    private val trash: Trash,
    private val history: History,
    private val roots: List<String>,
    private val free: () -> Long,
    private val clock: () -> Long = System::currentTimeMillis,
    private val lanes: Int = 1,
) {
    fun run(
        guard: Guard,
        mode: Mode,
        page: Page,
        targets: List<Target>,
        cancelled: () -> Boolean = { false },
        progress: (done: Int, bytes: Long) -> Unit = { _, _ -> },
    ): Job {
        val now = clock()
        val id = maxOf(now, (history.jobs.firstOrNull()?.id ?: 0) + 1)
        val job = Job(id, now, mode, page, free(), targets.mapIndexed { n, it -> Item(n, it.path, it.size, it.modified, it.folder, it.group) })
        val written = history.begin(job)
        val (count, twins) = Any() to Any()
        // Alamat lama kadang masih terlihat sesaat setelah dipindah, jadi yang sudah dibuang dicatat sendiri.
        val gone = ConcurrentHashMap.newKeySet<String>()
        var done = 0
        var bytes = 0L
        fun one(target: Target, item: Item) {
            if (cancelled()) return history.record(job, item, Outcome.STOPPED)
            var trashed: String? = null
            // Tanpa riwayat, file di Sampah tidak bisa dikembalikan dari sini. Hapus permanen tetap jalan, karena justru itu yang melegakan.
            val refusal = if (mode == Mode.TRASH && !written) Outcome.NO_HISTORY else check(guard, target, gone)
            val outcome = refusal ?: if (mode == Mode.TRASH) {
                trashed = trash.put(target.path)
                if (trashed != null) Outcome.DONE else Outcome.FAILED
            } else if (disk.delete(target.path)) Outcome.DONE else Outcome.FAILED
            if (outcome == Outcome.DONE) gone += target.path
            history.record(job, item, outcome, trashed)
            synchronized(count) {
                if (outcome == Outcome.DONE) bytes += target.size
                progress(++done, bytes)
            }
        }
        // Kembaran diperiksa dan dipindah bergantian: dua jalur yang saling melihat salinannya masih ada bisa membuang dua-duanya.
        targets.zip(job.items).spread(if (mode == Mode.TRASH) lanes else 1) { (target, item) -> if (target.twins.isEmpty()) one(target, item) else synchronized(twins) { one(target, item) } }
        settle(job)
        history.finish(job, clock(), free())
        if (!written) history.rewrite()
        return job
    }

    /** Android kadang menjawab gagal, padahal filenya sudah pindah. Yang menentukan adalah keadaan di disk. */
    private fun settle(job: Job) {
        val trash = InTrash(disk, roots)
        // Kartu yang terlepas membuat semua isinya tampak hilang, padahal filenya masih di sana.
        val here = roots.filter { disk.stat(it) != null }
        for (item in job.items) if (item.outcome == Outcome.FAILED && here.any { item.path.startsWith("$it/") } && disk.stat(item.path) == null) {
            val there = if (job.mode == Mode.TRASH) trash.find(item.path, item.size, item.modified) else null
            history.record(job, item, if (job.mode == Mode.PERMANENT || there != null) Outcome.DONE else Outcome.MISSING, there)
        }
    }

    /** Dibaca ulang tepat sebelum dihapus. Null bila boleh dilanjutkan. */
    private fun check(guard: Guard, target: Target, gone: Set<String>): Outcome? {
        if (guard.refuses(target.path, target.automatic) != null) return Outcome.REFUSED
        val stat = disk.stat(target.path) ?: return Outcome.MISSING
        if (target.folder) {
            val empty = stat.type == Type.FOLDER && disk.list(target.path)?.isEmpty() == true
            return if (empty) null else Outcome.CHANGED
        }
        if (stat.type != Type.FILE || stat.size != target.size || stat.modified != target.modified) return Outcome.CHANGED
        if (target.twins.isNotEmpty() && target.twins.none { (path, modified) -> path != target.path && path !in gone && disk.stat(path)?.let { it.type == Type.FILE && it.size == target.size && it.modified == modified } == true }) return Outcome.LAST_COPY
        return null
    }

    fun restore(job: Job, item: Item): Restored = restore(item.trashed ?: return Restored.Gone, item.path).also { if (it is Restored.Back) history.restored(job, item) }

    /** Yang dibuang dari aplikasi lain, misalnya Galeri, tidak ada di Riwayat. */
    fun restore(trashed: String, path: String): Restored {
        if (disk.stat(path) != null) return Restored.Occupied
        if (disk.stat(trashed) == null) return Restored.Gone
        return Restored.Back(trash.back(trashed, path) ?: return Restored.Failed)
    }

    /** Mengembalikan banyak sekaligus. Yang belum dikerjakan saat dihentikan tetap di Sampah. */
    fun restore(job: Job, items: List<Item>, cancelled: () -> Boolean = { false }, progress: (done: Int) -> Unit = {}): List<Restored> {
        val results = ArrayList<Restored>()
        items.spread(lanes) { item -> if (!cancelled()) restore(job, item).let { synchronized(results) { results += it; progress(results.size) } } }
        return results
    }
}

/** Dikerjakan beberapa jalur. Kegagalan di satu jalur menghentikan semuanya dan diteruskan apa adanya. */
private fun <T> List<T>.spread(lanes: Int, work: (T) -> Unit) {
    if (lanes == 1) return forEach(work)
    val next = AtomicInteger()
    val failed = AtomicReference<Throwable>()
    List(lanes) {
        thread {
            try { while (failed.get() == null) work(getOrNull(next.getAndIncrement()) ?: break) } catch (e: Throwable) { failed.compareAndSet(null, e) }
        }
    }.forEach { it.join() }
    failed.get()?.let { throw it }
}
