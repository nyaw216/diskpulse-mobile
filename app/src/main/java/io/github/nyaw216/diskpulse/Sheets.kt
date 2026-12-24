package io.github.nyaw216.diskpulse

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.nyaw216.diskpulse.core.CleanItem
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Group
import io.github.nyaw216.diskpulse.core.Guard
import io.github.nyaw216.diskpulse.core.Item
import io.github.nyaw216.diskpulse.core.Kind
import io.github.nyaw216.diskpulse.core.Mode
import io.github.nyaw216.diskpulse.core.Outcome
import io.github.nyaw216.diskpulse.core.Refusal
import io.github.nyaw216.diskpulse.core.Restored
import io.github.nyaw216.diskpulse.core.Rule
import io.github.nyaw216.diskpulse.core.Target
import io.github.nyaw216.diskpulse.core.everyFile
import io.github.nyaw216.diskpulse.core.spare
import io.github.nyaw216.diskpulse.core.targetsOf
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Lembar dari bawah. `foot` selalu terlihat, isinya yang bergulir. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheet(title: String, close: () -> Unit, lead: String? = null, main: @Composable (Modifier, hide: (() -> Unit) -> Unit) -> Unit, other: @Composable (Modifier, hide: (() -> Unit) -> Unit) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Ketukan kedua dari ketuk ganda jatuh di tombol yang baru muncul. Ketukan baru dianggap sungguhan setelah jari berhenti sejenak.
    var last by remember { mutableLongStateOf(Long.MAX_VALUE) }
    var leaving by remember { mutableStateOf(false) }
    LaunchedEffect(state.currentValue) { if (state.currentValue == SheetValue.Expanded) last = SystemClock.uptimeMillis() }
    val hide: (() -> Unit) -> Unit = { then ->
        val now = SystemClock.uptimeMillis()
        val meant = last != Long.MAX_VALUE && now - last > 500
        if (last != Long.MAX_VALUE) last = now
        if (meant && !leaving) { leaving = true; scope.launch { state.hide() }.invokeOnCompletion { then() } }
    }
    ModalBottomSheet(close, sheetState = state, contentWindowInsets = { BottomSheetDefaults.modalWindowInsets.union(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)) }, containerColor = ink.sheet, contentColor = ink.text, sheetMaxWidth = 600.dp) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(title, Modifier.semantics { heading() }.padding(bottom = if (lead == null) 12.dp else 4.dp), style = MaterialTheme.typography.headlineMedium)
            if (lead != null) Muted(lead, Modifier.padding(bottom = 8.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)
            Foot({ main(it, hide) }, { other(it, hide) })
        }
    }
}

/**
 * Dua tombol lembar. "Batal" selalu muncul di tempat tombol yang baru ditekan, jadi jempol yang mengetuk beruntun mengenai Batal, bukan tombol hapus:
 * di atas menu bawah tombol halamannya lebih tinggi, tanpa menu bawah tombolnya di dasar layar.
 */
@Composable
private fun Foot(main: @Composable (Modifier) -> Unit, other: @Composable (Modifier) -> Unit) {
    val padding = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp)
    if (LocalConfiguration.current.screenHeightDp < 480) return Row(padding, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { other(Modifier.weight(1f)); main(Modifier.weight(1.6f)) }
    val menu = !isWide() && !LocalPulse.current.nav.over.lastOrNull().bare
    Column(padding, Arrangement.spacedBy(4.dp)) {
        if (menu) other(Modifier.fillMaxWidth())
        main(Modifier.fillMaxWidth())
        if (!menu) other(Modifier.fillMaxWidth())
    }
}

/** Persis yang akan dihapus, dan hanya itu. */
@Composable
fun CleanSheet(cleaning: Cleaning) {
    val pulse = LocalPulse.current
    val (items, cache) = cleaning.items.sortedByDescending { it.size } to cleaning.cache
    val label = cleaning.label()
    val close = { pulse.nav.cleaning = null }
    val trash = !cache && items.isNotEmpty() && items.all { it.rule == Rule.TRASH }
    BottomSheet(
        if (trash) t(R.string.empty_trash_ask) else if (label.isEmpty()) t(R.string.clean_ask) else t(R.string.clean_ask_amount, label), close,
        lead = if (items.isNotEmpty()) t(R.string.clean_forever) else null,
        // Yang ada akibatnya memakai tombol merah.
        main = { modifier, hide -> Primary(if (trash) t(R.string.empty_trash_amount, label) else cleaning.action(), modifier, red = items.any { !it.rule.safe }) { hide { close(); pulse.clean(cleaning.items, cache) } } },
        other = { modifier, hide -> Quiet(t(R.string.cancel), modifier, ink.text) { hide(close) } },
    ) {
        if (cache && cleaning.cacheSize != null && items.all { it.size < cleaning.cacheSize }) CacheLine(cleaning.cacheSize)
        for (item in items) Included(item, opened = trash)
        if (cache && (cleaning.cacheSize == null || items.any { it.size >= cleaning.cacheSize })) CacheLine(cleaning.cacheSize)
    }
}

