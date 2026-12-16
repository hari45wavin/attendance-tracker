package com.hariom.attendancetracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AttendanceCalculatorTest {

    @Test
    fun calculatePercentage_standardValues_returnsExpectedPercentage() {
        // (15 / (22 - 2)) * 100 = 75.0
        val result = AttendanceCalculator.calculatePercentage(
            attendedClasses = 15,
            totalClasses = 22,
            cancelledClasses = 2
        )
        assertEquals(75.0f, result, 0.001f)
    }

    @Test
    fun calculatePercentage_zeroTotalClasses_returnsZeroSafely() {
        val result = AttendanceCalculator.calculatePercentage(
            attendedClasses = 0,
            totalClasses = 0,
            cancelledClasses = 0
        )
        assertEquals(0f, result, 0.0f)
        assertFalse(result.isNaN())
        assertFalse(result.isInfinite())
    }

    @Test
    fun calculatePercentage_allClassesCancelled_returnsZeroSafely() {
        val result = AttendanceCalculator.calculatePercentage(
            attendedClasses = 0,
            totalClasses = 5,
            cancelledClasses = 5
        )
        assertEquals(0f, result, 0.0f)
        assertFalse(result.isNaN())
        assertFalse(result.isInfinite())
    }

    @Test
    fun calculatePercentage_cancelledExceedsTotal_returnsZeroSafely() {
        val result = AttendanceCalculator.calculatePercentage(
            attendedClasses = 2,
            totalClasses = 3,
            cancelledClasses = 4
        )
        assertEquals(0f, result, 0.0f)
    }

    @Test
    fun effectiveClasses_clampsNegativeDifferenceToZero() {
        assertEquals(0, AttendanceCalculator.effectiveClasses(totalClasses = 2, cancelledClasses = 5))
        assertEquals(8, AttendanceCalculator.effectiveClasses(totalClasses = 10, cancelledClasses = 2))
    }
}
