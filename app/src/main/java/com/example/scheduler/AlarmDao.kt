//AlarmDao.kt
package com.example.scheduler

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarms ORDER BY time ASC")
    fun getAll(): Flow<List<Alarm>>

    @Query("SELECT * FROM alarms")
    suspend fun getAllOnce(): List<Alarm>

    @Insert
    suspend fun insert(alarm: Alarm): Long

    @Delete
    suspend fun delete(alarm: Alarm)

    // удаление одним запросом — быстрее, чем по одному
    @Query("DELETE FROM alarms WHERE time <= :now")
    suspend fun deleteExpired(now: Long)

    @Query("DELETE FROM alarms WHERE id = :id")
    suspend fun deleteById(id: Long)

    // полное удаление всех записей одним запросом
    @Query("DELETE FROM alarms")
    suspend fun deleteAll()

    // удаление всех записей одной группы (все повторы будильника)
    @Query("DELETE FROM alarms WHERE groupId = :groupId")
    suspend fun deleteByGroup(groupId: Long)
}
