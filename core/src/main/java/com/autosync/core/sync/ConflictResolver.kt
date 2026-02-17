package com.autosync.core.sync

import com.autosync.core.model.Conflict
import com.autosync.core.model.ConflictResolution
import com.autosync.core.model.ConflictResolutionResult
import com.autosync.core.model.ConflictStrategy
import com.autosync.core.model.ConflictType
import com.autosync.core.model.SyncDirection
import com.autosync.core.model.SyncOperation
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/**
 * Resolves sync conflicts based on configured strategy.
 */
class ConflictResolver @Inject constructor() {

    private val conflictSuffixFormatter = DateTimeFormatter
        .ofPattern("yyyy-MM-dd_HHmmss")
        .withZone(ZoneId.systemDefault())

    /**
     * Resolves a conflict automatically based on the configured strategy.
     * @param conflict The conflict to resolve
     * @param strategy The configured conflict resolution strategy
     * @return Resolution result with operations to execute, or null if user input needed
     */
    fun resolveAutomatically(
        conflict: Conflict,
        strategy: ConflictStrategy,
    ): ConflictResolutionResult? {
        return when (strategy) {
            ConflictStrategy.KEEP_BOTH -> resolveKeepBoth(conflict)
            ConflictStrategy.PREFER_LOCAL -> resolvePreferLocal(conflict)
            ConflictStrategy.PREFER_REMOTE -> resolvePreferRemote(conflict)
            ConflictStrategy.ASK_USER -> null // Requires user input
        }
    }

    /**
     * Resolves a conflict with a user-provided resolution.
     * @param conflict The conflict to resolve
     * @param resolution The user's chosen resolution
     * @return Resolution result with operations to execute
     */
    fun resolveWithUserChoice(
        conflict: Conflict,
        resolution: ConflictResolution,
    ): ConflictResolutionResult {
        return when (resolution) {
            ConflictResolution.KEEP_LOCAL -> resolvePreferLocal(conflict)
            ConflictResolution.KEEP_REMOTE -> resolvePreferRemote(conflict)
            ConflictResolution.KEEP_BOTH -> resolveKeepBoth(conflict)
            ConflictResolution.SKIP -> ConflictResolutionResult(
                conflict = conflict.copy(resolution = resolution),
                operations = emptyList()
            )
        }
    }

    private fun resolveKeepBoth(conflict: Conflict): ConflictResolutionResult {
        val operations = mutableListOf<SyncOperation>()

        when (conflict.type) {
            ConflictType.BOTH_MODIFIED, ConflictType.BOTH_CREATED -> {
                // Rename local file with conflict suffix and upload
                val localRenamedPath = generateConflictPath(conflict.localFile.path, "local")
                operations.add(SyncOperation.Move(
                    fromPath = conflict.localFile.path,
                    toPath = localRenamedPath,
                    isDirectory = false,
                    direction = SyncDirection.REMOTE_TO_LOCAL // Move locally first
                ))
                // Download remote version to original path
                operations.add(SyncOperation.Create(
                    item = conflict.remoteFile,
                    direction = SyncDirection.REMOTE_TO_LOCAL
                ))
                // Upload renamed local version
                operations.add(SyncOperation.Create(
                    item = conflict.localFile.copy(path = localRenamedPath),
                    direction = SyncDirection.LOCAL_TO_REMOTE
                ))
            }
            ConflictType.MODIFIED_DELETED -> {
                // Keep the modified version
                if (conflict.localFile.modifiedAt.isAfter(conflict.remoteFile.modifiedAt)) {
                    // Local was modified, remote was deleted -> restore to remote
                    operations.add(SyncOperation.Create(
                        item = conflict.localFile,
                        direction = SyncDirection.LOCAL_TO_REMOTE
                    ))
                } else {
                    // Remote was modified, local was deleted -> restore to local
                    operations.add(SyncOperation.Create(
                        item = conflict.remoteFile,
                        direction = SyncDirection.REMOTE_TO_LOCAL
                    ))
                }
            }
        }

        return ConflictResolutionResult(
            conflict = conflict.copy(resolution = ConflictResolution.KEEP_BOTH),
            operations = operations
        )
    }

    private fun resolvePreferLocal(conflict: Conflict): ConflictResolutionResult {
        val operations = mutableListOf<SyncOperation>()

        when (conflict.type) {
            ConflictType.BOTH_MODIFIED, ConflictType.BOTH_CREATED -> {
                // Overwrite remote with local
                operations.add(SyncOperation.Update(
                    item = conflict.localFile,
                    direction = SyncDirection.LOCAL_TO_REMOTE
                ))
            }
            ConflictType.MODIFIED_DELETED -> {
                // If local file exists, upload it; otherwise delete remote
                if (conflict.localFile.modifiedAt.isAfter(conflict.remoteFile.modifiedAt)) {
                    operations.add(SyncOperation.Create(
                        item = conflict.localFile,
                        direction = SyncDirection.LOCAL_TO_REMOTE
                    ))
                } else {
                    operations.add(SyncOperation.Delete(
                        path = conflict.remoteFile.path,
                        isDirectory = false,
                        direction = SyncDirection.LOCAL_TO_REMOTE
                    ))
                }
            }
        }

        return ConflictResolutionResult(
            conflict = conflict.copy(resolution = ConflictResolution.KEEP_LOCAL),
            operations = operations
        )
    }

    private fun resolvePreferRemote(conflict: Conflict): ConflictResolutionResult {
        val operations = mutableListOf<SyncOperation>()

        when (conflict.type) {
            ConflictType.BOTH_MODIFIED, ConflictType.BOTH_CREATED -> {
                // Overwrite local with remote
                operations.add(SyncOperation.Update(
                    item = conflict.remoteFile,
                    direction = SyncDirection.REMOTE_TO_LOCAL
                ))
            }
            ConflictType.MODIFIED_DELETED -> {
                // If remote file exists, download it; otherwise delete local
                if (conflict.remoteFile.modifiedAt.isAfter(conflict.localFile.modifiedAt)) {
                    operations.add(SyncOperation.Create(
                        item = conflict.remoteFile,
                        direction = SyncDirection.REMOTE_TO_LOCAL
                    ))
                } else {
                    operations.add(SyncOperation.Delete(
                        path = conflict.localFile.path,
                        isDirectory = false,
                        direction = SyncDirection.REMOTE_TO_LOCAL
                    ))
                }
            }
        }

        return ConflictResolutionResult(
            conflict = conflict.copy(resolution = ConflictResolution.KEEP_REMOTE),
            operations = operations
        )
    }

    /**
     * Generates a conflict path by adding a suffix before the extension.
     * Example: "notes.md" -> "notes_local_2024-01-15_143052.md"
     */
    private fun generateConflictPath(originalPath: String, source: String): String {
        val timestamp = conflictSuffixFormatter.format(Instant.now())
        val lastDot = originalPath.lastIndexOf('.')
        return if (lastDot > 0) {
            "${originalPath.substring(0, lastDot)}_${source}_$timestamp${originalPath.substring(lastDot)}"
        } else {
            "${originalPath}_${source}_$timestamp"
        }
    }
}
