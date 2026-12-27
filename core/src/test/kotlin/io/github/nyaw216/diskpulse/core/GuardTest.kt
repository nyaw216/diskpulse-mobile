package io.github.nyaw216.diskpulse.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuardTest {
    @Test fun `kunci folder berlaku juga untuk isinya yang ada di folder Sampah Android 17`() {
        val guard = Guard(listOf(ROOT), locked = listOf("$ROOT/DCIM/Pribadi"))
        assertEquals(Refusal.LOCKED, guard.refuses("$ROOT/.trash-storage/DCIM/Pribadi/.trashed-1800000000-a.jpg", false))
        assertEquals(null, guard.refuses("$ROOT/.trash-storage/DCIM/Lain/.trashed-1800000000-a.jpg", false))
    }

    @Test fun `folder bernama sama di dalam salinan cadangan tetap bisa dikunci`() {
        val guard = Guard(listOf(ROOT), locked = listOf("$ROOT/BackupHP/.trash-storage"))
        assertEquals(Refusal.LOCKED, guard.refuses("$ROOT/BackupHP/.trash-storage/DCIM/a.jpg", false))
        assertEquals("yang bukan isinya tidak ikut terkunci", null, guard.refuses("$ROOT/BackupHP/DCIM/a.jpg", false))
    }

    private val sd = "/storage/1234-ABCD"
    private val guard = Guard(listOf(ROOT, sd), locked = setOf("$ROOT/Documents/Skripsi"), latestBackups = setOf("$ROOT/Android/media/com.whatsapp/WhatsApp/Databases/msgstore-2026-12-24.1.db.crypt15"))

    private fun personal(path: String) = guard.refuses(path, automatic = false)
    private fun automatic(path: String) = guard.refuses(path, automatic = true)

    @Test fun `di luar penyimpanan selalu ditolak`() {
        for (path in listOf("/data/data/x", "/storage/emulated/0", "/storage/emulated/01/a", "/storage/emulated/0/../0/a", "/storage/emulated/0/a/./b", "/storage/emulated/0//a", "/storage/emulated/0/a/", "a.txt", "", "/storage/emulated/0/a\u0000b", sd)) {
            assertEquals(path, Refusal.OUTSIDE, personal(path))
        }
    }

    @Test fun `folder sistem dan folder bawaan ditolak, isinya boleh dipilih sendiri`() {
        for (path in listOf("Android", "Android/media", "Android/data/com.x/files/a.bin", "android/OBB/com.x/main.obb")) assertEquals(path, Refusal.SYSTEM, personal("$ROOT/$path"))
        for (path in listOf("DCIM", "dcim/Camera", "Download", "Movies", "Pictures")) assertEquals(path, Refusal.MAIN_FOLDER, personal("$ROOT/$path"))
        assertEquals(Refusal.MAIN_FOLDER, personal("$sd/DCIM"))
        assertNull(personal("$ROOT/DCIM/Camera/VID1.mp4"))
        assertNull(personal("$ROOT/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/a.mp4"))
        assertNull(personal("$sd/Film/a.mkv"))
    }

    @Test fun `folder terkunci, isinya, dan folder di atasnya ditolak`() {
        assertEquals(Refusal.LOCKED, personal("$ROOT/Documents/Skripsi"))
        assertEquals(Refusal.LOCKED, personal("$ROOT/documents/skripsi/bab 1.docx"))
        assertEquals(Refusal.LOCKED, Guard(listOf(ROOT), setOf("$ROOT/Proyek/A/B")).refuses("$ROOT/Proyek/A", automatic = false))
        assertNull(personal("$ROOT/Documents/Skripsi lama/a.docx"))
    }

    @Test fun `cadangan chat terbaru tidak pernah bisa dihapus`() {
        val databases = "$ROOT/Android/media/com.whatsapp/WhatsApp/Databases"
        assertEquals(Refusal.LATEST_BACKUP, personal("$databases/msgstore.db.crypt15"))
        assertEquals(Refusal.LATEST_BACKUP, personal("$databases/msgstore-2026-12-24.1.db.crypt15"))
        assertNull(personal("$databases/msgstore-2026-12-20.1.db.crypt15"))
    }

    @Test fun `pembersihan otomatis tidak menyentuh tempat file pribadi`() {
        for (path in listOf("DCIM/Camera/a.apk", "Documents/kosong", "Pictures/x", "Movies/a.crdownload", "Music/a", "Recordings/a", "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/a.jpg")) {
            assertEquals(path, Refusal.PERSONAL, automatic("$ROOT/$path"))
        }
        assertNull(automatic("$ROOT/Download/a.apk"))
        assertNull(automatic("$ROOT/Android/media/com.whatsapp/WhatsApp/Media/.Statuses/a.jpg"))
    }

    @Test fun `folder yang baru dikunci langsung berlaku, yang lain tetap`() {
        val now = guard.with(setOf("$ROOT/Film"))
        assertEquals(Refusal.LOCKED, now.refuses("$ROOT/film/a.mkv", false))
        assertNull(now.refuses("$ROOT/Documents/Skripsi/a.docx", false))
        assertNull(now.refuses("$sd/Film/a.mkv", false))
        assertEquals(Refusal.LATEST_BACKUP, now.refuses("$ROOT/Android/media/com.whatsapp/WhatsApp/Databases/msgstore-2026-12-24.1.db.crypt15", false))
    }
}
