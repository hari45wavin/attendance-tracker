package com.hariom.attendancetracker.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Represents a tracked academic subject, its prior baseline counters,
 * and its live attendance counters/target.
 */
@Entity(tableName = "subjects")
data class Subject(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val totalClasses: Int = 0,
    val attendedClasses: Int = 0,
    val cancelledClasses: Int = 0,
    val targetPercentage: Float = 75.0f,
    @ColumnInfo(defaultValue = "0")
    val initialAttended: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val initialTotal: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val initialCancelled: Int = 0
)
