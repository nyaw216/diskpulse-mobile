package io.github.nyaw216.diskpulse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nyaw216.diskpulse.core.Entry
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Group
import io.github.nyaw216.diskpulse.core.Kind
import io.github.nyaw216.diskpulse.core.Media
import io.github.nyaw216.diskpulse.core.Page
import io.github.nyaw216.diskpulse.core.Reason
import io.github.nyaw216.diskpulse.core.WaPart
import io.github.nyaw216.diskpulse.core.duration
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Sort(val label: Int) { BIGGEST(R.string.sort_biggest), NEWEST(R.string.sort_newest), OLDEST(R.string.sort_oldest), LONGEST(R.string.sort_longest), NAME(R.string.sort_name) }

val FileRec.visual: Boolean get() = kind == Kind.PHOTO || kind == Kind.VIDEO

fun Pulse.toggle(file: FileRec, on: Boolean) { if (on) picked[file.path] = file else picked.remove(file.path) }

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
    val holder = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        if (inside == null) TitleBar(t(R.string.tab_files), help = Topic.FILES) { Refresh() }
        else TitleBar(waPartName(inside.second) + if (found?.whatsApps.orEmpty().count { it.value.isNotEmpty() } > 1) " · " + whatsAppName(inside.first) else "", back = true, help = Topic.FILES)
        if (inside == null) VolumeTabs()
        when {
            !pulse.filesAllowed -> NeedFiles()
            found == null && pulse.failed -> Failed()
            found == null -> Checking()
            inside != null -> Box(Modifier.weight(1f)) {
                holder.SaveableStateProvider("$inside") {
                    Files(found.whatsApps[inside.first]?.get(inside.second).orEmpty(), note = t(R.string.wa_note))
                }
            }
            else -> {
                Tabs(found)
                Box(Modifier.weight(1f)) {
                    holder.SaveableStateProvider(nav.files) {
                        when (nav.files) {
                            FilesTab.VIDEO -> Files(found.videos)
                            FilesTab.PHOTO -> Files(found.photos)
                            FilesTab.DOCUMENT -> Files(found.documents, rows = true)
                            FilesTab.BIG -> Files(found.big, rows = true)
                            FilesTab.WHATSAPP -> WhatsAppList(found)
                            FilesTab.MOMENTS -> Moments()
                            FilesTab.DOWNLOADS -> Groups(found.downloads, flat = true, empty = R.string.empty_downloads)
                            FilesTab.TWINS -> Twins()
                        }
                    }
                }
            }
        }
        if (pulse.picked.isNotEmpty()) PickBar()
    }
}

@Composable
private fun Tabs(found: Found) {
    val pulse = LocalPulse.current
    fun Group.size() = sumOf { it.file.size }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
        for (tab in FilesTab.entries) {
            val size = remember(found, pulse.twins, pulse.moments, tab) {
                when (tab) {
                    FilesTab.VIDEO -> found.videos.sumOf { it.size }
                    FilesTab.PHOTO -> found.photos.sumOf { it.size }
                    FilesTab.DOCUMENT -> found.documents.sumOf { it.size }
                    FilesTab.BIG -> found.big.sumOf { it.size }
                    FilesTab.WHATSAPP -> found.whatsApps.values.sumOf { parts -> parts.values.sumOf { files -> files.sumOf { it.size } } }
                    FilesTab.MOMENTS -> pulse.moments?.let { all -> all.moments.sumOf { it.size() } + all.shortClips.size() } ?: 0
                    FilesTab.DOWNLOADS -> found.downloads.sumOf { it.size() }
                    FilesTab.TWINS -> pulse.twins?.sumOf { group -> group.size() - group[0].file.size } ?: 0
                }
            }
            Chip(t(tab.label), if (size > 0) sz(size) else null, pulse.nav.files == tab, follow = true) { pulse.show(tab) }
        }
    }
}

/** Jumlah yang dipilih dan satu tombol. Hanya muncul bila ada yang dipilih. */
@Composable
private fun PickBar() {
    val pulse = LocalPulse.current
    val files = pulse.picked.values.toList()
    BottomBar {
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.padding(end = 8.dp)) {
                Text(things(files.map { it.name }), style = MaterialTheme.typography.titleMedium)
                Muted(sz(files.sumOf { it.size }))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Quiet(t(R.string.clear), color = ink.text) { pulse.clearPicks() }
                Primary(t(R.string.delete_dots), red = true, enabled = !pulse.settling) { pulse.ask(Asking(files, null, Page.FILES)) }
            }
        }
    }
}

