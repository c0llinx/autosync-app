package com.autosync.adapter.drive

import com.google.api.services.drive.Drive
import com.google.api.services.drive.model.File
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.InputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles resumable uploads to Google Drive.
 * Supports large file uploads with automatic resume capability.
 */
@Singleton
class ResumableUploader @Inject constructor() {

    private var driveService: Drive? = null
    private var accessTokenProvider: (() -> String?)? = null
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    companion object {
        private const val CHUNK_SIZE = 10 * 1024 * 1024 // 10 MB chunks
        private const val UPLOAD_TYPE_RESUMABLE = "resumable"
    }

    fun initialize(driveService: Drive, accessTokenProvider: () -> String?) {
        this.driveService = driveService
        this.accessTokenProvider = accessTokenProvider
    }

    /**
     * Uploads a file using resumable upload protocol.
     */
    suspend fun upload(
        fileName: String,
        mimeType: String,
        parentId: String,
        existingFileId: String?,
        inputStream: InputStream,
        totalSize: Long,
        resumeUri: String?,
        onProgress: (Long) -> Unit,
    ): ResumableUploadResult {
        return try {
            val service = driveService
                ?: return ResumableUploadResult.Error(IllegalStateException("Drive service not initialized"))

            // Get or create the resumable upload session URI
            val uploadUri = resumeUri ?: initiateResumableUpload(
                service = service,
                fileName = fileName,
                mimeType = mimeType,
                parentId = parentId,
                existingFileId = existingFileId,
                totalSize = totalSize
            )

            // Check current upload status if resuming
            val startByte = if (resumeUri != null) {
                getUploadedBytes(uploadUri) ?: 0
            } else {
                0
            }

            // Skip already uploaded bytes
            if (startByte > 0) {
                inputStream.skip(startByte)
                onProgress(startByte)
            }

            // Upload in chunks
            uploadChunks(
                uploadUri = uploadUri,
                inputStream = inputStream,
                totalSize = totalSize,
                startByte = startByte,
                mimeType = mimeType,
                onProgress = onProgress
            )
        } catch (e: Exception) {
            ResumableUploadResult.Error(e)
        }
    }

    private fun initiateResumableUpload(
        service: Drive,
        fileName: String,
        mimeType: String,
        parentId: String,
        existingFileId: String?,
        totalSize: Long,
    ): String {
        val accessToken = accessTokenProvider?.invoke()
            ?: throw IllegalStateException("Cannot get access token")

        val metadataJson = JSONObject().apply {
            put("name", fileName)
            put("mimeType", mimeType)
            if (existingFileId == null) {
                put("parents", listOf(parentId))
            }
        }.toString()

        val url = if (existingFileId != null) {
            "https://www.googleapis.com/upload/drive/v3/files/$existingFileId?uploadType=$UPLOAD_TYPE_RESUMABLE"
        } else {
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=$UPLOAD_TYPE_RESUMABLE"
        }

        val request = Request.Builder()
            .url(url)
            .apply {
                if (existingFileId != null) {
                    patch(metadataJson.toRequestBody("application/json".toMediaType()))
                } else {
                    post(metadataJson.toRequestBody("application/json".toMediaType()))
                }
            }
            .header("Authorization", "Bearer $accessToken")
            .header("X-Upload-Content-Type", mimeType)
            .header("X-Upload-Content-Length", totalSize.toString())
            .build()

        val response = httpClient.newCall(request).execute()

        if (!response.isSuccessful) {
            throw Exception("Failed to initiate resumable upload: ${response.code} ${response.message}")
        }

        return response.header("Location")
            ?: throw Exception("No upload URI in response")
    }

    private fun getUploadedBytes(uploadUri: String): Long? {
        val request = Request.Builder()
            .url(uploadUri)
            .put("".toRequestBody("application/octet-stream".toMediaType()))
            .header("Content-Range", "bytes */*")
            .build()

        val response = httpClient.newCall(request).execute()

        return when (response.code) {
            308 -> {
                // Resume incomplete
                val range = response.header("Range") ?: return 0
                // Range format: "bytes=0-12345"
                range.substringAfter("bytes=0-").toLongOrNull()?.plus(1)
            }
            200, 201 -> {
                // Upload already complete
                null
            }
            else -> 0
        }
    }

    private fun uploadChunks(
        uploadUri: String,
        inputStream: InputStream,
        totalSize: Long,
        startByte: Long,
        mimeType: String,
        onProgress: (Long) -> Unit,
    ): ResumableUploadResult {
        var bytesUploaded = startByte
        val buffer = ByteArray(CHUNK_SIZE)

        while (bytesUploaded < totalSize) {
            val bytesRead = inputStream.read(buffer)
            if (bytesRead == -1) break

            val chunkEnd = bytesUploaded + bytesRead - 1
            val contentRange = "bytes $bytesUploaded-$chunkEnd/$totalSize"

            val request = Request.Builder()
                .url(uploadUri)
                .put(buffer.copyOf(bytesRead).toRequestBody(mimeType.toMediaType()))
                .header("Content-Range", contentRange)
                .build()

            val response = httpClient.newCall(request).execute()

            when (response.code) {
                200, 201 -> {
                    // Upload complete
                    val responseBody = response.body?.string()
                    val fileId = responseBody?.let {
                        try {
                            JSONObject(it).getString("id")
                        } catch (e: Exception) {
                            null
                        }
                    }

                    if (fileId != null) {
                        bytesUploaded += bytesRead
                        onProgress(bytesUploaded)

                        // Get the full file metadata
                        val service = driveService!!
                        val file = service.files().get(fileId)
                            .setFields("id, name, mimeType, size, modifiedTime, md5Checksum")
                            .execute()

                        return ResumableUploadResult.Success(file)
                    }
                }
                308 -> {
                    // Resume incomplete, continue uploading
                    bytesUploaded += bytesRead
                    onProgress(bytesUploaded)
                }
                else -> {
                    // Error occurred
                    return ResumableUploadResult.Incomplete(
                        resumeUri = uploadUri,
                        bytesUploaded = bytesUploaded
                    )
                }
            }
        }

        return ResumableUploadResult.Incomplete(
            resumeUri = uploadUri,
            bytesUploaded = bytesUploaded
        )
    }
}

/**
 * Result of a resumable upload operation.
 */
sealed class ResumableUploadResult {
    data class Success(val file: File) : ResumableUploadResult()
    data class Incomplete(val resumeUri: String, val bytesUploaded: Long) : ResumableUploadResult()
    data class Error(val exception: Exception) : ResumableUploadResult()
}
