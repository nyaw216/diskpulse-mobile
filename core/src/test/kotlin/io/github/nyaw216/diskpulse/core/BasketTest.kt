package io.github.nyaw216.diskpulse.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test

class BasketTest {
    @Test fun `setelah diperiksa ulang, yang hilang atau berubah tidak lagi terpilih`() {
        val old = Tree().run { listOf(file("DCIM/a.jpg", 5), file("DCIM/b.jpg", 5), file("DCIM/c.jpg", 5), file("DCIM/d.jpg", 5)) }
        val now = Tree().run { listOf(file("DCIM/a.jpg", 5), file("DCIM/b.jpg", 6), file("DCIM/c.jpg", 5, modified = 9)) }
        val still = stillPicked(old.associateBy { it.path }, now)
        assertEquals(setOf("$ROOT/DCIM/a.jpg"), still.keys)
        assertSame("catatan yang baru, supaya foldernya juga yang baru", now[0], still.values.single())
    }

    @Test fun `file yang sama tetap dikenali setelah diperiksa ulang`() {
        fun files() = Tree().run { listOf(file("A/a.jpg", 5), file("B/a.jpg", 5)) }
        assertEquals(files(), files())
        assertEquals("nama sama di folder lain adalah file lain", 2, (files() + files()).toHashSet().size)
        assertNotEquals(Tree().file("A/a.jpg", 5), Tree().file("A/a.jpg", 6))
    }

    @Test fun `jumlah tiap folder termasuk isi subfoldernya`() {
        val tree = Tree()
        val files = listOf(tree.file("DCIM/Camera/a.jpg"), tree.file("DCIM/Camera/b.jpg"), tree.file("DCIM/Lain/c.jpg"), tree.file("d.jpg"))
        val counts = perFolder(files)
        assertEquals(mapOf("Camera" to 2, "Lain" to 1, "DCIM" to 3, ROOT to 4), counts.mapKeys { it.key.name })
        assertEquals(emptyMap<Folder, Int>(), perFolder(emptyList()))
    }

    @Test fun `folder ikut dihapus hanya bila semua isinya ikut`() {
        val tree = Tree()
        val (a, b, c) = listOf(tree.file("Lama/a.jpg"), tree.file("Lama/Dalam/b.jpg"), tree.file("Lama/Dalam/c.jpg"))
        val (folder, guard) = tree.roots[0].find("Lama")!! to Guard(listOf(ROOT))
        assertEquals(listOf("$ROOT/Lama/Dalam", "$ROOT/Lama"), emptied(folder, setOf(a.path, b.path, c.path), guard).map { it.path })
        assertEquals("satu file dibatalkan pilihannya", emptyList<String>(), emptied(folder, setOf(a.path, b.path), guard).map { it.path })
        assertEquals("subfoldernya habis, induknya tidak", listOf("$ROOT/Lama/Dalam"), emptied(folder, setOf(b.path, c.path), guard).map { it.path })
    }

    private fun Doomed.gone(mode: Mode) = targets(mode).map { (if (it.folder) "folder " else "") + it.path.removePrefix("$ROOT/") }

    @Test fun `satu folder utuh disebut namanya dan ikut dihapus, kecuali ke Sampah`() {
        val tree = Tree()
        val files = listOf(tree.file("Lama/a.jpg", 5), tree.file("Lama/Dalam/b.jpg", 4))
        val doomed = Doomed(files, listOf(tree.roots[0].find("Lama")!!), Guard(listOf(ROOT)), emptyList())
        assertEquals("$ROOT/Lama", doomed.folder?.path)
        assertEquals(listOf("Lama/a.jpg", "Lama/Dalam/b.jpg", "folder Lama/Dalam", "folder Lama"), doomed.gone(Mode.PERMANENT))
        assertEquals("foldernya masih dibutuhkan untuk mengembalikan", listOf("Lama/a.jpg", "Lama/Dalam/b.jpg"), doomed.gone(Mode.TRASH))
    }

    @Test fun `folder yang masih berisi file terkunci tidak disebut dan tidak dihapus`() {
        val tree = Tree()
        val file = tree.file("Lama/a.jpg", 5)
        tree.file("Lama/Kunci/b.jpg", 4)
        val doomed = Doomed(listOf(file), listOf(tree.roots[0].find("Lama")!!), Guard(listOf(ROOT), locked = setOf("$ROOT/Lama/Kunci")), emptyList())
        assertEquals(null, doomed.folder)
        assertEquals(mapOf(Refusal.LOCKED to 1), doomed.refused)
        assertEquals(listOf("Lama/a.jpg"), doomed.gone(Mode.PERMANENT))
    }

    @Test fun `file di luar folder yang dicentang membuat judulnya bukan nama folder`() {
        val tree = Tree()
        val files = listOf(tree.file("Lama/a.jpg", 5), tree.file("Lain/b.jpg", 4))
        assertEquals(null, Doomed(files, listOf(tree.roots[0].find("Lama")!!), Guard(listOf(ROOT)), emptyList()).folder)
    }

    @Test fun `bila semua kembaran dicentang, satu tetap tinggal beserta foldernya`() {
        val tree = Tree()
        val (a, b) = listOf(tree.file("A/x.jpg", 5, modified = 1), tree.file("B/x.jpg", 5, modified = 2))
        val folders = listOf(tree.roots[0].find("A")!!, tree.roots[0].find("B")!!)
        val doomed = Doomed(listOf(a, b), folders, Guard(listOf(ROOT)), listOf(listOf(Entry(a, keep = true), Entry(b, suggested = true))))
        assertEquals(1, doomed.spared)
        assertEquals(listOf("B/x.jpg", "folder B"), doomed.gone(Mode.PERMANENT))
        assertEquals("kembarannya dibawa, supaya diperiksa lagi tepat sebelum dihapus", mapOf(a.path to 1L, b.path to 2L), doomed.targets(Mode.TRASH).single().twins)
    }
}
