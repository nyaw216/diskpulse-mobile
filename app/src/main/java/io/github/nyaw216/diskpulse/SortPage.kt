package io.github.nyaw216.diskpulse

import android.os.SystemClock
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.nyaw216.diskpulse.core.Choice
import io.github.nyaw216.diskpulse.core.Deck
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Kind
import io.github.nyaw216.diskpulse.core.Page
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pilihan satu file: di keranjang berarti hapus, di catatan simpan berarti simpan. */
private fun Pulse.choice(file: FileRec): Choice? = if (file.path in picked) Choice.DELETE else if (file in kept) Choice.KEEP else null

private fun Pulse.deck(files: List<FileRec>) = Deck(files, ::choice) { file, choice ->
    toggle(file, choice == Choice.DELETE)
    if (choice == Choice.KEEP) kept.add(file) else kept.remove(listOf(file))
}

/** Menghitung yang sudah dipilah di luar utas utama, lalu memutuskan: langsung mulai, bertanya, atau selesai. */
private suspend fun Pulse.prepare(sort: Over.Sort) {
    val (deck, done) = withContext(Dispatchers.Default) {
        val deck = deck(sort.files)
        val done = deck.sorted()
        if (done.values.sum() == sort.files.size) deck.resume()
        sort.own // Disusun di sini, bukan saat menggambar.
        deck to done
    }
    sort.done = done.takeIf { it.isNotEmpty() && it.values.sum() < sort.files.size }
    sort.deck = deck
    sort.turn++
}

/** Satu foto atau video sekali lihat. Geser hanya memilih atau menyimpan; tidak ada yang terhapus sebelum dikonfirmasi. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SortPage(sort: Over.Sort) = PulseTheme(Theme.DARK, LocalLanguage.current) {
    val pulse = LocalPulse.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(sort) { if (sort.deck == null) pulse.prepare(sort) }
    LifecycleStartEffect(Unit) { onStopOrDispose { pulse.saveKept() } }
    val deck = sort.deck
    val turn = sort.turn
    // Dipegang selama satu kartu: pilihan dicatat seketika, tetapi layarnya baru berganti setelah kartunya keluar.
    val at = remember(deck, turn) { deck?.at ?: 0 }
    val cards = remember(deck, turn) { deck?.cards.orEmpty() }
    val asked = sort.done
    val playing = deck != null && asked == null && at < cards.size
    // Yang dipilih di kelompok lain tidak terlihat dari sini, jadi tidak ikut dihitung dan tidak ikut dihapus.
    val marked by remember(sort) { derivedStateOf { if (sort.deck == null) emptyList() else pulse.picked.values.filter { it in sort.own } } }
    val delete = { pulse.ask(Asking(marked, emptyList(), Page.FILES)) }
    val undo: () -> Unit = {
        if (deck != null && deck.at > 0) {
            sort.from = if (deck.undo() == Choice.DELETE) -1f else 1f
            sort.turn++
        }
    }
    Surface(color = Night, contentColor = ink.text) { Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        FlowRow(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp).heightIn(min = 60.dp), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTap(R.drawable.ic_arrow_left, t(R.string.back)) { pulse.back() }
                if (playing) Text(t(R.string.n_of_m, count(at + 1), count(cards.size)), Modifier.padding(horizontal = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            }
            if (playing || deck != null && asked != null) {
                // Tempatnya sudah disediakan, supaya kartunya tidak bergeser saat pilihan pertama dibuat.
                val any = marked.isNotEmpty()
                Secondary(t(R.string.delete_some, count(marked.size)) + "\n" + sz(marked.sumOf { it.size }), if (any) Modifier else Modifier.alpha(0f).clearAndSetSemantics {}, R.drawable.ic_trash_2, ink.red, any && !pulse.settling, delete)
            }
        }
        if (playing) LinearProgressIndicator({ at.toFloat() / cards.size }, Modifier.fillMaxWidth().height(3.dp).clearAndSetSemantics {}, ink.text, ink.raised, gapSize = 0.dp, drawStopIndicator = {})
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                deck == null -> CircularProgressIndicator(Modifier.align(Alignment.Center), Color.White)
                asked != null -> Middle {
                    Blank(R.drawable.ic_gallery_horizontal, t(R.string.swipe_sorted, listOfNotNull(asked[Choice.DELETE]?.let { t(R.string.n_delete, count(it)) }, asked[Choice.KEEP]?.let { t(R.string.n_keep, count(it)) }).joinToString())) {
                        Choices {
                            Primary(t(R.string.swipe_resume, count(sort.files.size - asked.values.sum())), Modifier.fillMaxWidth()) {
                                val from = sort.deck ?: return@Primary
                                sort.deck = null
                                sort.done = null
                                scope.launch {
                                    withContext(Dispatchers.Default) { from.resume() }
                                    sort.deck = from
                                    sort.turn++
                                }
                            }
                            Secondary(t(R.string.start_over), Modifier.fillMaxWidth()) { deck.restart(); sort.done = null; sort.turn++ }
                        }
                    }
                }
                playing -> Cards(sort, deck, cards, at, undo)
                else -> End(sort, marked, delete, undo)
            }
        }
    } }
}

@Composable
private fun Middle(content: @Composable () -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.Center) { content() }

@Composable
private fun Choices(content: @Composable () -> Unit) = Column(Modifier.widthIn(max = 360.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) { content() }

/** Semuanya sudah dipilah. */
@Composable
private fun End(sort: Over.Sort, marked: List<FileRec>, delete: () -> Unit, undo: () -> Unit) = Middle {
    val pulse = LocalPulse.current
    // Ketukan beruntun di kartu terakhir jangan sampai mengenai tombol yang baru muncul di bawah jari.
    val since = remember { SystemClock.uptimeMillis() }
    val ready = { SystemClock.uptimeMillis() - since > 400 }
    Blank(R.drawable.ic_circle_check, t(R.string.swipe_done), if (marked.isEmpty()) null else t(R.string.swipe_marked, things(marked.map { it.name }), sz(marked.sumOf { it.size })), tint = ink.greenText) {
        Choices {
            if (marked.isNotEmpty()) Primary(t(R.string.delete_some, count(marked.size)), Modifier.fillMaxWidth(), red = true, enabled = !pulse.settling) { if (ready()) delete() }
            else Primary(t(R.string.back), Modifier.fillMaxWidth()) { if (ready()) pulse.back() }
            Quiet(t(R.string.start_over), Modifier.fillMaxWidth(), ink.text) { if (ready()) { sort.deck?.restart(); sort.turn++ } }
            if ((sort.deck?.at ?: 0) > 0) Quiet(t(R.string.undo), Modifier.fillMaxWidth(), ink.text) { if (ready()) undo() }
        }
    }
}

