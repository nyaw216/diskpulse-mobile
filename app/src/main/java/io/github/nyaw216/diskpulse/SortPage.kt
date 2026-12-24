package io.github.nyaw216.diskpulse

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Kind
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Satu foto atau video sekali lihat. Geser kiri hanya menandai; tidak ada yang terhapus sebelum dikonfirmasi di akhir. Yang disimpan tidak ditanyakan lagi. */
@Composable
fun SortPage(sort: Over.Sort) = PulseTheme(Theme.DARK, LocalLanguage.current) {
    val pulse = LocalPulse.current
    val scope = rememberCoroutineScope()
    val fill: suspend () -> Unit = {
        val marked = pulse.picked.keys.toSet()
        sort.todo = withContext(Dispatchers.Default) { sort.files.filter { it.path !in marked && it !in pulse.kept } }
    }
    LaunchedEffect(sort) { if (sort.todo == null) fill() }
    LifecycleStartEffect(Unit) { onStopOrDispose { pulse.saveKept() } }
    val todo = sort.todo
    val marked = pulse.picked.values.toList()
    val ask = { pulse.ask(Asking(marked, null, io.github.nyaw216.diskpulse.core.Page.FILES)) }
    val undo: () -> Unit = {
        val last = todo!![sort.at - 1]
        val left = last.path in pulse.picked
        if (left) pulse.toggle(last, false) else pulse.kept.remove(listOf(last))
        sort.from = if (left) -1f else 1f
        sort.at--
    }
    Surface(color = Night, contentColor = ink.text) { Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(4.dp).heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTap(R.drawable.ic_arrow_left, t(R.string.back)) { pulse.back() }
            val at = if (todo.isNullOrEmpty()) "" else t(R.string.n_of_m, count((sort.at + 1).coerceAtMost(todo.size)), count(todo.size))
            Text(at, Modifier.weight(1f).padding(horizontal = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            if (marked.isNotEmpty() && todo != null && sort.at < todo.size) Secondary(t(R.string.delete_some, count(marked.size)), Modifier.padding(end = 8.dp), R.drawable.ic_trash_2, ink.red, onClick = ask)
        }
        when {
            todo == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = Color.White) }
            sort.at < todo.size -> Deck(sort, todo, undo)
            else -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Blank(
                    R.drawable.ic_circle_check, t(if (todo.isEmpty() && marked.isEmpty()) R.string.swipe_all_kept else R.string.swipe_done),
                    if (marked.isEmpty()) null else t(R.string.swipe_marked, things(marked.map { it.name }), sz(marked.sumOf { it.size })), tint = ink.greenText,
                ) {
                    Column(Modifier.widthIn(max = 360.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                        if (marked.isNotEmpty()) Primary(t(R.string.delete_some, count(marked.size)), Modifier.fillMaxWidth(), red = true, onClick = ask) else Primary(t(R.string.back), Modifier.fillMaxWidth()) { pulse.back() }
                        if (todo.isNotEmpty()) Quiet(t(R.string.undo), Modifier.fillMaxWidth(), ink.text, onClick = undo)
                        else Quiet(t(R.string.start_over), Modifier.fillMaxWidth(), ink.text) { scope.launch { withContext(Dispatchers.Default) { pulse.kept.remove(sort.files) }; fill() } }
                    }
                }
            }
        }
    } }
}

/** Letak kartu teratas. Dibaca saat menggambar saja, jadi menggeser tidak menyusun ulang layar. */
private class Swing(from: Float) {
    var x by mutableFloatStateOf(from)
    /** Sedang melayang keluar, jadi ketukan berikutnya menunggu kartu yang baru. */
    var leaving = false
}

