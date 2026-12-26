package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AttendanceRecord
import com.example.data.model.CsvStudentPreview
import com.example.data.model.Student
import com.example.data.model.StudentStats
import com.example.data.model.StudentWithStats
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.IsoDateField
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.viewmodel.AppUiState
import com.example.ui.viewmodel.AttendanceViewModel
import com.example.util.CsvUtils
import com.example.util.DateUtils
import com.example.util.ExportHelper
import java.util.Locale

private fun computeStudentStatsList(
    students: List<Student>,
    attendance: List<AttendanceRecord>
): List<StudentWithStats> {
    return students.map { s ->
        var present = 0
        var absent = 0
        var total = 0
        attendance.forEach { rec ->
            if (s.joinedDate.isNotBlank() && rec.date.isNotBlank() && rec.date < s.joinedDate) return@forEach
            val st = rec.records[s.id] ?: return@forEach
            total++
            if (st == "present" || st == "P") present++
            else if (st == "absent" || st == "A") absent++
        }
        val rate = if (total > 0) (present * 100.0) / total else 0.0
        StudentWithStats(s, StudentStats(present, absent, total, rate))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudentsScreen(
    uiState: AppUiState,
    viewModel: AttendanceViewModel
) {
    val context = LocalContext.current
    val semantic = LocalSemanticColors.current

    var query by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("all") }
    var genderFilter by remember { mutableStateOf("all") }
    var rateFilter by remember { mutableStateOf("all") }
    var sortBy by remember { mutableStateOf("name") }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    var showAddEditDialog by remember { mutableStateOf(false) }
    var editingStudent by remember { mutableStateOf<Student?>(null) }
    var detailStudentId by remember { mutableStateOf<Long?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var csvPreviewList by remember { mutableStateOf<List<CsvStudentPreview>>(emptyList()) }

    var pendingConfirm by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    var pendingDangerConfirm by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    var showExportChoiceDialog by remember { mutableStateOf(false) }
    var pendingExportPayload by remember { mutableStateOf<Pair<String, String>?>(null) } // content to mime

    val csvImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = ExportHelper.readTextFromUri(context, uri)
        if (text == null) {
            viewModel.emitMessage("Could not read CSV file")
            return@rememberLauncherForActivityResult
        }
        val (parsed, error) = CsvUtils.parseStudentsCsv(text, uiState.students)
        if (error != null) {
            viewModel.emitMessage(error)
        } else {
            csvPreviewList = parsed
        }
    }

    val exportSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val payload = pendingExportPayload
        pendingExportPayload = null
        if (uri != null && payload != null) {
            val ok = ExportHelper.writeTextToUri(context, uri, payload.first)
            viewModel.emitMessage(if (ok) "Exported selected students" else "Failed to export file")
        }
    }

    val rankedAll = remember(uiState.students, uiState.attendance) {
        computeStudentStatsList(uiState.students, uiState.attendance)
    }

    val filtered = remember(rankedAll, query, statusFilter, genderFilter, rateFilter, sortBy) {
        val q = query.trim().lowercase()
        var list = rankedAll
        if (q.isNotBlank()) {
            list = list.filter {
                it.student.name.lowercase().contains(q) ||
                    it.student.admissionNo.lowercase().contains(q)
            }
        }
        list = when (statusFilter) {
            "active" -> list.filter { !it.student.archived }
            "archived" -> list.filter { it.student.archived }
            else -> list
        }
        if (genderFilter != "all") {
            list = list.filter { DateUtils.normalizeGender(it.student.gender) == genderFilter }
        }
        list = when (rateFilter) {
            "at-risk" -> list.filter { it.stats.rate < 60.0 }
            "perfect" -> list.filter { it.stats.rate == 100.0 && it.stats.total > 0 }
            else -> list
        }
        when (sortBy) {
            "rate" -> list.sortedBy { it.stats.rate }
            "absences" -> list.sortedByDescending { it.stats.absent }
            "gender" -> list.sortedWith(
                compareBy<StudentWithStats> { DateUtils.genderSortRank(it.student.gender) }
                    .thenBy { it.student.name }
            )
            else -> list.sortedBy { it.student.name }
        }
    }

    val archivedCount = uiState.students.count { it.archived }
    val boysCount = uiState.students.count { !it.archived && DateUtils.normalizeGender(it.gender) == "male" }
    val girlsCount = uiState.students.count { !it.archived && DateUtils.normalizeGender(it.gender) == "female" }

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
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Class Roll", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = buildString {
                                append("${uiState.students.size} students · $boysCount boys · $girlsCount girls")
                                if (archivedCount > 0) append(" · $archivedCount archived")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            csvPreviewList = emptyList()
                            showImportDialog = true
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("import_students_csv_button")
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import CSV")
                    }
                    Button(
                        onClick = {
                            editingStudent = null
                            showAddEditDialog = true
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("add_student_button")
                    ) {
                        Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Student")
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search students by name or admission no.") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("students_search_input")
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("all" to "All Status", "active" to "Active", "archived" to "Archived").forEach { (k, lbl) ->
                            FilterChip(
                                selected = statusFilter == k,
                                onClick = { statusFilter = k },
                                label = { Text(lbl) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("all" to "All Genders", "male" to "Male", "female" to "Female").forEach { (k, lbl) ->
                            FilterChip(
                                selected = genderFilter == k,
                                onClick = { genderFilter = k },
                                label = { Text(lbl) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                        listOf("all" to "All Rates", "at-risk" to "At Risk (<60%)", "perfect" to "Perfect (100%)").forEach { (k, lbl) ->
                            FilterChip(
                                selected = rateFilter == k,
                                onClick = { rateFilter = k },
                                label = { Text(lbl) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "name" to "A–Z",
                            "gender" to "Gender (M then F)",
                            "rate" to "Lowest attendance",
                            "absences" to "Most absences"
                        ).forEach { (k, lbl) ->
                            FilterChip(
                                selected = sortBy == k,
                                onClick = { sortBy = k },
                                label = { Text(lbl) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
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
                                imageVector = Icons.Rounded.Groups,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("No students found", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Try adjusting filters or search, or add new students",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                if (sortBy == "gender") {
                    val groups = listOf("male" to "Males", "female" to "Females", "other" to "Other")
                    groups.forEach { (gKey, gLabel) ->
                        val groupItems = filtered.filter { DateUtils.normalizeGender(it.student.gender) == gKey }
                        if (groupItems.isNotEmpty()) {
                            item(key = "header_$gKey") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = gLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = CircleShape
                                    ) {
                                        Text(
                                            text = groupItems.size.toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            items(groupItems, key = { it.student.id }) { item ->
                                StudentListCard(
                                    item = item,
                                    selected = selectedIds.contains(item.student.id),
                                    onToggleSelect = {
                                        val id = item.student.id
                                        selectedIds = if (selectedIds.contains(id)) selectedIds - id else selectedIds + id
                                    },
                                    onViewClick = { detailStudentId = item.student.id }
                                )
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.student.id }) { item ->
                        StudentListCard(
                            item = item,
                            selected = selectedIds.contains(item.student.id),
                            onToggleSelect = {
                                val id = item.student.id
                                selectedIds = if (selectedIds.contains(id)) selectedIds - id else selectedIds + id
                            },
                            onViewClick = { detailStudentId = item.student.id }
                        )
                    }
                }
            }
        }

        if (selectedIds.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(
                        text = "${selectedIds.size} selected",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(onClick = {
                            val ids = selectedIds.toList()
                            pendingConfirm = Triple(
                                "Archive students",
                                "Archive ${ids.size} student${if (ids.size == 1) "" else "s"}?",
                                {
                                    viewModel.archiveStudents(ids)
                                    selectedIds = emptySet()
                                }
                            )
                        }) { Text("Archive") }

                        OutlinedButton(onClick = {
                            val ids = selectedIds.toList()
                            pendingConfirm = Triple(
                                "Restore students",
                                "Restore ${ids.size} student${if (ids.size == 1) "" else "s"}? Missed sessions will be marked absent (skipping weekends and holidays).",
                                {
                                    viewModel.restoreStudents(ids)
                                    selectedIds = emptySet()
                                }
                            )
                        }) { Text("Restore") }

                        OutlinedButton(onClick = { showExportChoiceDialog = true }) {
                            Text("Export")
                        }

                        Button(
                            onClick = {
                                val ids = selectedIds.toList()
                                pendingDangerConfirm = Triple(
                                    "Delete students",
                                    "Delete ${ids.size} student${if (ids.size == 1) "" else "s"} permanently?\n\nThis removes them AND all their attendance records. Cannot be undone.",
                                    {
                                        viewModel.deleteStudents(ids)
                                        selectedIds = emptySet()
                                    }
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = semantic.absent)
                        ) { Text("Delete") }

                        TextButton(onClick = { selectedIds = emptySet() }) {
                            Text("Cancel")
                        }
                    }
                }
            }
        }
    }

    if (showAddEditDialog) {
        AddEditStudentDialog(
            editingStudent = editingStudent,
            onDismiss = { showAddEditDialog = false },
            onSave = { name, gender, adm, joined ->
                viewModel.addOrUpdateStudent(editingStudent, name, gender, adm, joined)
                showAddEditDialog = false
            }
        )
    }

    val detailItem = detailStudentId?.let { id -> rankedAll.find { it.student.id == id } }
    if (detailItem != null) {
        StudentDetailDialog(
            item = detailItem,
            onDismiss = { detailStudentId = null },
            onEdit = {
                editingStudent = detailItem.student
                detailStudentId = null
                showAddEditDialog = true
            },
            onArchive = {
                val s = detailItem.student
                pendingConfirm = Triple(
                    "Archive student",
                    "Archive \"${s.name}\"? They stay on your roll but are hidden from the register.",
                    {
                        viewModel.archiveStudents(listOf(s.id))
                        detailStudentId = null
                    }
                )
            },
            onRestore = {
                val s = detailItem.student
                pendingConfirm = Triple(
                    "Restore student",
                    "Restore \"${s.name}\"? Missed sessions will be marked absent (skipping weekends and holidays).",
                    {
                        viewModel.restoreStudents(listOf(s.id))
                        detailStudentId = null
                    }
                )
            },
            onDelete = {
                val s = detailItem.student
                pendingDangerConfirm = Triple(
                    "Delete student",
                    "Delete \"${s.name}\" permanently?\n\nThis removes the student AND all their attendance records. Cannot be undone.",
                    {
                        viewModel.deleteStudents(listOf(s.id))
                        detailStudentId = null
                    }
                )
            }
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Students from CSV") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Headers: name,gender,admissionNo (optional: joinedDate). Gender: M or F.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "name,gender,admissionNo,joinedDate\nAbass Umar,M,GSI/22/1201,2024-09-09\nAdeyemi Comfort,F,,",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    OutlinedButton(
                        onClick = { csvImportLauncher.launch(arrayOf("text/*", "text/csv", "application/csv")) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Choose CSV File")
                    }
                    if (csvPreviewList.isNotEmpty()) {
                        Text(
                            text = "${csvPreviewList.size} new students ready to import:",
                            style = MaterialTheme.typography.titleSmall
                        )
                        csvPreviewList.take(8).forEachIndexed { idx, p ->
                            Text(
                                text = "${idx + 1}. ${p.name} (${if (p.gender == "F") "Female" else "Male"}) ${if (p.admissionNo.isNotBlank()) "· ${p.admissionNo}" else ""}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (csvPreviewList.size > 8) {
                            Text(
                                text = "... and ${csvPreviewList.size - 8} more",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = csvPreviewList.isNotEmpty(),
                    onClick = {
                        viewModel.importStudentsFromCsv(csvPreviewList)
                        showImportDialog = false
                    }
                ) {
                    Text("Import ${csvPreviewList.size} Students")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showExportChoiceDialog) {
        val selectedStudents = uiState.students.filter { selectedIds.contains(it.id) }
        val now = DateUtils.todayIso()
        AlertDialog(
            onDismissRequest = { showExportChoiceDialog = false },
            title = { Text("Export format") },
            text = { Text("Export ${selectedStudents.size} selected student(s) as:") },
            confirmButton = {
                Button(onClick = {
                    val csv = CsvUtils.buildSelectedStudentsCsv(selectedStudents, uiState.attendance)
                    pendingExportPayload = csv to "text/csv"
                    showExportChoiceDialog = false
                    exportSaveLauncher.launch("selected_students_$now.csv")
                }) { Text("CSV") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val json = CsvUtils.buildSelectedStudentsJson(selectedStudents)
                        pendingExportPayload = json to "application/json"
                        showExportChoiceDialog = false
                        exportSaveLauncher.launch("selected_students_$now.json")
                    }) { Text("JSON") }
                    TextButton(onClick = { showExportChoiceDialog = false }) { Text("Cancel") }
                }
            }
        )
    }

    pendingConfirm?.let { (title, msg, action) ->
        ConfirmActionDialog(
            title = title,
            message = msg,
            confirmLabel = title.substringBefore(" "),
            onConfirm = {
                pendingConfirm = null
                action()
            },
            onDismiss = { pendingConfirm = null }
        )
    }

    pendingDangerConfirm?.let { (title, msg, action) ->
        ConfirmActionDialog(
            title = title,
            message = msg,
            confirmLabel = "Delete permanently",
            isDanger = true,
            onConfirm = {
                pendingDangerConfirm = null
                action()
            },
            onDismiss = { pendingDangerConfirm = null }
        )
    }
}

@Composable
private fun StudentListCard(
    item: StudentWithStats,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onViewClick: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val student = item.student
    val stats = item.stats
    val rateColor = when {
        stats.rate < 60.0 -> semantic.absent
        stats.rate < 85.0 -> semantic.warning
        else -> semantic.present
    }
    val isAtRisk = !student.archived && stats.rate < 60.0
    val isPerfect = !student.archived && stats.rate == 100.0 && stats.total > 0

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.surface
        ),
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onViewClick)
            .testTag("student_card_${student.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onToggleSelect() },
                modifier = Modifier.size(48.dp)
            )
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = student.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (student.archived) {
                        StatusPill("Archived", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (isAtRisk) {
                        StatusPill("At risk", semantic.absentSoft, semantic.absent)
                    } else if (isPerfect) {
                        StatusPill("Perfect", semantic.presentSoft, semantic.present)
                    }
                }
                Text(
                    text = "${student.admissionNo.ifBlank { "N/A" }} · ${stats.absent}A",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (stats.rate / 100.0).toFloat().coerceIn(0f, 1f) },
                    color = rateColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = String.format(Locale.US, "%.0f%%", stats.rate),
                style = MaterialTheme.typography.titleMedium,
                color = rateColor,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 6.dp)
            )
        }
    }
}

@Composable
private fun StatusPill(label: String, bg: Color, fg: Color) {
    Surface(color = bg, shape = RoundedCornerShape(999.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun AddEditStudentDialog(
    editingStudent: Student?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(editingStudent?.name ?: "") }
    var gender by remember {
        mutableStateOf(
            if (editingStudent != null && DateUtils.normalizeGender(editingStudent.gender) == "female") "F" else "M"
        )
    }
    var admissionNo by remember { mutableStateOf(editingStudent?.admissionNo ?: "") }
    var joinedDate by remember {
        mutableStateOf(editingStudent?.joinedDate?.ifBlank { DateUtils.todayIso() } ?: DateUtils.todayIso())
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editingStudent == null) "Add New Student" else "Edit Student") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorMsg = null },
                    label = { Text("Full Name *") },
                    placeholder = { Text("Surname Firstname") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("student_name_input")
                )
                Text("Gender *", style = MaterialTheme.typography.labelMedium)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    listOf("M" to "Male", "F" to "Female").forEachIndexed { idx, (code, label) ->
                        SegmentedButton(
                            selected = gender == code,
                            onClick = { gender = code },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = 2)
                        ) { Text(label) }
                    }
                }
                OutlinedTextField(
                    value = admissionNo,
                    onValueChange = { admissionNo = it },
                    label = { Text("Admission No.") },
                    placeholder = { Text("Optional") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("student_admission_input")
                )
                IsoDateField(
                    label = "Date Joined",
                    value = joinedDate,
                    onValueChange = { joinedDate = it },
                    supportingText = "Defaults to today. Clamped to term start if earlier; backfills past sessions as absent (excluding weekends/holidays).",
                    testTag = "student_joined_date_input"
                )
                errorMsg?.let { msg ->
                    Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.trim().length < 3) {
                        errorMsg = "Please enter a full name (minimum 3 characters)"
                        return@Button
                    }
                    onSave(name.trim(), gender, admissionNo.trim(), joinedDate)
                },
                modifier = Modifier.testTag("student_save_button")
            ) {
                Text(if (editingStudent == null) "Add Student" else "Update Student")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudentDetailDialog(
    item: StudentWithStats,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onArchive: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val s = item.student
    val stats = item.stats
    val rateColor = when {
        stats.rate < 60.0 -> semantic.absent
        stats.rate < 85.0 -> semantic.warning
        else -> semantic.present
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.name) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (s.archived) {
                    StatusPill("Archived", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DetailLine("Admission Number", s.admissionNo.ifBlank { "N/A" })
                DetailLine("Gender", if (DateUtils.normalizeGender(s.gender) == "female") "Female" else "Male")
                DetailLine("Date Joined", s.joinedDate.ifBlank { "N/A" })
                if (s.archived) {
                    DetailLine("Date Archived", s.archivedDate.ifBlank { "N/A" })
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Attendance Rate", style = MaterialTheme.typography.labelSmall)
                        Text(
                            String.format(Locale.US, "%.1f%%", stats.rate),
                            style = MaterialTheme.typography.headlineSmall,
                            color = rateColor
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Present", style = MaterialTheme.typography.labelSmall)
                        Text(stats.present.toString(), style = MaterialTheme.typography.titleLarge, color = semantic.present)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Absent", style = MaterialTheme.typography.labelSmall)
                        Text(stats.absent.toString(), style = MaterialTheme.typography.titleLarge, color = semantic.absent)
                    }
                }
                Text(
                    "Total sessions: ${stats.total}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(onClick = onEdit) { Text("Edit") }
                    if (s.archived) {
                        Button(
                            onClick = onRestore,
                            colors = ButtonDefaults.buttonColors(containerColor = semantic.present)
                        ) { Text("Restore") }
                    } else {
                        OutlinedButton(onClick = onArchive) { Text("Archive") }
                    }
                    OutlinedButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.absent)
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Delete")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
