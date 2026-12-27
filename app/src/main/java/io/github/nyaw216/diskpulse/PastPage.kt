package io.github.nyaw216.diskpulse

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Folder
import io.github.nyaw216.diskpulse.core.Item
import io.github.nyaw216.diskpulse.core.Job
import io.github.nyaw216.diskpulse.core.Mode
import io.github.nyaw216.diskpulse.core.Outcome
import io.github.nyaw216.diskpulse.core.Page
import io.github.nyaw216.diskpulse.core.Restored
import io.github.nyaw216.diskpulse.core.Rule
import io.github.nyaw216.diskpulse.core.Trashed
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun day(time: Long): String = when {
    DateUtils.isToday(time) -> t(R.string.today_title)
    DateUtils.isToday(time + DAY) -> t(R.string.yesterday_title)
    else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(LocalLanguage.current).format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate())
}

@Composable
private fun clock(time: Long): String = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(LocalLanguage.current).format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())).replace(' ', '\u00A0') // Jam dan AM/PM jangan terpisah baris.

private val Job.done: List<Item> get() = items.filter { it.outcome == Outcome.DONE }
private val Job.amount: Long get() = if (page == Page.APP_CACHE) ((freeAfter ?: freeBefore) - freeBefore).takeIf { it >= 1_000_000 } ?: 0 else removed

/** Sampah bisa dikosongkan dari Galeri atau oleh Android. Yang ada di kartu yang sedang dicabut tidak bisa dinilai. */
private fun Job.emptied(roots: List<String>): Boolean = done.filter { !it.restored }.let { left ->
    left.isNotEmpty() && left.all { item -> item.trashed?.let { at -> roots.any { at.startsWith("$it/") } && PhoneDisk.stat(at) == null } == true }
}

@Composable
private fun name(job: Job): String = when (job.page) {
    Page.APP_CACHE -> t(R.string.app_cache)
    Page.CLEAN -> t(R.string.tab_clean)
    else -> job.done.ifEmpty { job.items }.let { all -> all.filter { !it.folder }.ifEmpty { all } }.map { it.name }.let { it.singleOrNull() ?: things(it) }
}

@Composable
private fun state(job: Job, emptied: Boolean): String = when {
    job.page != Page.APP_CACHE && job.done.isEmpty() -> t(R.string.nothing_removed)
    job.mode == Mode.PERMANENT -> t(R.string.was_deleted)
    job.done.all { it.restored } -> t(R.string.was_restored)
    job.done.any { it.restored } -> t(R.string.partly_restored)
    emptied -> t(R.string.was_emptied)
    else -> t(R.string.was_trashed)
}

