package io.github.nyaw216.diskpulse

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Group
import io.github.nyaw216.diskpulse.core.Kind
import io.github.nyaw216.diskpulse.core.Page
import io.github.nyaw216.diskpulse.core.duration
import io.github.nyaw216.diskpulse.core.trashedName
import java.io.FileInputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

val Night = Color(0xFF07090B)

/** Satu foto atau video per layar. Geser untuk yang berikutnya, pilih yang mau dihapus, lalu konfirmasi sekali di akhir. */
@Composable
fun Viewer(view: Over.View) {
    val pulse = LocalPulse.current
    if (view.files.isEmpty()) return LaunchedEffect(Unit) { pulse.back() }
    val pager = rememberPagerState(view.start.coerceIn(view.files.indices)) { view.files.size }
    val file = view.files[pager.currentPage]
    val on = file.path in pulse.picked
    // Yang di Sampah memakai namanya yang asli, dan bisa langsung dikembalikan.
    val trashed = trashedName(file.name)?.first
    // Yang dilindungi hanya bisa dilihat, disertai alasannya.
    val why = remember(file, pulse.found) { pulse.found?.guard?.refuses(file.path, false) }
    val short = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp && it.screenHeightDp < 480 }
    val action: @Composable (Modifier) -> Unit = { modifier ->
        if (trashed != null) Row(
            modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF262D35)).clickable(!pulse.restoring, role = Role.Button) { pulse.restoreSeen(file.path, view) }.heightIn(min = if (short) 48.dp else 56.dp).padding(horizontal = 16.dp),
            Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
        ) {
            Glyph(R.drawable.ic_undo_2, Color.White, 20.dp)
            Text(t(R.string.restore), color = Color.White, style = MaterialTheme.typography.labelLarge)
        } else if (why != null) Row(modifier.padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Glyph(R.drawable.ic_lock, Color(0xFFB9C2CB), 20.dp)
            Muted(t(refusalText(why)), color = Color(0xFFB9C2CB))
        } else Row(
            modifier.clip(RoundedCornerShape(14.dp)).background(if (on) ink.red else Color(0xFF262D35)).toggleable(on, role = Role.Checkbox) { pulse.toggle(file, it) }.heightIn(min = if (short) 48.dp else 56.dp).padding(horizontal = 16.dp),
            Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
        ) {
            CheckMark(on, ink.onRed, ink.red, Color(0xFFB9C2CB))
            Text(t(if (on) R.string.picked_title else R.string.select), color = if (on) ink.onRed else Color.White, style = MaterialTheme.typography.labelLarge)
        }
    }
    Column(Modifier.fillMaxSize().background(Night).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTap(R.drawable.ic_arrow_left, t(R.string.back), Color.White) { pulse.back() }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(trashed ?: file.name, color = Color.White, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.titleSmall)
                Muted(sz(file.size) + " · " + date(file.taken), color = Color(0xFFB9C2CB), maxLines = 1)
            }
            if (why == null && trashed == null) IconTap(R.drawable.ic_trash_2, t(R.string.delete_x, file.name), Color.White) { pulse.ask(Asking(listOf(file), emptyList(), if (pulse.nav.tab == Tab.DISK) Page.DISK else Page.FILES)) }
            if (short) action(Modifier.padding(horizontal = 8.dp))
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { view.files[it].path }) { page ->
            val shown = view.files[page]
            if (shown.kind == Kind.VIDEO) Film(shown, active = page == pager.settledPage) else Photo(shown)
        }
        if (!short) action(Modifier.fillMaxWidth().padding(12.dp))
    }
}

/** Hasilnya terbaca di barisnya di halaman Sampah, jadi layarnya kembali ke sana. */
private fun Pulse.restoreSeen(path: String, view: Over.View) {
    val file = found?.trash?.firstOrNull { it.path == path } ?: return back()
    val screen = nav.over.filterIsInstance<Over.Trash>().lastOrNull() ?: return
    restore(file) { screen.answer(file, it); if (nav.over.lastOrNull() === view) back() }
}

