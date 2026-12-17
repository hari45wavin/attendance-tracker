package com.hariom.attendancetracker.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceLogDao
import com.hariom.attendancetracker.data.local.AttendanceStatus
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
 * Outcome of scheduling a one-off extra-class reminder.
 */
data class ExtraClassAlarmResult(
    val scheduled: Boolean,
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
 * Outcome of verifying that editing a schedule slot cancels its prior PendingIntent
 * and schedules only the updated trigger.
 */
data class DebugSlotEditTestResult(
    val scheduled: Boolean,
    val usedExactAlarm: Boolean,
    val cancelledOldTimeLabel: String,
    val newEndTimeLabel: String
)

/**
 * Low-level alarm transport abstraction so scheduling, cancellation, and deterministic
 * request codes can be unit-tested without Android framework mocks.
 */
interface AlarmDispatcher {
    fun canScheduleExactAlarms(): Boolean
    fun scheduleAlarm(
        requestCode: Int,
        dataUri: String,
        triggerAtMillis: Long,
        useExact: Boolean,
        scheduleId: Long,
        logId: Long,
        subjectId: Long,
        classDate: String,
        startTime: String,
        endTime: String
    ): Boolean

    fun cancelAlarm(requestCode: Int, dataUri: String)
}

/**
 * Production [AlarmDispatcher] backed by Android's [AlarmManager] and immutable [PendingIntent]s.
 */
class AndroidAlarmDispatcher(private val context: Context) : AlarmDispatcher {

    private val alarmManager: AlarmManager?
        get() = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    override fun canScheduleExactAlarms(): Boolean {
        val manager = alarmManager ?: return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
    }

    override fun scheduleAlarm(
        requestCode: Int,
        dataUri: String,
        triggerAtMillis: Long,
        useExact: Boolean,
        scheduleId: Long,
        logId: Long,
        subjectId: Long,
        classDate: String,
        startTime: String,
        endTime: String
    ): Boolean {
        val manager = alarmManager ?: return false
        val intent = Intent(context, ClassEndAlarmReceiver::class.java).apply {
            action = ClassEndAlarmReceiver.ACTION_CLASS_ENDED
            data = Uri.parse(dataUri)
            putExtra(ClassEndAlarmReceiver.EXTRA_SCHEDULE_ID, scheduleId)
            putExtra(ClassEndAlarmReceiver.EXTRA_LOG_ID, logId)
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

        return try {
            if (useExact && canScheduleExactAlarms()) {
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
            true
        } catch (_: SecurityException) {
            false
        }
    }

    override fun cancelAlarm(requestCode: Int, dataUri: String) {
        val manager = alarmManager ?: return
        val intent = Intent(context, ClassEndAlarmReceiver::class.java).apply {
            action = ClassEndAlarmReceiver.ACTION_CLASS_ENDED
            data = Uri.parse(dataUri)
        }
        val existing = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing != null) {
            manager.cancel(existing)
            existing.cancel()
        }
    }
}

/**
 * Abstraction for scheduling class-end reminders when Room schedules or extra classes change.
 */
interface TimetableAlarmScheduler {
    suspend fun syncAllClassAlarms(allowInexactFallback: Boolean = true): AlarmSyncResult
    suspend fun scheduleNextOccurrenceForSchedule(scheduleId: Long): Boolean
    suspend fun rescheduleSlot(schedule: WeeklySchedule): AlarmSyncResult
    suspend fun cancelSlotAlarm(scheduleId: Long)
    suspend fun scheduleExtraClassAlarm(log: AttendanceLog): ExtraClassAlarmResult
    suspend fun cancelExtraClassAlarm(logId: Long)
    suspend fun cancelAllAlarms(scheduleIds: List<Long>, extraLogIds: List<Long>)
    suspend fun scheduleDummyClassEndingIn(
        subjectId: Long,
        delaySeconds: Long = 10L
    ): DebugClassAlarmResult
    suspend fun runSlotEditOverrideTest(subjectId: Long): DebugSlotEditTestResult
}

/**
 * Persists scheduled repeating-slot IDs so deleted slots can have their alarms cancelled.
 */
interface ScheduledIdsStore {
    fun getIds(): Set<String>
    fun setIds(ids: Set<String>)
}

class SharedPrefsScheduledIdsStore(context: Context) : ScheduledIdsStore {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    override fun getIds(): Set<String> =
        prefs.getStringSet(KEY_SCHEDULED_IDS, emptySet()).orEmpty()

    override fun setIds(ids: Set<String>) {
        prefs.edit().putStringSet(KEY_SCHEDULED_IDS, ids).apply()
    }

    private companion object {
        private const val PREFS_NAME = "class_alarm_scheduler_prefs"
        private const val KEY_SCHEDULED_IDS = "scheduled_schedule_ids"
    }
}

class InMemoryScheduledIdsStore : ScheduledIdsStore {
    private var ids: Set<String> = emptySet()
    override fun getIds(): Set<String> = ids
    override fun setIds(ids: Set<String>) {
        this.ids = ids.toSet()
    }
}

/**
 * Reads [WeeklySchedule] and pending extra [AttendanceLog] entries from Room and schedules
 * deterministic [AlarmManager] reminders.
 */
class ClassAlarmScheduler(
    private val weeklyScheduleDao: WeeklyScheduleDao,
    private val attendanceLogDao: AttendanceLogDao? = null,
    private val nowProvider: () -> ZonedDateTime = { ZonedDateTime.now() },
    private val dispatcher: AlarmDispatcher,
    private val scheduledIdsStore: ScheduledIdsStore
) : TimetableAlarmScheduler {

    constructor(
        context: Context,
        weeklyScheduleDao: WeeklyScheduleDao,
        attendanceLogDao: AttendanceLogDao? = null,
        nowProvider: () -> ZonedDateTime = { ZonedDateTime.now() }
    ) : this(
        weeklyScheduleDao = weeklyScheduleDao,
        attendanceLogDao = attendanceLogDao,
        nowProvider = nowProvider,
        dispatcher = AndroidAlarmDispatcher(context),
        scheduledIdsStore = SharedPrefsScheduledIdsStore(context)
    )

    override suspend fun syncAllClassAlarms(allowInexactFallback: Boolean): AlarmSyncResult {
        val schedules = weeklyScheduleDao.getAllSchedules()
        val activeIds = schedules.map { it.id.toString() }.toSet()
        val previouslyScheduled = scheduledIdsStore.getIds()

        // Cancel alarms for any deleted WeeklySchedule rows
        previouslyScheduled
            .filterNot { it in activeIds }
            .forEach { removedIdStr ->
                removedIdStr.toLongOrNull()?.let { removedId ->
                    dispatcher.cancelAlarm(
                        requestCode = requestCodeForSchedule(removedId),
                        dataUri = scheduleAlarmUri(removedId)
                    )
                }
            }

        val exactAllowed = dispatcher.canScheduleExactAlarms()
        if (!exactAllowed && !allowInexactFallback) {
            scheduledIdsStore.setIds(emptySet())
            return AlarmSyncResult(
                scheduledCount = 0,
                missingExactAlarmPermission = true
            )
        }

        var scheduledCount = 0
        val now = nowProvider()
        val persistedIds = mutableSetOf<String>()

        for (schedule in schedules) {
            if (scheduleInternal(schedule, now, useExact = exactAllowed)) {
                scheduledCount++
                persistedIds += schedule.id.toString()
            }
        }
        scheduledIdsStore.setIds(persistedIds)

        // Also restore any pending future extra classes across boot/time/timezone changes.
        val pendingExtras = attendanceLogDao?.getPendingExtraLogs(AttendanceStatus.PENDING).orEmpty()
        for (extraLog in pendingExtras) {
            scheduleExtraInternal(extraLog, now, useExact = exactAllowed)
        }

        return AlarmSyncResult(
            scheduledCount = scheduledCount,
            missingExactAlarmPermission = !exactAllowed
        )
    }

    override suspend fun scheduleNextOccurrenceForSchedule(scheduleId: Long): Boolean {
        val schedule = weeklyScheduleDao.getScheduleById(scheduleId) ?: return false
        return scheduleInternal(
            schedule = schedule,
            now = nowProvider(),
            useExact = dispatcher.canScheduleExactAlarms()
        )
    }

    override suspend fun rescheduleSlot(schedule: WeeklySchedule): AlarmSyncResult {
        dispatcher.cancelAlarm(
            requestCode = requestCodeForSchedule(schedule.id),
            dataUri = scheduleAlarmUri(schedule.id)
        )
        val exactAllowed = dispatcher.canScheduleExactAlarms()
        val scheduled = scheduleInternal(
            schedule = schedule,
            now = nowProvider(),
            useExact = exactAllowed
        )
        if (scheduled) {
            val currentIds = scheduledIdsStore.getIds().toMutableSet()
            currentIds += schedule.id.toString()
            scheduledIdsStore.setIds(currentIds)
        }
        return AlarmSyncResult(
            scheduledCount = if (scheduled) 1 else 0,
            missingExactAlarmPermission = !exactAllowed
        )
    }

    override suspend fun cancelSlotAlarm(scheduleId: Long) {
        dispatcher.cancelAlarm(
            requestCode = requestCodeForSchedule(scheduleId),
            dataUri = scheduleAlarmUri(scheduleId)
        )
        val currentIds = scheduledIdsStore.getIds().toMutableSet()
        if (currentIds.remove(scheduleId.toString())) {
            scheduledIdsStore.setIds(currentIds)
        }
    }

    override suspend fun scheduleExtraClassAlarm(log: AttendanceLog): ExtraClassAlarmResult {
        dispatcher.cancelAlarm(
            requestCode = requestCodeForExtraClass(log.id),
            dataUri = extraClassAlarmUri(log.id)
        )
        if (log.id <= 0L || log.status != AttendanceStatus.PENDING) {
            return ExtraClassAlarmResult(
                scheduled = false,
                missingExactAlarmPermission = !dispatcher.canScheduleExactAlarms()
            )
        }
        val exactAllowed = dispatcher.canScheduleExactAlarms()
        val scheduled = scheduleExtraInternal(log, nowProvider(), useExact = exactAllowed)
        return ExtraClassAlarmResult(
            scheduled = scheduled,
            missingExactAlarmPermission = !exactAllowed
        )
    }

    override suspend fun cancelExtraClassAlarm(logId: Long) {
        if (logId <= 0L) return
        dispatcher.cancelAlarm(
            requestCode = requestCodeForExtraClass(logId),
            dataUri = extraClassAlarmUri(logId)
        )
    }

    override suspend fun cancelAllAlarms(scheduleIds: List<Long>, extraLogIds: List<Long>) {
        val allScheduleIds = buildSet {
            addAll(scheduleIds)
            scheduledIdsStore.getIds().mapNotNullTo(this) { it.toLongOrNull() }
        }
        allScheduleIds.forEach { id ->
            dispatcher.cancelAlarm(
                requestCode = requestCodeForSchedule(id),
                dataUri = scheduleAlarmUri(id)
            )
        }
        extraLogIds.distinct().forEach { logId ->
            if (logId > 0L) {
                dispatcher.cancelAlarm(
                    requestCode = requestCodeForExtraClass(logId),
                    dataUri = extraClassAlarmUri(logId)
                )
            }
        }
        scheduledIdsStore.setIds(emptySet())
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

        val exactAllowed = dispatcher.canScheduleExactAlarms()
        val requestCode = ((triggerAtMillis and 0x3FFFFFFFL) or 0x40000000L).toInt()
        val scheduled = dispatcher.scheduleAlarm(
            requestCode = requestCode,
            dataUri = "attendance://alarm/debug/$triggerAtMillis",
            triggerAtMillis = triggerAtMillis,
            useExact = exactAllowed,
            scheduleId = -1L,
            logId = -1L,
            subjectId = subjectId,
            classDate = classDate,
            startTime = startTime,
            endTime = endTime
        )
        return DebugClassAlarmResult(
            scheduled = scheduled,
            usedExactAlarm = scheduled && exactAllowed,
            triggerAtMillis = triggerAtMillis,
            endTimeLabel = endTime
        )
    }

    override suspend fun runSlotEditOverrideTest(subjectId: Long): DebugSlotEditTestResult {
        val now = nowProvider()
        val oldEnd = now.plusSeconds(3)
        val newEnd = now.plusSeconds(10)
        val startTime = now.minusMinutes(50).format(DEBUG_TIME_FORMATTER)
        val oldEndLabel = oldEnd.format(DEBUG_TIME_FORMATTER)
        val newEndLabel = newEnd.format(DEBUG_TIME_FORMATTER)
        val classDate = newEnd.toLocalDate().toString()
        val exactAllowed = dispatcher.canScheduleExactAlarms()
        val requestCode = requestCodeForSchedule(DEBUG_SLOT_EDIT_TEST_ID)
        val dataUri = scheduleAlarmUri(DEBUG_SLOT_EDIT_TEST_ID)

        // 1. Schedule initial slot trigger (+3s)
        dispatcher.scheduleAlarm(
            requestCode = requestCode,
            dataUri = dataUri,
            triggerAtMillis = oldEnd.toInstant().toEpochMilli(),
            useExact = exactAllowed,
            scheduleId = -1L,
            logId = -1L,
            subjectId = subjectId,
            classDate = oldEnd.toLocalDate().toString(),
            startTime = startTime,
            endTime = oldEndLabel
        )

        // 2. Simulate editing the same slot: cancel previous trigger and schedule only +10s
        dispatcher.cancelAlarm(requestCode = requestCode, dataUri = dataUri)
        val scheduledNew = dispatcher.scheduleAlarm(
            requestCode = requestCode,
            dataUri = dataUri,
            triggerAtMillis = newEnd.toInstant().toEpochMilli(),
            useExact = exactAllowed,
            scheduleId = -1L,
            logId = -1L,
            subjectId = subjectId,
            classDate = classDate,
            startTime = startTime,
            endTime = newEndLabel
        )

        return DebugSlotEditTestResult(
            scheduled = scheduledNew,
            usedExactAlarm = scheduledNew && exactAllowed,
            cancelledOldTimeLabel = oldEndLabel,
            newEndTimeLabel = newEndLabel
        )
    }

    private fun scheduleInternal(
        schedule: WeeklySchedule,
        now: ZonedDateTime,
        useExact: Boolean
    ): Boolean {
        val trigger = ClassAlarmTimeCalculator.computeNextClassEndTrigger(schedule, now)
            ?: return false
        return dispatcher.scheduleAlarm(
            requestCode = requestCodeForSchedule(trigger.scheduleId),
            dataUri = scheduleAlarmUri(trigger.scheduleId),
            triggerAtMillis = trigger.triggerAtMillis,
            useExact = useExact,
            scheduleId = trigger.scheduleId,
            logId = -1L,
            subjectId = trigger.subjectId,
            classDate = trigger.classDate,
            startTime = trigger.startTime,
            endTime = trigger.endTime
        )
    }

    private fun scheduleExtraInternal(
        log: AttendanceLog,
        now: ZonedDateTime,
        useExact: Boolean
    ): Boolean {
        if (log.id <= 0L || log.status != AttendanceStatus.PENDING) return false
        val triggerMillis = ClassAlarmTimeCalculator.computeExtraClassTriggerMillis(
            date = log.date,
            endTime = log.endTime,
            now = now
        ) ?: return false

        return dispatcher.scheduleAlarm(
            requestCode = requestCodeForExtraClass(log.id),
            dataUri = extraClassAlarmUri(log.id),
            triggerAtMillis = triggerMillis,
            useExact = useExact,
            scheduleId = -1L,
            logId = log.id,
            subjectId = log.subjectId,
            classDate = log.date,
            startTime = log.startTime,
            endTime = log.endTime
        )
    }

    companion object {
        const val EXTRA_CLASS_REQUEST_CODE_OFFSET = 1_000_000
        private const val DEBUG_SLOT_EDIT_TEST_ID = 999_999L
        private val DEBUG_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

        fun requestCodeForSchedule(scheduleSlotId: Long): Int = scheduleSlotId.toInt()

        fun requestCodeForExtraClass(logId: Long): Int =
            EXTRA_CLASS_REQUEST_CODE_OFFSET + logId.toInt()

        fun scheduleAlarmUri(scheduleSlotId: Long): String =
            "attendance://alarm/$scheduleSlotId"

        fun extraClassAlarmUri(logId: Long): String =
            "attendance://alarm/extra/$logId"
    }
}
