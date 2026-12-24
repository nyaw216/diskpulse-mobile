package io.github.nyaw216.diskpulse.core

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test fun `kotak peta mengisi seluruh bidang tanpa tumpang tindih`() {
        val cells = squarify(listOf(6L, 6, 4, 3, 2, 2, 1, 0), 600f, 400f) { it }
        assertEquals(7, cells.size)
        assertEquals(240_000f, cells.map { it.w * it.h }.sum(), 1f)
        for (cell in cells) assertEquals(cell.of * 10_000f, cell.w * cell.h, 1f)
        for (a in cells) for (b in cells) if (a !== b) {
            val overlap = minOf(a.x + a.w, b.x + b.w) - maxOf(a.x, b.x) > .01f && minOf(a.y + a.h, b.y + b.h) - maxOf(a.y, b.y) > .01f
            assertTrue("$a menimpa $b", !overlap)
        }
        // Contoh dari makalah aslinya: kotak pertama 300×200.
        assertEquals(300f, cells[0].w, .01f)
        assertEquals(200f, cells[0].h, .01f)
        assertEquals(emptyList<Cell<Long>>(), squarify(emptyList<Long>(), 600f, 400f) { it })
    }

    @Test fun `satu penyebab, yang pertama cocok`() {
        fun cause(free: Long = 50, thermal: Int = 0, saver: Boolean = false, days: Int = 1, unused: Long = 0) = slowCause(free, 100, thermal, saver, days, unused)
        assertEquals(Slow.FULL, cause(free = 9, thermal = 4, saver = true))
        assertEquals(Slow.HOT, cause(thermal = 2, saver = true))
        assertEquals(Slow.SAVER, cause(saver = true, days = 30))
        assertEquals(Slow.UPTIME, cause(days = 15, unused = 9_000_000_000))
        assertEquals(Slow.UNUSED_APPS, cause(unused = 2_000_000_000))
        assertEquals(Slow.FINE, cause(free = 10, thermal = 1, days = 14, unused = 900_000_000))
        assertEquals("ukuran tidak terbaca bukan berarti penuh", Slow.FINE, slowCause(0, 0, 0, false, 0, 0))
    }

    @Test fun `memilih semua kembaran menyisakan salinan utama`() {
        val folder = Folder(ROOT, null)
        fun file(name: String) = FileRec(folder, name, 1, 0)
        val twins = listOf(Entry(file("a"), keep = true), Entry(file("b")), Entry(file("c")))
        assertEquals(setOf("$ROOT/b", "$ROOT/c", "$ROOT/z"), spare(listOf(twins), setOf("$ROOT/a", "$ROOT/b", "$ROOT/c", "$ROOT/z")))
        assertEquals(setOf("$ROOT/a", "$ROOT/b"), spare(listOf(twins), setOf("$ROOT/a", "$ROOT/b")))
    }

    @Test fun `file pribadi tidak dihitung lagi sebagai data milik Media Storage`() {
        assertEquals(47_000_000L, withoutShared(1_720_000_000, 1_673_000_000))  // Android 11 menghitung semua file bersama
        assertEquals(0L, withoutShared(1_600_000_000, 1_673_000_000))           // file berlubang terhitung lebih kecil
        assertEquals(10_880_000L, withoutShared(10_880_000, 1_673_000_000))     // Android 17 sudah memisahkannya
        assertEquals(10_880_000L, withoutShared(10_880_000, 0))
    }
}
