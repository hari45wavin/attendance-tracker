package com.hariom.attendancetracker.data.repository

import androidx.room.withTransaction
import com.hariom.attendancetracker.data.backup.BackupPayload
import com.hariom.attendancetracker.data.backup.BackupSerializer
import com.hariom.attendancetracker.data.backup.ValidatedBackupData
import com.hariom.attendancetracker.data.local.AttendanceDatabase
import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.Subject
import com.hariom.attendancetracker.data.local.WeeklySchedule
import com.hariom.attendancetracker.notifications.TimetableAlarmScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Room-backed [AttendanceRepository] that keeps [Subject] aggregate counters synchronized
 * with [AttendanceLog] mutations inside database transactions.
 */
class RoomAttendanceRepository(
    private val database: AttendanceDatabase,
    private val alarmScheduler: TimetableAlarmScheduler? = null,
    private val onAttendanceChanged: (suspend () -> Unit)? = null,
    private val onSlotAnswered: ((subjectId: Long, date: String, startTime: String, endTime: String, status: AttendanceStatus) -> Unit)? = null,
    private val onCancelAllNotifications: ((List<AttendanceLog>) -> Unit)? = null
) : AttendanceRepository {

    private val subjectDao = database.subjectDao()
    private val attendanceLogDao = database.attendanceLogDao()
    private val weeklyScheduleDao = database.weeklyScheduleDao()

    override fun observeAllSubjects(): Flow<List<Subject>> =
        subjectDao.observeAllSubjects()

    override fun observeAllLogs(): Flow<List<AttendanceLog>> =
        attendanceLogDao.observeAllLogs()

    override fun observeLogsForDate(date: String): Flow<List<AttendanceLog>> =
        attendanceLogDao.observeLogsForDate(date)

    override fun observeLogsForSubjectInMonth(
        subjectId: Long,
        startDate: String,
        endDate: String
    ): Flow<List<AttendanceLog>> =
        attendanceLogDao.observeLogsForSubjectInMonth(
            subjectId = subjectId,
            startDate = startDate,
            endDate = endDate
        )

    override fun observeAllSchedules(): Flow<List<WeeklySchedule>> =
        weeklyScheduleDao.observeAllSchedules()

    override fun observeSchedulesForDay(dayOfWeek: Int): Flow<List<WeeklySchedule>> =
        weeklyScheduleDao.observeSchedulesForDay(dayOfWeek)

    override suspend fun addSubject(
        name: String,
        targetPercentage: Float,
        initialAttended: Int,
        initialTotal: Int,
        initialCancelled: Int
    ): Long {
        val safeTotal = initialTotal.coerceAtLeast(0)
        val safeAttended = initialAttended.coerceIn(0, safeTotal)
        val safeCancelled = initialCancelled.coerceAtLeast(0)
        val id = subjectDao.insertSubject(
            Subject(
                name = name.trim(),
                targetPercentage = targetPercentage,
                initialAttended = safeAttended,
                initialTotal = safeTotal,
                initialCancelled = safeCancelled
            )
        )
        onAttendanceChanged?.invoke()
        return id
    }

    override suspend fun updateSubject(subject: Subject) {
        val safeTotal = subject.initialTotal.coerceAtLeast(0)
        val safeAttended = subject.initialAttended.coerceIn(0, safeTotal)
        val safeCancelled = subject.initialCancelled.coerceAtLeast(0)
        subjectDao.updateSubject(
            subject.copy(
                name = subject.name.trim(),
                initialAttended = safeAttended,
                initialTotal = safeTotal,
                initialCancelled = safeCancelled
            )
        )
        onAttendanceChanged?.invoke()
    }

    override suspend fun deleteSubject(subject: Subject) {
        val deletedLogs = database.withTransaction {
            val subjectLogs = attendanceLogDao.getLogsForSubject(subject.id)
            subjectDao.deleteSubject(subject)
            subjectLogs
        }
        deletedLogs.forEach { log ->
            if (log.isExtra) {
                alarmScheduler?.cancelExtraClassAlarm(log.id)
            }
            onSlotAnswered?.invoke(
                log.subjectId,
                log.date,
                log.startTime,
                log.endTime,
                AttendanceStatus.CANCELLED
            )
        }
        alarmScheduler?.syncAllClassAlarms()
        onAttendanceChanged?.invoke()
    }

    override suspend fun addSchedule(
        dayOfWeek: Int,
        subjectId: Long,
        startTime: String,
        endTime: String
    ): Long {
        val cleanStart = startTime.trim()
        val cleanEnd = endTime.trim()
        val id = database.withTransaction {
            weeklyScheduleDao.insertSchedule(
                WeeklySchedule(
                    dayOfWeek = dayOfWeek,
                    subjectId = subjectId,
                    startTime = cleanStart,
                    endTime = cleanEnd
                )
            )
        }
        alarmScheduler?.rescheduleSlot(
            WeeklySchedule(
                id = id,
                dayOfWeek = dayOfWeek,
                subjectId = subjectId,
                startTime = cleanStart,
                endTime = cleanEnd
            )
        )
        return id
    }

    override suspend fun updateSchedule(schedule: WeeklySchedule) {
        val cleaned = schedule.copy(
            startTime = schedule.startTime.trim(),
            endTime = schedule.endTime.trim()
        )
        database.withTransaction {
            weeklyScheduleDao.updateSchedule(cleaned)
        }
        alarmScheduler?.rescheduleSlot(cleaned)
    }

    override suspend fun deleteSchedule(schedule: WeeklySchedule) {
        database.withTransaction {
            weeklyScheduleDao.deleteSchedule(schedule)
        }
        alarmScheduler?.cancelSlotAlarm(schedule.id)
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
        val insertedLog = AttendanceLog(
            subjectId = subjectId,
            date = date,
            startTime = startTime,
            endTime = endTime,
            status = status,
            isExtra = isExtra,
            scheduleSlotId = scheduleSlotId
        )
        val logId = database.withTransaction {
            val id = attendanceLogDao.insertLog(insertedLog)
            val delta = status.toCountDelta()
            if (delta != CountDelta.ZERO) {
                subjectDao.adjustClassCounts(
                    subjectId = subjectId,
                    totalDelta = delta.total,
                    attendedDelta = delta.attended,
                    cancelledDelta = delta.cancelled
                )
            }
            id
        }
        if (isExtra) {
            if (status == AttendanceStatus.PENDING) {
                alarmScheduler?.scheduleExtraClassAlarm(insertedLog.copy(id = logId))
            } else {
                alarmScheduler?.cancelExtraClassAlarm(logId)
            }
        }
        onSlotAnswered?.invoke(subjectId, date, startTime, endTime, status)
        onAttendanceChanged?.invoke()
        return logId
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
        val id = database.withTransaction {
            val existing = existingLogId?.let { attendanceLogDao.getLogById(it) }
                ?: if (!isExtra && scheduleSlotId != null) {
                    attendanceLogDao.findLogForScheduleSlotAndDate(
                        scheduleSlotId = scheduleSlotId,
                        date = date
                    )
                } else {
                    null
                }
                ?: if (!isExtra) {
                    attendanceLogDao.findLogForSlot(subjectId, date, startTime, endTime)
                } else {
                    null
                }

            if (existing == null) {
                val newId = attendanceLogDao.insertLog(
                    AttendanceLog(
                        subjectId = subjectId,
                        date = date,
                        startTime = startTime,
                        endTime = endTime,
                        status = status,
                        isExtra = isExtra,
                        scheduleSlotId = scheduleSlotId
                    )
                )
                val delta = status.toCountDelta()
                if (delta != CountDelta.ZERO) {
                    subjectDao.adjustClassCounts(
                        subjectId = subjectId,
                        totalDelta = delta.total,
                        attendedDelta = delta.attended,
                        cancelledDelta = delta.cancelled
                    )
                }
                newId
            } else {
                val resolvedSlotId = existing.scheduleSlotId ?: scheduleSlotId
                if (existing.status != status || existing.scheduleSlotId != resolvedSlotId) {
                    val oldDelta = existing.status.toCountDelta()
                    val newDelta = status.toCountDelta()
                    attendanceLogDao.updateLog(
                        existing.copy(
                            status = status,
                            scheduleSlotId = resolvedSlotId
                        )
                    )
                    if (oldDelta != newDelta) {
                        subjectDao.adjustClassCounts(
                            subjectId = existing.subjectId,
                            totalDelta = newDelta.total - oldDelta.total,
                            attendedDelta = newDelta.attended - oldDelta.attended,
                            cancelledDelta = newDelta.cancelled - oldDelta.cancelled
                        )
                    }
                }
                existing.id
            }
        }
        onSlotAnswered?.invoke(subjectId, date, startTime, endTime, status)
        onAttendanceChanged?.invoke()
        return id
    }

    override suspend fun updateLogStatus(logId: Long, newStatus: AttendanceStatus) {
        val updated = database.withTransaction {
            val existing = attendanceLogDao.getLogById(logId) ?: return@withTransaction null
            if (existing.status == newStatus) return@withTransaction null

            val oldDelta = existing.status.toCountDelta()
            val newDelta = newStatus.toCountDelta()

            attendanceLogDao.updateLog(existing.copy(status = newStatus))
            subjectDao.adjustClassCounts(
                subjectId = existing.subjectId,
                totalDelta = newDelta.total - oldDelta.total,
                attendedDelta = newDelta.attended - oldDelta.attended,
                cancelledDelta = newDelta.cancelled - oldDelta.cancelled
            )
            existing
        }
        if (updated != null) {
            if (updated.isExtra) {
                if (newStatus == AttendanceStatus.PENDING) {
                    alarmScheduler?.scheduleExtraClassAlarm(updated.copy(status = newStatus))
                } else {
                    alarmScheduler?.cancelExtraClassAlarm(updated.id)
                }
            }
            onSlotAnswered?.invoke(
                updated.subjectId,
                updated.date,
                updated.startTime,
                updated.endTime,
                newStatus
            )
            onAttendanceChanged?.invoke()
        }
    }

    override suspend fun deleteLog(log: AttendanceLog) {
        val deleted = database.withTransaction {
            val existing = attendanceLogDao.getLogById(log.id) ?: return@withTransaction null
            val delta = existing.status.toCountDelta()
            attendanceLogDao.deleteLog(existing)
            if (delta != CountDelta.ZERO) {
                subjectDao.adjustClassCounts(
                    subjectId = existing.subjectId,
                    totalDelta = -delta.total,
                    attendedDelta = -delta.attended,
                    cancelledDelta = -delta.cancelled
                )
            }
            existing
        }
        if (deleted != null) {
            if (deleted.isExtra) {
                alarmScheduler?.cancelExtraClassAlarm(deleted.id)
            }
            onSlotAnswered?.invoke(
                deleted.subjectId,
                deleted.date,
                deleted.startTime,
                deleted.endTime,
                AttendanceStatus.CANCELLED
            )
            onAttendanceChanged?.invoke()
        }
    }

    override suspend fun saveImportedTimetable(
        entries: List<ImportedTimetableEntry>
    ): ImportSaveResult {
        val result = database.withTransaction {
            val subjectIdByNormalizedName = subjectDao.getAllSubjects()
                .associate { it.name.trim().lowercase() to it.id }
                .toMutableMap()

            var subjectsCreated = 0
            var schedulesSaved = 0

            for (entry in entries) {
                val cleanName = entry.subjectName.trim()
                if (cleanName.isEmpty()) continue

                val key = cleanName.lowercase()
                val subjectId = subjectIdByNormalizedName[key] ?: run {
                    val createdId = subjectDao.insertSubject(Subject(name = cleanName))
                    subjectIdByNormalizedName[key] = createdId
                    subjectsCreated++
                    createdId
                }

                weeklyScheduleDao.insertSchedule(
                    WeeklySchedule(
                        dayOfWeek = entry.dayOfWeek.coerceIn(1, 7),
                        subjectId = subjectId,
                        startTime = entry.startTime.trim(),
                        endTime = entry.endTime.trim()
                    )
                )
                schedulesSaved++
            }

            ImportSaveResult(
                subjectsCreated = subjectsCreated,
                schedulesSaved = schedulesSaved
            )
        }
        alarmScheduler?.syncAllClassAlarms()
        return result
    }

    override suspend fun exportBackupPayload(
        appVersion: String,
        exportedAtEpochMillis: Long
    ): BackupPayload = withContext(Dispatchers.IO) {
        database.withTransaction {
            val subjects = subjectDao.getAllSubjects()
            val schedules = weeklyScheduleDao.getAllSchedules()
            val logs = attendanceLogDao.getAllLogs()
            BackupSerializer.fromEntities(
                appVersion = appVersion,
                exportedAtEpochMillis = exportedAtEpochMillis,
                subjects = subjects,
                schedules = schedules,
                logs = logs
            )
        }
    }

    override suspend fun restoreBackup(validated: ValidatedBackupData) {
        val (oldSchedules, oldLogs) = withContext(Dispatchers.IO) {
            database.withTransaction {
                val prevSchedules = weeklyScheduleDao.getAllSchedules()
                val prevLogs = attendanceLogDao.getAllLogs()

                attendanceLogDao.deleteAllLogs()
                weeklyScheduleDao.deleteAllSchedules()
                subjectDao.deleteAllSubjects()

                subjectDao.insertSubjects(validated.subjects)
                weeklyScheduleDao.insertSchedules(validated.schedules)
                attendanceLogDao.insertLogs(validated.logs)

                prevSchedules to prevLogs
            }
        }

        alarmScheduler?.cancelAllAlarms(
            scheduleIds = oldSchedules.map { it.id },
            extraLogIds = oldLogs.filter { it.isExtra }.map { it.id }
        )
        onCancelAllNotifications?.invoke(oldLogs)
        alarmScheduler?.syncAllClassAlarms()
        onAttendanceChanged?.invoke()
    }

    private data class CountDelta(
        val total: Int,
        val attended: Int,
        val cancelled: Int
    ) {
        companion object {
            val ZERO = CountDelta(0, 0, 0)
        }
    }

    private fun AttendanceStatus.toCountDelta(): CountDelta = when (this) {
        AttendanceStatus.PENDING -> CountDelta.ZERO
        AttendanceStatus.PRESENT -> CountDelta(total = 1, attended = 1, cancelled = 0)
        AttendanceStatus.ABSENT -> CountDelta(total = 1, attended = 0, cancelled = 0)
        AttendanceStatus.CANCELLED -> CountDelta(total = 1, attended = 0, cancelled = 1)
    }
}
