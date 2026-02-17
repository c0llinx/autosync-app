package com.autosync.core.sync

import com.autosync.core.model.Conflict
import com.autosync.core.model.FileMetadata
import com.autosync.core.model.SyncConfig
import com.autosync.core.model.SyncOperation
import com.autosync.core.model.SyncState
import kotlinx.coroutines.flow.Flow

/**
 * Interface for persisting sync state.
 * Platform implementations will use Room (Android) or CoreData/SQLite (iOS).
 */
interface SyncStateStore {
    /**
     * Gets the current sync configuration.
     */
    suspend fun getConfig(): SyncConfig?

    /**
     * Saves the sync configuration.
     */
    suspend fun saveConfig(config: SyncConfig)

    /**
     * Gets the current sync state as a Flow for observing changes.
     */
    fun observeSyncState(): Flow<SyncState>

    /**
     * Gets the current sync state.
     */
    suspend fun getSyncState(): SyncState

    /**
     * Updates the sync state.
     */
    suspend fun updateSyncState(state: SyncState)

    /**
     * Gets the last known state of all synced files (path -> metadata).
     * This is used for change detection.
     */
    suspend fun getLastSyncedFiles(): Map<String, FileMetadata>

    /**
     * Updates the last known state for a file after successful sync.
     */
    suspend fun updateLastSyncedFile(metadata: FileMetadata)

    /**
     * Removes a file from the last synced state (after deletion).
     */
    suspend fun removeLastSyncedFile(path: String)

    /**
     * Clears all last synced file states.
     */
    suspend fun clearLastSyncedFiles()

    /**
     * Gets the local change token (for incremental change detection).
     */
    suspend fun getLocalChangeToken(): String?

    /**
     * Saves the local change token.
     */
    suspend fun saveLocalChangeToken(token: String)

    /**
     * Gets the remote (Drive) change token.
     */
    suspend fun getRemoteChangeToken(): String?

    /**
     * Saves the remote change token.
     */
    suspend fun saveRemoteChangeToken(token: String)

    // Queue operations

    /**
     * Adds an operation to the sync queue.
     */
    suspend fun enqueueOperation(operation: SyncOperation)

    /**
     * Adds multiple operations to the sync queue.
     */
    suspend fun enqueueOperations(operations: List<SyncOperation>)

    /**
     * Gets all pending operations from the queue, ordered by priority.
     */
    suspend fun getPendingOperations(): List<SyncOperation>

    /**
     * Gets the next operation to execute.
     */
    suspend fun getNextOperation(): SyncOperation?

    /**
     * Marks an operation as completed and removes it from the queue.
     */
    suspend fun completeOperation(operationId: String)

    /**
     * Updates an operation (e.g., after partial progress or retry).
     */
    suspend fun updateOperation(operation: SyncOperation)

    /**
     * Removes an operation from the queue.
     */
    suspend fun removeOperation(operationId: String)

    /**
     * Clears all pending operations from the queue.
     */
    suspend fun clearQueue()

    /**
     * Gets the count of pending operations.
     */
    suspend fun getQueueCount(): Int

    /**
     * Observes the queue count for UI updates.
     */
    fun observeQueueCount(): Flow<Int>

    // Conflict management

    /**
     * Saves a conflict for user resolution.
     */
    suspend fun saveConflict(conflict: Conflict)

    /**
     * Gets all unresolved conflicts.
     */
    suspend fun getUnresolvedConflicts(): List<Conflict>

    /**
     * Observes unresolved conflicts.
     */
    fun observeUnresolvedConflicts(): Flow<List<Conflict>>

    /**
     * Updates a conflict (after resolution).
     */
    suspend fun updateConflict(conflict: Conflict)

    /**
     * Removes a resolved conflict.
     */
    suspend fun removeConflict(conflictId: String)

    /**
     * Clears all conflicts.
     */
    suspend fun clearConflicts()
}
