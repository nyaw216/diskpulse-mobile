package io.github.nyaw216.diskpulse.core

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val WA = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images"

private fun blob(seed: Int, size: Int = 1_100_000) = ByteArray(size) { (seed + it / 251 + it).toByte() }

private class Contents : Bytes {
    val tree = Tree()
    val content = HashMap<String, ByteArray>()
    val claims = Claims()
    var wrap: (FileRec, InputStream) -> InputStream = { _, input -> input }

    fun put(path: String, bytes: ByteArray = blob(1), storage: Int = 0, modified: Long = 0): FileRec {
        val file = tree.file(path, bytes.size.toLong(), storage, modified)
        content[file.path] = bytes
        return file
    }

    override fun open(file: FileRec): InputStream = wrap(file, ByteArrayInputStream(content.getValue(file.path)))

    fun find() = duplicates(tree.library(), claims, this)
}

class DuplicatesTest {
    private fun Group.keeper() = single { it.keep }.at

    @Test
    fun emptyInputReportsAFinishedZero() {
        val seen = ArrayList<Pair<Long, Long>>()
        val disk = Contents()
        assertEquals(emptyList<Group>(), disk.find())
        duplicates(disk.tree.library(), disk.claims, disk, progress = { done, total -> seen += done to total })
        assertEquals(0L to 0L, seen.last())
    }

    @Test
    fun locationDecidesWhichCopyStays() {
        // Tiap baris: yang disimpan, lalu yang kalah.
        val pairs = listOf(
            "DCIM/Camera/a.jpg" to "DCIM/Lain/a.jpg",
            "DCIM/Lain/a.jpg" to "Pictures/a.jpg",
            "Pictures/a.jpg" to "Proyek/a.jpg",
            "Movies/a.jpg" to "Proyek/a.jpg",
            "Proyek/a.jpg" to "$WA/a.jpg",
            "$WA/a.jpg" to "Download/a.jpg",
            "Download/a.jpg" to "$WA/Sent/a.jpg",
        )
        for ((keep, lose) in pairs) {
            val disk = Contents()
            disk.put(lose)
            disk.put(keep)
            assertEquals("$keep vs $lose", keep, disk.find().single().keeper())
        }
    }

    @Test
    fun onlyStrayCopiesAreTicked() {
        val disk = Contents()
        disk.put("DCIM/Camera/a.jpg")
        for (path in listOf("Pictures/a.jpg", "Documents/Kuliah/a.jpg", "$WA/a.jpg", "Download/a.jpg", "$WA/Sent/a.jpg", "a.jpg")) disk.put(path)
        val group = disk.find().single()
        assertEquals(setOf("$WA/a.jpg", "Download/a.jpg", "$WA/Sent/a.jpg", "a.jpg"), group.ticked())
        assertEquals(Reason.KeptMain, group.single { it.keep }.reason)
        assertEquals(Reason.ExactCopyInUse, group.single { it.at == "Pictures/a.jpg" }.reason)
        assertEquals(Reason.ExactCopy, group.single { it.at == "Download/a.jpg" }.reason)
    }

    @Test
    fun aFolderThatOnlySoundsLikeWhatsAppIsInUse() {
        val disk = Contents()
        disk.put("DCIM/Camera/a.jpg")
        disk.put("Documents/WhatsApp skripsi/a.jpg")
        assertEquals(emptySet<String>(), disk.find().ticked())
    }

    @Test
    fun aCopyNameLosesAndIsTicked() {
        for (name in listOf("x (1).jpg", "x - Copy.jpg", "x - Salinan.jpg", "x copy.jpg", "x - Copy (3).jpg")) {
            val disk = Contents()
            disk.put("Pictures/$name")
            disk.put("Pictures/album yang namanya panjang/x.jpg")
            assertEquals(name, setOf("Pictures/$name"), disk.find().ticked())
        }
    }

    @Test
    fun aYearInBracketsIsNotACopyMark() {
        val disk = Contents()
        disk.put("Pictures/x (2023).jpg")
        disk.put("Pictures/Liburan/x (2023) asli.jpg")
        assertEquals("Pictures/x (2023).jpg", disk.find().single().keeper())
        assertEquals(emptySet<String>(), disk.find().ticked())
    }

    @Test
    fun aCopyMarkSharedWithTheKeeperMeansNothing() {
        val disk = Contents()
        disk.put("Documents/TIK/slide (1).pdf")
        disk.put("Documents/TIK/UTS/slide (1).pdf")
        assertEquals(emptySet<String>(), disk.find().ticked())
    }

