package com.hariom.attendancetracker.data.backup

import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.Subject
import com.hariom.attendancetracker.data.local.WeeklySchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupSerializerTest {

    @Test
    fun roundTripSerialization_preservesIdsBaselinesExtraFlagAndExcludesSecrets() {
        val subjects = listOf(
            Subject(
                id = 7L,
                name = "Compilers",
                totalClasses = 10,
                attendedClasses = 8,
                cancelledClasses = 1,
                targetPercentage = 75f,
                initialAttended = 5,
                initialTotal = 6,
                initialCancelled = 1
            )
        )
        val schedules = listOf(
            WeeklySchedule(
                id = 21L,
                dayOfWeek = 4,
                subjectId = 7L,
                startTime = "09:00",
                endTime = "10:00"
            )
        )
        val logs = listOf(
            AttendanceLog(
                id = 31L,
                subjectId = 7L,
                date = "2026-12-17",
                startTime = "09:00",
                endTime = "10:00",
                status = AttendanceStatus.PRESENT,
                isExtra = false,
                scheduleSlotId = 21L
            ),
            AttendanceLog(
                id = 32L,
                subjectId = 7L,
                date = "2026-12-17",
                startTime = "15:00",
                endTime = "16:00",
                status = AttendanceStatus.PENDING,
                isExtra = true,
                scheduleSlotId = null
            )
        )

        val payload = BackupSerializer.fromEntities(
            appVersion = "1.2.0",
            exportedAtEpochMillis = 1_797_500_000_000L,
            subjects = subjects,
            schedules = schedules,
            logs = logs
        )
        val json = BackupSerializer.encode(payload)

        assertFalse(json.contains("GEMINI_API_KEY", ignoreCase = true))
        assertFalse(json.contains("apiKey", ignoreCase = true))
        assertFalse(json.contains("debugMode", ignoreCase = true))
        assertTrue(json.contains("\"schemaVersion\": 1"))

        val validated = BackupSerializer.decodeAndValidate(json)
        assertEquals(subjects, validated.subjects)
        assertEquals(schedules, validated.schedules)
        assertEquals(logs, validated.logs)
    }

    @Test
    fun validate_rejectsUnsupportedSchemaDuplicateKeysDanglingRefsAndInvalidValues() {
        val valid = BackupPayload(
            schemaVersion = 1,
            appVersion = "1.2.0",
            exportedAtEpochMillis = 1_797_500_000_000L,
            subjects = listOf(
                BackupSubjectDto(id = 1L, name = "Maths", targetPercentage = 75f, initialAttended = 3, initialTotal = 5)
            ),
            weeklySchedule = listOf(
                BackupWeeklyScheduleDto(id = 10L, dayOfWeek = 1, subjectId = 1L, startTime = "09:00", endTime = "10:00")
            ),
            attendanceLogs = listOf(
                BackupAttendanceLogDto(id = 20L, subjectId = 1L, date = "2026-12-17", startTime = "09:00", endTime = "10:00", status = "PRESENT")
            )
        )

        assertFailsValidation { BackupSerializer.validate(valid.copy(schemaVersion = 2)) }
        assertFailsValidation { BackupSerializer.validate(valid.copy(schemaVersion = 0)) }
        assertFailsValidation {
            BackupSerializer.validate(valid.copy(subjects = valid.subjects + valid.subjects.first()))
        }
        assertFailsValidation {
            BackupSerializer.validate(
                valid.copy(
                    weeklySchedule = listOf(valid.weeklySchedule.first().copy(subjectId = 999L))
                )
            )
        }
        assertFailsValidation {
            BackupSerializer.validate(
                valid.copy(
                    attendanceLogs = listOf(valid.attendanceLogs.first().copy(subjectId = 999L))
                )
            )
        }
        assertFailsValidation {
            BackupSerializer.validate(
                valid.copy(
                    weeklySchedule = listOf(valid.weeklySchedule.first().copy(dayOfWeek = 8))
                )
            )
        }
        assertFailsValidation {
            BackupSerializer.validate(
                valid.copy(
                    subjects = listOf(valid.subjects.first().copy(initialAttended = 6, initialTotal = 5))
                )
            )
        }
        assertFailsValidation {
            BackupSerializer.validate(
                valid.copy(
                    subjects = listOf(valid.subjects.first().copy(targetPercentage = 105f))
                )
            )
        }
        assertFailsValidation {
            BackupSerializer.validate(
                valid.copy(
                    weeklySchedule = listOf(valid.weeklySchedule.first().copy(startTime = "10:00", endTime = "09:00"))
                )
            )
        }
        assertFailsValidation {
            BackupSerializer.decodeAndValidate("{ not valid json")
        }
    }

    private fun assertFailsValidation(block: () -> Unit) {
        val outcome = runCatching(block)
        assertTrue("Expected validation failure but succeeded", outcome.isFailure)
        assertTrue(outcome.exceptionOrNull() is IllegalArgumentException)
    }
}
