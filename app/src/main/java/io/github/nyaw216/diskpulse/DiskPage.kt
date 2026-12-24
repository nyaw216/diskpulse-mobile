package io.github.nyaw216.diskpulse

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Folder
import io.github.nyaw216.diskpulse.core.Kind
import io.github.nyaw216.diskpulse.core.Page
import io.github.nyaw216.diskpulse.core.Refusal
import io.github.nyaw216.diskpulse.core.Rule
import io.github.nyaw216.diskpulse.core.downloading
import io.github.nyaw216.diskpulse.core.find
import io.github.nyaw216.diskpulse.core.hasFile
import io.github.nyaw216.diskpulse.core.refuses
import io.github.nyaw216.diskpulse.core.relative
import io.github.nyaw216.diskpulse.core.squarify
import io.github.nyaw216.diskpulse.core.withoutShared
import kotlinx.coroutines.launch

/** Satu kotak dan satu baris di Isi HP. `opens`: tempat yang dibuka bila ditekan. `lock`: alasan tidak bisa dihapus, bila sudah pasti. */
class Node(
    val id: String, val name: String, val size: Long, val zone: Zone, val folder: Folder? = null, val file: FileRec? = null, val app: AppInfo? = null,
    val opens: String? = null, @param:StringRes val lock: Int? = null, val count: Int = 0, val inside: List<Node> = emptyList(),
)

private fun List<AppInfo>.mediaOwner(pkg: String) = firstOrNull { it.pkg == pkg }?.label ?: nameWithoutApp(pkg)
/** Folder media milik aplikasi disebut menurut aplikasinya, bukan nama paketnya. */
private fun Pulse.folderTitle(at: String) = at.substringAfterLast('/').let { if (at.endsWith("/Android/media/$it")) apps.orEmpty().mediaOwner(it) else it }

@StringRes
fun refusalText(refusal: Refusal): Int = when (refusal) {
    Refusal.LOCKED -> R.string.why_locked
    Refusal.MAIN_FOLDER -> R.string.why_main
    Refusal.LATEST_BACKUP -> R.string.why_backup
    Refusal.OUTSIDE, Refusal.SYSTEM, Refusal.PERSONAL -> R.string.why_system
}

/** Alasan tidak bisa dihapus, atau null bila boleh. */
@StringRes
private fun Pulse.lockOf(node: Node): Int? = when {
    node.lock != null -> node.lock
    node.id == "trash" -> null
    node.app != null -> if (node.app.system) R.string.why_preinstalled else null
    node.file?.downloading == true -> R.string.why_downloading
    node.folder?.readable == false -> R.string.why_unreadable
    node.folder != null -> if (node.folder.hasFile { true }) found?.guard?.refuses(node.folder)?.let(::refusalText) else R.string.why_downloading
    else -> found?.guard?.refuses(node.id, false)?.let(::refusalText)
}

private fun zoneOf(folder: Folder): Zone = folder.relative.split('/').let { parts -> if (parts[0] == "Android" || parts.any { it.startsWith(".") }) Zone.APP_DATA else Zone.MINE }

private fun node(folder: Folder, name: String = folder.name): Node {
    val zone = zoneOf(folder)
    val inside = (folder.folders.map { Node(it.path, it.name, it.size, if (it.name.startsWith(".")) Zone.APP_DATA else zone) } + folder.files.map { Node(it.path, it.name, it.size, zone) }).sortedByDescending { it.size }.take(12)
    return Node(folder.path, name, folder.size, zone, folder = folder, opens = folder.path.takeIf { folder.readable }, inside = inside)
}

private fun node(file: FileRec, zone: Zone) = Node(file.path, if (file.downloading) file.name.split('-', limit = 3).last() else file.name, file.size, zone, file = file)

private fun node(app: AppInfo) = Node("app:${app.pkg}", app.label, app.size?.total ?: 0, if (app.game) Zone.GAME else Zone.APP, app = app)

