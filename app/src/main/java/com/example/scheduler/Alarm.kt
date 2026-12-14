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
    val vibrate: Boolean = true
)
