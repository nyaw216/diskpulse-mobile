package io.github.nyaw216.diskpulse

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

enum class AppSort(val label: Int) { BIGGEST(R.string.sort_biggest), UNUSED(R.string.sort_unused), NAME(R.string.sort_name) }

private const val RARE = 90 * DAY

/** Terpasang lebih dari 90 hari, punya ikon untuk dibuka, dan selama itu tidak tercatat dibuka. */
fun AppInfo.rare(now: Long = System.currentTimeMillis()) = !system && launchable && now - installed > RARE && now - (lastOpened ?: 0) > RARE

@Composable
fun AppsPage() {
    val pulse = LocalPulse.current
    val context = LocalContext.current
    var sort by rememberSaveable { mutableStateOf(AppSort.BIGGEST) }
    var rare by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val usage = pulse.usageAllowed
    val mine = pulse.apps?.filter { !it.system && it.pkg != context.packageName }
    // Yang bawaan HP tidak bisa di-uninstall, jadi baru muncul saat dicari.
    val listed = if (query.isBlank()) mine else pulse.apps?.filter { it.launchable && it.pkg != context.packageName }
    Column(Modifier.fillMaxSize()) {
        TitleBar(t(R.string.tab_apps), help = Topic.APPS)
        if (mine == null || listed == null) return@Column Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Muted(t(R.string.checking))
            LinearProgressIndicator(Modifier.fillMaxWidth(), ink.green, ink.raised)
        }
        val shown = listed.filter { (!rare || it.rare()) && it.label.contains(query.trim(), ignoreCase = true) }.sortedWith(
            when (if (usage) sort else AppSort.NAME) {
                AppSort.BIGGEST -> compareByDescending { it.size?.total ?: 0 }
                AppSort.UNUSED -> compareBy({ it.lastOpened ?: 0 }, { it.label.lowercase() })
                AppSort.NAME -> compareBy { it.label.lowercase() }
            },
        )
        LazyVerticalGrid(GridCells.Adaptive(360.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (!usage) item(span = { GridItemSpan(maxLineSpan) }) {
                Sheet(Modifier.padding(bottom = 8.dp)) {
                    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                        Text(t(R.string.need_usage_title), style = MaterialTheme.typography.titleMedium)
                        Muted(t(R.string.need_usage_text))
                        Secondary(t(R.string.show_how)) { pulse.nav.open(Over.Help(Topic.USAGE)) }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text(t(R.string.search_apps)) }, leadingIcon = { Glyph(R.drawable.ic_search) }, singleLine = true, shape = MaterialTheme.shapes.medium,
                        trailingIcon = if (query.isEmpty()) null else ({ IconTap(R.drawable.ic_x, t(R.string.clear_search)) { query = "" } }))
                    if (usage) FlowRow(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                        SortMenu(AppSort.entries.map { it.label }, sort.ordinal) { sort = AppSort.entries[it] }
                        val unused = mine.count { it.rare() }
                        if (unused > 0 || rare) Toggle(t(R.string.rarely_opened), count(unused), rare) { rare = it }
                    }
                }
            }
            if (shown.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { if (query.isBlank()) Blank(R.drawable.ic_circle_check, t(if (rare) R.string.no_rare_apps else R.string.no_apps), tint = ink.greenText) else Blank(R.drawable.ic_search, t(R.string.nothing_found, query)) }
            items(shown, { it.pkg }) { AppRow(it) }
        }
    }
}

