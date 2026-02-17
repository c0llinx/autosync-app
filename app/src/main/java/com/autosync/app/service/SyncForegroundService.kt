package com.autosync.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.autosync.adapter.drive.DriveAdapter
import com.autosync.adapter.drive.DriveServiceFactory
import com.autosync.adapter.local.LocalFileAdapter
import com.autosync.app.R
import com.autosync.core.model.SyncInterval
import com.autosync.core.model.SyncResult
import com.autosync.core.model.SyncState
import com.autosync.core.model.SyncStatus
import com.autosync.core.sync.SyncCoordinator
import com.autosync.core.sync.SyncStateStore
import com.autosync.data.preferences.SyncPreferences
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

/**
 * Foreground service for reliable sync execution.
 * Used for 1-minute, 3-minute, and 5-minute sync intervals.
 * Keeps running until sync queue is empty.
 */
@AndroidEntryPoint
class SyncForegroundService : Service() {

    @Inject
    lateinit var syncCoordinator: SyncCoordinator

    @Inject
    lateinit var syncStateStore: SyncStateStore

    @Inject
    lateinit var localAdapter: LocalFileAdapter

    @Inject
    lateinit var driveAdapter: DriveAdapter

    @Inject
    lateinit var driveServiceFactory: DriveServiceFactory

    @Inject
    lateinit var syncPreferences: SyncPreferences

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickerJob: Job? = null
    private var syncJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var currentInterval: SyncInterval = SyncInterval.ONE_MINUTE
    private var isRunning = false
    private var adaptersInitialized = false

    companion object {
        private const val TAG = "SyncForegroundService"
        const val NOTIFICATION_ID = 1001
        const val CHANNEL_ID = "sync_service_channel"
        const val CHANNEL_NAME = "Sync Service"

        const val ACTION_START = "com.autosync.action.START"
        const val ACTION_STOP = "com.autosync.action.STOP"
        const val ACTION_PAUSE = "com.autosync.action.PAUSE"
        const val ACTION_RESUME = "com.autosync.action.RESUME"
        const val ACTION_SYNC_NOW = "com.autosync.action.SYNC_NOW"

        const val EXTRA_INTERVAL = "extra_interval"

        fun startService(context: Context, interval: SyncInterval) {
            val intent = Intent(context, SyncForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_INTERVAL, interval.name)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            // Use stopService instead of startService with ACTION_STOP
            // to avoid ForegroundServiceDidNotStartInTimeException
            val intent = Intent(context, SyncForegroundService::class.java)
            context.stopService(intent)
        }

        fun triggerSyncNow(context: Context) {
            val intent = Intent(context, SyncForegroundService::class.java).apply {
                action = ACTION_SYNC_NOW
            }
            context.startService(intent)
        }

        // Alias for backward compatibility
        fun startSync(context: Context) = triggerSyncNow(context)
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        syncCoordinator.setAdapters(localAdapter, driveAdapter)
    }

