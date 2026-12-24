package io.github.nyaw216.diskpulse

import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Angka langkah: kuning dengan tulisan gelap, supaya langsung terlihat di kedua tema. */
@Composable
fun Step(n: Int, modifier: Modifier = Modifier) = Box(modifier.size(28.dp).background(ink.step, CircleShape), Alignment.Center) { Text("$n", color = ink.onStep, style = MaterialTheme.typography.titleSmall) }

/** Gambar panduan dari komponen asli aplikasi, tetapi tidak bisa ditekan dan tidak dibacakan. */
@Composable
private fun Picture(press: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxWidth().widthIn(max = 520.dp).background(ink.canvas, RoundedCornerShape(18.dp)).border(1.dp, ink.line, RoundedCornerShape(18.dp)).clearAndSetSemantics {}) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Text(t(R.string.example), color = ink.muted, style = MaterialTheme.typography.labelMedium)
        content()
    }
    Box(Modifier.matchParentSize().pointerInput(press) { detectTapGestures { press?.invoke() } })
}

@Composable
private fun Marked(n: Int, modifier: Modifier = Modifier, at: Alignment = Alignment.TopStart, content: @Composable BoxScope.() -> Unit) = Box(modifier) {
    content()
    val x = if (at == Alignment.TopEnd || at == Alignment.CenterEnd) 9.dp else (-9).dp
    Step(n, Modifier.align(at).offset(x, (-9).dp))
}

@Composable
private fun Steps(vararg steps: String) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    steps.forEachIndexed { n, text ->
        Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp)) {
            Step(n + 1)
            Text(text, Modifier.weight(1f).padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun topicName(topic: Topic) = t(when (topic) {
    Topic.CLEAN -> R.string.tab_clean
    Topic.CACHE -> R.string.app_cache
    Topic.DISK -> R.string.tab_disk
    Topic.FILES -> R.string.tab_files
    Topic.APPS -> R.string.tab_apps
    Topic.USAGE -> R.string.usage_access
    Topic.HISTORY -> R.string.history
})

@Composable
fun HelpPage(start: Topic?) {
    val pulse = LocalPulse.current
    // Yang tidak berlaku di HP ini tidak ditampilkan.
    val topics = Topic.entries.filter { (it != Topic.USAGE || !pulse.usageAllowed) && (it != Topic.CACHE || pulse.usageAllowed) }
    var topic by rememberSaveable { mutableStateOf(start?.takeIf { it in topics } ?: topics[0]) }
    Column(Modifier.fillMaxSize()) {
        TitleBar(t(R.string.guide), back = true)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) { for (it in topics) Chip(topicName(it), null, it == topic, follow = true) { topic = it } }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp), Arrangement.spacedBy(20.dp)) {
            when (topic) {
                Topic.CLEAN -> CleanHelp()
                Topic.CACHE -> { Text(t(R.string.one_by_one), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge); CacheSteps() }
                Topic.DISK -> DiskHelp()
                Topic.FILES -> FilesHelp()
                Topic.APPS -> AppsHelp()
                Topic.USAGE -> UsageHelp()
                Topic.HISTORY -> HistoryHelp()
            }
        }
    }
}

@Composable
private fun CleanHelp() {
    Picture {
        // Angkanya di luar lembar, supaya tidak terpotong dan tidak menutupi centangnya.
        Box {
            Sheet(Modifier.padding(top = 9.dp)) {
                Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    CheckMark(true)
                    Line(t(R.string.clean_apk), size = sz(320_000_000), trailing = { Glyph(R.drawable.ic_chevron_down, size = 20.dp, modifier = Modifier.padding(end = 8.dp)) })
                }
            }
            Step(1, Modifier.offset(x = 15.dp, y = (-4).dp))
            Step(2, Modifier.offset(x = 62.dp, y = (-4).dp))
        }
        Marked(3) { Primary(t(R.string.clean_amount, sz(320_000_000)), Modifier.fillMaxWidth()) {} }
    }
    Steps(t(R.string.help_clean_1), t(R.string.help_clean_2), t(R.string.help_clean_3))
}