/** Isi satu tempat, dari yang terbesar. Jumlahnya selalu sama dengan ukuran tempat itu. */
private fun nodesAt(at: String, found: Found, apps: List<AppInfo>, usage: Boolean, words: Resources): List<Node> {
    val shared = found.volumes.firstOrNull { it.primary }?.root.let { root -> found.library.roots.filter { it.path == root }.sumOf { it.size } + found.trash.filter { root != null && it.path.startsWith("$root/") }.sumOf { it.size } }
    val sized = apps.filter { it.size != null }.map { if (it.pkg.endsWith(".providers.media.module")) it.withData(withoutShared(it.size!!.data, shared)) else it }
    if (at == "apps" || at == "games") return sized.filter { it.game == (at == "games") }.map(::node).sortedByDescending { it.size }
    if (at.isNotEmpty()) {
        val root = found.library.roots.firstOrNull { at.startsWith(it.path + "/") } ?: return emptyList()
        val folder = root.find(at.substring(root.path.length + 1)) ?: return emptyList()
        val zone = zoneOf(folder)
        return (folder.folders.filter { it.count > 0 || !it.readable }.map { node(it) } + folder.files.map { node(it, zone) }).sortedByDescending { it.size }
    }
    val nodes = ArrayList<Node>()
    for (root in found.library.roots) {
        val card = if (found.library.roots.size > 1) found.volumes.firstOrNull { it.root == root.path }?.name?.let { " ($it)" }.orEmpty() else ""
        for (folder in root.folders) {
            if (folder.name != "Android") { if (folder.count > 0) nodes += node(folder, folder.name + card); continue }
            // Media aplikasi, seperti WhatsApp, diangkat ke sini supaya tidak tersembunyi di dalam folder bernama Android.
            val media = folder.find("media")?.folders.orEmpty()
            for (one in media) if (one.count > 0) nodes += node(one, words.getString(R.string.files_of, apps.mediaOwner(one.name)) + card)
            val rest = folder.size - media.sumOf { it.size }
            if (rest > 0) nodes += Node(folder.path, folder.name + card, rest, Zone.APP_DATA, lock = R.string.why_system)
        }
        nodes += root.files.map { node(it, Zone.MINE) }
    }
    val trash = found.trash.sumOf { it.size }
    if (trash > 0) nodes += Node("trash", words.getString(R.string.clean_trash), trash, Zone.MINE, count = found.trash.size)
    val primary = found.volumes.any { it.primary }
    if (primary) for ((id, name, zone) in listOf(Triple("apps", R.string.zone_app, Zone.APP), Triple("games", R.string.zone_game, Zone.GAME))) {
        val mine = sized.filter { it.game == (zone == Zone.GAME) }.map(::node).sortedByDescending { it.size }
        if (mine.isNotEmpty()) nodes += Node(id, words.getString(name), mine.sumOf { it.size }, zone, opens = id, count = mine.size, inside = mine.take(12))
    }
    val rest = found.volumes.sumOf { it.total - it.free } - nodes.sumOf { it.size }
    // Di kartu memori, selisih di bawah 1 MB hanya catatan milik format kartunya.
    if (rest > if (primary) 0 else 1_000_000) nodes += Node("system", words.getString(if (usage || !primary) R.string.zone_system else R.string.apps_and_system), rest, Zone.SYSTEM, lock = R.string.why_system)
    return nodes.sortedByDescending { it.size }
}

@Composable
fun DiskPage() {
    val pulse = LocalPulse.current
    val nav = pulse.nav
    val at = nav.diskAt
    val holder = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        val title = when (at) {
            "" -> t(R.string.tab_disk)
            "apps" -> t(R.string.zone_app)
            "games" -> t(R.string.zone_game)
            else -> pulse.folderTitle(at)
        }
        if (at.isEmpty()) TitleBar(title, help = Topic.DISK) { Refresh() }
        else TitleBar(title, back = true, help = Topic.DISK)
        if (at.isEmpty()) VolumeTabs()
        when {
            !pulse.filesAllowed -> NeedFiles()
            pulse.found == null && pulse.failed -> Failed()
            pulse.found == null || pulse.apps == null -> Checking()
            else -> holder.SaveableStateProvider(at) { Contents(at) }
        }
    }
}

