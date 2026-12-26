package io.github.nyaw216.diskpulse

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.admin.DevicePolicyManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import androidx.annotation.StringRes
import androidx.core.app.NotificationManagerCompat
import io.github.nyaw216.diskpulse.core.Beat
import io.github.nyaw216.diskpulse.core.Load
import io.github.nyaw216.diskpulse.core.heavy
import io.github.nyaw216.diskpulse.core.running
import io.github.nyaw216.diskpulse.core.served
import java.time.LocalDate
import java.time.ZoneId

/** Yang hilang bila sebuah aplikasi dihentikan. Aplikasi seperti ini tetap ditampilkan, tetapi tidak pernah tercentang sendiri. */
enum class Keep(@param:StringRes val why: Int) { CHAT(R.string.keep_chat), ALARM(R.string.keep_alarm), VPN(R.string.keep_vpn), DEVICE(R.string.keep_device), HELPER(R.string.keep_helper) }

/** Aplikasi yang bisa dihentikan. `load` null: tidak membebani, hanya baru saja dibuka. */
class Busy(val app: AppInfo, val load: Load?, val keep: Keep?)

/** `done` aplikasi dihentikan, dan RAM kosong sebelum dan sesudahnya. */
class Eased(val done: Int, val before: Long, val after: Long)

class Memory(val total: Long, val free: Long, val low: Boolean)

/** Ukuran RAM seperti di dusnya, karena sebagian sudah dipakai Android sebelum sempat terhitung. */
fun memory(context: Context): Memory {
    val info = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
    val gb = 1L shl 30
    return Memory(if (Build.VERSION.SDK_INT >= 34) info.advertisedMem else (info.totalMem + gb - 1) / gb * gb, info.availMem, info.lowMemory)
}

/** Aplikasi pesan yang umum. Kategori dari Android tidak dipakai, karena mencampurnya dengan media sosial. */
private val CHATS = setOf(
    "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web", "org.thoughtcrime.securesms", "com.facebook.orca", "jp.naver.line.android",
    "com.discord", "com.Slack", "com.microsoft.teams", "com.viber.voip", "com.kakao.talk", "com.tencent.mm", "com.imo.android.imoim", "com.skype.raider", "com.google.android.apps.dynamite",
)

/**
 * Yang bekerja di belakang layar menurut catatan Android sendiri, lalu yang baru dibuka. Yang sedang dibekukan Android tidak
 * disebut: menutupnya justru membuat HP memuatnya dari awal. Butuh akses penggunaan.
 */
fun busyApps(context: Context, apps: List<AppInfo>, halted: Map<String, Long>): List<Busy> {
    val manager = context.packageManager
    val usage = context.getSystemService(UsageStatsManager::class.java)
    val now = System.currentTimeMillis()
    val today = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    val beats = ArrayList<Beat>()
    val events = usage.queryEvents(now - SystemClock.elapsedRealtime(), now)
    val event = UsageEvents.Event()
    while (events.getNextEvent(event)) when (event.eventType) {
        UsageEvents.Event.FOREGROUND_SERVICE_START, UsageEvents.Event.FOREGROUND_SERVICE_STOP ->
            beats += Beat(event.packageName, event.className.orEmpty(), event.eventType == UsageEvents.Event.FOREGROUND_SERVICE_START, event.timeStamp)
        UsageEvents.Event.DEVICE_SHUTDOWN, UsageEvents.Event.DEVICE_STARTUP -> beats += Beat(null, "", false, event.timeStamp)
    }
    val on = running(beats)
    val lasted = served(beats, today, now)
    val sent = backgroundData(context, today, now)

    val never = untouchable(context)
    val able = apps.filter { it.pkg !in never && (it.launchable || !it.system) && !stopped(manager, it.pkg) }.associateBy { it.pkg }
    val keep = keepers(context)
    fun busy(app: AppInfo, load: Load?) = Busy(app, load, keep[app.pkg])
    // Yang sudah dihentikan dari sini baru dihitung lagi setelah dibuka lagi.
    val fresh = able.keys.filter { (halted[it] ?: 0) < maxOf(able[it]!!.lastOpened ?: 0, 1) }
    val loads = heavy(fresh.map { Load(it, it in on, lasted[it] ?: 0, sent[it] ?: 0) }).map { busy(able[it.pkg]!!, it) }
    val shown = loads.mapTo(HashSet()) { it.app.pkg }
    val recent = able.values.filter { it.launchable && it.pkg !in shown && it.pkg in fresh && now - (it.lastOpened ?: 0) < DAY }.sortedByDescending { it.lastOpened }.take(5).map { busy(it, null) }
    return loads + recent
}

