package io.github.nyaw216.diskpulse.core

import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DAY = 86_400_000L

class DownloadsTest {
    private val tree = Tree()
    private val claims = Claims()
    private val apks = HashMap<String, ApkInfo>()
    private val zips = HashMap<String, Map<String, Long>>()
    private val now = millis("2026-12-25T12:00:00")

    private fun put(path: String, size: Long = 1_000_000, daysOld: Long = 0, storage: Int = 0) =
        tree.file(path, size, storage, modified = now - daysOld * DAY)

    private fun apk(path: String, code: Long, pkg: String = "com.app", version: String? = null, size: Long = 1_000_000, storage: Int = 0) =
        put(path, size, storage = storage).also { apks[it.path] = ApkInfo(pkg, "Aplikasi", code, version) }

    /** Pembuat APK, dan pembuat aplikasi yang terpasang. Yang tidak disebut semuanya buatan yang sama. */
    private val makers = HashMap<String, Set<String>?>()
    private val archives = object : Archives {
        override fun apk(file: FileRec) = apks[file.path]
        override fun zip(file: FileRec) = zips[file.path]
        override fun makers(file: FileRec) = makers.getOrDefault(file.path.removePrefix("$ROOT/"), setOf("asli"))
        override fun makers(pkg: String) = makers.getOrDefault(pkg, setOf("asli"))
    }

    private fun find(installed: Map<String, Long> = emptyMap()) = oldDownloads(tree.library(now), claims, installed, archives)

    private fun List<Group>.entry(path: String) = flatten().single { it.at == path }
    private fun List<Group>.shown() = flatten().map { it.at }.toSet()

    /** `count` file 10 byte di zip; `extracted` di antaranya juga ada di folder `into`. */
    private fun zipped(zip: String, into: String, count: Int = 20, extracted: Int = count, prefix: String = "") {
        val file = put(zip, 5_000_000)
        zips[file.path] = (0 until count).associate { "${prefix}f$it.txt" to 10L }
        repeat(extracted) { put("$into/f$it.txt", 10) }
    }

    @Test
    fun emptyInput() = assertEquals(emptyList<Group>(), find())

    @Test
    fun anApkAlreadyInstalledIsTickedAndANewerOneIsNot() {
        apk("Download/lama.apk", 4, pkg = "a")
        apk("Download/sama.apk", 5, pkg = "b")
        apk("Download/baru.apk", 6, pkg = "c")
        val found = find(mapOf("a" to 5L, "b" to 5L, "c" to 5L))
        assertEquals(setOf("Download/lama.apk", "Download/sama.apk"), found.ticked())
        assertEquals(setOf("Download/lama.apk", "Download/sama.apk"), found.shown())
        assertEquals(Reason.Installed("Aplikasi"), found.entry("Download/sama.apk").reason)
    }

    @Test
    fun anApkFromAnotherMakerIsNotTheInstalledApp() {
        apk("Download/modif.apk", 4, pkg = "a")
        apk("Download/rusak.apk", 4, pkg = "b")
        apk("Download/lama.apk", 4, pkg = "c")
        makers += mapOf("Download/modif.apk" to setOf("lain"), "Download/rusak.apk" to null, "Download/lama.apk" to setOf("kunci lama"), "c" to setOf("kunci lama", "kunci baru"))
        val found = find(mapOf("a" to 5L, "b" to 5L, "c" to 5L))
        assertEquals("tanda tangan yang sudah diganti resmi tetap dikenali", setOf("Download/lama.apk"), found.ticked())
    }

    @Test
    fun aNewerApkFromAnotherMakerDoesNotReplaceTheOldOne() {
        apk("Download/asli.apk", 1)
        apk("Download/palsu.apk", 99)
        makers += "Download/palsu.apk" to setOf("lain")
        assertEquals(emptySet<String>(), find().ticked())
        assertFalse(claims.protected("$ROOT/Download/palsu.apk"))
    }

