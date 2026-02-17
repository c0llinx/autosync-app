package com.autosync.data.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.autosync.core.model.FileMetadata
import com.autosync.core.model.SyncDirection
import com.autosync.core.model.SyncOperation
import java.time.Instant

/**
 * Entity representing a queued sync operation.
 * Used for queue persistence across app restarts.
 */
@Entity(tableName = "pending_operations")
data class PendingOperationEntity(
    @PrimaryKey
    val id: String,
    val operationType: String,
    val direction: String,
    val priority: Int,
    val createdAt: Long,
    val retryCount: Int,
    val bytesTransferred: Long,
    val path: String,
    val targetPath: String?, // For move operations
    val isDirectory: Boolean,
    val fileId: String?,
    val fileName: String?,
    val fileSize: Long,
    val fileModifiedAt: Long?,
    val fileHash: String?,
    val resumeToken: String?,
) {
    fun toSyncOperation(): SyncOperation {
        val dir = SyncDirection.valueOf(direction)

        return when (operationType) {
            "CREATE" -> SyncOperation.Create(
                id = id,
                item = toFileMetadata()!!,
                direction = dir,
                priority = priority,
                createdAt = Instant.ofEpochMilli(createdAt),
                retryCount = retryCount,
                bytesTransferred = bytesTransferred
            )
            "UPDATE" -> SyncOperation.Update(
                id = id,
                item = toFileMetadata()!!,
                direction = dir,
                priority = priority,
                createdAt = Instant.ofEpochMilli(createdAt),
                retryCount = retryCount,
                bytesTransferred = bytesTransferred,
                resumeToken = resumeToken
            )
            "DELETE" -> SyncOperation.Delete(
                id = id,
                path = path,
                isDirectory = isDirectory,
                direction = dir,
                priority = priority,
                createdAt = Instant.ofEpochMilli(createdAt),
                retryCount = retryCount,
                bytesTransferred = bytesTransferred
            )
            "MOVE" -> SyncOperation.Move(
                id = id,
                fromPath = path,
                toPath = targetPath!!,
                isDirectory = isDirectory,
                direction = dir,
                priority = priority,
                createdAt = Instant.ofEpochMilli(createdAt),
                retryCount = retryCount,
                bytesTransferred = bytesTransferred
            )
            else -> throw IllegalArgumentException("Unknown operation type: $operationType")
        }
    }

    private fun toFileMetadata(): FileMetadata? {
        if (fileId == null || fileName == null) return null
        return FileMetadata(
            id = fileId,
            path = path,
            name = fileName,
            isDirectory = isDirectory,
            size = fileSize,
            modifiedAt = Instant.ofEpochMilli(fileModifiedAt ?: 0),
            hash = fileHash
        )
    }

    companion object {
        fun fromSyncOperation(op: SyncOperation): PendingOperationEntity {
            return when (op) {
                is SyncOperation.Create -> PendingOperationEntity(
                    id = op.id,
                    operationType = "CREATE",
                    direction = op.direction.name,
                    priority = op.priority,
                    createdAt = op.createdAt.toEpochMilli(),
                    retryCount = op.retryCount,
                    bytesTransferred = op.bytesTransferred,
                    path = op.item.path,
                    targetPath = null,
                    isDirectory = op.item.isDirectory,
                    fileId = op.item.id,
                    fileName = op.item.name,
                    fileSize = op.item.size,
                    fileModifiedAt = op.item.modifiedAt.toEpochMilli(),
                    fileHash = op.item.hash,
                    resumeToken = null
                )
                is SyncOperation.Update -> PendingOperationEntity(
                    id = op.id,
                    operationType = "UPDATE",
                    direction = op.direction.name,
                    priority = op.priority,
                    createdAt = op.createdAt.toEpochMilli(),
                    retryCount = op.retryCount,
                    bytesTransferred = op.bytesTransferred,
                    path = op.item.path,
                    targetPath = null,
                    isDirectory = op.item.isDirectory,
                    fileId = op.item.id,
                    fileName = op.item.name,
                    fileSize = op.item.size,
                    fileModifiedAt = op.item.modifiedAt.toEpochMilli(),
                    fileHash = op.item.hash,
                    resumeToken = op.resumeToken
                )
                is SyncOperation.Delete -> PendingOperationEntity(
                    id = op.id,
                    operationType = "DELETE",
                    direction = op.direction.name,
                    priority = op.priority,
                    createdAt = op.createdAt.toEpochMilli(),
                    retryCount = op.retryCount,
                    bytesTransferred = op.bytesTransferred,
                    path = op.path,
                    targetPath = null,
                    isDirectory = op.isDirectory,
                    fileId = null,
                    fileName = null,
                    fileSize = 0,
                    fileModifiedAt = null,
                    fileHash = null,
                    resumeToken = null
                )
                is SyncOperation.Move -> PendingOperationEntity(
                    id = op.id,
                    operationType = "MOVE",
                    direction = op.direction.name,
                    priority = op.priority,
                    createdAt = op.createdAt.toEpochMilli(),
                    retryCount = op.retryCount,
                    bytesTransferred = op.bytesTransferred,
                    path = op.fromPath,
                    targetPath = op.toPath,
                    isDirectory = op.isDirectory,
                    fileId = null,
                    fileName = null,
                    fileSize = 0,
                    fileModifiedAt = null,
                    fileHash = null,
                    resumeToken = null
                )
            }
        }
    }
}
