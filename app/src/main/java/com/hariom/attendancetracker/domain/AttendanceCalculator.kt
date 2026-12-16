package com.hariom.attendancetracker.domain

/**
 * Computes attendance metrics using the formula:
 * `(attendedClasses / (totalClasses - cancelledClasses)) * 100`.
 */
object AttendanceCalculator {

    /**
     * Returns the number of held (non-cancelled) classes, clamped to zero if
     * [cancelledClasses] meets or exceeds [totalClasses].
     */
    fun effectiveClasses(totalClasses: Int, cancelledClasses: Int): Int =
        (totalClasses - cancelledClasses).coerceAtLeast(0)

    /**
     * Calculates the attendance percentage in the range `0f..100f+`.
     * Returns `0f` cleanly whenever `(totalClasses - cancelledClasses) <= 0`
     * to prevent division by zero or `NaN`/`Infinity` results.
     */
    fun calculatePercentage(
        attendedClasses: Int,
        totalClasses: Int,
        cancelledClasses: Int
    ): Float {
        val denominator = totalClasses - cancelledClasses
        if (denominator <= 0 || attendedClasses <= 0) {
            return 0f
        }
        return ((attendedClasses.toDouble() / denominator.toDouble()) * 100.0).toFloat()
    }
}
