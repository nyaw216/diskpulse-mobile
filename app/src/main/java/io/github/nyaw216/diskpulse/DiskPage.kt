package io.github.nyaw216.diskpulse

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Folder
import io.github.nyaw216.diskpulse.core.Kind
import io.github.nyaw216.diskpulse.core.Refusal
import io.github.nyaw216.diskpulse.core.downloading
import io.github.nyaw216.diskpulse.core.everyFile
import io.github.nyaw216.diskpulse.core.find
import io.github.nyaw216.diskpulse.core.hasFile
import io.github.nyaw216.diskpulse.core.perFolder
import io.github.nyaw216.diskpulse.core.refuses
import io.github.nyaw216.diskpulse.core.relative
import io.github.nyaw216.diskpulse.core.shown
import io.github.nyaw216.diskpulse.core.withoutShared
import kotlinx.coroutines.launch

/** File yang tidak di dalam folder mana pun, dikumpulkan jadi satu tempat. Tanpa garis miring, jadi kembali langsung ke awal. */
private const val LOOSE = "loose"
private const val FEW = 5
private const val CHAT_BACKUP = "msgstore"

/** Folder bawaan Android disebut dengan nama yang dikenal orang. Hanya di folder teratas penyimpanan. */
private val KNOWN = mapOf(
    "DCIM" to (R.string.folder_camera to R.drawable.ic_camera),
    "Pictures" to (R.string.folder_pictures to R.drawable.ic_file_image),
    "Movies" to (R.string.folder_movies to R.drawable.ic_file_video),
    "Music" to (R.string.folder_music to R.drawable.ic_music),
    "Download" to (R.string.folder_downloads to R.drawable.ic_download),
    "Documents" to (R.string.folder_documents to R.drawable.ic_file_text),
    "Recordings" to (R.string.folder_recordings to R.drawable.ic_mic),
)

/** Folder WhatsApp yang namanya tidak menjelaskan isinya. */
private val IN_WHATSAPP = mapOf("Databases" to R.string.folder_chats, "Sent" to R.string.folder_sent, ".Statuses" to R.string.folder_status)

/** Satu baris di layar awal. `pkg`: media milik aplikasi itu. `lock`: alasan tidak bisa disentuh. `says` dan `go`: yang terjadi bila ditekan. */
private class Node(
    val id: String, val name: String, val size: Long, val zone: Zone, @param:DrawableRes val icon: Int = R.drawable.ic_folder, val pkg: String? = null,
    @param:StringRes val lock: Int? = null, @param:StringRes val says: Int = R.string.open, val go: Pulse.() -> Unit = { look(id) },
)

/** Folder milik aplikasi yang sudah tidak terpasang disebut sisanya, karena nama paketnya tidak dikenal orang. */
private fun List<AppInfo>?.mediaOwner(pkg: String, words: Resources) = this?.firstOrNull { it.pkg == pkg }?.label ?: nameWithoutApp(pkg).let { if (it == pkg && this != null) words.getString(R.string.clean_leftover) else it }

/** Nama yang sama di barisnya dan di judul halamannya. */
private fun Pulse.nameOf(path: String, words: Resources): String {
    val roots = found?.library?.roots.orEmpty()
    val name = path.substringAfterLast('/')
    val parent = path.substringBeforeLast('/')
    val media = parent.endsWith("/Android/media")
    if (!media && roots.none { it.path == parent }) return IN_WHATSAPP[name]?.takeIf { path.contains("/WhatsApp") }?.let(words::getString) ?: name
    val said = if (media) apps.mediaOwner(name, words) else KNOWN[name]?.let { words.getString(it.first) } ?: name
    val card = if (roots.size > 1) found?.volumes?.firstOrNull { path.startsWith(it.root + "/") }?.name?.let { " ($it)" }.orEmpty() else ""
    return said + card
}

@StringRes
fun refusalText(refusal: Refusal): Int = when (refusal) {
    Refusal.LOCKED -> R.string.why_locked
    Refusal.MAIN_FOLDER -> R.string.why_main
    Refusal.LATEST_BACKUP -> R.string.why_backup
    Refusal.OUTSIDE, Refusal.SYSTEM, Refusal.PERSONAL -> R.string.why_system
}

