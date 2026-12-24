package io.github.nyaw216.diskpulse

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.nyaw216.diskpulse.core.Slow
import io.github.nyaw216.diskpulse.core.slowCause

/** Satu penyebab, satu tombol, dan jalan ke aplikasi yang macet. Tidak ada pembersih RAM: Android mengaturnya sendiri, dan memaksanya justru memperlambat. */
@Composable
fun SpeedPage() {
    val pulse = LocalPulse.current
    val context = LocalContext.current
    var now by remember { mutableStateOf(condition(context)) }
    LifecycleResumeEffect(Unit) { now = condition(context); pulse.volumesChanged(); onPauseOrDispose { } }
    val volume = pulse.volumes.firstOrNull { it.primary }
    val unused = pulse.apps.orEmpty().filter { it.rare() }
    val cause = slowCause(volume?.free ?: 0, volume?.total ?: 0, now.thermal, now.saver, now.uptimeDays, if (pulse.usageAllowed) unused.sumOf { it.size?.total ?: 0 } else 0)
    Column(Modifier.fillMaxSize()) {
        TitleBar(t(R.string.tab_speed))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(20.dp)) {
            Sheet {
                Column(Modifier.padding(20.dp), Arrangement.spacedBy(14.dp)) {
                    val fine = cause == Slow.FINE
                    Box(Modifier.size(56.dp).background(ink.raised, RoundedCornerShape(16.dp)), Alignment.Center) {
                        Glyph(when (cause) {
                            Slow.FULL -> R.drawable.ic_hard_drive
                            Slow.HOT -> R.drawable.ic_thermometer
                            Slow.SAVER -> R.drawable.ic_battery_low
                            Slow.UPTIME -> R.drawable.ic_power
                            Slow.UNUSED_APPS -> R.drawable.ic_layout_grid
                            Slow.FINE -> R.drawable.ic_circle_check
                        }, if (fine) ink.greenText else ink.warn, 30.dp)
                    }
                    Text(t(when (cause) {
                        Slow.FULL -> R.string.slow_full
                        Slow.HOT -> R.string.slow_hot
                        Slow.SAVER -> R.string.slow_saver
                        Slow.UPTIME -> R.string.slow_uptime
                        Slow.UNUSED_APPS -> R.string.slow_unused
                        Slow.FINE -> R.string.slow_fine
                    }), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                    if (!fine) Text(t(when (cause) {
                        Slow.FULL -> R.string.slow_full_text
                        Slow.HOT -> R.string.slow_hot_text
                        Slow.SAVER -> R.string.slow_saver_text
                        Slow.UPTIME -> R.string.slow_uptime_text
                        else -> R.string.slow_unused_text
                    }), Modifier.widthIn(max = 560.dp), ink.muted, style = MaterialTheme.typography.bodyLarge)
                    // Dibersihkan langsung dari sini. Hanya yang aman, dan tetap dikonfirmasi sekali.
                    val now = pulse.toClean(own = false)
                    val label = now.label()
                    val here = pulse.found?.volumes?.any { it.primary } == true && label.isNotEmpty()
                    val largest = pulse.found?.largest?.first
                    when (cause) {
                        Slow.FULL -> when {
                            here -> Primary(now.action(), Modifier.fillMaxWidth(), enabled = !pulse.settling) { pulse.ask(now) }
                            pulse.checking && pulse.found == null -> Primary(t(R.string.checking), Modifier.fillMaxWidth(), enabled = false) {}
                            largest != null -> Primary(t(R.string.see_largest), Modifier.fillMaxWidth()) { pulse.show(largest) }
                            else -> Primary(t(R.string.tab_clean), Modifier.fillMaxWidth()) { pulse.show(Tab.CLEAN) }
                        }
                        Slow.SAVER -> Primary(t(R.string.open_settings), Modifier.fillMaxWidth()) { context.openBatterySaver() }
                        Slow.UNUSED_APPS -> Primary(t(R.string.see_apps), Modifier.fillMaxWidth()) { pulse.show(Tab.APPS) }
                        Slow.HOT, Slow.UPTIME, Slow.FINE -> Unit
                    }
                    if (cause != Slow.FULL && here) Secondary(now.action(), Modifier.fillMaxWidth(), R.drawable.ic_sparkles, ink.greenText, enabled = !pulse.settling) { pulse.ask(now) }
                }
            }
            Column {
                val recent = remember(pulse.apps) { recentApps(context, pulse.apps.orEmpty()) }
                Heading(t(R.string.stuck), Modifier.padding(start = 4.dp))
                Sheet {
                    Muted(t(R.string.stuck_how, android(R.string.android_force_stop)), Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp))
                    for (app in recent) Line(app.label, leading = { AppIcon(app.pkg) }, trailing = { Glyph(R.drawable.ic_external_link, size = 20.dp, modifier = Modifier.padding(end = 12.dp)) }, onClickLabel = t(R.string.app_info)) { context.openApp(app.pkg) }
                    Line(t(R.string.stuck_list), leading = { Tile(R.drawable.ic_layout_grid) }, trailing = { Glyph(R.drawable.ic_external_link, size = 20.dp, modifier = Modifier.padding(end = 12.dp)) }) { context.openAppList() }
                    Split()
                    var why by rememberSaveable { mutableStateOf(false) }
                    val reveal = rememberReveal()
                    Line(t(R.string.no_ram), trailing = { Glyph(if (why) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down, size = 20.dp, modifier = Modifier.padding(end = 12.dp)) }) { why = !why; if (why) reveal.soon() }
                    if (why) Muted(t(R.string.no_ram_text) + if (Build.VERSION.SDK_INT >= 34) " " + t(R.string.no_ram_14) else "", Modifier.bringIntoViewRequester(reveal.into).padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
                }
            }
            Column {
                Heading(t(R.string.checked_things), Modifier.padding(start = 4.dp))
                Sheet {
                    Sign(R.drawable.ic_hard_drive, t(R.string.sign_storage), t(R.string.sign_free, sz(volume?.free ?: 0)), cause == Slow.FULL)
                    Split(64.dp)
                    Sign(R.drawable.ic_thermometer, t(R.string.sign_heat), t(if (now.thermal >= 2) R.string.sign_hot else if (now.thermal == 1) R.string.sign_warm else R.string.sign_normal), now.thermal >= 2)
                    Split(64.dp)
                    Sign(R.drawable.ic_battery_low, t(R.string.sign_saver), t(if (now.saver) R.string.on else R.string.off), now.saver)
                    Split(64.dp)
                    Sign(R.drawable.ic_power, t(R.string.sign_restart), if (now.uptimeDays == 0) t(R.string.today_title) else many(R.plurals.days_ago, now.uptimeDays), now.uptimeDays > 14)
                    if (pulse.usageAllowed && pulse.apps != null) {
                        Split(64.dp)
                        Sign(R.drawable.ic_layout_grid, t(R.string.rarely_opened), if (unused.isEmpty()) t(R.string.none) else many(R.plurals.apps, unused.size) + ", " + sz(unused.sumOf { it.size?.total ?: 0 }), unused.sumOf { it.size?.total ?: 0 } >= 1_000_000_000)
                    }
                }
            }
        }
    }
}

@Composable
private fun Sign(icon: Int, name: String, value: String, bad: Boolean) = Line(
    name, sub = value, subColor = if (bad) ink.warn else ink.muted, leading = { Tile(icon) }, trailing = { Glyph(if (bad) R.drawable.ic_circle_alert else R.drawable.ic_check, if (bad) ink.warn else ink.greenText, 22.dp, modifier = Modifier.padding(end = 12.dp)) },
)
