package com.hariom.attendancetracker.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.ButtonDefaults
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.hariom.attendancetracker.AttendanceApplication
import com.hariom.attendancetracker.MainActivity
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.PendingAttendanceItem
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Interactive home screen widget backed by Jetpack Glance that displays all today's
 * [AttendanceStatus.PENDING] logs from Room with quick Yes / No / Cancelled actions.
 */
class PendingClassesWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as AttendanceApplication
        val logDao = app.database.attendanceLogDao()
        val todayDate = LocalDate.now().toString()

        val initialItems = withContext(Dispatchers.IO) {
            logDao.getPendingItemsForDate(todayDate)
        }

        provideContent {
            val pendingItems by logDao.observePendingItemsForDate(todayDate)
                .collectAsState(initial = initialItems)

            GlanceTheme {
                PendingClassesWidgetContent(
                    todayDate = todayDate,
                    items = pendingItems
                )
            }
        }
    }

    companion object {
        suspend fun refreshAll(context: Context) {
            PendingClassesWidget().updateAll(context)
        }
    }
}

@Composable
private fun PendingClassesWidgetContent(
    todayDate: String,
    items: List<PendingAttendanceItem>
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(16.dp)
            .padding(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(actionStartActivity<MainActivity>())
                .padding(bottom = 8.dp)
        ) {
            Text(
                text = "Pending Today (${items.size})",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                ),
                modifier = GlanceModifier.defaultWeight()
            )
            Text(
                text = todayDate,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.sp
                )
            )
        }

        if (items.isEmpty()) {
            Column(
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(12.dp)
                    .clickable(actionStartActivity<MainActivity>())
                    .padding(12.dp)
            ) {
                Text(
                    text = "All caught up for today!",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                Spacer(modifier = GlanceModifier.height(4.dp))
                Text(
                    text = "Tap to open Attendance Tracker",
                    style = TextStyle(
                        color = GlanceTheme.colors.primary,
                        fontSize = 12.sp
                    )
                )
            }
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(items, itemId = { it.logId }) { item ->
                    PendingClassWidgetRow(item = item)
                }
            }
        }
    }
}

@Composable
private fun PendingClassWidgetRow(item: PendingAttendanceItem) {
    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(12.dp)
                .padding(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = GlanceModifier.fillMaxWidth()
            ) {
                Text(
                    text = item.subjectName,
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    modifier = GlanceModifier.defaultWeight()
                )
                if (item.isExtra) {
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Text(
                        text = "Extra",
                        maxLines = 1,
                        style = TextStyle(
                            color = GlanceTheme.colors.primary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = "${item.startTime} - ${item.endTime}",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.sp
                )
            )
            Spacer(modifier = GlanceModifier.height(8.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                Button(
                    text = "Yes",
                    onClick = actionRunCallback<RecordPendingClassActionCallback>(
                        actionParamsFor(item, AttendanceStatus.PRESENT)
                    ),
                    colors = ButtonDefaults.buttonColors(
                        backgroundColor = GlanceTheme.colors.primary,
                        contentColor = GlanceTheme.colors.onPrimary
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(6.dp))
                Button(
                    text = "No",
                    onClick = actionRunCallback<RecordPendingClassActionCallback>(
                        actionParamsFor(item, AttendanceStatus.ABSENT)
                    ),
                    colors = ButtonDefaults.buttonColors(
                        backgroundColor = GlanceTheme.colors.error,
                        contentColor = GlanceTheme.colors.onError
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(6.dp))
                Button(
                    text = "Cancel",
                    onClick = actionRunCallback<RecordPendingClassActionCallback>(
                        actionParamsFor(item, AttendanceStatus.CANCELLED)
                    ),
                    colors = ButtonDefaults.buttonColors(
                        backgroundColor = GlanceTheme.colors.secondaryContainer,
                        contentColor = GlanceTheme.colors.onSecondaryContainer
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight()
                )
            }
        }
    }
}

private fun actionParamsFor(
    item: PendingAttendanceItem,
    status: AttendanceStatus
) = actionParametersOf(
    RecordPendingClassActionCallback.KEY_LOG_ID to item.logId,
    RecordPendingClassActionCallback.KEY_SUBJECT_ID to item.subjectId,
    RecordPendingClassActionCallback.KEY_DATE to item.date,
    RecordPendingClassActionCallback.KEY_START_TIME to item.startTime,
    RecordPendingClassActionCallback.KEY_END_TIME to item.endTime,
    RecordPendingClassActionCallback.KEY_STATUS to status.name,
    RecordPendingClassActionCallback.KEY_IS_EXTRA to item.isExtra,
    RecordPendingClassActionCallback.KEY_SCHEDULE_SLOT_ID to (item.scheduleSlotId ?: -1L)
)
