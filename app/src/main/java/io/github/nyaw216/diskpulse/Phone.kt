package io.github.nyaw216.diskpulse

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.core.graphics.drawable.toBitmap
import io.github.nyaw216.diskpulse.core.ApkInfo
import io.github.nyaw216.diskpulse.core.Archives
import io.github.nyaw216.diskpulse.core.FileRec
import io.github.nyaw216.diskpulse.core.Kind
import java.io.IOException
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Satu penyimpanan: memori internal, kartu SD, atau flashdisk. `id` nomornya, supaya kartu yang ditukar tidak tertukar. */
class Volume(val id: String, val root: String, val name: String, val primary: Boolean, val total: Long, val free: Long, /** False bila Android tidak menyediakan Sampah di sini. */ val hasTrash: Boolean)

fun volumes(context: Context): List<Volume> {
    val stats = context.getSystemService(StorageStatsManager::class.java)
    val indexed = MediaStore.getExternalVolumeNames(context)
    val words = context.inLanguage(Prefs(context).locale)
    return context.getSystemService(StorageManager::class.java).storageVolumes
        .filter { it.state == Environment.MEDIA_MOUNTED && it.directory != null }
        .mapNotNull {
            val root = it.directory!!.path
            try {
                // Kapasitas yang tertulis di dusnya, seperti di Setelan. Yang bukan memori internal dibaca apa adanya.
                val total = if (it.isPrimary) stats.getTotalBytes(StorageManager.UUID_DEFAULT) else StatFs(root).totalBytes
                Volume(it.uuid ?: "internal", root, if (it.isPrimary) words.getString(R.string.internal) else it.getDescription(context), it.isPrimary, total, freeSpace(root), it.mediaStoreVolumeName in indexed)
            } catch (_: Exception) {
                null // Dicabut tepat saat dibaca.
            }
        }.sortedByDescending { it.primary }
}

private val internal = Environment.getExternalStorageDirectory().path

fun freeSpace(root: String): Long = try {
    val read = { StatFs(root).availableBytes }
    if (root == internal) Loan.free(read) else read()
} catch (_: IllegalArgumentException) {
    0
}

fun canReadFiles(): Boolean = Environment.isExternalStorageManager()

fun canReadUsage(context: Context): Boolean =
    context.getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED

/** `total` sama dengan jumlah di Setelan Android. */
class AppSize(val app: Long, val data: Long, val cache: Long) {
    val total: Long get() = app + data
}

class AppInfo(
    val pkg: String,
    val label: String,
    val system: Boolean,
    val launchable: Boolean,
    val installed: Long,
    val size: AppSize?,
    /** Null bila Android tidak punya catatannya. */
    val lastOpened: Long?,
) {
    fun withData(data: Long) = AppInfo(pkg, label, system, launchable, installed, size?.let { AppSize(it.app, data, it.cache) }, lastOpened)
}

/** Nama paket ke nomor versinya. `kept`: termasuk yang diarsipkan atau dilepas tetapi datanya disimpan. */
fun packages(context: Context, kept: Boolean = false): Map<String, Long> =
    context.packageManager.getInstalledPackages(if (kept) PackageManager.MATCH_UNINSTALLED_PACKAGES else 0).associate { it.packageName to it.longVersionCode }

fun apps(context: Context): List<AppInfo> {
    val manager = context.packageManager
    val allowed = canReadUsage(context)
    val stats = context.getSystemService(StorageStatsManager::class.java)
    val opened = if (allowed) lastOpened(context) else emptyMap()
    val launchable = manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).mapTo(HashSet()) { it.activityInfo.packageName }
    return manager.getInstalledPackages(0).parallelStream().map { found ->
        val info = found.applicationInfo ?: return@map null
        val size = if (!allowed) null else try {
            stats.queryStatsForPackage(info.storageUuid, info.packageName, Process.myUserHandle()).let {
                AppSize(it.appBytes, it.dataBytes, it.cacheBytes)
            }
        } catch (_: Exception) {
            null // Dilepas tepat saat dibaca, atau izinnya baru dicabut.
        }
        AppInfo(
            info.packageName, manager.getApplicationLabel(info).toString(), info.flags and ApplicationInfo.FLAG_SYSTEM != 0,
            info.packageName in launchable, found.firstInstallTime, size, opened[info.packageName],
        )
    }.toArray().filterIsInstance<AppInfo>()
}

/** Catatan harian, mingguan, bulanan, dan tahunan digabung: yang harian saja hanya mengenal sepertiganya. */
private fun lastOpened(context: Context): Map<String, Long> {
    val usage = context.getSystemService(UsageStatsManager::class.java)
    val now = System.currentTimeMillis()
    val found = HashMap<String, Long>()
    for (every in listOf(UsageStatsManager.INTERVAL_DAILY, UsageStatsManager.INTERVAL_WEEKLY, UsageStatsManager.INTERVAL_MONTHLY, UsageStatsManager.INTERVAL_YEARLY)) {
        for (row in usage.queryUsageStats(every, now - 2 * 365 * DAY, now)) {
            val at = maxOf(row.lastTimeUsed, row.lastTimeVisible)
            if (at > 10 * 365 * DAY) found.merge(row.packageName, at, ::maxOf)
        }
    }
    return found
}

const val DAY = 86_400_000L

