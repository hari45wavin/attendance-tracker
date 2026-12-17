package com.hariom.attendancetracker.notifications

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.hariom.attendancetracker.AttendanceApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Restores all scheduled repeating and pending extra-class alarms after device reboot,
 * system time or timezone adjustments, or exact-alarm permission changes.
 */
class RescheduleAlarmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (!isSupportedAction(action)) {
            return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as AttendanceApplication

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                handleReschedule(
                    canScheduleExactAlarms = AlarmPermissionHelper.canScheduleExactAlarms(context),
                    syncBlock = { allowExact ->
                        app.alarmScheduler.syncAllClassAlarms(allowInexactFallback = !allowExact)
                    }
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal suspend fun handleReschedule(
        canScheduleExactAlarms: Boolean,
        timeoutMs: Long = RESCHEDULE_TIMEOUT_MS,
        syncBlock: suspend (allowExact: Boolean) -> Unit
    ) {
        runCatching {
            withTimeout(timeoutMs) {
                syncBlock(canScheduleExactAlarms)
            }
        }
    }

    companion object {
        const val RESCHEDULE_TIMEOUT_MS = 4500L

        fun isSupportedAction(action: String): Boolean {
            return action == Intent.ACTION_BOOT_COMPLETED ||
                action == Intent.ACTION_TIME_CHANGED ||
                action == Intent.ACTION_TIMEZONE_CHANGED ||
                action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        }
    }
}
