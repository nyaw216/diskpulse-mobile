package io.github.nyaw216.diskpulse.core

import java.time.ZoneId
import java.util.Locale

enum class Kind { VIDEO, PHOTO, AUDIO, DOCUMENT, ARCHIVE, APK, OTHER }

private val KINDS: Map<String, Kind> = buildMap {
    fun put(kind: Kind, names: String) = names.split(' ').forEach { put(it, kind) }
    put(Kind.VIDEO, "mp4 mkv mov avi webm m4v wmv flv 3gp 3g2 ts m2ts mpg mpeg")
    put(Kind.PHOTO, "jpg jpeg png gif bmp webp heic heif avif dng raw cr2 nef arw tif tiff")
    put(Kind.AUDIO, "mp3 wav flac m4a aac ogg opus amr wma mid")
    put(Kind.DOCUMENT, "pdf doc docx xls xlsx ppt pptx odt ods odp rtf txt csv epub")
    put(Kind.ARCHIVE, "zip rar 7z tar gz tgz bz2 xz")
    put(Kind.APK, "apk apks xapk apkm")
}

private fun extOf(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

fun kindOf(name: String): Kind = KINDS[extOf(name)] ?: Kind.OTHER

/** Folder hasil pemindaian. Nama folder teratas adalah alamat lengkapnya, misalnya `/storage/emulated/0`. */
class Folder(val name: String, val parent: Folder?) {
    val folders = ArrayList<Folder>(0)
    val files = ArrayList<FileRec>(0)

    /** Jumlah seluruh isinya, termasuk di dalam subfolder. */
    var size = 0L
    var count = 0

    /** False bila isinya tidak bisa didaftar. */
    var readable = true

    /** Isi lain yang tidak dihitung: file di Sampah, penanda `.nomedia`, tautan, dan sejenisnya. */
    var others = 0

    /** Benar-benar tidak berisi apa pun, termasuk di dalam subfoldernya. */
    val empty: Boolean get() = readable && others == 0 && files.isEmpty() && folders.all { it.empty }

    val path: String get() = if (parent == null) name else parent.path + "/" + name
    val root: Folder get() = parent?.root ?: this
}

/** Satu file. `modified` dalam milidetik. Alamatnya disusun dari foldernya, supaya ratusan ribu file tetap ringan di memori. */
class FileRec(val folder: Folder, val name: String, val size: Long, val modified: Long) {
    val path: String get() = folder.path + "/" + name
    val ext: String get() = extOf(name)
    val kind: Kind get() = kindOf(name)

    /** Hasil pemeriksaan ulang memakai catatan yang baru, padahal filenya masih yang itu juga. */
    override fun equals(other: Any?) = this === other || other is FileRec && name == other.name && size == other.size && modified == other.modified && folder.path == other.folder.path
    override fun hashCode() = name.hashCode()
}

/** Yang diketahui Android tentang foto atau video ini. Null bila tidak tercatat; `taken` waktu diambil dalam milidetik. */
class Media(val id: Long, val durationMs: Long?, val taken: Long?)

/** Semua yang dibutuhkan untuk menilai file, tanpa menyentuh Android. File di Sampah dan yang belum selesai diunduh tidak ada di `files`. */
class Library(
    /** Folder teratas tiap penyimpanan. Yang pertama selalu memori internal. */
    val roots: List<Folder>,
    val files: List<FileRec>,
    val media: Map<String, Media>,
    val now: Long,
    val zone: ZoneId,
)

/** Alasan yang ditampilkan di bawah nama file. Kalimatnya disusun halaman dalam bahasa pengguna. */
sealed interface Reason {
    // Momen yang sama dan klip pendek
    data object KeptLongest : Reason
    data object KeptLargest : Reason
    data object KeptLast : Reason
    data object KeptSharpest : Reason
    /** Dimulai bersamaan dengan yang disimpan (selisih di bawah satu detik). */
    data object SameTime : Reason
    data class SecondsBefore(val seconds: Long) : Reason
    data class SecondsAfter(val seconds: Long) : Reason
    data class OnlySeconds(val seconds: Long) : Reason

    // File kembar
    data object KeptMain : Reason
    data object ExactCopy : Reason
    /** Sama persis, tetapi keduanya mungkin memang dipakai di tempatnya. */
    data object ExactCopyInUse : Reason
    data object ExactCopyOtherStorage : Reason

    // Unduhan lama
    data class Installed(val app: String) : Reason
    data class NewerVersionHere(val version: String) : Reason
    data object KeptNewest : Reason
    data class Extracted(val folder: String) : Reason
    data object FailedDownload : Reason
    data object OldDownload : Reason
}

/** Satu file di sebuah daftar. `suggested`: ikut tercentang oleh Pilih otomatis. `keep`: yang disimpan dari kelompoknya. */
data class Entry(
    val file: FileRec,
    val reason: Reason? = null,
    val suggested: Boolean = false,
    val keep: Boolean = false,
)

/** Yang ikut tercentang oleh Pilih semua dan Pilih sisanya: semuanya, kecuali yang disimpan. */
fun List<Entry>.extras(): List<FileRec> = filter { !it.keep }.map { it.file }

/** Kelompok yang dibandingkan bersama, atau satu file sendirian. */
typealias Group = List<Entry>

/** Yang sudah dijanjikan daftar lain, supaya dua daftar tidak bersama-sama menghabiskan semua salinan. Isinya alamat file. */
class Claims {
    val gone = HashSet<String>()
    val kept = HashSet<String>()
    /** Folder hasil ekstrak yang membuat arsipnya boleh dihapus. */
    val keptFolders = HashSet<String>()

    fun protected(path: String): Boolean {
        if (path in kept) return true
        var at = path.lastIndexOf('/')
        while (at > 0 && keptFolders.isNotEmpty()) {
            val folder = path.substring(0, at)
            if (folder in keptFolders) return true
            at = folder.lastIndexOf('/')
        }
        return false
    }

    fun record(group: Group) {
        for (entry in group) {
            if (entry.suggested) gone += entry.file.path else if (group.size > 1) kept += entry.file.path
        }
    }
}

/** Kelompok dengan ruang paling banyak di atas. */
fun List<Group>.largestFirst(): List<Group> = sortedByDescending { group -> group.sumOf { it.file.size } }

/** Alamat relatif terhadap penyimpanannya, tanpa garis miring di depan. Kosong untuk folder teratas. */
val Folder.relative: String get() = if (parent == null) "" else if (parent.parent == null) name else parent.relative + "/" + name
val FileRec.root: Folder get() = folder.root
