package io.github.nyaw216.diskpulse

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
import io.github.nyaw216.diskpulse.core.emptied
import io.github.nyaw216.diskpulse.core.everyFile
import io.github.nyaw216.diskpulse.core.freedBy
import io.github.nyaw216.diskpulse.core.spare
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Lembar dari bawah. Tombolnya selalu terlihat, isinya yang bergulir. `title` kosong bila isinya sudah memuat judulnya sendiri. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheet(title: String?, close: () -> Unit, lead: String? = null, main: @Composable (Modifier, hide: (() -> Unit) -> Unit) -> Unit, other: @Composable (Modifier, hide: (() -> Unit) -> Unit) -> Unit, scroll: ScrollState = rememberScrollState(), content: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Ketukan kedua dari ketuk ganda jatuh di tombol yang baru muncul. Ketukan baru dianggap sungguhan setelah jari berhenti sejenak.
    var last by remember { mutableLongStateOf(Long.MAX_VALUE) }
    var leaving by remember { mutableStateOf(false) }
    val pulse = LocalPulse.current
    DisposableEffect(Unit) { onDispose { pulse.sheetGone = SystemClock.uptimeMillis() } }
    LaunchedEffect(state.currentValue) { if (state.currentValue == SheetValue.Expanded) last = SystemClock.uptimeMillis() }
    val hide: (() -> Unit) -> Unit = { then ->
        val now = SystemClock.uptimeMillis()
        val meant = last != Long.MAX_VALUE && now - last > 500
        if (last != Long.MAX_VALUE) last = now
        if (meant && !leaving) { leaving = true; scope.launch { state.hide() }.invokeOnCompletion { then() } }
    }
    ModalBottomSheet(close, sheetState = state, contentWindowInsets = { BottomSheetDefaults.modalWindowInsets.union(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)) }, containerColor = ink.sheet, contentColor = ink.text, sheetMaxWidth = 600.dp) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            if (title != null) Text(title, Modifier.semantics { heading() }.padding(bottom = if (lead == null) 12.dp else 4.dp), style = MaterialTheme.typography.headlineMedium)
            if (lead != null) Muted(lead, Modifier.padding(bottom = 8.dp))
            Column(Modifier.weight(1f, fill = false).fades(scroll, ink.sheet).bar(scroll).verticalScroll(scroll), content = content)
            Foot({ main(it, hide) }, { other(it, hide) })
        }
    }
}

/** Dua tombol lembar, urutannya selalu sama. "Batal" ada di atas, di tempat tombol halaman yang baru ditekan. */
@Composable
private fun Foot(main: @Composable (Modifier) -> Unit, other: @Composable (Modifier) -> Unit) {
    val padding = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp)
    if (LocalConfiguration.current.screenHeightDp < 480) return Row(padding, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { other(Modifier.weight(1f)); main(Modifier.weight(1.6f)) }
    Column(padding, Arrangement.spacedBy(4.dp)) {
        other(Modifier.fillMaxWidth())
        main(Modifier.fillMaxWidth())
    }
}

/** Persis yang akan dihapus, dan hanya itu. */
@Composable
fun CleanSheet(cleaning: Cleaning) {
    val pulse = LocalPulse.current
    val (items, cache) = cleaning.items to cleaning.cache
    val label = cleaning.label()
    val close = { pulse.nav.cleaning = null }
    val trash = !cache && items.isNotEmpty() && items.all { it.rule == Rule.TRASH }
    val alarm = if (remember { cache && pulse.cacheAlarms() }) t(R.string.cache_alarm) else null
    BottomSheet(
        if (trash) t(R.string.empty_trash_ask) else if (label.isEmpty()) t(R.string.clean_ask) else t(R.string.clean_ask_amount, label.replaceFirstChar(Char::lowercase)), close,
        lead = if (items.isNotEmpty() && !trash) listOfNotNull(t(R.string.clean_forever), alarm).joinToString(" ") else null,
        // Yang ada akibatnya memakai tombol merah.
        main = { modifier, hide -> Primary(if (trash) t(R.string.empty_trash_amount, label) else cleaning.action(), modifier, red = items.any { !it.rule.safe }) { hide { close(); pulse.clean(cleaning.items, cache) } } },
        other = { modifier, hide -> Quiet(t(R.string.cancel), modifier, ink.text) { hide(close) } },
    ) {
        // Hanya cache: namanya sudah di judul, jadi yang ditulis akibatnya.
        if (items.isEmpty()) return@BottomSheet Muted(listOfNotNull(t(R.string.app_cache_what), alarm).joinToString(" "))
        // Sampah juga berisi yang dibuang dari Galeri, jadi isinya langsung diperlihatkan.
        if (trash) return@BottomSheet items.forEach { Muted(ruleText(it), Modifier.padding(bottom = 8.dp)); Names(it) }
        val rows = (items.map { it to it.size } + if (cache) listOf(null to (cleaning.cacheSize ?: 0)) else emptyList()).sortedByDescending { it.second }
        rows.forEachIndexed { n, (item, _) ->
            if (n > 0) Split(0.dp)
            if (item == null) CacheLine(cleaning.cacheSize) else Included(item)
        }
    }
}

