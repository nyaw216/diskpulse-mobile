package io.github.nyaw216.diskpulse

import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollIndicatorState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.nonInteractiveScrollbar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Kind
import io.github.nyaw216.diskpulse.core.Media
import java.text.NumberFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

/** Tanpa isian, teksnya dibaca apa adanya, jadi "10%" tidak dikira penanda isian. */
@Composable fun t(@StringRes id: Int, vararg args: Any) = if (args.isEmpty()) stringResource(id) else stringResource(id, *args)
/** Nama tombol milik Android, dalam bahasa HP-nya. Bahasa DiskPulse bisa berbeda. */
@Composable
fun android(@StringRes id: Int): String {
    val context = LocalContext.current
    val locale = android.content.res.Resources.getSystem().configuration.locales[0]
    return remember(id, locale) { context.inLanguage(locale).getString(id) }
}
@Composable fun many(id: Int, n: Int, vararg args: Any) = pluralStringResource(id, n, *(if (args.isEmpty()) arrayOf(count(n)) else args))
@Composable fun sz(bytes: Long) = io.github.nyaw216.diskpulse.core.size(bytes, LocalLanguage.current)
@Composable fun count(n: Int): String = NumberFormat.getIntegerInstance(LocalLanguage.current).format(n)

/** "3 hari lalu", "7 bulan lalu". */
@Composable
fun ago(time: Long): String {
    val days = ((System.currentTimeMillis() - time) / DAY).toInt()
    return when {
        DateUtils.isToday(time) || days < 0 -> t(R.string.today)
        days < 1 || DateUtils.isToday(time + DAY) -> t(R.string.yesterday)
        days < 45 -> many(R.plurals.days_ago, days)
        days < 365 -> many(R.plurals.months_ago, (days / 30.4).toInt())
        else -> many(R.plurals.years_ago, days / 365)
    }
}

/** Hari yang tertulis di foto: "12 Nov 2026". */
@Composable
fun date(time: Long): String = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(LocalLanguage.current).format(java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault()))

@Composable
fun Glyph(@DrawableRes id: Int, tint: Color = ink.muted, size: Dp = 24.dp, says: String? = null, modifier: Modifier = Modifier) =
    Icon(painterResource(id), says, modifier.size(size), tint)

/** Tombol ikon dengan bidang tekan 48 dp dan nama untuk pembaca layar. */
@Composable
fun IconTap(@DrawableRes id: Int, says: String, tint: Color = ink.text, enabled: Boolean = true, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(48.dp), enabled) { Glyph(id, if (enabled) tint else ink.muted.copy(alpha = .5f), says = says) }

/** Angka utama sebuah layar. Selalu satu baris: di huruf besar ia mengecil, bukan terpotong. */
@Composable
fun Big(text: String, modifier: Modifier = Modifier, color: Color = ink.text) =
    BasicText(text, modifier, MaterialTheme.typography.displaySmall.copy(color = color), maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(24.sp, MaterialTheme.typography.displaySmall.fontSize, 1.sp))

@Composable
fun Heading(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) =
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        action?.invoke()
    }

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE, color: Color = ink.muted, align: TextAlign? = null) =
    Text(text, modifier, color, maxLines = maxLines, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, textAlign = align)

/** Lembar tempat daftar. Di tema terang dibatasi garis halus, di tema gelap cukup beda warna. */
@Composable
fun Sheet(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.large, ink.sheet, border = if (ink.dark) null else BorderStroke(1.dp, ink.line)) { Column(content = content) }

@Composable fun Split(inset: Dp = 16.dp) = HorizontalDivider(Modifier.padding(start = inset), color = ink.line.copy(alpha = if (ink.dark) .55f else .8f))

@Composable
fun Tile(@DrawableRes icon: Int, tint: Color = ink.text) =
    Box(Modifier.size(40.dp).background(ink.raised, RoundedCornerShape(10.dp)), Alignment.Center) { Glyph(icon, tint, 22.dp) }

