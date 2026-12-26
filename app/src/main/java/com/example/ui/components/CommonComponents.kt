package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AttendanceMode
import com.example.data.model.TermConfig
import com.example.ui.theme.LocalSemanticColors
import com.example.util.DateUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun AppTopHeader(
    config: TermConfig?,
    attendanceMode: AttendanceMode,
    sandboxOverlaySize: Int,
    onModePillClick: () -> Unit,
    onAvatarClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticColors.current
    val termInfo = remember(config?.firstMonday) {
        DateUtils.calculateTermInfo(config?.firstMonday)
    }
    val initials = remember(config?.teacherName) {
        DateUtils.getInitials(config?.teacherName)
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.School,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = config?.schoolName?.ifBlank { "My School" } ?: "Attendance Tracker",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (config != null) {
                            "${config.className} · ${config.term} · Wk ${termInfo.first}"
                        } else {
                            "Set up your term to begin"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                val isSandbox = attendanceMode == AttendanceMode.SANDBOX
                Surface(
                    onClick = onModePillClick,
                    shape = RoundedCornerShape(999.dp),
                    color = if (isSandbox) semantic.warningSoft else semantic.presentSoft,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (isSandbox) semantic.warning.copy(alpha = 0.5f) else semantic.present.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .padding(vertical = 6.dp)
                        .testTag("attendance_mode_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isSandbox) semantic.warning else semantic.present)
                        )
                        Text(
                            text = if (isSandbox) {
                                if (sandboxOverlaySize > 0) "Sandbox · $sandboxOverlaySize" else "Sandbox"
                            } else {
                                "Live"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSandbox) semantic.warningText else semantic.present
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    onClick = onAvatarClick,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(48.dp)
                        .padding(4.dp)
                        .testTag("header_avatar_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = initials,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SandboxBanner(
    overlaySize: Int,
    onManageClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticColors.current
    Surface(
        color = semantic.warningSoft,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, semantic.warning.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Science,
                contentDescription = "Sandbox mode",
                tint = semantic.warningText,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Sandbox mode — $overlaySize simulated session${if (overlaySize == 1) "" else "s"}. Live data untouched.",
                style = MaterialTheme.typography.bodySmall,
                color = semantic.warningText,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onManageClick,
                modifier = Modifier.testTag("sandbox_exit_merge_button")
            ) {
                Text(
                    text = "Exit / Merge",
                    color = semantic.warningText,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun WeeklyAttendanceBarChart(
    labels: List<String>,
    rates: List<Float>,
    modifier: Modifier = Modifier
) {
    val barColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant

    if (labels.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(140.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No weekly trend data yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(180.dp)
            .padding(top = 8.dp, bottom = 4.dp)
    ) {
        val leftPad = 38.dp.toPx()
        val bottomPad = 26.dp.toPx()
        val topPad = 10.dp.toPx()
        val chartW = (size.width - leftPad - 8.dp.toPx()).coerceAtLeast(1f)
        val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        val paint = android.graphics.Paint().apply {
            color = textColor.toArgb()
            textSize = 10.sp.toPx()
            isAntiAlias = true
        }

        // Y-axis gridlines: 0, 25, 50, 75, 100
        listOf(0, 25, 50, 75, 100).forEach { pct ->
            val y = topPad + chartH * (1f - pct / 100f)
            drawLine(
                color = gridColor,
                start = Offset(leftPad, y),
                end = Offset(leftPad + chartW, y),
                strokeWidth = 1.dp.toPx()
            )
            paint.textAlign = android.graphics.Paint.Align.RIGHT
            drawContext.canvas.nativeCanvas.drawText(
                "$pct%",
                leftPad - 6.dp.toPx(),
                y + 3.5.dp.toPx(),
                paint
            )
        }

        val count = labels.size
        val slotW = chartW / count
        val barW = (slotW * 0.56f).coerceAtMost(38.dp.toPx())

        labels.forEachIndexed { idx, label ->
            val rate = rates.getOrElse(idx) { 0f }.coerceIn(0f, 100f)
            val barH = chartH * (rate / 100f)
            val left = leftPad + idx * slotW + (slotW - barW) / 2f
            val top = topPad + chartH - barH

            if (barH > 0f) {
                drawRoundRect(
                    color = barColor.copy(alpha = 0.78f),
                    topLeft = Offset(left, top),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
            }

            paint.textAlign = android.graphics.Paint.Align.CENTER
            drawContext.canvas.nativeCanvas.drawText(
                label,
                left + barW / 2f,
                topPad + chartH + 17.dp.toPx(),
                paint
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IsoDateField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    testTag: String = "date_field"
) {
    var showPicker by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            placeholder = { Text("YYYY-MM-DD") },
            trailingIcon = {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable { showPicker = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarMonth,
                        contentDescription = "Pick $label"
                    )
                }
            },
            supportingText = supportingText?.let { msg -> { Text(msg) } },
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showPicker = true }
                .testTag(testTag)
        )
    }

    if (showPicker) {
        val initialMillis = remember(value) {
            val cal = DateUtils.parseIso(value)
            if (cal != null) {
                val utcFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                utcFmt.parse(value)?.time
            } else {
                System.currentTimeMillis()
            }
        }
        val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val millis = state.selectedDateMillis
                    if (millis != null) {
                        val utcFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                            timeZone = TimeZone.getTimeZone("UTC")
                        }
                        onValueChange(utcFmt.format(Date(millis)))
                    }
                    showPicker = false
                }) {
                    Text("Select")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = state)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermDropdownField(
    selectedTerm: String,
    onTermSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = listOf("First Term", "Second Term", "Third Term")
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selectedTerm,
            onValueChange = {},
            readOnly = true,
            label = { Text("Term") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { term ->
                DropdownMenuItem(
                    text = { Text(term) },
                    onClick = {
                        onTermSelected(term)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun SetupTermModal(
    onDismissBlocked: Boolean = true,
    initialConfig: TermConfig?,
    onSave: (TermConfig) -> Unit
) {
    var schoolName by remember { mutableStateOf(initialConfig?.schoolName ?: "") }
    var teacherName by remember { mutableStateOf(initialConfig?.teacherName ?: "") }
    var className by remember { mutableStateOf(initialConfig?.className ?: "") }
    var firstMonday by remember { mutableStateOf(initialConfig?.firstMonday ?: "") }
    var term by remember { mutableStateOf(initialConfig?.term ?: "First Term") }
    var numWeeks by remember { mutableStateOf((initialConfig?.numWeeks ?: 12).toString()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!onDismissBlocked) Unit },
        title = {
            Text(
                text = "Welcome! Set Up Your Class",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Enter your school, class, and term details to start taking attendance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = schoolName,
                    onValueChange = { schoolName = it; errorMsg = null },
                    label = { Text("School Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("setup_school_input")
                )
                OutlinedTextField(
                    value = teacherName,
                    onValueChange = { teacherName = it; errorMsg = null },
                    label = { Text("Teacher Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("setup_teacher_input")
                )
                OutlinedTextField(
                    value = className,
                    onValueChange = { className = it; errorMsg = null },
                    label = { Text("Class") },
                    placeholder = { Text("e.g. Primary 4A") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("setup_class_input")
                )
                IsoDateField(
                    label = "First Monday of Term",
                    value = firstMonday,
                    onValueChange = { firstMonday = it; errorMsg = null },
                    supportingText = "Must be a Monday",
                    testTag = "setup_first_monday_input"
                )
                TermDropdownField(
                    selectedTerm = term,
                    onTermSelected = { term = it }
                )
                OutlinedTextField(
                    value = numWeeks,
                    onValueChange = { numWeeks = it.filter { ch -> ch.isDigit() }; errorMsg = null },
                    label = { Text("Number of Weeks (10–15)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("setup_weeks_input")
                )
                errorMsg?.let { msg ->
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (schoolName.isBlank() || teacherName.isBlank() || className.isBlank()) {
                        errorMsg = "Please fill in school, teacher, and class name."
                        return@Button
                    }
                    val termErr = DateUtils.validateTermConfig(firstMonday, numWeeks)
                    if (termErr != null) {
                        errorMsg = termErr
                        return@Button
                    }
                    onSave(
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
                modifier = Modifier.testTag("setup_save_button")
            ) {
                Text("Get Started")
            }
        }
    )
}

@Composable
fun SandboxModeDialog(
    mode: AttendanceMode,
    overlaySize: Int,
    onDismiss: () -> Unit,
    onEnterSandbox: () -> Unit,
    onMergeToLive: () -> Unit,
    onDiscardSandbox: () -> Unit
) {
    var confirmMerge by remember { mutableStateOf(false) }

    if (confirmMerge) {
        AlertDialog(
            onDismissRequest = { confirmMerge = false },
            title = { Text("Merge into live") },
            text = {
                Text(
                    "Merge $overlaySize sandbox session${if (overlaySize == 1) "" else "s"} into live attendance? Existing live entries for the same date/session will be overwritten."
                )
            },
            confirmButton = {
                Button(onClick = {
                    confirmMerge = false
                    onMergeToLive()
                    onDismiss()
                }) {
                    Text("Merge")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmMerge = false }) {
                    Text("Cancel")
                }
            }
        )
        return
    }

    if (mode == AttendanceMode.LIVE) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Sandbox Mode") },
            text = {
                Text("Enter Sandbox mode to simulate future attendance. Live records will not be changed while sandbox is active.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onEnterSandbox()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("enter_sandbox_button")
                ) {
                    Text("Enter Sandbox")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Exit Sandbox") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("You have $overlaySize simulated session${if (overlaySize == 1) "" else "s"} in sandbox. What would you like to do?")
                    Button(
                        onClick = {
                            if (overlaySize == 0) {
                                onDiscardSandbox()
                                onDismiss()
                            } else {
                                confirmMerge = true
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("sandbox_merge_button")
                    ) {
                        Text("Merge into live")
                    }
                    OutlinedButton(
                        onClick = {
                            onDiscardSandbox()
                            onDismiss()
                        },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("sandbox_discard_button")
                    ) {
                        Text("Discard and exit")
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Stay in sandbox")
                    }
                }
            },
            confirmButton = {}
        )
    }
}

@Composable
fun ConfirmActionDialog(
    title: String,
    message: String,
    confirmLabel: String = "Confirm",
    isDanger: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = if (isDanger) {
            {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            }
        } else null,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = if (isDanger) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                }
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
