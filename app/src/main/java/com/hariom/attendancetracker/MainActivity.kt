package com.hariom.attendancetracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.hariom.attendancetracker.ui.screens.AttendanceScreen
import com.hariom.attendancetracker.ui.theme.AttendanceTrackerTheme
import com.hariom.attendancetracker.ui.viewmodel.AttendanceViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: AttendanceViewModel by viewModels {
        AttendanceViewModel.Factory((application as AttendanceApplication).repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AttendanceTrackerTheme {
                AttendanceScreen(viewModel = viewModel)
            }
        }
    }
}
