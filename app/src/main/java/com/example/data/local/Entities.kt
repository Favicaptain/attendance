package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.AttendanceRecord
import com.example.data.model.Holiday
import com.example.data.model.Student
import org.json.JSONObject

@Entity(tableName = "students")
data class StudentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val gender: String,
    val admissionNo: String = "",
    val joinedDate: String = "",
    val archived: Boolean = false,
    val archivedDate: String = ""
) {
    fun toModel(): Student = Student(
        id = id,
        name = name,
        gender = gender,
        admissionNo = admissionNo,
        joinedDate = joinedDate,
        archived = archived,
        archivedDate = archivedDate
    )

    companion object {
        fun fromModel(s: Student): StudentEntity = StudentEntity(
            id = s.id,
            name = s.name,
            gender = s.gender,
            admissionNo = s.admissionNo,
            joinedDate = s.joinedDate,
            archived = s.archived,
            archivedDate = s.archivedDate
        )
    }
}

@Entity(tableName = "attendance")
data class AttendanceEntity(
    @PrimaryKey val key: String,
    val date: String,
    val session: String,
    val recordsJson: String
) {
    fun toModel(): AttendanceRecord {
        val map = mutableMapOf<Long, String>()
        try {
            val json = JSONObject(recordsJson)
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val id = k.toLongOrNull() ?: continue
                map[id] = json.optString(k, "")
            }
        } catch (_: Exception) {
        }
        return AttendanceRecord(
            key = key,
            date = date,
            session = session,
            records = map
        )
    }

    companion object {
        fun fromModel(record: AttendanceRecord): AttendanceEntity {
            val json = JSONObject()
            record.records.forEach { (id, status) ->
                json.put(id.toString(), status)
            }
            return AttendanceEntity(
                key = record.key,
                date = record.date,
                session = record.session,
                recordsJson = json.toString()
            )
        }
    }
}

@Entity(tableName = "holidays")
data class HolidayEntity(
    @PrimaryKey val date: String,
    val name: String
) {
    fun toModel(): Holiday = Holiday(date = date, name = name)

    companion object {
        fun fromModel(h: Holiday): HolidayEntity = HolidayEntity(date = h.date, name = h.name)
    }
}
