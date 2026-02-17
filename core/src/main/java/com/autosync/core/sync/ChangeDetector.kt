package com.autosync.core.sync

import com.autosync.core.model.Conflict
import com.autosync.core.model.ConflictType
import com.autosync.core.model.FileMetadata
import com.autosync.core.model.SyncConfig
import com.autosync.core.model.SyncDirection
import com.autosync.core.model.SyncMode
import com.autosync.core.model.SyncOperation
import javax.inject.Inject

/**
 * Detects changes between local and remote file systems and generates sync operations.
 */
class ChangeDetector @Inject constructor() {

    /**
     * Compares local and remote states and generates sync operations.
     * @param localFiles Map of path to local file metadata
     * @param remoteFiles Map of path to remote file metadata
     * @param lastSyncState Map of path to metadata at last successful sync
     * @param config Sync configuration
     * @return Pair of operations to execute and conflicts to resolve
     */
    fun detectChanges(
        localFiles: Map<String, FileMetadata>,
        remoteFiles: Map<String, FileMetadata>,
        lastSyncState: Map<String, FileMetadata>,
        config: SyncConfig,
    ): ChangeDetectionResult {
        val operations = mutableListOf<SyncOperation>()
        val conflicts = mutableListOf<Conflict>()
        val filesInSync = mutableListOf<FileMetadata>()

        val allPaths = (localFiles.keys + remoteFiles.keys + lastSyncState.keys).toSet()

        for (path in allPaths) {
            val local = localFiles[path]
            val remote = remoteFiles[path]
            val lastSync = lastSyncState[path]

            val result = when (config.mode) {
                SyncMode.UPLOAD_ONLY -> detectUploadChanges(path, local, remote, lastSync)
                SyncMode.DOWNLOAD_ONLY -> detectDownloadChanges(path, local, remote, lastSync)
                SyncMode.TWO_WAY -> detectTwoWayChanges(path, local, remote, lastSync)
            }

            operations.addAll(result.operations)
            result.conflict?.let { conflicts.add(it) }
            result.inSyncFile?.let { filesInSync.add(it) }
        }

        // Sort operations by priority (directories first, deletes last)
        val sortedOperations = operations.sortedWith(
            compareBy(
                { it.priority },
                { if (it is SyncOperation.Create && it.item.isDirectory) -it.item.path.count { c -> c == '/' } else 0 },
                { it.createdAt }
            )
        )

        return ChangeDetectionResult(sortedOperations, conflicts, filesInSync)
    }

    private fun detectUploadChanges(
        path: String,
        local: FileMetadata?,
        remote: FileMetadata?,
        lastSync: FileMetadata?,
    ): PathChangeResult {
        val operations = mutableListOf<SyncOperation>()
        var inSyncFile: FileMetadata? = null

        when {
            // New local file -> create on remote
            local != null && remote == null && lastSync == null -> {
                operations.add(SyncOperation.Create(
                    item = local,
                    direction = SyncDirection.LOCAL_TO_REMOTE
                ))
            }
            // Local file updated -> update on remote
            local != null && remote != null && localChanged(local, lastSync) -> {
                if (!local.isDirectory) {
                    operations.add(SyncOperation.Update(
                        item = local,
                        direction = SyncDirection.LOCAL_TO_REMOTE
                    ))
                }
            }
            // Local file deleted -> delete on remote
            local == null && remote != null && lastSync != null -> {
                operations.add(SyncOperation.Delete(
                    path = path,
                    isDirectory = remote.isDirectory,
                    direction = SyncDirection.LOCAL_TO_REMOTE
                ))
            }
            // Files exist on both sides but not in lastSync - check if in sync
            local != null && remote != null && lastSync == null -> {
                if (!local.hasSameContent(remote) && !local.isDirectory) {
                    // Different content - update remote
                    operations.add(SyncOperation.Update(
                        item = local,
                        direction = SyncDirection.LOCAL_TO_REMOTE
                    ))
                } else {
                    // Same content - mark as in sync so deletions will be tracked
                    inSyncFile = local
                }
            }
            // Files already tracked and unchanged - ensure they stay tracked
            local != null && remote != null && lastSync != null && !localChanged(local, lastSync) -> {
                // Keep tracking this file (it's still in sync)
                inSyncFile = local
            }
        }

        return PathChangeResult(operations, inSyncFile = inSyncFile)
    }

    private fun detectDownloadChanges(
        path: String,
        local: FileMetadata?,
        remote: FileMetadata?,
        lastSync: FileMetadata?,
    ): PathChangeResult {
        val operations = mutableListOf<SyncOperation>()
        var inSyncFile: FileMetadata? = null

        when {
            // New remote file -> create on local
            remote != null && local == null && lastSync == null -> {
                operations.add(SyncOperation.Create(
                    item = remote,
                    direction = SyncDirection.REMOTE_TO_LOCAL
                ))
            }
            // Remote file updated -> update on local
            remote != null && local != null && remoteChanged(remote, lastSync) -> {
                if (!remote.isDirectory) {
                    operations.add(SyncOperation.Update(
                        item = remote,
                        direction = SyncDirection.REMOTE_TO_LOCAL
                    ))
                }
            }
            // Remote file deleted -> delete on local
            remote == null && local != null && lastSync != null -> {
                operations.add(SyncOperation.Delete(
                    path = path,
                    isDirectory = local.isDirectory,
                    direction = SyncDirection.REMOTE_TO_LOCAL
                ))
            }
            // Files exist on both sides but not in lastSync - check if in sync
            remote != null && local != null && lastSync == null -> {
                if (!remote.hasSameContent(local) && !remote.isDirectory) {
                    // Different content - update local
                    operations.add(SyncOperation.Update(
                        item = remote,
                        direction = SyncDirection.REMOTE_TO_LOCAL
                    ))
                } else {
                    // Same content - mark as in sync so deletions will be tracked
                    inSyncFile = local
                }
            }
            // Files already tracked and unchanged - ensure they stay tracked
            remote != null && local != null && lastSync != null && !remoteChanged(remote, lastSync) -> {
                inSyncFile = local
            }
        }

        return PathChangeResult(operations, inSyncFile = inSyncFile)
    }

