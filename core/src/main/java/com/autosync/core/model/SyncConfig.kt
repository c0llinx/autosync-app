package com.autosync.core.model

/**
 * Configuration for the sync operation.
 */
data class SyncConfig(
    /** Sync mode (direction) */
    val mode: SyncMode,
    /** Sync interval */
    val interval: SyncInterval,
    /** Conflict resolution strategy for two-way sync */
    val conflictStrategy: ConflictStrategy,
    /** Whether to use battery-friendly mode */
    val batteryFriendlyMode: Boolean,
    /** Local folder URI (SAF document tree URI) */
    val localFolderUri: String?,
    /** Google Drive folder ID */
    val driveFolderId: String?,
    /** Maximum retry attempts for failed operations */
    val maxRetries: Int = 3,
    /** Whether to sync hidden files (starting with .) */
    val syncHiddenFiles: Boolean = false,
    /** File patterns to exclude from sync */
    val excludePatterns: List<String> = emptyList(),
)

/**
 * Sync direction/mode.
 */
enum class SyncMode {
    /** Upload local files to Drive (local is source of truth) */
    UPLOAD_ONLY,
    /** Download Drive files to local (Drive is source of truth) */
    DOWNLOAD_ONLY,
    /** Two-way sync with conflict detection */
    TWO_WAY,
}

/**
 * Available sync intervals.
 */
enum class SyncInterval(val minutes: Int) {
    ONE_MINUTE(1),
    THREE_MINUTES(3),
    FIVE_MINUTES(5),
    FIFTEEN_MINUTES(15),
    THIRTY_MINUTES(30),
    ONE_HOUR(60),
    DAILY(1440);

    /**
     * Returns true if this interval should use reliable mode (foreground service scheduling).
     * Intervals < 15 minutes cannot be reliably scheduled with WorkManager.
     */
    val requiresReliableMode: Boolean
        get() = minutes < 15

    /**
     * Returns true if WorkManager periodic scheduling is appropriate.
     */
    val canUseWorkManager: Boolean
        get() = minutes >= 15

    /**
     * Human-readable display name.
     */
    val displayName: String
        get() = when (this) {
            ONE_MINUTE -> "Every minute"
            THREE_MINUTES -> "Every 3 minutes"
            FIVE_MINUTES -> "Every 5 minutes"
            FIFTEEN_MINUTES -> "Every 15 minutes"
            THIRTY_MINUTES -> "Every 30 minutes"
            ONE_HOUR -> "Every hour"
            DAILY -> "Daily"
        }
}

/**
 * Strategy for resolving conflicts in two-way sync.
 */
enum class ConflictStrategy {
    /** Keep both files, rename the conflicting one with a suffix */
    KEEP_BOTH,
    /** Local version always wins */
    PREFER_LOCAL,
    /** Remote version always wins */
    PREFER_REMOTE,
    /** Queue for user decision */
    ASK_USER,
}
