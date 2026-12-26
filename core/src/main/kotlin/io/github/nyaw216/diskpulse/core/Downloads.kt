package io.github.nyaw216.diskpulse.core

import java.util.Locale

data class ApkInfo(val pkg: String, val label: String, val versionCode: Long, val versionName: String?)

interface Archives {
    /** Null bila APK tidak terbaca. */
    fun apk(file: FileRec): ApkInfo?

    /** Alamat di dalam zip ke ukuran asli, file saja. Null bila tidak terbaca. */
    fun zip(file: FileRec): Map<String, Long>?

    /** Tanda tangan pembuatnya, termasuk yang lama bila pernah diganti resmi. Null bila tidak terbaca. */
    fun makers(file: FileRec): Set<String>?
    fun makers(pkg: String): Set<String>?
}

private const val DAY = 86_400_000L
private const val FAILED_AFTER = 2 * DAY
private const val OLD_AFTER = 180 * DAY
private const val OLD_SIZE = 20_000_000L
private val FAILED = setOf("crdownload", "part", "partial", "download", "opdownload", "ucdownload")

fun isFailedDownload(name: String): Boolean = name.substringAfterLast('.', "").lowercase(Locale.ROOT) in FAILED

private fun inScope(file: FileRec): Boolean {
    if (file.isHidden()) return false
    val top = file.dirs[0]
    return top.equals("Download", true) || top.equals("Downloads", true) ||
        (file.kind == Kind.APK && !top.equals("Android", true))
}

/** Semua file di bawah `folder`, alamat relatifnya ke ukuran. */
private fun sizes(folder: Folder, prefix: String = "", into: HashMap<String, Long> = HashMap()): Map<String, Long> {
    for (file in folder.files) into[prefix + file.name] = file.size
    for (child in folder.folders) sizes(child, prefix + child.name + "/", into)
    return into
}

/** Folder di sebelah `zip` yang memuat minimal 98% isinya, dengan alamat dan ukuran yang sama. */
private fun extractedTo(zip: FileRec, archives: Archives): Folder? {
    val stem = zip.name.substringBeforeLast('.')
    val names = listOf(stem, stem.replace(COPY, "")).filter { it.isNotBlank() }
    val folders = zip.folder.folders.filter { it.name in names }
    if (folders.isEmpty()) return null // zip tidak perlu dibuka
    val entries = runCatching { archives.zip(zip) }.getOrNull()?.filterKeys { !it.startsWith("__MACOSX/") }
    if (entries.isNullOrEmpty() || entries.keys.any { ".." in it.split('/') }) return null
    val top = entries.keys.first().substringBefore('/') + "/"
    val unwrapped = if (entries.keys.all { it.startsWith(top) }) entries.mapKeys { it.key.removePrefix(top) } else null
    return folders.firstOrNull { folder ->
        val there = sizes(folder)
        listOfNotNull(entries, unwrapped).any { wanted ->
            wanted.count { (path, size) -> there[path] != size } <= wanted.size * 2 / 100
        }
    }
}

/** Unduhan yang sudah tidak diperlukan. `installed`: nama paket ke versionCode yang terpasang. */
fun oldDownloads(lib: Library, claims: Claims, installed: Map<String, Long>, archives: Archives): List<Group> {
    val mine = lib.files.filter { inScope(it) && it.path !in claims.gone }
    val groups = ArrayList<Group>()

    // Zip lebih dulu, supaya folder hasil ekstraknya sudah terlindung sebelum aturan lain berjalan.
    for (file in mine) {
        if (file.ext != "zip" || claims.protected(file.path)) continue
        val folder = extractedTo(file, archives) ?: continue
        val inside = folder.path + "/"
        val intact = claims.gone.none { it.startsWith(inside) }
        val group = listOf(Entry(file, Reason.Extracted(folder.name), suggested = intact))
        if (intact) claims.keptFolders += folder.path
        claims.record(group) // langsung, supaya zip berikutnya melihatnya
        groups += group
    }

    val apks = mine.filter { it.kind == Kind.APK }
        .mapNotNull { file -> runCatching { archives.apk(file) }.getOrNull()?.let { file to it } }
        .toMap()

    // Nama paket bisa dipakai siapa saja. Yang membuktikan pembuatnya sama hanya tanda tangannya.
    val signed = HashMap<FileRec, Set<String>>()
    fun makers(file: FileRec) = signed.getOrPut(file) { runCatching { archives.makers(file) }.getOrNull().orEmpty() }

    fun installedEntry(file: FileRec): Entry? {
        val apk = apks[file] ?: return null
        val have = installed[apk.pkg] ?: return null
        return if (apk.versionCode <= have && archives.makers(apk.pkg).orEmpty().any { it in makers(file) }) Entry(file, Reason.Installed(apk.label), suggested = true) else null
    }

    for (same in apks.entries.groupBy { it.value.pkg }.values) {
        // Yang terlindung ikut dibandingkan (ia tetap ada), tetapi tidak ditampilkan.
        val newest = same.maxWith(compareBy({ it.value.versionCode }, { it.key.modified }))
        val top = newest.value
        val older = same.filter { it.value.versionCode < top.versionCode && !claims.protected(it.key.path) && makers(it.key).any { maker -> maker in makers(newest.key) } }
        if (older.isEmpty()) continue
        val version = top.versionName?.ifBlank { null } ?: top.versionCode.toString()
        val keeper = if (claims.protected(newest.key.path)) {
            null
        } else {
            installedEntry(newest.key) ?: Entry(newest.key, Reason.KeptNewest, keep = true)
        }
        groups += listOfNotNull(keeper) + older.map {
            installedEntry(it.key) ?: Entry(it.key, Reason.NewerVersionHere(version), suggested = true)
        }
    }

    val shown = groups.flatten().mapTo(HashSet()) { it.file }
    for (file in mine) {
        if (file in shown || claims.protected(file.path)) continue
        // Tanggal 0 artinya tidak terbaca, bukan tahun 1970.
        val age = if (file.modified > 0) lib.now - file.modified else 0L
        val entry = if (isFailedDownload(file.name)) {
            if (age > FAILED_AFTER) Entry(file, Reason.FailedDownload, suggested = true) else null
        } else {
            installedEntry(file)
                ?: if (age > OLD_AFTER && file.size >= OLD_SIZE) Entry(file, Reason.OldDownload) else null
        }
        if (entry != null) groups += listOf(entry)
    }

    groups.forEach(claims::record)
    return groups.largestFirst()
}
