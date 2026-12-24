package io.github.nyaw216.diskpulse

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.nyaw216.diskpulse.core.CleanItem
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Folder
import io.github.nyaw216.diskpulse.core.Kind
import io.github.nyaw216.diskpulse.core.Rule
import io.github.nyaw216.diskpulse.core.WaPart
import io.github.nyaw216.diskpulse.core.kindOf

const val CACHE = "cache"

/** Cache yang dibersihkan jendela Android sekaligus. Null bila ukurannya tidak bisa diketahui sebelumnya. */
/** Folder kosong yang ditinggal Android pun memakan beberapa KB, jadi di bawah 1 MB dianggap sudah bersih. */
val Pulse.sharedCache: Long? get() = if (!filesAllowed) 0 else if (Build.VERSION.SDK_INT < 31 || !usageAllowed) { if (System.currentTimeMillis() - cacheCleared < DAY) 0 else null } else apps?.sumOf { it.size?.sharedCache ?: 0 }?.let { if (it < 1_000_000) 0 else it }

/** Cache yang hanya bisa dibersihkan dari halaman tiap aplikasi, dari yang terbesar. */
fun Pulse.innerCaches(): List<AppInfo> = apps.orEmpty().filter { it.innerCache >= 50_000_000 }.sortedByDescending { it.innerCache }
val AppInfo.innerCache: Long get() = size?.let { it.cache - (it.sharedCache ?: 0) } ?: 0

fun ruleIcon(rule: Rule) = when (rule) {
    Rule.APK -> R.drawable.ic_package_check
    Rule.FAILED -> R.drawable.ic_download
    Rule.STATUS -> R.drawable.ic_message_circle
    Rule.EMPTY -> R.drawable.ic_folder
    Rule.OLD_BACKUP -> R.drawable.ic_database
    Rule.TRASH -> R.drawable.ic_trash_2
    Rule.LEFTOVER -> R.drawable.ic_package_x
}

@Composable
fun ruleName(item: CleanItem): String = when (item.rule) {
    Rule.APK -> t(R.string.clean_apk)
    Rule.FAILED -> t(R.string.clean_failed)
    Rule.STATUS -> t(R.string.clean_status, whatsAppName(item.owner!!))
    Rule.EMPTY -> t(R.string.clean_empty)
    Rule.OLD_BACKUP -> t(R.string.clean_backup, whatsAppName(item.owner!!))
    Rule.TRASH -> t(R.string.clean_trash)
    Rule.LEFTOVER -> t(R.string.clean_leftover)
}

fun whatsAppName(pkg: String) = if (pkg.endsWith("w4b")) "WhatsApp Business" else "WhatsApp"

/** Nama aplikasi yang sudah tidak terpasang tinggal nama paketnya, kecuali WhatsApp. */
fun nameWithoutApp(pkg: String) = if (pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b") whatsAppName(pkg) else pkg

@Composable
fun CleanPage() {
    val pulse = LocalPulse.current
    val context = LocalContext.current
    val found = pulse.found
    val items = found?.clean.orEmpty()
    val cacheSize = pulse.sharedCache
    val now = pulse.toClean()
    val chosen = now.items
    val label = now.label()
    val ready = pulse.apps != null && (found != null || !pulse.filesAllowed)

    // Yang aman sudah habis tetapi HP-nya tetap hampir penuh: antar ke file yang paling banyak memakan tempat.
    val more = found?.takeIf { it.tight && label.isEmpty() }?.largest?.first
    val action: @Composable () -> Unit = {
        if (ready && more != null) Primary(t(R.string.see_largest), Modifier.fillMaxWidth()) { pulse.show(more) }
        else if (ready && !now.empty) Primary(now.action(), Modifier.fillMaxWidth(), enabled = !pulse.settling) { pulse.ask(now) }
    }
    val primary = found?.volumes?.any { it.primary } ?: true
    val title = when {
        label.isNotEmpty() -> t(R.string.can_clean, label)
        !pulse.filesAllowed || pulse.failed -> t(R.string.not_checked)
        found?.tight == true -> t(R.string.still_full)
        primary && pulse.innerCaches().isNotEmpty() -> t(R.string.only_inner)
        chosen.isNotEmpty() -> t(R.string.only_empty)
        else -> t(R.string.all_clean)
    }
    val head: @Composable () -> Unit = { Head(ready, now.total, title, found?.volumes ?: pulse.volumes.filter { it.primary }) }
    val list: LazyListScope.() -> Unit = {
        if (ready) {
            if (!pulse.filesAllowed) item { FilesAsk() }
            else if (pulse.failed) item { Failed() }
            item { SafeList(items.filter { it.rule.safe }, cacheSize) }
            if (primary) item { MoreCache() }
            items.filter { !it.rule.safe }.let { own -> if (own.isNotEmpty()) item { OwnChoice(own) } }
            if (found != null) item { Doors() }
        }
    }
    val padding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
    Column(Modifier.fillMaxSize()) {
        TitleBar(t(R.string.app_name), help = Topic.CLEAN) { Refresh() }
        VolumeTabs()
        if (LocalConfiguration.current.screenWidthDp >= 840) Row(Modifier.weight(1f)) {
            Column(Modifier.weight(.42f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), Arrangement.spacedBy(24.dp)) { head(); action() }
            LazyColumn(Modifier.weight(.58f).fillMaxHeight(), contentPadding = padding, content = list)
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = padding) { item { head() }; list() }
            if (ready && (more != null || !now.empty)) BottomBar { action() }
        }
    }
}

