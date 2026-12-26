package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.TermConfig
import com.example.data.repository.AttendanceRepository
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.IsoDateField
import com.example.ui.components.TermDropdownField
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.viewmodel.AppUiState
import com.example.ui.viewmodel.AttendanceViewModel
import com.example.util.APP_VERSION
import com.example.util.DateUtils
import com.example.util.ExportHelper
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(
    uiState: AppUiState,
    viewModel: AttendanceViewModel
) {
    val context = LocalContext.current
    val semantic = LocalSemanticColors.current
    val scope = rememberCoroutineScope()
    val cfg = uiState.termConfig

    var schoolName by remember(cfg?.schoolName) { mutableStateOf(cfg?.schoolName ?: "") }
    var teacherName by remember(cfg?.teacherName) { mutableStateOf(cfg?.teacherName ?: "") }
    var className by remember(cfg?.className) { mutableStateOf(cfg?.className ?: "") }
    var firstMonday by remember(cfg?.firstMonday) { mutableStateOf(cfg?.firstMonday ?: "") }
    var term by remember(cfg?.term) { mutableStateOf(cfg?.term ?: "First Term") }
    var numWeeks by remember(cfg?.numWeeks) { mutableStateOf((cfg?.numWeeks ?: 12).toString()) }

    LaunchedEffect(cfg) {
        if (cfg != null) {
            schoolName = cfg.schoolName
            teacherName = cfg.teacherName
            className = cfg.className
            firstMonday = cfg.firstMonday
            term = cfg.term
            numWeeks = cfg.numWeeks.toString()
        }
    }

    var pendingBackupJson by remember { mutableStateOf<String?>(null) }
    var pendingRestorePreview by remember { mutableStateOf<AttendanceRepository.BackupPreview?>(null) }
    var clearDataStep by remember { mutableIntStateOf(0) }
    var clearConfirmInput by remember { mutableStateOf("") }

    val backupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val json = pendingBackupJson
        pendingBackupJson = null
        if (uri != null && json != null) {
            val ok = ExportHelper.writeTextToUri(context, uri, json)
            viewModel.emitMessage(if (ok) "Backup saved successfully!" else "Backup failed.")
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = ExportHelper.readTextFromUri(context, uri)
        if (text == null) {
            viewModel.emitMessage("Failed to read backup file.")
            return@rememberLauncherForActivityResult
        }
        val parsed = viewModel.parseBackupJson(text)
        if (parsed == null) {
            viewModel.emitMessage("Invalid backup file format")
        } else {
            pendingRestorePreview = parsed
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 840.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text("Settings & Profile", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Manage your class settings and data",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = DateUtils.getInitials(cfg?.teacherName),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = cfg?.teacherName ?: "Not configured",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Form Teacher",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(10.dp))
                    ProfileInfoRow("School", cfg?.schoolName ?: "—")
                    ProfileInfoRow("Class", cfg?.className ?: "—")
                    ProfileInfoRow("Term", cfg?.term ?: "—")
                    ProfileInfoRow("Weeks", cfg?.numWeeks?.toString() ?: "—")
                }
            }
        }

        item {
            Text("Data Management", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(6.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Backup,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Backup Data", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Download all student and attendance data as JSON. Keep this file private.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                val json = viewModel.generateBackupJson()
                                pendingBackupJson = json
                                backupLauncher.launch("attendance_backup_${DateUtils.todayIso()}.json")
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("backup_data_button")
                    ) {
                        Text("Download Backup")
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Restore,
                            contentDescription = null,
                            tint = semantic.warning
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Restore Data", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Upload a backup JSON file to restore data",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { restoreLauncher.launch(arrayOf("application/json", "text/*")) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("restore_data_button")
                    ) {
                        Text("Restore Backup")
                    }
                }
            }
        }

        item {
            Text("Configuration", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(6.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = schoolName,
                        onValueChange = { schoolName = it },
                        label = { Text("School Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("profile_school_input")
                    )
                    OutlinedTextField(
                        value = teacherName,
                        onValueChange = { teacherName = it },
                        label = { Text("Teacher Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("profile_teacher_input")
                    )
                    OutlinedTextField(
                        value = className,
                        onValueChange = { className = it },
                        label = { Text("Class") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("profile_class_input")
                    )
                    IsoDateField(
                        label = "Date of First Monday",
                        value = firstMonday,
                        onValueChange = { firstMonday = it },
                        supportingText = "Must be a Monday",
                        testTag = "profile_first_monday_input"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TermDropdownField(
                            selectedTerm = term,
                            onTermSelected = { term = it },
                            modifier = Modifier.weight(1.3f)
                        )
                        OutlinedTextField(
                            value = numWeeks,
                            onValueChange = { numWeeks = it.filter { c -> c.isDigit() } },
                            label = { Text("Weeks (10-15)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(0.9f).testTag("profile_weeks_input")
                        )
                    }
                    Button(
                        onClick = {
                            if (schoolName.isBlank() || teacherName.isBlank() || className.isBlank()) {
                                viewModel.emitMessage("Please fill in school, teacher, and class name.")
                                return@Button
                            }
                            val err = DateUtils.validateTermConfig(firstMonday, numWeeks)
                            if (err != null) {
                                viewModel.emitMessage(err)
                                return@Button
                            }
                            viewModel.saveTermConfig(
                                TermConfig(
                                    schoolName = schoolName.trim(),
                                    teacherName = teacherName.trim(),
                                    className = className.trim(),
                                    firstMonday = firstMonday.trim(),
                                    term = term,
                                    numWeeks = numWeeks.toInt()
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("profile_update_button")
                    ) {
                        Text("Update Profile")
                    }
                }
            }
        }

        item {
            Text("Danger Zone", style = MaterialTheme.typography.titleMedium, color = semantic.absent)
            Spacer(modifier = Modifier.height(6.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, semantic.absentSoft),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = semantic.absent)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Clear All Data", style = MaterialTheme.typography.titleSmall, color = semantic.absent)
                            Text(
                                "Permanently delete all students, attendance, and holiday data",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(
                        onClick = {
                            clearConfirmInput = ""
                            clearDataStep = 1
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = semantic.absent),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("clear_all_data_button")
                    ) {
                        Text("Clear All Data")
                    }
                }
            }
        }

        item {
            Text(
                text = "App version $APP_VERSION",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            )
        }
    }

    pendingRestorePreview?.let { preview ->
        val dateText = preview.timestamp.take(10).ifBlank { "selected backup" }
        ConfirmActionDialog(
            title = "Restore backup",
            message = "This will replace all current data with the backup from $dateText. Continue?",
            confirmLabel = "Replace all data",
            isDanger = true,
            onConfirm = {
                pendingRestorePreview = null
                viewModel.restoreFromBackup(preview.json)
            },
            onDismiss = { pendingRestorePreview = null }
        )
    }

    if (clearDataStep == 1) {
        ConfirmActionDialog(
            title = "Warning",
            message = "Delete all data?\n\nThis will permanently delete all students, attendance records, holidays, and settings.\n\nThis action cannot be undone.",
            confirmLabel = "Continue",
            isDanger = true,
            onConfirm = {
                clearConfirmInput = ""
                clearDataStep = 2
            },
            onDismiss = { clearDataStep = 0 }
        )
    } else if (clearDataStep == 2) {
        val matches = clearConfirmInput.trim().uppercase() == "DELETE"
        AlertDialog(
            onDismissRequest = { clearDataStep = 0 },
            icon = {
                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = semantic.absent)
            },
            title = { Text("Final Confirmation", color = semantic.absent) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Last chance! Type \"DELETE\" below to confirm.")
                    OutlinedTextField(
                        value = clearConfirmInput,
                        onValueChange = { clearConfirmInput = it },
                        placeholder = { Text("Type DELETE to confirm") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("clear_data_confirm_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = matches,
                    onClick = {
                        clearDataStep = 0
                        viewModel.clearAllData()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = semantic.absent),
                    modifier = Modifier.testTag("clear_data_final_button")
                ) {
                    Text("Delete Everything")
                }
            },
            dismissButton = {
                TextButton(onClick = { clearDataStep = 0 }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ProfileInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
