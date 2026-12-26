package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.Holiday
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.IsoDateField
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.viewmodel.AppUiState
import com.example.ui.viewmodel.AttendanceViewModel
import com.example.util.DateUtils
import kotlinx.coroutines.launch

@Composable
fun HolidaysScreen(
    uiState: AppUiState,
    viewModel: AttendanceViewModel
) {
    val semantic = LocalSemanticColors.current
    val scope = rememberCoroutineScope()
    val today = remember { DateUtils.todayIso() }

    var currentTab by remember { mutableStateOf("upcoming") }
    var showAddEditDialog by remember { mutableStateOf(false) }
    var editingHoliday by remember { mutableStateOf<Holiday?>(null) }
    var deleteCandidate by remember { mutableStateOf<Holiday?>(null) }
    var attendanceConflictPrompt by remember { mutableStateOf<Triple<String, String, String?>?>(null) }

    val filteredHolidays = remember(uiState.holidays, currentTab, today) {
        if (currentTab == "upcoming") uiState.holidays.filter { it.date >= today }
        else uiState.holidays.filter { it.date < today }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 960.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("School Holidays", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Manage school closure dates",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = {
                        editingHoliday = null
                        showAddEditDialog = true
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("add_holiday_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Holiday")
                }
            }
        }

        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                listOf("upcoming" to "Upcoming", "past" to "Past").forEachIndexed { idx, (key, label) ->
                    SegmentedButton(
                        selected = currentTab == key,
                        onClick = { currentTab = key },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = 2),
                        modifier = Modifier.testTag("holiday_tab_$key")
                    ) {
                        Text(label)
                    }
                }
            }
        }

        if (filteredHolidays.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("No $currentTab holidays", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (currentTab == "upcoming") "Add a new holiday to get started" else "No past holidays to show",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filteredHolidays, key = { it.date }) { holiday ->
                val isPast = holiday.date < today
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(holiday.name, style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = DateUtils.formatShortDate(holiday.date),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    color = if (isPast) MaterialTheme.colorScheme.surfaceVariant else semantic.presentSoft,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = if (isPast) "Past" else "Upcoming",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant else semantic.present,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = {
                                editingHoliday = holiday
                                showAddEditDialog = true
                            },
                            modifier = Modifier.testTag("edit_holiday_${holiday.date}")
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit holiday")
                        }

                        IconButton(
                            onClick = { deleteCandidate = holiday },
                            modifier = Modifier.testTag("delete_holiday_${holiday.date}")
                        ) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Delete holiday",
                                tint = semantic.absent
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddEditDialog) {
        AddEditHolidayDialog(
            editingHoliday = editingHoliday,
            existingDates = uiState.holidayDates,
            onDismiss = { showAddEditDialog = false },
            onSave = { name, date, originalDate ->
                showAddEditDialog = false
                scope.launch {
                    val conflict = viewModel.checkHolidayAttendanceConflict(date)
                    if (conflict.exists) {
                        attendanceConflictPrompt = Triple(name, date, originalDate)
                    } else {
                        viewModel.saveHoliday(name, date, originalDate, deleteConflictingAttendance = false)
                    }
                }
            }
        )
    }

    attendanceConflictPrompt?.let { (name, date, originalDate) ->
        ConfirmActionDialog(
            title = "Attendance exists",
            message = "Attendance has already been recorded on $date.\n\nDo you want to delete that attendance and save the holiday?",
            confirmLabel = "Delete attendance & save holiday",
            isDanger = true,
            onConfirm = {
                attendanceConflictPrompt = null
                viewModel.saveHoliday(name, date, originalDate, deleteConflictingAttendance = true)
            },
            onDismiss = { attendanceConflictPrompt = null }
        )
    }

    deleteCandidate?.let { holiday ->
        ConfirmActionDialog(
            title = "Delete Holiday",
            message = "This will permanently delete \"${holiday.name}\". This action cannot be undone.",
            confirmLabel = "Delete",
            isDanger = true,
            onConfirm = {
                deleteCandidate = null
                viewModel.deleteHoliday(holiday.date)
            },
            onDismiss = { deleteCandidate = null }
        )
    }
}

@Composable
private fun AddEditHolidayDialog(
    editingHoliday: Holiday?,
    existingDates: Set<String>,
    onDismiss: () -> Unit,
    onSave: (String, String, String?) -> Unit
) {
    var name by remember { mutableStateOf(editingHoliday?.name ?: "") }
    var date by remember { mutableStateOf(editingHoliday?.date ?: DateUtils.todayIso()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editingHoliday == null) "Add Holiday" else "Edit Holiday") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorMsg = null },
                    label = { Text("Holiday Name *") },
                    placeholder = { Text("e.g. Independence Day") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("holiday_name_input")
                )
                IsoDateField(
                    label = "Date *",
                    value = date,
                    onValueChange = { date = it; errorMsg = null },
                    testTag = "holiday_date_input"
                )
                errorMsg?.let { msg ->
                    Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isBlank() || date.isBlank()) {
                        errorMsg = "Please fill in all fields."
                        return@Button
                    }
                    val orig = editingHoliday?.date
                    if ((orig == null || date != orig) && existingDates.contains(date)) {
                        errorMsg = "A holiday already exists on this date."
                        return@Button
                    }
                    onSave(trimmed, date, orig)
                },
                modifier = Modifier.testTag("holiday_save_button")
            ) {
                Text(if (editingHoliday == null) "Add Holiday" else "Update Holiday")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