/** Yang tercentang di Bersihkan. `own`: ikutkan yang butuh pertimbangan, bila dicentang sendiri. */
fun Pulse.toClean(own: Boolean = true): Cleaning {
    val size = sharedCache
    val cache = CACHE !in cleanOff && size != 0L && (found?.volumes?.any { it.primary } ?: true)
    return Cleaning(found?.clean.orEmpty().filter { if (it.rule.safe) it.id !in cleanOff else own && it.id in cleanOn }, cache, size)
}

@Composable fun Cleaning.label(): String = cleanAmount(total, cache && cacheSize == null)

/** Tulisan tombolnya: "Bersihkan 180 MB + cache", "Bersihkan cache", atau "Bersihkan". */
@Composable fun Cleaning.action(): String = label().let { if (it.isEmpty()) t(R.string.clean) else t(R.string.clean_amount, it.replaceFirstChar(Char::lowercase)) }

/** "2,4 GB", atau "180 MB + cache" bila ukuran cache baru diketahui setelah dibersihkan. Kosong bila yang dipilih tidak memakan ruang. */
@Composable
fun cleanAmount(total: Long, unknownCache: Boolean): String = when {
    unknownCache && total > 0 -> t(R.string.amount_plus_cache, sz(total))
    unknownCache -> t(R.string.cache_word)
    total > 0 -> sz(total)
    else -> ""
}

@Composable
private fun Head(ready: Boolean, total: Long, title: String, volumes: List<Volume>) {
    val pulse = LocalPulse.current
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
        if (!ready) {
            Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Text(t(R.string.checking), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                Muted(many(R.plurals.files, pulse.checkedFiles), Modifier.padding(top = 4.dp))
            }
            LinearProgressIndicator(Modifier.fillMaxWidth(), ink.green, ink.raised)
            return@Column
        }
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
        val (all, free) = volumes.sumOf { it.total } to volumes.sumOf { it.free }
        StorageBar(all - free, total, all)
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp), Arrangement.spacedBy(6.dp)) {
            Legend(ink.used, t(R.string.used), sz(all - free))
            if (total > 0) Legend(ink.green, t(R.string.cleanable), "")
            Legend(ink.raised, t(R.string.free), sz(free), hollow = true)
        }
    }
}

@Composable
private fun SafeList(items: List<CleanItem>, cacheSize: Long?) {
    val pulse = LocalPulse.current
    val showCache = cacheSize != 0L && (pulse.chosen == null || pulse.volumes.firstOrNull { it.id == pulse.chosen }?.primary != false)
    if (items.isEmpty() && !showCache) return
    val ids = items.map { it.id } + if (showCache) listOf(CACHE) else emptyList()
    val all = ids.none { it in pulse.cleanOff }
    Heading(t(R.string.safe_to_clean), Modifier.padding(start = 4.dp)) {
        if (ids.size > 1) Row(verticalAlignment = Alignment.CenterVertically) {
            if (LocalDensity.current.fontScale < 1.3f) Muted(t(R.string.select_all), Modifier.clearAndSetSemantics {})
            Check(all, t(R.string.select_all)) { on -> if (on) pulse.cleanOff.removeAll(ids.toSet()) else pulse.cleanOff.addAll(ids) }
        }
    }
    Sheet {
        val rows = (items.map { it to it.size } + if (showCache) listOf(null to (cacheSize ?: Long.MAX_VALUE)) else emptyList()).sortedByDescending { it.second }
        rows.forEachIndexed { n, (item, _) ->
            if (n > 0) Split(60.dp)
            val id = item?.id ?: CACHE
            val set = { on: Boolean -> if (on) pulse.cleanOff -= id else pulse.cleanOff += id }
            if (item == null) CacheRow(cacheSize, CACHE !in pulse.cleanOff, set) else CleanRow(item, item.id !in pulse.cleanOff, set)
        }
    }
}

