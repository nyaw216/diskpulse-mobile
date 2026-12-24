package io.github.nyaw216.diskpulse.core

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun rec(time: String, folder: String = "Movies") = "$folder/Screen_Recording_20261224_${time}_App.mp4"
private fun shot(time: String) = "Pictures/Screenshots/Screenshot_20261224_${time}_App.jpg"
private fun photo(time: String, ext: String = "jpg") = "DCIM/Camera/IMG_20261224_$time.$ext"

class MomentsTest {
    private val tree = Tree()
    private val claims = Claims()

    private fun find(zone: ZoneId = JAKARTA, sharpness: (FileRec) -> Double? = { null }) =
        repeats(tree.library(zone = zone), claims, sharpness)

    private fun Group.reason(path: String) = single { it.at == path }.reason
    private fun Group.keeper() = single { it.keep }.at

    @Test
    fun emptyInput() {
        val found = find()
        assertEquals(emptyList<Group>(), found.moments)
        assertEquals(emptyList<Entry>(), found.shortClips)
    }

    @Test
    fun theLongestRecordingStaysAndOnlyCloseRetriesAreTicked() {
        tree.file(rec("100000"), durationMs = 90_000)
        tree.file(rec("100030"), durationMs = 20_000) // tepat 30 detik setelah yang disimpan
        tree.file(rec("100031"), durationMs = 20_000) // 31 detik: tidak dicentang
        tree.file(rec("100200"), durationMs = 2_000) // jauh, tetapi hanya 2 detik
        val moment = find().moments.single()
        assertEquals(rec("100000"), moment.keeper())
        assertEquals(setOf(rec("100030"), rec("100200")), moment.ticked())
        assertEquals(Reason.KeptLongest, moment.reason(rec("100000")))
        assertEquals(Reason.SecondsAfter(30), moment.reason(rec("100030")))
    }

    @Test
    fun recordingsJoinUpToOneHundredTwentySecondsApartInTheSameFolder() {
        tree.file(rec("100000"), durationMs = 50_000)
        tree.file(rec("100200"), durationMs = 60_000)
        tree.file(rec("100401"), durationMs = 50_000) // 121 detik
        tree.file(rec("100001", folder = "Movies/Potongan"), durationMs = 50_000)
        val moment = find().moments.single()
        assertEquals(setOf(rec("100000"), rec("100200")), moment.map { it.at }.toSet())
        assertEquals(Reason.SecondsBefore(120), moment.reason(rec("100000")))
    }

    @Test
    fun oneUnknownDurationMeansKeepTheLargestAndTickNothing() {
        for (unknown in listOf(null, 0L)) {
            val tree = Tree()
            tree.file(rec("100000"), size = 9_000_000, durationMs = 2_000)
            tree.file(rec("100005"), size = 50_000_000, durationMs = unknown)
            tree.file(rec("100007"), size = 1_000_000, durationMs = 1_000)
            val found = repeats(tree.library(), Claims())
            val moment = found.moments.single()
            assertEquals(rec("100005"), moment.keeper())
            assertEquals(Reason.KeptLargest, moment.reason(rec("100005")))
            assertEquals(emptySet<String>(), moment.ticked())
            assertEquals(emptyList<Entry>(), found.shortClips)
        }
    }

    @Test
    fun screenshotsWithinThreeSecondsKeepTheLast() {
        for (time in listOf("100000", "100003", "100005", "100009")) tree.file(shot(time))
        val moment = find().moments.single()
        assertEquals(shot("100005"), moment.keeper())
        assertEquals(Reason.KeptLast, moment.reason(shot("100005")))
        assertEquals(setOf(shot("100000"), shot("100003")), moment.ticked())
        assertEquals(Reason.SecondsBefore(5), moment.reason(shot("100000")))
    }

    @Test
    fun aCameraBurstKeepsTheSharpestWhenEveryOneIsMeasured() {
        for (time in listOf("100000", "100001", "100002")) tree.file(photo(time))
        val scores = mapOf("IMG_20261224_100000.jpg" to 3.0, "IMG_20261224_100001.jpg" to 9.0, "IMG_20261224_100002.jpg" to 5.0)
        val moment = find { scores[it.name] }.moments.single()
        assertEquals(photo("100001"), moment.keeper())
        assertEquals(Reason.KeptSharpest, moment.reason(photo("100001")))
        assertEquals(Reason.SecondsAfter(1), moment.reason(photo("100002")))
        assertEquals(setOf(photo("100000"), photo("100002")), moment.ticked())
    }