@Composable
private fun CacheLine(size: Long?) = Line(t(R.string.app_cache), size = size?.let { sz(it) }, inset = 0.dp, trailing = { Spacer(Modifier.width(20.dp)) })

/** Yang aman cukup disebut namanya. Yang ada akibatnya selalu disertai akibat itu. */
@Composable
private fun Included(item: CleanItem) = Column {
    var open by rememberSaveable(item.id) { mutableStateOf(false) }
    // Kalimat sisa aplikasi sudah menyebut pemiliknya.
    val owner = if (item.rule == Rule.OLD_BACKUP) ruleOwner(item)?.let { "$it. " }.orEmpty() else ""
    Line(
        ruleName(item), sub = if (item.rule.safe) null else owner + ruleText(item), size = itemSize(item), inset = 0.dp,
        trailing = { Glyph(if (open) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down, size = 20.dp) }, onClickLabel = t(R.string.details), onClick = { open = !open },
    )
    if (open) Box(Modifier.padding(end = 4.dp, bottom = 8.dp)) { Names(item, 20) }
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
private class Doomed(private val asking: Asking, private val guard: Guard, groups: List<Group>) {
    /** Yang tetap tinggal di folder yang dicentang, menurut alasannya. */
    val refused: Map<Refusal, Int> = asking.folders.flatMap { it.everyFile() }.distinct().mapNotNull { guard.refuses(it.path, false) }.groupingBy { it }.eachCount()
    private val keep = spare(groups, asking.files.mapTo(HashSet()) { it.path })

    // Video paling sayang kalau salah, jadi paling atas walaupun ukurannya kecil.
    val files = asking.files.filter { it.path in keep }.sortedWith(compareBy<FileRec> { it.kind != Kind.VIDEO }.thenByDescending { it.size })
    val spared = asking.files.size - files.size

    /** Semua salinan dari tiap file, supaya satu selalu tinggal. */
    private val twins = HashMap<String, Map<String, Long>>().apply {
        for (group in groups) group.associate { it.file.path to it.file.modified }.let { same -> same.keys.forEach { put(it, same) } }
    }

    /** Bila yang dihapus persis satu folder yang dicentang, namanya lebih dikenali daripada isinya. */
    val folder = asking.folders.filter { at -> files.all { it.path.startsWith(at.path + "/") } }.minByOrNull { it.path.length }?.takeIf { at -> emptied(at, files.mapTo(HashSet()) { it.path }, guard).any { it.path == at.path } }

    fun targets(mode: Mode): List<Target> {
        val wanted = files.map { Target(it.path, it.size, it.modified, twins = twins[it.path].orEmpty()) }
        if (mode == Mode.TRASH) return wanted
        val gone = files.mapTo(HashSet()) { it.path }
        return wanted + asking.folders.flatMap { emptied(it, gone, guard) }.distinctBy { it.path }
    }
}

@Composable
fun DeleteSheet(asking: Asking) {
    val pulse = LocalPulse.current
    val guard = pulse.found?.guard ?: return
    val doomed = remember(asking) { Doomed(asking, guard, pulse.twins ?: pulse.knownTwins) }
    val files = doomed.files
    val size = files.sumOf { it.size }
    val hasTrash = pulse.volumes.filter { v -> files.any { it.path.startsWith(v.root + "/") } }.all { it.hasTrash }
    var forever by rememberSaveable { mutableStateOf(pulse.prefs.permanent || !hasTrash) }
    val close = { pulse.nav.asking = null }
    val over = pulse.nav.over
    val words = LocalResources.current
    // Akibatnya harus terbaca tanpa menggulir. Selama belum muat, baris filenya dikurangi satu per satu, dan kalau satu pun tidak muat, akibatnya yang didahulukan.
    val scroll = rememberScrollState()
    val pictures = files.size > 3 && files.take(5).all { it.visual }
    var rows by remember(asking) { mutableIntStateOf(if (pictures) 1 else minOf(3, files.size)) }
    LaunchedEffect(asking) {
        snapshotFlow { scroll.maxValue }.first { it != Int.MAX_VALUE }
        // Tinggi akhirnya baru diketahui beberapa bingkai setelah lembarnya muncul, karena bilah navigasi HP menyusul.
        repeat(16) { repeat(2) { withFrameNanos { } }; if (rows > 0 && scroll.maxValue > 0) rows-- }
    }
    BottomSheet(
        things(files.map { it.name }).let { what -> doomed.folder?.let { t(if (forever) R.string.delete_folder_ask else R.string.trash_folder_ask, pulse.nameOf(it.path, words), what) } ?: t(R.string.delete_ask, what) }, close,
        main = { modifier, hide ->
            Primary(t(if (forever) R.string.delete_forever_amount else R.string.move_to_trash_amount, sz(size)), modifier, red = true, enabled = files.isNotEmpty()) {
                hide {
                    close()
                    val mode = if (forever) Mode.PERMANENT else Mode.TRASH
                    while (over.lastOrNull().bare || over.lastOrNull() == Over.Picked) pulse.back()
                    pulse.remove(asking, doomed.targets(mode), mode)
                }
            }
        },
        other = { modifier, hide -> Quiet(t(R.string.cancel), modifier, ink.text) { hide(close) } },
        scroll = scroll,
    ) {
        // Yang dihapus terlihat lebih dulu, lalu akibatnya. Daftar lengkapnya punya layar sendiri, jadi tidak ada yang tampil dua kali.
        val few = if (rows == 0) 2 else rows
        val going = @Composable {
            if (pictures) Pictures(files) else for (file in files.take(few)) Going(file)
            if (files.size > few && over.lastOrNull() != Over.Picked) Quiet(t(R.string.show_list, count(files.size)), Modifier.offset(x = (-12).dp)) { close(); pulse.nav.open(Over.Picked) }
        }
        if (rows > 0) going()
        Box(Modifier.padding(top = if (rows > 0) 10.dp else 0.dp)) { if (hasTrash) TrashOrForever(forever) { forever = it } else Muted(t(R.string.no_trash_here)) }
        Column(Modifier.padding(top = 14.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
            for ((why, n) in doomed.refused) Note(R.drawable.ic_lock, if (why == Refusal.LATEST_BACKUP) t(R.string.kept_backup) else many(R.plurals.skipped, n))
            if (doomed.spared > 0) Note(R.drawable.ic_circle_check, many(R.plurals.spared, doomed.spared), ink.greenText)
            if (files.any { it.visual }) Note(R.drawable.ic_cloud, t(R.string.cloud_note))
            if (files.any { "/com.whatsapp" in it.path && "/Media/" in it.path }) Note(R.drawable.ic_message_circle, t(R.string.wa_note))
        }
        if (rows == 0) going()
    }
}

@Composable
private fun Going(file: FileRec) = Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Thumb(file, LocalPulse.current.found?.library?.media?.get(file.path), Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)), 24.dp)
    FileWords(file)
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
    if (spent < 3000 || now.done == 0L) return null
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
    val pulse = LocalPulse.current
    val now = pulse.working ?: return
    Dialog({}, DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        BackHandler { pulse.stop() }
        // Layar yang mati di tengah jalan menghentikan pembersihan cache.
        val view = LocalView.current
        DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
        Surface(shape = MaterialTheme.shapes.large, color = ink.sheet, contentColor = ink.text, modifier = Modifier.widthIn(max = 420.dp)) {
            Column(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(14.dp)) {
                val cache = now.doing == Doing.CACHE
                Text(t(if (now.stopping) R.string.stopping else when (now.doing) {
                    Doing.DELETE -> R.string.deleting
                    Doing.TRASH -> R.string.moving
                    Doing.RESTORE -> R.string.restoring
                    Doing.CACHE -> R.string.clearing_cache
                }), Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge)
                // Android melepas cache berkelompok, jadi angkanya disusulkan supaya terlihat terus berjalan.
                if (cache) Big(sz(animateFloatAsState(now.done.toFloat(), tween(300, easing = LinearEasing)).value.toLong()))
                if (cache && now.total == 0L) LinearProgressIndicator(Modifier.fillMaxWidth(), ink.green, ink.raised)
                else LinearProgressIndicator({ (now.done.toFloat() / now.total.coerceAtLeast(1)).coerceIn(0f, 1f) }, Modifier.fillMaxWidth(), if (cache) ink.green else ink.text, ink.raised, drawStopIndicator = {})
                if (!cache) Muted(listOfNotNull(t(R.string.n_of_m, count(now.done.toInt()), count(now.total.toInt())), timeLeft(now)).joinToString(" · "))
                Secondary(t(R.string.stop), Modifier.align(Alignment.End), enabled = !now.stopping) { pulse.stop() }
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
    val activity = LocalActivity.current as MainActivity
    val job = report.job
    val close = { pulse.report = null }
    val removed = job?.removed ?: 0
    val cache = report.cache ?: 0
    val gained = freedBy(removed, report.after - report.before, cache)
    // Folder yang tertinggal hanya karena masih ada file di dalamnya tidak dihitung sendiri.
    val left = job?.items.orEmpty().filter { it.outcome != Outcome.DONE }.let { all -> all.filter { !it.folder }.ifEmpty { all } }
    val done = job?.items.orEmpty().filter { it.outcome == Outcome.DONE }
    val trashed = job?.mode == Mode.TRASH
    var restored by remember(report) { mutableStateOf<Int?>(null) }
    var problem by remember(report) { mutableStateOf<Restored?>(null) }
    val freed = !trashed && gained >= 1_000_000
    // Android boleh tidak melepas cache sama sekali.
    val held = report.cache != null && !report.declined && report.cache < 1_000_000
    val (amount, label) = when {
        (restored ?: 0) > 0 -> null to many(R.plurals.restored, restored!!)
        trashed && done.isNotEmpty() -> removed to t(R.string.trashed_amount)
        freed -> gained to t(R.string.gained)
        removed > 0 -> removed to t(R.string.removed_amount)
        done.isNotEmpty() -> null to t(R.string.done_clean)
        held -> null to t(R.string.nothing_freed)
        else -> null to t(R.string.nothing_removed)
    }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(report) { if (freed) { delay(500); haptic.performHapticFeedback(HapticFeedbackType.Confirm) } }
    BottomSheet(
        null, close, main = { modifier, hide -> Primary(t(R.string.ok), modifier) { hide(close) } },
        other = { modifier, _ -> if (trashed && done.isNotEmpty() && restored == null) Quiet(t(R.string.undo), modifier, ink.text, enabled = !pulse.restoring) { pulse.restore(job, done) { n, why -> restored = n; problem = why } } },
    ) {
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(14.dp)) {
            if (amount == null) Text(label, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium) else {
                val says = sz(amount) + " " + label
                Column(Modifier.clearAndSetSemantics { heading(); contentDescription = says }) {
                    Big(if (freed) sz(countUp(report, amount)) else sz(amount))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, style = MaterialTheme.typography.titleLarge)
                        if (freed) Glyph(R.drawable.ic_circle_check, ink.greenText, 22.dp)
                    }
                }
            }
            // Dari mana ruangnya datang, bila dari dua-duanya.
            if (freed && gained - cache >= 1_000_000 && cache >= 1_000_000) Muted(t(R.string.freed_parts, sz(gained - cache), sz(cache)))
            if (report.interrupted) Muted(t(R.string.interrupted))
            // Angka sebelum dan sesudah hanya ditampilkan bila memang berubah.
            if (freed && sz(report.before) != sz(report.after)) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Freed(report, gained)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Muted(t(R.string.free_from, sz(report.before)), Modifier.alignByBaseline())
                    Text("→ " + sz(report.after), Modifier.alignByBaseline(), color = ink.greenText, style = MaterialTheme.typography.titleSmall)
                }
            }
            // Yang tidak terhapus disebut lebih dulu. Setelah diurungkan, yang belum sempat dihapus tidak perlu dibahas lagi.
            if (restored == null) for ((outcome, items) in left.groupBy { it.outcome }.entries.sortedByDescending { it.value.size }) if (outcome != null) Problem(outcomeText(outcome), items, names = outcome != Outcome.STOPPED)
            if (trashed && done.isNotEmpty() && restored == null) {
                Text(things(done.map { it.name }), style = MaterialTheme.typography.titleMedium)
                Muted(t(R.string.trashed_note))
                // Isi Sampah yang baru diketahui setelah pemeriksaan ulang selesai.
                val full = if (pulse.checking) emptyList() else pulse.found?.clean.orEmpty().filter { it.rule == Rule.TRASH }
                val size = full.sumOf { it.size }
                Secondary(t(R.string.empty_trash) + if (size > 0) " · " + sz(size) else "", Modifier.fillMaxWidth(), R.drawable.ic_trash_2, ink.red, full.isNotEmpty() && !pulse.restoring) { close(); pulse.nav.cleaning = Cleaning(full, false, null) }
                Quiet(t(R.string.open_trash), Modifier.fillMaxWidth(), enabled = full.isNotEmpty() && !pulse.restoring) { close(); pulse.nav.open(Over.Trash()) }
            }
            restoreProblem(problem)?.let { Muted(it, color = ink.warn) }
            restored?.let { n -> if (problem == null && n < done.size) Muted(many(R.plurals.rest_in_trash, done.size - n)) }
            if (!trashed) job?.late?.let { if (it > 0) Muted(t(R.string.space_late, sz(it))) }
            if (report.declined) Muted(t(R.string.cache_declined))
            if (held) Muted(t(R.string.cache_stays))
            // Satu langkah berikutnya, dan hanya bila memang masih ada yang bisa dilegakan.
            val more = if (report.cache != null && !pulse.settling && pulse.nav.over.lastOrNull() != Over.AppCache) pulse.cacheLeft else 0
            if (!trashed && !pulse.checking) {
                if (more > 0) Onward(t(R.string.more_cache, sz(more)), t(R.string.pick_apps), { close(); pulse.nav.open(Over.AppCache) })
                else if (held && !pulse.usageAllowed) Onward(t(R.string.one_by_one), t(R.string.see_size), { close(); activity.askUsage() })
                else pulse.found?.takeIf { it.tight }?.largest?.let { (tab, files) -> Onward(t(R.string.still_full), t(R.string.see_largest), { close(); pulse.show(tab) }) { Largest(files) } }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

/** Puncak dari sebuah pembersihan: angkanya menghitung naik sekali. Bila animasi dimatikan, langsung ke hasilnya. */
@Composable
private fun countUp(key: Any, to: Long): Long {
    val part = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { part.animateTo(1f, tween(900, 250, FastOutSlowInEasing)) }
    return (to * part.value.toDouble()).toLong()
}

/** Langkah berikutnya setelah selesai. */
@Composable
private fun Onward(title: String, sub: String, open: () -> Unit, content: @Composable () -> Unit = {}) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ink.raised).clickable(role = Role.Button, onClick = open).padding(14.dp), Arrangement.spacedBy(10.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Muted(sub)
        }
        Glyph(R.drawable.ic_chevron_right, size = 20.dp)
    }
    content()
}

