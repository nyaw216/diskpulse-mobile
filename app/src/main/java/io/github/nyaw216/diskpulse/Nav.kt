package io.github.nyaw216.diskpulse

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nyaw216.diskpulse.core.CleanItem
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Folder
import io.github.nyaw216.diskpulse.core.Group
import io.github.nyaw216.diskpulse.core.Page
import io.github.nyaw216.diskpulse.core.WaPart

enum class Tab(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    CLEAN(R.string.tab_clean, R.drawable.ic_sparkles),
    DISK(R.string.tab_disk, R.drawable.ic_hard_drive),
    FILES(R.string.tab_files, R.drawable.ic_images),
    APPS(R.string.tab_apps, R.drawable.ic_layout_grid),
    SPEED(R.string.tab_speed, R.drawable.ic_gauge),
}

enum class FilesTab(@param:StringRes val label: Int) {
    VIDEO(R.string.files_video), PHOTO(R.string.files_photo), DOCUMENT(R.string.files_document), BIG(R.string.files_big), WHATSAPP(R.string.files_whatsapp),
    MOMENTS(R.string.files_moments), DOWNLOADS(R.string.files_downloads), TWINS(R.string.files_twins),
}

enum class Topic { CLEAN, CACHE, DISK, FILES, APPS, USAGE, HISTORY }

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
    /** Mode geser. `todo` yang belum pernah dipilah, null selama dihitung; `from` sisi asal kartu yang baru diurungkan. */
    class Sort(val files: List<FileRec>) : Over {
        var todo by mutableStateOf<List<FileRec>?>(null)
        var at by mutableIntStateOf(0)
        var from = 0f
    }
    data object AppCache : Over
}

/** Foto dan video memenuhi layar: selalu gelap dan tanpa menu. */
val Over?.bare: Boolean get() = this is Over.View || this is Over.Compare || this is Over.Sort

/** Yang ditanyakan sebelum menghapus: file pilihan, atau satu folder. */
class Asking(val files: List<FileRec>, val folder: Folder?, val page: Page, val name: String = folder?.name.orEmpty())

/** Yang akan dibersihkan, dibekukan saat tombolnya ditekan: yang dihapus persis yang tertulis di lembarnya. */
class Cleaning(val items: List<CleanItem>, val cache: Boolean, val cacheSize: Long?) {
    val total: Long get() = items.sumOf { it.size } + if (cache) cacheSize ?: 0 else 0
    val empty: Boolean get() = items.isEmpty() && !cache
}

class Nav {
    var tab by mutableStateOf(Tab.CLEAN)
    val over = mutableStateListOf<Over>()
    /** Tempat yang dilihat di Isi HP: kosong, "apps", "games", atau alamat folder. */
    var diskAt by mutableStateOf("")
    var files by mutableStateOf(FilesTab.VIDEO)
    /** Naik bila tab yang sedang dibuka ditekan lagi: daftarnya kembali ke atas. */
    var upwards by mutableIntStateOf(0)
    var whatsApp by mutableStateOf<Pair<String, WaPart>?>(null)
    var asking by mutableStateOf<Asking?>(null)
    var cleaning by mutableStateOf<Cleaning?>(null)

    fun open(screen: Over) { over += screen }

    val canGoBack: Boolean get() = over.isNotEmpty() || tab == Tab.DISK && diskAt.isNotEmpty() || tab == Tab.FILES && whatsApp != null || tab != Tab.CLEAN
}

/** Satu langkah kembali, sama untuk panah di layar dan gerakan kembali Android. */
fun Pulse.back() = with(nav) {
    when {
        over.isNotEmpty() -> over.removeAt(over.lastIndex)
        tab == Tab.DISK && diskAt.isNotEmpty() -> diskAt = parentOf(diskAt)
        tab == Tab.FILES && whatsApp != null -> { whatsApp = null; clearPicks() }
        else -> show(Tab.CLEAN)
    }
    Unit
}

fun Pulse.show(tab: Tab) {
    if (nav.tab != tab) clearPicks() else if (tab == Tab.DISK) nav.diskAt = "" else if (tab == Tab.FILES) { if (nav.whatsApp != null) { nav.whatsApp = null; clearPicks() } else nav.upwards++ }
    nav.over.clear()
    nav.tab = tab
}

fun Pulse.show(tab: FilesTab) {
    if (nav.files != tab || nav.tab != Tab.FILES) clearPicks() else nav.upwards++
    nav.over.clear()
    nav.whatsApp = null
    nav.files = tab
    nav.tab = Tab.FILES
}

/** Folder teratas penyimpanan kembali ke tampilan awal. */
fun Pulse.parentOf(at: String): String =
    if ('/' !in at || volumes.any { it.root == at.substringBeforeLast('/') } || at.substringBeforeLast('/').endsWith("/Android/media")) "" else at.substringBeforeLast('/')