/** Dipakai di Panduan dan di atas daftar cache per aplikasi. Nama menunya berbeda tipis di tiap merek. */
@Composable
fun CacheSteps() {
    Picture {
        Marked(1) { Sheet { Line(t(R.string.example_app), size = sz(2_100_000_000), leading = { Tile(R.drawable.ic_app_window) }) } }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Marked(2, Modifier.weight(1f)) { Secondary(android(R.string.android_storage), Modifier.fillMaxWidth()) {} }
            Marked(3, Modifier.weight(1f)) { Secondary(android(R.string.android_clear_cache), Modifier.fillMaxWidth()) {} }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Glyph(R.drawable.ic_x, ink.red, 22.dp)
            Muted(t(R.string.not_clear_data, android(R.string.android_clear_data)), color = ink.red)
        }
    }
    Steps(t(R.string.help_cache_1), t(R.string.help_cache_2, android(R.string.android_storage)), t(R.string.help_cache_3, android(R.string.android_clear_cache), android(R.string.android_clear_data)))
}

@Composable
private fun DiskHelp() {
    @Composable fun box(zone: Zone, name: String, modifier: Modifier) = Box(modifier.clip(RoundedCornerShape(8.dp)).background(ink.of(zone).copy(alpha = .3f).compositeOver(ink.sheet)).border(1.dp, ink.of(zone), RoundedCornerShape(8.dp)).padding(8.dp)) { Text(name, style = MaterialTheme.typography.titleSmall) }
    Picture {
        Row(Modifier.fillMaxWidth().height(120.dp), Arrangement.spacedBy(3.dp)) {
            Marked(1, Modifier.weight(1.6f)) { box(Zone.MINE, "DCIM", Modifier.fillMaxSize()) }
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) { box(Zone.APP, t(R.string.zone_app), Modifier.weight(1.3f).fillMaxWidth()); box(Zone.SYSTEM, t(R.string.zone_system), Modifier.weight(1f).fillMaxWidth()) }
        }
        Sheet {
            Line(t(R.string.example_folder), size = sz(8_400_000_000), leading = { Tile(R.drawable.ic_folder) }, trailing = { Marked(2) { Box(Modifier.size(44.dp), Alignment.Center) { Glyph(R.drawable.ic_trash_2, ink.text) } } })
            Split(70.dp)
            Line(t(R.string.zone_system), size = sz(14_000_000_000), leading = { Tile(R.drawable.ic_smartphone) }, trailing = { Marked(3) { Box(Modifier.size(44.dp), Alignment.Center) { Glyph(R.drawable.ic_lock) } } })
        }
    }
    Steps(t(R.string.help_disk_1), t(R.string.help_disk_2), t(R.string.help_disk_3))
}

@Composable
private fun FilesHelp() {
    @Composable fun tile(color: Color, on: Boolean, modifier: Modifier) = Box(modifier.height(96.dp).clip(RoundedCornerShape(10.dp)).background(color).then(if (on) Modifier.border(3.dp, ink.red, RoundedCornerShape(10.dp)) else Modifier)) {
        Box(Modifier.padding(7.dp).size(34.dp).background(Color(0xB30E1114), RoundedCornerShape(10.dp)), Alignment.Center) { CheckMark(on, ink.red, ink.onRed, Color.White) }
    }
    Picture {
        Marked(3) { Secondary(t(R.string.auto_pick) + "  " + sz(980_000_000), icon = R.drawable.ic_list_checks, tint = ink.red) {} }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Marked(1, Modifier.weight(1f), Alignment.Center) { tile(ink.of(Zone.SYSTEM), false, Modifier.fillMaxWidth()) }
            Marked(2, Modifier.weight(1f)) { tile(ink.of(Zone.GAME), true, Modifier.fillMaxWidth()) }
        }
        Marked(4) { Primary(t(R.string.delete_dots), Modifier.fillMaxWidth(), red = true) {} }
    }
    Steps(t(R.string.help_files_1), t(R.string.help_files_2), t(R.string.help_files_3), t(R.string.help_files_4))
    Muted(t(R.string.help_files_5))
}

@Composable
private fun AppsHelp() {
    Picture {
        Marked(1) { Sheet { Line(t(R.string.example_app), sub = sz(2_100_000_000) + " · " + many(R.plurals.months_ago, 7), leading = { Tile(R.drawable.ic_app_window) }) } }
        Marked(2, Modifier.align(Alignment.End)) { Secondary(t(R.string.uninstall)) {} }
    }
    Steps(t(R.string.help_apps_1), t(R.string.help_apps_2))
}

