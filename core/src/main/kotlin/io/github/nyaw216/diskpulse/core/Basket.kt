package io.github.nyaw216.diskpulse.core

/** Pilihan setelah penyimpanan diperiksa ulang. Yang hilang atau berubah tidak ikut, sisanya memakai catatan yang baru. */
fun stillPicked(picked: Map<String, FileRec>, files: List<FileRec>): Map<String, FileRec> {
    if (picked.isEmpty()) return emptyMap()
    // Alamat baru disusun bila ukurannya cocok, supaya puluhan ribu file tidak menahan layar.
    val sizes = picked.values.mapTo(HashSet()) { it.size }
    return files.filter { it.size in sizes }.associateBy { it.path }.filter { (path, file) -> picked[path]?.let { it.size == file.size && it.modified == file.modified } == true }
}

/** Jumlah file di tiap folder, termasuk di dalam subfoldernya. */
fun perFolder(files: Collection<FileRec>): Map<Folder, Int> {
    val counts = HashMap<Folder, Int>()
    for (file in files) {
        var at: Folder? = file.folder
        while (at != null) {
            counts.merge(at, 1, Int::plus)
            at = at.parent
        }
    }
    return counts
}

/** Folder ini dan subfoldernya yang habis bila `gone` dihapus, yang terdalam lebih dulu. Yang masih menyimpan sesuatu, misalnya file di Sampah, harus tetap ada. */
fun emptied(folder: Folder, gone: Set<String>, guard: Guard): List<Target> {
    val empty = ArrayList<Target>()
    fun clears(at: Folder): Boolean = (at.folders.map(::clears).all { it } && at.readable && at.others == 0 && at.files.all { it.path in gone } && guard.refuses(at.path, false) == null)
        .also { if (it) empty += Target(at.path, 0, 0, folder = true) }
    clears(folder)
    return empty
}
