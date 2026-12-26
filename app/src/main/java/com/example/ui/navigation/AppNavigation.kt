package com.example.ui.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.components.AppTopHeader
import com.example.ui.components.SandboxModeDialog
import com.example.ui.components.SetupTermModal
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.HolidaysScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RegisterScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.StudentsScreen
import com.example.ui.viewmodel.AttendanceViewModel

sealed class AppDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val testTag: String
) {
    data object Dashboard : AppDestination("dashboard", "Home", Icons.Rounded.Dashboard, "nav_dashboard")
    data object Register : AppDestination("register", "Register", Icons.AutoMirrored.Rounded.FactCheck, "nav_register")
    data object Students : AppDestination("students", "Students", Icons.Rounded.Groups, "nav_students")
    data object Holidays : AppDestination("holiday", "Holidays", Icons.Rounded.EventBusy, "nav_holidays")
    data object Reports : AppDestination("reports", "Reports", Icons.Rounded.Assessment, "nav_reports")
    data object Profile : AppDestination("profile", "Profile", Icons.Rounded.Person, "nav_profile")

    companion object {
        val all = listOf(Dashboard, Register, Students, Holidays, Reports, Profile)
    }
}

@Composable
fun AttendanceAppRoot(viewModel: AttendanceViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }
    var showSandboxDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.toastFlow.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                AppTopHeader(
                    config = uiState.termConfig,
                    attendanceMode = uiState.attendanceMode,
                    sandboxOverlaySize = uiState.sandboxOverlaySize,
                    onModePillClick = { showSandboxDialog = true },
                    onAvatarClick = { navigateTo(AppDestination.Profile.route) }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        AppDestination.all.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = dest.icon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = dest.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                alwaysShowLabel = true,
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        AppDestination.all.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = dest.icon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = AppDestination.Dashboard.route,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(AppDestination.Dashboard.route) {
                            DashboardScreen(
                                uiState = uiState,
                                onOpenRegisterWithSession = { session ->
                                    viewModel.setPendingRegisterSession(session)
                                    navigateTo(AppDestination.Register.route)
                                },
                                onOpenSandboxMenu = { showSandboxDialog = true }
                            )
                        }
                        composable(AppDestination.Register.route) {
                            RegisterScreen(
                                uiState = uiState,
                                viewModel = viewModel,
                                onOpenSandboxMenu = { showSandboxDialog = true }
                            )
                        }
                        composable(AppDestination.Students.route) {
                            StudentsScreen(
                                uiState = uiState,
                                viewModel = viewModel
                            )
                        }
                        composable(AppDestination.Holidays.route) {
                            HolidaysScreen(
                                uiState = uiState,
                                viewModel = viewModel
                            )
                        }
                        composable(AppDestination.Reports.route) {
                            ReportsScreen(
                                uiState = uiState,
                                viewModel = viewModel,
                                onOpenSandboxMenu = { showSandboxDialog = true }
                            )
                        }
                        composable(AppDestination.Profile.route) {
                            ProfileScreen(
                                uiState = uiState,
                                viewModel = viewModel
                            )
                        }
                    }
                }
            }
        }
    }

    if (!uiState.isLoading && uiState.termConfig == null) {
        SetupTermModal(
            onDismissBlocked = true,
            initialConfig = null,
            onSave = { config ->
                viewModel.saveTermConfig(config, isInitialSetup = true)
            }
        )
    }

    if (showSandboxDialog) {
        SandboxModeDialog(
            mode = uiState.attendanceMode,
            overlaySize = uiState.sandboxOverlaySize,
            onDismiss = { showSandboxDialog = false },
            onEnterSandbox = { viewModel.enterSandboxMode() },
            onMergeToLive = { viewModel.mergeSandboxToLive() },
            onDiscardSandbox = { viewModel.discardSandbox() }
        )
    }
}
