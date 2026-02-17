package com.autosync.data.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.autosync.core.model.FileMetadata
import java.time.Instant

/**
 * Entity representing a file's state at last successful sync.
 * Used for change detection.
 */
@Entity(
    tableName = "file_states",
    indices = [Index(value = ["path"], unique = true)]
)
data class FileStateEntity(
    @PrimaryKey
    val id: String,
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val modifiedAt: Long,
    val hash: String?,
    val parentPath: String?,
    val mimeType: String?,
    val syncedAt: Long,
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
            parentPath = parentPath,
            mimeType = mimeType
        )
    }

    companion object {
        fun fromFileMetadata(metadata: FileMetadata): FileStateEntity {
            return FileStateEntity(
                id = metadata.id,
                path = metadata.path,
                name = metadata.name,
                isDirectory = metadata.isDirectory,
                size = metadata.size,
                modifiedAt = metadata.modifiedAt.toEpochMilli(),
                hash = metadata.hash,
                parentPath = metadata.parentPath,
                mimeType = metadata.mimeType,
                syncedAt = System.currentTimeMillis()
            )
        }
    }
}