@Composable
private fun CacheLine(size: Long?) = Line(t(R.string.app_cache), sub = t(R.string.app_cache_asks), size = size?.let { sz(it) }, inset = 0.dp, trailing = { Spacer(Modifier.width(20.dp)) })

@Composable
private fun Included(item: CleanItem, opened: Boolean) = Column {
    // Sampah juga berisi yang dibuang dari Galeri, jadi isinya langsung diperlihatkan.
    var open by rememberSaveable(item.id) { mutableStateOf(opened) }
    val amount = many(R.plurals.files, item.targets.count { !it.folder })
    Line(
        ruleName(item), sub = when (item.rule) { Rule.EMPTY -> null; Rule.LEFTOVER -> nameWithoutApp(item.owner!!) + " · " + amount; else -> amount }, size = if (item.rule == Rule.EMPTY) count(item.targets.size) else sz(item.size),
        inset = 0.dp, trailing = { Glyph(if (open) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down, size = 20.dp) }, onClickLabel = t(R.string.details), onClick = { open = !open },
    )
    if (open) Box(Modifier.padding(end = 4.dp, bottom = 8.dp)) { Names(item, if (opened) 5 else 20) }
    Split(0.dp)
}

@Composable
fun kindName(kind: Kind, n: Int): String = many(when (kind) {
    Kind.VIDEO -> R.plurals.videos
    Kind.PHOTO -> R.plurals.photos
    Kind.AUDIO -> R.plurals.audios
    Kind.DOCUMENT -> R.plurals.documents
    Kind.ARCHIVE -> R.plurals.archives
    Kind.APK -> R.plurals.apks
    Kind.OTHER -> R.plurals.files
}, n)

/** "12 foto dan 2 dokumen". Lebih dari dua jenis cukup disebut file. */
@Composable
fun things(names: List<String>): String {
    if (names.isNotEmpty() && names.all { it.startsWith("msgstore") }) return many(R.plurals.chat_backups, names.size)
    val kinds = names.groupingBy { io.github.nyaw216.diskpulse.core.kindOf(it) }.eachCount().entries.sortedByDescending { it.value }
    return when (kinds.size) {
        1 -> kindName(kinds[0].key, kinds[0].value)
        2 -> t(R.string.two, kindName(kinds[0].key, kinds[0].value), kindName(kinds[1].key, kinds[1].value))
        else -> many(R.plurals.files, names.size)
    }
}

/** Yang akan dihapus dan yang disisakan, dipastikan sekali saat lembarnya terbuka: yang dihapus persis yang tertulis di sana. */
private class Doomed(asking: Asking, guard: Guard, groups: List<Group>) {
    private val inside = asking.folder?.everyFile().orEmpty().groupBy { guard.refuses(it.path, false) }
    private val all = if (asking.folder == null) asking.files else inside[null].orEmpty()
    /** Yang tetap tinggal di folder itu, menurut alasannya. */
    val refused: Map<Refusal, Int> = inside.entries.mapNotNull { (why, files) -> why?.let { it to files.size } }.toMap()
    private val keep = spare(groups, all.mapTo(HashSet()) { it.path })
    // Video paling sayang kalau salah, jadi paling atas walaupun ukurannya kecil.
    val files = all.filter { it.path in keep }.sortedWith(compareBy<FileRec> { it.kind != Kind.VIDEO }.thenByDescending { it.size })
    val spared = all.size - files.size
    /** Kembaran lain dari tiap file, supaya satu salinan selalu tinggal. */
    private val twins = HashMap<String, Map<String, Long>>().apply {
        for (group in groups) for (entry in group) put(entry.file.path, group.filter { it !== entry }.associate { it.file.path to it.file.modified })
    }
    private val folders = asking.folder?.let { folder -> targetsOf(folder, guard, Mode.PERMANENT).filter { it.folder } }.orEmpty()

