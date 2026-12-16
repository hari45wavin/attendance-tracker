package com.hariom.attendancetracker.notifications

import com.hariom.attendancetracker.data.local.WeeklySchedule
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Objects

/**
 * Computed trigger schedule for a [WeeklySchedule] class occurrence.
 */
data class ScheduledClassTrigger(
    val scheduleId: Long,
    val subjectId: Long,
    val classDate: String,
    val startTime: String,
    val endTime: String,
    val triggerAtMillis: Long
)

/**
 * Computes exact next occurrence timestamps for recurring [WeeklySchedule] slots.
 */
object ClassAlarmTimeCalculator {

    private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")
        .withResolverStyle(ResolverStyle.STRICT)

    fun parseTimeOrNull(raw: String): LocalTime? = runCatching {
        LocalTime.parse(raw.trim(), TIME_FORMATTER)
    }.getOrNull()

    /**
     * Computes the next exact trigger timestamp at [WeeklySchedule.endTime] strictly after [now].
     * Returns `null` if [WeeklySchedule.dayOfWeek] is outside `1..7` or `endTime` is unparseable.
     */
    fun computeNextClassEndTrigger(
        schedule: WeeklySchedule,
        now: ZonedDateTime = ZonedDateTime.now()
    ): ScheduledClassTrigger? {
        if (schedule.dayOfWeek !in 1..7) return null
        val parsedEnd = parseTimeOrNull(schedule.endTime) ?: return null

        val today = now.toLocalDate()
        val daysAhead = (schedule.dayOfWeek - today.dayOfWeek.value + 7) % 7
        var targetDateTime = ZonedDateTime.of(
            today.plusDays(daysAhead.toLong()),
            parsedEnd,
            now.zone
        )

        if (!targetDateTime.isAfter(now)) {
            targetDateTime = targetDateTime.plusWeeks(1)
        }

        return ScheduledClassTrigger(
            scheduleId = schedule.id,
            subjectId = schedule.subjectId,
            classDate = targetDateTime.toLocalDate().toString(),
            startTime = schedule.startTime,
            endTime = schedule.endTime,
            triggerAtMillis = targetDateTime.toInstant().toEpochMilli()
        )
    }

    /**
     * Generates a stable, non-zero notification ID unique to a specific class occurrence
     * so unanswered notifications remain stacked in the notification tray.
     */
    fun notificationIdForOccurrence(
        subjectId: Long,
        date: String,
        startTime: String,
        endTime: String
    ): Int {
        val raw = Objects.hash(subjectId, date, startTime, endTime)
        val positive = raw and 0x7FFFFFFF
        return if (positive == 0) 1 else positive
    }
}
