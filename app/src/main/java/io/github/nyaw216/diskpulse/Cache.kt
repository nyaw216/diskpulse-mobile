package io.github.nyaw216.diskpulse

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import io.github.nyaw216.diskpulse.core.CacheRoom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileDescriptor
import java.io.IOException

/** Di bawah ini dianggap sudah bersih: cache memang terus terisi sedikit-sedikit. */
private const val LITTLE = 50_000_000L

/** Ruang yang sedang dipinjam `CacheRelease`. Sebentar lagi kembali, jadi yang menampilkan ruang kosong tetap menghitungnya sebagai kosong. */
object Loan {
    private var file: FileDescriptor? = null
    @get:Synchronized var bytes = 0L
        private set
    val held: Boolean @Synchronized get() = file != null

    /** File-nya tanpa nama, jadi tidak bisa dihapus Android, dan ruangnya kembali sendiri walaupun aplikasinya mati. */
    @Synchronized fun open(path: File) {
        file = Os.open(path.path, OsConstants.O_CREAT or OsConstants.O_RDWR, 384)
        Os.remove(path.path)
    }

    @Synchronized fun add(part: Long) {
        Os.posix_fallocate(file!!, bytes, part)
        bytes += part
    }

    @Synchronized fun giveBack() {
        try { file?.let(Os::close) } catch (_: ErrnoException) {}
        file = null
        bytes = 0
    }

    /** `read` tidak pernah melihat pinjaman yang baru separuh jalan. */
    @Synchronized fun free(read: () -> Long): Long = read() + bytes
}

/**
 * Cache semua aplikasi, dilepas oleh Android sendiri. Bila sebuah aplikasi meminta ruang, Android menghapus cache sampai cukup,
 * jadi tidak perlu izin tambahan dan tidak ada folder aplikasi lain yang disentuh dari sini.
 */
class CacheRelease(private val app: Context, private val prefs: Prefs, private val visible: () -> Boolean) {
    private val storage = app.getSystemService(StorageManager::class.java)
    private val room = CacheRoom(Environment.getDataDirectory().totalSpace, Build.VERSION.SDK_INT, isOplus)

    /** Mengukur dan membersihkan sama-sama meminjam, jadi bergantian. */
    private val lending = Mutex()
    private var measured: Long? = null
    private var measuredAt = 0L

    private fun free() = app.filesDir.usableSpace
    private fun allocatable() = try { storage.getAllocatableBytes(StorageManager.UUID_DEFAULT) } catch (_: IOException) { 0 }

    /** Cache semua aplikasi. Tanpa akses penggunaan, dihitung dari ruang yang menurut Android bisa disediakan selagi sebagian dipinjam sekejap. Null bila tidak ketahuan. */
    private suspend fun cached(apps: List<AppInfo>, sizes: Boolean): Long? {
        if (sizes) return apps.sumOf { it.size?.cache ?: 0 }
        return lending.withLock {
            if (measuredAt > 0 && SystemClock.elapsedRealtime() - measuredAt < 10_000) return@withLock measured
            val free = free()
            val loan = room.loan(free)
            try {
                // Hanya untuk mengukur, jangan sampai HP-nya memperingatkan hampir penuh.
                val lent = if (free - loan < 1_000_000_000 || room.alarms(free) || room.cache(allocatable(), free) != null) 0 else borrow(loan, visible)
                val cache = room.cache(allocatable(), free(), lent)
                // Yang terukur selagi ditinggal tidak dipakai lagi: ruangnya tidak jadi dipinjam.
                if (visible()) { measured = cache; measuredAt = SystemClock.elapsedRealtime() }
                cache
            } finally {
                Loan.giveBack()
            }
        }
    }

