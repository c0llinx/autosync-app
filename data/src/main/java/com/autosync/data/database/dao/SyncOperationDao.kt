package com.autosync.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.autosync.data.database.entity.SyncOperationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncOperationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(operation: SyncOperationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(operations: List<SyncOperationEntity>)

    @Update
    suspend fun update(operation: SyncOperationEntity)

    @Query("SELECT * FROM sync_operations ORDER BY priority ASC, createdAt ASC")
    suspend fun getAllOrdered(): List<SyncOperationEntity>

    @Query("SELECT * FROM sync_operations ORDER BY priority ASC, createdAt ASC LIMIT 1")
    suspend fun getNext(): SyncOperationEntity?

    @Query("SELECT * FROM sync_operations WHERE id = :id")
    suspend fun getById(id: String): SyncOperationEntity?

    @Query("DELETE FROM sync_operations WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM sync_operations")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM sync_operations")
    suspend fun getCount(): Int

    @Query("SELECT COUNT(*) FROM sync_operations")
    fun observeCount(): Flow<Int>
}
