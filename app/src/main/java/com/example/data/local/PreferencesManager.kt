package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.TermConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "attendance_prefs")

class PreferencesManager(private val context: Context) {
    private object Keys {
        val SCHOOL_NAME = stringPreferencesKey("school_name")
        val TEACHER_NAME = stringPreferencesKey("teacher_name")
        val CLASS_NAME = stringPreferencesKey("class_name")
        val FIRST_MONDAY = stringPreferencesKey("first_monday")
        val TERM = stringPreferencesKey("term")
        val NUM_WEEKS = intPreferencesKey("num_weeks")
        val LAST_BACKUP_DATE = stringPreferencesKey("last_backup_date")
    }

    val termConfigFlow: Flow<TermConfig?> = context.dataStore.data.map { prefs ->
        val schoolName = prefs[Keys.SCHOOL_NAME] ?: return@map null
        val teacherName = prefs[Keys.TEACHER_NAME] ?: return@map null
        val className = prefs[Keys.CLASS_NAME] ?: return@map null
        val firstMonday = prefs[Keys.FIRST_MONDAY] ?: return@map null
        val term = prefs[Keys.TERM] ?: "First Term"
        val numWeeks = prefs[Keys.NUM_WEEKS] ?: 12
        TermConfig(
            schoolName = schoolName,
            teacherName = teacherName,
            className = className,
            firstMonday = firstMonday,
            term = term,
            numWeeks = numWeeks
        )
    }

    val lastBackupDateFlow: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[Keys.LAST_BACKUP_DATE]
    }

    suspend fun getTermConfig(): TermConfig? = termConfigFlow.first()

    suspend fun saveTermConfig(config: TermConfig) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SCHOOL_NAME] = config.schoolName
            prefs[Keys.TEACHER_NAME] = config.teacherName
            prefs[Keys.CLASS_NAME] = config.className
            prefs[Keys.FIRST_MONDAY] = config.firstMonday
            prefs[Keys.TERM] = config.term
            prefs[Keys.NUM_WEEKS] = config.numWeeks
        }
    }

    suspend fun getLastBackupDate(): String? = lastBackupDateFlow.first()

    suspend fun setLastBackupDate(isoTimestamp: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_BACKUP_DATE] = isoTimestamp
        }
    }

    suspend fun clearAll() {
        context.dataStore.edit { it.clear() }
    }
}
