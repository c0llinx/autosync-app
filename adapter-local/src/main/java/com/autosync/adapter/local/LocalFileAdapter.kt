package com.autosync.adapter.local

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.autosync.core.adapter.ChangeSet
import com.autosync.core.adapter.ResumeResult
import com.autosync.core.adapter.StorageAdapter
import com.autosync.core.model.FileMetadata
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.Instant
import javax.inject.Inject

/**
 * StorageAdapter implementation for local filesystem using Android SAF.
 */
class LocalFileAdapter @Inject constructor(
    @ApplicationContext private val context: Context,
) : StorageAdapter {

    override val adapterId: String = "local"

    private var rootUri: Uri? = null
    private var rootDocument: DocumentFile? = null

    /**
     * Sets the root URI for this adapter.
     * Must be called with a persistable tree URI from SAF picker.
     */
    fun setRootUri(uri: Uri) {
        this.rootUri = uri
        this.rootDocument = DocumentFile.fromTreeUri(context, uri)
    }

    private fun requireRoot(): DocumentFile {
        return rootDocument ?: throw IllegalStateException("Root URI not set. Call setRootUri first.")
    }

    override suspend fun listFiles(path: String, recursive: Boolean): Flow<FileMetadata> = flow {
        val root = requireRoot()
        val startDir = if (path.isEmpty()) root else findDocument(root, path)
            ?: throw IllegalArgumentException("Path not found: $path")

        listFilesRecursive(startDir, path, recursive).forEach { emit(it) }
    }.flowOn(Dispatchers.IO)

    private fun listFilesRecursive(
        dir: DocumentFile,
        basePath: String,
        recursive: Boolean,
    ): List<FileMetadata> {
        val results = mutableListOf<FileMetadata>()

        dir.listFiles().forEach { file ->
            val relativePath = if (basePath.isEmpty()) file.name ?: "" else "$basePath/${file.name}"

            results.add(documentToMetadata(file, relativePath))

            if (recursive && file.isDirectory) {
                results.addAll(listFilesRecursive(file, relativePath, true))
            }
        }

        return results
    }

    override suspend fun getFile(path: String): FileMetadata? = withContext(Dispatchers.IO) {
        val root = requireRoot()
        val doc = findDocument(root, path) ?: return@withContext null
        documentToMetadata(doc, path)
    }

    override suspend fun getFileById(id: String): FileMetadata? = withContext(Dispatchers.IO) {
        // For SAF, the ID is the document URI
        try {
            val uri = Uri.parse(id)
            val doc = DocumentFile.fromSingleUri(context, uri) ?: return@withContext null
            documentToMetadata(doc, doc.name ?: "")
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun openInputStream(path: String): InputStream = withContext(Dispatchers.IO) {
        val root = requireRoot()
        val doc = findDocument(root, path)
            ?: throw IllegalArgumentException("File not found: $path")
        context.contentResolver.openInputStream(doc.uri)
            ?: throw IllegalStateException("Cannot open input stream for: $path")
    }

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream =
        withContext(Dispatchers.IO) {
            val root = requireRoot()
            val doc = findDocument(root, path)
                ?: throw IllegalArgumentException("File not found: $path")
            val mode = if (append) "wa" else "w"
            context.contentResolver.openOutputStream(doc.uri, mode)
                ?: throw IllegalStateException("Cannot open output stream for: $path")
        }

    override suspend fun writeFile(
        path: String,
        inputStream: InputStream,
        size: Long,
        onProgress: (Long) -> Unit,
    ): Result<FileMetadata> = withContext(Dispatchers.IO) {
        try {
            val root = requireRoot()

            // Create parent directories if needed
            val parentPath = path.substringBeforeLast('/', "")
            val fileName = path.substringAfterLast('/')

            val parentDir = if (parentPath.isEmpty()) {
                root
            } else {
                createDirectoryPath(root, parentPath)
            }

            // Check if file exists and delete it
            parentDir.findFile(fileName)?.delete()

            // Create new file
            val mimeType = getMimeType(fileName)
            val newFile = parentDir.createFile(mimeType, fileName)
                ?: return@withContext Result.failure(Exception("Failed to create file: $path"))

            // Write content
            context.contentResolver.openOutputStream(newFile.uri)?.use { outputStream ->
                val buffer = ByteArray(8192)
                var bytesWritten = 0L
                var read: Int

                while (inputStream.read(buffer).also { read = it } != -1) {
                    outputStream.write(buffer, 0, read)
                    bytesWritten += read
                    onProgress(bytesWritten)
                }
            } ?: return@withContext Result.failure(Exception("Failed to open output stream"))

            Result.success(documentToMetadata(newFile, path))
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
        // Local filesystem doesn't need resumable uploads, just use regular write
        val result = writeFile(path, inputStream, size, onProgress)
        result.map { ResumeResult.Complete(it) }
    }

    override suspend fun delete(path: String, recursive: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val root = requireRoot()
                val doc = findDocument(root, path)
                    ?: return@withContext Result.success(Unit) // Already deleted

                if (doc.delete()) {
                    Result.success(Unit)
                } else {
                    Result.failure(Exception("Failed to delete: $path"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun move(fromPath: String, toPath: String): Result<FileMetadata> =
        withContext(Dispatchers.IO) {
            try {
                val root = requireRoot()
                val sourceDoc = findDocument(root, fromPath)
                    ?: return@withContext Result.failure(Exception("Source not found: $fromPath"))

                val toParentPath = toPath.substringBeforeLast('/', "")
                val newName = toPath.substringAfterLast('/')

                val targetParent = if (toParentPath.isEmpty()) root else findDocument(root, toParentPath)
                    ?: return@withContext Result.failure(Exception("Target parent not found: $toParentPath"))

                val sourceParent = if (fromPath.contains('/')) {
                    findDocument(root, fromPath.substringBeforeLast('/'))
                } else {
                    root
                }

                // Try to rename (same directory)
                if (sourceParent?.uri == targetParent.uri) {
                    if (sourceDoc.renameTo(newName)) {
                        return@withContext Result.success(documentToMetadata(sourceDoc, toPath))
                    }
                }

                // Different directory - need to copy and delete
                // Note: DocumentFile doesn't support move across directories directly
                // We need to use DocumentsContract for this

                val rootUri = this@LocalFileAdapter.rootUri!!
                val sourceUri = sourceDoc.uri
                val targetUri = targetParent.uri

                try {
                    val movedUri = DocumentsContract.moveDocument(
                        context.contentResolver,
                        sourceUri,
                        sourceParent!!.uri,
                        targetUri
                    )

                    if (movedUri != null) {
                        // Rename if needed
                        if (sourceDoc.name != newName) {
                            DocumentsContract.renameDocument(context.contentResolver, movedUri, newName)
                        }
                        val newDoc = DocumentFile.fromSingleUri(context, movedUri)
                        if (newDoc != null) {
                            return@withContext Result.success(documentToMetadata(newDoc, toPath))
                        }
                    }
                } catch (e: UnsupportedOperationException) {
                    // Move not supported, fall back to copy+delete
                }

                // Fallback: copy and delete
                if (sourceDoc.isFile) {
                    val copied = copyFile(sourceDoc, targetParent, newName)
                    if (copied != null && sourceDoc.delete()) {
                        return@withContext Result.success(documentToMetadata(copied, toPath))
                    }
                }

                Result.failure(Exception("Failed to move: $fromPath to $toPath"))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun createDirectory(path: String): Result<FileMetadata> =
        withContext(Dispatchers.IO) {
            try {
                val root = requireRoot()
                val dir = createDirectoryPath(root, path)
                Result.success(documentToMetadata(dir, path))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        val root = requireRoot()
        findDocument(root, path) != null
    }

    override suspend fun getChanges(changeToken: String?): ChangeSet = withContext(Dispatchers.IO) {
        // SAF doesn't have a native change tracking API
        // Return all files with current timestamp as token
        val allFiles = mutableListOf<FileMetadata>()
        listFiles("", recursive = true).collect { allFiles.add(it) }

        ChangeSet(
            newToken = System.currentTimeMillis().toString(),
            created = allFiles,
            deleted = emptyList(), // Cannot track deletions without previous state
            hasMore = false
        )
    }

    override suspend fun computeHash(path: String): String? = withContext(Dispatchers.IO) {
        try {
            val inputStream = openInputStream(path)
            inputStream.use { stream ->
                val digest = MessageDigest.getInstance("MD5")
                val buffer = ByteArray(8192)
                var read: Int

                while (stream.read(buffer).also { read = it } != -1) {
                    digest.update(buffer, 0, read)
                }

                digest.digest().joinToString("") { "%02x".format(it) }
            }
        } catch (e: Exception) {
            null
        }
    }

    // Helper functions

    private fun findDocument(root: DocumentFile, path: String): DocumentFile? {
        if (path.isEmpty()) return root

        var current = root
        val parts = path.split("/").filter { it.isNotEmpty() }

        for (part in parts) {
            current = current.findFile(part) ?: return null
        }

        return current
    }

    private fun createDirectoryPath(root: DocumentFile, path: String): DocumentFile {
        var current = root
        val parts = path.split("/").filter { it.isNotEmpty() }

        for (part in parts) {
            val existing = current.findFile(part)
            current = if (existing != null && existing.isDirectory) {
                existing
            } else {
                current.createDirectory(part)
                    ?: throw Exception("Failed to create directory: $part")
            }
        }

        return current
    }

    private fun documentToMetadata(doc: DocumentFile, relativePath: String): FileMetadata {
        return FileMetadata(
            id = doc.uri.toString(),
            path = relativePath,
            name = doc.name ?: "",
            isDirectory = doc.isDirectory,
            size = if (doc.isDirectory) 0 else doc.length(),
            modifiedAt = Instant.ofEpochMilli(doc.lastModified()),
            hash = null, // Computed on demand
            mimeType = doc.type
        )
    }

    private fun copyFile(source: DocumentFile, targetParent: DocumentFile, newName: String): DocumentFile? {
        val mimeType = source.type ?: "application/octet-stream"
        val newFile = targetParent.createFile(mimeType, newName) ?: return null

        try {
            context.contentResolver.openInputStream(source.uri)?.use { input ->
                context.contentResolver.openOutputStream(newFile.uri)?.use { output ->
                    input.copyTo(output)
                }
            }
            return newFile
        } catch (e: Exception) {
            newFile.delete()
            return null
        }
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
}
