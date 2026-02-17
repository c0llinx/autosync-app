package com.autosync.core.model

import java.time.Instant
import java.util.UUID

/**
 * Represents a sync conflict that needs resolution.
 */
data class Conflict(
    /** Unique conflict ID */
    val id: String = UUID.randomUUID().toString(),
    /** Local file metadata */
    val localFile: FileMetadata,
    /** Remote file metadata */
    val remoteFile: FileMetadata,
    /** Type of conflict */
    val type: ConflictType,
    /** When the conflict was detected */
    val detectedAt: Instant = Instant.now(),
    /** User's resolution choice (null if pending) */
    val resolution: ConflictResolution? = null,
)

/**
 * Types of conflicts that can occur.
 */
enum class ConflictType {
    /** Both sides modified the same file */
    BOTH_MODIFIED,
    /** File was modified on one side and deleted on the other */
    MODIFIED_DELETED,
    /** Same file created on both sides with different content */
    BOTH_CREATED,
}

/**
 * User's resolution for a conflict.
 */
enum class ConflictResolution {
    /** Keep the local version */
    KEEP_LOCAL,
    /** Keep the remote version */
    KEEP_REMOTE,
    /** Keep both files (rename one) */
    KEEP_BOTH,
    /** Skip this file for now */
    SKIP,
}

/**
 * Result of conflict resolution.
 */
data class ConflictResolutionResult(
    val conflict: Conflict,
    val operations: List<SyncOperation>,
)
