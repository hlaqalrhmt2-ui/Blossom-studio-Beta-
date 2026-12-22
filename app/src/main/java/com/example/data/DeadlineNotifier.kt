package com.example.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.R

private const val CHANNEL_DEADLINES = "blossom_deadlines"

object DeadlineNotifier {
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_DEADLINES,
                "تذكيرات المواعيد النهائية",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "إشعارات مواعيد تسليم مشاريع Blossom Studio"
            }
            manager?.createNotificationChannel(channel)
        }
    }

    fun scheduleReminder(context: Context, projectId: String, projectTitle: String, triggerAtMs: Long) {
        ensureChannel(context)
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, DeadlineReceiver::class.java).apply {
            putExtra("project_title", projectTitle)
            putExtra("project_id", projectId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            projectId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
    }

    fun showImmediateConfirmation(context: Context, projectTitle: String) {
        ensureChannel(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val notification = NotificationCompat.Builder(context, CHANNEL_DEADLINES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("تم جدولة التذكير — Blossom Studio")
            .setContentText("سيتم تنبيهك قبل موعد تسليم مشروع: $projectTitle")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(projectTitle.hashCode(), notification)
        } catch (_: SecurityException) {
            // Permission not granted
        }
    }
}

class DeadlineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        DeadlineNotifier.ensureChannel(context)
        val title = intent.getStringExtra("project_title") ?: "مشروع موسيقي"
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val notification = NotificationCompat.Builder(context, CHANNEL_DEADLINES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("موعد نهائي قريب — Blossom Studio")
            .setContentText("تذكير بإكمال وتصدير مشروع: $title")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify((title + "_due").hashCode(), notification)
        } catch (_: SecurityException) {
            // Permission denied at runtime
        }
    }
}
