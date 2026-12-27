package io.github.nyaw216.diskpulse

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.nyaw216.diskpulse.core.Entry
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Group
import io.github.nyaw216.diskpulse.core.Kind
import io.github.nyaw216.diskpulse.core.Media
import io.github.nyaw216.diskpulse.core.Reason
import io.github.nyaw216.diskpulse.core.Trashed
import io.github.nyaw216.diskpulse.core.WaPart
import io.github.nyaw216.diskpulse.core.duration
import io.github.nyaw216.diskpulse.core.extras
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Sort(val label: Int) { BIGGEST(R.string.sort_biggest), NEWEST(R.string.sort_newest), OLDEST(R.string.sort_oldest), LONGEST(R.string.sort_longest), NAME(R.string.sort_name) }

@Composable
fun waPartName(part: WaPart): String = t(when (part) {
    WaPart.SENT_VIDEO -> R.string.wa_sent_video
    WaPart.SENT_PHOTO -> R.string.wa_sent_photo
    WaPart.SENT_DOCUMENT -> R.string.wa_sent_document
    WaPart.VIDEO -> R.string.wa_video
    WaPart.PHOTO -> R.string.wa_photo
    WaPart.DOCUMENT -> R.string.wa_document
    WaPart.VOICE -> R.string.wa_voice
    WaPart.AUDIO -> R.string.wa_audio
    WaPart.STICKER -> R.string.wa_sticker
})

@Composable
fun FilesPage() {
    val pulse = LocalPulse.current
    val nav = pulse.nav
    val found = pulse.found
    val inside = nav.whatsApp
    val tab = nav.files
    val holder = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        when {
            inside != null -> TitleBar(waPartName(inside.second) + if (found?.whatsApps.orEmpty().count { it.value.isNotEmpty() } > 1) " · " + whatsAppName(inside.first) else "", back = true, help = Topic.FILES)
            tab != null -> TitleBar(t(tab.label), back = true, help = Topic.FILES)
            else -> TitleBar(t(R.string.tab_files), help = Topic.FILES) {
                if (found != null) IconTap(R.drawable.ic_search, t(R.string.search)) { pulse.show(FilesTab.SEARCH) }
                Refresh()
            }
        }
        if (inside == null) VolumeTabs()
        Fresh({ pulse.checking }, pulse::check, Modifier.weight(1f).fillMaxWidth()) {
            when {
                !pulse.filesAllowed || found == null -> Unread()
                // Tiap halaman menyimpan posisi gulir, urutan, dan pencariannya sendiri.
                else -> holder.SaveableStateProvider(inside?.toString() ?: tab?.name ?: "home") {
                    if (inside != null) Files(found.whatsApps[inside.first]?.get(inside.second).orEmpty(), note = t(R.string.wa_note))
                    else when (tab) {
                        null -> Home(found)
                        FilesTab.SENT -> Files(found.sent, rows = false, note = t(R.string.sent_note))
                        FilesTab.VIDEO -> Files(found.videos)
                        FilesTab.PHOTO -> Files(found.photos)
                        FilesTab.DOCUMENT -> Files(found.documents, rows = true)
                        FilesTab.BIG -> Files(found.big, rows = true)
                        FilesTab.WHATSAPP -> WhatsAppList(found)
                        FilesTab.MOMENTS -> Moments()
                        FilesTab.DOWNLOADS -> Groups(found.downloads, flat = true, empty = R.string.empty_downloads)
                        FilesTab.TWINS -> Twins()
                        FilesTab.SEARCH -> Files(found.library.files, rows = true, find = true)
                    }
                }
            }
        }
        val listed = remember(found, pulse.twins, pulse.moments, tab, inside) {
            if (found == null || tab == null) null else if (inside != null) found.whatsApps[inside.first]?.get(inside.second).orEmpty() else pulse.filesIn(found, tab).orEmpty()
        }
        PickBar(here = remember(listed) { { listed == null || pulse.picked.values.toHashSet().let { picked -> listed.any { it in picked } } } })
    }
}

