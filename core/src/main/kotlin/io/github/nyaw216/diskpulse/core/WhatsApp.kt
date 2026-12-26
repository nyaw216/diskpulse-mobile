package io.github.nyaw216.diskpulse.core

/** Isi WhatsApp menurut asalnya. `sent`: salinan yang dibuat WhatsApp saat mengirim. */
enum class WaPart(val sent: Boolean = false) { SENT_VIDEO(true), SENT_PHOTO(true), SENT_DOCUMENT(true), VIDEO, PHOTO, DOCUMENT, VOICE, AUDIO, STICKER }

private val PARTS = mapOf(
    "video" to WaPart.VIDEO, "animated gifs" to WaPart.VIDEO, "images" to WaPart.PHOTO, "documents" to WaPart.DOCUMENT,
    "voice notes" to WaPart.VOICE, "video notes" to WaPart.VOICE, "audio" to WaPart.AUDIO, "stickers" to WaPart.STICKER,
)
private val SENT = mapOf(WaPart.VIDEO to WaPart.SENT_VIDEO, WaPart.PHOTO to WaPart.SENT_PHOTO, WaPart.DOCUMENT to WaPart.SENT_DOCUMENT, WaPart.AUDIO to WaPart.SENT_DOCUMENT)

/** Satu aplikasi WhatsApp. Folder Media bisa lebih dari satu bila aplikasinya memakai dua akun. */
class WhatsApp(val pkg: String, val media: List<Folder>, val databases: List<Folder>) {
    val parts: Map<WaPart, List<FileRec>> by lazy {
        val found = java.util.EnumMap<WaPart, MutableList<FileRec>>(WaPart::class.java)
        for (folder in media.flatMap { it.folders }) {
            val part = PARTS[folder.name.lowercase().removePrefix("whatsapp ").removePrefix("business ")] ?: continue
            val sent = folder.folders.filter { it.name.equals("Sent", ignoreCase = true) }
            fun add(to: WaPart, files: List<FileRec>) { files.ifEmpty { null }?.let { found.getOrPut(to) { ArrayList() } += it } }
            sent.forEach { add(SENT[part] ?: part, it.everyFile()) }
            add(part, folder.files.filter { !it.downloading } + (folder.folders - sent.toSet()).flatMap { it.everyFile() })
        }
        found
    }
}

/** Tempat baru di Android/media, dan tempat lama di folder teratas (HP yang pindah dari Android 10). */
fun whatsApps(roots: List<Folder>): List<WhatsApp> {
    val places = LinkedHashMap<String, MutableList<Folder>>()
    for (root in roots) {
        root.find("Android/media")?.folders?.filter { it.name.startsWith("com.whatsapp") }?.sortedBy { it.name }?.forEach { places.getOrPut(it.name) { ArrayList() } += it }
        root.find("WhatsApp")?.let { places.getOrPut("com.whatsapp") { ArrayList() } += it }
        root.find("WhatsApp Business")?.let { places.getOrPut("com.whatsapp.w4b") { ArrayList() } += it }
    }
    return places.map { (pkg, tops) -> WhatsApp(pkg, tops.flatMap { it.named("Media") }, tops.flatMap { it.named("Databases") }) }
}

private fun Folder.named(name: String, depth: Int = 4): List<Folder> =
    folders.flatMap { if (it.name == name) listOf(it) else if (depth > 1) it.named(name, depth - 1) else emptyList() }

private val BACKUP = Regex("""msgstore.*\.db(\.crypt\d+)?""")
private val DATED = Regex("""msgstore-\d{4}-\d{2}-\d{2}\.\d+\.db(\.crypt\d+)?""")

/** Cadangan chat paling baru di tiap folder. Tidak pernah boleh dihapus. */
fun latestBackups(apps: List<WhatsApp>): Set<String> =
    apps.flatMap { it.databases }.mapNotNullTo(HashSet()) { folder -> folder.files.filter { BACKUP.matches(it.name) }.maxByOrNull { it.modified }?.path }

fun oldBackups(app: WhatsApp): List<FileRec> = app.databases.flatMap { folder -> folder.files.filter { DATED.matches(it.name) } }.sortedByDescending { it.modified }
