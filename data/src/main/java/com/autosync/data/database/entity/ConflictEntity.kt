package com.autosync.data.database.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.autosync.core.model.Conflict
import com.autosync.core.model.ConflictResolution
import com.autosync.core.model.ConflictType
import com.autosync.core.model.FileMetadata
import java.time.Instant

/**
 * Room entity for persisting sync conflicts that require user resolution.
 */
@Entity(tableName = "conflicts")
data class ConflictEntity(
    @PrimaryKey
    val id: String,
    val type: ConflictType,
    val detectedAt: Long, // Epoch millis
    val resolution: ConflictResolution?,
    // Local file metadata
    val localPath: String,
    val localId: String,
    val localName: String,
    val localIsDirectory: Boolean,
    val localSize: Long,
    val localModifiedAt: Long,
    val localHash: String?,
    val localMimeType: String?,
    // Remote file metadata
    val remotePath: String,
    val remoteId: String,
    val remoteName: String,
    val remoteIsDirectory: Boolean,
    val remoteSize: Long,
    val remoteModifiedAt: Long,
    val remoteHash: String?,
    val remoteMimeType: String?,
) {
    fun toConflict(): Conflict {
        return Conflict(
            id = id,
            localFile = FileMetadata(
                id = localId,
                path = localPath,
                name = localName,
                isDirectory = localIsDirectory,
                size = localSize,
                modifiedAt = Instant.ofEpochMilli(localModifiedAt),
                hash = localHash,
                mimeType = localMimeType
            ),
            remoteFile = FileMetadata(
                id = remoteId,
                path = remotePath,
                name = remoteName,
                isDirectory = remoteIsDirectory,
                size = remoteSize,
                modifiedAt = Instant.ofEpochMilli(remoteModifiedAt),
                hash = remoteHash,
                mimeType = remoteMimeType
            ),
            type = type,
            detectedAt = Instant.ofEpochMilli(detectedAt),
            resolution = resolution
        )
    }

    companion object {
        fun fromConflict(conflict: Conflict): ConflictEntity {
            return ConflictEntity(
                id = conflict.id,
                type = conflict.type,
                detectedAt = conflict.detectedAt.toEpochMilli(),
                resolution = conflict.resolution,
                localPath = conflict.localFile.path,
                localId = conflict.localFile.id,
                localName = conflict.localFile.name,
                localIsDirectory = conflict.localFile.isDirectory,
                localSize = conflict.localFile.size,
                localModifiedAt = conflict.localFile.modifiedAt.toEpochMilli(),
                localHash = conflict.localFile.hash,
                localMimeType = conflict.localFile.mimeType,
                remotePath = conflict.remoteFile.path,
                remoteId = conflict.remoteFile.id,
                remoteName = conflict.remoteFile.name,
                remoteIsDirectory = conflict.remoteFile.isDirectory,
                remoteSize = conflict.remoteFile.size,
                remoteModifiedAt = conflict.remoteFile.modifiedAt.toEpochMilli(),
                remoteHash = conflict.remoteFile.hash,
                remoteMimeType = conflict.remoteFile.mimeType
            )
        }
    }
}