@Composable
fun PastPage() {
    val pulse = LocalPulse.current
    val jobs = remember(pulse.historyVersion) { pulse.history.jobs.filter { it.finished && (it.page != Page.APP_CACHE || it.amount > 0) } }
    val roots = pulse.volumes.map { it.root }
    val emptied by produceState(emptySet<Long>(), jobs, roots) { value = withContext(Dispatchers.IO) { jobs.filter { it.mode == Mode.TRASH && it.emptied(roots) }.mapTo(HashSet()) { it.id } } }
    Column(Modifier.fillMaxSize()) {
        var clearing by remember { mutableStateOf(false) }
        TitleBar(t(R.string.history), back = true) { if (jobs.isNotEmpty()) Quiet(t(R.string.clear_history), color = ink.text, enabled = pulse.working == null && !pulse.restoring) { clearing = true } }
        if (clearing) BottomSheet(
            t(R.string.clear_history_ask), { clearing = false },
            main = { modifier, hide -> Primary(t(R.string.clear_history), modifier, red = true) { hide { clearing = false; pulse.clearHistory() } } },
            other = { modifier, hide -> Quiet(t(R.string.cancel), modifier, ink.text) { hide { clearing = false } } },
        ) { Muted(t(R.string.clear_history_text)) }
        if (jobs.isEmpty()) return@Column Blank(R.drawable.ic_history, t(R.string.empty_history), t(R.string.empty_history_text))
        val list = rememberLazyListState()
        LazyColumn(Modifier.fillMaxSize().bar(list), list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            for ((_, same) in jobs.groupBy { Instant.ofEpochMilli(it.time).atZone(ZoneId.systemDefault()).toLocalDate() }) {
                item { Heading(day(same[0].time), Modifier.padding(start = 4.dp, top = 8.dp)) }
                item {
                    Sheet {
                        same.forEachIndexed { n, job ->
                            if (n > 0) Split(70.dp)
                            val open: (() -> Unit)? = if (job.items.isEmpty()) null else ({ pulse.nav.open(Over.PastJob(job.id)) })
                            Line(
                                name(job), sub = state(job, job.id in emptied) + " · " + clock(job.time), size = if (job.amount > 0) sz(job.amount) else null, onClick = open, onClickLabel = t(R.string.details),
                                leading = { Tile(if (job.page == Page.CLEAN || job.page == Page.APP_CACHE) R.drawable.ic_sparkles else R.drawable.ic_trash_2) },
                                trailing = if (open != null) ({ Glyph(R.drawable.ic_chevron_right, size = 20.dp, modifier = Modifier.padding(end = 12.dp)) }) else null,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Isi Sampah, juga yang dibuang dari Galeri. Melihat dan mengembalikannya tidak boleh harus lewat tombol yang mengosongkan. */
@Composable
fun TrashPage(screen: Over.Trash) {
    val pulse = LocalPulse.current
    val found = pulse.found
    // Yang baru dikembalikan tetap di tempatnya, supaya jelas ke mana perginya dan baris lain tidak pindah ke bawah jari.
    val back = screen.back
    val files = remember(found, back) { (found?.trash.orEmpty() + back.keys).distinctBy { it.path }.sortedWith(compareByDescending<Trashed> { it.expires }.thenBy { it.path }) }
    val gone = remember(back) { back.keys.mapTo(HashSet()) { it.path } }
    val here = files.filter { it.path !in gone }
    val inside = remember(files) { files.associate { it.path to FileRec(it.folder, it.file, it.size, it.modified) } }
    val visual = remember(files, gone) { here.map { inside.getValue(it.path) }.filter { it.visual } }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val all = found?.clean.orEmpty().filter { it.rule == Rule.TRASH }
    Column(Modifier.fillMaxSize()) {
        TitleBar(t(R.string.clean_trash), back = true)
        if (!pulse.filesAllowed || found == null) return@Column Unread()
        if (files.isEmpty()) return@Column Blank(R.drawable.ic_trash_2, t(R.string.trash_empty))
        val list = rememberLazyListState()
        LaunchedEffect(back, screen.problem) {
            val at = files.indexOfFirst { it.path == screen.look } + 1
            screen.look = null
            val seen = snapshotFlow { list.layoutInfo.visibleItemsInfo }.first { it.isNotEmpty() }
            if (at > 0 && seen.none { it.index == at }) list.scrollToItem(at)
        }
        LazyColumn(Modifier.weight(1f).bar(list), list, PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            item {
                Column(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(6.dp)) {
                    Text(if (here.isEmpty()) t(R.string.trash_empty) else sz(here.sumOf { it.size }), style = MaterialTheme.typography.headlineMedium)
                    if (here.isNotEmpty()) Muted(t(R.string.trash_what))
                }
            }
            items(files, { it.path }) { file ->
                val now = back.entries.firstOrNull { it.key.path == file.path }?.value
                val seen = inside.getValue(file.path)
                val failed = restoreProblem(screen.problem?.takeIf { it.first.path == file.path }?.second)
                Line(
                    file.name, Modifier.animateItem(), file = true, inset = 0.dp, answer = now != null || failed != null, subColor = if (now != null) ink.greenText else if (failed != null) ink.warn else ink.muted,
                    sub = if (now != null) t(R.string.back_in, shortPath(now.substringBeforeLast('/'), pulse.volumes)) else failed ?: (sz(file.size) + " · " + shortPath(file.home.substringBeforeLast('/'), pulse.volumes)),
                    leading = { Thumb(seen, null, Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)), 22.dp) },
                    trailing = {
                        if (now != null) Box(Modifier.size(48.dp), Alignment.Center) { Glyph(R.drawable.ic_check, ink.greenText) }
                        else IconTap(R.drawable.ic_undo_2, t(R.string.restore_x, file.name), enabled = !pulse.restoring) { pulse.restore(file) { screen.answer(file, it) } }
                    },
                    onClickLabel = t(R.string.preview),
                    onClick = if (now != null) null else if (seen.visual) ({ pulse.nav.open(Over.View(visual, visual.indexOf(seen))) }) else if (seen.readable) ({ scope.launch { context.read(seen) } }) else null,
                )
                Split(58.dp)
            }
        }
        if (all.isNotEmpty()) BottomBar { Secondary(t(R.string.empty_trash) + " · " + sz(all.sumOf { it.size }), Modifier.fillMaxWidth(), R.drawable.ic_trash_2, ink.red, !pulse.checking && !pulse.restoring) { pulse.ask(Cleaning(all, false, null)) } }
    }
}

@Composable
fun PastJobPage(id: Long) {
    val pulse = LocalPulse.current
    val job = remember(pulse.historyVersion) { pulse.history.jobs.firstOrNull { it.id == id } } ?: return
    // Sampah bisa dikosongkan dari Galeri atau oleh Android, jadi keadaannya dibaca dari disk.
    val there by produceState<Set<Int>?>(null, pulse.historyVersion) { value = withContext(Dispatchers.IO) { job.items.filter { !it.restored && it.trashed?.let(PhoneDisk::stat) != null }.mapTo(HashSet()) { it.n } } }
    val listed = remember(job) { job.items.filter { !it.folder }.ifEmpty { job.items }.sortedByDescending { it.size } }
    // Yang gagal satu per satu ditulis di barisnya, yang gagal sekaligus di atas daftarnya.
    var problem by remember { mutableStateOf<Pair<Item?, Restored>?>(null) }
    fun answer(item: Item?) = { _: Int, why: Restored? -> problem = why?.let { item to it } }
    val roots = pulse.volumes.map { it.root }
    Column(Modifier.fillMaxSize()) {
        TitleBar(name(job), back = true)
        val list = rememberLazyListState()
        LaunchedEffect(problem) { if (problem != null && problem?.first == null) list.animateScrollToItem(0) }
        LazyColumn(Modifier.weight(1f).bar(list), list, PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            item {
                Column(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(6.dp)) {
                    if (job.removed > 0) Text(sz(job.removed), style = MaterialTheme.typography.headlineMedium)
                    Muted(state(job, there != null && there.orEmpty().isEmpty() && job.mode == Mode.TRASH && roots.any { job.items.firstOrNull()?.path?.startsWith("$it/") == true }) + " · " + day(job.time) + ", " + clock(job.time))
                    restoreProblem(problem?.takeIf { it.first == null }?.second)?.let { Muted(it, color = ink.warn) }
                }
            }
            // Folder kosong hanya disebut bila memang itu yang dihapus.
            items(listed, { it.n }) { item ->
                val failed = restoreProblem(problem?.takeIf { it.first === item }?.second)
                Line(
                    item.name, file = !item.folder, inset = 0.dp, answer = failed != null, leading = {
                        val kept = item.trashed.takeIf { item.n in there.orEmpty() }?.let { FileRec(Folder(it.substringBeforeLast('/'), null), it.substringAfterLast('/'), item.size, item.modified) }
                        // Yang masih di Sampah dikenali dari gambarnya, bukan dari nama dari kamera.
                        if (kept?.visual == true) Thumb(kept, null, Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)), 22.dp)
                        else Box(Modifier.size(44.dp), Alignment.Center) { Glyph(if (item.folder) R.drawable.ic_folder else iconOf(io.github.nyaw216.diskpulse.core.kindOf(item.name)), size = 26.dp) }
                    },
                    sub = failed ?: (if (item.folder) "" else sz(item.size) + " · ") + when {
                        item.restored -> t(R.string.was_restored)
                        item.outcome != null && item.outcome != Outcome.DONE -> outcomeText(item.outcome!!)
                        else -> shortPath(item.path.substringBeforeLast('/'), pulse.volumes)
                    },
                    subColor = if (item.restored) ink.greenText else if (failed != null) ink.warn else ink.muted,
                    trailing = if (item.n in there.orEmpty()) ({ IconTap(R.drawable.ic_undo_2, t(R.string.restore_x, item.name), enabled = !pulse.restoring) { pulse.restore(job, listOf(item), answer(item)) } }) else null,
                )
                Split(58.dp)
            }
        }
        if (there.orEmpty().size > 1) BottomBar { Secondary(t(R.string.restore_all), Modifier.fillMaxWidth(), R.drawable.ic_undo_2, enabled = !pulse.restoring) { pulse.restore(job, job.items.filter { it.n in there.orEmpty() }, answer(null)) } }
    }
}
