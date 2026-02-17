package com.autosync.app.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.autosync.core.model.ConflictStrategy
import com.autosync.core.model.SyncConfig
import com.autosync.core.model.SyncInterval
import com.autosync.core.model.SyncMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    config: SyncConfig?,
    accountEmail: String?,
    onNavigateBack: () -> Unit,
    onSelectFolder: () -> Unit,
    onSelectDriveFolder: () -> Unit,
    onConnectAccount: () -> Unit,
    onDisconnectAccount: () -> Unit,
    onUpdateSyncMode: (SyncMode) -> Unit,
    onUpdateInterval: (SyncInterval) -> Unit,
    onUpdateConflictStrategy: (ConflictStrategy) -> Unit,
    onUpdateBatteryFriendlyMode: (Boolean) -> Unit,
) {
    var showSyncModeDialog by remember { mutableStateOf(false) }
    var showIntervalDialog by remember { mutableStateOf(false) }
    var showConflictDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Google Account Section
            item {
                SettingsSection(title = "Google Account") {
                    if (accountEmail != null) {
                        // Connected account display
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Connected",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = accountEmail,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = onDisconnectAccount) {
                                Text("Disconnect")
                            }
                        }
                    } else {
                        // Sign-in prompt
                        SettingsItem(
                            icon = Icons.Default.Login,
                            title = "Connect Google Account",
                            subtitle = "Sign in to sync with Google Drive",
                            onClick = onConnectAccount
                        )
                    }
                }
            }

            // Folder Section
            item {
                SettingsSection(title = "Sync Folders") {
                    SettingsItem(
                        icon = Icons.Default.Folder,
                        title = "Local Folder",
                        subtitle = config?.localFolderUri?.let { getDisplayPath(it) } ?: "Not selected",
                        onClick = onSelectFolder
                    )

                    // Drive folder - only fully enabled if account is connected
                    if (accountEmail != null) {
                        SettingsItem(
                            icon = Icons.Default.Cloud,
                            title = "Google Drive Folder",
                            subtitle = if (config?.driveFolderId != null) "Folder selected" else "Not selected",
                            onClick = onSelectDriveFolder
                        )
                    } else {
                        // Disabled Drive folder option
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cloud,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Google Drive Folder",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                )
                                Text(
                                    text = "Connect Google Account first",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                )
                            }
                        }
                    }
                }
            }

            // Sync Configuration Section
            item {
                SettingsSection(title = "Sync Configuration") {
                    SettingsItem(
                        icon = Icons.Default.SyncAlt,
                        title = "Sync Mode",
                        subtitle = config?.mode?.displayName ?: "Two-way",
                        onClick = { showSyncModeDialog = true }
                    )

                    SettingsItem(
                        icon = Icons.Default.Schedule,
                        title = "Sync Interval",
                        subtitle = config?.interval?.displayName ?: "Every 5 minutes",
                        onClick = { showIntervalDialog = true }
                    )

                    SettingsItem(
                        icon = Icons.Default.MergeType,
                        title = "Conflict Resolution",
                        subtitle = config?.conflictStrategy?.displayName ?: "Keep both",
                        onClick = { showConflictDialog = true }
                    )
                }
            }

            // Reliability Section
            item {
                SettingsSection(title = "Reliability") {
                    SettingsSwitchItem(
                        icon = Icons.Default.BatteryStd,
                        title = "Battery-Friendly Mode",
                        subtitle = if (config?.batteryFriendlyMode == true)
                            "Using WorkManager, less frequent syncs"
                        else
                            "Using Foreground Service, more reliable",
                        checked = config?.batteryFriendlyMode ?: false,
                        onCheckedChange = onUpdateBatteryFriendlyMode
                    )
                }
            }

            // Info Section
            item {
                SettingsSection(title = "Information") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Sync Mode Info",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "• Reliable Mode (1-5 min): Uses foreground service for guaranteed execution. Higher battery usage.\n" +
                                        "• Battery-Friendly Mode: Uses WorkManager for opportunistic sync. Lower battery, less guaranteed timing.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
    }

    // Sync Mode Dialog
    if (showSyncModeDialog) {
        SingleChoiceDialog(
            title = "Sync Mode",
            options = SyncMode.entries.map { it to it.displayName },
            selected = config?.mode ?: SyncMode.TWO_WAY,
            onSelect = {
                onUpdateSyncMode(it)
                showSyncModeDialog = false
            },
            onDismiss = { showSyncModeDialog = false }
        )
    }

    // Interval Dialog
    if (showIntervalDialog) {
        SingleChoiceDialog(
            title = "Sync Interval",
            options = SyncInterval.entries.map { it to it.displayName },
            selected = config?.interval ?: SyncInterval.FIVE_MINUTES,
            onSelect = {
                onUpdateInterval(it)
                showIntervalDialog = false
            },
            onDismiss = { showIntervalDialog = false }
        )
    }

    // Conflict Strategy Dialog
    if (showConflictDialog) {
        SingleChoiceDialog(
            title = "Conflict Resolution",
            options = ConflictStrategy.entries.map { it to it.displayName },
            selected = config?.conflictStrategy ?: ConflictStrategy.KEEP_BOTH,
            onSelect = {
                onUpdateConflictStrategy(it)
                showConflictDialog = false
            },
            onDismiss = { showConflictDialog = false }
        )
    }
}

@Composable
fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        content()
    }
}

@Composable
fun SettingsItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun SettingsSwitchItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
fun <T> SingleChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(value) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = value == selected,
                            onClick = { onSelect(value) }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(label)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

// Extension properties for display names
val SyncMode.displayName: String
    get() = when (this) {
        SyncMode.UPLOAD_ONLY -> "Upload only"
        SyncMode.DOWNLOAD_ONLY -> "Download only"
        SyncMode.TWO_WAY -> "Two-way sync"
    }

val ConflictStrategy.displayName: String
    get() = when (this) {
        ConflictStrategy.KEEP_BOTH -> "Keep both files"
        ConflictStrategy.PREFER_LOCAL -> "Keep local version"
        ConflictStrategy.PREFER_REMOTE -> "Keep remote version"
        ConflictStrategy.ASK_USER -> "Ask me each time"
    }

private fun getDisplayPath(uri: String): String {
    return try {
        val decoded = java.net.URLDecoder.decode(uri, "UTF-8")
        decoded.substringAfterLast("/").substringAfterLast(":")
    } catch (e: Exception) {
        uri.takeLast(30)
    }
}
