package io.github.nyaw216.diskpulse

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.annotation.StringRes

/**
 * Menyala selama ada yang dikerjakan: file yang dihapus atau dikembalikan, dan halaman Setelan yang menunggu tombolnya ditekan.
 * Tanpa ini ColorOS membekukan DiskPulse sekitar sepuluh detik setelah tidak terlihat, dan pekerjaannya berhenti sampai dibuka lagi.
 */
class Awake : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        val words = inLanguage(Prefs(this).locale)
        fun said(key: String) = intent?.getIntExtra(key, 0)?.takeIf { it != 0 }?.let(words::getString)
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, words.getString(R.string.awake_channel), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notice = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentTitle(said(TITLE)).setContentText(said(TEXT)).setContentIntent(open).build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTICE, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE) else startForeground(NOTICE, notice)
        } catch (_: IllegalStateException) {
            stopSelf() // Ditolak Android. Pekerjaannya tetap jalan, hanya bisa tertunda bila ditinggal lama.
        }
        return START_NOT_STICKY
    }

    /** Batas dari Android, sekitar tiga menit. */
    override fun onTimeout(id: Int) = stopSelf()

    companion object {
        private const val CHANNEL = "awake"
        private const val NOTICE = 2
        private const val TITLE = "title"
        private const val TEXT = "text"

        fun start(context: Context, @StringRes title: Int, @StringRes text: Int = 0) {
            try {
                context.startService(Intent(context, Awake::class.java).putExtra(TITLE, title).putExtra(TEXT, text))
            } catch (_: IllegalStateException) {
                // Sudah terlalu lama ditinggal.
            }
        }

        fun stop(context: Context) { context.stopService(Intent(context, Awake::class.java)) }
    }
}
