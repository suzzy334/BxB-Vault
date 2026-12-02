package com.bxb.core.vault

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Offline local renewal reminder worker.
 * Never reads SMS, never uses the network, and never stores bank names, numbers, or titles
 * in unencrypted SharedPreferences or notification copy.
 */
class VaultReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(KEY_ENABLED, false)
        val hasDueItems = prefs.getBoolean(KEY_HAS_DUE_ITEMS, false)
        if (!enabled || !hasDueItems) return Result.success()

        showGenericReminder()
        return Result.success()
    }

    private fun showGenericReminder() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "BxB Local Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Privacy-preserving local alerts for upcoming renewals"
        }
        manager.createNotificationChannel(channel)

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("BxB • Renewal Reminder")
            .setContentText("A saved card, policy, or document has an upcoming renewal date.")
            .setAutoCancel(true)
            .build()

        manager.notify(1042, notification)
    }

    companion object {
        private const val PREFS_NAME = "bxb_local_reminders"
        private const val KEY_ENABLED = "reminders_enabled"
        private const val KEY_HAS_DUE_ITEMS = "has_due_items"
        private const val CHANNEL_ID = "bxb_offline_reminders"
        private const val WORK_NAME = "bxb_daily_offline_reminder"

        fun scheduleDaily(context: Context) {
            val request = PeriodicWorkRequestBuilder<VaultReminderWorker>(24, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun updateReminderFlag(context: Context, enabled: Boolean, hasDueItems: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit(commit = true) {
                putBoolean(KEY_ENABLED, enabled)
                putBoolean(KEY_HAS_DUE_ITEMS, hasDueItems)
            }
        }
    }
}
