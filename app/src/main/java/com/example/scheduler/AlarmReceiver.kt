//AlarmReceiver.kt
package com.example.scheduler

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch


class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(AlarmScheduler.EXTRA_ID, -1)
        val message = intent.getStringExtra(AlarmScheduler.EXTRA_MESSAGE)
            ?: "Будильник" // дефолт вместо return — чтобы доходили до удаления из базы
        val soundUri = intent.getStringExtra(AlarmScheduler.EXTRA_SOUND)
        val vibrate = intent.getBooleanExtra(AlarmScheduler.EXTRA_VIBRATE, true)
        val repeatDays = intent.getIntExtra(AlarmScheduler.EXTRA_REPEAT_DAYS, 0)
        val groupId = intent.getLongExtra(AlarmScheduler.EXTRA_GROUP_ID, 0)
        val volume = intent.getIntExtra(AlarmScheduler.EXTRA_VOLUME, 100)

        // активити будильника — то самое окно с «Отключить» и «Отложить на 10 минут»
        val openAlarm = PendingIntent.getActivity(
            context, id.toInt(),
            Intent(context, AlarmActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(AlarmScheduler.EXTRA_ID, id)
                putExtra(AlarmScheduler.EXTRA_MESSAGE, message)
                putExtra(AlarmScheduler.EXTRA_SOUND, soundUri)
                putExtra(AlarmScheduler.EXTRA_VIBRATE, vibrate)
                putExtra(AlarmScheduler.EXTRA_REPEAT_DAYS, repeatDays)
                putExtra(AlarmScheduler.EXTRA_GROUP_ID, groupId)
                putExtra(AlarmScheduler.EXTRA_VOLUME, volume)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val manager = NotificationManagerCompat.from(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    "alarm_channel",
                    "Будильники",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    setBypassDnd(true)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                }
            )
        }

        val vibrationPattern = longArrayOf(0L, 1000L, 100L, 1000L, 100L, 1000L)

        val notification = NotificationCompat.Builder(context, "alarm_channel")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Будильник")
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openAlarm)
            .setFullScreenIntent(openAlarm, true)
            .setAutoCancel(true)
            .setVibrate(if (vibrate) vibrationPattern else longArrayOf())
            .build()

        try {
            manager.notify(id.toInt(), notification)
        } catch (_: SecurityException) {
            // уведомления запрещены — будильник просто не покажется
        }

        // на Android 10+ прямой запуск активити из фона запрещён — окно откроет
        // полноэкранное уведомление выше. На старых версиях запускаем напрямую:
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            try {
                context.startActivity(
                    Intent(context, AlarmActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        putExtra(AlarmScheduler.EXTRA_ID, id)
                        putExtra(AlarmScheduler.EXTRA_MESSAGE, message)
                        putExtra(AlarmScheduler.EXTRA_SOUND, soundUri)
                        putExtra(AlarmScheduler.EXTRA_VIBRATE, vibrate)
                        putExtra(AlarmScheduler.EXTRA_REPEAT_DAYS, repeatDays)
                        putExtra(AlarmScheduler.EXTRA_GROUP_ID, groupId)
                        putExtra(AlarmScheduler.EXTRA_VOLUME, volume)
                    }
                )
            } catch (_: Exception) {
            }
        }

        // ---- звук и вибрация теперь в foreground-сервисе ----
        val serviceIntent = Intent(context, AlarmService::class.java)
            .putExtra(AlarmScheduler.EXTRA_ID, id)
            .putExtra(AlarmScheduler.EXTRA_MESSAGE, message)
            .putExtra(AlarmScheduler.EXTRA_SOUND, soundUri)
            .putExtra(AlarmScheduler.EXTRA_VIBRATE, vibrate)
            .putExtra(AlarmScheduler.EXTRA_VOLUME, volume)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        } catch (_: Exception) {
            // фоновый старт сервиса запрещён (Android 12+ на некоторых прошивках) —
            // останется уведомление выше, как запасной вариант
        }

        // сработавший будильник удаляем из базы,
        // чтобы BootReceiver не перевёл его снова после перезагрузки
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AppDatabase.get(context).alarmDao().deleteById(id)
            } catch (_: Exception) {
            }
            result.finish()
        }
    }
}
