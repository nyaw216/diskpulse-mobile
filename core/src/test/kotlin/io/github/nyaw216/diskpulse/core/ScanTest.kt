package io.github.nyaw216.diskpulse.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanTest {
    @Test fun `folder yang isinya satu folder saja dilewati`() {
        val root = Folder(ROOT, null)
        fun Folder.add(name: String, vararg files: String) = Folder(name, this).also { made -> folders += made; for (file in files) made.files += FileRec(made, file, 1, 0); if (files.isNotEmpty()) generateSequence(made) { it.parent }.forEach { it.count += files.size } }
        val owner = root.add("com.whatsapp")
        val inner = owner.add("WhatsApp")
        inner.add("Media", "a.jpg"); inner.add("Databases", "b.crypt15")
        assertEquals(inner, owner.landing())
        assertEquals("yang kosong tidak dihitung", inner, owner.also { it.add("Kosong") }.landing())
        owner.files += FileRec(owner, "catatan.txt", 1, 0)
        assertEquals("ada file di sini, jadi berhenti di sini", owner, owner.landing())
        val sealed = root.add("Luar").also { it.add("Terkunci").readable = false }
        assertEquals("yang tidak bisa dibaca tetap terlihat sebagai baris", sealed, sealed.landing())
    }

    private fun Folder.at(path: String): Folder = path.split('/').fold(this) { at, name -> at.folders.first { it.name == name } }

    @Test fun `ukuran folder memuat semua isinya`() {
        val disk = FakeDisk(ROOT).file("$ROOT/DCIM/Camera/a.jpg", 10).file("$ROOT/DCIM/b.jpg", 5).file("$ROOT/c.txt", 1)
        val scan = scan(disk, ROOT)
        assertEquals(16, scan.root.size)
        assertEquals(3, scan.root.count)
        assertEquals(15, scan.root.at("DCIM").size)
        assertEquals("$ROOT/DCIM/Camera/a.jpg", scan.root.at("DCIM/Camera").files.single().path)
    }

    @Test fun `isi Sampah dipisah dan tidak ikut ukuran folder`() {
        val disk = FakeDisk(ROOT).file("$ROOT/DCIM/.trashed-1800000000-liburan.mp4", 900).file("$ROOT/DCIM/a.jpg", 10)
        val scan = scan(disk, ROOT)
        assertEquals(10, scan.root.size)
        val trashed = scan.trash.single()
        assertEquals("liburan.mp4", trashed.name)
        assertEquals(900, trashed.size)
        assertEquals(1_800_000_000_000, trashed.expires)
        assertFalse("folder yang masih menyimpan Sampah tidak kosong", scan(FakeDisk(ROOT).file("$ROOT/X/.trashed-1800000000-a", 1), ROOT).root.at("X").empty)
    }

    @Test fun `penanda nomedia tidak dihitung, tapi foldernya bukan folder kosong`() {
        val disk = FakeDisk(ROOT).file("$ROOT/WhatsApp Documents/Sent/surat.pdf", 5).file("$ROOT/WhatsApp Documents/Sent/.nomedia", 0).file("$ROOT/Penanda/.nomedia", 0)
        val root = scan(disk, ROOT).root
        assertEquals("yang terlihat hanya dokumennya", listOf("surat.pdf"), root.at("WhatsApp Documents/Sent").files.map { it.name })
        assertEquals(1, root.count)
        assertFalse("folder yang ditandai tidak ditawarkan sebagai folder kosong", root.at("Penanda").empty)
    }

    @Test fun `folder yang tidak terbaca ditandai, bukan dianggap kosong`() {
        val disk = FakeDisk(ROOT).folder("$ROOT/Rahasia").folder("$ROOT/Kosong/Dalam").folder("$ROOT/Android/data")
        disk.unreadable += "$ROOT/Rahasia"
        val root = scan(disk, ROOT).root
        assertFalse(root.at("Rahasia").readable)
        assertFalse(root.at("Rahasia").empty)
        assertFalse("Android/data tidak pernah bisa dibaca aplikasi biasa", root.at("Android/data").readable)
        assertTrue(root.at("Kosong").empty)
    }

    @Test fun `tautan tidak diikuti`() {
        val disk = FakeDisk(ROOT).folder("$ROOT/A")
        disk.entries["$ROOT/A/tautan"] = Stat(7, 0, Type.OTHER)
        val a = scan(disk, ROOT).root.at("A")
        assertEquals(0, a.size)
        assertFalse("ada isinya walaupun tidak dihitung", a.empty)
    }

    @Test fun `file yang belum selesai diunduh tidak dinilai`() {
        val disk = FakeDisk(ROOT).file("$ROOT/Download/.pending-1800000000-film.mp4", 50).file("$ROOT/Download/a.pdf", 5)
        val root = scan(disk, ROOT).root
        assertEquals(55, root.size)
        assertEquals(listOf("a.pdf"), root.everyFile().map { it.name })
        assertTrue(root.hasFile { it.name == "a.pdf" })
        assertFalse(root.hasFile { it.name != "a.pdf" })
    }

    @Test fun `kemajuan terakhir selalu dikirim`() {
        val disk = FakeDisk(ROOT)
        repeat(1234) { disk.file("$ROOT/F${it % 7}/$it.txt", 2) }
        var files = 0
        var bytes = 0L
        scan(disk, ROOT) { n, size -> files = n; bytes = size }
        assertEquals(1234, files)
        assertEquals(2468, bytes)
    }

    /** Android 17 memindahkannya ke folder tersendiri; versi sebelumnya hanya mengganti namanya di tempat. */
    @Test fun `folder Sampah Android 17 terbaca sebagai Sampah`() {
        val disk = FakeDisk(ROOT).file("$ROOT/DCIM/a.jpg", 10).file("$ROOT/.trash-storage/DCIM/Camera/.trashed-1800000000-b.jpg", 900).folder("$ROOT/.trash-storage/Download")
        val scan = scan(disk, ROOT)
        assertEquals("$ROOT/.trash-storage/DCIM/Camera/.trashed-1800000000-b.jpg", scan.trash.single().path)
        assertEquals("$ROOT/DCIM/Camera/b.jpg", scan.trash.single().home)
        assertEquals("b.jpg", scan.trash.single().name)
        assertEquals("folder Sampah milik Android tidak ditampilkan sebagai folder biasa", listOf("DCIM"), scan.root.folders.map { it.name })
        assertEquals(10, scan.root.size)
    }

    @Test fun `folder yang bersarang sangat dalam tidak membuat aplikasi mati`() {
        val deep = generateSequence(ROOT) { "$it/d" }.elementAt(1500)
        val scan = scan(FakeDisk(ROOT).file("$deep/a", 7).file("$ROOT/b", 5), ROOT)
        assertEquals(5, scan.root.size)
        assertTrue(scan.root.folders.single().inside().any { !it.readable })
    }
}
