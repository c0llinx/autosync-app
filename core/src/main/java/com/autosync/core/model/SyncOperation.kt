package com.autosync.core.model

import java.time.Instant
import java.util.UUID

/**
 * Represents a sync operation to be executed.
 */
sealed class SyncOperation {
    /** Unique operation ID */
    abstract val id: String
    /** Direction of the sync operation */
    abstract val direction: SyncDirection
    /** Priority for queue ordering (lower = higher priority) */
    abstract val priority: Int
    /** When this operation was created */
    abstract val createdAt: Instant
    /** Number of retry attempts */
    abstract val retryCount: Int
    /** Bytes transferred so far (for resumable uploads) */
    abstract val bytesTransferred: Long

    /**
     * Create a new file or directory.
     */
    data class Create(
        override val id: String = UUID.randomUUID().toString(),
        val item: FileMetadata,
        override val direction: SyncDirection,
        override val priority: Int = PRIORITY_CREATE,
        override val createdAt: Instant = Instant.now(),
        override val retryCount: Int = 0,
        override val bytesTransferred: Long = 0,
    ) : SyncOperation()

    /**
     * Update an existing file's content.
     */
    data class Update(
        override val id: String = UUID.randomUUID().toString(),
        val item: FileMetadata,
        override val direction: SyncDirection,
        override val priority: Int = PRIORITY_UPDATE,
        override val createdAt: Instant = Instant.now(),
        override val retryCount: Int = 0,
        override val bytesTransferred: Long = 0,
        /** Resume token for large file uploads */
        val resumeToken: String? = null,
    ) : SyncOperation()

    /**
     * Delete a file or directory.
     */
    data class Delete(
        override val id: String = UUID.randomUUID().toString(),
        val path: String,
        val isDirectory: Boolean,
        override val direction: SyncDirection,
        override val priority: Int = PRIORITY_DELETE,
        override val createdAt: Instant = Instant.now(),
        override val retryCount: Int = 0,
        override val bytesTransferred: Long = 0,
    ) : SyncOperation()

    /**
     * Move or rename a file or directory.
     */
    data class Move(
        override val id: String = UUID.randomUUID().toString(),
        val fromPath: String,
        val toPath: String,
        val isDirectory: Boolean,
        override val direction: SyncDirection,
        override val priority: Int = PRIORITY_MOVE,
        override val createdAt: Instant = Instant.now(),
        override val retryCount: Int = 0,
        override val bytesTransferred: Long = 0,
    ) : SyncOperation()

    /**
     * Returns a copy with incremented retry count.
     */
    fun withRetry(): SyncOperation = when (this) {
        is Create -> copy(retryCount = retryCount + 1)
        is Update -> copy(retryCount = retryCount + 1)
        is Delete -> copy(retryCount = retryCount + 1)
        is Move -> copy(retryCount = retryCount + 1)
    }

    /**
     * Returns a copy with updated bytes transferred.
     */
    fun withProgress(bytes: Long): SyncOperation = when (this) {
        is Create -> copy(bytesTransferred = bytes)
        is Update -> copy(bytesTransferred = bytes)
        is Delete -> this
        is Move -> this
    }

    companion object {
        // Priority values (lower = executed first)
        const val PRIORITY_CREATE = 10  // Create directories first
        const val PRIORITY_MOVE = 20    // Then moves/renames
        const val PRIORITY_UPDATE = 30  // Then updates
        const val PRIORITY_DELETE = 100 // Deletes last
    }
}

/**
 * Direction of a sync operation.
 */
enum class SyncDirection {
    LOCAL_TO_REMOTE,
    REMOTE_TO_LOCAL,
}
