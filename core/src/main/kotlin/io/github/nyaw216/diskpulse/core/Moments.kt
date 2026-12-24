package io.github.nyaw216.diskpulse.core

import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs

class Repeats(val moments: List<Group>, val shortClips: List<Entry>)

/** Ringkasan satu gambar: ketajamannya, dan terang tiap petak dari 16 × 16 petak (0 sampai 255). */
class Look(val sharpness: Double, val tiles: IntArray)

/** Seberapa jauh dua gambar boleh berbeda: rata-rata semua petak, dan petak yang paling berbeda. */
private class Likeness(val average: Int, val most: Int) {
    fun of(a: Look?, b: Look?): Boolean {
        if (a == null || b == null || a.tiles.size != b.tiles.size) return false
        var sum = 0
        for (i in a.tiles.indices) abs(a.tiles[i] - b.tiles[i]).let { if (it > most) return false; sum += it }
        return sum <= average * a.tiles.size
    }
}

/** Dua tangkapan layar obrolan sekilas mirip padahal isinya lain, jadi harus nyaris sama. */
private val SCREEN = Likeness(3, 30)
/** Tangan bergerak sedikit di antara dua jepretan. */
private val HANDHELD = Likeness(20, 120)

private const val RECORDING_GAP = 120_000L
private const val RETRY_GAP = 30_000L
private const val BURST_GAP = 3_000L
private const val ACCIDENT = 3_000L
private const val SHORT = 10_000L
private val RAW = setOf("dng", "raw", "cr2", "nef", "arw")
private val RENDERED = setOf("jpg", "jpeg", "heic", "heif")

/** `start` null bila waktunya tidak pasti, `duration` null bila tidak tercatat. */
private class Shot(val file: FileRec, val source: Source, val start: Long?, val duration: Long?)

/** Jam yang terulang atau terlompati saat pergantian waktu musim panas tidak menunjuk satu saat. */
private fun instant(at: LocalDateTime, zone: ZoneId): Long? =
    zone.rules.getValidOffsets(at).singleOrNull()?.let { at.toEpochSecond(it) * 1000 }

private val FileRec.shotStem: Pair<Folder, String> get() = folder to name.substringBeforeLast('.')

private fun read(lib: Library, claims: Claims): List<Shot> {
    val named = lib.files.mapNotNull { file ->
        if (file.kind != Kind.PHOTO && file.kind != Kind.VIDEO) return@mapNotNull null
        val name = parseName(file.name) ?: return@mapNotNull null
        if (file.isOffLimits()) null else file to name
    }
    // RAW yang punya JPEG kembarannya adalah jepretan yang sama: cukup JPEG-nya yang dinilai.
    val rendered = named.mapNotNullTo(HashSet()) { (file, _) -> file.shotStem.takeIf { file.ext in RENDERED } }
    return named.mapNotNull { (file, name) ->
        val path = file.path
        if (path in claims.gone || (file.ext in RAW && file.shotStem in rendered)) return@mapNotNull null
        val media = lib.media[path]
        val start = name.at?.let { instant(it, lib.zone) } ?: media?.taken?.takeIf { it > 0 }
        Shot(file, name.source, start, media?.durationMs?.takeIf { it > 0 })
    }
}

/** Rangkaian yang jarak antar tetangganya paling lama `gap`, per `key`. Hanya yang berisi dua atau lebih. */
private fun chains(shots: List<Shot>, gap: Long, key: (FileRec) -> Any): List<List<Shot>> {
    val out = ArrayList<List<Shot>>()
    for (same in shots.filter { it.start != null }.groupBy { key(it.file) }.values) {
        val sorted = same.sortedWith(compareBy<Shot> { it.start }.thenBy { it.file.name })
        var from = 0
        for (i in 1..sorted.size) {
            if (i < sorted.size && sorted[i].start!! - sorted[i - 1].start!! <= gap) continue
            if (i - from > 1) out += sorted.subList(from, i)
            from = i
        }
    }
    return out
}

private fun distance(shot: Shot, keeper: Shot): Reason {
    val gap = shot.start!! - keeper.start!!
    val seconds = (abs(gap) + 500) / 1000
    return when {
        abs(gap) < 1000 -> Reason.SameTime
        gap < 0 -> Reason.SecondsBefore(seconds)
        else -> Reason.SecondsAfter(seconds)
    }
}

