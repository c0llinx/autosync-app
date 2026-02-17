package com.autosync.data.database.dao

import androidx.room.*
import com.autosync.data.database.entity.FileStateEntity
import kotlinx.coroutines.flow.Flow

/**
 * Data access object for file state entities.
 */
@Dao
interface FileStateDao {
    @Query("SELECT * FROM file_states")
    suspend fun getAll(): List<FileStateEntity>

    @Query("SELECT * FROM file_states")
    fun observeAll(): Flow<List<FileStateEntity>>

    @Query("SELECT * FROM file_states WHERE path = :path")
    suspend fun getByPath(path: String): FileStateEntity?

    @Query("SELECT * FROM file_states WHERE id = :id")
    suspend fun getById(id: String): FileStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: FileStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<FileStateEntity>)

    @Update
    suspend fun update(entity: FileStateEntity)

    @Delete
    suspend fun delete(entity: FileStateEntity)

    @Query("DELETE FROM file_states WHERE path = :path")
    suspend fun deleteByPath(path: String)

    @Query("DELETE FROM file_states")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM file_states")
    suspend fun count(): Int
}
