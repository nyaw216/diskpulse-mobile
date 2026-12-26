package io.github.nyaw216.diskpulse.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Angka yang diharapkan dihitung dengan tangan dari rumus di StorageManager milik Android. */
class CacheTest {
    private val gb = 1_000_000_000L

    private fun near(want: Double, got: Long) = assertEquals(want * gb, got.toDouble(), .001 * gb)

    @Test fun `sejak Android 13 yang ditahan mengecil saat ruang kosong menipis`() {
        val phone = CacheRoom(100 * gb, 33)
        near(10.0, phone.reserve(30 * gb))
        near(2.0, phone.reserve(400_000_000))
        near(2.606, phone.reserve(2 * gb))
        near(6.0, phone.reserve(10_262_144_000))  // tepat di tengah antara 0,524 dan 20 GB
    }

    @Test fun `sampai Android 12 yang ditahan tetap, paling banyak 5 GiB`() {
        assertEquals(5_368_709_120, CacheRoom(100 * gb, 31).reserve(gb))
        assertEquals(5_368_709_120, CacheRoom(100 * gb, 31).reserve(90 * gb))
        near(3.2, CacheRoom(32 * gb, 30).reserve(gb))
    }

    @Test fun `meminjam menyisakan 1 GB, dan tidak meminjam bila sudah menipis`() {
        val phone = CacheRoom(100 * gb, 34)
        assertEquals(29 * gb, phone.borrow(30 * gb))
        assertEquals(1_500_000_000, phone.borrow(2_500_000_000))
        assertEquals(0, phone.borrow(900_000_000))
        assertEquals("batas Android untuk satu aplikasi", 85 * gb, phone.borrow(97 * gb))
    }

    @Test fun `di Android 12 meminjam tidak ada gunanya`() = assertEquals(0, CacheRoom(100 * gb, 32).borrow(30 * gb))

    @Test fun `yang dijanjikan adalah cache dikurangi yang tetap ditahan`() {
        near(18.809, CacheRoom(500 * gb, 36).freed(29 * gb, 255 * gb))   // 2% + 8% × (1 − 0,524) / (100 − 0,524)
        near(3.631, CacheRoom(64 * gb, 30).freed(9 * gb, 5 * gb))
        assertEquals(0, CacheRoom(500 * gb, 36).freed(9 * gb, 255 * gb))
        near(0.805, CacheRoom(100 * gb, 36).freed(3 * gb, gb))           // sudah menipis: 3 − (2 + 8 × 0,4757 / 19,4757)
    }

    /** HP berpenyimpanan 16 GB dengan 750 MB cache: dulu tidak ditawarkan apa pun. */
    @Test fun `di HP kecil pinjamannya tetap terasa`() =
        near(.286, CacheRoom(10_411_000_000, 36).freed(750_000_000, 4_570_000_000))   // 0,75 − (0,2082 + 0,8329 × 0,4795 / 1,5617)

    @Test fun `tanpa ukuran cache, hanya layak dicoba bila pinjamannya membuat yang ditahan jauh berkurang`() {
        assertTrue(CacheRoom(500 * gb, 36).worth(255 * gb))        // yang ditahan 50 menjadi 10,2 GB
        assertFalse(CacheRoom(16 * gb, 36).worth(2_600_000_000))   // 1,31 menjadi 0,55 GB
        assertFalse(CacheRoom(128 * gb, 36).worth(5 * gb))         // sudah menipis: 4,4 menjadi 2,8 GB
    }

    @Test fun `yang dicatat ditahan hanya bila hasilnya jauh dari janjinya`() {
        val room = CacheRoom(500 * gb, 36)
        assertEquals("sesuai janji", 0, room.held(promised = 8 * gb, freed = 6 * gb, left = 3 * gb, free = 100 * gb))
        assertEquals("sisanya yang tidak dijanjikan lagi", 9 * gb, room.held(promised = 8 * gb, freed = gb, left = 9 * gb, free = 100 * gb))
        assertEquals("ukurannya tidak terbaca", room.reserve(100 * gb), room.held(promised = null, freed = 0, left = null, free = 100 * gb))
        assertEquals("tanpa janji, sedikit pun sudah cukup", 0, room.held(promised = null, freed = 50_000_000, left = null, free = 100 * gb))
    }

    @Test fun `yang pernah ternyata tidak dilepas tidak dijanjikan lagi`() {
        val room = CacheRoom(512_000_000_000, 36)
        val free = 260_000_000_000
        val model = room.freed(29_000_000_000, free)
        assertEquals(7_000_000_000, room.freed(29_000_000_000, free, held = 22_000_000_000))
        assertEquals("hitungannya sendiri tetap batas atasnya", model, room.freed(29_000_000_000, free, held = 1_000_000_000))
        assertEquals(0, room.freed(21_000_000_000, free, held = 22_000_000_000))
    }
}