/** Judul, keterangan, dan ukuran di kanan. Bila huruf HP besar, ukurannya turun ke bawah judul supaya keduanya tetap terbaca. */
@Composable
fun RowScope.Words(title: String, sub: String?, size: String?, subColor: Color = ink.muted, file: Boolean = false, answer: Boolean = false) {
    val stacked = LocalDensity.current.fontScale >= 1.3f
    Column(Modifier.weight(1f)) {
        Text(title, maxLines = if (file && !stacked) 1 else 3, overflow = if (file && !stacked) TextOverflow.MiddleEllipsis else TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        if (stacked && size != null) Text(size, style = MaterialTheme.typography.titleMedium)
        if (sub != null) Muted(sub, if (answer) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier, color = subColor, maxLines = if (stacked || answer) Int.MAX_VALUE else 3)
    }
    if (!stacked && size != null) Text(size, maxLines = 1, style = MaterialTheme.typography.titleMedium)
}

/** Baris daftar: gambar, judul, keterangan, ukuran, lalu isi di kanan. `file`: judulnya nama file, jadi akhirannya selalu terlihat. `answer`: keterangannya jawaban atas yang baru ditekan, jadi ditulis utuh dan dibacakan. */
@Composable
fun Line(
    title: String, modifier: Modifier = Modifier, sub: String? = null, subColor: Color = ink.muted, size: String? = null, file: Boolean = false, inset: Dp = 16.dp, answer: Boolean = false,
    leading: (@Composable () -> Unit)? = null, trailing: (@Composable RowScope.() -> Unit)? = null, onClickLabel: String? = null, onClick: (() -> Unit)? = null,
) = Row(
    (if (onClick != null) modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick) else modifier).fillMaxWidth().heightIn(min = 64.dp).padding(start = inset, end = if (trailing != null) 4.dp else inset, top = 10.dp, bottom = 10.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    leading?.invoke()
    Words(title, sub, size, subColor, file, answer)
    trailing?.invoke(this)
}

/** `part`: baru sebagian isinya yang tercentang. */
@Composable
fun Check(checked: Boolean, says: String, modifier: Modifier = Modifier, part: Boolean = false, color: Color = ink.green, onColor: Color = ink.onGreen, change: (Boolean) -> Unit) = Box(
    modifier.size(48.dp).triStateToggleable(if (checked) ToggleableState.On else if (part) ToggleableState.Indeterminate else ToggleableState.Off, role = Role.Checkbox) { change(!checked) }.semantics { contentDescription = says }, Alignment.Center,
) { CheckMark(checked, color, onColor, part = part) }

@Composable
fun CheckMark(checked: Boolean, color: Color = ink.green, onColor: Color = ink.onGreen, edge: Color = ink.muted, part: Boolean = false) = Box(
    Modifier.size(24.dp).background(if (checked || part) color else Color.Transparent, RoundedCornerShape(7.dp)).border(2.dp, if (checked || part) color else edge, RoundedCornerShape(7.dp)), Alignment.Center,
) { if (checked || part) Glyph(if (checked) R.drawable.ic_check else R.drawable.ic_minus, onColor, 18.dp) }

/** Tombol utama. Paling banyak satu per layar; merah hanya untuk menghapus file pribadi. */
@Composable
fun Primary(text: String, modifier: Modifier = Modifier, red: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick, modifier.heightIn(min = 56.dp), enabled, RoundedCornerShape(14.dp),
    ButtonDefaults.buttonColors(if (red) ink.red else ink.green, if (red) ink.onRed else ink.onGreen, ink.raised, ink.muted), contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
) { Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge) }

@Composable
fun Secondary(text: String, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, tint: Color = ink.text, enabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick, modifier.heightIn(min = 48.dp), enabled, RoundedCornerShape(12.dp),
    ButtonDefaults.buttonColors(ink.raised, ink.text, ink.raised, ink.muted), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
) {
    if (icon != null) { Glyph(icon, tint, 20.dp); Spacer(Modifier.width(8.dp)) }
    Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
}