private fun stopped(manager: PackageManager, pkg: String) = try {
    manager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_STOPPED != 0
} catch (_: PackageManager.NameNotFoundException) {
    true
}

/** Data yang dipakai tiap aplikasi selama tidak dibuka, lewat Wi-Fi dan seluler. */
@Suppress("DEPRECATION") // Pengganti kedua tetapan ini belum ada di Android 11.
private fun backgroundData(context: Context, from: Long, now: Long): Map<String, Long> {
    val stats = context.getSystemService(NetworkStatsManager::class.java)
    val perUser = HashMap<Int, Long>()
    for (network in intArrayOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) try {
        stats.querySummary(network, null, from, now)?.use { found ->
            val bucket = NetworkStats.Bucket()
            while (found.hasNextBucket()) {
                found.getNextBucket(bucket)
                if (bucket.state == NetworkStats.Bucket.STATE_DEFAULT) perUser.merge(bucket.uid, bucket.rxBytes + bucket.txBytes, Long::plus)
            }
        }
    } catch (_: Exception) {
        // Sebagian HP tidak mencatat salah satunya.
    }
    val sent = HashMap<String, Long>()
    for ((uid, bytes) in perUser) if (bytes >= 1_000_000) context.packageManager.getPackagesForUid(uid)?.singleOrNull()?.let { sent[it] = bytes }
    return sent
}

/** Layar utama, papan ketik, telepon, SMS, dan pengelola perangkat: HP tidak bisa dipakai tanpanya, atau tombolnya memang mati. */
private fun untouchable(context: Context): Set<String> = buildSet {
    add(context.packageName)
    add(SETTINGS)
    // Aplikasi lain bisa mengaku sebagai layar utama supaya tidak terlihat di sini.
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    (context.packageManager.queryIntentActivities(home, PackageManager.MATCH_SYSTEM_ONLY) + listOfNotNull(context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY))).forEach { add(it.activityInfo.packageName) }
    secure(context, Settings.Secure.DEFAULT_INPUT_METHOD).forEach(::add)
    context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let(::add)
    Telephony.Sms.getDefaultSmsPackage(context)?.let(::add)
    context.getSystemService(DevicePolicyManager::class.java)?.activeAdmins?.forEach { add(it.packageName) }
}

private fun keepers(context: Context): Map<String, Keep> = HashMap<String, Keep>().apply {
    CHATS.forEach { put(it, Keep.CHAT) }
    NotificationManagerCompat.getEnabledListenerPackages(context).forEach { put(it, Keep.DEVICE) }
    if (Build.VERSION.SDK_INT >= 33) context.packageManager.getPackagesHoldingPermissions(arrayOf("android.permission.USE_EXACT_ALARM"), 0).forEach { put(it.packageName, Keep.ALARM) }
    context.getSystemService(AlarmManager::class.java).nextAlarmClock?.showIntent?.creatorPackage?.let { put(it, Keep.ALARM) }
    context.packageManager.queryIntentServices(Intent("android.net.VpnService"), 0).forEach { put(it.serviceInfo.packageName, Keep.VPN) }
    secure(context, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).forEach { put(it, Keep.HELPER) }
}

/** Nama paket di setelan yang isinya daftar komponen. */
private fun secure(context: Context, name: String): List<String> =
    Settings.Secure.getString(context.contentResolver, name).orEmpty().split(':').mapNotNull { ComponentName.unflattenFromString(it)?.packageName }
