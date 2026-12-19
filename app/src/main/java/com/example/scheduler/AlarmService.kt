//AlarmService.kt
package com.example.scheduler

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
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

class AlarmService : Service() {

    companion object {
        const val ACTION_STOP = "com.example.scheduler.ACTION_STOP"
        const val ACTION_SNOOZE = "com.example.scheduler.ACTION_SNOOZE"

        // флаг для MainActivity: «сейчас звонит будильник?»
        @Volatile
        var isRunning = false
            private set
    }

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val notificationId = 1001

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManagerCompat.from(this).createNotificationChannel(
                NotificationChannel(
                    "alarm_channel",
                    "Будильники",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAlarm()
                return START_NOT_STICKY
            }
            ACTION_SNOOZE -> {
                snooze(intent)
                return START_NOT_STICKY
            }
        }

        val message = intent?.getStringExtra(AlarmScheduler.EXTRA_MESSAGE) ?: "Будильник"
        val soundUri = intent?.getStringExtra(AlarmScheduler.EXTRA_SOUND)
        val vibrate = intent?.getBooleanExtra(AlarmScheduler.EXTRA_VIBRATE, true) ?: true
        // громкость мелодии, 0..100 % — по умолчанию максимальная
        val volume = intent?.getIntExtra(AlarmScheduler.EXTRA_VOLUME, 100) ?: 100

        // обязательный вызов в первые 5 секунд после startForegroundService
        startForeground(notificationId, buildNotification(message))

        // ---- звук: зацикленный MediaPlayer на канале будильника ----
        try {
            player?.release()
            player = MediaPlayer().apply {
                val source = if (soundUri != null) Uri.parse(soundUri)
                else RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                setDataSource(this@AlarmService, source)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                isLooping = true
                prepare()
                // громкость плеера: 0..100 % → 0.0..1.0 на оба канала;
                // это независимая от системной громкости регулировка именно этой мелодии
                val vol = volume.coerceIn(0, 100) / 100f
                setVolume(vol, vol)
                start()
            }
        } catch (_: Exception) {
            // файл недоступен — будильник прозвенит без звука, но вибрация останется
        }

        // ---- вибрация: бесконечный паттерн ----
        if (vibrate) {
            val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            val pattern = longArrayOf(0L, 1000L, 500L, 1000L, 500L, 1000L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // 0 в конце createWaveform — повторение с индекса 0, то есть бесконечно
                v.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(pattern, 0)
            }
            vibrator = v
        }

        return START_NOT_STICKY
    }

    private fun buildNotification(message: String) =
        NotificationCompat.Builder(this, "alarm_channel")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Будильник")
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openAppPendingIntent())
            .setFullScreenIntent(openAppPendingIntent(), true)  // разворачивается на экране блокировки
            .setOngoing(true)
            .addAction(0, "Отложить (5 мин)", actionPendingIntent(ACTION_SNOOZE, 1002))
            .addAction(0, "Выключить", actionPendingIntent(ACTION_STOP, 1003))
            .build()

    private fun openAppPendingIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun actionPendingIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this, requestCode,
            Intent(this, AlarmService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun snooze(intent: Intent) {
        val delayMs = 5 * 60 * 1000L
        val trigger = System.currentTimeMillis() + delayMs
        val alarm = Alarm(
            message = intent.getStringExtra(AlarmScheduler.EXTRA_MESSAGE) ?: "Будильник",
            time = trigger,
            soundUri = intent.getStringExtra(AlarmScheduler.EXTRA_SOUND),
            vibrate = intent.getBooleanExtra(AlarmScheduler.EXTRA_VIBRATE, true)
        )
        CoroutineScope(Dispatchers.IO).launch {
            val id = AppDatabase.get(this@AlarmService).alarmDao().insert(alarm)
            AlarmScheduler.schedule(this@AlarmService, alarm.copy(id = id))
        }
        stopAlarm()
    }

    private fun stopAlarm() {
        try { player?.stop(); player?.release() } catch (_: Exception) { }
        player = null
        vibrator?.cancel()
        vibrator = null
        NotificationManagerCompat.from(this).cancel(notificationId)
        isRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        try { player?.release() } catch (_: Exception) { }
        vibrator?.cancel()
        isRunning = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null
}
