package com.autosync.core.model

import java.time.Instant

/**
 * Represents the current state of the sync process.
 */
data class SyncState(
    /** Current sync status */
    val status: SyncStatus,
    /** Last successful sync completion time */
    val lastSyncTime: Instant? = null,
    /** Next scheduled sync time */
    val nextSyncTime: Instant? = null,
    /** Description of current operation */
    val currentOperation: String? = null,
    /** Current file being processed */
    val currentFile: String? = null,
    /** Progress of current operation (0.0 - 1.0) */
    val progress: Float = 0f,
    /** Number of operations in queue */
    val queuedOperations: Int = 0,
    /** Number of completed operations in current sync */
    val completedOperations: Int = 0,
    /** Total operations in current sync */
    val totalOperations: Int = 0,
    /** Bytes transferred in current sync */
    val bytesTransferred: Long = 0,
    /** Total bytes to transfer in current sync */
    val totalBytes: Long = 0,
    /** Recent errors */
    val errors: List<SyncError> = emptyList(),
) {
    /**
     * Overall progress percentage (0-100).
     */
    val overallProgress: Int
        get() = if (totalOperations > 0) {
            ((completedOperations.toFloat() / totalOperations) * 100).toInt()
        } else 0

    /**
     * True if sync is currently active.
     */
    val isActive: Boolean
        get() = status == SyncStatus.SYNCING || status == SyncStatus.PREPARING

    companion object {
        val IDLE = SyncState(status = SyncStatus.IDLE)
    }
}

/**
 * Possible sync statuses.
 */
enum class SyncStatus {
    /** No sync in progress */
    IDLE,
    /** Preparing to sync (calculating changes) */
    PREPARING,
    /** Actively syncing files */
    SYNCING,
    /** Sync paused by user */
    PAUSED,
    /** Sync encountered an error */
    ERROR,
    /** Waiting for network connection */
    WAITING_FOR_NETWORK,
    /** Waiting for user to resolve conflicts */
    WAITING_FOR_USER,
}

/**
 * Represents a sync error.
 */
data class SyncError(
    /** Unique error ID */
    val id: String,
    /** Error message */
    val message: String,
    /** Path of affected file */
    val filePath: String? = null,
    /** Error type */
    val type: SyncErrorType,
    /** When the error occurred */
    val timestamp: Instant = Instant.now(),
    /** Whether this error is recoverable with retry */
    val recoverable: Boolean = true,
)

/**
 * Types of sync errors.
 */
enum class SyncErrorType {
    NETWORK_ERROR,
    AUTH_ERROR,
    PERMISSION_ERROR,
    FILE_NOT_FOUND,
    CONFLICT,
    STORAGE_FULL,
    QUOTA_EXCEEDED,
    TIMEOUT,
    UNKNOWN,
}
