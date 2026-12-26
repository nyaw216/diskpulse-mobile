package io.github.nyaw216.diskpulse

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Resources
import android.net.Uri
import android.os.Build
import android.os.Process
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Yang menurut aturan Android hanya bisa ditekan di Setelan. */
enum class Errand { CACHE, STOP }

/**
 * Halaman Setelan beberapa aplikasi, dibuka bergiliran dan ditutup sendiri. Pengguna cukup menekan satu tombol di tiap halaman.
 * `before`: ruang atau RAM kosong sebelum mulai. `already`: yang sudah selesai tanpa membuka halaman.
 */
class Rounds(val errand: Errand, val apps: List<AppInfo>, val before: Long, private val already: Int = 0) {
    var at by mutableIntStateOf(0)
        private set
    var settled by mutableIntStateOf(0)
        private set
    var running by mutableStateOf(false)
    /** Pengguna kembali tanpa menekan tombolnya: sebentar lagi yang berikutnya terbuka, kecuali sudah cukup. */
    var skipped by mutableStateOf(false)
    var enough by mutableStateOf(false)

    val next: AppInfo? get() = apps.getOrNull(at)
    val done: Int get() = already + settled

    /** `ok` false: pengguna kembali tanpa menekan tombolnya, jadi aplikasi itu dilewati. */
    fun passed(ok: Boolean) {
        if (ok) settled++
        at++
    }
}

/**
 * Berjalan selama halaman Setelan terbuka. Tanpa ini DiskPulse dibekukan sekitar sepuluh detik setelah tidak terlihat,
 * jadi tombol yang ditekan sesudahnya tidak ketahuan dan halamannya tidak tertutup.
 */
class RoundsService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        val words = inLanguage(Prefs(this).locale)
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, words.getString(R.string.rounds_channel), NotificationManager.IMPORTANCE_LOW))
        val notice = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentTitle(words.getString(R.string.rounds_channel)).setContentText(words.getString(R.string.rounds_how)).build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTICE, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE) else startForeground(NOTICE, notice)
        } catch (_: IllegalStateException) {
            stopSelf() // Ditolak Android. Antreannya tetap jalan, hanya bisa berhenti bila halamannya dibiarkan lama.
        }
        return START_NOT_STICKY
    }

    /** Batas dari Android, sekitar tiga menit. */
    override fun onTimeout(id: Int) = stopSelf()

    private companion object {
        const val CHANNEL = "rounds"
        const val NOTICE = 2
    }
}

/** Halaman yang memuat tombolnya. Halaman cache yang langsung baru ada sejak Android 12, sebelumnya lewat info aplikasi. */
fun Context.pageOf(errand: Errand, pkg: String): Intent = if (errand == Errand.CACHE && hasCachePage()) cachePage(pkg) else appDetails(pkg)

/** Hanya milik aplikasi Setelan sendiri, supaya aplikasi lain tidak bisa menyodorkan halaman tiruannya. */
private fun cachePage(pkg: String) = Intent("com.android.settings.APP_STORAGE_SETTINGS", Uri.fromParts("package", pkg, null)).setPackage(SETTINGS)
private fun Context.hasCachePage() = packageManager.resolveActivity(cachePage(packageName), 0)?.activityInfo?.exported == true

/** Yang diawasi selama halamannya terbuka: sisa cache-nya, atau 1 selama aplikasinya belum berhenti. */
fun Errand.left(context: Context, pkg: String): Long = try {
    val info = context.packageManager.getApplicationInfo(pkg, 0)
    if (this == Errand.CACHE) context.getSystemService(StorageStatsManager::class.java).queryStatsForPackage(info.storageUuid, pkg, Process.myUserHandle()).cacheBytes
    else if (info.flags and ApplicationInfo.FLAG_STOPPED != 0) 0 else 1
} catch (_: PackageManager.NameNotFoundException) {
    0 // Di-uninstall dari halaman itu.
} catch (_: Exception) {
    Long.MAX_VALUE // Tidak terbaca, jadi belum bisa dianggap selesai.
}

/** Cache tidak pernah benar-benar nol, karena sebagian langsung dibuat lagi. */
fun Errand.settled(begun: Long, left: Long): Boolean = if (this == Errand.STOP) left == 0L else left <= maxOf(begun / 10, 1_000_000)

/** Tulisan tombol di Setelan HP ini, dibaca dari aplikasi Setelannya supaya sama persis. Bila tidak ada, dipakai terjemahan sendiri. */
fun Context.settingsWord(name: String, @StringRes own: Int): String {
    val locale = Resources.getSystem().configuration.locales[0]
    val theirs = try {
        createPackageContext(SETTINGS, 0).inLanguage(locale).resources.let { words -> words.getIdentifier(name, "string", SETTINGS).takeIf { it != 0 }?.let(words::getString) }
    } catch (_: Exception) {
        null
    }
    return theirs?.takeIf { it.isNotBlank() && '%' !in it } ?: inLanguage(locale).getString(own)
}

const val SETTINGS = "com.android.settings"

/** Tombol yang dicari di tiap halaman, berurutan. */
fun Context.buttonsOf(errand: Errand): List<String> = if (errand == Errand.STOP) settingsWord("force_stop", R.string.android_force_stop).let { listOf(it, if (Build.MANUFACTURER.lowercase() in OPPO) it else Resources.getSystem().getString(android.R.string.ok)) }
else listOfNotNull(if (hasCachePage()) null else settingsWord("storage_settings_for_app", R.string.android_storage), settingsWord("clear_cache_btn_text", R.string.android_clear_cache))