    @Test
    fun oneUnmeasuredPhotoMeansKeepTheLast() {
        for (time in listOf("100000", "100001")) tree.file(photo(time))
        val moment = find { if ("100000" in it.name) 9.0 else null }.moments.single()
        assertEquals(photo("100001"), moment.keeper())
        assertEquals(Reason.KeptLast, moment.reason(photo("100001")))
    }

    @Test
    fun aRawAndJpegPairIsOneShot() {
        tree.file(photo("100000"))
        tree.file(photo("100000", "dng"))
        tree.file(photo("110000"))
        tree.file(photo("110000", "heic"))
        assertEquals(emptyList<Group>(), find().moments)
    }

    @Test
    fun aBurstOfPairsNeverTicksTheRaw() {
        for (time in listOf("100000", "100001")) {
            tree.file(photo(time))
            tree.file(photo(time, "dng"))
        }
        assertEquals(setOf(photo("100000")), find().moments.ticked())
    }

    @Test
    fun cameraVideosAreNeverGroupedOrTicked() {
        tree.file(photo("100000", "mp4"), durationMs = 2_000)
        tree.file(photo("100001", "mp4"), durationMs = 60_000)
        val found = find()
        assertEquals(emptyList<Group>(), found.moments)
        assertEquals(listOf(photo("100000", "mp4")), found.shortClips.map { it.at })
        assertEquals(Reason.OnlySeconds(2), found.shortClips.single().reason)
        assertEquals(false, found.shortClips.single().suggested)
    }

    @Test
    fun shortClipsAreListedUpToTenSecondsAndTickedUpToThree() {
        tree.file(rec("100000"), size = 5, durationMs = 3_000)
        tree.file(rec("110000"), size = 4, durationMs = 3_001)
        tree.file(rec("120000"), size = 3, durationMs = 10_000)
        tree.file(rec("130000"), size = 9, durationMs = 10_001)
        tree.file(rec("140000"), size = 8, durationMs = null)
        tree.file(rec("150000"), size = 7, durationMs = 0)
        tree.file("Movies/klip.mp4", durationMs = 1_000) // bukan perekam
        val clips = find().shortClips
        assertEquals(listOf(rec("100000"), rec("110000"), rec("120000")), clips.map { it.at })
        assertEquals(setOf(rec("100000")), clips.ticked())
    }

    @Test
    fun chatFilesAreNeverGrouped() {
        val at = millis("2026-12-24T10:00:00")
        tree.file("Download/IMG-20261224-WA0001.jpg", taken = at)
        tree.file("Download/IMG-20261224-WA0002.jpg", taken = at)
        tree.file("Download/VID-20261224-WA0003.mp4", taken = at, durationMs = 1_000)
        val found = find()
        assertEquals(emptyList<Group>(), found.moments)
        assertEquals(emptyList<Entry>(), found.shortClips)
    }

    @Test
    fun pixelPhotosUseTheTimeAndroidRecorded() {
        val pixel = "DCIM/Camera/PXL_20261224_031112345.jpg"
        tree.file(pixel, taken = millis("2026-12-24T10:11:13"))
        tree.file(photo("101112"))
        assertEquals(setOf(photo("101112")), find().moments.ticked())
    }

    @Test
    fun theUsersTimeZoneDecidesWhatNameTimesMean() {
        tree.file("DCIM/Camera/PXL_20261224_031112345.jpg", taken = millis("2026-12-24T10:11:13"))
        tree.file(photo("101112"))
        assertEquals(emptyList<Group>(), find(ZoneId.of("UTC")).moments)
    }

    @Test
    fun theModifiedTimeIsNeverUsedForGrouping() {
        tree.file("DCIM/Camera/PXL_20261224_031112345.jpg", modified = 1000)
        tree.file("DCIM/Camera/PXL_20261224_031113345.jpg", modified = 1000)
        assertEquals(emptyList<Group>(), find().moments)
    }

    @Test
    fun aBurstAcrossMidnightIsStillABurst() {
        tree.file("DCIM/Camera/IMG_20261231_235959.jpg")
        tree.file("DCIM/Camera/IMG_20270101_000001.jpg")
        assertEquals(setOf("DCIM/Camera/IMG_20261231_235959.jpg"), find().moments.ticked())
    }