    fun targets(mode: Mode) = files.map { Target(it.path, it.size, it.modified, twins = twins[it.path].orEmpty()) } + if (mode == Mode.PERMANENT) folders else emptyList()
}

@Composable
fun DeleteSheet(asking: Asking) {
    val pulse = LocalPulse.current
    val guard = pulse.found?.guard ?: return
    val roots = pulse.volumes.map { it.root }
    val doomed = remember(asking) { Doomed(asking, guard, pulse.twins.orEmpty()) }
    val files = doomed.files
    val size = files.sumOf { it.size }
    val hasTrash = pulse.volumes.filter { v -> files.any { it.path.startsWith(v.root + "/") } }.all { it.hasTrash }
    var forever by rememberSaveable { mutableStateOf(pulse.prefs.permanent || !hasTrash) }
    val close = { pulse.nav.asking = null }
    val what = things(files.map { it.name })
    BottomSheet(
        if (asking.folder == null) t(R.string.delete_ask, what) else t(R.string.delete_ask_in, what, asking.name), close,
        main = { modifier, hide ->
            Primary(t(if (forever) R.string.delete_forever_amount else R.string.move_to_trash_amount, sz(size)), modifier, red = true, enabled = files.isNotEmpty()) {
                hide {
                    close()
                    val mode = if (forever) Mode.PERMANENT else Mode.TRASH
                    if (pulse.nav.over.lastOrNull().bare) pulse.back()
                    pulse.remove(doomed.targets(mode), mode, asking.page)
                }
            }
        },
        other = { modifier, hide -> Quiet(t(R.string.cancel), modifier, ink.text) { hide(close) } },
    ) {
        // Folder yang sama untuk semua file cukup disebut sekali.
        val one = files.mapTo(HashSet()) { it.folder.path }.singleOrNull()
        val where = { file: FileRec -> if (one != null && files.size > 1) "" else if (asking.folder == null) shortPath(file.folder.path, roots) else file.folder.path.removePrefix(asking.folder.path).trimStart('/') }
        // Yang dihapus terlihat lebih dulu, lalu akibatnya. Foto cukup dikenali dari gambarnya; namanya ada di daftar di bawah.
        val pictures = files.size > 3 && files.take(5).all { it.visual }
        if (pictures) Pictures(files) else for (file in files.take(3)) Going(file, where(file))
        Box(Modifier.padding(top = 14.dp)) { if (hasTrash) TrashOrForever(forever) { forever = it } else Muted(t(R.string.no_trash_here)) }
        Column(Modifier.padding(top = 14.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
            files.groupingBy { it.kind }.eachCount().takeIf { asking.folder != null && it.size > 2 }?.let { kinds -> Note(R.drawable.ic_folder, kinds.entries.sortedByDescending { it.value }.map { (kind, n) -> if (kind == Kind.OTHER) many(R.plurals.others, n) else kindName(kind, n) }.joinToString(" · ")) }
            for ((why, n) in doomed.refused) Note(R.drawable.ic_lock, if (why == Refusal.LATEST_BACKUP) t(R.string.kept_backup) else many(R.plurals.skipped, n))
            if (doomed.spared > 0) Note(R.drawable.ic_circle_check, many(R.plurals.spared, doomed.spared), ink.greenText)
            if (files.any { it.kind == Kind.PHOTO || it.kind == Kind.VIDEO }) Note(R.drawable.ic_cloud, t(R.string.cloud_note))
            if (files.any { "/com.whatsapp" in it.path && "/Media/" in it.path }) Note(R.drawable.ic_message_circle, t(R.string.wa_note))
            if (one != null && files.size > 1 && asking.folder == null) Note(R.drawable.ic_folder, shortPath(one, roots))
        }
        var all by rememberSaveable { mutableStateOf(false) }
        if (files.size > 3) Quiet(t(if (all) R.string.hide_list else R.string.show_list), Modifier.offset(x = (-12).dp)) { all = !all }
        if (all) {
            for (file in files.take(200)) Going(file, where(file))
            if (files.size > 200) Muted(many(R.plurals.more_items, files.size - 200))
        }
    }
}

@Composable
private fun Going(file: FileRec, where: String) = Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Thumb(file, LocalPulse.current.found?.library?.media?.get(file.path), Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)), 22.dp)
    Column(Modifier.weight(1f)) {
        Text(file.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyMedium)
        if (where.isNotEmpty()) Text(where, color = ink.muted, maxLines = 1, overflow = TextOverflow.StartEllipsis, style = MaterialTheme.typography.bodyMedium)
    }
    Muted(sz(file.size), maxLines = 1)
}

