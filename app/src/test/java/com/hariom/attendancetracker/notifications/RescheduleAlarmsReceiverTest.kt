package com.hariom.attendancetracker.notifications

import android.app.AlarmManager
import android.content.Intent
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RescheduleAlarmsReceiverTest {

    @Test
    fun isSupportedAction_recognizesBootTimeTimezoneAndExactAlarmChanges() {
        assertTrue(RescheduleAlarmsReceiver.isSupportedAction(Intent.ACTION_BOOT_COMPLETED))
        assertTrue(RescheduleAlarmsReceiver.isSupportedAction(Intent.ACTION_TIME_CHANGED))
        assertTrue(RescheduleAlarmsReceiver.isSupportedAction(Intent.ACTION_TIMEZONE_CHANGED))
        assertTrue(
            RescheduleAlarmsReceiver.isSupportedAction(
                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
            )
        )
        assertFalse(RescheduleAlarmsReceiver.isSupportedAction("android.intent.action.AIRPLANE_MODE"))
    }

    @Test
    fun handleReschedule_enforcesTimeoutAndForwardsExactAlarmFlag() = runTest {
        val receiver = RescheduleAlarmsReceiver()
        var receivedAllowExact: Boolean? = null

        receiver.handleReschedule(canScheduleExactAlarms = false, timeoutMs = 4500L) { allowExact ->
            receivedAllowExact = allowExact
        }
        assertEquals(false, receivedAllowExact)

        var completedAfterTimeout = false
        receiver.handleReschedule(canScheduleExactAlarms = true, timeoutMs = 50L) {
            delay(500L)
            completedAfterTimeout = true
        }
        assertFalse(completedAfterTimeout)
    }
}
