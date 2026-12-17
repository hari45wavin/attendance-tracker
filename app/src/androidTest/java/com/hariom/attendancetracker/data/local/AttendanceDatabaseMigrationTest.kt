package com.hariom.attendancetracker.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented migration verification using Room's [MigrationTestHelper] against exported
 * schema JSON snapshots (`1.json` -> `2.json`).
 */
@RunWith(AndroidJUnit4::class)
class AttendanceDatabaseMigrationTest {

    private val testDbName = "attendance_migration_test.db"

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AttendanceDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    @Throws(IOException::class)
    fun migrate1To2_preservesExistingSubjectsAndLogsWithNewDefaults() {
        helper.createDatabase(testDbName, 1).apply {
            execSQL(
                """
                INSERT INTO subjects (id, name, totalClasses, attendedClasses, cancelledClasses, targetPercentage)
                VALUES (1, 'Algorithms', 10, 8, 1, 75.0)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO attendance_logs (id, subjectId, date, startTime, endTime, status)
                VALUES (10, 1, '2026-12-17', '09:00', '10:00', 'PRESENT')
                """.trimIndent()
            )
            close()
        }

        val migratedDb = helper.runMigrationsAndValidate(
            testDbName,
            2,
            true,
            AttendanceDatabase.MIGRATION_1_2
        )

        migratedDb.query(
            "SELECT name, initialAttended, initialTotal, initialCancelled FROM subjects WHERE id = 1"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Algorithms", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
            assertEquals(0, cursor.getInt(2))
            assertEquals(0, cursor.getInt(3))
        }

        migratedDb.query(
            "SELECT status, isExtra, scheduleSlotId FROM attendance_logs WHERE id = 10"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("PRESENT", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
            assertTrue(cursor.isNull(2))
        }
        migratedDb.close()
    }
}
