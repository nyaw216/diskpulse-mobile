package io.github.nyaw216.diskpulse.core

/** Layanan sebuah aplikasi yang mulai atau berhenti. `pkg` null: HP dimulai ulang, jadi semuanya berhenti. */
class Beat(val pkg: String?, val service: String, val on: Boolean, val at: Long)

/** Aplikasi yang layanannya belum berhenti. */
fun running(beats: List<Beat>): Set<String> {
    val on = HashSet<Pair<String, String>>()
    for (beat in beats.sortedBy { it.at }) {
        val pkg = beat.pkg
        if (pkg == null) on.clear() else if (beat.on) on += pkg to beat.service else on -= pkg to beat.service
    }
    return on.mapTo(HashSet()) { it.first }
}

/** Lamanya layanan tiap aplikasi berjalan sejak `from`, dalam milidetik. Layanan yang bersamaan dihitung sekali. */
fun served(beats: List<Beat>, from: Long, now: Long): Map<String, Long> {
    val on = HashMap<String, HashSet<String>>()
    val since = HashMap<String, Long>()
    val total = HashMap<String, Long>()
    fun ends(pkg: String, at: Long) {
        val lasted = at - maxOf(since.remove(pkg) ?: return, from)
        if (lasted > 0) total.merge(pkg, lasted, Long::plus)
    }
    for (beat in beats.sortedBy { it.at }) {
        val pkg = beat.pkg
        if (pkg == null) {
            since.keys.toList().forEach { ends(it, beat.at) }
            on.clear()
            continue
        }
        val services = on.getOrPut(pkg) { HashSet() }
        if (beat.on) {
            services += beat.service
            since.putIfAbsent(pkg, beat.at)
        } else if (services.remove(beat.service) && services.isEmpty()) ends(pkg, beat.at)
    }
    since.keys.toList().forEach { ends(it, now) }
    return total
}

/** Yang dikerjakan sebuah aplikasi di belakang layar hari ini: lamanya dalam milidetik dan data yang dipakainya dalam byte. */
class Load(val pkg: String, val running: Boolean, val service: Long, val data: Long)

/** Yang membebani HP saja. Yang sedang berjalan di atas, lalu yang paling lama. */
fun heavy(loads: List<Load>): List<Load> = loads.filter { it.running || it.service >= 10 * 60_000 || it.data >= 20_000_000 }
    .sortedWith(compareByDescending<Load> { it.running }.thenByDescending { it.service }.thenByDescending { it.data })
