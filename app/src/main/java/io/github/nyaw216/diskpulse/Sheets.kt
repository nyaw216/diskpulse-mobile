package io.github.nyaw216.diskpulse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.nyaw216.diskpulse.core.CleanItem
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Group
import io.github.nyaw216.diskpulse.core.Item
import io.github.nyaw216.diskpulse.core.Job
import io.github.nyaw216.diskpulse.core.Kind
import io.github.nyaw216.diskpulse.core.Mode
import io.github.nyaw216.diskpulse.core.Outcome
import io.github.nyaw216.diskpulse.core.Page
import io.github.nyaw216.diskpulse.core.Restored
import io.github.nyaw216.diskpulse.core.Rule
import io.github.nyaw216.diskpulse.core.Target
import io.github.nyaw216.diskpulse.core.spare
import kotlinx.coroutines.launch

/** Lembar dari bawah. `foot` selalu terlihat, isinya yang bergulir. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheet(title: String, close: () -> Unit, foot: @Composable ColumnScope.(hide: (() -> Unit) -> Unit) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val hide: (() -> Unit) -> Unit = { then -> scope.launch { state.hide() }.invokeOnCompletion { then() } }
    ModalBottomSheet(close, sheetState = state, containerColor = ink.sheet, contentColor = ink.text, sheetMaxWidth = 600.dp) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(title, Modifier.semantics { heading() }.padding(bottom = 12.dp), style = MaterialTheme.typography.headlineMedium)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)
            Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp), Arrangement.spacedBy(4.dp)) { foot(hide) }
        }
    }
}

/** Persis yang akan dihapus, dan hanya itu. */
@Composable
fun CleanSheet(items: List<CleanItem>, cache: Boolean, cacheSize: Long?, label: String, close: () -> Unit, go: () -> Unit) = BottomSheet(
    if (label.isEmpty()) t(R.string.clean_ask) else t(R.string.clean_ask_amount, label), close,
    foot = { hide ->
        Primary(if (label.isEmpty()) t(R.string.clean) else t(R.string.clean_amount, label), Modifier.fillMaxWidth()) { hide(go) }
        Quiet(t(R.string.cancel), Modifier.fillMaxWidth(), ink.text) { hide(close) }
    },
) {
    for (item in items) {
        var open by rememberSaveable(item.id) { mutableStateOf(false) }
        Line(
            ruleName(item), sub = if (item.rule == Rule.EMPTY) null else many(R.plurals.files, item.targets.count { !it.folder }), size = if (item.rule == Rule.EMPTY) count(item.targets.size) else sz(item.size),
            inset = 0.dp, trailing = { Glyph(if (open) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down, size = 20.dp) }, onClickLabel = t(R.string.details), onClick = { open = !open },
        )
        if (open) Box(Modifier.padding(end = 4.dp, bottom = 8.dp)) { Names(item, 20) }
        Split(0.dp)
    }
    if (cache) Line(t(R.string.app_cache), sub = t(R.string.app_cache_asks), size = cacheSize?.let { sz(it) }, inset = 0.dp, trailing = { Spacer(Modifier.width(20.dp)) })
    if (items.isNotEmpty()) Muted(t(R.string.clean_forever), Modifier.padding(top = 8.dp))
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
    val kinds = names.groupingBy { io.github.nyaw216.diskpulse.core.kindOf(it) }.eachCount().entries.sortedByDescending { it.value }
    return when (kinds.size) {
        1 -> kindName(kinds[0].key, kinds[0].value)
        2 -> t(R.string.two, kindName(kinds[0].key, kinds[0].value), kindName(kinds[1].key, kinds[1].value))
        else -> many(R.plurals.files, names.size)
    }
}

/** Kembaran lain dari tiap file, supaya satu salinan selalu tinggal. */
private fun twinsOf(groups: List<Group>?): Map<String, List<String>> = buildMap {
    groups.orEmpty().forEach { group -> group.forEach { entry -> put(entry.file.path, group.filter { it !== entry }.map { it.file.path }) } }
}

