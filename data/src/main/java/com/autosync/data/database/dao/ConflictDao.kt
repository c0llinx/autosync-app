package com.autosync.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.autosync.data.database.entity.ConflictEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ConflictDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(conflict: ConflictEntity)

    @Update
    suspend fun update(conflict: ConflictEntity)

    @Query("SELECT * FROM conflicts WHERE resolution IS NULL ORDER BY detectedAt DESC")
    suspend fun getUnresolved(): List<ConflictEntity>

    @Query("SELECT * FROM conflicts WHERE resolution IS NULL ORDER BY detectedAt DESC")
    fun observeUnresolved(): Flow<List<ConflictEntity>>

    @Query("SELECT * FROM conflicts WHERE id = :id")
    suspend fun getById(id: String): ConflictEntity?

    @Query("DELETE FROM conflicts WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM conflicts")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM conflicts WHERE resolution IS NULL")
    suspend fun getUnresolvedCount(): Int
}
