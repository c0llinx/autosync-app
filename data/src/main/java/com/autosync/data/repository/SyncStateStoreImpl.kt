package com.autosync.data.repository

import com.autosync.core.model.Conflict
import com.autosync.core.model.FileMetadata
import com.autosync.core.model.SyncConfig
import com.autosync.core.model.SyncOperation
import com.autosync.core.model.SyncState
import com.autosync.core.sync.SyncStateStore
import com.autosync.data.database.dao.ConflictDao
import com.autosync.data.database.dao.FileSyncStateDao
import com.autosync.data.database.dao.SyncOperationDao
import com.autosync.data.database.entity.ConflictEntity
import com.autosync.data.database.entity.FileSyncStateEntity
import com.autosync.data.database.entity.SyncOperationEntity
import com.autosync.data.preferences.SyncPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementation of SyncStateStore using Room and DataStore.
 */
@Singleton
class SyncStateStoreImpl @Inject constructor(
    private val syncOperationDao: SyncOperationDao,
    private val fileSyncStateDao: FileSyncStateDao,
    private val conflictDao: ConflictDao,
    private val syncPreferences: SyncPreferences,
) : SyncStateStore {

    private val _syncState = MutableStateFlow(SyncState.IDLE)

    // Config operations

    override suspend fun getConfig(): SyncConfig? {
        return syncPreferences.getSyncConfig()
    }

    override suspend fun saveConfig(config: SyncConfig) {
        syncPreferences.saveSyncConfig(config)
    }

    // Sync state operations

    override fun observeSyncState(): Flow<SyncState> = _syncState.asStateFlow()

    override suspend fun getSyncState(): SyncState = _syncState.value

    override suspend fun updateSyncState(state: SyncState) {
        _syncState.value = state
    }

    // File sync state operations

    override suspend fun getLastSyncedFiles(): Map<String, FileMetadata> {
        return fileSyncStateDao.getAll()
            .associate { it.path to it.toFileMetadata() }
    }

    override suspend fun updateLastSyncedFile(metadata: FileMetadata) {
        fileSyncStateDao.insert(FileSyncStateEntity.fromFileMetadata(metadata))
    }

    override suspend fun removeLastSyncedFile(path: String) {
        fileSyncStateDao.deleteByPath(path)
    }

    override suspend fun clearLastSyncedFiles() {
        fileSyncStateDao.deleteAll()
    }

    // Change token operations

    override suspend fun getLocalChangeToken(): String? {
        return syncPreferences.getLocalChangeToken()
    }

    override suspend fun saveLocalChangeToken(token: String) {
        syncPreferences.saveLocalChangeToken(token)
    }

    override suspend fun getRemoteChangeToken(): String? {
        return syncPreferences.getRemoteChangeToken()
    }

    override suspend fun saveRemoteChangeToken(token: String) {
        syncPreferences.saveRemoteChangeToken(token)
    }

    // Queue operations

    override suspend fun enqueueOperation(operation: SyncOperation) {
        syncOperationDao.insert(SyncOperationEntity.fromSyncOperation(operation))
    }

    override suspend fun enqueueOperations(operations: List<SyncOperation>) {
        syncOperationDao.insertAll(operations.map { SyncOperationEntity.fromSyncOperation(it) })
    }

    override suspend fun getPendingOperations(): List<SyncOperation> {
        return syncOperationDao.getAllOrdered().map { it.toSyncOperation() }
    }

    override suspend fun getNextOperation(): SyncOperation? {
        return syncOperationDao.getNext()?.toSyncOperation()
    }

    override suspend fun completeOperation(operationId: String) {
        syncOperationDao.deleteById(operationId)
    }

    override suspend fun updateOperation(operation: SyncOperation) {
        syncOperationDao.update(SyncOperationEntity.fromSyncOperation(operation))
    }

    override suspend fun removeOperation(operationId: String) {
        syncOperationDao.deleteById(operationId)
    }

    override suspend fun clearQueue() {
        syncOperationDao.deleteAll()
    }

    override suspend fun getQueueCount(): Int {
        return syncOperationDao.getCount()
    }

    override fun observeQueueCount(): Flow<Int> {
        return syncOperationDao.observeCount()
    }

    // Conflict operations

    override suspend fun saveConflict(conflict: Conflict) {
        conflictDao.insert(ConflictEntity.fromConflict(conflict))
    }

    override suspend fun getUnresolvedConflicts(): List<Conflict> {
        return conflictDao.getUnresolved().map { it.toConflict() }
    }

    override fun observeUnresolvedConflicts(): Flow<List<Conflict>> {
        return conflictDao.observeUnresolved().map { list ->
            list.map { it.toConflict() }
        }
    }

    override suspend fun updateConflict(conflict: Conflict) {
        conflictDao.update(ConflictEntity.fromConflict(conflict))
    }

    override suspend fun removeConflict(conflictId: String) {
        conflictDao.deleteById(conflictId)
    }

    override suspend fun clearConflicts() {
        conflictDao.deleteAll()
    }
}
