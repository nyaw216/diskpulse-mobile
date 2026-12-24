package io.github.nyaw216.diskpulse

import android.Manifest
import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.nyaw216.diskpulse.core.Folder

private const val RELEASES = "https://github.com/nyaw216/diskpulse-mobile/releases/latest"

/** Bahasa langsung berganti; layar dibuat ulang dengan kata-kata yang baru. */
fun setLanguage(activity: Activity?, prefs: Prefs, to: String) {
    prefs.language = to
    activity?.recreate()
}

@Composable
private fun Part(title: String, content: @Composable () -> Unit) = Column { Heading(title, Modifier.padding(start = 4.dp)); content() }

@Composable
private fun Chips(content: @Composable () -> Unit) = FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) { content() }

@Composable
fun OptionsPage() {
    val pulse = LocalPulse.current
    val context = LocalContext.current
    val activity = LocalActivity.current
    val prefs = pulse.prefs
    var permanent by remember { mutableStateOf(prefs.permanent) }
    var reminder by remember { mutableStateOf(prefs.reminder && Reminder.allowed(context)) }
    val set = { on: Boolean -> reminder = on; prefs.reminder = on; Reminder.set(context.applicationContext, on) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> set(ok) }
    Column(Modifier.fillMaxSize()) {
        TitleBar(t(R.string.settings), back = true)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp), Arrangement.spacedBy(14.dp)) {
            Part(t(R.string.language)) {
                Chips {
                    val now = prefs.locale.language
                    Chip("Indonesia", null, now != "en") { if (now == "en") setLanguage(activity, prefs, "in") }
                    Chip("English", null, now == "en") { if (now != "en") setLanguage(activity, prefs, "en") }
                }
            }
            Part(t(R.string.theme)) {
                Chips {
                    for ((theme, label) in listOf(Theme.SYSTEM to R.string.theme_system, Theme.LIGHT to R.string.theme_light, Theme.DARK to R.string.theme_dark)) Chip(t(label), null, pulse.theme == theme) { prefs.theme = theme; pulse.theme = theme }
                }
            }
            Part(t(R.string.when_deleting)) {
                Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
                    Choice(!permanent, t(R.string.to_trash), t(R.string.to_trash_sub)) { permanent = false; prefs.permanent = false }
                    Choice(permanent, t(R.string.forever), t(R.string.forever_sub)) { permanent = true; prefs.permanent = true }
                }
            }
            Sheet {
                Line(t(R.string.locked_folders), sub = t(R.string.locked_folders_sub), leading = { Tile(R.drawable.ic_folder_lock) }, size = prefs.locked.size.takeIf { it > 0 }?.let { count(it) }, trailing = { Glyph(R.drawable.ic_chevron_right, size = 20.dp, modifier = Modifier.padding(end = 12.dp)) }) { pulse.nav.open(Over.Locks) }
                Split(70.dp)
                Row(Modifier.fillMaxWidth().toggleable(reminder, role = Role.Switch) { on -> if (on && !Reminder.allowed(context) && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else set(on) }.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Tile(R.drawable.ic_bell)
                    Column(Modifier.weight(1f)) {
                        Text(t(R.string.reminder), style = MaterialTheme.typography.bodyLarge)
                        Muted(t(R.string.reminder_sub))
                    }
                    Switch(reminder, null, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = ink.green, uncheckedThumbColor = ink.muted, uncheckedTrackColor = ink.raised, uncheckedBorderColor = ink.muted))
                }
            }
            Part(t(R.string.permissions)) {
                Sheet {
                    Allowed(R.drawable.ic_folder, t(R.string.files_access), pulse.filesAllowed) { context.askFiles() }
                    Split(70.dp)
                    Allowed(R.drawable.ic_layout_grid, t(R.string.usage_access), pulse.usageAllowed) { if (pulse.usageAllowed) context.askUsage() else pulse.nav.open(Over.Help(Topic.USAGE)) }
                }
            }
            Part(t(R.string.about)) {
                Sheet {
                    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
                    Line(t(R.string.check_update), sub = t(R.string.version, version), leading = { Tile(R.drawable.ic_download) }, trailing = { Glyph(R.drawable.ic_external_link, size = 20.dp, modifier = Modifier.padding(end = 12.dp)) }) { context.openPage(RELEASES) }
                    Split(70.dp)
                    Line(t(R.string.no_internet), sub = t(R.string.no_internet_sub), leading = { Tile(R.drawable.ic_shield_check) })
                    Split(70.dp)
                    Line(t(R.string.licenses), leading = { Tile(R.drawable.ic_scroll_text) }, trailing = { Glyph(R.drawable.ic_chevron_right, size = 20.dp, modifier = Modifier.padding(end = 12.dp)) }) { pulse.nav.open(Over.Licenses) }
                }
            }
        }
    }
}