    @Test
    fun skippedDaylightSavingHourCountsAsRealSeconds() {
        tree.file("DCIM/Camera/IMG_20260308_015959.jpg")
        tree.file("DCIM/Camera/IMG_20260308_030001.jpg")
        assertEquals(1, find(ZoneId.of("America/New_York")).moments.size)
    }

    @Test
    fun repeatedDaylightSavingHourIsNotGuessedFromTheName() {
        val newYork = ZoneId.of("America/New_York")
        // Dua jepretan berselang satu jam yang namanya terlihat berselang satu detik.
        val first = "DCIM/Camera/IMG_20261101_013000.jpg"
        val second = "DCIM/Camera/IMG_20261101_013001.jpg"
        tree.file(first, taken = 1_793_511_000_000)
        tree.file(second, taken = 1_793_514_601_000)
        assertEquals(emptyList<Group>(), find(newYork).moments)
        val unrecorded = Tree()
        unrecorded.file(first)
        unrecorded.file(second)
        assertEquals(emptyList<Group>(), repeats(unrecorded.library(zone = newYork), Claims()).moments)
    }

    @Test
    fun filesPromisedAwayAreSkippedAndProtectedOnesAreNotTicked() {
        val gone = tree.file(shot("100002"))
        val promised = tree.file(shot("100000"))
        tree.file(shot("100001"))
        claims.gone += gone.path
        claims.kept += promised.path
        val moment = find().moments.single()
        assertEquals(shot("100001"), moment.keeper())
        assertEquals(emptySet<String>(), moment.ticked())
    }

    @Test
    fun hiddenAndAppFoldersAreLeftAlone() {
        for (folder in listOf("Pictures/.cache", "Android/data/com.x/files", "Android/media/com.x/shots")) {
            tree.file("$folder/Screenshot_20261224_100000_App.jpg")
            tree.file("$folder/Screenshot_20261224_100001_App.jpg")
            tree.file("$folder/Screen_Recording_20261224_100000_App.mp4", durationMs = 1_000)
        }
        val found = find()
        assertEquals(emptyList<Group>(), found.moments)
        assertEquals(emptyList<Entry>(), found.shortClips)
    }

    @Test
    fun resultsAreRecordedForTheNextList() {
        val old = tree.file(shot("100000"))
        val last = tree.file(shot("100001"))
        val clip = tree.file(rec("120000"), durationMs = 1_000)
        find()
        assertEquals(setOf(last.path), claims.kept)
        assertEquals(setOf(old.path, clip.path), claims.gone)
    }

    @Test
    fun momentsWithMoreSpaceComeFirst() {
        tree.file(shot("100000"), size = 10)
        tree.file(shot("100001"), size = 10)
        tree.file(shot("110000"), size = 500)
        tree.file(shot("110001"), size = 500)
        assertEquals(listOf(shot("110001"), shot("100001")), find().moments.map { it.keeper() })
    }

    @Test
    fun aDuplicateKeeperSurvivesTheBurstRule() {
        val first = tree.file(shot("100000"), size = 1_100_000)
        tree.file(shot("100001"), size = 1_200_000)
        tree.file("Download/salinan.jpg", size = 1_100_000)
        val bytes = object : Bytes {
            override fun open(file: FileRec) = ByteArray(file.size.toInt()).inputStream()
        }
        val library = tree.library()
        duplicates(library, claims, bytes)
        val moment = repeats(library, claims).moments.single()
        assertEquals(emptySet<String>(), moment.ticked())
        assertTrue(first.path !in claims.gone)
    }

    @Test
    fun sixtyThousandFilesStayUnderThreeSeconds() {
        val big = Tree()
        for (i in 0 until 20_000) {
            val time = "%02d%02d%02d".format(i / 3600, i / 60 % 60, i % 60)
            big.file("DCIM/Camera/IMG_20261224_$time.jpg")
            big.file("Movies/Screen_Recording_20261223_${time}_App.mp4", durationMs = 5_000)
            big.file("Download/dokumen laporan nomor $i.pdf")
        }
        val library = big.library()
        val started = System.nanoTime()
        val named = library.files.count { parseName(it.name) != null }
        val found = repeats(library, Claims())
        val seconds = (System.nanoTime() - started) / 1e9
        assertEquals(40_000, named)
        assertEquals(2, found.moments.size)
        assertTrue("$seconds detik", seconds < 3)
    }
}