/** Halaman awal: lima jalan tercepat membersihkan lebih dulu, lalu semua file menurut jenisnya. */
@Composable
private fun Home(found: Found) {
    val pulse = LocalPulse.current
    // File kembar baru berguna kalau hasilnya terlihat di sini. Pencarian yang dibatalkan pemeriksaan ulang dimulai lagi.
    LaunchedEffect(pulse.found, pulse.checking) { pulse.findTwins() }
    val scroll = rememberScrollState()
    val seen = remember { pulse.nav.upwards }
    LaunchedEffect(pulse.nav.upwards) { if (pulse.nav.upwards != seen) scroll.animateScrollTo(0) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val large = LocalDensity.current.fontScale >= 1.3f
        val (quick, rest) = (FilesTab.entries - FilesTab.SEARCH).partition { it.quick }
        Column(Modifier.fillMaxSize().bar(scroll).verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                Heading(t(R.string.files_start), Modifier.padding(start = 4.dp))
                Doors(found, quick)
                Heading(t(R.string.files_all), Modifier.padding(start = 4.dp, top = 16.dp))
                // Huruf besar di HP tidak muat dalam dua kolom: kata seperti "WhatsApp" akan terpotong.
                val columns = if (large) (if (wide) 2 else 1) else if (wide) 4 else 2
                if (columns == 1) Doors(found, rest)
                else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (row in rest.chunked(columns)) Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
                        for (tab in row) Block(tab, amount(found, tab), Modifier.weight(1f).fillMaxHeight())
                    }
                }
                if (found.trash.isNotEmpty()) TrashDoor(found.trash)
            }
        }
    }
}

/** Isi satu kelompok: ukuran yang bisa dilepas, dan apakah memang tidak ada apa-apa. */
private class Amount(val size: Long, val empty: Boolean)

/** Kelompok yang filenya disertai saran. Null selama masih dibandingkan, atau bila isinya cuma daftar file. */
private fun Pulse.groupsIn(found: Found, tab: FilesTab): List<Group>? = when (tab) {
    FilesTab.TWINS -> twins
    FilesTab.MOMENTS -> moments?.let { it.moments + listOf(it.shortClips) }
    FilesTab.DOWNLOADS -> found.downloads
    else -> null
}

/** Null selama masih dibandingkan. */
private fun Pulse.filesIn(found: Found, tab: FilesTab): List<FileRec>? = when (tab) {
    FilesTab.TWINS, FilesTab.MOMENTS, FilesTab.DOWNLOADS -> groupsIn(found, tab)?.flatMap { group -> group.map { it.file } }
    FilesTab.SENT -> found.sent
    FilesTab.BIG -> found.big
    FilesTab.VIDEO -> found.videos
    FilesTab.PHOTO -> found.photos
    FilesTab.DOCUMENT -> found.documents
    FilesTab.WHATSAPP -> found.whatsApps.values.flatMap { parts -> parts.values.flatten() }
    FilesTab.SEARCH -> found.library.files
}

/** Null selama masih dihitung. */
@Composable
private fun amount(found: Found, tab: FilesTab): Amount? {
    val pulse = LocalPulse.current
    return remember(found, pulse.twins, pulse.moments, tab) {
        val files = pulse.filesIn(found, tab) ?: return@remember null
        // Yang ada sarannya: sama dengan "Pilih otomatis" di dalamnya. Tanpa saran, semua yang bukan salinan utama.
        // Klip pendek punya tombolnya sendiri, jadi baru dihitung bila tidak ada yang mirip.
        val entries = (pulse.moments?.moments?.takeIf { tab == FilesTab.MOMENTS && it.isNotEmpty() } ?: pulse.groupsIn(found, tab))?.flatten()
        val spare = entries?.let { all -> all.filter { it.suggested }.map { it.file }.ifEmpty { all.extras() } } ?: files
        Amount(spare.sumOf { it.size }, files.isEmpty())
    }
}

/** Yang sudah dibuang dicari orang di sini juga, bukan hanya di Isi HP. */
@Composable
private fun TrashDoor(files: List<Trashed>) {
    val nav = LocalPulse.current.nav
    val size = sz(remember(files) { files.sumOf { it.size } })
    Sheet(Modifier.padding(top = 10.dp)) { Door(R.drawable.ic_trash_2, R.string.clean_trash, Modifier.clickable(role = Role.Button) { nav.open(Over.Trash()) }) { Text(size, it, maxLines = 1, textAlign = TextAlign.End, style = MaterialTheme.typography.titleMedium) } }
}