/** ColorOS, realme UI, dan OxygenOS mengulang nama tombolnya di pertanyaan sesudahnya, bukan "OK". */
private val OPPO = setOf("oppo", "realme", "oneplus")

/** "Hapus cache", "Paksa berhenti → OK", atau "Paksa berhenti dua kali". */
fun Context.pressing(errand: Errand): String = buttonsOf(errand).let { if (it.size > it.toSet().size) getString(R.string.twice, it[0]) else it.joinToString(" → ") }

/** Tombol di sebelahnya yang menghapus isi aplikasi. */
fun Context.dangerButton(): String = settingsWord("clear_user_data_text", R.string.android_clear_data)

/** Penjelasan sebelum mulai, lalu kemajuan di sela dua halaman. */
@Composable
fun RoundsUi(rounds: Rounds) {
    val pulse = LocalPulse.current
    val activity = LocalActivity.current as MainActivity
    if (rounds.running) {
        val app = rounds.next ?: rounds.apps.last()
        Between(app.label, rounds.at.coerceAtMost(rounds.apps.size - 1), rounds.apps.size, rounds.skipped, t(R.string.rounds_enough), { rounds.enough = true }) { AppIcon(app.pkg, 44.dp) }
    } else BottomSheet(
        t(if (LocalContext.current.buttonsOf(rounds.errand).size > 1) R.string.rounds_two else R.string.rounds_one), { pulse.rounds = null },
        main = { modifier, hide -> Primary(t(R.string.rounds_start), modifier) { hide { activity.go(rounds) } } },
        other = { modifier, hide -> Quiet(t(R.string.cancel), modifier, ink.text) { hide { pulse.rounds = null } } },
    ) { RoundsHelp(rounds.errand) }
}

/** Di sela dua halaman: apa berikutnya, dan jalan untuk berhenti. `at` mulai dari 0. */
@Composable
private fun Between(title: String, at: Int, of: Int, soon: Boolean, stopText: String, stop: () -> Unit, lead: @Composable () -> Unit) = Dialog(stop, DialogProperties(dismissOnClickOutside = false)) {
    Surface(shape = MaterialTheme.shapes.large, color = ink.sheet, contentColor = ink.text, modifier = Modifier.widthIn(max = 420.dp)) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp), Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                lead()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    val part = t(R.string.n_of_m, count(at + 1), count(of))
                    Muted(if (soon) t(R.string.rounds_soon, part) else part)
                }
            }
            LinearProgressIndicator({ at.toFloat() / of }, Modifier.fillMaxWidth(), ink.green, ink.raised, drawStopIndicator = {})
            Quiet(stopText, Modifier.fillMaxWidth(), ink.text, onClick = stop)
        }
    }
}

/** Pilihan di balik ⋮ pada info aplikasi. */
fun Context.allowRestricted() = settingsWord("app_restricted_settings_lockscreen_title", R.string.android_allow_restricted)

/** Yang harus dilakukan di tiap halaman sampai akses penggunaannya menyala, mulai dari 0. */
fun Context.unlockStep(n: Int): String = when (n) {
    0 -> getString(R.string.unlock_1)
    1 -> getString(R.string.unlock_2, allowRestricted())
    else -> getString(R.string.unlock_3)
}

@Composable
fun UnlockUi(at: Int) {
    val pulse = LocalPulse.current
    Between(LocalContext.current.unlockStep(at), at, 3, true, t(R.string.cancel), { pulse.unlocking = null }) { Step(at + 1) }
}

/** Tombolnya digambar seperti di Setelan, jadi yang dicari langsung dikenali. */
@Composable
fun RoundsHelp(errand: Errand) = Column(Modifier.padding(bottom = 4.dp), Arrangement.spacedBy(14.dp)) {
    val context = LocalContext.current
    val buttons = remember(errand) { context.buttonsOf(errand) }
    val danger = remember { context.dangerButton() }
    Picture {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Tile(R.drawable.ic_app_window)
            Text(t(R.string.example_app), style = MaterialTheme.typography.titleMedium)
        }
        if (errand == Errand.CACHE && buttons.size > 1) Marked(1, Modifier.padding(top = 4.dp)) { Secondary(buttons[0], Modifier.fillMaxWidth()) {} }
        Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            if (errand == Errand.CACHE) Crossed(danger, Modifier.weight(1f)) else Marked(1, Modifier.weight(1.4f)) { Secondary(buttons[0], Modifier.fillMaxWidth()) {} }
            Marked(if (errand == Errand.CACHE) buttons.size else 2, Modifier.weight(1f)) { Secondary(buttons.last(), Modifier.fillMaxWidth()) {} }
        }
    }
    // Akibatnya tepat di bawah gambarnya, supaya tidak terlewat di layar pendek.
    val cache = errand == Errand.CACHE
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Glyph(if (cache) R.drawable.ic_circle_alert else R.drawable.ic_bell, if (cache) ink.red else ink.muted, 20.dp)
        Muted(if (cache) t(R.string.not_clear_data, danger) else t(R.string.stop_effect), color = ink.text)
    }
    Muted(t(R.string.rounds_how))
}
