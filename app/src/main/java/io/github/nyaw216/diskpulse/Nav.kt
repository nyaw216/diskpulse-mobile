package io.github.nyaw216.diskpulse

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nyaw216.diskpulse.core.CleanItem
import io.github.nyaw216.diskpulse.core.Deck
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Folder
import io.github.nyaw216.diskpulse.core.Group
import io.github.nyaw216.diskpulse.core.Page
import io.github.nyaw216.diskpulse.core.Restored
import io.github.nyaw216.diskpulse.core.Trashed
import io.github.nyaw216.diskpulse.core.WaPart
import io.github.nyaw216.diskpulse.core.find
import io.github.nyaw216.diskpulse.core.landing

enum class Tab(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    CLEAN(R.string.tab_clean, R.drawable.ic_sparkles),
    DISK(R.string.tab_disk, R.drawable.ic_hard_drive),
    FILES(R.string.tab_files, R.drawable.ic_images),
    APPS(R.string.tab_apps, R.drawable.ic_layout_grid),
    SPEED(R.string.tab_speed, R.drawable.ic_gauge),
}

/** Kelompok di File saya. Yang `quick` cara tercepat membersihkan, sisanya semua file menurut jenisnya. */
enum class FilesTab(@param:StringRes val label: Int, @param:DrawableRes val icon: Int, val quick: Boolean) {
    TWINS(R.string.files_twins, R.drawable.ic_copy, true),
    MOMENTS(R.string.files_moments, R.drawable.ic_images, true),
    SENT(R.string.files_sent, R.drawable.ic_send, true),
    DOWNLOADS(R.string.files_downloads, R.drawable.ic_download, true),
    BIG(R.string.files_big, R.drawable.ic_file, true),
    VIDEO(R.string.files_video, R.drawable.ic_file_video, false),
    PHOTO(R.string.files_photo, R.drawable.ic_file_image, false),
    DOCUMENT(R.string.files_document, R.drawable.ic_file_text, false),
    WHATSAPP(R.string.files_whatsapp, R.drawable.ic_message_circle, false),
    /** Pencarian di semua file, dibuka dari judul File saya. */
    SEARCH(R.string.files_all, R.drawable.ic_search, false),
}

enum class Topic { CLEAN, DISK, FILES, APPS, SPEED, CACHE, USAGE, HISTORY }

/** Layar di atas kelima halaman utama. */
sealed interface Over {
    data object Past : Over
    data class PastJob(val id: Long) : Over
    data object Options : Over
    data object Locks : Over
    data object Licenses : Over
    data class Help(val topic: Topic?) : Over
    class View(val files: List<FileRec>, val start: Int) : Over
    class Compare(val group: Group) : Over
    /** Mode geser. `deck` null selama yang sudah dipilah dihitung. */
    class Sort(val files: List<FileRec>) : Over {
        var deck by mutableStateOf<Deck?>(null)
        /** Untuk mengenali yang dipilih dari sini di antara isi keranjang. */
        val own by lazy { files.toHashSet() }
        /** Naik tiap kartunya berganti, karena `Deck` sendiri tidak bisa diamati. */
        var turn by mutableIntStateOf(0)
        /** Sisi asal kartu yang baru diurungkan. */
        var from = 0f
    }
    data object AppCache : Over
    /** Semua yang dicentang. */
    data object Picked : Over
    /** Isi Sampah Android, juga yang dibuang dari Galeri. */
    class Trash : Over {
        /** Yang baru dikembalikan dan ke mana. Disimpan di sini, supaya tetap ada setelah isi yang lain dilihat. */
        var back by mutableStateOf(emptyMap<Trashed, String>())
        /** Yang gagal, untuk ditulis di barisnya sendiri. */
        var problem by mutableStateOf<Pair<Trashed, Restored>?>(null)

        /** Baris yang belum tentu terlihat, karena dijawab dari layar pratinjau. */
        var look: String? = null

        fun answer(file: Trashed, result: Restored) {
            look = file.path
            problem = if (result is Restored.Back) null else file to result
            if (result is Restored.Back) back += file to result.path
        }
    }
}

