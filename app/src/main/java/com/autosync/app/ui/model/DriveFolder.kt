package com.autosync.app.ui.model

/**
 * Represents a Google Drive folder for the folder picker.
 */
data class DriveFolder(
    val id: String,
    val name: String,
    val isRoot: Boolean = false,
)