/** Dua atau lebih berdampingan, untuk memilih yang disimpan. */
@Composable
fun ComparePage(group: Group) {
    val pulse = LocalPulse.current
    var other by remember { mutableIntStateOf(1) }
    val zoom = remember { Zoom() }
    val tall = LocalConfiguration.current.let { it.screenHeightDp > it.screenWidthDp }
    val side: @Composable (Int, Modifier) -> Unit = { at, modifier ->
        val entry = group[at.coerceIn(group.indices)]
        val file = entry.file
        val on = file.path in pulse.picked
        Column(modifier) {
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.Black)) { key(file.path) { if (file.kind == Kind.VIDEO) Film(file, active = true) else Photo(file, zoom) } }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Why(entry, kept = Color(0xFF56D38C), color = Color.White, maxLines = 2)
                    // Tanpa urutannya, tidak ketahuan kapan semuanya sudah dibandingkan.
                    Muted(listOfNotNull(if (at > 0 && group.size > 2) t(R.string.n_of_m, count(at), count(group.size - 1)) else null, sz(file.size), pulse.found?.library?.media?.get(file.path)?.durationMs?.let { duration(it) }).joinToString(" · "), color = Color(0xFFB9C2CB), maxLines = 2)
                }
                // Yang disarankan untuk disimpan tetap di tempatnya, jadi yang lain selalu dibandingkan dengannya.
                if (at > 0 && group.size > 2) Quiet(t(R.string.show_another), color = Color.White) { other = if (at >= group.lastIndex) 1 else at + 1 }
                TileCheck(on, file.name) { pulse.toggle(file, it) }
            }
        }
    }
    Column(Modifier.fillMaxSize().background(Night).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTap(R.drawable.ic_arrow_left, t(R.string.back), Color.White) { pulse.back() }
            Text(t(R.string.compare), color = Color.White, style = MaterialTheme.typography.titleLarge)
        }
        if (tall) Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp)) { side(0, Modifier.weight(1f)); side(other, Modifier.weight(1f)) }
        else Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), Arrangement.spacedBy(12.dp)) { side(0, Modifier.weight(1f)); side(other, Modifier.weight(1f)) }
    }
}

/** Perbesaran sebuah foto. Di Bandingkan dipakai berdua, supaya bagian yang sama terlihat di keduanya. */
class Zoom {
    var zoom by mutableFloatStateOf(1f)
    var shift by mutableStateOf(Offset.Zero)
}

@Composable
fun Photo(file: FileRec, view: Zoom = remember { Zoom() }) {
    val config = LocalConfiguration.current
    val side = (maxOf(config.screenWidthDp, config.screenHeightDp) * config.densityDpi / 160).coerceAtMost(2400)
    val image by produceState<Result<androidx.compose.ui.graphics.ImageBitmap?>?>(null, file.path) { value = Result.success(withContext(Dispatchers.IO) { picture(file.path, side)?.asImageBitmap() }) }
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(0.dp)).pointerInput(view) { with(view) {
        var last: PointerInputChange? = null
        // Satu jari dibiarkan untuk berpindah foto selama belum diperbesar.
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var tap: PointerInputChange? = null
            do {
                val event = awaitPointerEvent()
                val one = event.changes.singleOrNull()
                // Di HP yang sedang berat, geseran kilat bisa sampai hanya sebagai sentuh lalu lepas, jadi jaraknya ikut diperiksa.
                tap = one?.takeIf { (it.position - down.position).getDistance() < viewConfiguration.touchSlop && it.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis }
                if (event.changes.count { it.pressed } > 1 || zoom > 1f) {
                    zoom = (zoom * event.calculateZoom()).coerceIn(1f, 6f)
                    val limit = Offset(size.width * (zoom - 1) / 2, size.height * (zoom - 1) / 2)
                    shift = (shift + event.calculatePan()).let { Offset(it.x.coerceIn(-limit.x, limit.x), it.y.coerceIn(-limit.y, limit.y)) }
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } while (event.changes.any { it.pressed })
            // Ketuk dua kali membesarkan tepat di tempat yang diketuk, lalu kembali.
            val twice = last?.let { tap != null && down.uptimeMillis - it.uptimeMillis < viewConfiguration.doubleTapTimeoutMillis && (down.position - it.position).getDistance() < 100.dp.toPx() } == true
            last = tap.takeIf { !twice }
            if (twice) {
                zoom = if (zoom > 1f) 1f else 3f
                shift = if (zoom > 1f) (Offset(size.width / 2f, size.height / 2f) - down.position) * (zoom - 1) else Offset.Zero
            }
        }
    } }, Alignment.Center) {
        when (val made = image) {
            // Gambar kecilnya sudah ada di memori, jadi tidak perlu menatap layar kosong.
            null -> Thumbs.peek(Thumbs.key(file))?.let { Image(it, file.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } ?: CircularProgressIndicator(color = Color.White)
            else -> made.getOrNull()?.let { Image(it, file.name, Modifier.fillMaxSize().graphicsLayer { scaleX = view.zoom; scaleY = view.zoom; translationX = view.shift.x; translationY = view.shift.y }, contentScale = ContentScale.Fit) } ?: Unshown()
        }
    }
}

