//BootReceiver.kt

package com.example.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AppDatabase.get(context).alarmDao()
                val now = System.currentTimeMillis()
                dao.getAllOnce()
                    .filter { it.time > now }
                    .forEach { AlarmScheduler.schedule(context, it) }
            } finally {
                result.finish()
            }
        }
    }
}