@Composable
fun Quiet(text: String, modifier: Modifier = Modifier, color: Color = ink.greenText, enabled: Boolean = true, onClick: () -> Unit) =
    TextButton(onClick, modifier.heightIn(min = 48.dp), enabled, colors = ButtonDefaults.textButtonColors(contentColor = color)) { Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall) }

/** Batang penyimpanan: terpakai, yang bisa dibersihkan, lalu kosong. */
@Composable
fun StorageBar(used: Long, clean: Long, total: Long, modifier: Modifier = Modifier) {
    val (track, usedColor, green, edge) = listOf(ink.raised, ink.used, ink.green, ink.line)
    Canvas(modifier.fillMaxWidth().height(20.dp)) {
        val round = CornerRadius(8.dp.toPx())
        drawRoundRect(track, cornerRadius = round)
        val gap = 2.dp.toPx()
        clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, round)) }) {
            val whole = (used.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f) * size.width
            // Sekecil apa pun, yang hijau tetap terlihat.
            val part = if (clean <= 0) 0f else (clean.toFloat() / total.coerceAtLeast(1) * size.width).coerceIn(4.dp.toPx().coerceAtMost(whole), whole)
            drawRect(usedColor, size = Size((whole - part - (if (part > 0) gap else 0f)).coerceAtLeast(0f), size.height))
            if (part > 0) drawRect(green, Offset(whole - part, 0f), Size(part, size.height))
        }
        drawRoundRect(edge, cornerRadius = round, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
    }
}

/** Keadaan kosong, gagal, atau butuh izin: satu kalimat dan paling banyak satu tombol. */
@Composable
fun Blank(@DrawableRes icon: Int, title: String, text: String? = null, modifier: Modifier = Modifier, tint: Color = ink.muted, action: (@Composable () -> Unit)? = null) =
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).background(ink.raised, RoundedCornerShape(22.dp)), Alignment.Center) { Glyph(icon, tint, 34.dp) }
        Text(title, Modifier.semantics { heading() }, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
        if (text != null) Text(text, Modifier.widthIn(max = 420.dp), ink.muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        action?.let { Box(Modifier.padding(top = 8.dp)) { it() } }
    }

/** Rincian yang baru dibuka digulir sampai terbaca. Hanya saat ditekan, supaya daftar tidak melompat ketika digulir. */
class Reveal(private val scope: CoroutineScope) {
    val into = BringIntoViewRequester()
    fun soon() { scope.launch { delay(320); into.bringIntoView() } }
}
@Composable fun rememberReveal(): Reveal { val scope = rememberCoroutineScope(); return remember { Reveal(scope) } }

fun iconOf(kind: Kind): Int = when (kind) {
    Kind.VIDEO -> R.drawable.ic_file_video
    Kind.PHOTO -> R.drawable.ic_file_image
    Kind.AUDIO -> R.drawable.ic_file_audio
    Kind.DOCUMENT -> R.drawable.ic_file_text
    Kind.ARCHIVE -> R.drawable.ic_file_archive
    Kind.APK -> R.drawable.ic_package
    Kind.OTHER -> R.drawable.ic_file
}

/** Gambar yang disusulkan. Barisnya bisa berganti isi, jadi gambar milik isi yang lama tidak boleh tertinggal. */
@Composable
private fun loaded(id: String, load: suspend () -> ImageBitmap?): ImageBitmap? = key(id) { produceState(Thumbs.peek(id), id) { if (value == null) value = load() }.value }

/** Gambar kecil foto atau video; jenis lain memakai ikonnya. */
@Composable
fun Thumb(file: FileRec, media: Media?, modifier: Modifier = Modifier, iconSize: Dp = 28.dp) {
    val context = LocalContext.current
    val image = loaded(Thumbs.key(file)) { Thumbs.of(context, file, media) }
    Box(modifier.background(ink.raised), Alignment.Center) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Glyph(iconOf(file.kind), size = iconSize)
        // Dari gambarnya saja, video tidak bisa dibedakan dari foto.
        if (image != null && file.kind == Kind.VIDEO) Box(Modifier.size(24.dp).background(Color(0xB30E1114), CircleShape), Alignment.Center) { Glyph(R.drawable.ic_play, Color.White, 13.dp) }
    }
}

