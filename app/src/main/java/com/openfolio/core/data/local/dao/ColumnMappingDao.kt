package com.openfolio.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.openfolio.core.data.local.entity.ColumnMappingEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ColumnMappingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(mapping: ColumnMappingEntity)

    @Query("SELECT * FROM column_mappings ORDER BY brokerName")
    suspend fun getAll(): List<ColumnMappingEntity>

    @Query("SELECT * FROM column_mappings ORDER BY brokerName")
    fun observeAll(): Flow<List<ColumnMappingEntity>> = kotlinx.coroutines.flow.flowOf(emptyList())

    @Query("DELETE FROM column_mappings WHERE id = :id")
    suspend fun deleteById(id: String) {}
}
