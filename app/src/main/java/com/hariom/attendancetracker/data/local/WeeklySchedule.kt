package com.hariom.attendancetracker.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Stores a recurring weekly timetable slot linking a day of the week to a [Subject].
 *
 * @property dayOfWeek ISO-8601 day of week (`1` = Monday .. `7` = Sunday).
 * @property startTime 24-hour time string (`HH:mm`).
 * @property endTime 24-hour time string (`HH:mm`).
 */
@Entity(
    tableName = "weekly_schedule",
    foreignKeys = [
        ForeignKey(
            entity = Subject::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["subjectId"]),
        Index(value = ["dayOfWeek"])
    ]
)
data class WeeklySchedule(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val dayOfWeek: Int,
    val subjectId: Long,
    val startTime: String,
    val endTime: String
)
