package io.github.nyaw216.diskpulse.core

enum class Refusal {
    /** Bukan di dalam penyimpanan bersama. */
    OUTSIDE,
    LOCKED,
    /** Milik Android atau aplikasi lain. */
    SYSTEM,
    /** Folder bawaan seperti DCIM. Isinya boleh dipilih, foldernya tidak. */
    MAIN_FOLDER,
    LATEST_BACKUP,
    /** Tempat file pribadi, tidak pernah dibersihkan otomatis. */
    PERSONAL,
}

private val MAIN = setOf(
    "dcim", "dcim/camera", "pictures", "movies", "music", "download", "documents", "alarms", "audiobooks",
    "notifications", "podcasts", "ringtones", "recordings", "lost.dir",
)
private val PERSONAL = setOf("dcim", "pictures", "movies", "music", "documents", "recordings", "audiobooks", "podcasts")
private val CURRENT_BACKUP = Regex("""msgstore\.db(\.crypt\d+)?""")

/** Satu-satunya pintu sebelum menghapus. Nama file di penyimpanan Android tidak membedakan huruf besar dan kecil. */
class Guard(roots: List<String>, locked: Collection<String> = emptySet(), latestBackups: Collection<String> = emptySet()) {
    private val roots = roots.map { it.lowercase() }
    private val locked = locked.map { it.lowercase() }
    private val backups = latestBackups.mapTo(HashSet()) { it.lowercase() }

    /** Penjaga yang sama dengan daftar kunci yang sekarang. */
    fun with(locked: Collection<String>) = Guard(roots, locked, backups)

    /** Null bila boleh. `automatic`: ditawarkan sebagai aman, bukan dipilih sendiri oleh pengguna. */
    fun refuses(path: String, automatic: Boolean): Refusal? {
        val asked = path.lowercase()
        val root = roots.firstOrNull { asked.startsWith("$it/") } ?: return Refusal.OUTSIDE
        // Folder Sampah Android 17 ada tepat di bawah penyimpanan, dan menyimpan alamat asal filenya.
        val relative = asked.substring(root.length + 1).removePrefix("$TRASH_FOLDER/")
        val at = "$root/$relative"
        val parts = relative.split('/')
        if ('\u0000' in at || parts.any { it.isEmpty() || it == "." || it == ".." }) return Refusal.OUTSIDE
        if (locked.any { at == it || at.startsWith("$it/") || it.startsWith("$at/") }) return Refusal.LOCKED
        if (parts[0] == "android" && (parts.size < 3 || parts[1] != "media")) return Refusal.SYSTEM
        if (relative in MAIN) return Refusal.MAIN_FOLDER
        if (at in backups || CURRENT_BACKUP.matches(parts.last())) return Refusal.LATEST_BACKUP
        if (automatic && (parts[0] in PERSONAL || parts[0] == "android" && ".statuses" !in parts)) return Refusal.PERSONAL
        return null
    }
}
