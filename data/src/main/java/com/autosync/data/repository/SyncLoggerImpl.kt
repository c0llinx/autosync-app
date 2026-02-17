package com.autosync.data.repository

import android.util.Log
import com.autosync.core.logging.SyncLogEvent
import com.autosync.core.logging.SyncLogger
import com.autosync.data.database.dao.SyncLogDao
import com.autosync.data.database.entity.SyncLogEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android implementation of SyncLogger using Logcat and Room persistence.
 */
@Singleton
class SyncLoggerImpl @Inject constructor(
    private val syncLogDao: SyncLogDao,
) : SyncLogger {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun debug(tag: String, message: String) {
        Log.d(tag, message)
    }

    override fun info(tag: String, message: String) {
        Log.i(tag, message)
    }

    override fun warn(tag: String, message: String, throwable: Throwable?) {
        if (throwable != null) {
            Log.w(tag, message, throwable)
        } else {
            Log.w(tag, message)
        }
    }

    override fun error(tag: String, message: String, throwable: Throwable?) {
        if (throwable != null) {
            Log.e(tag, message, throwable)
        } else {
            Log.e(tag, message)
        }
    }

    override fun logSyncEvent(event: SyncLogEvent) {
        scope.launch {
            try {
                syncLogDao.insert(SyncLogEntity.fromSyncLogEvent(event))
                // Clean up old logs (keep last 7 days)
                val cutoff = System.currentTimeMillis() - (7 * 24 * 60 * 60 * 1000L)
                syncLogDao.deleteOlderThan(cutoff)
            } catch (e: Exception) {
                Log.e("SyncLogger", "Failed to persist log event", e)
            }
        }
    }

    override suspend fun getRecentEvents(limit: Int): List<SyncLogEvent> {
        return syncLogDao.getRecent(limit).map { it.toSyncLogEvent() }
    }
}
