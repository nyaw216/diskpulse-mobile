package io.github.nyaw216.diskpulse

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Bundle
import android.view.MotionEvent
import android.os.storage.StorageManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    private val pulse get() = (application as App).pulse

    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.inLanguage(Prefs(base).locale))

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContent {
            // Penampil foto dan video selalu gelap, jadi ikon status di atasnya harus terang.
            val top = pulse.nav.over.lastOrNull()
            val dark = isDark(pulse.theme) || top.bare
            // HP tetap tegak, kecuali saat melihat foto dan video. Tablet dan HP lipat bebas berputar.
            val turns = top is Over.View || top is Over.Compare || LocalConfiguration.current.smallestScreenWidthDp >= 600
            LaunchedEffect(turns) { requestedOrientation = if (turns) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            // Setelah layar diputar, Android memakai lagi warna yang pertama, jadi dipasang ulang.
            LaunchedEffect(dark, LocalConfiguration.current) {
                val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(bars, bars)
            }
            PulseTheme(pulse.theme, remember { pulse.prefs.locale }) { CompositionLocalProvider(LocalPulse provides pulse) { Root() } }
        }
    }

    /** Membuka halaman tiap aplikasi bergiliran, sampai habis atau sampai pengguna kembali sendiri. */
    fun go(rounds: Rounds) {
        if (rounds.running) return
        rounds.begun = true
        rounds.running = true
        lifecycleScope.launch {
            try {
                while (true) {
                    val app = rounds.next ?: break
                    val pressed = visit(rounds, app)
                    rounds.passed(pressed)
                    if (!pressed) break
                }
            } finally {
                rounds.running = false
            }
            if (rounds.next == null) pulse.finish(rounds)
        }
    }

    /** True setelah tombolnya ditekan. False bila pengguna kembali tanpa menekannya, atau halamannya tidak ada di HP ini. */
    @Suppress("DEPRECATION") // Hanya cara lama ini yang bisa menutup lagi halaman yang dibuka.
    private suspend fun visit(rounds: Rounds, app: AppInfo): Boolean {
        val errand = rounds.errand
        suspend fun left() = withContext(Dispatchers.IO) { errand.left(this@MainActivity, app.pkg) }
        val begun = left()
        if (if (errand == Errand.STOP) begun == 0L else begun < 1_000_000) return true
        if (listOf(pageOf(errand, app.pkg), appDetails(app.pkg)).none { page -> try { startActivityForResult(page, VISIT); true } catch (_: RuntimeException) { false } }) return false
        val hint = Toast.makeText(this, getString(R.string.rounds_press, buttonsOf(errand).joinToString(" → "), rounds.at + 1, rounds.apps.size), Toast.LENGTH_LONG).apply { show() }
        // Halaman yang ditinggal begitu saja tidak diawasi terus.
        val pressed = withTimeoutOrNull(120_000) { pressed(errand, begun, ::left) } == true
        hint.cancel()
        if (!pressed || lifecycle.currentState == Lifecycle.State.RESUMED) return pressed
        delay(350) // Terlihat dulu bahwa tombolnya sudah tertekan.
        finishActivity(VISIT)
        // Sebagian halaman membuka halaman lain di atasnya, yang hanya tertutup dengan cara ini.
        withTimeoutOrNull(700) { lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED } }
            ?: startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
        delay(300)
        return true
    }

    /** Menunggu sampai tombolnya bekerja, atau sampai pengguna kembali sendiri. */
    private suspend fun pressed(errand: Errand, begun: Long, left: suspend () -> Long): Boolean {
        withTimeoutOrNull(3000) { lifecycle.currentStateFlow.first { it != Lifecycle.State.RESUMED } } ?: return false
        var last = begun
        while (true) {
            delay(250)
            val now = left()
            // Yang tersisa bisa langsung dibuat lagi oleh aplikasinya, jadi berhenti turun pun berarti selesai.
            if (errand.settled(begun, now) || now < begun / 2 && now == last) return true
            last = now
            if (lifecycle.currentState != Lifecycle.State.RESUMED) continue
            // Kembali sendiri. Tombolnya bisa jadi baru saja ditekan, jadi hasilnya ditunggu sebentar.
            repeat(4) { if (errand.settled(begun, left())) return true; delay(250) }
            return false
        }
    }

    /** Ketukan beruntun di sebuah lembar jangan sampai mengenai yang ada di bawahnya begitu lembarnya tertutup. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) late = event.eventTime - pulse.sheetGone < 400
        return late || super.dispatchTouchEvent(event)
    }

    private var late = false

    override fun onStart() {
        super.onStart()
        pulse.shown(true)
    }

    override fun onResume() {
        super.onResume()
        pulse.resumed()
    }

    override fun onStop() {
        pulse.shown(false)
        super.onStop()
    }
}

private const val VISIT = 42

val LocalPulse = staticCompositionLocalOf<Pulse> { error("Pulse belum disediakan") }

/** Tablet dan HP lipat memakai menu samping. */
@Composable fun isWide() = LocalConfiguration.current.screenWidthDp >= 600

