package com.haochat.mobile.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.work.*
import com.haochat.mobile.BuildConfig
import com.haochat.mobile.MainActivity
import com.haochat.mobile.network.HaoChatApi
import com.haochat.mobile.security.DeviceIdentity
import com.haochat.mobile.security.SecureSessionStore
import java.util.concurrent.TimeUnit

class NotificationSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val sessions = SecureSessionStore(applicationContext)
        if (sessions.load() == null) return Result.success()
        return runCatching {
            val api = HaoChatApi(BuildConfig.API_BASE_URL, DeviceIdentity(applicationContext), sessions)
            val unread = api.notifications(unreadOnly = true)
            val seen = applicationContext.getSharedPreferences("haochat_notification_seen", Context.MODE_PRIVATE)
            val known = seen.getStringSet(KEY_SEEN, emptySet()).orEmpty()
            val fresh = unread.filterNot { it.id in known }
            if (fresh.isNotEmpty()) {
                createChannel(applicationContext)
                fresh.take(5).forEach { item -> postPrivateNotification(applicationContext, item.id) }
                seen.edit {
                    putStringSet(KEY_SEEN, (known + unread.map { it.id }).toList().takeLast(200).toSet())
                }
            }
            Result.success()
        }.getOrElse { Result.retry() }
    }

    companion object {
        private const val CHANNEL_ID = "haochat_work_updates"
        private const val KEY_SEEN = "seen_ids"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<NotificationSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "haochat-notification-sync", ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork("haochat-notification-sync")
        }

        fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL_ID, "工作通知", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "HaoChat 未读工作通知"
                lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        private fun postPrivateNotification(context: Context, id: String) {
            if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_NOTIFICATIONS, true)
            val pending = PendingIntent.getActivity(context, id.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle("HaoChat 工作通知")
                .setContentText("你有一条新通知，打开应用查看")
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setAutoCancel(true).setContentIntent(pending).build()
            NotificationManagerCompat.from(context).notify(id.hashCode(), notification)
        }
    }
}