/** Hanya dua kartu yang ada: yang dinilai, dan yang berikutnya di bawahnya supaya gambarnya sudah siap. */
@Composable
private fun Deck(sort: Over.Sort, todo: List<FileRec>, undo: () -> Unit) = Column(Modifier.fillMaxSize()) {
    val pulse = LocalPulse.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val width = LocalWindowInfo.current.containerSize.width.toFloat()
    val far = width * 1.3f
    val enough = with(density) { minOf(width * .25f, 160.dp.toPx()) }
    val swing = remember(sort.at) { Swing(sort.from * far) }
    LaunchedEffect(swing) { if (sort.from != 0f) { sort.from = 0f; animate(swing.x, 0f, animationSpec = tween(180)) { x, _ -> swing.x = x } } }
    val file = todo[sort.at]
    val go = { keep: Boolean ->
        if (!swing.leaving) {
            swing.leaving = true
            scope.launch {
                animate(swing.x, if (keep) far else -far, animationSpec = tween(150, easing = FastOutLinearInEasing)) { x, _ -> swing.x = x }
                if (keep) pulse.kept.add(file) else pulse.toggle(file, true)
                sort.at++
            }
        }
    }
    val drag = Modifier.systemGestureExclusion().draggable(
        rememberDraggableState { by ->
            if (!swing.leaving) {
                val before = abs(swing.x) >= enough
                swing.x += by
                if (!before && abs(swing.x) >= enough) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            }
        }, Orientation.Horizontal,
        onDragStopped = { speed ->
            val flung = abs(speed) > with(density) { 700.dp.toPx() } && speed.sign == swing.x.sign
            if (abs(swing.x) >= enough || flung) go(swing.x > 0) else if (!swing.leaving) scope.launch { animate(swing.x, 0f, animationSpec = spring(stiffness = 700f)) { x, _ -> if (!swing.leaving) swing.x = x } }
        },
    )
    Box(Modifier.weight(1f).fillMaxWidth().then(drag)) {
        for (n in listOf(sort.at + 1, sort.at)) todo.getOrNull(n)?.let { shown ->
            val top = n == sort.at
            key(shown.path) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    if (top) { translationX = swing.x; rotationZ = swing.x / width * 9 }
                    else { val near = .93f + .07f * (abs(swing.x) / enough).coerceAtMost(1f); scaleX = near; scaleY = near; alpha = if (swing.x == 0f) 0f else 1f }
                }.padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black)) {
                    if (shown.kind == Kind.VIDEO) Film(shown, active = top) else Photo(shown)
                }
            }
        }
        Stamp(t(R.string.delete), R.drawable.ic_trash_2, ink.red, Color.White, Modifier.align(Alignment.TopEnd)) { (-swing.x / enough).coerceIn(0f, 1f) }
        Stamp(t(R.string.keep), R.drawable.ic_check, ink.green, ink.onGreen, Modifier.align(Alignment.TopStart)) { (swing.x / enough).coerceIn(0f, 1f) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(sz(file.size) + " · " + date(pulse.found?.library?.media?.get(file.path)?.taken ?: file.modified), style = MaterialTheme.typography.titleSmall)
        if (sort.at < 3) Muted(t(R.string.swipe_hint), align = TextAlign.Center) else Text(file.name, color = ink.muted, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyMedium)
    }
    Row(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp).fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Secondary(t(R.string.delete), Modifier.weight(1f).heightIn(min = 56.dp), R.drawable.ic_trash_2, ink.red) { go(false) }
        IconTap(R.drawable.ic_undo_2, t(R.string.undo), enabled = sort.at > 0) { if (!swing.leaving) undo() }
        Secondary(t(R.string.keep), Modifier.weight(1f).heightIn(min = 56.dp), R.drawable.ic_check, ink.greenText) { go(true) }
    }
}

@Composable
private fun Stamp(text: String, icon: Int, color: Color, on: Color, modifier: Modifier, shown: () -> Float) = Row(
    modifier.padding(horizontal = 28.dp, vertical = 16.dp).graphicsLayer { alpha = shown() }.background(color, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    Glyph(icon, on, 22.dp)
    Text(text, color = on, style = MaterialTheme.typography.titleMedium)
}