@Composable
private fun Doors(found: Found, tabs: List<FilesTab>) = Sheet {
    tabs.forEachIndexed { n, tab ->
        if (n > 0) Split(70.dp)
        val amount = amount(found, tab)
        Door(tab.icon, tab.label, Modifier.door(tab, amount), amount?.empty == true) { Value(tab, amount, it) }
    }
}

/** Ukurannya, atau lingkaran kemajuan selama masih dibandingkan. */
@Composable
private fun Value(tab: FilesTab, amount: Amount?, modifier: Modifier = Modifier) {
    if (amount != null) return Text(if (amount.empty) "" else sz(amount.size), modifier, maxLines = 1, textAlign = TextAlign.End, style = MaterialTheme.typography.titleMedium)
    val pulse = LocalPulse.current
    Box(modifier, Alignment.CenterEnd) { CircularProgressIndicator({ (if (tab == FilesTab.TWINS) pulse.twinsProgress else pulse.momentsProgress) ?: 0f }, Modifier.size(22.dp), ink.greenText, 3.dp, ink.raised) }
}

/** Yang ada isinya bisa dibuka. Yang kosong tetap di tempatnya, pudar, dengan centang. */
@Composable
private fun Modifier.door(tab: FilesTab, amount: Amount?): Modifier {
    val pulse = LocalPulse.current
    val none = t(R.string.files_none)
    val busy = t(R.string.comparing)
    return if (amount?.empty == true) semantics(mergeDescendants = true) { stateDescription = none }
    else clickable(role = Role.Button) { pulse.show(tab) }.semantics { if (amount == null) stateDescription = busy }
}

@Composable
private fun Door(@DrawableRes icon: Int, @StringRes label: Int, modifier: Modifier, empty: Boolean = false, value: @Composable (Modifier) -> Unit) {
    val large = LocalDensity.current.fontScale >= 1.3f
    val color = if (empty) ink.muted else ink.text
    Row(modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Tile(icon, color)
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 6.dp)) {
            Text(t(label), color = color, style = MaterialTheme.typography.bodyLarge)
            if (large) if (empty) Muted(t(R.string.files_none)) else value(Modifier)
        }
        // Lebar tetap, supaya nama tidak berpindah baris saat ukurannya muncul.
        if (!large) value(Modifier.widthIn(min = 64.dp).padding(end = 4.dp))
        Glyph(if (empty) R.drawable.ic_check else R.drawable.ic_chevron_right, size = 20.dp)
    }
}

/** Ubin satu jenis file. */
@Composable
private fun Block(tab: FilesTab, amount: Amount?, modifier: Modifier) {
    val empty = amount?.empty == true
    val color = if (empty) ink.muted else ink.text
    Sheet(modifier) {
        Column(Modifier.fillMaxSize().door(tab, amount).padding(14.dp), Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Glyph(tab.icon, color, 22.dp)
                Text(t(tab.label), Modifier.weight(1f).padding(start = 8.dp), color, style = MaterialTheme.typography.bodyLarge)
            }
            if (empty) Glyph(R.drawable.ic_check, size = 20.dp) else Value(tab, amount)
        }
    }
}

@Composable
private fun month(time: Long): String = DateTimeFormatter.ofPattern("LLLL yyyy", LocalLanguage.current).format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))

/** Daftar yang sudah diurutkan. `months` hanya bila diurutkan menurut waktu. */
private class Arranged(val files: List<FileRec>, val sort: Sort, val months: List<List<FileRec>>?)

private fun byMonth(files: List<FileRec>, media: Map<String, Media>, sort: Sort): List<List<FileRec>>? {
    if (sort != Sort.NEWEST && sort != Sort.OLDEST) return null
    val zone = ZoneId.systemDefault()
    return files.groupBy { YearMonth.from(Instant.ofEpochMilli(media[it.path]?.taken ?: it.modified).atZone(zone)) }.values.toList()
}

/** Di atas ini batang gulirnya bisa ditarik. */
private const val LONG = 90

