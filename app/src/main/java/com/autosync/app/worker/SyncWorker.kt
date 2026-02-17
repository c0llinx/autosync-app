package com.autosync.app.worker

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.core.app.NotificationCompat
import com.autosync.adapter.drive.DriveAdapter
import com.autosync.adapter.local.LocalFileAdapter
import com.autosync.app.service.SyncForegroundService
import com.autosync.core.model.SyncResult
import com.autosync.core.sync.SyncCoordinator
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * WorkManager worker for battery-friendly periodic sync.
 * Used for sync intervals >= 15 minutes or when battery-friendly mode is enabled.
 */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val syncCoordinator: SyncCoordinator,
    private val localAdapter: LocalFileAdapter,
    private val driveAdapter: DriveAdapter,
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        const val WORK_NAME = "autosync_periodic_sync"
        const val TAG = "sync_worker"
        private const val NOTIFICATION_ID = 1002
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            // Set foreground to show progress notification
            setForeground(createForegroundInfo())

            // Initialize adapters
            syncCoordinator.setAdapters(localAdapter, driveAdapter)

            // Run sync
            val result = syncCoordinator.startSync()

            when (result) {
                is SyncResult.Success,
                is SyncResult.NoChanges -> Result.success()

                is SyncResult.PartialSuccess -> {
                    // Some errors but completed - still success
                    Result.success()
                }

                is SyncResult.Failure -> {
                    // Check if retryable
                    if (result.error.recoverable) {
                        Result.retry()
                    } else {
                        Result.failure()
                    }
                }

                is SyncResult.Cancelled -> {
                    Result.failure()
                }
            }
        } catch (e: Exception) {
            // Retry on exception
            Result.retry()
        }
    }

    private fun createForegroundInfo(): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, SyncForegroundService.CHANNEL_ID)
            .setContentTitle("Syncing")
            .setContentText("Syncing files...")
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setProgress(0, 0, true)
            .setOngoing(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }
}