@Composable
private fun Root() {
    val pulse = LocalPulse.current
    val nav = pulse.nav
    AndroidCache()
    Surface(color = ink.canvas, modifier = Modifier.fillMaxSize()) {
        if (!pulse.started) return@Surface Welcome()
        // Yang memperbarui aplikasinya juga melihat panduannya sekali.
        if (!pulse.guided) return@Surface Tour(done = pulse::guide)
        BackHandler(nav.canGoBack) { pulse.back() }
        val pages = rememberSaveableStateHolder()
        val top = nav.over.lastOrNull()
        val bare = top.bare
        // Halaman di bawahnya tetap ada, supaya posisi gulirnya tidak hilang.
        Row(Modifier.fillMaxSize()) {
            if (isWide() && !bare) SideMenu()
            // Di posisi mendatar, tombol navigasi dan lubang kamera bisa ada di sisi kanan.
            val edges = if (isWide()) WindowInsetsSides.End + WindowInsetsSides.Bottom else WindowInsetsSides.End
            Column(Modifier.weight(1f).fillMaxHeight().then(if (bare) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(edges)))) {
                Box(Modifier.weight(1f).fillMaxWidth().then(if (isWide() || bare) Modifier else Modifier.consumeWindowInsets(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)))) {
                    pages.SaveableStateProvider(if (top == null) nav.tab else "$top") {
                        when (top) {
                            null -> when (nav.tab) {
                                Tab.CLEAN -> CleanPage()
                                Tab.DISK -> DiskPage()
                                Tab.FILES -> FilesPage()
                                Tab.APPS -> AppsPage()
                                Tab.SPEED -> SpeedPage()
                            }
                            Over.Past -> PastPage()
                            is Over.PastJob -> PastJobPage(top.id)
                            Over.Options -> OptionsPage()
                            Over.Locks -> LocksPage()
                            Over.Licenses -> LicensesPage()
                            is Over.Help -> HelpPage(top.topic)
                            is Over.View -> Viewer(top)
                            is Over.Compare -> ComparePage(top.group)
                            is Over.Sort -> SortPage(top)
                            Over.AppCache -> AppCachePage()
                            Over.Picked -> PickedPage()
                            Over.Trash -> TrashPage()
                        }
                    }
                }
                if (!isWide() && !bare) BottomMenu()
            }
        }
        nav.asking?.let { DeleteSheet(it) }
        nav.cleaning?.let { CleanSheet(it) }
        pulse.report?.let { ReportSheet(it) }
        pulse.rounds?.let { RoundsUi(it) }
        Progress()
    }
}

/** Jendela milik Android yang meminta persetujuan sebelum membersihkan cache semua aplikasi. */
@Composable
private fun AndroidCache() {
    val pulse = LocalPulse.current
    val context = LocalContext.current
    val said = remember { arrayOfNulls<Toast>(1) }
    // Petunjuknya hanya berlaku selama jendela itu terlihat.
    LifecycleStartEffect(Unit) { onStopOrDispose { said[0]?.cancel() } }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { said[0]?.cancel(); pulse.cacheAnswered(it.resultCode == Activity.RESULT_OK) }
    // Jendelanya menyebut baterai dan kuota tanpa penjelasan, jadi sering ditolak.
    val hint = t(R.string.cache_dialog, android(R.string.android_allow))
    LaunchedEffect(pulse.askCache) {
        if (pulse.askCache) try {
            launcher.launch(Intent(StorageManager.ACTION_CLEAR_APP_CACHE))
            said[0] = Toast.makeText(context, hint, Toast.LENGTH_LONG).apply { show() }
        } catch (_: android.content.ActivityNotFoundException) {
            pulse.cacheAnswered(false)
        }
    }
}

