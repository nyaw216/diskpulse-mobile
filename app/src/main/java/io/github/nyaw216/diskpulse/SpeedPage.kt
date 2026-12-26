package io.github.nyaw216.diskpulse

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.nyaw216.diskpulse.core.Slow
import io.github.nyaw216.diskpulse.core.slowCause
import java.text.NumberFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Kinerja HP: apa yang memperlambatnya sekarang, dan aplikasi yang bisa dihentikan dari sini. Penyimpanan baru disebut bila memang hampir habis. */
@Composable
fun SpeedPage() {
    val pulse = LocalPulse.current
    val context = LocalContext.current
    var now by remember { mutableStateOf(condition(context)) }
    var memory by remember { mutableStateOf(memory(context)) }
    // Centang yang diubah pengguna. Yang belum disentuh mengikuti sarannya.
    val chosen = remember { mutableStateMapOf<String, Boolean>() }
    var visit by remember { mutableIntStateOf(0) }
    /** Catatannya milik Android dan bisa ditolak di sebagian HP. Tanpa daftarnya, "tidak ada yang membebani" bukan kabar yang benar. */
    var unread by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { visit++; onPauseOrDispose { } }
    LaunchedEffect(visit, pulse.apps, pulse.eased, pulse.rounds) {
        // Selama antreannya berjalan, layar ini hanya terlihat sekejap di sela dua halaman.
        val apps = pulse.apps ?: return@LaunchedEffect
        if (pulse.rounds != null) return@LaunchedEffect
        now = condition(context)
        memory = memory(context)
        val halted = pulse.halted.toMap()
        val read = if (pulse.usageAllowed) withContext(Dispatchers.IO) { try { busyApps(context, apps, halted) } catch (_: RuntimeException) { null } } else emptyList()
        unread = read == null
        pulse.busy = read.orEmpty()
    }
    // Hasilnya hanya untuk saat itu.
    LifecycleStartEffect(Unit) { onStopOrDispose { pulse.eased = null } }
    val again = { pulse.eased = null; pulse.loadApps() }

    val busy = pulse.busy
    val (working, recent) = busy.orEmpty().partition { it.load != null }
    fun advised(it: Busy) = it.load != null && it.keep == null && !it.app.system
    fun on(it: Busy) = chosen[it.app.pkg] ?: advised(it)
    val picked = busy.orEmpty().filter(::on)
    val volume = pulse.volumes.firstOrNull { it.primary }
    val cause = slowCause(now.thermal, working.count(::advised), now.saver, now.uptimeDays, volume?.free ?: 0, volume?.total ?: 0)

    val head: @Composable () -> Unit = { Verdict(cause, working.count(::advised), working.isEmpty(), pulse.usageAllowed && !unread, now, memory) }
    val action: (@Composable () -> Unit)? = if (picked.isEmpty()) null else ({
        Primary(if (pulse.easing) t(R.string.stopping) else t(R.string.stop_apps, many(R.plurals.apps, picked.size)), Modifier.fillMaxWidth(), enabled = !pulse.easing) { pulse.eased = null; pulse.stopApps(picked) }
    })
    val list: LazyListScope.() -> Unit = {
        @Composable fun rows(some: List<Busy>) = Sheet { some.forEach { key(it.app.pkg) { AppPick(it.app, on(it), reason(it), last = it === some.last(), inset = 12.dp) { on -> chosen[it.app.pkg] = on } } } }
        if (!pulse.usageAllowed) item { UsageAsk(t(R.string.speed_usage)) }
        if (working.isNotEmpty()) item { Heading(t(R.string.speed_working), Modifier.padding(start = 4.dp, top = 8.dp)); rows(working) }
        if (recent.isNotEmpty()) item { Heading(t(R.string.speed_recent), Modifier.padding(start = 4.dp, top = 8.dp)); rows(recent) }
        if (pulse.usageAllowed) item { WhyNotMore() }
    }
    val padding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
    val scroll = rememberLazyListState()
    LaunchedEffect(pulse.eased) { if (pulse.eased != null) scroll.animateScrollToItem(0) } // Hasilnya di paling atas.
    Column(Modifier.fillMaxSize()) {
        TitleBar(t(R.string.tab_speed), help = Topic.SPEED) { Again(pulse.counting, again) }
        if (busy == null) return@Column Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Muted(t(R.string.checking))
            LinearProgressIndicator(Modifier.fillMaxWidth(), ink.green, ink.raised)
        }
        val wide = LocalConfiguration.current.screenWidthDp >= 840
        Fresh({ pulse.counting }, again, Modifier.weight(1f)) {
            if (wide) Row {
                Column(Modifier.weight(.45f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp)) { head(); action?.invoke() }
                LazyColumn(Modifier.weight(.55f).fillMaxHeight().bar(scroll), scroll, padding, content = list)
            } else LazyColumn(Modifier.fillMaxSize().bar(scroll), scroll, padding) { item { head() }; list() }
        }
        if (!wide) action?.let { BottomBar { it() } }
    }
}

