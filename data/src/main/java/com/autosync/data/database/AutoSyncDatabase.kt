package com.autosync.data.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.autosync.data.database.dao.ConflictDao
import com.autosync.data.database.dao.FileSyncStateDao
import com.autosync.data.database.dao.SyncLogDao
import com.autosync.data.database.dao.SyncOperationDao
import com.autosync.data.database.entity.ConflictEntity
import com.autosync.data.database.entity.FileSyncStateEntity
import com.autosync.data.database.entity.SyncLogEntity
import com.autosync.data.database.entity.SyncOperationEntity

/**
 * Room database for AutoSync app.
 */
@Database(
    entities = [
        SyncOperationEntity::class,
        FileSyncStateEntity::class,
        ConflictEntity::class,
        SyncLogEntity::class,
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AutoSyncDatabase : RoomDatabase() {
    abstract fun syncOperationDao(): SyncOperationDao
    abstract fun fileSyncStateDao(): FileSyncStateDao
    abstract fun conflictDao(): ConflictDao
    abstract fun syncLogDao(): SyncLogDao

    companion object {
        const val DATABASE_NAME = "autosync_database"
    }
}
