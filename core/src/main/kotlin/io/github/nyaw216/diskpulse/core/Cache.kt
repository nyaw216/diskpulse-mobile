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

    /** Ruang kosong yang dipakai sebentar supaya yang ditahan mengecil. Android membatasi satu aplikasi 90% penyimpanan. */
    fun borrow(free: Long): Long = if (sdk < 33) 0 else (free - LEFT).coerceIn(0, total / 100 * 85)

    /** Layak dicoba walaupun ukuran cache-nya tidak diketahui: selama ruangnya dipinjam, yang ditahan berkurang banyak. */
    fun worth(free: Long): Boolean = reserve(free) - reserve(free - borrow(free)) >= 2_000_000_000

    /** `held`: cache yang pernah ternyata tetap ditahan di HP ini, bila lebih banyak dari hitungannya. */
    fun freed(cache: Long, free: Long, held: Long = 0): Long = (cache - maxOf(reserve(free - borrow(free)), held)).coerceAtLeast(0)

    /** Cache yang ternyata ditahan HP ini, atau 0 bila hasilnya sesuai `promised`. `left`: sisa cache sesudahnya, null bila tidak terbaca. */
    fun held(promised: Long?, freed: Long, left: Long?, free: Long): Long = if (freed >= (promised?.let { it / 4 * 3 } ?: 50_000_000)) 0 else left ?: reserve(free)

    private companion object {
        /** Cukup untuk foto atau pesan yang masuk pada saat yang sama. */
        const val LEFT = 1_000_000_000L
    }
}
