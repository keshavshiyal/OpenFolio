package com.openfolio.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.openfolio.core.data.local.entity.AssetValuationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AssetValuationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(valuation: AssetValuationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(valuations: List<AssetValuationEntity>)

    @Query("SELECT * FROM asset_valuation ORDER BY valuationDate ASC, createdAt ASC")
    fun getAll(): Flow<List<AssetValuationEntity>>

    @Query("SELECT * FROM asset_valuation ORDER BY valuationDate ASC, createdAt ASC")
    suspend fun getAllOnce(): List<AssetValuationEntity>

    @Query("SELECT * FROM asset_valuation WHERE assetId = :assetId ORDER BY valuationDate DESC, createdAt DESC")
    fun getByAssetId(assetId: String): Flow<List<AssetValuationEntity>>

    @Query("SELECT * FROM asset_valuation WHERE assetId = :assetId ORDER BY valuationDate ASC, createdAt ASC")
    suspend fun getByAssetIdOnce(assetId: String): List<AssetValuationEntity>

    @Query("DELETE FROM asset_valuation WHERE assetId = :assetId")
    suspend fun deleteByAssetId(assetId: String)
}
