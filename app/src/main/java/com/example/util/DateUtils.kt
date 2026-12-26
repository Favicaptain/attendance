package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

const val APP_VERSION = "4.0.2"

object DateUtils {
    private val isoFormat get() = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val shortDateFormat get() = SimpleDateFormat("EEE, MMM d, yyyy", Locale.US)
    private val longDateFormat get() = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US)
    private val headerDateFormat get() = SimpleDateFormat("EEEE, MMM d, yyyy", Locale.US)
    private val glanceDateFormat get() = SimpleDateFormat("EEEE, MMM d", Locale.US)
    private val shortDayHeaderFormat get() = SimpleDateFormat("EEE d", Locale.US)
    private val longDayHeaderFormat get() = SimpleDateFormat("EEEE d MMM", Locale.US)
    private val dayNameShortFormat get() = SimpleDateFormat("EEE", Locale.US)

    fun toLocalIso(cal: Calendar): String {
        return isoFormat.format(cal.time)
    }

    fun todayIso(): String {
        return toLocalIso(Calendar.getInstance())
    }

    fun parseIso(dateStr: String?): Calendar? {
        if (dateStr.isNullOrBlank()) return null
        return try {
            val date = isoFormat.apply { isLenient = false }.parse(dateStr.trim()) ?: return null
            Calendar.getInstance().apply {
                time = date
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun isMonday(dateStr: String?): Boolean {
        val cal = parseIso(dateStr) ?: return false
        return cal.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY
    }

    fun isWeekend(dateStr: String?): Boolean {
        val cal = parseIso(dateStr) ?: return false
        val day = cal.get(Calendar.DAY_OF_WEEK)
        return day == Calendar.SATURDAY || day == Calendar.SUNDAY
    }

    fun validateTermConfig(firstMonday: String, numWeeksStr: String): String? {
        if (firstMonday.isBlank()) return "Please pick a date for the first Monday."
        if (!isMonday(firstMonday)) return "The first Monday must actually be a Monday."
        val nw = numWeeksStr.toIntOrNull()
        if (nw == null || nw < 10 || nw > 15) return "Number of weeks must be between 10 and 15."
        return null
    }

    fun formatShortDate(dateStr: String?): String {
        val cal = parseIso(dateStr) ?: return if (dateStr.isNullOrBlank()) "—" else "Invalid date"
        return shortDateFormat.format(cal.time)
    }

    fun formatLongDate(dateStr: String?): String {
        val cal = parseIso(dateStr) ?: return if (dateStr.isNullOrBlank()) "—" else "Invalid date"
        return longDateFormat.format(cal.time)
    }

    fun formatGlanceDate(dateStr: String?): String {
        val cal = parseIso(dateStr) ?: return "Today"
        return glanceDateFormat.format(cal.time)
    }

    fun dayNameShort(dateStr: String?): String {
        val cal = parseIso(dateStr) ?: return "Mon"
        return dayNameShortFormat.format(cal.time).uppercase(Locale.US)
    }

    fun dayOfMonth(dateStr: String?): Int {
        val cal = parseIso(dateStr) ?: return 1
        return cal.get(Calendar.DAY_OF_MONTH)
    }

    fun dayHeaderShort(dateStr: String?): String {
        val cal = parseIso(dateStr) ?: return dateStr.orEmpty()
        return shortDayHeaderFormat.format(cal.time)
    }

    fun dayHeaderLong(dateStr: String?): String {
        val cal = parseIso(dateStr) ?: return dateStr.orEmpty()
        return longDayHeaderFormat.format(cal.time)
    }

    fun calculateTermEndIso(firstMonday: String, numWeeks: Int): String? {
        val cal = parseIso(firstMonday) ?: return null
        cal.add(Calendar.DAY_OF_YEAR, numWeeks * 7 - 1)
        return toLocalIso(cal)
    }

    fun calculateTermInfo(firstMondayStr: String?): Pair<Int, String> {
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val formattedDate = headerDateFormat.format(today.time)
        val first = parseIso(firstMondayStr) ?: return 1 to formattedDate
        val diffDays = ((today.timeInMillis - first.timeInMillis) / (1000L * 60 * 60 * 24)).toInt()
        val weekNum = if (diffDays >= 0) (diffDays / 7) + 1 else 1
        return weekNum to formattedDate
    }

    fun getWeekNumber(dateStr: String?, firstMondayStr: String?, numWeeks: Int): Int? {
        val first = parseIso(firstMondayStr) ?: return null
        val target = parseIso(dateStr) ?: return null
        val diffDays = ((target.timeInMillis - first.timeInMillis) / (1000L * 60 * 60 * 24)).toInt()
        if (diffDays < 0) return null
        val weekNum = (diffDays / 7) + 1
        return if (weekNum > numWeeks) null else weekNum
    }

    fun getWeekdaysInRange(startIso: String, endIso: String, holidaySet: Set<String>): List<String> {
        val start = parseIso(startIso) ?: return emptyList()
        val end = parseIso(endIso) ?: return emptyList()
        val days = mutableListOf<String>()
        val cursor = start.clone() as Calendar
        while (!cursor.after(end)) {
            val ds = toLocalIso(cursor)
            if (!isWeekend(ds) && !holidaySet.contains(ds)) {
                days.add(ds)
            }
            cursor.add(Calendar.DAY_OF_YEAR, 1)
        }
        return days
    }

    fun generateDaysBetween(startIso: String, endIso: String): List<String> {
        val start = parseIso(startIso) ?: return emptyList()
        val end = parseIso(endIso) ?: return emptyList()
        val days = mutableListOf<String>()
        val cursor = start.clone() as Calendar
        while (!cursor.after(end)) {
            days.add(toLocalIso(cursor))
            cursor.add(Calendar.DAY_OF_YEAR, 1)
        }
        return days
    }

    fun getWeekRangeIsos(firstMondayStr: String, weekNumber: Int): Pair<String, String>? {
        val start = parseIso(firstMondayStr) ?: return null
        start.add(Calendar.DAY_OF_YEAR, (weekNumber - 1) * 7)
        val end = start.clone() as Calendar
        end.add(Calendar.DAY_OF_YEAR, 4)
        return toLocalIso(start) to toLocalIso(end)
    }

    fun getWeekDayIsos(firstMondayStr: String, weekNumber: Int): List<String> {
        val start = parseIso(firstMondayStr) ?: return emptyList()
        start.add(Calendar.DAY_OF_YEAR, (weekNumber - 1) * 7)
        return (0 until 5).map { offset ->
            val d = start.clone() as Calendar
            d.add(Calendar.DAY_OF_YEAR, offset)
            toLocalIso(d)
        }
    }

    fun getInitials(name: String?): String {
        if (name.isNullOrBlank()) return "??"
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return "??"
        return parts.map { it.first().uppercaseChar() }.joinToString("").take(2)
    }

    fun normalizeGender(gender: String?): String {
        if (gender.isNullOrBlank()) return "other"
        return when (gender.trim().lowercase(Locale.US)) {
            "m", "male", "boy", "b" -> "male"
            "f", "female", "girl", "g" -> "female"
            else -> "other"
        }
    }

    fun genderCode(gender: String?): String {
        return if (normalizeGender(gender) == "female") "F" else "M"
    }

    fun genderSortRank(gender: String?): Int {
        return when (normalizeGender(gender)) {
            "male" -> 0
            "female" -> 1
            else -> 2
        }
    }
}