private val FileRec.taken: Long @Composable get() = LocalPulse.current.found?.library?.media?.get(path)?.taken ?: modified

@Composable
private fun month(time: Long): String = DateTimeFormatter.ofPattern("LLLL yyyy", LocalLanguage.current).format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))

/** Daftar yang sudah diurutkan. `months` hanya bila diurutkan menurut waktu. */
private class Arranged(val files: List<FileRec>, val sort: Sort, val months: List<List<FileRec>>?)

private fun byMonth(files: List<FileRec>, media: Map<String, Media>, sort: Sort): List<List<FileRec>>? {
    if (sort != Sort.NEWEST && sort != Sort.OLDEST) return null
    val zone = ZoneId.systemDefault()
    return files.groupBy { YearMonth.from(Instant.ofEpochMilli(media[it.path]?.taken ?: it.modified).atZone(zone)) }.values.toList()
}

private fun arrange(files: List<FileRec>, media: Map<String, Media>, sort: Sort, query: String): List<FileRec> {
    val shown = if (query.isBlank()) files else files.filter { it.name.contains(query.trim(), ignoreCase = true) || it.folder.name.contains(query.trim(), ignoreCase = true) }
    fun by(key: (FileRec) -> Long) = shown.map { it to key(it) }.sortedByDescending { it.second }.map { it.first }
    return when (sort) {
        Sort.BIGGEST -> by { it.size }
        Sort.NEWEST -> by { media[it.path]?.taken ?: it.modified }
        Sort.OLDEST -> by { -(media[it.path]?.taken ?: it.modified) }
        Sort.LONGEST -> by { media[it.path]?.durationMs ?: -1 }
        Sort.NAME -> shown.sortedBy { it.name.lowercase() }
    }
}

