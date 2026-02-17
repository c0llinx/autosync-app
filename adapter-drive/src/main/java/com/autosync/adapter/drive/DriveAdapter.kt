package com.autosync.adapter.drive

import com.autosync.core.adapter.ChangeSet
import com.autosync.core.adapter.ResumeResult
import com.autosync.core.adapter.StorageAdapter
import com.autosync.core.model.FileMetadata
import com.google.api.client.http.InputStreamContent
import com.google.api.services.drive.Drive
import com.google.api.services.drive.model.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.Instant
import javax.inject.Inject

/**
 * StorageAdapter implementation for Google Drive using Drive API v3.
 */
class DriveAdapter @Inject constructor(
    private val resumableUploader: ResumableUploader,
) : StorageAdapter {

    override val adapterId: String = "drive"

    private var driveService: Drive? = null
    private var rootFolderId: String? = null

    // Cache for path to file ID mapping
    private val pathToIdCache = mutableMapOf<String, String>()

    /**
     * Initializes the adapter with Drive service and root folder.
     * @param driveService The Google Drive service instance
     * @param rootFolderId The ID of the root folder to sync
     * @param accessTokenProvider A function that returns the current OAuth access token
     */
    fun initialize(driveService: Drive, rootFolderId: String, accessTokenProvider: () -> String?) {
        this.driveService = driveService
        this.rootFolderId = rootFolderId
        resumableUploader.initialize(driveService, accessTokenProvider)
        pathToIdCache.clear()
        pathToIdCache[""] = rootFolderId
    }

    private fun requireService(): Drive {
        return driveService ?: throw IllegalStateException("Drive service not initialized")
    }

    private fun requireRootId(): String {
        return rootFolderId ?: throw IllegalStateException("Root folder ID not set")
    }

    override suspend fun listFiles(path: String, recursive: Boolean): Flow<FileMetadata> = flow {
        val service = requireService()
        val folderId = getFileIdForPath(path) ?: requireRootId()

        listFilesInFolder(service, folderId, path, recursive).forEach { emit(it) }
    }.flowOn(Dispatchers.IO)

    private suspend fun listFilesInFolder(
        service: Drive,
        folderId: String,
        basePath: String,
        recursive: Boolean,
    ): List<FileMetadata> {
        val results = mutableListOf<FileMetadata>()
        var pageToken: String? = null

        do {
            val request = service.files().list()
                .setQ("'$folderId' in parents and trashed = false")
                .setFields("nextPageToken, files(id, name, mimeType, size, modifiedTime, md5Checksum)")
                .setPageSize(1000)
                .setPageToken(pageToken)

            val response = request.execute()
            val files = response.files ?: emptyList()

            for (file in files) {
                val relativePath = if (basePath.isEmpty()) file.name else "$basePath/${file.name}"
                pathToIdCache[relativePath] = file.id

                results.add(driveFileToMetadata(file, relativePath))

                if (recursive && file.mimeType == FOLDER_MIME_TYPE) {
                    results.addAll(listFilesInFolder(service, file.id, relativePath, true))
                }
            }

            pageToken = response.nextPageToken
        } while (pageToken != null)

        return results
    }

    override suspend fun getFile(path: String): FileMetadata? = withContext(Dispatchers.IO) {
        val fileId = getFileIdForPath(path) ?: return@withContext null

        try {
            val service = requireService()
            val file = service.files().get(fileId)
                .setFields("id, name, mimeType, size, modifiedTime, md5Checksum")
                .execute()
            driveFileToMetadata(file, path)
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun getFileById(id: String): FileMetadata? = withContext(Dispatchers.IO) {
        try {
            val service = requireService()
            val file = service.files().get(id)
                .setFields("id, name, mimeType, size, modifiedTime, md5Checksum, parents")
                .execute()
            // Find the path from cache or use just the name
            val path = pathToIdCache.entries.find { it.value == id }?.key ?: file.name
            driveFileToMetadata(file, path)
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun openInputStream(path: String): InputStream = withContext(Dispatchers.IO) {
        val fileId = getFileIdForPath(path)
            ?: throw IllegalArgumentException("File not found: $path")

        val service = requireService()
        service.files().get(fileId).executeMediaAsInputStream()
    }

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream {
        // Drive doesn't support direct output streams
        // Return a ByteArrayOutputStream that will be uploaded on close
        throw UnsupportedOperationException("Use writeFile instead for Drive operations")
    }

    override suspend fun writeFile(
        path: String,
        inputStream: InputStream,
        size: Long,
        onProgress: (Long) -> Unit,
    ): Result<FileMetadata> = withContext(Dispatchers.IO) {
        try {
            val service = requireService()
            val parentPath = path.substringBeforeLast('/', "")
            val fileName = path.substringAfterLast('/')

            // Get or create parent folder
            val parentId = if (parentPath.isEmpty()) {
                requireRootId()
            } else {
                getOrCreateFolderPath(parentPath)
            }

            val existingFileId = getFileIdForPath(path)
            val mimeType = getMimeType(fileName)

            val fileMetadata = File().apply {
                name = fileName
                this.mimeType = mimeType
                if (existingFileId == null) {
                    parents = listOf(parentId)
                }
            }

            val mediaContent = InputStreamContent(mimeType, ProgressTrackingInputStream(inputStream, size, onProgress)).apply {
                length = size
            }

            val driveFile = if (existingFileId != null) {
                // Update existing file
                service.files().update(existingFileId, fileMetadata, mediaContent)
                    .setFields("id, name, mimeType, size, modifiedTime, md5Checksum")
                    .execute()
            } else {
                // Create new file
                service.files().create(fileMetadata, mediaContent)
                    .setFields("id, name, mimeType, size, modifiedTime, md5Checksum")
                    .execute()
            }

            pathToIdCache[path] = driveFile.id
            Result.success(driveFileToMetadata(driveFile, path))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun writeFileResumable(
        path: String,
        inputStream: InputStream,
        size: Long,
        resumeToken: String?,
        onProgress: (Long) -> Unit,
    ): Result<ResumeResult> = withContext(Dispatchers.IO) {
        try {
            val service = requireService()
            val parentPath = path.substringBeforeLast('/', "")
            val fileName = path.substringAfterLast('/')

            val parentId = if (parentPath.isEmpty()) {
                requireRootId()
            } else {
                getOrCreateFolderPath(parentPath)
            }

            val existingFileId = getFileIdForPath(path)
            val mimeType = getMimeType(fileName)

            val result = resumableUploader.upload(
                fileName = fileName,
                mimeType = mimeType,
                parentId = parentId,
                existingFileId = existingFileId,
                inputStream = inputStream,
                totalSize = size,
                resumeUri = resumeToken,
                onProgress = onProgress
            )

            when (result) {
                is ResumableUploadResult.Success -> {
                    pathToIdCache[path] = result.file.id
                    Result.success(ResumeResult.Complete(driveFileToMetadata(result.file, path)))
                }
                is ResumableUploadResult.Incomplete -> {
                    Result.success(ResumeResult.Incomplete(result.resumeUri, result.bytesUploaded))
                }
                is ResumableUploadResult.Error -> {
                    Result.failure(result.exception)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun delete(path: String, recursive: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val fileId = getFileIdForPath(path)
                    ?: return@withContext Result.success(Unit) // Already deleted

                val service = requireService()
                service.files().delete(fileId).execute()

                pathToIdCache.remove(path)
                // Also remove child paths from cache if directory
                if (recursive) {
                    pathToIdCache.keys.removeAll { it.startsWith("$path/") }
                }

                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun move(fromPath: String, toPath: String): Result<FileMetadata> =
        withContext(Dispatchers.IO) {
            try {
                val fileId = getFileIdForPath(fromPath)
                    ?: return@withContext Result.failure(Exception("Source not found: $fromPath"))

                val service = requireService()

                val fromParentPath = fromPath.substringBeforeLast('/', "")
                val toParentPath = toPath.substringBeforeLast('/', "")
                val newName = toPath.substringAfterLast('/')

                val fromParentId = if (fromParentPath.isEmpty()) requireRootId() else getFileIdForPath(fromParentPath)
                val toParentId = if (toParentPath.isEmpty()) requireRootId() else getOrCreateFolderPath(toParentPath)

                val update = File().apply { name = newName }

                val movedFile = service.files().update(fileId, update)
                    .setAddParents(toParentId)
                    .setRemoveParents(fromParentId)
                    .setFields("id, name, mimeType, size, modifiedTime, md5Checksum")
                    .execute()

                pathToIdCache.remove(fromPath)
                pathToIdCache[toPath] = movedFile.id

                Result.success(driveFileToMetadata(movedFile, toPath))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun createDirectory(path: String): Result<FileMetadata> =
        withContext(Dispatchers.IO) {
            try {
                val folderId = getOrCreateFolderPath(path)
                val service = requireService()

                val folder = service.files().get(folderId)
                    .setFields("id, name, mimeType, modifiedTime")
                    .execute()

                Result.success(driveFileToMetadata(folder, path))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        getFileIdForPath(path) != null
    }

    override suspend fun getChanges(changeToken: String?): ChangeSet = withContext(Dispatchers.IO) {
        val service = requireService()
        val created = mutableListOf<FileMetadata>()
        val deleted = mutableListOf<String>()

        val startPageToken = if (changeToken == null) {
            service.changes().getStartPageToken().execute().startPageToken
        } else {
            changeToken
        }

        var pageToken = startPageToken
        var hasMore = true

        while (hasMore) {
            val request = service.changes().list(pageToken)
                .setFields("nextPageToken, newStartPageToken, changes(fileId, removed, file(id, name, mimeType, size, modifiedTime, md5Checksum, parents, trashed))")
                .setSpaces("drive")
                .setIncludeRemoved(true)
                .setPageSize(1000)

            val response = request.execute()

            for (change in response.changes ?: emptyList()) {
                if (change.removed == true || change.file?.trashed == true) {
                    // Find path from cache
                    val path = pathToIdCache.entries.find { it.value == change.fileId }?.key
                    if (path != null) {
                        deleted.add(path)
                        pathToIdCache.remove(path)
                    }
                } else if (change.file != null) {
                    val file = change.file
                    // Check if file is in our sync folder hierarchy
                    if (isInSyncFolder(file)) {
                        val path = findPathForFile(file)
                        if (path != null) {
                            created.add(driveFileToMetadata(file, path))
                            pathToIdCache[path] = file.id
                        }
                    }
                }
            }

            if (response.newStartPageToken != null) {
                pageToken = response.newStartPageToken
                hasMore = false
            } else {
                pageToken = response.nextPageToken
                hasMore = pageToken != null
            }
        }

        ChangeSet(
            newToken = pageToken ?: startPageToken,
            created = created,
            deleted = deleted,
            hasMore = false
        )
    }

    override suspend fun computeHash(path: String): String? = withContext(Dispatchers.IO) {
        // Drive already provides MD5 checksum
        getFile(path)?.hash
    }

    // Helper functions

    private suspend fun getFileIdForPath(path: String): String? {
        if (path.isEmpty()) return requireRootId()

        // Check cache first
        pathToIdCache[path]?.let { return it }

        // Walk the path to find the file
        val service = requireService()
        var currentId = requireRootId()
        val parts = path.split("/").filter { it.isNotEmpty() }
        var currentPath = ""

        for (part in parts) {
            currentPath = if (currentPath.isEmpty()) part else "$currentPath/$part"

            // Check cache for this segment
            val cachedId = pathToIdCache[currentPath]
            if (cachedId != null) {
                currentId = cachedId
                continue
            }

            val query = "'$currentId' in parents and name = '$part' and trashed = false"
            val files = service.files().list()
                .setQ(query)
                .setFields("files(id)")
                .setPageSize(1)
                .execute()
                .files

            if (files.isNullOrEmpty()) {
                return null
            }

            currentId = files[0].id
            pathToIdCache[currentPath] = currentId
        }

        return currentId
    }

    private suspend fun getOrCreateFolderPath(path: String): String {
        val existing = getFileIdForPath(path)
        if (existing != null) return existing

        val service = requireService()
        var currentId = requireRootId()
        val parts = path.split("/").filter { it.isNotEmpty() }
        var currentPath = ""

        for (part in parts) {
            currentPath = if (currentPath.isEmpty()) part else "$currentPath/$part"

            val cachedId = pathToIdCache[currentPath]
            if (cachedId != null) {
                currentId = cachedId
                continue
            }

            // Check if folder exists
            val query = "'$currentId' in parents and name = '$part' and mimeType = '$FOLDER_MIME_TYPE' and trashed = false"
            val existing = service.files().list()
                .setQ(query)
                .setFields("files(id)")
                .setPageSize(1)
                .execute()
                .files

            if (!existing.isNullOrEmpty()) {
                currentId = existing[0].id
            } else {
                // Create folder
                val folderMetadata = File().apply {
                    name = part
                    mimeType = FOLDER_MIME_TYPE
                    parents = listOf(currentId)
                }

                val folder = service.files().create(folderMetadata)
                    .setFields("id")
                    .execute()

                currentId = folder.id
            }

            pathToIdCache[currentPath] = currentId
        }

        return currentId
    }

    private fun isInSyncFolder(file: File): Boolean {
        val rootId = rootFolderId ?: return false
        val parents = file.parents ?: return false
        return parents.any { it == rootId || pathToIdCache.containsValue(it) }
    }

    private fun findPathForFile(file: File): String? {
        val parentId = file.parents?.firstOrNull() ?: return null
        val parentPath = pathToIdCache.entries.find { it.value == parentId }?.key ?: return null
        return if (parentPath.isEmpty()) file.name else "$parentPath/${file.name}"
    }

    private fun driveFileToMetadata(file: File, path: String): FileMetadata {
        return FileMetadata(
            id = file.id,
            path = path,
            name = file.name,
            isDirectory = file.mimeType == FOLDER_MIME_TYPE,
            size = file.getSize()?.toLong() ?: 0,
            modifiedAt = file.modifiedTime?.let { Instant.ofEpochMilli(it.value) } ?: Instant.now(),
            hash = file.md5Checksum,
            mimeType = file.mimeType
        )
    }

    private fun getMimeType(fileName: String): String {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return when (extension) {
            "txt" -> "text/plain"
            "md" -> "text/markdown"
            "html", "htm" -> "text/html"
            "css" -> "text/css"
            "js" -> "application/javascript"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "pdf" -> "application/pdf"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "mp3" -> "audio/mpeg"
            "mp4" -> "video/mp4"
            "zip" -> "application/zip"
            else -> "application/octet-stream"
        }
    }

    companion object {
        const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
    }
}

/**
 * InputStream wrapper that tracks read progress.
 */
private class ProgressTrackingInputStream(
    private val wrapped: InputStream,
    private val totalSize: Long,
    private val onProgress: (Long) -> Unit,
) : InputStream() {
    private var bytesRead: Long = 0

    override fun read(): Int {
        val result = wrapped.read()
        if (result != -1) {
            bytesRead++
            onProgress(bytesRead)
        }
        return result
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val result = wrapped.read(b, off, len)
        if (result != -1) {
            bytesRead += result
            onProgress(bytesRead)
        }
        return result
    }

    override fun available(): Int = wrapped.available()
    override fun close() = wrapped.close()
    override fun mark(readlimit: Int) = wrapped.mark(readlimit)
    override fun reset() = wrapped.reset()
    override fun markSupported(): Boolean = wrapped.markSupported()
}
