package com.autosync.core.model

import java.time.Duration
import java.time.Instant

/**
 * Result of a sync operation or sync session.
 */
sealed class SyncResult {
    /**
     * Sync completed successfully.
     */
    data class Success(
        val filesCreated: Int,
        val filesUpdated: Int,
        val filesDeleted: Int,
        val filesMoved: Int,
        val bytesTransferred: Long,
        val duration: Duration,
        val completedAt: Instant = Instant.now(),
    ) : SyncResult() {
        val totalOperations: Int
            get() = filesCreated + filesUpdated + filesDeleted + filesMoved
    }

    /**
     * Sync completed with some errors.
     */
    data class PartialSuccess(
        val filesCreated: Int,
        val filesUpdated: Int,
        val filesDeleted: Int,
        val filesMoved: Int,
        val bytesTransferred: Long,
        val errors: List<SyncError>,
        val duration: Duration,
        val completedAt: Instant = Instant.now(),
    ) : SyncResult()

    /**
     * Sync failed completely.
     */
    data class Failure(
        val error: SyncError,
        val duration: Duration,
        val failedAt: Instant = Instant.now(),
    ) : SyncResult()

    /**
     * Sync was cancelled.
     */
    data class Cancelled(
        val completedOperations: Int,
        val totalOperations: Int,
        val duration: Duration,
        val cancelledAt: Instant = Instant.now(),
    ) : SyncResult()

    /**
     * No changes detected, nothing to sync.
     */
    data class NoChanges(
        val duration: Duration,
        val checkedAt: Instant = Instant.now(),
    ) : SyncResult()
}

/**
 * Result of a single operation.
 */
sealed class OperationResult {
    data class Success(val operation: SyncOperation) : OperationResult()
    data class Failure(val operation: SyncOperation, val error: SyncError) : OperationResult()
    data class Skipped(val operation: SyncOperation, val reason: String) : OperationResult()
}
