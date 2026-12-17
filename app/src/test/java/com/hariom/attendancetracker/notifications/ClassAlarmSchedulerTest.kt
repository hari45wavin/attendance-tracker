package com.hariom.attendancetracker.notifications

import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.WeeklySchedule
import com.hariom.attendancetracker.data.local.WeeklyScheduleDao
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassAlarmSchedulerTest {

    private val utc = ZoneId.of("UTC")

    @Test
    fun rescheduleSlot_cancelsOldPendingIntentAndSchedulesOnlyUpdatedTriggerWithExactAlarm() = runTest {
        val dispatcher = RecordingAlarmDispatcher(exactAllowed = true)
        val scheduler = ClassAlarmScheduler(
            weeklyScheduleDao = FakeWeeklyScheduleDao(),
            nowProvider = { ZonedDateTime.of(2026, 12, 17, 8, 0, 0, 0, utc) }, // Thursday
            dispatcher = dispatcher,
            scheduledIdsStore = InMemoryScheduledIdsStore()
        )

        val original = WeeklySchedule(
            id = 42L,
            dayOfWeek = 4,
            subjectId = 7L,
            startTime = "09:00",
            endTime = "10:00"
        )
        scheduler.rescheduleSlot(original)

        val edited = original.copy(startTime = "14:00", endTime = "15:00")
        val result = scheduler.rescheduleSlot(edited)

        assertEquals(1, result.scheduledCount)
        assertFalse(result.missingExactAlarmPermission)

        // Every reschedule cancels the deterministic request code (42) before scheduling the new time
        assertEquals(2, dispatcher.cancelledCalls.size)
        assertEquals(42 to "attendance://alarm/42", dispatcher.cancelledCalls[1])

        val latest = dispatcher.scheduledCalls.last()
        assertEquals(42, latest.requestCode)
        assertEquals("attendance://alarm/42", latest.dataUri)
        assertTrue(latest.useExact)
        assertEquals("15:00", latest.endTime)
        val expectedMillis = ZonedDateTime.of(2026, 12, 17, 15, 0, 0, 0, utc)
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedMillis, latest.triggerAtMillis)
    }

    @Test
    fun rescheduleSlot_whenExactAlarmDenied_fallsBackGracefullyAndFlagsMissingPermission() = runTest {
        val dispatcher = RecordingAlarmDispatcher(exactAllowed = false)
        val scheduler = ClassAlarmScheduler(
            weeklyScheduleDao = FakeWeeklyScheduleDao(),
            nowProvider = { ZonedDateTime.of(2026, 12, 17, 8, 0, 0, 0, utc) },
            dispatcher = dispatcher,
            scheduledIdsStore = InMemoryScheduledIdsStore()
        )

        val result = scheduler.rescheduleSlot(
            WeeklySchedule(id = 5L, dayOfWeek = 4, subjectId = 1L, startTime = "09:00", endTime = "10:00")
        )

        assertEquals(1, result.scheduledCount)
        assertTrue(result.missingExactAlarmPermission)
        assertFalse(dispatcher.scheduledCalls.single().useExact)
    }

    @Test
    fun extraClassAlarm_usesOneMillionOffsetAndCancelsWhenNotPending() = runTest {
        val dispatcher = RecordingAlarmDispatcher(exactAllowed = true)
        val scheduler = ClassAlarmScheduler(
            weeklyScheduleDao = FakeWeeklyScheduleDao(),
            nowProvider = { ZonedDateTime.of(2026, 12, 17, 10, 0, 0, 0, utc) },
            dispatcher = dispatcher,
            scheduledIdsStore = InMemoryScheduledIdsStore()
        )

        val pendingExtra = AttendanceLog(
            id = 19L,
            subjectId = 3L,
            date = "2026-12-17",
            startTime = "15:00",
            endTime = "16:00",
            status = AttendanceStatus.PENDING,
            isExtra = true,
            scheduleSlotId = null
        )
        val pendingResult = scheduler.scheduleExtraClassAlarm(pendingExtra)
        assertTrue(pendingResult.scheduled)
        val call = dispatcher.scheduledCalls.single()
        assertEquals(1_000_019, call.requestCode)
        assertEquals("attendance://alarm/extra/19", call.dataUri)
        assertEquals(19L, call.logId)
        assertEquals(-1L, call.scheduleId)

        // Marking it PRESENT cancels the one-off extra alarm instead of scheduling
        val presentResult = scheduler.scheduleExtraClassAlarm(
            pendingExtra.copy(status = AttendanceStatus.PRESENT)
        )
        assertFalse(presentResult.scheduled)
        assertEquals(1_000_019 to "attendance://alarm/extra/19", dispatcher.cancelledCalls.last())
    }

    @Test
    fun runSlotEditOverrideTest_cancelsOld3sTriggerAndSchedules10sTrigger() = runTest {
        val dispatcher = RecordingAlarmDispatcher(exactAllowed = true)
        val now = ZonedDateTime.of(2026, 12, 17, 12, 0, 0, 0, utc)
        val scheduler = ClassAlarmScheduler(
            weeklyScheduleDao = FakeWeeklyScheduleDao(),
            nowProvider = { now },
            dispatcher = dispatcher,
            scheduledIdsStore = InMemoryScheduledIdsStore()
        )

        val result = scheduler.runSlotEditOverrideTest(subjectId = 1L)

        assertTrue(result.scheduled)
        assertEquals("12:00:03", result.cancelledOldTimeLabel)
        assertEquals("12:00:10", result.newEndTimeLabel)
        assertEquals(1, dispatcher.cancelledCalls.size)
        assertEquals(999_999 to "attendance://alarm/999999", dispatcher.cancelledCalls.single())
        assertEquals(2, dispatcher.scheduledCalls.size)
        assertEquals("12:00:10", dispatcher.scheduledCalls.last().endTime)
    }

    @Test
    fun cancelAllAlarms_cancelsRepeatingAndExtraAlarmsAndClearsPersistedIds() = runTest {
        val dispatcher = RecordingAlarmDispatcher(exactAllowed = true)
        val store = InMemoryScheduledIdsStore().apply { setIds(setOf("10", "11")) }
        val scheduler = ClassAlarmScheduler(
            weeklyScheduleDao = FakeWeeklyScheduleDao(),
            nowProvider = { ZonedDateTime.of(2026, 12, 17, 12, 0, 0, 0, utc) },
            dispatcher = dispatcher,
            scheduledIdsStore = store
        )

        scheduler.cancelAllAlarms(
            scheduleIds = listOf(10L, 12L),
            extraLogIds = listOf(55L)
        )

        assertTrue(store.getIds().isEmpty())
        assertTrue(dispatcher.cancelledCalls.contains(10 to "attendance://alarm/10"))
        assertTrue(dispatcher.cancelledCalls.contains(11 to "attendance://alarm/11"))
        assertTrue(dispatcher.cancelledCalls.contains(12 to "attendance://alarm/12"))
        assertTrue(dispatcher.cancelledCalls.contains(1_000_055 to "attendance://alarm/extra/55"))
    }

    private data class ScheduledRecord(
        val requestCode: Int,
        val dataUri: String,
        val triggerAtMillis: Long,
        val useExact: Boolean,
        val scheduleId: Long,
        val logId: Long,
        val endTime: String
    )

    private class RecordingAlarmDispatcher(
        private val exactAllowed: Boolean
    ) : AlarmDispatcher {
        val scheduledCalls = mutableListOf<ScheduledRecord>()
        val cancelledCalls = mutableListOf<Pair<Int, String>>()

        override fun canScheduleExactAlarms(): Boolean = exactAllowed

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
            scheduledCalls += ScheduledRecord(
                requestCode = requestCode,
                dataUri = dataUri,
                triggerAtMillis = triggerAtMillis,
                useExact = useExact,
                scheduleId = scheduleId,
                logId = logId,
                endTime = endTime
            )
            return true
        }

        override fun cancelAlarm(requestCode: Int, dataUri: String) {
            cancelledCalls += requestCode to dataUri
        }
    }

    private class FakeWeeklyScheduleDao : WeeklyScheduleDao {
        override fun observeAllSchedules(): Flow<List<WeeklySchedule>> = emptyFlow()
        override suspend fun getAllSchedules(): List<WeeklySchedule> = emptyList()
        override suspend fun getScheduleById(scheduleId: Long): WeeklySchedule? = null
        override fun observeSchedulesForDay(dayOfWeek: Int): Flow<List<WeeklySchedule>> = emptyFlow()
        override fun observeSchedulesForSubject(subjectId: Long): Flow<List<WeeklySchedule>> = emptyFlow()
        override suspend fun insertSchedule(schedule: WeeklySchedule): Long = 1L
        override suspend fun insertSchedules(schedules: List<WeeklySchedule>) = Unit
        override suspend fun updateSchedule(schedule: WeeklySchedule) = Unit
        override suspend fun deleteSchedule(schedule: WeeklySchedule) = Unit
        override suspend fun deleteAllSchedules() = Unit
    }
}
