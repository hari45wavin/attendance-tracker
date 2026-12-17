package com.hariom.attendancetracker.data.backup

import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.Subject
import com.hariom.attendancetracker.data.local.WeeklySchedule
import com.hariom.attendancetracker.notifications.ClassAlarmTimeCalculator
import java.time.LocalDate
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Explicit serializable DTO representing a backed-up [Subject].
 * Kept decoupled from Room entity internals and excludes local secrets/flags.
 */
@Serializable
data class BackupSubjectDto(
    val id: Long,
    val name: String,
    val totalClasses: Int = 0,
    val attendedClasses: Int = 0,
    val cancelledClasses: Int = 0,
    val targetPercentage: Float = 75.0f,
    val initialAttended: Int = 0,
    val initialTotal: Int = 0,
    val initialCancelled: Int = 0
)

/**
 * Explicit serializable DTO representing a backed-up [WeeklySchedule] slot.
 */
@Serializable
data class BackupWeeklyScheduleDto(
    val id: Long,
    val dayOfWeek: Int,
    val subjectId: Long,
    val startTime: String,
    val endTime: String
)

/**
 * Explicit serializable DTO representing a backed-up [AttendanceLog] entry.
 */
@Serializable
data class BackupAttendanceLogDto(
    val id: Long,
    val subjectId: Long,
    val date: String,
    val startTime: String,
    val endTime: String,
    val status: String,
    val isExtra: Boolean = false,
    val scheduleSlotId: Long? = null
)

/**
 * Root offline backup payload exported via Storage Access Framework.
 */
@Serializable
data class BackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val appVersion: String,
    val exportedAtEpochMillis: Long,
    val subjects: List<BackupSubjectDto>,
    val weeklySchedule: List<BackupWeeklyScheduleDto>,
    val attendanceLogs: List<BackupAttendanceLogDto>
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/**
 * Validated, ready-to-insert Room entities parsed from a [BackupPayload].
 */
data class ValidatedBackupData(
    val payload: BackupPayload,
    val subjects: List<Subject>,
    val schedules: List<WeeklySchedule>,
    val logs: List<AttendanceLog>
)

/**
 * Serializes, parses, and strictly validates offline attendance backups.
 */
object BackupSerializer {

    val json: Json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(payload: BackupPayload): String = json.encodeToString(payload)

