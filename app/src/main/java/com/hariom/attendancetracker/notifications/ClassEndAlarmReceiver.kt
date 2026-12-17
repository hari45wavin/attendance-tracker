package com.hariom.attendancetracker.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hariom.attendancetracker.AttendanceApplication
import com.hariom.attendancetracker.data.local.AttendanceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Fires at the exact endTime of a scheduled [com.hariom.attendancetracker.data.local.WeeklySchedule]
 * slot, ensures a pending log exists, displays a persistent notification with quick actions,
 * and schedules next week's occurrence.
 */
class ClassEndAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CLASS_ENDED) return

        val scheduleId = intent.getLongExtra(EXTRA_SCHEDULE_ID, -1L)
        val logId = intent.getLongExtra(EXTRA_LOG_ID, -1L)
        val subjectId = intent.getLongExtra(EXTRA_SUBJECT_ID, -1L)
        val classDate = intent.getStringExtra(EXTRA_CLASS_DATE) ?: return
        val startTime = intent.getStringExtra(EXTRA_START_TIME) ?: return
        val endTime = intent.getStringExtra(EXTRA_END_TIME) ?: return
        if (subjectId <= 0L) return

        val pendingResult = goAsync()
        val app = context.applicationContext as AttendanceApplication

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val subject = app.database.subjectDao().getSubjectById(subjectId)
                if (subject != null) {
                    val resolvedSlotId = if (scheduleId > 0L) scheduleId else null
                    val existingLog = (if (logId > 0L) {
                        app.database.attendanceLogDao().getLogById(logId)
                    } else {
                        null
                    }) ?: (if (resolvedSlotId != null) {
                        app.database.attendanceLogDao().findLogForScheduleSlotAndDate(
                            scheduleSlotId = resolvedSlotId,
                            date = classDate
                        )
                    } else {
                        null
                    }) ?: app.database.attendanceLogDao().findLogForSlot(
                        subjectId = subjectId,
                        date = classDate,
                        startTime = startTime,
                        endTime = endTime
                    )
                    if (existingLog == null) {
                        app.repository.markSlotAttendance(
                            subjectId = subjectId,
                            date = classDate,
                            startTime = startTime,
                            endTime = endTime,
                            status = AttendanceStatus.PENDING,
                            isExtra = scheduleId <= 0L,
                            scheduleSlotId = resolvedSlotId
                        )
                    }

                    if (existingLog == null || existingLog.status == AttendanceStatus.PENDING) {
                        AttendanceNotificationHelper.showClassEndedNotification(
                            context = context,
                            subjectId = subjectId,
                            subjectName = subject.name,
                            date = classDate,
                            startTime = startTime,
                            endTime = endTime,
                            scheduleSlotId = resolvedSlotId
                        )
                    }
                }

                if (scheduleId > 0L) {
                    app.alarmScheduler.scheduleNextOccurrenceForSchedule(scheduleId)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_CLASS_ENDED = "com.hariom.attendancetracker.ACTION_CLASS_ENDED"
        const val EXTRA_SCHEDULE_ID = "extra_schedule_id"
        const val EXTRA_LOG_ID = "extra_log_id"
        const val EXTRA_SUBJECT_ID = "extra_subject_id"
        const val EXTRA_CLASS_DATE = "extra_class_date"
        const val EXTRA_START_TIME = "extra_start_time"
        const val EXTRA_END_TIME = "extra_end_time"
    }
}
