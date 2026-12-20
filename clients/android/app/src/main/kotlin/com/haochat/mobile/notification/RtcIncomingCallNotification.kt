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
import com.haochat.mobile.MainActivity

object RtcIncomingCallNotification {
    private const val CHANNEL_ID = "haochat_incoming_calls"
    const val EXTRA_CALL_ID = "com.haochat.mobile.RTC_CALL_ID"
    const val EXTRA_CALL_ACTION = "com.haochat.mobile.RTC_CALL_ACTION"
    const val ACTION_ACCEPT = "ACCEPT"
    const val ACTION_REJECT = "REJECT"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "语音来电", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "HaoChat 企业语音来电"
            lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            setShowBadge(false)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun show(context: Context, callId: String) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return
        createChannel(context)
        val intent = Intent(context, MainActivity::class.java).putExtra(EXTRA_CALL_ID, callId)
        val pending = PendingIntent.getActivity(context, callId.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val accept = PendingIntent.getActivity(
            context, callId.hashCode() xor 0x41,
            Intent(context, MainActivity::class.java).putExtra(EXTRA_CALL_ID, callId)
                .putExtra(EXTRA_CALL_ACTION, ACTION_ACCEPT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val reject = PendingIntent.getActivity(
            context, callId.hashCode() xor 0x52,
            Intent(context, MainActivity::class.java).putExtra(EXTRA_CALL_ID, callId)
                .putExtra(EXTRA_CALL_ACTION, ACTION_REJECT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle("HaoChat 语音来电")
            .setContentText("企业成员正在呼叫，打开应用处理")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .addAction(android.R.drawable.sym_call_incoming, "接听", accept)
            .addAction(android.R.drawable.sym_call_missed, "拒绝", reject)
            .build()
        NotificationManagerCompat.from(context).notify(callId.hashCode(), notification)
    }

    fun cancel(context: Context, callId: String) {
        NotificationManagerCompat.from(context).cancel(callId.hashCode())
    }
}