/** Foto dan video memenuhi layar: selalu gelap dan tanpa menu. */
val Over?.bare: Boolean get() = this is Over.View || this is Over.Compare || this is Over.Sort

/** Yang ditanyakan sebelum menghapus, dibekukan saat tombolnya ditekan. `folders` ikut dihapus bila isinya habis. */
class Asking(val files: List<FileRec>, val folders: List<Folder>, val page: Page)

/** Yang akan dibersihkan, dibekukan saat tombolnya ditekan: yang dihapus persis yang tertulis di lembarnya. */
class Cleaning(val items: List<CleanItem>, val cache: Boolean, val cacheSize: Long?) {
    val total: Long get() = items.sumOf { it.size } + if (cache) cacheSize ?: 0 else 0
    val empty: Boolean get() = items.isEmpty() && !cache
}

class Nav {
    var tab by mutableStateOf(Tab.CLEAN)
    val over = mutableStateListOf<Over>()
    /** Tempat yang dilihat di Isi HP: kosong, "apps", atau alamat folder. */
    var diskAt by mutableStateOf("")
    /** Kelompok yang dibuka di File saya, atau null di halaman awalnya. */
    var files by mutableStateOf<FilesTab?>(null)
    /** Naik bila tab yang sedang dibuka ditekan lagi: daftarnya kembali ke atas. */
    var upwards by mutableIntStateOf(0)
    var whatsApp by mutableStateOf<Pair<String, WaPart>?>(null)
    var asking by mutableStateOf<Asking?>(null)
    var cleaning by mutableStateOf<Cleaning?>(null)

    fun open(screen: Over) { over += screen }

    val canGoBack: Boolean get() = over.isNotEmpty() || tab != Tab.CLEAN
}

/** Satu langkah kembali, sama untuk panah di layar dan gerakan kembali Android. */
fun Pulse.back() = with(nav) {
    when {
        over.isNotEmpty() -> over.removeAt(over.lastIndex)
        tab == Tab.DISK && diskAt.isNotEmpty() -> diskAt = parentOf(entranceOf(diskAt))
        tab == Tab.FILES && whatsApp != null -> whatsApp = null
        tab == Tab.FILES && files != null -> files = null
        else -> show(Tab.CLEAN)
    }
    Unit
}

/** Menekan menu yang sedang dibuka membawa ke halaman awalnya, lalu ke atas. Pilihannya tetap ada. */
fun Pulse.show(tab: Tab) = with(nav) {
    if (this.tab == tab && over.isEmpty()) when {
        tab == Tab.DISK && diskAt.isNotEmpty() -> diskAt = ""
        tab == Tab.FILES && files != null -> { files = null; whatsApp = null }
        else -> upwards++
    }
    over.clear()
    this.tab = tab
}

fun Pulse.show(files: FilesTab) = with(nav) {
    over.clear()
    whatsApp = null
    this.files = files
    tab = Tab.FILES
}

fun Pulse.folderAt(path: String): Folder? = found?.library?.roots?.firstOrNull { path.startsWith(it.path + "/") }?.let { it.find(path.removePrefix(it.path + "/")) }

/** Membuka sebuah tempat di Isi HP. Folder yang isinya cuma satu folder lagi dilewati. */
fun Pulse.look(at: String) { nav.diskAt = folderAt(at)?.landing()?.path ?: at }

/** Baris yang tadi ditekan untuk sampai ke sini, bila ada folder yang dilewati. */
fun Pulse.entranceOf(at: String): String {
    var top = at
    while (true) {
        val up = parentOf(top)
        if (up.isEmpty() || folderAt(up)?.landing()?.path != at) return top
        top = up
    }
}

/** Folder teratas penyimpanan kembali ke tampilan awal. */
fun Pulse.parentOf(at: String): String =
    if ('/' !in at || volumes.any { it.root == at.substringBeforeLast('/') } || at.substringBeforeLast('/').endsWith("/Android/media")) "" else at.substringBeforeLast('/')