/** Satu penyebab yang paling terasa, lalu keadaan HP sekarang dalam empat angka. */
@Composable
private fun Verdict(cause: Slow, busy: Int, calm: Boolean, known: Boolean, now: Condition, memory: Memory) = Sheet {
    val pulse = LocalPulse.current
    val context = LocalContext.current
    val eased = pulse.eased
    Column(Modifier.fillMaxWidth().padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(12.dp)) {
        // Tanpa melihat aplikasinya, "baik-baik saja" hanya tebakan.
        val good = eased != null || cause == Slow.FINE && known
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).background(ink.raised, RoundedCornerShape(14.dp)), Alignment.Center) {
                Glyph(if (good) R.drawable.ic_circle_check else when (cause) {
                    Slow.HOT -> R.drawable.ic_thermometer
                    Slow.BUSY -> R.drawable.ic_layout_grid
                    Slow.SAVER -> R.drawable.ic_battery_low
                    Slow.FULL -> R.drawable.ic_hard_drive
                    Slow.FINE -> R.drawable.ic_layout_grid
                    Slow.UPTIME -> R.drawable.ic_power
                }, if (good) ink.greenText else if (cause == Slow.FINE) ink.text else ink.warn, 26.dp)
            }
            Text(if (eased != null) many(R.plurals.stopped_apps, eased.done) else when (cause) {
                Slow.HOT -> t(R.string.slow_hot)
                Slow.BUSY -> many(R.plurals.slow_busy, busy)
                Slow.SAVER -> t(R.string.slow_saver)
                Slow.FULL -> t(R.string.slow_full)
                Slow.UPTIME -> t(R.string.slow_uptime)
                Slow.FINE -> t(if (known) R.string.slow_fine else R.string.slow_unseen)
            }, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        }
        if (eased != null) {
            // Hanya disebut bila memang terukur bertambah.
            val freed = eased.after - eased.before
            if (freed >= 50_000_000) Text(t(R.string.ram_freed, if (freed >= GIB) ram(freed) + " GB" else count((freed / 1_048_576).toInt()) + " MB"), color = ink.greenText, style = MaterialTheme.typography.bodyLarge)
        } else when (cause) {
            Slow.HOT -> Muted(t(R.string.slow_hot_text))
            Slow.SAVER -> { Muted(t(R.string.slow_saver_text)); Secondary(t(R.string.open_settings)) { context.openBatterySaver() } }
            Slow.FULL -> { Muted(t(R.string.slow_full_text)); Secondary(t(R.string.tab_clean), icon = R.drawable.ic_sparkles) { pulse.show(Tab.CLEAN) } }
            Slow.UPTIME -> Muted(t(R.string.slow_uptime_text))
            Slow.FINE -> if (known && calm) Muted(t(R.string.slow_fine_text))
            Slow.BUSY -> Unit
        }
    }
    Split(0.dp)
    FlowRow(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(12.dp), maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.6f) 1 else 2) {
        Stat(t(R.string.stat_ram), t(R.string.ram_of, ram(memory.total - memory.free), ram(memory.total)), memory.low, Modifier.weight(1f))
        Stat(t(R.string.stat_heat), t(if (now.thermal >= 2) R.string.sign_hot else if (now.thermal == 1) R.string.sign_warm else R.string.sign_normal), now.thermal >= 2, Modifier.weight(1f))
        Stat(t(R.string.stat_saver), t(if (now.saver) R.string.on else R.string.off), now.saver, Modifier.weight(1f))
        Stat(t(R.string.stat_since), ago(System.currentTimeMillis() - SystemClock.elapsedRealtime()).replaceFirstChar(Char::uppercase), now.uptimeDays > 14, Modifier.weight(1f))
    }
}

private const val GIB = 1_073_741_824L

/** RAM dihitung per 1.024 seperti yang tertulis di dusnya: 12 GB, bukan 12,9. */
@Composable
private fun ram(bytes: Long): String = NumberFormat.getInstance(LocalLanguage.current).apply { maximumFractionDigits = 1 }.format(bytes / GIB.toDouble())

@Composable
private fun Stat(label: String, value: String, bad: Boolean, modifier: Modifier) = Column(modifier.semantics(mergeDescendants = true) {}) {
    Muted(label)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (bad) Glyph(R.drawable.ic_circle_alert, ink.warn, 18.dp)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

/** Mengapa sebuah aplikasi ada di sini, atau apa yang hilang bila dihentikan. */
@Composable
private fun reason(busy: Busy): String {
    val load = busy.load
    val minutes = ((load?.service ?: 0) / 60_000).toInt()
    return when {
        busy.keep != null -> t(busy.keep.why)
        load == null -> t(R.string.opened, ago(busy.app.lastOpened ?: 0)).replaceFirstChar(Char::uppercase)
        minutes >= 60 -> many(R.plurals.busy_hours, minutes / 60)
        load.running -> t(R.string.busy_now)
        minutes >= 10 -> many(R.plurals.busy_minutes, minutes)
        else -> t(R.string.busy_data, sz(load.data))
    }
}

/** Untuk yang mencari pembersih RAM: mengapa daftarnya pendek. */
@Composable
private fun WhyNotMore() {
    var open by rememberSaveable { mutableStateOf(false) }
    val reveal = rememberReveal()
    Sheet(Modifier.padding(top = 16.dp)) {
        Line(t(R.string.why_not_more), leading = { Tile(R.drawable.ic_snowflake) }, trailing = { Glyph(if (open) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down, size = 20.dp, modifier = Modifier.padding(end = 12.dp)) }) { open = !open; if (open) reveal.soon() }
        if (open) Muted(t(R.string.why_not_more_text), Modifier.bringIntoViewRequester(reveal.into).padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
    }
}
