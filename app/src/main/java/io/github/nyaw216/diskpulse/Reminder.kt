package io.github.nyaw216.diskpulse

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import io.github.nyaw216.diskpulse.core.size

private const val CHANNEL = "storage"

/** Memeriksa ruang kosong sekali sehari. Satu notifikasi saat hampir penuh, dan baru muncul lagi setelah sempat lega. */
@SuppressLint("SpecifyJobSchedulerIdRange") // Tidak ada pustaka lain yang memakai JobScheduler.
class Reminder : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        val prefs = Prefs(this)
        val volume = volumes(this).firstOrNull { it.primary } ?: return false
        val full = volume.free < volume.total / 10
        if (full && !prefs.reminded) show(volume, prefs)
        prefs.reminded = full
        return false
    }

    override fun onStopJob(params: JobParameters?) = false

    private fun show(volume: Volume, prefs: Prefs) {
        val words = inLanguage(prefs.locale)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, words.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(1, Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentTitle(words.getString(R.string.reminder_title))
            .setContentText(words.getString(R.string.reminder_text, size(volume.free, prefs.locale))).setContentIntent(open).setAutoCancel(true).build())
    }

    companion object {
        fun set(context: Context, on: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (!on) return scheduler.cancel(1)
            if (scheduler.getPendingJob(1) != null) return
            scheduler.schedule(JobInfo.Builder(1, ComponentName(context, Reminder::class.java)).setPeriodic(DAY).setPersisted(true).build())
        }

        fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
}
