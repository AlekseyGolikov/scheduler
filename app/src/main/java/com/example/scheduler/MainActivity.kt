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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import android.net.Uri
import androidx.compose.material3.HorizontalDivider
import java.time.format.DateTimeFormatter
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.automirrored.filled.ArrowBack


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (AlarmService.isRunning) {
            stopService(Intent(this, AlarmService::class.java))
        }


        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        lifecycleScope.launch {
            AppDatabase.get(this@MainActivity).alarmDao()
                .deleteExpired(System.currentTimeMillis())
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
    val days = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

    // индекс сегодняшнего дня недели: 0 = Пн … 6 = Вс
    val todayIndex = LocalDate.now().dayOfWeek.value - 1

    var showForm by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var date by remember { mutableStateOf<LocalDate?>(null) }
    var time by remember { mutableStateOf<LocalTime?>(null) }
    var soundUri by remember { mutableStateOf<Uri?>(null) }
    var vibrate by remember { mutableStateOf(true) }
    var selectedDays by remember { mutableStateOf(List(7) { false }) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var formDayIndex by remember { mutableStateOf(0) }
    var editingId by remember { mutableStateOf<Long?>(null) }


    // количество активных будильников на каждый день недели
    val alarmsByDay = remember(alarms) {
        val map = List(7) { 0 }.toMutableList()
        for (alarm in alarms) {
            val weekday = Instant.ofEpochMilli(alarm.time)
                .atZone(ZoneId.systemDefault())
                .dayOfWeek.value   // Пн = 1 … Вс = 7
            map[weekday - 1]++
        }
        map
    }

    LaunchedEffect(alarms) {
        val now = System.currentTimeMillis()
        alarms.filter { it.time <= now }.forEach { dao.delete(it) }
    }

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
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(16.dp)
        ) {
            if (!showForm) {
                // ---------- ГЛАВНЫЙ ЭКРАН: 7 прямоугольников ----------
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    days.forEachIndexed { index, label ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp),
                            onClick = {
                                // открыли форму с предвыбранным днём
                                selectedDays = List(7) { it == index }
                                formDayIndex = index
                                editingId = null
                                date = shiftDateToWeekday(LocalDate.now(), index)
                                showForm = true
                            }
                        ) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                // часть 1: 1/6 ширины — день недели
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .background(
                                            MaterialTheme.colorScheme.primaryContainer,
                                            RoundedCornerShape(12.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                // часть 2: 5/6 ширины — сводка будильников на этот день
                                Box(
                                    modifier = Modifier
                                        .weight(5f)
                                        .fillMaxHeight(),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = if (alarmsByDay[index] == 0)
                                            "Нет будильников"
                                        else
                                            "Будильников: ${alarmsByDay[index]}",
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // ---------- ФОРМА УСТАНОВКИ БУДИЛЬНИКА ----------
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

                // ---------- дни недели: выбор через пресеты ----------
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .padding(12.dp)
                ) {
                    Text(
                        text = "Установить повтор",
                        style = MaterialTheme.typography.titleSmall
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // 1) повтор по текущему дню недели
                        FilterChip(
                            selected = selectedDays == List(7) { it == todayIndex },
                            onClick = { selectedDays = List(7) { it == todayIndex } },
                            label = { Text("Только сегодня") }
                        )
                        // 2) будни: Пн–Пт
                        FilterChip(
                            selected = selectedDays == List(7) { it < 5 },
                            onClick = { selectedDays = List(7) { it < 5 } },
                            label = { Text("Будни") }
                        )
                        // 3) выходные: Сб, Вс
                        FilterChip(
                            selected = selectedDays == List(7) { it >= 5 },
                            onClick = { selectedDays = List(7) { it >= 5 } },
                            label = { Text("Выходные") }
                        )
                        // 4) каждый день
                        FilterChip(
                            selected = selectedDays.all { it },
                            onClick = { selectedDays = List(7) { true } },
                            label = { Text("Каждый день") }
                        )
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
                            // в режиме редактирования снимаем старый будильник и убираем его из базы —
                            // ниже создадим новые по актуальным значениям формы
                            val editId = editingId
                            if (editId != null) {
                                dao.deleteById(editId)
                                AlarmScheduler.cancel(context, editId)
                            }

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
                                AlarmScheduler.schedule(context, alarm.copy(id = id))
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
                                editingId = null
                                showForm = false
                                Toast.makeText(
                                    context,
                                    if (editId != null) "Изменения сохранены" else "Установлено будильников: $scheduled",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    Text(if (editingId == null) "Установить будильник" else "Сохранить изменения")
                }

                OutlinedButton(
                    onClick = {
                        editingId = null
                        showForm = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Text("Назад к дням недели")
                }


// ---------- Разделитель ----------
                HorizontalDivider(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    thickness = 1.dp
                )

// ---------- Будильники этого дня недели ----------
                val dayAlarms = alarms
                    .filter {
                        Instant.ofEpochMilli(it.time)
                            .atZone(ZoneId.systemDefault())
                            .dayOfWeek.value == formDayIndex + 1   // Пн = 1 … Вс = 7
                    }
                    .sortedBy { it.time }

                Text(
                    text = "Будильники на ${days[formDayIndex]}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                if (dayAlarms.isEmpty()) {
                    Text(
                        text = "На этот день будильников нет",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        dayAlarms.forEach { alarm ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        val zoned = Instant.ofEpochMilli(alarm.time)
                                            .atZone(ZoneId.systemDefault())

                                        Text(
                                            text = zoned.format(
                                                DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
                                            ),
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = alarm.message.ifBlank { "(без сообщения)" },
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            text = buildString {
                                                if (alarm.soundUri != null) append("звук · ")
                                                if (alarm.vibrate) append("вибрация")
                                                if (!alarm.soundUri.isNullOrBlank() && !alarm.vibrate) append("тихий")
                                            }.ifBlank { "тихий" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    IconButton(onClick = {
                                        val zoned = Instant.ofEpochMilli(alarm.time)
                                            .atZone(ZoneId.systemDefault())

                                        editingId = alarm.id
                                        message = alarm.message
                                        date = zoned.toLocalDate()
                                        time = zoned.toLocalTime()
                                        soundUri = alarm.soundUri?.let { Uri.parse(it) }
                                        vibrate = alarm.vibrate
                                        selectedDays = List(7) { (zoned.dayOfWeek.value - 1) == it }
                                        formDayIndex = zoned.dayOfWeek.value - 1
                                        showForm = true
                                    }) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "Редактировать будильник",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    IconButton(onClick = {
                                        scope.launch {
                                            dao.delete(alarm)
                                            AlarmScheduler.cancel(context, alarm.id)
                                        }
                                    }) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Удалить будильник",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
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