    /**
     * Initializes the adapters with saved configuration.
     * Must be called before syncing can work properly.
     */
    private suspend fun initializeAdapters(): Boolean {
        if (adaptersInitialized) return true

        try {
            val config = syncStateStore.getConfig()
            if (config == null) {
                Log.e(TAG, "No sync configuration found")
                return false
            }

            // Initialize LocalFileAdapter
            val localFolderUri = config.localFolderUri
            if (localFolderUri == null) {
                Log.e(TAG, "No local folder URI configured")
                return false
            }
            localAdapter.setRootUri(Uri.parse(localFolderUri))

            // Initialize DriveAdapter
            val driveFolderId = config.driveFolderId
            if (driveFolderId == null) {
                Log.e(TAG, "No Drive folder ID configured")
                return false
            }

            val email = syncPreferences.getAccountEmail()
            if (email == null) {
                Log.e(TAG, "No Google account email found")
                return false
            }

            driveServiceFactory.ensureServiceCreated(email)
            driveServiceFactory.initializeAdapter(driveAdapter, driveFolderId)

            adaptersInitialized = true
            Log.d(TAG, "Adapters initialized successfully")
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize adapters", e)
            return false
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val intervalName = intent.getStringExtra(EXTRA_INTERVAL)
                currentInterval = intervalName?.let { SyncInterval.valueOf(it) } ?: SyncInterval.ONE_MINUTE
                startForegroundSync()
            }
            ACTION_STOP -> {
                stopForegroundSync()
            }
            ACTION_PAUSE -> {
                syncCoordinator.pause()
                updateNotification(isPaused = true)
            }
            ACTION_RESUME -> {
                serviceScope.launch {
                    syncCoordinator.resume()
                }
                updateNotification(isPaused = false)
            }
            ACTION_SYNC_NOW -> {
                triggerImmediateSync()
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopForegroundSync()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows sync progress and status"
                setShowBadge(false)
            }

            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun startForegroundSync() {
        if (isRunning) return
        isRunning = true

        acquireWakeLock()

        val notification = createNotification(
            title = "AutoSync Active",
            message = "Syncing every ${currentInterval.displayName}"
        )
        startForeground(NOTIFICATION_ID, notification)

        // Start observing sync state
        serviceScope.launch {
            syncCoordinator.syncState.collect { state ->
                updateNotificationForState(state)
            }
        }

        // Start the ticker for periodic sync
        startTicker()

        // Trigger initial sync
        triggerImmediateSync()
    }

    private fun stopForegroundSync() {
        isRunning = false
        tickerJob?.cancel()
        tickerJob = null
        syncJob?.cancel()
        syncJob = null
        syncCoordinator.cancel()
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive && isRunning) {
                delay(currentInterval.minutes * 60 * 1000L)
                if (isActive && isRunning) {
                    triggerImmediateSync()
                }
            }
        }
    }

    private fun triggerImmediateSync() {
        if (syncJob?.isActive == true) {
            // Sync already in progress
            return
        }

        syncJob = serviceScope.launch(Dispatchers.IO) {
            try {
                // Initialize adapters before syncing
                if (!initializeAdapters()) {
                    updateNotification(
                        title = "Sync Error",
                        message = "Configuration incomplete. Please set up folders in the app."
                    )
                    return@launch
                }

                val result = syncCoordinator.startSync()
                handleSyncResult(result)
            } catch (e: Exception) {
                // Log error but don't crash the service
                Log.e(TAG, "Sync failed", e)
                updateNotification(
                    title = "Sync Error",
                    message = e.message ?: "Unknown error"
                )
            }
        }
    }

    private fun handleSyncResult(result: SyncResult) {
        when (result) {
            is SyncResult.Success -> {
                updateNotification(
                    title = "Sync Complete",
                    message = "${result.totalOperations} files synced"
                )
            }
            is SyncResult.PartialSuccess -> {
                updateNotification(
                    title = "Sync Complete",
                    message = "${result.errors.size} errors occurred"
                )
            }
            is SyncResult.Failure -> {
                updateNotification(
                    title = "Sync Failed",
                    message = result.error.message
                )
            }
            is SyncResult.Cancelled -> {
                updateNotification(
                    title = "Sync Cancelled",
                    message = "${result.completedOperations}/${result.totalOperations} completed"
                )
            }
            is SyncResult.NoChanges -> {
                updateNotification(
                    title = "AutoSync Active",
                    message = "No changes detected"
                )
            }
        }
    }

    private fun updateNotificationForState(state: SyncState) {
        val (title, message) = when (state.status) {
            SyncStatus.IDLE -> "AutoSync Active" to "Waiting for next sync"
            SyncStatus.PREPARING -> "Preparing" to "Analyzing changes..."
            SyncStatus.SYNCING -> {
                val progress = "${state.completedOperations}/${state.totalOperations}"
                val current = state.currentFile?.substringAfterLast('/') ?: ""
                "Syncing $progress" to current
            }
            SyncStatus.PAUSED -> "Paused" to "Tap to resume"
            SyncStatus.ERROR -> "Error" to (state.errors.firstOrNull()?.message ?: "Unknown error")
            SyncStatus.WAITING_FOR_NETWORK -> "Waiting" to "No network connection"
            SyncStatus.WAITING_FOR_USER -> "Action Required" to "Conflicts need resolution"
        }

        updateNotification(title = title, message = message, progress = state.overallProgress)
    }

    private fun updateNotification(
        title: String? = null,
        message: String? = null,
        progress: Int = -1,
        isPaused: Boolean = false,
    ) {
        val notification = createNotification(
            title = title ?: "AutoSync Active",
            message = message ?: "Syncing...",
            progress = progress,
            isPaused = isPaused
        )

        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun createNotification(
        title: String,
        message: String,
        progress: Int = -1,
        isPaused: Boolean = false,
    ): Notification {
        // Main activity intent
        val mainIntent = packageManager.getLaunchIntentForPackage(packageName)
        val mainPendingIntent = PendingIntent.getActivity(
            this, 0, mainIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Pause/Resume action
        val pauseResumeIntent = Intent(this, SyncForegroundService::class.java).apply {
            action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
        }
        val pauseResumePendingIntent = PendingIntent.getService(
            this, 1, pauseResumeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Stop action
        val stopIntent = Intent(this, SyncForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 2, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setContentIntent(mainPendingIntent)
            .setOngoing(true)
            .addAction(
                if (isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                if (isPaused) "Resume" else "Pause",
                pauseResumePendingIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop",
                stopPendingIntent
            )

        if (progress >= 0) {
            builder.setProgress(100, progress, false)
        }

        return builder.build()
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "AutoSync::SyncWakeLock"
            ).apply {
                setReferenceCounted(false)
            }
        }
        wakeLock?.acquire(30 * 60 * 1000L) // 30 minutes max
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) {
                it.release()
            }
        }
        wakeLock = null
    }
}