private fun zoneOf(folder: Folder): Zone = folder.relative.split('/').let { parts -> if (parts[0] == "Android" || parts.any { it.startsWith(".") }) Zone.APP else Zone.MINE }

/** Semua aplikasi yang ukurannya terbaca, dari yang terbesar. Foto dan video yang ikut tercatat di aplikasi media milik Android tidak dihitung dua kali. */
private fun Pulse.sizedApps(): List<AppInfo> {
    val found = found ?: return emptyList()
    val shared = found.volumes.firstOrNull { it.primary }?.root.let { root -> found.library.roots.filter { it.path == root }.sumOf { it.size } + found.trash.filter { root != null && it.path.startsWith("$root/") }.sumOf { it.size } }
    return apps.orEmpty().filter { it.size != null }.map { if (it.pkg.endsWith(".providers.media.module")) it.withData(withoutShared(it.size!!.data, shared)) else it }.sortedByDescending { it.size!!.total }
}

/** Baris layar awal, dari yang terbesar. Jumlahnya selalu sama dengan yang terpakai, dan yang terkunci di belakang. */
private fun Pulse.nodes(words: Resources): List<Node> {
    val found = found ?: return emptyList()
    val nodes = ArrayList<Node>()
    for (root in found.library.roots) {
        for (folder in root.folders) {
            if (folder.name != "Android") {
                if (folder.count > 0) nodes += Node(folder.path, nameOf(folder.path, words), folder.size, zoneOf(folder), KNOWN[folder.name]?.second ?: R.drawable.ic_folder)
                continue
            }
            // Media aplikasi, seperti WhatsApp, diangkat ke sini supaya tidak tersembunyi di dalam folder bernama Android.
            val media = folder.find("media")?.folders.orEmpty()
            for (one in media) if (one.count > 0) nodes += Node(one.path, nameOf(one.path, words), one.size, Zone.APP, pkg = one.name)
            val rest = folder.size - media.sumOf { it.size }
            if (rest > 0) nodes += Node(folder.path, nameOf(folder.path, words), rest, Zone.APP, lock = R.string.why_system)
        }
    }
    val loose = found.library.roots.sumOf { root -> root.files.sumOf { it.size } }
    if (loose > 0) nodes += Node(LOOSE, words.getString(R.string.loose_files), loose, Zone.MINE, R.drawable.ic_file)
    val trash = found.trash.sumOf { it.size }
    if (trash > 0) nodes += Node("trash", words.getString(R.string.clean_trash), trash, Zone.MINE, R.drawable.ic_trash_2) { nav.open(Over.Trash) }
    val primary = found.volumes.any { it.primary }
    val apps = if (primary) sizedApps() else emptyList()
    if (apps.isNotEmpty()) nodes += Node("apps", words.getString(R.string.tab_apps), apps.sumOf { it.size!!.total }, Zone.APP, R.drawable.ic_layout_grid)
    val rest = found.volumes.sumOf { it.total - it.free } - nodes.sumOf { it.size }
    // Di kartu memori, selisih di bawah 1 MB hanya catatan milik format kartunya.
    if (rest > if (primary) 0 else 1_000_000) nodes += if (usageAllowed || !primary) Node("system", words.getString(R.string.zone_system), rest, Zone.SYSTEM, R.drawable.ic_smartphone, lock = R.string.why_rest)
    else Node("apps", words.getString(R.string.apps_and_system), rest, Zone.SYSTEM, R.drawable.ic_layout_grid)
    return nodes.sortedWith(compareBy<Node> { it.lock != null }.thenByDescending { it.size })
}

