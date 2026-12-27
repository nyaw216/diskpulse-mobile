package io.github.nyaw216.diskpulse

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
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
import io.github.nyaw216.diskpulse.core.kindOf

const val CACHE = "cache"

/** Aplikasi yang menyimpan cache, dari yang terbesar. */
fun Pulse.cached(): List<AppInfo> = apps.orEmpty().filter { (it.size?.cache ?: 0) >= 10_000_000 }.sortedByDescending { it.size!!.cache }

/** Cache yang tetap ditahan Android dan hanya bisa dibersihkan per aplikasi. Baru disebut setelah yang sekali tekan (hampir) habis. */
val Pulse.cacheLeft: Long get() {
    val ready = cacheReady ?: return 0
    val rest = cached().sumOf { it.size!!.cache } - ready
    // Sesudah dilepas pun aplikasi langsung membuat cache baru. Yang sesedikit itu tidak layak dikerjakan satu per satu.
    val little = minOf(1_000_000_000, (volumes.firstOrNull { it.primary }?.total ?: 0) / 20)
    return if (rest < little || ready > rest / 4) 0 else rest
}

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
    Rule.OLD_BACKUP -> t(R.string.clean_backup)
    Rule.TRASH -> t(R.string.empty_trash)
    Rule.LEFTOVER -> t(R.string.clean_leftover)
}

/** Aplikasi pemiliknya, hanya bila ada beberapa baris yang sama. */
@Composable
fun ruleOwner(item: CleanItem): String? =
    if ((item.rule == Rule.LEFTOVER || item.rule == Rule.OLD_BACKUP) && LocalPulse.current.found?.clean.orEmpty().count { it.rule == item.rule } > 1) nameWithoutApp(item.owner!!) else null

/** Satu kalimat: apa isinya, dan apa akibatnya bila ada. */
@Composable
fun ruleText(item: CleanItem): String = if (item.rule == Rule.LEFTOVER) t(R.string.clean_leftover_what, nameWithoutApp(item.owner!!)) else t(when (item.rule) {
    Rule.APK -> R.string.clean_apk_what
    Rule.FAILED -> R.string.clean_failed_what
    Rule.STATUS -> R.string.clean_status_what
    Rule.EMPTY -> R.string.clean_empty_what
    Rule.OLD_BACKUP -> R.string.clean_backup_what
    else -> R.string.clean_trash_what
})

fun whatsAppName(pkg: String) = if (pkg.endsWith("w4b")) "WhatsApp Business" else "WhatsApp"