    @Test
    fun aCopyOnAnotherStorageIsNeverTicked() {
        val disk = Contents()
        disk.put("Download/a.jpg")
        disk.put("DCIM/Camera/a.jpg", storage = 1)
        val group = disk.find().single()
        // Penyimpanan internal menang atas kartu SD, apa pun foldernya.
        assertEquals("Download/a.jpg", group.keeper())
        assertEquals(Reason.ExactCopyOtherStorage, group.single { !it.keep }.reason)
        assertEquals(emptySet<String>(), group.ticked())
    }

    @Test
    fun aProtectedFileStaysAndIsNotTicked() {
        val disk = Contents()
        disk.put("DCIM/Camera/a.jpg")
        val promised = disk.put("Download/a.jpg")
        disk.claims.kept += promised.path
        val group = disk.find().single()
        assertEquals("Download/a.jpg", group.keeper())
        assertEquals(emptySet<String>(), group.ticked())
        val both = Contents()
        both.claims.kept += both.put("DCIM/Camera/a.jpg").path
        both.claims.kept += both.put("Download/a.jpg").path
        assertEquals(emptySet<String>(), both.find().ticked())
    }

    @Test
    fun theResultIsRecordedSoLaterListsKeepOneCopy() {
        val disk = Contents()
        val kept = disk.put("DCIM/Camera/a.jpg")
        val gone = disk.put("Download/a.jpg")
        disk.find()
        assertEquals(setOf(kept.path), disk.claims.kept)
        assertEquals(setOf(gone.path), disk.claims.gone)
    }

    @Test
    fun filesAlreadyPromisedAwayAreNotCountedAsCopies() {
        val disk = Contents()
        disk.claims.gone += disk.put("DCIM/Camera/a.jpg").path
        disk.put("Download/a.jpg")
        assertEquals(emptyList<Group>(), disk.find())
    }

    @Test
    fun theSameFileListedTwiceIsNotItsOwnCopy() {
        val tree = Tree()
        val file = tree.file("Download/a.jpg", 1_100_000)
        val library = tree.library().let { Library(it.roots, listOf(file, file), it.media, it.now, it.zone) }
        val bytes = object : Bytes {
            override fun open(file: FileRec): InputStream = ByteArrayInputStream(blob(1))
        }
        assertEquals(emptyList<Group>(), duplicates(library, Claims(), bytes))
    }

    @Test
    fun sameSizeIsNotEnough() {
        val disk = Contents()
        disk.put("Pictures/a.jpg", blob(1))
        disk.put("Pictures/b.jpg", blob(2))
        // Sama di awal dan akhir, beda satu byte di tengah.
        disk.put("Pictures/c.jpg", blob(3))
        disk.put("Pictures/d.jpg", blob(3).also { it[500_000]++ })
        assertEquals(emptyList<Group>(), disk.find())
    }

    @Test
    fun sizeFloorsAndUnknownTypes() {
        val disk = Contents()
        for (n in 1..2) {
            disk.put("Pictures/kecil$n.jpg", blob(1, 999_999))
            disk.put("Documents/kecil$n.pdf", blob(2, 99_999))
            disk.put("Documents/pas$n.docx", blob(3, 100_000))
            disk.put("Music/pas$n.mp3", blob(4, 1_000_000))
            disk.put("Documents/x$n.dat", blob(5))
        }
        assertEquals(
            setOf("Documents/pas1.docx", "Documents/pas2.docx", "Music/pas1.mp3", "Music/pas2.mp3"),
            disk.find().flatten().map { it.at }.toSet(),
        )
    }

    @Test
    fun hiddenAndAppFoldersAreLeftAlone() {
        val skipped = listOf(
            "Pictures/.thumbnails/a.jpg", "Pictures/.a.jpg", ".backup/x/a.jpg", "Android/data/com.x/files/a.jpg",
            "Android/media/com.x/cache/a.jpg", "Android/media/com.whatsapp/WhatsApp/Backups/a.jpg", "Android/media/com.whatsapp/WhatsApp/Media/.Statuses/a.jpg",
        )
        for (path in skipped) {
            val disk = Contents()
            disk.put("DCIM/Camera/a.jpg")
            disk.put(path)
            assertEquals(path, emptyList<Group>(), disk.find())
        }
        val disk = Contents()
        disk.put("Pictures/Rahasia/a.jpg")
        disk.put("Pictures/Rahasia/.nomedia", ByteArray(0))
        disk.put("Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Images/a.jpg")
        assertEquals(1, disk.find().size)
    }

    @Test
    fun aFileThatCannotBeReadWholeIsNotADuplicate() {
        val broken: List<(InputStream) -> InputStream> = listOf(
            { throw IOException("hilang") },
            { throw SecurityException("ditolak") },
            { ByteArrayInputStream(blob(1, 700_000)) }, // lebih pendek daripada ukurannya
            { ByteArrayInputStream(blob(1) + byteArrayOf(9)) }, // membesar setelah dipindai
        )
        for (fail in broken) {
            val disk = Contents()
            disk.put("DCIM/Camera/a.jpg")
            disk.put("Download/a.jpg")
            disk.wrap = { file, input -> if ("Download" in file.path) fail(input) else input }
            assertEquals(emptyList<Group>(), disk.find())
        }
    }

