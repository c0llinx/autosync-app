package com.autosync.data.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.autosync.core.model.SyncDirection
import com.autosync.core.model.SyncOperation
import com.autosync.core.model.FileMetadata
import java.time.Instant

/**
 * Room entity for persisting sync operations in the queue.
 */
@Entity(tableName = "sync_operations")
data class SyncOperationEntity(
    @PrimaryKey
    val id: String,
    val type: OperationType,
    val direction: SyncDirection,
    val priority: Int,
    val createdAt: Long, // Epoch millis
    val retryCount: Int,
    val bytesTransferred: Long,
    // For Create/Update operations
    val filePath: String?,
    val fileName: String?,
    val fileId: String?,
    val fileSize: Long?,
    val fileModifiedAt: Long?,
    val fileHash: String?,
    val isDirectory: Boolean?,
    val mimeType: String?,
    // For Delete operations
    val deletePath: String?,
    val deleteIsDirectory: Boolean?,
    // For Move operations
    val moveFromPath: String?,
    val moveToPath: String?,
    val moveIsDirectory: Boolean?,
    // For resumable uploads
    val resumeToken: String?,
) {
    enum class OperationType {
        CREATE, UPDATE, DELETE, MOVE
    }

    fun toSyncOperation(): SyncOperation {
        return when (type) {
            OperationType.CREATE -> SyncOperation.Create(
                id = id,
                item = toFileMetadata()!!,
                direction = direction,
                priority = priority,
                createdAt = Instant.ofEpochMilli(createdAt),
                retryCount = retryCount,
                bytesTransferred = bytesTransferred
            )
            OperationType.UPDATE -> SyncOperation.Update(
                id = id,
                item = toFileMetadata()!!,
                direction = direction,
                priority = priority,
                createdAt = Instant.ofEpochMilli(createdAt),
                retryCount = retryCount,
                bytesTransferred = bytesTransferred,
                resumeToken = resumeToken
            )
            OperationType.DELETE -> SyncOperation.Delete(
                id = id,
                path = deletePath!!,
                isDirectory = deleteIsDirectory!!,
                direction = direction,
                priority = priority,
                createdAt = Instant.ofEpochMilli(createdAt),
                retryCount = retryCount,
                bytesTransferred = bytesTransferred
            )
            OperationType.MOVE -> SyncOperation.Move(
                id = id,
                fromPath = moveFromPath!!,
                toPath = moveToPath!!,
                isDirectory = moveIsDirectory!!,
                direction = direction,
                priority = priority,
                createdAt = Instant.ofEpochMilli(createdAt),
                retryCount = retryCount,
                bytesTransferred = bytesTransferred
            )
        }
    }

    private fun toFileMetadata(): FileMetadata? {
        if (filePath == null || fileName == null || fileId == null) return null
        return FileMetadata(
            id = fileId,
            path = filePath,
            name = fileName,
            isDirectory = isDirectory ?: false,
            size = fileSize ?: 0,
            modifiedAt = Instant.ofEpochMilli(fileModifiedAt ?: 0),
            hash = fileHash,
            mimeType = mimeType
        )
    }

    companion object {
        fun fromSyncOperation(op: SyncOperation): SyncOperationEntity {
            return when (op) {
                is SyncOperation.Create -> SyncOperationEntity(
                    id = op.id,
                    type = OperationType.CREATE,
                    direction = op.direction,
                    priority = op.priority,
                    createdAt = op.createdAt.toEpochMilli(),
                    retryCount = op.retryCount,
                    bytesTransferred = op.bytesTransferred,
                    filePath = op.item.path,
                    fileName = op.item.name,
                    fileId = op.item.id,
                    fileSize = op.item.size,
                    fileModifiedAt = op.item.modifiedAt.toEpochMilli(),
                    fileHash = op.item.hash,
                    isDirectory = op.item.isDirectory,
                    mimeType = op.item.mimeType,
                    deletePath = null,
                    deleteIsDirectory = null,
                    moveFromPath = null,
                    moveToPath = null,
                    moveIsDirectory = null,
                    resumeToken = null
                )
                is SyncOperation.Update -> SyncOperationEntity(
                    id = op.id,
                    type = OperationType.UPDATE,
                    direction = op.direction,
                    priority = op.priority,
                    createdAt = op.createdAt.toEpochMilli(),
                    retryCount = op.retryCount,
                    bytesTransferred = op.bytesTransferred,
                    filePath = op.item.path,
                    fileName = op.item.name,
                    fileId = op.item.id,
                    fileSize = op.item.size,
                    fileModifiedAt = op.item.modifiedAt.toEpochMilli(),
                    fileHash = op.item.hash,
                    isDirectory = op.item.isDirectory,
                    mimeType = op.item.mimeType,
                    deletePath = null,
                    deleteIsDirectory = null,
                    moveFromPath = null,
                    moveToPath = null,
                    moveIsDirectory = null,
                    resumeToken = op.resumeToken
                )
                is SyncOperation.Delete -> SyncOperationEntity(
                    id = op.id,
                    type = OperationType.DELETE,
                    direction = op.direction,
                    priority = op.priority,
                    createdAt = op.createdAt.toEpochMilli(),
                    retryCount = op.retryCount,
                    bytesTransferred = op.bytesTransferred,
                    filePath = null,
                    fileName = null,
                    fileId = null,
                    fileSize = null,
                    fileModifiedAt = null,
                    fileHash = null,
                    isDirectory = null,
                    mimeType = null,
                    deletePath = op.path,
                    deleteIsDirectory = op.isDirectory,
                    moveFromPath = null,
                    moveToPath = null,
                    moveIsDirectory = null,
                    resumeToken = null
                )
                is SyncOperation.Move -> SyncOperationEntity(
                    id = op.id,
                    type = OperationType.MOVE,
                    direction = op.direction,
                    priority = op.priority,
                    createdAt = op.createdAt.toEpochMilli(),
                    retryCount = op.retryCount,
                    bytesTransferred = op.bytesTransferred,
                    filePath = null,
                    fileName = null,
                    fileId = null,
                    fileSize = null,
                    fileModifiedAt = null,
                    fileHash = null,
                    isDirectory = null,
                    mimeType = null,
                    deletePath = null,
                    deleteIsDirectory = null,
                    moveFromPath = op.fromPath,
                    moveToPath = op.toPath,
                    moveIsDirectory = op.isDirectory,
                    resumeToken = null
                )
            }
        }
    }
}
