package com.autosync.core.adapter

import com.autosync.core.model.FileMetadata
import kotlinx.coroutines.flow.Flow
import java.io.InputStream
import java.io.OutputStream

/**
 * Interface for storage adapters (local filesystem, Google Drive, etc.)
 * This interface is designed to be platform-agnostic for KMP compatibility.
 */
interface StorageAdapter {
    /**
     * Unique identifier for this adapter (e.g., "local", "drive").
     */
    val adapterId: String

    /**
     * Lists all files and directories in the given path.
     * @param path Relative path from sync root (empty string for root)
     * @param recursive If true, lists all descendants recursively
     * @return Flow of file metadata
     */
    suspend fun listFiles(path: String = "", recursive: Boolean = false): Flow<FileMetadata>

    /**
     * Gets metadata for a specific file or directory.
     * @param path Relative path from sync root
     * @return File metadata or null if not found
     */
    suspend fun getFile(path: String): FileMetadata?

    /**
     * Gets file metadata by its unique ID.
     * @param id The file's unique identifier
     * @return File metadata or null if not found
     */
    suspend fun getFileById(id: String): FileMetadata?

    /**
     * Opens an input stream to read file content.
     * @param path Relative path from sync root
     * @return Input stream for reading
     */
    suspend fun openInputStream(path: String): InputStream

    /**
     * Opens an output stream to write file content.
     * @param path Relative path from sync root
     * @param append If true, append to existing content
     * @return Output stream for writing
     */
    suspend fun openOutputStream(path: String, append: Boolean = false): OutputStream

    /**
     * Writes file content from an input stream.
     * @param path Relative path from sync root
     * @param inputStream Source stream to read from
     * @param size Total size of content (for progress tracking)
     * @param onProgress Callback for progress updates (bytes written)
     * @return Result with file metadata on success
     */
    suspend fun writeFile(
        path: String,
        inputStream: InputStream,
        size: Long,
        onProgress: (Long) -> Unit = {},
    ): Result<FileMetadata>

    /**
     * Writes file content with resumable upload support.
     * @param path Relative path from sync root
     * @param inputStream Source stream to read from
     * @param size Total size of content
     * @param resumeToken Token from previous interrupted upload (null for new upload)
     * @param onProgress Callback for progress updates
     * @return Result with ResumeResult (contains new metadata or resume token)
     */
    suspend fun writeFileResumable(
        path: String,
        inputStream: InputStream,
        size: Long,
        resumeToken: String? = null,
        onProgress: (Long) -> Unit = {},
    ): Result<ResumeResult>

    /**
     * Deletes a file or directory.
     * @param path Relative path from sync root
     * @param recursive If true, delete directory contents recursively
     * @return Result indicating success or failure
     */
    suspend fun delete(path: String, recursive: Boolean = false): Result<Unit>

    /**
     * Moves or renames a file or directory.
     * @param fromPath Current path
     * @param toPath New path
     * @return Result with new file metadata on success
     */
    suspend fun move(fromPath: String, toPath: String): Result<FileMetadata>

    /**
     * Creates a directory.
     * @param path Directory path to create
     * @return Result with directory metadata on success
     */
    suspend fun createDirectory(path: String): Result<FileMetadata>

    /**
     * Checks if a file or directory exists.
     * @param path Relative path from sync root
     * @return True if exists
     */
    suspend fun exists(path: String): Boolean

    /**
     * Gets all changes since the given token.
     * @param changeToken Token from previous change query (null for all)
     * @return Change set with new token and changed files
     */
    suspend fun getChanges(changeToken: String?): ChangeSet

    /**
     * Computes the hash of a file's content.
     * @param path Relative path from sync root
     * @return MD5 hash of file content
     */
    suspend fun computeHash(path: String): String?
}

/**
 * Result of a resumable write operation.
 */
sealed class ResumeResult {
    /** Upload completed successfully */
    data class Complete(val metadata: FileMetadata) : ResumeResult()
    /** Upload was interrupted, can be resumed */
    data class Incomplete(val resumeToken: String, val bytesUploaded: Long) : ResumeResult()
}

/**
 * Represents a set of changes from a storage adapter.
 */
data class ChangeSet(
    /** Token to use for next change query */
    val newToken: String,
    /** Files that were created or modified */
    val created: List<FileMetadata>,
    /** Files that were deleted (paths only) */
    val deleted: List<String>,
    /** True if there are more changes to fetch */
    val hasMore: Boolean,
)
