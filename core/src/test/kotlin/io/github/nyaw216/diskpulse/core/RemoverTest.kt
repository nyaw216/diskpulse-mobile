package io.github.nyaw216.diskpulse.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RemoverTest {
    @get:Rule val temp = TemporaryFolder()
    private val disk = FakeDisk(ROOT)
    private val trash = FakeTrash(disk)
    private val log: File by lazy { File(temp.root, "history.txt") }
    private val history by lazy { History(log) }
    private var free = 1000L
    private val remover by lazy { Remover(disk, trash, history, free = { free }, clock = { 5000 }) }
    private val guard = Guard(listOf(ROOT))

    private fun target(path: String, size: Long = 1000, modified: Long = 0, automatic: Boolean = false, twins: List<String> = emptyList()) = Target("$ROOT/$path", size, modified, automatic = automatic, twins = twins)
    private fun outcomes(job: Job) = job.items.map { it.outcome }

    @Test fun `file masuk Sampah lalu kembali persis ke tempat semula`() {
        disk.file("$ROOT/DCIM/a.mp4", 700, 42)
        val job = remover.run(guard, Mode.TRASH, Source.FILES, listOf(target("DCIM/a.mp4", 700, 42)))
        assertEquals(listOf(Outcome.DONE), outcomes(job))
        assertEquals(700, job.removed)
        assertNull(disk.stat("$ROOT/DCIM/a.mp4"))
        assertTrue(remover.restore(job, job.items.single()) is Restored.Back)
        assertEquals(42, disk.stat("$ROOT/DCIM/a.mp4")!!.modified)
        assertTrue(History(log).jobs.single().items.single().restored)
    }

    @Test fun `yang berubah atau hilang sejak dipindai dilewati`() {
        disk.file("$ROOT/a.zip", 999).file("$ROOT/b.zip", 1000, 77)
        val job = remover.run(guard, Mode.PERMANENT, Source.FILES, listOf(target("a.zip"), target("b.zip"), target("c.zip")))
        assertEquals(listOf(Outcome.CHANGED, Outcome.CHANGED, Outcome.MISSING), outcomes(job))
        assertEquals(0, job.removed)
        assertNotNull(disk.stat("$ROOT/a.zip"))
    }

    @Test fun `penjaga diperiksa lagi saat menghapus`() {
        disk.file("$ROOT/DCIM/Camera/a.apk").file("$ROOT/Android/data/x/a")
        val job = remover.run(guard, Mode.PERMANENT, Source.CLEAN, listOf(target("DCIM/Camera/a.apk", automatic = true), target("Android/data/x/a")))
        assertEquals(listOf(Outcome.REFUSED, Outcome.REFUSED), outcomes(job))
        assertNotNull(disk.stat("$ROOT/DCIM/Camera/a.apk"))
    }

    @Test fun `satu salinan selalu tinggal walaupun semuanya diminta`() {
        val a = "$ROOT/A/x.jpg"
        val b = "$ROOT/B/x.jpg"
        disk.file(a).file(b)
        val job = remover.run(guard, Mode.PERMANENT, Source.FILES, listOf(target("A/x.jpg", twins = listOf(b)), target("B/x.jpg", twins = listOf(a))))
        assertEquals(listOf(Outcome.DONE, Outcome.LAST_COPY), outcomes(job))
        assertNotNull(disk.stat(b))
    }

    @Test fun `folder dihapus setelah kosong, dan file baru di dalamnya selamat`() {
        disk.file("$ROOT/X/Y/a").file("$ROOT/X/baru")
        val job = remover.run(guard, Mode.PERMANENT, Source.DISK, listOf(target("X/Y/a"), Target("$ROOT/X/Y", 0, 0, folder = true), Target("$ROOT/X", 0, 0, folder = true)))
        assertEquals(listOf(Outcome.DONE, Outcome.DONE, Outcome.CHANGED), outcomes(job))
        assertNotNull(disk.stat("$ROOT/X/baru"))
        assertNull(disk.stat("$ROOT/X/Y"))
    }

    @Test fun `dihentikan di tengah dilaporkan apa adanya`() {
        disk.file("$ROOT/a").file("$ROOT/b").file("$ROOT/c")
        var seen = 0
        val job = remover.run(guard, Mode.PERMANENT, Source.FILES, listOf(target("a"), target("b"), target("c")), cancelled = { seen >= 1 }) { done, _ -> seen = done }
        assertEquals(listOf(Outcome.DONE, Outcome.STOPPED, Outcome.STOPPED), outcomes(job))
        assertEquals(1000, job.removed)
    }

    @Test fun `gagal menghapus tidak dihitung berhasil`() {
        disk.file("$ROOT/a").file("$ROOT/b")
        disk.stuck += "$ROOT/a"
        trash.refuses += "$ROOT/b"
        assertEquals(listOf(Outcome.FAILED), outcomes(remover.run(guard, Mode.PERMANENT, Source.FILES, listOf(target("a")))))
        assertEquals(listOf(Outcome.FAILED), outcomes(remover.run(guard, Mode.TRASH, Source.FILES, listOf(target("b")))))
    }

    @Test fun `riwayat ditulis sebelum file pertama disentuh`() {
        disk.file("$ROOT/a")
        val spy = object : Trash {
            override fun put(path: String): String? {
                val before = History(log).jobs.single()
                assertEquals("$ROOT/a", before.items.single().path)
                assertNull(before.items.single().outcome)
                return trash.put(path)
            }
            override fun back(trashed: String, path: String) = trash.back(trashed, path)
        }
        val job = Remover(disk, spy, history, { free }, { 5000 }).run(guard, Mode.TRASH, Source.FILES, listOf(target("a")))
        assertEquals(listOf(Outcome.DONE), outcomes(job))
    }

    @Test fun `riwayat tidak bisa ditulis - Sampah ditolak, hapus permanen tetap jalan`() {
        disk.file("$ROOT/a").file("$ROOT/b")
        val blocked = History(File(temp.newFile("bukan-folder"), "history.txt"))
        val stuck = Remover(disk, trash, blocked, { free }, { 5000 })
        assertEquals(listOf(Outcome.NO_HISTORY), outcomes(stuck.run(guard, Mode.TRASH, Source.FILES, listOf(target("a")))))
        assertNotNull(disk.stat("$ROOT/a"))
        assertEquals(listOf(Outcome.DONE), outcomes(stuck.run(guard, Mode.PERMANENT, Source.FILES, listOf(target("b")))))
    }

    @Test fun `aplikasi mati di tengah jalan - laporannya mengikuti keadaan sebenarnya`() {
        disk.file("$ROOT/a").file("$ROOT/b").file("$ROOT/c")
        val dying = object : Trash {
            override fun put(path: String): String? { trash.put(path); if (path.endsWith("b")) error("mati"); return "$ROOT/.trashed-1800000000-a" }
            override fun back(trashed: String, path: String) = null
        }
        try { Remover(disk, dying, history, { free }, { 5000 }).run(guard, Mode.TRASH, Source.FILES, listOf(target("a"), target("b"), target("c"))) } catch (_: IllegalStateException) {}
        val again = History(log)
        assertFalse(again.jobs.single().finished)
        again.reconcile(disk, 9000)
        val job = History(log).jobs.single()
        assertTrue(job.finished)
        assertEquals(listOf(Outcome.DONE, Outcome.DONE, Outcome.STOPPED), outcomes(job))
        assertEquals("$ROOT/.trashed-1800000000-b", job.items[1].trashed)
    }

    @Test fun `ruang sebelum dan sesudah diukur`() {
        disk.file("$ROOT/a")
        val measuring = Remover(disk, trash, history, free = { if (disk.stat("$ROOT/a") == null) 2000 else 1000 }, clock = { 5000 })
        val job = measuring.run(guard, Mode.PERMANENT, Source.FILES, listOf(target("a")))
        assertEquals(1000, job.freeBefore)
        assertEquals(2000L, job.freeAfter)
    }

    @Test fun `mengembalikan tidak menimpa file yang sudah ada`() {
        disk.file("$ROOT/a", 1000)
        val job = remover.run(guard, Mode.TRASH, Source.FILES, listOf(target("a")))
        disk.file("$ROOT/a", 5)
        assertEquals(Restored.Occupied, remover.restore(job, job.items.single()))
        assertEquals(5, disk.stat("$ROOT/a")!!.size)
        disk.entries.remove("$ROOT/a")
        disk.entries.remove("$ROOT/.trashed-1800000000-a")
        assertEquals(Restored.Gone, remover.restore(job, job.items.single()))
    }
}
