package io.github.nyaw216.diskpulse

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import io.github.nyaw216.diskpulse.core.CacheRoom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileDescriptor
import java.io.IOException

/** Selisih kecil yang tidak diminta, supaya permintaannya tidak gagal hanya karena aplikasi lain sedang menulis. */
private const val SLACK = 32_000_000L

/** Di bawah ini pinjamannya langsung dikembalikan, supaya foto atau pesan yang masuk tetap muat. */
private const val ENOUGH = 700_000_000L

/** Di bawah ini dianggap sudah bersih: cache memang terus terisi sedikit-sedikit. */
private const val LITTLE = 50_000_000L

/**
 * Cache semua aplikasi, dilepas oleh Android sendiri. Bila sebuah aplikasi meminta ruang, Android menghapus cache sampai cukup,
 * jadi tidak perlu izin tambahan dan tidak ada folder aplikasi lain yang disentuh dari sini.
 */
class CacheRelease(private val app: Context, private val prefs: Prefs) {
    private val storage = app.getSystemService(StorageManager::class.java)
    private val room = CacheRoom(Environment.getDataDirectory().totalSpace, Build.VERSION.SDK_INT)

    /** Ruang yang sedang dipinjam. Hanya disentuh dari `run`. */
    private var loan: FileDescriptor? = null

    private fun free() = app.filesDir.usableSpace
    private fun allocatable() = try { storage.getAllocatableBytes(StorageManager.UUID_DEFAULT) } catch (_: IOException) { 0 }

    /** Cache semua aplikasi. Tanpa akses penggunaan, dihitung balik dari ruang yang menurut Android bisa disediakan, atau null bila tidak ketahuan. */
    private fun cached(apps: List<AppInfo>, sizes: Boolean, free: Long): Long? {
        if (sizes) return apps.sumOf { it.size?.cache ?: 0 }
        val spare = allocatable().let { if (it > 0) it - free + room.low else 0 }
        return if (spare > 0) spare + room.reserve(free) else null
    }

    /** Yang lega sekali tekan. Null bila belum bisa diperkirakan, karena ukuran cache-nya tidak terbaca. */
    fun expected(apps: List<AppInfo>, sizes: Boolean): Long? {
        val free = free()
        // Sebulan kemudian dicoba lagi, karena pembaruan sistem bisa mengubahnya.
        val held = if (System.currentTimeMillis() - prefs.cacheCleared < 30 * DAY) prefs.cacheHeld else 0
        val cache = cached(apps, sizes, free)
        // Ukurannya tidak ketahuan: hanya ditawarkan bila hasilnya mungkin terasa, dan belum pernah ternyata nihil di HP ini.
        if (cache == null && Build.VERSION.SDK_INT >= 33 && (held > 0 || !room.worth(free))) return 0
        val released = cache?.let { room.freed(it, free, held) - SLACK }
        // Sampai Android 12 jendela pembersihan milik Android bisa melepas lebih banyak.
        val shared = if (Build.VERSION.SDK_INT >= 33) 0 else if (sizes && Build.VERSION.SDK_INT >= 31) apps.sumOf { it.size?.sharedCache ?: 0 } else null
        val most = maxOf(released ?: return null, shared ?: if (released > LITTLE) 0 else return null)
        return if (most < LITTLE) 0 else most
    }

    /** Bila HP ini menahan jauh lebih banyak dari perhitungan, jumlah yang ditahannya tidak dijanjikan lagi. */
    fun learn(promised: Long?, freed: Long, apps: List<AppInfo>, sizes: Boolean) {
        val free = free()
        prefs.cacheHeld = room.held(promised, freed, cached(apps, sizes, free), free)
    }

    /** Meminta semuanya dilepas. `progress` menerima yang sudah lega, `stay` false bila pengguna berhenti atau pergi. Hasilnya diukur dari ruang kosong, bukan diperkirakan. */
    suspend fun run(stay: () -> Boolean, progress: (Long) -> Unit): Long = withContext(Dispatchers.IO) {
        val before = free()
        try {
            val borrowed = borrow(room.borrow(before), stay)
            val start = free()
            if (stay()) {
                // Sekali diminta, Android menghapus sampai selesai. Yang berhenti hanya menunggunya, jadi permintaannya berjalan sendiri.
                val request = CoroutineScope(Dispatchers.IO).launch {
                    try {
                        storage.allocateBytes(StorageManager.UUID_DEFAULT, (allocatable() - SLACK).coerceAtLeast(0))
                    } catch (_: IOException) {
                        // Sebagian tetap sudah dilepas. Yang dipercaya hanya ruang kosongnya.
                    }
                }
                while (request.isActive && stay()) {
                    delay(120)
                    val now = free()
                    // Setelah pinjamannya kembali, selisihnya bukan lagi cache.
                    if ((loan != null) == borrowed) progress((now - start).coerceAtLeast(0))
                    if (now < ENOUGH) giveBack()
                }
            }
        } finally {
            giveBack()
        }
        (free() - before).coerceAtLeast(0)
    }

    /** Selama ruang kosongnya terpakai, cache yang ditahan Android mengecil. Tanpa nama, ruangnya kembali sendiri walaupun aplikasinya mati. */
    private fun borrow(bytes: Long, stay: () -> Boolean): Boolean {
        if (bytes <= 0) return false
        val file = File(app.noBackupFilesDir, "loan")
        try {
            val held = Os.open(file.path, OsConstants.O_CREAT or OsConstants.O_RDWR, 384)
            loan = held
            Os.remove(file.path)
            // Sepotong demi sepotong: di HP besar bisa beberapa detik, dan aplikasi lain mungkin sedang menulis.
            var at = 0L
            while (at < bytes && stay() && free() > ENOUGH) {
                val part = minOf(4_000_000_000, bytes - at)
                Os.posix_fallocate(held, at, part)
                at += part
            }
            if (at >= bytes) return true
        } catch (_: ErrnoException) {
        }
        giveBack()
        return false
    }

    private fun giveBack() {
        try { loan?.let(Os::close) } catch (_: ErrnoException) {}
        loan = null
    }
}
