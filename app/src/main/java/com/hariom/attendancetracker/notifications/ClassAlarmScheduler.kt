package com.hariom.attendancetracker.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.hariom.attendancetracker.data.local.WeeklySchedule
import com.hariom.attendancetracker.data.local.WeeklyScheduleDao
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Outcome of synchronizing Room [WeeklySchedule] slots with [AlarmManager].
 */
data class AlarmSyncResult(
    val scheduledCount: Int,
    val missingExactAlarmPermission: Boolean
)

/**
 * Outcome of scheduling a one-off debug dummy class reminder.
 */
data class DebugClassAlarmResult(
    val scheduled: Boolean,
    val usedExactAlarm: Boolean,
    val triggerAtMillis: Long,
    val endTimeLabel: String
)

/**
 * Abstraction for scheduling exact class-end reminders when Room schedules change.
 */
interface TimetableAlarmScheduler {
    suspend fun syncAllClassAlarms(): AlarmSyncResult
    suspend fun scheduleNextOccurrenceForSchedule(scheduleId: Long): Boolean
    suspend fun scheduleDummyClassEndingIn(
        subjectId: Long,
        delaySeconds: Long = 10L
    ): DebugClassAlarmResult
}

/**
 * Reads [WeeklySchedule] entries from Room and schedules exact end-of-class alarms
 * via [AlarmManager.setExactAndAllowWhileIdle].
 */