private fun arrange(files: List<FileRec>, media: Map<String, Media>, sort: Sort, query: String, volumes: List<Volume>): List<FileRec> {
    val words = query.trim()
    // Yang dicocokkan letaknya persis seperti tertulis di barisnya, sekali untuk tiap folder.
    val places = HashMap<String, Boolean>()
    val shown = if (words.isEmpty()) files else files.filter { it.name.contains(words, ignoreCase = true) || places.getOrPut(it.folder.path) { shortPath(it.folder.path, volumes).contains(words, ignoreCase = true) } }
    fun by(key: (FileRec) -> Long) = shown.map { it to key(it) }.sortedByDescending { it.second }.map { it.first }
    return when (sort) {
        Sort.BIGGEST -> by { it.size }
        Sort.NEWEST -> by { media[it.path]?.taken ?: it.modified }
        Sort.OLDEST -> by { -(media[it.path]?.taken ?: it.modified) }
        Sort.LONGEST -> by { media[it.path]?.durationMs ?: -1 }
        Sort.NAME -> shown.sortedBy { it.name.lowercase() }
    }
}

/** Daftar satu jenis: kotak bergambar, atau baris untuk file campuran. Bisa diurutkan, dicari, dan dipilih semua. `find`: dibuka untuk mencari, jadi menutup pencariannya menutup daftarnya. */
@Composable
private fun Files(files: List<FileRec>, rows: Boolean = files.none { it.visual }, note: String? = null, find: Boolean = false) {
    val pulse = LocalPulse.current
    val media = pulse.found!!.library.media
    var sort by rememberSaveable { mutableStateOf(Sort.BIGGEST) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(find) }
    val unsearch = { query = ""; if (find) pulse.back() else searching = false }
    // Kembali menutup pencarian dulu, supaya daftarnya tidak diam-diam tetap tersaring.
    BackHandler(searching) { unsearch() }
    val now by produceState(Arranged(files, Sort.BIGGEST, null), files, sort, query) { value = withContext(Dispatchers.Default) { arrange(files, media, sort, query, pulse.volumes).let { Arranged(it, sort, byMonth(it, media, sort)) } } }
    val shown = now.files
    val grid = rememberLazyGridState()
    if (searching) KeysAway(grid)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (files.isEmpty()) return BlankPage(R.drawable.ic_circle_check, t(R.string.empty_list), tint = ink.greenText)
    val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    val view = remember(shown) { shown.filter { it.visual } }
    LazyVerticalGrid(
        if (rows) GridCells.Adaptive(340.dp) else GridCells.Adaptive(104.dp * scale), Modifier.fillMaxSize().then(if (shown.size > LONG) Modifier else Modifier.bar(grid)).sweepToPick(grid, shown, pulse), grid, PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(if (rows) 16.dp else 6.dp), verticalArrangement = Arrangement.spacedBy(if (rows) 0.dp else 6.dp),
    ) {
        full {
            Column {
                if (searching) SearchBox(query, { query = it }, unsearch)
                // Sebelum ada yang dicari, "pilih semua" berarti seisi HP.
                Tools(files, if (find && query.isBlank()) emptyList() else shown, sort, { sort = it }, if (searching) null else ({ searching = true }))
            }
        }
        if (note != null) full { Muted(note, Modifier.padding(bottom = 8.dp)) }
        // Dokumen tidak bisa dinilai sekali lihat, jadi yang ikut disebut jumlahnya.
        if (!rows && view.size > 1) full { Secondary(t(R.string.swipe_open) + if (view.size < shown.size) " · " + things(remember(view) { view.map { it.name } }) else "", Modifier.fillMaxWidth().padding(bottom = 6.dp), R.drawable.ic_gallery_horizontal) { pulse.nav.open(Over.Sort(view)) } }
        if (shown.isEmpty()) full { Blank(R.drawable.ic_search, t(R.string.nothing_found, query)) }
        for (month in now.months ?: listOf(shown)) {
            if (now.months != null) full { MonthHead(month) }
            if (rows) items(month, { it.path }) { FileRow(it) { pulse.nav.open(Over.View(view, view.indexOf(it))) } }
            else items(month, { it.path }) { file ->
                FileTile(file, media[file.path]) {
                    if (file.visual) pulse.nav.open(Over.View(view, view.indexOf(file))) else if (file.readable) scope.launch { context.read(file) } else pulse.toggle(file, file.path !in pulse.picked)
                }
            }
        }
    }
    if (shown.size > LONG) Grip(grid) { at ->
        val file = shown[(at * (shown.size - 1)).toInt()]
        when (now.sort) {
            Sort.BIGGEST -> sz(file.size)
            Sort.NEWEST, Sort.OLDEST -> month(file.taken)
            Sort.LONGEST -> duration(media[file.path]?.durationMs ?: 0)
            Sort.NAME -> file.name.take(1).uppercase()
        }
    }
}