/** Nama aplikasi yang sudah tidak terpasang tinggal nama paketnya, kecuali WhatsApp. */
fun nameWithoutApp(pkg: String) = if (pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b") whatsAppName(pkg) else pkg

@Composable
fun CleanPage() {
    val pulse = LocalPulse.current
    val found = pulse.found
    val items = found?.clean.orEmpty()
    val now = pulse.toClean()
    val ready = pulse.apps != null && (found != null || pulse.failed || !pulse.filesAllowed)
    val primary = found?.volumes?.any { it.primary } ?: true
    val left = if (primary && now.empty) pulse.cacheLeft else 0
    val tight = found?.tight == true
    val big = found?.big.orEmpty()
    // Tidak ada yang dicentang bukan berarti tidak ada yang bisa dicentang.
    val none = now.empty && (items.any { it.rule.safe } || primary && pulse.cacheReady != 0L)
    val onward = found != null && now.empty && !none && left <= 0 && (tight || big.isNotEmpty())
    // Selalu satu angka dan satu langkah berikutnya, sampai benar-benar tidak ada lagi yang bisa dibersihkan.
    val action: (@Composable () -> Unit)? = when {
        !ready -> null
        !now.empty -> ({ Primary(now.action(), Modifier.fillMaxWidth(), enabled = !pulse.settling) { pulse.ask(now) } })
        left > 0 -> ({ Primary(t(R.string.pick_apps), Modifier.fillMaxWidth()) { pulse.nav.open(Over.AppCache) } })
        onward -> ({ if (big.isEmpty()) Primary(t(R.string.look_in_files), Modifier.fillMaxWidth()) { pulse.show(Tab.FILES) } else Primary(t(R.string.look_in_big, sz(big.sumOf { it.size })), Modifier.fillMaxWidth()) { pulse.show(FilesTab.BIG) } })
        else -> null
    }
    val head: @Composable () -> Unit = {
        val label = now.label()
        val unknown = now.cache && now.cacheSize == null
        val (title, small) = when {
            unknown && now.total > 0 -> sz(now.total) to t(R.string.cleanable_and_cache)
            unknown -> t(R.string.app_cache) to t(R.string.cleanable_cache)
            label.isNotEmpty() -> label to t(R.string.cleanable)
            left > 0 -> sz(left) to t(R.string.cache_left)
            !pulse.filesAllowed || pulse.failed -> t(R.string.not_checked) to null
            none -> t(R.string.picked_none) to null
            tight -> t(R.string.still_full) to null
            !now.empty -> t(R.string.only_empty) to null
            else -> t(R.string.all_clean) to null
        }
        Head(ready, title, small, if (left > 0) left else now.total, found?.volumes ?: pulse.volumes.filter { it.primary })
    }
    val list: LazyListScope.() -> Unit = {
        if (ready) {
            if (!pulse.filesAllowed) item { FilesAsk(alone = action == null) } else if (pulse.failed) item { Failed() }
            item { SafeList(items.filter { it.rule.safe }, if (primary) pulse.cacheReady else 0) }
            items.filter { !it.rule.safe }.let { own -> if (own.isNotEmpty()) item { OwnChoice(own) } }
            // HP yang tidak melepas cache-nya sekaligus masih punya jalan lain, dan jalan itu butuh akses penggunaan.
            val ask = primary && !pulse.usageAllowed && pulse.cacheReady == 0L && pulse.prefs.cacheStays > 1_000_000_000
            if (found != null) item { Doors(ask || primary && !now.empty && pulse.cacheLeft > 0, !onward) }
        }
    }
    val padding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
    Column(Modifier.fillMaxSize()) {
        TitleBar(t(R.string.app_name), help = Topic.CLEAN) { Refresh() }
        VolumeTabs()
        val wide = LocalConfiguration.current.screenWidthDp >= 840
        val state = rememberLazyListState()
        Fresh({ pulse.checking || pulse.counting }, pulse::check, Modifier.weight(1f)) {
            if (wide) Row {
                Column(Modifier.weight(.42f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), Arrangement.spacedBy(24.dp)) { head(); action?.invoke() }
                LazyColumn(Modifier.weight(.58f).fillMaxHeight().bar(state), state, padding, content = list)
            } else LazyColumn(Modifier.fillMaxSize().bar(state), state, padding) { item { head() }; list() }
        }
        if (!wide) action?.let { BottomBar { it() } }
    }
}

/** Yang tercentang di Bersihkan. */
fun Pulse.toClean(): Cleaning {
    val size = cacheReady
    val cache = CACHE !in cleanOff && size != 0L && (found?.volumes?.any { it.primary } ?: true)
    return Cleaning(found?.clean.orEmpty().filter { if (it.rule.safe) it.id !in cleanOff else it.id in cleanOn }, cache, size)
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

/** Penanda hijau di depan keterangannya sekaligus menjelaskan bagian hijau di batangnya. */
@Composable
private fun Amount(big: String, small: String, green: Long) {
    Big(big)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Bila ukurannya belum diketahui, di batangnya juga tidak ada yang hijau.
        if (green > 0) Box(Modifier.size(12.dp).alignBy { it.measuredHeight }.background(ink.green, RoundedCornerShape(3.dp)))
        Text(small, Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Head(ready: Boolean, big: String, small: String?, green: Long, volumes: List<Volume>) {
    val pulse = LocalPulse.current
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), Arrangement.spacedBy(14.dp)) {
        if (!ready) {
            Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Text(t(R.string.checking), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                Muted(many(R.plurals.files, pulse.checkedFiles), Modifier.padding(top = 4.dp))
            }
            LinearProgressIndicator(Modifier.fillMaxWidth(), ink.green, ink.raised)
            return@Column
        }
        Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
            // Setinggi angkanya, supaya baris di bawahnya tidak bergeser saat dicentang dan ketukan berikutnya tidak meleset.
            if (small == null) Box(contentAlignment = Alignment.BottomStart) {
                Column(Modifier.alpha(0f).clearAndSetSemantics {}) { Amount(sz(0), t(R.string.cleanable), 0) }
                Text(big, style = MaterialTheme.typography.headlineLarge)
            } else Amount(big, small, green)
        }
        val (all, free) = volumes.sumOf { it.total } to volumes.sumOf { it.free }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StorageBar(all - free, green, all)
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Muted(t(R.string.used, sz(all - free)))
                Muted(t(R.string.free, sz(free)))
            }
        }
    }
}

