package com.hariom.attendancetracker.ui.viewmodel

import com.hariom.attendancetracker.data.backup.BackupPayload
import com.hariom.attendancetracker.data.backup.BackupSerializer
import com.hariom.attendancetracker.data.backup.ValidatedBackupData
import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.Subject
import com.hariom.attendancetracker.data.local.WeeklySchedule
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import com.hariom.attendancetracker.data.repository.ImportSaveResult
import com.hariom.attendancetracker.data.repository.ImportedTimetableEntry
import com.hariom.attendancetracker.domain.AttendanceCalculator
import com.hariom.attendancetracker.notifications.AlarmSyncResult
import com.hariom.attendancetracker.notifications.DebugClassAlarmResult
import com.hariom.attendancetracker.notifications.DebugSlotEditTestResult
import com.hariom.attendancetracker.notifications.ExtraClassAlarmResult
import com.hariom.attendancetracker.notifications.TimetableAlarmScheduler
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AttendanceViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun uiState_computesLivePercentageAndHandlesZeroDivision() = runTest(testDispatcher) {
        val repository = FakeAttendanceRepository()
        val viewModel = AttendanceViewModel(
            repository = repository,
            todayProvider = { LocalDate.of(2026, 12, 17) }
        )
        val collectJob = viewModel.uiState.launchIn(backgroundScope)

        viewModel.addSubject("Algorithms", targetPercentage = 75f)
        viewModel.addSubject("Operating Systems", targetPercentage = 80f)
        advanceUntilIdle()

        // Initially 0 classes -> null safely (never NaN/Infinity)
        var state = viewModel.uiState.value
        assertEquals(2, state.subjects.size)
        assertNull(state.overallPercentage)
        assertFalse(state.subjects[0].isOnTrack)

        val algoId = state.subjects.first { it.subject.name == "Algorithms" }.subject.id
        val osId = state.subjects.first { it.subject.name == "Operating Systems" }.subject.id

        // Algorithms: 3 present, 1 absent, 1 cancelled -> 3 / (5 - 1) * 100 = 75.0%
        repeat(3) {
            viewModel.recordClassAttendance(algoId, AttendanceStatus.PRESENT)
        }
        viewModel.recordClassAttendance(algoId, AttendanceStatus.ABSENT)
        viewModel.recordClassAttendance(algoId, AttendanceStatus.CANCELLED)

        // OS: 1 cancelled, 0 held -> still null without div-by-zero
        viewModel.recordClassAttendance(osId, AttendanceStatus.CANCELLED)
        advanceUntilIdle()

        state = viewModel.uiState.value
        val algoUi = state.subjects.first { it.subject.id == algoId }
        val osUi = state.subjects.first { it.subject.id == osId }

        assertEquals(4, algoUi.effectiveClasses)
        assertEquals(75.0, algoUi.attendancePercentage!!, 0.001)
        assertTrue(algoUi.isOnTrack)

        assertEquals(0, osUi.effectiveClasses)
        assertNull(osUi.attendancePercentage)
        assertFalse(osUi.isOnTrack)

        // Overall: 3 attended / (6 total - 2 cancelled = 4 effective) * 100 = 75.0%
        assertEquals(3, state.totalAttended)
        assertEquals(4, state.totalEffectiveClasses)
        assertEquals(75.0, state.overallPercentage!!, 0.001)

        // Transitioning a log from ABSENT to PRESENT updates live percentage to 100%
        val absentLog = state.logs.first {
            it.log.subjectId == algoId && it.log.status == AttendanceStatus.ABSENT
        }
        viewModel.updateLogStatus(absentLog.log.id, AttendanceStatus.PRESENT)
        advanceUntilIdle()

        state = viewModel.uiState.value
        val updatedAlgo = state.subjects.first { it.subject.id == algoId }
        assertEquals(100.0, updatedAlgo.attendancePercentage!!, 0.001)
        assertEquals(100.0, state.overallPercentage!!, 0.001)

        collectJob.cancel()
    }

    @Test
    fun todayClasses_filtersCurrentDayAndUpdatesAttendanceWithoutDuplicates() = runTest(testDispatcher) {
        val repository = FakeAttendanceRepository()
        // 2026-12-17 is a Thursday (dayOfWeek = 4)
        val thursday = LocalDate.of(2026, 12, 17)
        val viewModel = AttendanceViewModel(
            repository = repository,
            todayProvider = { thursday }
        )
        val collectJob = viewModel.uiState.launchIn(backgroundScope)

        viewModel.addSubject("Compilers", targetPercentage = 75f)
        viewModel.addSubject("Networks", targetPercentage = 75f)
        advanceUntilIdle()

        val compilersId = viewModel.uiState.value.subjects.first { it.subject.name == "Compilers" }.subject.id
        val networksId = viewModel.uiState.value.subjects.first { it.subject.name == "Networks" }.subject.id

        // Two Thursday classes + one Friday class (dayOfWeek = 5)
        viewModel.addSchedule(dayOfWeek = 4, subjectId = networksId, startTime = "11:00", endTime = "12:00")
        viewModel.addSchedule(dayOfWeek = 4, subjectId = compilersId, startTime = "09:00", endTime = "10:00")
        viewModel.addSchedule(dayOfWeek = 5, subjectId = compilersId, startTime = "09:00", endTime = "10:00")
        advanceUntilIdle()

        var state = viewModel.uiState.value
        assertEquals("Thursday", state.todayDayLabel)
        assertEquals(2, state.todayClasses.size)
        // Sorted chronologically by startTime
        assertEquals("Compilers", state.todayClasses[0].subjectName)
        assertEquals(AttendanceStatus.PENDING, state.todayClasses[0].status)
        assertEquals("Networks", state.todayClasses[1].subjectName)
        assertEquals(AttendanceStatus.PENDING, state.todayClasses[1].status)

        // Tap "Yes" (PRESENT) on Compilers -> 100%
        viewModel.markTodayClass(state.todayClasses[0], AttendanceStatus.PRESENT)
        advanceUntilIdle()
        state = viewModel.uiState.value
        assertEquals(AttendanceStatus.PRESENT, state.todayClasses[0].status)
        assertEquals(1, state.logs.size)
        assertEquals(100.0, state.subjects.first { it.subject.id == compilersId }.attendancePercentage!!, 0.001)

        // Switch same slot to "No" (ABSENT) -> updates existing log, 0% (not 2 logs!)
        viewModel.markTodayClass(state.todayClasses[0], AttendanceStatus.ABSENT)
        advanceUntilIdle()
        state = viewModel.uiState.value
        assertEquals(AttendanceStatus.ABSENT, state.todayClasses[0].status)
        assertEquals(1, state.logs.size)
        assertEquals(0.0, state.subjects.first { it.subject.id == compilersId }.attendancePercentage!!, 0.001)

        // Switch same slot to "Cancelled" -> 0 effective classes -> null cleanly
        viewModel.markTodayClass(state.todayClasses[0], AttendanceStatus.CANCELLED)
        advanceUntilIdle()
        state = viewModel.uiState.value
        assertEquals(AttendanceStatus.CANCELLED, state.todayClasses[0].status)
        assertEquals(1, state.logs.size)
        assertEquals(0, state.subjects.first { it.subject.id == compilersId }.effectiveClasses)
        assertNull(state.subjects.first { it.subject.id == compilersId }.attendancePercentage)

        collectJob.cancel()
    }

    @Test
    fun scheduleDebugDummyClass_createsSubjectOnceAndSchedules10sAlarm() = runTest(testDispatcher) {
        val repository = FakeAttendanceRepository()
        val viewModel = AttendanceViewModel(
            repository = repository,
            todayProvider = { LocalDate.of(2026, 12, 17) }
        )
        val scheduledCalls = mutableListOf<Pair<Long, Long>>()
        val fakeScheduler = object : TimetableAlarmScheduler {
            override suspend fun syncAllClassAlarms(allowInexactFallback: Boolean): AlarmSyncResult =
                AlarmSyncResult(scheduledCount = 0, missingExactAlarmPermission = false)

            override suspend fun scheduleNextOccurrenceForSchedule(scheduleId: Long): Boolean = true

            override suspend fun rescheduleSlot(schedule: WeeklySchedule): AlarmSyncResult =
                AlarmSyncResult(scheduledCount = 1, missingExactAlarmPermission = false)

            override suspend fun cancelSlotAlarm(scheduleId: Long) = Unit

            override suspend fun scheduleExtraClassAlarm(log: AttendanceLog): ExtraClassAlarmResult =
                ExtraClassAlarmResult(scheduled = true, missingExactAlarmPermission = false)

            override suspend fun cancelExtraClassAlarm(logId: Long) = Unit

            override suspend fun cancelAllAlarms(scheduleIds: List<Long>, extraLogIds: List<Long>) = Unit

            override suspend fun scheduleDummyClassEndingIn(
                subjectId: Long,
                delaySeconds: Long
            ): DebugClassAlarmResult {
                scheduledCalls += subjectId to delaySeconds
                return DebugClassAlarmResult(
                    scheduled = true,
                    usedExactAlarm = true,
                    triggerAtMillis = 10_000L,
                    endTimeLabel = "04:30:10"
                )
            }

            override suspend fun runSlotEditOverrideTest(subjectId: Long): DebugSlotEditTestResult =
                DebugSlotEditTestResult(
                    scheduled = true,
                    usedExactAlarm = true,
                    cancelledOldTimeLabel = "04:30:03",
                    newEndTimeLabel = "04:30:10"
                )
        }

        val firstResult = viewModel.scheduleDebugDummyClass(fakeScheduler)
        val secondResult = viewModel.scheduleDebugDummyClass(fakeScheduler)

        assertTrue(firstResult.scheduled)
        assertTrue(secondResult.scheduled)
        val allSubjects = repository.observeAllSubjects().first()
        val dummySubjects = allSubjects.filter {
            it.name == AttendanceViewModel.DEBUG_DUMMY_SUBJECT_NAME
        }
        assertEquals(1, dummySubjects.size)
        assertEquals(
            listOf(dummySubjects.single().id to 10L, dummySubjects.single().id to 10L),
            scheduledCalls
        )
    }

    @Test
    fun updateSubject_appliesBaselineOffsetsAndBunkRecoveryReadout() = runTest(testDispatcher) {
        val repository = FakeAttendanceRepository()
        val viewModel = AttendanceViewModel(
            repository = repository,
            todayProvider = { LocalDate.of(2026, 12, 17) }
        )
        val collectJob = viewModel.uiState.launchIn(backgroundScope)

        viewModel.addSubject(
            name = "Databases",
            targetPercentage = 75f,
            initialAttended = 9,
            initialTotal = 10,
            initialCancelled = 2
        )
        advanceUntilIdle()

        var dbUi = viewModel.uiState.value.subjects.single()
        assertEquals(9, dbUi.attendedTotal)
        assertEquals(10, dbUi.effectiveClasses)
        assertEquals(2, dbUi.cancelledTotal)
        assertEquals(90.0, dbUi.attendancePercentage!!, 0.001)
        assertEquals(AttendanceCalculator.Status.SafeToSkip(2), dbUi.status)
        assertEquals("Can skip 2", dbUi.statusReadout)

        // Update baseline to 7/10 and target to 75% -> Attend next 2
        viewModel.updateSubject(
            subject = dbUi.subject,
            name = "DBMS",
            targetPercentage = 75,
            initialAttended = 7,
            initialTotal = 10,
            initialCancelled = 1
        )
        advanceUntilIdle()

        dbUi = viewModel.uiState.value.subjects.single()
        assertEquals("DBMS", dbUi.subject.name)
        assertEquals(70.0, dbUi.attendancePercentage!!, 0.001)
        assertEquals(AttendanceCalculator.Status.NeedToAttend(2), dbUi.status)
        assertEquals("Attend next 2", dbUi.statusReadout)

        collectJob.cancel()
    }

    @Test
    fun updateScheduleAndAddExtraClass_preserveScheduleAndMarkExtraTag() = runTest(testDispatcher) {
        val repository = FakeAttendanceRepository()
        val thursday = LocalDate.of(2026, 12, 17)
        val viewModel = AttendanceViewModel(
            repository = repository,
            todayProvider = { thursday }
        )
        val collectJob = viewModel.uiState.launchIn(backgroundScope)

        viewModel.addSubject("Maths", targetPercentage = 75f)
        viewModel.addSubject("Physics", targetPercentage = 75f)
        advanceUntilIdle()

        val mathsId = viewModel.uiState.value.subjects.first { it.subject.name == "Maths" }.subject.id
        val physicsId = viewModel.uiState.value.subjects.first { it.subject.name == "Physics" }.subject.id

        viewModel.addSchedule(dayOfWeek = 4, subjectId = mathsId, startTime = "09:00", endTime = "10:00")
        advanceUntilIdle()

        val slot = viewModel.uiState.value.schedules.single().schedule
        viewModel.updateSchedule(
            schedule = slot,
            dayOfWeek = 4,
            subjectId = physicsId,
            startTime = "10:30",
            endTime = "11:30"
        )
        advanceUntilIdle()

        val updatedSlot = viewModel.uiState.value.schedules.single()
        assertEquals(slot.id, updatedSlot.schedule.id)
        assertEquals(physicsId, updatedSlot.schedule.subjectId)
        assertEquals("10:30", updatedSlot.schedule.startTime)
        assertEquals("11:30", updatedSlot.schedule.endTime)

        // Add one-off extra class without touching WeeklySchedule
        viewModel.addExtraClass(
            subjectId = mathsId,
            date = "2026-12-17",
            startTime = "14:00",
            endTime = "15:00",
            status = AttendanceStatus.PENDING
        )
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.schedules.size)
        val extraLog = viewModel.uiState.value.logs.single().log
        assertTrue(extraLog.isExtra)
        assertEquals(null, extraLog.scheduleSlotId)

        val extraToday = viewModel.uiState.value.todayClasses.first { it.logId == extraLog.id }
        assertTrue(extraToday.isExtra)
        assertEquals("Maths", extraToday.subjectName)

        val scheduledToday = viewModel.uiState.value.todayClasses.first { it.scheduleId == slot.id }
        assertFalse(scheduledToday.isExtra)

        collectJob.cancel()
    }

    @Test
    fun observeSubjectLogsForMonth_filtersStrictlyBySubjectAndInclusiveDateBounds() = runTest(testDispatcher) {
        val repository = FakeAttendanceRepository()
        val viewModel = AttendanceViewModel(
            repository = repository,
            todayProvider = { LocalDate.of(2026, 12, 17) }
        )
        val algoId = repository.addSubject("Algorithms", 75f)
        val osId = repository.addSubject("OS", 75f)

        repository.recordAttendance(algoId, "2026-11-30", "09:00", "10:00", AttendanceStatus.PRESENT)
        repository.recordAttendance(algoId, "2026-12-01", "09:00", "10:00", AttendanceStatus.PRESENT)
        repository.recordAttendance(algoId, "2026-12-31", "09:00", "10:00", AttendanceStatus.ABSENT)
        repository.recordAttendance(algoId, "2027-01-01", "09:00", "10:00", AttendanceStatus.PRESENT)
        repository.recordAttendance(osId, "2026-12-15", "11:00", "12:00", AttendanceStatus.PRESENT)

        val decemberLogs = viewModel.observeSubjectLogsForMonth(
            subjectId = algoId,
            month = YearMonth.of(2026, 12)
        ).first()

        assertEquals(2, decemberLogs.size)
        assertEquals(listOf("2026-12-01", "2026-12-31"), decemberLogs.map { it.date })
    }

    @Test
    fun backupExportParseAndRestore_replacesDeviceDataPreservingIdsAndBaselines() = runTest(testDispatcher) {
        val sourceRepo = FakeAttendanceRepository()
        val sourceVm = AttendanceViewModel(sourceRepo, todayProvider = { LocalDate.of(2026, 12, 17) })

        val subjectId = sourceRepo.addSubject("Distributed Systems", 80f, initialAttended = 4, initialTotal = 5, initialCancelled = 1)
        val slotId = sourceRepo.addSchedule(dayOfWeek = 4, subjectId = subjectId, startTime = "09:00", endTime = "10:00")
        sourceRepo.recordAttendance(subjectId, "2026-12-17", "09:00", "10:00", AttendanceStatus.PRESENT, isExtra = false, scheduleSlotId = slotId)

        val exportedJson = sourceVm.exportBackupJson(appVersion = "1.2.0")
        val parsed = sourceVm.parseAndValidateBackup(exportedJson)
        assertTrue(parsed.isSuccess)

        val targetRepo = FakeAttendanceRepository()
        val targetVm = AttendanceViewModel(targetRepo, todayProvider = { LocalDate.of(2026, 12, 17) })
        targetRepo.addSubject("Old Subject To Replace", 75f)
        targetVm.confirmRestoreBackup(parsed.getOrThrow())

        val restoredSubjects = targetRepo.observeAllSubjects().first()
        assertEquals(1, restoredSubjects.size)
        assertEquals("Distributed Systems", restoredSubjects.single().name)
        assertEquals(4, restoredSubjects.single().initialAttended)
        assertEquals(5, restoredSubjects.single().initialTotal)
        assertEquals(1, restoredSubjects.single().initialCancelled)
        assertEquals(1, targetRepo.observeAllSchedules().first().size)
        assertEquals(1, targetRepo.observeAllLogs().first().size)
    }

    @Test
    fun markClassAttendance_preventsDuplicateScheduledSlotLogsWhileAllowingMultipleExtras() = runTest(testDispatcher) {
        val repository = FakeAttendanceRepository()
        val viewModel = AttendanceViewModel(
            repository = repository,
            todayProvider = { LocalDate.of(2026, 12, 17) }
        )
        val subjectId = repository.addSubject("Systems", 75f)
        val slotId = repository.addSchedule(dayOfWeek = 4, subjectId = subjectId, startTime = "09:00", endTime = "10:00")

        // Simulate alarm creating a PENDING log, then user marking PRESENT via queue/notification
        val firstLogId = repository.markSlotAttendance(
            subjectId = subjectId,
            date = "2026-12-17",
            startTime = "09:00",
            endTime = "10:00",
            status = AttendanceStatus.PENDING,
            isExtra = false,
            scheduleSlotId = slotId
        )
        val secondLogId = repository.recordAttendance(
            subjectId = subjectId,
            date = "2026-12-17",
            startTime = "09:15",
            endTime = "10:15",
            status = AttendanceStatus.PRESENT,
            isExtra = false,
            scheduleSlotId = slotId
        )

        val scheduledLogs = repository.observeLogsForDate("2026-12-17").first()
        assertEquals(firstLogId, secondLogId)
        assertEquals(1, scheduledLogs.size)
        assertEquals(AttendanceStatus.PRESENT, scheduledLogs.single().status)

        // Multiple extra classes on the same date/time remain unrestricted
        viewModel.addExtraClass(subjectId, "2026-12-17", "14:00", "15:00", AttendanceStatus.PRESENT)
        viewModel.addExtraClass(subjectId, "2026-12-17", "14:00", "15:00", AttendanceStatus.PRESENT)
        advanceUntilIdle()

        val allLogs = repository.observeLogsForDate("2026-12-17").first()
        assertEquals(3, allLogs.size)
        assertEquals(2, allLogs.count { it.isExtra })
    }

    private class FakeAttendanceRepository : AttendanceRepository {
        private var nextSubjectId = 1L
        private var nextScheduleId = 1L
        private var nextLogId = 1L

        private val subjects = MutableStateFlow<List<Subject>>(emptyList())
        private val schedules = MutableStateFlow<List<WeeklySchedule>>(emptyList())
        private val logs = MutableStateFlow<List<AttendanceLog>>(emptyList())

        override fun observeAllSubjects(): Flow<List<Subject>> = subjects
        override fun observeAllLogs(): Flow<List<AttendanceLog>> = logs
        override fun observeLogsForDate(date: String): Flow<List<AttendanceLog>> =
            logs.map { list -> list.filter { it.date == date } }

        override fun observeLogsForSubjectInMonth(
            subjectId: Long,
            startDate: String,
            endDate: String
        ): Flow<List<AttendanceLog>> = logs.map { list ->
            list.filter { it.subjectId == subjectId && it.date in startDate..endDate }
                .sortedWith(compareBy({ it.date }, { it.startTime }, { it.id }))
        }

        override fun observeAllSchedules(): Flow<List<WeeklySchedule>> = schedules
        override fun observeSchedulesForDay(dayOfWeek: Int): Flow<List<WeeklySchedule>> =
            schedules.map { list -> list.filter { it.dayOfWeek == dayOfWeek } }

        override suspend fun addSubject(
            name: String,
            targetPercentage: Float,
            initialAttended: Int,
            initialTotal: Int,
            initialCancelled: Int
        ): Long {
            val id = nextSubjectId++
            subjects.value = subjects.value + Subject(
                id = id,
                name = name,
                targetPercentage = targetPercentage,
                initialAttended = initialAttended,
                initialTotal = initialTotal,
                initialCancelled = initialCancelled
            )
            return id
        }

        override suspend fun updateSubject(subject: Subject) {
            subjects.value = subjects.value.map { if (it.id == subject.id) subject else it }
        }

        override suspend fun deleteSubject(subject: Subject) {
            subjects.value = subjects.value.filterNot { it.id == subject.id }
            schedules.value = schedules.value.filterNot { it.subjectId == subject.id }
            logs.value = logs.value.filterNot { it.subjectId == subject.id }
        }

        override suspend fun addSchedule(
            dayOfWeek: Int,
            subjectId: Long,
            startTime: String,
            endTime: String
        ): Long {
            val id = nextScheduleId++
            schedules.value = schedules.value + WeeklySchedule(
                id = id,
                dayOfWeek = dayOfWeek,
                subjectId = subjectId,
                startTime = startTime,
                endTime = endTime
            )
            return id
        }

        override suspend fun updateSchedule(schedule: WeeklySchedule) {
            schedules.value = schedules.value.map { if (it.id == schedule.id) schedule else it }
        }

        override suspend fun deleteSchedule(schedule: WeeklySchedule) {
            schedules.value = schedules.value.filterNot { it.id == schedule.id }
        }

        override suspend fun recordAttendance(
            subjectId: Long,
            date: String,
            startTime: String,
            endTime: String,
            status: AttendanceStatus,
            isExtra: Boolean,
            scheduleSlotId: Long?
        ): Long {
            if (!isExtra && scheduleSlotId != null) {
                return markSlotAttendance(
                    subjectId = subjectId,
                    date = date,
                    startTime = startTime,
                    endTime = endTime,
                    status = status,
                    existingLogId = null,
                    isExtra = false,
                    scheduleSlotId = scheduleSlotId
                )
            }
            val id = nextLogId++
            logs.value = logs.value + AttendanceLog(
                id = id,
                subjectId = subjectId,
                date = date,
                startTime = startTime,
                endTime = endTime,
                status = status,
                isExtra = isExtra,
                scheduleSlotId = scheduleSlotId
            )
            applyDelta(subjectId, deltaFor(status), sign = 1)
            return id
        }

        override suspend fun markSlotAttendance(
            subjectId: Long,
            date: String,
            startTime: String,
            endTime: String,
            status: AttendanceStatus,
            existingLogId: Long?,
            isExtra: Boolean,
            scheduleSlotId: Long?
        ): Long {
            val existing = existingLogId?.let { id -> logs.value.firstOrNull { it.id == id } }
                ?: if (!isExtra && scheduleSlotId != null) {
                    logs.value.firstOrNull {
                        it.scheduleSlotId == scheduleSlotId &&
                            it.date == date &&
                            !it.isExtra
                    }
                } else {
                    null
                }
                ?: if (!isExtra) {
                    logs.value.firstOrNull {
                        it.subjectId == subjectId &&
                            it.date == date &&
                            it.startTime == startTime &&
                            it.endTime == endTime &&
                            !it.isExtra
                    }
                } else {
                    null
                }
            return if (existing == null) {
                val id = nextLogId++
                logs.value = logs.value + AttendanceLog(
                    id = id,
                    subjectId = subjectId,
                    date = date,
                    startTime = startTime,
                    endTime = endTime,
                    status = status,
                    isExtra = isExtra,
                    scheduleSlotId = scheduleSlotId
                )
                applyDelta(subjectId, deltaFor(status), sign = 1)
                id
            } else {
                updateLogStatus(existing.id, status)
                existing.id
            }
        }

        override suspend fun updateLogStatus(logId: Long, newStatus: AttendanceStatus) {
            val existing = logs.value.firstOrNull { it.id == logId } ?: return
            if (existing.status == newStatus) return
            logs.value = logs.value.map {
                if (it.id == logId) it.copy(status = newStatus) else it
            }
            applyDelta(existing.subjectId, deltaFor(existing.status), sign = -1)
            applyDelta(existing.subjectId, deltaFor(newStatus), sign = 1)
        }

        override suspend fun deleteLog(log: AttendanceLog) {
            val existing = logs.value.firstOrNull { it.id == log.id } ?: return
            logs.value = logs.value.filterNot { it.id == log.id }
            applyDelta(existing.subjectId, deltaFor(existing.status), sign = -1)
        }

        override suspend fun saveImportedTimetable(
            entries: List<ImportedTimetableEntry>
        ): ImportSaveResult {
            var createdSubjects = 0
            var savedSlots = 0
            for (entry in entries) {
                val existing = subjects.value.firstOrNull {
                    it.name.equals(entry.subjectName.trim(), ignoreCase = true)
                }
                val subjectId = existing?.id ?: run {
                    createdSubjects++
                    addSubject(entry.subjectName.trim(), 75f)
                }
                addSchedule(entry.dayOfWeek, subjectId, entry.startTime, entry.endTime)
                savedSlots++
            }
            return ImportSaveResult(createdSubjects, savedSlots)
        }

        override suspend fun exportBackupPayload(
            appVersion: String,
            exportedAtEpochMillis: Long
        ): BackupPayload = BackupSerializer.fromEntities(
            appVersion = appVersion,
            exportedAtEpochMillis = exportedAtEpochMillis,
            subjects = subjects.value,
            schedules = schedules.value,
            logs = logs.value
        )

        override suspend fun restoreBackup(validated: ValidatedBackupData) {
            subjects.value = validated.subjects
            schedules.value = validated.schedules
            logs.value = validated.logs
        }

        private fun deltaFor(status: AttendanceStatus): Triple<Int, Int, Int> = when (status) {
            AttendanceStatus.PENDING -> Triple(0, 0, 0)
            AttendanceStatus.PRESENT -> Triple(1, 1, 0)
            AttendanceStatus.ABSENT -> Triple(1, 0, 0)
            AttendanceStatus.CANCELLED -> Triple(1, 0, 1)
        }

        private fun applyDelta(subjectId: Long, delta: Triple<Int, Int, Int>, sign: Int) {
            subjects.value = subjects.value.map { subject ->
                if (subject.id != subjectId) {
                    subject
                } else {
                    subject.copy(
                        totalClasses = (subject.totalClasses + sign * delta.first).coerceAtLeast(0),
                        attendedClasses = (subject.attendedClasses + sign * delta.second).coerceAtLeast(0),
                        cancelledClasses = (subject.cancelledClasses + sign * delta.third).coerceAtLeast(0)
                    )
                }
            }
        }
    }
}
