//MainActivity.kt
package com.example.scheduler

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.net.Uri
import androidx.compose.material3.HorizontalDivider
import java.time.format.DateTimeFormatter
import androidx.lifecycle.lifecycleScope
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.launch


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
    var soundName by remember { mutableStateOf<String?>(null) }
    var vibrate by remember { mutableStateOf(true) }
    // громкость мелодии, 0..100 %
    var volume by remember { mutableStateOf(100) }
    var selectedDays by remember { mutableStateOf(List(7) { false }) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var formDayIndex by remember { mutableStateOf(0) }
    // группа редактируемого будильника: null — создание нового, иначе — правка всей группы
    var editingGroupId by remember { mutableStateOf<Long?>(null) }
    var repeatExpanded by remember { mutableStateOf(false) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }
    // запись, для которой открыт диалог удаления (с повторами)
    var alarmToDelete by remember { mutableStateOf<Alarm?>(null) }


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
            soundName = getSoundDisplayName(context, uri)
        }
    }

    // ---------- предпрослушивание: играет, пока удерживается бегунок громкости ----------
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    fun startPreview(volumePct: Int) {
        // уже играет — просто подстраиваем громкость, не пересоздавая плеер
        previewPlayer?.let { player ->
            try {
                val vol = volumePct.coerceIn(0, 100) / 100f
                player.setVolume(vol, vol)
            } catch (_: Exception) { }
            return
        }

        try {
            val mp = MediaPlayer()
            // если мелодия не выбрана — играем системный звук будильника;
            // soundUri здесь уже Uri? — парсить его не нужно
            val source = soundUri
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            mp.setDataSource(context, source)
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mp.isLooping = true
            val vol = volumePct.coerceIn(0, 100) / 100f
            mp.setVolume(vol, vol)
            mp.prepare()
            mp.start()
            previewPlayer = mp
        } catch (_: Exception) {
            // файл недоступен — просто не звучит
        }
    }

    fun stopPreview() {
        try {
            previewPlayer?.stop()
            previewPlayer?.release()
        } catch (_: Exception) { }
        previewPlayer = null
    }

    // уходим из формы — глушим предпрослушивание, если вдруг ещё играет
    DisposableEffect(Unit) {
        onDispose { stopPreview() }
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
                                // открыли форму «с нуля»: все поля пустые
                                message = ""
                                date = null
                                time = null
                                soundUri = null
                                soundName = null
                                vibrate = true
                                volume = 100
                                selectedDays = List(7) { false }
                                formDayIndex = index
                                editingGroupId = null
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

                // ---------- Кнопка удаления всех будильников ----------
                Spacer(modifier = Modifier.height(32.dp))

                OutlinedButton(
                    onClick = { showDeleteAllConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Удалить все будильники")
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

                // ---------- Установить повтор: выпадающий список ----------
                // подпись в поле: определяется текущим набором выбранных дней
                val repeatLabel = when {
                    selectedDays.none { it } -> "Не повторять"
                    selectedDays == List(7) { it == todayIndex } -> "Только сегодня"
                    selectedDays == List(7) { it < 5 } -> "Будни"
                    selectedDays == List(7) { it >= 5 } -> "Выходные"
                    selectedDays.all { it } -> "Каждый день"
                    else -> days[selectedDays.indexOfFirst { it }]  // отдельный день недели (после «Редактировать»)
                }

                ExposedDropdownMenuBox(
                    expanded = repeatExpanded,
                    onExpandedChange = { repeatExpanded = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    OutlinedTextField(
                        value = repeatLabel,
                        onValueChange = { },
                        readOnly = true,
                        label = { Text("Установить повтор") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = repeatExpanded)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = repeatExpanded,
                        onDismissRequest = { repeatExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Не повторять") },
                            onClick = {
                                selectedDays = List(7) { false }
                                repeatExpanded = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Только сегодня") },
                            onClick = {
                                selectedDays = List(7) { it == todayIndex }
                                repeatExpanded = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Будни") },
                            onClick = {
                                selectedDays = List(7) { it < 5 }
                                repeatExpanded = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Выходные") },
                            onClick = {
                                selectedDays = List(7) { it >= 5 }
                                repeatExpanded = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Каждый день") },
                            onClick = {
                                selectedDays = List(7) { true }
                                repeatExpanded = false
                            }
                        )
                    }
                }


                // мелодия
                TextButton(onClick = { soundPicker.launch(arrayOf("audio/*")) }) {
                    Text(
                        text = "Звук: ${soundName ?: "по умолчанию"}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // ---------- громкость мелодии ----------
                Text(
                    text = "Громкость: ${volume}%",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = volume.toFloat(),
                    onValueChange = {
                        volume = it.toInt()
                        // пока бегунок удерживается — мелодия играет,
                        // громкость подстраивается без перезапуска плеера
                        startPreview(it.toInt())
                    },
                    onValueChangeFinished = {
                        // отпустили бегунок — тишина
                        stopPreview()
                    },
                    valueRange = 0f..100f,
                    modifier = Modifier.fillMaxWidth()
                )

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

                        // маска выбранных дней сохраняется в записи,
                        // чтобы при редактировании восстановить пресет повтора
                        val repeatMask = selectedDays.indices.fold(0) { acc, i ->
                            if (selectedDays[i]) acc or (1 shl i) else acc
                        }

                        scope.launch {
                            // в режиме редактирования снимаем из AlarmManager и удаляем из базы
                            // ВСЕ записи группы (все повторы), затем создаём новые
                            val editGroup = editingGroupId
                            if (editGroup != null) {
                                alarms.filter { it.groupId == editGroup }.forEach { alarm ->
                                    AlarmScheduler.cancel(context, alarm.id)
                                }
                                dao.deleteByGroup(editGroup)
                            }

                            // новая группа получает свежий идентификатор,
                            // редактируемая — сохраняет прежний
                            val groupId = editGroup ?: System.currentTimeMillis()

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
                                    vibrate = vibrate,
                                    repeatDays = repeatMask,
                                    groupId = groupId,
                                    volume = volume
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
                                soundName = null
                                volume = 100
                                selectedDays = List(7) { false }
                                editingGroupId = null
                                showForm = false
                                Toast.makeText(
                                    context,
                                    if (editGroup != null) "Изменения сохранены" else "Установлено будильников: $scheduled",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    Text(if (editingGroupId == null) "Установить будильник" else "Сохранить изменения")
                }

                OutlinedButton(
                    onClick = {
                        editingGroupId = null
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
                                                if (alarm.soundUri != null) append("громкость ${alarm.volume}% · ")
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

                                        editingGroupId = alarm.groupId
                                        message = alarm.message
                                        date = zoned.toLocalDate()
                                        time = zoned.toLocalTime()
                                        soundUri = alarm.soundUri?.let { Uri.parse(it) }
                                        soundName = alarm.soundUri
                                            ?.let { Uri.parse(it) }
                                            ?.let { getSoundDisplayName(context, it) }
                                        vibrate = alarm.vibrate
                                        volume = alarm.volume
                                        // восстанавливаем набор повторов из сохранённой маски
                                        selectedDays = List(7) { alarm.repeatDays and (1 shl it) != 0 }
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
                                        alarmToDelete = alarm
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

    if (showDeleteAllConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAllConfirm = false },
            title = { Text("Удалить все будильники?") },
            text = { Text("Будут удалены все записи (${alarms.size} шт.). Отменить это нельзя.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteAllConfirm = false
                    scope.launch {
                        // сначала снимаем все будильники из AlarmManager,
                        // иначе они прозвенят «из ниоткуда» после удаления из базы
                        alarms.forEach { alarm ->
                            AlarmScheduler.cancel(context, alarm.id)
                        }
                        dao.deleteAll()
                    }
                }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllConfirm = false }) { Text("Отмена") }
            }
        )
    }

    if (alarmToDelete != null) {
        // повторы этой записи в базе
        val groupAlarms = alarms.filter { it.groupId == alarmToDelete!!.groupId }

        if (groupAlarms.size > 1) {
            AlertDialog(
                onDismissRequest = { alarmToDelete = null },
                title = { Text("Удалить будильник?") },
                text = { Text("У этой записи есть повторы (${groupAlarms.size} шт.). Что удалить?") },
                confirmButton = {
                    TextButton(onClick = {
                        val group = alarmToDelete!!.groupId
                        alarmToDelete = null
                        scope.launch {
                            groupAlarms.forEach { alarm ->
                                AlarmScheduler.cancel(context, alarm.id)
                            }
                            dao.deleteByGroup(group)
                        }
                    }) { Text("Все повторы") }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = {
                            val target = alarmToDelete!!
                            alarmToDelete = null
                            scope.launch {
                                AlarmScheduler.cancel(context, target.id)
                                dao.deleteById(target.id)
                            }
                        }) { Text("Только эту запись") }
                        TextButton(onClick = { alarmToDelete = null }) { Text("Отмена") }
                    }
                }
            )
        } else {
            // повторов нет — удаляем сразу, без вопросов
            val target = alarmToDelete!!
            alarmToDelete = null
            LaunchedEffect(Unit) {
                AlarmScheduler.cancel(context, target.id)
                dao.deleteById(target.id)
            }
        }
    }
}

// сдвигает дату на ближайший указанный день недели (0 = Пн … 6 = Вс)
private fun shiftDateToWeekday(base: LocalDate, dayIndex: Int): LocalDate {
    val diff = (dayIndex + 1 - base.dayOfWeek.value + 7) % 7
    return base.plusDays(diff.toLong())
}

// возвращает имя файла мелодии по его Uri (null, если узнать не удалось)
private fun getSoundDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    } catch (e: Exception) {
        null
    }
}