/** Lima gambar pertama, yang terakhir menyebut sisanya. */
@Composable
private fun Pictures(files: List<FileRec>) = Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, Arrangement.spacedBy(6.dp)) {
    val media = LocalPulse.current.found?.library?.media.orEmpty()
    for ((n, file) in files.take(5).withIndex()) Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp)), Alignment.Center) {
        Thumb(file, media[file.path], Modifier.fillMaxSize())
        if (n == 4 && files.size > 5) Box(Modifier.fillMaxSize().background(Color(0xA60E1114)), Alignment.Center) { Text("+" + count(files.size - 4), color = Color.White, maxLines = 1, style = MaterialTheme.typography.titleSmall) }
    }
}

/** Ke Sampah atau permanen. Hanya akibat pilihan yang sedang dipakai yang ditulis. */
@Composable
fun TrashOrForever(forever: Boolean, set: (Boolean) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(ink.raised, RoundedCornerShape(14.dp)).padding(4.dp).selectableGroup(), Arrangement.spacedBy(4.dp)) {
        for ((permanent, label) in listOf(false to R.string.to_trash, true to R.string.forever)) Box(
            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(11.dp)).background(if (forever == permanent) ink.text else Color.Transparent)
                .selectable(forever == permanent, role = Role.RadioButton) { set(permanent) }.heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 6.dp), Alignment.Center,
        ) { Text(t(label), color = if (forever == permanent) ink.canvas else ink.text, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall) }
    }
    Muted(t(if (forever) R.string.forever_sub else R.string.to_trash_sub), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun Note(icon: Int, text: String, color: Color = ink.muted) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Glyph(icon, color, 18.dp)
    Muted(text, color = color)
}

/** Baru disebut setelah lajunya terbaca, dan hanya bila masih lama. */
@Composable
private fun timeLeft(now: Working): String? {
    val spent = SystemClock.uptimeMillis() - now.begun
    if (spent < 3000 || now.done == 0) return null
    val seconds = (spent * (now.total - now.done) / now.done / 1000).toInt()
    return when {
        seconds < 10 -> null
        seconds < 90 -> many(R.plurals.left_seconds, (seconds + 9) / 10 * 10)
        else -> many(R.plurals.left_minutes, (seconds + 59) / 60)
    }
}

/** Selama menghapus, tidak ada yang bisa ditekan selain Berhenti. */
@Composable
fun Progress() {
    val now = LocalPulse.current.working ?: return
    Dialog({}, DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        BackHandler { now.stopping = true }
        Surface(shape = MaterialTheme.shapes.large, color = ink.sheet, contentColor = ink.text, modifier = Modifier.widthIn(max = 420.dp)) {
            Column(Modifier.padding(24.dp), Arrangement.spacedBy(14.dp)) {
                Text(t(if (now.stopping) R.string.stopping else when (now.mode) { null -> R.string.restoring; Mode.TRASH -> R.string.moving; else -> R.string.deleting }), Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge)
                LinearProgressIndicator({ now.done.toFloat() / now.total.coerceAtLeast(1) }, Modifier.fillMaxWidth(), ink.text, ink.raised, drawStopIndicator = {})
                Muted(listOfNotNull(t(R.string.n_of_m, count(now.done), count(now.total)), timeLeft(now)).joinToString(" · "))
                Secondary(t(R.string.stop), Modifier.align(Alignment.End), enabled = !now.stopping) { now.stopping = true }
            }
        }
    }
}

@Composable
fun outcomeText(outcome: Outcome): String = t(when (outcome) {
    Outcome.DONE -> R.string.out_done
    Outcome.MISSING -> R.string.out_missing
    Outcome.CHANGED -> R.string.out_changed
    Outcome.REFUSED -> R.string.out_refused
    Outcome.LAST_COPY -> R.string.out_last_copy
    Outcome.FAILED -> R.string.out_failed
    Outcome.STOPPED -> R.string.out_stopped
    Outcome.NO_HISTORY -> R.string.out_no_history
})

/** Pesan kegagalan mengembalikan, atau null bila semuanya kembali. */
@Composable
fun restoreProblem(why: Restored?): String? = when (why) {
    null, is Restored.Back -> null
    Restored.Occupied -> t(R.string.restore_occupied)
    Restored.Gone -> t(R.string.restore_gone)
    Restored.Failed -> t(R.string.restore_failed)
}

