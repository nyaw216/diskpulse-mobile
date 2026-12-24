package io.github.nyaw216.diskpulse.core

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val HEX = "0a1b2c3d4e5f60718293a4b5c6d7e8f9"

class NamesTest {
    private fun check(source: Source, at: String?, vararg names: String) {
        for (name in names) {
            assertEquals(name, ShotName(source, at?.let(LocalDateTime::parse)), parseName(name))
        }
    }

    @Test
    fun cameraNamesCarryTheirLocalTime() = check(
        Source.CAMERA, "2026-12-24T10:11:12",
        "IMG20261224101112.jpg", "IMG20261224101112_01.jpg", "VID20261224101112.mp4",
        "20261224_101112.jpg", "20261224_101112(0).jpg", "20261224_101112_001.jpg", "20261224_101112.dng",
        "IMG_20261224_101112.jpg", "IMG_20261224_101112_HDR.jpg", "VID_20261224_101112.mp4", "IMG_20261224_101112.JPG",
    )

    @Test
    fun pixelNamesAreUtcSoTheyCarryNoTime() = check(
        Source.CAMERA, null,
        "PXL_20261224_101112345.jpg", "PXL_20261224_101112345.MP.jpg", "PXL_20261224_101112345.mp4",
        "PXL_20261224_101112345.BURST-01.jpg",
    )

    @Test
    fun screenshots() = check(
        Source.SCREENSHOT, "2026-12-24T10:11:12",
        "Screenshot_2026-12-24-10-11-12-99_$HEX.jpg",
        "Screenshot_20261224_101112_AppName.jpg", "Screenshot_20261224_101112_Samsung Internet.jpg",
        "Screenshot_2026-12-24-10-11-12-123_com.app.name.jpg",
        "Screenshot_20261224-101112.png", "Screenshot_20261224_101112.jpg",
    )

    @Test
    fun screenRecordings() = check(
        Source.RECORDER, "2026-12-24T10:11:12",
        "Record_2026-12-24-10-11-12_$HEX.mp4",
        "Screen_Recording_20261224_101112_App.mp4", "Screenrecorder-2026-12-24-10-11-12-123.mp4",
        "Screen_recording_20261224_101112.webm", "screen-20261224-101112.mp4",
    )

    @Test
    fun whatsappNamesCarryNoTime() = check(Source.CHAT, null, "IMG-20261224-WA0001.jpg", "VID-20261224-WA0001.mp4")

    @Test
    fun unknownOrImpossibleNamesAreNotGuessed() {
        val names = listOf(
            "", "liburan.mp4", "IMG_1234.jpg", "laporan akhir tahun 2026.pdf",
            "IMG_20261324_101112.jpg", "IMG-20261324-WA0001.jpg", "20261224_251112.jpg", "20260230_101112.jpg",
            "PXL_20261324_101112345.jpg",
            // Hasil edit atau salinan: kalau ikut dikenali, ia bisa dianggap jepretan beruntun dari aslinya.
            "20261224_101112~2.jpg", "IMG_20261224_101112 (1).jpg", "Screenshot_20261224_101112_App~2.jpg",
            "Screen_Recording_20261224_101112_App~2.mp4", "PXL_20261224_101112345.PORTRAIT.jpg",
            "20261224_101112.pdf", "IMG_20261224_101112.jpg.crdownload",
        )
        for (name in names) assertNull(name, parseName(name))
    }
}
