package io.github.nyaw216.diskpulse

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import io.github.nyaw216.diskpulse.core.Disk
import io.github.nyaw216.diskpulse.core.Media
import io.github.nyaw216.diskpulse.core.Stat
import io.github.nyaw216.diskpulse.core.Trash
import io.github.nyaw216.diskpulse.core.Type
import io.github.nyaw216.diskpulse.core.InTrash
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object PhoneDisk : Disk {
    override fun list(path: String): Array<String>? = File(path).list()

    override fun stat(path: String): Stat? = try {
        val s = Os.lstat(path)
        val type = if (OsConstants.S_ISREG(s.st_mode)) Type.FILE else if (OsConstants.S_ISDIR(s.st_mode)) Type.FOLDER else Type.OTHER
        Stat(s.st_size, s.st_mtim.tv_sec * 1000 + s.st_mtim.tv_nsec / 1_000_000, type)
    } catch (_: ErrnoException) {
        null
    }

    override fun delete(path: String): Boolean = File(path).delete()
}

/** Semua penyimpanan sekaligus. Hanya untuk membaca: mengubah lewat sini di Android 11 memindahkan file kartu SD ke memori internal, lalu ditolak. */
private val FILES: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)

/** Sampah milik Android: file ditandai lewat MediaStore, dan bisa untuk semua jenis file selama akses semua file aktif. */
class PhoneTrash(private val context: Context) : Trash {
    private val resolver = context.contentResolver

    private fun <T> row(where: String, value: String, vararg columns: String, read: (android.database.Cursor) -> T): T? {
        val query = Bundle().apply {
            putString("android:query-arg-sql-selection", "$where=?")
            putStringArray("android:query-arg-sql-selection-args", arrayOf(value))
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
        }
        return resolver.query(FILES, columns, query, null)?.use { if (it.moveToFirst()) read(it) else null }
    }

    /** Alamat di penyimpanannya sendiri, yang juga boleh diubah. */
    private fun known(path: String): Uri? = row(MediaStore.MediaColumns.DATA, path, MediaStore.MediaColumns._ID, MediaStore.MediaColumns.VOLUME_NAME) { MediaStore.Files.getContentUri(it.getString(1), it.getLong(0)) }

    /** File yang belum dikenal MediaStore didaftarkan dulu. */
    private fun find(path: String): Uri? = known(path) ?: run {
        val done = CountDownLatch(1)
        MediaScannerConnection.scanFile(context, arrayOf(path), null) { _, _ -> done.countDown() }
        done.await(10, TimeUnit.SECONDS)
        known(path)
    }

    /** Alamat yang boleh dibaca aplikasi lain, hanya untuk file ini. */
    fun uri(path: String): Uri? = try { find(path) } catch (_: RuntimeException) { null }

    private fun mark(path: String, trashed: Boolean): Long? = try {
        find(path)?.takeIf { resolver.update(it, ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, if (trashed) 1 else 0) }, null, null) > 0 }?.let(ContentUris::parseId)
    } catch (_: Exception) {
        // MediaProvider melempar bermacam-macam jenis, tergantung versi dan merek HP. Hasil akhirnya dinilai dari file di disk.
        null
    }

    /** Alamat lama kadang masih terlihat sesaat setelah filenya dipindah. Yang memang ditolak (`id` null) tidak perlu ditunggu. */
    private fun stays(path: String, id: Long?): Boolean {
        repeat(if (id == null) 1 else 6) { if (it > 0) Thread.sleep(50); if (PhoneDisk.stat(path) == null) return false }
        return true
    }

    private fun pathOf(id: Long): String? = row(MediaStore.MediaColumns._ID, id.toString(), MediaStore.MediaColumns.DATA) { it.getString(0) }

    override fun put(path: String): String? {
        val before = PhoneDisk.stat(path) ?: return null
        val id = mark(path, true)
        id?.let(::pathOf)?.takeIf { it != path && PhoneDisk.stat(it) != null }?.let { return it }
        if (stays(path, id)) return null
        return InTrash(PhoneDisk, volumes(context).map { it.root }).find(path, before.size, before.modified)
    }

    override fun back(trashed: String, path: String): String? {
        val id = mark(trashed, false)
        if (stays(trashed, id)) return null
        return if (PhoneDisk.stat(path) != null) path else id?.let(::pathOf)
    }
}

/** Yang dicatat Android tentang tiap foto dan video, menurut alamatnya. */
fun mediaIndex(context: Context): Map<String, Media> {
    val found = HashMap<String, Media>()
    val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.DURATION, MediaStore.MediaColumns.DATE_TAKEN)
    val where = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}, ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO})"
    context.contentResolver.query(FILES, columns, where, null, null)?.use {
        while (it.moveToNext()) {
            val path = it.getString(1) ?: continue
            found[path] = Media(it.getLong(0), it.getLong(2).takeIf { ms -> ms > 0 }, it.getLong(3).takeIf { ms -> ms > 0 })
        }
    }
    return found
}
