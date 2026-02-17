package com.autosync.data.repository

import com.autosync.core.logging.LogCategory
import com.autosync.core.logging.LogLevel
import com.autosync.core.logging.SyncLogEvent
import com.autosync.core.model.FileMetadata
import com.autosync.core.model.SyncOperation
import com.autosync.data.database.dao.FileStateDao
import com.autosync.data.database.dao.PendingOperationDao
import com.autosync.data.database.dao.SyncLogDao
import com.autosync.data.database.entity.FileStateEntity
import com.autosync.data.database.entity.PendingOperationEntity
import com.autosync.data.database.entity.SyncLogEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for managing sync state persistence.
 */
@Singleton
class SyncStateRepository @Inject constructor(
    private val fileStateDao: FileStateDao,
    private val syncLogDao: SyncLogDao,
    private val pendingOperationDao: PendingOperationDao,
) {
    // File State operations

    /**
     * Gets the last known state of all synced files.
     */
    suspend fun getLastSyncState(): Map<String, FileMetadata> {
        return fileStateDao.getAll()
            .associate { it.path to it.toFileMetadata() }
    }

    /**
     * Saves the current file state after a successful sync.
     */
    suspend fun saveLastSyncState(files: Map<String, FileMetadata>) {
        val entities = files.values.map { FileStateEntity.fromFileMetadata(it) }
        fileStateDao.deleteAll()
        fileStateDao.insertAll(entities)
    }

    /**
     * Updates a single file's state.
     */
    suspend fun updateFileState(metadata: FileMetadata) {
        fileStateDao.insert(FileStateEntity.fromFileMetadata(metadata))
    }

    /**
     * Removes a file from the state.
     */
    suspend fun removeFileState(path: String) {
        fileStateDao.deleteByPath(path)
    }

    // Sync Log operations

    /**
     * Observes recent sync logs.
     */
    fun observeSyncLogs(limit: Int = 100): Flow<List<SyncLogEntry>> {
        return syncLogDao.observeRecent(limit).map { entities ->
            entities.map { it.toSyncLogEntry() }
        }
    }

    /**
     * Logs a sync event.
     */
    suspend fun logSyncEvent(
        level: LogLevel,
        category: LogCategory,
        message: String,
        filePath: String? = null,
        details: String? = null,
    ) {
        syncLogDao.insert(
            SyncLogEntity(
                id = UUID.randomUUID().toString(),
                timestamp = System.currentTimeMillis(),
                level = level,
                category = category,
                message = message,
                filePath = filePath,
                details = details
            )
        )
    }

    /**
     * Logs a sync start event.
     */
    suspend fun logSyncStarted() {
        logSyncEvent(
            level = LogLevel.INFO,
            category = LogCategory.SYNC_START,
            message = "Sync started"
        )
    }

    /**
     * Logs a sync completion event.
     */
    suspend fun logSyncCompleted(filesProcessed: Int, bytesTransferred: Long) {
        logSyncEvent(
            level = LogLevel.INFO,
            category = LogCategory.SYNC_COMPLETE,
            message = "Sync completed: $filesProcessed files, ${formatBytes(bytesTransferred)}"
        )
    }

    /**
     * Logs a file operation.
     */
    suspend fun logFileOperation(operation: SyncOperation) {
        val (category, message, path) = when (operation) {
            is SyncOperation.Create -> Triple(
                if (operation.direction == com.autosync.core.model.SyncDirection.LOCAL_TO_REMOTE) {
                    LogCategory.FILE_UPLOAD
                } else {
                    LogCategory.FILE_DOWNLOAD
                },
                "Created: ${operation.item.name}",
                operation.item.path
            )
            is SyncOperation.Update -> Triple(
                if (operation.direction == com.autosync.core.model.SyncDirection.LOCAL_TO_REMOTE) {
                    LogCategory.FILE_UPLOAD
                } else {
                    LogCategory.FILE_DOWNLOAD
                },
                "Updated: ${operation.item.name}",
                operation.item.path
            )
            is SyncOperation.Delete -> Triple(
                LogCategory.FILE_DELETE,
                "Deleted: ${operation.path.substringAfterLast('/')}",
                operation.path
            )
            is SyncOperation.Move -> Triple(
                LogCategory.FILE_MOVE,
                "Moved: ${operation.fromPath} → ${operation.toPath}",
                operation.toPath
            )
        }

        logSyncEvent(
            level = LogLevel.INFO,
            category = category,
            message = message,
            filePath = path
        )
    }

    /**
     * Logs an error.
     */
    suspend fun logError(message: String, filePath: String? = null, details: String? = null) {
        logSyncEvent(
            level = LogLevel.ERROR,
            category = LogCategory.SYNC_ERROR,
            message = message,
            filePath = filePath,
            details = details
        )
    }

    /**
     * Clears old logs.
     */
    suspend fun clearOldLogs(keepDays: Int = 7) {
        val cutoffTime = System.currentTimeMillis() - (keepDays * 24 * 60 * 60 * 1000L)
        syncLogDao.deleteOlderThan(cutoffTime)
    }

    // Pending Operations

    /**
     * Gets all pending operations.
     */
    suspend fun getPendingOperations(): List<SyncOperation> {
        return pendingOperationDao.getAll().map { it.toSyncOperation() }
    }

    /**
     * Observes pending operations.
     */
    fun observePendingOperations(): Flow<List<SyncOperation>> {
        return pendingOperationDao.observeAll().map { entities ->
            entities.map { it.toSyncOperation() }
        }
    }

    /**
     * Saves pending operations.
     */
    suspend fun savePendingOperations(operations: List<SyncOperation>) {
        pendingOperationDao.deleteAll()
        pendingOperationDao.insertAll(operations.map { PendingOperationEntity.fromSyncOperation(it) })
    }

    /**
     * Adds a pending operation.
     */
    suspend fun addPendingOperation(operation: SyncOperation) {
        pendingOperationDao.insert(PendingOperationEntity.fromSyncOperation(operation))
    }

    /**
     * Removes a pending operation.
     */
    suspend fun removePendingOperation(operationId: String) {
        pendingOperationDao.deleteById(operationId)
    }

    /**
     * Clears all pending operations.
     */
    suspend fun clearPendingOperations() {
        pendingOperationDao.deleteAll()
    }

    private fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> "${bytes / 1024} KB"
            bytes < 1024 * 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
            else -> "${bytes / (1024 * 1024 * 1024)} GB"
        }
    }

    private fun SyncLogEntity.toSyncLogEntry(): SyncLogEntry {
        return SyncLogEntry(
            id = id,
            timestamp = timestamp,
            level = level,
            category = category,
            message = message,
            filePath = filePath,
            isError = level == LogLevel.ERROR,
            details = details
        )
    }
}

/**
 * Represents a sync log entry for the UI.
 */
data class SyncLogEntry(
    val id: String,
    val timestamp: Long,
    val level: LogLevel,
    val category: LogCategory,
    val message: String,
    val filePath: String?,
    val isError: Boolean,
    val details: String?,
)
