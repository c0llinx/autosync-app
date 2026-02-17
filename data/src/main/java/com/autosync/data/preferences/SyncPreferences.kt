package com.autosync.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.autosync.core.model.ConflictStrategy
import com.autosync.core.model.SyncConfig
import com.autosync.core.model.SyncInterval
import com.autosync.core.model.SyncMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.syncPreferences: DataStore<Preferences> by preferencesDataStore(name = "sync_preferences")

/**
 * DataStore-based preferences for sync configuration.
 */
@Singleton
class SyncPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val dataStore = context.syncPreferences

    companion object {
        private val KEY_SYNC_MODE = stringPreferencesKey("sync_mode")
        private val KEY_SYNC_INTERVAL = stringPreferencesKey("sync_interval")
        private val KEY_CONFLICT_STRATEGY = stringPreferencesKey("conflict_strategy")
        private val KEY_BATTERY_FRIENDLY_MODE = booleanPreferencesKey("battery_friendly_mode")
        private val KEY_LOCAL_FOLDER_URI = stringPreferencesKey("local_folder_uri")
        private val KEY_DRIVE_FOLDER_ID = stringPreferencesKey("drive_folder_id")
        private val KEY_MAX_RETRIES = intPreferencesKey("max_retries")
        private val KEY_SYNC_HIDDEN_FILES = booleanPreferencesKey("sync_hidden_files")
        private val KEY_EXCLUDE_PATTERNS = stringPreferencesKey("exclude_patterns")
        private val KEY_LOCAL_CHANGE_TOKEN = stringPreferencesKey("local_change_token")
        private val KEY_REMOTE_CHANGE_TOKEN = stringPreferencesKey("remote_change_token")
        private val KEY_SYNC_ENABLED = booleanPreferencesKey("sync_enabled")
        private val KEY_LAST_SYNC_TIME = stringPreferencesKey("last_sync_time")
        private val KEY_ACCOUNT_EMAIL = stringPreferencesKey("account_email")
    }

    val syncConfigFlow: Flow<SyncConfig?> = dataStore.data.map { preferences ->
        val mode = preferences[KEY_SYNC_MODE]?.let { SyncMode.valueOf(it) }
        val interval = preferences[KEY_SYNC_INTERVAL]?.let { SyncInterval.valueOf(it) }
        val conflictStrategy = preferences[KEY_CONFLICT_STRATEGY]?.let { ConflictStrategy.valueOf(it) }
        val localFolderUri = preferences[KEY_LOCAL_FOLDER_URI]

        if (mode == null || interval == null || conflictStrategy == null || localFolderUri == null) {
            null
        } else {
            SyncConfig(
                mode = mode,
                interval = interval,
                conflictStrategy = conflictStrategy,
                batteryFriendlyMode = preferences[KEY_BATTERY_FRIENDLY_MODE] ?: false,
                localFolderUri = localFolderUri,
                driveFolderId = preferences[KEY_DRIVE_FOLDER_ID],
                maxRetries = preferences[KEY_MAX_RETRIES] ?: 3,
                syncHiddenFiles = preferences[KEY_SYNC_HIDDEN_FILES] ?: false,
                excludePatterns = preferences[KEY_EXCLUDE_PATTERNS]?.split(",")?.filter { it.isNotBlank() }
                    ?: emptyList()
            )
        }
    }

    suspend fun getSyncConfig(): SyncConfig? = syncConfigFlow.first()

    suspend fun saveSyncConfig(config: SyncConfig) {
        dataStore.edit { preferences ->
            preferences[KEY_SYNC_MODE] = config.mode.name
            preferences[KEY_SYNC_INTERVAL] = config.interval.name
            preferences[KEY_CONFLICT_STRATEGY] = config.conflictStrategy.name
            preferences[KEY_BATTERY_FRIENDLY_MODE] = config.batteryFriendlyMode
            config.localFolderUri?.let { preferences[KEY_LOCAL_FOLDER_URI] = it }
            config.driveFolderId?.let { preferences[KEY_DRIVE_FOLDER_ID] = it }
            preferences[KEY_MAX_RETRIES] = config.maxRetries
            preferences[KEY_SYNC_HIDDEN_FILES] = config.syncHiddenFiles
            preferences[KEY_EXCLUDE_PATTERNS] = config.excludePatterns.joinToString(",")
        }
    }

    suspend fun getLocalChangeToken(): String? {
        return dataStore.data.first()[KEY_LOCAL_CHANGE_TOKEN]
    }

    suspend fun saveLocalChangeToken(token: String) {
        dataStore.edit { it[KEY_LOCAL_CHANGE_TOKEN] = token }
    }

    suspend fun getRemoteChangeToken(): String? {
        return dataStore.data.first()[KEY_REMOTE_CHANGE_TOKEN]
    }

    suspend fun saveRemoteChangeToken(token: String) {
        dataStore.edit { it[KEY_REMOTE_CHANGE_TOKEN] = token }
    }

    val isSyncEnabled: Flow<Boolean> = dataStore.data.map { it[KEY_SYNC_ENABLED] ?: false }

    suspend fun setSyncEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_SYNC_ENABLED] = enabled }
    }

    suspend fun getLastSyncTime(): String? {
        return dataStore.data.first()[KEY_LAST_SYNC_TIME]
    }

    suspend fun saveLastSyncTime(time: String) {
        dataStore.edit { it[KEY_LAST_SYNC_TIME] = time }
    }

    suspend fun clearAll() {
        dataStore.edit { it.clear() }
    }

    val accountEmail: Flow<String?> = dataStore.data.map { it[KEY_ACCOUNT_EMAIL] }

    suspend fun getAccountEmail(): String? {
        return dataStore.data.first()[KEY_ACCOUNT_EMAIL]
    }

    suspend fun setAccountEmail(email: String?) {
        dataStore.edit {
            if (email != null) {
                it[KEY_ACCOUNT_EMAIL] = email
            } else {
                it.remove(KEY_ACCOUNT_EMAIL)
            }
        }
    }
}
