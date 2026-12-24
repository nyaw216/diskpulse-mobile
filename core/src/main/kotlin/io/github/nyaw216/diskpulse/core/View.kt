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

data class Cell<T>(val of: T, val x: Float, val y: Float, val w: Float, val h: Float)

/** Membagi persegi panjang sesuai ukuran, dengan kotak sedekat mungkin ke bujur sangkar (Bruls, Huizing, van Wijk). */
fun <T> squarify(blocks: List<T>, width: Float, height: Float, sizeOf: (T) -> Long): List<Cell<T>> {
    val sorted = blocks.filter { sizeOf(it) > 0 }.sortedByDescending(sizeOf)
    val cells = ArrayList<Cell<T>>(sorted.size)
    val scale = width.toDouble() * height / sorted.sumOf(sizeOf)
    var x = 0.0
    var y = 0.0
    var w = width.toDouble()
    var h = height.toDouble()
    var from = 0
    while (from < sorted.size && w > 0 && h > 0) {
        val side = min(w, h)
        val first = sizeOf(sorted[from]) * scale
        var to = from
        var area = 0.0
        var shape = Double.MAX_VALUE
        while (to < sorted.size) {
            val here = sizeOf(sorted[to]) * scale
            val next = area + here
            val worst = max(side * side * first / (next * next), next * next / (side * side * here))
            if (worst > shape) break
            area = next
            shape = worst
            to++
        }
        val thick = area / side
        var along = 0.0
        for (of in sorted.subList(from, to)) {
            val long = sizeOf(of) * scale / thick
            cells += if (w >= h) Cell(of, x.toFloat(), (y + along).toFloat(), thick.toFloat(), long.toFloat()) else Cell(of, (x + along).toFloat(), y.toFloat(), long.toFloat(), thick.toFloat())
            along += long
        }
        if (w >= h) { x += thick; w -= thick } else { y += thick; h -= thick }
        from = to
    }
    return cells
}

enum class Slow { FULL, HOT, SAVER, UPTIME, UNUSED_APPS, FINE }

/** Satu penyebab utama, yang pertama cocok. `thermal` dari PowerManager: 2 berarti Android sudah mengurangi kecepatan. */
fun slowCause(free: Long, total: Long, thermal: Int, saver: Boolean, uptimeDays: Int, unusedApps: Long): Slow = when {
    total > 0 && free < total / 10 -> Slow.FULL
    thermal >= 2 -> Slow.HOT
    saver -> Slow.SAVER
    uptimeDays > 14 -> Slow.UPTIME
    unusedApps >= 1_000_000_000 -> Slow.UNUSED_APPS
    else -> Slow.FINE
}

/** Yang boleh dihapus dari pilihan: bila satu kelompok kembar terpilih semuanya, salinan utamanya ditinggal. */
fun spare(twins: List<Group>, picked: Set<String>): Set<String> =
    picked - twins.filter { group -> group.all { it.file.path in picked } }.mapNotNull { group -> group.firstOrNull { it.keep }?.file?.path }.toSet()

/** Data milik penyimpan media Android. Di Android lama, jumlahnya ikut memuat semua file pribadi, sehingga terhitung dua kali. */
fun withoutShared(data: Long, shared: Long): Long = if (data > shared / 10 * 8) (data - shared).coerceAtLeast(0) else data
