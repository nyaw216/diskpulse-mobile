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
        val job = Job(id, time, Mode.TRASH, Source.FILES, 1, paths.mapIndexed { n, path -> Item(n, path, 10, 20, false, "") })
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
}