/** Dokumen, suara, dan arsip dilihat lewat aplikasi yang biasa membukanya. File pemasang tidak: menekannya akan memasang aplikasi. */
val FileRec.readable: Boolean get() = kind == Kind.DOCUMENT || kind == Kind.AUDIO || kind == Kind.ARCHIVE

suspend fun Context.read(file: FileRec) {
    val uri = withContext(Dispatchers.IO) { PhoneTrash(this@read).uri(file.path) }
    if (uri == null || !open(Intent(Intent.ACTION_VIEW).setDataAndType(uri, contentResolver.getType(uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))) Toast.makeText(this, R.string.no_viewer, Toast.LENGTH_LONG).show()
}

fun appIcon(context: Context, pkg: String, px: Int): Bitmap? = try {
    context.packageManager.getApplicationIcon(pkg).toBitmap(px, px)
} catch (_: PackageManager.NameNotFoundException) {
    null
}

/** False bila HP ini hanya memperlihatkan aplikasi bawaannya. */
fun seesApps(context: Context): Boolean = context.packageManager.getInstalledApplications(0).any { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != context.packageName }

/** Membaca isi APK dan ZIP tanpa mengekstraknya. `signed`: tanda tangan yang sudah pernah diperiksa, karena seluruh isi APK-nya harus dibaca. */
class PhoneArchives(private val context: Context, private val signed: MutableMap<String, Set<String>>) : Archives {
    override fun apk(file: FileRec): ApkInfo? {
        val manager = context.packageManager
        val found = manager.getPackageArchiveInfo(file.path, 0) ?: return null
        val info = found.applicationInfo ?: return null
        info.sourceDir = file.path
        info.publicSourceDir = file.path
        // Isinya ditulis pembuat APK-nya, jadi panjangnya tidak bisa dipercaya.
        return ApkInfo(found.packageName, manager.getApplicationLabel(info).toString().take(80), found.longVersionCode, found.versionName?.take(40))
    }

    @Suppress("DEPRECATION") // Android 11 baru memeriksa APK yang belum terpasang bila penanda lamanya ikut diminta.
    override fun makers(file: FileRec): Set<String>? {
        val key = "${file.size}|${file.modified}|${file.path}"
        return signed[key] ?: makers(context.packageManager.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES))?.also { signed[key] = it }
    }

    override fun makers(pkg: String): Set<String>? = try { makers(context.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)) } catch (_: PackageManager.NameNotFoundException) { null }

    private fun makers(info: PackageInfo?): Set<String>? = info?.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }?.mapTo(HashSet()) { it.toCharsString() }

    override fun zip(file: FileRec): Map<String, Long>? = try {
        ZipFile(file.path).use { zip -> if (zip.size() > 100_000) null else zip.entries().asSequence().filter { !it.isDirectory }.associate { it.name to it.size } }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null // Nama di dalamnya bukan UTF-8.
    } catch (_: OutOfMemoryError) {
        null // Daftar isinya sengaja dibuat raksasa.
    }
}

class Condition(val thermal: Int, val saver: Boolean, val uptimeDays: Int)

fun condition(context: Context): Condition {
    val power = context.getSystemService(PowerManager::class.java)
    return Condition(power.currentThermalStatus, power.isPowerSaveMode, (SystemClock.elapsedRealtime() / DAY).toInt())
}

/** Membuka halaman pertama yang ada di HP ini. Tiap merek punya susunan setelan sendiri. */
fun Context.open(vararg choices: Intent): Boolean {
    for (intent in choices) {
        try {
            startActivity(if (this is Activity) intent else intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
    }
    return false
}

private fun Context.self(): Uri = Uri.fromParts("package", packageName, null)
/** Dikunci ke Setelan bawaan HP, karena aplikasi lain juga bisa mendaftarkan halaman ini. */
fun Context.appDetails(pkg: String) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)).apply { setPackage(packageManager.queryIntentActivities(this, PackageManager.MATCH_SYSTEM_ONLY).firstOrNull()?.activityInfo?.packageName) }

/** Halaman izin milik DiskPulse sendiri. Bila HP-nya tidak punya, daftar semua aplikasi. */
fun Context.filesPages() = arrayOf(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, self()), Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), appDetails(packageName))
fun Context.usagePages() = arrayOf(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, self()), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS), appDetails(packageName))

/** Sejak Android 15, akses penggunaan untuk aplikasi yang dipasang dari file dikunci dulu. Kuncinya hanya bisa dibuka pengguna, di info aplikasi. */
fun isUsageLocked(context: Context): Boolean = Build.VERSION.SDK_INT >= 35 && context.packageManager.getInstallSourceInfo(context.packageName).packageSource.let { it == PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE || it == PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE }

fun Context.openApp(pkg: String) = open(appDetails(pkg), Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))
fun Context.uninstall(pkg: String) = open(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null)), appDetails(pkg))
fun Context.openBatterySaver() = open(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), Intent(Settings.ACTION_SETTINGS))
fun Context.openPage(url: String) = open(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

@SuppressLint("NewApi")
fun canArchive(context: Context, pkg: String): Boolean = Build.VERSION.SDK_INT >= 35 && try { context.packageManager.isAppArchivable(pkg) } catch (_: PackageManager.NameNotFoundException) { false }