@Composable
private fun SafeList(items: List<CleanItem>, cacheSize: Long?) {
    val pulse = LocalPulse.current
    val showCache = cacheSize != 0L
    if (items.isEmpty() && !showCache) return
    val ids = items.map { it.id } + if (showCache) listOf(CACHE) else emptyList()
    val all = ids.none { it in pulse.cleanOff }
    Heading(t(R.string.safe_to_clean), Modifier.padding(start = 4.dp)) {
        if (ids.size > 1) Check(all, t(R.string.select_all), part = ids.any { it !in pulse.cleanOff }) { on -> if (on) pulse.cleanOff.removeAll(ids.toSet()) else pulse.cleanOff.addAll(ids) }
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
private fun Row(id: String, name: String, size: String?, icon: Int, checked: Boolean, set: (Boolean) -> Unit, sub: String? = null, details: @Composable () -> Unit) {
    var open by rememberSaveable(id) { mutableStateOf(false) }
    val reveal = rememberReveal()
    val state = t(if (open) R.string.expanded else R.string.collapsed)
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Check(checked, listOfNotNull(name, sub).joinToString(), Modifier.padding(start = 6.dp), change = set)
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
private fun CleanRow(item: CleanItem, checked: Boolean, set: (Boolean) -> Unit) =
    Row(item.id, ruleName(item), itemSize(item), ruleIcon(item.rule), checked, set, ruleOwner(item)) {
        val pulse = LocalPulse.current
        Muted(ruleText(item))
        Names(item)
        if (item.rule == Rule.TRASH) Quiet(t(R.string.see_trash), Modifier.offset(x = (-12).dp)) { pulse.nav.open(Over.Trash()) }
    }

@Composable fun itemSize(item: CleanItem): String = if (item.rule == Rule.EMPTY) many(R.plurals.folders, item.targets.size) else sz(item.size)

/** Daftar persis yang akan dihapus, dari yang terbesar. */
@Composable
fun Names(item: CleanItem, limit: Int = 5) {
    var all by rememberSaveable(item.id) { mutableStateOf(false) }
    val rows = item.targets.filter { !it.folder || item.rule == Rule.EMPTY }.sortedByDescending { it.size }
    val volumes = LocalPulse.current.volumes
    // Ribuan baris dalam satu butir membuat layar tersendat; sisanya cukup disebut jumlahnya.
    val shown = rows.take(if (all) 200 else limit)
    val pictures = item.rule != Rule.EMPTY && shown.any { kindOf(it.path) == Kind.PHOTO || kindOf(it.path) == Kind.VIDEO }
    Column {
        for (it in shown) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            val seen = remember(it) { FileRec(Folder(it.path.substringBeforeLast('/'), null), it.path.substringAfterLast('/'), it.size, it.modified) }
            if (pictures) Thumb(seen, null, Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)), 18.dp)
            val name = io.github.nyaw216.diskpulse.core.trashedName(it.path.substringAfterLast('/'))?.first ?: if (it.folder) shortPath(it.path, volumes) else it.path.substringAfterLast('/')
            Muted(name, Modifier.weight(1f), maxLines = 1, color = ink.text)
            if (!it.folder) Muted(sz(it.size), maxLines = 1)
        }
        if (rows.size > shown.size) { if (all) Muted(many(R.plurals.more_items, rows.size - shown.size)) else Quiet(many(R.plurals.show_more, rows.size - shown.size), Modifier.offset(x = (-12).dp)) { all = true } }
    }
}

private val WHATSAPP_AT = Regex("^Android/media/com\\.whatsapp(?:\\.w4b)?/(WhatsApp[^/]*/)(?:Media/(?:WhatsApp (?:Business )?)?)?")

/** "Documents/Kuliah" atau "WhatsApp/Documents", tanpa alamat penyimpanannya. Yang di luar memori internal didahului nama kartunya, karena folder dengan nama yang sama biasanya ada di keduanya. */
fun shortPath(path: String, volumes: List<Volume>): String {
    val home = volumes.firstOrNull { path == it.root || path.startsWith(it.root + "/") } ?: return path
    if (path == home.root) return home.name
    return (if (home.primary) "" else home.name + "/") + path.substring(home.root.length + 1).replace(WHATSAPP_AT, "$1")
}

