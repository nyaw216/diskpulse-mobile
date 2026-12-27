package io.github.nyaw216.diskpulse

import android.app.ActivityManager
import android.app.Application
import android.os.Build
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.annotation.StringRes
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
import io.github.nyaw216.diskpulse.core.Folder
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
import io.github.nyaw216.diskpulse.core.perFolder
import io.github.nyaw216.diskpulse.core.repeats
import io.github.nyaw216.diskpulse.core.scan
import io.github.nyaw216.diskpulse.core.stillPicked
import io.github.nyaw216.diskpulse.core.stillTwins
import io.github.nyaw216.diskpulse.core.whatsApps
import java.io.File
import java.nio.ByteBuffer
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val BIG = 100_000_000L

/** Hasil satu pemindaian. Setelah menghapus, semuanya dipindai ulang supaya angkanya pasti cocok. */
class Found(
    volumes: List<Volume>,
    val library: Library,
    val trash: List<Trashed>,
    val guard: Guard,
    /** Isi WhatsApp yang boleh dihapus, per aplikasi. */
    val whatsApps: Map<String, Map<WaPart, List<FileRec>>>,
    val downloads: List<Group>,
    val clean: List<CleanItem>,
    val claims: Claims,
    val at: Long,
    /** Banyaknya file yang boleh dihapus di tiap folder, termasuk di dalam subfoldernya. */
    val allowed: Map<Folder, Int>,
) {
    /** Dibaca ulang bersama daftar aplikasi: melepas aplikasi mengubah ruang terpakai tanpa pemindaian baru. */
    var volumes by mutableStateOf(volumes)
    val videos: List<FileRec>
    val photos: List<FileRec>
    val documents: List<FileRec> = library.files.filter { it.kind == Kind.DOCUMENT && !it.isOffLimits() }.sortedByDescending { it.size }
    /** Kurang dari sepersepuluh yang kosong: HP mulai melambat, dan "sudah bersih" bukan kabar yang benar. */
    val tight: Boolean get() = volumes.sumOf { it.free } < volumes.sumOf { it.total } / 10
    /** Salinan yang dibuat WhatsApp saat mengirim. Aslinya biasanya masih ada di galeri. */
    val sent: List<FileRec> = whatsApps.values.flatMap { parts -> parts.filterKeys { it.sent }.values.flatten() }.sortedByDescending { it.size }
    val big: List<FileRec> = library.files.filter { it.size >= BIG }.sortedByDescending { it.size }.take(200)

    init {
        val mine = library.files.filter { (it.kind == Kind.VIDEO || it.kind == Kind.PHOTO) && !it.isOffLimits() }
        videos = mine.filter { it.kind == Kind.VIDEO }.sortedByDescending { it.size }
        photos = mine.filter { it.kind == Kind.PHOTO && !it.folder.path.contains("Stickers", ignoreCase = true) }.sortedByDescending { it.size }
    }

    /** Tab dengan isi terbanyak, untuk yang masih butuh ruang. */
    val largest: Pair<FilesTab, List<FileRec>>? = listOf(FilesTab.VIDEO to videos, FilesTab.PHOTO to photos).filter { it.second.isNotEmpty() }.maxByOrNull { (_, files) -> files.sumOf { it.size } }
}

enum class Doing { DELETE, TRASH, RESTORE, CACHE }

/** Yang sedang berjalan. `total` banyaknya file, atau untuk cache perkiraan byte-nya (0 bila tidak diketahui). */
class Working(val doing: Doing, val total: Long) {
    val begun = android.os.SystemClock.uptimeMillis()
    var done by mutableLongStateOf(0)
    var stopping by mutableStateOf(false)
}

/** Hasil yang ditampilkan setelah selesai. `space` seluruh penyimpanannya. `cache` yang lega dari cache aplikasi, null bila tidak ikut. `declined`: jendela milik Android ditolak. */
class Report(val job: Job?, val before: Long, val after: Long, val space: Long, val cache: Long? = null, val declined: Boolean = false, val interrupted: Boolean = false)

