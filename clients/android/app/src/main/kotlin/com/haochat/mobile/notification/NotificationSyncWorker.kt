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
import com.haochat.mobile.MainActivity
import com.haochat.mobile.network.HaoChatApi
import com.haochat.mobile.security.DeviceIdentity
import com.haochat.mobile.security.SecureSessionStore
import java.util.concurrent.TimeUnit
import java.util.UUID
import com.haochat.mobile.model.Session
import com.haochat.mobile.model.ApiException
import kotlinx.coroutines.CancellationException

internal fun deliveryBatch(unread: List<String>, seen: Set<String>) =
    unread.distinct().filterNot(seen::contains).take(5)

internal fun deliveryScope(account: Session) = "${account.tenantId}:${account.userId}"

class NotificationSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val revision = reminders.snapshot()
        val sessions = SecureSessionStore(applicationContext)
        val account = sessions.load() ?: return Result.success()
        val scope = deliveryScope(account)
        return runCatching {
            val api = HaoChatApi(DeviceIdentity(applicationContext, sessions.server.suffix), sessions)
            fun current() = !isStopped && sessions.load()?.let(::deliveryScope) == scope
            val preference = api.notificationPreference()
            if (!current()) return Result.success()
            val unread = api.notifications(unreadOnly = true)
            if (!current()) return Result.success()
            reminders.publish(revision) {
                if (!current()) return@publish
                val seen = applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                val known = seen.getStringSet(scope, emptySet()).orEmpty()
                val plan = deliveryPlan(unread, known, preference, java.time.LocalTime.now())
                val posted = plan.retained.toMutableSet()
                val manager = applicationContext.getSystemService(NotificationManager::class.java)
                for (id in plan.withdraw) {
                    if (!current()) return@publish
                    manager.cancel(id, 1)
                }
                createChannel(applicationContext)
                for (id in plan.pending) {
                    if (!current()) return@publish
                    val ticket = UUID.randomUUID().toString()
                    seen.edit { putString("$scope:$id", ticket) }
                    if (postPrivateNotification(applicationContext, id, ticket)) posted.add(id)
                    else seen.edit { remove("$scope:$id") }
                }
                if (!current()) return@publish
                seen.edit {
                    plan.withdraw.forEach { remove("$scope:$it") }
                    putStringSet(scope, posted)
                }
            }
            Result.success()
        }.getOrElse {
            if (it is CancellationException) throw it
            if (it is ApiException && it.status == 401) Result.success() else Result.retry()
        }
    }

    companion object {
        private val reminders = ReminderRevision()

        internal fun withdraw(context: Context, account: Session, id: String?) = reminders.invalidate {
            val scope = deliveryScope(account)
            val seen = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            val known = seen.getStringSet(scope, emptySet()).orEmpty()
            val removeIds = reminderIds(known, id)
            seen.edit {
                removeIds.forEach { remove("$scope:$it") }
                putStringSet(scope, known - removeIds)
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            removeIds.forEach { manager.cancel(it, 1) }
        }

        private const val CHANNEL_ID = "haochat_work_updates"
        private const val PREFERENCES = "haochat_notification_seen"
        private const val EXTRA_ID = "com.haochat.mobile.NOTIFICATION_ID"
        private const val EXTRA_TICKET = "com.haochat.mobile.NOTIFICATION_TICKET"

        fun consumeTarget(context: Context, intent: Intent): String? {
            val id = intent.getStringExtra(EXTRA_ID) ?: return null
            val ticket = intent.getStringExtra(EXTRA_TICKET) ?: return null
            intent.removeExtra(EXTRA_ID)
            intent.removeExtra(EXTRA_TICKET)
            val account = SecureSessionStore(context).load() ?: return null
            val key = "${deliveryScope(account)}:$id"
            val seen = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            return reminders.locked {
                if (seen.getString(key, null) != ticket) return@locked null
                seen.edit { remove(key) }
                id
            }
        }

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<NotificationSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "haochat-notification-sync", ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork("haochat-notification-sync")
            reminders.invalidate {
                context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit { clear() }
                NotificationManagerCompat.from(context).cancelAll()
            }
        }

        fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL_ID, "工作通知", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "HaoChat 未读工作通知"
                lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        private fun postPrivateNotification(context: Context, id: String, ticket: String): Boolean {
            if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE) return false
            val intent = Intent(context, MainActivity::class.java)
                .setAction("com.haochat.mobile.OPEN.${UUID.randomUUID()}")
                .putExtra(EXTRA_ID, id).putExtra(EXTRA_TICKET, ticket)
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
            NotificationManagerCompat.from(context).notify(id, 1, notification)
            return true
        }
    }
}
