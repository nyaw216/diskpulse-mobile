package io.github.nyaw216.diskpulse.core

import org.junit.Assert.assertEquals
import org.junit.Test

class BusyTest {
    private fun on(pkg: String, at: Long, service: String = "s") = Beat(pkg, service, true, at)
    private fun off(pkg: String, at: Long, service: String = "s") = Beat(pkg, service, false, at)
    private fun restart(at: Long) = Beat(null, "", false, at)

    @Test fun `yang belum berhenti masih berjalan`() {
        assertEquals(setOf("musik"), running(listOf(on("musik", 1), on("unduh", 2), off("unduh", 3))))
        assertEquals("urutannya menurut waktu, bukan menurut datangnya", setOf("musik"), running(listOf(off("musik", 1), on("musik", 5), off("musik", 3))))
    }

    @Test fun `satu dari dua layanan berhenti, aplikasinya masih berjalan`() =
        assertEquals(setOf("musik"), running(listOf(on("musik", 1, "putar"), on("musik", 2, "unduh"), off("musik", 3, "unduh"))))

    @Test fun `HP yang dimulai ulang menghentikan semuanya`() =
        assertEquals(setOf("alarm"), running(listOf(on("musik", 1), restart(2), on("alarm", 3))))

    @Test fun `yang membebani saja, dari yang sedang berjalan dan paling lama`() {
        val minute = 60_000L
        val loads = listOf(
            Load("beku", false, 0, 0), Load("sebentar", false, 9 * minute, 19_000_000), Load("lama", false, 200 * minute, 0), Load("jalan", true, minute, 0),
            Load("boros", false, 0, 300_000_000), Load("sibuk", true, 90 * minute, 0),
        )
        assertEquals(listOf("sibuk", "jalan", "lama", "boros"), heavy(loads).map { it.pkg })
    }

    @Test fun `lamanya dihitung sejak awal hari, termasuk yang masih berjalan`() {
        val beats = listOf(Beat("musik", "putar", true, 50), Beat("musik", "putar", false, 130), Beat("peta", "arah", true, 160))
        assertEquals(mapOf("musik" to 30L, "peta" to 40L), served(beats, from = 100, now = 200))
    }

    @Test fun `dua layanan yang bersamaan tidak dihitung dua kali`() {
        val beats = listOf(Beat("a", "x", true, 10), Beat("a", "y", true, 20), Beat("a", "x", false, 30), Beat("a", "y", false, 50))
        assertEquals(mapOf("a" to 40L), served(beats, from = 0, now = 100))
    }

    @Test fun `layanan yang mati bersama HP berhenti dihitung saat itu juga`() {
        val beats = listOf(Beat("a", "x", true, 10), Beat(null, "", false, 25), Beat("a", "x", true, 90))
        assertEquals(mapOf("a" to 25L), served(beats, from = 0, now = 100))
    }

    @Test fun `yang selesai sebelum hari ini tidak disebut`() {
        assertEquals(emptyMap<String, Long>(), served(listOf(Beat("a", "x", true, 10), Beat("a", "x", false, 60)), from = 100, now = 200))
    }

    @Test fun `mulai dua kali tanpa berhenti tetap satu kali jalan`() {
        val beats = listOf(Beat("a", "x", true, 10), Beat("a", "x", true, 40), Beat("a", "x", false, 60))
        assertEquals(mapOf("a" to 50L), served(beats, from = 0, now = 100))
    }
}