/** Satu bulan bisa dicentang sekaligus. */
@Composable
private fun MonthHead(files: List<FileRec>) {
    val pulse = LocalPulse.current
    val name = month(files[0].taken)
    Heading(name, Modifier.padding(start = 4.dp)) { PickAll(files, t(R.string.select_x, name)) }
}

/** Jumlahnya, dan centang untuk semuanya. */
@Composable
private fun PickAll(files: List<FileRec>, says: String) {
    val pulse = LocalPulse.current
    val all = files.isNotEmpty() && pulse.picked.size >= files.size && files.all { it.path in pulse.picked }
    if (LocalDensity.current.fontScale < 1.3f) Muted(many(R.plurals.files, files.size), Modifier.padding(start = 8.dp).clearAndSetSemantics {})
    Check(all, says, part = pulse.picked.isNotEmpty() && files.any { it.path in pulse.picked }, color = ink.red, onColor = ink.onRed) { pulse.toggle(files, it) }
}

private fun LazyGridScope.full(content: @Composable () -> Unit) = item(span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun SearchBox(query: String, set: (String) -> Unit, close: () -> Unit) {
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    OutlinedTextField(
        query, set, Modifier.fillMaxWidth().padding(vertical = 6.dp).focusRequester(focus), placeholder = { Text(t(R.string.search_hint)) }, leadingIcon = { Glyph(R.drawable.ic_search) },
        trailingIcon = { IconTap(R.drawable.ic_x, t(R.string.close_search), onClick = close) }, singleLine = true, shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { manager.clearFocus() },
    )
}

@Composable
private fun Tools(files: List<FileRec>, shown: List<FileRec>, sort: Sort, setSort: (Sort) -> Unit, search: (() -> Unit)?) {
    val choices = Sort.entries.filter { it != Sort.LONGEST || files.any { file -> file.kind == Kind.VIDEO } }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        SortMenu(choices.map { it.label }, choices.indexOf(sort)) { setSort(choices[it]) }
        Box(Modifier.weight(1f))
        if (search != null) IconTap(R.drawable.ic_search, t(R.string.search), onClick = search)
        if (shown.isNotEmpty()) PickAll(shown, t(R.string.select_all))
    }
}

/** Urutan yang dipakai, dan pilihannya saat ditekan. */
@Composable
fun SortMenu(labels: List<Int>, at: Int, choose: (Int) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = t(R.string.sort), role = Role.DropdownList) { open = true }.heightIn(min = 48.dp).padding(horizontal = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Glyph(R.drawable.ic_arrow_down_wide_narrow, ink.text, 20.dp)
        Text(t(labels[at]), style = MaterialTheme.typography.titleSmall)
        Glyph(R.drawable.ic_chevron_down, size = 18.dp)
    }
    DropdownMenu(open, { open = false }, shape = MaterialTheme.shapes.medium, containerColor = if (ink.dark) ink.raised else ink.sheet) {
        labels.forEachIndexed { n, label ->
            DropdownMenuItem({ Text(t(label), style = MaterialTheme.typography.bodyLarge) }, { open = false; choose(n) }, Modifier.semantics { selected = n == at }, trailingIcon = if (n == at) ({ Glyph(R.drawable.ic_check, ink.text, 20.dp) }) else null)
        }
    }
}

