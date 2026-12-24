package io.github.nyaw216.diskpulse

import android.app.Application
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.setValue
import io.github.nyaw216.diskpulse.core.Bytes
import io.github.nyaw216.diskpulse.core.Claims
import io.github.nyaw216.diskpulse.core.CleanItem
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Folder
import io.github.nyaw216.diskpulse.core.Group
import io.github.nyaw216.diskpulse.core.Guard
import io.github.nyaw216.diskpulse.core.History
import io.github.nyaw216.diskpulse.core.Item
import io.github.nyaw216.diskpulse.core.Job
import io.github.nyaw216.diskpulse.core.Kind
import io.github.nyaw216.diskpulse.core.Library
import io.github.nyaw216.diskpulse.core.Mode
import io.github.nyaw216.diskpulse.core.Outcome
import io.github.nyaw216.diskpulse.core.Page
import io.github.nyaw216.diskpulse.core.Remover
import io.github.nyaw216.diskpulse.core.Repeats
import io.github.nyaw216.diskpulse.core.Restored
import io.github.nyaw216.diskpulse.core.Target
import io.github.nyaw216.diskpulse.core.Trashed
import io.github.nyaw216.diskpulse.core.WhatsApp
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
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val BIG = 100_000_000L

/** Hasil satu pemindaian. Tidak pernah diubah; setelah menghapus, semuanya dipindai ulang supaya angkanya pasti cocok. */
class Found(
    val volumes: List<Volume>,
    val library: Library,
    val trash: List<Trashed>,
    val guard: Guard,
    val whatsApps: List<WhatsApp>,
    val repeats: Repeats,
    val downloads: List<Group>,
    val clean: List<CleanItem>,
    val claims: Claims,
    val at: Long,
) {
    val videos: List<FileRec>
    val photos: List<FileRec>
    val big: List<FileRec> = library.files.filter { it.size >= BIG }.sortedByDescending { it.size }.take(200)

    init {
        val mine = library.files.filter { (it.kind == Kind.VIDEO || it.kind == Kind.PHOTO) && !it.isOffLimits() }
        videos = mine.filter { it.kind == Kind.VIDEO }.sortedByDescending { it.size }
        photos = mine.filter { it.kind == Kind.PHOTO && !it.folder.path.contains("Stickers", ignoreCase = true) }.sortedByDescending { it.size }
    }
}

/** Penghapusan yang sedang berjalan. */
class Working(val mode: Mode, val total: Int) {
    var done by mutableIntStateOf(0)
    var stopping by mutableStateOf(false)
}

/** Hasil yang ditampilkan setelah selesai. `cacheAllowed` null bila cache aplikasi tidak ikut. */
class Report(val job: Job?, val cacheAllowed: Boolean?, val before: Long, val after: Long)