    @Test
    fun olderVersionsAreTickedNextToTheNewestOne() {
        apk("Download/v1.apk", 1, version = "1.0")
        apk("Download/v2.apk", 2, version = "1.5")
        apk("Documents/v3.apk", 3, version = "2.0")
        val group = find().single()
        assertEquals(setOf("Download/v1.apk", "Download/v2.apk"), group.ticked())
        val newest = group.single { it.keep }
        assertEquals("Documents/v3.apk", newest.at)
        assertEquals(Reason.KeptNewest, newest.reason)
        assertEquals(Reason.NewerVersionHere("2.0"), group.single { it.at == "Download/v1.apk" }.reason)
        assertTrue(claims.protected(newest.file.path))
    }

    @Test
    fun selectingAllTakesWhatIsOnlyOldAndLeavesTheNewestInstaller() {
        apk("Download/v1.apk", 1)
        apk("Download/v2.apk", 2)
        put("Download/lama.zip", 30_000_000, daysOld = 400)
        val found = find()
        assertEquals(setOf("Download/v1.apk", "Download/v2.apk", "Download/lama.zip"), found.shown())
        assertEquals(setOf("$ROOT/Download/v1.apk", "$ROOT/Download/lama.zip"), found.flatten().extras().map { it.path }.toSet())
    }

    @Test
    fun theVersionCodeStandsInForAMissingVersionName() {
        apk("Download/v1.apk", 1)
        apk("Download/v2.apk", 12)
        assertEquals(Reason.NewerVersionHere("12"), find().entry("Download/v1.apk").reason)
    }

    @Test
    fun anInstalledNewestVersionIsTickedInTheSameGroup() {
        apk("Download/v1.apk", 1)
        apk("Download/v2.apk", 2)
        val group = find(mapOf("com.app" to 2L)).single()
        assertEquals(setOf("Download/v1.apk", "Download/v2.apk"), group.ticked())
        assertEquals(Reason.Installed("Aplikasi"), group.single { it.at == "Download/v2.apk" }.reason)
        assertFalse(group.any { it.keep })
    }

    @Test
    fun aProtectedNewestVersionIsNotShownButStillCounts() {
        val newest = apk("Download/v2.apk", 2)
        apk("Download/v1.apk", 1)
        claims.kept += newest.path
        val found = find(mapOf("com.app" to 2L))
        assertEquals(setOf("Download/v1.apk"), found.shown())
    }

    @Test
    fun anApkPromisedAwayDoesNotMakeOthersOld() {
        claims.gone += apk("Download/v2.apk", 2).path
        apk("Download/v1.apk", 1)
        assertEquals(emptyList<Group>(), find())
    }

    @Test
    fun anUnreadableApkIsNotGuessed() {
        put("Download/com.app-1.0.apk")
        put("Download/com.app-2.0.apk")
        assertEquals(emptyList<Group>(), find(mapOf("com.app" to 99L)))
    }

    @Test
    fun anExtractedZipIsTickedAndItsFolderIsKept() {
        zipped("Download/data.zip", "Download/data")
        val found = find()
        assertEquals(setOf("Download/data.zip"), found.ticked())
        assertEquals(Reason.Extracted("data"), found.entry("Download/data.zip").reason)
        assertEquals(setOf("/storage/emulated/0/Download/data"), claims.keptFolders)
    }

    @Test
    fun wrappedAndCopyNamedZipsAreRecognised() {
        zipped("Download/a.zip", "Download/a", prefix = "a/") // folder bungkus dibuang
        zipped("Download/b.zip", "Download/b", prefix = "isi-b/") // nama bungkus lain
        zipped("Download/c (1).zip", "Download/c", prefix = "c/")
        zipped("Download/d.zip", "Download/d/d", prefix = "d/") // bungkusnya ikut diekstrak
        assertEquals(setOf("Download/a.zip", "Download/b.zip", "Download/c (1).zip", "Download/d.zip"), find().ticked())
    }