@Composable
private fun Unshown() = Column(Modifier.padding(32.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
    Glyph(R.drawable.ic_file, Color(0xFFB9C2CB), 40.dp)
    Muted(t(R.string.no_preview), color = Color(0xFFB9C2CB))
}

/** Gambar sampul video, utuh menurut bentuk aslinya. */
@Composable
private fun Poster(file: FileRec) {
    val context = LocalContext.current
    val media = LocalPulse.current.found?.library?.media?.get(file.path)
    val image by produceState(Thumbs.peek(Thumbs.key(file)), file.path) { value = Thumbs.of(context, file, media, 1024) ?: value }
    image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
}

/** Pemutar bawaan Android. Dilepas begitu tidak terlihat, dan sebelum filenya dihapus. */
@Composable
fun Film(file: FileRec, active: Boolean) {
    val pulse = LocalPulse.current
    var playing by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var at by remember { mutableLongStateOf(0) }
    var length by remember { mutableLongStateOf(pulse.found?.library?.media?.get(file.path)?.durationMs ?: 0) }
    var ratio by remember { mutableFloatStateOf(16f / 9) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    /** Sebelum siap, pemutarnya menolak semua perintah dan menganggapnya kegagalan. */
    var ready by remember { mutableStateOf(false) }
    val stop = { player?.release(); player = null; ready = false; playing = false; started = false }
    if (!active || pulse.working != null || pulse.nav.asking != null) LaunchedEffect(Unit) { stop() }
    DisposableEffect(Unit) { onDispose { stop() } }
    LifecycleResumeEffect(Unit) { onPauseOrDispose { if (!ready) stop() else if (playing) { player?.pause(); playing = false } } }
    LaunchedEffect(playing) { while (playing) { player?.let { at = it.currentPosition.toLong() }; delay(200) } }

    val press = {
        val now = player
        if (now == null) started = true else if (!ready) Unit else if (playing) { now.pause(); playing = false } else { now.start(); playing = true }
    }
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        if (failed) return@Box Unshown()
        if (started) AndroidView({ context ->
            TextureView(context).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        val made = MediaPlayer()
                        player = made
                        try {
                            // Lewat alamatnya, nama yang memuat titik dua dikira alamat internet.
                            FileInputStream(file.path).use { made.setDataSource(it.fd) }
                            made.setSurface(Surface(texture))
                            made.setOnVideoSizeChangedListener { _, w, h -> if (w > 0 && h > 0) ratio = w.toFloat() / h }
                            made.setOnPreparedListener { ready = true; length = it.duration.toLong(); if (muted) it.setVolume(0f, 0f); if (at in 1 until length) it.seekTo(at.toInt()); it.start(); playing = true }
                            made.setOnCompletionListener { playing = false; at = length }
                            made.setOnErrorListener { _, _, _ -> stop(); failed = true; true }
                            made.prepareAsync()
                        } catch (_: IOException) {
                            stop(); failed = true
                        }
                    }
                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean { stop(); return true }
                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                }
            }
        }, Modifier.aspectRatio(ratio)) else Poster(file)
        val says = t(if (playing) R.string.pause else R.string.play)
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = press).semantics { contentDescription = says }, Alignment.Center) {
            if (!playing && (ready || !started)) Box(Modifier.size(72.dp).background(Color(0xB30E1114), CircleShape), Alignment.Center) { Glyph(R.drawable.ic_play, Color.White, 34.dp) }
        }
        if (started) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x990E1114)).padding(horizontal = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Text(duration(at), color = Color.White, style = MaterialTheme.typography.bodySmall)
            val where = t(R.string.position)
            Slider(
                if (length > 0) (at.toFloat() / length).coerceIn(0f, 1f) else 0f, { at = (it * length).toLong(); if (ready) player?.seekTo(at, MediaPlayer.SEEK_CLOSEST) }, Modifier.weight(1f).semantics { contentDescription = where },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color(0x66FFFFFF)),
            )
            Text(duration(length), color = Color.White, style = MaterialTheme.typography.bodySmall)
            IconTap(if (muted) R.drawable.ic_volume_x else R.drawable.ic_volume_2, t(if (muted) R.string.unmute else R.string.mute), Color.White) { muted = !muted; val v = if (muted) 0f else 1f; player?.setVolume(v, v) }
        }
    }
}
