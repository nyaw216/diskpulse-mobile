package io.github.nyaw216.diskpulse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.nyaw216.diskpulse.core.Entry
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Folder
import io.github.nyaw216.diskpulse.core.Kind
import io.github.nyaw216.diskpulse.core.Page
import io.github.nyaw216.diskpulse.core.Reason
import io.github.nyaw216.diskpulse.core.everyFile
import kotlinx.coroutines.launch

/** Mencentang di mana pun memasukkannya ke keranjang yang sama. */
fun Pulse.toggle(file: FileRec, on: Boolean) { if (on) picked[file.path] = latest(file) else picked.remove(file.path) }

/** Daftar yang sudah terbuka sebelum pemeriksaan ulang masih memegang catatan lama, padahal hitungan per folder memakai folder yang baru. */
private fun Pulse.latest(file: FileRec): FileRec {
    val roots = found?.library?.roots.orEmpty()
    if (roots.any { it === file.folder.root }) return file
    return (roots.firstOrNull { it.path == file.folder.path } ?: folderAt(file.folder.path))?.files?.firstOrNull { it == file } ?: file
}

fun Pulse.toggle(files: Collection<FileRec>, on: Boolean) { if (on) picked.putAll(files.associate { it.path to latest(it) }) else files.forEach { picked.remove(it.path) } }

/** Yang dilindungi di dalamnya tidak ikut. Foldernya dicatat supaya ikut hilang bila isinya habis. */
fun Pulse.toggle(folder: Folder, on: Boolean) {
    val guard = found?.guard ?: return
    toggle(if (on) folder.everyFile().filter { guard.refuses(it.path, automatic = false) == null } else folder.everyFile(), on)
    if (on) pickedFolders += folder.path else pickedFolders.removeAll { it == folder.path || it.startsWith(folder.path + "/") }
}

/** Satu konfirmasi untuk semua yang dicentang, dari halaman mana pun. */
fun Pulse.askPicked() {
    // Folder yang semua isinya sudah dibatalkan satu per satu tidak lagi dipilih.
    val folders = pickedFolders.filter { at -> picked.keys.any { it.startsWith("$at/") } }.mapNotNull(::folderAt)
    ask(Asking(picked.values.toList(), folders, if (nav.tab == Tab.DISK) Page.DISK else Page.FILES))
}

/** Yang sudah dipilih dan apa yang bisa dilakukan dengannya. Hanya ada bila ada yang dipilih. `look`: dengan jalan ke daftarnya. `here`: ada yang dipilih di antara yang sedang dilihat. */
@Composable
fun PickBar(look: Boolean = true, here: () -> Boolean = { true }) {
    val pulse = LocalPulse.current
    val size by remember { derivedStateOf { pulse.picked.values.sumOf { it.size } } }
    val near by remember(here) { derivedStateOf(here) }
    if (pulse.picked.isEmpty()) return
    val n = many(R.plurals.files, pulse.picked.size)
    // Pilihan dari halaman lain ikut terbawa ke sini. Tanpa disebut, tombolnya dikira menghapus yang sedang dilihat.
    val sub = if (near) t(R.string.size_picked, sz(size)) else t(R.string.picked_elsewhere, sz(size))
    // Huruf besar: tulisannya sebaris di atas tombol, supaya daftarnya tetap kebagian tempat.
    val large = LocalDensity.current.fontScale >= 1.3f
    BottomBar {
        if (large) Text("$n · $sub", Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            // Lebih sempit dari sasaran sentuhnya, karena di kirinya hanya tepi layar.
            if (look) Box(Modifier.width(32.dp).wrapContentWidth(unbounded = true)) { IconTap(R.drawable.ic_x, t(R.string.unpick), ink.muted) { pulse.clearPicks() } }
            if (!large) PickCount(n, sub, Modifier.weight(1f))
            val wide = if (large) Modifier.weight(1f) else Modifier
            if (look) Secondary(t(R.string.look), wide.heightIn(min = 56.dp)) { pulse.nav.open(Over.Picked) }
            Primary(t(R.string.delete_dots), wide, red = true, enabled = !pulse.settling) { pulse.askPicked() }
        }
    }
}

@Composable
fun PickCount(files: String, sub: String, modifier: Modifier = Modifier) = Column(modifier) {
    Text(files, style = MaterialTheme.typography.titleMedium)
    Muted(sub)
}