    private fun detectTwoWayChanges(
        path: String,
        local: FileMetadata?,
        remote: FileMetadata?,
        lastSync: FileMetadata?,
    ): PathChangeResult {
        val operations = mutableListOf<SyncOperation>()
        var conflict: Conflict? = null
        var inSyncFile: FileMetadata? = null

        val localChanged = localChanged(local, lastSync)
        val remoteChanged = remoteChanged(remote, lastSync)

        when {
            // Both null - nothing to do
            local == null && remote == null -> {}

            // New local file only -> create on remote
            local != null && remote == null && lastSync == null -> {
                operations.add(SyncOperation.Create(
                    item = local,
                    direction = SyncDirection.LOCAL_TO_REMOTE
                ))
            }

            // New remote file only -> create on local
            local == null && remote != null && lastSync == null -> {
                operations.add(SyncOperation.Create(
                    item = remote,
                    direction = SyncDirection.REMOTE_TO_LOCAL
                ))
            }

            // Both sides have file but not in lastSync
            local != null && remote != null && lastSync == null -> {
                if (!local.hasSameContent(remote) && !local.isDirectory) {
                    // Different content - conflict
                    conflict = Conflict(
                        localFile = local,
                        remoteFile = remote,
                        type = ConflictType.BOTH_CREATED
                    )
                } else {
                    // Same content - mark as in sync so deletions will be tracked
                    inSyncFile = local
                }
            }

            // Local deleted, remote unchanged -> delete on remote
            local == null && remote != null && lastSync != null && !remoteChanged -> {
                operations.add(SyncOperation.Delete(
                    path = path,
                    isDirectory = remote.isDirectory,
                    direction = SyncDirection.LOCAL_TO_REMOTE
                ))
            }

            // Remote deleted, local unchanged -> delete on local
            local != null && remote == null && lastSync != null && !localChanged -> {
                operations.add(SyncOperation.Delete(
                    path = path,
                    isDirectory = local.isDirectory,
                    direction = SyncDirection.REMOTE_TO_LOCAL
                ))
            }

            // Local deleted, remote modified (conflict)
            local == null && remote != null && lastSync != null && remoteChanged -> {
                conflict = Conflict(
                    localFile = lastSync,
                    remoteFile = remote,
                    type = ConflictType.MODIFIED_DELETED
                )
            }

            // Remote deleted, local modified (conflict)
            local != null && remote == null && lastSync != null && localChanged -> {
                conflict = Conflict(
                    localFile = local,
                    remoteFile = lastSync,
                    type = ConflictType.MODIFIED_DELETED
                )
            }

            // Both sides modified (conflict)
            local != null && remote != null && localChanged && remoteChanged -> {
                if (!local.hasSameContent(remote) && !local.isDirectory) {
                    conflict = Conflict(
                        localFile = local,
                        remoteFile = remote,
                        type = ConflictType.BOTH_MODIFIED
                    )
                } else {
                    // Both modified but same content - mark as in sync
                    inSyncFile = local
                }
            }

            // Only local modified -> update on remote
            local != null && remote != null && localChanged && !remoteChanged -> {
                if (!local.isDirectory) {
                    operations.add(SyncOperation.Update(
                        item = local,
                        direction = SyncDirection.LOCAL_TO_REMOTE
                    ))
                }
            }

            // Only remote modified -> update on local
            local != null && remote != null && !localChanged && remoteChanged -> {
                if (!remote.isDirectory) {
                    operations.add(SyncOperation.Update(
                        item = remote,
                        direction = SyncDirection.REMOTE_TO_LOCAL
                    ))
                }
            }

            // Neither changed - files are in sync
            local != null && remote != null && !localChanged && !remoteChanged -> {
                inSyncFile = local
            }
        }

        return PathChangeResult(operations, conflict, inSyncFile)
    }

    private fun localChanged(current: FileMetadata?, lastSync: FileMetadata?): Boolean {
        if (current == null) return lastSync != null
        if (lastSync == null) return true
        return !current.hasSameContent(lastSync) || current.modifiedAt.isAfter(lastSync.modifiedAt)
    }

    private fun remoteChanged(current: FileMetadata?, lastSync: FileMetadata?): Boolean {
        if (current == null) return lastSync != null
        if (lastSync == null) return true
        return !current.hasSameContent(lastSync) || current.modifiedAt.isAfter(lastSync.modifiedAt)
    }
}

/**
 * Result of change detection.
 */
data class ChangeDetectionResult(
    val operations: List<SyncOperation>,
    val conflicts: List<Conflict>,
    /** Files that are already in sync (same content on both sides) and should be tracked */
    val filesInSync: List<FileMetadata> = emptyList(),
)

private data class PathChangeResult(
    val operations: List<SyncOperation>,
    val conflict: Conflict? = null,
    /** File that is already in sync and should be tracked */
    val inSyncFile: FileMetadata? = null,
)