/** Setelah dibersihkan pun masih hampir penuh: tiga yang paling besar. */
@Composable
private fun Largest(files: List<FileRec>) = Row(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(8.dp)) {
    val media = LocalPulse.current.found?.library?.media.orEmpty()
    for (file in files.take(3)) Box(Modifier.weight(1f).aspectRatio(1.35f).clip(RoundedCornerShape(10.dp))) {
        Thumb(file, media[file.path], Modifier.fillMaxSize())
        Box(Modifier.align(Alignment.BottomStart).padding(6.dp)) { Pill(sz(file.size)) }
    }
}

/** Yang tadi hijau di Bersihkan mengalir menjadi ruang kosong, sekali. */
@Composable
private fun Freed(report: Report, gained: Long) {
    val left = remember(report) { Animatable(1f) }
    LaunchedEffect(report) { left.animateTo(0f, tween(900, 250, FastOutSlowInEasing)) }
    StorageBar(report.space - report.after + (gained * left.value).toLong(), (gained * left.value).toLong(), report.space, Modifier.clearAndSetSemantics {})
}

@Composable
fun Problem(why: String, items: List<Item>, names: Boolean = true) = Row(Modifier.fillMaxWidth().background(ink.raised, RoundedCornerShape(12.dp)).padding(14.dp), Arrangement.spacedBy(12.dp)) {
    val volumes = LocalPulse.current.volumes
    Glyph(R.drawable.ic_circle_alert, ink.warn, 22.dp)
    Column {
        Text(many(if (items.any { it.folder }) R.plurals.left_items else R.plurals.left_behind, items.size), style = MaterialTheme.typography.titleSmall)
        if (names) for (item in items.take(3)) Muted(if (item.folder) shortPath(item.path, volumes) else item.name, maxLines = 2, color = ink.text)
        if (names && items.size > 3) Muted(many(R.plurals.more_items, items.size - 3))
        Muted(why)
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