@Composable
private fun BottomMenu() = Surface(color = ink.sheet) {
    Column {
        HorizontalDivider(color = ink.line)
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).selectableGroup().padding(horizontal = 4.dp)) { Tab.entries.forEach { MenuItem(it, Modifier.weight(1f)) } }
    }
}

@Composable
private fun SideMenu() = Surface(color = ink.sheet) {
    Row {
        Column(
            Modifier.fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)).width(96.dp).verticalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 6.dp, vertical = 8.dp),
            Arrangement.spacedBy(4.dp),
        ) { Tab.entries.forEach { MenuItem(it, Modifier.fillMaxWidth()) } }
        VerticalDivider(color = ink.line)
    }
}

@Composable
private fun MenuItem(tab: Tab, modifier: Modifier) {
    val pulse = LocalPulse.current
    val on = pulse.nav.tab == tab
    val density = LocalDensity.current
    Column(
        modifier.padding(horizontal = 2.dp, vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(if (on) ink.raised else ink.sheet)
            .selectable(on, role = Role.Tab) { pulse.show(tab) }.heightIn(min = 54.dp).padding(vertical = 7.dp, horizontal = 2.dp),
        Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        val waiting = if (tab == Tab.FILES && !on && (pulse.nav.tab != Tab.DISK || pulse.nav.diskAt == "apps")) pulse.picked.size else 0
        val says = if (waiting > 0) many(R.plurals.picked, waiting) else ""
        // Lima label harus muat dan sama besar di HP kecil, jadi huruf besar dari sistem dibatasi di sini saja.
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.15f))) {
            BadgedBox({ if (waiting > 0) Badge(Modifier.semantics { contentDescription = says }, ink.text, ink.canvas) { Text(if (waiting > 99) "99+" else count(waiting)) } }) { Glyph(tab.icon, if (on) ink.greenText else ink.muted) }
            BasicText(t(tab.label), style = MaterialTheme.typography.labelMedium.copy(color = if (on) ink.text else ink.muted, textAlign = TextAlign.Center, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(9.sp, 12.sp, .5.sp))
        }
    }
}

/** Judul halaman. Lima halaman utama punya menu di kanan, layar lain punya panah kembali. */
@Composable
fun TitleBar(title: String, back: Boolean = false, help: Topic? = null, actions: @Composable () -> Unit = {}) {
    val pulse = LocalPulse.current
    val menu: @Composable () -> Unit = { if (pulse.nav.over.isEmpty()) MoreMenu(help) }
    if (back) TitleBarBack(title, { pulse.back() }) { actions(); menu() }
    else Row(titleRow().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) { TitleText(title, Modifier.weight(1f)); actions(); menu() }
}

@Composable
private fun titleRow() = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End)).padding(end = 4.dp).heightIn(min = 60.dp).padding(vertical = 4.dp)

@Composable
private fun TitleText(title: String, modifier: Modifier) = Text(title, modifier.padding(end = 8.dp).semantics { heading() }, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)

@Composable
fun TitleBarBack(title: String, back: () -> Unit, actions: @Composable () -> Unit = {}) = Row(titleRow().padding(start = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
    IconTap(R.drawable.ic_arrow_left, t(R.string.back), onClick = back)
    TitleText(title, Modifier.weight(1f))
    actions()
}

@Composable
private fun MoreMenu(help: Topic?) {
    val nav = LocalPulse.current.nav
    var open by remember { mutableStateOf(false) }
    Box {
        IconTap(R.drawable.ic_ellipsis_vertical, t(R.string.more)) { open = true }
        DropdownMenu(open, { open = false }, shape = MaterialTheme.shapes.medium, containerColor = if (ink.dark) ink.raised else ink.sheet) {
            for ((icon, label, to) in listOf(
                Triple(R.drawable.ic_history, R.string.history, Over.Past),
                Triple(R.drawable.ic_settings, R.string.settings, Over.Options),
                Triple(R.drawable.ic_circle_help, R.string.guide, Over.Help(help)),
            )) DropdownMenuItem({ Text(t(label), style = MaterialTheme.typography.bodyLarge) }, { open = false; nav.open(to) }, leadingIcon = { Glyph(icon) })
        }
    }
}

/** Pengguna harus tahu mengapa daftarnya kosong, dan bisa berubah pikiran kapan saja. */
@Composable
fun NeedFiles() {
    val context = LocalContext.current
    Blank(R.drawable.ic_folder_lock, t(R.string.need_files_title), t(R.string.need_files_text)) { Primary(t(R.string.allow)) { context.askFiles() } }
}
