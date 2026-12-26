package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AttendanceMode
import com.example.data.model.AttendanceStatus
import com.example.data.model.DailyMatrixCell
import com.example.data.model.Student
import com.example.data.model.StudentStats
import com.example.data.model.WeeklyReportData
import com.example.ui.components.IsoDateField
import com.example.ui.components.SandboxBanner
import com.example.ui.components.WeeklyAttendanceBarChart
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.viewmodel.AppUiState
import com.example.ui.viewmodel.AttendanceViewModel
import com.example.util.AttendanceCsvParseResult
import com.example.util.CsvUtils
import com.example.util.DateUtils
import com.example.util.ExportHelper
import java.util.Locale

private data class TermStudentRanking(
    val id: Long,
    val name: String,
    val gender: String,
    val joinedDate: String,
    val present: Int,
    val absent: Int,
    val total: Int,
    val rate: Double
)

private enum class ImportFlowStage {
    NONE,
    UNKNOWN_STUDENTS,
    CONFLICTS
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportsScreen(
    uiState: AppUiState,
    viewModel: AttendanceViewModel,
    onOpenSandboxMenu: () -> Unit
) {
    val context = LocalContext.current
    val semantic = LocalSemanticColors.current
    val cfg = uiState.termConfig
    val isSandbox = uiState.attendanceMode == AttendanceMode.SANDBOX

    if (cfg == null || cfg.firstMonday.isBlank()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No data available", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Please configure your class settings first",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    val termEndIso = remember(cfg.firstMonday, cfg.numWeeks) {
        DateUtils.calculateTermEndIso(cfg.firstMonday, cfg.numWeeks) ?: cfg.firstMonday
    }

    var viewMode by remember { mutableStateOf("termly") }
    var selectedWeek by remember { mutableIntStateOf(1) }
    var dailyDate by remember { mutableStateOf(DateUtils.todayIso()) }
    var startDate by remember(cfg.firstMonday) { mutableStateOf(cfg.firstMonday) }
    var endDate by remember(termEndIso) { mutableStateOf(termEndIso) }
    var termlySort by remember { mutableStateOf("rate") }
    var weeklySort by remember { mutableStateOf("rate") }
    var dailySort by remember { mutableStateOf("name") }

    var showShareDialog by remember { mutableStateOf(false) }
    var pendingSavePayload by remember { mutableStateOf<Pair<String, String>?>(null) } // content to filename

    // Attendance CSV import wizard state
    var pendingImportResult by remember { mutableStateOf<AttendanceCsvParseResult?>(null) }
    var importStage by remember { mutableStateOf(ImportFlowStage.NONE) }
    var importCreateUnknown by remember { mutableStateOf(false) }

    val activeStudents = uiState.activeStudents
    val holidaySet = uiState.holidayDates

    val weekData = remember(uiState.attendance, cfg, uiState.students, holidaySet) {
        CsvUtils.calculateWeeklyReportList(uiState.attendance, cfg, uiState.students, holidaySet)
    }

    // Compute termly stats within date range
    val filteredTermAttendance = remember(uiState.attendance, startDate, endDate, viewMode) {
        if (viewMode == "termly" && startDate.isNotBlank() && endDate.isNotBlank()) {
            uiState.attendance.filter { it.date >= startDate && it.date <= endDate }
        } else {
            uiState.attendance
        }
    }

    val termStatsResult = remember(activeStudents, filteredTermAttendance, startDate, endDate, holidaySet, viewMode) {
        val presentMap = mutableMapOf<Long, Int>()
        val absentMap = mutableMapOf<Long, Int>()
        val totalMap = mutableMapOf<Long, Int>()
        activeStudents.forEach {
            presentMap[it.id] = 0
            absentMap[it.id] = 0
            totalMap[it.id] = 0
        }

        var termPresent = 0
        var termTotal = 0

        filteredTermAttendance.forEach { rec ->
            rec.records.forEach { (sid, status) ->
                if (!totalMap.containsKey(sid)) return@forEach
                totalMap[sid] = (totalMap[sid] ?: 0) + 1
                termTotal++
                if (status == "present") {
                    presentMap[sid] = (presentMap[sid] ?: 0) + 1
                    termPresent++
                } else if (status == "absent") {
                    absentMap[sid] = (absentMap[sid] ?: 0) + 1
                }
            }
        }

        if (viewMode == "termly" && startDate.isNotBlank() && endDate.isNotBlank()) {
            val termDays = DateUtils.getWeekdaysInRange(startDate, endDate, holidaySet)
            val markedDatesByStudent = mutableMapOf<Long, MutableSet<String>>()
            filteredTermAttendance.forEach { rec ->
                rec.records.keys.forEach { sid ->
                    markedDatesByStudent.getOrPut(sid) { mutableSetOf() }.add(rec.date)
                }
            }
            activeStudents.forEach { s ->
                if (s.joinedDate.isBlank()) return@forEach
                val marked = markedDatesByStudent[s.id] ?: emptySet()
                val preJoinCount = termDays.count { d -> s.joinedDate > d && !marked.contains(d) }
                if (preJoinCount > 0) {
                    val sessions = preJoinCount * 2
                    absentMap[s.id] = (absentMap[s.id] ?: 0) + sessions
                    totalMap[s.id] = (totalMap[s.id] ?: 0) + sessions
                    termTotal += sessions
                }
            }
        }

        val list = activeStudents.map { s ->
            val p = presentMap[s.id] ?: 0
            val a = absentMap[s.id] ?: 0
            val t = totalMap[s.id] ?: 0
            val rate = if (t > 0) (p * 100.0) / t else 0.0
            TermStudentRanking(s.id, s.name, s.gender, s.joinedDate, p, a, t, rate)
        }
        val overallRate = if (termTotal > 0) (termPresent * 100.0) / termTotal else 0.0
        list to overallRate
    }

    val termRankingsRaw = termStatsResult.first
    val termRate = termStatsResult.second
    val totalSessions = filteredTermAttendance.size
    val totalDays = filteredTermAttendance.map { it.date }.toSet().size

    fun buildExportPayload(format: String): Pair<String, String>? {
        return when (viewMode) {
            "termly" -> CsvUtils.buildTermlyExport(
                format, cfg, uiState.students, uiState.attendance, holidaySet, startDate, endDate
            )
            "weekly" -> {
                val wk = weekData.find { it.weekNumber == selectedWeek } ?: weekData.firstOrNull() ?: return null
                CsvUtils.buildWeeklyExport(format, cfg, wk, uiState.students, weeklySort)
            }
            else -> CsvUtils.buildDailyExport(format, dailyDate, uiState.students, uiState.attendance)
        }
    }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val payload = pendingSavePayload
        pendingSavePayload = null
        if (uri != null && payload != null) {
            val ok = ExportHelper.writeTextToUri(context, uri, payload.first)
            viewModel.emitMessage(if (ok) "Exported ${payload.second}" else "Export failed")
        }
    }

    fun countConflicts(rows: List<com.example.util.ParsedAttendanceRow>, byName: Map<String, Student>): Int {
        val attByKey = uiState.attendance.associateBy { it.key }
        return rows.count { r ->
            val std = byName[r.studentName.lowercase()] ?: return@count false
            attByKey["${r.date}_${r.session}"]?.records?.containsKey(std.id) == true
        }
    }

    val importAttendanceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = ExportHelper.readTextFromUri(context, uri)
        if (text == null) {
            viewModel.emitMessage("Could not read CSV file")
            return@rememberLauncherForActivityResult
        }
        val parsed = CsvUtils.parseAttendanceCsv(text, cfg, uiState.students)
        if (parsed.error != null) {
            viewModel.emitMessage(parsed.error)
            return@rememberLauncherForActivityResult
        }
        pendingImportResult = parsed
        importCreateUnknown = false
        if (parsed.unknownNames.isNotEmpty()) {
            importStage = ImportFlowStage.UNKNOWN_STUDENTS
        } else {
            val byName = uiState.students.associateBy { it.name.lowercase() }
            if (countConflicts(parsed.rows, byName) > 0) {
                importStage = ImportFlowStage.CONFLICTS
            } else {
                viewModel.importAttendanceCsvRows(
                    rows = parsed.rows,
                    createUnknownStudents = false,
                    overwriteConflicts = true,
                    skippedOutOfTerm = parsed.skippedOutOfTerm
                )
                pendingImportResult = null
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 1040.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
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
            Text("Attendance Reports", style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "${cfg.className} · ${cfg.term}${if (isSandbox) " · Sandbox" else ""}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                listOf("termly" to "Termly", "weekly" to "Weekly", "daily" to "Daily").forEachIndexed { idx, (key, label) ->
                    SegmentedButton(
                        selected = viewMode == key,
                        onClick = { viewMode = key },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = 3),
                        modifier = Modifier.testTag("reports_tab_$key")
                    ) {
                        Text(label)
                    }
                }
            }
        }

        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val p = buildExportPayload("csv") ?: return@OutlinedButton
                        pendingSavePayload = p
                        saveDocumentLauncher.launch(p.second)
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("export_csv_button")
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export CSV")
                }
                OutlinedButton(
                    onClick = {
                        val p = buildExportPayload("json") ?: return@OutlinedButton
                        pendingSavePayload = p
                        saveDocumentLauncher.launch(p.second)
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("export_json_button")
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export JSON")
                }
                OutlinedButton(
                    onClick = { showShareDialog = true },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("share_report_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Share")
                }
                OutlinedButton(
                    onClick = {
                        val sortedTerm = when (termlySort) {
                            "name" -> termRankingsRaw.sortedBy { it.name }
                            "gender" -> termRankingsRaw.sortedWith(
                                compareBy<TermStudentRanking> { DateUtils.genderSortRank(it.gender) }.thenBy { it.name }
                            )
                            else -> termRankingsRaw.sortedByDescending { it.rate }
                        }
                        val boysAtt = sortedTerm.filter { DateUtils.normalizeGender(it.gender) == "male" }.sumOf { it.present }
                        val girlsAtt = sortedTerm.filter { DateUtils.normalizeGender(it.gender) == "female" }.sumOf { it.present }
                        val grandAtt = sortedTerm.sumOf { it.present }
                        val defCount = sortedTerm.count { it.total > 0 && it.rate < 60.0 }
                        val wk = weekData.find { it.weekNumber == selectedWeek } ?: weekData.firstOrNull()

                        val amMap = uiState.attendance.find { it.key == "${dailyDate}_AM" }?.records.orEmpty()
                        val pmMap = uiState.attendance.find { it.key == "${dailyDate}_PM" }?.records.orEmpty()
                        fun statusForDaily(s: Student, isAm: Boolean): String {
                            if (s.joinedDate.isNotBlank() && s.joinedDate > dailyDate) return "absent"
                            return (if (isAm) amMap else pmMap)[s.id] ?: "—"
                        }
                        var amP = 0; var amA = 0; var pmP = 0; var pmA = 0
                        activeStudents.forEach { s ->
                            when (statusForDaily(s, true)) { "present" -> amP++; "absent" -> amA++ }
                            when (statusForDaily(s, false)) { "present" -> pmP++; "absent" -> pmA++ }
                        }
                        val dTot = amP + amA + pmP + pmA
                        val dRate = if (dTot > 0) ((amP + pmP) * 100.0) / dTot else 0.0
                        val statsById = termRankingsRaw.associateBy { it.id }
                        val dRows = activeStudents.sortedBy { it.name }.map { s ->
                            val st = statsById[s.id]
                            val rStr = if ((st?.total ?: 0) > 0) String.format(Locale.US, "%.1f%%", st!!.rate) else "—"
                            listOf(s.name, statusForDaily(s, true), statusForDaily(s, false), rStr)
                        }

                        val html = ExportHelper.buildPrintableReportHtml(
                            viewMode = viewMode,
                            config = cfg,
                            isSandbox = isSandbox,
                            termRate = termRate,
                            totalDays = totalDays,
                            totalSessions = totalSessions,
                            defaultersCount = defCount,
                            boysAttended = boysAtt,
                            girlsAttended = girlsAtt,
                            grandTotalAttended = grandAtt,
                            termRankings = sortedTerm.map {
                                Triple(
                                    it.name,
                                    it.present,
                                    if (it.total > 0) String.format(Locale.US, "%.1f%%", it.rate) else "—"
                                )
                            },
                            selectedWeek = wk,
                            dailyDate = dailyDate,
                            dailyAmPresent = amP,
                            dailyAmAbsent = amA,
                            dailyPmPresent = pmP,
                            dailyPmAbsent = pmA,
                            dailyRate = dRate,
                            dailyRows = dRows
                        )
                        ExportHelper.printHtmlReport(context, "Attendance_Report_${viewMode}", html)
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("print_report_button")
                ) {
                    Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Print")
                }
                OutlinedButton(
                    onClick = { importAttendanceLauncher.launch(arrayOf("text/*", "text/csv", "application/csv")) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("import_attendance_button")
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import Attendance")
                }
            }
        }

        when (viewMode) {
            "termly" -> {
                val sorted = when (termlySort) {
                    "name" -> termRankingsRaw.sortedBy { it.name }
                    "gender" -> termRankingsRaw.sortedWith(
                        compareBy<TermStudentRanking> { DateUtils.genderSortRank(it.gender) }.thenBy { it.name }
                    )
                    else -> termRankingsRaw.sortedByDescending { it.rate }
                }
                val defaulters = sorted.filter { it.total > 0 && it.rate < 60.0 }
                val perfect = sorted.filter { it.total > 0 && it.rate == 100.0 }
                val boysAtt = sorted.filter { DateUtils.normalizeGender(it.gender) == "male" }.sumOf { it.present }
                val girlsAtt = sorted.filter { DateUtils.normalizeGender(it.gender) == "female" }.sumOf { it.present }
                val grandAtt = sorted.sumOf { it.present }
                val withRecs = termRankingsRaw.filter { it.total > 0 }
                val classAvg = if (withRecs.isNotEmpty()) withRecs.map { it.rate }.average() else 0.0

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IsoDateField(
                            label = "Start Date",
                            value = startDate,
                            onValueChange = { startDate = it },
                            modifier = Modifier.weight(1f)
                        )
                        IsoDateField(
                            label = "End Date",
                            value = endDate,
                            onValueChange = { endDate = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                item {
                    SummaryGrid4(
                        c1 = String.format(Locale.US, "%.1f%%", termRate) to "Term Average",
                        c1Color = MaterialTheme.colorScheme.primary,
                        c2 = totalDays.toString() to "Days Marked",
                        c2Color = MaterialTheme.colorScheme.onSurface,
                        c3 = totalSessions.toString() to "Sessions",
                        c3Color = semantic.present,
                        c4 = defaulters.size.toString() to "Below 60%",
                        c4Color = semantic.absent
                    )
                }

                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Attendance Sessions by Gender", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Each present morning or afternoon session counts once within the selected date range.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MiniSummaryBox(boysAtt.toString(), "Boys attended", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                                MiniSummaryBox(girlsAtt.toString(), "Girls attended", semantic.girlsAccent, Modifier.weight(1f))
                                MiniSummaryBox(grandAtt.toString(), "Grand total", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                            }
                        }
                    }
                }

                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Class Performance", style = MaterialTheme.typography.titleMedium)
                            PerformanceRow("Class Average", String.format(Locale.US, "%.1f%%", classAvg), MaterialTheme.colorScheme.primary)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            PerformanceRow("Students on Roll", activeStudents.size.toString(), MaterialTheme.colorScheme.onSurface)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            PerformanceRow("Perfect Attendance", perfect.size.toString(), semantic.present)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            PerformanceRow("At Risk (<60%)", defaulters.size.toString(), semantic.absent)
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Student Rankings", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    SortChipsRow(
                        selected = termlySort,
                        onSelect = { termlySort = it }
                    )
                }

                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text("#", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(28.dp))
                                Text("Name", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                                Text("Present", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp), textAlign = TextAlign.End)
                                Text("Rate", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(60.dp), textAlign = TextAlign.End)
                            }
                            sorted.forEachIndexed { idx, s ->
                                val rc = when {
                                    s.total == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                                    s.rate < 60.0 -> semantic.absent
                                    s.rate < 85.0 -> semantic.warning
                                    else -> semantic.present
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${idx + 1}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(28.dp))
                                    Text(s.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text(if (s.total > 0) "${s.present}" else "—", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(64.dp), textAlign = TextAlign.End)
                                    Text(
                                        text = if (s.total > 0) String.format(Locale.US, "%.1f%%", s.rate) else "—",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = rc,
                                        modifier = Modifier.width(60.dp),
                                        textAlign = TextAlign.End
                                    )
                                }
                                if (idx < sorted.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }

            "weekly" -> {
                val week = weekData.find { it.weekNumber == selectedWeek } ?: weekData.firstOrNull()
                if (week == null) {
                    item { Text("No weekly data available", style = MaterialTheme.typography.bodyMedium) }
                } else {
                    val last6 = weekData.takeLast(6)
                    val sortedStudents = when (weeklySort) {
                        "name" -> activeStudents.sortedBy { it.name }
                        "gender" -> activeStudents.sortedWith(
                            compareBy<Student> { DateUtils.genderSortRank(it.gender) }.thenBy { it.name }
                        )
                        else -> activeStudents.sortedByDescending { week.studentStats[it.id]?.rate ?: 0.0 }
                    }

                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(weekData, key = { it.weekNumber }) { w ->
                                FilterChip(
                                    selected = w.weekNumber == week.weekNumber,
                                    onClick = { selectedWeek = w.weekNumber },
                                    label = { Text("Week ${w.weekNumber}") },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }

                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Weekly Comparison", style = MaterialTheme.typography.titleMedium)
                                WeeklyAttendanceBarChart(
                                    labels = last6.map { "Wk ${it.weekNumber}" },
                                    rates = last6.map { it.rate.toFloat() }
                                )
                            }
                        }
                    }

                    item {
                        SummaryGrid4(
                            c1 = String.format(Locale.US, "%.1f%%", week.rate) to "Week ${week.weekNumber} Avg",
                            c1Color = MaterialTheme.colorScheme.primary,
                            c2 = week.daysMarked.toString() to "Days Marked",
                            c2Color = MaterialTheme.colorScheme.onSurface,
                            c3 = week.totalPresent.toString() to "Present",
                            c3Color = semantic.present,
                            c4 = week.totalAbsent.toString() to "Absent",
                            c4Color = semantic.absent
                        )
                    }

                    item {
                        Text("Daily Present Summary", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text("Day", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1.4f))
                                    Text("AM", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                                    Text("PM", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                                    Text("Total", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                                }
                                week.dailySummaries.forEach { d ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Text(d.dayName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1.4f))
                                        Text(d.amPresent.toString(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                                        Text(d.pmPresent.toString(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                                        Text(d.totalPresent.toString(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text("Weekly Total", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1.4f))
                                    Text(week.weekTotalAm.toString(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                                    Text(week.weekTotalPm.toString(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                                    Text(week.weekTotalAll.toString(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                                }
                            }
                        }
                    }

                    item {
                        Text("Student Daily Attendance — Week ${week.weekNumber}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${week.startDate} to ${week.endDate} · ${sortedStudents.size} students",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        SortChipsRow(selected = weeklySort, onSelect = { weeklySort = it })
                        Spacer(modifier = Modifier.height(8.dp))

                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                Row(
                                    modifier = Modifier
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("#", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(28.dp))
                                    Text("Name", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(150.dp))
                                    week.dayIsos.forEach { ds ->
                                        Text(
                                            text = DateUtils.dayHeaderShort(ds),
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.width(66.dp),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    Text("Present", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(60.dp), textAlign = TextAlign.End)
                                    Text("Rate", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(60.dp), textAlign = TextAlign.End)
                                }

                                sortedStudents.forEachIndexed { idx, s ->
                                    val st = week.studentStats[s.id] ?: StudentStats()
                                    val daily = week.dailyByStudent[s.id].orEmpty()
                                    val rc = when {
                                        st.total == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                                        st.rate < 60.0 -> semantic.absent
                                        st.rate < 85.0 -> semantic.warning
                                        else -> semantic.present
                                    }
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("${idx + 1}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(28.dp))
                                        Text(s.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(150.dp))
                                        week.dayIsos.forEach { ds ->
                                            val cell = daily[ds] ?: DailyMatrixCell(AttendanceStatus.UNMARKED, AttendanceStatus.UNMARKED)
                                            Row(
                                                modifier = Modifier.width(66.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                MatrixBadge(cell.am)
                                                Spacer(modifier = Modifier.width(3.dp))
                                                MatrixBadge(cell.pm)
                                            }
                                        }
                                        Text("${st.present}/${st.total}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(60.dp), textAlign = TextAlign.End)
                                        Text(
                                            text = if (st.total > 0) String.format(Locale.US, "%.1f%%", st.rate) else "—",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = rc,
                                            modifier = Modifier.width(60.dp),
                                            textAlign = TextAlign.End
                                        )
                                    }
                                    if (idx < sortedStudents.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LegendItem(AttendanceStatus.PRESENT, "Present")
                            LegendItem(AttendanceStatus.ABSENT, "Absent")
                            LegendItem(AttendanceStatus.UNMARKED, "Not marked")
                            LegendItem(AttendanceStatus.HOLIDAY, "Holiday")
                            Text(
                                "AM on the left · PM on the right",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            else -> {
                val amMap = uiState.attendance.find { it.key == "${dailyDate}_AM" }?.records.orEmpty()
                val pmMap = uiState.attendance.find { it.key == "${dailyDate}_PM" }?.records.orEmpty()
                fun statusForDaily(s: Student, isAm: Boolean): String {
                    if (s.joinedDate.isNotBlank() && s.joinedDate > dailyDate) return "absent"
                    return (if (isAm) amMap else pmMap)[s.id] ?: "—"
                }

                var amP = 0; var amA = 0; var pmP = 0; var pmA = 0
                activeStudents.forEach { s ->
                    when (statusForDaily(s, true)) { "present" -> amP++; "absent" -> amA++ }
                    when (statusForDaily(s, false)) { "present" -> pmP++; "absent" -> pmA++ }
                }
                val totalMarked = amP + amA + pmP + pmA
                val dayPercent = if (totalMarked > 0) ((amP + pmP) * 100.0) / totalMarked else 0.0
                val dayRateColor = when {
                    dayPercent < 60.0 -> semantic.absent
                    dayPercent < 85.0 -> semantic.warning
                    else -> semantic.present
                }

                val statsById = termRankingsRaw.associateBy { it.id }
                val sortedDaily = when (dailySort) {
                    "name" -> activeStudents.sortedBy { it.name }
                    "gender" -> activeStudents.sortedWith(
                        compareBy<Student> { DateUtils.genderSortRank(it.gender) }.thenBy { it.name }
                    )
                    else -> activeStudents.sortedByDescending { statsById[it.id]?.rate ?: 0.0 }
                }

                item {
                    IsoDateField(
                        label = "Select Date",
                        value = dailyDate,
                        onValueChange = { dailyDate = it },
                        testTag = "reports_daily_date_input"
                    )
                }

                item {
                    SummaryGrid4(
                        c1 = amP.toString() to "AM Present",
                        c1Color = MaterialTheme.colorScheme.primary,
                        c2 = amA.toString() to "AM Absent",
                        c2Color = semantic.absent,
                        c3 = pmP.toString() to "PM Present",
                        c3Color = MaterialTheme.colorScheme.primary,
                        c4 = pmA.toString() to "PM Absent",
                        c4Color = semantic.absent
                    )
                }

                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Day Attendance Rate:", style = MaterialTheme.typography.titleMedium)
                            Text(
                                String.format(Locale.US, "%.1f%%", dayPercent),
                                style = MaterialTheme.typography.headlineSmall,
                                color = dayRateColor
                            )
                        }
                    }
                }

                item {
                    SortChipsRow(selected = dailySort, onSelect = { dailySort = it })
                }

                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text("Name", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1.4f))
                                Text("AM", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(0.7f), textAlign = TextAlign.Center)
                                Text("PM", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(0.7f), textAlign = TextAlign.Center)
                                Text("Rate", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(0.7f), textAlign = TextAlign.End)
                            }
                            sortedDaily.forEachIndexed { idx, s ->
                                val amSt = statusForDaily(s, true)
                                val pmSt = statusForDaily(s, false)
                                val st = statsById[s.id]
                                val rateVal = st?.rate ?: 0.0
                                val totVal = st?.total ?: 0
                                val rc = when {
                                    totVal == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                                    rateVal < 60.0 -> semantic.absent
                                    rateVal < 85.0 -> semantic.warning
                                    else -> semantic.present
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1.4f)) {
                                        Text(s.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (s.joinedDate.isNotBlank() && s.joinedDate > dailyDate) {
                                            Text("Joined ${s.joinedDate}", style = MaterialTheme.typography.labelSmall, color = semantic.warning)
                                        }
                                    }
                                    Text(
                                        text = amSt,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = when (amSt) {
                                            "present" -> semantic.present
                                            "absent" -> semantic.absent
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.weight(0.7f),
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = pmSt,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = when (pmSt) {
                                            "present" -> semantic.present
                                            "absent" -> semantic.absent
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.weight(0.7f),
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = if (totVal > 0) String.format(Locale.US, "%.1f%%", rateVal) else "—",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = rc,
                                        modifier = Modifier.weight(0.7f),
                                        textAlign = TextAlign.End
                                    )
                                }
                                if (idx < sortedDaily.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showShareDialog) {
        AlertDialog(
            onDismissRequest = { showShareDialog = false },
            title = { Text("Share") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Share as:")
                    Button(
                        onClick = {
                            showShareDialog = false
                            val p = buildExportPayload("csv") ?: return@Button
                            ExportHelper.shareFile(context, p.second, p.first, "text/csv")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("File (CSV)") }
                    OutlinedButton(
                        onClick = {
                            showShareDialog = false
                            val p = buildExportPayload("json") ?: return@OutlinedButton
                            ExportHelper.shareFile(context, p.second, p.first, "application/json")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("File (JSON)") }
                    OutlinedButton(
                        onClick = {
                            showShareDialog = false
                            val text = buildString {
                                append("Attendance Summary\n")
                                append("${cfg.className} · ${cfg.term}\n\n")
                                when (viewMode) {
                                    "termly" -> append("Term-wide average: ${String.format(Locale.US, "%.1f%%", termRate)}\nDays marked: $totalDays, Sessions: $totalSessions\n")
                                    "weekly" -> {
                                        val wk = weekData.find { it.weekNumber == selectedWeek } ?: weekData.firstOrNull()
                                        if (wk != null) {
                                            append("Week ${wk.weekNumber} (${wk.startDate} to ${wk.endDate})\n")
                                            append("Average: ${String.format(Locale.US, "%.1f%%", wk.rate)}\n")
                                            append("Present: ${wk.totalPresent}, Absent: ${wk.totalAbsent}\n\nDaily present:\n")
                                            wk.dailySummaries.forEach { d ->
                                                append("${d.dayName}: AM ${d.amPresent}, PM ${d.pmPresent} -> ${d.totalPresent}\n")
                                            }
                                        }
                                    }
                                    else -> append("Daily report for $dailyDate\n")
                                }
                            }
                            ExportHelper.shareText(context, "Attendance Summary", text)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Text summary") }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showShareDialog = false }) { Text("Cancel") }
            }
        )
    }

    val importRes = pendingImportResult
    if (importRes != null && importStage == ImportFlowStage.UNKNOWN_STUDENTS) {
        val preview = importRes.unknownNames.take(5).joinToString("\n") +
            if (importRes.unknownNames.size > 5) "\n..." else ""
        AlertDialog(
            onDismissRequest = {
                importStage = ImportFlowStage.NONE
                pendingImportResult = null
            },
            title = { Text("Unknown students") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Found ${importRes.unknownNames.size} unknown student name${if (importRes.unknownNames.size == 1) "" else "s"} in the CSV:\n\n$preview\n\nHow should we handle them?"
                    )
                    Button(
                        onClick = {
                            importCreateUnknown = true
                            val byName = uiState.students.associateBy { it.name.lowercase() }
                            if (countConflicts(importRes.rows, byName) > 0) {
                                importStage = ImportFlowStage.CONFLICTS
                            } else {
                                importStage = ImportFlowStage.NONE
                                pendingImportResult = null
                                viewModel.importAttendanceCsvRows(
                                    rows = importRes.rows,
                                    createUnknownStudents = true,
                                    overwriteConflicts = true,
                                    skippedOutOfTerm = importRes.skippedOutOfTerm
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Create as new students") }
                    OutlinedButton(
                        onClick = {
                            importCreateUnknown = false
                            val byName = uiState.students.associateBy { it.name.lowercase() }
                            if (countConflicts(importRes.rows, byName) > 0) {
                                importStage = ImportFlowStage.CONFLICTS
                            } else {
                                importStage = ImportFlowStage.NONE
                                pendingImportResult = null
                                viewModel.importAttendanceCsvRows(
                                    rows = importRes.rows,
                                    createUnknownStudents = false,
                                    overwriteConflicts = true,
                                    skippedOutOfTerm = importRes.skippedOutOfTerm
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Skip those rows") }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = {
                    importStage = ImportFlowStage.NONE
                    pendingImportResult = null
                }) { Text("Cancel") }
            }
        )
    }

    if (importRes != null && importStage == ImportFlowStage.CONFLICTS) {
        val byName = uiState.students.associateBy { it.name.lowercase() }
        val conflictCount = countConflicts(importRes.rows, byName)
        AlertDialog(
            onDismissRequest = {
                importStage = ImportFlowStage.NONE
                pendingImportResult = null
            },
            title = { Text("Conflicts found") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("$conflictCount row${if (conflictCount == 1) "" else "s"} conflict with existing entries. How should we handle them?")
                    Button(
                        onClick = {
                            importStage = ImportFlowStage.NONE
                            pendingImportResult = null
                            viewModel.importAttendanceCsvRows(
                                rows = importRes.rows,
                                createUnknownStudents = importCreateUnknown,
                                overwriteConflicts = true,
                                skippedOutOfTerm = importRes.skippedOutOfTerm
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Overwrite") }
                    OutlinedButton(
                        onClick = {
                            importStage = ImportFlowStage.NONE
                            pendingImportResult = null
                            viewModel.importAttendanceCsvRows(
                                rows = importRes.rows,
                                createUnknownStudents = importCreateUnknown,
                                overwriteConflicts = false,
                                skippedOutOfTerm = importRes.skippedOutOfTerm
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Skip conflicting") }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = {
                    importStage = ImportFlowStage.NONE
                    pendingImportResult = null
                }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SummaryGrid4(
    c1: Pair<String, String>,
    c1Color: Color,
    c2: Pair<String, String>,
    c2Color: Color,
    c3: Pair<String, String>,
    c3Color: Color,
    c4: Pair<String, String>,
    c4Color: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniSummaryBox(c1.first, c1.second, c1Color, Modifier.weight(1f))
            MiniSummaryBox(c2.first, c2.second, c2Color, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniSummaryBox(c3.first, c3.second, c3Color, Modifier.weight(1f))
            MiniSummaryBox(c4.first, c4.second, c4Color, Modifier.weight(1f))
        }
    }
}

@Composable
private fun MiniSummaryBox(value: String, label: String, color: Color, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PerformanceRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = valueColor)
    }
}

@Composable
private fun SortChipsRow(selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(
            "name" to "Name (A–Z)",
            "gender" to "Gender (M then F)",
            "rate" to "Rate (High–Low)"
        ).forEach { (key, label) ->
            FilterChip(
                selected = selected == key,
                onClick = { onSelect(key) },
                label = { Text(label) },
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }
    }
}

@Composable
private fun MatrixBadge(status: AttendanceStatus) {
    val semantic = LocalSemanticColors.current
    val (bg, fg) = when (status) {
        AttendanceStatus.PRESENT -> semantic.presentSoft to semantic.present
        AttendanceStatus.ABSENT -> semantic.absentSoft to semantic.absent
        AttendanceStatus.HOLIDAY -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        AttendanceStatus.UNMARKED -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f) to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = status.letter,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg
        )
    }
}

@Composable
private fun LegendItem(status: AttendanceStatus, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        MatrixBadge(status)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
