package io.github.nyaw216.diskpulse

import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Angka langkah: kuning dengan tulisan gelap, supaya langsung terlihat di kedua tema. */
@Composable
fun Step(n: Int, modifier: Modifier = Modifier) = Box(modifier.size(28.dp).background(ink.step, CircleShape), Alignment.Center) { Text("$n", color = ink.onStep, style = MaterialTheme.typography.titleSmall) }

/** Layar pendek: gambar dan langkahnya dirapatkan supaya terlihat sekaligus. */
@Composable private fun isShort() = LocalConfiguration.current.screenHeightDp < 700

/** Gambar panduan dari komponen asli aplikasi, tetapi tidak bisa ditekan dan tidak dibacakan. */
@Composable
fun Picture(press: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxWidth().widthIn(max = 520.dp).background(ink.canvas, RoundedCornerShape(18.dp)).border(1.dp, ink.line, RoundedCornerShape(18.dp)).clearAndSetSemantics {}) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides if (isShort()) Density(density.density * .78f, density.fontScale) else density) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Text(t(R.string.example), color = ink.muted, style = MaterialTheme.typography.labelMedium)
            content()
        }
    }
    Box(Modifier.matchParentSize().pointerInput(press) { detectTapGestures { press?.invoke() } })
}

@Composable
fun Marked(n: Int, modifier: Modifier = Modifier, at: Alignment = Alignment.TopStart, content: @Composable BoxScope.() -> Unit) = Box(modifier) {
    content()
    val x = if (at == Alignment.TopEnd || at == Alignment.CenterEnd) 9.dp else (-9).dp
    Step(n, Modifier.align(at).offset(x, (-9).dp))
}

/** Tombol yang jangan ditekan. */
@Composable
fun Crossed(text: String, modifier: Modifier = Modifier) = Box(modifier) {
    Secondary(text, Modifier.fillMaxWidth().alpha(.5f)) {}
    Box(Modifier.offset((-9).dp, (-9).dp).size(28.dp).background(ink.red, CircleShape), Alignment.Center) { Glyph(R.drawable.ic_x, ink.onRed, 18.dp) }
}

@Composable
private fun Steps(vararg steps: String) = Column(verticalArrangement = Arrangement.spacedBy(if (isShort()) 8.dp else 12.dp)) {
    steps.forEachIndexed { n, text ->
        Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp)) {
            Step(n + 1)
            Text(text, Modifier.weight(1f).padding(top = 3.dp), style = if (isShort()) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun topicName(topic: Topic) = t(when (topic) {
    Topic.CLEAN -> R.string.tab_clean
    Topic.CACHE -> R.string.one_by_one
    Topic.SPEED -> R.string.tab_speed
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
    var picked by rememberSaveable { mutableStateOf(start ?: topics[0]) }
    // Begitu izinnya menyala, langkahnya tidak ditawarkan lagi. Halaman yang khusus untuk itu tertutup sendiri.
    val topic = picked.takeIf { it in topics || start == Topic.USAGE } ?: topics[0]
    Column(Modifier.fillMaxSize()) {
        // Yang datang untuk menyalakan izinnya hanya butuh langkahnya.
        TitleBar(t(if (start == Topic.USAGE) R.string.usage_access else R.string.guide), back = true)
        if (start != Topic.USAGE) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) { for (it in topics) Chip(topicName(it), null, it == topic, follow = true) { picked = it } }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp), Arrangement.spacedBy(20.dp)) {
            TopicHelp(topic)
        }
        if (topic == Topic.USAGE) UsageStart()
    }
}

@Composable
private fun TopicHelp(topic: Topic) = when (topic) {
    Topic.CLEAN -> CleanHelp()
    Topic.DISK -> DiskHelp()
    Topic.FILES -> FilesHelp()
    Topic.APPS -> AppsHelp()
    Topic.SPEED -> SpeedHelp()
    Topic.CACHE -> CacheHelp()
    Topic.USAGE -> UsageHelp()
    Topic.HISTORY -> HistoryHelp()
}

