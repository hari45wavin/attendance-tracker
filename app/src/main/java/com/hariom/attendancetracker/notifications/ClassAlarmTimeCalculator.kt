package com.hariom.attendancetracker.notifications

import com.hariom.attendancetracker.data.local.WeeklySchedule
import java.time.LocalDate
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

    fun isValidTimeRange(startTime: String, endTime: String): Boolean {
        val start = parseTimeOrNull(startTime) ?: return false
        val end = parseTimeOrNull(endTime) ?: return false
        return end.isAfter(start)
    }

    /**
     * Returns true when `[startA, endA)` and `[startB, endB)` strictly overlap
     * (touching boundaries such as `09:00-10:00` and `10:00-11:00` do not overlap).
     */
    fun doTimeRangesOverlap(
        startA: String,
        endA: String,
        startB: String,
        endB: String
    ): Boolean {
        val sA = parseTimeOrNull(startA) ?: return false
        val eA = parseTimeOrNull(endA) ?: return false
        val sB = parseTimeOrNull(startB) ?: return false
        val eB = parseTimeOrNull(endB) ?: return false
        if (!eA.isAfter(sA) || !eB.isAfter(sB)) return false
        return sA.isBefore(eB) && sB.isBefore(eA)
    }

    /**
     * Computes exact trigger epoch millis for a one-off extra class on [date] (`YYYY-MM-DD`)
     * ending at [endTime] (`HH:mm`), returning `null` if unparseable or not strictly after [now].
     */
    fun computeExtraClassTriggerMillis(
        date: String,
        endTime: String,
        now: ZonedDateTime = ZonedDateTime.now()
    ): Long? {
        val parsedDate = runCatching { LocalDate.parse(date.trim()) }.getOrNull() ?: return null
        val parsedEnd = parseTimeOrNull(endTime) ?: return null
        val targetDateTime = ZonedDateTime.of(parsedDate, parsedEnd, now.zone)
        if (!targetDateTime.isAfter(now)) return null
        return targetDateTime.toInstant().toEpochMilli()
    }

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
