package io.github.nyaw216.diskpulse.core

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class ViewTest {
    private val id = Locale.forLanguageTag("in-ID")

    @Test fun `ukuran seperti di Setelan Android`() {
        val cases = mapOf(
            0L to "0 B", 999L to "999 B", 1000L to "1 KB", 999_499L to "999 KB", 999_500L to "1 MB", 1_400_000L to "1,4 MB", 8_388_608L to "8,4 MB", 12_600_000L to "13 MB",
            999_600_000L to "1 GB", 1_234_000_000L to "1,23 GB", 2_400_000_000L to "2,4 GB", 12_340_000_000L to "12,3 GB",
            256_000_000_000L to "256 GB", 1_000_000_000_000L to "1 TB", -5L to "0 B",
        )
        for ((bytes, text) in cases) assertEquals(text.replace(" ", "\u00A0"), size(bytes, id))
        assertEquals("1.23\u00A0GB", size(1_234_000_000L, Locale.ENGLISH))
    }

    @Test fun `durasi`() {
        assertEquals("0:07", duration(7_400))
        assertEquals("12:05", duration(725_000))
        assertEquals("1:02:03", duration(3_723_000))
    }

    @Test fun `satu penyebab, yang pertama cocok`() {
        fun cause(thermal: Int = 0, busy: Int = 0, saver: Boolean = false, days: Int = 1, free: Long = 50_000_000_000, total: Long = 100_000_000_000) = slowCause(thermal, busy, saver, days, free, total)
        assertEquals(Slow.HOT, cause(thermal = 2, busy = 3, saver = true))
        assertEquals(Slow.BUSY, cause(thermal = 1, busy = 1, saver = true, free = 0))
        assertEquals(Slow.SAVER, cause(saver = true, days = 30, free = 0))
        assertEquals(Slow.FULL, cause(free = 4_900_000_000, days = 30))
        assertEquals(Slow.UPTIME, cause(days = 15))
        assertEquals(Slow.FINE, cause(days = 14, free = 5_100_000_000))
        assertEquals("di HP besar, 5 GB sudah cukup", Slow.FINE, cause(free = 5_100_000_000, total = 500_000_000_000))
        assertEquals("ukuran tidak terbaca bukan berarti penuh", Slow.FINE, cause(free = 0, total = 0))
    }

    @Test fun `memilih semua kembaran menyisakan salinan utama`() {
        val folder = Folder(ROOT, null)
        fun file(name: String) = FileRec(folder, name, 1, 0)
        val twins = listOf(Entry(file("a"), keep = true), Entry(file("b")), Entry(file("c")))
        assertEquals(setOf("$ROOT/b", "$ROOT/c", "$ROOT/z"), spare(listOf(twins), setOf("$ROOT/a", "$ROOT/b", "$ROOT/c", "$ROOT/z")))
        assertEquals(setOf("$ROOT/a", "$ROOT/b"), spare(listOf(twins), setOf("$ROOT/a", "$ROOT/b")))
    }

    @Test fun `setelah diperiksa ulang, kembaran yang hilang atau berubah tidak lagi dianggap salinan`() {
        val before = Tree().run { listOf(file("A/x.jpg", 5), file("B/x.jpg", 5), file("C/x.jpg", 5), file("D/y.jpg", 7), file("E/y.jpg", 7)) }
        val groups = listOf(before.take(3).map { Entry(it, keep = it === before[0]) }, before.drop(3).map(::Entry))
        val now = Tree().run { listOf(file("A/x.jpg", 5), file("B/x.jpg", 5), file("C/x.jpg", 5, modified = 9), file("D/y.jpg", 7)) }
        val left = stillTwins(groups, now)
        assertEquals("C berubah, dan y tinggal satu", listOf(listOf("A/x.jpg", "B/x.jpg")), left.map { group -> group.map { it.at } })
        assertEquals(emptyList<Group>(), stillTwins(groups, emptyList()))
    }

    @Test fun `file pribadi tidak dihitung lagi sebagai data milik Media Storage`() {
        assertEquals(47_000_000L, withoutShared(1_720_000_000, 1_673_000_000))  // Android 11 menghitung semua file bersama
        assertEquals(0L, withoutShared(1_600_000_000, 1_673_000_000))           // file berlubang terhitung lebih kecil
        assertEquals(10_880_000L, withoutShared(10_880_000, 1_673_000_000))     // Android 17 sudah memisahkannya
        assertEquals(10_880_000L, withoutShared(10_880_000, 0))
    }
}
