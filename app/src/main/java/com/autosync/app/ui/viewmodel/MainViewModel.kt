package com.autosync.app.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autosync.adapter.drive.DriveAdapter
import com.autosync.adapter.drive.DriveServiceFactory
import com.autosync.adapter.local.LocalFileAdapter
import com.autosync.app.auth.GoogleAuthManager
import com.autosync.app.auth.SignInResult
import com.autosync.app.scheduler.SyncScheduler
import com.autosync.app.ui.model.DriveFolder
import com.autosync.core.logging.SyncLogEvent
import com.autosync.core.logging.SyncLogger
import com.autosync.core.model.Conflict
import com.autosync.core.model.ConflictStrategy
import com.autosync.core.model.SyncConfig
import com.autosync.core.model.SyncInterval
import com.autosync.core.model.SyncMode
import com.autosync.core.model.SyncState
import com.autosync.core.sync.SyncCoordinator
import com.autosync.core.sync.SyncStateStore
import com.autosync.data.preferences.SyncPreferences
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val syncCoordinator: SyncCoordinator,
    private val syncStateStore: SyncStateStore,
    private val syncScheduler: SyncScheduler,
    private val localAdapter: LocalFileAdapter,
    private val syncLogger: SyncLogger,
    private val googleAuthManager: GoogleAuthManager,
    private val driveServiceFactory: DriveServiceFactory,
    private val driveAdapter: DriveAdapter,
    private val syncPreferences: SyncPreferences,
) : ViewModel() {

    // Sync state
    val syncState: StateFlow<SyncState> = syncCoordinator.syncState
        .stateIn(viewModelScope, SharingStarted.Eagerly, SyncState.IDLE)

    // Config state
    private val _config = MutableStateFlow<SyncConfig?>(null)
    val config: StateFlow<SyncConfig?> = _config.asStateFlow()

    // Queue count
    val queueCount: StateFlow<Int> = syncStateStore.observeQueueCount()
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    // Conflicts
    val conflicts: StateFlow<List<Conflict>> = syncStateStore.observeUnresolvedConflicts()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Sync enabled
    private val _isSyncEnabled = MutableStateFlow(false)
    val isSyncEnabled: StateFlow<Boolean> = _isSyncEnabled.asStateFlow()

    // Recent logs
    private val _recentLogs = MutableStateFlow<List<SyncLogEvent>>(emptyList())
    val recentLogs: StateFlow<List<SyncLogEvent>> = _recentLogs.asStateFlow()

    // Battery optimization status
    private val _isBatteryOptimized = MutableStateFlow(true)
    val isBatteryOptimized: StateFlow<Boolean> = _isBatteryOptimized.asStateFlow()

    // UI state
    private val _showFolderPicker = MutableStateFlow(false)
    val showFolderPicker: StateFlow<Boolean> = _showFolderPicker.asStateFlow()

    // Google Account state
    private val _accountEmail = MutableStateFlow<String?>(null)
    val accountEmail: StateFlow<String?> = _accountEmail.asStateFlow()

    private val _showGoogleSignIn = MutableStateFlow(false)
    val showGoogleSignIn: StateFlow<Boolean> = _showGoogleSignIn.asStateFlow()

    // Drive folder picker state
    private val _showDriveFolderPicker = MutableStateFlow(false)
    val showDriveFolderPicker: StateFlow<Boolean> = _showDriveFolderPicker.asStateFlow()

    private val _driveFolders = MutableStateFlow<List<DriveFolder>>(emptyList())
    val driveFolders: StateFlow<List<DriveFolder>> = _driveFolders.asStateFlow()

    private val _currentDrivePath = MutableStateFlow<List<DriveFolder>>(emptyList())
    val currentDrivePath: StateFlow<List<DriveFolder>> = _currentDrivePath.asStateFlow()

    private val _isDriveLoading = MutableStateFlow(false)
    val isDriveLoading: StateFlow<Boolean> = _isDriveLoading.asStateFlow()

    // Error message state
    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun clearError() {
        _errorMessage.value = null
    }

    init {
        initializeOnStartup()
    }

    private fun initializeOnStartup() {
        viewModelScope.launch {
            // Load config first
            val config = syncStateStore.getConfig()
            _config.value = config
            _isSyncEnabled.value = syncScheduler.isScheduled()

            // Load account email
            val email = syncPreferences.getAccountEmail()
            _accountEmail.value = email

            // Initialize LocalFileAdapter with saved URI
            config?.localFolderUri?.let { uriString ->
                try {
                    val uri = Uri.parse(uriString)
                    localAdapter.setRootUri(uri)
                } catch (e: Exception) {
                    // URI might be invalid or permission revoked
                }
            }

            // Initialize DriveAdapter if authenticated
            if (email != null && config?.driveFolderId != null) {
                try {
                    withContext(Dispatchers.IO) {
                        driveServiceFactory.ensureServiceCreated(email)
                        driveServiceFactory.initializeAdapter(driveAdapter, config.driveFolderId!!)
                    }
                } catch (e: Exception) {
                    // Handle initialization error silently
                }
            }

            // Load other data
            checkBatteryOptimization()
            loadRecentLogs()
        }
    }

    private fun loadRecentLogs() {
        viewModelScope.launch {
            _recentLogs.value = syncLogger.getRecentEvents(50)
        }
    }

    private fun checkBatteryOptimization() {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        _isBatteryOptimized.value = !powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openBatteryOptimizationSettings() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun requestFolderPicker() {
        _showFolderPicker.value = true
    }

    fun dismissFolderPicker() {
        _showFolderPicker.value = false
    }

    fun onFolderSelected(uri: Uri) {
        // Take persistable permission
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )

        // Set on local adapter
        localAdapter.setRootUri(uri)

        // Update config
        viewModelScope.launch {
            val current = _config.value ?: createDefaultConfig()
            val updated = current.copy(localFolderUri = uri.toString())
            saveConfig(updated)
        }

        _showFolderPicker.value = false
    }

    fun saveConfig(config: SyncConfig) {
        viewModelScope.launch {
            syncStateStore.saveConfig(config)
            _config.value = config
        }
    }

    fun updateSyncMode(mode: SyncMode) {
        val current = _config.value ?: createDefaultConfig()
        saveConfig(current.copy(mode = mode))
    }

    fun updateSyncInterval(interval: SyncInterval) {
        val current = _config.value ?: createDefaultConfig()
        saveConfig(current.copy(interval = interval))
    }

    fun updateConflictStrategy(strategy: ConflictStrategy) {
        val current = _config.value ?: createDefaultConfig()
        saveConfig(current.copy(conflictStrategy = strategy))
    }

    fun updateBatteryFriendlyMode(enabled: Boolean) {
        val current = _config.value ?: createDefaultConfig()
        saveConfig(current.copy(batteryFriendlyMode = enabled))
    }

    fun startSync() {
        viewModelScope.launch {
            // Validate configuration before starting
            val config = _config.value

            if (_accountEmail.value == null) {
                _errorMessage.value = "Please sign in to Google Drive first"
                return@launch
            }

            if (config?.localFolderUri == null) {
                _errorMessage.value = "Please select a local folder first"
                return@launch
            }

            if (config.driveFolderId == null) {
                _errorMessage.value = "Please select a Google Drive folder first"
                return@launch
            }

            // Ensure DriveAdapter is initialized before starting
            try {
                val email = _accountEmail.value!!
                withContext(Dispatchers.IO) {
                    driveServiceFactory.ensureServiceCreated(email)
                    driveServiceFactory.initializeAdapter(driveAdapter, config.driveFolderId!!)
                }
            } catch (e: Exception) {
                _errorMessage.value = "Failed to initialize Drive: ${e.message}"
                return@launch
            }

            syncScheduler.startScheduling()
            _isSyncEnabled.value = true
        }
    }

    fun stopSync() {
        syncScheduler.stopScheduling()
        _isSyncEnabled.value = false
    }

    fun syncNow() {
        syncScheduler.syncNow()
    }

    fun pauseSync() {
        syncCoordinator.pause()
    }

    fun resumeSync() {
        viewModelScope.launch {
            syncCoordinator.resume()
        }
    }

    fun cancelSync() {
        syncCoordinator.cancel()
    }

    fun refreshLogs() {
        loadRecentLogs()
    }

    // ==================== Google Sign-In Methods ====================

    fun requestGoogleSignIn() {
        _showGoogleSignIn.value = true
    }

    fun getGoogleSignInIntent(): Intent = googleAuthManager.getSignInIntent()

    fun handleGoogleSignInResult(data: Intent?) {
        viewModelScope.launch {
            _showGoogleSignIn.value = false

            when (val result = googleAuthManager.parseSignInResult(data)) {
                is SignInResult.Success -> {
                    val account = result.account
                    if (account != null && account.email != null) {
                        syncPreferences.setAccountEmail(account.email)
                        _accountEmail.value = account.email
                        // Initialize Drive service
                        try {
                            withContext(Dispatchers.IO) {
                                driveServiceFactory.ensureServiceCreated(account.email!!)
                            }
                        } catch (e: Exception) {
                            _errorMessage.value = "Failed to initialize Drive service: ${e.message}"
                        }
                    }
                }
                is SignInResult.Error -> {
                    _errorMessage.value = result.message
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            googleAuthManager.signOut {
                // Sign out completed
            }
            syncPreferences.setAccountEmail(null)
            _accountEmail.value = null
            driveServiceFactory.clearService()
            // Clear drive folder selection
            val current = _config.value ?: createDefaultConfig()
            saveConfig(current.copy(driveFolderId = null))
        }
    }

    // ==================== Drive Folder Picker Methods ====================

    fun requestDriveFolderPicker() {
        if (_accountEmail.value == null) {
            // Prompt sign-in first
            requestGoogleSignIn()
            return
        }
        _showDriveFolderPicker.value = true
        _currentDrivePath.value = emptyList()
        loadDriveFolders("root")
    }

    fun dismissDriveFolderPicker() {
        _showDriveFolderPicker.value = false
        _driveFolders.value = emptyList()
        _currentDrivePath.value = emptyList()
    }

    fun loadDriveFolders(parentId: String) {
        viewModelScope.launch {
            _isDriveLoading.value = true
            try {
                val email = _accountEmail.value ?: run {
                    _errorMessage.value = "Not signed in to Google"
                    return@launch
                }

                // Ensure service is created
                withContext(Dispatchers.IO) {
                    driveServiceFactory.ensureServiceCreated(email)
                }

                // List folders using DriveServiceFactory
                val folderInfos = withContext(Dispatchers.IO) {
                    driveServiceFactory.listFolders(parentId)
                }

                // Convert to DriveFolder UI model
                _driveFolders.value = folderInfos.map { info ->
                    DriveFolder(id = info.id, name = info.name)
                }
            } catch (e: Exception) {
                _driveFolders.value = emptyList()
                _errorMessage.value = "Failed to load Drive folders: ${e.message}"
            } finally {
                _isDriveLoading.value = false
            }
        }
    }

    fun navigateToFolder(folder: DriveFolder) {
        val newPath = _currentDrivePath.value + folder
        _currentDrivePath.value = newPath
        loadDriveFolders(folder.id)
    }

    fun navigateUp() {
        val currentPath = _currentDrivePath.value
        if (currentPath.isNotEmpty()) {
            val newPath = currentPath.dropLast(1)
            _currentDrivePath.value = newPath
            val parentId = newPath.lastOrNull()?.id ?: "root"
            loadDriveFolders(parentId)
        }
    }

    fun selectDriveFolder(folder: DriveFolder) {
        viewModelScope.launch {
            val current = _config.value ?: createDefaultConfig()
            saveConfig(current.copy(driveFolderId = folder.id))

            // Initialize DriveAdapter with selected folder
            val email = _accountEmail.value ?: return@launch
            try {
                withContext(Dispatchers.IO) {
                    driveServiceFactory.ensureServiceCreated(email)
                    driveServiceFactory.initializeAdapter(driveAdapter, folder.id)
                }
            } catch (e: Exception) {
                // Handle error
            }

            dismissDriveFolderPicker()
        }
    }

    fun selectCurrentFolder() {
        val currentPath = _currentDrivePath.value
        val folder = currentPath.lastOrNull() ?: DriveFolder("root", "My Drive", true)
        selectDriveFolder(folder)
    }

    private fun createDefaultConfig(): SyncConfig {
        return SyncConfig(
            mode = SyncMode.TWO_WAY,
            interval = SyncInterval.FIVE_MINUTES,
            conflictStrategy = ConflictStrategy.KEEP_BOTH,
            batteryFriendlyMode = false,
            localFolderUri = null,
            driveFolderId = null
        )
    }
}