    fun decodeAndValidate(rawJson: String): ValidatedBackupData {
        if (rawJson.isBlank()) {
            throw IllegalArgumentException("The selected backup file is empty.")
        }
        val payload = try {
            json.decodeFromString<BackupPayload>(rawJson)
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Invalid backup JSON format: ${e.message ?: "unable to parse file"}"
            )
        }
        return validate(payload)
    }

    fun validate(payload: BackupPayload): ValidatedBackupData {
        if (payload.schemaVersion < 1 || payload.schemaVersion > BackupPayload.CURRENT_SCHEMA_VERSION) {
            throw IllegalArgumentException(
                "Unsupported backup schema version ${payload.schemaVersion}. " +
                    "This app supports version 1..${BackupPayload.CURRENT_SCHEMA_VERSION}."
            )
        }

        val subjectIds = HashSet<Long>(payload.subjects.size)
        val subjects = payload.subjects.mapIndexed { index, dto ->
            if (dto.id <= 0L) {
                throw IllegalArgumentException("Subject #${index + 1} has an invalid ID (${dto.id}).")
            }
            if (!subjectIds.add(dto.id)) {
                throw IllegalArgumentException("Duplicate subject ID ${dto.id} found in backup.")
            }
            val cleanName = dto.name.trim()
            if (cleanName.isEmpty()) {
                throw IllegalArgumentException("Subject ID ${dto.id} has an empty name.")
            }
            if (!dto.targetPercentage.isFinite() ||
                dto.targetPercentage < 1f ||
                dto.targetPercentage > 100f
            ) {
                throw IllegalArgumentException(
                    "Subject '$cleanName' has an invalid target percentage (${dto.targetPercentage}). Must be 1–100."
                )
            }
            if (dto.initialTotal < 0 || dto.initialAttended < 0 || dto.initialCancelled < 0) {
                throw IllegalArgumentException(
                    "Subject '$cleanName' has negative baseline counts."
                )
            }
            if (dto.initialAttended > dto.initialTotal) {
                throw IllegalArgumentException(
                    "Subject '$cleanName' has initialAttended (${dto.initialAttended}) > initialTotal (${dto.initialTotal})."
                )
            }
            Subject(
                id = dto.id,
                name = cleanName,
                totalClasses = dto.totalClasses.coerceAtLeast(0),
                attendedClasses = dto.attendedClasses.coerceAtLeast(0),
                cancelledClasses = dto.cancelledClasses.coerceAtLeast(0),
                targetPercentage = dto.targetPercentage,
                initialAttended = dto.initialAttended,
                initialTotal = dto.initialTotal,
                initialCancelled = dto.initialCancelled
            )
        }

        val scheduleIds = HashSet<Long>(payload.weeklySchedule.size)
        val schedules = payload.weeklySchedule.mapIndexed { index, dto ->
            if (dto.id <= 0L) {
                throw IllegalArgumentException("Weekly slot #${index + 1} has an invalid ID (${dto.id}).")
            }
            if (!scheduleIds.add(dto.id)) {
                throw IllegalArgumentException("Duplicate weekly schedule ID ${dto.id} found in backup.")
            }
            if (dto.subjectId !in subjectIds) {
                throw IllegalArgumentException(
                    "Weekly slot ID ${dto.id} references missing subject ID ${dto.subjectId}."
                )
            }
            if (dto.dayOfWeek !in 1..7) {
                throw IllegalArgumentException(
                    "Weekly slot ID ${dto.id} has invalid dayOfWeek ${dto.dayOfWeek} (must be 1..7)."
                )
            }
            val start = ClassAlarmTimeCalculator.parseTimeOrNull(dto.startTime)
                ?: throw IllegalArgumentException(
                    "Weekly slot ID ${dto.id} has invalid 24h startTime '${dto.startTime}'."
                )
            val end = ClassAlarmTimeCalculator.parseTimeOrNull(dto.endTime)
                ?: throw IllegalArgumentException(
                    "Weekly slot ID ${dto.id} has invalid 24h endTime '${dto.endTime}'."
                )
            if (!end.isAfter(start)) {
                throw IllegalArgumentException(
                    "Weekly slot ID ${dto.id} has endTime (${dto.endTime}) <= startTime (${dto.startTime})."
                )
            }
            WeeklySchedule(
                id = dto.id,
                dayOfWeek = dto.dayOfWeek,
                subjectId = dto.subjectId,
                startTime = String.format(Locale.US, "%02d:%02d", start.hour, start.minute),
                endTime = String.format(Locale.US, "%02d:%02d", end.hour, end.minute)
            )
        }

        val logIds = HashSet<Long>(payload.attendanceLogs.size)
        val logs = payload.attendanceLogs.mapIndexed { index, dto ->
            if (dto.id <= 0L) {
                throw IllegalArgumentException("Attendance log #${index + 1} has an invalid ID (${dto.id}).")
            }
            if (!logIds.add(dto.id)) {
                throw IllegalArgumentException("Duplicate attendance log ID ${dto.id} found in backup.")
            }
            if (dto.subjectId !in subjectIds) {
                throw IllegalArgumentException(
                    "Attendance log ID ${dto.id} references missing subject ID ${dto.subjectId}."
                )
            }
            val parsedDate = runCatching { LocalDate.parse(dto.date.trim()) }.getOrNull()
                ?: throw IllegalArgumentException(
                    "Attendance log ID ${dto.id} has invalid ISO date '${dto.date}'."
                )
            val start = ClassAlarmTimeCalculator.parseTimeOrNull(dto.startTime)
                ?: throw IllegalArgumentException(
                    "Attendance log ID ${dto.id} has invalid 24h startTime '${dto.startTime}'."
                )
            val end = ClassAlarmTimeCalculator.parseTimeOrNull(dto.endTime)
                ?: throw IllegalArgumentException(
                    "Attendance log ID ${dto.id} has invalid 24h endTime '${dto.endTime}'."
                )
            if (!end.isAfter(start)) {
                throw IllegalArgumentException(
                    "Attendance log ID ${dto.id} has endTime (${dto.endTime}) <= startTime (${dto.startTime})."
                )
            }
            val parsedStatus = runCatching {
                AttendanceStatus.valueOf(dto.status.trim().uppercase(Locale.US))
            }.getOrNull() ?: throw IllegalArgumentException(
                "Attendance log ID ${dto.id} has unknown status '${dto.status}'."
            )

            AttendanceLog(
                id = dto.id,
                subjectId = dto.subjectId,
                date = parsedDate.toString(),
                startTime = String.format(Locale.US, "%02d:%02d", start.hour, start.minute),
                endTime = String.format(Locale.US, "%02d:%02d", end.hour, end.minute),
                status = parsedStatus,
                isExtra = dto.isExtra,
                scheduleSlotId = dto.scheduleSlotId?.takeIf { it > 0L }
            )
        }

        return ValidatedBackupData(
            payload = payload,
            subjects = subjects,
            schedules = schedules,
            logs = logs
        )
    }

    fun fromEntities(
        appVersion: String,
        exportedAtEpochMillis: Long,
        subjects: List<Subject>,
        schedules: List<WeeklySchedule>,
        logs: List<AttendanceLog>
    ): BackupPayload = BackupPayload(
        schemaVersion = BackupPayload.CURRENT_SCHEMA_VERSION,
        appVersion = appVersion,
        exportedAtEpochMillis = exportedAtEpochMillis,
        subjects = subjects.map { subject ->
            BackupSubjectDto(
                id = subject.id,
                name = subject.name,
                totalClasses = subject.totalClasses,
                attendedClasses = subject.attendedClasses,
                cancelledClasses = subject.cancelledClasses,
                targetPercentage = subject.targetPercentage,
                initialAttended = subject.initialAttended,
                initialTotal = subject.initialTotal,
                initialCancelled = subject.initialCancelled
            )
        },
        weeklySchedule = schedules.map { slot ->
            BackupWeeklyScheduleDto(
                id = slot.id,
                dayOfWeek = slot.dayOfWeek,
                subjectId = slot.subjectId,
                startTime = slot.startTime,
                endTime = slot.endTime
            )
        },
        attendanceLogs = logs.map { log ->
            BackupAttendanceLogDto(
                id = log.id,
                subjectId = log.subjectId,
                date = log.date,
                startTime = log.startTime,
                endTime = log.endTime,
                status = log.status.name,
                isExtra = log.isExtra,
                scheduleSlotId = log.scheduleSlotId
            )
        }
    )
}
