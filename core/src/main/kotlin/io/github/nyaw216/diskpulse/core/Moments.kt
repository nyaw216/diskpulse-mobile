package io.github.nyaw216.diskpulse.core

import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs

class Repeats(val moments: List<Group>, val shortClips: List<Entry>)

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

private fun recording(chain: List<Shot>, claims: Claims): Group {
    val known = chain.all { it.duration != null }
    val keeper = chain.maxWith(compareBy<Shot> { if (known) it.duration!! else 0L }.thenBy { it.file.size })
    return listOf(Entry(keeper.file, if (known) Reason.KeptLongest else Reason.KeptLargest, keep = true)) +
        chain.filter { it !== keeper }.map {
            val retry = known && (abs(it.start!! - keeper.start!!) <= RETRY_GAP || it.duration!! <= ACCIDENT)
            Entry(it.file, distance(it, keeper), suggested = retry && !claims.protected(it.file.path))
        }
}

private fun burst(chain: List<Shot>, claims: Claims, sharpness: (FileRec) -> Double?): Group {
    val scores = chain.map { shot -> sharpness(shot.file)?.takeUnless { it.isNaN() } }
    val measured = scores.all { it != null }
    // Dibalik supaya nilai yang seri jatuh ke yang paling akhir.
    val keeper = chain[if (measured) chain.indices.reversed().maxBy { scores[it]!! } else chain.lastIndex]
    return listOf(Entry(keeper.file, if (measured) Reason.KeptSharpest else Reason.KeptLast, keep = true)) +
        chain.filter { it !== keeper }.map {
            Entry(it.file, distance(it, keeper), suggested = !claims.protected(it.file.path))
        }
}

/** Rekaman yang diulang, jepretan beruntun, dan klip sangat pendek. */
fun repeats(lib: Library, claims: Claims, sharpness: (FileRec) -> Double? = { null }): Repeats {
    val shots = read(lib, claims)
    fun of(source: Source, kind: Kind) = shots.filter { it.source == source && it.file.kind == kind }

    val moments = (
        chains(of(Source.RECORDER, Kind.VIDEO), RECORDING_GAP) { it.folder }.map { recording(it, claims) } +
            chains(of(Source.SCREENSHOT, Kind.PHOTO), BURST_GAP) { it.folder }.map { burst(it, claims) { null } } +
            chains(of(Source.CAMERA, Kind.PHOTO), BURST_GAP) { it.folder to it.ext }.map { burst(it, claims, sharpness) }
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