@Composable
fun DeleteSheet(asking: Asking) {
    val pulse = LocalPulse.current
    val guard = pulse.found?.guard ?: return
    val roots = pulse.volumes.map { it.root }
    val twins = remember(pulse.twins) { twinsOf(pulse.twins) }
    // Dipastikan sekali saat lembarnya terbuka: yang dihapus persis yang tertulis di sini.
    val files = remember(asking) {
        val all = asking.folder?.let { folder -> targetsOf(folder, guard, Mode.TRASH).map { it.path }.toSet().let { ok -> pulse.found!!.library.files.filter { it.path in ok } } } ?: asking.files
        val keep = spare(pulse.twins.orEmpty(), all.mapTo(HashSet()) { it.path })
        all.filter { it.path in keep }.sortedByDescending { it.size }
    }
    val spared = asking.files.size - files.size
    val size = files.sumOf { it.size }
    val hasTrash = pulse.volumes.filter { v -> files.any { it.path.startsWith(v.root + "/") } }.all { it.hasTrash }
    var forever by rememberSaveable { mutableStateOf(pulse.prefs.permanent || !hasTrash) }
    val close = { pulse.nav.asking = null }
    val what = things(files.map { it.name })
    BottomSheet(
        if (asking.folder == null) t(R.string.delete_ask, what) else t(R.string.delete_ask_in, what, asking.folder.name), close,
        foot = { hide ->
            Primary(t(if (forever) R.string.delete_forever_amount else R.string.move_to_trash_amount, sz(size)), Modifier.fillMaxWidth(), red = true, enabled = files.isNotEmpty()) {
                hide {
                    close()
                    val mode = if (forever) Mode.PERMANENT else Mode.TRASH
                    val targets = files.map { Target(it.path, it.size, it.modified, twins = twins[it.path].orEmpty()) } +
                        if (forever && asking.folder != null) targetsOf(asking.folder, guard, mode).filter { it.folder } else emptyList()
                    if (pulse.nav.over.lastOrNull().let { it is Over.View || it is Over.Compare }) pulse.back()
                    pulse.remove(targets, mode, asking.page)
                }
            }
            Quiet(t(R.string.cancel), Modifier.fillMaxWidth(), ink.text) { hide(close) }
        },
    ) {
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
            if (hasTrash) Choice(!forever, t(R.string.to_trash), t(R.string.to_trash_sub)) { forever = false }
            Choice(forever, t(R.string.forever), t(R.string.forever_sub)) { forever = true }
        }
        if (!hasTrash) Muted(t(R.string.no_trash_here), Modifier.padding(top = 10.dp))
        if (spared > 0) Muted(many(R.plurals.spared, spared), Modifier.padding(top = 10.dp), color = ink.greenText)
        if (files.any { it.kind == Kind.PHOTO || it.kind == Kind.VIDEO }) Muted(t(R.string.cloud_note), Modifier.padding(top = 10.dp))
        if (files.any { "/com.whatsapp" in it.path }) Muted(t(R.string.wa_note), Modifier.padding(top = 10.dp))
        Spacer(Modifier.height(14.dp))
        var all by rememberSaveable { mutableStateOf(false) }
        val shown = files.take(if (all) 200 else 4)
        for (file in shown) Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Thumb(file, pulse.found?.library?.media?.get(file.path), Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)), 22.dp)
            Column(Modifier.weight(1f)) {
                Text(file.name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyMedium)
                Muted(shortPath(file.folder.path, roots), maxLines = 1)
            }
            Muted(sz(file.size), maxLines = 1)
        }
        if (files.size > shown.size) { if (all) Muted(many(R.plurals.more_items, files.size - shown.size)) else Quiet(many(R.plurals.show_more, files.size - shown.size)) { all = true } }
    }
}

@Composable
fun Choice(on: Boolean, title: String, sub: String?, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) ink.raised else Color.Transparent).border(if (on) 2.dp else 1.dp, if (on) ink.text else ink.line, RoundedCornerShape(14.dp))
        .selectable(on, role = Role.RadioButton, onClick = onClick).heightIn(min = 56.dp).padding(14.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Glyph(if (on) R.drawable.ic_circle_dot else R.drawable.ic_circle, if (on) ink.text else ink.muted, 22.dp)
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (sub != null) Muted(sub)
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
                Text(t(if (now.stopping) R.string.stopping else if (now.mode == Mode.TRASH) R.string.moving else R.string.deleting), Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge)
                LinearProgressIndicator({ now.done.toFloat() / now.total.coerceAtLeast(1) }, Modifier.fillMaxWidth(), ink.text, ink.raised, drawStopIndicator = {})
                Muted(t(R.string.n_of_m, count(now.done), count(now.total)))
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
    val gained = report.after - report.before
    val removed = job?.removed ?: 0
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
    BottomSheet(title, close, foot = { hide ->
        Primary(t(R.string.ok), Modifier.fillMaxWidth()) { hide(close) }
        if (trashed && done.isNotEmpty() && restored == null) Quiet(t(R.string.undo), Modifier.fillMaxWidth(), ink.text) { pulse.restore(job, done) { n, why -> restored = n; problem = why } }
    }) {
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(12.dp)) {
            // Angka sebelum dan sesudah hanya ditampilkan bila memang berubah.
            if (!trashed && gained >= 1_000_000) FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(28.dp), Arrangement.spacedBy(8.dp)) {
                Figure(t(R.string.free_before), sz(report.before), ink.muted)
                Figure(t(R.string.free_after), sz(report.after), if (good) ink.greenText else ink.text)
            }
            if (trashed && done.isNotEmpty() && restored == null) Muted(t(R.string.trashed_note))
            restoreProblem(problem)?.let { Muted(it, color = ink.warn) }
            if (report.cacheAllowed == false) Muted(t(R.string.cache_declined))
            for ((outcome, items) in left.groupBy { it.outcome }.entries.sortedByDescending { it.value.size }) if (outcome != null) Problem(outcomeText(outcome), items)
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun Figure(label: String, value: String, color: Color) = Column {
    Muted(label)
    Text(value, color = color, style = MaterialTheme.typography.titleLarge)
}

@Composable
fun Problem(why: String, items: List<Item>) = Row(Modifier.fillMaxWidth().background(ink.raised, RoundedCornerShape(12.dp)).padding(14.dp), Arrangement.spacedBy(12.dp)) {
    Glyph(R.drawable.ic_circle_alert, ink.warn, 22.dp)
    Column {
        Text(many(R.plurals.left_behind, items.size), style = MaterialTheme.typography.titleSmall)
        Muted(why)
        for (item in items.take(3)) Muted(item.name, maxLines = 1, color = ink.text)
        if (items.size > 3) Muted(many(R.plurals.more_items, items.size - 3))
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

@Composable
private fun ChipBody(label: String, value: String?, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Row(
    modifier.heightIn(min = 48.dp).padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(if (on) ink.text else ink.raised).selectable(on, role = Role.Tab, onClick = onClick).heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp),
    Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
) {
    Text(label, color = if (on) ink.canvas else ink.text, maxLines = 1, style = MaterialTheme.typography.titleSmall)
    if (value != null) Text(value, color = if (on) ink.canvas.copy(alpha = .75f) else ink.muted, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
}
