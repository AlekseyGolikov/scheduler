//AppDatabase.kt
package com.example.scheduler

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [Alarm::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun alarmDao(): AlarmDao
 
    companion object {
        fun get(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "alarms.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