    /** Yang lega sekali tekan. Null bila belum bisa diperkirakan, karena ukuran cache-nya tidak terbaca. */
    suspend fun expected(apps: List<AppInfo>, sizes: Boolean): Long? {
        val cache = cached(apps, sizes)
        val free = free()
        // Sebulan kemudian dicoba lagi, karena pembaruan sistem bisa mengubahnya.
        val held = if (System.currentTimeMillis() - prefs.cacheCleared < 30 * DAY) prefs.cacheStays else 0
        if (cache == null) return if (held > 0 || room.stays(free) > 0 && !room.alarms(free)) 0 else null
        return room.freed(cache, free, held).let { if (it < LITTLE) 0 else it }
    }

    /** Selagi dibersihkan, HP-nya bisa sebentar memperingatkan bahwa penyimpanannya hampir penuh. */
    fun alarms() = room.alarms(free())

    /** Yang ternyata tersisa di HP ini tidak dijanjikan lagi. */
    suspend fun learn(promised: Long?, freed: Long, apps: List<AppInfo>, sizes: Boolean) {
        val left = cached(apps, sizes)
        if (left == null && !visible()) return
        // Yang tidak terbaca dan hanya sedikit lega: bila sebelumnya pernah berhasil, berarti memang baru saja dibersihkan.
        val worked = left == null && prefs.cacheCleared > 0 && prefs.cacheStays == 0L
        prefs.cacheStays = if (worked) 0 else room.held(promised, freed, left, tight = room.stays(free()) > 0)
    }

    /** Meminta semuanya dilepas. `progress` menerima yang sudah lega, `stay` false bila pengguna berhenti atau pergi. Hasilnya diukur dari ruang kosong, bukan diperkirakan. */
    suspend fun run(stay: () -> Boolean, progress: (Long) -> Unit): Long = withContext(Dispatchers.IO) { lending.withLock {
        measuredAt = 0
        val before = free()
        for (round in 1..CacheRoom.ROUNDS) {
            val start = free()
            // Hanya di HP yang hampir penuh pinjamannya belum cukup untuk melepas semuanya sekaligus.
            val whole = room.stays(start) == 0L
            release(stay) { progress((start - before + it).coerceAtLeast(0)) }
            if (whole || !stay() || free() - start < 5_000_000) break
        }
        (free() - before).coerceAtLeast(0)
    } }

    private suspend fun release(stay: () -> Boolean, progress: (Long) -> Unit) {
        try {
            val lent = borrow(room.loan(free()), stay)
            val start = free()
            if (!stay()) return
            // Kelebihan pinjamannya tidak ikut diminta. Bila diminta, Android mencari yang lain untuk dihapus.
            val ask = allocatable() - (lent - room.reserve(start)).coerceAtLeast(0) - CacheRoom.SLACK
            // Sekali diminta, Android menghapus sampai selesai. Yang berhenti hanya menunggunya, jadi permintaannya berjalan sendiri.
            val request = CoroutineScope(Dispatchers.IO).launch {
                try {
                    storage.allocateBytes(StorageManager.UUID_DEFAULT, ask.coerceAtLeast(0))
                } catch (_: IOException) {
                    // Sebagian tetap sudah dilepas. Yang dipercaya hanya ruang kosongnya.
                }
            }
            while (request.isActive && stay()) {
                delay(120)
                val now = free()
                // Setelah pinjamannya kembali, selisihnya bukan lagi cache.
                if (Loan.held == (lent > 0)) progress(now - start)
                // Ada aplikasi lain yang sedang menulis banyak: pinjamannya langsung dikembalikan.
                if (now < room.least) Loan.giveBack()
            }
        } finally {
            Loan.giveBack()
        }
    }

    /** Yang terpinjam, atau 0 bila tidak bisa sebanyak itu. */
    private fun borrow(bytes: Long, stay: () -> Boolean): Long {
        if (bytes <= 0) return 0
        try {
            Loan.open(File(app.cacheDir, "loan"))
            // Sepotong demi sepotong: di HP besar bisa beberapa detik, dan aplikasi lain mungkin sedang menulis.
            while (Loan.bytes < bytes && stay() && free() > room.least) Loan.add(minOf(4_000_000_000, bytes - Loan.bytes))
            if (Loan.bytes >= bytes) return bytes
        } catch (_: ErrnoException) {
        }
        Loan.giveBack()
        return 0
    }
}
