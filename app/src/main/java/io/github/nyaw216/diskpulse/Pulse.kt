package io.github.nyaw216.diskpulse

import android.app.Application
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.setValue
import io.github.nyaw216.diskpulse.core.Bytes
import io.github.nyaw216.diskpulse.core.Claims
import io.github.nyaw216.diskpulse.core.CleanItem
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Group
import io.github.nyaw216.diskpulse.core.Guard
import io.github.nyaw216.diskpulse.core.History
import io.github.nyaw216.diskpulse.core.Item
import io.github.nyaw216.diskpulse.core.Job
import io.github.nyaw216.diskpulse.core.Kept
import io.github.nyaw216.diskpulse.core.Kind
import io.github.nyaw216.diskpulse.core.Library
import io.github.nyaw216.diskpulse.core.Look
import io.github.nyaw216.diskpulse.core.Mode
import io.github.nyaw216.diskpulse.core.Outcome
import io.github.nyaw216.diskpulse.core.Page
import io.github.nyaw216.diskpulse.core.Remover
import io.github.nyaw216.diskpulse.core.Repeats
import io.github.nyaw216.diskpulse.core.Restored
import io.github.nyaw216.diskpulse.core.Target
import io.github.nyaw216.diskpulse.core.Trashed
import io.github.nyaw216.diskpulse.core.WaPart
import io.github.nyaw216.diskpulse.core.cleanables
import io.github.nyaw216.diskpulse.core.duplicates
import io.github.nyaw216.diskpulse.core.everyFile
import io.github.nyaw216.diskpulse.core.isOffLimits
import io.github.nyaw216.diskpulse.core.latestBackups
import io.github.nyaw216.diskpulse.core.oldDownloads
import io.github.nyaw216.diskpulse.core.repeats
import io.github.nyaw216.diskpulse.core.scan
import io.github.nyaw216.diskpulse.core.whatsApps
import java.io.File
import java.nio.ByteBuffer
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val BIG = 100_000_000L

/** Hasil satu pemindaian. Tidak pernah diubah; setelah menghapus, semuanya dipindai ulang supaya angkanya pasti cocok. */
class Found(
    val volumes: List<Volume>,
    val library: Library,
    val trash: List<Trashed>,
    val guard: Guard,
    /** Isi WhatsApp yang boleh dihapus, per aplikasi. */
    val whatsApps: Map<String, Map<WaPart, List<FileRec>>>,
    val downloads: List<Group>,
    val clean: List<CleanItem>,
    val claims: Claims,
    val at: Long,
) {
    val videos: List<FileRec>
    val photos: List<FileRec>
    val documents: List<FileRec> = library.files.filter { it.kind == Kind.DOCUMENT && !it.isOffLimits() }.sortedByDescending { it.size }
    /** Kurang dari sepersepuluh yang kosong: HP mulai melambat, dan "sudah bersih" bukan kabar yang benar. */
    val tight: Boolean = volumes.sumOf { it.free } < volumes.sumOf { it.total } / 10
    val big: List<FileRec> = library.files.filter { it.size >= BIG }.sortedByDescending { it.size }.take(200)

    init {
        val mine = library.files.filter { (it.kind == Kind.VIDEO || it.kind == Kind.PHOTO) && !it.isOffLimits() }
        videos = mine.filter { it.kind == Kind.VIDEO }.sortedByDescending { it.size }
        photos = mine.filter { it.kind == Kind.PHOTO && !it.folder.path.contains("Stickers", ignoreCase = true) }.sortedByDescending { it.size }
    }

    /** Tab dengan isi terbanyak, untuk yang masih butuh ruang. */
    val largest: Pair<FilesTab, List<FileRec>>? = listOf(FilesTab.VIDEO to videos, FilesTab.PHOTO to photos).filter { it.second.isNotEmpty() }.maxByOrNull { (_, files) -> files.sumOf { it.size } }
}

/** Yang sedang dihapus atau dikembalikan. */
class Working(/** Null saat mengembalikan dari Sampah. */ val mode: Mode?, val total: Int) {
    val begun = android.os.SystemClock.uptimeMillis()
    var done by mutableIntStateOf(0)
    var stopping by mutableStateOf(false)
}

