package com.hariom.attendancetracker.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hariom.attendancetracker.AttendanceApplication
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles inline 'Yes', 'No', and 'Cancelled' notification action taps in the background:
 * updates the Room database and dismisses only the tapped notification so unanswered alerts
 * remain stacked in the tray.
 */
class AttendanceActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_RECORD_ATTENDANCE) return

        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        val subjectId = intent.getLongExtra(EXTRA_SUBJECT_ID, -1L)
        val scheduleSlotId = intent.getLongExtra(EXTRA_SCHEDULE_SLOT_ID, -1L).takeIf { it > 0L }
        val date = intent.getStringExtra(EXTRA_DATE) ?: return
        val startTime = intent.getStringExtra(EXTRA_START_TIME) ?: return
        val endTime = intent.getStringExtra(EXTRA_END_TIME) ?: return
        val statusName = intent.getStringExtra(EXTRA_STATUS) ?: return
        val status = AttendanceStatus.entries.firstOrNull { it.name == statusName } ?: return
        if (subjectId <= 0L) return

        val pendingResult = goAsync()
        val app = context.applicationContext as AttendanceApplication

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                handleActionInBackground(
                    repository = app.repository,
                    subjectId = subjectId,
                    date = date,
                    startTime = startTime,
                    endTime = endTime,
                    status = status,
                    scheduleSlotId = scheduleSlotId,
                    dismissNotification = {
                        AttendanceNotificationHelper.dismissNotification(context, notificationId)
                    }
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal suspend fun handleActionInBackground(
        repository: AttendanceRepository,
        subjectId: Long,
        date: String,
        startTime: String,
        endTime: String,
        status: AttendanceStatus,
        scheduleSlotId: Long? = null,
        dismissNotification: () -> Unit
    ) {
        repository.markSlotAttendance(
            subjectId = subjectId,
            date = date,
            startTime = startTime,
            endTime = endTime,
            status = status,
            isExtra = scheduleSlotId == null,
            scheduleSlotId = scheduleSlotId
        )
        dismissNotification()
    }

    companion object {
        const val ACTION_RECORD_ATTENDANCE =
            "com.hariom.attendancetracker.ACTION_RECORD_ATTENDANCE"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_SUBJECT_ID = "extra_subject_id"
        const val EXTRA_SCHEDULE_SLOT_ID = "extra_schedule_slot_id"
        const val EXTRA_DATE = "extra_date"
        const val EXTRA_START_TIME = "extra_start_time"
        const val EXTRA_END_TIME = "extra_end_time"
        const val EXTRA_STATUS = "extra_status"
    }
}
