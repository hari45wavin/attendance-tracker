package com.hariom.attendancetracker.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.hariom.attendancetracker.AttendanceApplication
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import com.hariom.attendancetracker.notifications.AttendanceNotificationHelper
import com.hariom.attendancetracker.notifications.ClassAlarmTimeCalculator

/**
 * Handles 'Yes', 'No', and 'Cancelled' button taps on [PendingClassesWidget]:
 * 1) updates Room, 2) cancels the matching active tray notification, and 3) refreshes the widget.
 */
class RecordPendingClassActionCallback : ActionCallback {

    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val logId = parameters[KEY_LOG_ID] ?: return
        val subjectId = parameters[KEY_SUBJECT_ID] ?: return
        val date = parameters[KEY_DATE] ?: return
        val startTime = parameters[KEY_START_TIME] ?: return
        val endTime = parameters[KEY_END_TIME] ?: return
        val statusName = parameters[KEY_STATUS] ?: return
        val status = AttendanceStatus.entries.firstOrNull { it.name == statusName } ?: return

        val app = context.applicationContext as AttendanceApplication

        handleWidgetAction(
            repository = app.repository,
            logId = logId,
            subjectId = subjectId,
            date = date,
            startTime = startTime,
            endTime = endTime,
            status = status,
            cancelNotification = { notificationId ->
                AttendanceNotificationHelper.dismissNotification(context, notificationId)
            },
            refreshWidget = {
                PendingClassesWidget().update(context, glanceId)
                PendingClassesWidget.refreshAll(context)
            }
        )
    }

    internal suspend fun handleWidgetAction(
        repository: AttendanceRepository,
        logId: Long,
        subjectId: Long,
        date: String,
        startTime: String,
        endTime: String,
        status: AttendanceStatus,
        cancelNotification: (Int) -> Unit,
        refreshWidget: suspend () -> Unit
    ) {
        repository.markSlotAttendance(
            subjectId = subjectId,
            date = date,
            startTime = startTime,
            endTime = endTime,
            status = status,
            existingLogId = logId
        )

        val notificationId = ClassAlarmTimeCalculator.notificationIdForOccurrence(
            subjectId = subjectId,
            date = date,
            startTime = startTime,
            endTime = endTime
        )
        cancelNotification(notificationId)
        refreshWidget()
    }

    companion object {
        val KEY_LOG_ID = ActionParameters.Key<Long>("widget_log_id")
        val KEY_SUBJECT_ID = ActionParameters.Key<Long>("widget_subject_id")
        val KEY_DATE = ActionParameters.Key<String>("widget_date")
        val KEY_START_TIME = ActionParameters.Key<String>("widget_start_time")
        val KEY_END_TIME = ActionParameters.Key<String>("widget_end_time")
        val KEY_STATUS = ActionParameters.Key<String>("widget_status")
    }
}