/** Hasil yang ditampilkan setelah selesai. `cacheAllowed` null bila cache aplikasi tidak ikut. `space` seluruh penyimpanannya. */
class Report(val job: Job?, val cacheAllowed: Boolean?, val before: Long, val after: Long, val space: Long, val cache: Long = 0, val interrupted: Boolean = false)

class Pulse(private val app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val prefs = Prefs(app)
    val history by lazy { History(File(app.filesDir, "history.txt")) }

    var theme by mutableStateOf(prefs.theme)
    var started by mutableStateOf(prefs.started)
    var filesAllowed by mutableStateOf(canReadFiles())
        private set
    var usageAllowed by mutableStateOf(canReadUsage(app))
        private set

    var volumes by mutableStateOf(volumes(app))
        private set
    /** Penyimpanan yang dilihat, atau null untuk semuanya. */
    var chosen by mutableStateOf(volumes.firstOrNull()?.id)
        private set
    /** Nama kartu yang dicabut saat dipakai. */
    var unplugged by mutableStateOf<String?>(null)

    var found by mutableStateOf<Found?>(null)
        private set
    var apps by mutableStateOf<List<AppInfo>?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var checkedFiles by mutableIntStateOf(0)
        private set
    /** Null selama isinya masih dibandingkan. */
    var moments by mutableStateOf<Repeats?>(null)
        private set
    var momentsProgress by mutableStateOf<Float?>(null)
        private set
    var twins by mutableStateOf<List<Group>?>(null)
        private set
    /** 0 sampai 1 selama mencari file kembar. */
    var twinsProgress by mutableStateOf<Float?>(null)
        private set

    var working by mutableStateOf<Working?>(null)
        private set
    var report by mutableStateOf<Report?>(null)
    var restoring by mutableStateOf(false)
        private set
    var cacheCleared by mutableLongStateOf(prefs.cacheCleared)
        private set
    /** Aktivitas harus membuka jendela pembersihan cache milik Android. */
    var askCache by mutableStateOf(false)
    /** Naik setiap riwayat berubah, supaya halamannya ikut. */
    var historyVersion by mutableIntStateOf(0)
        private set

    val nav = Nav()
    /** Baru saja menghapus dan daftarnya belum dihitung ulang, jadi belum ada yang boleh dihapus lagi. */
    var settling by mutableStateOf(false)
        private set
    /** Yang sudah disimpan di mode geser. */
    val kept by lazy { Kept(File(app.filesDir, "kept.bin")) }
    /** File yang dicentang di halaman yang sedang dibuka, menurut alamatnya. */
    val picked = mutableStateMapOf<String, FileRec>()
    val cleanOff = mutableStateSetOf<String>()
    val cleanOn = mutableStateSetOf<String>()

    private var checkJob: kotlinx.coroutines.Job? = null
    private var twinsJob: kotlinx.coroutines.Job? = null
    private var cacheBefore = 0L
    private var cleanedFrom: Found? = null
    private var cacheJob: Job? = null
    /** Isi yang sudah pernah dibaca tidak dibaca lagi selama filenya tidak berubah. */
    private val hashes = ConcurrentHashMap<String, ByteBuffer>()
    private val looks = ConcurrentHashMap<String, Look>()
    private var catchUp: kotlinx.coroutines.Job? = null

    init {
        app.getSystemService(StorageManager::class.java).registerStorageVolumeCallback(app.mainExecutor, object : StorageManager.StorageVolumeCallback() {
            override fun onStateChanged(volume: StorageVolume) = volumesChanged()
        })
        catchUp()
    }

    /** Pekerjaan yang terputus dicocokkan dengan isi disk. Yang ada di kartu menunggu sampai kartunya terpasang lagi. */
    private fun catchUp() {
        val roots = volumes.map { it.root }
        catchUp = scope.launch {
            val settled = withContext(Dispatchers.IO) { history.reconcile(PhoneDisk, roots, System.currentTimeMillis()).also { history.forget(System.currentTimeMillis() - 90 * DAY) } }
            historyVersion++
            // Aplikasinya tertutup di tengah jalan, jadi hasilnya belum pernah dilihat.
            if (working == null && report == null) settled.firstOrNull { it.items.isNotEmpty() }?.let { report = Report(it, null, it.freeBefore, it.freeBefore, 0, interrupted = true) }
        }
    }

    /** Ruang kosong dan kartu yang terpasang bisa berubah kapan saja, juga karena aplikasi lain. */
    fun volumesChanged() {
        val before = volumes
        volumes = volumes(app)
        if (working == null && !restoring && volumes.any { new -> before.none { it.id == new.id } }) catchUp()
        val gone = before.filter { old -> volumes.none { it.id == old.id } }
        if (gone.isEmpty()) return
        gone.firstOrNull { chosen == it.id || chosen == null && found?.volumes?.any { v -> v.id == it.id } == true }?.let {
            unplugged = it.name
            choose(volumes.firstOrNull()?.id)
        }
    }

    /** Dipanggil tiap aplikasi kembali ke depan: izin, kartu, atau isinya bisa berubah selama ditinggal. */
    fun resumed() {
        val files = canReadFiles()
        val usage = canReadUsage(app)
        val changed = files != filesAllowed || usage != usageAllowed
        // Panduannya sudah selesai dipakai: kembali ke halaman yang tadi memintanya.
        if (usage && !usageAllowed && nav.over.lastOrNull() == Over.Help(Topic.USAGE)) back()
        filesAllowed = files
        usageAllowed = usage
        volumesChanged()
        if (!files) {
            checkJob?.cancel()
            checking = false
            settling = false
            forget()
        }
        if (!started || working != null || askCache) return
        val stale = found.let { it == null || System.currentTimeMillis() - it.at > 5 * 60_000 }
        if (changed || files && stale && picked.isEmpty() && !checking && twinsJob?.isActive != true) check() else loadApps()
    }

    fun start() {
        prefs.started = true
        started = true
        check()
    }

    fun choose(id: String?) {
        chosen = id
        nav.diskAt = ""
        forget()
        check()
    }

    /** Isi penyimpanan yang tadi tidak boleh tampil, apalagi dihapus, di bawah nama yang baru. */
    private fun forget() {
        found = null
        moments = null
        twins = null
        clearPicks()
        nav.asking = null
        nav.cleaning = null
    }

    fun clearPicks() = picked.clear()

    fun saveKept() { scope.launch(Dispatchers.IO) { kept.save() } }

    /** Ketukan beruntun jangan sampai membuka konfirmasi kedua untuk file yang sedang dihapus. */
    private val idle get() = working == null && !askCache && !settling && report == null
    fun ask(what: Asking) { if (idle) nav.asking = what }
    fun ask(what: Cleaning) { if (idle) nav.cleaning = what }

    fun check() {
        checkJob?.cancel()
        twinsJob?.cancel()
        twinsProgress = null
        volumes = volumes(app)
        loadApps()
        if (!filesAllowed) return
        val look = volumes.filter { chosen == null || it.id == chosen }
        checking = true
        checkedFiles = 0
        checkJob = scope.launch {
            val result = try {
                withContext(Dispatchers.IO) { analyse(look, { !isActive }) { files -> checkedFiles = files } }
            } catch (_: RuntimeException) {
                null // Kartu dicabut atau izin ditarik di tengah pemeriksaan.
            } catch (_: OutOfMemoryError) {
                null // Susunan file yang sengaja dibuat berlebihan tidak boleh menutup aplikasi.
            }
            // Membandingkan gambar bisa lama, jadi halaman lain tidak menunggunya. Yang sudah pernah dibaca selesai seketika, supaya daftarnya tidak berkedip.
            momentsProgress = 0f
            val more = result?.let { async(Dispatchers.IO) { repeats(it.library, it.claims) { files -> looksOf(files, { !isActive }) { done -> momentsProgress = done } } } }
            val quick = more?.let { withTimeoutOrNull(400) { it.await() } }
            ensureActive()
            checking = false
            settling = false
            failed = result == null
            if (result == null) return@launch
            found = result
            moments = quick
            twins = null
            if (picked.isNotEmpty()) {
                // Yang tidak tampil lagi di kelompoknya tidak boleh tetap terpilih. Kembaran belum dihitung ulang, jadi belum ada yang menjamin satu salinan tinggal.
                val shown = when (nav.files) {
                    FilesTab.TWINS -> emptyList()
                    FilesTab.MOMENTS -> quick?.let { it.moments.flatten() + it.shortClips }.orEmpty().map { it.file }
                    FilesTab.DOWNLOADS -> result.downloads.flatten().map { it.file }
                    else -> result.library.files
                }
                // Begitu juga yang sudah tidak ada atau berubah.
                val still = shown.associateBy { it.path }
                for ((path, old) in picked.toMap()) still[path].let { if (it == null || it.size != old.size) picked.remove(path) else picked[path] = it }
            }
            if (quick == null) moments = more?.await()
        }
    }

    private fun analyse(look: List<Volume>, cancelled: () -> Boolean, progress: (Int) -> Unit): Found {
        var before = 0
        val scans = look.map { volume -> scan(PhoneDisk, volume.root, cancelled) { files, _ -> progress(before + files) }.also { before += it.root.count } }
        val roots = scans.map { it.root }
        val whatsApps = whatsApps(roots)
        val guard = Guard(look.map { it.root }, prefs.locked, latestBackups(whatsApps))
        val sent = whatsApps.associate { app -> app.pkg to app.parts.mapValues { (_, files) -> files.filter { guard.refuses(it.path, false) == null } }.filterValues { it.isNotEmpty() } }
        val files = roots.flatMap { it.everyFile() }.filter { guard.refuses(it.path, automatic = false) == null }
        val library = Library(roots, files, mediaIndex(app), System.currentTimeMillis(), ZoneId.systemDefault())
        val claims = Claims()
        val downloads = oldDownloads(library, claims, packages(app), PhoneArchives(app))
        val trash = scans.flatMap { it.trash }
        return Found(volumes(app).filter { v -> look.any { it.id == v.id } }, library, trash, guard, sent, downloads, cleanables(roots, trash, downloads, guard, packages(app, kept = true)::containsKey), claims, library.now)
    }

    /** Tiga gambar sekaligus: cukup cepat, dan tetap muat di HP bermemori kecil. */
    private fun looksOf(files: List<FileRec>, cancelled: () -> Boolean, progress: (Float) -> Unit): Map<FileRec, Look> = runBlocking(Dispatchers.IO.limitedParallelism(3)) {
        val done = AtomicInteger()
        files.map { file ->
            async {
                val key = "${file.size}|${file.modified}|${file.path}"
                (looks[key] ?: if (cancelled()) null else look(file)?.also { looks[key] = it }).also { progress(done.incrementAndGet().toFloat() / files.size) }?.let { file to it }
            }
        }.awaitAll().filterNotNull().toMap()
    }

    fun loadApps() {
        scope.launch { apps = withContext(Dispatchers.IO) { apps(app) } }
    }

    /** Membaca isi file butuh waktu, jadi baru dimulai saat halamannya dibuka. */
    fun findTwins() {
        val from = found ?: return
        if (twins != null || twinsJob?.isActive == true) return
        twinsProgress = 0f
        twinsJob = scope.launch {
            // Yang disarankan di Beruntun harus sudah pasti, supaya tidak semua salinan ikut disarankan.
            checkJob?.join()
            if (found !== from) return@launch
            val result = withContext(Dispatchers.IO) {
                duplicates(from.library, from.claims, object : Bytes { override fun open(file: FileRec) = File(file.path).inputStream() }, hashes, { !isActive }) { done, total -> if (total > 0) twinsProgress = done.toFloat() / total }
            }
            ensureActive()
            twins = result
            twinsProgress = null
        }
    }

    private fun Found.free() = volumes.sumOf { freeSpace(it.root) }
    private val Found.space get() = volumes.sumOf { it.total }

    private suspend fun delete(from: Found, targets: List<Target>, mode: Mode, page: Page): Job {
        val now = Working(mode, targets.size)
        working = now
        // Pemutar video melepas filenya saat `working` terisi; tanpa itu ruangnya baru kembali setelah pratinjau ditutup.
        kotlinx.coroutines.yield()
        catchUp?.join()
        return withContext(Dispatchers.IO) {
            // Folder yang dikunci setelah pemeriksaan pun harus berlaku.
            Remover(PhoneDisk, PhoneTrash(app), history, volumes.map { it.root }, { from.free() }, lanes = 4).run(from.guard.with(prefs.locked), mode, page, targets, { now.stopping }) { done, _ -> now.done = done }
        }
    }

    fun remove(targets: List<Target>, mode: Mode, page: Page) {
        val from = found
        if (working != null || from == null) return
        scope.launch {
            val job = delete(from, targets, mode, page)
            finish(Report(job, null, job.freeBefore, job.freeAfter ?: job.freeBefore, from.space))
        }
    }

    /** Yang dicentang di Bersihkan. Jendela cache milik Android dibuka paling akhir. */
    fun clean(items: List<CleanItem>, cache: Boolean) {
        val from = found
        if (working != null || askCache || from == null) return
        cleanedFrom = from
        scope.launch {
            cacheBefore = withContext(Dispatchers.IO) { from.free() }
            val targets = items.flatMap { it.targets }
            cacheJob = if (targets.isEmpty()) null else delete(from, targets, Mode.PERMANENT, Page.CLEAN)
            if (cache) {
                working = null
                askCache = true
            } else {
                finish(Report(cacheJob, null, cacheBefore, cacheJob?.freeAfter ?: cacheBefore, from.space))
            }
        }
    }

    fun cacheAnswered(allowed: Boolean) {
        askCache = false
        val from = cleanedFrom ?: return
        if (allowed) { cacheCleared = System.currentTimeMillis(); prefs.cacheCleared = cacheCleared }
        scope.launch {
            val after = withContext(Dispatchers.IO) {
                if (allowed) kotlinx.coroutines.delay(700) // Android selesai menghapus sesaat setelah jendelanya tertutup.
                val after = from.free()
                if (allowed) {
                    val now = System.currentTimeMillis()
                    val job = Job(maxOf(now, (history.jobs.firstOrNull()?.id ?: 0) + 1), now, Mode.PERMANENT, Page.APP_CACHE, cacheJob?.freeAfter ?: cacheBefore, emptyList())
                    history.begin(job)
                    history.finish(job, now, after)
                }
                after
            }
            finish(Report(cacheJob, allowed, cacheBefore, after, from.space, after - (cacheJob?.freeAfter ?: cacheBefore)))
        }
    }

    private fun finish(result: Report) {
        working = null
        historyVersion++
        clearPicks()
        cleanOn.clear()
        nav.asking = null
        nav.cleaning = null
        settling = true
        report = result
        check()
    }

    /** Mengembalikan dari Sampah. `done` menerima jumlah yang kembali dan kegagalan terakhir. */
    fun restore(job: Job, items: List<Item>, done: (Int, Restored?) -> Unit) {
        if (restoring || working != null) return
        restoring = true
        val wanted = items.filter { it.outcome == Outcome.DONE && !it.restored }
        val now = Working(null, wanted.size)
        if (wanted.size > 1) working = now
        scope.launch {
            val remover = Remover(PhoneDisk, PhoneTrash(app), history, volumes.map { it.root }, { 0 }, lanes = 4)
            val results = withContext(Dispatchers.IO) { remover.restore(job, wanted, { now.stopping }) { now.done = it } }
            historyVersion++
            restoring = false
            working = null
            done(results.count { it is Restored.Back }, results.lastOrNull { it !is Restored.Back })
            check()
        }
    }

    fun lock(path: String, on: Boolean) {
        prefs.locked = if (on) prefs.locked + path else prefs.locked - path
        clearPicks()
        check()
    }
}
