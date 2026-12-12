package com.openfolio.core.domain.repository

import com.openfolio.core.data.local.entity.AccountEntity
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetValuationEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.FxRateEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.MarketQuote
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface AssetRepository {
    fun getAllAssets(): Flow<List<AssetEntity>>
    fun getAssetById(id: String): Flow<AssetEntity?>
    suspend fun getAssetByIdOnce(id: String): AssetEntity?
    fun getTransactionsForAsset(assetId: String): Flow<List<TransactionEntity>>
    suspend fun getTransactionsForAssetOnce(assetId: String): List<TransactionEntity>
    suspend fun getTransactionByIdOnce(transactionId: String): TransactionEntity? = null
    fun getAllTransactions(): Flow<List<TransactionEntity>> = flowOf(emptyList())
    fun getAllValuations(): Flow<List<AssetValuationEntity>> = flowOf(emptyList())
    fun getValuationsForAsset(assetId: String): Flow<List<AssetValuationEntity>> = flowOf(emptyList())
    fun getAllFxRates(): Flow<List<FxRateEntity>> = flowOf(emptyList())
    fun getAllAccounts(): Flow<List<AccountEntity>> = flowOf(emptyList())
    fun getDocumentsForAsset(assetId: String): Flow<List<DocumentEntity>> = flowOf(emptyList())

    suspend fun saveTransaction(transaction: TransactionEntity)
    suspend fun updateTransaction(transaction: TransactionEntity)
    suspend fun confirmDraftTransaction(transactionId: String) {}
    suspend fun deleteTransaction(transactionId: String)
    suspend fun recalculateAsset(assetId: String)
    suspend fun deleteAsset(assetId: String)
    suspend fun saveAsset(asset: AssetEntity) {}
    suspend fun updateAsset(asset: AssetEntity) {}
    suspend fun updateAssetClass(assetId: String, newAssetClass: AssetClass) {
        val existing = getAssetByIdOnce(assetId) ?: return
        if (existing.assetClass == newAssetClass) return
        updateAsset(existing.copy(assetClass = newAssetClass, updatedAt = System.currentTimeMillis()))
        recalculateAsset(assetId)
    }
    suspend fun updateAssetDisplayName(assetId: String, newDisplayName: String) {}
    suspend fun updateAssetNotes(assetId: String, notes: String?) {}
    suspend fun updateAssetParameters(assetId: String, parameters: AssetParameters, currency: String? = null) {}

    suspend fun recordAssetValuation(
        assetId: String,
        unitPrice: BigDecimal? = null,
        totalValue: BigDecimal? = null,
        previousClosePrice: BigDecimal? = null,
        valuationDate: LocalDate = LocalDate.now(),
        source: String = "MANUAL",
        notes: String? = null,
    ) {}

    /**
     * Batch entry point for future market-price fetchers (AMFI, Yahoo Finance, CoinGecko, IBJA).
     * Validates quotes, records valuation snapshots, and updates cached market prices on assets.
     */
    suspend fun applyMarketQuotes(quotes: List<MarketQuote>) {}

    suspend fun saveFxRate(
        fromCurrency: String,
        toCurrency: String,
        rate: BigDecimal,
        rateDate: LocalDate = LocalDate.now(),
        source: String = "MANUAL",
    ) {}

    suspend fun recordManualTransaction(
        assetName: String,
        assetClass: AssetClass,
        type: TransactionType,
        tradeDate: LocalDate,
        quantity: BigDecimal,
        unitPrice: BigDecimal,
        netAmount: BigDecimal,
        fees: BigDecimal = BigDecimal.ZERO,
        taxes: BigDecimal = BigDecimal.ZERO,
        notes: String? = null,
        broker: String? = null,
        tickerOrIsin: String? = null,
        selectedAssetId: String? = null,
    ): TransactionEntity {
        throw UnsupportedOperationException("Manual transaction not implemented in this repository.")
    }

    suspend fun recordManualTransactionWithDetails(
        assetName: String,
        assetClass: AssetClass,
        type: TransactionType,
        tradeDate: LocalDate,
        quantity: BigDecimal,
        unitPrice: BigDecimal,
        netAmount: BigDecimal,
        fees: BigDecimal = BigDecimal.ZERO,
        taxes: BigDecimal = BigDecimal.ZERO,
        notes: String? = null,
        broker: String? = null,
        tickerOrIsin: String? = null,
        selectedAssetId: String? = null,
        currency: String = "INR",
        fxRate: BigDecimal? = null,
        detailsJson: String? = null,
        splitRatioOrAllocationFactor: BigDecimal? = null,
        transferLinkId: String? = null,
        originalAcquisitionDate: LocalDate? = null,
    ): TransactionEntity = recordManualTransaction(
        assetName = assetName,
        assetClass = assetClass,
        type = type,
        tradeDate = tradeDate,
        quantity = quantity,
        unitPrice = unitPrice,
        netAmount = netAmount,
        fees = fees,
        taxes = taxes,
        notes = notes,
        broker = broker,
        tickerOrIsin = tickerOrIsin,
        selectedAssetId = selectedAssetId,
    )
}