@Composable
fun DiskPage() {
    val pulse = LocalPulse.current
    val at = pulse.nav.diskAt
    val words = LocalResources.current
    val holder = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        val title = when (at) {
            "" -> t(R.string.tab_disk)
            "apps" -> t(if (pulse.usageAllowed) R.string.tab_apps else R.string.apps_and_system)
            LOOSE -> t(R.string.loose_files)
            else -> remember(at, pulse.found, pulse.apps, words) { pulse.nameOf(pulse.entranceOf(at), words) }
        }
        if (at.isEmpty()) TitleBar(title, help = Topic.DISK) { Refresh() }
        else TitleBar(title, back = true, help = Topic.DISK)
        if (at.isEmpty()) VolumeTabs()
        Fresh({ pulse.checking || pulse.counting }, pulse::check, Modifier.weight(1f).fillMaxWidth()) {
            when {
                !pulse.filesAllowed -> NeedFiles()
                pulse.found == null && pulse.failed -> Failed()
                pulse.found == null || pulse.apps == null -> Checking()
                else -> holder.SaveableStateProvider(at) {
                    when (at) {
                        "" -> Home()
                        "apps" -> AppList()
                        else -> FolderView(at)
                    }
                }
            }
        }
        // Di daftar aplikasi tidak ada file yang bisa dicentang.
        val folder = remember(at, pulse.found) { pulse.folderAt(at) }
        if (at != "apps") PickBar(here = remember(at, folder) { { at.isEmpty() || pulse.picked.values.any { if (folder == null) it.folder.parent == null else it.folder.within(folder) } } })
    }
}

private fun Folder.within(top: Folder): Boolean = this === top || parent?.within(top) == true

/** Layar 840 dp ke atas: kepala di kiri, daftar di kanan. Di bawahnya satu kolom yang tidak lebih lebar dari 720 dp. */
@Composable
private fun Panes(head: @Composable () -> Unit, list: LazyListScope.() -> Unit) {
    val pulse = LocalPulse.current
    val state = rememberLazyListState()
    val seen = remember { pulse.nav.upwards }
    LaunchedEffect(pulse.nav.upwards) { if (pulse.nav.upwards != seen) state.scrollToItem(0) }
    if (LocalConfiguration.current.screenWidthDp >= 840) Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(.42f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 12.dp, bottom = 24.dp)) { head() }
        LazyColumn(Modifier.weight(.58f).fillMaxHeight().bar(state), state, PaddingValues(start = 12.dp, end = 24.dp, bottom = 24.dp), content = list)
    } else Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize().bar(state), state, PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            item { head() }
            list()
        }
    }
}

@Composable
private fun Home() {
    val pulse = LocalPulse.current
    val words = LocalResources.current
    val volumes = pulse.found!!.volumes
    val nodes = remember(pulse.found, volumes, pulse.apps, pulse.usageAllowed) { pulse.nodes(words) }
    val used = volumes.sumOf { it.total - it.free }
    val total = volumes.sumOf { it.total }
    // Yang terkunci punya kartu sendiri, supaya baris teratas selalu bisa dibuka.
    val (open, locked) = remember(nodes) { nodes.partition { it.lock == null } }
    // Delapan teratas. Sisanya dilipat, kecuali bila hanya satu.
    val shown = remember(open) { if (open.size <= 9) open else open.take(8) }
    val small = open.subList(shown.size, open.size)
    val smallSize = small.sumOf { it.size }
    val biggest = open.firstOrNull()?.size ?: 1
    var more by rememberSaveable { mutableStateOf(false) }
    fun slices(some: List<Node>, ink: Ink) = some.map { it.size to ink.of(it.zone) }
    val slices = slices(shown, ink) + (if (small.isEmpty()) emptyList() else listOf(smallSize to ink.used)) + slices(locked, ink)
    Panes(head = {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
            Text(t(R.string.used, sz(used)), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            Whole(slices, used, total)
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Muted(t(R.string.of_total, sz(total)), Modifier.padding(end = 12.dp))
                Muted(t(R.string.free, sz(total - used)))
            }
        }
    }) {
        if (nodes.isEmpty()) item { Blank(R.drawable.ic_folder_open, t(R.string.folder_empty)) }
        if (open.isNotEmpty()) item {
            Sheet {
                for ((n, node) in shown.withIndex()) key(node.id) {
                    if (n > 0) Split(66.dp)
                    HomeRow(node, node.size.toFloat() / biggest)
                }
                if (small.isNotEmpty()) {
                    Split(66.dp)
                    Fold(t(R.string.small_rest), smallSize, smallSize.toFloat() / biggest, R.drawable.ic_ellipsis, more) { more = !more }
                    if (more) for (node in small) key(node.id) {
                        Split(66.dp)
                        HomeRow(node, node.size.toFloat() / biggest)
                    }
                }
            }
        }
        if (locked.isNotEmpty()) item {
            Sheet(Modifier.padding(top = 12.dp)) {
                for ((n, node) in locked.withIndex()) key(node.id) {
                    if (n > 0) Split(66.dp)
                    HomeRow(node, null)
                }
            }
        }
    }
}

