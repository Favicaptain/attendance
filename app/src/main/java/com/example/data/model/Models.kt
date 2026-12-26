package com.example.data.model

enum class AttendanceMode {
    LIVE,
    SANDBOX
}

enum class SessionType(val code: String) {
    AM("AM"),
    PM("PM")
}

enum class AttendanceStatus(val value: String, val letter: String) {
    PRESENT("present", "P"),
    ABSENT("absent", "A"),
    HOLIDAY("holiday", "H"),
    UNMARKED("unmarked", "·")
}

data class TermConfig(
    val schoolName: String,
    val teacherName: String,
    val className: String,
    val firstMonday: String,
    val term: String,
    val numWeeks: Int
)

data class Student(
    val id: Long = 0L,
    val name: String,
    val gender: String, // "M" or "F"
    val admissionNo: String = "",
    val joinedDate: String = "",
    val archived: Boolean = false,
    val archivedDate: String = ""
)

data class AttendanceRecord(
    val key: String, // "${date}_${session}"
    val date: String,
    val session: String, // "AM" or "PM"
    val records: Map<Long, String> // studentId -> "present" | "absent"
)

data class Holiday(
    val date: String, // "yyyy-MM-dd"
    val name: String
)

data class StudentStats(
    val present: Int = 0,
    val absent: Int = 0,
    val total: Int = 0,
    val rate: Double = 0.0
)

data class StudentWithStats(
    val student: Student,
    val stats: StudentStats
)

data class DailyMatrixCell(
    val am: AttendanceStatus,
    val pm: AttendanceStatus
)

data class DailySummaryRow(
    val dayName: String,
    val amPresent: Int,
    val pmPresent: Int,
    val totalPresent: Int
)

data class WeeklyReportData(
    val weekNumber: Int,
    val startDate: String,
    val endDate: String,
    val daysMarked: Int,
    val totalPresent: Int,
    val totalAbsent: Int,
    val totalSessions: Int,
    val rate: Double,
    val dayIsos: List<String>,
    val dailySummaries: List<DailySummaryRow>,
    val weekTotalAm: Int,
    val weekTotalPm: Int,
    val weekTotalAll: Int,
    val studentStats: Map<Long, StudentStats>,
    val dailyByStudent: Map<Long, Map<String, DailyMatrixCell>>
)

data class CsvStudentPreview(
    val name: String,
    val gender: String,
    val admissionNo: String,
    val joinedDate: String
)