@Composable
private fun CacheRow(size: Long?, checked: Boolean, set: (Boolean) -> Unit) {
    val pulse = LocalPulse.current
    val activity = LocalActivity.current as MainActivity
    Row(CACHE, t(R.string.app_cache), size?.let { sz(it) }, R.drawable.ic_layout_grid, checked, set) {
        Muted(t(R.string.app_cache_what))
        for (app in pulse.cached().take(5)) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            AppIcon(app.pkg, 28.dp)
            Muted(app.label, Modifier.weight(1f), maxLines = 1, color = ink.text)
            Muted(sz(app.size!!.cache), maxLines = 1)
        }
        // Tanpa ini, jumlah aplikasinya tampak tidak cocok dengan ukuran di barisnya.
        val held = pulse.cached().sumOf { it.size!!.cache } - (size ?: 0)
        val more = size != null && held >= 100_000_000
        if (more) Muted(t(R.string.cache_held, sz(held)), Modifier.padding(top = 4.dp))
        // Selama sekali tekan sudah cukup, cara satu per satu tidak ditawarkan.
        if (!pulse.usageAllowed) Quiet(t(R.string.see_size), Modifier.offset(x = (-12).dp)) { activity.askUsage() }
        else if (more) Quiet(t(R.string.pick_apps), Modifier.offset(x = (-12).dp)) { pulse.nav.open(Over.AppCache) }
    }
}

/** Jalan ke yang tidak bisa sekali tekan: sisa cache, dan file yang harus dipilih sendiri. */
@Composable
private fun Doors(cache: Boolean, files: Boolean) {
    val pulse = LocalPulse.current
    val activity = LocalActivity.current as MainActivity
    if (!cache && !files) return
    val onward: @Composable RowScope.() -> Unit = { Glyph(R.drawable.ic_chevron_right, modifier = Modifier.padding(end = 12.dp), size = 20.dp) }
    Sheet(Modifier.padding(top = 16.dp)) {
        val sizes = pulse.usageAllowed
        if (cache) Line(t(R.string.one_by_one), size = if (sizes) sz(pulse.cacheLeft) else null, leading = { Tile(R.drawable.ic_app_window) }, trailing = onward) { if (sizes) pulse.nav.open(Over.AppCache) else activity.askUsage() }
        if (cache && files) Split(70.dp)
        if (files) Line(t(R.string.look_in_files), leading = { Tile(R.drawable.ic_images) }, trailing = onward) { pulse.show(Tab.FILES) }
    }
}

/** `alone`: belum ada tombol lain di halamannya, jadi yang ini tombol utamanya. */
@Composable
private fun FilesAsk(alone: Boolean) {
    val activity = LocalActivity.current as MainActivity
    Sheet(Modifier.padding(bottom = 12.dp)) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Text(t(R.string.need_files_title), style = MaterialTheme.typography.titleMedium)
            Muted(t(R.string.need_files_text))
            if (alone) Primary(t(R.string.allow)) { activity.askFiles() } else Secondary(t(R.string.allow)) { activity.askFiles() }
        }
    }
}

@Composable
fun Failed() {
    val pulse = LocalPulse.current
    Blank(R.drawable.ic_triangle_alert, t(R.string.check_failed), t(R.string.check_failed_text), tint = ink.warn) { Secondary(t(R.string.try_again), icon = R.drawable.ic_refresh_cw) { pulse.check() } }
}

/** Belum ada yang bisa ditampilkan: izinnya belum ada, gagal, atau masih diperiksa. */
@Composable
fun Unread() = Column(Modifier.verticalScroll(rememberScrollState())) {
    val pulse = LocalPulse.current
    if (!pulse.filesAllowed) NeedFiles() else if (pulse.failed) Failed() else Checking()
}

@Composable
fun Refresh() {
    val pulse = LocalPulse.current
    if (pulse.filesAllowed) Again(pulse.checking, pulse::check)
}

/** Menarik ke bawah tidak bisa dilakukan semua orang, jadi tombolnya selalu ada. */
@Composable fun Again(busy: Boolean, again: () -> Unit) = IconTap(R.drawable.ic_refresh_cw, t(R.string.check_again), enabled = !busy, onClick = again)
