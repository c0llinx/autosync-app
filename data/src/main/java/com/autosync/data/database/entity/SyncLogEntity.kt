package com.autosync.data.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.autosync.core.logging.LogCategory
import com.autosync.core.logging.LogLevel
import com.autosync.core.logging.SyncLogEvent
import java.time.Instant

/**
 * Room entity for persisting sync log events.
 */
@Entity(tableName = "sync_logs")
data class SyncLogEntity(
    @PrimaryKey
    val id: String,
    val timestamp: Long, // Epoch millis
    val level: LogLevel,
    val category: LogCategory,
    val message: String,
    val filePath: String?,
    val details: String?,
) {
    fun toSyncLogEvent(): SyncLogEvent {
        return SyncLogEvent(
            id = id,
            timestamp = Instant.ofEpochMilli(timestamp),
            level = level,
            category = category,
            message = message,
            filePath = filePath,
            details = details
        )
    }

    companion object {
        fun fromSyncLogEvent(event: SyncLogEvent): SyncLogEntity {
            return SyncLogEntity(
                id = event.id,
                timestamp = event.timestamp.toEpochMilli(),
                level = event.level,
                category = event.category,
                message = event.message,
                filePath = event.filePath,
                details = event.details
            )
        }
    }
}