@Composable
private fun HomeRow(node: Node, part: Float?) {
    val pulse = LocalPulse.current
    var explain by rememberSaveable { mutableStateOf(false) }
    val reveal = rememberReveal()
    val press = if (node.lock != null) Modifier.clickable(onClickLabel = t(R.string.why_action)) { explain = !explain; if (explain) reveal.soon() }
    else Modifier.clickable(onClickLabel = t(node.says)) { node.go(pulse) }
    BarRow(
        node.name, node.size, part, ink.of(node.zone),
        { if (node.pkg != null) AppIcon(node.pkg) { ZoneTile(if (node.pkg.startsWith("com.whatsapp")) R.drawable.ic_message_circle else R.drawable.ic_package, ink.of(node.zone)) } else ZoneTile(node.icon, ink.of(node.zone)) },
        press.bringIntoViewRequester(reveal.into), note = node.lock?.takeIf { explain }?.let { t(it) },
    ) {
        if (node.lock != null) Glyph(R.drawable.ic_lock, size = 20.dp, says = t(R.string.locked))
        else Glyph(R.drawable.ic_chevron_right, size = 20.dp)
    }
}

/** Aplikasi yang kamu pasang, dengan batang yang sama. Yang bawaan HP dijumlahkan di bawahnya, dan baru didaftar bila ditekan. */
@Composable
private fun AppList() {
    val pulse = LocalPulse.current
    val apps = remember(pulse.found, pulse.apps) { pulse.sizedApps() }
    if (apps.isEmpty()) return if (pulse.usageAllowed) Blank(R.drawable.ic_folder_open, t(R.string.folder_empty)) else Column(Modifier.padding(horizontal = 16.dp)) {
        Muted(t(R.string.apps_inside))
        UsageAsk(t(R.string.need_usage_title))
    }
    val (built, own) = remember(apps) { apps.partition { it.system } }
    val biggest = (own.firstOrNull() ?: apps.first()).size!!.total
    var more by rememberSaveable { mutableStateOf(false) }
    Panes(head = {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Text(sz(apps.sumOf { it.size!!.total }), style = MaterialTheme.typography.headlineLarge)
            Muted(if (own.isEmpty()) t(R.string.preinstalled) else if (built.isEmpty()) many(R.plurals.apps, own.size) else t(R.string.apps_and_built, many(R.plurals.apps, own.size)))
        }
    }) {
        itemsIndexed(own, key = { _, it -> it.pkg }) { n, app -> AppBar(app, biggest, n == 0, n == own.lastIndex) }
        if (built.isNotEmpty()) item {
            Box(Modifier.padding(top = if (own.isEmpty()) 0.dp else 12.dp).part(first = true, last = !more)) { Fold(t(R.string.preinstalled), built.sumOf { it.size!!.total }, null, R.drawable.ic_smartphone, more) { more = !more } }
        }
        if (more) itemsIndexed(built, key = { _, it -> it.pkg }) { n, app -> AppBar(app, biggest, false, n == built.lastIndex) }
    }
}

/** Satu aplikasi. Menekannya membuka rincian yang sama dengan di Aplikasi. */
@Composable
private fun AppBar(app: AppInfo, biggest: Long, first: Boolean, last: Boolean) {
    var open by rememberSaveable(app.pkg) { mutableStateOf(false) }
    val reveal = rememberReveal()
    val state = t(if (open) R.string.expanded else R.string.collapsed)
    val size = app.size!!.total
    Column(Modifier.part(first, last)) {
        if (!first) Split(66.dp)
        BarRow(
            app.label, size, size.toFloat() / biggest, ink.of(Zone.APP), { AppIcon(app.pkg) },
            Modifier.clickable(onClickLabel = t(R.string.details)) { open = !open; if (open) reveal.soon() }.semantics { stateDescription = state },
        ) { Glyph(if (open) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down, size = 20.dp) }
        AnimatedVisibility(open) { AppDetails(app, Modifier.bringIntoViewRequester(reveal.into).padding(start = 66.dp, end = 44.dp, bottom = 10.dp), remove = true) }
    }
}

