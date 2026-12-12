package com.openfolio.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.openfolio.core.data.local.entity.FxRateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FxRateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(fxRate: FxRateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(fxRates: List<FxRateEntity>)

    @Query("SELECT * FROM fx_rate ORDER BY rateDate DESC, createdAt DESC")
    fun getAll(): Flow<List<FxRateEntity>>

    @Query("SELECT * FROM fx_rate ORDER BY rateDate DESC, createdAt DESC")
    suspend fun getAllOnce(): List<FxRateEntity>

    @Query("SELECT * FROM fx_rate WHERE fromCurrency = :from AND toCurrency = :to ORDER BY rateDate DESC LIMIT 1")
    suspend fun getLatestRate(from: String, to: String): FxRateEntity?

    @Query("SELECT * FROM fx_rate WHERE fromCurrency = :from AND toCurrency = :to AND rateDate <= :asOfEpochDay ORDER BY rateDate DESC, createdAt DESC LIMIT 1")
    suspend fun getRateOnOrBefore(from: String, to: String, asOfEpochDay: Long): FxRateEntity?
}
