package com.hariom.attendancetracker.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Data access object for [Subject] entities.
 */
@Dao
interface SubjectDao {
    @Query("SELECT * FROM subjects ORDER BY name ASC")
    fun observeAllSubjects(): Flow<List<Subject>>

    @Query("SELECT * FROM subjects ORDER BY name ASC")
    suspend fun getAllSubjects(): List<Subject>

    @Query("SELECT * FROM subjects WHERE id = :subjectId")
    fun observeSubjectById(subjectId: Long): Flow<Subject?>

    @Query("SELECT * FROM subjects WHERE id = :subjectId")
    suspend fun getSubjectById(subjectId: Long): Subject?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubject(subject: Subject): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubjects(subjects: List<Subject>)

    @Update
    suspend fun updateSubject(subject: Subject)

    @Delete
    suspend fun deleteSubject(subject: Subject)

    @Query("DELETE FROM subjects")
    suspend fun deleteAllSubjects()

    @Query(
        """
        UPDATE subjects
        SET totalClasses = MAX(0, totalClasses + :totalDelta),
            attendedClasses = MAX(0, attendedClasses + :attendedDelta),
            cancelledClasses = MAX(0, cancelledClasses + :cancelledDelta)
        WHERE id = :subjectId
        """
    )
    suspend fun adjustClassCounts(
        subjectId: Long,
        totalDelta: Int,
        attendedDelta: Int,
        cancelledDelta: Int
    )
}
