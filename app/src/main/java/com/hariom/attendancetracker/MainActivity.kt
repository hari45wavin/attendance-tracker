package com.hariom.attendancetracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.hariom.attendancetracker.ui.screens.AttendanceScreen
import com.hariom.attendancetracker.ui.theme.AttendanceTrackerTheme
import com.hariom.attendancetracker.ui.viewmodel.AttendanceViewModel
import com.hariom.attendancetracker.ui.viewmodel.TimetableImportViewModel

class MainActivity : ComponentActivity() {
    private val app: AttendanceApplication
        get() = application as AttendanceApplication

    private val viewModel: AttendanceViewModel by viewModels {
        AttendanceViewModel.Factory(app.repository)
    }

    private val importViewModel: TimetableImportViewModel by viewModels {
        TimetableImportViewModel.Factory(
            parserCoordinator = app.parserCoordinator,
            repository = app.repository,
            configStore = app.providerConfigStore,
            filePreprocessor = app.timetableFilePreprocessor
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AttendanceTrackerTheme {
                AttendanceScreen(
                    viewModel = viewModel,
                    importViewModel = importViewModel,
                    alarmScheduler = app.alarmScheduler
                )
            }
        }
    }
}
