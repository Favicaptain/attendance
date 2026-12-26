package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.AttendanceMode
import com.example.data.model.AttendanceRecord
import com.example.data.model.CsvStudentPreview
import com.example.data.model.Holiday
import com.example.data.model.Student
import com.example.data.model.TermConfig
import com.example.data.repository.AttendanceConflict
import com.example.data.repository.AttendanceRepository
import com.example.util.DateUtils
import com.example.util.ParsedAttendanceRow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject

data class AppUiState(
    val isLoading: Boolean = true,
    val termConfig: TermConfig? = null,
    val students: List<Student> = emptyList(),
    val attendance: List<AttendanceRecord> = emptyList(),
    val holidays: List<Holiday> = emptyList(),
    val attendanceMode: AttendanceMode = AttendanceMode.LIVE,
    val sandboxOverlaySize: Int = 0,
    val lastBackupDate: String? = null
) {
    val activeStudents: List<Student>
        get() = students.filter { !it.archived }

    val holidayDates: Set<String>
        get() = holidays.map { it.date }.toSet()
}

class AttendanceViewModel(
    private val repository: AttendanceRepository
) : ViewModel() {

    private val _initialized = MutableStateFlow(false)

    val uiState: StateFlow<AppUiState> = combine(
        repository.termConfigFlow,
        repository.studentsFlow,
        repository.effectiveAttendanceFlow,
        repository.holidaysFlow,
        repository.attendanceModeFlow,
        repository.sandboxOverlayFlow,
        repository.lastBackupDateFlow,
        _initialized
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        AppUiState(
            isLoading = !(values[7] as Boolean),
            termConfig = values[0] as TermConfig?,
            students = values[1] as List<Student>,
            attendance = values[2] as List<AttendanceRecord>,
            holidays = (values[3] as List<Holiday>).sortedBy { it.date },
            attendanceMode = values[4] as AttendanceMode,
            sandboxOverlaySize = (values[5] as Map<String, AttendanceRecord>).size,
            lastBackupDate = values[6] as String?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppUiState(isLoading = true)
    )

    private val _toastFlow = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastFlow = _toastFlow.asSharedFlow()

    private val _pendingRegisterSession = MutableStateFlow<String?>(null)
    val pendingRegisterSession: StateFlow<String?> = _pendingRegisterSession.asStateFlow()

    init {
        viewModelScope.launch {
            val sweep = repository.sweepOrphanAttendance()
            if (sweep.orphans > 0 || sweep.migrated > 0) {
                val parts = mutableListOf<String>()
                if (sweep.orphans > 0) {
                    parts.add("${sweep.orphans} orphaned entr${if (sweep.orphans == 1) "y" else "ies"}")
                }
                if (sweep.migrated > 0) {
                    parts.add("${sweep.migrated} legacy status${if (sweep.migrated == 1) "" else "es"}")
                }
                emitMessage("Cleaned up ${parts.joinToString(" and ")}.")
            }
            _initialized.value = true
            checkBackupReminder()
        }
    }

    fun emitMessage(msg: String) {
        _toastFlow.tryEmit(msg)
    }

    private suspend fun checkBackupReminder() {
        val cfg = repository.getTermConfig() ?: return
        if (cfg.schoolName.isBlank()) return
        val students = repository.getAllStudents()
        val attendance = repository.getEffectiveAttendance()
        if (students.isEmpty() && attendance.isEmpty()) return

        val lastBackup = repository.lastBackupDateFlow.stateIn(viewModelScope).value
        if (lastBackup.isNullOrBlank()) {
            emitMessage("Tip: Back up your data from Profile -> Backup Data.")
            return
        }
        try {
            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            val parsed = fmt.parse(lastBackup.take(19))
            if (parsed != null) {
                val daysSince = (System.currentTimeMillis() - parsed.time) / (1000.0 * 60.0 * 60.0 * 24.0)
                if (daysSince >= 7.0) {
                    emitMessage("It has been over 7 days since your last backup. Please back up your data.")
                }
            }
        } catch (_: Exception) {
        }
    }

    fun setPendingRegisterSession(session: String?) {
        _pendingRegisterSession.value = session
    }

    fun consumePendingRegisterSession(): String? {
        val value = _pendingRegisterSession.value
        _pendingRegisterSession.value = null
        return value
    }

    fun saveTermConfig(config: TermConfig, isInitialSetup: Boolean = false) {
        viewModelScope.launch {
            repository.saveTermConfig(config)
            emitMessage(if (isInitialSetup) "Class settings saved!" else "Profile updated successfully!")
        }
    }

    /* ============ SANDBOX ============ */

    fun enterSandboxMode() {
        repository.enterSandboxMode()
        emitMessage("Sandbox mode enabled — nothing is saved to live data")
    }

    fun discardSandbox() {
        repository.discardSandbox()
        emitMessage("Sandbox discarded — live data unchanged")
    }

    fun mergeSandboxToLive() {
        viewModelScope.launch {
            val res = repository.mergeSandboxToLive()
            val msg = if (res.failed > 0) {
                "Merged ${res.merged} session${if (res.merged == 1) "" else "s"} (${res.failed} failed)"
            } else {
                "Merged ${res.merged} session${if (res.merged == 1) "" else "s"} into live attendance"
            }
            emitMessage(msg)
        }
    }

    /* ============ REGISTER ============ */

    fun saveAttendanceSession(date: String, session: String, records: Map<Long, String>) {
        viewModelScope.launch {
            val key = "${date}_$session"
            repository.saveAttendanceRecord(
                AttendanceRecord(
                    key = key,
                    date = date,
                    session = session,
                    records = records
                )
            )
            val present = records.values.count { it == "present" }
            val absent = records.values.count { it == "absent" }
            val isSandbox = uiState.value.attendanceMode == AttendanceMode.SANDBOX
            emitMessage(
                if (isSandbox) {
                    "Sandbox session queued · $present present, $absent absent (not yet saved to live)"
                } else {
                    "Register saved · $present present, $absent absent"
                }
            )
        }
    }

    /* ============ STUDENTS ============ */

    fun addOrUpdateStudent(
        editingStudent: Student?,
        name: String,
        gender: String,
        admissionNo: String,
        rawJoinedDate: String
    ) {
        viewModelScope.launch {
            val cfg = repository.getTermConfig()
            val (clampedDate, wasClamped) = repository.clampJoinedDate(
                rawJoinedDate.ifBlank { DateUtils.todayIso() },
                cfg
            )
            if (wasClamped) {
                emitMessage("Date Joined was earlier than term start (${cfg?.firstMonday}). Adjusted to match the term.")
            }

            if (editingStudent == null) {
                val (_, backfilled) = repository.addStudent(name, gender, admissionNo, clampedDate)
                if (backfilled > 0) {
                    emitMessage("Student added · backfilled $backfilled past session${if (backfilled == 1) "" else "s"} as absent (skipping weekends and holidays)")
                } else {
                    emitMessage("Student added successfully")
                }
            } else {
                val (backfilled, trimmed) = repository.updateStudent(
                    editingStudent,
                    name,
                    gender,
                    admissionNo,
                    clampedDate
                )
                val msg = when {
                    backfilled > 0 -> "Student updated · backfilled $backfilled session${if (backfilled == 1) "" else "s"} as absent"
                    trimmed > 0 -> "Student updated · removed $trimmed earlier attendance entr${if (trimmed == 1) "y" else "ies"}"
                    else -> "Student updated successfully"
                }
                emitMessage(msg)
            }
        }
    }

    fun importStudentsFromCsv(previews: List<CsvStudentPreview>) {
        viewModelScope.launch {
            val cfg = repository.getTermConfig()
            val existingNames = repository.getAllStudents().map { it.name.lowercase() }.toMutableSet()
            var imported = 0
            var backfilledSessions = 0
            for (item in previews) {
                if (existingNames.contains(item.name.lowercase())) continue
                val rawJoin = item.joinedDate.ifBlank { DateUtils.todayIso() }
                val (clamped, _) = repository.clampJoinedDate(rawJoin, cfg)
                val (_, backfilled) = repository.addStudent(item.name, item.gender, item.admissionNo, clamped)
                existingNames.add(item.name.lowercase())
                imported++
                backfilledSessions += backfilled
            }
            val msg = buildString {
                append("Successfully imported $imported student${if (imported == 1) "" else "s"}")
                if (backfilledSessions > 0) {
                    append(" · backfilled $backfilledSessions session${if (backfilledSessions == 1) "" else "s"} as absent")
                }
            }
            emitMessage(msg)
        }
    }

    fun archiveStudents(ids: Collection<Long>) {
        viewModelScope.launch {
            repository.archiveStudents(ids)
            emitMessage("Archived ${ids.size} student(s).")
        }
    }

    fun restoreStudents(ids: Collection<Long>) {
        viewModelScope.launch {
            repository.restoreStudents(ids)
            emitMessage("Restored ${ids.size} student(s).")
        }
    }

    fun deleteStudents(ids: Collection<Long>) {
        viewModelScope.launch {
            repository.deleteStudentsAndRecords(ids)
            emitMessage("Deleted ${ids.size} student(s) and their records.")
        }
    }

    /* ============ HOLIDAYS ============ */

    suspend fun checkHolidayAttendanceConflict(date: String): AttendanceConflict {
        return repository.attendanceExistsForDate(date)
    }

    fun saveHoliday(name: String, date: String, originalDate: String?, deleteConflictingAttendance: Boolean) {
        viewModelScope.launch {
            if (deleteConflictingAttendance) {
                val conflict = repository.attendanceExistsForDate(date)
                conflict.am?.let { repository.removeAttendanceRecord(it.key) }
                conflict.pm?.let { repository.removeAttendanceRecord(it.key) }
            }
            repository.saveHoliday(name, date, originalDate)
            emitMessage(if (originalDate != null) "Holiday updated successfully" else "Holiday added successfully")
        }
    }

    fun deleteHoliday(date: String) {
        viewModelScope.launch {
            repository.deleteHoliday(date)
            emitMessage("Holiday deleted successfully")
        }
    }

    /* ============ ATTENDANCE CSV IMPORT ============ */

    fun importAttendanceCsvRows(
        rows: List<ParsedAttendanceRow>,
        createUnknownStudents: Boolean,
        overwriteConflicts: Boolean,
        skippedOutOfTerm: Int
    ) {
        viewModelScope.launch {
            val existingStudents = repository.getAllStudents().toMutableList()
            val byName = existingStudents.associateBy { it.name.lowercase() }.toMutableMap()

            if (createUnknownStudents) {
                val earliestByName = mutableMapOf<String, String>()
                rows.forEach { r ->
                    val key = r.studentName.lowercase()
                    val prev = earliestByName[key]
                    if (prev == null || r.date < prev) earliestByName[key] = r.date
                }
                val unknownNames = rows.map { it.studentName }.distinctBy { it.lowercase() }
                    .filter { !byName.containsKey(it.lowercase()) }
                for (name in unknownNames) {
                    val join = earliestByName[name.lowercase()] ?: DateUtils.todayIso()
                    val (created, _) = repository.addStudent(name, "M", "", join)
                    byName[created.name.lowercase()] = created
                }
            }

            val currentAttendance = repository.getEffectiveAttendance().associateBy { it.key }
            val grouped = mutableMapOf<String, MutableMap<Long, String>>()
            var importedEntries = 0
            var droppedUnknown = 0

            for (r in rows) {
                val std = byName[r.studentName.lowercase()]
                if (std == null) {
                    droppedUnknown++
                    continue
                }
                val key = "${r.date}_${r.session}"
                grouped.getOrPut(key) { mutableMapOf() }[std.id] = r.status
                importedEntries++
            }

            for ((key, incoming) in grouped) {
                val parts = key.split("_")
                val date = parts.getOrNull(0).orEmpty()
                val session = parts.getOrNull(1).orEmpty()
                val existing = currentAttendance[key]
                val combined = (existing?.records ?: emptyMap()).toMutableMap()
                for ((sid, status) in incoming) {
                    if (existing?.records?.containsKey(sid) == true && !overwriteConflicts) continue
                    combined[sid] = status
                }
                repository.saveAttendanceRecord(AttendanceRecord(key, date, session, combined))
            }

            val msg = buildString {
                append("Imported $importedEntries attendance entr${if (importedEntries == 1) "y" else "ies"}.")
                if (skippedOutOfTerm > 0) append(" $skippedOutOfTerm skipped (outside term).")
                if (droppedUnknown > 0) append(" $droppedUnknown skipped (unknown students).")
            }
            emitMessage(msg)
        }
    }

    /* ============ BACKUP / RESTORE / CLEAR ============ */

    suspend fun generateBackupJson(): String {
        val json = repository.exportBackupJson()
        repository.setLastBackupNow()
        return json
    }

    fun parseBackupJson(jsonText: String): AttendanceRepository.BackupPreview? {
        return repository.parseBackupJson(jsonText)
    }

    fun restoreFromBackup(dataObj: JSONObject) {
        viewModelScope.launch {
            repository.restoreFromBackup(dataObj)
            emitMessage("Data restored successfully!")
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            repository.clearAllData()
            emitMessage("All data cleared successfully")
        }
    }

    class Factory(private val repository: AttendanceRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AttendanceViewModel(repository) as T
        }
    }
}
