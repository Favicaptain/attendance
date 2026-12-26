package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AttendanceMode
import com.example.data.model.AttendanceRecord
import com.example.data.model.Student
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.SandboxBanner
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.viewmodel.AppUiState
import com.example.ui.viewmodel.AttendanceViewModel
import com.example.util.DateUtils

private fun sortRegisterStudents(list: List<Student>): List<Student> {
    return list.sortedWith(
        compareBy<Student> { DateUtils.genderSortRank(it.gender) }.thenBy { it.name }
    )
}

private fun buildDraftForDateSession(
    students: List<Student>,
    records: List<AttendanceRecord>,
    date: String,
    session: String
): Map<Long, String> {
    val key = "${date}_$session"
    val saved = records.find { it.key == key }?.records.orEmpty()
    val draft = saved.toMutableMap()
    students.filter { !it.archived }.forEach { s ->
        if (s.joinedDate.isNotBlank() && s.joinedDate > date && !draft.containsKey(s.id)) {
            draft[s.id] = "absent"
        }
    }
    return draft
}

private fun findNearestMarkableDate(
    targetIso: String,
    firstMonday: String,
    lastIso: String,
    holidayDates: Set<String>
): String? {
    var iso = targetIso
    if (iso > lastIso) iso = lastIso
    if (iso < firstMonday) iso = firstMonday
    val cal = DateUtils.parseIso(iso) ?: return null
    var guard = 0
    while (guard++ < 400) {
        val ds = DateUtils.toLocalIso(cal)
        if (ds < firstMonday) return null
        if (!DateUtils.isWeekend(ds) && !holidayDates.contains(ds)) return ds
        cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
    }
    return null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RegisterScreen(
    uiState: AppUiState,
    viewModel: AttendanceViewModel,
    onOpenSandboxMenu: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val cfg = uiState.termConfig
    val isSandbox = uiState.attendanceMode == AttendanceMode.SANDBOX
    val todayIso = remember { DateUtils.todayIso() }
    val pendingSession by viewModel.pendingRegisterSession.collectAsStateWithLifecycle()

    val termStartIso = cfg?.firstMonday.orEmpty()
    val termEndIso = remember(cfg?.firstMonday, cfg?.numWeeks) {
        if (cfg != null && cfg.firstMonday.isNotBlank()) {
            DateUtils.calculateTermEndIso(cfg.firstMonday, cfg.numWeeks).orEmpty()
        } else ""
    }
    val termStarted = remember(termStartIso, isSandbox, todayIso) {
        termStartIso.isNotBlank() && (todayIso >= termStartIso || isSandbox)
    }

    val days = remember(termStartIso, termEndIso, isSandbox, todayIso) {
        if (!termStarted || termStartIso.isBlank() || termEndIso.isBlank()) {
            emptyList()
        } else {
            val end = if (isSandbox) termEndIso else minOf(todayIso, termEndIso)
            if (end < termStartIso) emptyList() else DateUtils.generateDaysBetween(termStartIso, end)
        }
    }

    var selectedDate by remember(termStartIso, isSandbox) {
        mutableStateOf(
            if (termStarted && termStartIso.isNotBlank() && termEndIso.isNotBlank()) {
                val target = minOf(todayIso, termEndIso)
                findNearestMarkableDate(target, termStartIso, termEndIso, uiState.holidayDates) ?: target
            } else ""
        )
    }
    var selectedSession by remember { mutableStateOf("AM") }
    var draft by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var query by remember { mutableStateOf("") }
    var lastBulkActionDraft by remember { mutableStateOf<Map<Long, String>?>(null) }

    var showMarkAllPresentConfirm by remember { mutableStateOf(false) }
    var showMarkAllAbsentConfirm by remember { mutableStateOf(false) }
    var showCopyChoiceDialog by remember { mutableStateOf(false) }

    LaunchedEffect(pendingSession) {
        val pending = viewModel.consumePendingRegisterSession()
        if (pending == "AM" || pending == "PM") {
            selectedSession = pending
            if (selectedDate.isNotBlank()) {
                draft = buildDraftForDateSession(uiState.students, uiState.attendance, selectedDate, selectedSession)
                lastBulkActionDraft = null
            }
        }
    }

    LaunchedEffect(selectedDate, selectedSession, uiState.attendance, uiState.students) {
        if (selectedDate.isNotBlank() && (days.isEmpty() || !days.contains(selectedDate))) {
            val target = minOf(todayIso, termEndIso)
            selectedDate = findNearestMarkableDate(target, termStartIso, termEndIso, uiState.holidayDates) ?: target
        }
        if (selectedDate.isNotBlank()) {
            draft = buildDraftForDateSession(uiState.students, uiState.attendance, selectedDate, selectedSession)
        }
    }

    if (!termStarted || cfg == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.EventBusy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text("Term hasn't started yet", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(6.dp))
                val msg = if (termStartIso.isNotBlank()) {
                    "Term begins on ${DateUtils.formatLongDate(termStartIso)}."
                } else {
                    "Please configure the term from the Profile page."
                }
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    val dayListState = rememberLazyListState()
    LaunchedEffect(days.size, selectedDate) {
        val idx = days.indexOf(selectedDate)
        if (idx >= 0) {
            dayListState.animateScrollToItem(idx)
        }
    }

    val isWeekend = DateUtils.isWeekend(selectedDate)
    val isHoliday = uiState.holidayDates.contains(selectedDate)
    val isWithinTerm = selectedDate in termStartIso..termEndIso
    val canMark = !isWeekend && !isHoliday && isWithinTerm

    val displayedStudents = remember(uiState.students) {
        sortRegisterStudents(uiState.activeStudents)
    }
    val applicableStudents = remember(displayedStudents, selectedDate) {
        displayedStudents.filter { s -> s.joinedDate.isBlank() || s.joinedDate <= selectedDate }
    }

    val savedRecord = uiState.attendance.find { it.key == "${selectedDate}_$selectedSession" }
    val savedMap = savedRecord?.records.orEmpty()
    val hasSaved = savedMap.isNotEmpty()
    val isDirty = draft != savedMap

    val markedApplicable = applicableStudents.count { s ->
        val v = draft[s.id]
        v == "present" || v == "absent"
    }
    val remaining = (applicableStudents.size - markedApplicable).coerceAtLeast(0)
    val markedShown = displayedStudents.count { s ->
        val v = draft[s.id]
        v == "present" || v == "absent"
    }
    val presentCount = displayedStudents.count { draft[it.id] == "present" }
    val absentCount = displayedStudents.count { draft[it.id] == "absent" }

    val filteredStudents = remember(displayedStudents, query) {
        val q = query.trim().lowercase()
        if (q.isBlank()) displayedStudents
        else displayedStudents.filter {
            it.name.lowercase().contains(q) || it.admissionNo.lowercase().contains(q)
        }
    }

    val amRecordsForDay = uiState.attendance.find { it.key == "${selectedDate}_AM" }?.records.orEmpty()
    val showCopyFromAm = selectedSession == "PM" && amRecordsForDay.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 960.dp)
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isSandbox) {
                item {
                    SandboxBanner(
                        overlaySize = uiState.sandboxOverlaySize,
                        onManageClick = onOpenSandboxMenu
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Take Register", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "${cfg.className} · ${DateUtils.formatLongDate(selectedDate)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SingleChoiceSegmentedButtonRow {
                        listOf("AM", "PM").forEachIndexed { index, session ->
                            SegmentedButton(
                                selected = selectedSession == session,
                                onClick = {
                                    selectedSession = session
                                    lastBulkActionDraft = null
                                    draft = buildDraftForDateSession(
                                        uiState.students,
                                        uiState.attendance,
                                        selectedDate,
                                        session
                                    )
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                                modifier = Modifier.testTag("session_toggle_${session.lowercase()}")
                            ) {
                                Text(session)
                            }
                        }
                    }
                }
            }

            item {
                LazyRow(
                    state = dayListState,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(days, key = { it }) { d ->
                        val active = d == selectedDate
                        val hasAm = uiState.attendance.any { it.key == "${d}_AM" && it.records.isNotEmpty() }
                        val hasPm = uiState.attendance.any { it.key == "${d}_PM" && it.records.isNotEmpty() }
                        val dWeekend = DateUtils.isWeekend(d)
                        val dHoliday = uiState.holidayDates.contains(d)
                        val dFuture = d > todayIso && !isSandbox
                        val isDisabled = dWeekend || dHoliday || dFuture

                        DayStripChip(
                            dateIso = d,
                            active = active,
                            disabled = isDisabled,
                            isHoliday = dHoliday,
                            isWeekend = dWeekend,
                            hasAm = hasAm,
                            hasPm = hasPm,
                            onClick = {
                                selectedDate = d
                                lastBulkActionDraft = null
                                draft = buildDraftForDateSession(
                                    uiState.students,
                                    uiState.attendance,
                                    d,
                                    selectedSession
                                )
                            }
                        )
                    }
                }
            }

            if (canMark && applicableStudents.isNotEmpty()) {
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (showCopyFromAm) {
                            OutlinedButton(
                                onClick = {
                                    val alreadyMarked = draft.values.count { it == "present" || it == "absent" }
                                    if (alreadyMarked > 0) {
                                        showCopyChoiceDialog = true
                                    } else {
                                        val next = draft.toMutableMap()
                                        amRecordsForDay.forEach { (sid, st) ->
                                            if (st == "present" || st == "absent") next[sid] = st
                                        }
                                        draft = next
                                        lastBulkActionDraft = null
                                        viewModel.emitMessage("Copied morning attendance to PM")
                                    }
                                },
                                modifier = Modifier.testTag("copy_from_am_button")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy from AM")
                            }
                        }
                        Button(
                            onClick = { showMarkAllPresentConfirm = true },
                            colors = ButtonDefaults.buttonColors(containerColor = semantic.present),
                            modifier = Modifier.testTag("mark_all_present_button")
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("All present")
                        }
                        Button(
                            onClick = { showMarkAllAbsentConfirm = true },
                            colors = ButtonDefaults.buttonColors(containerColor = semantic.absent),
                            modifier = Modifier.testTag("mark_all_absent_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("All absent")
                        }
                        if (lastBulkActionDraft != null) {
                            Button(
                                onClick = {
                                    lastBulkActionDraft?.let { draft = it }
                                    lastBulkActionDraft = null
                                    viewModel.emitMessage("Bulk action undone")
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = semantic.warning),
                                modifier = Modifier.testTag("undo_bulk_button")
                            ) {
                                Icon(Icons.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Undo")
                            }
                        }
                    }
                }
            }

            if (!canMark) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = when {
                                    !isWithinTerm -> "Outside term dates — No attendance required"
                                    isHoliday -> "School holiday — No attendance required"
                                    else -> "Weekend — No attendance required"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            } else if (displayedStudents.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No students on the roll. Add students from the Students tab.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search name or admission no.") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("register_search_input")
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$markedShown/${displayedStudents.size} MARKED",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        when {
                            hasSaved && !isDirty -> Text(
                                text = "Saved",
                                style = MaterialTheme.typography.labelLarge,
                                color = semantic.present
                            )
                            isDirty -> Text(
                                text = "Unsaved changes",
                                style = MaterialTheme.typography.labelLarge,
                                color = semantic.warning
                            )
                        }
                    }
                }

                if (filteredStudents.isEmpty()) {
                    item {
                        Text(
                            text = "No students found matching your search.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }
                } else {
                    items(filteredStudents, key = { it.id }) { student ->
                        val status = draft[student.id].orEmpty()
                        val isPreJoin = student.joinedDate.isNotBlank() && student.joinedDate > selectedDate
                        RegisterStudentCard(
                            student = student,
                            status = status,
                            isPreJoin = isPreJoin,
                            onToggleStatus = { target ->
                                val next = draft.toMutableMap()
                                if (next[student.id] == target) next.remove(student.id)
                                else next[student.id] = target
                                draft = next
                                lastBulkActionDraft = null
                            }
                        )
                    }
                }
            }
        }

        if (canMark && displayedStudents.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = presentCount.toString(),
                                style = MaterialTheme.typography.titleLarge,
                                color = semantic.present
                            )
                            Text("Present", style = MaterialTheme.typography.labelSmall)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = absentCount.toString(),
                                style = MaterialTheme.typography.titleLarge,
                                color = semantic.absent
                            )
                            Text("Absent", style = MaterialTheme.typography.labelSmall)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = remaining.toString(),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text("Unmarked", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    Button(
                        onClick = {
                            if (remaining > 0) {
                                viewModel.emitMessage("$remaining student${if (remaining == 1) "" else "s"} still unmarked")
                                return@Button
                            }
                            val cleanRecords = mutableMapOf<Long, String>()
                            displayedStudents.forEach { s ->
                                val v = draft[s.id]
                                if (v == "present" || v == "absent") cleanRecords[s.id] = v
                            }
                            viewModel.saveAttendanceSession(selectedDate, selectedSession, cleanRecords)
                            lastBulkActionDraft = null
                        },
                        enabled = remaining == 0,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("save_register_button")
                    ) {
                        Text(
                            text = when {
                                remaining > 0 -> "$remaining unmarked"
                                hasSaved && !isDirty -> "Register saved"
                                else -> "Save register"
                            }
                        )
                    }
                }
            }
        }
    }

    if (showMarkAllPresentConfirm) {
        ConfirmActionDialog(
            title = "Mark all present",
            message = "Mark all unmarked students as PRESENT (${applicableStudents.size} total)?",
            confirmLabel = "Mark all present",
            onConfirm = {
                lastBulkActionDraft = draft
                val next = draft.toMutableMap()
                applicableStudents.forEach { s ->
                    if (!next.containsKey(s.id)) next[s.id] = "present"
                }
                draft = next
                showMarkAllPresentConfirm = false
                viewModel.emitMessage("All unmarked students set to present")
            },
            onDismiss = { showMarkAllPresentConfirm = false }
        )
    }

    if (showMarkAllAbsentConfirm) {
        ConfirmActionDialog(
            title = "Mark all absent",
            message = "Mark all unmarked students as ABSENT (${applicableStudents.size} total)?",
            confirmLabel = "Mark all absent",
            isDanger = true,
            onConfirm = {
                lastBulkActionDraft = draft
                val next = draft.toMutableMap()
                applicableStudents.forEach { s ->
                    if (!next.containsKey(s.id)) next[s.id] = "absent"
                }
                draft = next
                showMarkAllAbsentConfirm = false
                viewModel.emitMessage("All unmarked students set to absent")
            },
            onDismiss = { showMarkAllAbsentConfirm = false }
        )
    }

    if (showCopyChoiceDialog) {
        val alreadyMarked = draft.values.count { it == "present" || it == "absent" }
        AlertDialog(
            onDismissRequest = { showCopyChoiceDialog = false },
            title = { Text("Copy from morning") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "This afternoon already has $alreadyMarked marked student${if (alreadyMarked == 1) "" else "s"}. How should we copy the morning register?"
                    )
                    Button(
                        onClick = {
                            val next = draft.toMutableMap()
                            var applied = 0
                            amRecordsForDay.forEach { (sid, st) ->
                                if ((st == "present" || st == "absent") && next[sid] != "present" && next[sid] != "absent") {
                                    next[sid] = st
                                    applied++
                                }
                            }
                            draft = next
                            lastBulkActionDraft = null
                            showCopyChoiceDialog = false
                            viewModel.emitMessage("Copied $applied student${if (applied == 1) "" else "s"} from morning session")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Fill only unmarked")
                    }
                    OutlinedButton(
                        onClick = {
                            val next = draft.toMutableMap()
                            var applied = 0
                            amRecordsForDay.forEach { (sid, st) ->
                                if (st == "present" || st == "absent") {
                                    next[sid] = st
                                    applied++
                                }
                            }
                            draft = next
                            lastBulkActionDraft = null
                            showCopyChoiceDialog = false
                            viewModel.emitMessage("Copied $applied student${if (applied == 1) "" else "s"} from morning session")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Overwrite all with AM")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showCopyChoiceDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun DayStripChip(
    dateIso: String,
    active: Boolean,
    disabled: Boolean,
    isHoliday: Boolean,
    isWeekend: Boolean,
    hasAm: Boolean,
    hasPm: Boolean,
    onClick: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val bgColor = when {
        active -> MaterialTheme.colorScheme.primary
        disabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        else -> MaterialTheme.colorScheme.surface
    }
    val contentColor = when {
        active -> MaterialTheme.colorScheme.onPrimary
        disabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .width(62.dp)
            .heightIn(min = 74.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !disabled, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = DateUtils.dayNameShort(dateIso),
                style = MaterialTheme.typography.labelSmall,
                color = contentColor
            )
            Text(
                text = DateUtils.dayOfMonth(dateIso).toString(),
                style = MaterialTheme.typography.titleMedium,
                color = contentColor
            )
            if (isHoliday || isWeekend) {
                Text(
                    text = if (isHoliday) "H" else "W",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isHoliday) semantic.warning else MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                if (hasAm) (if (active) Color.White else semantic.present)
                                else contentColor.copy(alpha = 0.25f)
                            )
                    )
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                if (hasPm) (if (active) Color.White else semantic.present)
                                else contentColor.copy(alpha = 0.25f)
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun RegisterStudentCard(
    student: Student,
    status: String,
    isPreJoin: Boolean,
    onToggleStatus: (String) -> Unit
) {
    val semantic = LocalSemanticColors.current
    val isPresent = status == "present"
    val isAbsent = status == "absent"

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = DateUtils.getInitials(student.name),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = student.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(student.admissionNo.ifBlank { "N/A" })
                            if (isPreJoin) append(" · Joined ${student.joinedDate} · auto-absent")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isPreJoin) semantic.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = { onToggleStatus("present") },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isPresent) semantic.present else MaterialTheme.colorScheme.surfaceVariant,
                    border = if (isPresent) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("present_btn_${student.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Mark present",
                            tint = if (isPresent) Color.White else semantic.present,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Present",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isPresent) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Surface(
                    onClick = { onToggleStatus("absent") },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isAbsent) semantic.absent else MaterialTheme.colorScheme.surfaceVariant,
                    border = if (isAbsent) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("absent_btn_${student.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Mark absent",
                            tint = if (isAbsent) Color.White else semantic.absent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Absent",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isAbsent) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
