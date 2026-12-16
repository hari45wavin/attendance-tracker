package com.hariom.attendancetracker.notifications

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hariom.attendancetracker.AttendanceApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Restores all scheduled class-end alarms after device reboot or when exact alarm
 * permission state changes in system settings.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        ) {
            return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as AttendanceApplication

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                app.alarmScheduler.syncAllClassAlarms()
            } finally {
                pendingResult.finish()
            }
        }
    }
}