/** Kotak bergambar: menekan gambarnya membuka pratinjau, menekan centangnya memilih. */
@Composable
fun FileTile(file: FileRec, media: Media?, modifier: Modifier = Modifier, ratio: Float = 1f, where: String? = null, open: () -> Unit) {
    val pulse = LocalPulse.current
    val on = file.path in pulse.picked
    val says = listOfNotNull(file.name, sz(file.size), media?.durationMs?.let { duration(it) }, where).joinToString()
    Box(modifier.aspectRatio(ratio).clip(RoundedCornerShape(10.dp)).then(if (on) Modifier.border(3.dp, ink.red, RoundedCornerShape(10.dp)) else Modifier)) {
        Box(Modifier.fillMaxSize().clickable(onClickLabel = t(if (file.visual || file.readable) R.string.preview else R.string.select), onClick = open).semantics { contentDescription = says }) {
            val inside = Modifier.fillMaxSize().then(if (on) Modifier.padding(3.dp) else Modifier)
            if (file.visual) Thumb(file, media, inside) else Named(file, inside)
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(6.dp).clearAndSetSemantics {}, Arrangement.SpaceBetween) {
                Pill(sz(file.size))
                if (LocalDensity.current.fontScale < 1.4f) media?.durationMs?.let { Pill(duration(it)) }
            }
        }
        TileCheck(on, says) { pulse.toggle(file, it) }
    }
}

/** File tanpa gambar dibedakan dari ikon dan namanya. Akhiran namanya tetap terbaca. */
@Composable
private fun Named(file: FileRec, modifier: Modifier) = Column(modifier.background(ink.raised).padding(start = 8.dp, end = 8.dp, bottom = 20.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Glyph(iconOf(file.kind), size = 24.dp)
    Text(file.name, Modifier.clearAndSetSemantics {}, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodySmall)
}

/** Centang di atas gambar: latar gelap supaya terbaca di foto apa pun. */
@Composable
fun TileCheck(on: Boolean, says: String, set: (Boolean) -> Unit) {
    val label = t(R.string.select_x, says)
    Box(Modifier.size(48.dp).toggleable(on, role = Role.Checkbox, onValueChange = set).semantics { contentDescription = label }, Alignment.Center) {
        Box(Modifier.size(34.dp).background(Color(0xB30E1114), RoundedCornerShape(10.dp)), Alignment.Center) { CheckMark(on, ink.red, ink.onRed, Color.White) }
    }
}

/** Salinan bisa bernama sama, jadi letaknya harus ikut disebut. */
private val Reason.copy: Boolean get() = this == Reason.KeptMain || this == Reason.ExactCopy || this == Reason.ExactCopyInUse || this == Reason.ExactCopyOtherStorage

/** Alasan sebuah file ada di kelompoknya. "Disimpan" hanya selama filenya memang tidak dicentang. */
@Composable
fun Why(entry: Entry, modifier: Modifier = Modifier, kept: Color = ink.greenText, color: Color = ink.text, maxLines: Int = Int.MAX_VALUE) {
    Muted(entry.why() ?: return, modifier, maxLines, if (entry.stays()) kept else color)
}

@Composable
private fun Entry.stays() = keep && file.path !in LocalPulse.current.picked

@Composable
fun Entry.why(): String? {
    val why = reasonText(reason ?: return null)
    return if (stays()) t(R.string.kept_as, why.replaceFirstChar(Char::lowercase)) else why
}

@Composable
private fun reasonText(reason: Reason): String = when (reason) {
    Reason.KeptLongest -> t(R.string.kept_longest)
    Reason.KeptLargest -> t(R.string.kept_largest)
    Reason.KeptLast -> t(R.string.kept_last)
    Reason.KeptSharpest -> t(R.string.kept_sharpest)
    Reason.SameTime -> t(R.string.same_time)
    is Reason.SecondsBefore -> many(R.plurals.seconds_before, reason.seconds.toInt())
    is Reason.SecondsAfter -> many(R.plurals.seconds_after, reason.seconds.toInt())
    is Reason.OnlySeconds -> if (reason.seconds == 0L) t(R.string.under_second) else many(R.plurals.only_seconds, reason.seconds.toInt())
    Reason.KeptMain -> t(R.string.kept_main)
    Reason.ExactCopy -> t(R.string.exact_copy)
    Reason.ExactCopyInUse -> t(R.string.exact_copy_in_use)
    Reason.ExactCopyOtherStorage -> t(R.string.exact_copy_elsewhere)
    is Reason.Installed -> t(R.string.apk_installed, reason.app)
    is Reason.NewerVersionHere -> t(R.string.apk_newer, reason.version)
    Reason.KeptNewest -> t(R.string.kept_newest)
    is Reason.Extracted -> t(R.string.zip_extracted, reason.folder)
    Reason.FailedDownload -> t(R.string.failed_download)
    Reason.OldDownload -> t(R.string.old_download)
}

@Composable
private fun PickSuggested(entries: List<Entry>) {
    val pulse = LocalPulse.current
    val wanted = entries.filter { it.suggested }.map { it.file }
    if (wanted.isEmpty()) return
    val all = wanted.all { it.path in pulse.picked }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Secondary(t(if (all) R.string.unpick else R.string.auto_pick) + "  " + sz(wanted.sumOf { it.size }), icon = if (all) R.drawable.ic_x else R.drawable.ic_list_checks, tint = ink.red) { pulse.toggle(wanted, !all) }
    }
}

