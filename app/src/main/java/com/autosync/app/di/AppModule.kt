package com.autosync.app.di

import android.content.Context
import androidx.work.WorkManager
import com.autosync.adapter.drive.DriveAdapter
import com.autosync.adapter.drive.ResumableUploader
import com.autosync.adapter.local.LocalFileAdapter
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideLocalFileAdapter(
        @ApplicationContext context: Context,
    ): LocalFileAdapter {
        return LocalFileAdapter(context)
    }

    @Provides
    @Singleton
    fun provideResumableUploader(): ResumableUploader {
        return ResumableUploader()
    }

    @Provides
    @Singleton
    fun provideDriveAdapter(
        resumableUploader: ResumableUploader,
    ): DriveAdapter {
        return DriveAdapter(resumableUploader)
    }

    @Provides
    @Singleton
    fun provideWorkManager(
        @ApplicationContext context: Context,
    ): WorkManager {
        return WorkManager.getInstance(context)
    }
}
