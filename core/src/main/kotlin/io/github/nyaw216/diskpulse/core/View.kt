package io.github.nyaw216.diskpulse.core

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private val UNITS = listOf("B", "KB", "MB", "GB", "TB")

/** 1 GB = 1.000 MB seperti Setelan Android, supaya angkanya cocok saat dibandingkan. */
fun size(bytes: Long, locale: Locale): String {
    var value = max(0L, bytes).toDouble()
    var unit = 0
    while (value >= 999.5 && unit < UNITS.lastIndex) {
        value /= 1000
        unit++
    }
    val number = NumberFormat.getInstance(locale)
    number.maximumFractionDigits = if (unit < 2 || value >= 100) 0 else if (unit == 2) (if (value < 10) 1 else 0) else if (value >= 10) 1 else 2
    return "${number.format(value)}\u00A0${UNITS[unit]}"
}

fun duration(ms: Long): String {
    val total = ms / 1000
    val (h, m, s) = Triple(total / 3600, total % 3600 / 60, total % 60)
    return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, s) else "%d:%02d".format(Locale.ROOT, m, s)
}

enum class Slow { HOT, BUSY, SAVER, FULL, UPTIME, FINE }

/** Satu penyebab yang disebut lebih dulu. `busy`: banyaknya aplikasi yang membebani. Ruang baru dihitung bila memang hampir habis. */
fun slowCause(thermal: Int, busy: Int, saver: Boolean, uptimeDays: Int, free: Long, total: Long): Slow = when {
    thermal >= 2 -> Slow.HOT
    busy > 0 -> Slow.BUSY
    saver -> Slow.SAVER
    free < min(total / 20, 5_000_000_000) -> Slow.FULL
    uptimeDays > 14 -> Slow.UPTIME
    else -> Slow.FINE
}

/** Yang boleh dihapus dari pilihan: bila satu kelompok kembar terpilih semuanya, salinan utamanya ditinggal. */
fun spare(twins: List<Group>, picked: Set<String>): Set<String> =
    picked - twins.filter { group -> group.all { it.file.path in picked } }.mapNotNull { group -> group.firstOrNull { it.keep }?.file?.path }.toSet()

/** Kembaran yang masih berlaku setelah penyimpanan diperiksa ulang. Yang hilang atau berubah bukan salinan lagi, dan yang tinggal sendiri tidak punya kembaran. */
fun stillTwins(twins: List<Group>, files: List<FileRec>): List<Group> {
    val here = stillPicked(twins.flatten().associate { it.file.path to it.file }, files)
    return twins.map { group -> group.mapNotNull { entry -> here[entry.file.path]?.let { entry.copy(file = it) } } }.filter { it.size > 1 }
}

/** Data milik penyimpan media Android. Di Android lama, jumlahnya ikut memuat semua file pribadi, sehingga terhitung dua kali. */
fun withoutShared(data: Long, shared: Long): Long = if (data > shared / 10 * 8) (data - shared).coerceAtLeast(0) else data
