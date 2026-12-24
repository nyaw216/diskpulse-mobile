package io.github.nyaw216.diskpulse.core

import java.time.LocalDateTime
import java.time.ZoneId

val JAKARTA: ZoneId = ZoneId.of("Asia/Jakarta")

fun millis(local: String, zone: ZoneId = JAKARTA): Long = LocalDateTime.parse(local).atZone(zone).toInstant().toEpochMilli()

/** Pembuat Library di memori. `path` relatif terhadap penyimpanan ke-`storage`: 0 internal, 1 kartu SD. */
class Tree {
    val roots = listOf(Folder("/storage/emulated/0", null), Folder("/storage/1A2B-3C4D", null))
    private val files = ArrayList<FileRec>()
    private val media = HashMap<String, Media>()

    private fun folder(path: String, storage: Int): Folder = path.split('/').filter { it.isNotEmpty() }.fold(roots[storage]) { parent, name ->
        parent.folders.find { it.name == name } ?: Folder(name, parent).also { parent.folders += it }
    }

    fun file(
        path: String,
        size: Long = 2_000_000,
        storage: Int = 0,
        modified: Long = 0,
        durationMs: Long? = null,
        taken: Long? = null,
    ): FileRec {
        val folder = folder(path.substringBeforeLast('/', ""), storage)
        val file = FileRec(folder, path.substringAfterLast('/'), size, modified)
        folder.files += file
        files += file
        if (durationMs != null || taken != null) media[file.path] = Media(files.size.toLong(), durationMs, taken)
        return file
    }

    fun library(now: Long = millis("2026-12-25T12:00:00"), zone: ZoneId = JAKARTA) = Library(roots, files, media, now, zone)
}

/** Alamat relatif, supaya hasil yang diharapkan bisa ditulis sebagai literal. */
val Entry.at: String get() = (if (file.folder.relative.isEmpty()) "" else file.folder.relative + "/") + file.name

fun Group.ticked(): Set<String> = filter { it.suggested }.map { it.at }.toSet()

@JvmName("tickedAll")
fun List<Group>.ticked(): Set<String> = flatten().ticked()
