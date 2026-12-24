package io.github.nyaw216.diskpulse.core

/** Aturan Bersihkan. Yang tidak `safe` ada akibatnya, jadi tidak pernah tercentang sendiri. */
enum class Rule(val safe: Boolean) { APK(true), FAILED(true), STATUS(true), EMPTY(true), OLD_BACKUP(false), TRASH(false), LEFTOVER(false) }

/** `owner`: nama paket aplikasi pemiliknya, bila ada. */
class CleanItem(val rule: Rule, val owner: String?, val targets: List<Target>) {
    val size = targets.sumOf { it.size }
    /** Tetap sama setelah pemindaian ulang, supaya centang tidak hilang. */
    val id = "$rule ${owner.orEmpty()}"
}

/** Hanya yang ada di sini yang boleh ditawarkan. Daftar yang dikembalikan sudah lolos penjaga, jadi angkanya sama dengan yang bisa dihapus. */
fun cleanables(roots: List<Folder>, trash: List<Trashed>, downloads: List<Group>, guard: Guard, installed: (String) -> Boolean): List<CleanItem> {
    val found = ArrayList<CleanItem>()
    fun offer(rule: Rule, owner: String?, targets: List<Target>) {
        targets.filter { guard.refuses(it.path, it.automatic) == null }.ifEmpty { null }?.let { found += CleanItem(rule, owner, it) }
    }
    fun files(rule: Rule, files: List<FileRec>) = files.map { Target(it.path, it.size, it.modified, automatic = rule.safe, group = rule.name) }
    fun folder(rule: Rule, folder: Folder) = Target(folder.path, 0, 0, folder = true, automatic = rule.safe, group = rule.name)

    val suggested = downloads.flatten().filter { it.suggested }
    offer(Rule.APK, null, files(Rule.APK, suggested.filter { it.reason is Reason.Installed }.map { it.file }))
    offer(Rule.FAILED, null, files(Rule.FAILED, suggested.filter { it.reason == Reason.FailedDownload }.map { it.file }))

    val apps = whatsApps(roots)
    for (app in apps) {
        val statuses = app.media.flatMap { it.folders }.filter { it.name == ".Statuses" }.flatMap { it.everyFile() }.filter { it.name != ".nomedia" }
        offer(Rule.STATUS, app.pkg, files(Rule.STATUS, statuses))
    }
    offer(Rule.EMPTY, null, roots.flatMap(::emptyFolders).map { folder(Rule.EMPTY, it) })

    for (app in apps) offer(Rule.OLD_BACKUP, app.pkg, files(Rule.OLD_BACKUP, oldBackups(app)))
    offer(Rule.TRASH, null, trash.map { Target(it.path, it.size, it.modified, group = Rule.TRASH.name) })
    val leftovers = roots.mapNotNull { it.find("Android/media") }.flatMap { it.folders }.groupBy { it.name }
    for ((pkg, folders) in leftovers) {
        // Media WhatsApp masih dicari orang yang memasangnya lagi.
        if (!installed(pkg) && !pkg.startsWith("com.whatsapp") && '.' in pkg && folders.any { it.size > 0 }) {
            offer(Rule.LEFTOVER, pkg, folders.flatMap { top -> files(Rule.LEFTOVER, top.everyFile()) + top.inside().map { folder(Rule.LEFTOVER, it) } })
        }
    }
    return found
}

/** Folder ini dan semua subfoldernya, yang terdalam lebih dulu. */
fun Folder.inside(): List<Folder> = folders.flatMap { it.inside() } + this

private fun emptyFolders(at: Folder): List<Folder> = at.folders.flatMap {
    when {
        it.name.startsWith(".") || at.parent == null && it.name == "Android" -> emptyList()
        it.empty -> it.inside()
        else -> emptyFolders(it)
    }
}

/** Null bila ada isinya yang boleh dihapus. Folder yang seluruh isinya ditolak disebut memakai alasan isinya. */
fun Guard.refuses(folder: Folder): Refusal? {
    refuses(folder.path, automatic = false)?.let { return it }
    var why: Refusal? = null
    val some = folder.hasFile { file -> refuses(file.path, automatic = false).let { if (why == null) why = it; it == null } }
    return if (some) null else why
}

/** Yang akan dihapus dari satu folder: isinya, lalu foldernya bila dihapus permanen. Yang ditolak penjaga tidak ikut. */
fun targetsOf(folder: Folder, guard: Guard, mode: Mode): List<Target> {
    val files = folder.everyFile().filter { guard.refuses(it.path, false) == null }.map { Target(it.path, it.size, it.modified) }
    if (mode == Mode.TRASH) return files
    val gone = files.mapTo(HashSet()) { it.path }
    val folders = ArrayList<Target>()
    // Yang masih menyimpan sesuatu, misalnya file di Sampah, tidak dijanjikan: foldernya memang harus tetap ada.
    fun clears(at: Folder): Boolean = (at.folders.map(::clears).all { it } && at.readable && at.others == 0 && at.files.all { it.path in gone } && guard.refuses(at.path, false) == null)
        .also { if (it) folders += Target(at.path, 0, 0, folder = true) }
    clears(folder)
    return files + folders
}