@Composable
private fun OwnChoice(items: List<CleanItem>) {
    val pulse = LocalPulse.current
    Heading(t(R.string.your_choice), Modifier.padding(start = 4.dp, top = 16.dp))
    Sheet {
        items.sortedByDescending { it.size }.forEachIndexed { n, item ->
            if (n > 0) Split(60.dp)
            CleanRow(item, item.id in pulse.cleanOn) { on -> if (on) pulse.cleanOn += item.id else pulse.cleanOn -= item.id }
        }
    }
}

/** Baris dengan centang di kiri; menekan sisanya membuka rincian. */
@Composable
private fun Row(id: String, name: String, size: String?, icon: Int, checked: Boolean, set: (Boolean) -> Unit, sub: String?, details: @Composable () -> Unit) {
    var open by rememberSaveable(id) { mutableStateOf(false) }
    val reveal = rememberReveal()
    val state = t(if (open) R.string.expanded else R.string.collapsed)
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Check(checked, name, Modifier.padding(start = 6.dp), change = set)
            Row(Modifier.weight(1f).clickable(onClickLabel = t(R.string.details)) { open = !open; if (open) reveal.soon() }.semantics { stateDescription = state }.heightIn(min = 64.dp).padding(start = 6.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                if (LocalDensity.current.fontScale < 1.6f && LocalConfiguration.current.screenWidthDp >= 380) Tile(icon) // Di layar sempit dan huruf terbesar, ruangnya dipakai untuk tulisan.
                Words(name, sub, size)
                Glyph(if (open) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down, size = 20.dp)
            }
        }
        AnimatedVisibility(open) { Column(Modifier.bringIntoViewRequester(reveal.into).fillMaxWidth().padding(start = 60.dp, end = 16.dp, bottom = 14.dp), Arrangement.spacedBy(6.dp)) { details() } }
    }
}

@Composable
private fun CleanRow(item: CleanItem, checked: Boolean, set: (Boolean) -> Unit) {
    val files = item.targets.count { !it.folder }
    val folders = item.targets.size - files
    val sub = when (item.rule) {
        Rule.OLD_BACKUP -> t(R.string.clean_backup_short)
        Rule.TRASH -> t(R.string.clean_trash_short)
        Rule.LEFTOVER -> t(R.string.clean_leftover_short)
        else -> null
    }
    Row(item.id, ruleName(item), if (item.rule == Rule.EMPTY) count(folders) else sz(item.size), ruleIcon(item.rule), checked, set, sub) {
        Detail(t(R.string.contents), if (item.rule == Rule.LEFTOVER) t(R.string.clean_leftover_what, nameWithoutApp(item.owner!!)) else t(when (item.rule) {
            Rule.APK -> R.string.clean_apk_what
            Rule.FAILED -> R.string.clean_failed_what
            Rule.STATUS -> R.string.clean_status_what
            Rule.EMPTY -> R.string.clean_empty_what
            Rule.OLD_BACKUP -> R.string.clean_backup_what
            else -> R.string.clean_trash_what
        }))
        Detail(t(R.string.effect), t(when (item.rule) {
            Rule.APK -> R.string.clean_apk_effect
            Rule.FAILED -> R.string.clean_failed_effect
            Rule.STATUS -> R.string.clean_status_effect
            Rule.EMPTY -> R.string.clean_empty_effect
            Rule.OLD_BACKUP -> R.string.clean_backup_effect
            Rule.TRASH -> R.string.clean_trash_effect
            Rule.LEFTOVER -> R.string.clean_leftover_effect
        }))
        Names(item)
    }
}

@Composable
private fun Detail(title: String, text: String) = Column {
    Text(title, style = MaterialTheme.typography.titleSmall)
    Muted(text)
}

/** Daftar persis yang akan dihapus, dari yang terbesar. */
@Composable
fun Names(item: CleanItem, limit: Int = 5) {
    var all by rememberSaveable(item.id) { mutableStateOf(false) }
    val rows = item.targets.filter { !it.folder || item.rule == Rule.EMPTY }.sortedByDescending { it.size }
    val roots = LocalPulse.current.volumes.map { it.root }
    // Ribuan baris dalam satu butir membuat layar tersendat; sisanya cukup disebut jumlahnya.
    val shown = rows.take(if (all) 200 else limit)
    val pictures = item.rule != Rule.EMPTY && shown.any { kindOf(it.path) == Kind.PHOTO || kindOf(it.path) == Kind.VIDEO }
    Column {
        for (it in shown) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            val seen = remember(it) { FileRec(Folder(it.path.substringBeforeLast('/'), null), it.path.substringAfterLast('/'), it.size, it.modified) }
            if (pictures) Thumb(seen, null, Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)), 18.dp)
            val name = io.github.nyaw216.diskpulse.core.trashedName(it.path.substringAfterLast('/'))?.first ?: if (it.folder) shortPath(it.path, roots) else it.path.substringAfterLast('/')
            Muted(name, Modifier.weight(1f), maxLines = 1, color = ink.text)
            if (!it.folder) Muted(sz(it.size), maxLines = 1)
        }
        if (rows.size > shown.size) { if (all) Muted(many(R.plurals.more_items, rows.size - shown.size)) else Quiet(many(R.plurals.show_more, rows.size - shown.size)) { all = true } }
    }
}