/** Daftar satu jenis: kotak bergambar, atau baris untuk file campuran. Bisa diurutkan, dicari, dan dipilih semua. */
@Composable
private fun Files(files: List<FileRec>, rows: Boolean = files.none { it.visual }, note: String? = null) {
    val pulse = LocalPulse.current
    val media = pulse.found!!.library.media
    var sort by rememberSaveable { mutableStateOf(Sort.BIGGEST) }
    var query by rememberSaveable { mutableStateOf("") }
    val now by produceState(Arranged(files, Sort.BIGGEST, null), files, sort, query) { value = withContext(Dispatchers.Default) { arrange(files, media, sort, query).let { Arranged(it, sort, byMonth(it, media, sort)) } } }
    val shown = now.files
    // Yang disembunyikan pencarian dilepas pilihannya: yang tidak terlihat tidak boleh ikut terhapus.
    LaunchedEffect(shown) {
        if (pulse.picked.isEmpty()) return@LaunchedEffect
        val here = withContext(Dispatchers.Default) { shown.mapTo(HashSet()) { it.path } }
        pulse.picked.keys.filter { it !in here }.forEach(pulse.picked::remove)
    }
    val grid = rememberLazyGridState()
    val seen = remember { pulse.nav.upwards }
    LaunchedEffect(pulse.nav.upwards) { if (pulse.nav.upwards != seen) grid.scrollToItem(0) }
    if (files.isEmpty()) return Blank(R.drawable.ic_circle_check, t(R.string.empty_list), tint = ink.greenText)
    val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    val view = shown.filter { it.visual }
    LazyVerticalGrid(
        if (rows) GridCells.Adaptive(340.dp) else GridCells.Adaptive(104.dp * scale), Modifier.fillMaxSize().sweepToPick(grid, shown, pulse), grid, PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(if (rows) 16.dp else 6.dp), verticalArrangement = Arrangement.spacedBy(if (rows) 0.dp else 6.dp),
    ) {
        full { Tools(files, shown, sort, { sort = it }, query) { query = it } }
        if (note != null) full { Muted(note, Modifier.padding(bottom = 8.dp)) }
        if (!rows && view.size > 1) full { Secondary(t(R.string.swipe_open), Modifier.fillMaxWidth().padding(bottom = 6.dp), R.drawable.ic_gallery_horizontal) { pulse.nav.open(Over.Sort(view)) } }
        if (shown.isEmpty()) full { Blank(R.drawable.ic_search, t(R.string.nothing_found, query)) }
        for (month in now.months ?: listOf(shown)) {
            if (now.months != null) full { MonthHead(month) }
            if (rows) items(month, { it.path }) { FileRow(it, null) { pulse.nav.open(Over.View(view, view.indexOf(it))) } }
            else items(month, { it.path }) { file -> FileTile(file, media[file.path]) { pulse.nav.open(Over.View(shown, shown.indexOf(file))) } }
        }
    }
    if (shown.size > 90) Grip(grid) { at ->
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
    Heading(name, Modifier.padding(start = 4.dp)) { PickAll(files, name) }
}

/** Jumlahnya, dan centang untuk semuanya. */
@Composable
private fun PickAll(files: List<FileRec>, says: String) {
    val pulse = LocalPulse.current
    val all = files.isNotEmpty() && pulse.picked.size >= files.size && files.all { it.path in pulse.picked }
    if (LocalDensity.current.fontScale < 1.3f) Muted(count(files.size), Modifier.padding(start = 8.dp).clearAndSetSemantics {})
    Check(all, says, color = ink.red, onColor = ink.onRed) { on -> if (on) pulse.picked.putAll(files.associateBy { it.path }) else files.forEach { pulse.picked.remove(it.path) } }
}

private fun LazyGridScope.full(content: @Composable () -> Unit) = item(span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun Tools(files: List<FileRec>, shown: List<FileRec>, sort: Sort, setSort: (Sort) -> Unit, query: String, setQuery: (String) -> Unit) = Column {
    var searching by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
    if (searching) {
        val focus = remember { FocusRequester() }
        val manager = LocalFocusManager.current
        LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
        OutlinedTextField(
            query, setQuery, Modifier.fillMaxWidth().padding(vertical = 6.dp).focusRequester(focus), placeholder = { Text(t(R.string.search_hint)) }, leadingIcon = { Glyph(R.drawable.ic_search) },
            trailingIcon = { IconTap(R.drawable.ic_x, t(R.string.close_search)) { setQuery(""); searching = false } }, singleLine = true, shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { manager.clearFocus() },
        )
    }
    val choices = Sort.entries.filter { it != Sort.LONGEST || files.any { file -> file.kind == Kind.VIDEO } }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        SortMenu(choices.map { it.label }, choices.indexOf(sort)) { setSort(choices[it]) }
        Box(Modifier.weight(1f))
        if (!searching) IconTap(R.drawable.ic_search, t(R.string.search)) { searching = true }
        if (shown.isNotEmpty()) PickAll(shown, t(R.string.select_all))
    }
}

/** Urutan yang dipakai, dan pilihannya saat ditekan. */
@Composable
fun SortMenu(labels: List<Int>, at: Int, choose: (Int) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = t(R.string.sort)) { open = true }.heightIn(min = 48.dp).padding(horizontal = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Glyph(R.drawable.ic_arrow_down_wide_narrow, ink.text, 20.dp)
        Text(t(labels[at]), style = MaterialTheme.typography.titleSmall)
        Glyph(R.drawable.ic_chevron_down, size = 18.dp)
    }
    DropdownMenu(open, { open = false }, shape = MaterialTheme.shapes.medium, containerColor = if (ink.dark) ink.raised else ink.sheet) {
        labels.forEachIndexed { n, label ->
            DropdownMenuItem({ Text(t(label), style = MaterialTheme.typography.bodyLarge) }, { open = false; choose(n) }, trailingIcon = if (n == at) ({ Glyph(R.drawable.ic_check, ink.text, 20.dp) }) else null)
        }
    }
}

