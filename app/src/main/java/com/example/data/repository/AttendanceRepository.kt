package com.example.data.repository

import com.example.data.local.AppDatabase
import com.example.data.local.AttendanceEntity
import com.example.data.local.HolidayEntity
import com.example.data.local.PreferencesManager
import com.example.data.local.StudentEntity
import com.example.data.model.AttendanceMode
import com.example.data.model.AttendanceRecord
import com.example.data.model.Holiday
import com.example.data.model.Student
import com.example.data.model.TermConfig
import com.example.util.DateUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

data class SweepResult(val orphans: Int, val migrated: Int)
data class MergeResult(val merged: Int, val failed: Int)
data class AttendanceConflict(val am: AttendanceRecord?, val pm: AttendanceRecord?) {
    val exists: Boolean get() = am != null || pm != null
}

class AttendanceRepository(
    private val db: AppDatabase,
    private val prefs: PreferencesManager
) {
    private val studentDao = db.studentDao()
    private val attendanceDao = db.attendanceDao()
    private val holidayDao = db.holidayDao()

    private val _attendanceMode = MutableStateFlow(AttendanceMode.LIVE)
    val attendanceModeFlow: StateFlow<AttendanceMode> = _attendanceMode.asStateFlow()

    private val _sandboxOverlay = MutableStateFlow<Map<String, AttendanceRecord>>(emptyMap())
    val sandboxOverlayFlow: StateFlow<Map<String, AttendanceRecord>> = _sandboxOverlay.asStateFlow()

    val studentsFlow: Flow<List<Student>> = studentDao.observeAll().map { list ->
        list.map { it.toModel() }
    }

    val liveAttendanceFlow: Flow<List<AttendanceRecord>> = attendanceDao.observeAll().map { list ->
        list.map { it.toModel() }
    }

    val effectiveAttendanceFlow: Flow<List<AttendanceRecord>> = combine(
        liveAttendanceFlow,
        attendanceModeFlow,
        sandboxOverlayFlow
    ) { live, mode, overlay ->
        if (mode != AttendanceMode.SANDBOX || overlay.isEmpty()) {
            live
        } else {
            val map = LinkedHashMap<String, AttendanceRecord>()
            live.forEach { map[it.key] = it }
            overlay.forEach { (k, v) -> map[k] = v }
            map.values.sortedWith(compareBy({ it.date }, { it.session }))
        }
    }

    val holidaysFlow: Flow<List<Holiday>> = holidayDao.observeAll().map { list ->
        list.map { it.toModel() }
    }

    val termConfigFlow: Flow<TermConfig?> = prefs.termConfigFlow
    val lastBackupDateFlow: Flow<String?> = prefs.lastBackupDateFlow

    suspend fun getEffectiveAttendance(): List<AttendanceRecord> {
        val live = attendanceDao.getAll().map { it.toModel() }
        val mode = _attendanceMode.value
        val overlay = _sandboxOverlay.value
        if (mode != AttendanceMode.SANDBOX || overlay.isEmpty()) return live
        val map = LinkedHashMap<String, AttendanceRecord>()
        live.forEach { map[it.key] = it }
        overlay.forEach { (k, v) -> map[k] = v }
        return map.values.sortedWith(compareBy({ it.date }, { it.session }))
    }

    suspend fun getAllStudents(): List<Student> = studentDao.getAll().map { it.toModel() }
    suspend fun getAllHolidays(): List<Holiday> = holidayDao.getAll().map { it.toModel() }
    suspend fun getTermConfig(): TermConfig? = prefs.getTermConfig()

    suspend fun saveTermConfig(config: TermConfig) {
        prefs.saveTermConfig(config)
    }

    suspend fun setLastBackupNow() {
        val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(java.util.Date())
        prefs.setLastBackupDate(nowIso)
    }

    suspend fun sweepOrphanAttendance(): SweepResult {
        val students = studentDao.getAll()
        val studentIds = students.map { it.id }.toSet()
        val attendance = attendanceDao.getAll().map { it.toModel() }

        var orphans = 0
        var migrated = 0

        for (record in attendance) {
            var changed = false
            val newRecords = LinkedHashMap<Long, String>()
            for ((stdId, status) in record.records) {
                if (!studentIds.contains(stdId)) {
                    orphans++
                    changed = true
                    continue
                }
                val newStatus = if (status == "late" || status == "L" || status == "excused" || status == "E") {
                    migrated++
                    changed = true
                    "absent"
                } else {
                    status
                }
                newRecords[stdId] = newStatus
            }
            if (changed) {
                attendanceDao.upsert(AttendanceEntity.fromModel(record.copy(records = newRecords)))
            }
        }
        return SweepResult(orphans, migrated)
    }

    fun clampJoinedDate(joinedDate: String, config: TermConfig?): Pair<String, Boolean> {
        if (joinedDate.isBlank() || config == null || config.firstMonday.isBlank()) {
            return joinedDate to false
        }
        return if (joinedDate < config.firstMonday) {
            config.firstMonday to true
        } else {
            joinedDate to false
        }
    }

    private fun shouldBackfillDate(dateStr: String, holidaySet: Set<String>): Boolean {
        if (dateStr.isBlank()) return false
        if (DateUtils.isWeekend(dateStr)) return false
        if (holidaySet.contains(dateStr)) return false
        return true
    }

    suspend fun backfillAttendanceForStudent(studentId: Long, joinedDate: String, fromDateOverride: String? = null): Int {
        if (studentId <= 0L || joinedDate.isBlank()) return 0
        val today = DateUtils.todayIso()
        val startBound = fromDateOverride ?: joinedDate
        if (startBound > today) return 0

        val holidaySet = holidayDao.getAll().map { it.date }.toSet()
        val attendance = getEffectiveAttendance()
        var updated = 0

        for (record in attendance) {
            val recDate = record.date
            if (recDate.isBlank()) continue
            if (recDate < startBound) continue
            if (recDate < joinedDate) continue
            if (recDate > today) continue
            if (!shouldBackfillDate(recDate, holidaySet)) continue

            if (!record.records.containsKey(studentId)) {
                val updatedMap = record.records.toMutableMap()
                updatedMap[studentId] = "absent"
                saveAttendanceRecord(record.copy(records = updatedMap))
                updated++
            }
        }
        return updated
    }

    suspend fun trimAttendanceBeforeJoin(studentId: Long, joinedDate: String): Int {
        if (studentId <= 0L || joinedDate.isBlank()) return 0
        val attendance = getEffectiveAttendance()
        var changed = 0
        for (record in attendance) {
            if (record.date.isBlank() || record.date >= joinedDate) continue
            if (record.records.containsKey(studentId)) {
                val updatedMap = record.records.toMutableMap()
                updatedMap.remove(studentId)
                saveAttendanceRecord(record.copy(records = updatedMap))
                changed++
            }
        }
        return changed
    }

    suspend fun addStudent(
        name: String,
        gender: String,
        admissionNo: String,
        joinedDate: String
    ): Pair<Student, Int> {
        val effectiveJoined = joinedDate.ifBlank { DateUtils.todayIso() }
        val newId = studentDao.upsert(
            StudentEntity(
                name = name.trim(),
                gender = gender,
                admissionNo = admissionNo.trim(),
                joinedDate = effectiveJoined,
                archived = false,
                archivedDate = ""
            )
        )
        val saved = Student(
            id = newId,
            name = name.trim(),
            gender = gender,
            admissionNo = admissionNo.trim(),
            joinedDate = effectiveJoined,
            archived = false,
            archivedDate = ""
        )
        val backfilled = backfillAttendanceForStudent(newId, effectiveJoined)
        return saved to backfilled
    }

    suspend fun updateStudent(
        existing: Student,
        name: String,
        gender: String,
        admissionNo: String,
        joinedDate: String
    ): Pair<Int, Int> {
        val prevJoined = existing.joinedDate
        val updatedStudent = existing.copy(
            name = name.trim(),
            gender = gender,
            admissionNo = admissionNo.trim(),
            joinedDate = joinedDate
        )
        studentDao.upsert(StudentEntity.fromModel(updatedStudent))

        var backfilled = 0
        var trimmed = 0
        if (joinedDate.isNotBlank() && prevJoined.isNotBlank()) {
            if (joinedDate < prevJoined) {
                backfilled = backfillAttendanceForStudent(existing.id, joinedDate)
            } else if (joinedDate > prevJoined) {
                trimmed = trimAttendanceBeforeJoin(existing.id, joinedDate)
            }
        }
        return backfilled to trimmed
    }

    suspend fun archiveStudents(ids: Collection<Long>) {
        val today = DateUtils.todayIso()
        val all = studentDao.getAll().associateBy { it.id }
        for (id in ids) {
            val s = all[id] ?: continue
            if (s.archived) continue
            studentDao.upsert(s.copy(archived = true, archivedDate = today))
        }
    }

    suspend fun restoreStudents(ids: Collection<Long>) {
        val cfg = getTermConfig()
        val all = studentDao.getAll().associateBy { it.id }
        for (id in ids) {
            val s = all[id] ?: continue
            if (!s.archived) continue
            val archiveDate = s.archivedDate.ifBlank {
                s.joinedDate.ifBlank { cfg?.firstMonday ?: "1970-01-01" }
            }
            val effectiveJoin = s.joinedDate.ifBlank { archiveDate }
            backfillAttendanceForStudent(s.id, effectiveJoin, fromDateOverride = archiveDate)
            studentDao.upsert(s.copy(archived = false, archivedDate = ""))
        }
    }

    suspend fun deleteStudentsAndRecords(ids: Collection<Long>) {
        val idSet = ids.toSet()
        for (id in idSet) {
            studentDao.deleteById(id)
        }
        // Clean from live Room records
        val liveAttendance = attendanceDao.getAll().map { it.toModel() }
        for (record in liveAttendance) {
            if (idSet.any { record.records.containsKey(it) }) {
                val cleaned = record.records.filterKeys { !idSet.contains(it) }
                attendanceDao.upsert(AttendanceEntity.fromModel(record.copy(records = cleaned)))
            }
        }
        // Clean from sandbox overlay too
        if (_sandboxOverlay.value.isNotEmpty()) {
            val nextOverlay = _sandboxOverlay.value.toMutableMap()
            nextOverlay.forEach { (k, rec) ->
                if (idSet.any { rec.records.containsKey(it) }) {
                    nextOverlay[k] = rec.copy(records = rec.records.filterKeys { !idSet.contains(it) })
                }
            }
            _sandboxOverlay.value = nextOverlay
        }
    }

    suspend fun saveAttendanceRecord(record: AttendanceRecord) {
        if (_attendanceMode.value == AttendanceMode.SANDBOX) {
            val next = _sandboxOverlay.value.toMutableMap()
            next[record.key] = record.copy(records = record.records.toMap())
            _sandboxOverlay.value = next
        } else {
            attendanceDao.upsert(AttendanceEntity.fromModel(record))
        }
    }

    suspend fun removeAttendanceRecord(key: String) {
        if (_attendanceMode.value == AttendanceMode.SANDBOX) {
            val next = _sandboxOverlay.value.toMutableMap()
            next.remove(key)
            _sandboxOverlay.value = next
        } else {
            attendanceDao.deleteByKey(key)
        }
    }

    fun enterSandboxMode() {
        _attendanceMode.value = AttendanceMode.SANDBOX
    }

    fun discardSandbox() {
        _sandboxOverlay.value = emptyMap()
        _attendanceMode.value = AttendanceMode.LIVE
    }

    suspend fun mergeSandboxToLive(): MergeResult {
        val entries = _sandboxOverlay.value.values.toList()
        var merged = 0
        var failed = 0
        for (item in entries) {
            try {
                attendanceDao.upsert(AttendanceEntity.fromModel(item))
                merged++
            } catch (_: Exception) {
                failed++
            }
        }
        _sandboxOverlay.value = emptyMap()
        _attendanceMode.value = AttendanceMode.LIVE
        return MergeResult(merged, failed)
    }

    suspend fun attendanceExistsForDate(date: String): AttendanceConflict {
        val list = getEffectiveAttendance()
        val am = list.find { it.key == "${date}_AM" }
        val pm = list.find { it.key == "${date}_PM" }
        return AttendanceConflict(am, pm)
    }

    suspend fun saveHoliday(name: String, date: String, originalDate: String? = null) {
        if (!originalDate.isNullOrBlank() && originalDate != date) {
            holidayDao.deleteByDate(originalDate)
        }
        holidayDao.upsert(HolidayEntity(date = date, name = name.trim()))
    }

    suspend fun deleteHoliday(date: String) {
        holidayDao.deleteByDate(date)
    }

    suspend fun exportBackupJson(): String {
        val students = getAllStudents().sortedWith(
            compareBy<Student> { DateUtils.genderSortRank(it.gender) }.thenBy { it.name }
        )
        val attendance = attendanceDao.getAll().map { it.toModel() }
        val holidays = getAllHolidays()
        val config = getTermConfig()

        val root = JSONObject()
        root.put("version", "1.2")
        val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(java.util.Date())
        root.put("timestamp", nowIso)

        val dataObj = JSONObject()

        val studentsArr = JSONArray()
        students.forEach { s ->
            studentsArr.put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("gender", s.gender)
                put("admissionNo", s.admissionNo)
                put("joinedDate", s.joinedDate)
                put("archived", s.archived)
                put("archivedDate", s.archivedDate)
            })
        }
        dataObj.put("students", studentsArr)

        val attArr = JSONArray()
        attendance.forEach { a ->
            val recObj = JSONObject()
            a.records.forEach { (sid, status) -> recObj.put(sid.toString(), status) }
            attArr.put(JSONObject().apply {
                put("key", a.key)
                put("date", a.date)
                put("session", a.session)
                put("records", recObj)
            })
        }
        dataObj.put("attendance", attArr)

        val holArr = JSONArray()
        holidays.forEach { h ->
            holArr.put(JSONObject().apply {
                put("date", h.date)
                put("name", h.name)
            })
        }
        dataObj.put("holidays", holArr)

        if (config != null) {
            dataObj.put("config", JSONObject().apply {
                put("schoolName", config.schoolName)
                put("teacherName", config.teacherName)
                put("className", config.className)
                put("firstMonday", config.firstMonday)
                put("term", config.term)
                put("numWeeks", config.numWeeks)
            })
        } else {
            dataObj.put("config", JSONObject.NULL)
        }

        root.put("data", dataObj)
        return root.toString(2)
    }

    data class BackupPreview(val timestamp: String, val json: JSONObject)

    fun parseBackupJson(jsonText: String): BackupPreview? {
        return try {
            val root = JSONObject(jsonText)
            if (!root.has("version") || !root.has("data")) return null
            val data = root.optJSONObject("data") ?: return null
            val ts = root.optString("timestamp", "")
            BackupPreview(ts, data)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun restoreFromBackup(dataObj: JSONObject) {
        _sandboxOverlay.value = emptyMap()
        _attendanceMode.value = AttendanceMode.LIVE
        studentDao.deleteAll()
        attendanceDao.deleteAll()
        holidayDao.deleteAll()
        prefs.clearAll()

        val cfgJson = dataObj.optJSONObject("config")
        if (cfgJson != null) {
            prefs.saveTermConfig(
                TermConfig(
                    schoolName = cfgJson.optString("schoolName", ""),
                    teacherName = cfgJson.optString("teacherName", ""),
                    className = cfgJson.optString("className", ""),
                    firstMonday = cfgJson.optString("firstMonday", ""),
                    term = cfgJson.optString("term", "First Term"),
                    numWeeks = cfgJson.optInt("numWeeks", 12)
                )
            )
        }

        val studentsArr = dataObj.optJSONArray("students")
        if (studentsArr != null) {
            for (i in 0 until studentsArr.length()) {
                val s = studentsArr.optJSONObject(i) ?: continue
                val id = s.optLong("id", 0L)
                studentDao.upsert(
                    StudentEntity(
                        id = id,
                        name = s.optString("name", ""),
                        gender = DateUtils.genderCode(s.optString("gender", "M")),
                        admissionNo = s.optString("admissionNo", ""),
                        joinedDate = s.optString("joinedDate", ""),
                        archived = s.optBoolean("archived", false),
                        archivedDate = s.optString("archivedDate", "")
                    )
                )
            }
        }

        val attArr = dataObj.optJSONArray("attendance")
        if (attArr != null) {
            for (i in 0 until attArr.length()) {
                val a = attArr.optJSONObject(i) ?: continue
                val key = a.optString("key", "")
                val date = a.optString("date", "")
                val session = a.optString("session", "")
                val recJson = a.optJSONObject("records") ?: JSONObject()
                val recMap = LinkedHashMap<Long, String>()
                val keys = recJson.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val sid = k.toLongOrNull() ?: continue
                    recMap[sid] = recJson.optString(k, "")
                }
                if (key.isNotBlank()) {
                    attendanceDao.upsert(
                        AttendanceEntity.fromModel(
                            AttendanceRecord(key = key, date = date, session = session, records = recMap)
                        )
                    )
                }
            }
        }

        val holArr = dataObj.optJSONArray("holidays")
        if (holArr != null) {
            for (i in 0 until holArr.length()) {
                val h = holArr.optJSONObject(i) ?: continue
                val date = h.optString("date", "")
                val name = h.optString("name", "")
                if (date.isNotBlank()) {
                    holidayDao.upsert(HolidayEntity(date = date, name = name))
                }
            }
        }

        setLastBackupNow()
    }

    suspend fun clearAllData() {
        _sandboxOverlay.value = emptyMap()
        _attendanceMode.value = AttendanceMode.LIVE
        studentDao.deleteAll()
        attendanceDao.deleteAll()
        holidayDao.deleteAll()
        prefs.clearAll()
    }
}
