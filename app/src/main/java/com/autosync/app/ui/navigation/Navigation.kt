package com.autosync.app.ui.navigation

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.autosync.app.ui.components.DriveFolderPickerDialog
import com.autosync.app.ui.screen.HomeScreen
import com.autosync.app.ui.screen.SettingsScreen
import com.autosync.app.ui.viewmodel.MainViewModel

sealed class Screen(val route: String) {
    object Home : Screen("home")
    object Settings : Screen("settings")
}

@Composable
fun AutoSyncNavigation(
    viewModel: MainViewModel = hiltViewModel(),
    onRequestFolderPicker: () -> Unit,
    onRequestGoogleSignIn: () -> Unit,
) {
    val navController = rememberNavController()
    val context = LocalContext.current

    val syncState by viewModel.syncState.collectAsState()
    val config by viewModel.config.collectAsState()
    val isSyncEnabled by viewModel.isSyncEnabled.collectAsState()
    val queueCount by viewModel.queueCount.collectAsState()
    val isBatteryOptimized by viewModel.isBatteryOptimized.collectAsState()
    val recentLogs by viewModel.recentLogs.collectAsState()

    // Google Account state
    val accountEmail by viewModel.accountEmail.collectAsState()
    val showGoogleSignIn by viewModel.showGoogleSignIn.collectAsState()

    // Drive folder picker state
    val showDriveFolderPicker by viewModel.showDriveFolderPicker.collectAsState()
    val driveFolders by viewModel.driveFolders.collectAsState()
    val currentDrivePath by viewModel.currentDrivePath.collectAsState()
    val isDriveLoading by viewModel.isDriveLoading.collectAsState()

    // Error state
    val errorMessage by viewModel.errorMessage.collectAsState()

    // Handle Google Sign-In request
    LaunchedEffect(showGoogleSignIn) {
        if (showGoogleSignIn) {
            onRequestGoogleSignIn()
        }
    }

    // Show error message as Toast
    LaunchedEffect(errorMessage) {
        errorMessage?.let { message ->
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            viewModel.clearError()
        }
    }

    // Drive Folder Picker Dialog
    if (showDriveFolderPicker) {
        DriveFolderPickerDialog(
            folders = driveFolders,
            currentPath = currentDrivePath,
            isLoading = isDriveLoading,
            onNavigateToFolder = viewModel::navigateToFolder,
            onNavigateUp = viewModel::navigateUp,
            onSelectCurrentFolder = viewModel::selectCurrentFolder,
            onDismiss = viewModel::dismissDriveFolderPicker
        )
    }

    NavHost(
        navController = navController,
        startDestination = Screen.Home.route
    ) {
        composable(Screen.Home.route) {
            HomeScreen(
                syncState = syncState,
                isSyncEnabled = isSyncEnabled,
                queueCount = queueCount,
                isBatteryOptimized = isBatteryOptimized,
                recentLogs = recentLogs,
                onStartSync = viewModel::startSync,
                onStopSync = viewModel::stopSync,
                onSyncNow = viewModel::syncNow,
                onPauseSync = viewModel::pauseSync,
                onResumeSync = viewModel::resumeSync,
                onOpenBatterySettings = viewModel::openBatteryOptimizationSettings,
                onOpenSettings = { navController.navigate(Screen.Settings.route) }
            )
        }

        composable(Screen.Settings.route) {
            SettingsScreen(
                config = config,
                accountEmail = accountEmail,
                onNavigateBack = { navController.popBackStack() },
                onSelectFolder = onRequestFolderPicker,
                onSelectDriveFolder = viewModel::requestDriveFolderPicker,
                onConnectAccount = viewModel::requestGoogleSignIn,
                onDisconnectAccount = viewModel::signOut,
                onUpdateSyncMode = viewModel::updateSyncMode,
                onUpdateInterval = viewModel::updateSyncInterval,
                onUpdateConflictStrategy = viewModel::updateConflictStrategy,
                onUpdateBatteryFriendlyMode = viewModel::updateBatteryFriendlyMode
            )
        }
    }
}
