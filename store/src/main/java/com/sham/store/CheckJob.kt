package com.sham.store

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
import com.sham.updates.Releases
import com.sham.updates.Update
import com.sham.updates.megabytes

/** كل ربع ساعة تقريبًا بيسأل إذا نزل تحديث، وبيبعت إشعار */
class CheckJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            runCatching {
                val update = Releases(BuildConfig.REPO).latest() ?: return@runCatching
                val game = Installer.installed(this) ?: return@runCatching
                val prefs = getSharedPreferences("store", Context.MODE_PRIVATE)
                if (update.code > Installer.version(game) && update.code != prefs.getLong("notified", 0)) {
                    notifyUpdate(update)
                    prefs.edit().putLong("notified", update.code).apply()
                }
            }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    private fun notifyUpdate(update: Update) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("updates", "التحديثات", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(1, Notification.Builder(this, "updates")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("في تحديث جديد لمهمات سورية")
            .setContentText("الإصدار ${update.name}، حجمه ${megabytes(update.size)}")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build())
    }

    companion object {
        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (scheduler.getPendingJob(1) != null) return
            scheduler.schedule(JobInfo.Builder(1, ComponentName(context, CheckJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15 * 60 * 1000L)
                .setPersisted(true)
                .build())
        }
    }
}
