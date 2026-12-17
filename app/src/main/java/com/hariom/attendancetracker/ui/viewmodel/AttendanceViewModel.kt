package com.hariom.attendancetracker.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.hariom.attendancetracker.data.backup.BackupSerializer
import com.hariom.attendancetracker.data.backup.ValidatedBackupData
import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.Subject
import com.hariom.attendancetracker.data.local.WeeklySchedule
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import com.hariom.attendancetracker.domain.AttendanceCalculator
import com.hariom.attendancetracker.notifications.DebugClassAlarmResult
import com.hariom.attendancetracker.notifications.DebugSlotEditTestResult
import com.hariom.attendancetracker.notifications.TimetableAlarmScheduler
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * UI projection for a [Subject] with its live attendance percentage and bunk/recovery status.
 */
data class SubjectAttendanceUiModel(
    val subject: Subject,
    val attendedTotal: Int,
    val effectiveClasses: Int,
    val cancelledTotal: Int,
    val attendancePercentage: Double?,
    val status: AttendanceCalculator.Status,
    val statusReadout: String,
    val isOnTrack: Boolean
)

/**
 * UI projection for a [WeeklySchedule] slot enriched with its subject name.
 */
data class WeeklyScheduleUiModel(
    val schedule: WeeklySchedule,
    val subjectName: String
)

/**
 * UI projection for an [AttendanceLog] enriched with its subject name.
 */
data class AttendanceLogUiModel(
    val log: AttendanceLog,
    val subjectName: String
)

/**
 * UI projection for a class in the Today's Classes queue.
 */
data class TodayClassUiModel(
    val scheduleId: Long?,
    val logId: Long?,
    val subjectId: Long,
    val subjectName: String,
    val date: String,
    val startTime: String,
    val endTime: String,
    val status: AttendanceStatus,
    val isExtra: Boolean = false
)

/**
 * Immutable screen state consumed by the Compose UI.
 */
data class AttendanceUiState(
    val todayDate: String = "",
    val todayDayLabel: String = "",
    val todayClasses: List<TodayClassUiModel> = emptyList(),
    val subjects: List<SubjectAttendanceUiModel> = emptyList(),
    val schedules: List<WeeklyScheduleUiModel> = emptyList(),
    val logs: List<AttendanceLogUiModel> = emptyList(),
    val overallPercentage: Double? = null,
    val totalAttended: Int = 0,
    val totalEffectiveClasses: Int = 0
)

/**
 * Coordinates attendance tracking state and computes live attendance percentages from Room flows.
 */
