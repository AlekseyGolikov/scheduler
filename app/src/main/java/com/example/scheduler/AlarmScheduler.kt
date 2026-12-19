//AlarmScheduler.kt
package com.example.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

object AlarmScheduler {
    const val EXTRA_ID = "id"
    const val EXTRA_MESSAGE = "message"
    const val EXTRA_SOUND = "sound"
    const val EXTRA_VIBRATE = "vibrate"
    const val EXTRA_REPEAT_DAYS = "repeatDays"
    const val EXTRA_GROUP_ID = "groupId"
    const val EXTRA_VOLUME = "volume"

    fun schedule(context: Context, alarm: Alarm) {
        val manager = context.getSystemService(AlarmManager::class.java)

        // точные будильники на Android 12+ требуют разрешения
        if (Build.VERSION.SDK_INT >= 31 && !manager.canScheduleExactAlarms()) {
            // у вас уже есть переход в настройки в MainActivity —
            // здесь просто не ставим будильник
            return
        }

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_ID, alarm.id)
            putExtra(EXTRA_MESSAGE, alarm.message)
            putExtra(EXTRA_SOUND, alarm.soundUri)
            putExtra(EXTRA_VIBRATE, alarm.vibrate)
            // повторы и группа нужны AlarmActivity для кнопки «Отложить» —
            // отложенный будильник должен сохранить принадлежность к группе
            putExtra(EXTRA_REPEAT_DAYS, alarm.repeatDays)
            putExtra(EXTRA_GROUP_ID, alarm.groupId)
            putExtra(EXTRA_VOLUME, alarm.volume)
        }

        val pending = PendingIntent.getBroadcast(
            context,
            alarm.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.time, pending)
    }

    fun cancel(context: Context, id: Long) {
        val manager = context.getSystemService(AlarmManager::class.java)

        // extras не участвуют в сопоставлении PendingIntent (filterEquals их игнорирует),
        // важны только класс ресивера в интенте и requestCode
        val intent = Intent(context, AlarmReceiver::class.java)

        val pending = PendingIntent.getBroadcast(
            context,
            id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        manager.cancel(pending)
        pending.cancel()
    }
}
