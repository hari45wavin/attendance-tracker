package com.hariom.attendancetracker.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hariom.attendancetracker.data.local.Subject
import kotlin.math.roundToInt

/**
 * Shared Add / Edit Subject dialog supporting integer target percentage (1..100)
 * and prior baseline counters (`initialAttended`, `initialTotal`, `initialCancelled`).
 */
@Composable
fun SubjectFormDialog(
    existingSubject: Subject? = null,
    onDismiss: () -> Unit,
    onConfirm: (
        name: String,
        targetPercentage: Int,
        initialAttended: Int,
        initialTotal: Int,
        initialCancelled: Int
    ) -> Unit
) {
    var name by remember(existingSubject) { mutableStateOf(existingSubject?.name.orEmpty()) }
    var targetText by remember(existingSubject) {
        mutableStateOf(
            (existingSubject?.targetPercentage?.roundToInt()?.coerceIn(1, 100) ?: 75).toString()
        )
    }
    var initialAttendedText by remember(existingSubject) {
        mutableStateOf((existingSubject?.initialAttended ?: 0).toString())
    }
    var initialTotalText by remember(existingSubject) {
        mutableStateOf((existingSubject?.initialTotal ?: 0).toString())
    }
    var initialCancelledText by remember(existingSubject) {
        mutableStateOf((existingSubject?.initialCancelled ?: 0).toString())
    }

    val targetInt = targetText.trim().toIntOrNull()
    val targetError = when {
        targetText.isBlank() -> "Enter a target percentage"
        targetInt == null || targetInt !in 1..100 -> "Must be an integer between 1 and 100"
        else -> null
    }

    val attendedInt = initialAttendedText.trim().toIntOrNull()
    val totalInt = initialTotalText.trim().toIntOrNull()
    val cancelledInt = initialCancelledText.trim().toIntOrNull()

    val attendedError = when {
        attendedInt == null || attendedInt < 0 -> "Must be 0 or more"
        totalInt != null && attendedInt > totalInt -> "Cannot exceed prior conducted ($totalInt)"
        else -> null
    }
    val totalError = when {
        totalInt == null || totalInt < 0 -> "Must be 0 or more"
        else -> null
    }
    val cancelledError = when {
        cancelledInt == null || cancelledInt < 0 -> "Must be 0 or more"
        else -> null
    }

    val canSave = name.isNotBlank() &&
        targetError == null &&
        attendedError == null &&
        totalError == null &&
        cancelledError == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existingSubject == null) "Add Subject" else "Edit Subject") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subject Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Target Percentage (1–100%)") },
                    isError = targetError != null,
                    supportingText = targetError?.let { err -> { Text(err) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Prior Baseline (optional)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = initialAttendedText,
                        onValueChange = { initialAttendedText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Attended") },
                        isError = attendedError != null,
                        supportingText = attendedError?.let { err -> { Text(err) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = initialTotalText,
                        onValueChange = { initialTotalText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Conducted") },
                        isError = totalError != null,
                        supportingText = totalError?.let { err -> { Text(err) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = initialCancelledText,
                    onValueChange = { initialCancelledText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Prior Cancelled (informational)") },
                    isError = cancelledError != null,
                    supportingText = cancelledError?.let { err -> { Text(err) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        name.trim(),
                        targetInt ?: 75,
                        attendedInt ?: 0,
                        totalInt ?: 0,
                        cancelledInt ?: 0
                    )
                },
                enabled = canSave
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
