package com.autosync.data.di

import android.content.Context
import androidx.room.Room
import com.autosync.core.logging.SyncLogger
import com.autosync.core.sync.SyncStateStore
import com.autosync.data.database.AutoSyncDatabase
import com.autosync.data.database.dao.ConflictDao
import com.autosync.data.database.dao.FileSyncStateDao
import com.autosync.data.database.dao.SyncLogDao
import com.autosync.data.database.dao.SyncOperationDao
import com.autosync.data.repository.SyncLoggerImpl
import com.autosync.data.repository.SyncStateStoreImpl
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
    ): AutoSyncDatabase {
        return Room.databaseBuilder(
            context,
            AutoSyncDatabase::class.java,
            AutoSyncDatabase.DATABASE_NAME
        )
            .fallbackToDestructiveMigration()
            .build()
    }

    @Provides
    fun provideSyncOperationDao(database: AutoSyncDatabase): SyncOperationDao {
        return database.syncOperationDao()
    }

    @Provides
    fun provideFileSyncStateDao(database: AutoSyncDatabase): FileSyncStateDao {
        return database.fileSyncStateDao()
    }

    @Provides
    fun provideConflictDao(database: AutoSyncDatabase): ConflictDao {
        return database.conflictDao()
    }

    @Provides
    fun provideSyncLogDao(database: AutoSyncDatabase): SyncLogDao {
        return database.syncLogDao()
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DataBindingsModule {
    @Binds
    @Singleton
    abstract fun bindSyncStateStore(impl: SyncStateStoreImpl): SyncStateStore

    @Binds
    @Singleton
    abstract fun bindSyncLogger(impl: SyncLoggerImpl): SyncLogger
}