@Composable
private fun UsageHelp() {
    val context = LocalContext.current
    val restricted = Build.VERSION.SDK_INT >= 33
    Text(t(R.string.need_usage_text), color = ink.muted, style = MaterialTheme.typography.bodyLarge)
    Picture {
        Marked(1) {
            Sheet {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.ic_mark), null, Modifier.size(36.dp))
                    Text(t(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(true, null, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = ink.green))
                }
            }
        }
        if (restricted) Marked(2, Modifier.align(Alignment.End)) { Sheet(Modifier.widthIn(max = 260.dp)) { Row(Modifier.padding(14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Glyph(R.drawable.ic_ellipsis_vertical, ink.text); Text(android(R.string.android_allow_restricted), style = MaterialTheme.typography.bodyLarge) } } }
    }
    if (restricted) Steps(t(R.string.help_usage_1), t(R.string.help_usage_2, android(R.string.android_allow_restricted)), t(R.string.help_usage_3)) else Steps(t(R.string.help_usage_plain))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Primary(t(R.string.open_usage), Modifier.fillMaxWidth()) { context.askUsage() }
        if (restricted) Secondary(t(R.string.open_app_info), Modifier.fillMaxWidth()) { context.openApp(context.packageName) }
    }
}

@Composable
private fun HistoryHelp() {
    Picture {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(t(R.string.app_name), style = MaterialTheme.typography.titleLarge)
            Marked(1) { Box(Modifier.size(44.dp), Alignment.Center) { Glyph(R.drawable.ic_ellipsis_vertical, ink.text) } }
        }
        Sheet { Line("VID_20260614.mp4", sub = "DCIM/Camera", size = sz(410_000_000), leading = { Tile(R.drawable.ic_file_video) }, trailing = { Marked(2) { Box(Modifier.size(44.dp), Alignment.Center) { Glyph(R.drawable.ic_undo_2, ink.text) } } }) }
    }
    Steps(t(R.string.help_history_1), t(R.string.help_history_2))
    Muted(t(R.string.help_history_note))
}

/** Layar pertama: apa gunanya dan janjinya, lalu izin dengan alasannya. */
@Composable
fun Welcome() {
    val pulse = LocalPulse.current
    val context = LocalContext.current
    val activity = LocalActivity.current
    var asking by rememberSaveable { mutableStateOf(false) }
    val english = LocalLanguage.current.language == "en"
    val grant: () -> Unit = { pulse.start(); context.askFiles() }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.End) { Quiet(if (english) "Bahasa Indonesia" else "English", color = ink.muted) { setLanguage(activity, pulse.prefs, if (english) "in" else "en") } }
        Column(Modifier.weight(1f).widthIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), Arrangement.spacedBy(20.dp)) {
            // Di layar pendek, gambar izinnya lebih penting daripada logo.
            if (!asking || LocalConfiguration.current.screenHeightDp >= 700) Image(painterResource(R.drawable.ic_mark), null, Modifier.padding(top = 24.dp).size(72.dp))
            Text(t(if (asking) R.string.welcome_ask_title else R.string.welcome_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            if (asking) {
                Text(t(R.string.welcome_ask_why), style = MaterialTheme.typography.bodyLarge)
                Text(t(R.string.welcome_ask_text), color = ink.muted, style = MaterialTheme.typography.bodyLarge)
                Picture(grant) {
                    Sheet {
                        Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                            Text(android(R.string.android_all_files), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Switch(true, null, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = ink.green))
                        }
                    }
                }
            } else for ((icon, text) in listOf(R.drawable.ic_shield_check to R.string.welcome_1, R.drawable.ic_undo_2 to R.string.welcome_2, R.drawable.ic_lock to R.string.welcome_3)) Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Tile(icon, ink.greenText)
                Text(t(text), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            }
        }
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), Arrangement.spacedBy(4.dp)) {
            if (asking) {
                Primary(t(R.string.open_permission), Modifier.fillMaxWidth(), onClick = grant)
                Quiet(t(R.string.later), Modifier.fillMaxWidth(), ink.text) { pulse.start() }
            } else Primary(t(R.string.start), Modifier.fillMaxWidth()) { if (pulse.filesAllowed) pulse.start() else asking = true }
        }
    }
}
