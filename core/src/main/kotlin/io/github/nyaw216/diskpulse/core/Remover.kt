package io.github.nyaw216.diskpulse.core

/** Sampah milik Android. */
interface Trash {
    /** Alamatnya di Sampah, atau null bila ditolak. */
    fun put(path: String): String?

    /** Alamat setelah kembali, atau null bila gagal. */
    fun back(trashed: String, path: String): String?
}

/**
 * Yang diminta dihapus, persis seperti yang tertulis di konfirmasi. `automatic`: ditawarkan sebagai aman oleh Bersihkan.
 * `twins`: alamat dan waktu ubah salinan lain yang sama persis; salah satunya harus masih ada dan belum berubah.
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

class Remover(
    private val disk: Disk,
    private val trash: Trash,
    private val history: History,
    private val free: () -> Long,
    private val clock: () -> Long = System::currentTimeMillis,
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
        var bytes = 0L
        for ((target, item) in targets.zip(job.items)) {
            if (cancelled()) {
                history.record(job, item, Outcome.STOPPED)
                continue
            }
            var trashed: String? = null
            // Tanpa riwayat, file di Sampah tidak bisa dikembalikan dari sini. Hapus permanen tetap jalan, karena justru itu yang melegakan.
            val refusal = if (mode == Mode.TRASH && !written) Outcome.NO_HISTORY else check(guard, target)
            val outcome = refusal ?: if (mode == Mode.TRASH) {
                trashed = trash.put(target.path)
                if (trashed != null) Outcome.DONE else Outcome.FAILED
            } else if (disk.delete(target.path)) Outcome.DONE else Outcome.FAILED
            history.record(job, item, outcome, trashed)
            if (outcome == Outcome.DONE) bytes += target.size
            progress(item.n + 1, bytes)
        }
        history.finish(job, clock(), free())
        if (!written) history.rewrite()
        return job
    }

    /** Dibaca ulang tepat sebelum dihapus. Null bila boleh dilanjutkan. */
    private fun check(guard: Guard, target: Target): Outcome? {
        if (guard.refuses(target.path, target.automatic) != null) return Outcome.REFUSED
        val stat = disk.stat(target.path) ?: return Outcome.MISSING
        if (target.folder) {
            val empty = stat.type == Type.FOLDER && disk.list(target.path)?.isEmpty() == true
            return if (empty) null else Outcome.CHANGED
        }
        if (stat.type != Type.FILE || stat.size != target.size || stat.modified != target.modified) return Outcome.CHANGED
        if (target.twins.isNotEmpty() && target.twins.none { (path, modified) -> disk.stat(path)?.let { it.type == Type.FILE && it.size == target.size && it.modified == modified } == true }) return Outcome.LAST_COPY
        return null
    }

    fun restore(job: Job, item: Item): Restored {
        val trashed = item.trashed ?: return Restored.Gone
        if (disk.stat(item.path) != null) return Restored.Occupied
        if (disk.stat(trashed) == null) return Restored.Gone
        val path = trash.back(trashed, item.path) ?: return Restored.Failed
        history.restored(job, item)
        return Restored.Back(path)
    }
}