/** Semua yang dicentang, dari halaman mana pun. Yang dibatalkan tetap di tempatnya, supaya bisa dicentang lagi. */
@Composable
fun PickedPage() {
    val pulse = LocalPulse.current
    // Setelah menghapus atau memeriksa ulang, daftarnya disusun lagi dari yang masih ada.
    val kinds = remember(pulse.found, pulse.settling) { pulse.picked.values.groupBy { it.kind }.toSortedMap().mapValues { (_, files) -> files.sortedByDescending { it.size } } }
    val visual = remember(kinds) { kinds.values.flatten().filter { it.visual } }
    Column(Modifier.fillMaxSize()) {
        TitleBar(t(if (kinds.isNotEmpty() && pulse.picked.isEmpty()) R.string.picked_none else R.string.picked_title), back = true) { if (pulse.picked.isNotEmpty()) Quiet(t(R.string.unpick), color = ink.text) { pulse.clearPicks() } }
        if (kinds.isEmpty()) return@Column Blank(R.drawable.ic_list_checks, t(R.string.picked_none))
        val grid = rememberLazyGridState()
        LazyVerticalGrid(GridCells.Adaptive(340.dp), Modifier.weight(1f).bar(grid), grid, contentPadding = PaddingValues(start = 8.dp, end = 16.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            for ((kind, files) in kinds) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    val name = kindName(kind, files.size)
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Check(files.all { it.path in pulse.picked }, name, part = files.any { it.path in pulse.picked }, color = ink.red, onColor = ink.onRed) { pulse.toggle(files, it) }
                        Heading(name, Modifier.weight(1f)) { Muted(sz(files.sumOf { it.size })) }
                    }
                }
                items(files, { it.path }) { FileRow(it, last = it === files.last()) { pulse.nav.open(Over.View(visual, visual.indexOf(it))) } }
            }
        }
        PickBar(look = false)
    }
}

/** Letak sebuah file. Ikon foldernya yang membedakannya dari keterangan lain, dan awal alamatnya selalu terbaca. */
@Composable
fun Place(file: FileRec, modifier: Modifier = Modifier, lines: Int = if (LocalDensity.current.fontScale >= 1.3f) 2 else 1) {
    val pulse = LocalPulse.current
    Row(modifier, Arrangement.spacedBy(5.dp)) {
        // Ikut membesar bersama tulisannya.
        Glyph(R.drawable.ic_folder, size = with(LocalDensity.current) { 14.sp.toDp() }, modifier = Modifier.padding(top = 3.dp))
        Text(shortPath(file.folder.path, pulse.volumes), color = ink.muted, maxLines = lines, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Kapan foto atau videonya dibuat, sama di setiap daftar dan di penampilnya. Selain itu, kapan filenya terakhir berubah. */
val FileRec.taken: Long @Composable get() = LocalPulse.current.found?.library?.media?.get(path)?.taken ?: modified

/** Nama selebar barisnya, lalu ukuran dan tanggal, alasan, dan letak: sama di setiap daftar file. `place` false bila letaknya sudah disebut halamannya. */
@Composable
fun RowScope.FileWords(file: FileRec, entry: Entry? = null, place: Boolean = true) = Column(Modifier.weight(1f)) {
    val large = LocalDensity.current.fontScale >= 1.3f
    Text(file.name, maxLines = if (large) 3 else 1, overflow = if (large) TextOverflow.Ellipsis else TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyLarge.run { if (large) copy(lineHeight = 1.2.em) else this })
    // Alasan "lebih dari 6 bulan" dihitung dari kapan diunduh, jadi tanggal itu yang ditulis.
    val (size, day, strong) = Triple(sz(file.size), date(if (entry?.reason == Reason.OldDownload) file.modified else file.taken), SpanStyle(ink.text, fontWeight = FontWeight.SemiBold))
    Text(buildAnnotatedString { withStyle(strong) { append(size) }; append(" · $day") }, color = ink.muted, style = MaterialTheme.typography.bodyMedium)
    if (entry != null) Why(entry)
    if (place) Place(file)
}

@Composable
fun FileRow(file: FileRec, entry: Entry? = null, last: Boolean = false, place: Boolean = true, open: () -> Unit) {
    val pulse = LocalPulse.current
    val on = file.path in pulse.picked
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Salinan bisa bernama dan berukuran sama, jadi yang terdengar harus menyebut letak dan alasannya juga.
            Check(on, listOfNotNull(file.name, sz(file.size), shortPath(file.folder.path, pulse.volumes).takeIf { place }, entry?.why()).joinToString(), color = ink.red, onColor = ink.onRed) { pulse.toggle(file, it) }
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = t(if (file.visual || file.readable) R.string.preview else R.string.select)) { if (file.visual) open() else if (file.readable) scope.launch { context.read(file) } else pulse.toggle(file, !on) }.heightIn(min = 64.dp).padding(vertical = 8.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Thumb(file, pulse.found?.library?.media?.get(file.path), Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)), 24.dp)
                FileWords(file, entry, place)
            }
        }
        if (!last) Split(48.dp)
    }
}

val FileRec.visual: Boolean get() = kind == Kind.PHOTO || kind == Kind.VIDEO
