package com.hariom.attendancetracker.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.hariom.attendancetracker.MainActivity
import com.hariom.attendancetracker.R
import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus

/**
 * Builds and manages persistent per-class attendance prompt notifications.
 * Each class occurrence receives a distinct notification ID so unanswered alerts
 * stay stacked in the notification tray until the user responds or clears them.
 */
object AttendanceNotificationHelper {

    const val CHANNEL_ID = "attendance_class_reminders"
    private const val CHANNEL_NAME = "Class Attendance Reminders"
    private const val CHANNEL_DESCRIPTION =
        "Persistent end-of-class alerts with Yes, No, and Cancelled quick actions."

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = CHANNEL_DESCRIPTION
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun showClassEndedNotification(
        context: Context,
        subjectId: Long,
        subjectName: String,
        date: String,
        startTime: String,
        endTime: String,
        scheduleSlotId: Long? = null
    ) {
        if (!AlarmPermissionHelper.hasNotificationPermission(context)) {
            return
        }

        ensureNotificationChannel(context)

        val notificationId = ClassAlarmTimeCalculator.notificationIdForOccurrence(
            subjectId = subjectId,
            date = date,
            startTime = startTime,
            endTime = endTime
        )

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val yesAction = buildAction(
            context = context,
            notificationId = notificationId,
            requestOffset = 1,
            label = "Yes",
            subjectId = subjectId,
            date = date,
            startTime = startTime,
            endTime = endTime,
            status = AttendanceStatus.PRESENT,
            scheduleSlotId = scheduleSlotId
        )
        val noAction = buildAction(
            context = context,
            notificationId = notificationId,
            requestOffset = 2,
            label = "No",
            subjectId = subjectId,
            date = date,
            startTime = startTime,
            endTime = endTime,
            status = AttendanceStatus.ABSENT,
            scheduleSlotId = scheduleSlotId
        )
        val cancelledAction = buildAction(
            context = context,
            notificationId = notificationId,
            requestOffset = 3,
            label = "Cancelled",
            subjectId = subjectId,
            date = date,
            startTime = startTime,
            endTime = endTime,
            status = AttendanceStatus.CANCELLED,
            scheduleSlotId = scheduleSlotId
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_attendance)
            .setContentTitle("Did you attend $subjectName?")
            .setContentText("Ended $endTime • $startTime - $endTime • $date")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentPendingIntent)
            .addAction(yesAction)
            .addAction(noAction)
            .addAction(cancelledAction)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS revoked concurrently; ignore cleanly.
        }
    }

    fun dismissNotification(context: Context, notificationId: Int) {
        if (notificationId != -1) {
            NotificationManagerCompat.from(context).cancel(notificationId)
        }
    }

    /**
     * Cancels all active attendance reminder notifications (both by known [logs] occurrence IDs
     * and any active tray notifications in [CHANNEL_ID]).
     */
    fun dismissAllNotifications(context: Context, logs: List<AttendanceLog> = emptyList()) {
        val compatManager = NotificationManagerCompat.from(context)
        logs.forEach { log ->
            val id = ClassAlarmTimeCalculator.notificationIdForOccurrence(
                subjectId = log.subjectId,
                date = log.date,
                startTime = log.startTime,
                endTime = log.endTime
            )
            compatManager.cancel(id)
        }
        val systemManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        systemManager?.activeNotifications?.forEach { active ->
            if (active.notification.channelId == CHANNEL_ID) {
                compatManager.cancel(active.id)
            }
        }
    }

    private fun buildAction(
        context: Context,
        notificationId: Int,
        requestOffset: Int,
        label: String,
        subjectId: Long,
        date: String,
        startTime: String,
        endTime: String,
        status: AttendanceStatus,
        scheduleSlotId: Long? = null
    ): NotificationCompat.Action {
        val intent = Intent(context, AttendanceActionReceiver::class.java).apply {
            action = AttendanceActionReceiver.ACTION_RECORD_ATTENDANCE
            data = Uri.parse("attendance://action/$notificationId/${status.name}")
            putExtra(AttendanceActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            putExtra(AttendanceActionReceiver.EXTRA_SUBJECT_ID, subjectId)
            putExtra(AttendanceActionReceiver.EXTRA_DATE, date)
            putExtra(AttendanceActionReceiver.EXTRA_START_TIME, startTime)
            putExtra(AttendanceActionReceiver.EXTRA_END_TIME, endTime)
            putExtra(AttendanceActionReceiver.EXTRA_STATUS, status.name)
            if (scheduleSlotId != null && scheduleSlotId > 0L) {
                putExtra(AttendanceActionReceiver.EXTRA_SCHEDULE_SLOT_ID, scheduleSlotId)
            }
        }
        val requestCode = (notificationId * 10) + requestOffset
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Action.Builder(0, label, pendingIntent).build()
    }
}
