package com.autosync.core.model

import java.time.Instant

/**
 * Represents metadata for a file or directory in the sync system.
 * This is a platform-agnostic representation that works across local filesystem and cloud storage.
 */
data class FileMetadata(
    /** Unique identifier (inode on local, fileId on Drive) */
    val id: String,
    /** Relative path from sync root */
    val path: String,
    /** File or folder name */
    val name: String,
    /** True if this is a directory */
    val isDirectory: Boolean,
    /** File size in bytes (0 for directories) */
    val size: Long,
    /** Last modification timestamp */
    val modifiedAt: Instant,
    /** Content hash for change detection (MD5 or SHA256) */
    val hash: String? = null,
    /** Parent directory path */
    val parentPath: String? = null,
    /** MIME type if available */
    val mimeType: String? = null,
) {
    companion object {
        const val DIRECTORY_MIME_TYPE = "application/vnd.google-apps.folder"
    }

    val isFile: Boolean get() = !isDirectory

    /**
     * Returns the file extension or empty string if none.
     */
    val extension: String
        get() = name.substringAfterLast('.', "")

    /**
     * Checks if this file has the same content as another based on hash and size.
     */
    fun hasSameContent(other: FileMetadata): Boolean {
        if (size != other.size) return false
        if (hash != null && other.hash != null) {
            return hash == other.hash
        }
        return false
    }
}
