//Alarm.kt
package com.example.scheduler

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "alarms")
data class Alarm(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val message: String,
    val time: Long, // миллисекунды с 1970 года
    val soundUri: String? = null,
    val vibrate: Boolean = true,
    // битовая маска повторов: бит i (0 = Пн … 6 = Вс) — повтор в этот день недели
    val repeatDays: Int = 0,
    // идентификатор группы: все повторы одного будильника имеют один groupId
    val groupId: Long = 0,
    // громкость воспроизведения мелодии, 0..100 %
    val volume: Int = 100
)
