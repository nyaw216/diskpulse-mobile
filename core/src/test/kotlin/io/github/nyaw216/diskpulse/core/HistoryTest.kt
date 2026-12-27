package io.github.nyaw216.diskpulse.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HistoryTest {
    @get:Rule val temp = TemporaryFolder()
    private val log: File by lazy { File(temp.root, "history.txt") }

    private fun History.add(id: Long, time: Long, vararg paths: String): Job {
        val job = Job(id, time, Mode.TRASH, Page.FILES, 1, paths.mapIndexed { n, path -> Item(n, path, 10, 20, false, "") })
        assertTrue(begin(job))
        job.items.forEach { record(job, it, Outcome.DONE, "${it.path}.t") }
        finish(job, time + 1, 2)
        return job
    }

    @Test fun `nama aneh tersimpan utuh`() {
        val odd = "$ROOT/Bu 'Tini' \\ \t tab \n baris 📷 ‎.jpg"
        History(log).add(1, 100, odd)
        val item = History(log).jobs.single().items.single()
        assertEquals(odd, item.path)
        assertEquals("$odd.t", item.trashed)
    }

    @Test fun `baris terakhir yang terpotong tidak merusak sisanya`() {
        History(log).add(1, 100, "$ROOT/a")
        log.appendText("J\t2\t30")
        History(log).add(3, 300, "$ROOT/c")
        assertEquals(listOf(3L, 1L), History(log).jobs.map { it.id })
        assertEquals("$ROOT/c", History(log).jobs.first().items.single().path)
    }

    @Test fun `yang lama dibuang, yang masih bisa dikembalikan tetap ada`() {
        val day = 86_400_000L
        History(log).run { add(1, 0, "$ROOT/lama"); add(2, 100 * day, "$ROOT/baru") }
        History(log).forget(before = 60 * day)
        assertEquals(listOf(2L), History(log).jobs.map { it.id })
    }

    @Test fun `yang dihapus tetapi ruangnya belum kembali disebut`() {
        val mb = 1_000_000L
        fun late(after: Long?, mode: Mode = Mode.PERMANENT) = Job(1, 1, mode, Page.FILES, 1_000 * mb, listOf(Item(0, "$ROOT/a.mp4", 940 * mb, 1, false, "").also { it.outcome = Outcome.DONE })).also { it.freeAfter = after }.late
        assertEquals("masih dibuka aplikasi lain", 914 * mb, late(1_026 * mb))
        assertEquals("aplikasi lain malah menulis", 940 * mb, late(900 * mb))
        assertEquals("selisih kecil", 0, late(1_900 * mb))
        assertEquals("tidak sempat diukur", 0, late(null))
        assertEquals("di Sampah memang belum lega", 0, late(1_000 * mb, Mode.TRASH))
    }

    @Test
    fun `ruang yang bertambah sendiri tidak diakui sebagai hasil menghapus file`() {
        // Terukur di HP: 3.007 file kecil, 56 MB, tetapi ruang kosongnya bertambah 75 MB.
        assertEquals(56_000_000, freedBy(removed = 56_000_000, measured = 75_000_000))
        // Hanya folder kosong yang dihapus.
        assertEquals(0, freedBy(removed = 0, measured = 5_000_000))
        // Selisih kecil: aplikasi lain selalu menulis sesuatu.
        assertEquals(56_000_000, freedBy(removed = 56_000_000, measured = 55_000_000))
        // Jauh di bawahnya berarti ruangnya memang belum kembali.
        assertEquals(10_000_000, freedBy(removed = 56_000_000, measured = 10_000_000))
        assertEquals(0, freedBy(removed = 1_500_000, measured = 0))
        // Cache tidak punya daftar file, jadi diukur sendiri. Kelebihan dari filenya tidak ikut masuk ke sana.
        assertEquals(1_806_000_000, freedBy(removed = 16_000_000, measured = 1_810_000_000, cache = 1_790_000_000))
        assertEquals(1_790_000_000, freedBy(removed = 0, measured = 1_790_000_000, cache = 1_790_000_000))
    }
}