@Composable
private fun Contents(at: String) {
    val pulse = LocalPulse.current
    val words = LocalContext.current.resources
    val nodes = remember(at, pulse.found, pulse.apps) { nodesAt(at, pulse.found!!, pulse.apps.orEmpty(), pulse.usageAllowed, words) }
    val total = nodes.sumOf { it.size }
    if (nodes.isEmpty()) return Blank(R.drawable.ic_folder_open, t(R.string.folder_empty))
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val open: (Node) -> Unit = { node -> if (node.file?.readable == true) scope.launch { context.read(node.file) } else pulse.open(node, nodes) }
    val head: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.spacedBy(10.dp)) {
            if (at.isEmpty()) {
                val volumes = pulse.found!!.volumes
                Text(t(R.string.used_of, sz(volumes.sumOf { it.total - it.free }), sz(volumes.sumOf { it.total })), style = MaterialTheme.typography.titleMedium)
            } else Text(listOfNotNull(sz(total), trail(at)).joinToString(" · "), color = ink.muted, style = MaterialTheme.typography.bodyMedium)
            Treemap(nodes, open)
        }
    }
    val list: LazyListScope.() -> Unit = { itemsIndexed(nodes, key = { _, it -> it.id }) { n, it -> NodeRow(it, n == 0, n == nodes.lastIndex, open) } }
    if (LocalConfiguration.current.screenWidthDp >= 840) Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(.5f).fillMaxHeight().padding(horizontal = 24.dp)) { head() }
        LazyColumn(Modifier.weight(.5f), contentPadding = PaddingValues(end = 24.dp, bottom = 24.dp)) { list() }
    } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) { item { head() }; list() }
}

/** "DCIM › Camera". Kosong satu tingkat di bawah tampilan awal. */
@Composable
private fun trail(at: String): String? {
    if ('/' !in at) return null
    val parts = shortPath(at, LocalPulse.current.volumes.map { it.root }).split('/').dropLast(1)
    return parts.joinToString(" › ").ifEmpty { null }
}

private fun Pulse.open(node: Node, among: List<Node>) {
    if (node.opens != null) nav.diskAt = node.opens
    else if (node.file?.visual == true) {
        val media = among.mapNotNull { it.file }.filter { it.visual }
        nav.open(Over.View(media, media.indexOf(node.file)))
    }
}

private val Node.pressable: Boolean get() = opens != null || file?.visual == true || file?.readable == true

@Composable
private fun NodeRow(node: Node, first: Boolean, last: Boolean, open: (Node) -> Unit) {
    val pulse = LocalPulse.current
    val context = LocalContext.current
    var explain by remember { mutableStateOf(false) }
    val lock = remember(node, pulse.found) { pulse.lockOf(node) }
    // Yang dikunci bisa jadi bukan folder ini, melainkan salah satu isinya.
    val inner = remember(node, pulse.found) { pulse.prefs.locked.filter { it.startsWith(node.id + "/", ignoreCase = true) } }
    val sub = when {
        explain && lock == R.string.why_locked && inner.isNotEmpty() -> t(R.string.holds_locked, inner.joinToString { it.substringAfterLast('/') })
        explain && lock != null -> t(lock)
        node.folder != null -> many(R.plurals.files, node.folder.count)
        node.file != null -> ago(node.file.modified).replaceFirstChar { it.uppercase() }
        node.app != null -> node.app.lastOpened?.takeIf { !node.app.system }?.let { t(R.string.opened, ago(it)) }
        node.id == "trash" -> many(R.plurals.files, node.count)
        node.count > 0 -> many(R.plurals.apps, node.count)
        else -> null
    }
    val shape = RoundedCornerShape(topStart = if (first) 16.dp else 0.dp, topEnd = if (first) 16.dp else 0.dp, bottomStart = if (last) 16.dp else 0.dp, bottomEnd = if (last) 16.dp else 0.dp)
    Column(Modifier.clip(shape).background(ink.sheet)) {
        if (!first) Split(70.dp)
        Line(
            node.name, sub = sub, answer = explain && lock != null, size = sz(node.size), onClick = if (node.pressable) ({ open(node) }) else null, onClickLabel = t(R.string.open),
            leading = {
                val media = node.file?.let { pulse.found?.library?.media?.get(it.path) }
                when {
                    node.app != null -> AppIcon(node.app.pkg)
                    node.file != null -> Thumb(node.file, media, Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)), 22.dp)
                    else -> Box(Modifier.size(40.dp).background(ink.of(node.zone).copy(alpha = .22f).compositeOver(ink.sheet), RoundedCornerShape(10.dp)), Alignment.Center) {
                        Glyph(when (node.id) { "apps" -> R.drawable.ic_layout_grid; "games" -> R.drawable.ic_gamepad_2; "system" -> R.drawable.ic_smartphone; "trash" -> R.drawable.ic_trash_2; else -> R.drawable.ic_folder }, ink.text, 22.dp)
                    }
                }
            },
            trailing = {
                when {
                    node.id == "apps" || node.id == "games" || lock == R.string.why_main -> Glyph(R.drawable.ic_chevron_right, size = 20.dp, modifier = Modifier.padding(14.dp))
                    lock != null -> IconTap(R.drawable.ic_lock, t(R.string.why_not, node.name), ink.muted) { explain = !explain }
                    node.id == "trash" -> IconTap(R.drawable.ic_trash_2, t(R.string.empty_trash)) { pulse.ask(Cleaning(pulse.found?.clean.orEmpty().filter { it.rule == Rule.TRASH }, false, null)) }
                    node.app != null -> IconTap(R.drawable.ic_trash_2, t(R.string.uninstall_x, node.name)) { context.uninstall(node.app.pkg) }
                    else -> IconTap(R.drawable.ic_trash_2, t(R.string.delete_x, node.name)) { pulse.ask(Asking(listOfNotNull(node.file), node.folder, Page.DISK, node.folder?.let { pulse.folderTitle(it.path) }.orEmpty())) }
                }
            },
        )
    }
}