class ClassAlarmScheduler(
    private val context: Context,
    private val weeklyScheduleDao: WeeklyScheduleDao,
    private val nowProvider: () -> ZonedDateTime = { ZonedDateTime.now() }
) : TimetableAlarmScheduler {

    private val alarmManager: AlarmManager?
        get() = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    override suspend fun syncAllClassAlarms(): AlarmSyncResult {
        val manager = alarmManager ?: return AlarmSyncResult(
            scheduledCount = 0,
            missingExactAlarmPermission = true
        )

        val schedules = weeklyScheduleDao.getAllSchedules()
        val activeIds = schedules.map { it.id.toString() }.toSet()
        val previouslyScheduled = prefs.getStringSet(KEY_SCHEDULED_IDS, emptySet()).orEmpty()

        // Cancel alarms for any deleted WeeklySchedule rows
        previouslyScheduled
            .filterNot { it in activeIds }
            .forEach { removedIdStr ->
                removedIdStr.toLongOrNull()?.let { cancelAlarmForScheduleId(manager, it) }
            }

        if (!canUseExactAlarms(manager)) {
            prefs.edit().putStringSet(KEY_SCHEDULED_IDS, emptySet()).apply()
            return AlarmSyncResult(
                scheduledCount = 0,
                missingExactAlarmPermission = true
            )
        }

        var scheduledCount = 0
        val now = nowProvider()
        val persistedIds = mutableSetOf<String>()

        for (schedule in schedules) {
            if (scheduleInternal(manager, schedule, now)) {
                scheduledCount++
                persistedIds += schedule.id.toString()
            }
        }

        prefs.edit().putStringSet(KEY_SCHEDULED_IDS, persistedIds).apply()
        return AlarmSyncResult(
            scheduledCount = scheduledCount,
            missingExactAlarmPermission = false
        )
    }

    override suspend fun scheduleNextOccurrenceForSchedule(scheduleId: Long): Boolean {
        val manager = alarmManager ?: return false
        if (!canUseExactAlarms(manager)) return false
        val schedule = weeklyScheduleDao.getScheduleById(scheduleId) ?: return false
        return scheduleInternal(manager, schedule, nowProvider())
    }

    override suspend fun scheduleDummyClassEndingIn(
        subjectId: Long,
        delaySeconds: Long
    ): DebugClassAlarmResult {
        val safeDelaySeconds = delaySeconds.coerceAtLeast(1L)
        val now = nowProvider()
        val endDateTime = now.plusSeconds(safeDelaySeconds)
        val startDateTime = endDateTime.minusMinutes(50)
        val classDate = endDateTime.toLocalDate().toString()
        val startTime = startDateTime.format(DEBUG_TIME_FORMATTER)
        val endTime = endDateTime.format(DEBUG_TIME_FORMATTER)
        val triggerAtMillis = endDateTime.toInstant().toEpochMilli()

        val manager = alarmManager ?: return DebugClassAlarmResult(
            scheduled = false,
            usedExactAlarm = false,
            triggerAtMillis = triggerAtMillis,
            endTimeLabel = endTime
        )

        val requestCode = ((triggerAtMillis and 0x3FFFFFFFL) or 0x40000000L).toInt()
        val intent = Intent(context, ClassEndAlarmReceiver::class.java).apply {
            action = ClassEndAlarmReceiver.ACTION_CLASS_ENDED
            data = Uri.parse("attendance://alarm/debug/$triggerAtMillis")
            putExtra(ClassEndAlarmReceiver.EXTRA_SCHEDULE_ID, -1L)
            putExtra(ClassEndAlarmReceiver.EXTRA_SUBJECT_ID, subjectId)
            putExtra(ClassEndAlarmReceiver.EXTRA_CLASS_DATE, classDate)
            putExtra(ClassEndAlarmReceiver.EXTRA_START_TIME, startTime)
            putExtra(ClassEndAlarmReceiver.EXTRA_END_TIME, endTime)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val exactAllowed = canUseExactAlarms(manager)
        return try {
            if (exactAllowed) {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } else {
                manager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
            DebugClassAlarmResult(
                scheduled = true,
                usedExactAlarm = exactAllowed,
                triggerAtMillis = triggerAtMillis,
                endTimeLabel = endTime
            )
        } catch (_: SecurityException) {
            DebugClassAlarmResult(
                scheduled = false,
                usedExactAlarm = false,
                triggerAtMillis = triggerAtMillis,
                endTimeLabel = endTime
            )
        }
    }

    private fun scheduleInternal(
        manager: AlarmManager,
        schedule: WeeklySchedule,
        now: ZonedDateTime
    ): Boolean {
        val trigger = ClassAlarmTimeCalculator.computeNextClassEndTrigger(schedule, now)
            ?: return false

        val pendingIntent = buildAlarmPendingIntent(
            scheduleId = trigger.scheduleId,
            subjectId = trigger.subjectId,
            classDate = trigger.classDate,
            startTime = trigger.startTime,
            endTime = trigger.endTime
        )

        return try {
            manager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                trigger.triggerAtMillis,
                pendingIntent
            )
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun cancelAlarmForScheduleId(manager: AlarmManager, scheduleId: Long) {
        val intent = Intent(context, ClassEndAlarmReceiver::class.java).apply {
            action = ClassEndAlarmReceiver.ACTION_CLASS_ENDED
            data = Uri.parse("attendance://alarm/$scheduleId")
        }
        val existing = PendingIntent.getBroadcast(
            context,
            requestCodeForSchedule(scheduleId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing != null) {
            manager.cancel(existing)
            existing.cancel()
        }
    }

    private fun buildAlarmPendingIntent(
        scheduleId: Long,
        subjectId: Long,
        classDate: String,
        startTime: String,
        endTime: String
    ): PendingIntent {
        val intent = Intent(context, ClassEndAlarmReceiver::class.java).apply {
            action = ClassEndAlarmReceiver.ACTION_CLASS_ENDED
            data = Uri.parse("attendance://alarm/$scheduleId")
            putExtra(ClassEndAlarmReceiver.EXTRA_SCHEDULE_ID, scheduleId)
            putExtra(ClassEndAlarmReceiver.EXTRA_SUBJECT_ID, subjectId)
            putExtra(ClassEndAlarmReceiver.EXTRA_CLASS_DATE, classDate)
            putExtra(ClassEndAlarmReceiver.EXTRA_START_TIME, startTime)
            putExtra(ClassEndAlarmReceiver.EXTRA_END_TIME, endTime)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCodeForSchedule(scheduleId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun requestCodeForSchedule(scheduleId: Long): Int =
        (scheduleId and 0x7FFFFFFFL).toInt()

    private fun canUseExactAlarms(manager: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()

    companion object {
        private const val PREFS_NAME = "class_alarm_scheduler_prefs"
        private const val KEY_SCHEDULED_IDS = "scheduled_schedule_ids"
        private val DEBUG_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
    }
}
