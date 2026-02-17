package com.autosync.core.sync

import com.autosync.core.adapter.ResumeResult
import com.autosync.core.adapter.StorageAdapter
import com.autosync.core.logging.LogCategory
import com.autosync.core.logging.LogLevel
import com.autosync.core.logging.SyncLogEvent
import com.autosync.core.logging.SyncLogger
import com.autosync.core.model.ConflictStrategy
import com.autosync.core.model.FileMetadata
import com.autosync.core.model.OperationResult
import com.autosync.core.model.SyncConfig
import com.autosync.core.model.SyncDirection
import com.autosync.core.model.SyncError
import com.autosync.core.model.SyncErrorType
import com.autosync.core.model.SyncMode
import com.autosync.core.model.SyncOperation
import com.autosync.core.model.SyncResult
import com.autosync.core.model.SyncState
import com.autosync.core.model.SyncStatus
import com.autosync.core.retry.RetryManager
import com.autosync.core.retry.RetryResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.isActive
import kotlinx.coroutines.yield
import java.time.Duration
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Central orchestrator for the sync process.
 * Coordinates change detection, conflict resolution, and operation execution.
 */
@Singleton
class SyncCoordinator @Inject constructor(
    private val changeDetector: ChangeDetector,
    private val conflictResolver: ConflictResolver,
    private val retryManager: RetryManager,
    private val stateStore: SyncStateStore,
    private val logger: SyncLogger,
) {
    private val _syncState = MutableStateFlow(SyncState.IDLE)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private var currentJob: Job? = null
    private var localAdapter: StorageAdapter? = null
    private var remoteAdapter: StorageAdapter? = null

    @Volatile
    private var isPaused = false

    @Volatile
    private var isCancelled = false

    /**
     * Sets the storage adapters for sync operations.
     */
    fun setAdapters(local: StorageAdapter, remote: StorageAdapter) {
        this.localAdapter = local
        this.remoteAdapter = remote
    }

    /**
     * Starts a sync operation.
     * @return SyncResult indicating the outcome
     */
    suspend fun startSync(): SyncResult {
        val startTime = Instant.now()
        isPaused = false
        isCancelled = false

        val local = localAdapter ?: return createFailure(
            "Local adapter not configured",
            SyncErrorType.UNKNOWN,
            startTime
        )
        val remote = remoteAdapter ?: return createFailure(
            "Remote adapter not configured",
            SyncErrorType.UNKNOWN,
            startTime
        )
        val config = stateStore.getConfig() ?: return createFailure(
            "Sync configuration not set",
            SyncErrorType.UNKNOWN,
            startTime
        )

        logger.logSyncEvent(
            SyncLogEvent(
                id = UUID.randomUUID().toString(),
                level = LogLevel.INFO,
                category = LogCategory.SYNC_START,
                message = "Starting sync (${config.mode.name})"
            )
        )

        updateState { it.copy(status = SyncStatus.PREPARING, currentOperation = "Analyzing changes...") }

        return try {
            coroutineScope {
                // Check for pending operations from previous interrupted sync
                var operations = stateStore.getPendingOperations()

                if (operations.isEmpty()) {
                    // Detect new changes
                    val detectionResult = detectChanges(local, remote, config)
                    operations = detectionResult.operations

                    // Track files that are already in sync (important for deletion detection)
                    for (file in detectionResult.filesInSync) {
                        stateStore.updateLastSyncedFile(file)
                    }

                    // Handle conflicts
                    if (detectionResult.conflicts.isNotEmpty()) {
                        handleConflicts(detectionResult.conflicts, config.conflictStrategy)
                        // Add resolved conflict operations to queue
                        operations = stateStore.getPendingOperations()
                    }

                    // Enqueue operations
                    if (operations.isNotEmpty()) {
                        stateStore.enqueueOperations(operations)
                    }
                }

                if (operations.isEmpty()) {
                    updateState { SyncState.IDLE }
                    logger.logSyncEvent(
                        SyncLogEvent(
                            id = UUID.randomUUID().toString(),
                            level = LogLevel.INFO,
                            category = LogCategory.SYNC_COMPLETE,
                            message = "No changes detected"
                        )
                    )
                    return@coroutineScope SyncResult.NoChanges(
                        duration = Duration.between(startTime, Instant.now())
                    )
                }

                // Execute operations
                val result = executeOperations(local, remote, config, operations.size)

                // Update sync state
                updateState {
                    it.copy(
                        status = SyncStatus.IDLE,
                        lastSyncTime = Instant.now(),
                        currentOperation = null,
                        progress = 0f
                    )
                }

                logger.logSyncEvent(
                    SyncLogEvent(
                        id = UUID.randomUUID().toString(),
                        level = if (result is SyncResult.Success) LogLevel.INFO else LogLevel.WARNING,
                        category = LogCategory.SYNC_COMPLETE,
                        message = when (result) {
                            is SyncResult.Success -> "Sync completed: ${result.totalOperations} operations"
                            is SyncResult.PartialSuccess -> "Sync completed with ${result.errors.size} errors"
                            else -> "Sync finished"
                        }
                    )
                )

                result
            }
        } catch (e: CancellationException) {
            val completed = stateStore.getQueueCount()
            updateState { SyncState.IDLE }
            SyncResult.Cancelled(
                completedOperations = completed,
                totalOperations = completed + stateStore.getQueueCount(),
                duration = Duration.between(startTime, Instant.now())
            )
        } catch (e: Exception) {
            logger.error("SyncCoordinator", "Sync failed", e)
            logger.logSyncEvent(
                SyncLogEvent(
                    id = UUID.randomUUID().toString(),
                    level = LogLevel.ERROR,
                    category = LogCategory.SYNC_ERROR,
                    message = "Sync failed: ${e.message}"
                )
            )
            updateState {
                it.copy(
                    status = SyncStatus.ERROR,
                    errors = listOf(
                        SyncError(
                            id = UUID.randomUUID().toString(),
                            message = e.message ?: "Unknown error",
                            type = retryManager.classifyError(e)
                        )
                    )
                )
            }
            createFailure(e.message ?: "Unknown error", retryManager.classifyError(e), startTime)
        }
    }

    /**
     * Pauses the current sync operation.
     */
    fun pause() {
        isPaused = true
        updateState { it.copy(status = SyncStatus.PAUSED) }
    }

    /**
     * Resumes a paused sync operation.
     */
    suspend fun resume() {
        if (isPaused) {
            isPaused = false
            startSync()
        }
    }

    /**
     * Cancels the current sync operation.
     */
    fun cancel() {
        isCancelled = true
        currentJob?.cancel()
        updateState { SyncState.IDLE }
    }

    /**
     * Clears the sync queue and resets state.
     */
    suspend fun reset() {
        cancel()
        stateStore.clearQueue()
        stateStore.clearConflicts()
        updateState { SyncState.IDLE }
    }

    private suspend fun detectChanges(
        local: StorageAdapter,
        remote: StorageAdapter,
        config: SyncConfig,
    ): ChangeDetectionResult {
        updateState { it.copy(currentOperation = "Scanning local files...") }
        val localFiles = local.listFiles("", recursive = true)
            .toList()
            .filter { shouldIncludeFile(it, config) }
            .associateBy { it.path }

        updateState { it.copy(currentOperation = "Scanning remote files...") }
        val remoteFiles = remote.listFiles("", recursive = true)
            .toList()
            .associateBy { it.path }

        updateState { it.copy(currentOperation = "Detecting changes...") }
        val lastSyncState = stateStore.getLastSyncedFiles()

        return changeDetector.detectChanges(localFiles, remoteFiles, lastSyncState, config)
    }

    private fun shouldIncludeFile(file: FileMetadata, config: SyncConfig): Boolean {
        // Skip hidden files if not configured to sync them
        if (!config.syncHiddenFiles && file.name.startsWith(".")) {
            return false
        }

        // Check exclude patterns
        for (pattern in config.excludePatterns) {
            if (file.path.matches(Regex(pattern))) {
                return false
            }
        }

        return true
    }

    private suspend fun handleConflicts(
        conflicts: List<com.autosync.core.model.Conflict>,
        strategy: ConflictStrategy,
    ) {
        for (conflict in conflicts) {
            val resolution = conflictResolver.resolveAutomatically(conflict, strategy)
            if (resolution != null) {
                // Auto-resolved - add operations to queue
                stateStore.enqueueOperations(resolution.operations)
            } else {
                // Requires user input - save conflict for later
                stateStore.saveConflict(conflict)
                updateState { it.copy(status = SyncStatus.WAITING_FOR_USER) }
            }
        }
    }

    private suspend fun executeOperations(
        local: StorageAdapter,
        remote: StorageAdapter,
        config: SyncConfig,
        totalOperations: Int,
    ): SyncResult {
        val startTime = Instant.now()
        var filesCreated = 0
        var filesUpdated = 0
        var filesDeleted = 0
        var filesMoved = 0
        var bytesTransferred = 0L
        val errors = mutableListOf<SyncError>()
        var completedOps = 0

        updateState {
            it.copy(
                status = SyncStatus.SYNCING,
                totalOperations = totalOperations,
                completedOperations = 0
            )
        }

        while (!isCancelled) {
            // Check for pause
            while (isPaused && !isCancelled) {
                yield()
            }

            if (isCancelled) break

            val operation = stateStore.getNextOperation() ?: break

            val result = executeOperation(operation, local, remote, config)

            when (result) {
                is OperationResult.Success -> {
                    stateStore.completeOperation(operation.id)

                    // Update last sync state
                    when (val op = result.operation) {
                        is SyncOperation.Create -> {
                            filesCreated++
                            stateStore.updateLastSyncedFile(op.item)
                            bytesTransferred += op.item.size
                        }
                        is SyncOperation.Update -> {
                            filesUpdated++
                            stateStore.updateLastSyncedFile(op.item)
                            bytesTransferred += op.item.size
                        }
                        is SyncOperation.Delete -> {
                            filesDeleted++
                            stateStore.removeLastSyncedFile(op.path)
                        }
                        is SyncOperation.Move -> {
                            filesMoved++
                        }
                    }

                    completedOps++
                    updateState {
                        it.copy(
                            completedOperations = completedOps,
                            bytesTransferred = bytesTransferred,
                            progress = completedOps.toFloat() / totalOperations
                        )
                    }
                }

                is OperationResult.Failure -> {
                    errors.add(result.error)
                    if (result.error.recoverable) {
                        // Update operation for potential retry
                        stateStore.updateOperation(result.operation.withRetry())
                    } else {
                        // Remove non-recoverable operation
                        stateStore.removeOperation(operation.id)
                    }
                }

                is OperationResult.Skipped -> {
                    stateStore.completeOperation(operation.id)
                    completedOps++
                }
            }
        }

        val duration = Duration.between(startTime, Instant.now())

        return when {
            isCancelled -> SyncResult.Cancelled(
                completedOperations = completedOps,
                totalOperations = totalOperations,
                duration = duration
            )
            errors.isEmpty() -> SyncResult.Success(
                filesCreated = filesCreated,
                filesUpdated = filesUpdated,
                filesDeleted = filesDeleted,
                filesMoved = filesMoved,
                bytesTransferred = bytesTransferred,
                duration = duration
            )
            completedOps > 0 -> SyncResult.PartialSuccess(
                filesCreated = filesCreated,
                filesUpdated = filesUpdated,
                filesDeleted = filesDeleted,
                filesMoved = filesMoved,
                bytesTransferred = bytesTransferred,
                errors = errors,
                duration = duration
            )
            else -> SyncResult.Failure(
                error = errors.first(),
                duration = duration
            )
        }
    }

    private suspend fun executeOperation(
        operation: SyncOperation,
        local: StorageAdapter,
        remote: StorageAdapter,
        config: SyncConfig,
    ): OperationResult {
        val (source, target) = when (operation.direction) {
            SyncDirection.LOCAL_TO_REMOTE -> local to remote
            SyncDirection.REMOTE_TO_LOCAL -> remote to local
        }

        updateState {
            it.copy(
                currentOperation = getOperationDescription(operation),
                currentFile = getOperationPath(operation)
            )
        }

        return when (operation) {
            is SyncOperation.Create -> executeCreate(operation, source, target, config)
            is SyncOperation.Update -> executeUpdate(operation, source, target, config)
            is SyncOperation.Delete -> executeDelete(operation, target)
            is SyncOperation.Move -> executeMove(operation, target)
        }
    }

    private suspend fun executeCreate(
        operation: SyncOperation.Create,
        source: StorageAdapter,
        target: StorageAdapter,
        config: SyncConfig,
    ): OperationResult {
        val retryResult = retryManager.executeWithRetry(operation, config.maxRetries) { op ->
            try {
                if (operation.item.isDirectory) {
                    target.createDirectory(operation.item.path)
                } else {
                    val inputStream = source.openInputStream(operation.item.path)
                    inputStream.use { stream ->
                        val result = if (operation.item.size > RESUMABLE_THRESHOLD) {
                            target.writeFileResumable(
                                path = operation.item.path,
                                inputStream = stream,
                                size = operation.item.size,
                                resumeToken = null,
                                onProgress = { bytes ->
                                    updateState { it.copy(bytesTransferred = it.bytesTransferred + bytes) }
                                }
                            )
                        } else {
                            target.writeFile(
                                path = operation.item.path,
                                inputStream = stream,
                                size = operation.item.size,
                                onProgress = { bytes ->
                                    updateState { it.copy(bytesTransferred = it.bytesTransferred + bytes) }
                                }
                            )
                        }
                        result
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        logOperation(operation, retryResult)

        return when (retryResult) {
            is RetryResult.Success -> OperationResult.Success(operation)
            is RetryResult.Failure -> OperationResult.Failure(
                operation = retryResult.operation as SyncOperation.Create,
                error = SyncError(
                    id = UUID.randomUUID().toString(),
                    message = retryResult.error.message ?: "Create failed",
                    filePath = operation.item.path,
                    type = retryResult.errorType,
                    recoverable = retryManager.shouldRetry(
                        operation.withRetry() as SyncOperation,
                        retryResult.errorType,
                        config.maxRetries
                    )
                )
            )
        }
    }

    private suspend fun executeUpdate(
        operation: SyncOperation.Update,
        source: StorageAdapter,
        target: StorageAdapter,
        config: SyncConfig,
    ): OperationResult {
        val retryResult = retryManager.executeWithRetry(operation, config.maxRetries) { op ->
            try {
                val updateOp = op as SyncOperation.Update
                val inputStream = source.openInputStream(operation.item.path)
                inputStream.use { stream ->
                    if (operation.item.size > RESUMABLE_THRESHOLD) {
                        target.writeFileResumable(
                            path = operation.item.path,
                            inputStream = stream,
                            size = operation.item.size,
                            resumeToken = updateOp.resumeToken,
                            onProgress = { bytes ->
                                updateState { it.copy(bytesTransferred = it.bytesTransferred + bytes) }
                            }
                        )
                    } else {
                        target.writeFile(
                            path = operation.item.path,
                            inputStream = stream,
                            size = operation.item.size,
                            onProgress = { bytes ->
                                updateState { it.copy(bytesTransferred = it.bytesTransferred + bytes) }
                            }
                        )
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        logOperation(operation, retryResult)

        return when (retryResult) {
            is RetryResult.Success -> OperationResult.Success(operation)
            is RetryResult.Failure -> OperationResult.Failure(
                operation = retryResult.operation as SyncOperation.Update,
                error = SyncError(
                    id = UUID.randomUUID().toString(),
                    message = retryResult.error.message ?: "Update failed",
                    filePath = operation.item.path,
                    type = retryResult.errorType,
                    recoverable = retryManager.shouldRetry(
                        operation.withRetry() as SyncOperation,
                        retryResult.errorType,
                        config.maxRetries
                    )
                )
            )
        }
    }

    private suspend fun executeDelete(
        operation: SyncOperation.Delete,
        target: StorageAdapter,
    ): OperationResult {
        return try {
            target.delete(operation.path, operation.isDirectory).getOrThrow()

            logger.logSyncEvent(
                SyncLogEvent(
                    id = UUID.randomUUID().toString(),
                    level = LogLevel.INFO,
                    category = LogCategory.FILE_DELETE,
                    message = "Deleted: ${operation.path}",
                    filePath = operation.path
                )
            )

            OperationResult.Success(operation)
        } catch (e: Exception) {
            val errorType = retryManager.classifyError(e)
            // File not found on delete is not really an error
            if (errorType == SyncErrorType.FILE_NOT_FOUND) {
                OperationResult.Skipped(operation, "File already deleted")
            } else {
                OperationResult.Failure(
                    operation = operation,
                    error = SyncError(
                        id = UUID.randomUUID().toString(),
                        message = e.message ?: "Delete failed",
                        filePath = operation.path,
                        type = errorType,
                        recoverable = false
                    )
                )
            }
        }
    }

    private suspend fun executeMove(
        operation: SyncOperation.Move,
        target: StorageAdapter,
    ): OperationResult {
        return try {
            target.move(operation.fromPath, operation.toPath).getOrThrow()

            logger.logSyncEvent(
                SyncLogEvent(
                    id = UUID.randomUUID().toString(),
                    level = LogLevel.INFO,
                    category = LogCategory.FILE_MOVE,
                    message = "Moved: ${operation.fromPath} -> ${operation.toPath}",
                    filePath = operation.toPath
                )
            )

            OperationResult.Success(operation)
        } catch (e: Exception) {
            OperationResult.Failure(
                operation = operation,
                error = SyncError(
                    id = UUID.randomUUID().toString(),
                    message = e.message ?: "Move failed",
                    filePath = operation.fromPath,
                    type = retryManager.classifyError(e),
                    recoverable = false
                )
            )
        }
    }

    private fun <T> logOperation(operation: SyncOperation, result: RetryResult<T>) {
        val category = when (operation) {
            is SyncOperation.Create, is SyncOperation.Update ->
                if (operation.direction == SyncDirection.LOCAL_TO_REMOTE)
                    LogCategory.FILE_UPLOAD
                else
                    LogCategory.FILE_DOWNLOAD
            is SyncOperation.Delete -> LogCategory.FILE_DELETE
            is SyncOperation.Move -> LogCategory.FILE_MOVE
        }

        val path = getOperationPath(operation)

        when (result) {
            is RetryResult.Success -> logger.logSyncEvent(
                SyncLogEvent(
                    id = UUID.randomUUID().toString(),
                    level = LogLevel.INFO,
                    category = category,
                    message = "${getOperationVerb(operation)}: $path",
                    filePath = path
                )
            )
            is RetryResult.Failure -> logger.logSyncEvent(
                SyncLogEvent(
                    id = UUID.randomUUID().toString(),
                    level = LogLevel.ERROR,
                    category = category,
                    message = "Failed to ${getOperationVerb(operation).lowercase()}: $path",
                    filePath = path,
                    details = result.error.message
                )
            )
        }
    }

    private fun getOperationDescription(operation: SyncOperation): String {
        val direction = if (operation.direction == SyncDirection.LOCAL_TO_REMOTE) "Uploading" else "Downloading"
        return when (operation) {
            is SyncOperation.Create -> if (operation.item.isDirectory) "Creating folder" else direction
            is SyncOperation.Update -> direction
            is SyncOperation.Delete -> "Deleting"
            is SyncOperation.Move -> "Moving"
        }
    }

    private fun getOperationPath(operation: SyncOperation): String = when (operation) {
        is SyncOperation.Create -> operation.item.path
        is SyncOperation.Update -> operation.item.path
        is SyncOperation.Delete -> operation.path
        is SyncOperation.Move -> operation.fromPath
    }

    private fun getOperationVerb(operation: SyncOperation): String = when (operation) {
        is SyncOperation.Create -> if (operation.direction == SyncDirection.LOCAL_TO_REMOTE) "Uploaded" else "Downloaded"
        is SyncOperation.Update -> if (operation.direction == SyncDirection.LOCAL_TO_REMOTE) "Uploaded" else "Downloaded"
        is SyncOperation.Delete -> "Deleted"
        is SyncOperation.Move -> "Moved"
    }

    private fun updateState(update: (SyncState) -> SyncState) {
        _syncState.value = update(_syncState.value)
    }

    private fun createFailure(message: String, type: SyncErrorType, startTime: Instant): SyncResult.Failure {
        return SyncResult.Failure(
            error = SyncError(
                id = UUID.randomUUID().toString(),
                message = message,
                type = type
            ),
            duration = Duration.between(startTime, Instant.now())
        )
    }

    companion object {
        const val RESUMABLE_THRESHOLD = 5 * 1024 * 1024L // 5 MB
    }
}