    @Test
    fun ninetyEightPercentOfTheEntriesMustBeThere() {
        zipped("Download/cukup.zip", "Download/cukup", count = 100, extracted = 98)
        zipped("Download/kurang.zip", "Download/kurang", count = 100, extracted = 97)
        zipped("Download/kecil.zip", "Download/kecil", count = 20, extracted = 19)
        assertEquals(setOf("Download/cukup.zip"), find().shown())
    }

    @Test
    fun aDifferentSizeIsNotTheSameContent() {
        zipped("Download/data.zip", "Download/data", extracted = 19)
        put("Download/data/f19.txt", 11)
        assertEquals(emptyList<Group>(), find())
    }

    @Test
    fun pathsThatClimbOutAreRejected() {
        val zip = put("Download/data.zip", 5_000_000)
        zips[zip.path] = mapOf("../a.txt" to 10L, "../b.txt" to 10L)
        put("Download/data/a.txt", 10)
        put("Download/data/b.txt", 10)
        assertEquals(emptyList<Group>(), find())
    }

    @Test
    fun unreadableAndEmptyZipsAreNotExtracted() {
        put("Download/rusak.zip")
        put("Download/rusak/a.txt", 10)
        zips[put("Download/kosong.zip").path] = emptyMap()
        put("Download/kosong/a.txt", 10)
        assertEquals(emptyList<Group>(), find())
    }

    @Test
    fun aZipWithoutARealNameIsNotComparedWithItsOwnFolder() {
        val zip = put("Download/ (1).zip")
        zips[zip.path] = mapOf("a.txt" to 10L)
        put("Download/a.txt", 10)
        assertEquals(emptyList<Group>(), find())
    }

    @Test
    fun aZipIsNotTickedWhenPartOfItsFolderIsAlreadyPromisedAway() {
        zipped("Download/data.zip", "Download/data")
        claims.gone += "/storage/emulated/0/Download/data/f3.txt"
        val found = find()
        assertEquals(Reason.Extracted("data"), found.entry("Download/data.zip").reason)
        assertEquals(emptySet<String>(), found.ticked())
    }

    @Test
    fun nothingInsideAnExtractedFolderIsSuggested() {
        zipped("Download/data.zip", "Download/data")
        put("Download/data/sisa.part", daysOld = 30)
        apk("Download/data/app.apk", 1)
        // Zip di dalam folder hasil ekstrak, sudah diekstrak juga, terdaftar lebih dulu atau belakangan.
        zipped("Download/data/dalam.zip", "Download/data/dalam")
        val found = find(mapOf("com.app" to 1L))
        assertEquals(setOf("Download/data.zip"), found.ticked())
        assertEquals(setOf("Download/data.zip"), found.shown())
    }

    @Test
    fun aZipListedBeforeItsParentStillKeepsOneCopy() {
        // dalam.zip dinilai lebih dulu dan dicentang: zip luar tidak boleh ikut dicentang.
        zipped("Download/data/dalam.zip", "Download/data/dalam")
        val outer = put("Download/data.zip", 5_000_000)
        zips[outer.path] = mapOf("dalam.zip" to 5_000_000L)
        assertEquals(setOf("Download/data/dalam.zip"), find().ticked())
    }

    @Test
    fun failedDownloadNames() {
        for (name in listOf("a.crdownload", "a.part", "a.partial", "a.download", "a.opdownload", "a.ucdownload", "A.CRDOWNLOAD")) {
            assertTrue(name, isFailedDownload(name))
        }
        for (name in listOf("a.tmp", "a.zip", "part", "a.part1.rar", "download.pdf")) assertFalse(name, isFailedDownload(name))
    }

    @Test
    fun failedDownloadsAreTickedOnlyAfterTwoDays() {
        put("Download/lama.crdownload", daysOld = 3)
        put("Download/pas.part", daysOld = 2)
        put("Download/baru.part", 90_000_000, daysOld = 1)
        val found = find()
        assertEquals(setOf("Download/lama.crdownload"), found.shown())
        assertEquals(setOf("Download/lama.crdownload"), found.ticked())
        assertEquals(Reason.FailedDownload, found.entry("Download/lama.crdownload").reason)
    }

