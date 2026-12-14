//AlarmReceiver.kt
package com.example.scheduler

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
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
        val message = intent.getStringExtra(AlarmScheduler.EXTRA_MESSAGE) ?: return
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
            .setAutoCancel(true)
            .setVibrate(if (vibrate) vibrationPattern else longArrayOf())
            .build()

        try {
            manager.notify(id.toInt(), notification)
        } catch (_: SecurityException) {
            // уведомления запрещены — будильник просто не покажется
        }

        // вибрация напрямую (надёжнее, чем через уведомление)
        if (vibrate) {
            try {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                    vm.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(
                        VibrationEffect.createWaveform(vibrationPattern, -1)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(vibrationPattern, -1)
                }
            } catch (_: Exception) {
                // вибрация недоступна — не критично
            }
        }

        // звук будильника
        var ringtone: Ringtone? = null
        if (soundUri != null) {
            try {
                val rt = RingtoneManager.getRingtone(
                    context,
                    Uri.parse(soundUri)
                )
                // играем через аудиоканал будильника
                rt.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .build()
                rt.play()
                ringtone = rt
            } catch (_: Exception) {
                // если файл недоступен — остаётся стандартный звук уведомления
            }
        }

        // сработавший будильник удаляем из базы,
        // чтобы BootReceiver не перевёл его снова после перезагрузки
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AppDatabase.get(context).alarmDao().delete(
                    Alarm(id = id, message = message, time = 0)
                )
            } finally {
                try {
                    ringtone?.stop()
                } catch (_: Exception) {
                }
                result.finish()
            }
        }
    }
}
