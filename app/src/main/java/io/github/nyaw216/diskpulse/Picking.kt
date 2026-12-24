package io.github.nyaw216.diskpulse

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.nyaw216.diskpulse.core.FileRec
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Satu sapuan pilihan: dari kotak yang ditahan sampai kotak di bawah jari. Mundur berarti membatalkan yang tadi terlewati. */
private class Sweep(private val state: LazyGridState, private val files: List<FileRec>, private val pulse: Pulse, private val inset: Float) {
    private val places by lazy { HashMap<String, Int>(files.size * 2).apply { files.forEachIndexed { n, file -> put(file.path, n) } } }
    private var before: Set<String> = emptySet()
    private var from = -1
    private var to = -1
    private var on = true
    private var held = Offset.Zero
    /** Jari yang diam di tepi hanya memilih satu; daftarnya baru bergulir setelah jarinya digeser. */
    var moving = false
        private set
    var finger by mutableStateOf<Offset?>(null)

    private fun under(at: Offset): Int? = state.layoutInfo.visibleItemsInfo.firstOrNull { at.y.toInt() - it.offset.y in 0 until it.size.height && (at.x - inset).toInt() - it.offset.x in 0 until it.size.width }?.key?.let { places[it] }

    fun start(at: Offset): Boolean {
        val n = under(at) ?: return false
        before = pulse.picked.keys.toSet()
        on = files[n].path !in before
        from = n
        to = n
        pulse.toggle(files[n], on)
        held = at
        moving = false
        finger = at
        return true
    }

    fun move(at: Offset, slop: Float) {
        finger = at
        if ((at - held).getDistance() > slop) moving = true
        if (moving) follow()
    }

    fun follow() {
        val n = finger?.let(::under) ?: return
        if (n == to) return
        val (old, new) = minOf(from, to)..maxOf(from, to) to minOf(from, n)..maxOf(from, n)
        for (at in old) if (at !in new) pulse.toggle(files[at], files[at].path in before)
        for (at in new) if (at !in old) pulse.toggle(files[at], on)
        to = n
    }
}

/** Tahan satu kotak, lalu geser untuk memilih banyak sekaligus. Di dekat tepi, daftarnya ikut bergulir. */
fun Modifier.sweepToPick(state: LazyGridState, files: List<FileRec>, pulse: Pulse): Modifier = composed {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val sweep = remember(state, files) { Sweep(state, files, pulse, with(density) { 16.dp.toPx() }) }
    val edge = with(density) { 88.dp.toPx() }
    LaunchedEffect(sweep, sweep.finger != null) {
        while (sweep.finger != null) {
            withFrameNanos {}
            val y = sweep.finger?.y ?: break
            val bottom = state.layoutInfo.viewportSize.height - edge
            val by = if (y < edge) (y - edge) / 5 else if (y > bottom) (y - bottom) / 5 else 0f
            if (by != 0f && sweep.moving) { state.scrollBy(by); sweep.follow() }
        }
    }
    pointerInput(sweep) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // Null berarti jarinya diam selama itu: ditahan, bukan ditekan atau digulir.
            val other = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.size > 1 || event.changes.any { !it.pressed || (it.position - down.position).getDistance() > viewConfiguration.touchSlop }) break
                }
            }
            if (other != null || !sweep.start(down.position)) return@awaitEachGesture
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
                sweep.move(event.changes[0].position, viewConfiguration.touchSlop)
            } while (event.changes.any { it.pressed })
            sweep.finger = null
        }
    }
}

/** Pegangan gulir untuk daftar panjang. Muncul saat digulir, dan menyebut letaknya saat ditarik. `label` menerima letak 0 sampai 1. */
@Composable
fun Grip(state: LazyGridState, label: @Composable (Float) -> String) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val scope = rememberCoroutineScope()
    var pulled by remember { mutableStateOf<Float?>(null) }
    var near by remember { mutableStateOf(false) }
    val moving = state.isScrollInProgress || pulled != null
    LaunchedEffect(moving) { if (moving) near = true else { delay(1500); near = false } }
    val alpha by animateFloatAsState(if (near) 1f else 0f)
    if (!near && alpha == 0f) return@BoxWithConstraints
    val room = with(LocalDensity.current) { (maxHeight - 56.dp).toPx() }.coerceAtLeast(1f)
    // Dibaca saat menata letak saja, jadi menggulir tidak menyusun ulang daftarnya.
    val at = { pulled ?: state.layoutInfo.let { (state.firstVisibleItemIndex.toFloat() / (it.totalItemsCount - it.visibleItemsInfo.size).coerceAtLeast(1)).coerceIn(0f, 1f) } }
    var raw by remember { mutableFloatStateOf(0f) }
    Row(
        Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (at() * room).toInt()) }.graphicsLayer { this.alpha = alpha }.clearAndSetSemantics {},
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        pulled?.let { Text(label(it), Modifier.background(ink.text, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 8.dp), ink.canvas, maxLines = 1, style = MaterialTheme.typography.titleSmall) }
        Box(
            Modifier.size(32.dp, 56.dp).draggable(
                rememberDraggableState { by ->
                    raw = (raw + by / room).coerceIn(0f, 1f)
                    pulled = raw
                    scope.launch { state.scrollToItem((raw * (state.layoutInfo.totalItemsCount - 1)).toInt().coerceAtLeast(0)) }
                }, Orientation.Vertical, startDragImmediately = true, onDragStarted = { raw = at(); pulled = raw }, onDragStopped = { pulled = null },
            ), Alignment.CenterEnd,
        ) { Box(Modifier.padding(end = 4.dp).width(6.dp).height(44.dp).background(ink.muted, CircleShape)) }
    }
}