/** Rangkaian yang dekat waktunya belum tentu berisi hal yang sama: dipotong di tempat gambarnya berganti. */
private fun split(chain: List<Shot>, looks: Map<FileRec, Look>, limit: Likeness): List<List<Shot>> {
    val out = ArrayList<List<Shot>>()
    var from = 0
    for (i in 1..chain.size) {
        if (i < chain.size && limit.of(looks[chain[i - 1].file], looks[chain[i].file])) continue
        if (i - from > 1) out += chain.subList(from, i)
        from = i
    }
    return out
}

private fun recording(chain: List<Shot>, claims: Claims, looks: Map<FileRec, Look>): Group {
    val known = chain.all { it.duration != null }
    val keeper = chain.maxWith(compareBy<Shot> { if (known) it.duration!! else 0L }.thenBy { it.file.size })
    return listOf(Entry(keeper.file, if (known) Reason.KeptLongest else Reason.KeptLargest, keep = true)) +
        chain.filter { it !== keeper }.map {
            val retry = known && (it.duration!! <= ACCIDENT || abs(it.start!! - keeper.start!!) <= RETRY_GAP && HANDHELD.of(looks[it.file], looks[keeper.file]))
            Entry(it.file, distance(it, keeper), suggested = retry && !claims.protected(it.file.path))
        }
}

private fun burst(chain: List<Shot>, claims: Claims, looks: Map<FileRec, Look>, limit: Likeness, keeper: Shot, why: Reason): Group =
    listOf(Entry(keeper.file, why, keep = true)) + chain.filter { it !== keeper }.map {
        Entry(it.file, distance(it, keeper), suggested = limit.of(looks[it.file], looks[keeper.file]) && !claims.protected(it.file.path))
    }

/**
 * Rekaman yang diulang, jepretan beruntun, dan klip sangat pendek.
 * `look` dipanggil sekali untuk semua file yang berdekatan waktunya; yang tidak terbaca tidak pernah disebut sama.
 */
fun repeats(lib: Library, claims: Claims, look: (List<FileRec>) -> Map<FileRec, Look> = { emptyMap() }): Repeats {
    val shots = read(lib, claims)
    fun of(source: Source, kind: Kind) = shots.filter { it.source == source && it.file.kind == kind }

    val recorded = chains(of(Source.RECORDER, Kind.VIDEO), RECORDING_GAP) { it.folder }
    val screens = chains(of(Source.SCREENSHOT, Kind.PHOTO), BURST_GAP) { it.folder }
    val photos = chains(of(Source.CAMERA, Kind.PHOTO), BURST_GAP) { it.folder to it.ext }
    val looks = look((recorded + screens + photos).flatMap { chain -> chain.map { it.file } })
    val moments = (
        recorded.map { recording(it, claims, looks) } +
            screens.flatMap { split(it, looks, SCREEN) }.map { burst(it, claims, looks, SCREEN, it.last(), Reason.KeptLast) } +
            // Dibalik supaya nilai yang seri jatuh ke yang paling akhir.
            photos.flatMap { split(it, looks, HANDHELD) }.map { burst(it, claims, looks, HANDHELD, it.asReversed().maxBy { shot -> looks.getValue(shot.file).sharpness }, Reason.KeptSharpest) }
        ).largestFirst()

    val grouped = moments.flatten().mapTo(HashSet()) { it.file }
    val shortClips = (of(Source.RECORDER, Kind.VIDEO) + of(Source.CAMERA, Kind.VIDEO))
        .filter { it.duration != null && it.duration <= SHORT && it.file !in grouped }
        .map {
            val length = it.duration!!
            val accident = it.source == Source.RECORDER && length <= ACCIDENT
            val seconds = if (length < 1000) 0 else (length + 500) / 1000
            Entry(it.file, Reason.OnlySeconds(seconds), suggested = accident && !claims.protected(it.file.path))
        }
        .sortedByDescending { it.file.size }

    moments.forEach(claims::record)
    shortClips.forEach { claims.record(listOf(it)) }
    return Repeats(moments, shortClips)
}