/** Baris yang mewakili beberapa baris lain. Menekannya membuka atau melipatnya. */
@Composable
private fun Fold(name: String, size: Long, part: Float?, @DrawableRes icon: Int, open: Boolean, change: () -> Unit) {
    val state = t(if (open) R.string.expanded else R.string.collapsed)
    BarRow(name, size, part, ink.used, { ZoneTile(icon, ink.used) }, Modifier.clickable(onClick = change).semantics { stateDescription = state }) {
        Glyph(if (open) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down, size = 20.dp)
    }
}

/** Isi satu folder: subfoldernya dengan centang dan batang, lalu file di sini. */
@Composable
private fun FolderView(at: String) {
    val pulse = LocalPulse.current
    val found = pulse.found!!
    val loose = at == LOOSE
    val folder = remember(at, found) { pulse.folderAt(at) }
    val folders = remember(folder) { folder?.shown.orEmpty().sortedByDescending { it.size } }
    val files = remember(at, found) { (if (loose) found.library.roots.flatMap { it.files } else folder?.files.orEmpty()).sortedByDescending { it.size } }
    if (folders.isEmpty() && files.isEmpty()) return Blank(R.drawable.ic_folder_open, t(R.string.folder_empty))

    // Yang boleh dipilih di tempat ini, termasuk di dalam subfoldernya, dan berapa yang sudah.
    val free = remember(at, found) { if (loose) files.filter { !it.downloading && found.guard.refuses(it.path, false) == null } else emptyList() }
    val chosen by remember { derivedStateOf { perFolder(pulse.picked.values) } }
    val looseChosen by remember(free) { derivedStateOf { free.count { it.path in pulse.picked } } }
    val allowed = if (folder != null) found.allowed[folder] ?: 0 else free.size
    val picked = if (folder != null) chosen[folder] ?: 0 else looseChosen
    val every = folder?.count ?: files.size
    var all by rememberSaveable { mutableStateOf(false) }
    val listed = if (all || folders.size <= FEW + 1) folders else folders.take(FEW)
    // Batang dibandingkan dengan isi terbesar di sini, termasuk file, supaya folder kecil tidak tampak besar.
    val biggest = maxOf(folders.firstOrNull()?.size ?: 0, files.firstOrNull()?.size ?: 0, 1)
    val see: (FileRec) -> Unit = { file ->
        val pictures = files.filter { it.visual && !it.downloading }
        pulse.nav.open(Over.View(pictures, pictures.indexOf(file)))
    }
    val both = folders.isNotEmpty() && files.isNotEmpty()

    Panes(head = {
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.spacedBy(4.dp)) {
            if (folder != null) Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Glyph(R.drawable.ic_folder, size = 16.dp)
                Text(shortPath(folder.path, pulse.volumes), color = ink.muted, maxLines = 2, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyMedium)
            }
            Text(sz(folder?.size ?: files.sumOf { it.size }), style = MaterialTheme.typography.headlineLarge)
            Contents(remember(folder, files) { folder?.everyFile() ?: files })
        }
    }) {
        item {
            if (allowed > 0) {
                // Bila isinya cuma satu folder, catatan tentang yang tidak ikut sudah ada di baris folder itu.
                SelectAll(folder, picked, allowed, every, note = files.isNotEmpty() || folders.size != 1) { on -> if (folder != null) pulse.toggle(folder, on) else pulse.toggle(free, on) }
            } else if (folder != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Glyph(R.drawable.ic_lock, size = 20.dp)
                    Muted(t(pulse.whyNot(folder)))
                }
            }
        }
        if (both) item { Heading(t(R.string.folders_title)) }
        else item { Box(Modifier.height(12.dp)) }
        items(listed, key = { it.path }) { one ->
            val last = one === listed.last() && listed.size == folders.size
            Column(Modifier.part(one === listed.first(), last)) {
                FolderRow(one, one.size.toFloat() / biggest, chosen[one] ?: 0, last)
            }
        }
        if (listed.size < folders.size) item {
            Box(Modifier.fillMaxWidth().part(first = false, last = true), Alignment.Center) { Quiet(many(R.plurals.show_more, folders.size - listed.size)) { all = true } }
        }
        if (both) item { Heading(t(R.string.files_here, count(files.size)), Modifier.padding(top = 8.dp)) }
        itemsIndexed(files, key = { _, it -> it.path }) { n, file ->
            val why = remember(file, found) { if (file.downloading) R.string.why_downloading else found.guard.refuses(file.path, false)?.let(::refusalText) }
            val last = n == files.lastIndex
            val place = loose && found.library.roots.size > 1
            Box(Modifier.part(n == 0, last).padding(start = 4.dp, end = 12.dp)) {
                if (why == null) FileRow(file, last = last, place = place) { see(file) }
                else LockedRow(file, why, last, place) { see(file) }
            }
        }
    }
}