@Composable
fun ReportSheet(report: Report) {
    val pulse = LocalPulse.current
    val job = report.job
    val close = { pulse.report = null }
    val measured = report.after - report.before
    val removed = job?.removed ?: 0
    // Tanpa cache, angkanya sama dengan yang tadi disetujui selama ruang kosongnya memang bertambah sebanyak itu.
    val gained = if (measured >= 1_000_000 && report.cacheAllowed != true && abs(measured - removed) < maxOf(4_000_000, removed / 20)) removed else measured
    val left = job?.items.orEmpty().filter { it.outcome != Outcome.DONE }
    val done = job?.items.orEmpty().filter { it.outcome == Outcome.DONE }
    val trashed = job?.mode == Mode.TRASH
    var restored by remember(report) { mutableStateOf<Int?>(null) }
    var problem by remember(report) { mutableStateOf<Restored?>(null) }
    val title = when {
        restored != null && restored!! > 0 -> many(R.plurals.restored, restored!!)
        trashed && done.isNotEmpty() -> t(R.string.trashed_amount, sz(removed))
        gained >= 1_000_000 -> t(R.string.gained, sz(gained))
        removed > 0 -> t(R.string.removed_amount, sz(removed))
        done.isNotEmpty() || report.cacheAllowed == true -> t(R.string.done_clean)
        else -> t(R.string.nothing_removed)
    }
    val good = done.isNotEmpty() || report.cacheAllowed == true
    BottomSheet(
        title, close, main = { modifier, hide -> Primary(t(R.string.ok), modifier) { hide(close) } },
        other = { modifier, _ -> if (trashed && done.isNotEmpty() && restored == null) Quiet(t(R.string.undo), modifier, ink.text, enabled = !pulse.restoring) { pulse.restore(job, done) { n, why -> restored = n; problem = why } } },
    ) {
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(12.dp)) {
            if (report.interrupted) Muted(t(R.string.interrupted))
            // Angka sebelum dan sesudah hanya ditampilkan bila memang berubah.
            if (!trashed && gained >= 1_000_000 && sz(report.before) != sz(report.after)) {
                Freed(report, gained)
                FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(28.dp), Arrangement.spacedBy(8.dp)) {
                    Figure(t(R.string.free_before), sz(report.before), ink.muted)
                    Figure(t(R.string.free_after), sz(report.after), if (good) ink.greenText else ink.text)
                }
            }
            if (trashed && done.isNotEmpty() && restored == null) {
                Text(things(done.map { it.name }), style = MaterialTheme.typography.titleMedium)
                Muted(t(R.string.trashed_note))
                // Isi Sampah yang baru diketahui setelah pemeriksaan ulang selesai.
                val full = if (pulse.checking) emptyList() else pulse.found?.clean.orEmpty().filter { it.rule == Rule.TRASH }
                Secondary(t(R.string.empty_trash), icon = R.drawable.ic_trash_2, tint = ink.red, enabled = full.isNotEmpty() && !pulse.restoring) { close(); pulse.nav.cleaning = Cleaning(full, false, null) }
            }
            if (report.cacheAllowed == true && report.cache < 1_000_000) Muted(t(R.string.cache_little))
            restoreProblem(problem)?.let { Muted(it, color = ink.warn) }
            restored?.let { n -> if (problem == null && n < done.size) Muted(many(R.plurals.rest_in_trash, done.size - n)) }
            if (report.cacheAllowed == false) Muted(t(R.string.cache_declined))
            if (!trashed && !pulse.checking) pulse.found?.takeIf { it.tight }?.largest?.let { (tab, files) -> StillFull(files) { close(); pulse.show(tab) } }
            for ((outcome, items) in left.groupBy { it.outcome }.entries.sortedByDescending { it.value.size }) if (outcome != null) Problem(outcomeText(outcome), items, names = outcome != Outcome.STOPPED)
            Spacer(Modifier.height(4.dp))
        }
    }
}

/** Setelah dibersihkan pun masih hampir penuh: tiga yang paling besar, dan jalan ke sana. */
@Composable
private fun StillFull(files: List<FileRec>, open: () -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ink.raised).clickable(role = Role.Button, onClick = open).padding(14.dp), Arrangement.spacedBy(10.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t(R.string.still_full), style = MaterialTheme.typography.titleMedium)
            Muted(t(R.string.see_largest))
        }
        Glyph(R.drawable.ic_chevron_right, size = 20.dp)
    }
    Row(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(8.dp)) {
        val media = LocalPulse.current.found?.library?.media.orEmpty()
        for (file in files.take(3)) Box(Modifier.weight(1f).aspectRatio(1.35f).clip(RoundedCornerShape(10.dp))) {
            Thumb(file, media[file.path], Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.BottomStart).padding(6.dp)) { Pill(sz(file.size)) }
        }
    }
}