@Composable
private fun AppRow(app: AppInfo) {
    val context = LocalContext.current
    val usage = LocalPulse.current.usageAllowed
    var open by rememberSaveable(app.pkg) { mutableStateOf(false) }
    val state = t(if (open) R.string.expanded else R.string.collapsed)
    Column {
        FlowRow(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.End, itemVerticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f, true).clickable(onClickLabel = t(R.string.details)) { open = !open }.semantics { stateDescription = state }.heightIn(min = 60.dp).padding(end = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                AppIcon(app.pkg, 44.dp)
                Column {
                    Text(app.label, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    val opened = if (!usage) t(R.string.installed_when, ago(app.installed)) else app.lastOpened?.let { t(R.string.opened, ago(it)) } ?: t(R.string.never_opened)
                    Muted(listOfNotNull(app.size?.let { sz(it.total) }, opened).joinToString(" · "))
                }
            }
            val says = t(if (app.system) R.string.app_info_x else R.string.uninstall_x, app.label)
            Secondary(t(if (app.system) R.string.app_info else R.string.uninstall), Modifier.semantics { contentDescription = says }) { if (app.system) context.openApp(app.pkg) else context.uninstall(app.pkg) }
        }
        AnimatedVisibility(open) {
            Column(Modifier.fillMaxWidth().padding(start = 56.dp, bottom = 10.dp)) {
                app.size?.let {
                    for ((label, bytes) in listOf(R.string.size_app to it.app, R.string.size_data to it.data - it.cache, R.string.size_cache to it.cache)) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Muted(t(label), Modifier.weight(1f))
                        Text(sz(bytes), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                FlowRow(Modifier.offset((-12).dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!app.system) Quiet(t(R.string.app_info)) { context.openApp(app.pkg) }
                    if (remember(app.pkg) { canArchive(context, app.pkg) }) Quiet(t(R.string.archive)) { archive(context, app.pkg) }
                }
                if (remember(app.pkg) { canArchive(context, app.pkg) }) Muted(t(R.string.archive_note))
            }
        }
        Split(56.dp)
    }
}

/** Aplikasinya dilepas, datanya tetap ada. Persetujuannya jendela milik Android. */
@SuppressLint("NewApi")
private fun archive(context: Context, pkg: String) {
    val answer = PendingIntent.getBroadcast(context, 2, Intent(context, ArchiveAnswer::class.java).putExtra(PKG, pkg), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    try { context.packageManager.packageInstaller.requestArchive(pkg, answer.intentSender) } catch (_: Exception) { context.openApp(pkg) }
}

private const val PKG = "pkg"

/** Android menjawab dulu dengan jendela persetujuannya. Penerima ini tidak bisa dipanggil aplikasi lain. */
@SuppressLint("NewApi")
class ArchiveAnswer : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION -> intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            else -> intent.getStringExtra(PKG)?.let(context::openApp)
        }
    }
}

/** Cache yang harus dibersihkan satu per satu, dengan kemajuannya. */
@Composable
fun AppCachePage() {
    val pulse = LocalPulse.current
    val context = LocalContext.current
    // Ukuran saat halaman dibuka, supaya barisnya tetap di tempat dan bisa ditandai selesai.
    val before = remember { mutableStateMapOf<String, Long>().apply { pulse.innerCaches().forEach { put(it.pkg, it.innerCache) } } }
    val rows = pulse.apps.orEmpty().filter { it.pkg in before }.sortedByDescending { before[it.pkg] }
    val freed = rows.sumOf { (before[it.pkg]!! - it.innerCache).coerceAtLeast(0) }
    fun done(app: AppInfo) = app.innerCache < before[app.pkg]!! / 2
    Column(Modifier.fillMaxSize()) {
        TitleBar(t(R.string.one_by_one), back = true)
        LazyVerticalGrid(GridCells.Adaptive(360.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
                    val n = rows.count { done(it) }
                    Text(if (n > 0) t(R.string.cache_progress, count(n), count(rows.size), sz(freed)) else sz(before.values.sum()), style = MaterialTheme.typography.headlineMedium)
                    Text(t(R.string.cache_how, android(R.string.android_storage), android(R.string.android_clear_cache)), style = MaterialTheme.typography.bodyLarge)
                }
            }
            items(rows, { it.pkg }) { app ->
                Column {
                    Line(app.label, sub = if (done(app)) t(R.string.cache_cleared, sz(before[app.pkg]!! - app.innerCache)) else null, subColor = ink.greenText, size = if (done(app)) null else sz(app.innerCache), leading = { AppIcon(app.pkg) },
                        trailing = { Glyph(if (done(app)) R.drawable.ic_circle_check else R.drawable.ic_external_link, if (done(app)) ink.greenText else ink.muted, 20.dp, modifier = Modifier.padding(end = 12.dp)) }, onClickLabel = t(R.string.app_info)) { context.openApp(app.pkg) }
                    Split(70.dp)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(12.dp)) { CacheSteps() } }
        }
    }
}
