package com.hariom.attendancetracker.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.Subject
import com.hariom.attendancetracker.data.local.WeeklySchedule
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import com.hariom.attendancetracker.domain.AttendanceCalculator
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * UI projection for a [Subject] with its live attendance percentage.
 */
data class SubjectAttendanceUiModel(
    val subject: Subject,
    val effectiveClasses: Int,
    val attendancePercentage: Float,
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
 * Immutable screen state consumed by the Compose UI.
 */
data class AttendanceUiState(
    val subjects: List<SubjectAttendanceUiModel> = emptyList(),
    val schedules: List<WeeklyScheduleUiModel> = emptyList(),
    val logs: List<AttendanceLogUiModel> = emptyList(),
    val overallPercentage: Float = 0f,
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

        val subjectModels = subjects.map { subject ->
            val effective = AttendanceCalculator.effectiveClasses(
                totalClasses = subject.totalClasses,
                cancelledClasses = subject.cancelledClasses
            )
            val percentage = AttendanceCalculator.calculatePercentage(
                attendedClasses = subject.attendedClasses,
                totalClasses = subject.totalClasses,
                cancelledClasses = subject.cancelledClasses
            )
            SubjectAttendanceUiModel(
                subject = subject,
                effectiveClasses = effective,
                attendancePercentage = percentage,
                isOnTrack = effective > 0 && percentage >= subject.targetPercentage
            )
        }

        val totalAttended = subjects.sumOf { it.attendedClasses }
        val totalClasses = subjects.sumOf { it.totalClasses }
        val totalCancelled = subjects.sumOf { it.cancelledClasses }
        val totalEffective = AttendanceCalculator.effectiveClasses(
            totalClasses = totalClasses,
            cancelledClasses = totalCancelled
        )
        val overallPercentage = AttendanceCalculator.calculatePercentage(
            attendedClasses = totalAttended,
            totalClasses = totalClasses,
            cancelledClasses = totalCancelled
        )

        AttendanceUiState(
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

    fun addSubject(name: String, targetPercentage: Float = 75.0f) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val clampedTarget = targetPercentage.coerceIn(0f, 100f)
        viewModelScope.launch {
            repository.addSubject(trimmed, clampedTarget)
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

    fun deleteSchedule(schedule: WeeklySchedule) {
        viewModelScope.launch {
            repository.deleteSchedule(schedule)
        }
    }

    fun recordClassAttendance(
        subjectId: Long,
        status: AttendanceStatus,
        date: String = todayProvider().toString(),
        startTime: String = "09:00",
        endTime: String = "10:00"
    ) {
        viewModelScope.launch {
            repository.recordAttendance(
                subjectId = subjectId,
                date = date,
                startTime = startTime,
                endTime = endTime,
                status = status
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