@Composable
private fun Moments() {
    val pulse = LocalPulse.current
    val all = pulse.moments ?: return Comparing(pulse.momentsProgress)
    val (moments, clips) = all.moments to all.shortClips
    if (moments.isEmpty() && clips.isEmpty()) return BlankPage(R.drawable.ic_circle_check, t(R.string.empty_moments), tint = ink.greenText)
    GroupGrid {
        full { PickSuggested(moments.flatten()) }
        if (moments.isNotEmpty()) full { Heading(t(R.string.same_moment)) }
        items(moments, { it[0].file.path }) { GroupCard(it) }
        if (clips.isNotEmpty()) {
            // Tidak ada salinan yang disimpan, jadi dipilih terpisah dari yang mirip.
            full { Column { Heading(t(R.string.short_clips)); PickSuggested(clips) } }
            full { Sheet { Entries(clips, Modifier.padding(14.dp)) } }
        }
    }
}

@Composable
private fun Comparing(progress: Float?) = Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp)) {
    Text(t(R.string.comparing), style = MaterialTheme.typography.titleMedium)
    LinearProgressIndicator({ progress ?: 0f }, Modifier.fillMaxWidth(), ink.green, ink.raised, drawStopIndicator = {})
}

@Composable
private fun Twins() {
    val pulse = LocalPulse.current
    LaunchedEffect(pulse.found, pulse.checking) { pulse.findTwins() }
    Groups(pulse.twins ?: return Comparing(pulse.twinsProgress), empty = R.string.empty_twins, note = t(R.string.twins_note))
}

@Composable
private fun GroupGrid(gap: Dp = 14.dp, content: LazyGridScope.() -> Unit) {
    val state = rememberLazyGridState()
    LazyVerticalGrid(
        GridCells.Adaptive(340.dp), Modifier.fillMaxSize().bar(state), state, PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(gap), content = content,
    )
}

@Composable
private fun Groups(groups: List<Group>, empty: Int, flat: Boolean = false, note: String? = null) {
    val pulse = LocalPulse.current
    if (groups.isEmpty()) return BlankPage(R.drawable.ic_circle_check, t(empty), tint = ink.greenText)
    if (flat) {
        val entries = groups.flatten()
        val view = entries.map { it.file }.filter { it.visual }
        return GroupGrid(0.dp) {
            // Yang sekadar lama tidak disarankan, jadi harus ada cara mencentang semuanya sendiri.
            full {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { if (entries.any { it.suggested }) PickSuggested(entries) else Text(t(R.string.select_all), Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleMedium) }
                    PickAll(entries.extras(), t(R.string.select_all))
                }
            }
            items(entries, { it.file.path }) { FileRow(it.file, it) { pulse.nav.open(Over.View(view, view.indexOf(it.file))) } }
        }
    }
    GroupGrid {
        full { Column { PickSuggested(groups.flatten()); if (note != null) Muted(note) } }
        items(groups, { it[0].file.path }) { GroupCard(it) }
    }
}

