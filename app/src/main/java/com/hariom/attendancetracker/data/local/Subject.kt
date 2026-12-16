package com.hariom.attendancetracker.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Represents a tracked academic subject and its cumulative attendance counters.
 */
@Entity(tableName = "subjects")
data class Subject(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val totalClasses: Int = 0,
    val attendedClasses: Int = 0,
    val cancelledClasses: Int = 0,
    val targetPercentage: Float = 75.0f
)