/** Paling banyak dua jenis terbesar di dalamnya, misalnya "Video 40 GB, foto 8,1 GB". */
@Composable
private fun Contents(files: List<FileRec>) {
    val most = remember(files) {
        val sizes = HashMap<Int, Long>()
        for (file in files) if (file.size > 0) sizes.merge(contentOf(file), file.size, Long::plus)
        sizes.entries.sortedByDescending { it.value }.take(2)
    }
    // "File lain" saja tidak memberi tahu apa pun.
    if (most.all { it.key == R.string.kind_other }) return
    // Bila semuanya satu jenis, ukurannya sudah tertulis di atasnya.
    val only = most.size == 1 && most[0].value == files.sumOf { it.size }
    val said = most.map { (kind, size) -> t(kind) + if (only) "" else " " + sz(size) }
    Muted(said.joinToString(", ").replaceFirstChar { it.uppercase() })
}

@StringRes
private fun contentOf(file: FileRec): Int = when (file.kind) {
    Kind.VIDEO -> R.string.kind_video
    Kind.PHOTO -> R.string.kind_photo
    Kind.AUDIO -> R.string.kind_audio
    Kind.DOCUMENT -> R.string.kind_document
    Kind.ARCHIVE -> R.string.kind_archive
    Kind.APK -> R.string.kind_apk
    Kind.OTHER -> if (file.name.startsWith(CHAT_BACKUP)) R.string.kind_chats else R.string.kind_other
}

private fun stateOf(picked: Int, allowed: Int, every: Int) = when {
    picked == 0 -> ToggleableState.Off
    picked >= allowed && allowed >= every -> ToggleableState.On
    else -> ToggleableState.Indeterminate
}

@Composable
private fun TriMark(state: ToggleableState) {
    if (state != ToggleableState.Indeterminate) CheckMark(state == ToggleableState.On, ink.red, ink.onRed)
    else Box(Modifier.size(24.dp).background(ink.red, RoundedCornerShape(7.dp)), Alignment.Center) { Glyph(R.drawable.ic_minus, ink.onRed, 18.dp) }
}

