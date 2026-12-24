package io.github.nyaw216.diskpulse.core

import java.time.DateTimeException
import java.time.LocalDateTime

enum class Source { SCREENSHOT, RECORDER, CAMERA, CHAT, OTHER }

data class ShotName(val source: Source, val at: LocalDateTime?)

private class Format(val source: Source, pattern: String, val utc: Boolean = false) {
    val regex = Regex(pattern, RegexOption.IGNORE_CASE)
}

private const val IMAGE = """\.(?:jpe?g|png|webp|heic)"""
private const val SHOT = """\.(?:jpe?g|heic|heif|dng|mp4|mov|3gp)"""
private const val DASHED = """(20\d\d(?:-\d\d){5})"""
private const val COMPACT = """(20\d{6}[_-]\d{6})"""

// Akhiran sengaja sempit: hasil edit ("~2") atau salinan (" (1)") tidak boleh dikira jepretan beruntun dari aslinya.
private val FORMATS = listOf(
    Format(Source.CHAT, """(?:IMG|VID)-(20\d{6})-WA\d+\.(?:jpe?g|png|webp|mp4|3gp)"""),
    Format(Source.CAMERA, """(?:IMG|VID)(20\d{12})(?:_\d\d)?$SHOT"""),
    Format(Source.CAMERA, """(?:IMG|VID)_(20\d{6}_\d{6})(?:_HDR)?$SHOT"""),
    Format(Source.CAMERA, """(20\d{6}_\d{6})(?:\(\d+\)|_\d{3})?$SHOT"""),
    Format(Source.CAMERA, """PXL_(20\d{6}_\d{6})\d{3}(?:\.MP|\.BURST-\d+)?$SHOT""", utc = true),
    Format(Source.SCREENSHOT, """Screenshot_$DASHED-\d{2,3}_[\w.]+$IMAGE"""),
    Format(Source.SCREENSHOT, """Screenshot_$COMPACT(?:_[^~()]+)?$IMAGE"""),
    Format(Source.RECORDER, """Record_${DASHED}_[0-9a-f]{32}\.mp4"""),
    Format(Source.RECORDER, """Screen_?Recording_$COMPACT(?:_[^~()]+)?\.(?:mp4|webm)"""),
    Format(Source.RECORDER, """screen-$COMPACT\.mp4"""),
    Format(Source.RECORDER, """Screenrecorder-$DASHED-\d+\.mp4"""),
)

/** Null bila formatnya tidak dikenal. `at` null bila nama tidak memuat waktu lokal. */
fun parseName(name: String): ShotName? {
    // Saringan murah: semua format minimal 19 huruf dan diawali salah satu huruf ini.
    if (name.length < 19 || name[0].lowercaseChar() !in "ivsrp2") return null
    for (format in FORMATS) {
        val found = format.regex.matchEntire(name) ?: continue
        val digits = found.groupValues[1].filter { it in '0'..'9' }
        fun part(from: Int, length: Int = 2) = digits.substring(from, from + length).toInt()
        val dated = digits.length == 8 // WhatsApp: tanggal saja
        val at = try {
            LocalDateTime.of(
                part(0, 4), part(4), part(6),
                if (dated) 0 else part(8), if (dated) 0 else part(10), if (dated) 0 else part(12),
            )
        } catch (e: DateTimeException) {
            return null
        }
        return ShotName(format.source, at.takeUnless { dated || format.utc })
    }
    return null
}