class AttendanceViewModel(
    private val repository: AttendanceRepository,
    private val todayProvider: () -> LocalDate = { LocalDate.now() }
) : ViewModel() {

    val uiState: StateFlow<AttendanceUiState> = combine(
        repository.observeAllSubjects(),
        repository.observeAllSchedules(),
        repository.observeAllLogs()
    ) { subjects, schedules, logs ->
        val subjectNameById = subjects.associate { it.id to it.name }
        val logsBySubjectId = logs.groupBy { it.subjectId }

        val subjectModels = subjects.map { subject ->
            val summary = AttendanceCalculator.calculateForSubject(
                subject = subject,
                logs = logsBySubjectId[subject.id].orEmpty()
            )
            SubjectAttendanceUiModel(
                subject = subject,
                attendedTotal = summary.attendedTotal,
                effectiveClasses = summary.conductedTotal,
                cancelledTotal = summary.cancelledTotal,
                attendancePercentage = summary.percentage,
                status = summary.status,
                statusReadout = AttendanceCalculator.formatStatusReadout(summary.status),
                isOnTrack = summary.isOnTrack
            )
        }

        val totalAttended = subjectModels.sumOf { it.attendedTotal }
        val totalEffective = subjectModels.sumOf { it.effectiveClasses }
        val overallPercentage: Double? = if (totalEffective == 0) {
            null
        } else {
            (totalAttended.toDouble() / totalEffective.toDouble()) * 100.0
        }

        val today = todayProvider()
        val todayDateStr = today.toString()
        val todayDayOfWeek = today.dayOfWeek.value
        val todayDayLabel = today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
        val todayLogs = logs.filter { it.date == todayDateStr }
        val matchedLogIds = mutableSetOf<Long>()

        val scheduledToday = schedules
            .filter { it.dayOfWeek == todayDayOfWeek }
            .sortedBy { it.startTime }
            .map { slot ->
                val matchingLog = todayLogs.firstOrNull { log ->
                    log.id !in matchedLogIds &&
                        (log.scheduleSlotId == slot.id ||
                            (log.scheduleSlotId == null &&
                                !log.isExtra &&
                                log.subjectId == slot.subjectId &&
                                log.startTime == slot.startTime &&
                                log.endTime == slot.endTime))
                }
                if (matchingLog != null) {
                    matchedLogIds += matchingLog.id
                }
                TodayClassUiModel(
                    scheduleId = slot.id,
                    logId = matchingLog?.id,
                    subjectId = slot.subjectId,
                    subjectName = subjectNameById[slot.subjectId] ?: "Unknown Subject",
                    date = todayDateStr,
                    startTime = slot.startTime,
                    endTime = slot.endTime,
                    status = matchingLog?.status ?: AttendanceStatus.PENDING,
                    isExtra = false
                )
            }

        val extraTodayLogs = todayLogs
            .filter { it.id !in matchedLogIds }
            .map { log ->
                TodayClassUiModel(
                    scheduleId = null,
                    logId = log.id,
                    subjectId = log.subjectId,
                    subjectName = subjectNameById[log.subjectId] ?: "Unknown Subject",
                    date = log.date,
                    startTime = log.startTime,
                    endTime = log.endTime,
                    status = log.status,
                    isExtra = log.isExtra
                )
            }

        AttendanceUiState(
            todayDate = todayDateStr,
            todayDayLabel = todayDayLabel,
            todayClasses = (scheduledToday + extraTodayLogs).sortedBy { it.startTime },
            subjects = subjectModels,
            schedules = schedules.map { slot ->
                WeeklyScheduleUiModel(
                    schedule = slot,
                    subjectName = subjectNameById[slot.subjectId] ?: "Unknown Subject"
                )
            },
            logs = logs.map { log ->
                AttendanceLogUiModel(
                    log = log,
                    subjectName = subjectNameById[log.subjectId] ?: "Unknown Subject"
                )
            },
            overallPercentage = overallPercentage,
            totalAttended = totalAttended,
            totalEffectiveClasses = totalEffective
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AttendanceUiState()
    )

    fun observeSubjectLogsForMonth(
        subjectId: Long,
        month: YearMonth
    ): Flow<List<AttendanceLog>> = repository.observeLogsForSubjectInMonth(
        subjectId = subjectId,
        startDate = month.atDay(1).toString(),
        endDate = month.atEndOfMonth().toString()
    )

    fun addSubject(
        name: String,
        targetPercentage: Float = 75.0f,
        initialAttended: Int = 0,
        initialTotal: Int = 0,
        initialCancelled: Int = 0
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val clampedTarget = targetPercentage.toInt().coerceIn(1, 100).toFloat()
        val safeTotal = initialTotal.coerceAtLeast(0)
        val safeAttended = initialAttended.coerceIn(0, safeTotal)
        val safeCancelled = initialCancelled.coerceAtLeast(0)
        viewModelScope.launch {
            repository.addSubject(
                name = trimmed,
                targetPercentage = clampedTarget,
                initialAttended = safeAttended,
                initialTotal = safeTotal,
                initialCancelled = safeCancelled
            )
        }
    }

    fun updateSubject(
        subject: Subject,
        name: String,
        targetPercentage: Int,
        initialAttended: Int,
        initialTotal: Int,
        initialCancelled: Int
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val clampedTarget = targetPercentage.coerceIn(1, 100).toFloat()
        val safeTotal = initialTotal.coerceAtLeast(0)
        val safeAttended = initialAttended.coerceIn(0, safeTotal)
        val safeCancelled = initialCancelled.coerceAtLeast(0)
        viewModelScope.launch {
            repository.updateSubject(
                subject.copy(
                    name = trimmed,
                    targetPercentage = clampedTarget,
                    initialAttended = safeAttended,
                    initialTotal = safeTotal,
                    initialCancelled = safeCancelled
                )
            )
        }
    }

    fun deleteSubject(subject: Subject) {
        viewModelScope.launch {
            repository.deleteSubject(subject)
        }
    }

    fun addSchedule(
        dayOfWeek: Int,
        subjectId: Long,
        startTime: String,
        endTime: String
    ) {
        if (dayOfWeek !in 1..7) return
        viewModelScope.launch {
            repository.addSchedule(
                dayOfWeek = dayOfWeek,
                subjectId = subjectId,
                startTime = startTime,
                endTime = endTime
            )
        }
    }

    fun updateSchedule(
        schedule: WeeklySchedule,
        dayOfWeek: Int,
        subjectId: Long,
        startTime: String,
        endTime: String
    ) {
        if (dayOfWeek !in 1..7) return
        viewModelScope.launch {
            repository.updateSchedule(
                schedule.copy(
                    dayOfWeek = dayOfWeek,
                    subjectId = subjectId,
                    startTime = startTime.trim(),
                    endTime = endTime.trim()
                )
            )
        }
    }

    fun deleteSchedule(schedule: WeeklySchedule) {
        viewModelScope.launch {
            repository.deleteSchedule(schedule)
        }
    }

    fun addExtraClass(
        subjectId: Long,
        date: String,
        startTime: String,
        endTime: String,
        status: AttendanceStatus
    ) {
        viewModelScope.launch {
            repository.recordAttendance(
                subjectId = subjectId,
                date = date,
                startTime = startTime.trim(),
                endTime = endTime.trim(),
                status = status,
                isExtra = true,
                scheduleSlotId = null
            )
        }
    }

    fun recordClassAttendance(
        subjectId: Long,
        status: AttendanceStatus,
        date: String = todayProvider().toString(),
        startTime: String = "09:00",
        endTime: String = "10:00",
        isExtra: Boolean = false,
        scheduleSlotId: Long? = null
    ) {
        viewModelScope.launch {
            repository.recordAttendance(
                subjectId = subjectId,
                date = date,
                startTime = startTime,
                endTime = endTime,
                status = status,
                isExtra = isExtra,
                scheduleSlotId = scheduleSlotId
            )
        }
    }

    fun markTodayClass(item: TodayClassUiModel, status: AttendanceStatus) {
        viewModelScope.launch {
            repository.markSlotAttendance(
                subjectId = item.subjectId,
                date = item.date,
                startTime = item.startTime,
                endTime = item.endTime,
                status = status,
                existingLogId = item.logId,
                isExtra = item.scheduleId == null,
                scheduleSlotId = item.scheduleId
            )
        }
    }

    fun updateLogStatus(logId: Long, status: AttendanceStatus) {
        viewModelScope.launch {
            repository.updateLogStatus(logId, status)
        }
    }

    fun deleteLog(log: AttendanceLog) {
        viewModelScope.launch {
            repository.deleteLog(log)
        }
    }

    suspend fun exportBackupJson(appVersion: String): String {
        val payload = repository.exportBackupPayload(appVersion = appVersion)
        return BackupSerializer.encode(payload)
    }

    fun parseAndValidateBackup(rawJson: String): Result<ValidatedBackupData> =
        runCatching { BackupSerializer.decodeAndValidate(rawJson) }

    suspend fun confirmRestoreBackup(validated: ValidatedBackupData) {
        repository.restoreBackup(validated)
    }

    /**
     * Ensures a dummy subject exists and schedules a one-shot class-end alarm [delaySeconds]
     * from now for end-to-end notification, Today's Classes, and widget verification.
     */
    suspend fun scheduleDebugDummyClass(
        alarmScheduler: TimetableAlarmScheduler,
        delaySeconds: Long = 10L
    ): DebugClassAlarmResult {
        val subjectId = ensureDebugDummySubjectId()
        return alarmScheduler.scheduleDummyClassEndingIn(
            subjectId = subjectId,
            delaySeconds = delaySeconds
        )
    }

    /**
     * Simulates editing an existing weekly slot by scheduling a +3s trigger, immediately
     * overriding/cancelling it, and scheduling only the updated +10s trigger.
     */
    suspend fun runDebugSlotEditTest(
        alarmScheduler: TimetableAlarmScheduler
    ): DebugSlotEditTestResult {
        val subjectId = ensureDebugDummySubjectId()
        return alarmScheduler.runSlotEditOverrideTest(subjectId = subjectId)
    }

    private suspend fun ensureDebugDummySubjectId(): Long {
        val existingSubject = repository.observeAllSubjects()
            .first()
            .firstOrNull { it.name.equals(DEBUG_DUMMY_SUBJECT_NAME, ignoreCase = true) }
        return existingSubject?.id ?: repository.addSubject(
            name = DEBUG_DUMMY_SUBJECT_NAME,
            targetPercentage = 75.0f
        )
    }

    companion object {
        const val DEBUG_DUMMY_SUBJECT_NAME = "Debug Dummy Class"
    }

    class Factory(
        private val repository: AttendanceRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(AttendanceViewModel::class.java)) {
                return AttendanceViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
