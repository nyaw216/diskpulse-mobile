package io.github.nyaw216.diskpulse.core

import kotlin.math.min

/**
 * Cache aplikasi lain yang mau dilepas Android bila sebuah aplikasi meminta ruang. Sebagian selalu ditahan supaya aplikasi
 * tidak lambat, dan sejak Android 13 yang ditahan mengecil saat ruang kosong menipis (StorageManager.computeStorageCacheBytes).
 */
class CacheRoom(private val total: Long, private val sdk: Int) {
    /** Batas "hampir penuh" milik Android. */
    val low: Long = min(total / 20, 500L * 1024 * 1024)

    fun reserve(free: Long): Long {
        if (sdk < 33) return min(total / 10, 5L * 1024 * 1024 * 1024)
        val (most, least) = total / 10 to total / 50
        val high = total / 5
        return when {
            free > high -> most
            free < low -> least
            else -> least + ((most - least).toDouble() * (free - low) / (high - low)).toLong()
        }
    }

    /**
     * Ruang yang dipinjam sebentar di folder cache sendiri. Android ikut menghitungnya sebagai cache, jadi pinjaman sebesar yang
     * ditahan membuat semua cache aplikasi lain boleh dilepas. Ruang kosong yang terpakai juga mengecilkan yang ditahan itu.
     */
    fun loan(free: Long): Long {
        var short = 0L
        var enough = reserve(free)
        while (enough - short > 1_000_000) {
            val half = (short + enough) / 2
            if (half < reserve(free - half)) short = half else enough = half
        }
        return min(enough + SPARE, free - low - LEFT).coerceAtLeast(0)
    }

    /** Cache semua aplikasi, dihitung balik dari ruang yang menurut Android bisa disediakan selagi `lent` dipinjam. Null bila semuanya masuk jatah yang ditahan. */
    fun cache(allocatable: Long, free: Long, lent: Long = 0): Long? {
        val spare = allocatable - free + low
        return if (allocatable > 0 && spare > 0) (spare + reserve(free) - lent).coerceAtLeast(0) else null
    }

    /** Yang tetap ditahan walaupun sudah meminjam, karena ruang kosongnya kurang. */
    fun stays(free: Long): Long = loan(free).let { (reserve(free - it) - it).coerceAtLeast(0) }

    /** Cache yang bisa dilepas. Tiap putaran memberi ruang untuk pinjaman berikutnya. `held`: yang terakhir kali ternyata tersisa. */
    fun freed(cache: Long, free: Long, held: Long = 0): Long {
        var left = cache
        repeat(ROUNDS) { left = min(left, stays(free + cache - left) + SLACK) }
        return (cache - maxOf(left, held)).coerceAtLeast(0)
    }

    /** Cache yang tidak bisa dilepas HP ini. 0 bila sisanya hanya karena ruangnya kurang untuk meminjam. `left`: sisa cache, null bila tidak terbaca. */
    fun held(promised: Long?, freed: Long, left: Long?): Long = when {
        left == null -> if (freed >= 50_000_000) 0 else Long.MAX_VALUE
        promised != null && freed >= promised / 4 * 3 && left > maxOf(promised / 10, 300_000_000) -> 0
        else -> left
    }

    companion object {
        const val ROUNDS = 8

        /** Tidak ikut diminta, supaya permintaannya tidak gagal hanya karena aplikasi lain sedang menulis. */
        const val SLACK = 32_000_000L

        /** Di atas batas hampir penuh, supaya foto atau pesan yang masuk pada detik itu tetap muat dan Android tidak memberi peringatan. */
        private const val LEFT = 100_000_000L

        /** Yang ditahan bisa sedikit bertambah selama cache-nya dilepas. */
        private const val SPARE = 64_000_000L
    }
}