@Composable
private fun Allowed(icon: Int, name: String, on: Boolean, open: () -> Unit) = Line(
    name, sub = t(if (on) R.string.allowed else R.string.not_allowed), subColor = if (on) ink.greenText else ink.warn, leading = { Tile(icon) }, trailing = { Glyph(R.drawable.ic_chevron_right, size = 20.dp, modifier = Modifier.padding(end = 12.dp)) }, onClick = open,
)

@Composable
fun LocksPage() {
    val pulse = LocalPulse.current
    var locked by remember { mutableStateOf(pulse.prefs.locked) }
    var at by remember { mutableStateOf<Folder?>(null) }
    val roots = pulse.volumes.map { it.root }
    val root = pulse.found?.library?.roots?.firstOrNull()
    val here = at
    if (here != null) {
        val up = { at = here.parent }
        BackHandler { up() }
        val folders = here.folders.filter { here.parent != null || it.name != "Android" }.sortedBy { it.name.lowercase() }
        Column(Modifier.fillMaxSize()) {
            TitleBarBack(if (here.parent == null) t(R.string.choose_folder) else here.name, { up() })
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp)) {
                if (folders.isEmpty()) item { Muted(t(R.string.no_subfolders), Modifier.padding(vertical = 24.dp)) }
                items(folders, { it.name }) { folder -> Line(folder.name, leading = { Tile(R.drawable.ic_folder) }, size = sz(folder.size), trailing = { Glyph(R.drawable.ic_chevron_right, size = 20.dp, modifier = Modifier.padding(end = 12.dp)) }) { at = folder }; Split(70.dp) }
            }
            if (here.parent != null) BottomBar { Primary(t(R.string.lock_this), Modifier.fillMaxWidth()) { pulse.lock(here.path, true); locked = pulse.prefs.locked; at = null } }
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        TitleBar(t(R.string.locked_folders), back = true)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp)) {
            if (locked.isEmpty()) item { Blank(R.drawable.ic_folder_lock, t(R.string.empty_locks), t(R.string.locked_folders_sub)) }
            items(locked.sorted(), { it }) { path -> Line(shortPath(path, roots), leading = { Tile(R.drawable.ic_folder_lock) }, trailing = { IconTap(R.drawable.ic_lock_open, t(R.string.unlock_x, path.substringAfterLast('/'))) { pulse.lock(path, false); locked = pulse.prefs.locked } }); Split(70.dp) }
        }
        if (root != null) BottomBar { Secondary(t(R.string.add_folder), Modifier.fillMaxWidth(), R.drawable.ic_plus) { at = root } }
    }
}

@Composable
fun LicensesPage() = Column(Modifier.fillMaxSize()) {
    val text = LocalContext.current.resources.let { words -> remember { words.openRawResource(R.raw.licenses).bufferedReader().use { it.readText() } } }
    TitleBar(t(R.string.licenses), back = true)
    Text(text, Modifier.verticalScroll(rememberScrollState()).padding(16.dp), ink.muted, style = MaterialTheme.typography.bodyMedium)
}
