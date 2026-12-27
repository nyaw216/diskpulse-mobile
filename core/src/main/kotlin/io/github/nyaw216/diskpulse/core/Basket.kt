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

/** Yang akan dihapus dan yang disisakan, dipastikan sekali saat lembarnya terbuka: yang dihapus persis yang tertulis di sana. */
class Doomed(picked: List<FileRec>, private val folders: List<Folder>, private val guard: Guard, groups: List<Group>) {
    /** Yang tetap tinggal di folder yang dicentang, menurut alasannya. */
    val refused: Map<Refusal, Int> = folders.flatMap { it.everyFile() }.distinct().mapNotNull { guard.refuses(it.path, false) }.groupingBy { it }.eachCount()
    private val keep = spare(groups, picked.mapTo(HashSet()) { it.path })

    // Video paling sayang kalau salah, jadi paling atas walaupun ukurannya kecil.
    val files = picked.filter { it.path in keep }.sortedWith(compareBy<FileRec> { it.kind != Kind.VIDEO }.thenByDescending { it.size })
    val spared = picked.size - files.size
    private val gone = files.mapTo(HashSet()) { it.path }

    /** Semua salinan dari tiap file, supaya satu selalu tinggal. */
    private val twins = HashMap<String, Map<String, Long>>().apply {
        for (group in groups) group.associate { it.file.path to it.file.modified }.let { same -> same.keys.forEach { put(it, same) } }
    }

    /** Bila yang dihapus persis satu folder yang dicentang, namanya lebih dikenali daripada isinya. */
    val folder = folders.filter { at -> files.all { it.path.startsWith(at.path + "/") } }.minByOrNull { it.path.length }?.takeIf { at -> emptied(at, gone, guard).any { it.path == at.path } }

    fun targets(mode: Mode): List<Target> {
        val wanted = files.map { Target(it.path, it.size, it.modified, twins = twins[it.path].orEmpty()) }
        // Yang di Sampah masih butuh foldernya untuk dikembalikan.
        return if (mode == Mode.TRASH) wanted else wanted + folders.flatMap { emptied(it, gone, guard) }.distinctBy { it.path }
    }
}
