package com.autosync.core.logging

import java.time.Instant

/**
 * Platform-agnostic logging interface for the sync engine.
 */
interface SyncLogger {
    fun debug(tag: String, message: String)
    fun info(tag: String, message: String)
    fun warn(tag: String, message: String, throwable: Throwable? = null)
    fun error(tag: String, message: String, throwable: Throwable? = null)

    /**
     * Logs a sync event for the sync history/UI.
     */
    fun logSyncEvent(event: SyncLogEvent)

    /**
     * Gets recent sync events for display.
     */
    suspend fun getRecentEvents(limit: Int = 100): List<SyncLogEvent>
}

/**
 * A logged sync event for history tracking.
 */
data class SyncLogEvent(
    val id: String,
    val timestamp: Instant = Instant.now(),
    val level: LogLevel,
    val category: LogCategory,
    val message: String,
    val filePath: String? = null,
    val details: String? = null,
)

enum class LogLevel {
    DEBUG,
    INFO,
    WARNING,
    ERROR,
}

enum class LogCategory {
    SYNC_START,
    SYNC_COMPLETE,
    SYNC_ERROR,
    FILE_UPLOAD,
    FILE_DOWNLOAD,
    FILE_DELETE,
    FILE_MOVE,
    CONFLICT,
    NETWORK,
    AUTH,
    SCHEDULER,
}
