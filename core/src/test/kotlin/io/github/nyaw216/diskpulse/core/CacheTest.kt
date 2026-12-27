package io.github.nyaw216.diskpulse.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Angka yang diharapkan dihitung dengan tangan dari rumus di StorageManager milik Android. */
class CacheTest {
    private val gb = 1_000_000_000L

    private fun near(want: Double, got: Long) = assertEquals(want * gb, got.toDouble(), .002 * gb)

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

    /** Pinjamannya ikut dihitung sebagai cache, jadi sebesar yang ditahan sudah cukup, ditambah 64 MB cadangan. */
    @Test fun `pinjamannya sebesar yang ditahan Android setelah ruangnya terpakai`() {
        near(10.064, CacheRoom(100 * gb, 34).loan(30 * gb))
        near(2.785, CacheRoom(100 * gb, 34).loan(5 * gb))   // L = 2 + 8 × (5 − L − 0,5243) / 19,4757
        near(5.433, CacheRoom(100 * gb, 31).loan(30 * gb))
    }

    /** 500 MiB di HP besar, 5% di HP kecil, ditambah 100 MB. */
    @Test fun `pinjamannya selalu menyisakan ruang di atas batas hampir penuh milik Android`() {
        val phone = CacheRoom(100 * gb, 34)
        assertEquals(1_875_712_000, phone.loan(2_500_000_000))
        assertEquals(0, phone.loan(600_000_000))
        assertEquals(100_000_000, CacheRoom(6 * gb, 30).loan(500_000_000))
    }

    /** Find X9 berisi 487,8 GB: ColorOS memperingatkan di bawah 10.000 MiB dan menyebutnya penuh di bawah 1.500 MiB. */
    @Test fun `di ColorOS pinjamannya tidak pernah membuat HP-nya disebut penuh`() =
        assertEquals(9_327_136_000, CacheRoom(487_837_368_320, 36, oplus = true).loan(11 * gb))  // 11.000 − 1.572,864 − 100

    @Test fun `ketahuan kapan pinjamannya bisa memunculkan peringatan hampir penuh`() {
        val phone = CacheRoom(487_837_368_320, 36, oplus = true)
        assertEquals("ruangnya lega", false, phone.alarms(303 * gb))
        assertEquals("pinjam 14,04 GB, sisa 10,96 GB", false, phone.alarms(25 * gb))
        assertEquals("pinjam 13,75 GB, sisa 10,25 GB", true, phone.alarms(24 * gb))
        assertEquals("peringatannya memang sudah ada", false, phone.alarms(10 * gb))
        assertEquals("batas Android biasa selalu dihindari", false, CacheRoom(487_837_368_320, 36).alarms(24 * gb))
    }

    /** Tiap permintaan menyisakan 32 MB. */
    @Test fun `semua cache lega walaupun jauh di bawah yang ditahan Android`() {
        near(6.089, CacheRoom(487_837_368_320, 37).freed(6_121_000_000, 303 * gb))   // terukur di Find X9: tanpa pinjaman 0
        near(2.489, CacheRoom(10_411_000_000, 37).freed(2_521_000_000, 3_620_000_000))
        near(8.968, CacheRoom(64 * gb, 30).freed(9 * gb, 10 * gb))
    }

    /** 2 GB kosong hanya memberi pinjaman 1,38 GB. Putaran pertama melepas 3,74 GB, lalu pinjaman keduanya sudah cukup. */
    @Test fun `di HP hampir penuh tiap putaran memberi ruang untuk pinjaman berikutnya`() = near(4.968, CacheRoom(128 * gb, 34).freed(5 * gb, 2 * gb))

    /** Android 11, penyimpanan 6,2 GB, tersisa 806 MB. Yang ditahan tetap 623 MB, jadi pinjaman pertamanya (395 MB) belum cukup. */
    @Test fun `di HP kecil yang hampir penuh pun semua cache lega`() = near(.805, CacheRoom(6_228_115_456, 30).freed(837_000_000, 806_000_000))

    @Test fun `terlalu penuh untuk meminjam, jadi tidak dijanjikan apa pun`() {
        assertEquals(0, CacheRoom(128 * gb, 34).freed(1_200_000_000, 2 * gb))        // yang ditahan 1,23 GB
        near(1.225, CacheRoom(128 * gb, 34).stays(2 * gb))                            // 2,56 + 10,24 × 0,1 / 25,0757 − 1,3757
        assertEquals(0, CacheRoom(128 * gb, 34).stays(20 * gb))
    }

    /** Android 17 berisi 487,8 GB, 254,3 GB kosong selagi 48,9 GB dipinjam: yang boleh dilepas 6.286 MB, yang ditahan 48.783,7 MB termasuk pinjamannya. */
    @Test fun `ukuran cache dihitung dari ruang yang bisa disediakan Android`() {
        val phone = CacheRoom(487_837_368_320, 37)
        near(6.1697, phone.cache(allocatable = 254_312_000_000 + 6_286_000_000 - 524_288_000, free = 254_312_000_000, lent = 48_900_000_000)!!)
        assertEquals("tanpa pinjaman semuanya masuk jatah yang ditahan, jadi ukurannya tidak ketahuan", null, phone.cache(allocatable = 303_212_000_000 - 524_288_000, free = 303_212_000_000))
        assertEquals("Android tidak menjawab", null, phone.cache(allocatable = 0, free = 303_212_000_000))
    }

    @Test fun `yang terakhir kali tersisa tidak dijanjikan lagi`() {
        val phone = CacheRoom(512 * gb, 36)
        near(2.916, phone.freed(3 * gb, 260 * gb, held = 84_000_000))
        assertEquals(0, phone.freed(80_000_000, 260 * gb, held = 84_000_000))
    }

    @Test fun `sisanya dicatat hanya bila memang tidak bisa dilepas`() {
        val room = CacheRoom(500 * gb, 36)
        assertEquals("sisa kecil setelah semuanya dilepas", 84_000_000, room.held(promised = 6 * gb, freed = 6 * gb, left = 84_000_000, tight = false))
        assertEquals("terukur di Find X9: ditekan sekali lagi pun tidak lega", 346_000_000, room.held(promised = 1_710_000_000, freed = 1_810_000_000, left = 346_000_000, tight = false))
        assertEquals("HP ini menahan jauh lebih banyak dari hitungannya", 5 * gb, room.held(promised = 6 * gb, freed = gb, left = 5 * gb, tight = false))
        assertEquals("begitu juga saat ruangnya kurang", 3 * gb, room.held(promised = 2 * gb, freed = 100_000_000, left = 3 * gb, tight = true))
        assertEquals("ruangnya kurang untuk meminjam, lain kali bisa", 0, room.held(promised = 2 * gb, freed = 2 * gb, left = 3 * gb, tight = true))
        assertEquals("ukurannya tidak terbaca, tetapi ada hasilnya", 0, room.held(promised = null, freed = 50_000_000, left = null, tight = false))
        assertTrue("ukurannya tidak terbaca dan tidak ada hasilnya", room.held(promised = null, freed = 0, left = null, tight = false) > 0)
    }
}
