package com.hariom.attendancetracker.data.remote

import kotlinx.serialization.Serializable

/**
 * Structured JSON envelope returned by vision-based timetable parsing.
 */
@Serializable
data class ExtractedTimetableResponse(
    val classes: List<ParsedClassSlot> = emptyList()
)

/**
 * Single class slot parsed from a timetable image or PDF.
 *
 * @property subjectName Extracted course or subject name.
 * @property dayOfWeek ISO-8601 day of week (`1` = Monday .. `7` = Sunday).
 * @property startTime 24-hour time string (`HH:mm`).
 * @property endTime 24-hour time string (`HH:mm`).
 */
@Serializable
data class ParsedClassSlot(
    val subjectName: String,
    val dayOfWeek: Int,
    val startTime: String,
    val endTime: String
)
