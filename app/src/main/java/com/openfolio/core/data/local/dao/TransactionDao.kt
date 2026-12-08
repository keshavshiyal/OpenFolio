package com.openfolio.core.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionType
import java.math.BigDecimal
import kotlinx.coroutines.flow.Flow

data class AssetClassAllocationRow(
    val assetClass: AssetClass,
    val totalAmount: BigDecimal,
)

data class DailyNetWorthDelta(
    val tradeDate: Long,
    val delta: BigDecimal,
)

data class AllocationEntryRow(
    val assetClass: AssetClass,
    val grossAmount: BigDecimal,
)

data class DailyDeltaEntryRow(
    val tradeDate: Long,
    val type: TransactionType,
    val grossAmount: BigDecimal,
)

@Dao
interface TransactionDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(transaction: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(transactions: List<TransactionEntity>)

    @Update
    suspend fun update(transaction: TransactionEntity)

    @Delete
    suspend fun delete(transaction: TransactionEntity)

    @Query("DELETE FROM txn WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM txn WHERE fingerprint = :fingerprint LIMIT 1")
    suspend fun getByFingerprint(fingerprint: String): TransactionEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM txn WHERE fingerprint = :fingerprint)")
    suspend fun containsFingerprint(fingerprint: String): Boolean

    @Query("SELECT fingerprint FROM txn WHERE fingerprint IN (:fingerprints)")
    suspend fun getExistingFingerprints(fingerprints: List<String>): List<String>

    @Query("SELECT * FROM txn WHERE fingerprint IN (:fingerprints)")
    suspend fun getByFingerprints(fingerprints: List<String>): List<TransactionEntity>

    @Query("SELECT * FROM txn WHERE assetId IN (:assetIds)")
    suspend fun getByAssetIds(assetIds: List<String>): List<TransactionEntity>

    @Query("SELECT * FROM txn WHERE documentId = :documentId")
    suspend fun getByDocumentIdOnce(documentId: String): List<TransactionEntity>

    @Query("SELECT * FROM txn WHERE documentId = :documentId ORDER BY tradeDate DESC, createdAt DESC")
    fun getByDocumentId(documentId: String): Flow<List<TransactionEntity>>

    @Query("DELETE FROM txn WHERE documentId = :documentId")
    suspend fun deleteByDocumentId(documentId: String): Int

    @Query("SELECT * FROM txn WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TransactionEntity?

    @Query("SELECT * FROM txn ORDER BY tradeDate DESC, createdAt DESC")
    fun getAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM txn")
    suspend fun getAllOnce(): List<TransactionEntity>

    @Query("SELECT * FROM txn WHERE assetId = :assetId")
    suspend fun getByAssetIdOnce(assetId: String): List<TransactionEntity>

    @Query("SELECT * FROM txn WHERE assetId = :assetId ORDER BY tradeDate DESC, createdAt DESC")
    fun getByAssetId(assetId: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM txn WHERE accountId = :accountId ORDER BY tradeDate DESC, createdAt DESC")
    fun getByAccountId(accountId: String): Flow<List<TransactionEntity>>

    @Query("SELECT grossAmount FROM txn WHERE status != 'DRAFT' AND type IN ('BUY', 'TRANSFER_IN', 'INTEREST', 'DIVIDEND')")
    fun getTotalAssetAmountsFlow(): Flow<List<BigDecimal>>

    @Query("SELECT grossAmount FROM txn WHERE status != 'DRAFT' AND type IN ('FEE', 'TAX', 'CHARGE')")
    fun getTotalLiabilityAmountsFlow(): Flow<List<BigDecimal>>

    @Query("SELECT COUNT(*) FROM txn")
    fun getTotalTransactionCount(): Flow<Int>

    @Query("SELECT * FROM txn WHERE status != 'DRAFT' ORDER BY createdAt DESC, tradeDate DESC LIMIT :limit")
    fun getRecentTransactions(limit: Int = 5): Flow<List<TransactionEntity>>

    @Query("""
        SELECT COALESCE(a.assetClass, 'STOCK') AS assetClass,
               t.grossAmount AS grossAmount
        FROM txn t
        LEFT JOIN asset a ON t.assetId = a.id
        WHERE t.status != 'DRAFT' AND t.type IN ('BUY', 'DIVIDEND', 'INTEREST')
    """)
    fun getAllocationEntriesFlow(): Flow<List<AllocationEntryRow>>

    @Query("SELECT tradeDate, type, grossAmount FROM txn WHERE status != 'DRAFT' ORDER BY tradeDate ASC")
    fun getDailyDeltaEntriesFlow(): Flow<List<DailyDeltaEntryRow>>
}
