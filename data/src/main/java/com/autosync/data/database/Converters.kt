package com.autosync.data.database

import androidx.room.TypeConverter
import com.autosync.core.logging.LogCategory
import com.autosync.core.logging.LogLevel
import com.autosync.core.model.ConflictResolution
import com.autosync.core.model.ConflictType
import com.autosync.core.model.SyncDirection
import com.autosync.data.database.entity.SyncOperationEntity

/**
 * Room type converters for enum types.
 */
class Converters {
    @TypeConverter
    fun fromSyncDirection(value: SyncDirection): String = value.name

    @TypeConverter
    fun toSyncDirection(value: String): SyncDirection = SyncDirection.valueOf(value)

    @TypeConverter
    fun fromOperationType(value: SyncOperationEntity.OperationType): String = value.name

    @TypeConverter
    fun toOperationType(value: String): SyncOperationEntity.OperationType =
        SyncOperationEntity.OperationType.valueOf(value)

    @TypeConverter
    fun fromConflictType(value: ConflictType): String = value.name

    @TypeConverter
    fun toConflictType(value: String): ConflictType = ConflictType.valueOf(value)

    @TypeConverter
    fun fromConflictResolution(value: ConflictResolution?): String? = value?.name

    @TypeConverter
    fun toConflictResolution(value: String?): ConflictResolution? =
        value?.let { ConflictResolution.valueOf(it) }

    @TypeConverter
    fun fromLogLevel(value: LogLevel): String = value.name

    @TypeConverter
    fun toLogLevel(value: String): LogLevel = LogLevel.valueOf(value)

    @TypeConverter
    fun fromLogCategory(value: LogCategory): String = value.name

    @TypeConverter
    fun toLogCategory(value: String): LogCategory = LogCategory.valueOf(value)
}