    @Test
    fun aStreamThatCannotSkipIsReadThrough() {
        val cannot: List<(InputStream) -> InputStream> = listOf(
            { input -> object : InputStream() {
                override fun read() = input.read()
                override fun read(b: ByteArray, off: Int, len: Int) = input.read(b, off, minOf(len, 1000))
                override fun skip(n: Long) = 0L
            } },
            { input -> object : InputStream() {
                override fun read() = input.read()
                override fun read(b: ByteArray, off: Int, len: Int) = input.read(b, off, len)
                override fun skip(n: Long): Long = throw IOException("Illegal seek")
            } },
        )
        for (stream in cannot) {
            val disk = Contents()
            disk.put("DCIM/Camera/a.jpg")
            disk.put("Download/a.jpg")
            disk.put("Download/b.jpg", blob(2))
            disk.wrap = { _, input -> stream(input) }
            assertEquals(setOf("Download/a.jpg"), disk.find().ticked())
        }
    }

    @Test
    fun progressNeverGoesBackAndEndsAtTheTotal() {
        val disk = Contents()
        disk.put("DCIM/Camera/a.jpg")
        disk.put("Download/a.jpg")
        disk.put("Download/b.jpg", blob(2))
        disk.put("Download/sendiri.jpg", blob(3, 2_000_000))
        val seen = ArrayList<Pair<Long, Long>>()
        duplicates(disk.tree.library(), disk.claims, disk, progress = { done, total -> seen += done to total })
        // Hanya yang ukurannya sama yang dihitung: tiga file 1.100.000 byte.
        assertEquals(3_300_000L to 3_300_000L, seen.last())
        assertTrue(seen.zipWithNext().all { (a, b) -> a.first <= b.first })
        assertTrue(seen.all { it.second == 3_300_000L })
    }

    @Test
    fun cancellingReturnsNothingAndClaimsNothing() {
        val disk = Contents()
        disk.put("DCIM/Camera/a.jpg")
        disk.put("Download/a.jpg")
        var reads = 0
        disk.wrap = { _, input -> reads++; input }
        assertEquals(emptyList<Group>(), duplicates(disk.tree.library(), disk.claims, disk, cancelled = { true }))
        assertEquals(0, reads)
        assertTrue(disk.claims.gone.isEmpty() && disk.claims.kept.isEmpty())
    }

    @Test
    fun neverMoreThanFourFilesOpenAtOnce() {
        val disk = Contents()
        repeat(24) { disk.put("Download/$it.jpg") }
        val open = AtomicInteger()
        val most = AtomicInteger()
        disk.wrap = { _, input ->
            most.accumulateAndGet(open.incrementAndGet(), ::maxOf)
            Thread.sleep(5)
            object : InputStream() {
                override fun read() = input.read()
                override fun read(b: ByteArray, off: Int, len: Int) = input.read(b, off, len)
                override fun skip(n: Long) = input.skip(n)
                override fun close() { open.decrementAndGet() }
            }
        }
        assertEquals(24, disk.find().single().size)
        assertTrue(most.get().toString(), most.get() in 2..4)
    }

    @Test
    fun theGroupWithMostSpaceComesFirst() {
        val disk = Contents()
        for (path in listOf("Pictures/kecil.jpg", "Download/kecil.jpg")) disk.put(path, blob(1, 1_100_000))
        for (path in listOf("Pictures/besar.jpg", "Download/besar.jpg")) disk.put(path, blob(2, 3_000_000))
        assertEquals(listOf("Pictures/besar.jpg", "Pictures/kecil.jpg"), disk.find().map { it.keeper() })
    }

    @Test
    fun whatWasReadBeforeIsNotReadAgain() {
        val contents = Contents()
        contents.put("DCIM/a.jpg")
        contents.put("Download/a.jpg")
        val known = java.util.concurrent.ConcurrentHashMap<String, java.nio.ByteBuffer>()
        fun find() = duplicates(contents.tree.library(), Claims(), contents, known)
        val first = find()
        contents.content.clear() // membuka file sekarang melempar
        var progress = 0L to 0L
        val again = duplicates(contents.tree.library(), Claims(), contents, known) { done, total -> progress = done to total }
        assertEquals(first.map { group -> group.map { it.at } }, again.map { group -> group.map { it.at } })
        assertEquals(1, again.size)
        assertEquals(progress.second, progress.first)
    }
}
