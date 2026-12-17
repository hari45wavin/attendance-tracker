package com.hariom.attendancetracker.domain

import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure Kotlin calendar grid and accessibility helpers for [com.hariom.attendancetracker.ui.screens.SubjectDetailScreen].
 */
object SubjectCalendarModel {

    private val FULL_DATE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.getDefault())

    /**
     * Builds a 7-column (Mon–Sun) by up to 6-row matrix for [month], padding leading
     * and trailing out-of-month cells with `null`.
     */
    fun buildMonthGrid(month: YearMonth): List<List<LocalDate?>> {
        val firstDay = month.atDay(1)
        val leadingEmptyDays = firstDay.dayOfWeek.value - 1 // Monday = 1 -> 0 leading blanks
        val totalDays = month.lengthOfMonth()

        val cells = buildList<LocalDate?> {
            repeat(leadingEmptyDays) { add(null) }
            for (day in 1..totalDays) {
                add(month.atDay(day))
            }
            while (size % 7 != 0) {
                add(null)
            }
        }
        return cells.chunked(7)
    }

    /**
     * Groups [logs] by parsed [LocalDate], preserving chronological order within each date.
     */
    fun groupLogsByDate(logs: List<AttendanceLog>): Map<LocalDate, List<AttendanceLog>> {
        val result = linkedMapOf<LocalDate, MutableList<AttendanceLog>>()
        for (log in logs) {
            val parsedDate = runCatching { LocalDate.parse(log.date) }.getOrNull() ?: continue
            result.getOrPut(parsedDate) { mutableListOf() }.add(log)
        }
        return result
    }

    /**
     * Builds a descriptive TalkBack label for a calendar day cell so attendance state is
     * never conveyed by color alone.
     */
    fun buildDayAccessibilityDescription(
        date: LocalDate,
        logs: List<AttendanceLog>,
        isToday: Boolean
    ): String {
        val dateText = date.format(FULL_DATE_FORMATTER)
        val todaySuffix = if (isToday) ", today" else ""
        if (logs.isEmpty()) {
            return "$dateText$todaySuffix, no classes logged"
        }

        val statusParts = mutableListOf<String>()
        val present = logs.count { it.status == AttendanceStatus.PRESENT }
        val absent = logs.count { it.status == AttendanceStatus.ABSENT }
        val cancelled = logs.count { it.status == AttendanceStatus.CANCELLED }
        val pending = logs.count { it.status == AttendanceStatus.PENDING }
        val extraCount = logs.count { it.isExtra }

        if (present > 0) statusParts += "$present present"
        if (absent > 0) statusParts += "$absent absent"
        if (cancelled > 0) statusParts += "$cancelled cancelled"
        if (pending > 0) statusParts += "$pending pending"
        if (extraCount > 0) statusParts += "$extraCount extra"

        val classWord = if (logs.size == 1) "class" else "classes"
        return "$dateText$todaySuffix, ${logs.size} $classWord: ${statusParts.joinToString(", ")}"
    }
}
