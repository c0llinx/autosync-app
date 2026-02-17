package com.autosync.app.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.autosync.core.logging.LogLevel
import com.autosync.core.logging.SyncLogEvent
import com.autosync.core.model.SyncState
import com.autosync.core.model.SyncStatus
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    syncState: SyncState,
    isSyncEnabled: Boolean,
    queueCount: Int,
    isBatteryOptimized: Boolean,
    recentLogs: List<SyncLogEvent>,
    onStartSync: () -> Unit,
    onStopSync: () -> Unit,
    onSyncNow: () -> Unit,
    onPauseSync: () -> Unit,
    onResumeSync: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AutoSync") },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                }
            )
        },
        floatingActionButton = {
            if (isSyncEnabled && !syncState.isActive) {
                FloatingActionButton(onClick = onSyncNow) {
                    Icon(Icons.Default.Sync, contentDescription = "Sync Now")
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Status Card
            item {
                SyncStatusCard(
                    syncState = syncState,
                    isSyncEnabled = isSyncEnabled,
                    queueCount = queueCount,
                    onStartSync = onStartSync,
                    onStopSync = onStopSync,
                    onPauseSync = onPauseSync,
                    onResumeSync = onResumeSync
                )
            }

            // Battery Optimization Warning
            if (isBatteryOptimized) {
                item {
                    BatteryWarningCard(onOpenSettings = onOpenBatterySettings)
                }
            }

            // Progress Card (when syncing)
            if (syncState.isActive) {
                item {
                    SyncProgressCard(syncState = syncState)
                }
            }

            // Recent Activity Header
            item {
                Text(
                    text = "Recent Activity",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            // Recent Logs
            if (recentLogs.isEmpty()) {
                item {
                    Text(
                        text = "No recent activity",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(recentLogs.take(10)) { log ->
                    LogItem(log = log)
                }
            }
        }
    }
}

@Composable
fun SyncStatusCard(
    syncState: SyncState,
    isSyncEnabled: Boolean,
    queueCount: Int,
    onStartSync: () -> Unit,
    onStopSync: () -> Unit,
    onPauseSync: () -> Unit,
    onResumeSync: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = getStatusText(syncState.status),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Medium
                    )
                    if (syncState.lastSyncTime != null) {
                        Text(
                            text = "Last sync: ${formatTime(syncState.lastSyncTime.toString())}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Icon(
                    imageVector = getStatusIcon(syncState.status),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = getStatusColor(syncState.status)
                )
            }

            if (queueCount > 0 && !syncState.isActive) {
                Text(
                    text = "$queueCount pending operations",
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Divider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isSyncEnabled) {
                    Button(
                        onClick = onStartSync,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Start Sync")
                    }
                } else {
                    when (syncState.status) {
                        SyncStatus.SYNCING, SyncStatus.PREPARING -> {
                            OutlinedButton(
                                onClick = onPauseSync,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Pause, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Pause")
                            }
                        }
                        SyncStatus.PAUSED -> {
                            Button(
                                onClick = onResumeSync,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Resume")
                            }
                        }
                        else -> {}
                    }

                    OutlinedButton(
                        onClick = onStopSync,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Stop")
                    }
                }
            }
        }
    }
}

@Composable
fun SyncProgressCard(syncState: SyncState) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = syncState.currentOperation ?: "Syncing...",
                style = MaterialTheme.typography.titleSmall
            )

            if (syncState.currentFile != null) {
                Text(
                    text = syncState.currentFile!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LinearProgressIndicator(
                progress = { syncState.progress },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${syncState.completedOperations}/${syncState.totalOperations} files",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "${syncState.overallProgress}%",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
fun BatteryWarningCard(onOpenSettings: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Battery optimization enabled",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "For reliable syncing, disable battery optimization for this app",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            TextButton(onClick = onOpenSettings) {
                Text("Fix")
            }
        }
    }
}

@Composable
fun LogItem(log: SyncLogEvent) {
    val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm:ss") }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = when (log.level) {
                LogLevel.ERROR -> Icons.Default.Error
                LogLevel.WARNING -> Icons.Default.Warning
                LogLevel.INFO -> Icons.Default.Info
                LogLevel.DEBUG -> Icons.Default.Code
            },
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = when (log.level) {
                LogLevel.ERROR -> MaterialTheme.colorScheme.error
                LogLevel.WARNING -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = log.message,
                style = MaterialTheme.typography.bodySmall
            )
            if (log.filePath != null) {
                Text(
                    text = log.filePath!!,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text(
            text = timeFormatter.format(log.timestamp.atZone(java.time.ZoneId.systemDefault())),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun getStatusColor(status: SyncStatus) = when (status) {
    SyncStatus.IDLE -> MaterialTheme.colorScheme.primary
    SyncStatus.PREPARING, SyncStatus.SYNCING -> MaterialTheme.colorScheme.tertiary
    SyncStatus.PAUSED -> MaterialTheme.colorScheme.secondary
    SyncStatus.ERROR -> MaterialTheme.colorScheme.error
    SyncStatus.WAITING_FOR_NETWORK -> MaterialTheme.colorScheme.secondary
    SyncStatus.WAITING_FOR_USER -> MaterialTheme.colorScheme.tertiary
}

private fun getStatusIcon(status: SyncStatus) = when (status) {
    SyncStatus.IDLE -> Icons.Default.CheckCircle
    SyncStatus.PREPARING, SyncStatus.SYNCING -> Icons.Default.Sync
    SyncStatus.PAUSED -> Icons.Default.Pause
    SyncStatus.ERROR -> Icons.Default.Error
    SyncStatus.WAITING_FOR_NETWORK -> Icons.Default.CloudOff
    SyncStatus.WAITING_FOR_USER -> Icons.Default.Person
}

private fun getStatusText(status: SyncStatus) = when (status) {
    SyncStatus.IDLE -> "Ready"
    SyncStatus.PREPARING -> "Preparing..."
    SyncStatus.SYNCING -> "Syncing"
    SyncStatus.PAUSED -> "Paused"
    SyncStatus.ERROR -> "Error"
    SyncStatus.WAITING_FOR_NETWORK -> "Waiting for network"
    SyncStatus.WAITING_FOR_USER -> "Action required"
}

private fun formatTime(isoTime: String): String {
    return try {
        val instant = java.time.Instant.parse(isoTime)
        val formatter = DateTimeFormatter.ofPattern("MMM d, HH:mm")
        formatter.format(instant.atZone(java.time.ZoneId.systemDefault()))
    } catch (e: Exception) {
        isoTime
    }
}