private fun topicIcon(topic: Topic) = when (topic) {
    Topic.CLEAN -> Tab.CLEAN.icon
    Topic.DISK -> Tab.DISK.icon
    Topic.FILES -> Tab.FILES.icon
    Topic.SPEED -> Tab.SPEED.icon
    else -> R.drawable.ic_circle_help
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

@Composable
private fun CacheHelp() {
    val context = LocalContext.current
    val pressing = remember { context.pressing(Errand.CACHE) }
    RoundsHelp(Errand.CACHE)
    Steps(t(R.string.help_cache_1), t(R.string.help_cache_2, pressing), t(R.string.help_cache_3))
}

@Composable
private fun SpeedHelp() {
    val context = LocalContext.current
    val buttons = remember { context.buttonsOf(Errand.STOP) }
    Picture {
        Marked(1) {
            Sheet {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    CheckMark(true)
                    Tile(R.drawable.ic_app_window)
                    Words(t(R.string.example_app), many(R.plurals.busy_hours, 3), null)
                }
            }
        }
        Marked(2) { Primary(t(R.string.stop_apps, many(R.plurals.apps, 1)), Modifier.fillMaxWidth()) {} }
        if (Build.VERSION.SDK_INT >= 34) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Marked(3, Modifier.weight(1.4f)) { Secondary(buttons[0], Modifier.fillMaxWidth()) {} }
            Secondary(buttons[1], Modifier.weight(1f)) {}
        }
    }
    if (Build.VERSION.SDK_INT >= 34) {
        Steps(t(R.string.help_speed_1), t(R.string.help_speed_2), t(R.string.help_speed_3, buttons[0], buttons[1]))
        Muted(t(R.string.stop_effect))
    } else Steps(t(R.string.help_speed_1), t(R.string.help_speed_2))
}

@Composable
private fun DiskHelp() {
    val (mine, system) = ink.of(Zone.MINE) to ink.of(Zone.SYSTEM)
    Picture {
        Whole(listOf(24L to mine, 14L to system), 38, 64)
        Marked(1) { Sheet { BarRow(t(R.string.folder_camera), 24_000_000_000, 1f, mine, { ZoneTile(R.drawable.ic_camera, mine) }) { Glyph(R.drawable.ic_chevron_right, size = 20.dp) } } }
        Marked(2) {
            Sheet {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    CheckMark(true, ink.red, ink.onRed)
                    ZoneTile(R.drawable.ic_folder, mine)
                    Words(t(R.string.example_folder), null, sz(8_400_000_000))
                }
            }
        }
        Marked(3) { Sheet { BarRow(t(R.string.zone_system), 14_000_000_000, null, system, { ZoneTile(R.drawable.ic_smartphone, system) }) { Glyph(R.drawable.ic_lock, size = 20.dp) } } }
    }
    Steps(t(R.string.help_disk_1), t(R.string.help_disk_2), t(R.string.help_disk_3))
}

@Composable
private fun FilesHelp() {
    Picture {
        Marked(1) { Sheet { Line(t(R.string.files_twins), size = sz(980_000_000), leading = { Tile(R.drawable.ic_copy) }, trailing = { Glyph(R.drawable.ic_chevron_right, size = 20.dp, modifier = Modifier.padding(end = 8.dp)) }) } }
        Marked(2, Modifier.padding(top = 4.dp)) {
            // Tandanya di sisi yang dituju, sama seperti di mode geser.
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Glyph(R.drawable.ic_arrow_left, ink.red, 20.dp)
                Text(t(R.string.delete), color = ink.red, style = MaterialTheme.typography.titleSmall)
                Box(Modifier.weight(1f).height(76.dp).background(ink.raised, RoundedCornerShape(12.dp)), Alignment.Center) { Glyph(R.drawable.ic_file_image, size = 30.dp) }
                Text(t(R.string.keep), color = ink.greenText, style = MaterialTheme.typography.titleSmall)
                Glyph(R.drawable.ic_arrow_left, ink.greenText, 20.dp, modifier = Modifier.rotate(180f))
            }
        }
        Marked(3, Modifier.padding(top = 4.dp)) {
            Row(Modifier.fillMaxWidth().background(ink.sheet, RoundedCornerShape(14.dp)).border(1.dp, ink.line, RoundedCornerShape(14.dp)).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                PickCount(many(R.plurals.files, 12), t(R.string.size_picked, sz(1_400_000_000)))
                Primary(t(R.string.delete_dots), red = true) {}
            }
        }
    }
    Steps(t(R.string.help_files_1), t(R.string.help_files_2), t(R.string.help_files_3))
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
    val pulse = LocalPulse.current
    val context = LocalContext.current
    val locked = pulse.usageLocked
    Text(t(R.string.usage_why), color = ink.muted, style = MaterialTheme.typography.bodyLarge)
    Picture {
        Marked(1) {
            Sheet {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.ic_mark), null, Modifier.size(36.dp))
                    Text(t(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(true, null, colors = SwitchDefaults.colors(checkedThumbColor = ink.onGreen, checkedTrackColor = ink.green))
                }
            }
        }
        if (locked) Marked(2, Modifier.align(Alignment.End)) { Sheet(Modifier.widthIn(max = 260.dp)) { Row(Modifier.padding(14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Glyph(R.drawable.ic_ellipsis_vertical, ink.text); Text(remember { context.allowRestricted() }, style = MaterialTheme.typography.bodyLarge) } } }
    }
    Steps(*(if (locked) 0..2 else 2..2).map { context.unlockStep(it) }.toTypedArray())
    if (locked) Muted(t(R.string.unlock_why))
}