/** Semua yang boleh sudah dipilih, tapi ada yang dilindungi: disebut, supaya tidak disangka ikut. */
@Composable
private fun StaysOut(folder: Folder?, out: Int, modifier: Modifier) {
    val pulse = LocalPulse.current
    val inner = remember(folder, pulse.found) { folder?.let { pulse.lockedInside(it) }.orEmpty() }
    // "1 file dilindungi" membuat orang bertanya file yang mana.
    val backup = remember(folder, pulse.found) { folder?.hasFile { it.name.startsWith(CHAT_BACKUP) && pulse.found?.guard?.refuses(it.path, false) == Refusal.LATEST_BACKUP } == true }
    Muted(if (inner.isNotEmpty()) t(R.string.skips_locked, inner) else if (backup) t(R.string.kept_backup) else many(R.plurals.stays_out, out), modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

private fun Pulse.lockedInside(folder: Folder) = prefs.locked.filter { it.startsWith(folder.path + "/", ignoreCase = true) }.joinToString { it.substringAfterLast('/') }

@Composable
private fun SelectAll(folder: Folder?, picked: Int, allowed: Int, every: Int, note: Boolean, change: (Boolean) -> Unit) {
    val state = stateOf(picked, allowed, every)
    Column(Modifier.part(first = true, last = true)) {
        Row(
            Modifier.fillMaxWidth().triStateToggleable(state, role = Role.Checkbox) { change(picked < allowed) }.heightIn(min = 56.dp).padding(start = 4.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(48.dp), Alignment.Center) { TriMark(state) }
            Text(t(R.string.select_all), style = MaterialTheme.typography.titleMedium)
        }
        if (note && picked >= allowed && allowed < every) StaysOut(folder, every - allowed, Modifier.padding(start = 52.dp, end = 16.dp, bottom = 12.dp))
    }
}

/** Alasan tidak ada satu pun di dalamnya yang boleh dipilih. */
@StringRes
private fun Pulse.whyNot(folder: Folder): Int = when {
    !folder.readable -> R.string.why_unreadable
    !folder.hasFile { true } -> R.string.why_downloading
    else -> refusalText(found?.guard?.refuses(folder) ?: Refusal.SYSTEM)
}

@Composable
private fun FolderRow(folder: Folder, part: Float, picked: Int, last: Boolean) {
    val pulse = LocalPulse.current
    val allowed = pulse.found?.allowed?.get(folder) ?: 0
    var explain by remember(folder) { mutableStateOf(false) }
    val reveal = rememberReveal()
    val why = { explain = !explain; if (explain) reveal.soon() }
    val size = sz(folder.size)
    val words = LocalResources.current
    val name = remember(folder, words) { pulse.nameOf(folder.path, words) }
    val says = "$name, $size"
    Column(Modifier.bringIntoViewRequester(reveal.into).padding(start = 4.dp, end = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (allowed > 0) {
                val state = stateOf(picked, allowed, folder.count)
                Box(Modifier.size(48.dp).triStateToggleable(state, role = Role.Checkbox) { pulse.toggle(folder, picked < allowed) }.semantics { contentDescription = says }, Alignment.Center) { TriMark(state) }
            } else IconTap(R.drawable.ic_lock, t(R.string.why_not, name), ink.muted, onClick = why)
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .clickable(onClickLabel = t(if (folder.readable) R.string.open else R.string.why_action)) { if (folder.readable) pulse.look(folder.path) else why() }
                    .heightIn(min = 64.dp).padding(vertical = 8.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Box(Modifier.size(48.dp).background(ink.of(zoneOf(folder)).copy(alpha = .22f).compositeOver(ink.sheet), RoundedCornerShape(10.dp)), Alignment.Center) { Glyph(R.drawable.ic_folder, ink.text, 24.dp) }
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                    Named(name, size, MaterialTheme.typography.titleSmall)
                    Bar(part, ink.of(zoneOf(folder)))
                }
                if (folder.readable) Glyph(R.drawable.ic_chevron_right, size = 20.dp)
            }
        }
        val below = Modifier.padding(start = 48.dp, bottom = 10.dp)
        if (explain && allowed == 0) {
            val inner = pulse.lockedInside(folder)
            val reason = pulse.whyNot(folder)
            Muted(if (reason == R.string.why_locked && inner.isNotEmpty()) t(R.string.holds_locked, inner) else t(reason), below.semantics { liveRegion = LiveRegionMode.Polite })
        }
        if (allowed > 0 && picked >= allowed && allowed < folder.count) StaysOut(folder, folder.count - allowed, below)
        if (!last) Split(48.dp)
    }
}

/** File yang dilindungi: gembok di tempat centang, selebihnya sama dengan baris file lain. */
@Composable
private fun LockedRow(file: FileRec, @StringRes why: Int, last: Boolean, place: Boolean, see: () -> Unit) {
    val pulse = LocalPulse.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var explain by remember(file) { mutableStateOf(false) }
    val reveal = rememberReveal()
    val ask = { explain = !explain; if (explain) reveal.soon() }
    // Nama sementara buatan Android tidak perlu terlihat.
    val shown = remember(file) { if (file.downloading) FileRec(file.folder, file.name.split('-', limit = 3).last(), file.size, file.modified) else file }
    Column(Modifier.bringIntoViewRequester(reveal.into)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTap(R.drawable.ic_lock, t(R.string.why_not, shown.name), ink.muted, onClick = ask)
            val looks = !file.downloading && (file.visual || file.readable)
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = t(if (looks) R.string.preview else R.string.why_action)) {
                    if (!looks) ask() else if (file.visual) see() else scope.launch { context.read(file) }
                }.heightIn(min = 64.dp).padding(vertical = 8.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Thumb(shown, pulse.found?.library?.media?.get(file.path), Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)), 24.dp)
                FileWords(shown, place = place)
            }
        }
        if (explain) Muted(t(why), Modifier.padding(start = 48.dp, bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite })
        if (!last) Split(48.dp)
    }
}