@Composable
private fun GroupCard(group: Group) {
    val pulse = LocalPulse.current
    val rest = group.extras()
    val all = rest.all { it.path in pulse.picked }
    val visual = group.all { it.file.visual }
    val title = when (group[0].reason) {
        Reason.KeptMain -> many(R.plurals.twins_group, group.size)
        else -> kindName(group[0].file.kind, group.size)
    }
    Sheet {
        FlowRow(Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 8.dp), Arrangement.SpaceBetween, Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.padding(end = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Secondary(t(if (all) R.string.unpick else R.string.pick_rest)) { pulse.toggle(rest, !all) }
        }
        if (visual) {
            Entries(group, Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp))
            Secondary(t(R.string.compare), Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp), R.drawable.ic_columns_2) { pulse.nav.open(Over.Compare(group)) }
        } else Column(Modifier.padding(start = 2.dp, end = 14.dp, bottom = 8.dp)) {
            val (shown, more) = firstOf(group)
            shown.forEachIndexed { n, entry -> FileRow(entry.file, entry, last = n == group.lastIndex) {} }
            more()
        }
    }
}

/** Dua gambar per baris di HP, lebih banyak di layar lebar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Entries(entries: List<Entry>, modifier: Modifier) {
    val pulse = LocalPulse.current
    val media = pulse.found!!.library.media
    val files = entries.map { it.file }
    val (shown, more) = firstOf(entries)
    Column(modifier) {
        for (pair in shown.chunked(2)) Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(10.dp)) {
            for (entry in pair) Column(Modifier.weight(1f)) {
                FileTile(entry.file, media[entry.file.path], Modifier.fillMaxWidth(), 1.35f, if (entry.reason?.copy == true) shortPath(entry.file.folder.path, pulse.volumes) else null) { pulse.nav.open(Over.View(files, files.indexOf(entry.file))) }
                Why(entry, Modifier.padding(top = 6.dp))
                if (entries[0].reason == Reason.KeptMain) Place(entry.file, lines = 2)
            }
            if (pair.size == 1) Box(Modifier.weight(1f))
        }
        more()
    }
}

/** Satu kelompok bisa berisi ribuan salinan, dan semuanya sekaligus akan membekukan layar. Ditampilkan bertahap: isinya dan tombol untuk yang berikutnya. */
@Composable
private fun firstOf(entries: List<Entry>): Pair<List<Entry>, @Composable () -> Unit> {
    var limit by rememberSaveable(entries[0].file.path) { mutableIntStateOf(12) }
    return entries.take(limit) to { if (entries.size > limit) Quiet(many(R.plurals.show_more, minOf(entries.size - limit, 48))) { limit += 48 } }
}

@Composable
private fun WhatsAppList(found: Found) {
    val pulse = LocalPulse.current
    val apps = found.whatsApps.filterValues { it.isNotEmpty() }
    if (apps.isEmpty()) return BlankPage(R.drawable.ic_message_circle, t(R.string.empty_whatsapp))
    val state = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize().bar(state), state, PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        for ((pkg, all) in apps) for (sent in listOf(true, false)) {
            val parts = all.entries.filter { it.key.sent == sent }.map { (part, files) -> Triple(part, files.size, files.sumOf { it.size }) }.filter { it.third > 0 }.sortedByDescending { it.third }
            if (parts.isNotEmpty()) item {
                Heading(t(if (sent) R.string.wa_sent else R.string.wa_received) + if (apps.size > 1) " · " + whatsAppName(pkg) else "", Modifier.padding(start = 4.dp, top = 8.dp))
                Sheet {
                    parts.forEachIndexed { n, (part, amount, size) ->
                        if (n > 0) Split(70.dp)
                        Line(
                            waPartName(part), sub = many(R.plurals.files, amount), size = sz(size), trailing = { Glyph(R.drawable.ic_chevron_right, size = 20.dp, modifier = Modifier.padding(end = 12.dp)) },
                            leading = { Tile(when (part) {
                                WaPart.SENT_VIDEO, WaPart.VIDEO -> R.drawable.ic_file_video
                                WaPart.SENT_PHOTO, WaPart.PHOTO -> R.drawable.ic_file_image
                                WaPart.SENT_DOCUMENT, WaPart.DOCUMENT -> R.drawable.ic_file_text
                                WaPart.VOICE -> R.drawable.ic_mic
                                WaPart.AUDIO -> R.drawable.ic_music
                                WaPart.STICKER -> R.drawable.ic_sticker
                            }) },
                        ) { pulse.nav.whatsApp = pkg to part }
                    }
                }
            }
        }
    }
}