/** Yang tadi hijau di Bersihkan mengalir menjadi ruang kosong, sekali. Bila animasi dimatikan, langsung ke hasilnya. */
@Composable
private fun Freed(report: Report, gained: Long) {
    val left = remember(report) { Animatable(1f) }
    LaunchedEffect(report) { left.animateTo(0f, tween(1100, 350, FastOutSlowInEasing)) }
    StorageBar(report.space - report.after + (gained * left.value).toLong(), (gained * left.value).toLong(), report.space, Modifier.clearAndSetSemantics {})
}

@Composable
private fun Figure(label: String, value: String, color: Color) = Column {
    Muted(label)
    Text(value, color = color, style = MaterialTheme.typography.titleLarge)
}

@Composable
fun Problem(why: String, items: List<Item>, names: Boolean = true) = Row(Modifier.fillMaxWidth().background(ink.raised, RoundedCornerShape(12.dp)).padding(14.dp), Arrangement.spacedBy(12.dp)) {
    val roots = LocalPulse.current.volumes.map { it.root }
    Glyph(R.drawable.ic_circle_alert, ink.warn, 22.dp)
    Column {
        Text(many(if (items.any { it.folder }) R.plurals.left_items else R.plurals.left_behind, items.size), style = MaterialTheme.typography.titleSmall)
        Muted(why)
        if (names) for (item in items.take(3)) Muted(if (item.folder) shortPath(item.path, roots) else item.name, maxLines = 2, color = ink.text)
        if (names && items.size > 3) Muted(many(R.plurals.more_items, items.size - 3))
    }
}

/** Pemilih penyimpanan. Tidak ada sama sekali bila penyimpanannya hanya satu. */
@Composable
fun VolumeTabs() {
    val pulse = LocalPulse.current
    pulse.unplugged?.let { name ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).background(ink.raised, RoundedCornerShape(12.dp)).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(t(R.string.unplugged, name), Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
            IconTap(R.drawable.ic_x, t(R.string.close)) { pulse.unplugged = null }
        }
    }
    if (pulse.volumes.size < 2 || !pulse.filesAllowed) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 16.dp, vertical = 2.dp), Arrangement.spacedBy(8.dp)) {
        for (volume in pulse.volumes) Chip(volume.name, null, pulse.chosen == volume.id, follow = true) { if (pulse.chosen != volume.id) pulse.choose(volume.id) }
        Chip(t(R.string.all), null, pulse.chosen == null) { if (pulse.chosen != null) pulse.choose(null) }
    }
}

/** `follow`: di deretan yang bisa digeser, yang terpilih digeser sampai terlihat utuh, dan tetangganya mengintip supaya jelas masih ada lanjutannya. */
@Composable
fun Chip(label: String, value: String?, on: Boolean, follow: Boolean = false, onClick: () -> Unit) {
    val view = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val peek = with(LocalDensity.current) { 56.dp.toPx() }
    if (follow) LaunchedEffect(on, size) { if (on && size != IntSize.Zero) view.bringIntoView(Rect(-peek, 0f, size.width + peek, size.height.toFloat())) }
    ChipBody(label, value, on, Modifier.bringIntoViewRequester(view).onSizeChanged { size = it }, onClick)
}

/** Saringan yang bisa dinyalakan dan dimatikan, jadi memakai centang. */
@Composable
fun Toggle(label: String, value: String, on: Boolean, change: (Boolean) -> Unit) = Row(
    Modifier.clip(RoundedCornerShape(12.dp)).toggleable(on, role = Role.Checkbox, onValueChange = change).heightIn(min = 48.dp).padding(horizontal = 8.dp),
    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    CheckMark(on, ink.text, ink.canvas)
    Text(label, style = MaterialTheme.typography.titleSmall)
    Muted(value)
}

@Composable
private fun ChipBody(label: String, value: String?, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Row(
    modifier.heightIn(min = 48.dp).padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(if (on) ink.text else ink.raised).selectable(on, role = Role.Tab, onClick = onClick).heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp),
    Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
) {
    Text(label, color = if (on) ink.canvas else ink.text, maxLines = 1, style = MaterialTheme.typography.titleSmall)
    if (value != null) Text(value, color = if (on) ink.canvas.copy(alpha = .75f) else ink.muted, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
}
