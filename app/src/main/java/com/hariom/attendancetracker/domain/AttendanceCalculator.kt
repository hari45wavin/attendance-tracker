package com.hariom.attendancetracker.domain

import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.Subject
import kotlin.math.roundToInt

/**
 * Pure Kotlin attendance calculation engine using exact integer arithmetic
 * to avoid IEEE-754 rounding bugs in bunk and recovery counts.
 */
object AttendanceCalculator {

    /**
     * Actionable attendance standing relative to the target percentage.
     */
    sealed interface Status {
        data object NoClasses : Status
        data class SafeToSkip(val count: Int) : Status
        data class NeedToAttend(val count: Int) : Status
        data object TargetUnreachable : Status
    }

    /**
     * Full evaluated attendance summary for a subject or aggregate view.
     */
    data class AttendanceSummary(
        val attendedTotal: Int,
        val conductedTotal: Int,
        val cancelledTotal: Int,
        val percentage: Double?,
        val status: Status
    ) {
        val isOnTrack: Boolean
            get() = status is Status.SafeToSkip
    }

    /**
     * Computes attendance metrics from prior baselines, logged class counts, and integer [targetPct] (1..100).
     *
     * Note: [initialTotal] strictly represents prior non-cancelled conducted classes;
     * [initialCancelled] and [loggedCancelled] are informational and excluded from [conductedTotal].
     */
    fun calculate(
        initialAttended: Int = 0,
        initialTotal: Int = 0,
        initialCancelled: Int = 0,
        loggedPresent: Int = 0,
        loggedAbsent: Int = 0,
        loggedCancelled: Int = 0,
        targetPct: Int = 75
    ): AttendanceSummary {
        val safeInitialTotal = initialTotal.coerceAtLeast(0)
        val safeInitialAttended = initialAttended.coerceIn(0, safeInitialTotal)
        val safeInitialCancelled = initialCancelled.coerceAtLeast(0)
        val safeLoggedPresent = loggedPresent.coerceAtLeast(0)
        val safeLoggedAbsent = loggedAbsent.coerceAtLeast(0)
        val safeLoggedCancelled = loggedCancelled.coerceAtLeast(0)
        val clampedTargetPct = targetPct.coerceIn(1, 100)

        val attendedTotal = safeInitialAttended + safeLoggedPresent
        val conductedTotal = safeInitialTotal + safeLoggedPresent + safeLoggedAbsent
        val cancelledTotal = safeInitialCancelled + safeLoggedCancelled

        val percentage: Double? = if (conductedTotal == 0) {
            null
        } else {
            (attendedTotal.toDouble() / conductedTotal.toDouble()) * 100.0
        }

        val status = computeStatus(
            attendedTotal = attendedTotal,
            conductedTotal = conductedTotal,
            targetPct = clampedTargetPct
        )

        return AttendanceSummary(
            attendedTotal = attendedTotal,
            conductedTotal = conductedTotal,
            cancelledTotal = cancelledTotal,
            percentage = percentage,
            status = status
        )
    }

    /**
     * Computes attendance metrics for [subject] from its baseline fields and Room [logs].
     * Any [AttendanceLog] with status [AttendanceStatus.PENDING] or [AttendanceStatus.CANCELLED]
     * is excluded from the conducted count.
     */
    fun calculateForSubject(
        subject: Subject,
        logs: List<AttendanceLog>
    ): AttendanceSummary {
        var loggedPresent = 0
        var loggedAbsent = 0
        var loggedCancelled = 0

        for (log in logs) {
            if (log.subjectId != subject.id) continue
            when (log.status) {
                AttendanceStatus.PRESENT -> loggedPresent++
                AttendanceStatus.ABSENT -> loggedAbsent++
                AttendanceStatus.CANCELLED -> loggedCancelled++
                AttendanceStatus.PENDING -> Unit
            }
        }

        return calculate(
            initialAttended = subject.initialAttended,
            initialTotal = subject.initialTotal,
            initialCancelled = subject.initialCancelled,
            loggedPresent = loggedPresent,
            loggedAbsent = loggedAbsent,
            loggedCancelled = loggedCancelled,
            targetPct = subject.targetPercentage.roundToInt().coerceIn(1, 100)
        )
    }

    /**
     * Exact Long-integer bunk/recovery calculation with integer [targetPct] in `1..100`.
     */
    fun computeStatus(
        attendedTotal: Int,
        conductedTotal: Int,
        targetPct: Int
    ): Status {
        if (conductedTotal <= 0) {
            return Status.NoClasses
        }

        val safeTarget = targetPct.coerceIn(1, 100)
        val attendedLong = attendedTotal.coerceAtLeast(0).toLong()
        val conductedLong = conductedTotal.toLong()

        if (safeTarget == 100) {
            return if (attendedLong >= conductedLong) {
                Status.SafeToSkip(0)
            } else {
                Status.TargetUnreachable
            }
        }

        val targetLong = safeTarget.toLong()
        return if (100L * attendedLong >= targetLong * conductedLong) {
            val safeSkips = ((100L * attendedLong) - (targetLong * conductedLong)) / targetLong
            Status.SafeToSkip(safeSkips.toInt())
        } else {
            val num = (targetLong * conductedLong) - (100L * attendedLong)
            val den = 100L - targetLong
            val needed = (num + den - 1L) / den
            Status.NeedToAttend(needed.toInt())
        }
    }

    /**
     * Formats a user-facing bunk/recovery readout for a [Status].
     */
    fun formatStatusReadout(status: Status): String = when (status) {
        Status.NoClasses -> "No classes yet"
        is Status.SafeToSkip -> if (status.count == 0) {
            "On target — 0 skips left"
        } else {
            "Can skip ${status.count}"
        }
        is Status.NeedToAttend -> "Attend next ${status.count}"
        Status.TargetUnreachable -> "Target unreachable (100%)"
    }

    /**
     * Returns the number of held (non-cancelled) classes, clamped to zero if
     * [cancelledClasses] meets or exceeds [totalClasses].
     */
    fun effectiveClasses(totalClasses: Int, cancelledClasses: Int): Int =
        (totalClasses - cancelledClasses).coerceAtLeast(0)

    /**
     * Legacy helper returning `0f` when no held classes exist.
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
