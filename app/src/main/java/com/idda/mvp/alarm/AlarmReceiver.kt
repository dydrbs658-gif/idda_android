package com.idda.mvp.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.idda.mvp.MainActivity
import com.idda.mvp.R
import com.idda.mvp.model.ActionType

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.getStringExtra(AlarmScheduler.EXTRA_ACTION)
            ?.let { runCatching { ActionType.valueOf(it) }.getOrNull() }
            ?: ActionType.Wash

        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "IDDA 알림", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "예약한 행동을 알려줘요."
                    lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                },
            )
        }

        val alarmIntent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_ALARM)
            .putExtra(AlarmScheduler.EXTRA_ACTION, action.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

        val pendingIntent = PendingIntent.getActivity(
            context,
            200 + action.ordinal,
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(action.alarmTitle)
            .setContentText("알림을 끄려면 인증이 필요해")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
            .setFullScreenIntent(pendingIntent, true)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Android 13+ can deny notification permission after onboarding.
        }
    }

    companion object {
        const val CHANNEL_ID = "idda_alarm"
        const val NOTIFICATION_ID = 1001
    }
}
