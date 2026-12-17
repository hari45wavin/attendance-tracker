package com.hariom.attendancetracker.domain

import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubjectCalendarModelTest {

    @Test
    fun buildMonthGrid_december2026_alignsMondayThroughSundayRowsCorrectly() {
        // December 1, 2026 is a Tuesday -> 1 leading null (Monday), 31 days -> 5 rows of 7
        val grid = SubjectCalendarModel.buildMonthGrid(YearMonth.of(2026, 12))

        assertEquals(5, grid.size)
        assertTrue(grid.all { it.size == 7 })
        assertNull(grid[0][0]) // Monday blank
        assertEquals(LocalDate.of(2026, 12, 1), grid[0][1]) // Tuesday Dec 1
        assertEquals(LocalDate.of(2026, 12, 31), grid[4][3]) // Thursday Dec 31
        assertNull(grid[4][4])
    }

    @Test
    fun groupLogsByDate_andAccessibilityDescription_conveyStatusesWithoutColorAlone() {
        val date = LocalDate.of(2026, 12, 17)
        val logs = listOf(
            AttendanceLog(1L, 1L, "2026-12-17", "09:00", "10:00", AttendanceStatus.PRESENT, isExtra = false),
            AttendanceLog(2L, 1L, "2026-12-17", "11:00", "12:00", AttendanceStatus.ABSENT, isExtra = true),
            AttendanceLog(3L, 1L, "2026-12-17", "13:00", "14:00", AttendanceStatus.CANCELLED, isExtra = false),
            AttendanceLog(4L, 1L, "2026-12-17", "15:00", "16:00", AttendanceStatus.PENDING, isExtra = true)
        )

        val grouped = SubjectCalendarModel.groupLogsByDate(logs)
        assertEquals(4, grouped[date]?.size)

        val description = SubjectCalendarModel.buildDayAccessibilityDescription(
            date = date,
            logs = logs,
            isToday = true
        )
        assertTrue(description.contains("today"))
        assertTrue(description.contains("4 classes"))
        assertTrue(description.contains("1 present"))
        assertTrue(description.contains("1 absent"))
        assertTrue(description.contains("1 cancelled"))
        assertTrue(description.contains("1 pending"))
        assertTrue(description.contains("2 extra"))

        val emptyDescription = SubjectCalendarModel.buildDayAccessibilityDescription(
            date = LocalDate.of(2026, 12, 18),
            logs = emptyList(),
            isToday = false
        )
        assertTrue(emptyDescription.contains("no classes logged"))
    }
}
