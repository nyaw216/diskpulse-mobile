package io.github.nyaw216.diskpulse.core

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CleaningTest {
    private val disk = FakeDisk(ROOT)
    private val whatsapp = "$ROOT/Android/media/com.whatsapp/WhatsApp"
    private val installed = setOf("com.whatsapp", "com.ada")

    private fun items(locked: Set<String> = emptySet(), downloads: (Library) -> List<Group> = { emptyList() }): List<CleanItem> {
        val scan = scan(disk, ROOT)
        val library = Library(listOf(scan.root), scan.root.everyFile(), emptyMap(), 0, ZoneOffset.UTC)
        val guard = Guard(listOf(ROOT), locked, latestBackups(whatsApps(library.roots)))
        return cleanables(library.roots, scan.trash, downloads(library), guard) { it in installed }
    }

    private fun List<CleanItem>.paths(rule: Rule) = filter { it.rule == rule }.flatMap { it.targets }.map { it.path }

    @Test fun `cadangan chat lama ditawarkan, yang terbaru tidak pernah`() {
        disk.file("$whatsapp/Databases/msgstore.db.crypt15", 650, 900)
        disk.file("$whatsapp/Databases/msgstore-2026-12-23.1.db.crypt15", 640, 800)
        disk.file("$whatsapp/Databases/msgstore-2026-12-22.1.db.crypt15", 630, 700)
        val old = items().single { it.rule == Rule.OLD_BACKUP }
        assertEquals(listOf("$whatsapp/Databases/msgstore-2026-12-23.1.db.crypt15", "$whatsapp/Databases/msgstore-2026-12-22.1.db.crypt15"), old.targets.map { it.path })
        assertEquals(1270, old.size)
        assertEquals("com.whatsapp", old.owner)
        assertFalse(old.rule.safe)
    }

    @Test fun `tanpa cadangan bertanggal terkini, yang paling baru tetap dibiarkan`() {
        disk.file("$whatsapp/Databases/msgstore-2026-12-23.1.db.crypt15", 640, 800)
        disk.file("$whatsapp/Databases/msgstore-2026-12-22.1.db.crypt15", 630, 700)
        assertEquals(listOf("$whatsapp/Databases/msgstore-2026-12-22.1.db.crypt15"), items().paths(Rule.OLD_BACKUP))
    }

    @Test fun `status ditawarkan tanpa penanda nomedia, media chat tidak`() {
        disk.file("$whatsapp/Media/.Statuses/a.mp4", 10).file("$whatsapp/Media/.Statuses/.nomedia", 0).file("$whatsapp/Media/WhatsApp Video/b.mp4", 99)
        assertEquals(listOf("$whatsapp/Media/.Statuses/a.mp4"), items().flatMap { it.targets }.map { it.path })
    }

    @Test fun `folder kosong ditawarkan dari yang terdalam, folder bawaan dan milik aplikasi tidak`() {
        disk.folder("$ROOT/Lama/Dalam/Sekali").folder("$ROOT/Pictures").folder("$ROOT/Documents/Kosong").folder("$ROOT/.penanda").folder("$ROOT/Android/media/com.ada").folder("$ROOT/LOST.DIR")
        disk.file("$ROOT/Isi/a.txt").folder("$ROOT/Isi/Hampa")
        val empty = items().single { it.rule == Rule.EMPTY }
        assertEquals(listOf("$ROOT/Isi/Hampa", "$ROOT/Lama/Dalam/Sekali", "$ROOT/Lama/Dalam", "$ROOT/Lama"), empty.targets.map { it.path })
        assertTrue(empty.targets.all { it.folder })
    }

    @Test fun `sisa aplikasi yang sudah dilepas, tidak termasuk WhatsApp`() {
        disk.file("$ROOT/Android/media/com.dihapus/x/a.jpg", 5).file("$ROOT/Android/media/com.ada/a.jpg", 5)
        disk.file("$ROOT/Android/media/com.whatsapp.w4b/WhatsApp Business/Media/a.jpg", 5)
        val left = items().single { it.rule == Rule.LEFTOVER }
        assertEquals("com.dihapus", left.owner)
        assertEquals(listOf("$ROOT/Android/media/com.dihapus/x/a.jpg", "$ROOT/Android/media/com.dihapus/x", "$ROOT/Android/media/com.dihapus"), left.targets.map { it.path })
    }

    @Test fun `isi Sampah jadi satu baris`() {
        disk.file("$ROOT/DCIM/Camera/.trashed-1800000000-a.mp4", 70, 3).file("$ROOT/Download/.trashed-1800000000-b.pdf", 30, 4)
        val trash = items().single { it.rule == Rule.TRASH }
        assertEquals(100, trash.size)
        assertFalse(trash.rule.safe)
    }

    @Test fun `apk dan unduhan gagal, kecuali di tempat file pribadi dan folder terkunci`() {
        for (path in listOf("Download/a.apk", "DCIM/b.apk", "Kerja/c.apk", "Download/d.crdownload", "Download/e.zip")) disk.file("$ROOT/$path", 7)
        val found = items(locked = setOf("$ROOT/Kerja")) { library ->
            library.files.map { file -> listOf(Entry(file, when (file.ext) { "apk" -> Reason.Installed("A"); "crdownload" -> Reason.FailedDownload; else -> Reason.OldDownload }, suggested = file.ext != "zip")) }
        }
        assertEquals(listOf("$ROOT/Download/a.apk"), found.paths(Rule.APK))
        assertEquals(listOf("$ROOT/Download/d.crdownload"), found.paths(Rule.FAILED))
        assertTrue(found.flatMap { it.targets }.all { it.automatic })
    }

    @Test fun `WhatsApp dipisah menurut aplikasi, terkirim dipisah dari diterima`() {
        val business = "$ROOT/Android/media/com.whatsapp.w4b/WhatsApp Business/Media"
        val second = "$ROOT/Android/media/com.whatsapp/accounts/1001/Media"
        disk.file("$whatsapp/Media/WhatsApp Video/a.mp4", 1).file("$whatsapp/Media/WhatsApp Video/Sent/b.mp4", 2).file("$whatsapp/Media/WhatsApp Video/Sent/.nomedia", 0)
        disk.file("$whatsapp/Media/WhatsApp Images/Private/c.jpg", 4).file("$whatsapp/Media/WhatsApp Documents/Sent/d.pdf", 8).file("$whatsapp/Media/WhatsApp Voice Notes/202651/e.opus", 16)
        disk.file("$second/WhatsApp Images/f.jpg", 32).file("$business/WhatsApp Business Images/Sent/g.jpg", 64)
        val (main, other) = whatsApps(listOf(scan(disk, ROOT).root))
        fun WhatsApp.sizes() = parts.mapValues { (_, files) -> files.sumOf { it.size } }
        assertEquals("com.whatsapp", main.pkg)
        assertEquals(mapOf(WaPart.SENT_VIDEO to 2L, WaPart.SENT_DOCUMENT to 8L, WaPart.VIDEO to 1L, WaPart.PHOTO to 36L, WaPart.VOICE to 16L), main.sizes())
        assertEquals("com.whatsapp.w4b", other.pkg)
        assertEquals(mapOf(WaPart.SENT_PHOTO to 64L), other.sizes())
    }

    @Test fun `folder yang seluruh isinya dilindungi ikut dilindungi`() {
        val media = "$ROOT/Android/media/com.whatsapp/WhatsApp"
        val root = scan(FakeDisk(ROOT).file("$media/Databases/msgstore.db.crypt15", 9).file("$media/Media/a.jpg", 1), ROOT).root
        val guard = Guard(listOf(ROOT))
        val app = root.find("Android/media/com.whatsapp/WhatsApp")!!
        assertEquals(Refusal.LATEST_BACKUP, guard.refuses(app.find("Databases")!!))
        assertNull(guard.refuses(app.find("Media")!!))
        assertNull(guard.refuses(app))
        assertEquals(Refusal.MAIN_FOLDER, guard.refuses(scan(FakeDisk(ROOT).file("$ROOT/DCIM/a.jpg", 1), ROOT).root.find("DCIM")!!))
    }

    @Test fun `folder yang masih menyimpan sesuatu tidak ikut dihapus`() {
        disk.file("$ROOT/X/a", 1).file("$ROOT/X/Kosong nanti/b", 1).file("$ROOT/X/Y/c", 1).file("$ROOT/X/Y/.trashed-1800000000-d", 1).file("$ROOT/X/Kunci/e", 1)
        val folder = scan(disk, ROOT).root.folders.single()
        val guard = Guard(listOf(ROOT), setOf("$ROOT/X/Kunci"))
        val gone = folder.everyFile().map { it.path }.filter { guard.refuses(it, false) == null }.toSet()
        assertEquals(setOf("$ROOT/X/a", "$ROOT/X/Kosong nanti/b", "$ROOT/X/Y/c"), gone)
        assertEquals(listOf("$ROOT/X/Kosong nanti"), emptied(folder, gone, guard).map { it.path })
    }
}