/** Selalu terlihat, juga bila langkahnya harus digulir di huruf besar. */
@Composable
private fun UsageStart() = BottomBar {
    val pulse = LocalPulse.current
    val activity = LocalActivity.current as MainActivity
    if (pulse.stillLocked && !pulse.usageAllowed) Muted(t(R.string.still_locked), Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = ink.warn)
    Primary(t(R.string.rounds_start), Modifier.fillMaxWidth()) { if (pulse.usageLocked) activity.unlockUsage() else activity.askUsage() }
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

/** Layar pertama: apa gunanya dan janjinya, lalu panduan singkat, lalu izin dengan alasannya. */
@Composable
fun Welcome() {
    val pulse = LocalPulse.current
    val context = LocalContext.current
    val activity = LocalActivity.current
    var asking by rememberSaveable { mutableStateOf(false) }
    var touring by rememberSaveable { mutableStateOf(false) }
    val english = LocalLanguage.current.language == "en"
    val grant: () -> Unit = { pulse.start(); (activity as MainActivity).askFiles() }
    if (touring) return Tour(back = { touring = false }) { pulse.guide(); touring = false; if (pulse.filesAllowed) pulse.start() else asking = true }
    BackHandler(asking) { asking = false }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.End) { Quiet(if (english) "Bahasa Indonesia" else "English", color = ink.muted) { setLanguage(activity, pulse.prefs, if (english) "in" else "en") } }
        val scroll = rememberScrollState()
        Column(Modifier.weight(1f).widthIn(max = 560.dp).fades(scroll, ink.canvas).verticalScroll(scroll).padding(horizontal = 24.dp), Arrangement.spacedBy(20.dp)) {
            // Di layar pendek, gambar izinnya lebih penting daripada logo.
            if (!asking || !isShort()) Image(painterResource(R.drawable.ic_mark), null, Modifier.padding(top = 24.dp).size(72.dp))
            Text(t(if (asking) R.string.welcome_ask_title else R.string.welcome_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            if (asking) {
                Text(t(R.string.welcome_ask_why), style = MaterialTheme.typography.bodyLarge)
                val ask = t(R.string.welcome_ask_text)
                val switch = android(R.string.android_all_files)
                // Gambarnya tidak dibacakan, jadi nama tombolnya disebut di sini.
                Text(ask, Modifier.semantics { contentDescription = "$ask $switch" }, color = ink.muted, style = MaterialTheme.typography.bodyLarge)
                Picture(grant) {
                    Sheet {
                        Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                            Text(switch, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Switch(true, null, colors = SwitchDefaults.colors(checkedThumbColor = ink.onGreen, checkedTrackColor = ink.green))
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
            } else Primary(t(R.string.start), Modifier.fillMaxWidth()) { touring = true }
        }
    }
}

/** Panduan singkat yang tampil sekali, dengan gambar yang sama seperti di Panduan. Bisa dilewati kapan saja. */
@Composable
fun Tour(back: (() -> Unit)? = null, done: () -> Unit) {
    val pages = listOf(Topic.CLEAN to R.string.tour_clean, Topic.DISK to R.string.tour_disk, Topic.FILES to R.string.tour_files, Topic.SPEED to R.string.tour_speed)
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val at = pager.currentPage
    fun turn(to: Int) { scope.launch { pager.animateScrollToPage(to) } }
    BackHandler(at > 0 || back != null) { if (at > 0) turn(at - 1) else back?.invoke() }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            val says = t(R.string.n_of_m, count(at + 1), count(pages.size))
            Row(Modifier.semantics { contentDescription = says; liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp)) { for (n in pages.indices) Box(Modifier.size(width = if (n == at) 22.dp else 8.dp, height = 8.dp).background(if (n == at) ink.green else ink.line, CircleShape)) }
            // Di halaman terakhir tidak ada lagi yang dilewati.
            if (at < pages.lastIndex) Quiet(t(R.string.skip), color = ink.text, onClick = done) else Spacer(Modifier.height(48.dp))
        }
        HorizontalPager(pager, Modifier.weight(1f), verticalAlignment = Alignment.Top, beyondViewportPageCount = 1) { n ->
            val (topic, purpose) = pages[n]
            val scroll = rememberScrollState()
            Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 560.dp).fades(scroll, ink.canvas).verticalScroll(scroll).padding(start = 20.dp, end = 20.dp, bottom = if (isShort()) 4.dp else 16.dp), Arrangement.spacedBy(if (isShort()) 12.dp else 18.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(52.dp).background(ink.raised, RoundedCornerShape(14.dp)), Alignment.Center) { Glyph(topicIcon(topic), ink.greenText, 28.dp) }
                        Column {
                            Text(topicName(topic), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                            Text(t(purpose), color = ink.muted, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    TopicHelp(topic)
                }
            }
        }
        Primary(t(if (at < pages.lastIndex) R.string.next else R.string.tour_done), Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) { if (at < pages.lastIndex) turn(at + 1) else done() }
    }
}
