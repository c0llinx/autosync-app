package com.autosync.app.scheduler

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import com.autosync.app.service.SyncForegroundService
import com.autosync.app.worker.SyncWorker
import com.autosync.core.model.SyncConfig
import com.autosync.core.model.SyncInterval
import com.autosync.core.sync.SyncStateStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages sync scheduling based on user configuration.
 * Uses ForegroundService for short intervals (< 15 min) and WorkManager for longer intervals.
 */
@Singleton
class SyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val syncStateStore: SyncStateStore,
) {
    companion object {
        const val SYNC_WORK_NAME = "periodic_sync"
    }

    /**
     * Starts sync scheduling based on the current configuration.
     */
    suspend fun startScheduling() {
        val config = syncStateStore.getConfig() ?: return

        stopScheduling() // Stop any existing schedules

        if (config.batteryFriendlyMode || config.interval.canUseWorkManager) {
            // Use WorkManager for battery-friendly mode or longer intervals
            scheduleWithWorkManager(config)
        } else {
            // Use ForegroundService for short intervals in reliable mode
            scheduleWithForegroundService(config.interval)
        }
    }

    /**
     * Stops all sync scheduling.
     */
    fun stopScheduling() {
        // Stop foreground service
        SyncForegroundService.stopService(context)

        // Cancel WorkManager jobs
        WorkManager.getInstance(context).cancelUniqueWork(SYNC_WORK_NAME)
    }

    /**
     * Triggers an immediate sync.
     */
    fun syncNow() {
        SyncForegroundService.triggerSyncNow(context)
    }

    /**
     * Updates the schedule when configuration changes.
     */
    suspend fun updateSchedule(config: SyncConfig) {
        syncStateStore.saveConfig(config)
        startScheduling()
    }

    private fun scheduleWithForegroundService(interval: SyncInterval) {
        SyncForegroundService.startService(context, interval)
    }

    private fun scheduleWithWorkManager(config: SyncConfig) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(config.batteryFriendlyMode)
            .build()

        // WorkManager has a minimum interval of 15 minutes
        val intervalMinutes = maxOf(config.interval.minutes.toLong(), 15L)

        val syncRequest = PeriodicWorkRequestBuilder<SyncWorker>(
            intervalMinutes, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .addTag("sync")
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            SYNC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            syncRequest
        )
    }

    /**
     * Checks if sync is currently enabled and scheduled.
     */
    suspend fun isScheduled(): Boolean {
        val config = syncStateStore.getConfig() ?: return false
        // Check WorkManager work state
        val workInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(SYNC_WORK_NAME)
            .await()

        return workInfos.isNotEmpty() && workInfos.any { !it.state.isFinished }
    }
}
