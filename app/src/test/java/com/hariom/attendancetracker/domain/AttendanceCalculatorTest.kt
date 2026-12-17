package com.hariom.attendancetracker.domain

import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.Subject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AttendanceCalculatorTest {

    @Test
    fun zeroOfZero_returnsNullPercentageAndNoClasses() {
        val summary = AttendanceCalculator.calculate(
            initialAttended = 0,
            initialTotal = 0,
            loggedPresent = 0,
            loggedAbsent = 0,
            targetPct = 75
        )
        assertEquals(0, summary.attendedTotal)
        assertEquals(0, summary.conductedTotal)
        assertNull(summary.percentage)
        assertEquals(AttendanceCalculator.Status.NoClasses, summary.status)
        assertEquals("No classes yet", AttendanceCalculator.formatStatusReadout(summary.status))
    }

    @Test
    fun eightOfTenAt75Percent_returnsSafeToSkipZero() {
        val summary = AttendanceCalculator.calculate(
            loggedPresent = 8,
            loggedAbsent = 2,
            targetPct = 75
        )
        assertEquals(80.0, summary.percentage!!, 0.0001)
        assertEquals(AttendanceCalculator.Status.SafeToSkip(0), summary.status)
        assertEquals("On target — 0 skips left", AttendanceCalculator.formatStatusReadout(summary.status))
    }

    @Test
    fun nineOfTenAt75Percent_returnsSafeToSkipTwo() {
        val summary = AttendanceCalculator.calculate(
            loggedPresent = 9,
            loggedAbsent = 1,
            targetPct = 75
        )
        assertEquals(90.0, summary.percentage!!, 0.0001)
        assertEquals(AttendanceCalculator.Status.SafeToSkip(2), summary.status)
        assertEquals("Can skip 2", AttendanceCalculator.formatStatusReadout(summary.status))
    }

    @Test
    fun sevenOfTenAt75Percent_returnsNeedToAttendTwo() {
        val summary = AttendanceCalculator.calculate(
            loggedPresent = 7,
            loggedAbsent = 3,
            targetPct = 75
        )
        assertEquals(70.0, summary.percentage!!, 0.0001)
        assertEquals(AttendanceCalculator.Status.NeedToAttend(2), summary.status)
        assertEquals("Attend next 2", AttendanceCalculator.formatStatusReadout(summary.status))
    }

    @Test
    fun fiveOfNineAt70Percent_returnsNeedToAttendFive() {
        val summary = AttendanceCalculator.calculate(
            loggedPresent = 5,
            loggedAbsent = 4,
            targetPct = 70
        )
        assertEquals((5.0 / 9.0) * 100.0, summary.percentage!!, 0.0001)
        assertEquals(AttendanceCalculator.Status.NeedToAttend(5), summary.status)
        assertEquals("Attend next 5", AttendanceCalculator.formatStatusReadout(summary.status))
    }

    @Test
    fun fourteenOfFifteenAt100Percent_returnsTargetUnreachable_whileFifteenOfFifteenIsSafeToSkipZero() {
        val missed = AttendanceCalculator.calculate(
            loggedPresent = 14,
            loggedAbsent = 1,
            targetPct = 100
        )
        assertEquals((14.0 / 15.0) * 100.0, missed.percentage!!, 0.0001)
        assertEquals(AttendanceCalculator.Status.TargetUnreachable, missed.status)

        val perfect = AttendanceCalculator.calculate(
            loggedPresent = 15,
            loggedAbsent = 0,
            targetPct = 100
        )
        assertEquals(100.0, perfect.percentage!!, 0.0001)
        assertEquals(AttendanceCalculator.Status.SafeToSkip(0), perfect.status)
    }

    @Test
    fun initialBaselineOffsets_andPendingAndCancelledLogs_computeCorrectTotals() {
        val subject = Subject(
            id = 42L,
            name = "Operating Systems",
            targetPercentage = 75f,
            initialAttended = 6,
            initialTotal = 8,
            initialCancelled = 2
        )
        val logs = listOf(
            AttendanceLog(id = 1L, subjectId = 42L, date = "2026-12-01", startTime = "09:00", endTime = "10:00", status = AttendanceStatus.PRESENT),
            AttendanceLog(id = 2L, subjectId = 42L, date = "2026-12-02", startTime = "09:00", endTime = "10:00", status = AttendanceStatus.PRESENT),
            AttendanceLog(id = 3L, subjectId = 42L, date = "2026-12-03", startTime = "09:00", endTime = "10:00", status = AttendanceStatus.PRESENT),
            AttendanceLog(id = 4L, subjectId = 42L, date = "2026-12-04", startTime = "09:00", endTime = "10:00", status = AttendanceStatus.ABSENT),
            AttendanceLog(id = 5L, subjectId = 42L, date = "2026-12-05", startTime = "09:00", endTime = "10:00", status = AttendanceStatus.CANCELLED),
            AttendanceLog(id = 6L, subjectId = 42L, date = "2026-12-06", startTime = "09:00", endTime = "10:00", status = AttendanceStatus.PENDING),
            // Different subject's log must be ignored
            AttendanceLog(id = 7L, subjectId = 99L, date = "2026-12-06", startTime = "10:00", endTime = "11:00", status = AttendanceStatus.ABSENT)
        )

        val summary = AttendanceCalculator.calculateForSubject(subject, logs)

        // attendedTotal = 6 + 3 = 9; conductedTotal = 8 + 3 + 1 = 12 (PENDING & CANCELLED excluded)
        assertEquals(9, summary.attendedTotal)
        assertEquals(12, summary.conductedTotal)
        assertEquals(3, summary.cancelledTotal)
        assertEquals(75.0, summary.percentage!!, 0.0001)
        assertEquals(AttendanceCalculator.Status.SafeToSkip(0), summary.status)
    }

    @Test
    fun calculatePercentage_standardAndZeroSafety_legacyHelpersRemainValid() {
        assertEquals(
            75.0f,
            AttendanceCalculator.calculatePercentage(attendedClasses = 15, totalClasses = 22, cancelledClasses = 2),
            0.001f
        )
        val zeroResult = AttendanceCalculator.calculatePercentage(
            attendedClasses = 0,
            totalClasses = 0,
            cancelledClasses = 0
        )
        assertEquals(0f, zeroResult, 0.0f)
        assertFalse(zeroResult.isNaN())
        assertFalse(zeroResult.isInfinite())
        assertEquals(0, AttendanceCalculator.effectiveClasses(totalClasses = 2, cancelledClasses = 5))
    }
}
