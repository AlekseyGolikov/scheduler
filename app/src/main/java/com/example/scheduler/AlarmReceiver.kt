//AlarmReceiver.kt
package com.example.scheduler

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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

        val manager = NotificationManagerCompat.from(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    "alarm_channel",
                    "Будильники",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }

        val openApp = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val vibrationPattern = longArrayOf(0L, 1000L, 100L, 1000L, 100L, 1000L)

        val notification = NotificationCompat.Builder(context, "alarm_channel")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Будильник")
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openApp)
            .setFullScreenIntent(openApp, true)
            .setAutoCancel(true)
            .setVibrate(if (vibrate) vibrationPattern else longArrayOf())
            .build()

        try {
            manager.notify(id.toInt(), notification)
        } catch (_: SecurityException) {
            // уведомления запрещены — будильник просто не покажется
        }

        // ---- звук и вибрация теперь в foreground-сервисе ----
        val serviceIntent = Intent(context, AlarmService::class.java)
            .putExtra(AlarmScheduler.EXTRA_ID, id)
            .putExtra(AlarmScheduler.EXTRA_MESSAGE, message)
            .putExtra(AlarmScheduler.EXTRA_SOUND, soundUri)
            .putExtra(AlarmScheduler.EXTRA_VIBRATE, vibrate)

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
