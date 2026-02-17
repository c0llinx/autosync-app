package com.autosync.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.autosync.data.database.entity.FileSyncStateEntity

@Dao
interface FileSyncStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(state: FileSyncStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(states: List<FileSyncStateEntity>)

    @Query("SELECT * FROM file_sync_state")
    suspend fun getAll(): List<FileSyncStateEntity>

    @Query("SELECT * FROM file_sync_state WHERE path = :path")
    suspend fun getByPath(path: String): FileSyncStateEntity?

    @Query("DELETE FROM file_sync_state WHERE path = :path")
    suspend fun deleteByPath(path: String)

    @Query("DELETE FROM file_sync_state")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM file_sync_state")
    suspend fun getCount(): Int
}
