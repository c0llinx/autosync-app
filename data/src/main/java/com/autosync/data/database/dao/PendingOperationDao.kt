package com.autosync.data.database.dao

import androidx.room.*
import com.autosync.data.database.entity.PendingOperationEntity
import kotlinx.coroutines.flow.Flow

/**
 * Data access object for pending operation entities.
 */
@Dao
interface PendingOperationDao {
    @Query("SELECT * FROM pending_operations ORDER BY priority ASC, createdAt ASC")
    suspend fun getAll(): List<PendingOperationEntity>

    @Query("SELECT * FROM pending_operations ORDER BY priority ASC, createdAt ASC")
    fun observeAll(): Flow<List<PendingOperationEntity>>

    @Query("SELECT * FROM pending_operations WHERE id = :id")
    suspend fun getById(id: String): PendingOperationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PendingOperationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<PendingOperationEntity>)

    @Update
    suspend fun update(entity: PendingOperationEntity)

    @Delete
    suspend fun delete(entity: PendingOperationEntity)

    @Query("DELETE FROM pending_operations WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM pending_operations")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM pending_operations")
    suspend fun count(): Int
}
