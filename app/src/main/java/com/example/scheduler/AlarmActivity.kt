//AlarmActivity.kt
package com.example.scheduler

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter



class AlarmActivity : ComponentActivity() {

    // id текущего будильника — нужен обработчику кнопки питания
    private var currentAlarmId: Long = 0L
    // защита от двойного срабатывания (кнопка + экранные кнопки одновременно)
    private var dismissed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // показываем поверх экрана блокировки и скринсейвера, включаем экран
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        // не гасим экран, пока окно открыто
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ID, 0)
        currentAlarmId = alarmId
        val message = intent.getStringExtra(AlarmScheduler.EXTRA_MESSAGE).orEmpty()
        val soundUri = intent.getStringExtra(AlarmScheduler.EXTRA_SOUND)
        val vibrate = intent.getBooleanExtra(AlarmScheduler.EXTRA_VIBRATE, true)
        val repeatDays = intent.getIntExtra(AlarmScheduler.EXTRA_REPEAT_DAYS, 0)
        val groupId = intent.getLongExtra(AlarmScheduler.EXTRA_GROUP_ID, 0)
        val volume = intent.getIntExtra(AlarmScheduler.EXTRA_VOLUME, 100)

        val timeText = Instant.now()
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("HH:mm"))

        setContent {
            MaterialTheme {
                AlarmRingingScreen(
                    timeText = timeText,
                    message = message,
                    onStop = { dismiss(alarmId) },
                    onSnooze = { snooze(alarmId, message, soundUri, vibrate, repeatDays, groupId, volume) }
                )
            }
        }
    }

    // кнопка питания отключает будильник
    // экран в момент нажатия уже включён (своим же нажатием или turnScreenOn),
    // иначе первое нажатие система тратит на пробуждение экрана — это нормально
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_POWER) {
            dismiss(currentAlarmId)
            return true // не пускаем событие дальше — экран не погаснет
        }
        return super.onKeyDown(keyCode, event)
    }

    // «Отключить»: гасим звук, убираем запись из базы, закрываем окно
    private fun dismiss(alarmId: Long) {
        if (dismissed) return
        dismissed = true
        lifecycleScope.launch {
            stopService(Intent(this@AlarmActivity, AlarmService::class.java))
            if (alarmId != 0L) {
                AppDatabase.get(this@AlarmActivity).alarmDao().deleteById(alarmId)
            }
            finish()
        }
    }

    // «Отложить»: та же запись, но на 10 минут позже; группа, повторы и громкость сохраняются
    private fun snooze(
        alarmId: Long,
        message: String,
        soundUri: String?,
        vibrate: Boolean,
        repeatDays: Int,
        groupId: Long,
        volume: Int
    ) {
        lifecycleScope.launch {
            val dao = AppDatabase.get(this@AlarmActivity).alarmDao()
            stopService(Intent(this@AlarmActivity, AlarmService::class.java))

            val newTime = System.currentTimeMillis() + 10 * 60 * 1000L
            val newAlarm = Alarm(
                message = message,
                time = newTime,
                soundUri = soundUri,
                vibrate = vibrate,
                repeatDays = repeatDays,
                groupId = groupId,
                volume = volume
            )
            if (alarmId != 0L) dao.deleteById(alarmId)
            val newId = dao.insert(newAlarm)
            AlarmScheduler.schedule(this@AlarmActivity, newAlarm.copy(id = newId))
            finish()
        }
    }
}

@Composable
fun AlarmRingingScreen(
    timeText: String,
    message: String,
    onStop: () -> Unit,
    onSnooze: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = timeText,
            style = MaterialTheme.typography.displayLarge,
            fontSize = 72.sp
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = message.ifBlank { "Будильник" },
            style = MaterialTheme.typography.headlineSmall
        )

        Spacer(modifier = Modifier.height(48.dp))

        Button(
            onClick = onStop,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text("Отключить", fontSize = 18.sp)
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = onSnooze,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text("Отложить на 10 минут", fontSize = 18.sp)
        }
    }
}
