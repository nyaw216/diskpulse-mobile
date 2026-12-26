package io.github.nyaw216.diskpulse

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.os.CancellationSignal
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Kind
import io.github.nyaw216.diskpulse.core.Look
import io.github.nyaw216.diskpulse.core.Media
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

/** Gambar kecil di memori, paling banyak seperdelapan jatah memori aplikasi. */
object Thumbs {
    private val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    private val gate = Dispatchers.IO.limitedParallelism(4)

    fun clear() = cache.evictAll()
    fun peek(key: String): ImageBitmap? = cache[key]

    private suspend fun keep(key: String, make: (CancellationSignal) -> Bitmap?): ImageBitmap? = withContext(gate) {
        cache[key]?.let { return@withContext it }
        val signal = CancellationSignal()
        val stop = coroutineContext.job.invokeOnCompletion { if (it is CancellationException) signal.cancel() }
        try {
            make(signal)?.asImageBitmap()?.also { cache.put(key, it) }
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null // Format rusak atau tidak dikenal, dan pembatalan saat digulir cepat.
        } catch (_: OutOfMemoryError) {
            null // Gambar yang mengaku berukuran raksasa.
        } finally {
            stop.dispose()
        }
    }

    fun key(file: FileRec) = file.path + ":" + file.modified

    suspend fun of(context: Context, file: FileRec, media: Media?, side: Int = 320): ImageBitmap? = keep(if (side == 320) key(file) else key(file) + "@$side") { signal ->
        val size = Size(side, side)
        val video = file.kind == Kind.VIDEO
        if (!video && file.kind != Kind.PHOTO) return@keep null
        if (media != null) try {
            return@keep context.contentResolver.loadThumbnail(ContentUris.withAppendedId(if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, media.id), size, signal)
        } catch (_: IOException) {
            // Android kadang tidak bisa menyimpan gambar kecilnya, padahal filenya terbaca. Dibuat langsung dari filenya.
        }
        if (video) ThumbnailUtils.createVideoThumbnail(File(file.path), size, signal) else ThumbnailUtils.createImageThumbnail(File(file.path), size, signal)
    }

    suspend fun icon(context: Context, pkg: String): ImageBitmap? = keep("app:$pkg") { appIcon(context, pkg, 128) }
}

/** Gambar penuh untuk layar pratinjau, tidak lebih besar dari `side`. */
fun picture(path: String, side: Int): Bitmap? = try {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { decoder, info, _ ->
        val large = maxOf(info.size.width, info.size.height)
        if (large > side) decoder.setTargetSize((info.size.width.toLong() * side / large).toInt().coerceAtLeast(1), (info.size.height.toLong() * side / large).toInt().coerceAtLeast(1))
    }
} catch (_: IOException) {
    null
} catch (_: RuntimeException) {
    null
} catch (_: OutOfMemoryError) {
    null
}

/** Gambar diringkas menjadi 16 × 16 petak. */
private const val SIDE = 16

/** Isi gambar secara garis besar, dan ketajamannya menurut selisih tiap titik dengan tetangganya (varians Laplacian). Video dinilai dari awal rekamannya. */
fun look(file: FileRec): Look? {
    val image = try {
        if (file.kind == Kind.VIDEO) MediaMetadataRetriever().use { it.setDataSource(file.path); it.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 320) } ?: return null
        else ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(file.path))) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / 640).coerceAtLeast(1))
        }
    } catch (_: Exception) {
        return null
    } catch (_: OutOfMemoryError) {
        return null
    }
    val (w, h) = image.width to image.height
    val pixels = IntArray(w * h).also { image.getPixels(it, 0, w, 0, 0, w, h) }
    image.recycle()
    if (w < SIDE || h < SIDE) return null
    val gray = IntArray(w * h) { val c = pixels[it]; ((c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114) / 1000 }
    var sum = 0.0
    var squares = 0.0
    for (y in 1 until h - 1) for (x in 1 until w - 1) {
        val at = y * w + x
        val edge = (4 * gray[at] - gray[at - 1] - gray[at + 1] - gray[at - w] - gray[at + w]).toDouble()
        sum += edge
        squares += edge * edge
    }
    val n = (w - 2.0) * (h - 2.0)
    val (total, points) = LongArray(SIDE * SIDE) to IntArray(SIDE * SIDE)
    for (y in 0 until h) for (x in 0 until w) (y * SIDE / h * SIDE + x * SIDE / w).let { total[it] += gray[y * w + x].toLong(); points[it]++ }
    return Look(squares / n - (sum / n) * (sum / n), IntArray(SIDE * SIDE) { (total[it] / points[it]).toInt() })
}