@Composable
fun AppIcon(pkg: String, size: Dp = 40.dp, missing: @Composable () -> Unit = { Tile(R.drawable.ic_package) }) {
    val context = LocalContext.current
    val image = loaded("app:$pkg") { Thumbs.icon(context, pkg) }
    Box(Modifier.size(size), Alignment.Center) { image?.let { Image(it, null, Modifier.fillMaxSize()) } ?: missing() }
}

/** Memudar di tepi bawah selama masih ada lanjutannya, supaya yang terpotong tidak disangka sudah habis. Dipasang sebelum `verticalScroll`. */
fun Modifier.fades(scroll: ScrollState, color: Color) = drawWithContent {
    drawContent()
    val high = 40.dp.toPx()
    if (scroll.canScrollForward) drawRect(Brush.verticalGradient(listOf(color.copy(alpha = 0f), color), size.height - high, size.height), Offset(0f, size.height - high), Size(size.width, high))
}

/** Batang tipis di tepi kanan: seberapa panjang daftarnya, dan sudah sampai mana. Hanya ada bila isinya tidak muat selayar. */
@Composable
fun Modifier.bar(state: ScrollableState): Modifier {
    // Panjang `ScrollState` sudah pasti; yang ditaksir hanya daftar.
    val length = remember(state) { state.scrollIndicatorState?.let { if (state is ScrollState) it else Length(it, state) } } ?: return this
    return nonInteractiveScrollbar(length, Orientation.Vertical, ink.muted, isFadeEnabled = false)
}

/** Daftar dua kolom yang berjudul ditaksir terlalu pendek, sehingga batangnya hilang padahal masih ada lanjutannya. */
private class Length(private val guess: ScrollIndicatorState, private val list: ScrollableState) : ScrollIndicatorState by guess {
    override val contentSize: Int get() = maxOf(guess.contentSize, guess.scrollOffset + guess.viewportSize + if (list.canScrollForward) guess.viewportSize / 4 else 0)
}

/** Papan ketik menutupi bilah pilihan di bawah. Ia menyingkir begitu daftarnya digeser atau ada yang dicentang. */
@Composable
fun KeysAway(list: LazyGridState) {
    val pulse = LocalPulse.current
    val focus = LocalFocusManager.current
    LaunchedEffect(list) {
        merge(snapshotFlow { pulse.picked.size }.drop(1), list.interactionSource.interactions.filter { it is DragInteraction.Start }).collect { focus.clearFocus() }
    }
}

/** Tarik ke bawah untuk memeriksa ulang. `busy`: yang ditunggu sebelum tandanya hilang. */
@Composable
fun Fresh(busy: () -> Boolean, again: () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val state = rememberPullToRefreshState()
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(pulled) {
        if (!pulled) return@LaunchedEffect
        again()
        delay(500) // Yang selesai seketika pun sempat terlihat.
        snapshotFlow(busy).first { !it }
        pulled = false
    }
    PullToRefreshBox(pulled, { pulled = true }, modifier, state, indicator = { PullToRefreshDefaults.Indicator(state, pulled, Modifier.align(Alignment.TopCenter), ink.sheet, ink.greenText) }, content = content)
}

/** `Blank` sehalaman penuh. Bisa digulir, supaya tetap bisa ditarik untuk memeriksa ulang dan tidak terpotong di huruf besar. */
@Composable
fun BlankPage(@DrawableRes icon: Int, title: String, text: String? = null, tint: Color = ink.muted) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { Blank(icon, title, text, tint = tint) }

/** Bidang bawah yang selalu terlihat, tempat tombol utama halaman. */
@Composable
fun BottomBar(content: @Composable ColumnScope.() -> Unit) = Surface(color = ink.canvas) {
    Column { HorizontalDivider(color = ink.line); Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), content = content) }
}

@Composable
fun Pill(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.background(Color(0xCC0E1114), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp), Color.White, maxLines = 1, style = MaterialTheme.typography.labelSmall)
