package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.repository.AttendanceRepository
import com.example.ui.navigation.AttendanceAppRoot
import com.example.ui.theme.AttendanceTheme
import com.example.ui.viewmodel.AttendanceViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val db = AppDatabase.getInstance(applicationContext)
        val prefs = PreferencesManager(applicationContext)
        val repository = AttendanceRepository(db, prefs)

        setContent {
            AttendanceTheme {
                val vm: AttendanceViewModel = viewModel(
                    factory = AttendanceViewModel.Factory(repository)
                )
                AttendanceAppRoot(viewModel = vm)
            }
        }
    }
}
