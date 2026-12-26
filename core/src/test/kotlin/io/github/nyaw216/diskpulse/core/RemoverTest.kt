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
    private val remover by lazy { Remover(disk, trash, history, listOf(ROOT), free = { free }, clock = { 5000 }) }
    private val guard = Guard(listOf(ROOT))

    private fun target(path: String, size: Long = 1000, modified: Long = 0, automatic: Boolean = false, twins: Map<String, Long> = emptyMap()) = Target("$ROOT/$path", size, modified, automatic = automatic, twins = twins)
    private fun outcomes(job: Job) = job.items.map { it.outcome }

    @Test fun `file masuk Sampah lalu kembali persis ke tempat semula`() {
        disk.file("$ROOT/DCIM/a.mp4", 700, 42)
        val job = remover.run(guard, Mode.TRASH, Page.FILES, listOf(target("DCIM/a.mp4", 700, 42)))
        assertEquals(listOf(Outcome.DONE), outcomes(job))
        assertEquals(700, job.removed)
        assertNull(disk.stat("$ROOT/DCIM/a.mp4"))
        assertTrue(remover.restore(job, job.items.single()) is Restored.Back)
        assertEquals(42, disk.stat("$ROOT/DCIM/a.mp4")!!.modified)
        assertTrue(History(log).jobs.single().items.single().restored)
    }

    @Test fun `yang berubah atau hilang sejak dipindai dilewati`() {
        disk.file("$ROOT/a.zip", 999).file("$ROOT/b.zip", 1000, 77)
        val job = remover.run(guard, Mode.PERMANENT, Page.FILES, listOf(target("a.zip"), target("b.zip"), target("c.zip")))
        assertEquals(listOf(Outcome.CHANGED, Outcome.CHANGED, Outcome.MISSING), outcomes(job))
        assertEquals(0, job.removed)
        assertNotNull(disk.stat("$ROOT/a.zip"))
    }

    @Test fun `penjaga diperiksa lagi saat menghapus`() {
        disk.file("$ROOT/DCIM/Camera/a.apk").file("$ROOT/Android/data/x/a")
        val job = remover.run(guard, Mode.PERMANENT, Page.CLEAN, listOf(target("DCIM/Camera/a.apk", automatic = true), target("Android/data/x/a")))
        assertEquals(listOf(Outcome.REFUSED, Outcome.REFUSED), outcomes(job))
        assertNotNull(disk.stat("$ROOT/DCIM/Camera/a.apk"))
    }

    @Test fun `satu salinan selalu tinggal walaupun semuanya diminta`() {
        val a = "$ROOT/A/x.jpg"
        val b = "$ROOT/B/x.jpg"
        disk.file(a).file(b)
        val job = remover.run(guard, Mode.PERMANENT, Page.FILES, listOf(target("A/x.jpg", twins = mapOf(b to 0L)), target("B/x.jpg", twins = mapOf(a to 0L))))
        assertEquals(listOf(Outcome.DONE, Outcome.LAST_COPY), outcomes(job))
        assertNotNull(disk.stat(b))
    }

    @Test fun `folder dihapus setelah kosong, dan file baru di dalamnya selamat`() {
        disk.file("$ROOT/X/Y/a").file("$ROOT/X/baru")
        val job = remover.run(guard, Mode.PERMANENT, Page.DISK, listOf(target("X/Y/a"), Target("$ROOT/X/Y", 0, 0, folder = true), Target("$ROOT/X", 0, 0, folder = true)))
        assertEquals(listOf(Outcome.DONE, Outcome.DONE, Outcome.CHANGED), outcomes(job))
        assertNotNull(disk.stat("$ROOT/X/baru"))
        assertNull(disk.stat("$ROOT/X/Y"))
    }

    @Test fun `dihentikan di tengah dilaporkan apa adanya`() {
        disk.file("$ROOT/a").file("$ROOT/b").file("$ROOT/c")
        var seen = 0
        val job = remover.run(guard, Mode.PERMANENT, Page.FILES, listOf(target("a"), target("b"), target("c")), cancelled = { seen >= 1 }) { done, _ -> seen = done }
        assertEquals(listOf(Outcome.DONE, Outcome.STOPPED, Outcome.STOPPED), outcomes(job))
        assertEquals(1000, job.removed)
    }

    @Test fun `gagal menghapus tidak dihitung berhasil`() {
        disk.file("$ROOT/a").file("$ROOT/b")
        disk.stuck += "$ROOT/a"
        trash.refuses += "$ROOT/b"
        assertEquals(listOf(Outcome.FAILED), outcomes(remover.run(guard, Mode.PERMANENT, Page.FILES, listOf(target("a")))))
        assertEquals(listOf(Outcome.FAILED), outcomes(remover.run(guard, Mode.TRASH, Page.FILES, listOf(target("b")))))
    }

    @Test fun `yang ternyata sudah pindah dilaporkan pindah dan bisa dikembalikan`() {
        disk.file("$ROOT/DCIM/a.jpg", 700, 42).file("$ROOT/DCIM/b.jpg")
        trash.mumbles += "$ROOT/DCIM/a.jpg"
        var stop = false
        val job = remover.run(guard, Mode.TRASH, Page.FILES, listOf(target("DCIM/a.jpg", 700, 42), target("DCIM/b.jpg")), cancelled = { stop }) { _, _ -> stop = true }
        assertEquals(listOf(Outcome.DONE, Outcome.STOPPED), outcomes(job))
        assertEquals(700, job.removed)
        assertTrue(remover.restore(History(log).jobs.single(), job.items[0]) is Restored.Back)
        assertEquals(42, disk.stat("$ROOT/DCIM/a.jpg")!!.modified)
    }

    @Test fun `salinan yang baru dipindah tidak dihitung masih ada walaupun alamat lamanya masih terlihat`() {
        val paths = listOf("$ROOT/A/x.jpg", "$ROOT/B/x.jpg")
        paths.forEach { disk.file(it) }
        // Android kadang masih menjawab alamat lama sesaat setelah filenya dipindah.
        val moved = HashMap<String, Stat>()
        val late = object : Disk by disk { override fun stat(path: String) = disk.stat(path) ?: moved[path] }
        val noting = object : Trash by trash { override fun put(path: String): String? { moved[path] = disk.stat(path)!!; return trash.put(path) } }
        val job = Remover(late, noting, history, listOf(ROOT), { free }).run(guard, Mode.TRASH, Page.FILES, paths.map { path -> Target(path, 1000, 0, twins = (paths - path).associateWith { 0L }) })
        assertEquals(listOf(Outcome.DONE, Outcome.LAST_COPY), outcomes(job))
    }

    @Test fun `kartu yang terlepas saat gagal menghapus tidak dilaporkan terhapus`() {
        val card = "/storage/1A2B-3C4D"
        val both = FakeDisk(ROOT, card).file("$card/DCIM/a.jpg")
        both.stuck += "$card/DCIM/a.jpg"
        val job = Remover(both, FakeTrash(both), history, listOf(ROOT, card), { free }).run(Guard(listOf(ROOT, card)), Mode.PERMANENT, Page.FILES, listOf(Target("$card/DCIM/a.jpg", 1000, 0))) { _, _ -> both.entries.keys.removeIf { it.startsWith(card) } }
        assertEquals(listOf(Outcome.FAILED), outcomes(job))
        assertEquals(0, job.removed)
    }

    @Test fun `empat jalur sekaligus - semua tercatat, dan satu salinan tetap tinggal`() {
        val plain = (1..200).map { target("DCIM/$it.jpg") }
        val copies = (1..40).map { "$ROOT/Salinan/$it.jpg" }
        val same = copies.map { path -> Target(path, 1000, 0, twins = copies.filter { it != path }.associateWith { 0L }) }
        (plain + same).forEach { disk.file(it.path) }
        val counted = ArrayList<Int>()
        // Jeda seperti Sampah sungguhan, supaya dua jalur benar-benar sempat saling melihat.
        val slow = object : Trash by trash { override fun put(path: String): String? { Thread.sleep(2); return trash.put(path) } }
        val fast = Remover(disk, slow, history, listOf(ROOT), { free }, { 5000 }, lanes = 4)
        val job = fast.run(guard, Mode.TRASH, Page.FILES, plain + same) { done, _ -> counted += done }
        assertEquals(1, job.items.count { it.outcome == Outcome.LAST_COPY })
        assertEquals(239, job.items.count { it.outcome == Outcome.DONE })
        assertEquals((1..240).toList(), counted)
        val saved = History(log).jobs.single()
        assertEquals(239, saved.items.count { it.outcome == Outcome.DONE && it.trashed != null })
        assertTrue(fast.restore(saved, saved.items.filter { it.outcome == Outcome.DONE }).all { it is Restored.Back })
        assertEquals(240, (plain + same).count { disk.stat(it.path) != null })
        assertEquals(239, History(log).jobs.single().items.count { it.restored })
    }

    @Test fun `mengembalikan bisa dihentikan, sisanya tetap di Sampah`() {
        listOf("a", "b", "c").forEach { disk.file("$ROOT/$it") }
        val job = remover.run(guard, Mode.TRASH, Page.FILES, listOf(target("a"), target("b"), target("c")))
        var seen = 0
        val back = remover.restore(job, job.items, cancelled = { seen >= 1 }) { seen = it }
        assertEquals(1, back.size)
        assertEquals(2, job.items.count { !it.restored && disk.stat(it.trashed!!) != null })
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
        val job = Remover(disk, spy, history, listOf(ROOT), { free }, { 5000 }).run(guard, Mode.TRASH, Page.FILES, listOf(target("a")))
        assertEquals(listOf(Outcome.DONE), outcomes(job))
    }

    @Test fun `riwayat tidak bisa ditulis - Sampah ditolak, hapus permanen tetap jalan`() {
        disk.file("$ROOT/a").file("$ROOT/b")
        val blocked = History(File(temp.newFile("bukan-folder"), "history.txt"))
        val stuck = Remover(disk, trash, blocked, listOf(ROOT), { free }, { 5000 })
        assertEquals(listOf(Outcome.NO_HISTORY), outcomes(stuck.run(guard, Mode.TRASH, Page.FILES, listOf(target("a")))))
        assertNotNull(disk.stat("$ROOT/a"))
        assertEquals(listOf(Outcome.DONE), outcomes(stuck.run(guard, Mode.PERMANENT, Page.FILES, listOf(target("b")))))
    }

    @Test fun `aplikasi mati di tengah jalan - laporannya mengikuti keadaan sebenarnya`() {
        disk.file("$ROOT/a").file("$ROOT/b").file("$ROOT/c")
        val dying = object : Trash {
            override fun put(path: String): String? { trash.put(path); if (path.endsWith("b")) error("mati"); return "$ROOT/.trashed-1800000000-a" }
            override fun back(trashed: String, path: String) = null
        }
        try { Remover(disk, dying, history, listOf(ROOT), { free }, { 5000 }).run(guard, Mode.TRASH, Page.FILES, listOf(target("a"), target("b"), target("c"))) } catch (_: IllegalStateException) {}
        val again = History(log)
        assertFalse(again.jobs.single().finished)
        assertEquals(again.jobs, again.reconcile(disk, listOf(ROOT), 9000))
        assertEquals(emptyList<Job>(), again.reconcile(disk, listOf(ROOT), 9000))
        val job = History(log).jobs.single()
        assertTrue(job.finished)
        assertEquals(listOf(Outcome.DONE, Outcome.DONE, Outcome.STOPPED), outcomes(job))
        assertEquals("$ROOT/.trashed-1800000000-b", job.items[1].trashed)
    }

    @Test fun `ruang sebelum dan sesudah diukur`() {
        disk.file("$ROOT/a")
        val measuring = Remover(disk, trash, history, listOf(ROOT), free = { if (disk.stat("$ROOT/a") == null) 2000 else 1000 }, clock = { 5000 })
        val job = measuring.run(guard, Mode.PERMANENT, Page.FILES, listOf(target("a")))
        assertEquals(1000, job.freeBefore)
        assertEquals(2000L, job.freeAfter)
    }

    @Test fun `mengembalikan tidak menimpa file yang sudah ada`() {
        disk.file("$ROOT/a", 1000)
        val job = remover.run(guard, Mode.TRASH, Page.FILES, listOf(target("a")))
        disk.file("$ROOT/a", 5)
        assertEquals(Restored.Occupied, remover.restore(job, job.items.single()))
        assertEquals(5, disk.stat("$ROOT/a")!!.size)
        disk.entries.remove("$ROOT/a")
        disk.entries.remove("$ROOT/.trashed-1800000000-a")
        assertEquals(Restored.Gone, remover.restore(job, job.items.single()))
    }

    @Test fun `sebuah file bukan salinan bagi dirinya sendiri`() {
        val a = "$ROOT/A/x.jpg"
        disk.file(a)
        assertEquals(listOf(Outcome.LAST_COPY), outcomes(remover.run(guard, Mode.PERMANENT, Page.FILES, listOf(target("A/x.jpg", twins = mapOf(a to 0L, "$ROOT/B/x.jpg" to 0L))))))
        assertNotNull(disk.stat(a))
    }

    @Test fun `mengembalikan yang dibuang aplikasi lain tidak butuh riwayat`() {
        disk.file("$ROOT/a", 1000)
        val job = remover.run(guard, Mode.TRASH, Page.FILES, listOf(target("a")))
        val at = job.items.single().trashed!!
        assertEquals(Restored.Back("$ROOT/a"), remover.restore(at, "$ROOT/a"))
        assertEquals(1000, disk.stat("$ROOT/a")!!.size)
        assertEquals(Restored.Occupied, remover.restore(at, "$ROOT/a"))
    }

    @Test fun `salinan yang diubah setelah dibandingkan tidak dianggap salinan lagi`() {
        val b = "$ROOT/B/x.jpg"
        disk.file("$ROOT/A/x.jpg").file(b, 1000, 77)
        assertEquals(listOf(Outcome.LAST_COPY), outcomes(remover.run(guard, Mode.PERMANENT, Page.FILES, listOf(target("A/x.jpg", twins = mapOf(b to 0L))))))
    }

    /** Pekerjaan yang direncanakan, lalu aplikasinya mati sebelum satu pun hasilnya tertulis. */
    private fun planned(mode: Mode, vararg paths: String): History {
        history.begin(Job(1, 1, mode, Page.FILES, 0, paths.mapIndexed { n, path -> Item(n, path, 1000, 0, false, "") }))
        return History(log)
    }

    @Test fun `mati setelah masuk Sampah Android 17 - filenya tetap bisa dikembalikan`() {
        val there = "$ROOT/.trash-storage/DCIM/.trashed-1800000000-a.jpg"
        disk.file(there)
        val again = planned(Mode.TRASH, "$ROOT/DCIM/a.jpg")
        again.reconcile(disk, listOf(ROOT), 9000)
        assertEquals(listOf(Outcome.DONE), outcomes(again.jobs.single()))
        assertEquals(there, again.jobs.single().items.single().trashed)
    }

    @Test fun `file lama bernama sama di Sampah tidak dikira file yang ini`() {
        disk.file("$ROOT/DCIM/.trashed-1700000000-a.jpg", 5).file("$ROOT/DCIM/.trashed-1800000000-a.jpg", 1000).file("$ROOT/DCIM/.trashed-1750000000-a.jpg", 1000)
        disk.file("$ROOT/DCIM/.trashed-1800000000-b.jpg", 5)
        val again = planned(Mode.TRASH, "$ROOT/DCIM/a.jpg", "$ROOT/DCIM/b.jpg")
        again.reconcile(disk, listOf(ROOT), 9000)
        assertEquals(listOf(Outcome.DONE, Outcome.MISSING), outcomes(again.jobs.single()))
        assertEquals("$ROOT/DCIM/.trashed-1800000000-a.jpg", again.jobs.single().items[0].trashed)
    }

    @Test fun `kartu yang dicabut tidak membuat filenya tercatat terhapus`() {
        val again = planned(Mode.PERMANENT, "/storage/1234-ABCD/Film/a.mkv")
        again.reconcile(disk, listOf(ROOT), 9000)
        assertFalse(again.jobs.single().finished)
        disk.file("/storage/1234-ABCD/Film/a.mkv")
        again.reconcile(disk, listOf(ROOT, "/storage/1234-ABCD"), 9000)
        assertEquals(listOf(Outcome.STOPPED), outcomes(again.jobs.single()))
    }
}