private val WHATSAPP_AT = Regex("^Android/media/com\\.whatsapp(?:\\.w4b)?/(WhatsApp[^/]*/)(?:Media/(?:WhatsApp (?:Business )?)?)?")

/** "Documents/Kuliah" atau "WhatsApp/Documents", tanpa alamat penyimpanannya. */
fun shortPath(path: String, roots: List<String>): String = roots.firstOrNull { path.startsWith("$it/") }?.let { path.substring(it.length + 1).replace(WHATSAPP_AT, "$1") } ?: path

@Composable
private fun CacheRow(size: Long?, checked: Boolean, set: (Boolean) -> Unit) {
    val pulse = LocalPulse.current
    Row(CACHE, t(R.string.app_cache), size?.let { sz(it) }, R.drawable.ic_layout_grid, checked, set, t(R.string.app_cache_short)) {
        Detail(t(R.string.contents), t(R.string.app_cache_what))
        Detail(t(R.string.effect), t(R.string.app_cache_effect))
        if (size == null && Build.VERSION.SDK_INT >= 31) Quiet(t(R.string.see_size)) { pulse.nav.open(Over.Help(Topic.USAGE)) }
    }
}

/** Pintu ke cache yang tidak bisa dibersihkan sekaligus. */
@Composable
private fun MoreCache() {
    val pulse = LocalPulse.current
    val inner = pulse.innerCaches()
    if (inner.isEmpty()) return
    Sheet(Modifier.padding(top = 16.dp)) {
        Line(t(R.string.one_by_one), sub = many(R.plurals.apps, inner.size), size = sz(inner.sumOf { it.innerCache }), leading = { Tile(R.drawable.ic_app_window) }, trailing = { Glyph(R.drawable.ic_chevron_right, modifier = Modifier.padding(end = 12.dp), size = 20.dp) }) { pulse.nav.open(Over.AppCache) }
    }
}

@Composable
private fun Doors() {
    val pulse = LocalPulse.current
    val found = pulse.found ?: return
    val sent = found.whatsApps.values.sumOf { parts -> listOf(WaPart.SENT_VIDEO, WaPart.SENT_PHOTO, WaPart.SENT_DOCUMENT).sumOf { part -> parts[part].orEmpty().sumOf { it.size } } }
    val doors = listOf(
        Triple(FilesTab.VIDEO, R.drawable.ic_file_video, found.videos.sumOf { it.size }),
        Triple(FilesTab.WHATSAPP, R.drawable.ic_send, sent),
        Triple(FilesTab.BIG, R.drawable.ic_file, found.big.sumOf { it.size }),
    ).filter { it.third > 0 }
    if (doors.isEmpty()) return
    Heading(t(R.string.look_in_files), Modifier.padding(start = 4.dp, top = 16.dp))
    Sheet {
        doors.forEachIndexed { n, (tab, icon, size) ->
            if (n > 0) Split(70.dp)
            Line(if (tab == FilesTab.WHATSAPP) t(R.string.wa_sent_copies) else t(tab.label), size = sz(size), leading = { Tile(icon) }, trailing = { Glyph(R.drawable.ic_chevron_right, modifier = Modifier.padding(end = 12.dp), size = 20.dp) }) { pulse.show(tab) }
        }
    }
}

@Composable
private fun FilesAsk() {
    val context = LocalContext.current
    Sheet(Modifier.padding(bottom = 12.dp)) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Text(t(R.string.need_files_title), style = MaterialTheme.typography.titleMedium)
            Muted(t(R.string.need_files_text))
            Secondary(t(R.string.allow)) { context.askFiles() }
        }
    }
}

@Composable
fun Failed() {
    val pulse = LocalPulse.current
    Blank(R.drawable.ic_triangle_alert, t(R.string.check_failed), t(R.string.check_failed_text), tint = ink.warn) { Secondary(t(R.string.try_again), icon = R.drawable.ic_refresh_cw) { pulse.check() } }
}

@Composable
fun Refresh() {
    val pulse = LocalPulse.current
    if (pulse.filesAllowed) IconTap(R.drawable.ic_refresh_cw, t(R.string.check_again), enabled = !pulse.checking) { pulse.check() }
}