/** Makin besar kotaknya, makin banyak ruangnya. Daftar di bawahnya memuat hal yang sama untuk pembaca layar. */
@Composable
private fun Treemap(nodes: List<Node>, open: (Node) -> Unit) = Column(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(8.dp)) {
    val rest = t(R.string.small_rest)
    BoxWithConstraints(Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp * .34f).coerceIn(190f, 420f).dp).clip(RoundedCornerShape(14.dp))) {
        val density = LocalDensity.current
        val scale = density.fontScale
        val cells = remember(nodes, maxWidth, maxHeight, rest) {
            val total = nodes.sumOf { it.size }
            val (large, small) = nodes.filter { it.size > 0 }.withIndex().partition { (n, it) -> n < 24 && it.size * 400 > total }
            squarify(large.map { it.value } + Node("rest", rest, small.sumOf { it.value.size }, nodes.first().zone), maxWidth.value + 2, maxHeight.value + 2) { it.size }
        }
        for (cell in cells) {
            val node = cell.of
            val shape = RoundedCornerShape(8.dp)
            val named = cell.w > 58 * scale && cell.h > 30 * scale
            Box(
                Modifier.offset(cell.x.dp, cell.y.dp).size((cell.w - 2).coerceAtLeast(1f).dp, (cell.h - 2).coerceAtLeast(1f).dp).clip(shape).background(ink.of(node.zone).copy(alpha = if (ink.dark) .30f else .26f).compositeOver(ink.sheet)).border(1.dp, ink.of(node.zone).copy(alpha = .75f), shape)
                    .then(if (node.pressable) Modifier.clickable { open(node) } else Modifier),
            ) {
                val top = (if (cell.h > 48 * scale) 40 else 22) * scale
                val inner = remember(cell, scale) { if (node.inside.size > 1 && cell.w > 90 * scale && cell.h > 92 * scale) squarify(node.inside, cell.w - 10, cell.h - 7 - top) { it.size } else emptyList() }
                for (part in inner) if (part.w > 4 && part.h > 4) Box(
                    Modifier.offset((part.x + 4).dp, (part.y + top).dp).size((part.w - 2).dp, (part.h - 2).dp).background(ink.of(part.of.zone).copy(alpha = if (ink.dark) .42f else .45f).compositeOver(ink.sheet), RoundedCornerShape(5.dp)),
                ) { if (part.w > 48 * scale && part.h > 22 * scale) Text(part.of.name, Modifier.padding(horizontal = 5.dp, vertical = 2.dp), ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall) }
                if (named) Column(Modifier.padding(horizontal = 7.dp, vertical = 4.dp)) {
                    Text(node.name, color = ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    if (cell.h > 48 * scale) Text(sz(node.size), color = ink.text, maxLines = 1, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    val zones = nodes.filter { it.size > 0 }.mapTo(HashSet()) { it.zone }
    if (zones.size > 1) FlowRow(Modifier.padding(horizontal = 2.dp), Arrangement.spacedBy(14.dp), Arrangement.spacedBy(4.dp)) {
        for (zone in Zone.entries.filter { it in zones }) Legend(ink.of(zone), t(when (zone) {
            Zone.SYSTEM -> R.string.zone_system
            Zone.APP -> R.string.zone_app
            Zone.GAME -> R.string.zone_game
            Zone.MINE -> R.string.zone_mine
            Zone.APP_DATA -> R.string.zone_app_data
        }), "")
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