class Pulse(private val app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val prefs = Prefs(app)
    val history by lazy { History(File(app.filesDir, "history.txt")) }

    var theme by mutableStateOf(prefs.theme)
    var started by mutableStateOf(prefs.started)
    var guided by mutableStateOf(prefs.guided)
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
    /** Daftar aplikasinya sedang dibaca ulang. */
    var counting by mutableStateOf(false)
        private set
    /** Cache semua aplikasi yang lega sekali tekan. Null bila ukurannya belum bisa diketahui. */
    var cacheReady by mutableStateOf<Long?>(0)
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
    /** Antrean halaman Setelan yang sedang berjalan atau menunggu. */
    var rounds by mutableStateOf<Rounds?>(null)
    /** Android menguncinya untuk aplikasi yang dipasang dari file, jadi jalannya lewat tiga halaman. */
    var usageLocked by mutableStateOf(isUsageLocked(app))
    /** Halaman keberapa dari tiga itu, atau null bila tidak sedang berjalan. */
    var unlocking by mutableStateOf<Int?>(null)
    /** Ketiga halamannya sudah dilewati, tetapi izinnya tetap belum menyala. */
    var stillLocked by mutableStateOf(false)
    /** Yang bekerja di belakang layar menurut pemeriksaan terakhir, supaya Percepat tidak kosong dulu tiap dibuka. */
    var busy by mutableStateOf<List<Busy>?>(null)
    /** Hasil menghentikan aplikasi, sampai halamannya ditinggal. */
    var eased by mutableStateOf<Eased?>(null)
    var easing by mutableStateOf(false)
        private set
    /** Kapan sebuah aplikasi dihentikan dari sini. Yang dikerjakannya sebelum itu tidak lagi membebani. */
    val halted = HashMap<String, Long>()
    /** Aktivitas harus membuka jendela pembersihan cache milik Android. */
    var askCache by mutableStateOf(false)
        private set
    private var answer = CompletableDeferred<Boolean>()
    private val release = CacheRelease(app, prefs) { shown.value }
    /** Layarnya sedang terlihat. Ruang hanya dipinjam selama itu, karena aplikasi yang ditinggal bisa dibekukan Android kapan saja. */
    private val shown = MutableStateFlow(false)
    /** Naik setiap riwayat berubah, supaya halamannya ikut. */
    var historyVersion by mutableIntStateOf(0)
        private set

    val nav = Nav()
    /** Baru saja menghapus dan daftarnya belum dihitung ulang, jadi belum ada yang boleh dihapus lagi. */
    var settling by mutableStateOf(false)
        private set
    /** Saat sebuah lembar terakhir tertutup, menurut jam `uptimeMillis`. */
    var sheetGone = 0L
    /** Yang sudah disimpan di mode geser. */
    val kept by lazy { Kept(File(app.filesDir, "kept.bin")) }
    /** Keranjang: semua yang dicentang di File saya dan Isi HP, menurut alamatnya. Tetap ada saat berpindah halaman. */
    val picked = mutableStateMapOf<String, FileRec>()
    private val basket by lazy { Kept(File(app.filesDir, "picked.bin")) }
    /** Yang dicentang sebelum aplikasinya ditutup Android sudah dipasang lagi. */
    private var basketBack = false
    /** Alamat folder yang dicentang utuh. */
    val pickedFolders = HashSet<String>()
    /** Kembaran yang terakhir ditemukan. Setelah diperiksa ulang pun, satu salinan tetap harus tinggal. */
    var knownTwins: List<Group> = emptyList()
        private set
    /** Yang dilepas tetap terlepas walaupun aplikasinya sempat tertutup. Yang dicentang sendiri tidak: itu harus dipilih lagi. */
    val cleanOff = mutableStateSetOf<String>().apply { addAll(prefs.skipped) }
    val cleanOn = mutableStateSetOf<String>()

    private var checkJob: kotlinx.coroutines.Job? = null
    private var twinsJob: kotlinx.coroutines.Job? = null
    private var appsJob: kotlinx.coroutines.Job? = null
    /** Isi yang sudah pernah dibaca tidak dibaca lagi selama filenya tidak berubah. */
    private val hashes = ConcurrentHashMap<String, ByteBuffer>()
    private val looks = ConcurrentHashMap<String, Look>()
    private val signed = ConcurrentHashMap<String, Set<String>>()
    private var catchUp: kotlinx.coroutines.Job? = null

    init {
        app.getSystemService(StorageManager::class.java).registerStorageVolumeCallback(app.mainExecutor, object : StorageManager.StorageVolumeCallback() {
            override fun onStateChanged(volume: StorageVolume) = volumesChanged()
        })
        catchUp()
        // Jadwalnya dihapus Android bila aplikasi ini dipaksa berhenti.
        if (prefs.reminder) Reminder.set(app, true)
    }

    /** Pekerjaan yang terputus dicocokkan dengan isi disk. Yang ada di kartu menunggu sampai kartunya terpasang lagi. */
    private fun catchUp() {
        val roots = volumes.map { it.root }
        catchUp = scope.launch {
            val settled = withContext(Dispatchers.IO) { history.reconcile(PhoneDisk, roots, System.currentTimeMillis()).also { history.forget(System.currentTimeMillis() - 90 * DAY) } }
            historyVersion++
            // Aplikasinya tertutup di tengah jalan, jadi hasilnya belum pernah dilihat.
            if (working == null && report == null) settled.firstOrNull { it.items.isNotEmpty() }?.let { report = Report(it, it.freeBefore, it.freeBefore, 0, interrupted = true) }
                ?: history.jobs.firstOrNull { it.id == prefs.unseen && it.items.none(Item::restored) }?.let { report = Report(it, it.freeBefore, it.freeAfter ?: it.freeBefore, 0) }
            if (working == null) prefs.unseen = 0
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
        if (!started || working != null || askCache || rounds?.running == true || unlocking != null && !changed) return
        val stale = found.let { it == null || System.currentTimeMillis() - it.at > 5 * 60_000 }
        if (changed || files && stale && !checking && twinsJob?.isActive != true) check() else loadApps()
    }

    fun guide() {
        prefs.guided = true
        guided = true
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
        knownTwins = emptyList()
        clearPicks()
        nav.asking = null
        nav.cleaning = null
    }

    fun clearPicks() {
        picked.clear()
        pickedFolders.clear()
    }

    fun saveKept() { scope.launch(Dispatchers.IO) { kept.save() } }

    /** Ketukan beruntun jangan sampai membuka konfirmasi kedua untuk file yang sedang dihapus. */
    private val idle get() = working == null && !askCache && !settling && report == null && rounds == null && !easing
    fun ask(what: Asking) { if (idle) nav.asking = what }
    fun cacheAlarms() = release.alarms()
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
            val before = if (basketBack || result == null) emptyList() else withContext(Dispatchers.IO) { result.library.files.filter { it in basket } }
            ensureActive()
            checking = false
            settling = false
            failed = result == null
            if (result == null) return@launch
            found = result
            moments = quick
            twins = null
            knownTwins = stillTwins(knownTwins, result.library.files)
            stillPicked(picked.toMap(), result.library.files).let { picked.clear(); picked.putAll(it) }
            before.forEach { picked[it.path] = it }
            basketBack = true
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
        val downloads = oldDownloads(library, claims, packages(app), PhoneArchives(app, signed))
        val trash = scans.flatMap { it.trash }
        // Sebagian HP menyembunyikan daftar aplikasi. Yang tidak terlihat jangan dikira sudah dilepas.
        val kept = if (seesApps(app)) packages(app, kept = true).keys else null
        return Found(volumes(app).filter { v -> look.any { it.id == v.id } }, library, trash, guard, sent, downloads, cleanables(roots, trash, downloads, guard, { kept == null || it in kept }), claims, library.now, perFolder(files))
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
        appsJob?.cancel()
        counting = true
        appsJob = scope.launch {
            val (list, ready, now) = withContext(Dispatchers.IO) { apps(app).let { Triple(it, release.expected(it, canReadUsage(app)), volumes(app)) } }
            apps = list
            counting = false
            found?.run { volumes = now.filter { new -> volumes.any { it.id == new.id } }.ifEmpty { volumes } }
            // Tanpa ukuran, yang baru saja dibersihkan tidak ditawarkan lagi.
            cacheReady = ready ?: if (System.currentTimeMillis() - prefs.cacheCleared < DAY) 0 else null
        }
    }

    private fun keepBasket() {
        if (basketBack) picked.values.toList().let { scope.launch(Dispatchers.IO) { basket.set(it); basket.save() } }
    }

    fun shown(now: Boolean) {
        shown.value = now
        // Jatah tiga menitnya dihitung dari saat ditinggal, bukan dari saat pekerjaannya dimulai.
        if (!now && busyWith != 0) Awake.start(app, busyWith)
        // Laporan yang belum ditutup saat ditinggal belum tentu sempat terbaca.
        report?.let { prefs.unseen = if (now) 0 else it.job?.id ?: 0 }
        if (!now) prefs.skipped = cleanOff.toSet()
        if (!now) keepBasket()
        // Ditinggal di tengah jalan: ruang pinjamannya dikembalikan, dan yang sudah lega dilaporkan begitu dibuka lagi.
        if (!now) working?.takeIf { it.doing == Doing.CACHE }?.stopping = true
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
            knownTwins = result
            twinsProgress = null
        }
    }

    private fun Found.free() = volumes.sumOf { freeSpace(it.root) }
    private val Found.space get() = volumes.sumOf { it.total }

    /** Judul pekerjaan yang harus tetap berjalan bila ditinggal, atau 0. */
    @StringRes private var busyWith = 0

    /** Tetap berjalan sampai selesai walaupun ditinggal. Yang selesai sekejap tidak perlu pemberitahuan. */
    private suspend fun <T> awake(@StringRes title: Int, work: () -> T): T = coroutineScope {
        busyWith = title
        val start = launch { delay(800); Awake.start(app, title) }
        try {
            withContext(Dispatchers.IO) { work() }
        } finally {
            busyWith = 0
            start.cancel()
            Awake.stop(app)
        }
    }

    private suspend fun delete(from: Found, targets: List<Target>, mode: Mode, page: Page): Job {
        val now = Working(if (mode == Mode.TRASH) Doing.TRASH else Doing.DELETE, targets.size.toLong())
        working = now
        // Pemutar video melepas filenya saat `working` terisi; tanpa itu ruangnya baru kembali setelah pratinjau ditutup.
        kotlinx.coroutines.yield()
        catchUp?.join()
        return awake(if (mode == Mode.TRASH) R.string.moving else R.string.deleting) {
            // Folder yang dikunci setelah pemeriksaan pun harus berlaku.
            Remover(PhoneDisk, PhoneTrash(app), history, volumes.map { it.root }, { from.free() }, lanes = 4).run(from.guard.with(prefs.locked), mode, page, targets, { now.stopping }) { done, _ -> now.done = done.toLong() }
        }
    }

    fun remove(asked: Asking, targets: List<Target>, mode: Mode) {
        val from = found
        if (working != null || from == null) return
        scope.launch {
            val job = delete(from, targets, mode, asked.page)
            // Yang dipilih di tempat lain dan tidak ikut ditanyakan tetap terpilih.
            toggle(asked.files, false)
            asked.folders.forEach { pickedFolders -= it.path }
            finish(Report(job, job.freeBefore, job.freeAfter ?: job.freeBefore, from.space))
        }
    }

    /** Yang dicentang di Bersihkan: file sampahnya dulu, lalu cache semua aplikasi. */
    fun clean(items: List<CleanItem>, cache: Boolean) {
        val from = found
        if (working != null || askCache || from == null && items.isNotEmpty()) return
        val look = from?.volumes ?: volumes.filter { it.primary }
        fun free() = look.sumOf { freeSpace(it.root) }
        scope.launch {
            val before = withContext(Dispatchers.IO) { free() }
            val targets = items.flatMap { it.targets }
            val job = if (from == null || targets.isEmpty()) null else delete(from, targets, Mode.PERMANENT, Page.CLEAN)
            val deleted = job?.freeAfter ?: before
            if (cache && working?.stopping != true) {
                val promised = cacheReady
                // Ditinggal saat filenya masih dihapus: dilanjutkan begitu layarnya dibuka lagi. Yang berubah selama itu bukan hasil dari sini.
                if (!shown.value) prefs.unseen = job?.id ?: 0
                shown.first { it }
                val begun = withContext(Dispatchers.IO) { free() }
                val allowed = releaseCache() || androidClears()
                val now = withContext(Dispatchers.IO) { free() }
                val freed = (now - begun).coerceAtLeast(0)
                if (freed >= 1_000_000) note(begun, now)
                // Yang dihentikan atau ditinggal di tengah jalan belum selesai, dan tidak membuktikan apa pun tentang HP ini.
                val whole = working?.stopping != true
                if (allowed && whole) {
                    withContext(Dispatchers.IO) { release.learn(promised, freed, apps(app), canReadUsage(app)) }
                    prefs.cacheCleared = System.currentTimeMillis()
                }
                finish(Report(job, before + begun - deleted, now, look.sumOf { it.total }, freed.takeIf { whole || it >= 1_000_000 }, declined = !allowed && freed < 1_000_000))
            } else finish(Report(job, before, deleted, look.sumOf { it.total }))
        }
    }

    /** False bila hasilnya jauh dari seharusnya, sehingga jendela milik Android masih perlu dicoba. */
    private suspend fun releaseCache(): Boolean {
        val expected = cacheReady ?: 0
        val now = Working(Doing.CACHE, expected)
        working = now
        val freed = release.run({ !now.stopping }) { now.done = it }
        now.done = freed
        // Dihentikan, atau ditinggal di tengah jalan: yang sudah lega dilaporkan, tanpa membuka jendela apa pun.
        return now.stopping || freed >= if (expected > 0) expected / 10 else 20_000_000
    }

    /** Jendela pembersihan cache milik Android, untuk HP yang tidak melepasnya sendiri. Butuh izin akses semua file. */
    private suspend fun androidClears(): Boolean {
        if (!filesAllowed) return true
        working = null
        answer = CompletableDeferred()
        askCache = true
        return answer.await().also { if (it) delay(700) } // Android selesai menghapus sesaat setelah jendelanya tertutup.
    }

    fun cacheAnswered(allowed: Boolean) {
        askCache = false
        answer.complete(allowed)
    }

    private fun primaryFree() = volumes.firstOrNull { it.primary }?.let { freeSpace(it.root) } ?: 0

    fun visit(errand: Errand, apps: List<AppInfo>) { if (idle && apps.isNotEmpty()) rounds = Rounds(errand, apps, if (errand == Errand.CACHE) primaryFree() else memory(app).free) }

    /** Sampai Android 13, yang tidak menjalankan layanan bisa langsung dihentikan dari sini. Selain itu lewat halamannya masing-masing. */
    fun stopApps(busy: List<Busy>) {
        if (!idle || busy.isEmpty()) return
        val (here, there) = busy.partition { Build.VERSION.SDK_INT <= 33 && it.load?.running != true }
        if (here.isEmpty()) return visit(Errand.STOP, there.map { it.app })
        easing = true
        scope.launch {
            val before = memory(app).free
            withContext(Dispatchers.IO) { here.forEach { app.getSystemService(ActivityManager::class.java).killBackgroundProcesses(it.app.pkg) } }
            here.forEach { halted[it.app.pkg] = System.currentTimeMillis() }
            delay(1200) // RAM-nya baru terbaca lega sesaat kemudian.
            easing = false
            if (there.isEmpty()) eased = Eased(here.size, before, memory(app).free) else rounds = Rounds(Errand.STOP, there.map { it.app }, before, here.size)
        }
    }

    /** Antreannya habis atau dihentikan. Yang dilaporkan selalu ruang atau RAM yang terukur. */
    fun finish(rounds: Rounds) {
        this.rounds = null
        if (rounds.done == 0) return loadApps()
        scope.launch {
            if (rounds.errand == Errand.STOP) {
                eased = Eased(rounds.done, rounds.before, memory(app).free)
                return@launch
            }
            val now = withContext(Dispatchers.IO) { primaryFree() }
            val freed = (now - rounds.before).coerceAtLeast(0)
            if (freed >= 1_000_000) note(rounds.before, now)
            finish(Report(null, rounds.before, now, volumes.filter { it.primary }.sumOf { it.total }, freed))
        }
    }

    /** Cache tidak punya daftar file, jadi yang dicatat di Riwayat hanya ruangnya. */
    suspend fun note(before: Long, after: Long) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val job = Job(maxOf(now, (history.jobs.firstOrNull()?.id ?: 0) + 1), now, Mode.PERMANENT, Page.APP_CACHE, before, emptyList())
        history.begin(job)
        history.finish(job, now, after)
    }

    fun stop() { working?.stopping = true }

    fun finish(result: Report) {
        working = null
        historyVersion++
        cleanOn.clear()
        nav.asking = null
        nav.cleaning = null
        settling = filesAllowed
        report = result
        // Bila Android menutup aplikasinya sebelum dibuka lagi, hasilnya tetap harus sampai.
        prefs.unseen = if (shown.value) 0 else result.job?.id ?: 0
        if (!shown.value) keepBasket() // Yang tersimpan saat ditinggal masih berisi yang baru saja selesai dihapus.
        check()
    }

    /** Mengembalikan satu file dari halaman Sampah, juga yang dibuang dari Galeri. Bila ada di Riwayat, di sana ikut tercatat. */
    fun restore(file: Trashed, done: (Restored) -> Unit) {
        if (restoring || working != null) return
        restoring = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val known = history.jobs.firstNotNullOfOrNull { job -> job.items.firstOrNull { it.trashed == file.path && !it.restored }?.let { job to it } }
                val remover = Remover(PhoneDisk, PhoneTrash(app), history, volumes.map { it.root }, { 0 })
                if (known != null) remover.restore(known.first, known.second) else remover.restore(file.path, file.home)
            }
            historyVersion++
            restoring = false
            done(result)
            check()
        }
    }

    /** Mengembalikan dari Sampah. `done` menerima jumlah yang kembali dan kegagalan terakhir. */
    fun restore(job: Job, items: List<Item>, done: (Int, Restored?) -> Unit) {
        if (restoring || working != null) return
        restoring = true
        val wanted = items.filter { it.outcome == Outcome.DONE && !it.restored }
        val now = Working(Doing.RESTORE, wanted.size.toLong())
        if (wanted.size > 1) working = now
        scope.launch {
            val remover = Remover(PhoneDisk, PhoneTrash(app), history, volumes.map { it.root }, { 0 }, lanes = 4)
            val results = awake(R.string.restoring) { remover.restore(job, wanted, { now.stopping }) { now.done = it.toLong() } }
            historyVersion++
            restoring = false
            working = null
            done(results.count { it is Restored.Back }, results.lastOrNull { it !is Restored.Back })
            check()
        }
    }

    fun clearHistory() {
        if (working != null || restoring) return
        scope.launch {
            withContext(Dispatchers.IO) { history.forget(Long.MAX_VALUE) }
            historyVersion++
        }
    }

    fun lock(path: String, on: Boolean) {
        prefs.locked = if (on) prefs.locked + path else prefs.locked - path
        check()
    }
}
