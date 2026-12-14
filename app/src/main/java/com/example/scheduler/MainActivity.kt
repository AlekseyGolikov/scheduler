//MainActivity.kt
package com.example.scheduler

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import android.net.Uri

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        setContent {
            MaterialTheme {
                val dao = remember { AppDatabase.get(this).alarmDao() }
                AlarmScreen(dao)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmScreen(dao: AlarmDao) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val alarms by dao.getAll().collectAsState(initial = emptyList())

    val now = LocalTime.now()
    var message by remember { mutableStateOf("") }
    var date by remember { mutableStateOf<LocalDate?>(null) }
    var time by remember { mutableStateOf<LocalTime?>(null) }
    var soundUri by remember { mutableStateOf<Uri?>(null) }
    var vibrate by remember { mutableStateOf(true) }
    var selectedDays by remember { mutableStateOf(List(7) { false }) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    // запрос разрешения на уведомления (Android 13+)
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    // выбор мелодии
    val soundPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            // сохраняем право читать этот файл даже после перезагрузки
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            soundUri = uri
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = { TopAppBar(title = { Text("Будильник") }) }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .fillMaxSize()
        ) {
            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                label = { Text("Сообщение") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = date?.toString() ?: "",
                onValueChange = { },
                label = { Text("Дата") },
                readOnly = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                trailingIcon = {
                    TextButton(onClick = { showDatePicker = true }) { Text("Выбрать") }
                }
            )

            OutlinedTextField(
                value = time?.toString() ?: "",
                onValueChange = { },
                label = { Text("Время") },
                readOnly = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                trailingIcon = {
                    TextButton(onClick = { showTimePicker = true }) { Text("Выбрать") }
                }
            )

            // дни недели
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Повтор:", modifier = Modifier.padding(end = 4.dp))
                listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEachIndexed { index, label ->
                    Checkbox(
                        checked = selectedDays[index],
                        onCheckedChange = {
                            selectedDays = selectedDays
                                .toMutableList()
                                .also { it[index] = !selectedDays[index] }
                        }
                    )
                    Text(label)
                }
            }

            // мелодия
            TextButton(onClick = { soundPicker.launch(arrayOf("audio/*")) }) {
                Text("Звук: ${if (soundUri == null) "по умолчанию" else "выбран"}")
            }

            // вибрация
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = vibrate,
                    onCheckedChange = { vibrate = it }
                )
                Text("Вибрация")
            }

            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    val d = date
                    val t = time
                    if (message.isBlank() || d == null || t == null) {
                        Toast.makeText(context, "Заполните все поля", Toast.LENGTH_SHORT).show()
                        return@Button
                    }

                    val manager = context.getSystemService(AlarmManager::class.java)
                    if (Build.VERSION.SDK_INT >= 31 && !manager.canScheduleExactAlarms()) {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                        )
                        return@Button
                    }

                    // если дни выбраны — создаём будильник на каждый день,
                    // если нет — один будильник на выбранную дату
                    val targets: List<LocalDate> =
                        if (selectedDays.any { it })
                            selectedDays.indices
                                .filter { selectedDays[it] }
                                .map { shiftDateToWeekday(d, it) }
                        else listOf(d)

                    scope.launch {
                        var scheduled = 0
                        for (targetDate in targets) {
                            val trigger = targetDate.atTime(t)
                                .atZone(ZoneId.systemDefault())
                                .toInstant()
                                .toEpochMilli()

                            if (trigger <= System.currentTimeMillis()) continue

                            val alarm = Alarm(
                                message = message,
                                time = trigger,
                                soundUri = soundUri?.toString(),
                                vibrate = vibrate
                            )
                            val id = dao.insert(alarm)
                            AlarmScheduler.schedule(
                                context,
                                alarm.copy(id = id)
                            )
                            scheduled++
                        }

                        if (scheduled == 0) {
                            Toast.makeText(context, "Это время уже прошло", Toast.LENGTH_SHORT).show()
                        } else {
                            message = ""
                            date = null
                            time = null
                            soundUri = null
                            selectedDays = List(7) { false }
                            Toast.makeText(
                                context,
                                "Установлено будильников: $scheduled",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
            ) {
                Text("Установить будильник")
            }

            Text(
                text = "Активные будильники",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 24.dp, bottom = 8.dp)
            )

            LazyColumn {
                items(alarms) { alarm ->
                    val format = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(alarm.message)
                            Text(
                                text = format.format(Date(alarm.time)),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        IconButton(onClick = {
                            AlarmScheduler.cancel(context, alarm.id)
                            scope.launch { dao.delete(alarm) }
                        }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Удалить"
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { millis ->
                        date = Instant.ofEpochMilli(millis)
                            .atZone(ZoneId.systemDefault())
                            .toLocalDate()
                    }
                    showDatePicker = false
                }) { Text("ОК") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Отмена") }
            }
        ) {
            DatePicker(state = state)
        }
    }

    if (showTimePicker) {
        val state = rememberTimePickerState(
            initialHour = time?.hour ?: now.hour,
            initialMinute = time?.minute ?: now.minute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    time = LocalTime.of(state.hour, state.minute)
                    showTimePicker = false
                }) { Text("ОК") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Отмена") }
            },
            text = { TimePicker(state = state) }
        )
    }
}

// сдвигает дату на ближайший указанный день недели (0 = Пн … 6 = Вс)
private fun shiftDateToWeekday(base: LocalDate, dayIndex: Int): LocalDate {
    val diff = (dayIndex + 1 - base.dayOfWeek.value + 7) % 7
    return base.plusDays(diff.toLong())
}
