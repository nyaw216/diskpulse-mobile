package io.github.nyaw216.diskpulse.core

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

enum class Mode { TRASH, PERMANENT }

/** Halaman tempat penghapusan dimulai. */
enum class Source { CLEAN, DISK, FILES, TRASH, APP_CACHE }

enum class Outcome { DONE, MISSING, CHANGED, REFUSED, LAST_COPY, FAILED, STOPPED, NO_HISTORY }

/** `group`: nama aturan Bersihkan yang menawarkannya, atau kosong. */
class Item(val n: Int, val path: String, val size: Long, val modified: Long, val folder: Boolean, val group: String) {
    /** Null selama belum dikerjakan. */
    var outcome: Outcome? = null
    /** Alamatnya di Sampah. */
    var trashed: String? = null
    var restored = false
    val name: String get() = path.substringAfterLast('/')
}

class Job(val id: Long, val time: Long, val mode: Mode, val source: Source, val freeBefore: Long, val items: List<Item>) {
    var finished = false
    /** Null bila tidak sempat diukur. */
    var freeAfter: Long? = null
    val removed: Long get() = items.sumOf { if (it.outcome == Outcome.DONE) it.size else 0 }
}

/**
 * Riwayat di satu file teks yang hanya ditambah, satu kejadian per baris, supaya aplikasi yang mati kapan pun tidak merusaknya.
 * J pekerjaan, I rencana per file, D hasil per file, E selesai, B dikembalikan.
 */
class History(private val file: File) {
    /** Terbaru di atas. */
    val jobs: List<Job> get() = kept
    private var kept: List<Job> = load()

    private fun load(): List<Job> {
        class Draft(val job: (List<Item>) -> Job) { val items = ArrayList<Item>() }
        val drafts = LinkedHashMap<Long, Draft>()
        val later = ArrayList<Pair<Long, (Job) -> Unit>>()
        val lines = try { file.readLines() } catch (_: IOException) { emptyList() }
        for (line in lines) {
            val f = line.split('\t').map(::plain)
            try {
                val id = f[1].toLong()
                when (f[0]) {
                    "J" -> drafts[id] = Draft { Job(id, f[2].toLong(), Mode.valueOf(f[3]), Source.valueOf(f[4]), f[5].toLong(), it) }.also { it.job(emptyList()) }
                    "I" -> drafts.getValue(id).items += Item(f[2].toInt(), f[7], f[3].toLong(), f[4].toLong(), f[5] == "1", f[6])
                    "D" -> { val outcome = Outcome.valueOf(f[3]); later += id to { job -> job.items[f[2].toInt()].let { it.outcome = outcome; it.trashed = f[4].ifEmpty { null } } } }
                    "E" -> { val free = f[3].toLongOrNull(); later += id to { job -> job.finished = true; job.freeAfter = free } }
                    "B" -> later += id to { job -> job.items[f[2].toInt()].restored = true }
                }
            } catch (_: RuntimeException) {
                // Baris yang terpotong karena aplikasi mati di tengah menulis.
            }
        }
        val jobs = drafts.mapValues { (_, draft) -> draft.job(draft.items) }
        for ((id, apply) in later) try { jobs[id]?.let(apply) } catch (_: IndexOutOfBoundsException) {}
        return jobs.values.sortedByDescending { it.id }
    }

    private fun write(lines: List<String>, append: Boolean = true, to: File = file): Boolean = try {
        file.parentFile?.mkdirs()
        FileOutputStream(to, append).use { out ->
            // Baris kosong di depan memisahkan dari baris sebelumnya yang mungkin terpotong.
            out.write(lines.joinToString("\n", prefix = "\n", postfix = "\n").toByteArray())
            out.fd.sync()
        }
        true
    } catch (_: IOException) {
        false
    }

    private fun line(vararg fields: Any?) = fields.joinToString("\t") { safe(it?.toString().orEmpty()) }

    private fun plan(job: Job) = listOf(line("J", job.id, job.time, job.mode, job.source, job.freeBefore)) +
        job.items.map { line("I", job.id, it.n, it.size, it.modified, if (it.folder) 1 else 0, it.group, it.path) }

    private fun done(job: Job, item: Item) = line("D", job.id, item.n, item.outcome, item.trashed)

    /** False bila rencananya tidak bisa ditulis, misalnya karena penyimpanan penuh. */
    fun begin(job: Job): Boolean {
        kept = listOf(job) + kept
        return write(plan(job))
    }

    fun record(job: Job, item: Item, outcome: Outcome, trashed: String? = null) {
        item.outcome = outcome
        item.trashed = trashed
        write(listOf(done(job, item)))
    }

    fun finish(job: Job, time: Long, freeAfter: Long?) {
        job.finished = true
        job.freeAfter = freeAfter
        write(listOf(line("E", job.id, time, freeAfter)))
    }

    fun restored(job: Job, item: Item) {
        item.restored = true
        write(listOf(line("B", job.id, item.n)))
    }

    /** Menulis ulang seluruhnya: dipakai bila ada yang gagal tertulis, dan untuk membuang yang lama. */
    fun rewrite(): Boolean {
        val lines = kept.asReversed().flatMap { job ->
            plan(job) + job.items.filter { it.outcome != null }.map { done(job, it) } +
                (if (job.finished) listOf(line("E", job.id, job.time, job.freeAfter)) else emptyList()) +
                job.items.filter { it.restored }.map { line("B", job.id, it.n) }
        }
        val fresh = File(file.path + ".baru")
        if (!write(lines, append = false, to = fresh)) return false
        return try {
            Files.move(fresh.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (_: IOException) {
            false
        }
    }

    fun forget(before: Long) {
        if (kept.none { it.time < before }) return
        kept = kept.filter { it.time >= before }
        rewrite()
    }

    /** Pekerjaan yang terputus karena aplikasi ditutup sistem: hasilnya dibaca dari keadaan file yang sebenarnya. */
    fun reconcile(disk: Disk, time: Long) {
        for (job in kept.filter { !it.finished }) {
            val folders = HashMap<String, Array<String>>()
            for (item in job.items.filter { it.outcome == null }) {
                if (disk.stat(item.path) != null) {
                    record(job, item, Outcome.STOPPED)
                    continue
                }
                val folder = item.path.substringBeforeLast('/')
                val trashed = if (job.mode == Mode.PERMANENT) null else folders.getOrPut(folder) { disk.list(folder) ?: emptyArray() }.firstOrNull { trashedName(it)?.first == item.name }
                record(job, item, if (job.mode == Mode.PERMANENT || trashed != null) Outcome.DONE else Outcome.MISSING, trashed?.let { "$folder/$it" })
            }
            finish(job, time, null)
        }
    }
}

private fun safe(text: String) = text.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r")

private fun plain(text: String): String {
    if ('\\' !in text) return text
    val out = StringBuilder()
    var at = 0
    while (at < text.length) {
        val c = text[at++]
        if (c != '\\' || at == text.length) out.append(c) else out.append(when (val next = text[at++]) { 't' -> '\t'; 'n' -> '\n'; 'r' -> '\r'; else -> next })
    }
    return out.toString()
}
