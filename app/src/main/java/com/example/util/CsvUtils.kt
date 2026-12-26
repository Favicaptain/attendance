package com.example.util

import com.example.data.model.AttendanceRecord
import com.example.data.model.AttendanceStatus
import com.example.data.model.CsvStudentPreview
import com.example.data.model.DailyMatrixCell
import com.example.data.model.DailySummaryRow
import com.example.data.model.Student
import com.example.data.model.StudentStats
import com.example.data.model.TermConfig
import com.example.data.model.WeeklyReportData
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class ParsedAttendanceRow(
    val date: String,
    val session: String,
    val studentName: String,
    val status: String
)

data class AttendanceCsvParseResult(
    val rows: List<ParsedAttendanceRow> = emptyList(),
    val unknownNames: List<String> = emptyList(),
    val skippedOutOfTerm: Int = 0,
    val error: String? = null
)

object CsvUtils {
    fun escapeCsv(value: String?): String {
        val v = value ?: ""
        return "\"${v.replace("\"", "\"\"")}\""
    }

    fun parseCsv(text: String): List<List<String>> {
        val lines = mutableListOf<List<String>>()
        var currentLine = mutableListOf<String>()
        val currentField = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val next = if (i + 1 < text.length) text[i + 1] else '\u0000'
            when {
                c == '"' -> {
                    if (inQuotes && next == '"') {
                        currentField.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == ',' && !inQuotes -> {
                    currentLine.add(currentField.toString().trim())
                    currentField.clear()
                }
                c == '\n' && !inQuotes -> {
                    currentLine.add(currentField.toString().trim())
                    if (currentLine.any { it.isNotEmpty() }) lines.add(currentLine)
                    currentLine = mutableListOf()
                    currentField.clear()
                }
                c == '\r' && !inQuotes -> Unit
                else -> currentField.append(c)
            }
            i++
        }
        if (currentField.isNotEmpty() || currentLine.isNotEmpty()) {
            currentLine.add(currentField.toString().trim())
            if (currentLine.any { it.isNotEmpty() }) lines.add(currentLine)
        }
        return lines
    }

    fun parseStudentsCsv(
        csvText: String,
        existingStudents: List<Student>
    ): Pair<List<CsvStudentPreview>, String?> {
        val lines = parseCsv(csvText)
        if (lines.size < 2) {
            return emptyList<CsvStudentPreview>() to "CSV must contain a header and one data row"
        }
        val headers = lines[0].map { it.lowercase(Locale.US).trim() }
        val nameIdx = headers.indexOfFirst { it == "name" }
        val genderIdx = headers.indexOfFirst { it == "gender" }
        val admIdx = headers.indexOfFirst { it == "admissionno" || it == "admission_no" || it == "admission" }
        val joinedIdx = headers.indexOfFirst { it == "joineddate" || it == "joined_date" || it == "joined" }

        if (nameIdx == -1) {
            return emptyList<CsvStudentPreview>() to "CSV must contain a \"name\" column"
        }

        val existingNames = existingStudents.map { it.name.lowercase(Locale.US) }.toMutableSet()
        val parsed = mutableListOf<CsvStudentPreview>()

        for (i in 1 until lines.size) {
            val row = lines[i]
            val name = row.getOrNull(nameIdx)?.trim().orEmpty()
            val rawGender = if (genderIdx != -1) row.getOrNull(genderIdx)?.trim().orEmpty() else ""
            val admissionNo = if (admIdx != -1) row.getOrNull(admIdx)?.trim().orEmpty() else ""
            val joinedDate = if (joinedIdx != -1) row.getOrNull(joinedIdx)?.trim().orEmpty() else ""

            if (name.isNotBlank() && !existingNames.contains(name.lowercase(Locale.US))) {
                val g = if (DateUtils.normalizeGender(rawGender) == "female") "F" else "M"
                parsed.add(CsvStudentPreview(name = name, gender = g, admissionNo = admissionNo, joinedDate = joinedDate))
                existingNames.add(name.lowercase(Locale.US))
            }
        }

        if (parsed.isEmpty()) {
            return emptyList<CsvStudentPreview>() to "No new student data found (duplicates skipped)"
        }
        return parsed to null
    }

    fun parseAttendanceCsv(
        csvText: String,
        config: TermConfig?,
        existingStudents: List<Student>
    ): AttendanceCsvParseResult {
        val lines = parseCsv(csvText)
        if (lines.size < 2) {
            return AttendanceCsvParseResult(error = "CSV must contain a header and one row.")
        }

        val headers = lines[0].map { it.lowercase(Locale.US).trim() }
        val dateIdx = headers.indexOfFirst { it == "date" }
        val sessionIdx = headers.indexOfFirst { it == "session" }
        val nameIdx = headers.indexOfFirst { it == "studentname" || it == "student_name" || it == "name" }
        val statusIdx = headers.indexOfFirst { it == "status" }

        if (dateIdx == -1 || sessionIdx == -1 || nameIdx == -1 || statusIdx == -1) {
            return AttendanceCsvParseResult(error = "CSV must have: date, session, studentName, status")
        }

        val knownNames = existingStudents.map { it.name.lowercase(Locale.US) }.toSet()
        val unknownNames = linkedSetOf<String>()
        val rawRows = mutableListOf<ParsedAttendanceRow>()
        var skippedOutOfTerm = 0

        val termStart = config?.firstMonday?.takeIf { it.isNotBlank() }
        val termEnd = if (config != null && config.firstMonday.isNotBlank()) {
            DateUtils.calculateTermEndIso(config.firstMonday, config.numWeeks)
        } else null

        for (i in 1 until lines.size) {
            val row = lines[i]
            val date = row.getOrNull(dateIdx)?.trim().orEmpty()
            val session = row.getOrNull(sessionIdx)?.trim()?.uppercase(Locale.US).orEmpty()
            val studentName = row.getOrNull(nameIdx)?.trim().orEmpty()
            val status = row.getOrNull(statusIdx)?.trim()?.lowercase(Locale.US).orEmpty()

            if (date.isBlank() || session.isBlank() || studentName.isBlank() || status.isBlank()) continue
            if (session != "AM" && session != "PM") continue
            if (status != "present" && status != "absent") continue
            if (DateUtils.parseIso(date) == null) continue

            if (termStart != null && termEnd != null && (date < termStart || date > termEnd)) {
                skippedOutOfTerm++
                continue
            }

            rawRows.add(ParsedAttendanceRow(date, session, studentName, status))
            if (!knownNames.contains(studentName.lowercase(Locale.US))) {
                unknownNames.add(studentName)
            }
        }

        if (rawRows.isEmpty()) {
            return AttendanceCsvParseResult(
                skippedOutOfTerm = skippedOutOfTerm,
                error = "No valid rows found. $skippedOutOfTerm skipped (outside term)."
            )
        }
        return AttendanceCsvParseResult(
            rows = rawRows,
            unknownNames = unknownNames.toList(),
            skippedOutOfTerm = skippedOutOfTerm
        )
    }

    fun buildSelectedStudentsCsv(
        students: List<Student>,
        attendance: List<AttendanceRecord>
    ): String {
        val sorted = students.sortedWith(
            compareBy<Student> { DateUtils.genderSortRank(it.gender) }.thenBy { it.name }
        )
        val sb = StringBuilder("Name,Gender,Admission No,Date Joined,Present,Absent,Rate\n")
        sorted.forEach { s ->
            var present = 0
            var absent = 0
            var total = 0
            attendance.forEach { rec ->
                if (s.joinedDate.isNotBlank() && rec.date < s.joinedDate) return@forEach
                val st = rec.records[s.id] ?: return@forEach
                total++
                if (st == "present") present++
                else if (st == "absent") absent++
            }
            val rate = if (total > 0) String.format(Locale.US, "%.1f", (present * 100.0) / total) else "0.0"
            sb.append(
                "${escapeCsv(s.name)},${escapeCsv(DateUtils.normalizeGender(s.gender))}," +
                    "${escapeCsv(s.admissionNo)},${escapeCsv(s.joinedDate)},$present,$absent,$rate%\n"
            )
        }
        return sb.toString()
    }

    fun buildSelectedStudentsJson(students: List<Student>): String {
        val sorted = students.sortedWith(
            compareBy<Student> { DateUtils.genderSortRank(it.gender) }.thenBy { it.name }
        )
        val arr = JSONArray()
        sorted.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("gender", s.gender)
                put("admissionNo", s.admissionNo)
                put("joinedDate", s.joinedDate)
                put("archived", s.archived)
                put("archivedDate", s.archivedDate)
            })
        }
        return arr.toString(2)
    }

    fun calculateWeeklyReportList(
        attendance: List<AttendanceRecord>,
        config: TermConfig?,
        students: List<Student>,
        holidaySet: Set<String>
    ): List<WeeklyReportData> {
        if (config == null || config.firstMonday.isBlank()) return emptyList()
        val numWeeks = config.numWeeks.coerceIn(1, 20)
        val activeStudents = students.filter { !it.archived }
        val dayNames = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday")
        val attByKey = attendance.associateBy { it.key }

        val weeks = mutableListOf<WeeklyReportData>()
        for (w in 1..numWeeks) {
            val dayIsos = DateUtils.getWeekDayIsos(config.firstMonday, w)
            val startDate = dayIsos.firstOrNull().orEmpty()
            val endDate = dayIsos.lastOrNull().orEmpty()
            val weekdays = dayIsos.filter { !holidaySet.contains(it) }

            val weekRecords = mutableListOf<AttendanceRecord>()
            weekdays.forEach { ds ->
                attByKey["${ds}_AM"]?.let { weekRecords.add(it) }
                attByKey["${ds}_PM"]?.let { weekRecords.add(it) }
            }

            val statsMap = LinkedHashMap<Long, StudentStats>()
            val presentMap = mutableMapOf<Long, Int>()
            val absentMap = mutableMapOf<Long, Int>()
            val totalMap = mutableMapOf<Long, Int>()
            activeStudents.forEach { s ->
                presentMap[s.id] = 0
                absentMap[s.id] = 0
                totalMap[s.id] = 0
            }

            val dailyByStudent = LinkedHashMap<Long, MutableMap<String, DailyMatrixCell>>()
            activeStudents.forEach { s -> dailyByStudent[s.id] = LinkedHashMap() }

            dayIsos.forEach { ds ->
                val isHolidayDay = holidaySet.contains(ds)
                val amRec = if (isHolidayDay) null else attByKey["${ds}_AM"]
                val pmRec = if (isHolidayDay) null else attByKey["${ds}_PM"]

                activeStudents.forEach { s ->
                    val amStatus = when {
                        isHolidayDay -> AttendanceStatus.HOLIDAY
                        s.joinedDate.isNotBlank() && s.joinedDate > ds -> AttendanceStatus.ABSENT
                        else -> when (amRec?.records?.get(s.id)) {
                            "present" -> AttendanceStatus.PRESENT
                            "absent" -> AttendanceStatus.ABSENT
                            else -> AttendanceStatus.UNMARKED
                        }
                    }
                    val pmStatus = when {
                        isHolidayDay -> AttendanceStatus.HOLIDAY
                        s.joinedDate.isNotBlank() && s.joinedDate > ds -> AttendanceStatus.ABSENT
                        else -> when (pmRec?.records?.get(s.id)) {
                            "present" -> AttendanceStatus.PRESENT
                            "absent" -> AttendanceStatus.ABSENT
                            else -> AttendanceStatus.UNMARKED
                        }
                    }
                    dailyByStudent[s.id]?.set(ds, DailyMatrixCell(amStatus, pmStatus))
                }
            }

            var totalPresent = 0
            var totalAbsent = 0
            var totalSessions = 0

            weekdays.forEach { ds ->
                val amRec = attByKey["${ds}_AM"]
                val pmRec = attByKey["${ds}_PM"]
                activeStudents.forEach { s ->
                    if (s.joinedDate.isNotBlank() && s.joinedDate > ds) {
                        absentMap[s.id] = (absentMap[s.id] ?: 0) + 2
                        totalMap[s.id] = (totalMap[s.id] ?: 0) + 2
                        totalAbsent += 2
                        totalSessions += 2
                        return@forEach
                    }
                    val amStatus = amRec?.records?.get(s.id)
                    val pmStatus = pmRec?.records?.get(s.id)
                    if (amStatus == "present") {
                        presentMap[s.id] = (presentMap[s.id] ?: 0) + 1
                        totalPresent++
                    } else if (amStatus == "absent") {
                        absentMap[s.id] = (absentMap[s.id] ?: 0) + 1
                        totalAbsent++
                    }
                    if (amStatus != null) {
                        totalMap[s.id] = (totalMap[s.id] ?: 0) + 1
                        totalSessions++
                    }

                    if (pmStatus == "present") {
                        presentMap[s.id] = (presentMap[s.id] ?: 0) + 1
                        totalPresent++
                    } else if (pmStatus == "absent") {
                        absentMap[s.id] = (absentMap[s.id] ?: 0) + 1
                        totalAbsent++
                    }
                    if (pmStatus != null) {
                        totalMap[s.id] = (totalMap[s.id] ?: 0) + 1
                        totalSessions++
                    }
                }
            }

            activeStudents.forEach { s ->
                val p = presentMap[s.id] ?: 0
                val a = absentMap[s.id] ?: 0
                val t = totalMap[s.id] ?: 0
                val rate = if (t > 0) (p * 100.0) / t else 0.0
                statsMap[s.id] = StudentStats(present = p, absent = a, total = t, rate = rate)
            }

            var weekTotalAm = 0
            var weekTotalPm = 0
            var weekTotalAll = 0
            val summaries = dayIsos.mapIndexed { idx, ds ->
                val amPresent = attByKey["${ds}_AM"]?.records?.values?.count { it == "present" } ?: 0
                val pmPresent = attByKey["${ds}_PM"]?.records?.values?.count { it == "present" } ?: 0
                val tot = amPresent + pmPresent
                weekTotalAm += amPresent
                weekTotalPm += pmPresent
                weekTotalAll += tot
                DailySummaryRow(
                    dayName = dayNames.getOrElse(idx) { "Day ${idx + 1}" },
                    amPresent = amPresent,
                    pmPresent = pmPresent,
                    totalPresent = tot
                )
            }

            val weekRate = if (totalSessions > 0) (totalPresent * 100.0) / totalSessions else 0.0
            val uniqueDays = weekRecords.map { it.date }.toSet().size

            weeks.add(
                WeeklyReportData(
                    weekNumber = w,
                    startDate = startDate,
                    endDate = endDate,
                    daysMarked = uniqueDays,
                    totalPresent = totalPresent,
                    totalAbsent = totalAbsent,
                    totalSessions = totalSessions,
                    rate = weekRate,
                    dayIsos = dayIsos,
                    dailySummaries = summaries,
                    weekTotalAm = weekTotalAm,
                    weekTotalPm = weekTotalPm,
                    weekTotalAll = weekTotalAll,
                    studentStats = statsMap,
                    dailyByStudent = dailyByStudent
                )
            )
        }
        return weeks
    }

    fun buildTermlyExport(
        format: String,
        config: TermConfig,
        students: List<Student>,
        attendance: List<AttendanceRecord>,
        holidaySet: Set<String>,
        startDate: String,
        endDate: String
    ): Pair<String, String> {
        val now = DateUtils.todayIso()
        val numWeeks = config.numWeeks.coerceIn(1, 20)
        val activeStudents = students.filter { !it.archived }.sortedWith(
            compareBy<Student> { DateUtils.genderSortRank(it.gender) }.thenBy { it.name }
        )
        val filteredAttendance = if (startDate.isNotBlank() && endDate.isNotBlank()) {
            attendance.filter { it.date >= startDate && it.date <= endDate }
        } else attendance

        val termDays = if (startDate.isNotBlank() && endDate.isNotBlank()) {
            DateUtils.getWeekdaysInRange(startDate, endDate, holidaySet)
        } else emptyList()

        val markedDatesByStudent = mutableMapOf<Long, MutableSet<String>>()
        filteredAttendance.forEach { record ->
            record.records.keys.forEach { sid ->
                markedDatesByStudent.getOrPut(sid) { mutableSetOf() }.add(record.date)
            }
        }

        val weeklyCounts = mutableMapOf<Long, IntArray>()
        val totalMap = mutableMapOf<Long, Int>()
        val presentMap = mutableMapOf<Long, Int>()
        val absentMap = mutableMapOf<Long, Int>()

        activeStudents.forEach { s ->
            weeklyCounts[s.id] = IntArray(numWeeks + 1)
            totalMap[s.id] = 0
            presentMap[s.id] = 0
            absentMap[s.id] = 0
        }

        filteredAttendance.forEach { record ->
            val wk = DateUtils.getWeekNumber(record.date, config.firstMonday, numWeeks) ?: return@forEach
            record.records.forEach { (sid, status) ->
                val arr = weeklyCounts[sid] ?: return@forEach
                if (status == "present") {
                    arr[wk] = arr[wk] + 1
                    presentMap[sid] = (presentMap[sid] ?: 0) + 1
                    totalMap[sid] = (totalMap[sid] ?: 0) + 1
                } else if (status == "absent") {
                    absentMap[sid] = (absentMap[sid] ?: 0) + 1
                    totalMap[sid] = (totalMap[sid] ?: 0) + 1
                }
            }
        }

        activeStudents.forEach { s ->
            if (s.joinedDate.isBlank()) return@forEach
            val marked = markedDatesByStudent[s.id] ?: emptySet()
            termDays.forEach { d ->
                if (s.joinedDate > d && !marked.contains(d)) {
                    absentMap[s.id] = (absentMap[s.id] ?: 0) + 2
                    totalMap[s.id] = (totalMap[s.id] ?: 0) + 2
                }
            }
        }

        if (format == "csv") {
            val sb = StringBuilder("Name,Gender,Admission No")
            for (w in 1..numWeeks) sb.append(",Week $w")
            sb.append(",Sessions Present,Total Marked,Total Absent\n")
            activeStudents.forEach { s ->
                val arr = weeklyCounts[s.id] ?: IntArray(numWeeks + 1)
                sb.append("${escapeCsv(s.name)},${escapeCsv(DateUtils.normalizeGender(s.gender))},${escapeCsv(s.admissionNo)}")
                for (w in 1..numWeeks) sb.append(",${arr[w]}")
                sb.append(",${presentMap[s.id] ?: 0},${totalMap[s.id] ?: 0},${absentMap[s.id] ?: 0}\n")
            }
            return sb.toString() to "termly_weekly_breakdown_$now.csv"
        } else {
            val arr = JSONArray()
            activeStudents.forEach { s ->
                val weeksArr = weeklyCounts[s.id] ?: IntArray(numWeeks + 1)
                val weeksObj = JSONObject()
                for (w in 1..numWeeks) weeksObj.put("week$w", weeksArr[w])
                arr.put(JSONObject().apply {
                    put("name", s.name)
                    put("gender", DateUtils.normalizeGender(s.gender))
                    put("admissionNo", s.admissionNo)
                    put("joinedDate", s.joinedDate)
                    put("weeklyPresent", weeksObj)
                    put("sessionsPresent", presentMap[s.id] ?: 0)
                    put("totalMarked", totalMap[s.id] ?: 0)
                    put("totalAbsent", absentMap[s.id] ?: 0)
                })
            }
            return arr.toString(2) to "termly_weekly_breakdown_$now.json"
        }
    }

    fun buildWeeklyExport(
        format: String,
        config: TermConfig,
        week: WeeklyReportData,
        students: List<Student>,
        sortBy: String
    ): Pair<String, String> {
        val now = DateUtils.todayIso()
        val activeStudents = students.filter { !it.archived }
        val sorted = when (sortBy) {
            "name" -> activeStudents.sortedBy { it.name }
            "gender" -> activeStudents.sortedWith(
                compareBy<Student> { DateUtils.genderSortRank(it.gender) }.thenBy { it.name }
            )
            else -> activeStudents.sortedByDescending { week.studentStats[it.id]?.rate ?: 0.0 }
        }

        if (format == "csv") {
            val lines = mutableListOf<String>()
            lines.add("Weekly Attendance Analysis")
            lines.add("Week,${week.weekNumber}")
            lines.add("Period,${escapeCsv(week.startDate)} to ${escapeCsv(week.endDate)}")
            lines.add("Class,${escapeCsv(config.className)}")
            lines.add("Term,${escapeCsv(config.term)}")
            lines.add("")
            lines.add("Daily Attendance Matrix")
            val header = mutableListOf("Name", "Gender")
            week.dayIsos.forEach { ds ->
                val lbl = DateUtils.dayHeaderShort(ds)
                header.add("$lbl AM")
                header.add("$lbl PM")
            }
            header.addAll(listOf("Present", "Absent", "Total", "Rate %"))
            lines.add(header.joinToString(","))

            fun letterCsv(st: AttendanceStatus): String = when (st) {
                AttendanceStatus.PRESENT -> "P"
                AttendanceStatus.ABSENT -> "A"
                AttendanceStatus.HOLIDAY -> "H"
                AttendanceStatus.UNMARKED -> "-"
            }

            sorted.forEach { s ->
                val st = week.studentStats[s.id] ?: StudentStats()
                val daily = week.dailyByStudent[s.id].orEmpty()
                val row = mutableListOf(escapeCsv(s.name), DateUtils.normalizeGender(s.gender))
                week.dayIsos.forEach { ds ->
                    val cell = daily[ds] ?: DailyMatrixCell(AttendanceStatus.UNMARKED, AttendanceStatus.UNMARKED)
                    row.add(letterCsv(cell.am))
                    row.add(letterCsv(cell.pm))
                }
                val rateStr = if (st.total > 0) String.format(Locale.US, "%.1f", st.rate) else "0.0"
                row.addAll(listOf(st.present.toString(), st.absent.toString(), st.total.toString(), rateStr))
                lines.add(row.joinToString(","))
            }

            lines.add("")
            lines.add("Daily Present Summary")
            lines.add("Day,AM Present,PM Present,Total Present")
            week.dailySummaries.forEach { d ->
                lines.add("${d.dayName},${d.amPresent},${d.pmPresent},${d.totalPresent}")
            }
            lines.add("Week Total,${week.weekTotalAm},${week.weekTotalPm},${week.weekTotalAll}")

            return lines.joinToString("\n") to "weekly_daily_analysis_week${week.weekNumber}_$now.csv"
        } else {
            val studentsArr = JSONArray()
            sorted.forEach { s ->
                val st = week.studentStats[s.id] ?: StudentStats()
                val daily = week.dailyByStudent[s.id].orEmpty()
                val dailyObj = JSONObject()
                week.dayIsos.forEach { ds ->
                    val cell = daily[ds] ?: DailyMatrixCell(AttendanceStatus.UNMARKED, AttendanceStatus.UNMARKED)
                    dailyObj.put(ds, JSONObject().apply {
                        put("am", cell.am.value)
                        put("pm", cell.pm.value)
                        put("dayLabel", DateUtils.dayHeaderLong(ds))
                    })
                }
                studentsArr.put(JSONObject().apply {
                    put("name", s.name)
                    put("gender", DateUtils.normalizeGender(s.gender))
                    put("present", st.present)
                    put("absent", st.absent)
                    put("total", st.total)
                    put("rate", if (st.total > 0) String.format(Locale.US, "%.1f", st.rate).toDouble() else 0.0)
                    put("daily", dailyObj)
                })
            }

            val daysArr = JSONArray()
            week.dayIsos.forEach { ds ->
                daysArr.put(JSONObject().apply {
                    put("iso", ds)
                    put("label", DateUtils.dayHeaderLong(ds))
                })
            }

            val dailyDaysArr = JSONArray()
            week.dailySummaries.forEach { d ->
                dailyDaysArr.put(JSONObject().apply {
                    put("day", d.dayName)
                    put("am", d.amPresent)
                    put("pm", d.pmPresent)
                    put("total", d.totalPresent)
                })
            }

            val root = JSONObject().apply {
                put("week", week.weekNumber)
                put("startDate", week.startDate)
                put("endDate", week.endDate)
                put("className", config.className)
                put("term", config.term)
                put("days", daysArr)
                put("students", studentsArr)
                put("dailySummary", JSONObject().apply {
                    put("days", dailyDaysArr)
                    put("weekTotalAM", week.weekTotalAm)
                    put("weekTotalPM", week.weekTotalPm)
                    put("weekTotalAll", week.weekTotalAll)
                })
            }
            return root.toString(2) to "weekly_daily_analysis_week${week.weekNumber}_$now.json"
        }
    }

    fun buildDailyExport(
        format: String,
        dailyDate: String,
        students: List<Student>,
        attendance: List<AttendanceRecord>
    ): Pair<String, String> {
        val amRecords = attendance.find { it.key == "${dailyDate}_AM" }?.records.orEmpty()
        val pmRecords = attendance.find { it.key == "${dailyDate}_PM" }?.records.orEmpty()
        val sorted = students.filter { !it.archived }.sortedWith(
            compareBy<Student> { DateUtils.genderSortRank(it.gender) }.thenBy { it.name }
        )

        fun statusFor(s: Student, isAm: Boolean): String {
            if (s.joinedDate.isNotBlank() && s.joinedDate > dailyDate) return "absent"
            val map = if (isAm) amRecords else pmRecords
            return map[s.id] ?: "—"
        }

        return if (format == "csv") {
            val sb = StringBuilder("Name,Gender,AM,PM\n")
            sorted.forEach { s ->
                sb.append("${escapeCsv(s.name)},${escapeCsv(DateUtils.normalizeGender(s.gender))},${escapeCsv(statusFor(s, true))},${escapeCsv(statusFor(s, false))}\n")
            }
            sb.toString() to "daily_report_$dailyDate.csv"
        } else {
            val arr = JSONArray()
            sorted.forEach { s ->
                arr.put(JSONObject().apply {
                    put("name", s.name)
                    put("gender", DateUtils.normalizeGender(s.gender))
                    put("am", statusFor(s, true))
                    put("pm", statusFor(s, false))
                })
            }
            arr.toString(2) to "daily_report_$dailyDate.json"
        }
    }
}
