package com.autosync.adapter.drive

import android.content.Context
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Data class representing a Drive folder for the folder picker.
 */
data class DriveFolderInfo(
    val id: String,
    val name: String,
)

/**
 * Factory for creating Google Drive service instances.
 */
@Singleton
class DriveServiceFactory @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private var credential: GoogleAccountCredential? = null
    private var driveService: Drive? = null
    private var currentAccountEmail: String? = null

    /**
     * Creates a Drive service for the given account.
     * Caches the service if the same account is requested.
     */
    fun createService(accountEmail: String): Drive {
        // Return cached service if same account
        if (accountEmail == currentAccountEmail && driveService != null) {
            return driveService!!
        }

        val googleCredential = GoogleAccountCredential.usingOAuth2(
            context,
            listOf(DriveScopes.DRIVE)
        ).apply {
            selectedAccountName = accountEmail
        }

        credential = googleCredential
        currentAccountEmail = accountEmail

        val transport = NetHttpTransport()
        val jsonFactory = GsonFactory.getDefaultInstance()

        driveService = Drive.Builder(transport, jsonFactory, googleCredential)
            .setApplicationName("AutoSync")
            .build()

        return driveService!!
    }

    /**
     * Ensures the service is created for the given account.
     * This is a simpler version that doesn't return the Drive object.
     */
    fun ensureServiceCreated(accountEmail: String) {
        createService(accountEmail)
    }

    /**
     * Initializes the DriveAdapter with the current service and given root folder.
     * This method allows initialization without exposing the Drive class.
     */
    fun initializeAdapter(driveAdapter: DriveAdapter, rootFolderId: String) {
        val service = driveService ?: throw IllegalStateException("Drive service not initialized. Call createService first.")
        driveAdapter.initialize(service, rootFolderId, getAccessTokenProvider())
    }

    /**
     * Clears the cached service (call on sign-out).
     */
    fun clearService() {
        credential = null
        driveService = null
        currentAccountEmail = null
    }

    /**
     * Returns the current access token, if available.
     */
    fun getAccessToken(): String? {
        return try {
            credential?.token
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Returns a provider function for getting the current access token.
     */
    fun getAccessTokenProvider(): () -> String? = { getAccessToken() }

    /**
     * Returns whether a service is currently initialized.
     */
    fun isInitialized(): Boolean = driveService != null

    /**
     * Lists folders in the given parent folder.
     * @param parentId The ID of the parent folder, or "root" for the root folder.
     * @return List of folders in the parent folder.
     * @throws Exception if the Drive service is not initialized or the API call fails.
     */
    fun listFolders(parentId: String): List<DriveFolderInfo> {
        val service = driveService
            ?: throw IllegalStateException("Drive service not initialized. Call createService first.")

        val query = "'$parentId' in parents and mimeType = 'application/vnd.google-apps.folder' and trashed = false"
        val result = service.files().list()
            .setQ(query)
            .setFields("files(id, name)")
            .setOrderBy("name")
            .setPageSize(100)
            .execute()

        return result.files?.map { file ->
            DriveFolderInfo(id = file.id, name = file.name)
        } ?: emptyList()
    }
}