/** Kotak bergambar: menekan gambarnya membuka pratinjau, menekan centangnya memilih. */
@Composable
fun FileTile(file: FileRec, media: Media?, modifier: Modifier = Modifier, ratio: Float = 1f, where: String? = null, open: () -> Unit) {
    val pulse = LocalPulse.current
    val on = file.path in pulse.picked
    val says = listOfNotNull(file.name, sz(file.size), where).joinToString()
    Box(modifier.aspectRatio(ratio).clip(RoundedCornerShape(10.dp)).then(if (on) Modifier.border(3.dp, ink.red, RoundedCornerShape(10.dp)) else Modifier)) {
        Box(Modifier.fillMaxSize().clickable(onClickLabel = t(R.string.preview), onClick = open).semantics { contentDescription = says }) {
            Thumb(file, media, Modifier.fillMaxSize().then(if (on) Modifier.padding(3.dp) else Modifier))
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(6.dp), Arrangement.SpaceBetween) {
                Pill(sz(file.size))
                if (LocalDensity.current.fontScale < 1.4f) media?.durationMs?.let { Pill(duration(it)) }
            }
        }
        TileCheck(on, says) { pulse.toggle(file, it) }
    }
}

/** Centang di atas gambar: latar gelap supaya terbaca di foto apa pun. */
@Composable
fun TileCheck(on: Boolean, says: String, set: (Boolean) -> Unit) {
    val label = t(R.string.select_x, says)
    Box(Modifier.size(48.dp).toggleable(on, role = Role.Checkbox, onValueChange = set).semantics { contentDescription = label }, Alignment.Center) {
        Box(Modifier.size(34.dp).background(Color(0xB30E1114), RoundedCornerShape(10.dp)), Alignment.Center) { CheckMark(on, ink.red, ink.onRed, Color.White) }
    }
}

@Composable
fun FileRow(file: FileRec, entry: Entry?, last: Boolean = false, open: () -> Unit) {
    val pulse = LocalPulse.current
    val on = file.path in pulse.picked
    val roots = pulse.volumes.map { it.root }
    val stacked = LocalDensity.current.fontScale >= 1.3f
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val where = if (entry?.reason?.copy == true) shortPath(file.folder.path, roots) else null
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Check(on, listOfNotNull(file.name, sz(file.size), where).joinToString(), color = ink.red, onColor = ink.onRed) { pulse.toggle(file, it) }
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = t(if (file.visual || file.readable) R.string.preview else R.string.select)) { if (file.visual) open() else if (file.readable) scope.launch { context.read(file) } else pulse.toggle(file, !on) }.heightIn(min = 64.dp).padding(vertical = 8.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Thumb(file, pulse.found?.library?.media?.get(file.path), Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)), 24.dp)
                Column(Modifier.weight(1f)) {
                    Text(file.name, maxLines = if (stacked) 4 else 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    if (stacked) Text(sz(file.size), style = MaterialTheme.typography.titleSmall)
                    if (entry?.reason != null) {
                        Muted(reasonText(entry.reason!!), color = if (entry.keep) ink.greenText else ink.muted)
                        if (where != null) Muted(where, maxLines = 2)
                    }
                    else Muted(listOfNotNull(ago(file.modified).replaceFirstChar { it.uppercase() }, shortPath(file.folder.path, roots).takeIf { it != file.folder.path }).joinToString(" · "), maxLines = if (stacked) 4 else 2)
                }
                if (!stacked) Text(sz(file.size), maxLines = 1, style = MaterialTheme.typography.titleSmall)
            }
        }
        if (!last) Split(48.dp)
    }
}

/** Salinan bisa bernama sama, jadi letaknya harus ikut disebut. */
private val Reason.copy: Boolean get() = this == Reason.KeptMain || this == Reason.ExactCopy || this == Reason.ExactCopyInUse || this == Reason.ExactCopyOtherStorage

@Composable
fun reasonText(reason: Reason): String = when (reason) {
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
        Secondary(t(if (all) R.string.unpick else R.string.auto_pick) + "  " + sz(wanted.sumOf { it.size }), icon = if (all) R.drawable.ic_x else R.drawable.ic_list_checks, tint = ink.red) { wanted.forEach { pulse.toggle(it, !all) } }
    }
}