    @Test
    fun anUnreadableDateIsNotAnOldDate() {
        // File.lastModified() mengembalikan 0 bila tanggalnya tidak terbaca.
        tree.file("Download/a.part", modified = 0)
        tree.file("Download/besar.bin", size = 90_000_000, modified = 0)
        assertEquals(emptyList<Group>(), find())
    }

    @Test
    fun oldLargeDownloadsAreShownButNeverTicked() {
        put("Download/lama.bin", 20_000_000, daysOld = 181)
        put("Download/kecil.bin", 19_999_999, daysOld = 181)
        put("Download/muda.bin", 20_000_000, daysOld = 180)
        val found = find()
        assertEquals(setOf("Download/lama.bin"), found.shown())
        assertEquals(Reason.OldDownload, found.entry("Download/lama.bin").reason)
        assertEquals(emptySet<String>(), found.ticked())
    }

    @Test
    fun onlyDownloadFoldersAreInScopeExceptForApks() {
        put("download/a.part", daysOld = 9)
        put("Downloads/b.part", daysOld = 9, storage = 1)
        put("Documents/c.part", daysOld = 9)
        put("Documents/Download/d.part", daysOld = 9)
        put("Download/.sementara/e.part", daysOld = 9)
        apk("Bluetooth/f.apk", 1, pkg = "a")
        apk("Android/data/com.x/g.apk", 1, pkg = "a")
        val found = find(mapOf("a" to 1L))
        assertEquals(setOf("download/a.part", "Downloads/b.part", "Bluetooth/f.apk"), found.shown())
    }

    @Test
    fun protectedFilesAreNeitherShownNorTicked() {
        claims.kept += put("Download/a.part", daysOld = 9).path
        claims.kept += apk("Download/b.apk", 1).path
        zipped("Download/c.zip", "Download/c")
        claims.kept += "/storage/emulated/0/Download/c.zip"
        assertEquals(emptyList<Group>(), find(mapOf("com.app" to 1L)))
        assertTrue(claims.keptFolders.isEmpty())
    }

    @Test
    fun theGroupWithMostSpaceComesFirst() {
        put("Download/kecil.bin", 30_000_000, daysOld = 200)
        put("Download/besar.bin", 90_000_000, daysOld = 200)
        apk("Download/v1.apk", 1, size = 25_000_000)
        apk("Download/v2.apk", 2, size = 25_000_000)
        assertEquals(listOf("Download/besar.bin", "Download/v2.apk", "Download/kecil.bin"), find().map { it.first().at })
    }

    @Test
    fun duplicatesAfterDownloadsNeverTakeTheExtractedCopy() {
        val zip = put("Download/foto.zip", 2_000_000)
        zips[zip.path] = mapOf("a.jpg" to 1_100_000L)
        val inside = put("Download/foto/a.jpg", 1_100_000)
        put("DCIM/Camera/a.jpg", 1_100_000)
        find()
        duplicates(tree.library(now), claims, object : Bytes {
            override fun open(file: FileRec): InputStream = ByteArray(file.size.toInt()).inputStream()
        })
        assertFalse(inside.path in claims.gone)
        assertTrue(zip.path in claims.gone)
    }

    @Test
    fun anInstallerCopiedTwiceKeepsOneCopyAcrossBothLists() {
        val first = apk("Download/app.apk", 1, size = 2_000_000)
        val second = apk("Download/app (1).apk", 1, size = 2_000_000)
        duplicates(tree.library(now), claims, object : Bytes {
            override fun open(file: FileRec): InputStream = ByteArray(file.size.toInt()).inputStream()
        })
        find(mapOf("com.app" to 1L))
        assertEquals(setOf(second.path), claims.gone)
        assertTrue(first.path in claims.kept)
    }
}
