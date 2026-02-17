package com.autosync.data.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.autosync.core.model.FileMetadata
import java.time.Instant

/**
 * Room entity for tracking the last synced state of files.
 * Used for change detection between syncs.
 */
@Entity(tableName = "file_sync_state")
data class FileSyncStateEntity(
    @PrimaryKey
    val path: String,
    val id: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val modifiedAt: Long, // Epoch millis
    val hash: String?,
    val mimeType: String?,
    val lastSyncedAt: Long, // When this state was recorded
) {
    fun toFileMetadata(): FileMetadata {
        return FileMetadata(
            id = id,
            path = path,
            name = name,
            isDirectory = isDirectory,
            size = size,
            modifiedAt = Instant.ofEpochMilli(modifiedAt),
            hash = hash,
            mimeType = mimeType
        )
    }

    companion object {
        fun fromFileMetadata(metadata: FileMetadata): FileSyncStateEntity {
            return FileSyncStateEntity(
                path = metadata.path,
                id = metadata.id,
                name = metadata.name,
                isDirectory = metadata.isDirectory,
                size = metadata.size,
                modifiedAt = metadata.modifiedAt.toEpochMilli(),
                hash = metadata.hash,
                mimeType = metadata.mimeType,
                lastSyncedAt = System.currentTimeMillis()
            )
        }
    }
}