class Pulse(private val app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val prefs = Prefs(app)
    val history = History(File(app.filesDir, "history.txt"))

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
    var twins by mutableStateOf<List<Group>?>(null)
        private set
    /** 0 sampai 1 selama mencari file kembar. */
    var twinsProgress by mutableStateOf<Float?>(null)
        private set

    var working by mutableStateOf<Working?>(null)
        private set
    var report by mutableStateOf<Report?>(null)
    /** Aktivitas harus membuka jendela pembersihan cache milik Android. */
    var askCache by mutableStateOf(false)
    /** Naik setiap riwayat berubah, supaya halamannya ikut. */
    var historyVersion by mutableIntStateOf(0)
        private set

    val nav = Nav()
    /** File yang dicentang di halaman yang sedang dibuka, menurut alamatnya. */
    val picked = mutableStateMapOf<String, FileRec>()
    val cleanOff = mutableStateSetOf<String>()
    val cleanOn = mutableStateSetOf<String>()

    private var checkJob: kotlinx.coroutines.Job? = null
    private var twinsJob: kotlinx.coroutines.Job? = null
    private var cacheBefore = 0L
    private var cacheJob: Job? = null

    init {
        app.getSystemService(StorageManager::class.java).registerStorageVolumeCallback(app.mainExecutor, object : StorageManager.StorageVolumeCallback() {
            override fun onStateChanged(volume: StorageVolume) = volumesChanged()
        })
        scope.launch(Dispatchers.IO) {
            history.reconcile(PhoneDisk, System.currentTimeMillis())
            history.forget(System.currentTimeMillis() - 90 * DAY)
            historyVersion++
        }
    }

    private fun volumesChanged() {
        val before = volumes
        volumes = volumes(app)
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
        filesAllowed = files
        usageAllowed = usage
        volumes = volumes(app)
        if (!files) {
            checkJob?.cancel()
            checking = false
            found = null
            clearPicks()
        }
        if (!started || working != null || askCache) return
        val stale = found.let { it == null || System.currentTimeMillis() - it.at > 5 * 60_000 }
        if (changed || files && stale && picked.isEmpty() && !checking) check() else loadApps()
    }

    fun start() {
        prefs.started = true
        started = true
        check()
    }

    fun choose(id: String?) {
        chosen = id
        clearPicks()
        nav.diskAt = ""
        check()
    }

    fun clearPicks() = picked.clear()

    /** Ruang kosong berubah setiap ada yang dihapus, juga oleh aplikasi lain. */
    fun measure() { volumes = volumes(app) }

    fun check() {
        checkJob?.cancel()
        twinsJob?.cancel()
        twinsProgress = null
        measure()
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
            }
            ensureActive()
            checking = false
            failed = result == null
            if (result == null) return@launch
            found = result
            twins = null
            // Yang sudah tidak ada atau berubah tidak boleh tetap terpilih.
            val still = result.library.files.associateBy { it.path }
            for ((path, old) in picked.toMap()) still[path].let { if (it == null || it.size != old.size) picked.remove(path) else picked[path] = it }
        }
    }

    private fun analyse(look: List<Volume>, cancelled: () -> Boolean, progress: (Int) -> Unit): Found {
        var before = 0
        val scans = look.map { volume -> scan(PhoneDisk, volume.root, cancelled) { files, _ -> progress(before + files) }.also { before += it.root.count } }
        val roots = scans.map { it.root }
        val whatsApps = whatsApps(roots)
        val guard = Guard(look.map { it.root }, prefs.locked, latestBackups(whatsApps))
        val files = roots.flatMap { it.everyFile() }.filter { guard.refuses(it.path, automatic = false) == null }
        val library = Library(roots, files, mediaIndex(app), System.currentTimeMillis(), ZoneId.systemDefault())
        val claims = Claims()
        val repeats = repeats(library, claims, ::sharpness)
        val downloads = oldDownloads(library, claims, packages(app), PhoneArchives(app))
        val trash = scans.flatMap { it.trash }
        return Found(volumes(app).filter { v -> look.any { it.id == v.id } }, library, trash, guard, whatsApps, repeats, downloads, cleanables(roots, trash, downloads, guard, packages(app, kept = true)::containsKey), claims, library.now)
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
            val result = withContext(Dispatchers.IO) {
                duplicates(from.library, from.claims, object : Bytes { override fun open(file: FileRec) = File(file.path).inputStream() }, { !isActive }) { done, total -> if (total > 0) twinsProgress = done.toFloat() / total }
            }
            ensureActive()
            twins = result
            twinsProgress = null
        }
    }

    /** Tanpa izin file belum ada hasil pemeriksaan, tetapi cache tetap bisa dibersihkan. */
    private fun free() = (found?.volumes ?: volumes.filter { it.primary }).sumOf { freeSpace(it.root) }

    private suspend fun delete(targets: List<Target>, mode: Mode, page: Page): Job {
        val now = Working(mode, targets.size)
        working = now
        // Pemutar video melepas filenya saat `working` terisi; tanpa itu ruangnya baru kembali setelah pratinjau ditutup.
        kotlinx.coroutines.yield()
        val guard = found!!.guard
        return withContext(Dispatchers.IO) {
            Remover(PhoneDisk, PhoneTrash(app), history, ::free).run(guard, mode, page, targets, { now.stopping }) { done, _ -> now.done = done }
        }
    }

    fun remove(targets: List<Target>, mode: Mode, page: Page) {
        if (working != null || found == null) return
        scope.launch {
            val job = delete(targets, mode, page)
            finish(Report(job, null, job.freeBefore, job.freeAfter ?: job.freeBefore))
        }
    }

    /** Yang dicentang di Bersihkan. Jendela cache milik Android dibuka paling akhir. */
    fun clean(items: List<CleanItem>, cache: Boolean) {
        if (working != null || askCache || found == null && items.isNotEmpty()) return
        scope.launch {
            cacheBefore = withContext(Dispatchers.IO) { free() }
            val targets = items.flatMap { it.targets }
            cacheJob = if (targets.isEmpty()) null else delete(targets, Mode.PERMANENT, Page.CLEAN)
            if (cache) {
                working = null
                askCache = true
            } else {
                finish(Report(cacheJob, null, cacheBefore, cacheJob?.freeAfter ?: cacheBefore))
            }
        }
    }

    fun cacheAnswered(allowed: Boolean) {
        askCache = false
        scope.launch {
            val after = withContext(Dispatchers.IO) {
                if (allowed) kotlinx.coroutines.delay(700) // Android selesai menghapus sesaat setelah jendelanya tertutup.
                val after = free()
                if (allowed) {
                    val now = System.currentTimeMillis()
                    val job = Job(maxOf(now, (history.jobs.firstOrNull()?.id ?: 0) + 1), now, Mode.PERMANENT, Page.APP_CACHE, cacheJob?.freeAfter ?: cacheBefore, emptyList())
                    history.begin(job)
                    history.finish(job, now, after)
                }
                after
            }
            finish(Report(cacheJob, allowed, cacheBefore, after))
        }
    }

    private fun finish(result: Report) {
        working = null
        historyVersion++
        clearPicks()
        cleanOn.clear()
        report = result
        check()
    }

    /** Mengembalikan dari Sampah. `done` menerima jumlah yang kembali dan kegagalan terakhir. */
    fun restore(job: Job, items: List<Item>, done: (Int, Restored?) -> Unit) {
        scope.launch {
            val remover = Remover(PhoneDisk, PhoneTrash(app), history, ::free)
            val results = withContext(Dispatchers.IO) { items.filter { it.outcome == Outcome.DONE && !it.restored }.map { remover.restore(job, it) } }
            historyVersion++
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

/** Yang akan dihapus dari satu folder: isinya, lalu foldernya bila dihapus permanen. Yang ditolak penjaga tidak ikut. */
fun targetsOf(folder: Folder, guard: Guard, mode: Mode): List<Target> {
    val files = folder.everyFile().filter { guard.refuses(it.path, false) == null }.map { Target(it.path, it.size, it.modified) }
    fun inside(at: Folder): List<Folder> = at.folders.flatMap(::inside) + at
    return if (mode == Mode.TRASH) files else files + inside(folder).filter { guard.refuses(it.path, false) == null }.map { Target(it.path, 0, 0, folder = true) }
}
