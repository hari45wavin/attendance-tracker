package com.hariom.attendancetracker.notifications

import com.hariom.attendancetracker.data.local.WeeklySchedule
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassAlarmTimeCalculatorTest {

    private val utc = ZoneId.of("UTC")

    @Test
    fun computeNextClassEndTrigger_laterToday_schedulesSameDayEndTime() {
        // Thursday 2026-12-17 09:30 UTC
        val now = ZonedDateTime.of(2026, 12, 17, 9, 30, 0, 0, utc)
        val schedule = WeeklySchedule(
            id = 1L,
            dayOfWeek = 4, // Thursday
            subjectId = 10L,
            startTime = "09:00",
            endTime = "10:00"
        )

        val trigger = ClassAlarmTimeCalculator.computeNextClassEndTrigger(schedule, now)
        assertNotNull(trigger)
        assertEquals("2026-12-17", trigger!!.classDate)
        val expectedMillis = ZonedDateTime.of(2026, 12, 17, 10, 0, 0, 0, utc)
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedMillis, trigger.triggerAtMillis)
    }

    @Test
    fun computeNextClassEndTrigger_alreadyEndedToday_schedulesNextWeek() {
        // Thursday 2026-12-17 10:00 UTC (exact endTime already reached)
        val now = ZonedDateTime.of(2026, 12, 17, 10, 0, 0, 0, utc)
        val schedule = WeeklySchedule(
            id = 2L,
            dayOfWeek = 4, // Thursday
            subjectId = 10L,
            startTime = "09:00",
            endTime = "10:00"
        )

        val trigger = ClassAlarmTimeCalculator.computeNextClassEndTrigger(schedule, now)
        assertNotNull(trigger)
        assertEquals("2026-12-24", trigger!!.classDate)
        val expectedMillis = ZonedDateTime.of(2026, 12, 24, 10, 0, 0, 0, utc)
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedMillis, trigger.triggerAtMillis)
    }

    @Test
    fun computeNextClassEndTrigger_sundayToMondayWrap_schedulesNextMonday() {
        // Sunday 2026-12-20 18:00 UTC
        val now = ZonedDateTime.of(2026, 12, 20, 18, 0, 0, 0, utc)
        val schedule = WeeklySchedule(
            id = 3L,
            dayOfWeek = 1, // Monday
            subjectId = 11L,
            startTime = "08:30",
            endTime = "09:30"
        )

        val trigger = ClassAlarmTimeCalculator.computeNextClassEndTrigger(schedule, now)
        assertNotNull(trigger)
        assertEquals("2026-12-21", trigger!!.classDate)
        val expectedMillis = ZonedDateTime.of(2026, 12, 21, 9, 30, 0, 0, utc)
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedMillis, trigger.triggerAtMillis)
    }

    @Test
    fun computeNextClassEndTrigger_invalidInputs_returnsNullSafely() {
        val now = ZonedDateTime.of(2026, 12, 17, 9, 0, 0, 0, utc)
        val badDay = WeeklySchedule(id = 4L, dayOfWeek = 8, subjectId = 1L, startTime = "09:00", endTime = "10:00")
        val badTime = WeeklySchedule(id = 5L, dayOfWeek = 4, subjectId = 1L, startTime = "09:00", endTime = "25:99")

        assertNull(ClassAlarmTimeCalculator.computeNextClassEndTrigger(badDay, now))
        assertNull(ClassAlarmTimeCalculator.computeNextClassEndTrigger(badTime, now))
    }

    @Test
    fun notificationIdForOccurrence_distinctAcrossClassesAndTimes() {
        val id1 = ClassAlarmTimeCalculator.notificationIdForOccurrence(1L, "2026-12-17", "09:00", "10:00")
        val id2 = ClassAlarmTimeCalculator.notificationIdForOccurrence(1L, "2026-12-17", "11:00", "12:00")
        val id3 = ClassAlarmTimeCalculator.notificationIdForOccurrence(2L, "2026-12-17", "09:00", "10:00")

        assertNotEquals(0, id1)
        assertNotEquals(id1, id2)
        assertNotEquals(id1, id3)
        assertNotEquals(id2, id3)
    }

    @Test
    fun timeRangeValidationAndOverlap_handlesAdjacentAndConflictingSlots() {
        assertTrue(ClassAlarmTimeCalculator.isValidTimeRange("09:00", "10:00"))
        assertFalse(ClassAlarmTimeCalculator.isValidTimeRange("10:00", "10:00"))
        assertFalse(ClassAlarmTimeCalculator.isValidTimeRange("11:00", "10:00"))

        // Adjacent slots (09:00-10:00 and 10:00-11:00) must not overlap
        assertFalse(ClassAlarmTimeCalculator.doTimeRangesOverlap("09:00", "10:00", "10:00", "11:00"))
        // Overlapping slots (09:00-10:00 and 09:30-10:30) must be detected
        assertTrue(ClassAlarmTimeCalculator.doTimeRangesOverlap("09:00", "10:00", "09:30", "10:30"))
    }

    @Test
    fun computeExtraClassTriggerMillis_returnsFutureOnly() {
        val now = ZonedDateTime.of(2026, 12, 17, 14, 0, 0, 0, utc)
        assertNull(ClassAlarmTimeCalculator.computeExtraClassTriggerMillis("2026-12-17", "14:00", now))
        assertNull(ClassAlarmTimeCalculator.computeExtraClassTriggerMillis("2026-12-17", "13:30", now))
        val expected = ZonedDateTime.of(2026, 12, 17, 16, 30, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(expected, ClassAlarmTimeCalculator.computeExtraClassTriggerMillis("2026-12-17", "16:30", now))
    }
}