@Composable
private fun Moments() {
    val pulse = LocalPulse.current
    val all = pulse.moments ?: return Comparing(pulse.momentsProgress)
    val (moments, clips) = all.moments to all.shortClips
    if (moments.isEmpty() && clips.isEmpty()) return Blank(R.drawable.ic_circle_check, t(R.string.empty_moments), tint = ink.greenText)
    GroupGrid {
        full { PickSuggested(moments.flatten() + clips) }
        if (moments.isNotEmpty()) full { Heading(t(R.string.same_moment)) }
        items(moments, { it[0].file.path }) { GroupCard(it) }
        if (clips.isNotEmpty()) {
            full { Heading(t(R.string.short_clips)) }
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
    LaunchedEffect(pulse.found) { pulse.findTwins() }
    Groups(pulse.twins ?: return Comparing(pulse.twinsProgress), empty = R.string.empty_twins, note = t(R.string.twins_note))
}

@Composable
private fun GroupGrid(content: LazyGridScope.() -> Unit) = LazyVerticalGrid(
    GridCells.Adaptive(340.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content,
)

@Composable
private fun Groups(groups: List<Group>, empty: Int, flat: Boolean = false, note: String? = null) {
    val pulse = LocalPulse.current
    if (groups.isEmpty()) return Blank(R.drawable.ic_circle_check, t(empty), tint = ink.greenText)
    if (flat) {
        val entries = groups.flatten()
        val view = entries.map { it.file }.filter { it.visual }
        return LazyVerticalGrid(GridCells.Adaptive(340.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            full { PickSuggested(entries) }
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
    val rest = group.filter { !it.keep }.map { it.file }
    val all = rest.all { it.path in pulse.picked }
    val visual = group.all { it.file.visual }
    val title = when (group[0].reason) {
        Reason.KeptMain -> many(R.plurals.twins_group, group.size)
        else -> kindName(group[0].file.kind, group.size)
    }
    Sheet {
        FlowRow(Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 8.dp), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.padding(end = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Secondary(t(if (all) R.string.unpick else R.string.pick_rest)) { rest.forEach { pulse.toggle(it, !all) } }
        }
        if (visual) {
            Entries(group, Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp))
            Secondary(t(R.string.compare), Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp), R.drawable.ic_columns_2) { pulse.nav.open(Over.Compare(group)) }
        } else Column(Modifier.padding(start = 2.dp, end = 14.dp, bottom = 8.dp)) { group.forEachIndexed { n, entry -> FileRow(entry.file, entry, last = n == group.lastIndex) {} } }
    }
}

/** Dua gambar per baris di HP, lebih banyak di layar lebar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Entries(entries: List<Entry>, modifier: Modifier) {
    val pulse = LocalPulse.current
    val media = pulse.found!!.library.media
    val roots = pulse.volumes.map { it.root }
    val files = entries.map { it.file }
    var all by rememberSaveable(files[0].path) { mutableStateOf(false) }
    val shown = if (all) entries else entries.take(12)
    Column(modifier) {
        for (pair in shown.chunked(2)) Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(10.dp)) {
            for (entry in pair) Column(Modifier.weight(1f)) {
                FileTile(entry.file, media[entry.file.path], Modifier.fillMaxWidth(), 1.35f, if (entry.reason?.copy == true) shortPath(entry.file.folder.path, roots) else null) { pulse.nav.open(Over.View(files, files.indexOf(entry.file))) }
                entry.reason?.let { Muted(reasonText(it), Modifier.padding(top = 6.dp), color = if (entry.keep) ink.greenText else ink.text) }
                if (entries[0].reason == Reason.KeptMain) Muted(shortPath(entry.file.folder.path, roots).let { if (it == entry.file.folder.path) entry.file.name else it }, maxLines = 2)
            }
            if (pair.size == 1) Box(Modifier.weight(1f))
        }
        if (entries.size > shown.size) Quiet(many(R.plurals.show_more, entries.size - shown.size)) { all = true }
    }
}

@Composable
private fun WhatsAppList(found: Found) {
    val pulse = LocalPulse.current
    val apps = found.whatsApps.filterValues { it.isNotEmpty() }
    if (apps.isEmpty()) return Blank(R.drawable.ic_message_circle, t(R.string.empty_whatsapp))
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        for ((pkg, all) in apps) for (sent in listOf(true, false)) {
            val parts = all.entries.filter { it.key.name.startsWith("SENT") == sent }.map { (part, files) -> Triple(part, files.size, files.sumOf { it.size }) }.filter { it.third > 0 }.sortedByDescending { it.third }
            if (parts.isNotEmpty()) item {
                Heading(t(if (sent) R.string.wa_sent_copies else R.string.wa_received) + if (apps.size > 1) " · " + whatsAppName(pkg) else "", Modifier.padding(start = 4.dp, top = 8.dp))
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
                        ) { pulse.clearPicks(); pulse.nav.whatsApp = pkg to part }
                    }
                }
            }
        }
    }
}