/** Potongan lembar di daftar panjang: sudut membulat hanya di ujungnya, garis tepinya seperti [Sheet]. */
@Composable
private fun Modifier.part(first: Boolean, last: Boolean): Modifier {
    val top = if (first) 16.dp else 0.dp
    val bottom = if (last) 16.dp else 0.dp
    val (fill, edge, dark) = Triple(ink.sheet, ink.line, ink.dark)
    return clip(RoundedCornerShape(top, top, bottom, bottom)).drawBehind {
        drawRect(fill)
        if (dark) return@drawBehind
        val line = 1.dp.toPx()
        val round = 16.dp.toPx()
        // Sisi yang menyambung ke potongan lain digambar di luar bidang, supaya tidak tampak.
        val from = if (first) line / 2 else -round
        val to = if (last) size.height - line / 2 else size.height + round
        drawRoundRect(edge, Offset(line / 2, from), Size(size.width - line, to - from), CornerRadius(round), Stroke(line))
    }
}

@Composable
fun ZoneTile(@DrawableRes icon: Int, color: Color) =
    Box(Modifier.size(40.dp).background(color.copy(alpha = .22f).compositeOver(ink.sheet), RoundedCornerShape(10.dp)), Alignment.Center) { Glyph(icon, ink.text, 22.dp) }

/** Nama dan ukuran sebaris. Bila huruf HP besar, ukurannya turun ke bawah nama. */
@Composable
private fun Named(name: String, size: String, style: TextStyle) {
    if (LocalDensity.current.fontScale >= 1.3f) Column {
        Text(name, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        Text(size, style = style)
    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(name, Modifier.weight(1f).alignByBaseline(), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        Text(size, Modifier.alignByBaseline(), maxLines = 1, style = style)
    }
}

/** Gambar, nama, ukuran, dan batang yang panjangnya sebanding dengan baris terbesar. `part` null: tanpa batang. `note`: jawaban atas yang baru ditekan. */
@Composable
fun BarRow(
    name: String, size: Long, part: Float?, color: Color, leading: @Composable () -> Unit, modifier: Modifier = Modifier, note: String? = null,
    trailing: @Composable RowScope.() -> Unit,
) = Row(modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    leading()
    Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
        Named(name, sz(size), MaterialTheme.typography.titleMedium)
        if (part != null) Bar(part, color)
        if (note != null) Muted(note, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    trailing()
}

@Composable
private fun Bar(part: Float, color: Color) = Canvas(Modifier.fillMaxWidth().height(8.dp)) {
    // Sekecil apa pun tetap terlihat sebagai titik.
    if (part > 0) drawRoundRect(color, size = Size((size.width * part).coerceIn(size.height, size.width), size.height), cornerRadius = CornerRadius(size.height / 2))
}

/** Seluruh penyimpanan: satu potong untuk tiap baris daftar, urutan dan warnanya sama, sisanya kosong. */
@Composable
fun Whole(slices: List<Pair<Long, Color>>, used: Long, total: Long) {
    val (track, edge) = ink.raised to ink.line
    Canvas(Modifier.fillMaxWidth().height(24.dp)) {
        val round = CornerRadius(8.dp.toPx())
        val gap = 2.dp.toPx()
        drawRoundRect(track, cornerRadius = round)
        clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, round)) }) {
            val sum = slices.sumOf { it.first }.coerceAtLeast(1)
            val filled = size.width * (used.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)
            var x = 0f
            for ((bytes, color) in slices) {
                val wide = filled * bytes / sum
                drawRect(color, Offset(x, 0f), Size((wide - gap).coerceAtLeast(1f), size.height))
                x += wide
            }
        }
        drawRoundRect(edge, cornerRadius = round, style = Stroke(1.dp.toPx()))
    }
}

@Composable
fun Checking() {
    val pulse = LocalPulse.current
    Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Muted(t(R.string.checking) + " " + many(R.plurals.files, pulse.checkedFiles))
        androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth(), ink.green, ink.raised)
        repeat(4) { Box(Modifier.fillMaxWidth().height(64.dp).background(ink.sheet, RoundedCornerShape(16.dp))) }
    }
}