/** Letak satu kartu. Dibaca saat menggambar saja, jadi menggeser tidak menyusun ulang layar. */
private class Swing(from: Float) {
    var x by mutableFloatStateOf(from)
    /** Sudah dinilai dan sedang melayang keluar. */
    var leaving = false
}

/** Kartu yang dinilai dan yang sedang keluar. Berganti seketika saat dinilai, jadi geseran berikutnya tidak menunggu layarnya digambar ulang. */
private class Hand(from: Float) {
    var top by mutableStateOf(Swing(from))
    val gone = mutableStateListOf<Pair<FileRec, Swing>>()
    /** Kartu yang sedang kembali ke tengah. Dihentikan begitu disentuh lagi, supaya tidak berebut dengan jarinya. */
    var settling: Job? = null
}

/** Yang dinilai, yang berikutnya di bawahnya supaya gambarnya sudah siap, dan yang sedang melayang keluar di atasnya. */
@Composable
private fun Cards(sort: Over.Sort, deck: Deck, cards: List<FileRec>, at: Int, undo: () -> Unit) = Column(Modifier.fillMaxSize()) {
    val pulse = LocalPulse.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val width = LocalWindowInfo.current.containerSize.width.toFloat()
    val far = width * 1.3f
    val enough = with(density) { minOf(width * .25f, 160.dp.toPx()) }
    val hand = remember(deck) { Hand(sort.from * far) }
    val swing = hand.top
    val gone = hand.gone
    val settle = { by: AnimationSpec<Float> ->
        val top = hand.top
        hand.settling = scope.launch { animate(top.x, 0f, animationSpec = by) { x, _ -> top.x = x } }
    }
    LaunchedEffect(swing) { if (sort.from != 0f) { sort.from = 0f; settle(tween(180)) } }
    val file = cards[at]
    val go = { choice: Choice ->
        val top = hand.top
        val judged = deck.card
        if (!top.leaving && judged != null) {
            top.leaving = true
            hand.settling?.cancel()
            // Dicatat sekarang juga: menekan kembali di tengah gerak tidak boleh membuang pilihannya.
            deck.choose(choice)
            // Kartu berikutnya langsung bisa digeser, tanpa menunggu yang ini keluar. Setelah kartu terakhir tidak ada yang ditunggu.
            val last = deck.card == null
            val leaving = judged to top
            if (!last) { gone += leaving; hand.top = Swing(0f); sort.turn++ }
            scope.launch {
                animate(top.x, if (choice == Choice.KEEP) far else -far, animationSpec = tween(180, easing = FastOutLinearInEasing)) { x, _ -> top.x = x }
                if (last) sort.turn++ else gone -= leaving
            }
        }
    }
    // Dihitung dari letak jarinya, termasuk saat dilepas. `draggable` membuang geseran kilat bila HP-nya sedang berat.
    val drag = Modifier.systemGestureExclusion().pointerInput(hand, width) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val pace = VelocityTracker().apply { addPointerInputChange(down) }
            val top = hand.top
            var from: Float? = null
            while (!top.leaving) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                pace.addPointerInputChange(change)
                val by = change.position - down.position
                // Dipakai fotonya sendiri: sedang dibesarkan, atau dicubit dua jari. Isyarat sistem juga sampai seperti ini.
                val taken = change.isConsumed
                if (from == null && !taken) {
                    if (abs(by.x) > viewConfiguration.touchSlop) { hand.settling?.cancel(); from = top.x - viewConfiguration.touchSlop * by.x.sign }
                    else if (abs(by.y) > viewConfiguration.touchSlop) break
                }
                val start = from
                if (start != null && !taken) {
                    val before = abs(top.x) >= enough
                    top.x = start + by.x
                    if (!before && abs(top.x) >= enough) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    change.consume()
                }
                if (change.pressed && !(taken && start != null)) continue
                if (start == null) break
                val speed = pace.calculateVelocity().x.takeIf { it != 0f } ?: (by.x * 1000 / (change.uptimeMillis - down.uptimeMillis).coerceAtLeast(1))
                // Kartu yang ditarik balik ke tengah berarti batal, secepat apa pun.
                val flung = abs(speed) > 700.dp.toPx() && abs(top.x) > 24.dp.toPx() && speed.sign == top.x.sign
                if (!taken && (abs(top.x) >= enough || flung)) go(if (top.x > 0) Choice.KEEP else Choice.DELETE) else settle(spring(stiffness = 700f))
                break
            }
        }
    }
    Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp).then(drag)) {
        for ((shown, own) in listOfNotNull(cards.getOrNull(at + 1)?.let { it to null }, file to swing) + gone) {
            val top = own === swing
            key(shown.path) {
                // Dibaca sebelum kartunya dinilai.
                val old = remember { pulse.choice(shown) }
                Box(Modifier.fillMaxSize().graphicsLayer {
                    if (own != null) { translationX = own.x; rotationZ = own.x / width * 9 }
                    else { val near = .93f + .07f * (abs(swing.x) / enough).coerceAtMost(1f); scaleX = near; scaleY = near; alpha = if (swing.x == 0f) 0f else 1f }
                }.padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black).then(if (top) Modifier else Modifier.clearAndSetSemantics {})) {
                    if (shown.kind == Kind.VIDEO) Film(shown, active = top) else Photo(shown)
                    // Pilihan yang lama, supaya tahu apa yang akan diganti. Memudar begitu digeser.
                    val fading = Modifier.padding(12.dp).graphicsLayer { alpha = 1f - (abs((own ?: swing).x) / enough).coerceAtMost(1f) }
                    if (old != null) Old(old, Modifier.align(Alignment.TopCenter).then(fading))
                    // Sekali saja, di kartu pertama: yang digeser ke kiri belum terhapus.
                    if (shown === cards[0]) Text(t(R.string.swipe_hint), Modifier.align(Alignment.BottomCenter).then(fading).background(Color(0xCC0E1114), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 8.dp), Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        // Tag muncul di sisi yang dituju kartunya, dan ikut sampai kartunya keluar.
        val pull = { (gone.lastOrNull()?.second ?: swing).x / enough }
        Stamp(t(R.string.delete), R.drawable.ic_trash_2, ink.red, ink.onRed, Modifier.align(Alignment.TopStart)) { (-pull()).coerceIn(0f, 1f) }
        Stamp(t(R.string.keep), R.drawable.ic_check, ink.green, ink.onGreen, Modifier.align(Alignment.TopEnd)) { pull().coerceIn(0f, 1f) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(sz(file.size) + " · " + date(file.taken), style = MaterialTheme.typography.titleSmall)
        Text(file.name, color = ink.muted, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyMedium)
        Place(file)
    }
    Row(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp).fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        // Huruf yang sangat besar tidak muat bersama ikonnya.
        val icons = density.fontScale < 1.5f
        Secondary(t(R.string.delete), Modifier.weight(1f).heightIn(min = 56.dp), R.drawable.ic_trash_2.takeIf { icons }, ink.red) { go(Choice.DELETE) }
        IconTap(R.drawable.ic_undo_2, t(R.string.undo), enabled = at > 0) { if (!hand.top.leaving) { gone.clear(); undo(); hand.top = Swing(sort.from * far) } }
        Secondary(t(R.string.keep), Modifier.weight(1f).heightIn(min = 56.dp), R.drawable.ic_check.takeIf { icons }, ink.greenText) { go(Choice.KEEP) }
    }
}

@Composable
private fun Old(choice: Choice, modifier: Modifier) = Row(
    modifier.background(Color(0xCC0E1114), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
    val delete = choice == Choice.DELETE
    Glyph(if (delete) R.drawable.ic_trash_2 else R.drawable.ic_check, if (delete) ink.red else ink.greenText, 18.dp)
    Text(t(if (delete) R.string.picked_title else R.string.kept_badge), color = Color.White, style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun Stamp(text: String, icon: Int, color: Color, on: Color, modifier: Modifier, shown: () -> Float) = Row(
    modifier.padding(horizontal = 28.dp, vertical = 16.dp).graphicsLayer { alpha = shown() }.background(color, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 8.dp).clearAndSetSemantics {},
    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    Glyph(icon, on, 22.dp)
    Text(text, color = on, style = MaterialTheme.typography.titleMedium)
}
